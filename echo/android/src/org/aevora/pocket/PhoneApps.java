package org.aevora.pocket;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.aevora.pocket.tools.OpenAppTool;
import org.aevora.pocket.tools.ToolException;

final class PhoneApps {
    private PhoneApps() {}

    static String lookupKey(String text) {
        return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC)
            .trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    static Map<ComponentName, String> externalTargets(Activity activity, Intent probe) {
        PackageManager packages = activity.getPackageManager();
        Map<ComponentName, String> targets = new LinkedHashMap<>();
        for (ResolveInfo app : packages.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)) {
            ActivityInfo info = app.activityInfo;
            if (info == null || !info.exported || activity.getPackageName().equals(info.packageName)) continue;
            String label = info.applicationInfo.loadLabel(packages).toString().replaceAll("[\\p{Cc}\\p{Cf}]", " ").trim();
            targets.putIfAbsent(new ComponentName(info.packageName, info.name), label.isEmpty() ? info.packageName : label);
        }
        return targets;
    }

    static Map<String, OpenAppTool> installed(Activity activity) {
        PackageManager packages = activity.getPackageManager();
        List<ResolveInfo> launchers = new ArrayList<>(packages.queryIntentActivities(launcher(), 0));
        launchers.removeIf(entry -> entry.activityInfo == null || !entry.activityInfo.exported
            || activity.getPackageName().equals(entry.activityInfo.packageName));
        launchers.sort(new ResolveInfo.DisplayNameComparator(packages)
            .thenComparing(item -> item.activityInfo.name));
        Map<String, OpenAppTool> found = new LinkedHashMap<>();
        for (ResolveInfo entry : launchers) {
            ActivityInfo target = entry.activityInfo;
            ComponentName component = new ComponentName(target.packageName, target.name);
            String label = entry.loadLabel(packages).toString().replaceAll("[\\p{Cc}\\p{Cf}]", " ").trim();
            if (label.isEmpty()) label = target.packageName;
            found.putIfAbsent(target.packageName, new OpenAppTool(target.packageName, component.flattenToString(), label,
                () -> open(activity, component)));
        }
        return found;
    }

    static OpenAppTool exact(Activity activity, String query, String nicknameDestination) throws ToolException {
        Map<String, OpenAppTool> installed = installed(activity);
        OpenAppTool byPackage = installed.get(query);
        if (byPackage != null) return byPackage;
        if (query.matches("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+"))
            throw new ToolException(ToolException.APP_NOT_INSTALLED, "The routine's installed app is unavailable.");
        String key = lookupKey(query);
        OpenAppTool match = nicknameDestination == null ? null : installed.get(nicknameDestination);
        for (OpenAppTool app : installed.values()) {
            if (!lookupKey(app.label).equals(key)) continue;
            if (match != null && match != app)
                throw new ToolException(ToolException.INVALID_INPUT, "More than one app matches “" + query + "”. Use its exact Android package name.");
            match = app;
        }
        if (match == null)
            throw new ToolException(ToolException.APP_NOT_INSTALLED, "No installed app has that exact name or nickname.");
        return match;
    }

    private static Intent launcher() { return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER); }

    private static void open(Activity activity, ComponentName component) throws ToolException {
        Intent target = launcher().setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            if (activity.isFinishing() || activity.isDestroyed()) throw new ActivityNotFoundException();
            boolean stillAvailable = activity.getPackageManager().queryIntentActivities(
                launcher().setPackage(component.getPackageName()), 0).stream().anyMatch(entry -> entry.activityInfo != null
                    && entry.activityInfo.exported && component.getPackageName().equals(entry.activityInfo.packageName)
                    && component.getClassName().equals(entry.activityInfo.name));
            if (!stillAvailable) throw new ActivityNotFoundException();
            activity.startActivity(target);
        } catch (ActivityNotFoundException | SecurityException error) {
            throw new ToolException(ToolException.APP_NOT_INSTALLED, "The reviewed app is no longer available to open.");
        }
    }
}
