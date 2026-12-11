package org.aevora.pocket.guardian;

import java.time.DayOfWeek;
import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import org.aevora.pocket.tools.CalendarDraftTool;
import org.aevora.pocket.tools.AlarmTool;
import org.aevora.pocket.tools.PhoneDraftTool;
import org.aevora.pocket.tools.EmailDraftTool;
import org.aevora.pocket.tools.MapHandoffTool;

/** PC unit tests for the Guardian rules engine. Exits non-zero on any failure. */
public final class GuardianRulesTests {
    private static final String WA = "com.whatsapp";
    private static final String SMS = "com.google.android.apps.messaging";
    // Monday 2026-11-30 12:00 UTC.
    private static final long NOW = ZonedDateTime.of(2026, 11, 30, 12, 0, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli();
    private static final Target ALICE = Target.contact("alice");
    private static final Target BOB = Target.contact("bob");

    private static int passed;
    private static final List<String> failures = new ArrayList<>();
    private static long clockMs = NOW;

    interface Test { void run() throws Exception; }

    public static void main(String[] args) {
        test("SEND defaults to ASK_FIRST", GuardianRulesTests::sendDefault);
        test("PURCHASE is blocked even under an ALLOW rule", GuardianRulesTests::purchase);
        test("READ_SCREEN in a banking app is blocked", GuardianRulesTests::banking);
        test("OTP text is blocked under an ALLOW rule", GuardianRulesTests::otp);
        test("Secret text and field detectors", GuardianRulesTests::detectors);
        test("Most specific rule wins", GuardianRulesTests::specificity);
        test("Active temporary rule beats permanent", GuardianRulesTests::temporary);
        test("Several targets take the most restrictive", GuardianRulesTests::multiTarget);
        test("IRREVERSIBLE floor unless explicit ALLOW", GuardianRulesTests::irreversible);
        test("Taint floor on risky categories only", GuardianRulesTests::taint);
        test("Autopilot lifts default ASK but not BLOCK, taint or explicit ASK", GuardianRulesTests::autopilot);
        test("Stop epoch blocks older requests", GuardianRulesTests::stop);
        test("Missing layer blocks", GuardianRulesTests::layer);
        test("ONE_USE rule consumed by the grant issuer", GuardianRulesTests::oneUse);
        test("Protected key: loosening needs a fresh, matching, unused proof", GuardianRulesTests::protectedKey);
        test("Protected key: tightening needs no proof", GuardianRulesTests::tightening);
        test("Protected temporary approvals cannot outlast their reviewed expiry", GuardianRulesTests::expiryReplacement);
        test("Protected scheduled restrictions cannot leave a gap after midnight", GuardianRulesTests::scheduleReplacement);
        test("Calendar drafts use exact local times and reject clock gaps or overlaps", GuardianRulesTests::calendarDraftTimes);
        test("Alarm time and repeat days match Android Clock conventions", GuardianRulesTests::alarmTimes);
        test("Phone drafts accept one number and preserve message text", GuardianRulesTests::phoneDrafts);
        test("Email drafts validate one address and one-line subjects", GuardianRulesTests::emailDrafts);
        test("Map destinations preserve text and reject hidden line changes", GuardianRulesTests::mapDestinations);
        test("Presets skip loosening changes without proof", GuardianRulesTests::presets);
        test("JSON save/load round trip", GuardianRulesTests::json);
        test("Action grant exact request, step, tool, arguments, app and target binding", ActionGrantTests::scope);
        test("Canonical JSON and target ordering survive equivalent inputs", ActionGrantTests::canonical);
        test("Ambiguous JSON rejected before grant issuance", ActionGrantTests::rejectAmbiguousInputs);
        test("Action grant signature, closure, expiry and Stop", ActionGrantTests::lifecycle);
        test("Concurrent action grant redemption has one winner", ActionGrantTests::concurrentRedeem);
        test("Local calculator uses Guardian policy, one-use permission and Stop", LocalToolTests::guardedCalculator);
        test("Local timer requires current, single-use approval", LocalToolTests::timerApproval);
        test("Local handoff records review and outcome and requires a durable approval record", LocalToolTests::actionAudit);
        test("Editable global Guardian rules persist atomically and replace preset rules", LocalToolTests::persistedRule);
        test("App rules override global policy, temporary rules expire, and one-use grants remain bound", LocalToolTests::appScopedRules);
        test("Screen capture reviews retain their audit identity through cancellation, Stop and completion", LocalToolTests::screenAuditLifecycle);
        test("Screen approval binds one app and window, rejects protected apps and honours Stop", LocalToolTests::screenApproval);
        test("Live sharing stays in its approved window and revokes on Stop, dismissal or policy changes", LocalToolTests::liveScreenApproval);
        test("Screen labels have their own one-use scope and filter obvious secrets and embedded instructions", LocalToolTests::screenLabelScopeAndFilter);
        test("Stop shortcuts recognise distinct key presses, alternating shakes and standalone voice commands", LocalToolTests::stopShortcutsRecogniseDeliberateInput);
        test("Tool executes the immutable arguments passed to redemption", LocalToolTests::argumentsFrozenDuringRedeem);
        test("Memory requires delete confirmation and honours Stop", LocalToolTests::memoryApproval);
        test("Plans validate their schema and execute in dependency order", ActionPlanTests::validatesGraph);
        test("Local model drafts require a valid plan and explicit approval", ActionPlanTests::guardsModelDraft);
        test("Routine drafts bind named inputs at run time", ActionPlanTests::draftsRoutineInputs);
        test("Spoken routine edits preserve step order, parameters and installed app destinations", ActionPlanTests::stagesOrderedRoutineEdits);
        test("Spoken routine reminders bind dates and repeating days without guessing the time",
            org.aevora.pocket.RoutineReminderRequestTests::acceptsSpecificOneTimeAndWeeklyRequests);
        test("Weekly routine reminders follow local time after a zone change",
            org.aevora.pocket.RoutineReminderRequestTests::recurringRemindersFollowTheNewLocalClock);
        test("Routine app launches require a fresh exact-destination approval", ActionPlanTests::guardsRoutineApp);
        test("App commands recognise spoken requests and keep URLs and multi-step instructions out", ActionPlanTests::readsAppRequests);
        test("Routine handoffs resume once and retain reviewed order", ActionPlanTests::continuesRoutineHandoffs);
        test("Routine alarms retain their reviewed time, repeat, label and Clock", ActionPlanTests::guardsRoutineAlarm);
        test("Routine map searches and routes bind exact reviewed details", ActionPlanTests::guardsRoutineMaps);
        test("Routine Calendar drafts bind exact reviewed date, time and editor", ActionPlanTests::guardsRoutineCalendar);
        test("Daily Briefing keeps timed and all-day events on the reviewed local date", CalendarAgendaTests::filtersTimedAndAllDayEvents);
        test("Notification replies keep alert data apart from guidance and only accept draft text", NotificationDraftTests::keepsReplyTextSeparateFromActions);
        test("Plan cancellation, expectations and separate timer approval", ActionPlanTests::guardsHandoff);
        test("Routines recheck policy and Stop and report each result", ActionPlanTests::guardsRoutine);
        test("Routine inputs bind only typed operands and leave timers subject to approval", ActionPlanTests::bindsRoutineInputs);
        test("Cloud approval binds one exact text request and displays reply text only", CloudEgressTests::approvalBindsExactText);
        test("OpenAI streams visible text, requires completion and stops delivery on cancellation", CloudEgressTests::openAiStreamingFrames);
        test("Gemini streams model output and retains terminal usage", CloudEgressTests::geminiStreamingFrames);
        test("Claude streams text blocks and merges cumulative usage", CloudEgressTests::claudeStreamingFrames);
        test("The cloud watchdog disconnects a stream that stalls after text", CloudEgressTests::stalledStreamDisconnects);
        test("The hosted network gate checks reviewed bytes, expiry and one-use permits", CloudEgressTests::networkPermitIsBoundAndExpires);
        test("Handoff deadlines record expiry once and refuse late approval", LocalToolTests::handoffExpiryIsSingleUse);
        test("Guardian records reasons and matched rule identifiers with explicit closure", LocalToolTests::recordsDecisionAndClosureReasons);
        test("Model folder recognises raw Ollama blob names without bypassing import verification", org.aevora.pocket.ModelCatalogueDownloadTests::recognisesOllamaBlobNames);
        test("The model catalogue fits the pinned download rules", org.aevora.pocket.ModelCatalogueDownloadTests::acceptsTheWholePinnedCatalogue);
        test("Explicit reasoning can select an enabled model with the library default", org.aevora.pocket.ModelCatalogueDownloadTests::explicitReasoningUsesAnEnabledModel);
        test("Explicit reasoning receives a bounded longer reply", org.aevora.pocket.ModelCatalogueDownloadTests::explicitReasoningReceivesABoundedLongerReply);
        test("Media routes only to enabled models with the required component", org.aevora.pocket.ModelCatalogueDownloadTests::routesMediaOnlyToCapableEnabledModels);
        test("Model download approvals bind the network request and honour policy and Stop", DownloadGateTests::bindsReviewedCatalogueDownloads);
        test("Gemini review binds its own endpoint and discards thought and tool output", CloudEgressTests::geminiScope);
        test("Claude review binds the Messages API, version and exact question", CloudEgressTests::claudeScope);
        test("Cloud routing prefers recent reliable providers and falls back without evidence", CloudRoutingTests::prefersObservedReliableProviders);
        test("Cloud routing bounds sample history and penalises failures", CloudRoutingTests::boundsHistoryAndPenalisesFailures);
        test("Cloud timing starts after approval and audit and records provider outcome", CloudEgressTests::measuresApprovedProviderAttemptsOnly);
        test("Cloud spending cap blocks sends and settles the reservation with provider usage", CloudEgressTests::capsBeforeTransportAndSettlesUsage);
        test("Cloud spending accounts for provider-specific thinking and cache token fields", CloudEgressTests::providerTokenAccounting);
        test("Cloud egress fails closed on settings, cancellation, credentials, expiry, Stop and audit failure", CloudEgressTests::failsClosed);
        System.out.println(passed + " passed, " + failures.size() + " failed");
        for (String f : failures) System.out.println("FAIL " + f);
        System.exit(failures.isEmpty() ? 0 : 1);
    }

    private static void test(String name, Test t) {
        clockMs = NOW;
        try {
            t.run();
            passed++;
            System.out.println("ok   " + name);
        } catch (Throwable e) {
            failures.add(name + ": " + e);
        }
    }

    private static RuleStore store(Rule... rules) throws AuthRequired {
        RuleStore s = new RuleStore(() -> clockMs);
        for (Rule r : rules) s.put(r, null);
        return s;
    }

    private static Decision decide(RuleStore s, Request.Builder b) {
        return new RuleEngine(s, SensitiveApps.defaults()).decide(b.build(), clockMs, new StopEpoch());
    }

    private static Rule rule(String id, String app, ActionCategory c, Target t, Effect e) {
        return new Rule(id, app, c, t, e, RuleDuration.PERMANENT);
    }

    private static void sendDefault() throws Exception {
        Decision d = decide(store(), Request.builder(WA, ActionCategory.SEND).targets(ALICE));
        Check.equal(Effect.ASK_FIRST, d.effect, "send");
        Check.equal(null, d.ruleId, "no rule");
    }

    private static void purchase() throws Exception {
        Decision d = decide(store(rule("p", null, ActionCategory.PURCHASE, null, Effect.ALLOW)),
                Request.builder("com.amazon.mShop.android.shopping", ActionCategory.PURCHASE));
        Check.equal(Effect.BLOCK, d.effect, "purchase");
        Check.that(d.forbiddenZone, "forbidden zone flag");
    }

    private static void banking() throws Exception {
        RuleStore s = store(rule("r", null, ActionCategory.READ_SCREEN, null, Effect.ALLOW));
        Check.equal(Effect.BLOCK, decide(s, Request.builder("com.example.mybank", ActionCategory.READ_SCREEN)).effect, "bank");
        Check.equal(Effect.BLOCK, decide(s, Request.builder("com.x8bit.bitwarden", ActionCategory.READ_SCREEN)).effect, "listed");
        Check.equal(Effect.ALLOW, decide(s, Request.builder("com.example.notes", ActionCategory.READ_SCREEN)).effect, "notes");
    }

    private static void otp() throws Exception {
        RuleStore s = store(rule("t", SMS, ActionCategory.TYPE_TEXT, null, Effect.ALLOW));
        boolean secret = SecretDetector.textLooksSecret("482913");
        Decision d = decide(s, Request.builder(SMS, ActionCategory.TYPE_TEXT).typing(false, secret, false));
        Check.equal(Effect.BLOCK, d.effect, "otp");
        Check.that(d.forbiddenZone, "forbidden zone flag");
        Check.equal(Effect.ALLOW, decide(s, Request.builder(SMS, ActionCategory.TYPE_TEXT)).effect, "plain text");
        Check.equal(Effect.BLOCK, decide(s, Request.builder(SMS, ActionCategory.TYPE_TEXT).typing(false, false, true)).effect, "missing node");
    }

    private static void detectors() {
        Check.that(SecretDetector.textLooksSecret(" 1234 "), "4 digits");
        Check.that(SecretDetector.textLooksSecret("4111 1111 1111 1111"), "card");
        Check.that(SecretDetector.textLooksSecret("4111-1111-1111-1111"), "card dashes");
        Check.that(!SecretDetector.textLooksSecret("4111 1111 1111 1112"), "bad Luhn");
        Check.that(SecretDetector.textLooksSecret("GB82 WEST 1234 5698 7654 32"), "IBAN");
        Check.that(!SecretDetector.textLooksSecret("see you at 1230 tomorrow"), "sentence");
        Check.that(!SecretDetector.textLooksSecret("123"), "3 digits");
        Check.that(SecretDetector.fieldLooksSecret(null, null, false, 0x81), "text password input type");
        Check.that(SecretDetector.fieldLooksSecret(null, null, false, 0x12), "number password input type");
        Check.that(!SecretDetector.fieldLooksSecret(null, null, false, 0x01), "plain text input type");
        Check.that(SecretDetector.fieldLooksSecret("smsOTPCode", null, false, 0x01), "camel OTP hint");
        Check.that(SecretDetector.fieldLooksSecret(null, "Enter PIN", false, 0x01), "PIN label");
        Check.that(!SecretDetector.fieldLooksSecret("Postcode", "Shipping address", false, 0x01), "postcode, shipping");
    }

    private static void specificity() throws Exception {
        RuleStore s = store(rule("all", null, ActionCategory.SEND, null, Effect.ALLOW),
                rule("bob", null, ActionCategory.SEND, BOB, Effect.BLOCK),
                rule("wa", WA, ActionCategory.SEND, null, Effect.ASK_FIRST),
                rule("wa-bob", WA, ActionCategory.SEND, BOB, Effect.ALLOW));
        Check.equal("wa-bob", decide(s, Request.builder(WA, ActionCategory.SEND).targets(BOB)).ruleId, "app+target");
        Check.equal("wa", decide(s, Request.builder(WA, ActionCategory.SEND).targets(ALICE)).ruleId, "app");
        Check.equal("bob", decide(s, Request.builder(SMS, ActionCategory.SEND).targets(BOB)).ruleId, "target");
        Decision all = decide(s, Request.builder(SMS, ActionCategory.SEND).targets(ALICE));
        Check.equal("all", all.ruleId, "all");
        Check.equal(Effect.ALLOW, all.effect, "all effect");
        RuleStore groups = store(rule("family", null, ActionCategory.CALL, Target.group("family"), Effect.ALLOW));
        Check.equal(Effect.ALLOW, decide(groups, Request.builder(SMS, ActionCategory.CALL)
                .targets(Target.contact("mum", "family"))).effect, "group rule covers member");
    }

    private static void temporary() throws Exception {
        RuleStore s = store(rule("perm", WA, ActionCategory.SEND, null, Effect.BLOCK),
                new Rule("hour", WA, ActionCategory.SEND, null, Effect.ALLOW, RuleDuration.until(NOW + 3_600_000)));
        Check.equal("hour", decide(s, Request.builder(WA, ActionCategory.SEND)).ruleId, "temporary active");
        clockMs = NOW + 7_200_000;
        Check.equal(Effect.BLOCK, decide(s, Request.builder(WA, ActionCategory.SEND)).effect, "temporary expired");
    }

    private static void multiTarget() throws Exception {
        RuleStore s = store(rule("a", null, ActionCategory.SEND, ALICE, Effect.ALLOW),
                rule("b", null, ActionCategory.SEND, BOB, Effect.BLOCK));
        Check.equal(Effect.ALLOW, decide(s, Request.builder(WA, ActionCategory.SEND).targets(ALICE)).effect, "alice");
        Check.equal(Effect.BLOCK, decide(s, Request.builder(WA, ActionCategory.SEND).targets(ALICE, BOB)).effect, "both");
        Check.equal(Effect.ASK_FIRST, decide(s, Request.builder(WA, ActionCategory.SEND)
                .targets(ALICE, Target.contact("carol"))).effect, "alice + unknown");
    }

    private static void irreversible() throws Exception {
        Decision d = decide(store(), Request.builder(null, ActionCategory.WRITE_MEMORY).sideEffect(Request.SideEffect.IRREVERSIBLE));
        Check.equal(Effect.ASK_FIRST, d.effect, "default allow raised");
        Check.equal(Arrays.asList("irreversible"), d.floorsApplied, "floor named");
        RuleStore s = store(rule("w", null, ActionCategory.WRITE_MEMORY, null, Effect.ALLOW));
        Check.equal(Effect.ALLOW, decide(s, Request.builder(null, ActionCategory.WRITE_MEMORY)
                .sideEffect(Request.SideEffect.IRREVERSIBLE)).effect, "explicit allow");
    }

    private static void taint() throws Exception {
        RuleStore s = store(rule("s", null, ActionCategory.SEND, null, Effect.ALLOW),
                rule("w", null, ActionCategory.WEB, null, Effect.ALLOW));
        Check.equal(Effect.ASK_FIRST, decide(s, Request.builder(WA, ActionCategory.SEND).tainted(true)).effect, "send");
        Check.equal(Effect.ASK_FIRST, decide(s, Request.builder(null, ActionCategory.WEB).suspectedInjection(true)).effect, "web");
        Check.equal(Effect.ALLOW, decide(s, Request.builder(WA, ActionCategory.TAP).tainted(true)).effect, "tap");
        Check.equal(Effect.ALLOW, decide(s, Request.builder(WA, ActionCategory.SEND)).effect, "untainted");
    }

    private static void autopilot() throws Exception {
        RuleStore s = store(rule("block-call", null, ActionCategory.CALL, BOB, Effect.BLOCK),
                rule("ask-post", null, ActionCategory.POST, null, Effect.ASK_FIRST));
        Check.equal(Effect.ASK_FIRST, decide(s, Request.builder(SMS, ActionCategory.SEND)
                .routineAutopilot(true)).effect, "user request cannot inherit autopilot");
        Check.equal(Effect.ASK_FIRST, decide(s, Request.builder(SMS, ActionCategory.SEND)
                .origin(Request.Origin.PROACTIVE).routineAutopilot(true)).effect, "proactive request cannot inherit autopilot");
        Check.equal(Effect.ALLOW, decide(s, Request.builder(SMS, ActionCategory.CALL).targets(ALICE).origin(Request.Origin.ROUTINE).routineAutopilot(true)).effect, "default ask lifted");
        Check.equal(Effect.ALLOW, decide(s, Request.builder(null, ActionCategory.WRITE_MEMORY).origin(Request.Origin.ROUTINE).routineAutopilot(true)
                .sideEffect(Request.SideEffect.IRREVERSIBLE)).effect, "floor lifted");
        Check.equal(Effect.BLOCK, decide(s, Request.builder(SMS, ActionCategory.CALL).targets(BOB).origin(Request.Origin.ROUTINE).routineAutopilot(true)).effect, "block kept");
        Check.equal(Effect.ASK_FIRST, decide(s, Request.builder(SMS, ActionCategory.SEND).tainted(true).origin(Request.Origin.ROUTINE).routineAutopilot(true)).effect, "taint kept");
        Check.equal(Effect.ASK_FIRST, decide(s, Request.builder(SMS, ActionCategory.POST).origin(Request.Origin.ROUTINE).routineAutopilot(true)).effect, "explicit ask kept");
        Check.equal(Effect.BLOCK, decide(s, Request.builder(null, ActionCategory.PURCHASE).origin(Request.Origin.ROUTINE).routineAutopilot(true)).effect, "forbidden kept");
    }

    private static void stop() throws Exception {
        StopEpoch epoch = new StopEpoch();
        RuleEngine engine = new RuleEngine(store(), SensitiveApps.defaults());
        Request before = Request.builder(null, ActionCategory.COMPUTE).requestEpoch(epoch.current()).build();
        Check.equal(Effect.ALLOW, engine.decide(before, NOW, epoch).effect, "before stop");
        epoch.trigger();
        Decision d = engine.decide(before, NOW, epoch);
        Check.equal(Effect.BLOCK, d.effect, "after stop");
        Check.equal("stopped", d.reason, "reason");
        Request after = Request.builder(null, ActionCategory.COMPUTE).requestEpoch(epoch.current()).build();
        Check.equal(Effect.ALLOW, engine.decide(after, NOW, epoch).effect, "new epoch");
    }

    private static void layer() throws Exception {
        Check.equal(Effect.BLOCK, decide(store(), Request.builder(null, ActionCategory.COMPUTE).layerGranted(false)).effect, "layer");
    }

    private static void oneUse() throws Exception {
        RuleStore s = store(new Rule("once", WA, ActionCategory.SEND, null, Effect.ALLOW, RuleDuration.oneUse()));
        RuleEngine engine = new RuleEngine(s, SensitiveApps.defaults());
        Check.equal(Effect.ALLOW, engine.decide(Request.builder(WA, ActionCategory.SEND).build(), NOW, new StopEpoch()).effect, "unused");
        Check.equal(Effect.ALLOW, engine.decide(Request.builder(WA, ActionCategory.SEND).build(), NOW, new StopEpoch()).effect, "decide does not consume");
        Check.that(engine.consume("once"), "consumed");
        Check.equal(Effect.ASK_FIRST, engine.decide(Request.builder(WA, ActionCategory.SEND).build(), NOW, new StopEpoch()).effect, "after consume");
        Check.that(!engine.consume("once"), "second consume");
    }

    private static void protectedKey() throws Exception {
        RuleStore s = store(rule("ask-send", null, ActionCategory.SEND, null, Effect.ASK_FIRST));
        s.protect(new ProtectedKey(null, ActionCategory.SEND, null));
        Rule loosen = rule("wa-bob", WA, ActionCategory.SEND, BOB, Effect.ALLOW);
        Check.throwsAuthRequired(() -> s.put(loosen, null), "no proof");
        Check.throwsAuthRequired(() -> s.put(loosen, new AuthProof("wrong", NOW)), "wrong hash");
        Check.throwsAuthRequired(() -> s.put(loosen, new AuthProof(RuleStore.operationHashPut(loosen), NOW - 61_000)), "stale proof");
        AuthProof proof = new AuthProof(RuleStore.operationHashPut(loosen), NOW - 1_000);
        s.put(loosen, proof);
        Check.equal(2, s.rules().size(), "added with proof");
        s.remove("wa-bob", null); // tightening
        Check.throwsAuthRequired(() -> s.put(loosen, proof), "proof reused");
        // Sunday 09:00-10:00 UTC: not active now (Monday noon), still loosening when it would be.
        Rule scheduled = new Rule("sunday", WA, ActionCategory.SEND, null, Effect.ALLOW,
                RuleDuration.schedule(EnumSet.of(DayOfWeek.SUNDAY), 540, 600, "UTC"));
        Check.that(!scheduled.duration.isActive(NOW), "schedule inactive now");
        Check.throwsAuthRequired(() -> s.put(scheduled, null), "scheduled allow outside window");
        Check.throwsAuthRequired(() -> s.unprotect(new ProtectedKey(null, ActionCategory.SEND, null), null), "unprotect");
        s.put(rule("wa-call", WA, ActionCategory.CALL, null, Effect.ALLOW), null); // unprotected key
    }

    private static void tightening() throws Exception {
        RuleStore s = store(rule("allow-send", WA, ActionCategory.SEND, null, Effect.ALLOW));
        s.protect(new ProtectedKey(WA, ActionCategory.SEND, null));
        s.put(rule("block-bob", WA, ActionCategory.SEND, BOB, Effect.BLOCK), null);
        s.put(rule("allow-send", WA, ActionCategory.SEND, null, Effect.ASK_FIRST), null);
        Check.equal(2, s.rules().size(), "both tightenings applied");
    }

    private static void expiryReplacement() throws Exception {
        Rule early = new Rule("temporary", WA, ActionCategory.SEND, null, Effect.ALLOW, RuleDuration.until(NOW + 60_000));
        Rule late = new Rule("temporary", WA, ActionCategory.SEND, null, Effect.ALLOW, RuleDuration.until(NOW + 120_000));
        RuleStore s = store(early);
        s.protect(new ProtectedKey(WA, ActionCategory.SEND, null));
        Check.throwsAuthRequired(() -> s.put(late, null), "extending an approval requires fresh proof");
        Check.equal(early, s.rules().get(0), "rejected edit did not change the expiry");
        s.put(late, new AuthProof(RuleStore.operationHashPut(late), NOW));
        s.put(early, null);
        clockMs = NOW + 90_000;
        Check.equal(Effect.ASK_FIRST, decide(s, Request.builder(WA, ActionCategory.SEND)).effect, "shortened approval expired");
    }

    private static void scheduleReplacement() throws Exception {
        Rule narrow = new Rule("overnight", WA, ActionCategory.SEND, null, Effect.BLOCK,
            RuleDuration.schedule(EnumSet.of(DayOfWeek.SUNDAY), 23 * 60, 60, "UTC"));
        Rule wide = new Rule("overnight", WA, ActionCategory.SEND, null, Effect.BLOCK,
            RuleDuration.schedule(EnumSet.of(DayOfWeek.SUNDAY), 23 * 60, 120, "UTC"));
        RuleStore s = store(narrow);
        s.protect(new ProtectedKey(WA, ActionCategory.SEND, null));
        s.put(wide, null);
        Check.throwsAuthRequired(() -> s.put(narrow, null), "shortening a protected restriction requires proof");
        clockMs = NOW - 10 * 3_600_000 - 30 * 60_000;
        Check.equal(Effect.BLOCK, decide(s, Request.builder(WA, ActionCategory.SEND)).effect, "restriction survives Monday rollover");
    }

    private static void presets() throws Exception {
        RuleStore s = store();
        s.protect(new ProtectedKey(null, ActionCategory.SEND, null));
        RuleStore.PresetResult r = s.applyPreset(Preset.conversation(), null);
        Check.equal(0, r.skipped, "conversation tightens");
        Check.equal(Effect.BLOCK, decide(s, Request.builder(WA, ActionCategory.SEND)).effect, "send blocked");
        r = s.applyPreset(Preset.assistant(), null);
        Check.that(r.skipped > 0, "loosening skipped");
        Check.equal(Effect.BLOCK, decide(s, Request.builder(WA, ActionCategory.SEND)).effect, "send still blocked");
        Check.equal(Effect.ALLOW, decide(s, Request.builder(WA, ActionCategory.OPEN)).effect, "open restored to default");
        r = s.applyPreset(Preset.assistant(), new AuthProof(RuleStore.operationHashPreset(Preset.assistant()), NOW));
        Check.equal(0, r.skipped, "with proof");
        Check.equal(Effect.ASK_FIRST, decide(s, Request.builder(WA, ActionCategory.SEND)).effect, "assistant send");
        s.applyPreset(Preset.operator(Arrays.asList(WA)), null);
        Check.equal(Effect.ALLOW, decide(s, Request.builder(WA, ActionCategory.READ_SCREEN)).effect, "operator screen");
    }

    private static void mapDestinations() {
        Check.equal("Largo do Carmo, Lisboa & café", MapHandoffTool.place("  Largo do Carmo, Lisboa & café  "), "destination text");
        for (String command : new String[]{"Go to this location on Google maps SW1A 1AA",
                "Open Maps and give me directions to postcode SW1A 1AA",
                "Open Google Maps and enter postcode SW1A 1AA as the destination",
                "Open map and put in a direction via postcode SW1A 1AA",
                "Open Maps and use a route using the postal code SW1A 1AA",
                "Show directions using postcode SW1A 1AA", "SW1A 1AA"}) {
            MapHandoffTool.Request request = MapHandoffTool.request(command);
            Check.that(request != null && request.directions && !request.open, "postcode command routed");
            Check.equal("SW1A 1AA", request.place, "postcode was preserved");
        }
        Check.equal("SW1A 1AA", MapHandoffTool.request("Directions to postcode S W one A one A A.").place,
            "spelled-out UK postcode");
        Check.equal("SW1A 1AA", MapHandoffTool.request("Go to sw1a1aa").place, "compact UK postcode");
        Check.equal("EC1A 1BB", MapHandoffTool.request("Directions from E C one A one B B to Lisbon").origin,
            "spelled-out starting postcode");
        Check.equal("W1A 0AX", MapHandoffTool.request("Open maps and enter W one A zero A X").place,
            "spoken zero and separated letters");
        Check.equal("1000-001", MapHandoffTool.request("Directions to postcode 1000-001").place,
            "Portuguese postal code preserved");
        Check.equal("1000-001", MapHandoffTool.request(
            "Open Maps and put in postal code one zero zero zero dash zero zero one").place, "spoken Portuguese postal code");
        Check.equal("10001", MapHandoffTool.request("zip code 10001").place, "labelled five-digit postal code");
        Check.that(MapHandoffTool.request("10001") == null, "bare five-digit input stays a normal chat");
        Check.equal("", MapHandoffTool.request("Open Maps and use a route via Westminster to Oxford").place,
            "route-via wording must supply one postal code");
        Check.that(MapHandoffTool.request("Show directions via the bridge") == null,
            "a spoken waypoint without a destination is ambiguous");
        Check.equal("One New Change", MapHandoffTool.request("Directions to One New Change").place,
            "ordinary place name preserved");
        Check.that(MapHandoffTool.request("Open Google Map").open, "standalone map launch");
        MapHandoffTool.Request planned = MapHandoffTool.request(
            "Open Google Maps and give me directions from Westminster Abbey to postcode SW1A 1AA by foot").checked();
        Check.equal("Westminster Abbey", planned.origin, "exact route origin");
        Check.equal("SW1A 1AA", planned.place, "exact route destination");
        Check.equal(MapHandoffTool.Mode.WALKING, planned.mode, "closed walking mode");
        planned = MapHandoffTool.request("cycling directions to SW1A 1AA from Westminster Abbey").checked();
        Check.equal(MapHandoffTool.Mode.BICYCLING, planned.mode, "early mode and late origin");
        Check.that(MapHandoffTool.request("What can you do with map?") == null, "ordinary questions remain questions");
        for (String invalid : new String[]{"", "A\nB", "A\u202eB", String.join("", java.util.Collections.nCopies(241, "a"))}) {
            try {
                MapHandoffTool.place(invalid);
                throw new AssertionError("Invalid map destination accepted");
            } catch (IllegalArgumentException expected) { }
        }
    }

    private static void emailDrafts() {
        EmailDraftTool.Draft draft = EmailDraftTool.parse("name+tag@example.com | Côte & notes | A\r\nB | C");
        Check.equal("name+tag@example.com", draft.recipient, "one exact recipient");
        Check.equal("Côte & notes", draft.subject, "UTF-8 subject");
        Check.equal("A\nB | C", draft.message, "line breaks and delimiter in the body");
        for (String recipient : new String[]{"one@example.com,two@example.com", "one@example.com?bcc=two@example.com",
                "a..b@example.com", "a@-example.com", "one\n@example.com"}) {
            try {
                EmailDraftTool.draft(recipient, "Test", "Body");
                throw new AssertionError("Invalid recipient accepted");
            } catch (IllegalArgumentException expected) { }
        }
        try {
            EmailDraftTool.draft("name@example.com", "Test\r\nBcc: other@example.com", "Body");
            throw new AssertionError("A multi-line subject was accepted");
        } catch (IllegalArgumentException expected) { }
    }

    private static void phoneDrafts() {
        PhoneDraftTool.Draft sms = PhoneDraftTool.parse("+1 (202) 555-0123 | Hello | see you\nsoon", true);
        Check.equal("+12025550123", sms.number, "single canonical recipient");
        Check.equal("Hello | see you\nsoon", sms.message, "exact multiline text after the first separator");
        Check.that(!PhoneDraftTool.parse("020 5555 0123", false).isSms(), "dialler carries no message");
        for (String invalid : Arrays.asList("123;456", "123,456", "*#06#", "tel:+12025550123", "+0123", "555?body=other")) {
            try {
                PhoneDraftTool.parse(invalid, false);
                throw new AssertionError("Accepted ambiguous or non-number recipient");
            } catch (IllegalArgumentException expected) {
                Check.that(expected.getMessage().contains("one phone number"), "explains invalid recipient");
            }
        }
    }

    private static void alarmTimes() {
        AlarmTool.Alarm morning = AlarmTool.parse("12:05 a.m. on Sunday, Monday called Morning prep");
        Check.equal(0, morning.hour, "midnight hour");
        Check.equal(5, morning.minute, "minute");
        Check.equal(Arrays.asList(1, 2), morning.days, "Android Sunday and Monday");
        Check.equal("Morning prep", morning.label, "label");
        Check.equal(12, AlarmTool.parse("12 pm").hour, "noon hour");
        Check.equal(19, AlarmTool.parse("19:30").hour, "24-hour clock");
        Check.equal(Arrays.asList(2, 3, 4, 5, 6), AlarmTool.parse("7 am on weekdays").days, "weekdays");
        Check.that(AlarmTool.parse("noon").days.isEmpty(), "one-time alarm has no repeat days");
        for (String invalid : Arrays.asList("7", "24:00", "12:60", "00:30 pm", "8 am on Funday")) {
            try {
                AlarmTool.parse(invalid);
                throw new AssertionError("Accepted invalid alarm time or days " + invalid);
            } catch (IllegalArgumentException expected) {
                Check.that(!expected.getMessage().isEmpty(), "validation explains the alarm problem");
            }
        }
    }

    private static void calendarDraftTimes() {
        ZoneId london = ZoneId.of("Europe/London");
        CalendarDraftTool.Draft event = CalendarDraftTool.parse(" Team review ", "2027-01-20 15:30", "45", london);
        Check.equal("Team review", event.title, "title shown in review");
        Check.equal(45L * 60_000, event.end - event.start, "duration");
        Check.equal(java.time.Instant.parse("2027-01-20T15:30:00Z").toEpochMilli(), event.start, "local start timestamp");
        for (String invalid : Arrays.asList("2027-03-28 01:30", "2027-10-31 01:30", "2027-02-29 09:00")) {
            try {
                CalendarDraftTool.parse("Team review", invalid, "45", london);
                throw new AssertionError("Accepted ambiguous or invalid date " + invalid);
            } catch (IllegalArgumentException expected) {
                Check.that(!expected.getMessage().isEmpty(), "validation explains the date problem");
            }
        }
    }

    private static void json() throws Exception {
        RuleStore s = store(rule("a", WA, ActionCategory.SEND, BOB, Effect.ALLOW),
                rule("g", null, ActionCategory.CALL, Target.group("fam \"ily\""), Effect.BLOCK),
                new Rule("u", null, ActionCategory.WEB, null, Effect.ALLOW, RuleDuration.until(NOW + 5)),
                new Rule("o", SMS, ActionCategory.TAP, null, Effect.ASK_FIRST, RuleDuration.oneUse()),
                new Rule("s", null, ActionCategory.POST, null, Effect.BLOCK,
                        RuleDuration.schedule(EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), 1320, 420, "Europe/London")));
        s.protect(new ProtectedKey(WA, ActionCategory.SEND, BOB));
        String json = s.toJson();
        RuleStore loaded = RuleStore.fromJson(json, () -> clockMs);
        Check.equal(s.rules(), loaded.rules(), "rules");
        Check.equal(s.protectedKeys(), loaded.protectedKeys(), "keys");
        Check.equal(json, loaded.toJson(), "stable text");
    }
}
