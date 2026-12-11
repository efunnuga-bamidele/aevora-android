package org.aevora.pocket.guardian;

/**
 * What an action does, in declaration order of rising severity. The order is load-bearing: the
 * proactive floor compares ordinals against {@link #READ_MEMORY}.
 */
public enum ActionCategory {
    COMPUTE(0),
    READ_MEMORY(1), TAP(1), OPEN(1),
    DRAFT(2), CREATE_EVENT(2), WRITE_MEMORY(2), TYPE_TEXT(2), RUN_ROUTINE(2),
    READ_FILES(3), READ_SCREEN(3), READ_NOTIFICATIONS(3), READ_CALENDAR(3), READ_CONTACTS(3), READ_LOCATION(3),
    CAMERA(3), WEB(3),
    SEND(4), POST(4), SHARE(4), CALL(4), CHANGE_SETTING(4), INSTALL(4), LOCATION_SHARE(4), DELETE(4),
    PURCHASE(5);

    public final int severity;

    ActionCategory(int severity) {
        this.severity = severity;
    }

    /** Categories allowed when no rule matches; everything else asks first. */
    public boolean allowedByDefault() {
        switch (this) {
            case COMPUTE: case READ_MEMORY: case OPEN: case TAP: case DRAFT: case CREATE_EVENT: case TYPE_TEXT:
            case WRITE_MEMORY:
                return true;
            default:
                return false;
        }
    }

    public boolean isRead() {
        return name().startsWith("READ_");
    }
}
