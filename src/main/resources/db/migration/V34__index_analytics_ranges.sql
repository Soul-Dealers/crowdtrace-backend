-- CT-036: admin analytics counts events by date range. Each index serves a range that otherwise scans the table
-- (checked by AnalyticsQueryPlanTest). cases and audit_events are already served by V33.
CREATE INDEX idx_case_reviews_created ON case_reviews (created_at);
CREATE INDEX idx_comments_created ON comments (created_at);
CREATE INDEX idx_comments_removed ON comments (removed_at) WHERE removed_at IS NOT NULL;
CREATE INDEX idx_content_reports_created ON content_reports (created_at);
CREATE INDEX idx_content_reports_resolved ON content_reports (resolved_at) WHERE resolved_at IS NOT NULL;
CREATE INDEX idx_case_follows_created ON case_follows (created_at);
CREATE INDEX idx_notifications_created ON notifications (created_at);
CREATE INDEX idx_reporter_status_emails_sent ON reporter_status_emails (sent_at);
