package com.example;

import com.amazonaws.services.lambda.runtime.events.KinesisEvent;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * テストオブジェクト作成用のテストデータビルダーユーティリティクラス
 * 
 * このクラスはBuilderパターンに従って、テストデータ作成をより読みやすく
 * 保守しやすくします。ユニットテストに必要な様々なテストオブジェクトを
 * 作成するメソッドを提供します。
 * 
 * テストデータビルダー使用の利点：
 * 1. テストでのコード重複を減らす
 * 2. テストをより読みやすくする
 * 3. テストデータ作成の柔軟性を提供
 * 4. 複雑なオブジェクト作成ロジックをカプセル化
 */
public class TestDataBuilder {
    
    private static final ObjectMapper objectMapper = new ObjectMapper();
    
    /**
     * テスト用のシンプルな果物データレコードを作成
     * 
     * @param fruit 果物名
     * @param color 果物の色
     * @return 果物データを含むMap
     */
    public static Map<String, Object> createFruitRecord(String fruit, String color) {
        Map<String, Object> record = new HashMap<>();
        record.put("fruit", fruit);
        record.put("color", color);
        return record;
    }
    
    /**
     * データマップからbase64エンコードされたJSON文字列を作成
     * これはKinesisストリームからデータが送られる方法をシミュレートします。
     * 
     * @param data エンコードするデータ
     * @return Base64エンコードされたJSON文字列
     */
    public static String createBase64JsonRecord(Map<String, Object> data) {
        try {
            String json = objectMapper.writeValueAsString(data);
            return Base64.getEncoder().encodeToString(json.getBytes());
        } catch (Exception e) {
            throw new RuntimeException("base64レコードの作成に失敗しました", e);
        }
    }
    
    /**
     * 与えられたbase64データでKinesisイベントレコードを作成
     * 
     * @param base64Data base64エンコードされたデータ
     * @return KinesisEvent.KinesisEventRecord
     */
    public static KinesisEvent.KinesisEventRecord createKinesisEventRecord(String base64Data) {
        KinesisEvent.KinesisEventRecord record = new KinesisEvent.KinesisEventRecord();
        KinesisEvent.Record kinesisRecord = new KinesisEvent.Record();
        
        kinesisRecord.setData(base64Data);
        kinesisRecord.setSequenceNumber("12345");
        kinesisRecord.setPartitionKey("test-partition");
        
        record.setKinesis(kinesisRecord);
        record.setEventSource("aws:kinesis");
        record.setEventSourceARN("arn:aws:kinesis:us-east-1:123456789012:stream/test-stream");
        
        return record;
    }
    
    /**
     * 複数のレコードを持つ完全なKinesisイベントを作成
     * 
     * @param base64Records base64エンコードされたデータ文字列の配列
     * @return 完全なKinesisEvent
     */
    public static KinesisEvent createKinesisEvent(String... base64Records) {
        KinesisEvent event = new KinesisEvent();
        
        KinesisEvent.KinesisEventRecord[] records = Arrays.stream(base64Records)
                .map(TestDataBuilder::createKinesisEventRecord)
                .toArray(KinesisEvent.KinesisEventRecord[]::new);
        
        event.setRecords(Arrays.asList(records));
        return event;
    }
    
    /**
     * より複雑なテストシナリオ作成用のBuilderクラス
     */
    public static class KinesisEventBuilder {
        private final java.util.List<String> base64Records = new java.util.ArrayList<>();
        
        public KinesisEventBuilder withFruitRecord(String fruit, String color) {
            Map<String, Object> record = createFruitRecord(fruit, color);
            String base64Record = createBase64JsonRecord(record);
            base64Records.add(base64Record);
            return this;
        }
        
        public KinesisEventBuilder withCustomRecord(Map<String, Object> record) {
            String base64Record = createBase64JsonRecord(record);
            base64Records.add(base64Record);
            return this;
        }
        
        public KinesisEventBuilder withBase64Record(String base64Data) {
            base64Records.add(base64Data);
            return this;
        }
        
        public KinesisEvent build() {
            return createKinesisEvent(base64Records.toArray(new String[0]));
        }
    }
    
    /**
     * 新しいKinesisEventBuilderインスタンスを作成
     * 
     * 使用例：
     * KinesisEvent event = TestDataBuilder.kinesisEvent()
     *     .withFruitRecord("apple", "red")
     *     .withFruitRecord("banana", "yellow")
     *     .build();
     */
    public static KinesisEventBuilder kinesisEvent() {
        return new KinesisEventBuilder();
    }
    
    /**
     * Redisサービステスト用のテストデータを作成
     */
    public static class RedisTestDataBuilder {
        
        /**
         * 重複検出テスト用のレコードハッシュリストを作成
         */
        public static java.util.List<String> createRecordHashes(int count) {
            java.util.List<String> hashes = new java.util.ArrayList<>();
            for (int i = 1; i <= count; i++) {
                hashes.add("hash" + i);
            }
            return hashes;
        }
        
        /**
         * キャッシュテスト用の変換データを作成
         */
        public static java.util.List<Map<String, Object>> createTransformedData(int count) {
            java.util.List<Map<String, Object>> data = new java.util.ArrayList<>();
            for (int i = 1; i <= count; i++) {
                Map<String, Object> record = new HashMap<>();
                record.put("id", i);
                record.put("fruit", "fruit" + i);
                record.put("color", "color" + i);
                record.put("row_number", i);
                record.put("processed_at", "2023-12-01T10:30:00.000");
                data.add(record);
            }
            return data;
        }
        
        /**
         * テストシナリオ用の処理IDを作成
         */
        public static String createProcessingId() {
            return "kinesis-" + System.currentTimeMillis() + "-test123";
        }
        
        /**
         * テスト用の日付文字列を作成
         */
        public static String createTestDate() {
            return "2023-12-01";
        }
    }
    
    /**
     * Redisテストデータビルダーインスタンスを作成
     */
    public static RedisTestDataBuilder redisTestData() {
        return new RedisTestDataBuilder();
    }
}