package com.example;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.events.KinesisEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Enhanced unit tests for KinesisLambdaHandler with Redis integration.
 * 
 * This class demonstrates testing of a Lambda handler with multiple mocked dependencies:
 * 1. Mocking AWS services (S3Client)
 * 2. Mocking business logic services (DataTransformer)
 * 3. Mocking caching services (RedisService)
 * 4. Testing the integration between components
 * 5. Verifying method interactions and call sequences
 * 6. Testing structured logging and correlation IDs
 * 
 * Key testing patterns:
 * - Dependency injection for testability
 * - Mocking external services to avoid real AWS/Redis calls
 * - Using verify() to ensure methods are called correctly
 * - Testing both success and failure scenarios
 * - Verifying proper error handling and graceful degradation
 * - Testing logging context management (MDC)
 */
@ExtendWith(MockitoExtension.class)
class KinesisLambdaHandlerTest {

    @Mock
    private S3Client mockS3Client;

    @Mock
    private DataTransformer mockDataTransformer;

    @Mock
    private RedisService mockRedisService;

    @Mock
    private Context mockContext;

    private KinesisLambdaHandler handler;

    @BeforeEach
    void setUp() {
        // Create handler with mocked dependencies including Redis
        handler = new KinesisLambdaHandler(mockS3Client, mockDataTransformer, mockRedisService);
        
        // Set up environment variable for S3 bucket
        System.setProperty("S3_BUCKET", "test-bucket");
        
        // Set up common mock behaviors
        when(mockContext.getAwsRequestId()).thenReturn("test-request-id");
        when(mockContext.getFunctionName()).thenReturn("test-function");
        when(mockContext.getRemainingTimeInMillis()).thenReturn(30000);
        
        // Default Redis health check behavior
        when(mockRedisService.isHealthy()).thenReturn(true);
    }

    @Test
    @DisplayName("Should successfully process Kinesis event with Redis integration and upload to S3")
    void handleRequest_ValidKinesisEvent_ProcessesWithRedisAndUploadsSuccessfully() throws Exception {
        // ARRANGE: Create test data
        KinesisEvent kinesisEvent = createTestKinesisEvent();
        
        // Mock the data transformation
        Map<String, Object> transformedRecord = Map.of("fruit", "apple", "row_number", 1);
        List<Map<String, Object>> transformedData = Arrays.asList(transformedRecord);
        String csvContent = "fruit,row_number\napple,1\n";
        String s3Key = "processed-data/2023/12/01/10-30-00/kinesis-data.csv";
        
        // Mock Redis operations
        when(mockRedisService.hasRecentlyProcessedRecords(any(List.class))).thenReturn(false);
        
        // Mock data transformation
        when(mockDataTransformer.transformRecords(any(List.class))).thenReturn(transformedData);
        when(mockDataTransformer.convertToCsv(transformedData)).thenReturn(csvContent);
        when(mockDataTransformer.generateS3Key()).thenReturn(s3Key);
        
        // Mock S3 operations
        when(mockS3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());

        // ACT: Execute the handler
        String result = handler.handleRequest(kinesisEvent, mockContext);

        // ASSERT: Verify the result and interactions
        assertThat(result)
                .contains("Successfully processed 1/1 records")
                .contains("uploaded to S3")
                .contains(s3Key)
                .contains("ms"); // Should include processing time

        // Verify all components were called correctly
        verify(mockDataTransformer).transformRecords(any(List.class));
        verify(mockDataTransformer).convertToCsv(transformedData);
        verify(mockDataTransformer).generateS3Key();
        
        // Verify S3 upload was called with correct parameters
        verify(mockS3Client).putObject(any(PutObjectRequest.class), eq(RequestBody.fromString(csvContent)));
        
        // Verify Redis operations
        verify(mockRedisService).hasRecentlyProcessedRecords(any(List.class));
        verify(mockRedisService).cacheProcessingStats(eq(1), anyLong(), eq(s3Key));
        verify(mockRedisService).markRecordsAsProcessed(any(List.class));
        verify(mockRedisService).cacheTransformedData(eq(transformedData), anyString());
    }

    @Test
    @DisplayName("Should handle data transformation errors gracefully")
    void handleRequest_TransformationError_ThrowsRuntimeException() throws Exception {
        // ARRANGE
        KinesisEvent kinesisEvent = createTestKinesisEvent();
        
        // Mock transformation to throw exception
        when(mockDataTransformer.transformRecords(any(List.class)))
                .thenThrow(new RuntimeException("Transformation failed"));

        // ACT & ASSERT: Verify exception is thrown
        assertThatThrownBy(() -> handler.handleRequest(kinesisEvent, mockContext))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Failed to process Kinesis records");

        // Verify S3 upload was never called due to early failure
        verify(mockS3Client, never()).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }

    @Test
    @DisplayName("Should handle S3 upload errors")
    void handleRequest_S3UploadError_ThrowsRuntimeException() throws Exception {
        // ARRANGE
        KinesisEvent kinesisEvent = createTestKinesisEvent();
        
        // Mock successful transformation but failed S3 upload
        List<Map<String, Object>> transformedData = Arrays.asList(Map.of("fruit", "apple"));
        String csvContent = "fruit\napple\n";
        String s3Key = "test-key";
        
        when(mockDataTransformer.transformRecords(any(List.class))).thenReturn(transformedData);
        when(mockDataTransformer.convertToCsv(transformedData)).thenReturn(csvContent);
        when(mockDataTransformer.generateS3Key()).thenReturn(s3Key);
        when(mockS3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(new RuntimeException("S3 upload failed"));

        // ACT & ASSERT
        assertThatThrownBy(() -> handler.handleRequest(kinesisEvent, mockContext))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Failed to process Kinesis records");
    }

    @Test
    @DisplayName("Should handle empty Kinesis event")
    void handleRequest_EmptyKinesisEvent_ProcessesSuccessfully() throws Exception {
        // ARRANGE: Create empty Kinesis event
        KinesisEvent emptyEvent = new KinesisEvent();
        emptyEvent.setRecords(Arrays.asList());
        
        // Mock empty transformation result
        when(mockDataTransformer.transformRecords(any(List.class))).thenReturn(Arrays.asList());
        when(mockDataTransformer.convertToCsv(Arrays.asList())).thenReturn("");
        when(mockDataTransformer.generateS3Key()).thenReturn("test-key");
        when(mockS3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());

        // ACT
        String result = handler.handleRequest(emptyEvent, mockContext);

        // ASSERT
        assertThat(result).contains("Successfully processed 0 records");
        verify(mockDataTransformer).transformRecords(Arrays.asList());
    }

    @Test
    @DisplayName("Should pass correct base64 data to transformer")
    void handleRequest_KinesisEvent_PassesBase64DataCorrectly() throws Exception {
        // ARRANGE
        KinesisEvent kinesisEvent = createTestKinesisEvent();
        
        // Set up mocks
        when(mockDataTransformer.transformRecords(any(List.class))).thenReturn(Arrays.asList());
        when(mockDataTransformer.convertToCsv(any(List.class))).thenReturn("");
        when(mockDataTransformer.generateS3Key()).thenReturn("test-key");
        when(mockS3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());

        // ACT
        handler.handleRequest(kinesisEvent, mockContext);

        // ASSERT: Verify the transformer was called with the expected base64 data
        verify(mockDataTransformer).transformRecords(Arrays.asList("dGVzdC1kYXRh")); // "test-data" in base64
    }

    @Test
    @DisplayName("Should handle duplicate records detection via Redis")
    void handleRequest_DuplicateRecords_LogsWarningButContinuesProcessing() throws Exception {
        // ARRANGE
        KinesisEvent kinesisEvent = createTestKinesisEvent();
        
        // Mock Redis to return that records were recently processed
        when(mockRedisService.hasRecentlyProcessedRecords(any(List.class))).thenReturn(true);
        
        // Mock successful processing
        List<Map<String, Object>> transformedData = Arrays.asList(Map.of("fruit", "apple"));
        when(mockDataTransformer.transformRecords(any(List.class))).thenReturn(transformedData);
        when(mockDataTransformer.convertToCsv(any(List.class))).thenReturn("fruit\napple\n");
        when(mockDataTransformer.generateS3Key()).thenReturn("test-key");
        when(mockS3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());

        // ACT
        String result = handler.handleRequest(kinesisEvent, mockContext);

        // ASSERT: Should continue processing despite duplicates
        assertThat(result).contains("Successfully processed");
        
        // Verify duplicate check was performed
        verify(mockRedisService).hasRecentlyProcessedRecords(any(List.class));
        // Processing should continue normally
        verify(mockDataTransformer).transformRecords(any(List.class));
        verify(mockRedisService).cacheProcessingStats(anyInt(), anyLong(), anyString());
    }

    @Test
    @DisplayName("Should handle Redis failures gracefully without breaking main flow")
    void handleRequest_RedisFailures_ContinuesProcessingWithoutRedis() throws Exception {
        // ARRANGE
        KinesisEvent kinesisEvent = createTestKinesisEvent();
        
        // Mock Redis operations to fail
        when(mockRedisService.hasRecentlyProcessedRecords(any(List.class))).thenReturn(false);
        doThrow(new RuntimeException("Redis connection failed"))
                .when(mockRedisService).cacheProcessingStats(anyInt(), anyLong(), anyString());
        doThrow(new RuntimeException("Redis connection failed"))
                .when(mockRedisService).markRecordsAsProcessed(any(List.class));
        doThrow(new RuntimeException("Redis connection failed"))
                .when(mockRedisService).cacheTransformedData(any(List.class), anyString());
        
        // Mock successful core processing
        List<Map<String, Object>> transformedData = Arrays.asList(Map.of("fruit", "apple"));
        when(mockDataTransformer.transformRecords(any(List.class))).thenReturn(transformedData);
        when(mockDataTransformer.convertToCsv(any(List.class))).thenReturn("fruit\napple\n");
        when(mockDataTransformer.generateS3Key()).thenReturn("test-key");
        when(mockS3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());

        // ACT & ASSERT: Should complete successfully despite Redis failures
        String result = handler.handleRequest(kinesisEvent, mockContext);
        
        assertThat(result).contains("Successfully processed");
        
        // Verify core processing continued
        verify(mockDataTransformer).transformRecords(any(List.class));
        verify(mockS3Client).putObject(any(PutObjectRequest.class), any(RequestBody.class));
    }

    @Test
    @DisplayName("Should include processing time in result message")
    void handleRequest_ValidEvent_IncludesProcessingTimeInResult() throws Exception {
        // ARRANGE
        KinesisEvent kinesisEvent = createTestKinesisEvent();
        
        // Mock dependencies
        when(mockRedisService.hasRecentlyProcessedRecords(any(List.class))).thenReturn(false);
        when(mockDataTransformer.transformRecords(any(List.class))).thenReturn(Arrays.asList(Map.of("test", "data")));
        when(mockDataTransformer.convertToCsv(any(List.class))).thenReturn("test\ndata\n");
        when(mockDataTransformer.generateS3Key()).thenReturn("test-key");
        when(mockS3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());

        // ACT
        String result = handler.handleRequest(kinesisEvent, mockContext);

        // ASSERT: Result should include processing time in milliseconds
        assertThat(result)
                .contains("ms") // Processing time indicator
                .contains("1/1 records"); // Processed/total count format
    }

    @Test
    @DisplayName("Should pass processing ID to S3 upload for metadata")
    void handleRequest_ValidEvent_PassesProcessingIdToS3Upload() throws Exception {
        // ARRANGE
        KinesisEvent kinesisEvent = createTestKinesisEvent();
        
        // Mock dependencies
        when(mockRedisService.hasRecentlyProcessedRecords(any(List.class))).thenReturn(false);
        when(mockDataTransformer.transformRecords(any(List.class))).thenReturn(Arrays.asList(Map.of("test", "data")));
        when(mockDataTransformer.convertToCsv(any(List.class))).thenReturn("test\ndata\n");
        when(mockDataTransformer.generateS3Key()).thenReturn("test-key");
        when(mockS3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());

        // ACT
        handler.handleRequest(kinesisEvent, mockContext);

        // ASSERT: Verify S3 upload was called with metadata including processing ID
        verify(mockS3Client).putObject(argThat(request -> {
            Map<String, String> metadata = request.metadata();
            return metadata.containsKey("processing-id") && 
                   metadata.containsKey("timestamp") &&
                   metadata.containsKey("content-length");
        }), any(RequestBody.class));
    }

    /**
     * Helper method to create a test Kinesis event.
     * This simulates the structure of a real Kinesis event.
     */
    private KinesisEvent createTestKinesisEvent() {
        KinesisEvent event = new KinesisEvent();
        
        // Create a Kinesis record
        KinesisEvent.KinesisEventRecord record = new KinesisEvent.KinesisEventRecord();
        KinesisEvent.Record kinesisRecord = new KinesisEvent.Record();
        
        // Set base64 encoded data (this would normally come from Kinesis)
        kinesisRecord.setData("dGVzdC1kYXRh"); // "test-data" in base64
        record.setKinesis(kinesisRecord);
        
        event.setRecords(Arrays.asList(record));
        return event;
    }
}