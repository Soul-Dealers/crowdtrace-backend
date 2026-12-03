package com.souldealers.crowdtracebackend.modules.casefile.internal.storage;

import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class S3HealthIndicatorTest {
    private final S3Client client = mock(S3Client.class);
    private final S3HealthIndicator indicator = new S3HealthIndicator(client, "case-files");

    @Test
    void upWhenTheBucketAnswers() {
        when(client.headBucket(argThat((HeadBucketRequest r) -> "case-files".equals(r.bucket()))))
                .thenReturn(HeadBucketResponse.builder().build());

        assertThat(indicator.health().getStatus()).isEqualTo(Status.UP);
    }

    @Test
    void downWithOnlyTheErrorTypeWhenS3Fails() {
        when(client.headBucket(argThat((HeadBucketRequest r) -> true)))
                .thenThrow(SdkClientException.create("connect to s3.secret-host.example failed"));

        Health health = indicator.health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsExactlyEntriesOf(java.util.Map.of("error", "SdkClientException"));
    }
}
