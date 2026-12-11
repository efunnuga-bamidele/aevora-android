package org.aevora.pocket;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.aevora.pocket.tools.MapHandoffTool;
import org.aevora.pocket.tools.ToolException;

final class PhoneMaps {
    static final String GOOGLE_MAPS = "com.google.android.apps.maps";

    private static Uri directionsUri(String place, String origin, MapHandoffTool.Mode mode) {
        Uri.Builder uri = new Uri.Builder().scheme("https").authority("www.google.com").appendPath("maps").appendPath("dir")
            .appendPath("").appendQueryParameter("api", "1").appendQueryParameter("destination", place);
        if (!origin.isEmpty()) uri.appendQueryParameter("origin", origin);
        if (mode != null) uri.appendQueryParameter("travelmode", mode.parameter);
        return uri.build();
    }

    private PhoneMaps() {}

    static Map<ComponentName, String> targets(Activity activity, boolean directions) {
        return PhoneApps.externalTargets(activity, probe(directions));
    }

    private static Intent probe(boolean directions) {
        Intent probe = new Intent(Intent.ACTION_VIEW, directions ? directionsUri("0,0", "", null) : Uri.parse("geo:0,0"));
        return directions ? probe.setPackage(GOOGLE_MAPS) : probe;
    }

    static MapHandoffTool routine(Activity activity, MapHandoffTool.Request request, BooleanSupplier phoneOnly)
            throws ToolException {
        if (phoneOnly.getAsBoolean()) throw new ToolException("PHONE_ONLY", "Phone-only lock blocks map handoffs.");
        Map<ComponentName, String> available = targets(activity, request.directions);
        ResolveInfo preferred = activity.getPackageManager().resolveActivity(probe(request.directions), PackageManager.MATCH_DEFAULT_ONLY);
        ComponentName component = preferred == null || preferred.activityInfo == null ? null
            : new ComponentName(preferred.activityInfo.packageName, preferred.activityInfo.name);
        if (!available.containsKey(component)) {
            component = null;
            for (ComponentName candidate : available.keySet()) {
                if (!GOOGLE_MAPS.equals(candidate.getPackageName())) continue;
                if (component != null) throw new ToolException(ToolException.INVALID_INPUT, "Set a default Maps handler before using this routine.");
                component = candidate;
            }
            if (component == null && available.size() == 1) component = available.keySet().iterator().next();
        }
        if (component == null) throw new ToolException(ToolException.APP_NOT_INSTALLED,
            available.isEmpty() ? "No installed map app can handle this request." : "Choose a default map app in Android before running this routine.");
        return editor(activity, request, component, available.get(component), phoneOnly);
    }

    static MapHandoffTool editor(Activity activity, MapHandoffTool.Request request, ComponentName component,
                                 String label, BooleanSupplier phoneOnly) {
        return new MapHandoffTool(request, component.getPackageName(), component.flattenToString(), label, () -> {
            if (phoneOnly.getAsBoolean()) throw new ToolException("PHONE_ONLY", "Phone-only lock blocks map handoffs.");
            if (activity.isFinishing() || activity.isDestroyed() || !targets(activity, request.directions).containsKey(component))
                throw new ToolException(ToolException.APP_NOT_INSTALLED, "The selected map app is unavailable.");
            Uri destination = request.directions ? directionsUri(request.place, request.origin, request.mode)
                : Uri.parse("geo:0,0?q=" + Uri.encode(request.place));
            try { activity.startActivity(new Intent(Intent.ACTION_VIEW, destination).setComponent(component)); }
            catch (ActivityNotFoundException | SecurityException error) {
                throw new ToolException(ToolException.APP_NOT_INSTALLED, "The selected map app is unavailable.");
            }
        });
    }
}
