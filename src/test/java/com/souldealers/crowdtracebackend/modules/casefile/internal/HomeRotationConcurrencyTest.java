package com.souldealers.crowdtracebackend.modules.casefile.internal;

import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.HomeCasesService;
import com.souldealers.crowdtracebackend.modules.casefile.PublicCaseSummaryResponse;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** A third transaction holds today's claim uncommitted, so both first requests must queue on it. */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class HomeRotationConcurrencyTest extends CasePostgresTestSupport {
    @Autowired private HomeCasesService home;
    @Autowired private CaseRecordRepository cases;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void twoSimultaneousFirstRequestsOfADayStoreOneRotation() throws Exception {
        long reporter = user("rotation-race-" + System.nanoTime() + "@example.com");
        for (int i = 0; i < 20; i++) {
            cases.save(aCase(reporter).fullName("Open " + i).reviewStatus(ReviewStatus.APPROVED)
                    .caseStatus(CaseStatus.MISSING).lastSeenDate(LocalDate.of(2026, 1, 1).plusDays(i))
                    .submittedAt(at(0)).approvedAt(at(i % 24)).build());
        }
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        CountDownLatch claimed = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(3)) {
            Future<?> blocker = executor.submit(() -> holdUncommittedClaim(today, claimed, release));
            assertThat(claimed.await(10, TimeUnit.SECONDS)).isTrue();
            Future<List<Long>> a = executor.submit(() -> stillMissing());
            Future<List<Long>> b = executor.submit(() -> stillMissing());
            awaitBothBlocked();
            release.countDown(); // the blocker rolls back; one request now wins the claim
            blocker.get(20, TimeUnit.SECONDS);

            List<Long> first = a.get(20, TimeUnit.SECONDS);
            assertThat(first).hasSize(6);
            assertThat(b.get(20, TimeUnit.SECONDS)).isEqualTo(first);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM home_rotations WHERE rotation_date = ?", Integer.class,
                today)).isEqualTo(6);
    }

    private List<Long> stillMissing() {
        return home.getHome().stillMissing().stream().map(PublicCaseSummaryResponse::id).toList();
    }

    private void holdUncommittedClaim(LocalDate day, CountDownLatch claimed, CountDownLatch release) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            jdbc.update("INSERT INTO home_rotation_days (rotation_date, picked_at) VALUES (?, now())", day);
            claimed.countDown();
            try {
                if (!release.await(30, TimeUnit.SECONDS)) throw new IllegalStateException("Never released");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            status.setRollbackOnly();
        });
    }

    private void awaitBothBlocked() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() "
                + "AND wait_event_type = 'Lock'", Integer.class) < 2) {
            assertThat(System.nanoTime()).as("both requests waiting on today's claim").isLessThan(deadline);
            Thread.sleep(20);
        }
    }
}
