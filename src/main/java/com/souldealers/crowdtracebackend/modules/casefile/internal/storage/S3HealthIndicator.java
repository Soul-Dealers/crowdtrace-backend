package com.souldealers.crowdtracebackend.modules.casefile.internal.storage;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;

/** "s3" health: the case-file bucket answers HeadBucket. Reports only the error type, never its message. */
class S3HealthIndicator implements HealthIndicator {
    private final S3Client client;
    private final String bucket;

    S3HealthIndicator(S3Client client, String bucket) {
        this.client = client;
        this.bucket = bucket;
    }

    @Override
    public Health health() {
        try {
            client.headBucket(HeadBucketRequest.builder().bucket(bucket).build());
            return Health.up().build();
        } catch (SdkException e) {
            return Health.down().withDetail("error", e.getClass().getSimpleName()).build();
        }
    }
}
