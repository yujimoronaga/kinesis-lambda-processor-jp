package com.example;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Unit tests for DataTransformer class.
 * 
 * These tests demonstrate different types of unit testing:
 * 1. Testing with real objects (no mocks)
 * 2. Testing with mocked dependencies 
 * 3. Testing error scenarios
 * 4. Testing edge cases
 * 
 * Key testing concepts explained:
 * - @ExtendWith(MockitoExtension.class): Enables Mockito annotations
 * - @Mock: Creates mock objects automatically
 * - @DisplayName: Provides readable test names
 * - AssertJ: Fluent assertion library (assertThat)
 * - Base64 encoding: Required because Kinesis data comes base64-encoded
 */
@ExtendWith(MockitoExtension.class)
class DataTransformerTest {

    @Mock
    private ObjectMapper mockObjectMapper;

    private DataTransformer dataTransformer;

    @BeforeEach
    void setUp() {
        // Create fresh instance before each test
        dataTransformer = new DataTransformer();
    }

    @Test
    @DisplayName("Should transform single record and add row number and timestamp")
    void transformRecords_SingleRecord_AddsRowNumberAndTimestamp() throws Exception {
        // ARRANGE: Set up test data
        Map<String, Object> originalData = new HashMap<>();
        originalData.put("fruit", "apple");
        originalData.put("color", "red");
        
        // Convert to JSON and encode as base64 (simulating Kinesis data)
        ObjectMapper mapper = new ObjectMapper();
        String json = mapper.writeValueAsString(originalData);
        String base64Data = Base64.getEncoder().encodeToString(json.getBytes());
        
        List<String> base64Records = Arrays.asList(base64Data);

        // ACT: Execute the method under test
        List<Map<String, Object>> result = dataTransformer.transformRecords(base64Records);

        // ASSERT: Verify the results
        assertThat(result).hasSize(1);
        
        Map<String, Object> transformedRecord = result.get(0);
        assertThat(transformedRecord)
                .containsEntry("fruit", "apple")
                .containsEntry("color", "red")
                .containsEntry("row_number", 1)
                .containsKey("processed_at");
        
        // Verify timestamp format (ISO format)
        String timestamp = (String) transformedRecord.get("processed_at");
        assertThat(timestamp).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d+");
    }

    @Test
    @DisplayName("Should transform multiple records with sequential row numbers")
    void transformRecords_MultipleRecords_AddsSequentialRowNumbers() throws Exception {
        // ARRANGE: Create multiple test records
        ObjectMapper mapper = new ObjectMapper();
        
        Map<String, Object> record1 = Map.of("fruit", "apple", "color", "red");
        Map<String, Object> record2 = Map.of("fruit", "banana", "color", "yellow");
        Map<String, Object> record3 = Map.of("fruit", "grape", "color", "purple");
        
        String base64Record1 = Base64.getEncoder().encodeToString(mapper.writeValueAsString(record1).getBytes());
        String base64Record2 = Base64.getEncoder().encodeToString(mapper.writeValueAsString(record2).getBytes());
        String base64Record3 = Base64.getEncoder().encodeToString(mapper.writeValueAsString(record3).getBytes());
        
        List<String> base64Records = Arrays.asList(base64Record1, base64Record2, base64Record3);

        // ACT
        List<Map<String, Object>> result = dataTransformer.transformRecords(base64Records);

        // ASSERT
        assertThat(result).hasSize(3);
        
        // Verify row numbers are sequential
        assertThat(result.get(0)).containsEntry("row_number", 1);
        assertThat(result.get(1)).containsEntry("row_number", 2);
        assertThat(result.get(2)).containsEntry("row_number", 3);
        
        // Verify original data is preserved
        assertThat(result.get(0)).containsEntry("fruit", "apple");
        assertThat(result.get(1)).containsEntry("fruit", "banana");
        assertThat(result.get(2)).containsEntry("fruit", "grape");
    }

    @Test
    @DisplayName("Should handle empty list gracefully")
    void transformRecords_EmptyList_ReturnsEmptyList() {
        // ARRANGE
        List<String> emptyRecords = Arrays.asList();

        // ACT
        List<Map<String, Object>> result = dataTransformer.transformRecords(emptyRecords);

        // ASSERT
        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("Should skip invalid base64 data and continue processing valid records")
    void transformRecords_InvalidBase64_SkipsInvalidRecords() throws Exception {
        // ARRANGE: Mix of valid and invalid records
        ObjectMapper mapper = new ObjectMapper();
        Map<String, Object> validRecord = Map.of("fruit", "apple", "color", "red");
        String validBase64 = Base64.getEncoder().encodeToString(mapper.writeValueAsString(validRecord).getBytes());
        String invalidBase64 = "invalid-base64-data!@#";
        
        List<String> mixedRecords = Arrays.asList(validBase64, invalidBase64, validBase64);

        // ACT
        List<Map<String, Object>> result = dataTransformer.transformRecords(mixedRecords);

        // ASSERT: Should only process valid records
        assertThat(result).hasSize(2);
        assertThat(result.get(0)).containsEntry("row_number", 1);
        assertThat(result.get(1)).containsEntry("row_number", 2);
    }

    @Test
    @DisplayName("Should convert data to CSV with headers")
    void convertToCsv_ValidData_GeneratesCorrectCSV() throws Exception {
        // ARRANGE
        Map<String, Object> record1 = Map.of("fruit", "apple", "color", "red", "row_number", 1);
        Map<String, Object> record2 = Map.of("fruit", "banana", "color", "yellow", "row_number", 2);
        List<Map<String, Object>> data = Arrays.asList(record1, record2);

        // ACT
        String csvContent = dataTransformer.convertToCsv(data);

        // ASSERT
        assertThat(csvContent).isNotEmpty();
        
        // Verify CSV structure (headers + data rows)
        String[] lines = csvContent.split("\n");
        assertThat(lines).hasSizeGreaterThanOrEqualTo(3); // header + 2 data rows
        
        // Verify headers are present (order may vary due to HashMap)
        String headerLine = lines[0];
        assertThat(headerLine)
                .contains("fruit")
                .contains("color")
                .contains("row_number");
        
        // Verify data is present
        String fullContent = String.join(" ", lines);
        assertThat(fullContent)
                .contains("apple")
                .contains("banana")
                .contains("red")
                .contains("yellow");
    }

    @Test
    @DisplayName("Should return empty string for null or empty data")
    void convertToCsv_EmptyData_ReturnsEmptyString() throws Exception {
        // Test null data
        assertThat(dataTransformer.convertToCsv(null)).isEmpty();
        
        // Test empty list
        assertThat(dataTransformer.convertToCsv(Arrays.asList())).isEmpty();
    }

    @Test
    @DisplayName("Should generate S3 key with timestamp format")
    void generateS3Key_Always_ReturnsFormattedKey() {
        // ACT
        String s3Key = dataTransformer.generateS3Key();

        // ASSERT
        assertThat(s3Key)
                .startsWith("processed-data/")
                .endsWith("/kinesis-data.csv")
                .matches("processed-data/\\d{4}/\\d{2}/\\d{2}/\\d{2}-\\d{2}-\\d{2}/kinesis-data\\.csv");
    }

    @Test
    @DisplayName("Should handle JSON parsing errors gracefully when using mocked ObjectMapper")
    void transformRecords_JsonParsingError_SkipsInvalidJson() throws Exception {
        // ARRANGE: Create transformer with mocked ObjectMapper
        DataTransformer transformerWithMock = new DataTransformer(mockObjectMapper);
        
        String validBase64 = Base64.getEncoder().encodeToString("{\"fruit\":\"apple\"}".getBytes());
        List<String> records = Arrays.asList(validBase64);
        
        // Mock ObjectMapper to throw exception
        when(mockObjectMapper.readValue(any(String.class), eq(Map.class)))
                .thenThrow(new RuntimeException("JSON parsing failed"));

        // ACT
        List<Map<String, Object>> result = transformerWithMock.transformRecords(records);

        // ASSERT: Should return empty list due to parsing error
        assertThat(result).isEmpty();
    }
}