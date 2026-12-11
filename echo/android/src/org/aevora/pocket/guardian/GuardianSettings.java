package org.aevora.pocket.guardian;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;

/** Shared policy state for Android controls and the action gates. */
public final class GuardianSettings {
    private static GuardianSettings shared;
    private static final String STATE = "rulesV1";
    private final RuleStore rules;
    private final PhonePrivacy authentication;
    private final RuleEngine engine;
    private final StopEpoch policyEpoch = new StopEpoch();
    private final boolean usable;
    private final Context context;
    private final String activityDatabase;

    public static synchronized GuardianSettings get(Context context) {
        if (shared == null) shared = new GuardianSettings(context.getApplicationContext(), "echo_guardian");
        return shared;
    }

    GuardianSettings(Context context, String preferencesName) {
        this.context = context.getApplicationContext();
        activityDatabase = preferencesName.equals("echo_guardian") ? "echo-guardian-activity.db" : preferencesName + ".activity.db";
        SharedPreferences preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE);
        RuleStore loaded;
        boolean ready;
        try {
            String state = preferences.getString(STATE, new RuleStore().toJson());
            loaded = RuleStore.fromJson(state, System::currentTimeMillis, next -> persist(preferences, next));
            ready = true;
        } catch (RuntimeException unreadable) {
            loaded = new RuleStore();
            try {
                for (ActionCategory category : ActionCategory.values()) loaded.setGlobal(category, Effect.BLOCK, null);
            } catch (AuthRequired impossible) { throw new IllegalStateException(impossible); }
            ready = false;
        }
        rules = loaded;
        usable = ready;
        engine = new RuleEngine(rules, SensitiveApps.defaults());
        authentication = new PhonePrivacy(context);
    }

    private static void persist(SharedPreferences preferences, String next) {
        String prior = preferences.getString(STATE, null);
        if (preferences.edit().putString(STATE, next).commit()) return;
        SharedPreferences.Editor restore = preferences.edit();
        if (prior == null) restore.remove(STATE);
        else restore.putString(STATE, prior);
        restore.apply();
        throw new IllegalStateException("Could not save the Guardian policy.");
    }

    RuleStore rules() { return rules; }
    public GuardianActivity activity() { return new GuardianActivity(context, activityDatabase); }
    public boolean available() { return usable; }
    public boolean protectedCategory(ActionCategory category) {
        return protectedCategory(null, category);
    }

    public boolean protectedCategory(String app, ActionCategory category) {
        return rules.protectedKeys().contains(new ProtectedKey(app, category, null));
    }

    public Set<String> configuredApps(ActionCategory category) {
        Set<String> apps = new LinkedHashSet<>();
        for (Rule rule : rules.rules()) if (rule.category == category && rule.app != null) apps.add(rule.app);
        for (ProtectedKey key : rules.protectedKeys()) if (key.category == category && key.app != null) apps.add(key.app);
        return apps;
    }

    public Effect effect(ActionCategory category) {
        return decision(null, category).effect;
    }

    public Decision decision(String app, ActionCategory category) {
        return engine.decide(Request.builder(app, category).build(), System.currentTimeMillis(), policyEpoch);
    }

    public RuleDuration.Kind activeDuration(Decision decision) {
        for (Rule rule : rules.rules()) if (rule.id.equals(decision.ruleId)) return rule.duration.kind;
        return RuleDuration.Kind.PERMANENT;
    }

    public void setRule(Activity activity, ActionCategory category, Effect effect, Runnable changed) {
        setRule(activity, null, category, effect, RuleDuration.PERMANENT, changed);
    }

    public void setRule(Activity activity, String app, ActionCategory category, Effect effect, RuleDuration duration, Runnable changed) {
        change(activity, "Change protected Guardian rule", proof -> rules.setScoped(app, category, effect, duration, proof), changed);
    }

    public void protect(Activity activity, ActionCategory category, boolean protect, Runnable changed) {
        protect(activity, null, category, protect, changed);
    }

    public void protect(Activity activity, String app, ActionCategory category, boolean protect, Runnable changed) {
        ProtectedKey key = new ProtectedKey(app, category, null);
        if (protect && !authentication.canProtect(activity)) {
            notify(activity, "Set up an Android screen lock to protect this rule.");
            return;
        }
        change(activity, "Remove Guardian rule protection", proof -> {
            if (protect) rules.protect(key);
            else rules.unprotect(key, proof);
        }, changed);
    }

    public void apply(Activity activity, Preset preset, Consumer<RuleStore.PresetResult> changed) {
        if (!usable) return;
        try { changed.accept(rules.applyPreset(preset, null)); }
        catch (RuntimeException failed) { notify(activity, "Could not save the Guardian preset."); }
    }

    public void cancelAuthentication() { authentication.cancelAuthentication(); }

    private interface Mutation { void apply(AuthProof proof) throws AuthRequired; }

    private void change(Activity activity, String title, Mutation mutation, Runnable changed) {
        if (!usable) return;
        try {
            mutation.apply(null);
            changed.run();
        } catch (AuthRequired request) {
            authentication.authenticate(activity, title, () -> {
                try {
                    mutation.apply(new AuthProof(request.operationHash, System.currentTimeMillis()));
                    changed.run();
                } catch (AuthRequired updated) { notify(activity, "The rules changed. Review the change again."); }
                catch (RuntimeException failed) { notify(activity, "Could not save the Guardian rule."); }
            });
        } catch (RuntimeException failed) { notify(activity, "Could not save the Guardian rule."); }
    }

    private static void notify(Activity activity, String text) {
        Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
    }
}
