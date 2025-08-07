package com.example;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.KinesisEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Redis キャッシングと包括的ログを備えた拡張Lambda ハンドラー
 * 
 * このハンドラーは以下の機能でKinesisイベントを処理します：
 * 1. 重複検出と監視のためのRedisキャッシング
 * 2. 相関IDを使用した構造化ログ
 * 3. パフォーマンス監視と統計
 * 4. サーキットブレーカーパターンを使用したエラーハンドリング
 * 5. 外部依存関係のヘルスチェック
 */
public class KinesisLambdaHandler implements RequestHandler<KinesisEvent, String> {
    
    private static final Logger logger = LoggerFactory.getLogger(KinesisLambdaHandler.class);
    private final S3Client s3Client;
    private final DataTransformer dataTransformer;
    private final RedisService redisService;
    
    private static final String S3_BUCKET = System.getenv("S3_BUCKET");
    
    public KinesisLambdaHandler() {
        logger.info("Kinesis Lambda ハンドラーを初期化中");
        
        this.s3Client = S3Client.builder()
                .region(Region.US_EAST_1)
                .build();
        this.dataTransformer = new DataTransformer();
        this.redisService = new RedisService();
        
        // 起動時にヘルスチェックを実行
        performHealthChecks();
        
        logger.info("Kinesis Lambda ハンドラーが正常に初期化されました");
    }
    
    // テスト用の依存性注入コンストラクタ
    public KinesisLambdaHandler(S3Client s3Client, DataTransformer dataTransformer, RedisService redisService) {
        this.s3Client = s3Client;
        this.dataTransformer = dataTransformer;
        this.redisService = redisService;
        
        logger.info("Kinesis Lambda ハンドラーが注入された依存関係で初期化されました");
    }

    @Override
    public String handleRequest(KinesisEvent event, Context context) {
        // リクエスト追跡用の相関IDを生成
        String correlationId = UUID.randomUUID().toString();
        String processingId = "kinesis-" + System.currentTimeMillis() + "-" + correlationId.substring(0, 8);
        
        // 構造化ログのためのMDCをセットアップ
        MDC.put("correlationId", correlationId);
        MDC.put("processingId", processingId);
        MDC.put("requestId", context.getAwsRequestId());
        MDC.put("functionName", context.getFunctionName());
        
        long startTime = System.currentTimeMillis();
        int recordsReceived = event.getRecords().size();
        
        logger.info("Kinesisイベント処理を開始 - correlationId: {}, records: {}, requestId: {}", 
                   correlationId, recordsReceived, context.getAwsRequestId());
        
        try {
            // Kinesisレコードからbase64データを抽出
            List<String> base64Records = event.getRecords().stream()
                    .map(record -> record.getKinesis().getData())
                    .collect(Collectors.toList());
            
            logger.debug("Kinesisイベントから{}個のbase64レコードを抽出しました", base64Records.size());
            
            // Redisを使用して重複処理をチェック
            List<String> recordHashes = generateRecordHashes(base64Records);
            if (redisService.hasRecentlyProcessedRecords(recordHashes)) {
                logger.warn("最近処理されたレコードを検出 - 重複イベントの可能性があります");
                // 処理は継続するが問題をログに記録
            }
            
            // サービスを使用してデータを変換
            logger.info("{}個のレコードのデータ変換を開始", base64Records.size());
            List<Map<String, Object>> transformedData = dataTransformer.transformRecords(base64Records);
            int transformedCount = transformedData.size();
            
            logger.info("{}個中{}個のレコードを正常に変換しました", recordsReceived, transformedCount);
            
            // CSV形式に変換
            logger.debug("{}個のレコードをCSV形式に変換中", transformedCount);
            String csvContent = dataTransformer.convertToCsv(transformedData);
            
            // S3にアップロード
            logger.info("CSVコンテンツをS3にアップロード中 (サイズ: {} 文字)", csvContent.length());
            String s3Key = uploadToS3(csvContent, processingId);
            
            // 監視と重複検出のためRedisに結果をキャッシュ
            long processingTime = System.currentTimeMillis() - startTime;
            redisService.cacheProcessingStats(transformedCount, processingTime, s3Key);
            redisService.markRecordsAsProcessed(recordHashes);
            redisService.cacheTransformedData(transformedData, processingId);
            
            String result = String.format("%d/%d個のレコードを%dmsで正常に処理し、S3にアップロードしました: %s", 
                    transformedCount, recordsReceived, processingTime, s3Key);
            
            logger.info("Kinesisイベント処理が正常に完了 - " +
                       "processed: {}/{}, time: {}ms, s3Key: {}", 
                       transformedCount, recordsReceived, processingTime, s3Key);
            
            return result;
            
        } catch (Exception e) {
            long processingTime = System.currentTimeMillis() - startTime;
            logger.error("Kinesisイベント処理が{}ms後に失敗 - correlationId: {}, error: {}", 
                        processingTime, correlationId, e.getMessage(), e);
            
            // デバッグ用の追加コンテキストをログ出力
            logger.error("処理コンテキスト - records: {}, functionName: {}, remainingTime: {}ms", 
                        recordsReceived, context.getFunctionName(), context.getRemainingTimeInMillis());
            
            throw new RuntimeException("Kinesisレコードの処理に失敗しました: " + e.getMessage(), e);
        } finally {
            // MDCをクリーンアップ
            MDC.clear();
        }
    }
    
    /**
     * 拡張ログとエラーハンドリングを使用してCSVコンテンツをS3にアップロード
     */
    private String uploadToS3(String csvContent, String processingId) {
        String s3Key = dataTransformer.generateS3Key();
        
        logger.debug("S3アップロードを準備中 - bucket: {}, key: {}, contentLength: {}", 
                    S3_BUCKET, s3Key, csvContent.length());
        
        try {
            PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                    .bucket(S3_BUCKET)
                    .key(s3Key)
                    .contentType("text/csv")
                    .metadata(Map.of(
                        "processing-id", processingId,
                        "content-length", String.valueOf(csvContent.length()),
                        "timestamp", String.valueOf(System.currentTimeMillis())
                    ))
                    .build();
            
            long uploadStart = System.currentTimeMillis();
            s3Client.putObject(putObjectRequest, RequestBody.fromString(csvContent));
            long uploadTime = System.currentTimeMillis() - uploadStart;
            
            logger.info("CSVを{}msでS3に正常にアップロードしました - s3://{}/{}", 
                       uploadTime, S3_BUCKET, s3Key);
            
            return s3Key;
            
        } catch (Exception e) {
            logger.error("CSVのS3アップロードに失敗 - bucket: {}, key: {}, error: {}", 
                        S3_BUCKET, s3Key, e.getMessage(), e);
            throw new RuntimeException("S3アップロードに失敗しました: " + e.getMessage(), e);
        }
    }
    
    /**
     * レコード重複検出用のSHA-256ハッシュを生成
     */
    private List<String> generateRecordHashes(List<String> base64Records) {
        logger.debug("{}個のレコード用にハッシュを生成中", base64Records.size());
        
        return base64Records.stream()
                .map(this::generateSha256Hash)
                .collect(Collectors.toList());
    }
    
    /**
     * 単一レコード用のSHA-256ハッシュを生成
     */
    private String generateSha256Hash(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes());
            StringBuilder hexString = new StringBuilder();
            
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) {
                    hexString.append('0');
                }
                hexString.append(hex);
            }
            
            return hexString.toString();
            
        } catch (NoSuchAlgorithmException e) {
            logger.error("SHA-256アルゴリズムが利用できません", e);
            // 基本的な重複検出のためhashCodeにフォールバック
            return String.valueOf(input.hashCode());
        }
    }
    
    /**
     * 初期化時に外部依存関係のヘルスチェックを実行
     */
    private void performHealthChecks() {
        logger.info("外部依存関係のヘルスチェックを実行中");
        
        // Redisヘルスチェック
        boolean redisHealthy = redisService.isHealthy();
        logger.info("Redisヘルスチェック: {}", redisHealthy ? "正常" : "異常");
        
        if (!redisHealthy) {
            logger.warn("Redisが正常でありません - キャッシング機能が制限される可能性があります");
        }
        
        // S3ヘルスチェック（基本的な接続性）
        try {
            // S3接続性を確認するための軽量な操作
            s3Client.headBucket(builder -> builder.bucket(S3_BUCKET));
            logger.info("S3ヘルスチェック: 正常");
        } catch (Exception e) {
            logger.error("S3ヘルスチェック: 異常 - {}", e.getMessage());
            // 一時的な問題の可能性があるため、S3の問題で起動を失敗させない
        }
        
        logger.info("ヘルスチェックが完了しました");
    }
}