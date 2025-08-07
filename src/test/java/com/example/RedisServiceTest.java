package com.example;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.exceptions.JedisConnectionException;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for RedisService class.
 * 
 * These tests demonstrate various unit testing concepts for Redis integration:
 * 1. Mocking Redis connections (JedisPool and Jedis)
 * 2. Testing caching operations
 * 3. Testing error handling and resilience
 * 4. Testing JSON serialization/deserialization
 * 5. Verifying method interactions with external services
 * 
 * Key Redis Testing Concepts:
 * - Redis operations should be mocked to avoid external dependencies
 * - Test both success and failure scenarios (connection issues, serialization errors)
 * - Verify that Redis failures don't break the main application flow
 * - Test TTL (Time To Live) settings for cache entries
 * - Verify proper resource management (connection closing)
 */
@ExtendWith(MockitoExtension.class)
class RedisServiceTest {

    @Mock
    private JedisPool mockJedisPool;

    @Mock
    private Jedis mockJedis;

    @Mock
    private ObjectMapper mockObjectMapper;

    private RedisService redisService;

    @BeforeEach
    void setUp() {
        // Create RedisService with mocked dependencies
        redisService = new RedisService(mockJedisPool, mockObjectMapper);
        
        // Set up default mock behavior for JedisPool to return our mock Jedis
        when(mockJedisPool.getResource()).thenReturn(mockJedis);
    }

    @AfterEach
    void tearDown() {
        // Verify that Jedis connections are properly closed after each test
        // This is important for connection pool management
        verify(mockJedis, atLeastOnce()).close();
    }

    @Test
    @DisplayName("Should cache processing statistics successfully")
    void cacheProcessingStats_ValidData_CachesSuccessfully() throws Exception {
        // ARRANGE: Set up test data
        int recordsProcessed = 5;
        long processingTimeMs = 1500L;
        String s3Key = "test-s3-key";
        
        // Mock ObjectMapper to return JSON
        String expectedJson = "{\"records_processed\":5,\"processing_time_ms\":1500}";
        when(mockObjectMapper.writeValueAsString(any(Map.class))).thenReturn(expectedJson);

        // ACT: Execute the method under test
        redisService.cacheProcessingStats(recordsProcessed, processingTimeMs, s3Key);

        // ASSERT: Verify Redis operations were called correctly
        // Verify main stats were cached with TTL
        verify(mockJedis).setex(contains("kinesis:processing:stats"), eq(3600), eq(expectedJson));
        
        // Verify daily counter was incremented
        verify(mockJedis).incrBy(contains("kinesis:daily:count"), eq(5L));
        verify(mockJedis).expire(contains("kinesis:daily:count"), eq(86400));
        
        // Verify ObjectMapper was used for serialization
        verify(mockObjectMapper).writeValueAsString(any(Map.class));
    }

    @Test
    @DisplayName("Should handle Redis connection failure gracefully when caching stats")
    void cacheProcessingStats_RedisConnectionFails_HandlesGracefully() throws Exception {
        // ARRANGE: Mock Redis connection to throw exception
        when(mockJedisPool.getResource()).thenThrow(new JedisConnectionException("Connection failed"));

        // ACT: Execute the method - should not throw exception
        assertThatCode(() -> {
            redisService.cacheProcessingStats(5, 1000L, "test-key");
        }).doesNotThrowAnyException();

        // ASSERT: Verify no Redis operations were attempted
        verify(mockJedis, never()).setex(anyString(), anyInt(), anyString());
        verify(mockJedis, never()).incrBy(anyString(), anyLong());
    }

    @Test
    @DisplayName("Should handle JSON serialization failure when caching stats")
    void cacheProcessingStats_JsonSerializationFails_HandlesGracefully() throws Exception {
        // ARRANGE: Mock ObjectMapper to throw exception
        when(mockObjectMapper.writeValueAsString(any())).thenThrow(new RuntimeException("JSON error"));

        // ACT & ASSERT: Should not throw exception
        assertThatCode(() -> {
            redisService.cacheProcessingStats(5, 1000L, "test-key");
        }).doesNotThrowAnyException();
        
        // Verify Redis setex was never called due to JSON error
        verify(mockJedis, never()).setex(anyString(), anyInt(), anyString());
    }

    @Test
    @DisplayName("Should detect recently processed records")
    void hasRecentlyProcessedRecords_RecordsExistInRedis_ReturnsTrue() {
        // ARRANGE: Set up test data
        List<String> recordHashes = Arrays.asList("hash1", "hash2", "hash3");
        
        // Mock Redis to return that hash2 exists
        when(mockJedis.exists("kinesis:processed:hash1")).thenReturn(false);
        when(mockJedis.exists("kinesis:processed:hash2")).thenReturn(true);
        when(mockJedis.exists("kinesis:processed:hash3")).thenReturn(false);

        // ACT
        boolean result = redisService.hasRecentlyProcessedRecords(recordHashes);

        // ASSERT
        assertThat(result).isTrue();
        
        // Verify all hashes were checked
        verify(mockJedis).exists("kinesis:processed:hash1");
        verify(mockJedis).exists("kinesis:processed:hash2");
        // Should stop checking after finding the first match for efficiency
    }

    @Test
    @DisplayName("Should return false when no recently processed records found")
    void hasRecentlyProcessedRecords_NoRecordsInRedis_ReturnsFalse() {
        // ARRANGE
        List<String> recordHashes = Arrays.asList("hash1", "hash2");
        
        // Mock Redis to return that no records exist
        when(mockJedis.exists(anyString())).thenReturn(false);

        // ACT
        boolean result = redisService.hasRecentlyProcessedRecords(recordHashes);

        // ASSERT
        assertThat(result).isFalse();
        verify(mockJedis, times(2)).exists(anyString());
    }

    @Test
    @DisplayName("Should handle empty record hash list")
    void hasRecentlyProcessedRecords_EmptyList_ReturnsFalse() {
        // ARRANGE
        List<String> emptyList = Arrays.asList();

        // ACT
        boolean result = redisService.hasRecentlyProcessedRecords(emptyList);

        // ASSERT
        assertThat(result).isFalse();
        // Should not make any Redis calls for empty list
        verify(mockJedis, never()).exists(anyString());
    }

    @Test
    @DisplayName("Should handle Redis connection failure when checking processed records")
    void hasRecentlyProcessedRecords_RedisConnectionFails_ReturnsFalse() {
        // ARRANGE
        List<String> recordHashes = Arrays.asList("hash1");
        when(mockJedisPool.getResource()).thenThrow(new JedisConnectionException("Connection failed"));

        // ACT
        boolean result = redisService.hasRecentlyProcessedRecords(recordHashes);

        // ASSERT: Should return false to allow processing rather than fail
        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Should mark records as processed with TTL")
    void markRecordsAsProcessed_ValidHashes_MarksWithTTL() {
        // ARRANGE
        List<String> recordHashes = Arrays.asList("hash1", "hash2");

        // ACT
        redisService.markRecordsAsProcessed(recordHashes);

        // ASSERT: Verify each hash was set with TTL
        verify(mockJedis).setex("kinesis:processed:hash1", 3600, "processed");
        verify(mockJedis).setex("kinesis:processed:hash2", 3600, "processed");
    }

    @Test
    @DisplayName("Should retrieve daily processing count")
    void getDailyProcessingCount_ValidDate_ReturnsCount() {
        // ARRANGE
        String testDate = "2023-12-01";
        when(mockJedis.get("kinesis:daily:count:2023-12-01")).thenReturn("150");

        // ACT
        long result = redisService.getDailyProcessingCount(testDate);

        // ASSERT
        assertThat(result).isEqualTo(150L);
        verify(mockJedis).get("kinesis:daily:count:2023-12-01");
    }

    @Test
    @DisplayName("Should return zero when no daily count exists")
    void getDailyProcessingCount_NoDataInRedis_ReturnsZero() {
        // ARRANGE
        String testDate = "2023-12-01";
        when(mockJedis.get(anyString())).thenReturn(null);

        // ACT
        long result = redisService.getDailyProcessingCount(testDate);

        // ASSERT
        assertThat(result).isEqualTo(0L);
    }

    @Test
    @DisplayName("Should handle invalid number format in daily count")
    void getDailyProcessingCount_InvalidNumberFormat_ReturnsZero() {
        // ARRANGE
        String testDate = "2023-12-01";
        when(mockJedis.get(anyString())).thenReturn("invalid-number");

        // ACT
        long result = redisService.getDailyProcessingCount(testDate);

        // ASSERT: Should return 0 instead of throwing exception
        assertThat(result).isEqualTo(0L);
    }

    @Test
    @DisplayName("Should cache transformed data successfully")
    void cacheTransformedData_ValidData_CachesWithShortTTL() throws Exception {
        // ARRANGE
        List<Map<String, Object>> transformedData = Arrays.asList(
            Map.of("fruit", "apple", "color", "red", "row_number", 1)
        );
        String processingId = "test-processing-id";
        String expectedJson = "[{\"fruit\":\"apple\",\"color\":\"red\",\"row_number\":1}]";
        
        when(mockObjectMapper.writeValueAsString(transformedData)).thenReturn(expectedJson);

        // ACT
        redisService.cacheTransformedData(transformedData, processingId);

        // ASSERT: Verify data was cached with 5-minute TTL
        verify(mockJedis).setex("kinesis:transformed:test-processing-id", 300, expectedJson);
        verify(mockObjectMapper).writeValueAsString(transformedData);
    }

    @Test
    @DisplayName("Should retrieve cached transformed data successfully")
    void getCachedTransformedData_DataExists_ReturnsData() throws Exception {
        // ARRANGE
        String processingId = "test-processing-id";
        String jsonData = "[{\"fruit\":\"apple\",\"color\":\"red\"}]";
        List<Map<String, Object>> expectedData = Arrays.asList(Map.of("fruit", "apple", "color", "red"));
        
        when(mockJedis.get("kinesis:transformed:test-processing-id")).thenReturn(jsonData);
        when(mockObjectMapper.readValue(jsonData, List.class)).thenReturn(expectedData);

        // ACT
        Optional<List<Map<String, Object>>> result = redisService.getCachedTransformedData(processingId);

        // ASSERT
        assertThat(result).isPresent();
        assertThat(result.get()).hasSize(1);
        assertThat(result.get().get(0)).containsEntry("fruit", "apple");
        
        verify(mockJedis).get("kinesis:transformed:test-processing-id");
        verify(mockObjectMapper).readValue(jsonData, List.class);
    }

    @Test
    @DisplayName("Should return empty optional when no cached data exists")
    void getCachedTransformedData_NoData_ReturnsEmpty() {
        // ARRANGE
        String processingId = "non-existent-id";
        when(mockJedis.get(anyString())).thenReturn(null);

        // ACT
        Optional<List<Map<String, Object>>> result = redisService.getCachedTransformedData(processingId);

        // ASSERT
        assertThat(result).isEmpty();
        verify(mockObjectMapper, never()).readValue(anyString(), eq(List.class));
    }

    @Test
    @DisplayName("Should perform health check successfully")
    void isHealthy_RedisResponds_ReturnsTrue() {
        // ARRANGE
        when(mockJedis.ping()).thenReturn("PONG");

        // ACT
        boolean result = redisService.isHealthy();

        // ASSERT
        assertThat(result).isTrue();
        verify(mockJedis).ping();
    }

    @Test
    @DisplayName("Should return false when Redis health check fails")
    void isHealthy_RedisConnectionFails_ReturnsFalse() {
        // ARRANGE
        when(mockJedis.ping()).thenThrow(new JedisConnectionException("Connection failed"));

        // ACT
        boolean result = redisService.isHealthy();

        // ASSERT
        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Should return false when Redis ping returns unexpected response")
    void isHealthy_UnexpectedPingResponse_ReturnsFalse() {
        // ARRANGE
        when(mockJedis.ping()).thenReturn("UNEXPECTED");

        // ACT
        boolean result = redisService.isHealthy();

        // ASSERT
        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("Should close connection pool")
    void close_ValidPool_ClosesSuccessfully() {
        // ARRANGE
        when(mockJedisPool.isClosed()).thenReturn(false);

        // ACT
        redisService.close();

        // ASSERT
        verify(mockJedisPool).close();
    }

    @Test
    @DisplayName("Should handle null record hashes gracefully")
    void hasRecentlyProcessedRecords_NullList_ReturnsFalse() {
        // ACT
        boolean result = redisService.hasRecentlyProcessedRecords(null);

        // ASSERT
        assertThat(result).isFalse();
        verify(mockJedis, never()).exists(anyString());
    }

    @Test
    @DisplayName("Should handle null record hashes gracefully when marking as processed")
    void markRecordsAsProcessed_NullList_HandlesGracefully() {
        // ACT & ASSERT: Should not throw exception
        assertThatCode(() -> {
            redisService.markRecordsAsProcessed(null);
        }).doesNotThrowAnyException();

        verify(mockJedis, never()).setex(anyString(), anyInt(), anyString());
    }
}