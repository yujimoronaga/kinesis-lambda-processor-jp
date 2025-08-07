# 🔴 Redis/ElastiCache統合ガイド：Lambda関数での包括的なキャッシングとパフォーマンス最適化

このガイドでは、AWS Lambda関数でのRedis/ElastiCache統合について詳しく説明し、キャッシング戦略、重複検出、パフォーマンス最適化、本番環境でのベストプラクティスを網羅します。

## 📑 目次

- [🎯 **Redis統合の概要**](#-redis統合の概要) - なぜRedisがLambda関数に重要か
- [🔄 **キャッシング戦略**](#-キャッシング戦略) - 効率的なデータキャッシングアプローチ
- [⚡ **重複検出システム**](#-重複検出システム) - SHA-256ハッシュによる重複処理防止
- [🔗 **接続管理**](#-接続管理) - Jedisプールとコネクション最適化
- [🛡️ **エラーハンドリング**](#️-エラーハンドリング) - 回復力とフォールバック戦略
- [🧪 **テスト戦略**](#-テスト戦略) - Redis操作のユニットテスト
- [🚀 **本番環境デプロイ**](#-本番環境デプロイ) - ElastiCacheセットアップと設定
- [📊 **監視と最適化**](#-監視と最適化) - パフォーマンス監視とトラブルシューティング
- [🔧 **設定とベストプラクティス**](#-設定とベストプラクティス) - 本番環境での推奨設定

## 🎯 Redis統合の概要

### Redis統合の必要性

AWS Lambdaは**ステートレス**な実行環境のため、複数の実行間でのデータ共有には外部のデータストアが必要です。Redisは以下の理由でLambda関数に理想的です：

#### 🚀 **パフォーマンス上の利点**
- **高速アクセス**: インメモリストレージによるミリ秒未満の応答時間
- **低レイテンシ**: ネットワーク最適化されたAWS環境での高速接続
- **スケーラビリティ**: Lambda同時実行数の変動に対応
- **永続性**: オプションのディスク永続化による信頼性

#### 💰 **コスト効率**
- **Lambda実行時間短縮**: 高速キャッシュによる処理時間削減
- **API呼び出し削減**: 重複処理防止によるAWSコスト削減
- **リソース最適化**: 効率的なメモリとCPU使用

#### 🔄 **実用的な使用例**
```java
// 使用例：重複検出とパフォーマンス統計
public class RedisIntegrationExample {
    
    // ケース1：重複処理防止
    public boolean isDuplicate(String recordHash) {
        return redisService.hasRecentlyProcessedRecords(Set.of(recordHash));
    }
    
    // ケース2：処理統計キャッシュ
    public void cacheProcessingMetrics(ProcessingStats stats) {
        redisService.cacheProcessingStats(stats);
    }
    
    // ケース3：セッション間でのカウンター維持
    public void incrementDailyCounter() {
        redisService.incrementDailyProcessingCounter();
    }
}
```

### 🏗️ アーキテクチャ概要

```mermaid
graph TD
    A[Lambda実行1] -->|接続プール| C[Redis/ElastiCache]
    B[Lambda実行2] -->|接続プール| C
    D[Lambda実行3] -->|接続プール| C
    
    C -->|キャッシュ| E[処理統計]
    C -->|重複検出| F[レコードハッシュ]
    C -->|カウンター| G[日次処理数]
    C -->|デバッグ| H[変換データ]
    
    style C fill:#dc382d,color:white
    style A fill:#ff9900,color:white
    style B fill:#ff9900,color:white
    style D fill:#ff9900,color:white
```

## 🔄 キャッシング戦略

### キーバリューストレージ戦略

プロジェクトでは4つの主要なキャッシング戦略を実装しています：

#### 1. 📊 **処理統計キャッシュ**
```java
/**
 * 処理パフォーマンスメトリクスを1時間キャッシュ
 * 用途：Lambda実行間での処理時間とレコード数の追跡
 */
public void cacheProcessingStats(ProcessingStats stats) {
    String key = "processing:stats:" + stats.getProcessingId();
    String jsonStats = objectMapper.writeValueAsString(stats);
    
    try (Jedis jedis = jedisPool.getResource()) {
        // 1時間（3600秒）のTTL設定
        jedis.setex(key, 3600, jsonStats);
        logger.info("処理統計をキャッシュしました: {} レコード、処理時間: {}ms", 
                   stats.getRecordCount(), stats.getProcessingTimeMs());
    }
}

/**
 * ProcessingStatsデータモデル
 */
public class ProcessingStats {
    private String processingId;       // 一意の処理識別子
    private int recordCount;          // 処理されたレコード数
    private long processingTimeMs;    // 総処理時間（ミリ秒）
    private String timestamp;         // 処理開始時刻（ISO形式）
    private Map<String, Object> additionalMetrics; // 追加メトリクス
}
```

#### 2. 🔍 **重複検出キャッシュ**
```java
/**
 * SHA-256ハッシュによる重複レコード検出
 * 用途：同じデータの再処理防止とコスト削減
 */
public void markRecordsAsProcessed(Set<String> recordHashes) {
    try (Jedis jedis = jedisPool.getResource()) {
        for (String hash : recordHashes) {
            String key = "processed:record:" + hash;
            // 1時間のTTLで処理済みマーク
            jedis.setex(key, 3600, "processed_at_" + Instant.now());
        }
        logger.info("{}件のレコードを処理済みとしてマークしました", recordHashes.size());
    }
}

/**
 * 重複チェック実装
 */
public boolean hasRecentlyProcessedRecords(Set<String> recordHashes) {
    try (Jedis jedis = jedisPool.getResource()) {
        for (String hash : recordHashes) {
            String key = "processed:record:" + hash;
            if (jedis.exists(key)) {
                logger.warn("重複レコードを検出しました: {}", hash);
                return true; // 重複発見
            }
        }
        return false; // 重複なし
    }
}
```

#### 3. 🔢 **日次カウンターキャッシュ**
```java
/**
 * Lambda実行間での処理ボリューム追跡
 * 用途：日次処理統計と容量計画
 */
public long incrementDailyProcessingCounter() {
    String today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
    String key = "daily:counter:" + today;
    
    try (Jedis jedis = jedisPool.getResource()) {
        long newCount = jedis.incr(key);
        
        // 初回カウント時に24時間のTTL設定
        if (newCount == 1) {
            jedis.expire(key, 86400); // 24時間 = 86400秒
        }
        
        logger.info("本日（{}）の処理カウンター: {}", today, newCount);
        return newCount;
    }
}
```

#### 4. 🔬 **デバッグデータキャッシュ**
```java
/**
 * トラブルシューティング用の変換データ保存
 * 用途：開発時のデバッグとデータ検証
 */
public void cacheTransformedData(String processingId, List<Map<String, Object>> transformedData) {
    String key = "debug:transformed:" + processingId;
    String jsonData = objectMapper.writeValueAsString(transformedData);
    
    try (Jedis jedis = jedisPool.getResource()) {
        // 短期間（5分）のデバッグキャッシュ
        jedis.setex(key, 300, jsonData);
        logger.debug("変換データをデバッグ用にキャッシュしました: {} レコード", transformedData.size());
    }
}
```

### TTL（Time To Live）戦略

各キャッシュタイプに最適化されたTTL設定：

| キャッシュタイプ | TTL | 理由 |
|-------------|-----|------|
| 処理統計 | 1時間 | 短期的な分析には有効、長期保存はCloudWatchへ |
| 重複検出 | 1時間 | Kinesis再送信ウィンドウ内での重複防止 |
| 日次カウンター | 24時間 | 日付変更時の自動クリア |
| デバッグデータ | 5分 | 開発時の短期的なデバッグのみ |

## ⚡ 重複検出システム

### SHA-256ハッシュ生成

```java
/**
 * レコードの一意識別のためのハッシュ生成
 * 内容の変更を検出し、真の重複のみを識別
 */
private String generateRecordHash(String base64Data) {
    try {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hashBytes = digest.digest(base64Data.getBytes(StandardCharsets.UTF_8));
        
        // Base64エンコードでURLセーフなハッシュ文字列作成
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hashBytes);
    } catch (NoSuchAlgorithmException e) {
        logger.error("SHA-256ハッシュ生成に失敗しました", e);
        // フォールバック：単純なハッシュコード（本番環境では推奨されない）
        return String.valueOf(base64Data.hashCode());
    }
}

/**
 * バッチ処理でのハッシュ生成最適化
 */
public Set<String> generateRecordHashes(List<String> base64Records) {
    return base64Records.parallelStream()
            .map(this::generateRecordHash)
            .collect(Collectors.toSet());
}
```

### 重複検出フロー

```java
/**
 * Lambda関数での完全な重複検出処理フロー
 */
public String handleKinesisEvent(KinesisEvent event, Context context) {
    // 1. レコードからBase64データを抽出
    List<String> base64Records = extractBase64Records(event);
    
    // 2. 各レコードのSHA-256ハッシュを生成
    Set<String> recordHashes = generateRecordHashes(base64Records);
    
    // 3. Redisで重複チェック実行
    if (redisService.hasRecentlyProcessedRecords(recordHashes)) {
        logger.warn("重複レコードが検出されたため、処理をスキップします");
        return "重複レコードのため処理スキップ";
    }
    
    // 4. 重複がない場合のみデータ変換実行
    List<Map<String, Object>> transformedData = dataTransformer.transformRecords(base64Records);
    
    // 5. S3アップロード実行
    String s3Key = uploadToS3(transformedData);
    
    // 6. 処理完了後にRedisに記録
    redisService.markRecordsAsProcessed(recordHashes);
    
    return String.format("正常に処理完了: %d レコード → %s", transformedData.size(), s3Key);
}
```

### 重複検出の利点

#### 🔄 **コスト削減**
```java
// 例：同じデータを3回受信した場合
// 重複検出なし → 3回S3アップロード + 3回Lambda実行料金
// 重複検出あり → 1回S3アップロード + わずかなRedis料金

// 月間10,000レコード、20%重複率の場合の推定コスト削減
// Lambda実行: 2,000回削減 × $0.0000166667 = $0.033削減
// S3操作: 2,000回削減 × $0.0004 = $0.8削減
// 総計: 月額約$0.83の削減（Redis料金 $0.05を差し引いても月額$0.78の節約）
```

#### 🛡️ **データ整合性**
- **冪等性保証**: 同じリクエストを複数回実行しても結果が一意
- **処理統計精度**: 重複カウントによる統計の歪み防止
- **下流システム保護**: 重複データによる下流システムへの負荷軽減

## 🔗 接続管理

### Jedisコネクションプールの設定

```java
/**
 * 本番環境向けJedis接続プール設定
 * パフォーマンス最適化とリソース効率を両立
 */
@Configuration
public class RedisConfiguration {
    
    @Bean
    public JedisPool createJedisPool() {
        // プール設定の最適化
        JedisPoolConfig poolConfig = new JedisPoolConfig();
        
        // 接続プール最適化設定
        poolConfig.setMaxTotal(20);              // 最大接続数（Lambda同時実行を考慮）
        poolConfig.setMaxIdle(10);               // アイドル接続の最大数
        poolConfig.setMinIdle(2);                // アイドル接続の最小数（事前確保）
        poolConfig.setTestOnBorrow(true);        // 接続取得時の有効性チェック
        poolConfig.setTestOnReturn(true);        // 接続返却時の有効性チェック
        poolConfig.setTestWhileIdle(true);       // アイドル中の定期チェック
        
        // タイムアウト設定
        poolConfig.setMaxWait(Duration.ofMillis(2000));  // 接続取得タイムアウト（2秒）
        poolConfig.setMinEvictableIdleTime(Duration.ofMinutes(5)); // アイドル接続の最小維持時間
        poolConfig.setTimeBetweenEvictionRuns(Duration.ofMinutes(1)); // アイドル接続チェック間隔
        
        // 接続パラメータ設定
        String host = System.getenv().getOrDefault("REDIS_HOST", "localhost");
        int port = Integer.parseInt(System.getenv().getOrDefault("REDIS_PORT", "6379"));
        String password = System.getenv("REDIS_PASSWORD"); // NULLの場合は認証なし
        
        // SSL/TLS設定（本番環境でのセキュリティ）
        boolean useSsl = Boolean.parseBoolean(System.getenv().getOrDefault("REDIS_USE_SSL", "false"));
        
        // Jedisプール作成
        if (password != null && !password.isEmpty()) {
            return new JedisPool(poolConfig, host, port, 2000, password, useSsl);
        } else {
            return new JedisPool(poolConfig, host, port, 2000, useSsl);
        }
    }
}
```

### 接続管理のベストプラクティス

#### 🔄 **Try-with-resourcesパターン**
```java
/**
 * 自動リソース管理による接続リーク防止
 */
public void safeRedisOperation() {
    // ✅ 推奨：自動的に接続がプールに返却される
    try (Jedis jedis = jedisPool.getResource()) {
        jedis.set("key", "value");
        String value = jedis.get("key");
        logger.info("Redis操作完了: {}", value);
    } catch (Exception e) {
        logger.error("Redis操作エラー", e);
        // 接続は自動的にクリーンアップされる
    }
}

/**
 * ❌ 非推奨：手動接続管理（リークリスク）
 */
public void unsafeRedisOperation() {
    Jedis jedis = null;
    try {
        jedis = jedisPool.getResource();
        jedis.set("key", "value");
    } catch (Exception e) {
        logger.error("Redis操作エラー", e);
    } finally {
        // finally節での手動クリーンアップが必要
        if (jedis != null) {
            jedis.close();
        }
    }
}
```

#### 📊 **接続プール監視**
```java
/**
 * プール状態の定期的な監視とログ出力
 */
@Component
public class RedisPoolMonitor {
    
    private final JedisPool jedisPool;
    private final Logger logger = LoggerFactory.getLogger(RedisPoolMonitor.class);
    
    @Scheduled(fixedRate = 60000) // 1分間隔
    public void logPoolStatistics() {
        JedisPoolConfig config = jedisPool.getPoolConfig();
        
        logger.info("Redis接続プール統計: " +
                   "アクティブ={}, アイドル={}, 最大={}, 待機中={}", 
                   jedisPool.getNumActive(), 
                   jedisPool.getNumIdle(),
                   config.getMaxTotal(),
                   jedisPool.getNumWaiters());
                   
        // アラート条件チェック
        if (jedisPool.getNumActive() > config.getMaxTotal() * 0.8) {
            logger.warn("Redis接続プールの使用率が80%を超えました。スケーリングを検討してください。");
        }
    }
}
```

## 🛡️ エラーハンドリング

### サーキットブレーカーパターン

```java
/**
 * Redis障害時の回復力実装
 * 障害検出、迅速な失敗、および自動復旧機能
 */
@Service
public class ResilientRedisService {
    
    private final JedisPool jedisPool;
    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicLong lastFailureTime = new AtomicLong(0);
    
    // サーキットブレーカー設定
    private static final int FAILURE_THRESHOLD = 3;      // 連続失敗許容回数
    private static final long RECOVERY_TIMEOUT = 30000;  // 復旧待機時間（30秒）
    
    /**
     * ヘルスチェック機能付きRedis操作
     */
    public boolean isHealthy() {
        // サーキットブレーカー状態チェック
        if (isCircuitOpen()) {
            logger.warn("Redisサーキットブレーカーがオープン状態です");
            return false;
        }
        
        try (Jedis jedis = jedisPool.getResource()) {
            // PING/PONG による生存確認
            String response = jedis.ping();
            boolean isHealthy = "PONG".equals(response);
            
            if (isHealthy) {
                // 成功時は失敗カウンターをリセット
                consecutiveFailures.set(0);
            } else {
                incrementFailureCount();
            }
            
            return isHealthy;
            
        } catch (Exception e) {
            logger.error("Redisヘルスチェック失敗", e);
            incrementFailureCount();
            return false;
        }
    }
    
    /**
     * サーキットブレーカー状態判定
     */
    private boolean isCircuitOpen() {
        return consecutiveFailures.get() >= FAILURE_THRESHOLD && 
               (System.currentTimeMillis() - lastFailureTime.get()) < RECOVERY_TIMEOUT;
    }
    
    /**
     * 失敗カウンター増加
     */
    private void incrementFailureCount() {
        consecutiveFailures.incrementAndGet();
        lastFailureTime.set(System.currentTimeMillis());
    }
    
    /**
     * フォールバック付きキャッシュ操作
     */
    public Optional<ProcessingStats> getCachedStats(String key) {
        if (!isHealthy()) {
            logger.warn("Redis利用不可のため、キャッシュ取得をスキップ");
            return Optional.empty(); // フォールバック：空の結果
        }
        
        try (Jedis jedis = jedisPool.getResource()) {
            String jsonData = jedis.get(key);
            if (jsonData != null) {
                ProcessingStats stats = objectMapper.readValue(jsonData, ProcessingStats.class);
                return Optional.of(stats);
            }
        } catch (Exception e) {
            logger.error("キャッシュ取得エラー、フォールバック実行", e);
            incrementFailureCount();
        }
        
        return Optional.empty(); // フォールバック戦略
    }
    
    /**
     * 優雅な劣化でのキャッシュ操作
     */
    public void cacheWithGracefulDegradation(String key, Object data) {
        if (!isHealthy()) {
            logger.warn("Redis利用不可のため、キャッシュ操作をスキップして処理を継続");
            return; // 処理は継続、キャッシュのみスキップ
        }
        
        try (Jedis jedis = jedisPool.getResource()) {
            String jsonData = objectMapper.writeValueAsString(data);
            jedis.setex(key, 3600, jsonData);
            consecutiveFailures.set(0); // 成功時はリセット
        } catch (Exception e) {
            logger.error("キャッシュ操作失敗、処理は継続", e);
            incrementFailureCount();
            // エラーでも処理は継続（キャッシュは必須でないため）
        }
    }
}
```

### エラー分類と対処法

#### 🔌 **接続エラー**
```java
/**
 * 接続関連エラーの処理とリトライロジック
 */
public class ConnectionErrorHandler {
    
    /**
     * 指数バックオフによるリトライ実装
     */
    @Retryable(value = {JedisConnectionException.class}, 
               maxAttempts = 3, 
               backoff = @Backoff(delay = 1000, multiplier = 2))
    public void connectWithRetry() {
        try (Jedis jedis = jedisPool.getResource()) {
            jedis.ping(); // 接続テスト
        } catch (JedisConnectionException e) {
            logger.warn("Redis接続失敗、リトライします: {}", e.getMessage());
            throw e; // リトライトリガー
        }
    }
    
    /**
     * リトライ限界到達時の処理
     */
    @Recover
    public void handleConnectionFailure(JedisConnectionException e) {
        logger.error("Redis接続の最終リトライに失敗、サーキットブレーカーを開きます", e);
        consecutiveFailures.set(FAILURE_THRESHOLD);
        
        // アラート送信またはフェイルオーバー処理
        sendAlert("Redis接続不可", e.getMessage());
    }
}
```

#### 📊 **データシリアライゼーションエラー**
```java
/**
 * JSON変換エラーの処理
 */
public class SerializationErrorHandler {
    
    public void safeCacheOperation(String key, Object data) {
        try {
            String jsonData = objectMapper.writeValueAsString(data);
            
            // データサイズ検証（Redisの制限値チェック）
            if (jsonData.length() > MAX_VALUE_SIZE) {
                logger.warn("データサイズが上限を超過、キャッシュをスキップ: {} bytes", jsonData.length());
                return;
            }
            
            try (Jedis jedis = jedisPool.getResource()) {
                jedis.setex(key, 3600, jsonData);
            }
            
        } catch (JsonProcessingException e) {
            logger.error("JSON変換エラー、オブジェクト: {}", data.getClass().getSimpleName(), e);
            // フォールバック：文字列表現でのキャッシュ
            cacheAsString(key, data.toString());
        }
    }
    
    private void cacheAsString(String key, String stringData) {
        try (Jedis jedis = jedisPool.getResource()) {
            jedis.setex(key + ":fallback", 1800, stringData); // 30分の短期キャッシュ
            logger.info("フォールバックキャッシュを実行: {}", key);
        } catch (Exception e) {
            logger.error("フォールバックキャッシュも失敗", e);
        }
    }
}
```

## 🧪 テスト戦略

### モックを使ったRedis操作のテスト

```java
/**
 * Redis操作の包括的なユニットテスト
 * 実際のRedisなしでの全機能テスト
 */
@ExtendWith(MockitoExtension.class)
class RedisServiceTest {
    
    @Mock
    private JedisPool mockJedisPool;
    
    @Mock
    private Jedis mockJedis;
    
    @Mock
    private ObjectMapper mockObjectMapper;
    
    @InjectMocks
    private RedisService redisService;
    
    @BeforeEach
    void setUp() {
        // Jedisプールから接続を取得するモック設定
        when(mockJedisPool.getResource()).thenReturn(mockJedis);
    }
    
    @Test
    @DisplayName("処理統計の正常キャッシュ")
    void cacheProcessingStats_ValidStats_ShouldCacheSuccessfully() throws Exception {
        // ARRANGE
        ProcessingStats stats = TestDataBuilder.createProcessingStats()
                .withRecordCount(10)
                .withProcessingTime(1500L)
                .build();
        
        String expectedJson = "{\"recordCount\":10,\"processingTime\":1500}";
        when(mockObjectMapper.writeValueAsString(stats)).thenReturn(expectedJson);
        
        // ACT
        redisService.cacheProcessingStats(stats);
        
        // ASSERT
        verify(mockJedis).setex(
                eq("processing:stats:" + stats.getProcessingId()),
                eq(3600),
                eq(expectedJson)
        );
        verify(mockJedis).close(); // リソースの適切なクリーンアップ確認
    }
    
    @Test
    @DisplayName("重複レコードの検出")
    void hasRecentlyProcessedRecords_WithDuplicates_ShouldReturnTrue() {
        // ARRANGE
        Set<String> hashes = Set.of("hash1", "hash2", "hash3");
        when(mockJedis.exists("processed:record:hash2")).thenReturn(true);
        
        // ACT
        boolean hasDuplicates = redisService.hasRecentlyProcessedRecords(hashes);
        
        // ASSERT
        assertThat(hasDuplicates).isTrue();
        verify(mockJedis, atLeastOnce()).exists(startsWith("processed:record:"));
    }
    
    @Test
    @DisplayName("Redis接続エラー時のフォールバック")
    void cacheProcessingStats_ConnectionError_ShouldHandleGracefully() throws Exception {
        // ARRANGE
        ProcessingStats stats = TestDataBuilder.createProcessingStats().build();
        when(mockObjectMapper.writeValueAsString(stats)).thenReturn("{}");
        when(mockJedis.setex(anyString(), anyInt(), anyString()))
                .thenThrow(new JedisConnectionException("接続失敗"));
        
        // ACT & ASSERT - 例外が適切にハンドルされることを確認
        assertDoesNotThrow(() -> redisService.cacheProcessingStats(stats));
        
        // ログ出力の確認
        // （実際の実装ではLogCaptor等を使用してログ内容を検証）
    }
    
    @Test
    @DisplayName("サーキットブレーカーの動作")
    void isHealthy_ConsecutiveFailures_ShouldOpenCircuit() {
        // ARRANGE - 連続失敗をシミュレート
        when(mockJedis.ping())
                .thenThrow(new JedisConnectionException("失敗1"))
                .thenThrow(new JedisConnectionException("失敗2"))
                .thenThrow(new JedisConnectionException("失敗3"));
        
        // ACT - 3回連続でヘルスチェック失敗
        redisService.isHealthy(); // 失敗1
        redisService.isHealthy(); // 失敗2
        redisService.isHealthy(); // 失敗3
        
        // ASSERT - 4回目はサーキットブレーカーにより即座にfalse
        boolean healthCheckResult = redisService.isHealthy();
        assertThat(healthCheckResult).isFalse();
        
        // ping()は3回のみ呼ばれていることを確認（4回目は呼ばれない）
        verify(mockJedis, times(3)).ping();
    }
}
```

### 統合テスト（TestContainers使用）

```java
/**
 * 実際のRedisコンテナを使用した統合テスト
 */
@Testcontainers
class RedisIntegrationTest {
    
    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379)
            .withCommand("redis-server", "--requirepass", "testpassword");
    
    private RedisService redisService;
    private JedisPool jedisPool;
    
    @BeforeEach
    void setUp() {
        // TestContainerからの接続情報取得
        String redisHost = redis.getHost();
        Integer redisPort = redis.getMappedPort(6379);
        
        // 統合テスト用のJedisプール作成
        JedisPoolConfig config = new JedisPoolConfig();
        config.setMaxTotal(5);
        jedisPool = new JedisPool(config, redisHost, redisPort, 2000, "testpassword");
        
        //実際のObjectMapperを使用
        redisService = new RedisService(jedisPool, new ObjectMapper());
    }
    
    @AfterEach
    void tearDown() {
        if (jedisPool != null) {
            jedisPool.close();
        }
    }
    
    @Test
    @DisplayName("エンドツーエンド重複検出テスト")
    void endToEndDuplicationDetection_ShouldWorkCorrectly() {
        // ARRANGE
        Set<String> firstBatch = Set.of("hash1", "hash2", "hash3");
        Set<String> secondBatch = Set.of("hash2", "hash4", "hash5"); // hash2は重複
        
        // ACT & ASSERT
        // 最初のバッチ処理
        assertThat(redisService.hasRecentlyProcessedRecords(firstBatch)).isFalse();
        redisService.markRecordsAsProcessed(firstBatch);
        
        // 2回目のバッチ処理（重複検出）
        assertThat(redisService.hasRecentlyProcessedRecords(secondBatch)).isTrue();
        
        // 新しいハッシュのみの処理
        Set<String> newHashes = Set.of("hash4", "hash5");
        redisService.markRecordsAsProcessed(newHashes);
        
        // 検証：全てのハッシュが処理済み
        Set<String> allHashes = Set.of("hash1", "hash2", "hash3", "hash4", "hash5");
        assertThat(redisService.hasRecentlyProcessedRecords(allHashes)).isTrue();
    }
    
    @Test
    @DisplayName("TTL満了による自動削除テスト")
    void ttlExpiration_ShouldAutomaticallyRemoveKeys() throws InterruptedException {
        // ARRANGE
        ProcessingStats stats = TestDataBuilder.createProcessingStats().build();
        
        // ACT
        redisService.cacheProcessingStats(stats);
        
        // ASSERT - キャッシュ直後は存在
        Optional<ProcessingStats> cached = redisService.getCachedStats(stats.getProcessingId());
        assertThat(cached).isPresent();
        
        // TTLを短縮してテスト実行（実際の実装では専用のテストメソッドを用意）
        try (Jedis jedis = jedisPool.getResource()) {
            jedis.expire("processing:stats:" + stats.getProcessingId(), 1); // 1秒に短縮
        }
        
        // 2秒待機してTTL満了を確認
        Thread.sleep(2000);
        
        Optional<ProcessingStats> expiredCache = redisService.getCachedStats(stats.getProcessingId());
        assertThat(expiredCache).isEmpty();
    }
}
```

## 🚀 本番環境デプロイ

### Amazon ElastiCacheセットアップ

#### 1. ElastiCacheクラスター作成

```bash
# AWS CLI による ElastiCache Redis クラスター作成
aws elasticache create-cache-cluster \
    --cache-cluster-id "kinesis-lambda-redis" \
    --engine "redis" \
    --engine-version "7.0" \
    --cache-node-type "cache.t3.micro" \
    --num-cache-nodes 1 \
    --security-group-ids "sg-redis-access" \
    --subnet-group-name "lambda-subnet-group" \
    --tags Key=Environment,Value=Production Key=Application,Value=KinesisProcessor
```

#### 2. セキュリティグループ設定

```json
{
  "GroupId": "sg-redis-access",
  "GroupName": "kinesis-lambda-redis-access",
  "Description": "Lambda関数からElastiCacheへのアクセス許可",
  "IpPermissions": [
    {
      "IpProtocol": "tcp",
      "FromPort": 6379,
      "ToPort": 6379,
      "UserIdGroupPairs": [
        {
          "GroupId": "sg-lambda-function",
          "Description": "Lambda関数からのRedisアクセス"
        }
      ]
    }
  ]
}
```

#### 3. Lambda VPC設定

```yaml
# SAM template.yaml での VPC 設定例
Resources:
  KinesisProcessorFunction:
    Type: AWS::Serverless::Function
    Properties:
      VpcConfig:
        SecurityGroupIds:
          - !Ref LambdaSecurityGroup
        SubnetIds:
          - !Ref PrivateSubnet1
          - !Ref PrivateSubnet2
      Environment:
        Variables:
          REDIS_HOST: !GetAtt ElastiCacheCluster.RedisEndpoint.Address
          REDIS_PORT: !GetAtt ElastiCacheCluster.RedisEndpoint.Port
          REDIS_USE_SSL: "true"  # 本番環境では暗号化推奨
```

### 本番環境設定のベストプラクティス

#### 🔐 **セキュリティ設定**
```java
/**
 * 本番環境向けRedis接続設定
 */
@Configuration
public class ProductionRedisConfig {
    
    @Bean
    @Profile("production")
    public JedisPool createSecureJedisPool() {
        JedisPoolConfig poolConfig = createOptimizedPoolConfig();
        
        String host = System.getenv("REDIS_HOST");
        int port = Integer.parseInt(System.getenv("REDIS_PORT"));
        String password = System.getenv("REDIS_PASSWORD");
        
        // SSL/TLS設定（本番環境必須）
        SSLSocketFactory sslSocketFactory = createSSLSocketFactory();
        SSLParameters sslParameters = new SSLParameters();
        sslParameters.setEndpointIdentificationAlgorithm("HTTPS");
        
        return new JedisPool(
                poolConfig, 
                host, 
                port,
                2000,           // 接続タイムアウト
                password,       // 認証パスワード
                0,              // データベース番号
                null,           // クライアント名
                true,           // SSL使用
                sslSocketFactory,
                sslParameters,
                null            // ホスト名検証用
        );
    }
    
    private JedisPoolConfig createOptimizedPoolConfig() {
        JedisPoolConfig config = new JedisPoolConfig();
        
        // 本番環境向け接続プール最適化
        config.setMaxTotal(50);                    // 同時実行Lambda数に応じて調整
        config.setMaxIdle(20);
        config.setMinIdle(5);
        config.setTestOnBorrow(true);
        config.setTestOnReturn(true);
        config.setTestWhileIdle(true);
        config.setMaxWait(Duration.ofMillis(1000)); // 1秒タイムアウト（本番では短縮）
        
        return config;
    }
}
```

#### 📊 **監視設定**
```java
/**
 * 本番環境向けメトリクス収集
 */
@Component
public class RedisMetricsCollector {
    
    private final MeterRegistry meterRegistry;
    private final JedisPool jedisPool;
    
    // Micrometer カウンターとタイマー
    private final Counter cacheHitCounter;
    private final Counter cacheMissCounter;
    private final Timer cacheOperationTimer;
    
    public RedisMetricsCollector(MeterRegistry meterRegistry, JedisPool jedisPool) {
        this.meterRegistry = meterRegistry;
        this.jedisPool = jedisPool;
        
        // CloudWatch向けメトリクス初期化
        this.cacheHitCounter = Counter.builder("redis.cache.hits")
                .description("Redis キャッシュヒット数")
                .register(meterRegistry);
                
        this.cacheMissCounter = Counter.builder("redis.cache.misses")
                .description("Redis キャッシュミス数")
                .register(meterRegistry);
                
        this.cacheOperationTimer = Timer.builder("redis.operation.duration")
                .description("Redis操作実行時間")
                .register(meterRegistry);
    }
    
    /**
     * メトリクス収集付きキャッシュ操作
     */
    public Optional<String> getWithMetrics(String key) {
        return Timer.Sample.start(meterRegistry)
                .stop(cacheOperationTimer)
                .recordCallable(() -> {
                    try (Jedis jedis = jedisPool.getResource()) {
                        String value = jedis.get(key);
                        if (value != null) {
                            cacheHitCounter.increment();
                            return Optional.of(value);
                        } else {
                            cacheMissCounter.increment();
                            return Optional.empty();
                        }
                    }
                });
    }
    
    /**
     * 接続プール状態のゲージメトリクス
     */
    @EventListener
    @Scheduled(fixedRate = 30000) // 30秒間隔
    public void recordPoolMetrics() {
        Gauge.builder("redis.pool.active")
                .description("アクティブ接続数")
                .register(meterRegistry, jedisPool, JedisPool::getNumActive);
                
        Gauge.builder("redis.pool.idle")
                .description("アイドル接続数")
                .register(meterRegistry, jedisPool, JedisPool::getNumIdle);
                
        Gauge.builder("redis.pool.waiters")
                .description("接続待機中スレッド数")
                .register(meterRegistry, jedisPool, JedisPool::getNumWaiters);
    }
}
```

## 📊 監視と最適化

### CloudWatch統合

```java
/**
 * CloudWatchへのカスタムメトリクス送信
 */
@Service
public class CloudWatchMetricsService {
    
    private final AmazonCloudWatch cloudWatchClient;
    
    /**
     * Redis操作メトリクスをCloudWatchに送信
     */
    public void publishRedisMetrics(String operation, double value, String unit) {
        MetricDatum metricDatum = MetricDatum.builder()
                .metricName("Redis" + operation)
                .value(value)
                .unit(StandardUnit.fromValue(unit))
                .timestamp(Instant.now())
                .dimensions(
                        Dimension.builder()
                                .name("FunctionName")
                                .value(System.getenv("AWS_LAMBDA_FUNCTION_NAME"))
                                .build(),
                        Dimension.builder()
                                .name("Environment")
                                .value(System.getenv("ENVIRONMENT"))
                                .build()
                )
                .build();
        
        PutMetricDataRequest request = PutMetricDataRequest.builder()
                .namespace("AWS/Lambda/CustomMetrics")
                .metricData(metricDatum)
                .build();
        
        cloudWatchClient.putMetricData(request);
    }
    
    /**
     * パフォーマンス統計の自動送信
     */
    @EventListener
    public void onProcessingComplete(ProcessingCompleteEvent event) {
        // 処理時間メトリクス
        publishRedisMetrics("ProcessingDuration", 
                           event.getDurationMs(), 
                           "Milliseconds");
        
        // スループットメトリクス
        publishRedisMetrics("RecordThroughput", 
                           event.getRecordCount() / (event.getDurationMs() / 1000.0), 
                           "Count/Second");
        
        // キャッシュヒット率
        publishRedisMetrics("CacheHitRate", 
                           event.getCacheHitRate() * 100, 
                           "Percent");
    }
}
```

### パフォーマンスチューニング

#### 🚀 **接続プール最適化**
```java
/**
 * Lambda同時実行数に基づいた動的プール設定
 */
@Configuration
public class DynamicPoolConfiguration {
    
    @Bean
    @ConditionalOnProperty(name = "redis.pool.auto-optimize", havingValue = "true")
    public JedisPool createOptimizedPool() {
        JedisPoolConfig config = new JedisPoolConfig();
        
        // Lambda Reserved Concurrency設定を取得
        int reservedConcurrency = Integer.parseInt(
                System.getenv().getOrDefault("LAMBDA_RESERVED_CONCURRENCY", "100")
        );
        
        // 同時実行数に基づいたプール設定
        config.setMaxTotal(reservedConcurrency + 10);        // 余裕を持った設定
        config.setMaxIdle(reservedConcurrency / 2);          // アイドル接続の適切な維持
        config.setMinIdle(Math.min(5, reservedConcurrency / 10)); // 最小接続数
        
        // タイムアウト設定の最適化
        config.setMaxWait(Duration.ofMillis(500));           // 高負荷時の迅速な失敗
        config.setTestOnBorrow(false);                       // パフォーマンス重視で無効化
        config.setTestWhileIdle(true);                       // 定期的なヘルスチェック
        
        logger.info("Redis接続プール設定: 最大接続={}, 最大アイドル={}, 最小アイドル={}", 
                   config.getMaxTotal(), config.getMaxIdle(), config.getMinIdle());
        
        return createJedisPool(config);
    }
}
```

#### 📈 **キャッシュ効率最適化**
```java
/**
 * キャッシュ戦略の動的調整
 */
@Component
public class AdaptiveCacheStrategy {
    
    private final AtomicLong cacheHits = new AtomicLong(0);
    private final AtomicLong cacheMisses = new AtomicLong(0);
    private volatile int currentTtl = 3600; // 初期TTL: 1時間
    
    /**
     * ヒット率に基づくTTL動的調整
     */
    @Scheduled(fixedRate = 300000) // 5分間隔
    public void optimizeTtl() {
        long hits = cacheHits.get();
        long misses = cacheMisses.get();
        
        if (hits + misses > 100) { // 十分なサンプルサイズ
            double hitRate = (double) hits / (hits + misses);
            
            if (hitRate > 0.8) {
                // 高ヒット率：TTLを延長
                currentTtl = Math.min(currentTtl * 2, 86400); // 最大24時間
                logger.info("キャッシュヒット率{}%、TTLを{}秒に延長", hitRate * 100, currentTtl);
            } else if (hitRate < 0.3) {
                // 低ヒット率：TTLを短縮
                currentTtl = Math.max(currentTtl / 2, 300); // 最小5分
                logger.info("キャッシュヒット率{}%、TTLを{}秒に短縮", hitRate * 100, currentTtl);
            }
            
            // カウンターリセット
            cacheHits.set(0);
            cacheMisses.set(0);
        }
    }
    
    /**
     * 動的TTL使用のキャッシュ操作
     */
    public void cacheWithOptimizedTtl(String key, String value) {
        try (Jedis jedis = jedisPool.getResource()) {
            jedis.setex(key, currentTtl, value);
        }
    }
}
```

## 🔧 設定とベストプラクティス

### 環境別設定管理

```yaml
# application-production.yml
redis:
  pool:
    max-total: 50
    max-idle: 20
    min-idle: 5
    test-on-borrow: true
    max-wait: PT1S
  ssl:
    enabled: true
    verify-peer: true
  password: ${REDIS_PASSWORD}
  timeout:
    connect: PT2S
    read: PT1S

# application-development.yml  
redis:
  pool:
    max-total: 5
    max-idle: 2
    min-idle: 1
    test-on-borrow: false
    max-wait: PT5S
  ssl:
    enabled: false
  timeout:
    connect: PT5S
    read: PT3S
```

### セキュリティベストプラクティス

```java
/**
 * セキュアなRedis接続実装
 */
@Configuration
public class SecureRedisConfiguration {
    
    /**
     * 暗号化された接続設定
     */
    @Bean
    public JedisPool secureJedisPool() {
        // SSL証明書検証設定
        System.setProperty("javax.net.ssl.trustStore", "/path/to/truststore.jks");
        System.setProperty("javax.net.ssl.trustStorePassword", "password");
        
        JedisPoolConfig config = new JedisPoolConfig();
        configurePool(config);
        
        // 暗号化接続の強制
        return new JedisPool(
                config,
                System.getenv("REDIS_HOST"),
                Integer.parseInt(System.getenv("REDIS_PORT")),
                2000,
                System.getenv("REDIS_PASSWORD"),
                0,
                null,
                true, // SSL必須
                createSSLSocketFactory(),
                createSSLParameters(),
                null
        );
    }
    
    private SSLParameters createSSLParameters() {
        SSLParameters sslParams = new SSLParameters();
        sslParams.setEndpointIdentificationAlgorithm("HTTPS");
        sslParams.setProtocols(new String[]{"TLSv1.2", "TLSv1.3"});
        return sslParams;
    }
}
```

### 災害復旧とバックアップ

```java
/**
 * Redis障害時のデータ復旧戦略
 */
@Service
public class RedisFailoverService {
    
    private final List<JedisPool> redisClusters;
    
    /**
     * マルチAZ フェイルオーバー
     */
    public Optional<String> getWithFailover(String key) {
        for (JedisPool pool : redisClusters) {
            try (Jedis jedis = pool.getResource()) {
                String value = jedis.get(key);
                if (value != null) {
                    return Optional.of(value);
                }
            } catch (Exception e) {
                logger.warn("Redisクラスター{}への接続失敗、次のクラスターを試行", 
                           pool.toString(), e);
                continue; // 次のクラスターを試行
            }
        }
        
        logger.error("全てのRedisクラスターに接続できませんでした");
        return Optional.empty();
    }
    
    /**
     * S3へのキャッシュバックアップ
     */
    @Scheduled(cron = "0 0 2 * * ?") // 毎日午前2時
    public void backupCacheToS3() {
        try (Jedis jedis = primaryRedisPool.getResource()) {
            Set<String> keys = jedis.keys("processing:*");
            
            Map<String, String> backupData = new HashMap<>();
            for (String key : keys) {
                String value = jedis.get(key);
                if (value != null) {
                    backupData.put(key, value);
                }
            }
            
            // S3への JSON バックアップ
            String backupJson = objectMapper.writeValueAsString(backupData);
            String backupKey = String.format("redis-backup/%s/cache-backup.json", 
                                            LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE));
            
            s3Client.putObject(PutObjectRequest.builder()
                    .bucket(backupBucket)
                    .key(backupKey)
                    .build(), 
                    RequestBody.fromString(backupJson));
            
            logger.info("Redisキャッシュバックアップ完了: {} キー、バックアップ先: {}", 
                       keys.size(), backupKey);
        }
    }
}
```

このガイドでは、Java Lambda関数でのRedis/ElastiCache統合について、基本的なセットアップから本番環境での高度な運用まで、包括的に説明しました。これらの実装により、高性能で信頼性の高いサーバーレスデータ処理システムを構築できます。

重要なポイント：
- **接続プールの適切な設定**によるパフォーマンス最適化
- **サーキットブレーカーパターン**による障害時の回復力
- **包括的なテスト戦略**による品質保証
- **セキュリティベストプラクティス**による本番環境対応

これらの実装により、エンタープライズレベルのRedis統合を実現し、Lambda関数の処理能力を大幅に向上させることができます。