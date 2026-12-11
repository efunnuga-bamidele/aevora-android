package org.aevora.pocket.guardian;

import org.aevora.pocket.guardian.ActionAudit.Details;
import org.aevora.pocket.guardian.ActionAudit.Reason;
import org.aevora.pocket.guardian.ActionAudit.Status;
import org.aevora.pocket.tools.ActionPlan;
import org.aevora.pocket.tools.AlarmTool;
import org.aevora.pocket.tools.CalculateTool;
import org.aevora.pocket.tools.CalendarDraftTool;
import org.aevora.pocket.tools.Category;
import org.aevora.pocket.tools.HandOff;
import org.aevora.pocket.tools.NetworkUse;
import org.aevora.pocket.tools.OpenAppTool;
import org.aevora.pocket.tools.PhoneDraftTool;
import org.aevora.pocket.tools.EmailDraftTool;
import org.aevora.pocket.tools.MapHandoffTool;
import org.aevora.pocket.tools.PlayStoreTool;
import org.aevora.pocket.tools.Schema;
import org.aevora.pocket.tools.SideEffect;
import org.aevora.pocket.tools.Tool;
import org.aevora.pocket.tools.TimerTool;
import org.aevora.pocket.tools.ToolArguments;
import org.aevora.pocket.tools.ToolContext;
import org.aevora.pocket.tools.ToolException;
import org.aevora.pocket.tools.ToolRegistry;
import org.aevora.pocket.tools.ToolResult;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Guardian entry point for local arithmetic and explicitly confirmed phone actions. */
public final class LocalTools {
    private static final Set<Target> TARGETS = Collections.emptySet();
    private static final long LIFETIME_MS = 10_000;
    private final ToolRegistry registry;
    private final ToolRegistry planRegistry;
    private final TimerTool timer;
    private final OpenAppTool.Resolver apps;
    private final AlarmTool.Resolver alarms;
    private final MapHandoffTool.Resolver maps;
    private final CalendarDraftTool.Resolver calendars;
    private final ActionGrants grants;
    private final StopEpoch stop;
    private final RuleStore rules;
    private final RuleEngine engine;
    private final ActionAudit audit;

    static final long CONFIRM_NANOS = TimeUnit.MINUTES.toNanos(1);
    public static final long PLAN_RESUME_MS = TimeUnit.MINUTES.toMillis(5);
    private static final String SCREEN_TOOL = "screen.snapshot";
    public static final long LIVE_SCREEN_MS = 45_000;

    private enum ScreenScope { FRAME, LIVE, LABELS }

    public static final class ScreenApproval {
        public final String appPackage;
        public final boolean live;
        public final boolean labels;
        private final LocalTools owner;
        private final long epoch;
        private final String request;
        private final long created = System.nanoTime();
        private final AtomicBoolean claimed = new AtomicBoolean();
        private final AtomicBoolean cancelled = new AtomicBoolean();

        private ScreenApproval(LocalTools owner, String appPackage, long epoch, ScreenScope scope, String request) {
            this.owner = owner;
            this.appPackage = appPackage;
            this.epoch = epoch;
            this.request = request;
            this.live = scope == ScreenScope.LIVE;
            this.labels = scope == ScreenScope.LABELS;
        }

        public boolean pending() { return current() && !claimed.get(); }
        public void dismiss() {
            if (cancelled.compareAndSet(false, true) && claimed.compareAndSet(false, true))
                owner.noteClosed(request, ActionCategory.READ_SCREEN, appPackage, epoch);
        }

        private boolean current() {
            return !cancelled.get() && owner.current(epoch) && System.nanoTime() - created < CONFIRM_NANOS;
        }
    }

    public static final class ScreenAccess implements AutoCloseable {
        private final ScreenApproval approval;
        private final int window;
        private final ActionGrants.Grant grant;
        private final long revision;
        private final boolean oneUse;
        private final String request;
        private final long created = System.nanoTime();
        private final AtomicBoolean closed = new AtomicBoolean();

        private ScreenAccess(ScreenApproval approval, int window, ActionGrants.Grant grant, long revision, boolean oneUse,
                             String request) {
            this.approval = approval;
            this.window = window;
            this.grant = grant;
            this.revision = revision;
            this.oneUse = oneUse;
            this.request = request;
        }

        public boolean allows(String observedApp, int observedWindow) {
            return !closed.get() && approval.current() && approval.appPackage.equals(observedApp)
                && window == observedWindow && System.nanoTime() - created < TimeUnit.MILLISECONDS.toNanos(screenLifetime(approval))
                && approval.owner.rules.revision() == revision
                && (oneUse || approval.owner.decide(ActionCategory.READ_SCREEN, observedApp, approval.epoch).effect != Effect.BLOCK);
        }

        @Override public void close() {
            if (closed.compareAndSet(false, true)) approval.owner.grants.close(grant);
        }

        public void finish(boolean completed) {
            if (!closed.compareAndSet(false, true)) return;
            approval.owner.grants.close(grant);
            approval.owner.noteOutcome(request, ActionCategory.READ_SCREEN, completed, approval.appPackage,
                approval.owner.current(approval.epoch) ? Reason.FAILED : Reason.STOPPED);
        }
    }

    public static final class TimerApproval {
        public final String summary;
        private final LocalTools owner;
        private final Map<String, Object> snapshot;
        private final String request, step;
        private final long epoch, created;
        private final AtomicBoolean used = new AtomicBoolean();
        private volatile String completed;
        private java.util.function.BiConsumer<Boolean, Reason> planOutcome = (ok, reason) -> {};

        private TimerApproval(LocalTools owner, String summary, Map<String, Object> snapshot, long epoch, String request, String step) {
            this.owner = owner;
            this.summary = summary;
            this.snapshot = snapshot;
            this.epoch = epoch;
            this.request = request;
            this.step = step;
            this.created = System.nanoTime();
        }

        public void dismiss() {
            if (used.compareAndSet(false, true)) {
                owner.noteClosed(request, ActionCategory.CREATE_EVENT, owner.timer.destinationPackage, epoch);
                planOutcome.accept(false, owner.closedReason(epoch));
            }
        }
    }

    public static final class PlanReview {
        public final String goal;
        public final List<String> actions;
        public final List<String> appPackages;
        private final LocalTools owner;
        private final ActionPlan plan;
        private final Map<String, Object> routine;
        private final Map<String, BoundHandoff> handoffs;
        private final long epoch, created = System.nanoTime();
        private final AtomicBoolean used = new AtomicBoolean();

        private PlanReview(LocalTools owner, ActionPlan plan, long epoch, List<String> actions, Map<String, Object> routine,
                           Map<String, BoundHandoff> handoffs) {
            this.owner = owner;
            this.plan = plan;
            this.epoch = epoch;
            this.goal = plan.goal;
            this.actions = Collections.unmodifiableList(actions);
            this.routine = routine;
            this.handoffs = Collections.unmodifiableMap(handoffs);
            List<String> packages = new java.util.ArrayList<>();
            for (BoundHandoff handoff : handoffs.values()) {
                if (OpenAppTool.NAME.equals(handoff.tool.spec.name)) packages.add(handoff.destination);
            }
            this.appPackages = Collections.unmodifiableList(packages);
        }

        public void dismiss() { used.set(true); }
    }

    public static final class PlanRun {
        public final String summary;
        public final TimerApproval timer;
        public final HandoffApproval handoff;
        private final Continuation next;

        private PlanRun(String summary, TimerApproval timer) {
            this(summary, timer, null, null);
        }

        private PlanRun(String summary, TimerApproval timer, HandoffApproval handoff, Continuation next) {
            this.summary = summary;
            this.timer = timer;
            this.handoff = handoff;
            this.next = next;
        }

        public boolean hasRemaining() { return next != null; }
        public long resumeTimeMillis() {
            return next == null ? 0 : Math.max(0, PLAN_RESUME_MS - TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - next.created));
        }
    }

    private static final class BoundHandoff {
        final Tool tool;
        final Map<String, Object> arguments;
        final String name, destination;
        final ActionCategory category;

        BoundHandoff(Tool tool, Map<String, Object> arguments, String name, String destination, ActionCategory category) {
            this.tool = tool;
            this.arguments = arguments;
            this.name = name;
            this.destination = destination;
            this.category = category;
        }
    }

    private static final class Continuation {
        final PlanReview review;
        final String request;
        final int index;
        final long created = System.nanoTime();
        final AtomicBoolean used = new AtomicBoolean();

        Continuation(PlanReview review, String request, int index) {
            this.review = review;
            this.request = request;
            this.index = index;
        }
    }

    LocalTools(ActionGrants grants, StopEpoch stop, RuleStore rules) {
        this(grants, stop, rules, null);
    }

    LocalTools(ActionGrants grants, StopEpoch stop, RuleStore rules, TimerTool timer) {
        this(grants, stop, rules, timer, (request, category, status, destination, details) -> {});
    }

    LocalTools(ActionGrants grants, StopEpoch stop, RuleStore rules, TimerTool timer, ActionAudit audit) {
        this(grants, stop, rules, timer, audit, null);
    }

    LocalTools(ActionGrants grants, StopEpoch stop, RuleStore rules, TimerTool timer, ActionAudit audit,
               OpenAppTool.Resolver apps) {
        this(grants, stop, rules, timer, audit, apps, null);
    }

    LocalTools(ActionGrants grants, StopEpoch stop, RuleStore rules, TimerTool timer, ActionAudit audit,
               OpenAppTool.Resolver apps, AlarmTool.Resolver alarms) {
        this(grants, stop, rules, timer, audit, apps, alarms, null);
    }

    LocalTools(ActionGrants grants, StopEpoch stop, RuleStore rules, TimerTool timer, ActionAudit audit,
               OpenAppTool.Resolver apps, AlarmTool.Resolver alarms, MapHandoffTool.Resolver maps) {
        this(grants, stop, rules, timer, audit, apps, alarms, maps, null);
    }

    LocalTools(ActionGrants grants, StopEpoch stop, RuleStore rules, TimerTool timer, ActionAudit audit,
               OpenAppTool.Resolver apps, AlarmTool.Resolver alarms, MapHandoffTool.Resolver maps,
               CalendarDraftTool.Resolver calendars) {
        this.timer = timer;
        this.apps = apps;
        this.alarms = alarms;
        this.maps = maps;
        this.calendars = calendars;
        this.registry = ToolRegistry.withTools(timer == null ? Collections.singletonList(new CalculateTool())
            : Arrays.asList(new CalculateTool(), timer));
        List<org.aevora.pocket.tools.ToolSpec> planSpecs = new java.util.ArrayList<>(registry.all());
        if (apps != null) planSpecs.add(OpenAppTool.PLAN_SPEC);
        if (alarms != null) planSpecs.add(AlarmTool.PLAN_SPEC);
        if (maps != null) planSpecs.add(MapHandoffTool.PLAN_SPEC);
        if (calendars != null) planSpecs.add(CalendarDraftTool.PLAN_SPEC);
        this.planRegistry = new ToolRegistry(planSpecs);
        this.grants = grants;
        this.stop = stop;
        this.rules = rules;
        this.engine = new RuleEngine(rules, SensitiveApps.defaults());
        this.audit = audit;
    }

    public ToolResult calculate(String expression, long epoch) {
        return calculate(expression, epoch, false);
    }

    public ToolResult calculate(String expression, long epoch, boolean confirmed) {
        return execute(CalculateTool.NAME, Collections.singletonMap("expression", expression), epoch, confirmed);
    }

    public ScreenApproval prepareScreen(String appPackage, long epoch) throws ToolException {
        return prepareScreen(appPackage, epoch, ScreenScope.FRAME);
    }

    public ScreenApproval prepareLiveScreen(String appPackage, long epoch) throws ToolException {
        return prepareScreen(appPackage, epoch, ScreenScope.LIVE);
    }

    public ScreenApproval prepareScreenLabels(String appPackage, long epoch) throws ToolException {
        return prepareScreen(appPackage, epoch, ScreenScope.LABELS);
    }

    private ScreenApproval prepareScreen(String appPackage, long epoch, ScreenScope scope) throws ToolException {
        if (!current(epoch)) throw new ToolException("STOPPED", "Stopped");
        if (appPackage == null || appPackage.length() > 255 || !appPackage.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+"))
            throw new ToolException(ToolException.INVALID_INPUT, "Choose one app to read.");
        Decision decision = decide(ActionCategory.READ_SCREEN, appPackage, epoch);
        String request = UUID.randomUUID().toString();
        boolean blocked = decision.effect == Effect.BLOCK;
        try {
            audit.append(request, ActionCategory.READ_SCREEN, blocked ? Status.BLOCKED : Status.REVIEW,
                appPackage, Details.decision(decision));
        } catch (IOException unavailable) {
            if (!blocked) throw new ToolException(ToolException.GRANT_INVALID, "Guardian could not record the screen review.");
        }
        if (blocked) throw new ToolException("GUARDIAN_BLOCKED", "Guardian blocks reading that app.");
        try {
            if (scope == ScreenScope.LIVE) requireRepeatableRule(decision);
        } catch (ToolException denied) {
            noteOutcome(request, ActionCategory.READ_SCREEN, false, appPackage, Details.failure(denied.code));
            throw denied;
        }
        return new ScreenApproval(this, appPackage, epoch, scope, request);
    }

    private void requireRepeatableRule(Decision decision) throws ToolException {
        for (Rule rule : rules.rules())
            if (rule.id.equals(decision.ruleId) && rule.duration.kind == RuleDuration.Kind.ONE_USE)
                throw new ToolException("APPROVAL_REQUIRED", "That Guardian rule allows a single capture. Use App screen.");
    }

    private static long screenLifetime(ScreenApproval approval) { return approval.live ? LIVE_SCREEN_MS : LIFETIME_MS; }

    /** Redeems the explicitly approved app and exact active Android window before reading it. */
    public ScreenAccess redeemScreen(ScreenApproval approval, String observedApp, int window)
            throws ToolException, IOException, GeneralSecurityException {
        if (approval == null || approval.owner != this || !approval.pending()
                || !approval.appPackage.equals(observedApp) || window < 0 || !approval.claimed.compareAndSet(false, true))
            throw new ToolException(ToolException.GRANT_INVALID, "Open the selected app and approve a new screen read.");
        String request = approval.request;
        Map<String, Object> arguments = Schema.map("app", observedApp, "window", (long)window,
            "scope", approval.live ? "live_local_window" : approval.labels ? "local_accessibility_labels" : "single_local_frame");
        ActionGrants.Grant grant = null;
        boolean handedOff = false;
        long revision;
        boolean oneUse;
        try {
            synchronized (rules) {
                Decision decision = decide(ActionCategory.READ_SCREEN, observedApp, approval.epoch);
                noteDecision(request, ActionCategory.READ_SCREEN, observedApp, decision, true);
                if (decision.effect == Effect.BLOCK || !approval.current())
                    throw new ToolException("GUARDIAN_BLOCKED", "Guardian blocks reading that app.");
                if (approval.live) requireRepeatableRule(decision);
                grant = grants.issue(request, null, approval.epoch, screenLifetime(approval), ActionCategory.READ_SCREEN,
                    SCREEN_TOOL, arguments, observedApp, TARGETS);
                oneUse = decision.ruleId != null && engine.consume(decision.ruleId);
                revision = rules.revision();
            }
            if (grants.redeem(grant, request, null, SCREEN_TOOL, arguments, observedApp, TARGETS) != ActionGrants.Result.REDEEMED
                    || !approval.current())
                throw new ToolException(ToolException.GRANT_INVALID, "The screen approval ended.");
            ScreenAccess access = new ScreenAccess(approval, window, grant, revision, oneUse, request);
            handedOff = true;
            return access;
        } finally {
            if (!handedOff) grants.close(grant);
        }
    }

    public TimerApproval prepareTimer(int seconds, long epoch) throws ToolException {
        return prepareTimer(seconds, epoch, UUID.randomUUID().toString(), null);
    }

    private TimerApproval prepareTimer(int seconds, long epoch, String request, String step) throws ToolException {
        if (timer == null) throw new ToolException(ToolException.APP_NOT_INSTALLED, "No Clock app is configured to set timers.");
        if (epoch != stop.current()) throw new ToolException("STOPPED", "Stopped");
        Map<String, Object> snapshot = ToolArguments.snapshot(Collections.singletonMap("seconds", seconds));
        List<String> errors = timer.spec.check(snapshot);
        if (!errors.isEmpty()) throw new ToolException(ToolException.INVALID_INPUT, "Use a timer from 1 second to 24 hours.");
        Decision decision = decide(ActionCategory.CREATE_EVENT, timer.destinationPackage, epoch);
        boolean blocked = decision.effect == Effect.BLOCK;
        try { audit.append(request, ActionCategory.CREATE_EVENT, blocked ? Status.BLOCKED : Status.REVIEW,
            timer.destinationPackage, Details.decision(decision)); }
        catch (IOException unavailable) {
            throw new ToolException(ToolException.GRANT_INVALID, "Guardian could not record the timer review.");
        }
        if (blocked)
            throw new ToolException("GUARDIAN_BLOCKED", "Guardian blocked this timer.");
        return new TimerApproval(this, timer.spec.summarise(snapshot), snapshot, epoch, request, step);
    }

    /** Called by the affirmative button on the Guardian confirmation dialog. */
    public ToolResult approveTimer(TimerApproval approval) {
        if (approval == null || approval.owner != this || !approval.used.compareAndSet(false, true))
            return ToolResult.failure(ToolException.GRANT_INVALID, "This timer approval is closed.");
        if (System.nanoTime() - approval.created >= CONFIRM_NANOS) {
            noteOutcome(approval.request, ActionCategory.CREATE_EVENT, false, timer.destinationPackage, Reason.EXPIRED);
            approval.planOutcome.accept(false, Reason.EXPIRED);
            return ToolResult.failure("EXPIRED", "This approval expired. Ask for the timer again.");
        }
        ToolResult result = execute(timer, approval.snapshot, approval.epoch, timer.destinationPackage, ActionCategory.CREATE_EVENT,
            true, approval.request, approval.step);
        if (result.ok) approval.completed = result.summary;
        approval.planOutcome.accept(result.ok, Details.failure(result.errorCode));
        return result;
    }

    public final class HandoffApproval {
        public final String name;
        public final String destination;
        private final Tool tool;
        private final Map<String, Object> arguments;
        private final ActionCategory category;
        private final String request, step;
        private final long epoch, created = System.nanoTime();
        private final AtomicBoolean used = new AtomicBoolean();
        private volatile String completed;
        private java.util.function.BiConsumer<Boolean, Reason> planOutcome = (ok, reason) -> {};

        private HandoffApproval(Tool tool, Map<String, Object> arguments, String name, String destination,
                                ActionCategory category, String request, String step, long epoch) {
            this.name = name;
            this.destination = destination;
            this.tool = tool;
            this.arguments = ToolArguments.snapshot(arguments);
            this.category = category;
            this.request = request;
            this.step = step;
            this.epoch = epoch;
        }

        public void dismiss() {
            if (used.compareAndSet(false, true)) {
                noteClosed(request, category, destination, epoch);
                planOutcome.accept(false, closedReason(epoch));
            }
        }

        public long reviewTimeRemainingMillis() {
            long remaining = Math.max(0L, CONFIRM_NANOS - (System.nanoTime() - created));
            return TimeUnit.NANOSECONDS.toMillis(remaining + 999_999L);
        }

        public boolean expireIfDue() {
            return expireIfDue(System.nanoTime());
        }

        boolean expireIfDue(long nowNanos) {
            if (nowNanos - created < CONFIRM_NANOS || !used.compareAndSet(false, true)) return false;
            recordExpired();
            return true;
        }

        private void recordExpired() {
            Reason reason = current(epoch) ? Reason.EXPIRED : Reason.STOPPED;
            noteOutcome(request, category, false, destination, reason);
            planOutcome.accept(false, reason);
        }

        public boolean isAlarm() { return AlarmTool.NAME.equals(tool.spec.name); }
        public boolean isMap() { return isDirections() || MapHandoffTool.SEARCH_NAME.equals(tool.spec.name); }
        public boolean isDirections() { return MapHandoffTool.DIRECTIONS_NAME.equals(tool.spec.name); }
        public boolean isCalendar() { return CalendarDraftTool.NAME.equals(tool.spec.name); }
        public String details() { return tool.spec.summarise(arguments); }

        public ToolResult approve() {
            if (!used.compareAndSet(false, true))
                return ToolResult.failure(ToolException.GRANT_INVALID, "This approval ended. Make the request again.");
            if (System.nanoTime() - created >= CONFIRM_NANOS) {
                recordExpired();
                return ToolResult.failure(ToolException.GRANT_INVALID, "This approval ended. Make the request again.");
            }
            ToolResult result = execute(tool, arguments, epoch, destination, category, true, request, step);
            if (result.ok) completed = result.summary;
            planOutcome.accept(result.ok, Details.failure(result.errorCode));
            return result;
        }
    }

    public HandoffApproval reviewApp(OpenAppTool tool, long epoch) throws ToolException {
        return reviewHandoff(tool, tool.arguments, tool.label, tool.destination, ActionCategory.OPEN,
            "Guardian blocked opening this app.", epoch);
    }

    public HandoffApproval reviewPlay(PlayStoreTool tool, long epoch) throws ToolException {
        return reviewHandoff(tool, tool.arguments, "Google Play", PlayStoreTool.DESTINATION, ActionCategory.WEB,
            "Guardian blocked this Google Play lookup.", epoch);
    }

    public HandoffApproval reviewModelDownload(ModelDownloadTool tool, long epoch) throws ToolException {
        return reviewHandoff(tool, tool.arguments, tool.label, tool.destination, ActionCategory.WEB,
            "Guardian blocked this model download.", epoch);
    }

    public HandoffApproval reviewCalendar(CalendarDraftTool tool, long epoch) throws ToolException {
        return reviewHandoff(tool, tool.arguments, tool.label, tool.destination, ActionCategory.CREATE_EVENT,
            "Guardian blocked this calendar draft.", epoch);
    }

    public HandoffApproval reviewAlarm(AlarmTool tool, long epoch) throws ToolException {
        return reviewHandoff(tool, tool.arguments, tool.label, tool.destination, ActionCategory.CREATE_EVENT,
            "Guardian blocked this alarm.", epoch);
    }

    public HandoffApproval reviewPhoneDraft(PhoneDraftTool tool, long epoch) throws ToolException {
        ActionCategory category = tool.draft.isSms() ? ActionCategory.DRAFT : ActionCategory.CALL;
        return reviewHandoff(tool, tool.arguments, tool.label, tool.destination, category,
            "Guardian blocked this phone handoff.", epoch);
    }

    public HandoffApproval reviewEmailDraft(EmailDraftTool tool, long epoch) throws ToolException {
        return reviewHandoff(tool, tool.arguments, tool.label, tool.destination, ActionCategory.DRAFT,
            "Guardian blocked this email draft.", epoch);
    }

    public HandoffApproval reviewMapHandoff(MapHandoffTool tool, long epoch) throws ToolException {
        return reviewHandoff(tool, tool.arguments, tool.label, tool.destination, ActionCategory.OPEN,
            "Guardian blocked this map handoff.", epoch);
    }

    private HandoffApproval reviewHandoff(Tool tool, Map<String, Object> arguments, String name, String destination,
                                          ActionCategory category, String blockedMessage, long epoch) throws ToolException {
        return reviewHandoff(tool, arguments, name, destination, category, blockedMessage, epoch, UUID.randomUUID().toString(), null);
    }

    private HandoffApproval reviewHandoff(Tool tool, Map<String, Object> arguments, String name, String destination,
                                          ActionCategory category, String blockedMessage, long epoch, String request,
                                          String step) throws ToolException {
        if (!current(epoch)) throw new ToolException("STOPPED", "Stopped");
        Decision decision = decide(category, destination, epoch);
        boolean blocked = decision.effect == Effect.BLOCK;
        try {
            audit.append(request, category, blocked ? Status.BLOCKED : Status.REVIEW, destination, Details.decision(decision));
        } catch (IOException error) {
            throw new ToolException(ToolException.GRANT_INVALID, "Guardian could not record the app review.");
        }
        if (blocked) throw new ToolException("GUARDIAN_BLOCKED", blockedMessage);
        return new HandoffApproval(tool, arguments, name, destination, category, request, step, epoch);
    }

    public PlanReview reviewPlan(String text, boolean sequence, long epoch) throws ToolException {
        return reviewPlan(text, sequence, epoch, null);
    }

    public PlanReview reviewRoutine(String id, String name, String sequence, long epoch) throws ToolException {
        return reviewPlan(sequence, true, epoch, org.aevora.pocket.tools.Schema.map(
            "id", id, "name", name, "sequence", sequence));
    }

    public boolean hasPlanTimer() { return timer != null; }
    public boolean hasPlanAlarm() { return alarms != null; }
    public boolean hasPlanMaps() { return maps != null; }
    public boolean hasPlanCalendar() { return calendars != null; }

    public PlanReview reviewDraftedPlan(String output, String request, long epoch) throws ToolException {
        if (!current(epoch)) throw new ToolException("STOPPED", "Stopped");
        return reviewValidatedPlan(ActionPlan.fromDraft(output, request, registry), epoch, null);
    }

    public String draftedRoutineSteps(String output, String request, long epoch) throws ToolException {
        if (!current(epoch)) throw new ToolException("STOPPED", "Stopped");
        return ActionPlan.routineDraft(output, request, planRegistry);
    }

    private PlanReview reviewPlan(String text, boolean sequence, long epoch, Map<String, Object> routine) throws ToolException {
        if (epoch != stop.current()) throw new ToolException("STOPPED", "Stopped");
        if (routine != null && decide(ActionCategory.RUN_ROUTINE, null, epoch).effect == Effect.BLOCK)
            throw new ToolException("GUARDIAN_BLOCKED", "Guardian blocked this routine.");
        ActionPlan plan = sequence ? ActionPlan.fromLines(text, planRegistry) : ActionPlan.parse(text, planRegistry);
        return reviewValidatedPlan(plan, epoch, routine);
    }

    private PlanReview reviewValidatedPlan(ActionPlan plan, long epoch, Map<String, Object> routine) throws ToolException {
        if (!current(epoch)) throw new ToolException("STOPPED", "Stopped");
        List<String> summaries = new java.util.ArrayList<>();
        Map<String, BoundHandoff> resolved = new java.util.LinkedHashMap<>();
        for (ActionPlan.Step step : plan.steps) {
            BoundHandoff handoff = resolvePlanHandoff(step);
            if (handoff != null) {
                if (decide(handoff.category, handoff.destination, epoch).effect == Effect.BLOCK)
                    throw new ToolException("GUARDIAN_BLOCKED", "Guardian blocked step " + step.id + ".");
                summaries.add(handoff.tool.spec.summarise(handoff.arguments) + " (" + handoff.destination + ")"
                    + "\nYou’ll confirm this separately.");
                resolved.put(step.id, handoff);
                continue;
            }
            boolean clock = TimerTool.NAME.equals(step.tool);
            ActionCategory category = clock ? ActionCategory.CREATE_EVENT : ActionCategory.COMPUTE;
            Decision decision = decide(category, clock ? timer.destinationPackage : null, epoch);
            if (decision.effect == Effect.BLOCK)
                throw new ToolException("GUARDIAN_BLOCKED", "Guardian blocked step " + step.id + ".");
            if (!clock && decision.effect == Effect.ASK_FIRST)
                throw new ToolException("APPROVAL_REQUIRED", "Step " + step.id + " needs separate approval.");
            String summary = registry.spec(step.tool).summarise(step.args);
            if (clock) summary += " You’ll confirm this separately.";
            if (step.expect != null) summary += " Expected " + step.expect.field + ": " + step.expect.value + ".";
            summaries.add(summary);
        }
        return new PlanReview(this, plan, epoch, summaries, routine == null ? null : ToolArguments.snapshot(routine), resolved);
    }

    private BoundHandoff resolvePlanHandoff(ActionPlan.Step step) throws ToolException {
        if (OpenAppTool.NAME.equals(step.tool)) {
            OpenAppTool app = apps.resolve((String)step.args.get("app"));
            if (app == null) throw new ToolException(ToolException.APP_NOT_INSTALLED, "No installed app matched the step.");
            return new BoundHandoff(app, app.arguments, app.label, app.destination, ActionCategory.OPEN);
        }
        if (AlarmTool.NAME.equals(step.tool)) {
            AlarmTool alarm = alarms.resolve(ActionPlan.parseAlarm((String)step.args.get("alarm")));
            if (alarm == null) throw new ToolException(ToolException.APP_NOT_INSTALLED, "No Clock app is available to set this alarm.");
            return new BoundHandoff(alarm, alarm.arguments, alarm.label, alarm.destination, ActionCategory.CREATE_EVENT);
        }
        if (MapHandoffTool.PLAN_NAME.equals(step.tool)) {
            MapHandoffTool mapsTool = maps.resolve(MapHandoffTool.planRequest((String)step.args.get("request")));
            if (mapsTool == null) throw new ToolException(ToolException.APP_NOT_INSTALLED, "No installed map app can handle this request.");
            return new BoundHandoff(mapsTool, mapsTool.arguments, mapsTool.label, mapsTool.destination, ActionCategory.OPEN);
        }
        if (CalendarDraftTool.PLAN_NAME.equals(step.tool)) {
            CalendarDraftTool event = calendars.resolve((String)step.args.get("event"));
            if (event == null) throw new ToolException(ToolException.APP_NOT_INSTALLED, "No Calendar app can open this draft.");
            return new BoundHandoff(event, event.arguments, event.label, event.destination, ActionCategory.CREATE_EVENT);
        }
        return null;
    }

    public PlanRun runPlan(PlanReview review) {
        return runPlan(review, status -> {});
    }

    public PlanRun runPlan(PlanReview review, java.util.function.Consumer<String> progress) {
        if (review == null || review.owner != this || !review.used.compareAndSet(false, true))
            return new PlanRun("This plan review is closed.", null);
        if (System.nanoTime() - review.created >= CONFIRM_NANOS)
            return new PlanRun("This plan review expired. Open it again to continue.", null);
        String request = "plan:" + UUID.randomUUID();
        if (review.routine != null) {
            try {
                memory("routine.run", ActionCategory.RUN_ROUTINE, review.routine, review.epoch, true,
                    Request.Origin.UI, request, grant -> null);
            } catch (ToolException error) {
                return new PlanRun(error.getMessage(), null);
            } catch (IOException | GeneralSecurityException error) {
                return new PlanRun("Guardian could not authorise the routine.", null);
            }
        }
        return runPlanSteps(review, request, 0, new StringBuilder(), progress);
    }

    public PlanRun continuePlan(PlanRun previous, java.util.function.Consumer<String> progress) {
        Continuation next = previous == null ? null : previous.next;
        if (next == null || next.review.owner != this)
            return new PlanRun("There are no steps to continue.", null);
        String handoff = previous.handoff != null ? previous.handoff.completed : previous.timer.completed;
        if (handoff == null) return new PlanRun("The previous Android handoff did not complete.", null);
        if (!next.used.compareAndSet(false, true)) return new PlanRun("These steps have already been continued.", null);
        StringBuilder completed = new StringBuilder(previous.summary);
        appendStep(completed, next.index, handoff);
        if (!current(next.review.epoch)) {
            noteRoutineOutcome(next.review, next.request, false, Reason.STOPPED);
            return new PlanRun(withStatus(completed, "Stopped"), null);
        }
        if (System.nanoTime() - next.created >= TimeUnit.MILLISECONDS.toNanos(PLAN_RESUME_MS)) {
            noteRoutineOutcome(next.review, next.request, false, Reason.EXPIRED);
            return new PlanRun(withStatus(completed, "The remaining steps expired. Review the routine again."), null);
        }
        if (next.review.routine != null) {
            Decision decision = decide(ActionCategory.RUN_ROUTINE, null, next.review.epoch);
            if (decision.effect == Effect.BLOCK) {
                try { noteDecision(next.request, ActionCategory.RUN_ROUTINE, null, decision, false); }
                catch (IOException unavailable) { /* The routine remains blocked. */ }
                return new PlanRun(withStatus(completed, "Guardian blocked continuing this routine."), null);
            }
        }
        progress.accept(completed.toString());
        return runPlanSteps(next.review, next.request, next.index, completed, progress);
    }

    public void discardContinuation(PlanRun previous, boolean expired) {
        Continuation next = previous == null ? null : previous.next;
        if (next == null || next.review.owner != this || !next.used.compareAndSet(false, true)) return;
        Reason reason = !current(next.review.epoch) ? Reason.STOPPED : expired ? Reason.EXPIRED : Reason.CANCELLED;
        noteRoutineOutcome(next.review, next.request, false, reason);
    }

    private PlanRun runPlanSteps(PlanReview review, String request, int first, StringBuilder completed,
                                 java.util.function.Consumer<String> progress) {
        for (int index = first; index < review.plan.steps.size(); index++) {
            if (review.epoch != stop.current()) {
                noteRoutineOutcome(review, request, false, Reason.STOPPED);
                return new PlanRun("Stopped", null);
            }
            String stepRequest = request + ":" + (index + 1);
            ActionPlan.Step step = review.plan.steps.get(index);
            BoundHandoff handoff = review.handoffs.get(step.id);
            if (handoff != null) {
                try {
                    HandoffApproval approval = reviewHandoff(handoff.tool, handoff.arguments, handoff.name, handoff.destination,
                        handoff.category, "Guardian blocked step " + step.id + ".", review.epoch, stepRequest, step.id);
                    Continuation next = nextStep(review, request, index);
                    approval.planOutcome = handoffOutcome(review, request, next);
                    return new PlanRun(completed.toString(), null, approval, next);
                } catch (ToolException error) {
                    noteRoutineOutcome(review, request, false, Details.failure(error.code));
                    return new PlanRun(withStatus(completed, error.getMessage()), null);
                }
            }
            if (TimerTool.NAME.equals(step.tool)) {
                try {
                    TimerApproval approval = prepareTimer(((Number)step.args.get("seconds")).intValue(),
                        review.epoch, stepRequest, step.id);
                    Continuation next = nextStep(review, request, index);
                    approval.planOutcome = handoffOutcome(review, request, next);
                    return new PlanRun(completed.toString(), approval, null, next);
                } catch (ToolException error) {
                    noteRoutineOutcome(review, request, false, Details.failure(error.code));
                    return new PlanRun(withStatus(completed, error.getMessage()), null);
                }
            }
            ToolResult result = execute(registry.tool(step.tool), step.args, review.epoch, null,
                ActionCategory.COMPUTE, false, stepRequest, step.id);
            if (!result.ok || (step.expect != null && !step.expect.matches(result))) {
                noteRoutineOutcome(review, request, false, Details.failure(result.errorCode));
                return new PlanRun(withStatus(completed, "Step " + (index + 1) + " stopped. "
                    + (result.ok ? "The result differed from the expected value." : result.summary)), null);
            }
            appendStep(completed, index + 1, result.summary);
            progress.accept(completed.toString());
        }
        noteRoutineOutcome(review, request, true, Reason.COMPLETED);
        return new PlanRun(completed.toString(), null);
    }

    private java.util.function.BiConsumer<Boolean, Reason> handoffOutcome(PlanReview review, String request, Continuation next) {
        return (completed, reason) -> {
            if (!completed || next == null) noteRoutineOutcome(review, request, completed, reason);
        };
    }

    private void noteRoutineOutcome(PlanReview review, String request, boolean completed, Reason reason) {
        if (review.routine != null) noteOutcome(request, ActionCategory.RUN_ROUTINE, completed, null, reason);
    }

    private Continuation nextStep(PlanReview review, String request, int index) {
        return index + 1 < review.plan.steps.size() ? new Continuation(review, request, index + 1) : null;
    }

    private static void appendStep(StringBuilder completed, int number, String summary) {
        if (completed.length() > 0) completed.append('\n');
        completed.append(number).append(". ").append(summary);
    }

    private String withStatus(StringBuilder earlier, String status) {
        return earlier.length() == 0 ? status : earlier + "\n" + status;
    }

    ToolResult execute(String name, Map<String, Object> arguments, long epoch) {
        return execute(name, arguments, epoch, false);
    }

    private ToolResult execute(String name, Map<String, Object> arguments, long epoch, boolean confirmed) {
        Tool tool = registry.tool(name);
        if (tool == null || tool.spec.category != Category.COMPUTE || tool.spec.effect != SideEffect.NONE
                || tool.spec.network != NetworkUse.NONE || tool.spec.handOff != HandOff.NONE) {
            return ToolResult.failure("UNKNOWN_TOOL", "That local tool is unavailable.");
        }
        return execute(tool, arguments, epoch, null, ActionCategory.COMPUTE, confirmed, UUID.randomUUID().toString(), null);
    }

    interface MemoryOperation<T> {
        T run(ActionGrants.Grant redeemed) throws IOException, GeneralSecurityException, ToolException;
    }

    boolean current(long epoch) { return stop.current() == epoch && !Thread.currentThread().isInterrupted(); }

    <T> T memory(String name, ActionCategory category, Map<String, Object> arguments, long epoch,
                 boolean confirmed, MemoryOperation<T> operation)
            throws ToolException, IOException, GeneralSecurityException {
        return memory(name, category, arguments, epoch, confirmed, Request.Origin.UI, operation);
    }

    <T> T memory(String name, ActionCategory category, Map<String, Object> arguments, long epoch,
                 boolean confirmed, Request.Origin origin, MemoryOperation<T> operation)
            throws ToolException, IOException, GeneralSecurityException {
        return memory(name, category, arguments, epoch, confirmed, origin, UUID.randomUUID().toString(), operation);
    }

    private <T> T memory(String name, ActionCategory category, Map<String, Object> arguments, long epoch,
                         boolean confirmed, Request.Origin origin, String request, MemoryOperation<T> operation)
            throws ToolException, IOException, GeneralSecurityException {
        Map<String, Object> snapshot = ToolArguments.snapshot(arguments);
        ActionGrants.Grant grant = null;
        boolean began = false;
        boolean completed = false;
        try {
            synchronized (rules) {
                if (epoch != stop.current()) throw new ToolException("STOPPED", "Stopped");
                Decision decision = engine.decide(Request.builder(null, category)
                    .requestEpoch(epoch).origin(origin).build(), System.currentTimeMillis(), stop);
                noteDecision(request, category, null, decision, confirmed);
                if (decision.effect == Effect.BLOCK)
                    throw new ToolException("GUARDIAN_BLOCKED", "Guardian blocked this action.");
                if (!confirmed && (decision.effect == Effect.ASK_FIRST || category == ActionCategory.DELETE))
                    throw new ToolException("APPROVAL_REQUIRED", "Guardian requires approval for this action.");
                grant = grants.issue(request, null, epoch, LIFETIME_MS, category, name, snapshot, null, TARGETS);
                if (decision.ruleId != null) engine.consume(decision.ruleId);
            }
            ActionGrants.Result result = grants.redeem(grant, request, null, name, snapshot, null, TARGETS);
            if (result != ActionGrants.Result.REDEEMED || stop.current() != epoch)
                throw new ToolException("GRANT_INVALID", "Guardian refused this action grant.");
            began = true;
            T resultValue = operation.run(grant);
            completed = true;
            return resultValue;
        } finally {
            grants.close(grant);
            if (began && category != ActionCategory.RUN_ROUTINE)
                noteOutcome(request, category, completed, null, current(epoch) ? Reason.FAILED : Reason.STOPPED);
        }
    }

    private void noteDecision(String request, ActionCategory category, String destination, Decision decision,
                              boolean confirmed) throws IOException {
        Status status = decision.effect == Effect.BLOCK ? Status.BLOCKED
            : !confirmed && (decision.effect == Effect.ASK_FIRST || category == ActionCategory.DELETE)
                ? Status.REVIEW : Status.APPROVED;
        audit.append(request, category, status, destination, Details.decision(decision));
    }

    private void noteClosed(String request, ActionCategory category, String destination, long epoch) {
        noteOutcome(request, category, false, destination, closedReason(epoch));
    }

    private Reason closedReason(long epoch) {
        return stop.current() != epoch ? Reason.STOPPED : Reason.CANCELLED;
    }

    private void noteOutcome(String request, ActionCategory category, boolean completed, String destination, Reason cause) {
        Status status = completed ? Status.COMPLETED
            : cause == Reason.STOPPED ? Status.STOPPED
            : cause == Reason.CANCELLED ? Status.CANCELLED : Status.FAILED;
        recordOutcome(request, category, status, destination, completed ? Reason.COMPLETED : cause);
    }

    private void recordOutcome(String request, ActionCategory category, Status status, String destination, Reason reason) {
        try { audit.append(request, category, status, destination, Details.reason(reason)); }
        catch (IOException unavailable) { /* The preceding approval remains on record. */ }
    }

    private Decision decide(ActionCategory category, String destination, long epoch) {
        return engine.decide(Request.builder(destination, category).requestEpoch(epoch).build(),
            System.currentTimeMillis(), stop);
    }

    private ToolResult execute(Tool tool, Map<String, Object> arguments, long epoch, String destination,
                               ActionCategory category, boolean confirmed, String request, String step) {
        String name = tool.spec.name;
        ActionGrants.Grant grant = null;
        try {
            Map<String, Object> snapshot = ToolArguments.snapshot(arguments);
            List<String> errors = tool.spec.check(snapshot);
            if (!errors.isEmpty()) return ToolResult.failure(ToolException.INVALID_INPUT, String.join("; ", errors));
            synchronized (rules) {
                if (epoch != stop.current()) {
                    noteOutcome(request, category, false, destination, Reason.STOPPED);
                    return ToolResult.failure("STOPPED", "Stopped");
                }
                Decision decision = decide(category, destination, epoch);
                noteDecision(request, category, destination, decision, confirmed);
                if (decision.effect == Effect.BLOCK) return ToolResult.failure("GUARDIAN_BLOCKED", "Guardian blocked this action.");
                if (decision.effect == Effect.ASK_FIRST && !confirmed)
                    return ToolResult.failure("APPROVAL_REQUIRED", "Guardian requires approval for this action.");
                grant = grants.issue(request, step, epoch, LIFETIME_MS, category, name, snapshot, destination, TARGETS);
                if (decision.ruleId != null) engine.consume(decision.ruleId);
            }
            final ActionGrants.Grant approved = grant;
            ToolContext context = new ToolContext(approved, (presented, calledTool, calledArgs) -> {
                if (presented != approved) throw new ToolException(ToolException.GRANT_INVALID, "Invalid action grant.");
                try {
                    ActionGrants.Result result = grants.redeem(approved, request, step, calledTool, calledArgs, destination, TARGETS);
                    if (result != ActionGrants.Result.REDEEMED)
                        throw new ToolException(result.name(), result == ActionGrants.Result.STOPPED
                            ? "Stopped" : "Guardian refused the action grant.");
                } catch (IOException | GeneralSecurityException error) {
                    throw new ToolException(ToolException.GRANT_INVALID, "Guardian could not verify the action grant.");
                }
            });
            ToolResult outcome = tool.execute(context, snapshot);
            noteOutcome(request, category, outcome.ok, destination, Details.failure(outcome.errorCode));
            return outcome;
        } catch (ToolException error) {
            noteOutcome(request, category, false, destination, Details.failure(error.code));
            return ToolResult.failure(error.code, error.getMessage());
        } catch (IllegalArgumentException error) {
            return ToolResult.failure(ToolException.INVALID_INPUT, error.getMessage());
        } catch (IOException | GeneralSecurityException | IllegalStateException error) {
            return epoch != stop.current() ? ToolResult.failure("STOPPED", "Stopped")
                : ToolResult.failure(ToolException.GRANT_INVALID, "Guardian could not authorise the action.");
        } finally {
            grants.close(grant);
        }
    }
}
