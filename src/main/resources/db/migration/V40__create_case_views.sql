-- How often each public case page was opened. Kept out of cases so a view never bumps the row's version.
-- Only a total is stored: no viewer, address or time.
CREATE TABLE case_views
(
    case_id    BIGINT NOT NULL,
    view_count BIGINT NOT NULL,
    CONSTRAINT pk_case_views PRIMARY KEY (case_id),
    CONSTRAINT fk_case_views_case FOREIGN KEY (case_id) REFERENCES cases (id)
);
