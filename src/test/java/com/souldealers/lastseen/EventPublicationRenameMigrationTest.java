package com.souldealers.lastseen;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

/** An event left unfinished before the package was renamed must still find its listener afterwards. */
class EventPublicationRenameMigrationTest {
    private static final String OLD = "com.souldealers.crowdtracebackend.modules.notification.";
    private static final String NEW = "com.souldealers.lastseen.modules.notification.";

    @Test
    void rewritesTheOldClassNamesOfWaitingEvents() {
        TestPostgres.Database db = TestPostgres.newDatabase();
        var dataSource = new DriverManagerDataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword());
        var jdbc = new JdbcTemplate(dataSource);
        Flyway.configure().dataSource(dataSource).target("37").load().migrate();
        jdbc.update("""
                INSERT INTO event_publication (id, listener_id, event_type, serialized_event, publication_date)
                VALUES (gen_random_uuid(), ?, ?, '{}', now())""",
                OLD + "Listener.on(" + OLD + "CaseRestoredEvent)", OLD + "CaseRestoredEvent");

        Flyway.configure().dataSource(dataSource).target("38").load().migrate();

        assertThat(jdbc.queryForMap("SELECT listener_id, event_type FROM event_publication"))
                .containsEntry("listener_id", NEW + "Listener.on(" + NEW + "CaseRestoredEvent)")
                .containsEntry("event_type", NEW + "CaseRestoredEvent");
    }
}
