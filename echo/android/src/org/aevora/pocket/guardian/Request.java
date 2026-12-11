package org.aevora.pocket.guardian;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** One action the assistant wants to take, as the Guardian sees it. Build with {@link #builder}. */
public final class Request {
    public enum SideEffect { NONE, REVERSIBLE, IRREVERSIBLE }
    public enum Origin { USER_REQUEST, ROUTINE, PROACTIVE, UI }

    public final String app;
    public final ActionCategory category;
    public final Set<Target> targets;
    public final SideEffect sideEffect;
    public final boolean handsOffPrivate;
    public final boolean tainted;
    public final boolean suspectedInjection;
    public final Origin origin;
    public final boolean memoryKindProfileOrProcedural;
    public final boolean routineAutopilot;
    /** Typing info, only meaningful for TYPE_TEXT. */
    public final boolean isSecretField;
    public final boolean textLooksSecret;
    public final boolean nodeMissing;
    public final long requestEpoch;
    public final boolean layerGranted;

    private Request(Builder b) {
        app = b.app;
        category = b.category;
        targets = Collections.unmodifiableSet(new LinkedHashSet<>(b.targets));
        sideEffect = b.sideEffect;
        handsOffPrivate = b.handsOffPrivate;
        tainted = b.tainted;
        suspectedInjection = b.suspectedInjection;
        origin = b.origin;
        memoryKindProfileOrProcedural = b.memoryKindProfileOrProcedural;
        routineAutopilot = b.routineAutopilot;
        isSecretField = b.isSecretField;
        textLooksSecret = b.textLooksSecret;
        nodeMissing = b.nodeMissing;
        requestEpoch = b.requestEpoch;
        layerGranted = b.layerGranted;
    }

    /** Defaults: no targets, no side effect, user request, epoch 0, layer granted, all flags false. */
    public static Builder builder(String app, ActionCategory category) {
        return new Builder(app, category);
    }

    public static final class Builder {
        private final String app;
        private final ActionCategory category;
        private Set<Target> targets = new LinkedHashSet<>();
        private SideEffect sideEffect = SideEffect.NONE;
        private boolean handsOffPrivate;
        private boolean tainted;
        private boolean suspectedInjection;
        private Origin origin = Origin.USER_REQUEST;
        private boolean memoryKindProfileOrProcedural;
        private boolean routineAutopilot;
        private boolean isSecretField;
        private boolean textLooksSecret;
        private boolean nodeMissing;
        private long requestEpoch;
        private boolean layerGranted = true;

        private Builder(String app, ActionCategory category) {
            if (category == null) throw new IllegalArgumentException("request needs a category");
            this.app = app;
            this.category = category;
        }

        public Builder targets(Target... value) { targets = new LinkedHashSet<>(Arrays.asList(value)); return this; }
        public Builder sideEffect(SideEffect value) { sideEffect = value; return this; }
        public Builder handsOffPrivate(boolean value) { handsOffPrivate = value; return this; }
        public Builder tainted(boolean value) { tainted = value; return this; }
        public Builder suspectedInjection(boolean value) { suspectedInjection = value; return this; }
        public Builder origin(Origin value) { origin = value; return this; }
        public Builder memoryKindProfileOrProcedural(boolean value) { memoryKindProfileOrProcedural = value; return this; }
        public Builder routineAutopilot(boolean value) { routineAutopilot = value; return this; }
        public Builder typing(boolean secretField, boolean secretText, boolean missingNode) {
            isSecretField = secretField;
            textLooksSecret = secretText;
            nodeMissing = missingNode;
            return this;
        }
        public Builder requestEpoch(long value) { requestEpoch = value; return this; }
        public Builder layerGranted(boolean value) { layerGranted = value; return this; }
        public Request build() { return new Request(this); }
    }
}
