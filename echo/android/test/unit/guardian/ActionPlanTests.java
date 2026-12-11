package org.aevora.pocket.guardian;

import org.aevora.pocket.tools.Json;
import org.aevora.pocket.tools.OpenAppTool;
import org.aevora.pocket.tools.RoutineEditRequest;
import org.aevora.pocket.tools.RoutineTemplate;
import org.aevora.pocket.tools.Schema;
import org.aevora.pocket.tools.TimerTool;
import org.aevora.pocket.tools.ToolException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;

final class ActionPlanTests {
    private final StopEpoch stop = new StopEpoch();
    private final List<Integer> forwarded = new ArrayList<>();
    private final RuleStore rules = new RuleStore();
    private final LocalTools tools = new LocalTools(new ActionGrants(
        new SecretKeySpec(new byte[32], "HmacSHA256"), stop, () -> 10), stop, rules,
        new TimerTool("example.clock", "Clock", forwarded::add));

    static void readsAppRequests() {
        Check.equal("Claude", OpenAppTool.requestedApp("open Claude app"), "app suffix");
        Check.equal("Claude", OpenAppTool.requestedApp("Could you please launch the Claude app for me?"), "spoken request");
        Check.equal("Claude", OpenAppTool.requestedApp("Open Claude."), "short request");
        Check.equal("com.android.settings", OpenAppTool.requestedApp("open app com.android.settings"), "package");
        Check.equal("School / Work", OpenAppTool.requestedApp("find app School / Work"), "explicit app label");
        Check.equal("", OpenAppTool.requestedApp("open app"), "browse installed apps");
        Check.equal("", OpenAppTool.requestedApp("Could you open one of my apps?"), "spoken app chooser");
        Check.equal("", OpenAppTool.requestedApp("open an app"), "unnamed app chooser");
        Check.equal(null, OpenAppTool.requestedApp("find ways to learn"), "ordinary question");
        Check.equal(null, OpenAppTool.requestedApp("open a discussion"), "ordinary request");
        Check.equal(null, OpenAppTool.requestedApp("open https://example.com"), "external URL");
        Check.equal(null, OpenAppTool.requestedApp("open Notes\nedit the file"), "multi-step instruction");
    }

    static void stagesOrderedRoutineEdits() {
        String steps = "calculate {copies}*7\n\nopen app com.android.settings\ntimer {break_time}";
        RoutineEditRequest move = RoutineEditRequest.read("Please move the last step to position one in routine Start work.");
        Check.equal("Start work.", move.name, "name keeps punctuation for exact lookup");
        String reordered = move.preview(steps);
        Check.equal("timer {break_time}\ncalculate {copies}*7\nopen app com.android.settings", reordered,
            "move keeps operands and exact destinations");
        Check.equal("calculate {copies}*7\nopen app com.android.settings\ntimer {break_time}",
            RoutineEditRequest.read("Move step 1 to position three in routine Start work")
                .preview("timer {break_time}\ncalculate {copies}*7\nopen app com.android.settings"), "move down");
        RoutineEditRequest remove = RoutineEditRequest.read("Remove step two from routine Start work");
        Check.equal("calculate {copies}*7\ntimer {break_time}", remove.preview(steps), "remove one logical step");
        Check.equal("calculate {copies}*7\n\nopen app com.android.settings\ntimer {break_time}", steps, "input is unchanged");
        RoutineEditRequest add = RoutineEditRequest.read("Add start a timer to routine Start work");
        Check.equal("start a timer", add.addition, "existing add command");
        Check.equal(steps, add.preview(steps), "addition has a separate draft");
        rejectsRoutineEdit("Remove the first step from routine Start work", "timer 2m", "Keep at least one step");
        rejectsRoutineEdit("Move step 0 to position 1 in routine Start work", steps, "1 to 3");
        rejectsRoutineEdit("Move step 1 to position 20 in routine Start work", steps, "1 to 3");
    }

    private static void rejectsRoutineEdit(String command, String steps, String message) {
        try {
            RoutineEditRequest.read(command).preview(steps);
            throw new AssertionError("Invalid change was accepted");
        } catch (IllegalArgumentException error) {
            Check.that(error.getMessage().contains(message), "Explain the invalid routine edit");
        }
    }

    static void validatesGraph() throws Exception {
        ActionPlanTests test = new ActionPlanTests();
        Map<String, Object> first = calculator("a", "6*7", Collections.emptyList(), "42");
        Map<String, Object> second = calculator("b", "7*8", Collections.singletonList("a"), "56");
        LocalTools.PlanReview review = test.tools.reviewPlan(plan(second, first), false, 0);
        Check.that(review.actions.get(0).contains("6*7"), "dependency order in review");
        Check.equal("1. 42\n2. 56", test.tools.runPlan(review).summary, "dependency order in execution");
        Check.that(test.tools.runPlan(review).summary.contains("closed"), "review replay refused");
        test.reject(plan(first, first));
        test.reject(plan(calculator("x", "1", Collections.singletonList("missing"), null)));
        test.reject(plan(calculator("a", "1", Collections.singletonList("b"), null), second));
        test.reject("{\"echoPlan\":1,\"planId\":\"local\",\"goal\":\"no\",\"steps\":[]}");
        test.reject(plan(Schema.map("id", "a", "tool", "phone.message.send", "args", Collections.emptyMap(),
            "dependsOn", Collections.emptyList())));
        test.reject(plan(calculator("a", "", Collections.emptyList(), null)));
    }

    static void guardsHandoff() throws Exception {
        ActionPlanTests test = new ActionPlanTests();
        String input = "calculate 6*7\ntimer 2m";
        LocalTools.PlanReview denied = test.tools.reviewPlan(input, true, 0);
        denied.dismiss();
        Check.that(test.tools.runPlan(denied).timer == null, "cancel prevents external action");
        LocalTools.PlanReview review = test.tools.reviewPlan(input, true, 0);
        LocalTools.PlanRun run = test.tools.runPlan(review);
        Check.equal("1. 42", run.summary, "completed result retained");
        Check.that(run.timer != null && test.forwarded.isEmpty(), "external action paused for separate approval");
        Check.that(test.tools.approveTimer(run.timer).ok, "timer can be confirmed separately");
        Check.equal(Collections.singletonList(120), test.forwarded, "only approved seconds sent");

        LocalTools.PlanReview mismatch = test.tools.reviewPlan(plan(
            calculator("a", "6*7", Collections.emptyList(), "41"), timer()), false, 0);
        LocalTools.PlanRun stopped = test.tools.runPlan(mismatch);
        Check.that(stopped.timer == null && stopped.summary.contains("expected"), "mismatch stops later action");
        LocalTools.PlanReview stale = test.tools.reviewPlan(input, true, 0);
        test.stop.trigger();
        Check.equal("Stopped", test.tools.runPlan(stale).summary, "Stop invalidates a review");
    }

    static void guardsModelDraft() throws Exception {
        ActionPlanTests test = new ActionPlanTests();
        String request = "Multiply 6 by 7 and set a two minute timer.";
        String output = "{\"steps\":[{\"calculate\":\"6*7\"},{\"timerSeconds\":120}]}";
        Check.equal("calculate 6*7\ntimer 120s", test.tools.draftedRoutineSteps(output, "Draft the specified routine steps", 0),
            "draft uses editable routine syntax");
        LocalTools.PlanReview review = test.tools.reviewDraftedPlan(output, request, 0);
        Check.equal(request, review.goal, "review shows user wording");
        Check.that(review.actions.get(0).contains("6*7"), "first proposed action shows operands");
        Check.that(test.forwarded.isEmpty(), "drafting performs no handoff");
        LocalTools.PlanRun run = test.tools.runPlan(review);
        Check.equal("1. 42", run.summary, "approved calculation ran");
        Check.that(run.timer != null && test.forwarded.isEmpty(), "Clock has its own confirmation");
        test.stop.trigger();
        Check.that(!test.tools.approveTimer(run.timer).ok, "Stop also invalidates drafted Clock handoff");
        for (String invalid : Arrays.asList(
                "{\"unsupported\":true}", "{\"steps\":[{\"send\":\"secret\"}]}",
                "{\"steps\":[{\"calculate\":\"6*7\",\"calculate\":\"5*3\"}]}",
                "{\"steps\":[{\"timerSeconds\":120},{\"calculate\":\"6*7\"}]}",
                "{\"steps\":[{\"timerSeconds\":120.5}]}", output + " trailing text")) {
            try {
                test.tools.reviewDraftedPlan(invalid, request, test.stop.current());
                throw new AssertionError("Invalid model response accepted: " + invalid);
            } catch (ToolException expected) {
                Check.that(!expected.getMessage().isEmpty(), "invalid response refused");
            }
        }
    }

    static void draftsRoutineInputs() throws Exception {
        ActionPlanTests test = new ActionPlanTests();
        String output = "{\"steps\":[{\"calculate\":\"{copies}*7\"},{\"timerInput\":\"break_time\"}]}";
        String steps = test.tools.draftedRoutineSteps(output, "Draft the specified routine steps", 0);
        Check.equal("calculate {copies}*7\ntimer {break_time}", steps, "editable input names");
        RoutineTemplate template = RoutineTemplate.parse(steps);
        Map<String, String> inputs = new java.util.LinkedHashMap<>();
        inputs.put("copies", "6");
        inputs.put("break_time", "2m");
        String resolved = template.resolve(inputs);
        LocalTools.PlanRun run = test.tools.runPlan(test.tools.reviewRoutine("job", "Job", resolved, 0));
        Check.equal("1. 42", run.summary, "numeric input came from this run");
        Check.that(run.timer != null && test.forwarded.isEmpty(), "duration still requires Clock approval");
        Check.that(test.tools.approveTimer(run.timer).ok, "Clock can be approved separately");
        Check.equal(Collections.singletonList(120), test.forwarded, "confirmed duration bound");
        for (String invalid : Arrays.asList(
                "{\"steps\":[{\"calculate\":\"{{copies}}*7\"}]}",
                "{\"steps\":[{\"calculate\":\"{copies}*7\"},{\"timerInput\":\"copies\"}]}",
                "{\"steps\":[{\"timerInput\":\"2m\"}]}")) {
            try {
                test.tools.draftedRoutineSteps(invalid, "Draft the specified routine steps", 0);
                throw new AssertionError("Invalid routine draft passed: " + invalid);
            } catch (ToolException expected) {
                Check.that(!expected.getMessage().isEmpty(), "invalid template refused");
            }
        }
        try {
            test.tools.reviewDraftedPlan(output, "Ask for values", 0);
            throw new AssertionError("One-off plans must have concrete operands");
        } catch (ToolException expected) {
            Check.equal(ToolException.INVALID_INPUT, expected.code, "one-off plan rejects input slots");
        }
    }

    static void guardsRoutineApp() throws Exception {
        StopEpoch stop = new StopEpoch();
        RuleStore rules = new RuleStore();
        List<String> opened = new ArrayList<>();
        org.aevora.pocket.tools.OpenAppTool app = new org.aevora.pocket.tools.OpenAppTool("test.notes",
            "test.notes/.Main", "Notes", () -> opened.add("Notes"));
        LocalTools tools = new LocalTools(new ActionGrants(new SecretKeySpec(new byte[32], "HmacSHA256"), stop, () -> 10),
            stop, rules, null, (id, category, status, destination, details) -> {}, name -> "Notes".equals(name) ? app : null);
        String steps = tools.draftedRoutineSteps("{\"steps\":[{\"calculate\":\"6*7\"},{\"openApp\":\"Notes\"}]}", "Draft the specified routine steps", 0);
        LocalTools.PlanReview review = tools.reviewRoutine("job", "Job", steps, 0);
        Check.equal(Collections.singletonList("test.notes"), review.appPackages, "app package pinned");
        Check.equal("calculate 6*7\nopen app test.notes",
            RoutineTemplate.parse(steps).pinAppDestinations(review.appPackages), "saved app uses package");
        Check.that(review.actions.get(1).contains("test.notes"), "review displays the exact app");
        LocalTools.PlanRun run = tools.runPlan(review);
        Check.equal("1. 42", run.summary, "calculation ran first");
        Check.that(run.handoff != null && opened.isEmpty(), "app needs separate approval");
        Check.that(run.handoff.approve().ok && opened.size() == 1, "approved exact destination opened");
        Check.that(!run.handoff.approve().ok && opened.size() == 1, "approval is single use");
        LocalTools.HandoffApproval pending = tools.runPlan(tools.reviewRoutine("job", "Job", steps, 0)).handoff;
        rules.put(new Rule("block-open", null, ActionCategory.OPEN, null, Effect.BLOCK, RuleDuration.PERMANENT), null);
        Check.that(!pending.approve().ok && opened.size() == 1, "late policy block prevents the handoff");
        try {
            tools.draftedRoutineSteps("{\"steps\":[{\"openApp\":\"Notes\\ncalculate 6*7\"}]}", "Draft the specified routine steps", 0);
            throw new AssertionError("The drafted app name introduced a separate step");
        } catch (ToolException expected) {
            Check.equal(ToolException.INVALID_INPUT, expected.code, "embedded commands refused");
        }
    }

    static void continuesRoutineHandoffs() throws Exception {
        StopEpoch stop = new StopEpoch();
        RuleStore rules = new RuleStore();
        List<Integer> timers = new ArrayList<>();
        Map<String, List<ActionAudit.Status>> audit = new java.util.LinkedHashMap<>();
        List<String> opened = new ArrayList<>();
        org.aevora.pocket.tools.OpenAppTool notes = new org.aevora.pocket.tools.OpenAppTool(
            "test.notes", "test.notes/.Main", "Notes", () -> opened.add("Notes"));
        org.aevora.pocket.tools.OpenAppTool settings = new org.aevora.pocket.tools.OpenAppTool(
            "test.settings", "test.settings/.Main", "Settings", () -> opened.add("Settings"));
        LocalTools tools = new LocalTools(new ActionGrants(new SecretKeySpec(new byte[32], "HmacSHA256"), stop, () -> 10),
            stop, rules, new TimerTool("example.clock", "Clock", timers::add), (id, category, status, destination, details) -> {
                if (id.startsWith("plan:")) audit.computeIfAbsent(id, key -> new ArrayList<>()).add(status);
            },
            name -> "Notes".equals(name) ? notes : settings);
        String steps = tools.draftedRoutineSteps("{\"steps\":[{\"openApp\":\"Notes\"},{\"timerSeconds\":120},"
            + "{\"calculate\":\"6*7\"},{\"openApp\":\"Settings\"}]}", "Draft the specified routine steps", 0);
        LocalTools.PlanReview review = tools.reviewRoutine("job", "Job", steps, 0);
        Check.equal(Arrays.asList("test.notes", "test.settings"), review.appPackages, "each app is pinned in order");
        Check.equal("open app test.notes\ntimer 120s\ncalculate 6*7\nopen app test.settings",
            RoutineTemplate.parse(steps).pinAppDestinations(review.appPackages), "multiple saved packages mapped to their steps");
        LocalTools.PlanRun first = tools.runPlan(review);
        Check.that(first.hasRemaining() && first.handoff != null && opened.isEmpty(), "first app awaits approval");
        Check.that(tools.continuePlan(first, line -> {}).summary.contains("did not complete"), "can't skip the first app");
        Check.that(first.handoff.approve().ok && opened.equals(Collections.singletonList("Notes")), "only first app launched");
        LocalTools.PlanRun second = tools.continuePlan(first, line -> {});
        Check.that(second.timer != null && timers.isEmpty(), "timer waits for its own approval");
        Check.that(tools.continuePlan(first, line -> {}).summary.contains("already"), "continuation can only be used once");
        Check.that(tools.approveTimer(second.timer).ok, "timer approved");
        LocalTools.PlanRun last = tools.continuePlan(second, line -> {});
        Check.equal("1. Opened Notes.\n2. Timer sent to Clock.\n3. 42", last.summary, "numbered results retained across pauses");
        Check.that(last.handoff != null && !last.hasRemaining(), "final app has separate approval and no continuation");
        Check.equal("test.settings", last.handoff.destination, "next approval is bound to the second reviewed app");
        stop.trigger();
        Check.that(!last.handoff.approve().ok && opened.equals(Collections.singletonList("Notes")), "Stop prevents the remaining app");
        List<String> stepIds = new ArrayList<>(audit.keySet());
        String runId = stepIds.remove(0);
        Check.equal(Arrays.asList(ActionAudit.Status.APPROVED, ActionAudit.Status.STOPPED), audit.get(runId),
            "the stopped final handoff closes its routine run without recording completion");
        String prefix = runId + ":";
        Check.that(prefix.matches("plan:[0-9a-f-]{36}:"), "generated audit identifier contains no plan title or ID");
        Check.equal(Arrays.asList(prefix + "1", prefix + "2", prefix + "3", prefix + "4"), stepIds,
            "audit tracks the same run across Android handoffs in execution order");
        Check.equal(Arrays.asList(ActionAudit.Status.REVIEW, ActionAudit.Status.APPROVED, ActionAudit.Status.COMPLETED),
            audit.get(prefix + "2"), "timer review and outcome belong to step two");
        Check.equal(Arrays.asList(ActionAudit.Status.REVIEW, ActionAudit.Status.STOPPED),
            audit.get(prefix + "4"), "Stop belongs to the reviewed final step");

        String singleApp = "open app test.notes";
        for (boolean approve : new boolean[]{true, false}) {
            audit.clear();
            LocalTools.PlanRun finalApp = tools.runPlan(tools.reviewRoutine("job", "Job", singleApp, stop.current()));
            if (approve) Check.that(finalApp.handoff.approve().ok, "final handoff completes");
            finalApp.handoff.dismiss();
            finalApp.handoff.dismiss();
            Check.equal(Arrays.asList(ActionAudit.Status.APPROVED,
                approve ? ActionAudit.Status.COMPLETED : ActionAudit.Status.CANCELLED),
                audit.values().iterator().next(), "the run records one aggregate outcome after its final handoff");
        }
    }

    static void guardsRoutineAlarm() throws Exception {
        StopEpoch stop = new StopEpoch();
        RuleStore rules = new RuleStore();
        List<org.aevora.pocket.tools.AlarmTool.Alarm> alarms = new ArrayList<>();
        LocalTools tools = new LocalTools(new ActionGrants(new SecretKeySpec(new byte[32], "HmacSHA256"), stop, () -> 10),
            stop, rules, null, (id, category, status, destination, details) -> {}, null,
            alarm -> new org.aevora.pocket.tools.AlarmTool("test.clock", "test.clock/.Alarm", "Clock", alarm, alarms::add));
        String steps = tools.draftedRoutineSteps("{\"steps\":[{\"alarm\":\"07:25 on weekdays called Studio\"},"
            + "{\"calculate\":\"6*7\"}]}", "Set the Studio alarm and calculate 6*7", 0);
        LocalTools.PlanReview review = tools.reviewRoutine("job", "Job", steps, 0);
        Check.that(review.actions.get(0).contains("07:25 · Weekdays") && review.actions.get(0).contains("test.clock"),
            "review shows exact alarm and Clock");
        LocalTools.PlanRun run = tools.runPlan(review);
        Check.that(run.handoff.isAlarm() && alarms.isEmpty(), "alarm requires separate confirmation");
        Check.that(run.handoff.approve().ok && alarms.size() == 1, "alarm only sent once");
        Check.equal(Arrays.asList(2, 3, 4, 5, 6), alarms.get(0).days, "weekday extras preserved");
        Check.equal("Studio", alarms.get(0).label, "reviewed label stays bound");
        Check.that(tools.continuePlan(run, line -> {}).summary.endsWith("2. 42"), "calculation waits for resumption");
        LocalTools.HandoffApproval stale = tools.runPlan(tools.reviewRoutine("job", "Job", steps, 0)).handoff;
        rules.put(new Rule("block-clock", "test.clock", ActionCategory.CREATE_EVENT, null,
            Effect.BLOCK, RuleDuration.PERMANENT), null);
        Check.that(!stale.approve().ok && alarms.size() == 1, "late Clock block prevents alarm");
        try {
            tools.draftedRoutineSteps("{\"steps\":[{\"alarm\":\"25:00\"}]}", "Draft the specified routine steps", 0);
            throw new AssertionError("Invalid alarm time accepted");
        } catch (ToolException expected) {
            Check.equal(ToolException.INVALID_INPUT, expected.code, "invalid time rejected in draft");
        }
    }

    static void guardsRoutineMaps() throws Exception {
        StopEpoch stop = new StopEpoch();
        RuleStore rules = new RuleStore();
        List<org.aevora.pocket.tools.MapHandoffTool.Request> opened = new ArrayList<>();
        java.util.concurrent.atomic.AtomicBoolean locked = new java.util.concurrent.atomic.AtomicBoolean();
        LocalTools tools = new LocalTools(new ActionGrants(new SecretKeySpec(new byte[32], "HmacSHA256"), stop, () -> 10),
            stop, rules, null, (id, category, status, destination, details) -> {}, null, null,
            request -> new org.aevora.pocket.tools.MapHandoffTool(request, "test.maps", "test.maps/.Map", "Maps", () -> {
                if (locked.get()) throw new ToolException("PHONE_ONLY", "Phone-only lock blocks map handoffs.");
                opened.add(request);
            }));
        String steps = tools.draftedRoutineSteps("{\"steps\":[{\"map\":\"show map for Largo do Carmo & café\"},"
            + "{\"map\":\"walking directions from Westminster Abbey to SW1A 1AA\"}]}", "Draft the specified routine steps", 0);
        LocalTools.PlanReview review = tools.reviewRoutine("job", "Job", steps, 0);
        Check.that(review.actions.get(0).contains("Largo do Carmo & café"), "search preserved");
        Check.that(review.actions.get(1).contains("SW1A 1AA") && review.actions.get(1).contains("Westminster Abbey")
            && review.actions.get(1).contains("Walking"), "exact route details in review");
        LocalTools.PlanRun first = tools.runPlan(review);
        Check.that(first.handoff.isMap() && !first.handoff.isDirections() && opened.isEmpty(), "search awaits approval");
        Check.that(first.handoff.approve().ok && opened.size() == 1, "only search handed off");
        LocalTools.PlanRun second = tools.continuePlan(first, line -> {});
        Check.that(second.handoff.isDirections() && opened.size() == 1, "directions await their own approval");
        locked.set(true);
        Check.equal("PHONE_ONLY", second.handoff.approve().errorCode, "late phone-only lock blocks the request");
        Check.equal(1, opened.size(), "locked route never reached Maps");
        for (String invalid : Arrays.asList("open maps", "walking directions from Westminster Abbey", "show map for")) {
            try {
                tools.reviewPlan("map " + invalid, true, 0);
                throw new AssertionError("Invalid map step passed");
            } catch (ToolException expected) {
                Check.equal(ToolException.INVALID_INPUT, expected.code, "map without a destination refused");
            }
        }
    }

    static void guardsRoutineCalendar() throws Exception {
        StopEpoch stop = new StopEpoch();
        RuleStore rules = new RuleStore();
        List<org.aevora.pocket.tools.CalendarDraftTool.Draft> opened = new ArrayList<>();
        java.time.ZoneId zone = java.time.ZoneId.of("Europe/Lisbon");
        LocalTools tools = new LocalTools(new ActionGrants(new SecretKeySpec(new byte[32], "HmacSHA256"), stop, () -> 10),
            stop, rules, null, (id, category, status, destination, details) -> {}, null, null, null, specification -> {
                org.aevora.pocket.tools.CalendarDraftTool.Draft event =
                    org.aevora.pocket.tools.CalendarDraftTool.planDraft(specification, zone);
                return new org.aevora.pocket.tools.CalendarDraftTool(event, "test.calendar", "test.calendar/.NewEvent",
                    "Calendar", opened::add);
            });
        String request = "Draft a Calendar event called Workshop for 2027-01-20 at 15:30 for 25 minutes.";
        String explicit = org.aevora.pocket.tools.PlanDraft.explicitCalendar(request);
        Check.that(explicit != null, "exact Calendar description does not need a model");
        String steps = tools.draftedRoutineSteps(explicit, request, 0) + "\ncalculate 6*7";
        try {
            tools.draftedRoutineSteps("{\"steps\":[{\"calendar\":\"Planning | 2027-01-20 15:30 | 25\"}]}",
                "Draft Workshop", 0);
            throw new AssertionError("Model supplied a different Calendar title");
        } catch (ToolException expected) {
            Check.equal(ToolException.INVALID_INPUT, expected.code, "changed title refused");
        }
        LocalTools.PlanReview review = tools.reviewRoutine("job", "Job", steps, 0);
        Check.that(review.actions.get(0).contains("Workshop") && review.actions.get(0).contains("15:30")
            && review.actions.get(0).contains("15:55") && review.actions.get(0).contains("test.calendar"), "exact Calendar review");
        LocalTools.PlanRun run = tools.runPlan(review);
        Check.that(run.handoff.isCalendar() && opened.isEmpty(), "calendar editor awaits approval");
        Check.that(run.handoff.approve().ok && opened.size() == 1, "one Calendar draft handed off");
        Check.equal(25 * 60_000L, opened.get(0).end - opened.get(0).start, "exact duration");
        Check.that(tools.continuePlan(run, line -> {}).summary.endsWith("2. 42"), "next step awaits Continue");
        LocalTools.HandoffApproval stale = tools.runPlan(tools.reviewRoutine("job", "Job", steps, 0)).handoff;
        rules.put(new Rule("block-calendar", "test.calendar", ActionCategory.CREATE_EVENT, null,
            Effect.BLOCK, RuleDuration.PERMANENT), null);
        Check.that(!stale.approve().ok && opened.size() == 1, "late Calendar rule prevents the handoff");
        for (String invalid : Arrays.asList("Workshop | tomorrow 15:30 | 25", "Workshop | 2027-02-29 15:30 | 25",
                "Workshop | 2027-03-28 01:30 | 25", "Workshop | 2027-01-20 15:30 | 0")) {
            try {
                tools.reviewPlan("calendar " + invalid, true, 0);
                throw new AssertionError("Invalid Calendar step accepted: " + invalid);
            } catch (ToolException expected) {
                Check.equal(ToolException.INVALID_INPUT, expected.code, "invalid or ambiguous local date refused");
            }
        }
    }

    static void guardsRoutine() throws Exception {
        ActionPlanTests test = new ActionPlanTests();
        String steps = "calculate 6*7\ncalculate 7*8";
        LocalTools.PlanReview allowed = test.tools.reviewRoutine("work", "Start work", steps, 0);
        List<String> progress = new ArrayList<>();
        Check.equal("1. 42\n2. 56", test.tools.runPlan(allowed, progress::add).summary, "routine output");
        Check.equal(Arrays.asList("1. 42", "1. 42\n2. 56"), progress, "per-step progress");
        LocalTools.PlanReview blocked = test.tools.reviewRoutine("work", "Start work", steps, 0);
        test.rules.put(new Rule("block-routines", null, ActionCategory.RUN_ROUTINE, null, Effect.BLOCK, RuleDuration.PERMANENT), null);
        Check.that(test.tools.runPlan(blocked).summary.contains("blocked"), "policy change after review blocks routine");
        test = new ActionPlanTests();
        LocalTools.PlanReview stale = test.tools.reviewRoutine("work", "Start work", steps, 0);
        test.stop.trigger();
        Check.equal("Stopped", test.tools.runPlan(stale).summary, "stopping invalidates a reviewed routine");
    }

    static void bindsRoutineInputs() throws Exception {
        ActionPlanTests test = new ActionPlanTests();
        RoutineTemplate template = RoutineTemplate.parse("calculate {copies}*7\ncalculate {copies}+1\ntimer {break_time}");
        Check.equal(Arrays.asList("copies", "break_time"), new ArrayList<>(template.parameters.keySet()), "inputs in use order");
        Map<String, String> values = new java.util.LinkedHashMap<>();
        values.put("copies", "6");
        values.put("break_time", "2 minutes");
        String resolved = template.resolve(values);
        Check.equal("calculate (6)*7\ncalculate (6)+1\ntimer 120s", resolved, "numbers and durations bound");
        LocalTools.PlanReview review = test.tools.reviewRoutine("template", "Print run", resolved, 0);
        LocalTools.PlanRun run = test.tools.runPlan(review);
        Check.equal("1. 42\n2. 7", run.summary, "reused number executed");
        Check.that(run.timer != null && test.forwarded.isEmpty(), "timer still waits for its approval");
        Check.that(test.tools.approveTimer(run.timer).ok, "bound timer approved");
        Check.equal(Collections.singletonList(120), test.forwarded, "canonical duration passed to the Clock");
        values.put("copies", "6\ntimer 7s");
        try {
            template.resolve(values);
            throw new AssertionError("Parameter added an action");
        } catch (IllegalArgumentException expected) { }
        values.put("copies", "6");
        values.put("break_time", "2m\ncalculate 2");
        try {
            template.resolve(values);
            throw new AssertionError("Duration added an action");
        } catch (ToolException expected) { }
        try {
            RoutineTemplate.parse("calculate {same}\ntimer {same}");
            throw new AssertionError("One value had incompatible types");
        } catch (IllegalArgumentException expected) { }
    }

    private static Map<String, Object> calculator(String id, String expression, List<String> deps, String value) {
        Object expect = value == null ? null : Schema.map("type", "tool_returned", "field", "result", "equals", value);
        return Schema.map("id", id, "tool", "calc.evaluate", "args",
            Schema.map("expression", expression), "dependsOn", deps, "expect", expect);
    }

    private static Map<String, Object> timer() {
        return Schema.map("id", "timer", "tool", TimerTool.NAME,
            "args", Schema.map("seconds", 120), "dependsOn", Collections.emptyList());
    }

    @SafeVarargs
    private static String plan(Map<String, Object>... steps) {
        return Json.write(Schema.map("echoPlan", 1L, "planId", "fixture", "goal", "Check plan",
            "steps", Arrays.asList(steps)));
    }

    private void reject(String text) throws Exception {
        try {
            tools.reviewPlan(text, false, 0);
            throw new AssertionError("Invalid action plan was accepted");
        } catch (ToolException error) {
            Check.equal(ToolException.INVALID_INPUT, error.code, "invalid plan");
        }
    }
}
