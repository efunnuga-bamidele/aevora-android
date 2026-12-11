package org.aevora.pocket.guardian;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * In-memory rules and protected keys. Any change that makes a protected key more permissive at any relevant
 * (app, target) point, for any on/off mix of the temporary rules involved, needs a fresh {@link AuthProof}.
 */
public final class RuleStore {
    /** Stands for "an app no rule names". */
    static final String OTHER_APP = "\u0000other-app";
    /** More temporary rules than this on one key and the change is treated as relaxing. */
    static final int MAX_TEMPORARY_COMBINATION_BITS = 10;

    public interface Clock {
        long nowMs();
    }

    public static final class PresetResult {
        public final int applied;
        public final int skipped;

        PresetResult(int applied, int skipped) {
            this.applied = applied;
            this.skipped = skipped;
        }
    }

    private final Clock clock;
    private final Consumer<String> save;
    private volatile List<Rule> rules = Collections.emptyList();
    private volatile Set<ProtectedKey> protectedKeys = Collections.emptySet();
    private volatile long revision;

    public RuleStore(Clock clock) {
        this(clock, json -> {});
    }

    private RuleStore(Clock clock, Consumer<String> save) {
        this.clock = clock;
        this.save = save;
    }

    public RuleStore() {
        this(new Clock() {
            @Override public long nowMs() {
                return System.currentTimeMillis();
            }
        });
    }

    public List<Rule> rules() {
        return rules;
    }

    public Set<ProtectedKey> protectedKeys() {
        return protectedKeys;
    }

    long revision() { return revision; }

    /** Adds the rule, or replaces the rule with the same id. */
    public synchronized void put(Rule rule, AuthProof proof) throws AuthRequired {
        commit(withPut(rules, rule), protectedKeys, proof, operationHashPut(rule));
    }

    public synchronized void remove(String ruleId, AuthProof proof) throws AuthRequired {
        commit(without(rules, ruleId), protectedKeys, proof, operationHashRemove(ruleId));
    }

    /** Protecting is tightening and never needs proof. */
    public synchronized void protect(ProtectedKey key) {
        Set<ProtectedKey> next = new LinkedHashSet<>(protectedKeys);
        next.add(key);
        publish(rules, next);
    }

    public synchronized void unprotect(ProtectedKey key, AuthProof proof) throws AuthRequired {
        Set<ProtectedKey> next = new LinkedHashSet<>(protectedKeys);
        next.remove(key);
        commit(rules, next, proof, operationHashUnprotect(key));
    }

    /**
     * Replaces all rules with the preset's. With a proof for {@link #operationHashPreset} the whole preset applies;
     * otherwise each put (then each removal) applies only if it loosens no protected key, and the rest are skipped.
     */
    public synchronized PresetResult applyPreset(Preset preset, AuthProof proof) {
        List<Rule> target = new ArrayList<>(preset.rules);
        if (!isRelaxing(rules, target, protectedKeys, protectedKeys)
                || (proof != null && proof.redeem(operationHashPreset(preset), clock.nowMs()))) {
            publish(target, protectedKeys);
            return new PresetResult(target.size(), 0);
        }
        List<Rule> current = rules;
        int applied = 0;
        int skipped = 0;
        List<List<Rule>> steps = new ArrayList<>();
        for (Rule r : preset.rules) steps.add(Collections.singletonList(r));
        for (Rule old : rules) if (indexOf(target, old.id) < 0) steps.add(Collections.<Rule>emptyList());
        int removalIndex = 0;
        List<Rule> removals = new ArrayList<>();
        for (Rule old : rules) if (indexOf(target, old.id) < 0) removals.add(old);
        for (List<Rule> step : steps) {
            List<Rule> next = step.isEmpty() ? without(current, removals.get(removalIndex++).id) : withPut(current, step.get(0));
            if (isRelaxing(current, next, protectedKeys, protectedKeys)) {
                skipped++;
            } else {
                current = next;
                applied++;
            }
        }
        publish(current, protectedKeys);
        return new PresetResult(applied, skipped);
    }

    /** Removes a ONE_USE rule once its grant is used; no proof, the user already approved the grant. */
    synchronized boolean consume(String ruleId) {
        int i = indexOf(rules, ruleId);
        if (i < 0 || rules.get(i).duration.kind != RuleDuration.Kind.ONE_USE) return false;
        publish(without(rules, ruleId), protectedKeys);
        return true;
    }

    public synchronized String toJson() {
        return GuardianJson.storeToJson(rules, protectedKeys);
    }

    /** Loads a store saved by {@link #toJson}. The file is the app's own; no proof is needed. */
    public static RuleStore fromJson(String json, Clock clock) {
        return fromJson(json, clock, ignored -> {});
    }

    static RuleStore fromJson(String json, Clock clock, Consumer<String> save) {
        RuleStore store = new RuleStore(clock, save);
        store.rules = Collections.unmodifiableList(GuardianJson.rulesFromStore(json));
        store.protectedKeys = Collections.unmodifiableSet(GuardianJson.keysFromStore(json));
        return store;
    }

    synchronized void setGlobal(ActionCategory category, Effect effect, AuthProof proof) throws AuthRequired {
        setScoped(null, category, effect, RuleDuration.PERMANENT, proof);
    }

    synchronized void setScoped(String app, ActionCategory category, Effect effect, RuleDuration duration, AuthProof proof)
            throws AuthRequired {
        List<Rule> next = new ArrayList<>();
        for (Rule old : rules) {
            boolean sameScope = Objects.equals(old.app, app) && old.target == null && old.category == category;
            if (!sameScope || effect != null && duration.isTemporary() && !old.isTemporary()) next.add(old);
        }
        String key = (app == null ? "user:" : "user:" + app + ":") + category;
        Rule requested = effect == null ? null : new Rule(key, app, category, null, effect, duration);
        // Bind the review to the scope, requested duration and exact policy the owner reviewed.
        String operation = "scope\n" + key + "\n"
            + (requested == null ? "inherit" : GuardianJson.write(GuardianJson.ruleToMap(requested))) + "\n" + toJson();
        if (requested != null) next.add(duration.isTemporary()
            ? new Rule(key + ":" + java.util.UUID.randomUUID(), app, category, null, effect, duration) : requested);
        commit(next, protectedKeys, proof, sha256(operation));
    }

    public static String operationHashPut(Rule rule) {
        return sha256("put\n" + GuardianJson.write(GuardianJson.ruleToMap(rule)));
    }

    public static String operationHashRemove(String ruleId) {
        return sha256("remove\n" + ruleId);
    }

    public static String operationHashUnprotect(ProtectedKey key) {
        return sha256("unprotect\n" + GuardianJson.write(GuardianJson.keyToMap(key)));
    }

    public static String operationHashPreset(Preset preset) {
        List<Object> list = new ArrayList<>();
        for (Rule r : preset.rules) list.add(GuardianJson.ruleToMap(r));
        return sha256("preset\n" + preset.name + "\n" + GuardianJson.write(list));
    }

    private void commit(List<Rule> nextRules, Set<ProtectedKey> nextKeys, AuthProof proof, String hash) throws AuthRequired {
        if (isRelaxing(rules, nextRules, protectedKeys, nextKeys)
                && (proof == null || !proof.redeem(hash, clock.nowMs()))) {
            throw new AuthRequired(hash);
        }
        publish(nextRules, nextKeys);
    }

    private void publish(List<Rule> nextRules, Set<ProtectedKey> nextKeys) {
        List<Rule> immutableRules = Collections.unmodifiableList(new ArrayList<>(nextRules));
        Set<ProtectedKey> immutableKeys = Collections.unmodifiableSet(new LinkedHashSet<>(nextKeys));
        save.accept(GuardianJson.storeToJson(immutableRules, immutableKeys));
        revision++;
        rules = immutableRules;
        protectedKeys = immutableKeys;
    }

    static boolean isRelaxing(List<Rule> before, List<Rule> after, Set<ProtectedKey> keysBefore, Set<ProtectedKey> keysAfter) {
        if (!keysAfter.containsAll(keysBefore)) return true;
        for (ProtectedKey key : keysBefore) {
            if (relaxesKey(before, after, key)) return true;
        }
        return false;
    }

    private static boolean relaxesKey(List<Rule> before, List<Rule> after, ProtectedKey key) {
        Set<String> apps = new LinkedHashSet<>();
        Set<Target> targets = new LinkedHashSet<>();
        Map<String, Map<RuleDuration, Integer>> temporaryBits = new LinkedHashMap<>();
        int bitCount = 0;
        if (key.app != null) apps.add(key.app); else apps.add(OTHER_APP);
        if (key.target != null) targets.add(key.target); else targets.add(null);
        List<Rule> involved = new ArrayList<>(before);
        involved.addAll(after);
        for (Rule r : involved) {
            if (r.category != key.category) continue;
            if (key.app == null && r.app != null) apps.add(r.app);
            if (key.target == null && r.target != null) targets.add(r.target);
            if (r.isTemporary()) {
                Map<RuleDuration, Integer> versions = temporaryBits.computeIfAbsent(r.id, id -> new LinkedHashMap<>());
                if (!versions.containsKey(r.duration)) versions.put(r.duration, bitCount++);
            }
        }
        if (bitCount > MAX_TEMPORARY_COMBINATION_BITS) return true;
        int[] implications = new int[bitCount];
        for (Map<RuleDuration, Integer> versions : temporaryBits.values()) {
            for (Map.Entry<RuleDuration, Integer> from : versions.entrySet()) {
                for (Map.Entry<RuleDuration, Integer> to : versions.entrySet()) {
                    if (to.getKey().covers(from.getKey())) implications[from.getValue()] |= 1 << to.getValue();
                }
            }
        }
        combinations: for (int mask = 0; mask < (1 << bitCount); mask++) {
            for (int bit = 0; bit < bitCount; bit++) {
                if ((mask & (1 << bit)) != 0 && (mask & implications[bit]) != implications[bit]) continue combinations;
            }
            RuleEngine.Activity active = new Mask(temporaryBits, mask);
            for (String app : apps) {
                for (Target t : targets) {
                    Effect was = RuleEngine.resolve(before, app, key.category, t, active).effect;
                    Effect now = RuleEngine.resolve(after, app, key.category, t, active).effect;
                    if (was.moreRestrictiveThan(now)) return true;
                }
            }
        }
        return false;
    }

    private static final class Mask implements RuleEngine.Activity {
        private final Map<String, Map<RuleDuration, Integer>> bits;
        private final int mask;

        Mask(Map<String, Map<RuleDuration, Integer>> bits, int mask) {
            this.bits = bits;
            this.mask = mask;
        }

        @Override public boolean isActive(Rule rule) {
            if (!rule.isTemporary()) return true;
            Map<RuleDuration, Integer> versions = bits.get(rule.id);
            Integer bit = versions == null ? null : versions.get(rule.duration);
            return bit == null || (mask & (1 << bit)) != 0;
        }
    }

    private static List<Rule> withPut(List<Rule> list, Rule rule) {
        List<Rule> next = new ArrayList<>(list);
        int i = indexOf(next, rule.id);
        if (i >= 0) next.set(i, rule); else next.add(rule);
        return next;
    }

    private static List<Rule> without(List<Rule> list, String id) {
        List<Rule> next = new ArrayList<>(list);
        int i = indexOf(next, id);
        if (i >= 0) next.remove(i);
        return next;
    }

    private static int indexOf(List<Rule> list, String id) {
        for (int i = 0; i < list.size(); i++) if (list.get(i).id.equals(id)) return i;
        return -1;
    }

    static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format("%02x", b & 0xff));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 missing", e);
        }
    }
}
