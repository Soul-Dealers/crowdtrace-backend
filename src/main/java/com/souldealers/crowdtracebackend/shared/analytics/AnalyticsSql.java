package com.souldealers.crowdtracebackend.shared.analytics;

import java.util.Map;

/** An aggregate statement and its named parameters, kept as a value so query-plan tests can EXPLAIN it. */
public record AnalyticsSql(String text, Map<String, Object> params) {
}
