package com.souldealers.crowdtracebackend.shared.config;

import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import static org.assertj.core.api.Assertions.assertThat;

/** CT-038: one stuck scheduled job (a sampler waiting on a dead database) must not stop the others. */
class SchedulingPoolTest extends CasePostgresTestSupport {
    @Autowired private ThreadPoolTaskScheduler scheduler;

    @Test
    void scheduledJobsHaveMoreThanOneThread() {
        assertThat(scheduler.getScheduledThreadPoolExecutor().getCorePoolSize()).isGreaterThanOrEqualTo(4);
    }
}
