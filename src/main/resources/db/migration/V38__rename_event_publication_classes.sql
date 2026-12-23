-- The Java package moved from com.souldealers.crowdtracebackend to com.souldealers.lastseen. Spring Modulith finds an
-- unfinished event's listener by these class names, so rows written before the move need the new ones.
UPDATE event_publication
SET listener_id = replace(listener_id, 'com.souldealers.crowdtracebackend.', 'com.souldealers.lastseen.'),
    event_type  = replace(event_type, 'com.souldealers.crowdtracebackend.', 'com.souldealers.lastseen.')
WHERE listener_id LIKE '%com.souldealers.crowdtracebackend.%'
   OR event_type LIKE 'com.souldealers.crowdtracebackend.%';
