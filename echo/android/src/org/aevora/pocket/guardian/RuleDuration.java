package org.aevora.pocket.guardian;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.BitSet;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** How long a rule lasts. Everything except PERMANENT is temporary and outranks a permanent rule. */
public final class RuleDuration {
    public enum Kind { PERMANENT, ONE_USE, UNTIL, SCHEDULE }

    public static final RuleDuration PERMANENT = new RuleDuration(Kind.PERMANENT, 0, EnumSet.noneOf(DayOfWeek.class), 0, 0, null);
    private static final int MINUTES_PER_DAY = 24 * 60;

    public final Kind kind;
    public final long untilMs;
    public final Set<DayOfWeek> days;
    public final int startMinute;
    public final int endMinute;
    public final String zoneId;

    private RuleDuration(Kind kind, long untilMs, Set<DayOfWeek> days, int startMinute, int endMinute, String zoneId) {
        this.kind = kind;
        this.untilMs = untilMs;
        this.days = Collections.unmodifiableSet(days.isEmpty() ? EnumSet.noneOf(DayOfWeek.class) : EnumSet.copyOf(days));
        this.startMinute = startMinute;
        this.endMinute = endMinute;
        this.zoneId = zoneId;
    }

    /** Lasts until the grant issuer consumes it via {@link RuleEngine#consume(String)}. */
    public static RuleDuration oneUse() {
        return new RuleDuration(Kind.ONE_USE, 0, EnumSet.noneOf(DayOfWeek.class), 0, 0, null);
    }

    /** Active while now is before {@code epochMs}. */
    public static RuleDuration until(long epochMs) {
        return new RuleDuration(Kind.UNTIL, epochMs, EnumSet.noneOf(DayOfWeek.class), 0, 0, null);
    }

    /**
     * Active on {@code days} from {@code startMinute} (inclusive) to {@code endMinute} (exclusive), minutes of
     * the day in {@code zoneId}. An end at or before the start runs past midnight into the next day; equal
     * start and end covers the whole day.
     */
    public static RuleDuration schedule(Set<DayOfWeek> days, int startMinute, int endMinute, String zoneId) {
        if (days == null || days.isEmpty()) throw new IllegalArgumentException("schedule needs at least one day");
        if (startMinute < 0 || startMinute >= MINUTES_PER_DAY || endMinute < 0 || endMinute > MINUTES_PER_DAY) {
            throw new IllegalArgumentException("schedule minutes out of range");
        }
        ZoneId.of(zoneId); // throws on an unknown zone
        return new RuleDuration(Kind.SCHEDULE, 0, days, startMinute, endMinute, zoneId);
    }

    public boolean isTemporary() {
        return kind != Kind.PERMANENT;
    }

    /** True when the other version cannot be active outside this version's window. */
    boolean covers(RuleDuration other) {
        if (equals(other)) return true;
        if (kind == Kind.UNTIL && other.kind == Kind.UNTIL) return untilMs >= other.untilMs;
        if (kind != Kind.SCHEDULE || other.kind != Kind.SCHEDULE || !zoneId.equals(other.zoneId)) return false;
        BitSet uncovered = other.weekMinutes();
        uncovered.andNot(weekMinutes());
        return uncovered.isEmpty();
    }

    private BitSet weekMinutes() {
        BitSet minutes = new BitSet(7 * MINUTES_PER_DAY);
        for (DayOfWeek day : days) {
            int offset = (day.getValue() - 1) * MINUTES_PER_DAY;
            if (startMinute == endMinute) minutes.set(offset, offset + MINUTES_PER_DAY);
            else if (startMinute < endMinute) minutes.set(offset + startMinute, offset + endMinute);
            else {
                minutes.set(offset + startMinute, offset + MINUTES_PER_DAY);
                int next = day.getValue() % 7 * MINUTES_PER_DAY;
                minutes.set(next, next + endMinute);
            }
        }
        return minutes;
    }

    public boolean isActive(long nowMs) {
        switch (kind) {
            case PERMANENT: case ONE_USE: return true;
            case UNTIL: return nowMs < untilMs;
            default: return inSchedule(nowMs);
        }
    }

    private boolean inSchedule(long nowMs) {
        ZonedDateTime t = Instant.ofEpochMilli(nowMs).atZone(ZoneId.of(zoneId));
        int minute = t.getHour() * 60 + t.getMinute();
        DayOfWeek day = t.getDayOfWeek();
        if (startMinute == endMinute) return days.contains(day);
        if (startMinute < endMinute) return days.contains(day) && minute >= startMinute && minute < endMinute;
        return (days.contains(day) && minute >= startMinute) || (days.contains(day.minus(1)) && minute < endMinute);
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof RuleDuration)) return false;
        RuleDuration d = (RuleDuration) o;
        return kind == d.kind && untilMs == d.untilMs && days.equals(d.days) && startMinute == d.startMinute
                && endMinute == d.endMinute && (zoneId == null ? d.zoneId == null : zoneId.equals(d.zoneId));
    }

    @Override public int hashCode() {
        return kind.hashCode() * 31 + Long.hashCode(untilMs) + days.hashCode() + startMinute * 7 + endMinute;
    }
}
