package org.aevora.pocket;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.CalendarContract;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.aevora.pocket.tools.CalendarDraftTool;
import org.aevora.pocket.tools.ToolException;

final class PhoneCalendar {
    private static final String EVENT_MIME = "vnd.android.cursor.dir/event";
    private PhoneCalendar() {}

    static Map<ComponentName, String> targets(Activity activity) {
        PackageManager packages = activity.getPackageManager();
        List<ResolveInfo> candidates = new ArrayList<>(packages.queryIntentActivities(insert(), PackageManager.MATCH_DEFAULT_ONLY));
        candidates.removeIf(item -> item.activityInfo == null || !item.activityInfo.exported);
        candidates.sort(new ResolveInfo.DisplayNameComparator(packages).thenComparing(item -> item.activityInfo.name));
        Map<ComponentName, String> editors = new LinkedHashMap<>();
        for (ResolveInfo resolved : candidates) {
            ActivityInfo target = resolved.activityInfo;
            ComponentName component = new ComponentName(target.packageName, target.name);
            String label = target.applicationInfo.loadLabel(packages).toString().replaceAll("[\\p{Cc}\\p{Cf}]", " ").trim();
            editors.putIfAbsent(component, label.isEmpty() ? target.packageName : label);
        }
        return editors;
    }

    static CalendarDraftTool editor(Activity activity, ComponentName component, String label, CalendarDraftTool.Draft draft,
                                    BooleanSupplier phoneOnly) {
        return new CalendarDraftTool(draft, component.getPackageName(), component.flattenToString(), label,
            event -> open(activity, component, event, phoneOnly));
    }

    static CalendarDraftTool routine(Activity activity, String specification, BooleanSupplier phoneOnly) throws ToolException {
        if (phoneOnly.getAsBoolean()) throw new ToolException("PHONE_ONLY", "Phone-only lock blocks calendar handoffs.");
        CalendarDraftTool.Draft draft = CalendarDraftTool.planDraft(specification, java.time.ZoneId.systemDefault());
        Map<ComponentName, String> editors = targets(activity);
        ResolveInfo preferred = activity.getPackageManager().resolveActivity(insert(), PackageManager.MATCH_DEFAULT_ONLY);
        ComponentName component = preferred == null || preferred.activityInfo == null ? null
            : new ComponentName(preferred.activityInfo.packageName, preferred.activityInfo.name);
        if (!editors.containsKey(component)) {
            component = null;
            for (ComponentName candidate : editors.keySet()) {
                if (!"com.google.android.calendar".equals(candidate.getPackageName())) continue;
                if (component != null) throw new ToolException(ToolException.INVALID_INPUT, "Choose a default Calendar app in Android.");
                component = candidate;
            }
            if (component == null && editors.size() == 1) component = editors.keySet().iterator().next();
        }
        if (component == null) throw new ToolException(ToolException.APP_NOT_INSTALLED,
            editors.isEmpty() ? "No installed Calendar app can open this draft." : "Choose a default Calendar app in Android.");
        return editor(activity, component, editors.get(component), draft, phoneOnly);
    }

    private static Intent insert() {
        return new Intent(Intent.ACTION_INSERT).setDataAndType(CalendarContract.Events.CONTENT_URI, EVENT_MIME);
    }

    private static void open(Activity activity, ComponentName component, CalendarDraftTool.Draft draft, BooleanSupplier phoneOnly)
            throws ToolException {
        if (phoneOnly.getAsBoolean()) throw new ToolException("PHONE_ONLY", "Phone-only lock blocks calendar handoffs.");
        Intent intent = insert().setComponent(component).putExtra(CalendarContract.Events.TITLE, draft.title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, draft.start).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, draft.end);
        try {
            boolean available = activity.getPackageManager().queryIntentActivities(insert().setPackage(component.getPackageName()),
                PackageManager.MATCH_DEFAULT_ONLY).stream().anyMatch(item -> item.activityInfo != null && item.activityInfo.exported
                    && component.getPackageName().equals(item.activityInfo.packageName) && component.getClassName().equals(item.activityInfo.name));
            if (!available) throw new ActivityNotFoundException();
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException error) {
            throw new ToolException(ToolException.APP_NOT_INSTALLED, "The selected calendar editor could not open the draft.");
        }
    }
}
