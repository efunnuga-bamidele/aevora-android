package org.aevora.pocket;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.provider.AlarmClock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.aevora.pocket.tools.AlarmTool;
import org.aevora.pocket.tools.TimerTool;
import org.aevora.pocket.tools.ToolException;

/** Resolves the handset's selected Clock before Guardian presents the handoff. */
final class PhoneClock {
    private PhoneClock() {}

    static TimerTool timer(Activity activity) {
        PackageManager packages = activity.getPackageManager();
        ActivityInfo target = resolve(packages, AlarmClock.ACTION_SET_TIMER);
        if (target == null) return null;
        ComponentName component = new ComponentName(target.packageName, target.name);
        String label = target.applicationInfo.loadLabel(packages).toString();
        return new TimerTool(target.packageName, label, seconds -> {
            if (activity.isFinishing() || activity.isDestroyed())
                throw new ToolException(ToolException.PERMISSION_MISSING, "Open ECHO to send a timer to Clock.");
            Intent timer = new Intent(AlarmClock.ACTION_SET_TIMER).setComponent(component)
                .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, false);
            try {
                activity.startActivity(timer);
            } catch (ActivityNotFoundException | SecurityException error) {
                throw new ToolException(ToolException.APP_NOT_INSTALLED, "The selected Clock could not open this timer.");
            }
        });
    }

    static AlarmTool alarm(Activity activity, AlarmTool.Alarm specification) {
        PackageManager packages = activity.getPackageManager();
        ActivityInfo target = resolve(packages, AlarmClock.ACTION_SET_ALARM);
        if (target == null) return null;
        ComponentName component = new ComponentName(target.packageName, target.name);
        String label = target.applicationInfo.loadLabel(packages).toString();
        return new AlarmTool(target.packageName, component.flattenToString(), label, specification, alarm -> {
            if (activity.isFinishing() || activity.isDestroyed())
                throw new ToolException(ToolException.PERMISSION_MISSING, "Open ECHO to review the alarm.");
            Intent action = new Intent(AlarmClock.ACTION_SET_ALARM);
            boolean available = packages.queryIntentActivities(action.setPackage(target.packageName), PackageManager.MATCH_DEFAULT_ONLY)
                .stream().anyMatch(item -> isClockHandler(item) && sameComponent(item.activityInfo, target));
            if (!available) throw new ToolException(ToolException.APP_NOT_INSTALLED, "The selected Clock is no longer available.");
            Intent intent = action.setComponent(component).putExtra(AlarmClock.EXTRA_HOUR, alarm.hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, alarm.minute).putExtra(AlarmClock.EXTRA_SKIP_UI, false);
            if (!alarm.days.isEmpty()) intent.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, new ArrayList<>(alarm.days));
            if (!alarm.label.isEmpty()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, alarm.label);
            try { activity.startActivity(intent); }
            catch (ActivityNotFoundException | SecurityException error) {
                throw new ToolException(ToolException.APP_NOT_INSTALLED, "The selected Clock could not open the alarm request.");
            }
        });
    }

    static AlarmTool.Resolver routineAlarms(Activity activity) {
        return resolve(activity.getPackageManager(), AlarmClock.ACTION_SET_ALARM) == null
            ? null : specification -> alarm(activity, specification);
    }

    static Map<String, String> destinations(Activity activity) {
        PackageManager packages = activity.getPackageManager();
        Map<String, String> result = new LinkedHashMap<>();
        for (String action : new String[]{AlarmClock.ACTION_SET_ALARM, AlarmClock.ACTION_SET_TIMER}) {
            ActivityInfo clock = resolve(packages, action);
            if (clock != null) result.putIfAbsent(clock.packageName, clock.applicationInfo.loadLabel(packages).toString());
        }
        return result;
    }

    private static ActivityInfo resolve(PackageManager packages, String name) {
        Intent action = new Intent(name);
        ResolveInfo preferred = packages.resolveActivity(action, PackageManager.MATCH_DEFAULT_ONLY);
        List<ResolveInfo> candidates = packages.queryIntentActivities(action, PackageManager.MATCH_DEFAULT_ONLY);
        ActivityInfo systemFallback = null;
        for (ResolveInfo candidate : candidates) {
            if (!isClockHandler(candidate)) continue;
            ActivityInfo clock = candidate.activityInfo;
            if (isClockHandler(preferred) && sameComponent(clock, preferred.activityInfo)) return clock;
            if (systemFallback == null && (clock.applicationInfo.flags
                    & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0) systemFallback = clock;
        }
        return systemFallback;
    }

    private static boolean sameComponent(ActivityInfo first, ActivityInfo second) {
        return first.packageName.equals(second.packageName) && first.name.equals(second.name);
    }

    private static boolean isClockHandler(ResolveInfo candidate) {
        return candidate != null && candidate.activityInfo != null && candidate.activityInfo.exported
            && !"android".equals(candidate.activityInfo.packageName);
    }
}
