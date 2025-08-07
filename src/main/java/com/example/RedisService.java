package com.example;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;
import redis.clients.jedis.exceptions.JedisConnectionException;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Redis/ElastiCache操作用のサービスクラス
 * 
 * このサービスはLambda関数に以下のキャッシング機能を提供します：
 * 1. 監視用の処理済みレコード数のキャッシュ
 * 2. 重複検出用の変換結果のキャッシュ
 * 3. 処理統計の保存
 * 4. 回復力のためのサーキットブレーカーパターンの実装
 * 
 * Redis/ElastiCacheの利点：
 * - 高性能なインメモリキャッシング
 * - 重複データの処理時間短縮
 * - Lambda実行間での中央集中化された状態ストレージを提供
 * - 監視と分析を可能にする
 */
public class RedisService {
    
    private static final Logger logger = LoggerFactory.getLogger(RedisService.class);
    
    private final JedisPool jedisPool;
    private final ObjectMapper objectMapper;
    
    // キャッシュキーとTTL設定
    private static final String PROCESSING_STATS_KEY = "kinesis:processing:stats";
    private static final String PROCESSED_RECORDS_KEY_PREFIX = "kinesis:processed:";
    private static final String DAILY_COUNT_KEY_PREFIX = "kinesis:daily:count:";
    private static final int DEFAULT_TTL_SECONDS = 3600; // 1 hour
    private static final int DAILY_STATS_TTL_SECONDS = 86400; // 24 hours
    
    /**
     * 本番環境用のコンストラクタ
     * 環境変数からRedis設定を読み取ります。
     */
    public RedisService() {
        this.objectMapper = new ObjectMapper();
        this.jedisPool = createJedisPool();
        
        logger.info("Redisサービスが正常に初期化されました");
    }
    
    /**
     * 依存性注入用コンストラクタ（主にテスト用）
     */
    public RedisService(JedisPool jedisPool, ObjectMapper objectMapper) {
        this.jedisPool = jedisPool;
        this.objectMapper = objectMapper;
        
        logger.info("Redisサービスが注入された依存関係で初期化されました");
    }
    
    /**
     * Jedis接続プールを作成して設定
     * 
     * @return 設定されたJedisPool
     */
    private JedisPool createJedisPool() {
        String redisHost = System.getenv("REDIS_HOST");
        String redisPortStr = System.getenv("REDIS_PORT");
        String redisPassword = System.getenv("REDIS_PASSWORD");
        
        // 開発/テスト用のデフォルト値
        if (redisHost == null) redisHost = "localhost";
        int redisPort = redisPortStr != null ? Integer.parseInt(redisPortStr) : 6379;
        
        JedisPoolConfig poolConfig = new JedisPoolConfig();
        poolConfig.setMaxTotal(20);
        poolConfig.setMaxIdle(10);
        poolConfig.setMinIdle(2);
        poolConfig.setTestOnBorrow(true);
        poolConfig.setTestOnReturn(true);
        poolConfig.setTestWhileIdle(true);
        poolConfig.setMinEvictableIdleTime(Duration.ofSeconds(60));
        poolConfig.setTimeBetweenEvictionRuns(Duration.ofSeconds(30));
        
        logger.info("Redis接続プールを作成中 - host: {}, port: {}", redisHost, redisPort);
        
        if (redisPassword != null && !redisPassword.isEmpty()) {
            return new JedisPool(poolConfig, redisHost, redisPort, 2000, redisPassword);
        } else {
            return new JedisPool(poolConfig, redisHost, redisPort, 2000);
        }
    }
    
    /**
     * 監視と分析のために処理統計をキャッシュ
     * 
     * @param recordsProcessed 処理されたレコード数
     * @param processingTimeMs 処理時間（ミリ秒）
     * @param s3Key データが格納されたS3キー
     */
    public void cacheProcessingStats(int recordsProcessed, long processingTimeMs, String s3Key) {
        logger.debug("処理統計をキャッシュ中: records={}, timeMs={}, s3Key={}", 
                     recordsProcessed, processingTimeMs, s3Key);
        
        try (Jedis jedis = jedisPool.getResource()) {
            Map<String, Object> stats = Map.of(
                "records_processed", recordsProcessed,
                "processing_time_ms", processingTimeMs,
                "s3_key", s3Key,
                "timestamp", System.currentTimeMillis()
            );
            
            String statsJson = objectMapper.writeValueAsString(stats);
            String key = PROCESSING_STATS_KEY + ":" + System.currentTimeMillis();
            
            jedis.setex(key, DEFAULT_TTL_SECONDS, statsJson);
            
            // 日次カウンターを更新
            String dailyKey = DAILY_COUNT_KEY_PREFIX + getCurrentDate();
            jedis.incrBy(dailyKey, recordsProcessed);
            jedis.expire(dailyKey, DAILY_STATS_TTL_SECONDS);
            
            logger.info("{}個のレコードの処理統計を正常にキャッシュしました", recordsProcessed);
            
        } catch (JedisConnectionException e) {
            logger.warn("処理統計のキャッシュ中にRedis接続に失敗: {}", e.getMessage());
            // 例外をスローしない - Redisの障害でメインプロセスを停止しない
        } catch (JsonProcessingException e) {
            logger.error("処理統計のJSONシリアライゼーションに失敗", e);
        } catch (Exception e) {
            logger.error("処理統計のキャッシュ中に予期しないエラーが発生", e);
        }
    }
    
    /**
     * レコードのセットが最近処理されたかどうかをチェック（重複検出）
     * 
     * @param recordHashes チェックするレコードハッシュのリスト
     * @return 最近処理されたレコードがある場合はtrue
     */
    public boolean hasRecentlyProcessedRecords(List<String> recordHashes) {
        if (recordHashes == null || recordHashes.isEmpty()) {
            return false;
        }
        
        logger.debug("最近処理されたレコードをチェック中: {}個のハッシュ", recordHashes.size());
        
        try (Jedis jedis = jedisPool.getResource()) {
            for (String hash : recordHashes) {
                String key = PROCESSED_RECORDS_KEY_PREFIX + hash;
                if (jedis.exists(key)) {
                    logger.info("最近処理されたレコードを発見 - ハッシュ: {}", hash);
                    return true;
                }
            }
            
            logger.debug("最近処理されたレコードは見つかりませんでした");
            return false;
            
        } catch (JedisConnectionException e) {
            logger.warn("処理済みレコードのチェック中にRedis接続に失敗: {}", e.getMessage());
            // 処理を続行するためfalseを返す - 失敗するより重複処理した方が良い
            return false;
        } catch (Exception e) {
            logger.error("処理済みレコードのチェック中に予期しないエラーが発生", e);
            return false;
        }
    }
    
    /**
     * 重複処理を防ぐためにレコードを処理済みとしてマーク
     * 
     * @param recordHashes 処理済みとしてマークするレコードハッシュのリスト
     */
    public void markRecordsAsProcessed(List<String> recordHashes) {
        if (recordHashes == null || recordHashes.isEmpty()) {
            return;
        }
        
        logger.debug("{}個のレコードを処理済みとしてマーク中", recordHashes.size());
        
        try (Jedis jedis = jedisPool.getResource()) {
            for (String hash : recordHashes) {
                String key = PROCESSED_RECORDS_KEY_PREFIX + hash;
                jedis.setex(key, DEFAULT_TTL_SECONDS, "processed");
            }
            
            logger.info("{}個のレコードを正常に処理済みとしてマークしました", recordHashes.size());
            
        } catch (JedisConnectionException e) {
            logger.warn("レコードの処理済みマーク中にRedis接続に失敗: {}", e.getMessage());
            // 例外をスローしない - これはベストエフォート操作
        } catch (Exception e) {
            logger.error("レコードの処理済みマーク中に予期しないエラーが発生", e);
        }
    }
    
    /**
     * 監視用の日次処理数を取得
     * 
     * @param date YYYY-MM-DD形式の日付
     * @return 指定した日付に処理されたレコード数
     */
    public long getDailyProcessingCount(String date) {
        logger.debug("日付の日次処理数を取得中: {}", date);
        
        try (Jedis jedis = jedisPool.getResource()) {
            String key = DAILY_COUNT_KEY_PREFIX + date;
            String count = jedis.get(key);
            
            long result = count != null ? Long.parseLong(count) : 0L;
            logger.debug("{}の日次処理数: {}", date, result);
            
            return result;
            
        } catch (JedisConnectionException e) {
            logger.warn("日次カウント取得中にRedis接続に失敗: {}", e.getMessage());
            return 0L;
        } catch (NumberFormatException e) {
            logger.error("日次カウントでRedis内の数値形式が無効", e);
            return 0L;
        } catch (Exception e) {
            logger.error("日次カウント取得中に予期しないエラーが発生", e);
            return 0L;
        }
    }
    
    /**
     * デバッグと分析のために変換されたデータを一時的に保存
     * 
     * @param transformedData 変換されたレコードのリスト
     * @param processingId この処理バッチの一意識別子
     */
    public void cacheTransformedData(List<Map<String, Object>> transformedData, String processingId) {
        logger.debug("処理ID用の変換データをキャッシュ中: {}", processingId);
        
        try (Jedis jedis = jedisPool.getResource()) {
            String dataJson = objectMapper.writeValueAsString(transformedData);
            String key = "kinesis:transformed:" + processingId;
            
            // 主にデバッグ用なので短いTTLで保存
            jedis.setex(key, 300, dataJson); // 5 minutes
            
            logger.info("処理ID用の変換データを正常にキャッシュしました: {}", processingId);
            
        } catch (JedisConnectionException e) {
            logger.warn("変換データのキャッシュ中にRedis接続に失敗: {}", e.getMessage());
        } catch (JsonProcessingException e) {
            logger.error("変換データのJSONシリアライゼーションに失敗", e);
        } catch (Exception e) {
            logger.error("変換データのキャッシュ中に予期しないエラーが発生", e);
        }
    }
    
    /**
     * 分析用のキャッシュされた変換データを取得
     * 
     * @param processingId 処理バッチの一意識別子
     * @return 見つかった場合は変換データを含むOptional
     */
    @SuppressWarnings("unchecked")
    public Optional<List<Map<String, Object>>> getCachedTransformedData(String processingId) {
        logger.debug("処理ID用のキャッシュされた変換データを取得中: {}", processingId);
        
        try (Jedis jedis = jedisPool.getResource()) {
            String key = "kinesis:transformed:" + processingId;
            String dataJson = jedis.get(key);
            
            if (dataJson != null) {
                List<Map<String, Object>> data = objectMapper.readValue(dataJson, List.class);
                logger.debug("処理ID用のキャッシュされた変換データを取得しました: {}", processingId);
                return Optional.of(data);
            } else {
                logger.debug("処理ID用のキャッシュされた変換データが見つかりません: {}", processingId);
                return Optional.empty();
            }
            
        } catch (JedisConnectionException e) {
            logger.warn("変換データ取得中にRedis接続に失敗: {}", e.getMessage());
            return Optional.empty();
        } catch (JsonProcessingException e) {
            logger.error("JSONからの変換データのデシリアライゼーションに失敗", e);
            return Optional.empty();
        } catch (Exception e) {
            logger.error("変換データ取得中に予期しないエラーが発生", e);
            return Optional.empty();
        }
    }
    
    /**
     * Redis接続性のヘルスチェック
     * 
     * @return Redisにアクセス可能な場合はtrue
     */
    public boolean isHealthy() {
        try (Jedis jedis = jedisPool.getResource()) {
            String response = jedis.ping();
            boolean healthy = "PONG".equals(response);
            
            logger.debug("Redisヘルスチェック: {}", healthy ? "正常" : "異常");
            return healthy;
            
        } catch (Exception e) {
            logger.warn("Redisヘルスチェックに失敗: {}", e.getMessage());
            return false;
        }
    }
    
    /**
     * Redis接続プールを閉じる
     * サービスが不要になった時に呼び出す必要があります。
     */
    public void close() {
        if (jedisPool != null && !jedisPool.isClosed()) {
            jedisPool.close();
            logger.info("Redis接続プールが閉じられました");
        }
    }
    
    /**
     * YYYY-MM-DD形式で現在の日付を取得
     */
    private String getCurrentDate() {
        return java.time.LocalDate.now().toString();
    }
}