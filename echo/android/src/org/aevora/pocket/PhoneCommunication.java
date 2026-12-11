package org.aevora.pocket;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.Telephony;
import android.telecom.TelecomManager;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.aevora.pocket.tools.EmailDraftTool;
import org.aevora.pocket.tools.PhoneDraftTool;
import org.aevora.pocket.tools.ToolException;

final class PhoneCommunication {
    private PhoneCommunication() {}

    static Intent pickNumber() {
        return new Intent(Intent.ACTION_PICK).setType(Phone.CONTENT_TYPE);
    }

    static PhoneDraftTool.Draft pickedDraft(ContentResolver resolver, Uri row, String message) {
        if (row == null || !"content".equals(row.getScheme()) || !ContactsContract.AUTHORITY.equals(row.getAuthority())
                || row.getQuery() != null || row.getFragment() != null)
            throw invalidContact();
        List<String> path = row.getPathSegments();
        if (path.size() < 2 || path.size() > 3 || !"data".equals(path.get(0))
                || (path.size() == 3 && !"phones".equals(path.get(1)))
                || !path.get(path.size() - 1).matches("[1-9][0-9]{0,18}"))
            throw invalidContact();
        try (Cursor result = resolver.query(row, new String[]{Phone.NUMBER, ContactsContract.Data.MIMETYPE}, null, null, null)) {
            if (result == null || result.getCount() != 1 || !result.moveToFirst()) throw invalidContact();
            if (!Phone.CONTENT_ITEM_TYPE.equals(result.getString(result.getColumnIndexOrThrow(ContactsContract.Data.MIMETYPE))))
                throw invalidContact();
            String number = result.getString(result.getColumnIndexOrThrow(Phone.NUMBER));
            if (number == null) throw invalidContact();
            return PhoneDraftTool.forNumber(number, message);
        }
    }

    private static IllegalArgumentException invalidContact() {
        return new IllegalArgumentException("Select one phone number in Android Contacts.");
    }

    static Map<ComponentName, String> emailTargets(Activity activity) {
        return PhoneApps.externalTargets(activity, new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")));
    }

    static EmailDraftTool emailEditor(Activity activity, ComponentName component, String label, EmailDraftTool.Draft draft,
                                      BooleanSupplier phoneOnly) {
        return new EmailDraftTool(draft, component.getPackageName(), component.flattenToString(), label, request -> {
            if (phoneOnly.getAsBoolean()) throw new ToolException("PHONE_ONLY", "Phone-only lock blocks email handoffs.");
            if (activity.isFinishing() || activity.isDestroyed() || !emailTargets(activity).containsKey(component))
                throw new ToolException(ToolException.APP_NOT_INSTALLED, "The selected email app is unavailable.");
            Intent intent = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).setComponent(component)
                .putExtra(Intent.EXTRA_EMAIL, new String[]{request.recipient})
                .putExtra(Intent.EXTRA_SUBJECT, request.subject)
                .putExtra(Intent.EXTRA_TEXT, request.message);
            try { activity.startActivity(intent); }
            catch (ActivityNotFoundException | SecurityException error) {
                throw new ToolException(ToolException.APP_NOT_INSTALLED, "The selected email app is unavailable.");
            }
        });
    }

    static PhoneDraftTool editor(Activity activity, PhoneDraftTool.Draft draft, BooleanSupplier phoneOnly) {
        ResolveInfo target = resolve(activity, draft);
        if (target == null) return null;
        ComponentName component = componentOf(target);
        String label = target.activityInfo.applicationInfo.loadLabel(activity.getPackageManager()).toString()
            .replaceAll("[\\p{Cc}\\p{Cf}]", " ").trim();
        return new PhoneDraftTool(draft, component.getPackageName(), component.flattenToString(),
            label.isEmpty() ? component.getPackageName() : label, request -> {
                if (phoneOnly.getAsBoolean()) throw new ToolException("PHONE_ONLY", "Phone-only lock blocks phone handoffs.");
                ResolveInfo current = resolve(activity, request);
                if (current == null || !component.equals(componentOf(current)) || activity.isFinishing() || activity.isDestroyed())
                    throw new ToolException(ToolException.APP_NOT_INSTALLED, "The default phone app changed. Review the request again.");
                Intent intent = action(request).setComponent(component);
                if (request.isSms()) intent.putExtra("sms_body", request.message);
                try { activity.startActivity(intent); }
                catch (ActivityNotFoundException | SecurityException error) {
                    throw new ToolException(ToolException.APP_NOT_INSTALLED, "The selected phone app is unavailable.");
                }
            });
    }

    private static ResolveInfo resolve(Activity activity, PhoneDraftTool.Draft draft) {
        String selected;
        if (draft.isSms()) selected = Telephony.Sms.getDefaultSmsPackage(activity);
        else {
            TelecomManager telecom = activity.getSystemService(TelecomManager.class);
            selected = telecom == null ? null : telecom.getDefaultDialerPackage();
        }
        if (selected == null) return null;
        ResolveInfo resolved = activity.getPackageManager().resolveActivity(action(draft).setPackage(selected),
            PackageManager.MATCH_DEFAULT_ONLY);
        ActivityInfo target = resolved == null ? null : resolved.activityInfo;
        return target != null && target.exported && selected.equals(target.packageName) ? resolved : null;
    }

    private static Intent action(PhoneDraftTool.Draft draft) {
        return new Intent(draft.isSms() ? Intent.ACTION_SENDTO : Intent.ACTION_DIAL,
            Uri.fromParts(draft.isSms() ? "smsto" : "tel", draft.number, null));
    }

    private static ComponentName componentOf(ResolveInfo target) {
        return new ComponentName(target.activityInfo.packageName, target.activityInfo.name);
    }
}
