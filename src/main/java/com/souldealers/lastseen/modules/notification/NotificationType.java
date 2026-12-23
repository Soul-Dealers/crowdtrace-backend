package com.souldealers.lastseen.modules.notification;

public enum NotificationType {
    /** A top-level comment on the recipient's own case. */
    NEW_COMMENT,
    /** A reply in a thread the recipient wrote in. */
    COMMENT_REPLY,
    CASE_STATUS_CHANGED,
    /** A moderator removed a comment the recipient reported. Names the case only. */
    COMMENT_REMOVED,
    /** A new private sighting was sent to the recipient's case. Names the case only. */
    NEW_SIGHTING,
    /** A moderator changed the verdict the recipient set on a sighting. Names the case only. */
    SIGHTING_VERDICT_CHANGED,
    /** A sighting the recipient sent was checked. Names the case only, never the result. */
    SIGHTING_CHECKED,
    /** A moderator accepted the recipient's edit of their case. */
    CASE_EDIT_APPROVED,
    /** A moderator did not accept the recipient's edit; the reason is on their case page. */
    CASE_EDIT_REJECTED
}
