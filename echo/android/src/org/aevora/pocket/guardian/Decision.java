package org.aevora.pocket.guardian;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The Guardian's answer to one request. */
public final class Decision {
    public final Effect effect;
    /** The rule that decided, or null for a default, forbidden zone, stop or missing layer. */
    public final String ruleId;
    public final String reason;
    public final boolean forbiddenZone;
    /** Names of the floors that raised ALLOW to ASK_FIRST: irreversible, taint, handsOffPrivate, profileMemory, proactive. */
    public final List<String> floorsApplied;

    Decision(Effect effect, String ruleId, String reason, boolean forbiddenZone, List<String> floorsApplied) {
        this.effect = effect;
        this.ruleId = ruleId;
        this.reason = reason;
        this.forbiddenZone = forbiddenZone;
        this.floorsApplied = Collections.unmodifiableList(new ArrayList<>(floorsApplied));
    }

    static Decision block(String reason, boolean forbiddenZone) {
        return new Decision(Effect.BLOCK, null, reason, forbiddenZone, Collections.<String>emptyList());
    }

    @Override public String toString() {
        return effect + " (" + reason + ", rule=" + ruleId + ", floors=" + floorsApplied + ")";
    }
}
