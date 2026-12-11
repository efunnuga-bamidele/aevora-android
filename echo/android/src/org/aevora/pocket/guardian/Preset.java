package org.aevora.pocket.guardian;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A named whole rule set. Applying one replaces the current rules (see {@link RuleStore#applyPreset}). */
public final class Preset {
    public final String name;
    public final List<Rule> rules;

    private Preset(String name, List<Rule> rules) {
        this.name = name;
        this.rules = Collections.unmodifiableList(rules);
    }

    /** Talk only: everything but COMPUTE and READ_MEMORY blocked. */
    public static Preset conversation() {
        List<Rule> rules = new ArrayList<>();
        for (ActionCategory c : ActionCategory.values()) {
            if (c != ActionCategory.COMPUTE && c != ActionCategory.READ_MEMORY) rules.add(all("conversation", c, Effect.BLOCK));
        }
        return new Preset("CONVERSATION", rules);
    }

    /** Looks but does not act: reads (READ_* except memory, CAMERA, WEB) ask first, actions blocked. */
    public static Preset observer() {
        List<Rule> rules = new ArrayList<>();
        for (ActionCategory c : ActionCategory.values()) {
            if (c == ActionCategory.COMPUTE || c == ActionCategory.READ_MEMORY) continue;
            boolean observes = c.isRead() || c == ActionCategory.CAMERA || c == ActionCategory.WEB;
            rules.add(all("observer", c, observes ? Effect.ASK_FIRST : Effect.BLOCK));
        }
        return new Preset("OBSERVER", rules);
    }

    /** Defaults, with sends, posts and deletes pinned to ASK_FIRST so autopilot cannot lift them. */
    public static Preset assistant() {
        return new Preset("ASSISTANT", assistantRules("assistant"));
    }

    /** ASSISTANT plus TAP, TYPE_TEXT and READ_SCREEN allowed in the listed apps. */
    public static Preset operator(List<String> apps) {
        List<Rule> rules = assistantRules("operator");
        List<String> sorted = new ArrayList<>(apps);
        Collections.sort(sorted);
        for (String app : sorted) {
            for (ActionCategory c : new ActionCategory[] {ActionCategory.TAP, ActionCategory.TYPE_TEXT, ActionCategory.READ_SCREEN}) {
                rules.add(new Rule("preset:operator:" + app + ":" + c, app, c, null, Effect.ALLOW, RuleDuration.PERMANENT));
            }
        }
        return new Preset("OPERATOR", rules);
    }

    /** ASSISTANT plus RUN_ROUTINE allowed. */
    public static Preset autopilot() {
        List<Rule> rules = assistantRules("autopilot");
        rules.add(all("autopilot", ActionCategory.RUN_ROUTINE, Effect.ALLOW));
        return new Preset("AUTOPILOT", rules);
    }

    private static List<Rule> assistantRules(String prefix) {
        List<Rule> rules = new ArrayList<>();
        for (ActionCategory c : new ActionCategory[] {ActionCategory.SEND, ActionCategory.POST, ActionCategory.DELETE}) {
            rules.add(all(prefix, c, Effect.ASK_FIRST));
        }
        return rules;
    }

    private static Rule all(String prefix, ActionCategory c, Effect e) {
        return new Rule("preset:" + prefix + ":" + c, null, c, null, e, RuleDuration.PERMANENT);
    }
}
