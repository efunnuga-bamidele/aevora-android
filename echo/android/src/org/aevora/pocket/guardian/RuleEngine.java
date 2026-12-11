package org.aevora.pocket.guardian;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Decides ALLOW / ASK_FIRST / BLOCK for one request. Order: stop, forbidden zones, layer, rules, floors, autopilot. */
public final class RuleEngine {
    static final String TAINT_FLOOR = "taint";

    private final RuleStore store;
    private final SensitiveApps sensitiveApps;

    public RuleEngine(RuleStore store, SensitiveApps sensitiveApps) {
        this.store = store;
        this.sensitiveApps = sensitiveApps;
    }

    public Decision decide(Request req, long nowMs, StopEpoch epochState) {
        if (req.requestEpoch < epochState.current()) return Decision.block("stopped", false);
        String forbidden = forbiddenZone(req);
        if (forbidden != null) return Decision.block(forbidden, true);
        if (!req.layerGranted) return Decision.block("layer not granted", false);

        Resolution base = resolveTargets(store.rules(), req.app, req.category, req.targets, new ActiveAt(nowMs));
        if (base.effect == Effect.BLOCK) return new Decision(Effect.BLOCK, ruleId(base), reason(base), false, new ArrayList<String>());

        List<String> floors = floors(req, base);
        Effect effect = base.effect;
        List<String> applied = new ArrayList<>();
        if (effect == Effect.ALLOW && !floors.isEmpty()) {
            effect = Effect.ASK_FIRST;
            applied = floors;
        }
        boolean askFromDefaultOrFloor = base.rule == null || base.effect == Effect.ALLOW;
        if (req.origin == Request.Origin.ROUTINE && req.routineAutopilot
                && effect == Effect.ASK_FIRST && askFromDefaultOrFloor && !floors.contains(TAINT_FLOOR)) {
            return new Decision(Effect.ALLOW, ruleId(base), reason(base) + "; autopilot", false, applied);
        }
        String why = applied.isEmpty() ? reason(base) : reason(base) + "; floors " + applied;
        return new Decision(effect, ruleId(base), why, false, applied);
    }

    /** Called by the grant issuer once a ONE_USE rule's grant is used. Returns false if no such one-use rule. */
    public boolean consume(String ruleId) {
        return store.consume(ruleId);
    }

    private String forbiddenZone(Request req) {
        if (req.category == ActionCategory.PURCHASE) return "purchases are never automated";
        if (req.category == ActionCategory.READ_SCREEN && req.app != null
                && (req.app.equals("com.android.settings") || req.app.equals("com.android.systemui")
                    || req.app.endsWith(".permissioncontroller"))) return "system security screen";
        if (req.category == ActionCategory.TYPE_TEXT && (req.isSecretField || req.textLooksSecret || req.nodeMissing)) {
            return "typing into a secret or unknown field";
        }
        boolean screenAction = req.category == ActionCategory.READ_SCREEN || req.category == ActionCategory.TAP
                || req.category == ActionCategory.TYPE_TEXT;
        if (screenAction && sensitiveApps.isSensitive(req.app)) return "sensitive app";
        return null;
    }

    private static List<String> floors(Request req, Resolution base) {
        List<String> floors = new ArrayList<>();
        boolean explicitAllow = base.rule != null && base.rule.effect == Effect.ALLOW;
        if (req.sideEffect == Request.SideEffect.IRREVERSIBLE && !explicitAllow) floors.add("irreversible");
        boolean riskyCategory = req.category.severity >= 4 || req.category == ActionCategory.WEB;
        if ((req.tainted || req.suspectedInjection) && riskyCategory) floors.add(TAINT_FLOOR);
        if (req.handsOffPrivate) floors.add("handsOffPrivate");
        if (req.category == ActionCategory.WRITE_MEMORY && req.memoryKindProfileOrProcedural
                && req.origin != Request.Origin.UI) {
            floors.add("profileMemory");
        }
        if (req.origin == Request.Origin.PROACTIVE && req.category.ordinal() > ActionCategory.READ_MEMORY.ordinal()) {
            floors.add("proactive");
        }
        return floors;
    }

    private static String ruleId(Resolution r) {
        return r.rule == null ? null : r.rule.id;
    }

    private static String reason(Resolution r) {
        return r.rule == null ? "default for " + r.category : "rule " + r.rule.id;
    }

    /** Which temporary rules count as on. */
    interface Activity {
        boolean isActive(Rule rule);
    }

    static final class ActiveAt implements Activity {
        private final long nowMs;

        ActiveAt(long nowMs) {
            this.nowMs = nowMs;
        }

        @Override public boolean isActive(Rule rule) {
            return rule.duration.isActive(nowMs);
        }
    }

    static final class Resolution {
        final Effect effect;
        final Rule rule;
        final ActionCategory category;

        Resolution(Effect effect, Rule rule, ActionCategory category) {
            this.effect = effect;
            this.rule = rule;
            this.category = category;
        }
    }

    /** Per target, then the most restrictive; on a tie a default wins so the explicit-ALLOW exemption stays narrow. */
    static Resolution resolveTargets(List<Rule> rules, String app, ActionCategory cat, Set<Target> targets, Activity active) {
        if (targets.isEmpty()) return resolve(rules, app, cat, null, active);
        Resolution worst = null;
        for (Target t : targets) {
            Resolution r = resolve(rules, app, cat, t, active);
            if (worst == null || r.effect.moreRestrictiveThan(worst.effect) || (r.effect == worst.effect && r.rule == null)) {
                worst = r;
            }
        }
        return worst;
    }

    /** Rule matching plus defaults, no floors: most specific, then active temporary, then most restrictive. */
    static Resolution resolve(List<Rule> rules, String app, ActionCategory cat, Target target, Activity active) {
        Rule best = null;
        for (Rule r : rules) {
            if (!matches(r, app, cat, target) || !active.isActive(r)) continue;
            if (best == null || outranks(r, best)) best = r;
        }
        if (best != null) return new Resolution(best.effect, best, cat);
        return new Resolution(cat.allowedByDefault() ? Effect.ALLOW : Effect.ASK_FIRST, null, cat);
    }

    private static boolean matches(Rule r, String app, ActionCategory cat, Target target) {
        if (r.category != cat) return false;
        if (r.app != null && !r.app.equals(app)) return false;
        return r.target == null || (target != null && target.coveredBy(r.target));
    }

    private static boolean outranks(Rule a, Rule b) {
        if (a.specificity() != b.specificity()) return a.specificity() > b.specificity();
        if (a.isTemporary() != b.isTemporary()) return a.isTemporary();
        return a.effect.moreRestrictiveThan(b.effect);
    }
}
