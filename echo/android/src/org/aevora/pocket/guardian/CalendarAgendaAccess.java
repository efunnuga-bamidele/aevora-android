package org.aevora.pocket.guardian;

import android.Manifest;
import android.app.KeyguardManager;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.provider.CalendarContract.Attendees;
import android.provider.CalendarContract.Instances;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.aevora.pocket.tools.CalendarAgenda;
import org.aevora.pocket.tools.Schema;
import org.aevora.pocket.tools.ToolException;

/** Reads the visible calendar occurrences for the date confirmed in the briefing. */
public final class CalendarAgendaAccess {
    private static final int MAX_EVENTS = 40, MAX_EXAMINED = 512;
    private static final String[] FIELDS = {Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY};

    public static final class Result {
        public final List<CalendarAgenda.Event> events;
        public final boolean limited;

        Result(List<CalendarAgenda.Event> events, boolean limited) {
            this.events = Collections.unmodifiableList(events);
            this.limited = limited;
        }
    }

    private CalendarAgendaAccess() {}

    public static boolean allowedByAndroid(Context context) {
        return context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    public static Result read(Context context, LocalTools guardian, LocalDate day, ZoneId zone, long epoch,
                              CancellationSignal cancel) throws IOException, GeneralSecurityException, ToolException {
        CalendarAgenda.Day range = new CalendarAgenda.Day(day, zone);
        return guardian.memory("calendar.briefing", ActionCategory.READ_CALENDAR,
            Schema.map("day", day.toString(), "zone", zone.getId(), "fields", "title and time"),
            epoch, true, grant -> snapshot(context, guardian, range, epoch, cancel));
    }

    private static Result snapshot(Context context, LocalTools guardian, CalendarAgenda.Day range, long epoch,
                                   CancellationSignal cancel) throws IOException {
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        requireAccess(context, keyguard, guardian, epoch, cancel);
        Uri.Builder uri = Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(uri, range.queryStart());
        ContentUris.appendId(uri, range.queryEnd());
        String selection = Instances.VISIBLE + " = 1 AND (" + Instances.STATUS + " IS NULL OR " + Instances.STATUS + " <> ?)"
            + " AND (" + Instances.SELF_ATTENDEE_STATUS + " IS NULL OR " + Instances.SELF_ATTENDEE_STATUS + " <> ?)";
        String[] args = {Integer.toString(Instances.STATUS_CANCELED), Integer.toString(Attendees.ATTENDEE_STATUS_DECLINED)};
        List<CalendarAgenda.Event> events = new ArrayList<>();
        boolean limited = false;
        try (Cursor rows = context.getContentResolver().query(uri.build(), FIELDS, selection, args,
                Instances.ALL_DAY + " DESC, " + Instances.BEGIN + " ASC", cancel)) {
            if (rows == null) throw new IOException("Android Calendar is unavailable.");
            int examined = 0;
            while (rows.moveToNext()) {
                requireAccess(context, keyguard, guardian, epoch, cancel);
                if (++examined > MAX_EXAMINED) { limited = true; break; }
                if (rows.isNull(1) || rows.isNull(2)) continue;
                CalendarAgenda.Event event = range.event(rows.getString(0), rows.getLong(1), rows.getLong(2), rows.getInt(3) != 0);
                if (event == null) continue;
                if (events.size() == MAX_EVENTS) { limited = true; break; }
                events.add(event);
            }
        }
        requireAccess(context, keyguard, guardian, epoch, cancel);
        events.sort(Comparator.comparing((CalendarAgenda.Event event) -> !event.allDay)
            .thenComparing(event -> event.start.toInstant()));
        return new Result(events, limited);
    }

    private static void requireAccess(Context context, KeyguardManager keyguard, LocalTools guardian, long epoch,
                                      CancellationSignal cancel) throws IOException {
        if (cancel.isCanceled() || !guardian.current(epoch) || keyguard == null || keyguard.isKeyguardLocked()
                || keyguard.isDeviceLocked() || !allowedByAndroid(context))
            throw new IOException("Calendar access stopped.");
    }
}
