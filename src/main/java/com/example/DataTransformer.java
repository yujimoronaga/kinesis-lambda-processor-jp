package com.example;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Kinesisデータの変換を担当するサービスクラス
 * 
 * このクラスはテストを容易にするためLambdaハンドラーから分離されています。
 * AWSサービスへの依存関係を持たない純粋なビジネスロジックを含みます。
 */
public class DataTransformer {
    
    private static final Logger logger = LoggerFactory.getLogger(DataTransformer.class);
    private final ObjectMapper objectMapper;
    
    public DataTransformer() {
        this.objectMapper = new ObjectMapper();
    }
    
    // テスト用の依存性注入コンストラクタ
    public DataTransformer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }
    
    /**
     * 以下の処理でbase64エンコードされたJSONレコードのリストを変換：
     * 1. base64データのデコード
     * 2. JSONの解析
     * 3. 行番号の追加（1から開始）
     * 4. 処理タイムスタンプの追加
     * 
     * @param base64Records base64エンコードされたJSON文字列のリスト
     * @return 変換されたデータマップのリスト
     */
    public List<Map<String, Object>> transformRecords(List<String> base64Records) {
        List<Map<String, Object>> transformedData = new ArrayList<>();
        int rowNumber = 1;
        
        for (String base64Record : base64Records) {
            try {
                // base64エンコードされたデータをデコード
                String jsonData = new String(Base64.getDecoder().decode(base64Record), 
                        StandardCharsets.UTF_8);
                
                logger.debug("レコードを処理中: {}", jsonData);
                
                // JSONデータを解析
                @SuppressWarnings("unchecked")
                Map<String, Object> recordData = objectMapper.readValue(jsonData, Map.class);
                
                // 変換: 行番号とタイムスタンプを追加
                recordData.put("row_number", rowNumber++);
                recordData.put("processed_at", LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
                
                transformedData.add(recordData);
                
            } catch (Exception e) {
                logger.error("個別レコードの処理エラー: {}", base64Record, e);
                // 完全に失敗する代わりに他のレコードの処理を続行
            }
        }
        
        return transformedData;
    }
    
    /**
     * データマップのリストをCSV形式に変換
     * 
     * CSVヘッダーは最初のレコードのキーから取得されます。
     * すべてのレコードは同じ構造を持つと仮定されます。
     * 
     * @param data 変換するデータマップのリスト
     * @return 文字列としてのCSVコンテンツ
     * @throws Exception CSV生成が失敗した場合
     */
    public String convertToCsv(List<Map<String, Object>> data) throws Exception {
        if (data == null || data.isEmpty()) {
            return "";
        }
        
        StringWriter stringWriter = new StringWriter();
        
        // 最初のレコードからヘッダーを取得
        Map<String, Object> firstRecord = data.get(0);
        String[] headers = firstRecord.keySet().toArray(new String[0]);
        
        try (CSVPrinter csvPrinter = new CSVPrinter(stringWriter, 
                CSVFormat.DEFAULT.withHeader(headers))) {
            
            for (Map<String, Object> record : data) {
                Object[] values = new Object[headers.length];
                for (int i = 0; i < headers.length; i++) {
                    values[i] = record.get(headers[i]);
                }
                csvPrinter.printRecord(values);
            }
        }
        
        return stringWriter.toString();
    }
    
    /**
     * 処理済みデータを格納するためのタイムスタンプ付きS3キーを生成
     * 
     * 形式: processed-data/YYYY/MM/DD/HH-mm-ss/kinesis-data.csv
     * 
     * @return S3キー文字列
     */
    public String generateS3Key() {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy/MM/dd/HH-mm-ss"));
        return String.format("processed-data/%s/kinesis-data.csv", timestamp);
    }
}