package org.aevora.pocket.guardian;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import org.aevora.pocket.tools.ToolException;
import org.aevora.pocket.tools.Schema;

/** Reads a bounded view of active notifications on request. The listener keeps no feed. */
public final class NotificationDigest extends NotificationListenerService {
    private static final long DAY_MS = 24L * 60 * 60 * 1000;
    private static final int MAX_ENTRIES = 40, MAX_EXAMINED = 120;
    private static final SensitiveApps SENSITIVE = SensitiveApps.defaults();
    private static final Pattern CREDENTIAL_HINT = Pattern.compile(
        "\\b(?:otp|one[ -]time|verification|verif[yi]|sign[ -]in|log[ -]?in|authentication|passcode|password|security code|recovery code)\\b");
    private static final Pattern CODE_IN_TITLE = Pattern.compile("(?<!\\p{Nd})\\p{Nd}{4,8}(?!\\p{Nd})");
    private static volatile NotificationDigest connected;

    public enum Group {
        URGENT("Urgent"), REPLY_NEEDED("Reply needed"), FYI("FYI"), NOISE("Noise");
        public final String label;
        Group(String label) { this.label = label; }
    }

    public static final class Entry {
        public final Group group;
        public final String app, title;
        public final long when;
        private final ReplySource reply;

        Entry(Group group, String app, String title, long when) {
            this(group, app, title, when, null);
        }

        private Entry(Group group, String app, String title, long when, ReplySource reply) {
            this.group = group;
            this.app = app;
            this.title = title;
            this.when = when;
            this.reply = reply;
        }

        public boolean canDraft() { return reply != null; }
        public String packageName() { return reply == null ? "" : reply.app; }
    }

    private static final class ReplySource {
        final String key, app, digest;
        final long when;
        ReplySource(StatusBarNotification notice, String title, String text) {
            key = notice.getKey();
            app = notice.getPackageName();
            when = notice.getPostTime();
            digest = replyDigest(title, text);
        }
    }

    @Override public void onListenerConnected() { connected = this; }
    @Override public void onListenerDisconnected() { if (connected == this) connected = null; }
    @Override public void onDestroy() { onListenerDisconnected(); super.onDestroy(); }

    public static boolean allowedByAndroid(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        return manager != null && manager.isNotificationListenerAccessGranted(new ComponentName(context, NotificationDigest.class));
    }

    public static List<Entry> read(Context context, LocalTools guardian, GuardianSettings policy, long epoch,
                                   BooleanSupplier active) throws IOException, java.security.GeneralSecurityException, ToolException {
        NotificationDigest listener = connected;
        if (listener == null) throw new IOException("Android notification access has not connected. Try again in a moment.");
        BooleanSupplier permitted = () -> active.getAsBoolean() && guardian.current(epoch) && connected == listener
            && permittedOnPhone(context);
        return guardian.memory("notifications.list", ActionCategory.READ_NOTIFICATIONS,
            Collections.singletonMap("scope", "active notifications, previous 24 hours"), epoch, true, grant -> {
                if (!permitted.getAsBoolean()) throw new IOException("Android notification access is unavailable.");
                return listener.snapshot(policy, permitted);
            });
    }

    private static boolean permittedOnPhone(Context context) {
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        return keyguard != null && !keyguard.isDeviceLocked() && !keyguard.isKeyguardLocked() && allowedByAndroid(context);
    }

    private List<Entry> snapshot(GuardianSettings policy, BooleanSupplier permitted) throws IOException {
        StatusBarNotification[] current = getActiveNotifications();
        if (current == null) return Collections.emptyList();
        java.util.Arrays.sort(current, Comparator.comparingLong(StatusBarNotification::getPostTime).reversed());
        RankingMap rankings = getCurrentRanking();
        List<Entry> entries = new ArrayList<>();
        long cutoff = System.currentTimeMillis() - DAY_MS;
        for (int i = 0; i < current.length && i < MAX_EXAMINED && entries.size() < MAX_ENTRIES; i++) {
            if (!permitted.getAsBoolean()) throw new IOException("Reading notifications stopped.");
            StatusBarNotification item = current[i];
            String app = item.getPackageName();
            if (item.getPostTime() < cutoff) break;
            if (!android.os.Process.myUserHandle().equals(item.getUser()) || getPackageName().equals(app)
                    || SENSITIVE.isSensitive(app) || policy.decision(app, ActionCategory.READ_NOTIFICATIONS).effect == Effect.BLOCK)
                continue;
            Ranking rank = new Ranking();
            int importance = rankings != null && rankings.getRanking(item.getKey(), rank)
                ? rank.getImportance() : NotificationManager.IMPORTANCE_DEFAULT;
            try {
                Entry entry = describe(app, appLabel(app), item.getNotification(), importance, item.getPostTime());
                if (entry != null) {
                    String text = replyExcerpt(item.getNotification());
                    ReplySource source = text == null ? null : new ReplySource(item, entry.title, text);
                    entries.add(new Entry(entry.group, entry.app, entry.title, entry.when, source));
                }
            } catch (RuntimeException malformed) { /* Ignore an invalid notification from another app. */ }
        }
        if (!permitted.getAsBoolean()) throw new IOException("Reading notifications stopped.");
        return entries;
    }

    public static boolean canDraft(Entry entry, GuardianSettings policy) {
        return entry.canDraft() && policy.effect(ActionCategory.READ_NOTIFICATIONS) != Effect.BLOCK
            && policy.effect(ActionCategory.DRAFT) != Effect.BLOCK
            && policy.decision(entry.packageName(), ActionCategory.READ_NOTIFICATIONS).effect != Effect.BLOCK
            && policy.decision(entry.packageName(), ActionCategory.DRAFT).effect != Effect.BLOCK;
    }

    public static String readReplySource(Context context, LocalTools guardian, GuardianSettings policy, Entry entry,
                                         long epoch, BooleanSupplier active)
            throws IOException, java.security.GeneralSecurityException, ToolException {
        ReplySource source = entry.reply;
        NotificationDigest listener = connected;
        if (source == null || listener == null) throw new IOException("Refresh the notification digest to try again.");
        if (source.when < System.currentTimeMillis() - DAY_MS) throw changedNotification();
        BooleanSupplier allowed = () -> active.getAsBoolean() && guardian.current(epoch) && connected == listener
            && permittedOnPhone(context) && canDraft(entry, policy);
        java.util.Map<String, Object> scope = Schema.map("app", source.app, "notice", RuleStore.sha256(source.key),
            "posted", source.when, "digest", source.digest);
        return guardian.memory("notifications.reply_source", ActionCategory.READ_NOTIFICATIONS, scope, epoch, true, grant -> {
            if (!allowed.getAsBoolean()) throw new IOException("Notification access changed.");
            StatusBarNotification[] matches = listener.getActiveNotifications(new String[]{source.key});
            if (matches == null || matches.length != 1) throw changedNotification();
            StatusBarNotification match = matches[0];
            if (match == null || !source.key.equals(match.getKey()) || !source.app.equals(match.getPackageName())
                    || source.when != match.getPostTime() || !android.os.Process.myUserHandle().equals(match.getUser()))
                throw changedNotification();
            Entry current = describe(source.app, entry.app, match.getNotification(), NotificationManager.IMPORTANCE_DEFAULT, source.when);
            String text = current == null ? null : replyExcerpt(match.getNotification());
            if (text == null || !source.digest.equals(replyDigest(current.title, text))) throw changedNotification();
            if (!allowed.getAsBoolean()) throw new IOException("Notification access changed.");
            return text;
        });
    }

    private static IOException changedNotification() {
        return new IOException("This notification changed or was dismissed. Reopen the digest to see its current version.");
    }

    private static String replyDigest(String title, String text) { return RuleStore.sha256(title + "\n" + text); }

    static String replyExcerpt(Notification notification) {
        if (!Notification.CATEGORY_MESSAGE.equals(notification.category)
                && !Notification.CATEGORY_EMAIL.equals(notification.category)) return null;
        Bundle extras = notification.extras;
        if (extras == null) return null;
        CharSequence raw = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (raw == null || raw.length() == 0) raw = extras.getCharSequence(Notification.EXTRA_TEXT);
        if (raw == null || hidden(raw) || CODE_IN_TITLE.matcher(raw).find()) return null;
        String text = clean(raw.toString(), 480);
        return text.isEmpty() ? null : text;
    }

    private String appLabel(String packageName) {
        PackageManager packages = getPackageManager();
        try { return clean(packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0)).toString(), 64); }
        catch (PackageManager.NameNotFoundException invisible) { return packageName; }
    }

    static Entry describe(String app, String label, Notification notification, int importance, long when) {
        if (SENSITIVE.isSensitive(app) || notification == null || notification.visibility == Notification.VISIBILITY_SECRET
                || (notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
        Bundle extras = notification.extras;
        if (extras == null) return null;
        CharSequence title = extras.getCharSequence(Notification.EXTRA_TITLE);
        if (title == null || title.length() == 0 || hidden(title)
                || hidden(extras.getCharSequence(Notification.EXTRA_TEXT))
                || hidden(extras.getCharSequence(Notification.EXTRA_BIG_TEXT))) return null;
        CharSequence[] lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (lines != null) {
            if (lines.length > 30) return null;
            for (CharSequence line : lines) if (hidden(line)) return null;
        }
        String shown = clean(title.toString(), 100);
        if (shown.isEmpty() || CODE_IN_TITLE.matcher(title).find()) return null;
        String category = notification.category;
        Group group;
        if (Notification.CATEGORY_CALL.equals(category) || Notification.CATEGORY_ALARM.equals(category)
                || importance >= NotificationManager.IMPORTANCE_MAX) group = Group.URGENT;
        else if (Notification.CATEGORY_MESSAGE.equals(category) || Notification.CATEGORY_EMAIL.equals(category))
            group = Group.REPLY_NEEDED;
        else if (importance <= NotificationManager.IMPORTANCE_LOW || Notification.CATEGORY_PROMO.equals(category)
                || Notification.CATEGORY_TRANSPORT.equals(category)) group = Group.NOISE;
        else group = Group.FYI;
        return new Entry(group, label, shown, when);
    }

    private static boolean hidden(CharSequence text) {
        if (text == null) return false;
        if (text.length() > 4000) return true;
        String normal = clean(text.toString(), 4000);
        return SecretDetector.textLooksSecret(normal) || CREDENTIAL_HINT.matcher(normal.toLowerCase(Locale.ROOT)).find();
    }

    private static String clean(String text, int maximum) {
        String plain = text.replaceAll("[\\p{C}\\s]+", " ").trim();
        int length = plain.codePointCount(0, plain.length());
        return length <= maximum ? plain : plain.substring(0, plain.offsetByCodePoints(0, maximum - 1)) + "…";
    }
}
