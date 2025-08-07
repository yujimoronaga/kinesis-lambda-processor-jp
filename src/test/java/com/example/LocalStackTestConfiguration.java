package com.example;

import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

import java.net.URI;

/**
 * Configuration class for LocalStack integration tests.
 * 
 * LocalStack is a cloud service emulator that runs in a single container on your laptop or CI environment.
 * It provides a testing/mocking framework for developing cloud applications.
 * 
 * This class:
 * 1. Sets up a LocalStack container with S3 service
 * 2. Provides methods to create AWS clients configured for LocalStack
 * 3. Manages container lifecycle for tests
 */
public class LocalStackTestConfiguration {
    
    private static final DockerImageName LOCALSTACK_IMAGE = DockerImageName.parse("localstack/localstack:3.0");
    
    /**
     * Creates a LocalStack container configured for testing.
     * 
     * @return Configured LocalStack container
     */
    public static LocalStackContainer createLocalStackContainer() {
        return new LocalStackContainer(LOCALSTACK_IMAGE)
                .withServices(LocalStackContainer.Service.S3)  // Only enable S3 for our tests
                .withEnv("DEBUG", "1")                         // Enable debug logging
                .withEnv("AWS_DEFAULT_REGION", "us-east-1")   // Set default region
                .withReuse(true);                             // Reuse container between tests for speed
    }
    
    /**
     * Creates an S3 client configured to connect to LocalStack.
     * 
     * The client is configured with:
     * - LocalStack endpoint URL
     * - Test credentials (LocalStack accepts any credentials)
     * - Path-style access (required for LocalStack)
     * 
     * @param localstack Running LocalStack container
     * @return S3Client configured for LocalStack
     */
    public static S3Client createS3Client(LocalStackContainer localstack) {
        return S3Client.builder()
                .endpointOverride(localstack.getEndpointOverride(LocalStackContainer.Service.S3))
                .credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create("test", "test")  // LocalStack accepts any credentials
                ))
                .region(Region.US_EAST_1)
                .forcePathStyle(true)  // Required for LocalStack S3 compatibility
                .build();
    }
    
    /**
     * Creates a bucket in LocalStack S3 for testing.
     * 
     * @param s3Client S3 client configured for LocalStack
     * @param bucketName Name of the bucket to create
     */
    public static void createTestBucket(S3Client s3Client, String bucketName) {
        try {
            s3Client.createBucket(builder -> builder.bucket(bucketName));
        } catch (Exception e) {
            // Bucket might already exist, which is fine for our tests
            System.out.println("Bucket creation note: " + e.getMessage());
        }
    }
}