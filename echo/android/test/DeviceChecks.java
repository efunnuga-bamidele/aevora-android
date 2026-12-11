package org.aevora.pocket.tests;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.aevora.pocket.guardian.ActionGrantKeys;
import org.aevora.pocket.guardian.CloudProvider;
import org.aevora.pocket.guardian.GuardianSettings;
import org.aevora.pocket.guardian.MemoryGateway;
import org.aevora.pocket.guardian.StopEpoch;
import org.aevora.pocket.memory.MemoryStore;
import org.aevora.pocket.memory.MemoryContext;
import org.aevora.pocket.memory.MemoryItem;
import org.aevora.pocket.memory.PrivacyLabel;
import org.aevora.pocket.memory.NoteReview;
import org.aevora.pocket.memory.SpeechExamples;

public class DeviceChecks extends Instrumentation {
    private String model;
    private String audioWord, selectedMediaModel;
    private boolean historyOnly, visionOnly, screenOnly, modelOnly, audioOnly, planOnly;
    static final String AUDIO_FIXTURE = "echo-gemma-audio-fixture.wav";
    private boolean uiOnly, routineHandoffOnly;
    private boolean reasoningOnly;

    public void onCreate(Bundle args){
        super.onCreate(args);
        model=args.getString("model","LLAMA");
        historyOnly="true".equals(args.getString("history_only"));
        visionOnly="true".equals(args.getString("vision_only"));
        screenOnly="true".equals(args.getString("screen_only"));
        modelOnly="true".equals(args.getString("model_only"));
        audioOnly="true".equals(args.getString("audio_only"));
        planOnly="true".equals(args.getString("plan_only"));
        uiOnly="true".equals(args.getString("ui_only"));
        routineHandoffOnly="true".equals(args.getString("routine_handoff_only"));
        reasoningOnly="true".equals(args.getString("reasoning_only"));
        audioWord=args.getString("audio_word", "marigold");
        selectedMediaModel=args.getString("media_model", audioOnly ? "GEMMA4_E2B" : "QWEN_4B");
        start();
    }
    private <T extends View> T find(View root,Class<T> type,String text){
        if (type.isInstance(root) && (text == null
                || (root instanceof TextView && text.equalsIgnoreCase(((TextView)root).getText().toString()))
                || (root.getContentDescription() != null && text.equalsIgnoreCase(root.getContentDescription().toString()))))
            return type.cast(root);
        if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){
            T found=find(group.getChildAt(i),type,text);if(found!=null)return found;}}
        return null;
    }
    public void onStart(){
        Bundle result=new Bundle();
        android.content.SharedPreferences preferences=getTargetContext().getSharedPreferences("Chat",0);
        String previousModel=preferences.getString("model",null);
        java.util.Set<String> savedEnabled = preferences.getStringSet("enabledModels", null);
        java.util.Set<String> previousEnabled = savedEnabled == null ? null : new java.util.HashSet<>(savedEnabled);
        boolean previousAuto = preferences.getBoolean("modelAuto", false), hadAuto = preferences.contains("modelAuto");
        String previousHistory = preferences.getString("historyModel", null);
        boolean hadReadAloud = preferences.contains("readAloud");
        boolean oldReadAloud = preferences.getBoolean("readAloud", true);
        boolean hadSaveHistory = preferences.contains("saveHistory");
        boolean oldSaveHistory = preferences.getBoolean("saveHistory", true);
        // The suite checks capture-proof (FLAG_SECURE) windows, so run with screenshots of ECHO off.
        boolean hadAllowScreenshots = preferences.contains("allowScreenshots");
        boolean oldAllowScreenshots = preferences.getBoolean("allowScreenshots", true);
        preferences.edit().putBoolean("allowScreenshots", false).commit();
        String auditFixture = "echo.guardian.device-suite." + java.util.UUID.randomUUID();
        int status = Activity.RESULT_CANCELED;
        try {
            if (reasoningOnly) {
                preferences.edit().putString("model", "QWEN_4B")
                    .putStringSet("enabledModels", java.util.Collections.singleton("QWEN_4B"))
                    .putBoolean("modelAuto", false).putBoolean("readAloud", false).putBoolean("saveHistory", false).commit();
                Intent launch = getTargetContext().getPackageManager().getLaunchIntentForPackage("org.aevora.pocket");
                Activity activity = startActivitySync(launch);
                checkReasoningReply(activity);
                result.putString("reasoningReply", "Explicit local reasoning completed and identified Qwen3.5 4B");
                checkLocalInferenceFailure(activity);
                result.putString("localInferenceFailure", "Invalid weights returned a recovery message without raw diagnostics");
                status = Activity.RESULT_OK;
                return;
            }
            if (visionOnly || screenOnly || audioOnly) {
                String mediaModel = selectedMediaModel;
                preferences.edit().putString("model", mediaModel)
                    .putStringSet("enabledModels", java.util.Collections.singleton(mediaModel))
                    .putBoolean("modelAuto", false).putBoolean("readAloud", false).putBoolean("saveHistory", screenOnly).commit();
                Intent open = getTargetContext().getPackageManager().getLaunchIntentForPackage("org.aevora.pocket");
                Activity activity = startActivitySync(open);
                if (screenOnly) {
                    checkScreenConversation(activity, activity.getWindow().getDecorView());
                    result.putString("screenConversation", "Qwen answered red in chat and blue from a queued Voice question. Fresh frames required and both replies stayed out of history");
                } else if (audioOnly) {
                    checkAudioVision(activity, activity.getWindow().getDecorView());
                    result.putString("audioInference", mediaModel + " read the spoken fixture through the ECHO composer: "
                        + readFixtureReply(activity.getWindow().getDecorView()));
                } else {
                    checkVision(activity, activity.getWindow().getDecorView());
                    result.putString("vision", mediaModel + " answered the synthetic camera question through the ECHO composer: "
                        + readFixtureReply(activity.getWindow().getDecorView()));
                }
                status = Activity.RESULT_OK;
                return;
            }
            if (!modelOnly && !planOnly && !uiOnly && !routineHandoffOnly) {
                checkHistory();
                result.putString("history","Persistence, model isolation and targeted clearing verified");
                if (historyOnly) { status = Activity.RESULT_OK; return; }
                checkGuardianKey();
                result.putString("guardian", "Android Keystore HMAC, exact scope, single use and Stop verified");
            }
            if (!uiOnly) preferences.edit().putString("model",model)
                .putStringSet("enabledModels", java.util.Collections.singleton(model)).putBoolean("modelAuto", false)
                .putBoolean("readAloud", false).putBoolean("saveHistory", false).commit();
            Intent i=getTargetContext().getPackageManager().getLaunchIntentForPackage("org.aevora.pocket");
            Activity a=startActivitySync(i);
            routineField(a.getClass(), "guardianSettings").set(a, isolatedGuardian(a, auditFixture));
            View root=a.getWindow().getDecorView();
            if (uiOnly) {
                checkComposerLayout(a, root);
                checkSideMenu(a, root);
                checkReasoningModelChoice(a);
                result.putString("reasoningChoice", "Think harder selects an enabled reasoning model and honours chat pins");
                checkLocalInferenceTemperature(a);
                result.putString("localThermalGate", "Local inference uses four threads normally, two at moderate heat and rejects severe heat");
                checkRunningThermalWatch(a);
                result.putString("runningThermalWatch", "A severe signal stops the running local process once");
                checkOptions(a, false);
                checkScreenshotPreference(a);
                checkSettingsBack(a, result);
                checkBriefingMidnight(a);
                result.putString("briefingMidnight", "Late delivery from the previous local day is rejected");
                checkScreenReadingSettings(a);
                result.putString("screenReadingSettings", "Accessibility opens only after the explicit settings action");
                checkVoicePanel(a);
                checkModelLibraryAppearance(a);
                checkModelRemoval(a);
                result.putString("componentRepair", "Wrong-size component offered repair and removal actions");
                checkDownloadProgress(a);
                result.putString("downloadProgress", "Queued, progress and verification labels update in place");
                checkPetPicker(a);
                if (checkPetTapAction(a))
                    result.putString("avatarOverlay", "Live movement preferences and accessible tap actions verified");
                checkWorkshopOnMain(a);
                result.putString("ui", "Composer, voice, nested settings, Daily Briefing, model buttons and avatar checks passed");
                status = Activity.RESULT_OK;
                return;
            }
            if (routineHandoffOnly) {
                checkRoutines(a, root, true);
                result.putString("routineApp", "Reviewed Settings handoff resumed in ECHO and required separate Clock confirmation");
                status = Activity.RESULT_OK;
                return;
            }
            if (planOnly) {
                checkPlan(a, root);
                result.putString("plan", "Manual and local-model drafts waited for review and ran approved calculations in order");
                checkRoutines(a, root, true);
                result.putString("routineDraft", "A local-model routine draft was cancellable, editable, and saved only after review");
                result.putString("spokenRoutineEdit", "Foreground transcript opened a saved routine and added a reviewed local-model step");
                result.putString("routineApp", "Settings opened after confirmation, then the routine resumed in ECHO and requested Clock separately");
                result.putString("routineAlarm", "Drafted weekday alarm preserved its time, repeat and label through separate Clock confirmation");
                result.putString("routineMaps", "Map search and walking directions required separate approval, preserving origin and postcode");
                result.putString("routineCalendar", "A drafted event waited for its own confirmation and handed off exact Calendar editor fields");
                status = Activity.RESULT_OK;
                return;
            }
            if (modelOnly) {
                Class<?> catalog = a.getClassLoader().loadClass("org.aevora.pocket.ChatModel");
                java.lang.reflect.Method lookup = catalog.getDeclaredMethod("named", String.class);
                lookup.setAccessible(true);
                Object selected = lookup.invoke(null, model);
                if (selected == null) throw new AssertionError("Unknown model " + model);
                String label = (String) routineField(catalog, "label").get(selected);
                runOnMainSync(() -> {
                    if (find(root, TextView.class, "On-device chat  ·  " + label) == null)
                        throw new AssertionError("Model did not load: " + label);
                    find(root, EditText.class, null).setText("What is the capital of Portugal? Reply with the city name.");
                    find(root, Button.class, "Send").performClick();
                });
                waitForReply(root, "Lisbon", 90000, false);
                result.putString("modelSmoke", label + " produced Lisbon in the chat composer");
                status = Activity.RESULT_OK;
                return;
            }
            checkComposerLayout(a, root);
            checkStopShortcuts(a);
            result.putString("stopSurfaces", "Notification action, stale action refusal, volume gesture and spoken Stop share the Guardian Stop epoch");
            result.putString("composerLayout", "Stop stays at least 12 dp above the composer, with an anchored input bar and labelled controls");
            checkTranscriptReading(a, root);
            result.putString("transcriptReading", "Growing replies follow the end and preserve earlier reading position until Latest reply is tapped");
            checkReplyTypography(a, root);
            result.putString("replyTypography", "Heading, list and code styling preserved raw source and selection across streaming and earlier replies");
            checkInterruptedReply(a, root);
            result.putString("interruptedReply", "Streaming, Stop, failure and stale delivery preserve reply state correctly");
            checkSideMenu(a, root);
            result.putString("sideMenu", "Top menu button, first-edge drawer and accessible navigation verified");
            checkComposerModel(a, root);
            result.putString("composerModel", "Changed between automatic and manual from the composer and retained the draft");
            checkComposerMedia(a, root);
            result.putString("composerMedia", "Primary action switched between Voice and Send. Missing component, activation and photo-only capability checked");
            checkOptions(a, false);
            checkScreenshotPreference(a);
            checkSettingsBack(a, result);
            result.putString("briefingCalendarReview", "Calendar section obeyed Guardian Block and opened a cancellable review without reading events");
            checkGuardianActivityUpgrade(a);
            checkEditableGuardian(a, root);
            result.putString("guardianRules", "Stored policies governed calculator requests and blocked the selected Clock by app");
            checkOpenApp(a, root);
            result.putString("appFinder", "Installed-app chooser, local app resolution, nickname, Stop, late Guardian block and exact launcher intent verified");
            checkPlayLookup(a, root);
            result.putString("playLookup", "Google Play search, package listing, Cancel and late phone-only block verified");
            checkCalendarDraft(a, root);
            result.putString("calendarDraft", "Calendar editor choice, exact title and times, Cancel and late privacy lock verified");
            checkAlarm(a, root);
            result.putString("alarm", "One-time and weekday intents verified, including Cancel, Stop and late Guardian Block");
            checkPhoneDrafts(a, root);
            result.putString("phoneDrafts", "Default dialler and SMS app binding, exact payload, Cancel and late privacy lock verified");
            result.putString("contactDrafts", "Number-only picker request, Guardian Block, Cancel, Stop, stale results and selected-row validation verified");
            result.putString("emailDrafts", "Editor and inline draft, exact email payload, Guardian Block, Cancel and late phone-only lock verified");
            result.putString("mapHandoffs", "Map search and directions, exact encoded destination, Cancel, phone-only lock and Guardian verified");
            checkTalkTile(a);
            result.putString("talkTile", "Android tile declaration, icon and expiring one-use voice launch checked");
            checkHomeWidget(a);
            result.putString("homeWidget", "Android discovers ECHO shortcuts. RemoteViews render both buttons and Talk targets a private alias");
            checkDefaultAssistant(a, root);
            result.putString("defaultAssistant", "Assist resolves to chat, ignores context and keeps microphone off. Android role request was cancelled");
            checkNotificationDigest(a);
            result.putString("notificationDigest", "Android permission entry, Guardian Block and local triage and credential filtering checked");
            boolean petOverlayChecked = checkPetTapAction(a);
            result.putString("petTap", petOverlayChecked ? "Tap choice, movement settings, accessibility action and approved screen tap priority verified"
                : "Tap choices verified. The avatar overlay was unavailable for movement, accessibility and priority checks");
            checkScreenReader(a);
            checkScreenLaunch(a);
            result.putString("screenLaunch", "Secure app review, Cancel, exact launch, Guardian Block, cross-app and Stop rejection checked");
            result.putString("screenReader", "Read-only accessibility package metadata and local screen attachment cleanup checked");
            checkVoiceCorrection(a, root);
            result.putString("voiceCorrection", "Synthetic dictation can be cancelled, corrected and rerun without saving an example");
            checkVoiceSessionBoundaries(a, root);
            result.putString("voiceSession", "Screen-off and stale callback stopped, background prompt retained draft inputs and required visible review");
            checkVoicePanel(a);
            result.putString("voicePanel", "Listening, thinking, speaking, interruption control and End verified with fixture state changes");
            checkTypedVoiceTurn(a, root);
            result.putString("typedVoiceTurn", "Partial captions, transcript visibility, stale recognition rejection and a completed local voice turn verified");
            checkModels(a);
            result.putString("modelBenchmark", checkModelBenchmark(a));
            checkModelRemoval(a);
            result.putString("modelRemoval", "Remove with Cancel, active model and component deletion, and download actions verified");
            result.putString("models", "Nineteen model entries and their download or activation controls verified");
            checkModelAssetImports(a, root);
            result.putString("mediaDownloads", "Three component rows present. Completed downloads require the matching size and digest");
            checkCloud(a, root, result);
            result.putString("cloud", "Default off, separate OpenAI, Gemini and Claude credentials, destination review and cancellation verified");
            int launcherIcon = a.getApplicationInfo().icon;
            if (launcherIcon == 0 || !(a.getResources().getDrawable(launcherIcon, a.getTheme())
                    instanceof android.graphics.drawable.AdaptiveIconDrawable)) {
                throw new AssertionError("Missing adaptive launcher icon");
            }
            result.putString("icon", "The installed app resolves its themed adaptive launcher resource");
            checkConversations(a, root);
            result.putString("conversations", "Two independent chats, category, search, reopen and targeted deletion verified");
            checkProjects(a, root);
            result.putString("projects", "Project creation, private instructions, documents and notes, local answers, scope and removal checked");
            checkHostedConversation(a, root);
            result.putString("hostedHistory", "Hosted turn reopened with its provider and safe local context. History off skipped storage");
            checkCameraOutput(a, root);
            result.putString("cameraOutput", "Private capture URI, null result intent, bounded full-size photo, cancellation and cleanup checked");
            checkAudioAttachment(a, root);
            result.putString("audioImport", "WAV preview preparation, WAV, MP3, FLAC and AAC/M4A staging and deletion verified");
            checkSharedText(a, root);
            result.putString("share", "Android shared text and files stayed removable draft attachments, with stale imports discarded");
            checkPetPicker(a);
            checkCalculation(root);
            checkAnswerDetails(a, "On this phone · Calculator");
            runOnMainSync(() -> saveLayout(a, root, "echo-conversation.png"));
            checkAppearance(a, root);
            result.putString("appearance", "Eight palettes passed text contrast and retained the conversation and draft");
            checkMemoryUi(a, root);
            result.putString("answerSources", "Exact saved-note evidence reopened, forgotten source unavailable, indexed document and attachment page evidence checked");
            checkNightMemory(a);
            result.putString("nightMemory", "Opt-in idle/charging schedule, read and delete policy, Stop and exact-copy review checked");
            checkSpeechReview(a);
            result.putString("speechReview", "Separate approval, credential screening, deletion and guarded Talk suggestions checked");
            checkMemoryBackupPickers(a);
            checkMemoryBackupRoundTrip(a);
            result.putString("memoryBackup", "Local document export, restore review, late Guardian Block and wrong key checked using isolated databases");
            result.putString("notes", "Private note and local text and PDF documents indexed, cited in chat and forgotten");
            checkPlan(a, root);
            result.putString("plan", "Manual and local-model drafts waited for review and ran approved calculations in order");
            checkRoutines(a, root, false);
            result.putString("routineDraft", "A local-model routine draft was cancellable, editable, and saved only after review");
            result.putString("spokenRoutineEdit", "Foreground transcript opened a saved routine and added a reviewed local-model step");
            result.putString("routineApp", "Settings opened after confirmation, then the routine resumed in ECHO and requested Clock separately");
            result.putString("routineAlarm", "Drafted weekday alarm preserved its time, repeat and label through separate Clock confirmation");
            result.putString("routineMaps", "Map search and walking directions required separate approval, preserving origin and postcode");
            result.putString("routineCalendar", "A drafted event waited for its own confirmation and handed off exact Calendar editor fields");
            result.putString("routines", "Reviewed save and edit, typed inputs, ordered results and separately approved Clock handoff verified");
            result.putString("routineReminders", "Clock recurrence, saved schedule, alarm registration, notification review and stale revision verified");
            result.putString("routineRestart", "Opt-in restart reminder delivered once per boot, opened review, then stopped after disabling");
            result.putString("routineOneTime", "Saved a dated reminder, rejected mismatched delivery, consumed it once and opened routine review");
            result.putString("dailyBriefing", "Tomorrow displays the saved routine reminder. Opt-in alarm, stale delivery and private entry checked");
            checkTimer(a, root);
            result.putString("timer", "Clock received the approved two-minute intent only; dismissal and Stop sent nothing");
            result.putString("calculator", "Guarded calculation returned 42 and rejected division by zero");
            checkWorkshopOnMain(a);
            result.putString("workshop","Companions, facings, stride, size, steady drag, balanced screen-edge gaps and character activities verified");
            checkAttachedFileSend(a, root);
            result.putString("attachedFileSend", "Filename and complete text preview shown before Send. Local reply used the attached contents");
            checkPdfAttachmentSend(a, root);
            result.putString("attachedPdfSend", "PDF shared, previewed and answered on-device with the supplied page and no saved turn");
            AtomicReference<String> submissionError = new AtomicReference<>();
            runOnMainSync(() -> {
                EditText draft = find(root, EditText.class, null);
                Button send = find(root, Button.class, "Send");
                if (draft == null || send == null) {
                    submissionError.set("Composer controls are missing");
                    return;
                }
                if (model.equals("QWEN_4B")
                        && find(root, TextView.class, "On-device chat  ·  Qwen3.5 4B") == null) {
                    submissionError.set("Qwen was not selected");
                    return;
                }
                draft.setText("What is the capital of Portugal? Reply with the city name.");
                send.performClick();
            });
            if (submissionError.get() != null) throw new AssertionError(submissionError.get());
            AtomicReference<String> answer=new AtomicReference<>("");
            long deadline=SystemClock.elapsedRealtime()+90000;
            while(SystemClock.elapsedRealtime()<deadline && !answer.get().toLowerCase().contains("lisbon")){
                SystemClock.sleep(500);
                runOnMainSync(()->{
                    TextView response=findResponse(root);
                    if(response!=null)answer.set(response.getText().toString());
                });
                if(answer.get().contains("failed"))break;
            }
            if(!answer.get().toLowerCase().contains("lisbon")){
                String dir=a.getApplicationInfo().nativeLibraryDir;
                ProcessBuilder pb=new ProcessBuilder(dir+"/libanswer.so","-m",new java.io.File(a.getFilesDir(),"everyday.gguf").getPath(),"-p","Portugal","-n","1","--no-conversation","--no-warmup","-c","1024","-ngl","0");
                pb.environment().put("LD_LIBRARY_PATH",dir);pb.redirectErrorStream(true);
                java.lang.Process process=pb.start();process.getOutputStream().close();
                StringBuilder log=new StringBuilder();
                try(java.io.BufferedReader r=new java.io.BufferedReader(new java.io.InputStreamReader(process.getInputStream()))){String line;while((line=r.readLine())!=null){log.append(line).append(" ");}}
                throw new AssertionError("Local response: "+answer.get()+" diagnostic: "+log.substring(0,Math.min(log.length(),1800)));
            }
            result.putString("answer",answer.get());
            checkLatestReplyActions(a);
            result.putString("replyActions", "Completed reply shows Copy reply and Read aloud");
            checkReplyRetry(a, root);
            result.putString("replyRetry", "Local repeat saved a second answer and preserved the first answer and composer draft");
            String modelName = "QWEN_4B".equals(model) ? "Qwen3.5 4B" : "Llama 3.2 3B";
            checkAnswerDetails(a, "On this phone · " + modelName);
            result.putString("answerDetails", "Actual local model, calculator, staged text and reopened hosted provider identified");
            checkSaveReplyAsNote(a, root);
            result.putString("replyNote", "Cancel kept memory off. Reviewed edit saved a private confirmed note and left the reply visible");
            checkCloudContinuation(a, root, modelName);
            result.putString("cloudContinuation", "A partial Gemini fixture was completed by the local model and reopened with both producers");
            result.putBoolean("on_device_recogniser",
                android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(a));
            runOnMainSync(() -> find(root, Button.class, "Stop").performClick());
            checkOptions(a, true);
            SystemClock.sleep(1000);
            result.putString("status","Chat generated Lisbon and the Show floating avatar button was invoked");
            status = Activity.RESULT_OK;
        }catch(Throwable e){
            Throwable cause = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null
                ? e.getCause() : e;
            result.putString("error", cause.toString());
            StringBuilder location = new StringBuilder();
            for (StackTraceElement frame : cause.getStackTrace()) {
                if (!getClass().getName().equals(frame.getClassName())) continue;
                if (location.length() > 0) location.append(" > ");
                location.append(frame.getMethodName()).append(':').append(frame.getLineNumber());
            }
            if (location.length() > 0) result.putString("testLocation", location.toString());
        } finally {
            SharedPreferences.Editor restore = preferences.edit().putString("model", previousModel)
                .putString("historyModel", previousHistory).putStringSet("enabledModels", previousEnabled);
            if (hadAuto) restore.putBoolean("modelAuto", previousAuto);
            else restore.remove("modelAuto");
            if (hadReadAloud) restore.putBoolean("readAloud", oldReadAloud);
            else restore.remove("readAloud");
            if (hadSaveHistory) restore.putBoolean("saveHistory", oldSaveHistory);
            else restore.remove("saveHistory");
            if (hadAllowScreenshots) restore.putBoolean("allowScreenshots", oldAllowScreenshots);
            else restore.remove("allowScreenshots");
            try {
                if (!restore.commit()) throw new IllegalStateException("Could not restore model and history settings");
                getTargetContext().deleteDatabase(auditFixture + ".activity.db");
                getTargetContext().deleteSharedPreferences(auditFixture);
            } catch (RuntimeException cleanupError) {
                status = Activity.RESULT_CANCELED;
                result.putString("cleanupError", cleanupError.toString());
            }
            // finish() can end this process before any following cleanup runs.
            finish(status, result);
        }
    }

    private String checkModelBenchmark(Activity activity) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method open = chat.getDeclaredMethod("showModels");
        open.setAccessible(true);
        java.lang.reflect.Field action = routineField(chat, "appActionDialog"), running = routineField(chat, "runningBenchmark");
        String key = new File(activity.getFilesDir(), "qwen06.gguf").isFile() ? "QWEN_SMALL" : "LLAMA";
        String name = "QWEN_SMALL".equals(key) ? "Qwen3 0.6B" : "Llama 3.2 3B";
        SharedPreferences results = activity.getSharedPreferences("model-benchmarks", Context.MODE_PRIVATE);
        String old = results.getString(key, null);
        results.edit().remove(key).commit();
        AtomicReference<Dialog> library = new AtomicReference<>();
        AtomicReference<AlertDialog> panel = new AtomicReference<>();
        try {
            runOnMainSync(() -> {
                Dialog models = (Dialog)invokeFixture(open, activity);
                library.set(models);
                Button benchmark = find(models.getWindow().getDecorView(), Button.class, "Benchmark " + name);
                if (benchmark == null) throw new AssertionError("Installed model benchmark action missing");
                benchmark.performClick();
            });
            AlertDialog test = awaitAppDialog(activity, action);
            panel.set(test);
            runOnMainSync(() -> test.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            String measured = null;
            long deadline = SystemClock.elapsedRealtime() + 45000;
            while (measured == null && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(200);
                measured = results.getString(key, null);
            }
            String[] fields = measured == null ? new String[0] : measured.split("/", -1);
            if (fields.length != 4 || Double.parseDouble(fields[3]) <= 0 || Long.parseLong(fields[2]) <= 0) {
                AtomicReference<String> message = new AtomicReference<>();
                runOnMainSync(() -> {
                    TextView display = test.getWindow().getDecorView().findViewWithTag("modelBenchmarkResult");
                    message.set(display == null ? "" : display.getText().toString());
                });
                throw new AssertionError("The model benchmark did not produce native decoding and elapsed results. " + message.get());
            }
            waitForIdleSync();
            runOnMainSync(() -> {
                test.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                test.getButton(DialogInterface.BUTTON_NEUTRAL).performClick();
            });
            if (running.get(activity) != null || !measured.equals(results.getString(key, null)))
                throw new AssertionError("Stop left a benchmark running or replaced the previous measurement");
            return name + " · " + fields[3] + " tokens/s, " + fields[1] + " ms to first text, " + fields[2] + " ms total";
        } finally {
            runOnMainSync(() -> {
                if (panel.get() != null) panel.get().dismiss();
                if (library.get() != null) library.get().dismiss();
            });
            results.edit().putString(key, old).commit();
        }
    }

    private void checkWorkshopOnMain(Activity activity) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> {
            try { checkWorkshop(activity); }
            catch (ReflectiveOperationException | AssertionError error) { failure.set(error); }
        });
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private void checkModelLibraryAppearance(Activity activity) throws ReflectiveOperationException {
        java.lang.reflect.Method open = activity.getClass().getDeclaredMethod("showModels");
        open.setAccessible(true);
        AtomicReference<Dialog> library = new AtomicReference<>();
        runOnMainSync(() -> library.set((Dialog)invokeFixture(open, activity)));
        try {
            waitForIdleSync();
            runOnMainSync(() -> {
                View pane = library.get().getWindow().getDecorView();
                Button files = find(pane, Button.class, "Model files");
                if (files == null || files.getElevation() != 0f || files.getStateListAnimator() != null)
                    throw new AssertionError("Model library footer has a platform elevation shadow");
                saveLayout(activity, pane, "echo-model-library.png");
                EditText search = find(pane, EditText.class, null);
                if (search == null) throw new AssertionError("Model library search is unavailable");
                search.setText("audio Gemma");
                if (find(pane, TextView.class, "Google Gemma 4 E2B") == null
                        || find(pane, TextView.class, "Google Gemma 4 E4B") == null
                        || find(pane, TextView.class, "Qwen3.5 4B") != null)
                    throw new AssertionError("Audio capability search returned the wrong models");
                search.setText("photo Ollama");
                if (find(pane, TextView.class, "Qwen3.5 4B") == null
                        || find(pane, TextView.class, "Google Gemma 4 E2B") != null)
                    throw new AssertionError("Combined capability and source search returned the wrong models");
            });
        } finally {
            runOnMainSync(() -> library.get().dismiss());
        }
    }

    private void checkModels(Activity activity) throws ReflectiveOperationException {
        java.lang.reflect.Method open = activity.getClass().getDeclaredMethod("showModels");
        open.setAccessible(true);
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                Dialog dialog = (Dialog)open.invoke(activity);
                try {
                    View root = dialog.getWindow().getDecorView();
                    for (String name : new String[]{"Llama 3.2 3B", "Qwen3.5 4B", "Qwen3 0.6B",
                            "DeepSeek R1 Distill 1.5B", "Google Gemma 3 1B", "Qwen2.5 1.5B Instruct", "SmolLM2 1.7B Instruct",
                            "LFM2.5 1.2B Thinking", "LFM3 1.7B", "Google Gemma 4 E2B", "Google Gemma 4 E4B",
                            "Microsoft Phi-4 Mini 3.8B", "Ministral 3B Instruct", "Qwen3 1.7B",
                            "Qwen2.5 Coder 1.5B Instruct", "Qwen2.5 Math 1.5B Instruct", "Qwen2.5 Coder 3B Instruct",
                            "Qwen3.5 2B", "Qwen3.5 0.8B"}) {
                        if (find(root, TextView.class, name) == null) throw new AssertionError("Missing model " + name);
                        if (find(root, Button.class, "Download " + name) == null
                                && find(root, Button.class, "Activate " + name) == null
                                && find(root, Button.class, "Deactivate " + name) == null
                                && find(root, Button.class, "Cancel download " + name) == null)
                            throw new AssertionError("No action for " + name);
                    }
                    for (String name : new String[]{"Qwen3.5 4B photo component", "Google Gemma 4 E2B photo and audio component",
                            "Google Gemma 4 E4B photo and audio component"}) {
                        if (find(root, Button.class, "Download " + name) == null
                                && find(root, Button.class, "Cancel download " + name) == null
                                && find(root, TextView.class, name + " installed") == null)
                            throw new AssertionError("No media-component state for " + name);
                    }
                    Button deactivate = find(root, Button.class, "Deactivate "
                        + ("QWEN_4B".equals(model) ? "Qwen3.5 4B" : "Llama 3.2 3B"));
                    if (deactivate == null) throw new AssertionError("Active model cannot be deactivated");
                    if (deactivate.getElevation() != 0f || deactivate.getStateListAnimator() != null)
                        throw new AssertionError("Model action regained a platform elevation shadow");
                    deactivate.performClick();
                    if (!"NONE".equals(prefs.getString("model", null))) throw new AssertionError("Deactivation was not saved");
                    Button restore = find(root, Button.class, "Activate "
                        + ("QWEN_4B".equals(model) ? "Qwen3.5 4B" : "Llama 3.2 3B"));
                    if (restore == null) throw new AssertionError("Installed model cannot be activated");
                    restore.performClick();
                    Switch auto = find(root, Switch.class, "Choose a local model automatically");
                    auto.performClick();
                    if (!prefs.getBoolean("modelAuto", false)) throw new AssertionError("Automatic selection was not saved");
                    auto.performClick();
                } finally {
                    dialog.dismiss();
                }
            } catch (ReflectiveOperationException | AssertionError error) {
                failure.set(error);
            }
        });
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private void checkDownloadProgress(Activity activity) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method add = chat.getDeclaredMethod("addDownloadStatus", LinearLayout.class, long.class, String.class);
        java.lang.reflect.Method update = chat.getDeclaredMethod("updateDownloadStatus", long.class, String.class);
        add.setAccessible(true);
        update.setAccessible(true);
        runOnMainSync(() -> {
            LinearLayout card = new LinearLayout(activity);
            invokeFixture(add, activity, card, Long.MAX_VALUE, "Fixture model");
            TextView status = (TextView) card.getChildAt(0);
            for (String message : new String[]{"Queued", "Waiting for Wi-Fi", "52% downloaded", "Verifying file…"}) {
                invokeFixture(update, activity, Long.MAX_VALUE, message);
                if (card.getChildAt(0) != status || !message.contentEquals(status.getText())
                        || !("Fixture model · " + message).contentEquals(status.getContentDescription()))
                    throw new AssertionError("Download progress replaced its row or lost its accessible label");
            }
        });
    }

    private void checkModelRemoval(Activity activity) throws Exception {
        Class<?> chat = activity.getClass();
        Class<?> modelType = chat.getClassLoader().loadClass("org.aevora.pocket.ChatModel");
        Class<?> mediaType = chat.getClassLoader().loadClass("org.aevora.pocket.MediaProjector");
        java.lang.reflect.Field active = routineField(chat, "activeModel");
        java.lang.reflect.Field storage = routineField(chat, "modelDirectory");
        java.lang.reflect.Field confirmation = routineField(chat, "appActionDialog");
        java.lang.reflect.Method select = chat.getDeclaredMethod("selectModel", modelType);
        java.lang.reflect.Method open = chat.getDeclaredMethod("showModels");
        java.lang.reflect.Method update = chat.getDeclaredMethod("updateModelLabel");
        select.setAccessible(true);
        open.setAccessible(true);
        update.setAccessible(true);
        Object previous = active.get(activity);
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        String previousModel = prefs.getString("model", null), previousHistory = prefs.getString("historyModel", null);
        Set<String> enabled = prefs.getStringSet("enabledModels", null);
        Set<String> previousEnabled = enabled == null ? null : new HashSet<>(enabled);
        java.util.concurrent.ExecutorService worker = (java.util.concurrent.ExecutorService)routineField(chat, "worker").get(activity);
        File scratch = java.nio.file.Files.createTempDirectory(activity.getCacheDir().toPath(), "echo-remove-check-").toFile();
        File previousPath = (File)storage.get(activity);
        Handler downloads = (Handler)routineField(chat, "downloadHandler").get(activity);
        Runnable poll = (Runnable)routineField(chat, "downloadPoll").get(activity);
        for (Object component : mediaType.getEnumConstants()) {
            Object model = routineField(mediaType, "model").get(component);
            String key = "download." + ((Enum<?>)model).name();
            String componentKey = "download.projector." + ((Enum<?>)component).name();
            if (prefs.contains(key) || prefs.contains(componentKey)) continue;
            File weights = new File(scratch, (String)routineField(modelType, "file").get(model));
            File media = new File(scratch, (String)routineField(mediaType, "file").get(component));
            String label = (String)routineField(modelType, "label").get(model);
            java.lang.reflect.Method mediaLabel = mediaType.getDeclaredMethod("label");
            mediaLabel.setAccessible(true);
            String companion = (String)mediaLabel.invoke(component);
            String failureKey = componentKey + ".failure";
            String previousFailure = prefs.getString(failureKey, null);
            String failure = "Download failed because storage was full. Free some space and try again.";
            AtomicReference<Dialog> library = new AtomicReference<>();
            try {
                java.nio.file.Files.write(weights.toPath(), new byte[]{1, 2, 3});
                java.nio.file.Files.write(media.toPath(), new byte[]{4, 5, 6});
                runOnMainSync(() -> {
                    downloads.removeCallbacks(poll);
                    try { storage.set(activity, scratch); }
                    catch (IllegalAccessException error) { throw new AssertionError(error); }
                    invokeFixture(select, activity, model);
                    prefs.edit().putString(failureKey, failure).apply();
                    library.set((Dialog)invokeFixture(open, activity));
                });
                View panel = library.get().getWindow().getDecorView();
                runOnMainSync(() -> {
                    if (find(panel, TextView.class, "The component file is incomplete or incompatible.") == null)
                        throw new AssertionError("Model Library did not explain a component with the wrong size");
                    if (find(panel, TextView.class, companion + " installed") != null)
                        throw new AssertionError("Model Library treated an incomplete component as installed");
                    if (find(panel, Button.class, "Import " + companion) == null
                            || find(panel, Button.class, "Download " + companion) == null)
                        throw new AssertionError("Model Library did not offer in-place repair");
                    if (find(panel, TextView.class, companion + " · " + failure) == null)
                        throw new AssertionError("Model Library lost the inline download failure");
                    find(panel, Button.class, "Remove " + label).performClick();
                });
                AlertDialog cancelled = awaitAppDialog(activity, confirmation);
                runOnMainSync(() -> {
                    View review = cancelled.getWindow().getDecorView();
                    String withMedia = "Frees " + android.text.format.Formatter.formatFileSize(activity, 6)
                        + ". You can download or import these files again.";
                    String withoutMedia = "Frees " + android.text.format.Formatter.formatFileSize(activity, 3)
                        + ". You can download or import these files again.";
                    if (find(review, TextView.class, withMedia) == null)
                        throw new AssertionError("Remove review omitted the combined storage savings");
                    Switch includeMedia = find(review, Switch.class, null);
                    if (includeMedia == null) throw new AssertionError("Remove review omitted the media component");
                    includeMedia.setChecked(false);
                    if (find(review, TextView.class, withoutMedia) == null)
                        throw new AssertionError("Remove review did not update storage savings");
                    cancelled.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
                });
                if (!weights.isFile() || !media.isFile() || active.get(activity) != model)
                    throw new AssertionError("Cancel changed model storage or selection");
                runOnMainSync(() -> find(panel, Button.class, "Remove " + label).performClick());
                AlertDialog accepted = awaitAppDialog(activity, confirmation);
                runOnMainSync(() -> accepted.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
                worker.submit(() -> {}).get();
                waitForIdleSync();
                if (weights.exists() || media.exists() || active.get(activity) != null
                        || !"NONE".equals(prefs.getString("model", "")))
                    throw new AssertionError("Confirmed paired removal did not clear its files and active model");
                AtomicReference<Boolean> redownload = new AtomicReference<>(false);
                runOnMainSync(() -> redownload.set(find(panel, Button.class, "Download " + label) != null
                    && find(panel, Button.class, "Download " + companion) != null));
                if (!redownload.get()) throw new AssertionError("Removed files were not offered for download again");
                return;
            } finally {
                weights.delete();
                media.delete();
                scratch.delete();
                runOnMainSync(() -> {
                    if (library.get() != null) library.get().dismiss();
                    try { storage.set(activity, previousPath); active.set(activity, previous); }
                    catch (IllegalAccessException error) { throw new AssertionError(error); }
                    prefs.edit().putString("model", previousModel).putString("historyModel", previousHistory)
                        .putStringSet("enabledModels", previousEnabled).putString(failureKey, previousFailure).commit();
                    invokeFixture(update, activity);
                    downloads.postDelayed(poll, 2500);
                });
            }
        }
        scratch.delete();
        throw new AssertionError("No unused model and media pair available for safe removal testing");
    }

    private void checkModelAssetImports(Activity activity, View root) throws Exception {
        Class<?> chat = activity.getClass();
        Class<?> assetType = chat.getClassLoader().loadClass("org.aevora.pocket.DownloadAsset");
        java.lang.reflect.Constructor<?> asset = assetType.getDeclaredConstructor(String.class, String.class, String.class,
            String.class, String.class, long.class, String.class, String.class);
        java.lang.reflect.Method receive = chat.getDeclaredMethod("importModel", android.net.Uri.class, long.class, assetType);
        asset.setAccessible(true);
        receive.setAccessible(true);
        java.lang.reflect.Field privacyField = routineField(chat, "phonePrivacy");
        Object oldPrivacy = privacyField.get(activity);
        java.lang.reflect.Constructor<?> privacy = oldPrivacy.getClass().getDeclaredConstructor(Context.class, String.class);
        privacy.setAccessible(true);
        String name = "echo-component-check-" + java.util.UUID.randomUUID();
        String slot = "download." + name;
        java.io.File source = java.io.File.createTempFile(name, ".gguf", activity.getCacheDir());
        java.io.File destination = new java.io.File(activity.getFilesDir(), name + ".gguf");
        byte[] expected = "GGUF test bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(expected);
        String hash = String.format(java.util.Locale.ROOT, "%064x", new java.math.BigInteger(1, digest));
        Object entry = asset.newInstance(name, "Fixture media component", "Local fixture", "Fixture", destination.getName(),
            (long) expected.length, hash, "https://127.0.0.1:1/echo-test");
        Object fixturePrivacy = privacy.newInstance(activity, name);
        java.util.concurrent.ExecutorService worker = (java.util.concurrent.ExecutorService) routineField(chat, "worker").get(activity);
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        try {
            privacyField.set(activity, fixturePrivacy);
            String oldAnswer = findResponse(root).getText().toString();
            byte[] altered = expected.clone();
            altered[altered.length - 1] ^= 1;
            for (byte[] bytes : new byte[][]{altered, expected}) {
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(source)) { out.write(bytes); }
                prefs.edit().putLong(slot, Long.MAX_VALUE).commit();
                runOnMainSync(() -> invokeFixture(receive, activity, android.net.Uri.fromFile(source), Long.MAX_VALUE, entry));
                worker.submit(() -> {}).get();
                waitForIdleSync();
                if (destination.exists() != (bytes == expected) || prefs.contains(slot))
                    throw new AssertionError("Component transfer skipped verification or left its download entry behind");
            }
            if (!oldAnswer.contentEquals(findResponse(root).getText())) throw new AssertionError("Download replaced the current chat reply");
            destination.delete();
            java.lang.reflect.Method cancel = chat.getDeclaredMethod("cancelManualImport");
            java.lang.reflect.Method commit = chat.getDeclaredMethod("commitManualImport", android.net.Uri.class,
                java.io.File.class, java.io.File.class);
            cancel.setAccessible(true);
            commit.setAccessible(true);
            java.lang.reflect.Field pending = routineField(chat, "importingLocalModel");
            android.net.Uri uri = android.net.Uri.fromFile(source);
            java.util.concurrent.CountDownLatch proceed = new java.util.concurrent.CountDownLatch(1);
            worker.submit(() -> proceed.await(10, java.util.concurrent.TimeUnit.SECONDS));
            try {
                runOnMainSync(() -> {
                    invokeFixture(receive, activity, uri, -1L, entry);
                    invokeFixture(cancel, activity);
                });
                if (Boolean.TRUE.equals(invokeFixture(commit, activity, uri, source, destination)))
                    throw new AssertionError("A cancelled manual import could still promote its partial file");
            } finally {
                proceed.countDown();
            }
            worker.submit(() -> {}).get();
            waitForIdleSync();
            if (destination.exists() || !source.exists() || pending.getBoolean(activity)
                    || !oldAnswer.contentEquals(findResponse(root).getText()))
                throw new AssertionError("Manual import cancellation left a file, a busy state or a changed chat reply");
        } finally {
            source.delete();
            destination.delete();
            prefs.edit().remove(slot).commit();
            privacyField.set(activity, oldPrivacy);
            activity.deleteSharedPreferences(name);
        }
    }

    private void checkCloud(Activity activity, View root, Bundle report) throws Exception {
        Class<?> settings = activity.getClassLoader().loadClass("org.aevora.pocket.guardian.CloudSettings");
        Class<?> privacy = activity.getClassLoader().loadClass("org.aevora.pocket.guardian.PhonePrivacy");
        Class<?> providerType = activity.getClassLoader().loadClass("org.aevora.pocket.guardian.CloudProvider");
        Object[] providers = providerType.getEnumConstants();
        java.lang.reflect.Field settingsField = routineField(activity.getClass(), "cloudSettings");
        java.lang.reflect.Field privacyField = routineField(activity.getClass(), "phonePrivacy");
        java.lang.reflect.Field gateField = routineField(activity.getClass(), "cloudGate");
        java.lang.reflect.Field pending = routineField(activity.getClass(), "cloudDialog");
        Object existing = settingsField.get(activity), existingGate = gateField.get(activity);
        Object existingPrivacy = privacyField.get(activity);
        String fixture = "echo.cloud.check." + java.util.UUID.randomUUID();
        java.lang.reflect.Constructor<?> privacyConstructor = privacy.getDeclaredConstructor(Context.class, String.class);
        privacyConstructor.setAccessible(true);
        Object isolatedPrivacy = privacyConstructor.newInstance(activity, fixture + ".privacy");
        java.lang.reflect.Field guardianField = routineField(activity.getClass(), "guardianSettings");
        Object previousGuardian = guardianField.get(activity);
        Object isolatedGuardian = isolatedGuardian(activity, fixture + ".rules");
        java.lang.reflect.Constructor<?> constructor = settings.getDeclaredConstructor(
            Context.class, String.class, String.class, privacy, guardianField.getType());
        constructor.setAccessible(true);
        Object isolated = constructor.newInstance(activity, fixture, fixture, isolatedPrivacy, isolatedGuardian);
        char[] dummy = new char[40];
        java.util.Arrays.fill(dummy, 'K');
        java.security.KeyStore keystore = java.security.KeyStore.getInstance("AndroidKeyStore");
        keystore.load(null);
        try {
            guardianField.set(activity, isolatedGuardian);
            settingsField.set(activity, isolated);
            privacyField.set(activity, isolatedPrivacy);
            gateField.set(activity, null);
            sendPrompt(root, "/cloud Explain how a pulley works.");
            waitForReply(root, "Allow cloud requests and add a key in Settings → Cloud.", 6000, true);
            java.lang.reflect.Method save = settings.getMethod("saveKey", providerType, char[].class);
            java.lang.reflect.Method load = settings.getDeclaredMethod("loadKey", providerType);
            load.setAccessible(true);
            settings.getMethod("enabled", boolean.class).invoke(isolated, true);
            for (int i = 0; i < providers.length; i++) {
                java.util.Arrays.fill(dummy, (char)('K' + i));
                Object provider = providers[i];
                save.invoke(isolated, provider, dummy);
                if (i == 0) {
                    sendPrompt(root, "/gemini Explain how a pulley works.");
                    waitForReply(root, "Allow cloud requests and add a key in Settings → Cloud.", 6000, true);
                }
                String credential = ((Enum<?>)provider).name().toLowerCase(java.util.Locale.ROOT) + "Encrypted";
                String ciphertext = activity.getSharedPreferences(fixture, Context.MODE_PRIVATE).getString(credential, "");
                if (ciphertext.isEmpty() || ciphertext.contains(new String(dummy))) throw new AssertionError("Credential was not encrypted");
                byte[] plaintext = (byte[])load.invoke(isolated, provider);
                try {
                    if (plaintext.length != dummy.length || plaintext[0] != dummy[0]) throw new AssertionError("Credential round trip failed");
                } finally { java.util.Arrays.fill(plaintext, (byte)0); }
                checkCloudPreview(activity, root, pending, providerType.getField("command").get(provider) + " ",
                    (String)providerType.getField("label").get(provider),
                    providerType.getField("host").get(provider) + "  ·  " + providerType.getField("model").get(provider));
            }
            checkMeasuredRoute(activity, root, pending, settings, isolated, providers[1], fixture, report);
            checkPhoneOnlyLock(activity, root, pending, settings, isolated, privacy, isolatedPrivacy, gateField.get(activity), report);
            settings.getMethod("removeKey", providerType).invoke(isolated, providers[1]);
            java.lang.reflect.Method hasKey = settings.getMethod("hasKey", providerType);
            if (!(Boolean)hasKey.invoke(isolated, providers[0]) || !(Boolean)hasKey.invoke(isolated, providers[2])
                    || (Boolean)hasKey.invoke(isolated, providers[1]))
                throw new AssertionError("Removing Gemini changed another provider’s credential");
            applyFixtureRule(activity, isolatedGuardian, "SEND", "BLOCK");
            sendPrompt(root, "/cloud Explain how a pulley works.");
            waitForReply(root, "Guardian blocked cloud sends. Check Settings → Guardian.", 6000, true);
            if (pending.get(activity) != null || settings.getMethod("recommendedProvider", String.class).invoke(isolated, "test") != null)
                throw new AssertionError("A blocked cloud provider was still available");
        } finally {
            AlertDialog review = (AlertDialog)pending.get(activity);
            if (review != null) runOnMainSync(review::dismiss);
            settingsField.set(activity, existing);
            guardianField.set(activity, previousGuardian);
            privacyField.set(activity, existingPrivacy);
            gateField.set(activity, existingGate);
            java.util.Arrays.fill(dummy, '\0');
            activity.deleteSharedPreferences(fixture);
            activity.deleteSharedPreferences(fixture + ".privacy");
            activity.deleteSharedPreferences(fixture + ".rules");
            activity.deleteDatabase(fixture + ".rules.activity.db");
            keystore.deleteEntry(fixture);
            keystore.deleteEntry(fixture + ".gemini");
            keystore.deleteEntry(fixture + ".claude");
        }
    }

    private Object isolatedGuardian(Activity activity, String name) throws ReflectiveOperationException {
        Class<?> policy = activity.getClassLoader().loadClass("org.aevora.pocket.guardian.GuardianSettings");
        java.lang.reflect.Constructor<?> load = policy.getDeclaredConstructor(Context.class, String.class);
        load.setAccessible(true);
        return load.newInstance(activity, name);
    }

    private Object enumNamed(Class<?> type, String name) {
        return java.util.Arrays.stream(type.getEnumConstants())
            .filter(value -> name.equals(((Enum<?>)value).name())).findFirst().orElseThrow();
    }

    private void applyFixtureRule(Activity activity, Object policy, String category, String effect) {
        runOnMainSync(() -> {
            try {
                ClassLoader classes = activity.getClassLoader();
                Class<?> action = classes.loadClass("org.aevora.pocket.guardian.ActionCategory");
                Class<?> decision = classes.loadClass("org.aevora.pocket.guardian.Effect");
                policy.getClass().getMethod("setRule", Activity.class, action, decision, Runnable.class)
                    .invoke(policy, activity, enumNamed(action, category), enumNamed(decision, effect), (Runnable)() -> {});
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        });
    }

    private void checkEditableGuardian(Activity activity, View root) throws Exception {
        String fixture = "echo.guardian.check." + java.util.UUID.randomUUID();
        Object policy = isolatedGuardian(activity, fixture);
        java.lang.reflect.Field policyField = routineField(activity.getClass(), "guardianSettings");
        java.lang.reflect.Field tools = routineField(activity.getClass(), "localTools");
        java.lang.reflect.Field review = routineField(activity.getClass(), "calculationDialog");
        Object original = policyField.get(activity), originalTools = tools.get(activity);
        java.lang.reflect.Method show = activity.getClass().getDeclaredMethod("showGuardian");
        show.setAccessible(true);
        try {
            policyField.set(activity, policy);
            tools.set(activity, null);
            runOnMainSync(() -> {
                try {
                    Dialog controls = (Dialog)show.invoke(activity);
                    try {
                        if (find(controls.getWindow().getDecorView(), Button.class, "Calculator · Allow") == null)
                            throw new AssertionError("Guardian did not show the real default rule");
                        if (find(controls.getWindow().getDecorView(), Button.class, "App-specific rules") == null)
                            throw new AssertionError("The app rule editor is missing");
                    } finally { controls.dismiss(); }
                } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            });
            applyFixtureRule(activity, policy, "COMPUTE", "BLOCK");
            verifyPrompt(root, "/calc 8*3", "Guardian blocked this action.");
            Object restored = isolatedGuardian(activity, fixture);
            Class<?> category = activity.getClassLoader().loadClass("org.aevora.pocket.guardian.ActionCategory");
            Object computed = restored.getClass().getMethod("effect", category).invoke(restored, enumNamed(category, "COMPUTE"));
            if (!"BLOCK".equals(((Enum<?>)computed).name())) throw new AssertionError("The rule did not persist");
            applyFixtureRule(activity, policy, "COMPUTE", "ASK_FIRST");
            sendPrompt(root, "/calc 8*3");
            AlertDialog confirmation = null;
            long deadline = SystemClock.elapsedRealtime() + 6_000;
            while (confirmation == null && SystemClock.elapsedRealtime() < deadline) {
                waitForIdleSync();
                confirmation = (AlertDialog)review.get(activity);
                if (confirmation == null) SystemClock.sleep(80);
            }
            if (confirmation == null) throw new AssertionError("Ask did not open a calculation review");
            AlertDialog exact = confirmation;
            runOnMainSync(() -> {
                if (find(exact.getWindow().getDecorView(), TextView.class, "8*3") == null)
                    throw new AssertionError("Calculation review omitted the exact expression");
                exact.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            waitForReply(root, "24", 6_000, true);
            Class<?> phoneClock = activity.getClassLoader().loadClass("org.aevora.pocket.PhoneClock");
            java.lang.reflect.Method clock = phoneClock.getDeclaredMethod("timer", Activity.class);
            clock.setAccessible(true);
            Object target = clock.invoke(null, activity);
            if (target == null) throw new AssertionError("Clock is unavailable on the test phone");
            String clockApp = (String)target.getClass().getField("destinationPackage").get(target);
            applyScopedClockBlock(activity, policy, clockApp);
            verifyPrompt(root, "/timer 7s", "Guardian blocked this timer.");
            assertGuardianAudit(policy);
            java.lang.reflect.Method restart = activity.getClass().getDeclaredMethod("newConversation");
            restart.setAccessible(true);
            runOnMainSync(() -> {
                try { restart.invoke(activity); }
                catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            });
        } finally {
            policyField.set(activity, original);
            tools.set(activity, originalTools);
            activity.deleteSharedPreferences(fixture);
            activity.deleteDatabase(fixture + ".activity.db");
        }
    }

    private void checkOpenApp(Activity activity, View root) throws Exception {
        String target = "com.android.settings";
        String nickname = "test app " + java.util.UUID.randomUUID().toString().substring(0, 8);
        String fixture = "echo.app.check." + java.util.UUID.randomUUID();
        Object policy = isolatedGuardian(activity, fixture);
        java.lang.reflect.Field policyField = routineField(activity.getClass(), "guardianSettings");
        java.lang.reflect.Field tools = routineField(activity.getClass(), "localTools");
        java.lang.reflect.Field preview = routineField(activity.getClass(), "appActionDialog");
        Object original = policyField.get(activity), originalTools = tools.get(activity);
        SharedPreferences nicknames = activity.getSharedPreferences("app-nicknames", Context.MODE_PRIVATE);
        java.util.Map<String, ?> previous = nicknames.getAll();
        List<Intent> opens = new CopyOnWriteArrayList<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (intent.getComponent() == null || !target.equals(intent.getComponent().getPackageName())) return null;
                opens.add(new Intent(intent));
                return new ActivityResult(Activity.RESULT_OK, null);
            }
        };
        addMonitor(monitor);
        try {
            policyField.set(activity, policy);
            tools.set(activity, null);
            sendPrompt(root, "open an app");
            AlertDialog chooser = awaitAppDialog(activity, preview);
            runOnMainSync(() -> {
                View panel = chooser.getWindow().getDecorView();
                ListView rows = find(panel, ListView.class, null);
                EditText search = find(panel, EditText.class, null);
                if (rows == null || rows.getAdapter() == null || search == null)
                    throw new AssertionError("An unnamed request did not show a searchable installed-app list");
                search.setText("echo.ui.fixture.no.app");
                if (rows.getCount() != 0) throw new AssertionError("App search kept unrelated results");
                search.setText(target);
                if (rows.getCount() == 0) throw new AssertionError("App search did not find matching packages");
                android.widget.ListAdapter entries = rows.getAdapter();
                for (int position = 0; position < entries.getCount(); position++) {
                    if (String.valueOf(entries.getItem(position)).endsWith("\n" + target)) {
                        rows.performItemClick(rows, position, entries.getItemId(position));
                        return;
                    }
                }
                throw new AssertionError("The installed-app chooser omitted Android Settings");
            });
            AlertDialog chosen = awaitAppDialog(activity, preview);
            runOnMainSync(() -> {
                if (chosen == chooser || find(chosen.getWindow().getDecorView(), TextView.class, target) == null
                        || !opens.isEmpty())
                    throw new AssertionError("Choosing an app must show its exact review before launch");
                chosen.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
            });
            if (!opens.isEmpty()) throw new AssertionError("Cancelling the chosen app launched it");

            verifyPrompt(root, "find app " + nickname, "No installed apps matched that name.");
            sendPrompt(root, "open app " + target);
            AlertDialog found = awaitAppDialog(activity, preview);
            runOnMainSync(() -> found.getButton(DialogInterface.BUTTON_NEUTRAL).performClick());
            AlertDialog editor = awaitAppDialog(activity, preview);
            runOnMainSync(() -> {
                find(editor.getWindow().getDecorView(), EditText.class, null).setText(nickname);
                editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            waitForReply(root, "Try ‘open " + nickname + "’.", 6000, true);
            if (!opens.isEmpty()) throw new AssertionError("Finding or nicknaming the app opened it");

            sendPrompt(root, "open " + nickname);
            AlertDialog stopped = awaitAppDialog(activity, preview);
            runOnMainSync(() -> find(root, Button.class, "Stop").performClick());
            if (stopped.isShowing() || !opens.isEmpty()) throw new AssertionError("Stop left a launch approval active");

            sendPrompt(root, "open " + nickname);
            AlertDialog stale = awaitAppDialog(activity, preview);
            applyFixtureRule(activity, policy, "OPEN", "BLOCK");
            runOnMainSync(() -> stale.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForReply(root, "Guardian blocked this action.", 6000, true);
            if (!opens.isEmpty()) throw new AssertionError("A blocked launch reached Android");

            applyFixtureRule(activity, policy, "OPEN", "ASK_FIRST");
            sendPrompt(root, "Could you open the " + target + " app for me?");
            AlertDialog approved = awaitAppDialog(activity, preview);
            runOnMainSync(() -> {
                if (find(approved.getWindow().getDecorView(), TextView.class, target) == null)
                    throw new AssertionError("The review omitted the exact destination");
                approved.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            waitForReply(root, "Opened ", 6000, false);
            if (opens.size() != 1) throw new AssertionError("Expected one approved app launch");
            Intent launch = opens.get(0);
            if (!Intent.ACTION_MAIN.equals(launch.getAction()) || !launch.hasCategory(Intent.CATEGORY_LAUNCHER)
                    || launch.getData() != null || launch.getExtras() != null)
                throw new AssertionError("The approved launch changed the launcher intent");
        } finally {
            removeMonitor(monitor);
            SharedPreferences.Editor restore = nicknames.edit().remove(nickname);
            previous.forEach((key, value) -> { if (target.equals(value)) restore.putString(key, target); });
            restore.commit();
            policyField.set(activity, original);
            tools.set(activity, originalTools);
            activity.deleteSharedPreferences(fixture);
            activity.deleteDatabase(fixture + ".activity.db");
        }
    }

    private AlertDialog awaitAppDialog(Activity activity, java.lang.reflect.Field field) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 6000;
        while (SystemClock.elapsedRealtime() < deadline) {
            waitForIdleSync();
            AlertDialog dialog = (AlertDialog)field.get(activity);
            if (dialog != null && dialog.isShowing()) return dialog;
            SystemClock.sleep(80);
        }
        throw new AssertionError("Timed out waiting for ECHO dialog " + field.getName());
    }

    private void checkPlayLookup(Activity activity, View root) throws Exception {
        String fixture = "echo.play.check." + java.util.UUID.randomUUID();
        Object policy = isolatedGuardian(activity, fixture);
        java.lang.reflect.Field policyField = routineField(activity.getClass(), "guardianSettings");
        java.lang.reflect.Field tools = routineField(activity.getClass(), "localTools");
        java.lang.reflect.Field privacy = routineField(activity.getClass(), "phonePrivacy");
        java.lang.reflect.Field preview = routineField(activity.getClass(), "appActionDialog");
        Object original = policyField.get(activity), originalTools = tools.get(activity), originalPrivacy = privacy.get(activity);
        java.lang.reflect.Constructor<?> create = originalPrivacy.getClass().getDeclaredConstructor(Context.class, String.class);
        create.setAccessible(true);
        SharedPreferences lock = activity.getSharedPreferences(fixture + ".privacy", Context.MODE_PRIVATE);
        List<Intent> opens = new CopyOnWriteArrayList<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!"com.android.vending".equals(intent.getPackage())) return null;
                opens.add(new Intent(intent));
                return new ActivityResult(Activity.RESULT_OK, null);
            }
        };
        addMonitor(monitor);
        try {
            policyField.set(activity, policy);
            tools.set(activity, null);
            privacy.set(activity, create.newInstance(activity, fixture + ".privacy"));
            verifyPrompt(root, "open play listing org.example?launch=true", "Use the exact Android package name for a Google Play listing.");
            applyFixtureRule(activity, policy, "WEB", "BLOCK");
            verifyPrompt(root, "search google play for trail maps", "Guardian blocked this Google Play lookup.");
            applyFixtureRule(activity, policy, "WEB", "ASK_FIRST");
            sendPrompt(root, "find app echo-test-store-app-3471");
            AlertDialog fallback = awaitAppDialog(activity, preview);
            runOnMainSync(() -> fallback.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            AlertDialog fallbackReview = awaitAppDialog(activity, preview);
            runOnMainSync(() -> {
                TextView message = fallbackReview.findViewById(android.R.id.message);
                if (message == null || !message.getText().toString().contains("q=echo-test-store-app-3471&c=apps"))
                    throw new AssertionError("The fallback skipped the exact Google Play review");
                fallbackReview.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
            });
            waitForIdleSync();
            if (!opens.isEmpty()) throw new AssertionError("The local finder sent an unapproved lookup");

            sendPrompt(root, "search google play for trail maps");
            AlertDialog cancelled = awaitAppDialog(activity, preview);
            runOnMainSync(() -> cancelled.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
            waitForIdleSync();
            if (!opens.isEmpty()) throw new AssertionError("A cancelled Google Play lookup reached Android");

            sendPrompt(root, "search google play for maps & hiking");
            AlertDialog search = awaitAppDialog(activity, preview);
            lock.edit().putBoolean("phoneOnly", true).commit();
            runOnMainSync(() -> search.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForReply(root, "Phone-only lock blocks Google Play lookups.", 6000, true);
            if (!opens.isEmpty()) throw new AssertionError("Phone-only lock did not stop the reviewed lookup");
            lock.edit().putBoolean("phoneOnly", false).commit();

            String searchUrl = "https://play.google.com/store/search?q=maps%20%26%20hiking&c=apps";
            approvePlayLookup(activity, root, preview, "search google play for maps & hiking", searchUrl);
            String listing = "https://play.google.com/store/apps/details?id=com.google.android.apps.maps";
            approvePlayLookup(activity, root, preview, "open play listing com.google.android.apps.maps", listing);
            if (opens.size() != 2) throw new AssertionError("Expected exactly two approved Google Play intents");
            String[] destinations = {searchUrl, listing};
            for (int i = 0; i < opens.size(); i++) {
                Intent open = opens.get(i);
                if (!Intent.ACTION_VIEW.equals(open.getAction()) || !destinations[i].equals(open.getDataString())
                        || open.getExtras() != null || open.getClipData() != null)
                    throw new AssertionError("The approved Google Play intent changed the reviewed payload");
            }
        } finally {
            removeMonitor(monitor);
            privacy.set(activity, originalPrivacy);
            policyField.set(activity, original);
            tools.set(activity, originalTools);
            activity.deleteSharedPreferences(fixture + ".privacy");
            activity.deleteSharedPreferences(fixture);
            activity.deleteDatabase(fixture + ".activity.db");
        }
    }

    private void approvePlayLookup(Activity activity, View root, java.lang.reflect.Field field,
                                   String command, String url) throws Exception {
        sendPrompt(root, command);
        AlertDialog review = awaitAppDialog(activity, field);
        runOnMainSync(() -> {
            TextView message = review.findViewById(android.R.id.message);
            if (message == null || !message.getText().toString().contains(url))
                throw new AssertionError("Google Play review did not show the exact link");
            review.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        });
        waitForReply(root, "Opened Google Play.", 6000, true);
    }

    private void checkCalendarDraft(Activity activity, View root) throws Exception {
        String name = "Calendar fixture";
        String date = "2030-01-20 15:30";
        String command = "draft calendar event " + name + " | " + date + " | 45";
        String fixture = "echo.calendar.check." + java.util.UUID.randomUUID();
        Object policy = isolatedGuardian(activity, fixture);
        java.lang.reflect.Field policyField = routineField(activity.getClass(), "guardianSettings");
        java.lang.reflect.Field tools = routineField(activity.getClass(), "localTools");
        java.lang.reflect.Field privacy = routineField(activity.getClass(), "phonePrivacy");
        java.lang.reflect.Field field = routineField(activity.getClass(), "appActionDialog");
        Object originalPolicy = policyField.get(activity), originalTools = tools.get(activity), originalPrivacy = privacy.get(activity);
        java.lang.reflect.Constructor<?> create = originalPrivacy.getClass().getDeclaredConstructor(Context.class, String.class);
        create.setAccessible(true);
        SharedPreferences lock = activity.getSharedPreferences(fixture + ".privacy", Context.MODE_PRIVATE);
        List<Intent> drafts = new CopyOnWriteArrayList<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!Intent.ACTION_INSERT.equals(intent.getAction())) return null;
                drafts.add(new Intent(intent));
                return new ActivityResult(Activity.RESULT_OK, null);
            }
        };
        addMonitor(monitor);
        try {
            policyField.set(activity, policy);
            tools.set(activity, null);
            privacy.set(activity, create.newInstance(activity, fixture + ".privacy"));
            verifyPrompt(root, "draft calendar event Invalid fixture | 2030-02-30 15:30 | 45",
                "Use a date and time such as 2027-01-20 15:30.");
            sendPrompt(root, "draft calendar event " + name);
            AlertDialog editor = awaitAppDialog(activity, field);
            runOnMainSync(() -> {
                EditText first = find(editor.getWindow().getDecorView(), EditText.class, null);
                if (first == null || !name.contentEquals(first.getText())) throw new AssertionError("Draft title was not prefilled");
                ViewGroup form = (ViewGroup)first.getParent();
                ((EditText)form.getChildAt(1)).setText(date);
                ((EditText)form.getChildAt(2)).setText("45");
                editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            View cancel = awaitActionCard(activity, field);
            runOnMainSync(() -> assertApprovalTouchFilter(cardButton(cancel, "Add to calendar")));
            clickCardButton(cancel, "Cancel");
            expectCardOutcome(activity, cancel, "Cancelled");
            if (!drafts.isEmpty()) throw new AssertionError("Cancelled calendar draft opened a destination");

            sendPrompt(root, command);
            View locked = awaitActionCard(activity, field);
            lock.edit().putBoolean("phoneOnly", true).commit();
            clickCardButton(locked, "Add to calendar");
            waitForReply(root, "Phone-only lock blocks calendar handoffs.", 6000, true);
            expectCardOutcome(activity, locked, "Phone-only lock is on");
            if (!drafts.isEmpty()) throw new AssertionError("Phone-only lock did not stop Calendar");
            lock.edit().putBoolean("phoneOnly", false).commit();

            sendPrompt(root, command);
            View review = awaitActionCard(activity, field);
            AtomicReference<String> details = new AtomicReference<>();
            runOnMainSync(() -> details.set(cardText(review)));
            if (!details.get().contains(name) || !details.get().contains("16:15"))
                throw new AssertionError("Calendar review omitted the title or end time");
            clickCardButton(review, "Add to calendar");
            waitForReply(root, "Calendar draft opened.", 6000, false);
            expectCardOutcome(activity, review, "Opened ");
            if (drafts.size() != 1) throw new AssertionError("Expected one approved calendar intent");
            Intent sent = drafts.get(0);
            long expected = java.time.LocalDateTime.parse("2030-01-20T15:30").atZone(java.time.ZoneId.systemDefault())
                .toInstant().toEpochMilli();
            if (sent.getComponent() == null || !android.provider.CalendarContract.Events.CONTENT_URI.equals(sent.getData())
                    || !name.equals(sent.getStringExtra(android.provider.CalendarContract.Events.TITLE))
                    || sent.getLongExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1) != expected
                    || sent.getLongExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, -1) != expected + 45L * 60_000
                    || sent.getExtras().size() != 3 || sent.getClipData() != null)
                throw new AssertionError("The Android Calendar intent did not match the reviewed event");
        } finally {
            removeMonitor(monitor);
            privacy.set(activity, originalPrivacy);
            policyField.set(activity, originalPolicy);
            tools.set(activity, originalTools);
            activity.deleteSharedPreferences(fixture + ".privacy");
            activity.deleteSharedPreferences(fixture);
            activity.deleteDatabase(fixture + ".activity.db");
        }
    }

    private void checkAlarm(Activity activity, View root) throws Exception {
        String fixture = "echo.alarm.check." + java.util.UUID.randomUUID();
        Object policy = isolatedGuardian(activity, fixture);
        java.lang.reflect.Field policyField = routineField(activity.getClass(), "guardianSettings");
        java.lang.reflect.Field tools = routineField(activity.getClass(), "localTools");
        java.lang.reflect.Field field = routineField(activity.getClass(), "appActionDialog");
        Object original = policyField.get(activity), originalTools = tools.get(activity);
        List<Intent> alarms = new CopyOnWriteArrayList<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!android.provider.AlarmClock.ACTION_SET_ALARM.equals(intent.getAction())) return null;
                alarms.add(new Intent(intent));
                return new ActivityResult(Activity.RESULT_OK, null);
            }
        };
        addMonitor(monitor);
        try {
            policyField.set(activity, policy);
            tools.set(activity, null);
            verifyPrompt(root, "/alarm 24:00", "Use a time such as 07:30, 7:30 am or noon.");
            sendPrompt(root, "set an alarm for noon");
            View cancelled = awaitActionCard(activity, field);
            clickCardButton(cancelled, "Cancel");
            expectCardOutcome(activity, cancelled, "Cancelled");
            sendPrompt(root, "set an alarm for noon");
            View stopped = awaitActionCard(activity, field);
            runOnMainSync(() -> find(root, Button.class, "Stop").performClick());
            expectCardOutcome(activity, stopped, "Stopped");
            if (!alarms.isEmpty()) throw new AssertionError("Cancel or Stop sent an alarm");

            String schedule = "/alarm 7:30 am on weekdays called Wake up";
            sendPrompt(root, schedule);
            View lateBlock = awaitActionCard(activity, field);
            applyFixtureRule(activity, policy, "CREATE_EVENT", "BLOCK");
            clickCardButton(lateBlock, "Set alarm");
            waitForReply(root, "Guardian blocked this action.", 6000, true);
            expectCardOutcome(activity, lateBlock, "Guardian blocked");
            if (!alarms.isEmpty()) throw new AssertionError("Changed Guardian rule did not stop alarm");

            applyFixtureRule(activity, policy, "CREATE_EVENT", "ASK_FIRST");
            sendPrompt(root, schedule);
            View weekday = awaitActionCard(activity, field);
            AtomicReference<String> details = new AtomicReference<>();
            runOnMainSync(() -> details.set(cardText(weekday)));
            if (!details.get().contains("07:30 · Weekdays") || !details.get().contains("Wake up"))
                throw new AssertionError("Incomplete alarm review");
            clickCardButton(weekday, "Set alarm");
            waitForReply(root, "Alarm request sent to", 6000, false);
            expectCardOutcome(activity, weekday, "Opened ");
            sendPrompt(root, "set alarm for 8 pm");
            View oneTime = awaitActionCard(activity, field);
            clickCardButton(oneTime, "Set alarm");
            waitForReply(root, "Alarm request sent to", 6000, false);
            expectCardOutcome(activity, oneTime, "Opened ");
            if (alarms.size() != 2) throw new AssertionError("Expected two approved Clock alarm intents");
            checkAlarmIntents(activity, alarms.get(0), alarms.get(1));
        } finally {
            removeMonitor(monitor);
            policyField.set(activity, original);
            tools.set(activity, originalTools);
            activity.deleteSharedPreferences(fixture);
            activity.deleteDatabase(fixture + ".activity.db");
        }
    }

    private void checkAlarmIntents(Activity activity, Intent repeated, Intent single) {
        android.content.ComponentName expected = new Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
            .resolveActivity(activity.getPackageManager());
        for (Intent alarm : new Intent[]{repeated, single}) {
            if (expected == null || !expected.equals(alarm.getComponent())
                    || alarm.getBooleanExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
                    || alarm.getData() != null || alarm.getClipData() != null)
                throw new AssertionError("Alarm was sent to an unexpected destination or skipped Clock UI");
        }
        if (repeated.getIntExtra(android.provider.AlarmClock.EXTRA_HOUR, -1) != 7
                || repeated.getIntExtra(android.provider.AlarmClock.EXTRA_MINUTES, -1) != 30
                || !java.util.Arrays.asList(2, 3, 4, 5, 6).equals(repeated.getIntegerArrayListExtra(android.provider.AlarmClock.EXTRA_DAYS))
                || !"Wake up".equals(repeated.getStringExtra(android.provider.AlarmClock.EXTRA_MESSAGE))
                || single.getIntExtra(android.provider.AlarmClock.EXTRA_HOUR, -1) != 20
                || single.getIntExtra(android.provider.AlarmClock.EXTRA_MINUTES, -1) != 0
                || single.hasExtra(android.provider.AlarmClock.EXTRA_DAYS) || single.hasExtra(android.provider.AlarmClock.EXTRA_MESSAGE))
            throw new AssertionError("Clock did not receive the reviewed time, label and repeat days");
    }

    private void checkContactRow(Activity activity, String message) throws Exception {
        android.net.Uri phoneRow = android.net.Uri.parse("content://com.android.contacts/data/phones/42");
        String number = android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER;
        String type = android.provider.ContactsContract.Data.MIMETYPE;
        String phone = android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE;
        AtomicReference<String> rowType = new AtomicReference<>(phone);
        java.util.concurrent.atomic.AtomicInteger queries = new java.util.concurrent.atomic.AtomicInteger();
        ContentProvider provider = new ContentProvider() {
            @Override public boolean onCreate() { return true; }
            @Override public String getType(android.net.Uri uri) { return phone; }
            @Override public android.database.Cursor query(android.net.Uri uri, String[] projection, String selection,
                                                            String[] arguments, String sort) {
                if (!phoneRow.equals(uri) || !java.util.Arrays.equals(projection, new String[]{number, type})
                        || selection != null || arguments != null) throw new AssertionError("Query exceeded the selected phone row");
                queries.incrementAndGet();
                android.database.MatrixCursor rows = new android.database.MatrixCursor(projection);
                rows.addRow(new String[]{"+1 (202) 555-0123", rowType.get()});
                return rows;
            }
            @Override public android.net.Uri insert(android.net.Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
            @Override public int delete(android.net.Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
            @Override public int update(android.net.Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
        };
        android.content.ContentResolver resolver = android.content.ContentResolver.wrap(provider);
        Class<?> communication = activity.getClassLoader().loadClass("org.aevora.pocket.PhoneCommunication");
        java.lang.reflect.Method read = communication.getDeclaredMethod("pickedDraft", android.content.ContentResolver.class,
            android.net.Uri.class, String.class);
        read.setAccessible(true);
        Object draft = read.invoke(null, resolver, phoneRow, message);
        Class<?> typeOfDraft = draft.getClass();
        if (!"+12025550123".equals(typeOfDraft.getField("number").get(draft))
                || !message.equals(typeOfDraft.getField("message").get(draft)))
            throw new AssertionError("Contact draft changed the selected number or body");
        try {
            read.invoke(null, resolver, android.net.Uri.parse("content://com.android.contacts/data/phones"), message);
            throw new AssertionError("Contact collection was accepted");
        } catch (java.lang.reflect.InvocationTargetException expected) {
            if (!(expected.getCause() instanceof IllegalArgumentException) || queries.get() != 1) throw expected;
        }
        rowType.set("vnd.android.cursor.item/note");
        try {
            read.invoke(null, resolver, phoneRow, message);
            throw new AssertionError("A non-phone contact row was accepted");
        } catch (java.lang.reflect.InvocationTargetException expected) {
            if (!(expected.getCause() instanceof IllegalArgumentException)) throw expected;
        }
    }

    private void checkPhoneDrafts(Activity activity, View root) throws Exception {
        String fixture = "echo.phone.check." + java.util.UUID.randomUUID();
        Object policy = isolatedGuardian(activity, fixture);
        java.lang.reflect.Field policyField = routineField(activity.getClass(), "guardianSettings");
        java.lang.reflect.Field tools = routineField(activity.getClass(), "localTools");
        java.lang.reflect.Field privacy = routineField(activity.getClass(), "phonePrivacy");
        java.lang.reflect.Field field = routineField(activity.getClass(), "appActionDialog");
        Object original = policyField.get(activity), originalTools = tools.get(activity), originalPrivacy = privacy.get(activity);
        java.lang.reflect.Constructor<?> create = originalPrivacy.getClass().getDeclaredConstructor(Context.class, String.class);
        create.setAccessible(true);
        SharedPreferences lock = activity.getSharedPreferences(fixture + ".privacy", Context.MODE_PRIVATE);
        List<Intent> handoffs = new CopyOnWriteArrayList<>();
        List<Intent> picks = new CopyOnWriteArrayList<>();
        List<Intent> emailHandoffs = new CopyOnWriteArrayList<>();
        List<Intent> mapHandoffs = new CopyOnWriteArrayList<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (Intent.ACTION_PICK.equals(intent.getAction())
                        && android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE.equals(intent.getType())) {
                    picks.add(new Intent(intent));
                    return new ActivityResult(Activity.RESULT_CANCELED, null);
                }
                if (Intent.ACTION_SENDTO.equals(intent.getAction()) && "mailto".equals(intent.getScheme())) {
                    emailHandoffs.add(new Intent(intent));
                    return new ActivityResult(Activity.RESULT_OK, null);
                }
                if (Intent.ACTION_VIEW.equals(intent.getAction())
                        && ("geo".equals(intent.getScheme()) || (intent.getData() != null
                            && "www.google.com".equals(intent.getData().getHost())
                            && "/maps/dir/".equals(intent.getData().getPath())))) {
                    mapHandoffs.add(new Intent(intent));
                    return new ActivityResult(Activity.RESULT_OK, null);
                }
                if (!Intent.ACTION_DIAL.equals(intent.getAction()) && !Intent.ACTION_SENDTO.equals(intent.getAction())) return null;
                handoffs.add(new Intent(intent));
                return new ActivityResult(Activity.RESULT_OK, null);
            }
        };
        addMonitor(monitor);
        try {
            policyField.set(activity, policy);
            tools.set(activity, null);
            privacy.set(activity, create.newInstance(activity, fixture + ".privacy"));
            String dial = "dial +1 (202) 555-0123";
            String text = "Meet at 10 | bring notes";
            String sms = "draft sms to +1 (202) 555-0123 | " + text;
            verifyPrompt(root, "dial 12025550123;456", "Enter one phone number using digits and an optional + country code.");
            applyFixtureRule(activity, policy, "READ_CONTACTS", "BLOCK");
            verifyPrompt(root, "dial contact", "Guardian blocked contact selection.");
            if (!picks.isEmpty()) throw new AssertionError("Blocked contact picker started");
            applyFixtureRule(activity, policy, "READ_CONTACTS", "ASK_FIRST");
            verifyPrompt(root, "draft sms to contact | " + text, "Contact selection cancelled.");
            if (picks.size() != 1 || picks.get(0).getExtras() != null || picks.get(0).getData() != null || !handoffs.isEmpty())
                throw new AssertionError("Picker received message data or cancellation launched a handoff");
            checkContactRow(activity, text);
            checkStaleContactResult(activity, text);
            applyFixtureRule(activity, policy, "CALL", "BLOCK");
            verifyPrompt(root, dial, "Guardian blocked this phone handoff.");
            applyFixtureRule(activity, policy, "CALL", "ASK_FIRST");

            sendPrompt(root, dial);
            View cancelled = awaitActionCard(activity, field);
            clickCardButton(cancelled, "Cancel");
            expectCardOutcome(activity, cancelled, "Cancelled");
            sendPrompt(root, sms);
            View restricted = awaitActionCard(activity, field);
            lock.edit().putBoolean("phoneOnly", true).commit();
            clickCardButton(restricted, "Open message");
            waitForReply(root, "Phone-only lock blocks phone handoffs.", 6000, true);
            expectCardOutcome(activity, restricted, "Phone-only lock is on");
            if (!handoffs.isEmpty()) throw new AssertionError("Cancelled or locked draft reached a phone app");
            lock.edit().putBoolean("phoneOnly", false).commit();

            sendPrompt(root, dial);
            View dialReview = awaitActionCard(activity, field);
            clickCardButton(dialReview, "Open dialler");
            waitForReply(root, "Number opened in the dialler.", 6000, true);
            expectCardOutcome(activity, dialReview, "Opened ");
            sendPrompt(root, sms);
            View smsReview = awaitActionCard(activity, field);
            AtomicReference<String> contents = new AtomicReference<>();
            runOnMainSync(() -> contents.set(cardText(smsReview)));
            if (!contents.get().contains(text) || !contents.get().contains("+12025550123"))
                throw new AssertionError("SMS review omitted the body or number");
            clickCardButton(smsReview, "Open message");
            waitForReply(root, "SMS draft opened in Messages.", 6000, true);
            expectCardOutcome(activity, smsReview, "Opened ");
            if (handoffs.size() != 2) throw new AssertionError("Expected two reviewed phone intents");
            Intent dialIntent = handoffs.get(0), smsIntent = handoffs.get(1);
            String dialler = activity.getSystemService(android.telecom.TelecomManager.class).getDefaultDialerPackage();
            String messenger = android.provider.Telephony.Sms.getDefaultSmsPackage(activity);
            if (!Intent.ACTION_DIAL.equals(dialIntent.getAction()) || !Intent.ACTION_SENDTO.equals(smsIntent.getAction())
                    || !dialler.equals(dialIntent.getComponent().getPackageName())
                    || !messenger.equals(smsIntent.getComponent().getPackageName())
                    || !"tel".equals(dialIntent.getScheme()) || !"smsto".equals(smsIntent.getScheme())
                    || !"+12025550123".equals(dialIntent.getData().getSchemeSpecificPart())
                    || !"+12025550123".equals(smsIntent.getData().getSchemeSpecificPart())
                    || dialIntent.getExtras() != null || !text.equals(smsIntent.getStringExtra("sms_body"))
                    || smsIntent.getExtras().size() != 1 || smsIntent.getClipData() != null)
                throw new AssertionError("Phone intents did not match the reviewed default apps and payloads");
            checkEmailDrafts(activity, root, field, policy, lock, emailHandoffs);
            checkMapHandoffs(activity, root, field, policy, lock, mapHandoffs);
        } finally {
            removeMonitor(monitor);
            privacy.set(activity, originalPrivacy);
            policyField.set(activity, original);
            tools.set(activity, originalTools);
            activity.deleteSharedPreferences(fixture + ".privacy");
            activity.deleteSharedPreferences(fixture);
            activity.deleteDatabase(fixture + ".activity.db");
        }
    }

    private void checkEmailDrafts(Activity activity, View root, java.lang.reflect.Field dialogField, Object policy,
                                  SharedPreferences lock, List<Intent> handoffs) throws Exception {
        String recipient = "project+tag@example.com", subject = "Progress & notes", body = "Line 1\nLine 2 | café";
        String command = "draft email to " + recipient + " | " + subject + " | " + body;
        verifyPrompt(root, "draft email to a@example.com?bcc=b@example.com | Subject | Message",
            "Enter one email address, such as name@example.com.");

        sendPrompt(root, "draft email to " + recipient);
        AlertDialog editor = awaitAppDialog(activity, dialogField);
        AtomicReference<String> prefilled = new AtomicReference<>();
        runOnMainSync(() -> {
            View form = editor.getWindow().getDecorView();
            EditText to = find(form, EditText.class, null);
            LinearLayout fields = (LinearLayout)to.getParent();
            prefilled.set(to.getText().toString());
            ((EditText)fields.getChildAt(1)).setText(subject);
            ((EditText)fields.getChildAt(2)).setText(body);
            editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        });
        if (!recipient.equals(prefilled.get())) throw new AssertionError("Draft form did not prefill the address");
        View cancelled = awaitActionCard(activity, dialogField);
        clickCardButton(cancelled, "Cancel");
        expectCardOutcome(activity, cancelled, "Cancelled");

        applyFixtureRule(activity, policy, "DRAFT", "BLOCK");
        verifyPrompt(root, command, "Guardian blocked this email draft.");
        applyFixtureRule(activity, policy, "DRAFT", "ASK_FIRST");
        sendPrompt(root, command);
        View locked = awaitActionCard(activity, dialogField);
        lock.edit().putBoolean("phoneOnly", true).commit();
        clickCardButton(locked, "Open email draft");
        waitForReply(root, "Phone-only lock blocks email handoffs.", 6000, true);
        expectCardOutcome(activity, locked, "Phone-only lock is on");
        if (!handoffs.isEmpty()) throw new AssertionError("A cancelled or blocked email reached the composer");
        lock.edit().putBoolean("phoneOnly", false).commit();

        sendPrompt(root, command);
        View approved = awaitActionCard(activity, dialogField);
        AtomicReference<String> preview = new AtomicReference<>();
        runOnMainSync(() -> preview.set(cardText(approved)));
        clickCardButton(approved, "Open email draft");
        waitForReply(root, "Email draft opened. Send it when you’re ready.", 6000, true);
        expectCardOutcome(activity, approved, "Opened ");
        if (!preview.get().contains(recipient) || !preview.get().contains(subject)
                || !preview.get().contains(body)) throw new AssertionError("Review omitted the exact multiline draft");
        if (handoffs.size() != 1) throw new AssertionError("Expected one approved email handoff");
        Intent intent = handoffs.get(0);
        if (intent.getComponent() == null || intent.getClipData() != null || !"mailto:".equals(intent.getDataString())
                || intent.getExtras() == null || intent.getExtras().size() != 3
                || !java.util.Arrays.equals(new String[]{recipient}, intent.getStringArrayExtra(Intent.EXTRA_EMAIL))
                || !subject.equals(intent.getStringExtra(Intent.EXTRA_SUBJECT))
                || !body.equals(intent.getStringExtra(Intent.EXTRA_TEXT)))
            throw new AssertionError("Email intent did not match the reviewed recipient and text");
    }

    private void checkMapHandoffs(Activity activity, View root, java.lang.reflect.Field dialogField, Object policy,
                                  SharedPreferences lock, List<Intent> handoffs) throws Exception {
        String place = "Largo do Carmo, Lisboa & café";
        String postcode = "SW1A 1AA";
        String geo = "show map for " + place;
        String direction = "Open map and put in a direction via postcode " + postcode;
        String origin = "Westminster Abbey, London";
        String route = "Open Google Maps and give me directions from " + origin + " to postcode " + postcode + " by foot";
        verifyPrompt(root, "navigate to", "Enter one place or address on a single line, up to 240 characters.");
        sendPrompt(root, "Open Google Map");
        AlertDialog openMaps = awaitAppDialog(activity, dialogField);
        runOnMainSync(() -> openMaps.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
        waitForIdleSync();
        sendPrompt(root, geo);
        View cancelled = awaitActionCard(activity, dialogField);
        clickCardButton(cancelled, "Cancel");
        expectCardOutcome(activity, cancelled, "Cancelled");

        sendPrompt(root, geo);
        View stopped = awaitActionCard(activity, dialogField);
        java.lang.reflect.Method stop = activity.getClass().getDeclaredMethod("stopWork");
        stop.setAccessible(true);
        runOnMainSync(() -> invokeFixture(stop, activity));
        expectCardOutcome(activity, stopped, "Stopped");

        sendPrompt(root, direction);
        View locked = awaitActionCard(activity, dialogField);
        lock.edit().putBoolean("phoneOnly", true).commit();
        clickCardButton(locked, "Open directions");
        waitForReply(root, "Phone-only lock blocks map handoffs.", 6000, true);
        expectCardOutcome(activity, locked, "Phone-only lock is on");
        lock.edit().putBoolean("phoneOnly", false).commit();

        sendPrompt(root, direction);
        View blocked = awaitActionCard(activity, dialogField);
        applyFixtureRule(activity, policy, "OPEN", "BLOCK");
        clickCardButton(blocked, "Open directions");
        waitForReply(root, "Guardian blocked", 6000, false);
        expectCardOutcome(activity, blocked, "Guardian blocked");
        if (!handoffs.isEmpty()) throw new AssertionError("An unapproved map request reached an app");
        applyFixtureRule(activity, policy, "OPEN", "ASK_FIRST");

        for (String command : new String[]{geo, direction, route}) {
            sendPrompt(root, command);
            View review = awaitActionCard(activity, dialogField);
            AtomicReference<String> details = new AtomicReference<>();
            runOnMainSync(() -> details.set(cardText(review)));
            clickCardButton(review, geo.equals(command) ? "Open map search" : "Open directions");
            waitForReply(root, geo.equals(command) ? "Map search opened." : "Destination opened in Maps.", 6000, true);
            expectCardOutcome(activity, review, "Opened ");
            if (!details.get().contains(geo.equals(command) ? place : postcode))
                throw new AssertionError("Map review missed the destination");
            if (route.equals(command) && (!details.get().contains(origin) || !details.get().contains("Walking")))
                throw new AssertionError("Map review missed the route origin or mode");
        }
        if (handoffs.size() != 3) throw new AssertionError("Incorrect number of map handoffs");
        Intent map = handoffs.get(0), navigation = handoffs.get(1), planned = handoffs.get(2);
        if (!("geo:0,0?q=" + android.net.Uri.encode(place)).equals(map.getDataString())
                || !"1".equals(navigation.getData().getQueryParameter("api"))
                || !postcode.equals(navigation.getData().getQueryParameter("destination"))
                || navigation.getData().getQueryParameterNames().size() != 2
                || map.getComponent() == null || navigation.getComponent() == null
                || !"com.google.android.apps.maps".equals(navigation.getComponent().getPackageName())
                || map.getExtras() != null || navigation.getExtras() != null
                || map.getClipData() != null || navigation.getClipData() != null
                || !postcode.equals(planned.getData().getQueryParameter("destination"))
                || !origin.equals(planned.getData().getQueryParameter("origin"))
                || !"walking".equals(planned.getData().getQueryParameter("travelmode"))
                || planned.getData().getQueryParameterNames().size() != 4
                || !navigation.getComponent().equals(planned.getComponent())
                || planned.getExtras() != null || planned.getClipData() != null)
            throw new AssertionError("Map intents did not match the approved handoffs");
    }

    /** Waits for the inline action card, first choosing the top app if Android offers several. */
    private View awaitActionCard(Activity activity, java.lang.reflect.Field dialogField) throws Exception {
        java.lang.reflect.Field cardField = routineField(activity.getClass(), "appActionCard");
        long deadline = SystemClock.elapsedRealtime() + 6000;
        while (SystemClock.elapsedRealtime() < deadline) {
            waitForIdleSync();
            View card = (View)cardField.get(activity);
            if (card != null && card.isAttachedToWindow()) {
                awaitWindowFocus(activity);
                return card;
            }
            AlertDialog chooser = (AlertDialog)dialogField.get(activity);
            ListView choices = chooser != null && chooser.isShowing() ? chooser.getListView() : null;
            if (choices != null) runOnMainSync(() -> choices.performItemClick(choices.getChildAt(0), 0, choices.getItemIdAtPosition(0)));
            SystemClock.sleep(80);
        }
        throw new AssertionError("Action card was not shown");
    }

    private static String cardText(View view) {
        if (view instanceof Button) return "";
        if (view instanceof TextView) return ((TextView)view).getText() + "\n";
        if (!(view instanceof android.view.ViewGroup)) return "";
        StringBuilder text = new StringBuilder();
        android.view.ViewGroup group = (android.view.ViewGroup)view;
        for (int i = 0; i < group.getChildCount(); i++) text.append(cardText(group.getChildAt(i)));
        return text.toString();
    }

    /** Clicks the card button whose visible text is {@code label}, as a person would. */
    private void clickCardButton(View card, String label) throws Exception {
        AtomicReference<Button> found = new AtomicReference<>();
        runOnMainSync(() -> found.set(cardButton(card, label)));
        Button button = found.get();
        if (button == null || !button.isEnabled()) throw new AssertionError("Action card has no enabled " + label + " button");
        runOnMainSync(button::performClick);
        waitForIdleSync();
    }

    private static void assertApprovalTouchFilter(Button button) {
        if (button == null) throw new AssertionError("Missing action approval button");
        MotionEvent.PointerProperties pointer = new MotionEvent.PointerProperties();
        pointer.id = 0;
        pointer.toolType = MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords coordinates = new MotionEvent.PointerCoords();
        long now = SystemClock.uptimeMillis();
        for (int flags : new int[]{0, MotionEvent.FLAG_WINDOW_IS_OBSCURED, MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED}) {
            MotionEvent touch = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 1,
                new MotionEvent.PointerProperties[]{pointer}, new MotionEvent.PointerCoords[]{coordinates},
                0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, flags);
            try {
                if (button.onFilterTouchEventForSecurity(touch) != (flags == 0))
                    throw new AssertionError("Approval touch filter disagreed with obscured state");
            } finally {
                touch.recycle();
            }
        }
    }

    private static Button cardButton(View view, String label) {
        if (view instanceof Button) return label.contentEquals(((Button)view).getText()) ? (Button)view : null;
        if (!(view instanceof android.view.ViewGroup)) return null;
        android.view.ViewGroup group = (android.view.ViewGroup)view;
        for (int i = 0; i < group.getChildCount(); i++) {
            Button match = cardButton(group.getChildAt(i), label);
            if (match != null) return match;
        }
        return null;
    }

    /** The card is closed, both buttons are disabled and its outcome line contains {@code outcome}. */
    private void expectCardOutcome(Activity activity, View card, String outcome) throws Exception {
        java.lang.reflect.Field cardField = routineField(activity.getClass(), "appActionCard");
        long deadline = SystemClock.elapsedRealtime() + 6000;
        while (SystemClock.elapsedRealtime() < deadline) {
            waitForIdleSync();
            AtomicReference<String> text = new AtomicReference<>();
            java.util.concurrent.atomic.AtomicBoolean idle = new java.util.concurrent.atomic.AtomicBoolean();
            runOnMainSync(() -> {
                text.set(cardText(card));
                Button cancel = cardButton(card, "Cancel");
                idle.set(cancel != null && !cancel.isEnabled());
            });
            if (cardField.get(activity) != card && idle.get() && text.get().contains(outcome)) return;
            SystemClock.sleep(80);
        }
        throw new AssertionError("Action card did not show " + outcome);
    }

    private void checkStaleContactResult(Activity activity, String body) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field pending = routineField(chat, "contactNumberChoice");
        java.lang.reflect.Constructor<?> newChoice = pending.getType()
            .getDeclaredConstructor(int.class, int.class, long.class, String.class);
        newChoice.setAccessible(true);
        java.lang.reflect.Method result = chat.getDeclaredMethod("onActivityResult", int.class, int.class, Intent.class);
        java.lang.reflect.Method stop = chat.getDeclaredMethod("stopWork");
        result.setAccessible(true);
        stop.setAccessible(true);
        Object newer = newChoice.newInstance(-1, 1_012, -1L, body);
        runOnMainSync(() -> {
            try { pending.set(activity, newer); }
            catch (IllegalAccessException error) { throw new AssertionError(error); }
            invokeFixture(result, activity, 1_011, Activity.RESULT_OK, new Intent());
        });
        if (pending.get(activity) != newer) throw new AssertionError("A stale result changed the later contact request");
        runOnMainSync(() -> invokeFixture(stop, activity));
        if (pending.get(activity) != null) throw new AssertionError("Stop retained the pending contact request");
    }

    private void checkGuardianActivityUpgrade(Activity activity) throws Exception {
        String fixture = "echo.audit.upgrade." + java.util.UUID.randomUUID();
        String database = fixture + ".activity.db";
        try {
            try (android.database.sqlite.SQLiteDatabase earlier = activity.openOrCreateDatabase(database, Context.MODE_PRIVATE, null)) {
                earlier.execSQL("CREATE TABLE entries (id INTEGER PRIMARY KEY, request TEXT NOT NULL, instant INTEGER NOT NULL,"
                    + " category TEXT NOT NULL, status TEXT NOT NULL, destination TEXT)");
                earlier.execSQL("INSERT INTO entries (request, instant, category, status) VALUES ('old-request', 1, 'COMPUTE', 'COMPLETED')");
                earlier.setVersion(1);
            }
            GuardianSettings rules = (GuardianSettings)isolatedGuardian(activity, fixture);
            try (org.aevora.pocket.guardian.GuardianActivity log = rules.activity()) {
                List<org.aevora.pocket.guardian.GuardianActivity.Entry> entries = log.recent();
                if (entries.size() != 1 || !"COMPLETED".equals(entries.get(0).status)
                        || entries.get(0).reason != null || entries.get(0).reviewedBytes != -1)
                    throw new AssertionError("Guardian upgrade lost or relabelled the v1 audit entry");
            }
        } finally {
            activity.deleteDatabase(database);
            activity.deleteSharedPreferences(fixture);
        }
    }

    private void assertGuardianAudit(Object policy) throws Exception {
        java.util.Set<String> observed = new java.util.HashSet<>();
        try (AutoCloseable store = (AutoCloseable)policy.getClass().getMethod("activity").invoke(policy)) {
            Iterable<?> events = (Iterable<?>)store.getClass().getMethod("recent").invoke(store);
            for (Object entry : events) {
                Class<?> item = entry.getClass();
                String key = item.getField("category").get(entry) + ":" + item.getField("status").get(entry);
                observed.add(key);
                if (item.getField("reason").get(entry) == null)
                    throw new AssertionError("New activity has no reason");
                if (key.equals("COMPUTE:BLOCKED") && item.getField("rule").get(entry) == null)
                    throw new AssertionError("A blocked calculator did not identify its matched rule");
                if ("COMPUTE".equals(String.valueOf(item.getField("category").get(entry)))
                        && item.getField("destination").get(entry) != null)
                    throw new AssertionError("Calculator activity carried an unexpected destination");
            }
        }
        for (String expected : new String[]{"COMPUTE:BLOCKED", "COMPUTE:REVIEW", "COMPUTE:APPROVED",
                "COMPUTE:COMPLETED", "CREATE_EVENT:BLOCKED"})
            if (!observed.contains(expected)) throw new AssertionError("Guardian activity missing " + expected);
    }

    private void applyScopedClockBlock(Activity activity, Object policy, String app) {
        runOnMainSync(() -> {
            try {
                ClassLoader classes = activity.getClassLoader();
                Class<?> category = classes.loadClass("org.aevora.pocket.guardian.ActionCategory");
                Class<?> effect = classes.loadClass("org.aevora.pocket.guardian.Effect");
                Class<?> duration = classes.loadClass("org.aevora.pocket.guardian.RuleDuration");
                policy.getClass().getMethod("setRule", Activity.class, String.class, category, effect, duration, Runnable.class)
                    .invoke(policy, activity, app, enumNamed(category, "CREATE_EVENT"), enumNamed(effect, "BLOCK"),
                        duration.getField("PERMANENT").get(null), (Runnable)() -> {});
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        });
    }

    private void checkPhoneOnlyLock(Activity activity, View root, java.lang.reflect.Field pending, Class<?> settings,
                                    Object cloud, Class<?> privacy, Object lock, Object gate, Bundle report) throws Exception {
        java.lang.reflect.Method locked = privacy.getMethod("locked");
        java.lang.reflect.Method documents = privacy.getMethod("localDocumentAllowed", android.net.Uri.class);
        android.net.Uri external = android.net.Uri.parse("content://example.remote.documents/document/demo");
        android.net.Uri onDevice = android.net.Uri.parse("content://com.android.externalstorage.documents/document/demo");
        if ((Boolean)locked.invoke(lock) || !(Boolean)documents.invoke(lock, external))
            throw new AssertionError("Unexpected default lock policy");
        java.lang.reflect.Method setLock = privacy.getMethod("setLocked", Activity.class, boolean.class, Runnable.class);
        Class<?> assetType = activity.getClassLoader().loadClass("org.aevora.pocket.DownloadAsset");
        java.lang.reflect.Method confirmDownload = activity.getClass().getDeclaredMethod("confirmDownload", assetType);
        java.lang.reflect.Method showModels = activity.getClass().getDeclaredMethod("showModels");
        confirmDownload.setAccessible(true);
        showModels.setAccessible(true);
        java.lang.reflect.Method downloadId = activity.getClass().getDeclaredMethod("downloadId", assetType);
        downloadId.setAccessible(true);
        java.lang.reflect.Method installed = assetType.getDeclaredMethod("installed", java.io.File.class);
        installed.setAccessible(true);
        java.lang.reflect.Field key = routineField(assetType, "key");
        java.util.List<Object> candidates = new java.util.ArrayList<>();
        java.util.Set<Boolean> categories = new java.util.HashSet<>();
        boolean hasTrackedDownloads = false;
        for (Object asset : (java.util.List<?>) routineField(assetType, "ALL").get(null)) {
            long id = (Long)downloadId.invoke(activity, asset);
            if (id >= 0) hasTrackedDownloads = true;
            else if (!(Boolean)installed.invoke(asset, activity.getFilesDir())
                    && categories.add(((String) key.get(asset)).startsWith("download.projector."))) candidates.add(asset);
        }
        boolean canExerciseQueue = !hasTrackedDownloads;
        java.util.concurrent.atomic.AtomicBoolean clearedQueue = new java.util.concurrent.atomic.AtomicBoolean();
        runOnMainSync(() -> {
            try {
                if (canExerciseQueue) clearedQueue.set(enableLockWithEmptyQueue(activity));
                if (!clearedQueue.get()) setLock.invoke(lock, activity, true, (Runnable)() -> {});
                Dialog library = (Dialog)showModels.invoke(activity);
                try {
                    for (Object candidate : candidates) confirmDownload.invoke(activity, candidate);
                } finally { library.dismiss(); }
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        });
        for (Object candidate : candidates) if ((Long)downloadId.invoke(activity, candidate) >= 0) {
            java.lang.reflect.Method cancel = activity.getClass().getDeclaredMethod("cancelDownload", assetType);
            cancel.setAccessible(true);
            runOnMainSync(() -> {
                try { cancel.invoke(activity, candidate); }
                catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            });
            throw new AssertionError("Phone-only lock allowed a model download to be queued");
        }
        if (!(Boolean)locked.invoke(lock) || (Boolean)documents.invoke(lock, external)
                || !(Boolean)documents.invoke(lock, onDevice))
            throw new AssertionError("Phone-only lock did not restrict the document source");
        if (!(Boolean)settings.getMethod("enabled").invoke(cloud)
                || settings.getMethod("recommendedProvider", String.class).invoke(cloud, "test") != null
                || (Boolean)settings.getMethod("adaptiveNetworkAvailable").invoke(cloud))
            throw new AssertionError("Phone-only lock did not override cloud routing");
        Class<?> providerType = activity.getClassLoader().loadClass("org.aevora.pocket.guardian.CloudProvider");
        Object epoch = routineField(activity.getClass(), "toolStop").get(activity);
        long current = (Long)epoch.getClass().getMethod("current").invoke(epoch);
        try {
            gate.getClass().getMethod("prepare", providerType, String.class, long.class)
                .invoke(gate, providerType.getEnumConstants()[0], "Test locked egress", current);
            throw new AssertionError("Existing cloud gate accepted a request while locked");
        } catch (java.lang.reflect.InvocationTargetException rejected) {
            if (!(rejected.getCause() instanceof java.io.IOException)) throw rejected;
        }
        sendPrompt(root, "/cloud Explain how a pulley works.");
        waitForReply(root, "Phone-only lock is on. Change it in Settings → Privacy.", 6000, true);
        if (pending.get(activity) != null) throw new AssertionError("A locked cloud request opened a review");
        runOnMainSync(() -> {
            try { setLock.invoke(lock, activity, false, (Runnable)() -> {}); }
            catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        });
        if ((Boolean)locked.invoke(lock)) throw new AssertionError("Unprotected lock did not turn off");
        report.putString("phoneOnlyLock", "Cloud routing and document restrictions verified"
            + (candidates.isEmpty() ? "" : ", new catalogue download reviews refused")
            + (clearedQueue.get() ? ", loopback DownloadManager job removed" : ", live downloads left in place"));
    }

    private boolean enableLockWithEmptyQueue(Activity activity) throws ReflectiveOperationException {
        android.app.DownloadManager manager = activity.getSystemService(android.app.DownloadManager.class);
        android.app.DownloadManager.Query query = new android.app.DownloadManager.Query();
        try (android.database.Cursor existing = manager.query(query)) {
            if (existing == null || existing.getCount() != 0) return false;
        }
        java.lang.reflect.Method show = activity.getClass().getDeclaredMethod("showPrivacy");
        show.setAccessible(true);
        long fixture = manager.enqueue(new android.app.DownloadManager.Request(android.net.Uri.parse("https://127.0.0.1:1/echo-test")));
        android.app.Dialog privacy = null;
        try {
            privacy = (android.app.Dialog)show.invoke(activity);
            View controls = privacy.getWindow().getDecorView();
            Button enable = find(controls, Button.class, "Turn on phone-only lock");
            if (enable == null) throw new AssertionError("Privacy did not show the lock switch");
            enable.performClick();
            if (find(controls, TextView.class, "Phone-only lock is on") == null)
                throw new AssertionError("Privacy did not show that the lock was enabled");
            try (android.database.Cursor remaining = manager.query(query.setFilterById(fixture))) {
                if (remaining == null || remaining.moveToFirst()) throw new AssertionError("Download entry survived phone-only lock");
            }
            return true;
        } finally {
            if (privacy != null) privacy.dismiss();
            manager.remove(fixture);
        }
    }

    private void checkCloudPreview(Activity activity, View root, java.lang.reflect.Field pending, String command,
                                   String label, String destination) throws Exception {
        String exact = "Explain how a pulley works.\nUse two sentences.";
        sendPrompt(root, command + exact);
        AlertDialog preview = awaitCloudPreview(activity, pending);
        runOnMainSync(() -> {
            if (find(preview.getWindow().getDecorView(), TextView.class, exact) == null)
                throw new AssertionError("Cloud preview did not show the exact text");
            if (find(preview.getWindow().getDecorView(), TextView.class, destination) == null
                    || !preview.getButton(DialogInterface.BUTTON_POSITIVE).getText().toString().equals("Send to " + label))
                throw new AssertionError("Cloud preview did not bind to " + label);
            preview.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        });
        waitForIdleSync();
        if (pending.get(activity) != null) throw new AssertionError("Cloud preview survived cancellation");
    }

    private AlertDialog awaitCloudPreview(Activity activity, java.lang.reflect.Field pending) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 6000;
        while (SystemClock.elapsedRealtime() < deadline) {
            waitForIdleSync();
            AlertDialog candidate = (AlertDialog)pending.get(activity);
            if (candidate != null && candidate.isShowing()) return candidate;
            SystemClock.sleep(80);
        }
        throw new AssertionError("Cloud approval did not open");
    }

    private void checkMeasuredRoute(Activity activity, View root, java.lang.reflect.Field pending, Class<?> settings,
                                    Object isolated, Object expected, String fixture, Bundle report) throws Exception {
        java.lang.reflect.Method recommended = settings.getMethod("recommendedProvider", String.class);
        String question = "What is the capital of Portugal?";
        if (recommended.invoke(isolated, question) != null) throw new AssertionError("Unmeasured provider was selected");
        if (!(Boolean)settings.getMethod("adaptiveNetworkAvailable").invoke(isolated)) {
            report.putString("routing", "Unmeasured providers excluded. A validated unmetered connection is needed for the route preview check");
            return;
        }
        SharedPreferences.Editor edits = activity.getSharedPreferences(fixture, Context.MODE_PRIVATE).edit();
        long now = System.currentTimeMillis();
        for (String network : new String[]{"WIFI", "CELLULAR", "ETHERNET", "OTHER"}) {
            edits.putString("timing.GEMINI." + network, now + ":800")
                .putString("timing.OPENAI." + network, now + ":2000");
        }
        edits.commit();
        if (recommended.invoke(isolated, question) != expected) throw new AssertionError("Incorrect measured provider on device");
        java.lang.reflect.Method cap = settings.getMethod("setSpendingCap", expected.getClass(), Long.class);
        cap.invoke(isolated, expected, 0L);
        if (recommended.invoke(isolated, question) != expected.getClass().getEnumConstants()[0])
            throw new AssertionError("Routing did not skip the capped provider");
        cap.invoke(isolated, expected, (Long)null);
        SharedPreferences settingsPrefs = activity.getPreferences(Context.MODE_PRIVATE);
        boolean hadMemory = settingsPrefs.contains("memoryEnabled");
        boolean enabled = settingsPrefs.getBoolean("memoryEnabled", false);
        settingsPrefs.edit().putBoolean("memoryEnabled", false).commit();
        try {
            java.lang.reflect.Method offer = activity.getClass().getDeclaredMethod("isAdaptiveQuestion", String.class, boolean.class);
            offer.setAccessible(true);
            String comparison = "Compare these routes step by step: the blue route takes 2 minutes and the red route takes 9 minutes. "
                + "Which route takes fewer minutes? Reply with only the colour.";
            if ((Boolean)offer.invoke(null, question, true) || (Boolean)offer.invoke(null, comparison, false))
                throw new AssertionError("A short question or ordinary dictation unexpectedly qualified for cloud review");
            sendPrompt(root, "Think harder: what is the capital of Portugal? Reply with only the city name.");
            AlertDialog explicitlyRequested = awaitCloudPreview(activity, pending);
            runOnMainSync(() -> {
                if (!"Send to Gemini".contentEquals(explicitlyRequested.getButton(DialogInterface.BUTTON_POSITIVE).getText()))
                    throw new AssertionError("Measured suggestion opened the wrong provider");
                explicitlyRequested.dismiss();
            });
            sendPrompt(root, comparison);
            AlertDialog preview = awaitCloudPreview(activity, pending);
            runOnMainSync(() -> {
                if (!"Send to Gemini".contentEquals(preview.getButton(DialogInterface.BUTTON_POSITIVE).getText()))
                    throw new AssertionError("Ordinary comparison opened the wrong provider");
                if (find(preview.getWindow().getDecorView(), TextView.class, comparison) == null)
                    throw new AssertionError("Exact ordinary comparison was missing from the review");
                Button local = preview.getButton(DialogInterface.BUTTON_NEGATIVE);
                if (!"Keep on phone".contentEquals(local.getText())) throw new AssertionError("Local fallback is missing");
                local.performClick();
            });
            waitForReply(root, "blue", 35_000, false);
            report.putString("routing", "Explicit and ordinary detailed requests triggered review for the faster fixture. Keep on phone gave a local answer");
        } finally {
            SharedPreferences.Editor restore = settingsPrefs.edit();
            if (hadMemory) restore.putBoolean("memoryEnabled", enabled);
            else restore.remove("memoryEnabled");
            restore.commit();
        }
    }

    private void checkScreenConversation(Activity activity, View root) throws Exception {
        Class<?> chat = activity.getClass();
        Class<?> attachment = activity.getClassLoader().loadClass("org.aevora.pocket.ChatAttachment");
        java.lang.reflect.Method asScreen = attachment.getDeclaredMethod("screen", Context.class, android.graphics.Bitmap.class);
        java.lang.reflect.Method attach = activity.getClass().getDeclaredMethod("setAttachment", attachment);
        java.lang.reflect.Method renew = activity.getClass().getDeclaredMethod("renewScreenConversation");
        java.lang.reflect.Method refresh = activity.getClass().getDeclaredMethod("refreshScreenControls");
        java.lang.reflect.Field scope = routineField(activity.getClass(), "screenConversation");
        java.lang.reflect.Field context = routineField(scope.getType(), "context");
        java.lang.reflect.Constructor<?> start = scope.getType().getDeclaredConstructor(String.class, String.class);
        java.lang.reflect.Field screenHandoff = routineField(chat, "voiceScreenHandoff"), staged = routineField(chat, "attachment");
        java.lang.reflect.Field handoffFrame = routineField(screenHandoff.getType(), "frame");
        java.lang.reflect.Field panel = routineField(chat, "voicePanel"), muted = routineField(chat, "voiceMuted");
        java.lang.reflect.Field recogniser = routineField(chat, "recogniser"), offline = routineField(chat, "offlineVoice");
        java.lang.reflect.Field liveReply = routineField(chat, "liveReply");
        java.lang.reflect.Field queued = routineField(chat, "screenQuestion"), appReview = routineField(chat, "appActionDialog");
        java.lang.reflect.Field questionFrame = routineField(queued.getType(), "frame");
        java.lang.reflect.Constructor<?> handoff = screenHandoff.getType().getDeclaredConstructor(String.class);
        java.lang.reflect.Constructor<?> openQuestion = queued.getType().getDeclaredConstructor(scope.getType(), String.class, boolean.class);
        java.lang.reflect.Method resume = chat.getDeclaredMethod("resumeScreenTurn");
        for (java.lang.reflect.AccessibleObject accessor : new java.lang.reflect.AccessibleObject[]{
                asScreen, attach, renew, refresh, start, handoff, openQuestion, resume})
            accessor.setAccessible(true);
        Object conversation = start.newInstance("com.android.deskclock", "Clock");
        String id = (String)routineField(activity.getClass(), "conversationId").get(activity);
        runOnMainSync(() -> {
            try {
                scope.set(activity, conversation);
                renew.invoke(activity);
                refresh.invoke(activity);
                if (find(root, Button.class, "Capture Clock again") == null)
                    throw new AssertionError("The screen session did not identify its app");
                attachTestFrame(activity, asScreen, attach, android.graphics.Color.RED);
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        });
        sendPrompt(root, "What colour is the large circle? Say only the colour.");
        waitForReply(root, "red", 120_000, false);
        if (!((String)context.get(conversation)).toLowerCase(java.util.Locale.ROOT).contains("red"))
            throw new AssertionError("The previous screen answer was lost");
        sendPrompt(root, "What changed?");
        AlertDialog review = awaitAppDialog(activity, appReview);
        runOnMainSync(() -> {
            if (!containsSourceText(review.getWindow().getDecorView(), "What changed?")
                    || !"Capture and ask".contentEquals(review.getButton(DialogInterface.BUTTON_POSITIVE).getText()))
                throw new AssertionError("The new frame review did not bind the typed question");
            review.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        });
        waitForIdleSync();
        String comparison = "Compare with the earlier reply. What colour is the circle in the current image? Say only the current colour.";
        awaitWindowFocus(activity);
        boolean offlineBefore = offline.getBoolean(activity);
        runOnMainSync(() -> {
            if (!"What changed?".contentEquals(find(root, EditText.class, null).getText()))
                throw new AssertionError("The next question disappeared before its frame was captured");
            try {
                attachTestFrame(activity, asScreen, attach, android.graphics.Color.BLUE);
                Object stale = openQuestion.newInstance(conversation, "An earlier draft", false);
                questionFrame.set(stale, staged.get(activity));
                queued.set(activity, stale);
                if (Boolean.TRUE.equals(resume.invoke(activity)) || staged.get(activity) == null || queued.get(activity) != null)
                    throw new AssertionError("A changed draft submitted a stale screen question");
                Object returned = handoff.newInstance(comparison);
                handoffFrame.set(returned, staged.get(activity));
                screenHandoff.set(activity, returned);
                Object question = openQuestion.newInstance(conversation, comparison, true);
                questionFrame.set(question, staged.get(activity));
                queued.set(activity, question);
                offline.setBoolean(activity, false);
                if (!Boolean.TRUE.equals(resume.invoke(activity)) || recogniser.get(activity) != null
                        || !muted.getBoolean(activity) || screenHandoff.get(activity) != null)
                    throw new AssertionError("Returning from a screen capture did not reopen Voice with the mic muted");
                View pane = ((Dialog)panel.get(activity)).getWindow().getDecorView();
                EditText draft = find(pane, EditText.class, null);
                if (staged.get(activity) != null || queued.get(activity) != null || draft.length() != 0)
                    throw new AssertionError("The queued voice question did not consume its single frame");
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        });
        try {
            waitForReply(root, "blue", 145_000, false);
            runOnMainSync(() -> {
                try {
                    if (!((TextView)liveReply.get(activity)).getText().toString().toLowerCase(java.util.Locale.ROOT).contains("blue"))
                        throw new AssertionError("The blue answer was not visible in Voice");
                    View pane = ((Dialog)panel.get(activity)).getWindow().getDecorView();
                    EditText draft = find(pane, EditText.class, null);
                    draft.setText("What changed again?");
                    find(pane, Button.class, "Send typed message").performClick();
                    AlertDialog next = (AlertDialog)appReview.get(activity);
                    if (next == null || !containsSourceText(next.getWindow().getDecorView(), "What changed again?")
                            || !"What changed again?".contentEquals(draft.getText()))
                        throw new AssertionError("Voice allowed a screen question without a new frame or lost its draft");
                    next.dismiss();
                    find(pane, Button.class, "End conversation").performClick();
                } catch (IllegalAccessException error) { throw new AssertionError(error); }
            });
        } finally { offline.setBoolean(activity, offlineBefore); }
        Class<?> history = activity.getClassLoader().loadClass("org.aevora.pocket.ChatHistory");
        java.lang.reflect.Constructor<?> open = history.getDeclaredConstructor(Context.class);
        java.lang.reflect.Method turns = history.getDeclaredMethod("turns", String.class);
        open.setAccessible(true);
        turns.setAccessible(true);
        try (AutoCloseable store = (AutoCloseable)open.newInstance(activity)) {
            if (!((java.util.List<?>)turns.invoke(store, id)).isEmpty())
                throw new AssertionError("A screen reply appeared in saved chat history");
        }
        runOnMainSync(() -> find(root, Button.class, "End screen questions").performClick());
        if (scope.get(activity) != null) throw new AssertionError("Ending left the screen session active");
    }

    private void attachTestFrame(Activity activity, java.lang.reflect.Method asScreen, java.lang.reflect.Method attach, int colour)
            throws ReflectiveOperationException {
        android.graphics.Bitmap frame = android.graphics.Bitmap.createBitmap(224, 224, android.graphics.Bitmap.Config.ARGB_8888);
        try {
            android.graphics.Canvas canvas = new android.graphics.Canvas(frame);
            canvas.drawColor(android.graphics.Color.WHITE);
            android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            paint.setColor(colour);
            canvas.drawCircle(112, 112, 75, paint);
            attach.invoke(activity, asScreen.invoke(null, activity, frame));
        } finally { frame.recycle(); }
    }

    private void checkVision(Activity activity, View root) throws Exception {
        cameraFixture(activity, Activity.RESULT_OK);
        Button removable = awaitCameraChip(root);
        runOnMainSync(() -> {
            removable.performClick();
            if (removable.getVisibility() != View.GONE) throw new AssertionError("Camera attachment was not removed");
        });
        cameraFixture(activity, Activity.RESULT_OK);
        awaitCameraChip(root);
        runOnMainSync(() -> {
            EditText draft = find(root, EditText.class, null);
            draft.setText("What colour is the single large circle? Reply with only the colour.");
            sendFixtureMedia(root);
            if (draft.length() != 0) throw new AssertionError("Sent draft was not cleared");
        });
        waitForReply(root, "red", 150000, false);
    }

    private android.net.Uri cameraFixture(Activity activity, int status) throws Exception {
        java.lang.reflect.Method prepare = activity.getClass().getDeclaredMethod("prepareCamera");
        java.lang.reflect.Method result = activity.getClass().getDeclaredMethod("onActivityResult", int.class, int.class, Intent.class);
        prepare.setAccessible(true);
        result.setAccessible(true);
        AtomicReference<Intent> camera = new AtomicReference<>();
        runOnMainSync(() -> camera.set((Intent) invokeFixture(prepare, activity)));
        Intent request = camera.get();
        android.net.Uri output = request.getParcelableExtra(android.provider.MediaStore.EXTRA_OUTPUT);
        int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        if (output == null || !output.equals(request.getClipData().getItemAt(0).getUri())
                || (request.getFlags() & flags) != flags || !android.provider.MediaStore.ACTION_IMAGE_CAPTURE.equals(request.getAction()))
            throw new AssertionError("The camera was not given a single private output");
        if (status == Activity.RESULT_OK) {
            android.graphics.Bitmap photo = android.graphics.Bitmap.createBitmap(2000, 1200, android.graphics.Bitmap.Config.ARGB_8888);
            try (java.io.OutputStream stream = activity.getContentResolver().openOutputStream(output)) {
                android.graphics.Canvas canvas = new android.graphics.Canvas(photo);
                canvas.drawColor(android.graphics.Color.WHITE);
                android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                paint.setColor(android.graphics.Color.RED);
                canvas.drawCircle(1000, 600, 430, paint);
                if (stream == null || !photo.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, stream))
                    throw new AssertionError("Fixture could not write to camera output");
            } finally { photo.recycle(); }
        }
        runOnMainSync(() -> invokeFixture(result, activity, 22, status, null));
        return output;
    }

    private void checkCameraOutput(Activity activity, View root) throws Exception {
        android.content.pm.ProviderInfo provider = activity.getPackageManager().resolveContentProvider("org.aevora.pocket.camera-output", 0);
        if (provider == null || provider.exported || !provider.grantUriPermissions)
            throw new AssertionError("Camera provider is missing or permits broad access");
        assertMissingCapture(activity, android.net.Uri.parse("content://org.aevora.pocket.camera-output/../secret.jpg"));
        assertMissingCapture(activity, cameraFixture(activity, Activity.RESULT_CANCELED));
        android.net.Uri source = cameraFixture(activity, Activity.RESULT_OK);
        Button chip = awaitCameraChip(root);
        java.lang.reflect.Field attachment = routineField(activity.getClass(), "attachment");
        Object item = attachment.get(activity);
        java.io.File image = (java.io.File) routineField(item.getClass(), "media").get(item);
        android.graphics.Bitmap thumbnail = (android.graphics.Bitmap)routineField(item.getClass(), "thumbnail").get(item);
        if (thumbnail == null || thumbnail.isRecycled() || thumbnail.getWidth() != 144)
            throw new AssertionError("The camera draft has no usable thumbnail");
        android.graphics.BitmapFactory.Options bounds = new android.graphics.BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeFile(image.getPath(), bounds);
        if (bounds.outWidth != 1024 || bounds.outHeight != 614) throw new AssertionError("Camera resize lost the expected bounds");
        java.util.concurrent.ExecutorService worker = (java.util.concurrent.ExecutorService) routineField(activity.getClass(), "worker").get(activity);
        worker.submit(() -> {}).get();
        assertMissingCapture(activity, source);
        runOnMainSync(chip::performClick);
        if (image.exists()) throw new AssertionError("Removing the attachment left its prepared image behind");
    }

    private static void assertMissingCapture(Activity activity, android.net.Uri output) throws Exception {
        try (ParcelFileDescriptor descriptor = activity.getContentResolver().openFileDescriptor(output, "r")) {
            if (descriptor != null) throw new AssertionError("Camera provider opened a cancelled, used or out-of-scope file");
        } catch (java.io.FileNotFoundException expected) { }
    }

    private Button awaitCameraChip(View root) {
        AtomicReference<Button> chip = new AtomicReference<>();
        long limit = SystemClock.elapsedRealtime() + 8000;
        do {
            runOnMainSync(() -> {
                Button candidate = find(root, Button.class, "Remove Camera photo");
                chip.set(candidate != null && candidate.getVisibility() == View.VISIBLE ? candidate : null);
            });
            if (chip.get() != null) break;
            SystemClock.sleep(100);
        } while (SystemClock.elapsedRealtime() < limit);
        if (chip.get() == null) throw new AssertionError("Camera image did not attach");
        return chip.get();
    }

    private void checkAudioAttachment(Activity activity, View root) throws Exception {
        java.io.File wav = java.io.File.createTempFile("echo-test-", ".wav", activity.getCacheDir());
        try {
            int samples = 16_000;
            java.nio.ByteBuffer bytes = java.nio.ByteBuffer.allocate(44 + samples * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            bytes.putInt(0x46464952).putInt(36 + samples * 2).putInt(0x45564157);
            bytes.putInt(0x20746d66).putInt(16).putShort((short)1).putShort((short)1);
            bytes.putInt(samples).putInt(samples * 2).putShort((short)2).putShort((short)16);
            bytes.putInt(0x61746164).putInt(samples * 2);
            for (int i = 0; i < samples; i++) bytes.putShort((short)(2048 * Math.sin(2 * Math.PI * 440 * i / samples)));
            try (java.io.FileOutputStream stream = new java.io.FileOutputStream(wav)) { stream.write(bytes.array()); }
            Class<?> type = activity.getClassLoader().loadClass("org.aevora.pocket.ChatAttachment");
            java.lang.reflect.Method load = type.getDeclaredMethod("audio", Context.class, android.net.Uri.class);
            load.setAccessible(true);
            Object attachment = load.invoke(null, activity, android.net.Uri.fromFile(wav));
            java.lang.reflect.Field media = type.getDeclaredField("media");
            media.setAccessible(true);
            java.io.File privateCopy = (java.io.File)media.get(attachment);
            java.lang.reflect.Method discard = type.getDeclaredMethod("discard");
            discard.setAccessible(true);
            try {
                if (privateCopy.length() != wav.length()) throw new AssertionError("Audio copy is incomplete");
            } finally { discard.invoke(attachment); }
            if (privateCopy.exists()) throw new AssertionError("Private audio copy was not deleted");
            checkEncodedAudio(activity, load, discard, media, "mp3", "audio/mpeg");
            checkEncodedAudio(activity, load, discard, media, "flac", "audio/flac");
            checkM4aAttachment(activity, load, discard, media, java.util.Arrays.copyOfRange(bytes.array(), 44, bytes.capacity()));
            checkSharedFiles(activity, root, wav);
        } finally { wav.delete(); }
    }

    private void checkEncodedAudio(Activity activity, java.lang.reflect.Method load, java.lang.reflect.Method discard,
                                   java.lang.reflect.Field media, String extension, String mime) throws Exception {
        java.io.File recording = java.io.File.createTempFile("echo-audio-test-", "." + extension, activity.getCacheDir());
        try {
            byte[] original;
            try (java.io.InputStream fixture = activity.getAssets().open("test/tone." + extension)) {
                original = fixture.readAllBytes();
            }
            java.nio.file.Files.write(recording.toPath(), original);
            Intent share = new Intent(Intent.ACTION_SEND).setType(mime).setPackage(activity.getPackageName());
            if (activity.getPackageManager().queryIntentActivities(share, 0).isEmpty())
                throw new AssertionError("Android does not resolve ECHO for shared " + extension);
            Object attachment = load.invoke(null, activity, android.net.Uri.fromFile(recording));
            java.io.File copy = (java.io.File)media.get(attachment);
            try {
                if (copy.equals(recording) || !java.util.Arrays.equals(original, java.nio.file.Files.readAllBytes(copy.toPath())))
                    throw new AssertionError("Staged " + extension + " is not a private copy of the encoded media");
            } finally { discard.invoke(attachment); }
            if (copy.exists() || !recording.isFile())
                throw new AssertionError("Removing " + extension + " did not preserve the original and delete the copy");
        } finally { recording.delete(); }
    }

    private void checkM4aAttachment(Activity activity, java.lang.reflect.Method load, java.lang.reflect.Method discard,
                                    java.lang.reflect.Field media, byte[] pcm) throws Exception {
        java.io.File recording = java.io.File.createTempFile("echo-aac-test-", ".m4a", activity.getCacheDir());
        try {
            writeAacFixture(recording, pcm);
            Intent share = new Intent(Intent.ACTION_SEND).setType("audio/mp4").setPackage(activity.getPackageName());
            if (activity.getPackageManager().queryIntentActivities(share, 0).isEmpty())
                throw new AssertionError("Android does not resolve ECHO for shared M4A files");
            Object attachment = load.invoke(null, activity, android.net.Uri.fromFile(recording));
            java.io.File wav = (java.io.File) media.get(attachment);
            try (java.io.RandomAccessFile data = new java.io.RandomAccessFile(wav, "r")) {
                if (data.readInt() != 0x52494646) throw new AssertionError("AAC did not become a WAV");
                data.seek(22);
                int channelCount = Short.reverseBytes(data.readShort());
                int sampleRate = Integer.reverseBytes(data.readInt());
                data.seek(34);
                int bits = Short.reverseBytes(data.readShort());
                byte[] tag = new byte[4];
                data.readFully(tag);
                int content = Integer.reverseBytes(data.readInt());
                if (channelCount != 1 || sampleRate != 16_000 || bits != 16 || content < pcm.length * 0.8
                        || content != data.length() - 44 || !"data".equals(new String(tag, java.nio.charset.StandardCharsets.US_ASCII)))
                    throw new AssertionError("Decoded M4A has the wrong PCM container or duration");
            } finally { discard.invoke(attachment); }
            if (wav.exists()) throw new AssertionError("Removing M4A left the converted WAV behind");
        } finally { recording.delete(); }
    }

    private static void writeAacFixture(java.io.File file, byte[] pcm) throws Exception {
        android.media.MediaCodec encoder = android.media.MediaCodec.createEncoderByType("audio/mp4a-latm");
        android.media.MediaMuxer mux = null;
        try {
            android.media.MediaFormat format = android.media.MediaFormat.createAudioFormat("audio/mp4a-latm", 16_000, 1);
            format.setInteger(android.media.MediaFormat.KEY_AAC_PROFILE, android.media.MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            format.setInteger(android.media.MediaFormat.KEY_BIT_RATE, 48_000);
            encoder.configure(format, null, null, android.media.MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();
            mux = new android.media.MediaMuxer(file.getPath(), android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            android.media.MediaCodec.BufferInfo info = new android.media.MediaCodec.BufferInfo();
            long deadline = SystemClock.elapsedRealtime() + 8000;
            int offset = 0, track = -1;
            boolean inputDone = false;
            while (SystemClock.elapsedRealtime() < deadline) {
                int inputSlot = inputDone ? -1 : encoder.dequeueInputBuffer(10_000);
                if (inputSlot >= 0) {
                    java.nio.ByteBuffer input = encoder.getInputBuffer(inputSlot);
                    int count = Math.min(2048, pcm.length - offset);
                    input.put(pcm, offset, count);
                    inputDone = count == 0;
                    encoder.queueInputBuffer(inputSlot, 0, count, offset * 1_000_000L / 32_000,
                        inputDone ? android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    offset += count;
                }
                int slot = encoder.dequeueOutputBuffer(info, 10_000);
                if (slot == android.media.MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = mux.addTrack(encoder.getOutputFormat());
                    mux.start();
                } else if (slot >= 0) {
                    if (info.size > 0 && (info.flags & android.media.MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0)
                        mux.writeSampleData(track, encoder.getOutputBuffer(slot), info);
                    encoder.releaseOutputBuffer(slot, false);
                    if ((info.flags & android.media.MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        mux.stop();
                        return;
                    }
                }
            }
            throw new AssertionError("Android did not finish producing the AAC test recording");
        } finally {
            if (mux != null) mux.release();
            encoder.release();
        }
    }

    private void checkAudioVision(Activity activity, View root) throws Exception {
        java.io.File fixture = new java.io.File(activity.getCacheDir(), AUDIO_FIXTURE);
        if (!fixture.isFile() || fixture.length() == 0) throw new AssertionError("Missing spoken WAV fixture in app cache");
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method share = chat.getDeclaredMethod("onNewIntent", Intent.class);
        share.setAccessible(true);
        java.lang.reflect.Field privacy = routineField(chat, "phonePrivacy");
        Object prior = privacy.get(activity);
        java.lang.reflect.Constructor<?> create = prior.getClass().getDeclaredConstructor(Context.class, String.class);
        create.setAccessible(true);
        String name = "echo-audio-inference-" + java.util.UUID.randomUUID();
        Object fixturePrivacy = create.newInstance(activity, name);
        ShareFixture.audio = fixture;
        try {
            Intent audio = new Intent(Intent.ACTION_SEND).setType("audio/wav")
                .putExtra(Intent.EXTRA_STREAM, android.net.Uri.parse("content://org.aevora.pocket.test-share/audio"));
            runOnMainSync(() -> {
                try { privacy.set(activity, fixturePrivacy); }
                catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
                invokeFixture(share, activity, audio);
            });
            java.util.concurrent.ExecutorService worker = (java.util.concurrent.ExecutorService) routineField(chat, "worker").get(activity);
            worker.submit(() -> {}).get();
            waitForIdleSync();
            runOnMainSync(() -> {
                Button chip = find(root, Button.class, "Remove Shared audio");
                if (chip == null || !chip.isShown()) throw new AssertionError("Speech did not reach the composer");
                find(root, EditText.class, null).setText("What is the secret word spoken in the recording? Reply with that word only.");
                sendFixtureMedia(root);
            });
            waitForReply(root, audioWord, 180_000, false);
            runOnMainSync(() -> {
                String reply = findResponse(root).getText().toString();
                if (reply.contains("<|channel>") || reply.contains("<channel|>") || reply.contains("Thinking Process:"))
                    throw new AssertionError("The Gemma answer exposed internal template output");
            });
        } finally {
            privacy.set(activity, prior);
            ShareFixture.audio = null;
            activity.deleteSharedPreferences(name);
        }
    }

    private void sendFixtureMedia(View root) {
        Button send = find(root, Button.class, "Send");
        if (send == null || !send.isShown() || !send.isEnabled())
            throw new AssertionError(selectedMediaModel + " weights or matching media component were unavailable to Send");
        send.performClick();
    }

    private String readFixtureReply(View root) {
        AtomicReference<String> output = new AtomicReference<>();
        runOnMainSync(() -> output.set(findResponse(root).getText().toString()));
        return output.get();
    }

    public static final class ShareFixture extends ContentProvider {
        static volatile java.io.File audio, document, pdf;
        @Override public boolean onCreate() { return true; }
        @Override public String getType(android.net.Uri uri) {
            if ("/pdf".equals(uri.getPath())) return "application/pdf";
            return "/audio".equals(uri.getPath()) ? "audio/wav" : "text/plain";
        }
        @Override public ParcelFileDescriptor openFile(android.net.Uri uri, String mode) throws java.io.FileNotFoundException {
            java.io.File file = "/audio".equals(uri.getPath()) ? audio : "/document".equals(uri.getPath()) ? document
                : "/pdf".equals(uri.getPath()) ? pdf : null;
            if (!"r".equals(mode) || file == null) throw new java.io.FileNotFoundException();
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        }
        @Override public android.database.Cursor query(android.net.Uri uri, String[] projection, String selection, String[] args, String sort) {
            String column = android.provider.OpenableColumns.DISPLAY_NAME;
            if (projection == null || projection.length != 1 || !column.equals(projection[0])) return null;
            android.database.MatrixCursor cursor = new android.database.MatrixCursor(projection);
            cursor.addRow(new String[]{"/pdf".equals(uri.getPath()) ? "Starling briefing.pdf"
                : "/document".equals(uri.getPath()) ? "Calibration notes.txt" : "Sample tone.wav"});
            return cursor;
        }
        @Override public android.net.Uri insert(android.net.Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
        @Override public int delete(android.net.Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
        @Override public int update(android.net.Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
    }

    private void checkSharedFiles(Activity activity, View root, java.io.File wav) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method share = chat.getDeclaredMethod("onNewIntent", Intent.class);
        share.setAccessible(true);
        java.lang.reflect.Field privacyField = routineField(chat, "phonePrivacy");
        Object oldPrivacy = privacyField.get(activity);
        java.lang.reflect.Constructor<?> privacy = oldPrivacy.getClass().getDeclaredConstructor(Context.class, String.class);
        privacy.setAccessible(true);
        String fixture = "echo-share-check-" + java.util.UUID.randomUUID();
        Object fixturePrivacy = privacy.newInstance(activity, fixture);
        java.util.concurrent.ExecutorService worker = (java.util.concurrent.ExecutorService) routineField(chat, "worker").get(activity);
        java.lang.reflect.Field staged = routineField(chat, "attachment"), media = routineField(staged.getType(), "media");
        android.net.Uri audio = android.net.Uri.parse("content://org.aevora.pocket.test-share/audio");
        android.net.Uri document = android.net.Uri.parse("content://org.aevora.pocket.test-share/document");
        Intent audioShare = new Intent(Intent.ACTION_SEND).setType("audio/wav").putExtra(Intent.EXTRA_STREAM, audio)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (activity.getPackageManager().queryIntentActivities(new Intent(audioShare).setPackage(activity.getPackageName()), 0).isEmpty())
            throw new AssertionError("Android does not resolve ECHO for shared WAV files");
        Intent textShare = new Intent(Intent.ACTION_SEND).setType("text/plain").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        textShare.setClipData(ClipData.newUri(activity.getContentResolver(), "Fixture text", document));
        ShareFixture.audio = wav;
        ShareFixture.document = java.io.File.createTempFile("echo-share-test-", ".txt", activity.getCacheDir());
        try {
            try (java.io.FileOutputStream stream = new java.io.FileOutputStream(ShareFixture.document)) {
                stream.write("/calc 31*11".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            privacyField.set(activity, fixturePrivacy);
            runOnMainSync(() -> invokeFixture(share, activity, audioShare));
            worker.submit(() -> {}).get();
            waitForIdleSync();
            Object file = staged.get(activity);
            if (file == null) throw new AssertionError("Shared audio did not attach");
            java.io.File copy = (java.io.File) media.get(file);
            if (copy.length() != wav.length()) throw new AssertionError("Shared audio was not staged correctly");
            checkAudioPreview(activity, root);
            runOnMainSync(() -> {
                Button chip = find(root, Button.class, "Remove Shared audio");
                if (chip == null || !chip.performClick()) throw new AssertionError("No removal action for shared audio");
            });
            if (copy.exists()) throw new AssertionError("Shared audio cache was not deleted");
            runOnMainSync(() -> {
                invokeFixture(share, activity, audioShare);
                invokeFixture(share, activity, textShare);
            });
            worker.submit(() -> {}).get();
            waitForIdleSync();
            runOnMainSync(() -> {
                Button chip = find(root, Button.class, "Remove Text attachment");
                if (chip == null || !chip.isShown() || find(root, EditText.class, null).length() != 0
                        || !chip.performClick()) throw new AssertionError("Shared document did not stay in the draft");
            });
            String[][] documents = {
                {"text/csv", "task,status\ncheck,ready"},
                {"text/markdown", "# Attachment notes"},
                {"application/json", "{\"example\":\"attachment\"}"}
            };
            for (String[] fixtureDocument : documents) {
                String format = fixtureDocument[0], contents = fixtureDocument[1];
                java.nio.file.Files.write(ShareFixture.document.toPath(), contents.getBytes(StandardCharsets.UTF_8));
                Intent shareDocument = new Intent(Intent.ACTION_SEND).setType(format)
                    .putExtra(Intent.EXTRA_STREAM, document).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                if (activity.getPackageManager().queryIntentActivities(
                        new Intent(shareDocument).setPackage(activity.getPackageName()), 0).isEmpty())
                    throw new AssertionError("Android does not resolve ECHO for " + format);
                runOnMainSync(() -> invokeFixture(share, activity, shareDocument));
                worker.submit(() -> {}).get();
                waitForIdleSync();
                runOnMainSync(() -> {
                    Button remove = find(root, Button.class, "Remove Text attachment");
                    if (find(root, TextView.class, contents) == null || remove == null || !remove.performClick())
                        throw new AssertionError("Shared file was not previewed as text for " + format);
                });
            }
            SharedPreferences privacyPrefs = activity.getSharedPreferences(fixture, Context.MODE_PRIVATE);
            privacyPrefs.edit().putBoolean("phoneOnly", true).commit();
            runOnMainSync(() -> invokeFixture(share, activity, audioShare));
            worker.submit(() -> {}).get();
            waitForIdleSync();
            if (staged.get(activity) != null) throw new AssertionError("Phone-only lock allowed the external content provider");
        } finally {
            privacyField.set(activity, oldPrivacy);
            activity.deleteSharedPreferences(fixture);
            ShareFixture.document.delete();
            ShareFixture.document = ShareFixture.audio = null;
        }
    }

    private void checkSharedText(Activity activity, View root) throws Exception {
        java.lang.reflect.Method share = activity.getClass().getDeclaredMethod("onNewIntent", Intent.class);
        share.setAccessible(true);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                String previous = findResponse(root).getText().toString();
                share.invoke(activity, new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "/calc 19*7"));
                Button chip = find(root, Button.class, "Remove Shared text");
                if (chip == null || chip.getVisibility() != View.VISIBLE
                        || find(root, EditText.class, null).length() != 0
                        || !previous.contentEquals(findResponse(root).getText())) {
                    throw new AssertionError("Shared content became a prompt instead of an attachment");
                }
                chip.performClick();
                if (chip.getVisibility() != View.GONE) throw new AssertionError("Shared attachment could not be removed");
            } catch (ReflectiveOperationException | AssertionError error) {
                failure.set(error);
            }
        });
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private void checkAudioPreview(Activity activity, View root) throws Exception {
        java.lang.reflect.Field panel = routineField(activity.getClass(), "attachmentPreview");
        java.lang.reflect.Field details = routineField(activity.getClass(), "attachmentDetails");
        View card = (View)details.get(activity);
        runOnMainSync(card::performClick);
        Dialog preview = (Dialog)panel.get(activity);
        if (preview == null) throw new AssertionError("The audio card did not open");
        try {
            AtomicReference<Boolean> ready = new AtomicReference<>(false);
            long deadline = SystemClock.elapsedRealtime() + 5000;
            do {
                runOnMainSync(() -> {
                    Button play = find(preview.getWindow().getDecorView(), Button.class, "Play preview");
                    ready.set(play != null && play.isEnabled()
                        && find(root, TextView.class, "Sample tone.wav") != null);
                });
                if (ready.get()) return;
                SystemClock.sleep(100);
            } while (SystemClock.elapsedRealtime() < deadline);
            throw new AssertionError("The WAV preview could not prepare playback");
        } finally { runOnMainSync(preview::dismiss); }
    }

    private void checkAttachedFileSend(Activity activity, View root) throws Exception {
        String contents = "The calibration code is SNOWCAP.";
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method share = chat.getDeclaredMethod("onNewIntent", Intent.class);
        share.setAccessible(true);
        java.lang.reflect.Field panel = routineField(chat, "attachmentPreview");
        java.lang.reflect.Field thumbnail = routineField(chat, "attachmentThumbnail");
        java.lang.reflect.Field staged = routineField(chat, "attachment");
        java.util.concurrent.ExecutorService worker = (java.util.concurrent.ExecutorService)routineField(chat, "worker").get(activity);
        java.io.File file = java.io.File.createTempFile("echo-preview-fixture-", ".txt", activity.getCacheDir());
        ShareFixture.document = file;
        try {
            java.nio.file.Files.write(file.toPath(), contents.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM,
                android.net.Uri.parse("content://org.aevora.pocket.test-share/document"));
            runOnMainSync(() -> invokeFixture(share, activity, send));
            worker.submit(() -> {}).get();
            waitForIdleSync();
            if (staged.get(activity) == null) throw new AssertionError("The document was not staged");
            AtomicReference<Throwable> error = new AtomicReference<>();
            runOnMainSync(() -> {
                try {
                    if (find(root, TextView.class, "Calibration notes.txt") == null
                            || find(root, TextView.class, contents) == null)
                        throw new AssertionError("The draft preview missed the name or contents");
                    ImageView previewControl = (ImageView)thumbnail.get(activity);
                    if (!previewControl.isShown() || previewControl.getDrawable() == null)
                        throw new AssertionError("The text attachment did not show a preview control");
                    previewControl.performClick();
                    Dialog dialog = (Dialog)panel.get(activity);
                    if (dialog == null || !dialog.isShowing()
                            || find(dialog.getWindow().getDecorView(), TextView.class, contents) == null)
                        throw new AssertionError("The complete preview did not open");
                } catch (Exception | AssertionError e) { error.set(e); }
            });
            if (error.get() != null) throw new AssertionError(error.get());
            waitForIdleSync();
            Dialog preview = (Dialog)panel.get(activity);
            runOnMainSync(() -> {
                saveLayout(activity, preview.getWindow().getDecorView(), "echo-attachment.png");
                Button back = find(preview.getWindow().getDecorView(), Button.class, "Back from Attachment preview");
                if (back == null) throw new AssertionError("Attachment preview omitted Back");
                back.performClick();
            });
            sendPrompt(root, "What is the calibration code in the attachment? Reply with the code only.");
            waitForReply(root, "SNOWCAP", 60000, false);
            checkAnswerDetails(activity, "Text attachment");
            if (staged.get(activity) != null || !file.exists())
                throw new AssertionError("Send did not clear the draft attachment or altered the original");
            runOnMainSync(() -> find(root, Button.class, "Stop").performClick());
        } finally {
            ShareFixture.document = null;
            file.delete();
        }
    }

    private void checkPdfAttachmentSend(Activity activity, View root) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method share = chat.getDeclaredMethod("onNewIntent", Intent.class);
        share.setAccessible(true);
        java.lang.reflect.Field pending = routineField(chat, "attachment"), details = routineField(chat, "attachmentDetails");
        java.lang.reflect.Field preview = routineField(chat, "attachmentPreview");
        Class<?> history = chat.getClassLoader().loadClass("org.aevora.pocket.ChatHistory");
        java.lang.reflect.Constructor<?> db = history.getDeclaredConstructor(Context.class);
        java.lang.reflect.Method turns = history.getDeclaredMethod("turns", String.class);
        db.setAccessible(true);
        turns.setAccessible(true);
        String id = (String)routineField(chat, "conversationId").get(activity);
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        boolean oldHistory = prefs.getBoolean("saveHistory", false);
        java.util.concurrent.ExecutorService worker = (java.util.concurrent.ExecutorService)routineField(chat, "worker").get(activity);
        java.io.File file = java.io.File.createTempFile("echo-attach-pdf-", ".pdf", activity.getCacheDir());
        ShareFixture.pdf = file;
        try (AutoCloseable store = (AutoCloseable)db.newInstance(activity)) {
            int prior = ((List<?>)turns.invoke(store, id)).size();
            prefs.edit().putBoolean("saveHistory", true).commit();
            android.graphics.pdf.PdfDocument document = new android.graphics.pdf.PdfDocument();
            try (java.io.OutputStream output = new java.io.FileOutputStream(file)) {
                android.graphics.Paint ink = new android.graphics.Paint();
                ink.setTextSize(14);
                String[] pages = {"Workshop schedule overview", "Equipment storage and delivery dates",
                    "Use a sapphire lens for Starling alignment."};
                for (int i = 0; i < pages.length; i++) {
                    android.graphics.pdf.PdfDocument.Page page = document.startPage(
                        new android.graphics.pdf.PdfDocument.PageInfo.Builder(400, 200, i + 1).create());
                    page.getCanvas().drawText(pages[i], 24, 40, ink);
                    document.finishPage(page);
                }
                document.writeTo(output);
            } finally { document.close(); }
            Uri uri = Uri.parse("content://org.aevora.pocket.test-share/pdf");
            Intent intent = new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri);
            runOnMainSync(() -> invokeFixture(share, activity, intent));
            worker.submit(() -> {}).get();
            waitForIdleSync();
            Object staged = pending.get(activity);
            if (staged == null || find(root, TextView.class, "Starling briefing.pdf") == null)
                throw new AssertionError("The selected PDF was not displayed in the draft");
            String excerpt = (String)routineField(staged.getClass(), "previewText").get(staged);
            View previewButton = (View)details.get(activity);
            runOnMainSync(previewButton::performClick);
            Dialog open = (Dialog)preview.get(activity);
            if (open == null || !excerpt.contains("Workshop schedule overview")
                    || find(open.getWindow().getDecorView(), TextView.class, excerpt) == null)
                throw new AssertionError("The PDF preview omitted the extracted page text");
            runOnMainSync(open::dismiss);
            sendPrompt(root, "What kind of lens is required for Starling alignment? Use the exact lens name from the PDF.");
            waitForReply(root, "Starling briefing.pdf · page 3", 65000, false);
            waitForReply(root, "sapphire", 3000, false);
            checkAnswerDetails(activity, "PDF attachment");
            checkAnswerSource(activity, "Starling briefing.pdf · page 3");
            if (((View)routineField(chat, "latestSaveNote").get(activity)).isShown())
                throw new AssertionError("A session-only PDF reply offered persistent memory");
            if (pending.get(activity) != null || !file.isFile() || ((List<?>)turns.invoke(store, id)).size() != prior)
                throw new AssertionError("The PDF draft survived Send, the source was changed, or the private reply was saved");
            runOnMainSync(() -> find(root, Button.class, "Stop").performClick());
        } finally {
            prefs.edit().putBoolean("saveHistory", oldHistory).commit();
            ShareFixture.pdf = null;
            file.delete();
        }
    }

    private void checkConversations(Activity activity, View root) throws Exception {
        java.lang.reflect.Field idField = activity.getClass().getDeclaredField("conversationId");
        idField.setAccessible(true);
        java.lang.reflect.Method newChat = activity.getClass().getDeclaredMethod("newConversation");
        newChat.setAccessible(true);
        java.lang.reflect.Method library = activity.getClass().getDeclaredMethod("showHistory");
        library.setAccessible(true);
        Class<?> storage = activity.getClassLoader().loadClass("org.aevora.pocket.ChatHistory");
        Class<?> metadata = activity.getClassLoader().loadClass(storage.getName() + "$Conversation");
        java.lang.reflect.Constructor<?> createDb = storage.getDeclaredConstructor(Context.class);
        createDb.setAccessible(true);
        java.lang.reflect.Constructor<?> record = metadata.getDeclaredConstructor(String.class, String.class, String.class);
        record.setAccessible(true);
        java.lang.reflect.Method organise = storage.getDeclaredMethod("organise", metadata);
        organise.setAccessible(true);
        java.lang.reflect.Method delete = storage.getDeclaredMethod("deleteConversation", String.class);
        delete.setAccessible(true);
        java.lang.reflect.Method turns = storage.getDeclaredMethod("turns", String.class);
        turns.setAccessible(true);
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        prefs.edit().putBoolean("saveHistory", true).commit();
        String first = (String)idField.get(activity), second = null;
        AtomicReference<Dialog> shown = new AtomicReference<>();
        try (AutoCloseable db = (AutoCloseable)createDb.newInstance(activity.getApplicationContext())) {
            try {
                verifyPrompt(root, "/calc 19*7", "133");
                runOnMainSync(() -> invokeOnActivity(newChat, activity));
                second = (String)idField.get(activity);
                if (first.equals(second)) throw new AssertionError("New chat reused the old ID");
                verifyPrompt(root, "/calc 19*8", "152");
                if (((java.util.List<?>)turns.invoke(db, first)).size() != 1
                        || ((java.util.List<?>)turns.invoke(db, second)).size() != 1)
                    throw new AssertionError("Saved exchanges were not isolated");
                String category = "Engineering fixture " + first.substring(0, 8);
                organise.invoke(db, record.newInstance(first, "Synthetic engineering chat", category));
                runOnMainSync(() -> {
                    Dialog dialog = (Dialog)invokeOnActivity(library, activity);
                    shown.set(dialog);
                    find(dialog.getWindow().getDecorView(), EditText.class, null).setText(category);
                });
                View picker = shown.get().getWindow().getDecorView();
                long deadline = SystemClock.elapsedRealtime() + 6000;
                AtomicReference<Boolean> opened = new AtomicReference<>(false);
                do {
                    runOnMainSync(() -> {
                        ListView list = find(picker, ListView.class, null);
                        if (list.getCount() != 1 || find(list, TextView.class, category) == null) return;
                        Button options = find(list, Button.class, "Options for Synthetic engineering chat");
                        if (options == null || options.getWidth() < 48 * activity.getResources().getDisplayMetrics().density - 1)
                            throw new AssertionError("Chat actions have no accessible touch target");
                        View entry = find(list, LinearLayout.class, "Synthetic engineering chat, " + category);
                        opened.set(entry != null && entry.performClick());
                    });
                    if (!opened.get()) SystemClock.sleep(100);
                } while (!opened.get() && SystemClock.elapsedRealtime() < deadline);
                if (!opened.get()) throw new AssertionError("The category search did not find the chat");
                waitForReply(root, "133", 6000, true);
                delete.invoke(db, second);
                if (!((java.util.List<?>)turns.invoke(db, second)).isEmpty()
                        || ((java.util.List<?>)turns.invoke(db, first)).size() != 1)
                    throw new AssertionError("Deleting a chat changed a different chat");
            } finally {
                if (shown.get() != null) runOnMainSync(() -> shown.get().dismiss());
                delete.invoke(db, first);
                if (second != null) delete.invoke(db, second);
                prefs.edit().putBoolean("saveHistory", false).commit();
                runOnMainSync(() -> invokeOnActivity(newChat, activity));
            }
        }
    }

    private static Object invokeOnActivity(java.lang.reflect.Method method, Activity activity) {
        try { return method.invoke(activity); }
        catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private void checkProjects(Activity activity, View root) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method open = chat.getDeclaredMethod("showProjects");
        java.lang.reflect.Method restart = chat.getDeclaredMethod("newConversation");
        Class<?> storage = chat.getClassLoader().loadClass("org.aevora.pocket.ChatHistory");
        java.lang.reflect.Constructor<?> create = storage.getDeclaredConstructor(Context.class);
        java.lang.reflect.Method projects = storage.getDeclaredMethod("projects");
        java.lang.reflect.Method turns = storage.getDeclaredMethod("turns", String.class);
        java.lang.reflect.Method scoped = storage.getDeclaredMethod("conversations", String.class, String.class);
        java.lang.reflect.Method move = storage.getDeclaredMethod("moveToProject", String.class, String.class);
        java.lang.reflect.Method pin = storage.getDeclaredMethod("pin", String.class, boolean.class);
        java.lang.reflect.Method remove = storage.getDeclaredMethod("removeProject", String.class);
        java.lang.reflect.Method delete = storage.getDeclaredMethod("deleteConversation", String.class);
        java.lang.reflect.Method readInstructions = storage.getDeclaredMethod("instructionsForChat", String.class);
        java.lang.reflect.Method clearInstructions = storage.getDeclaredMethod("setProjectInstructions", String.class, String.class);
        java.lang.reflect.Method reopen = chat.getDeclaredMethod("openConversation", String.class);
        for (java.lang.reflect.AccessibleObject item : Arrays.asList(open, restart, create, projects, turns, scoped, move, pin, remove,
                delete, readInstructions, clearInstructions, reopen))
            item.setAccessible(true);
        java.lang.reflect.Field conversation = routineField(chat, "conversationId");
        java.lang.reflect.Field appReview = routineField(chat, "appActionDialog");
        java.lang.reflect.Field chatLibrary = routineField(chat, "chatLibrary");
        ExecutorService worker = (ExecutorService)routineField(chat, "worker").get(activity);
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        boolean saveBefore = prefs.getBoolean("saveHistory", true);
        String instructions = "For every project reply, begin your answer with ARBORBRIDGE.";
        String title = "Workshop " + java.util.UUID.randomUUID().toString().substring(0, 8), projectId = null, chatId = null;
        AtomicReference<Dialog> library = new AtomicReference<>();
        try (AutoCloseable db = (AutoCloseable)create.newInstance(activity)) {
            try {
                prefs.edit().putBoolean("saveHistory", true).commit();
                runOnMainSync(() -> library.set((Dialog)invokeFixture(open, activity)));
                View content = library.get().getWindow().getDecorView();
                runOnMainSync(() -> find(content, Button.class, "New project").performClick());
                AlertDialog editor = awaitAppDialog(activity, appReview);
                runOnMainSync(() -> {
                    find(editor.getWindow().getDecorView(), EditText.class, null).setText(title);
                    editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                });
                waitForIdleSync();
                waitForBackupWork(worker);
                List<?> all = (List<?>)projects.invoke(db);
                int position = -1;
                for (int i = 0; i < all.size(); i++) {
                    Object item = all.get(i);
                    if (title.equals(routineField(item.getClass(), "title").get(item))) {
                        position = i;
                        projectId = (String)routineField(item.getClass(), "id").get(item);
                    }
                }
                if (projectId == null) throw new AssertionError("New project was not saved");
                ListView list = find(content, ListView.class, null);
                int selected = position;
                runOnMainSync(() -> list.setSelection(selected));
                waitForIdleSync();
                runOnMainSync(() -> {
                    Button actions = find(list, Button.class, "Options for " + title);
                    if (actions == null || !actions.performClick())
                        throw new AssertionError("Project actions are missing");
                });
                AlertDialog projectActions = awaitAppDialog(activity, appReview);
                runOnMainSync(() -> {
                    if (find(projectActions.getWindow().getDecorView(), TextView.class, "Project instructions") == null)
                        throw new AssertionError("Project actions did not open");
                    projectActions.dismiss();
                    View entry = find(list, LinearLayout.class, title + ", 0 chats");
                    if (entry == null || !entry.performClick()) throw new AssertionError("Project row did not open");
                });
                waitForIdleSync();
                Dialog workspace = (Dialog)chatLibrary.get(activity);
                if (workspace == null || !workspace.isShowing()) throw new AssertionError("Tapping the project did not open its chats");
                try {
                    runOnMainSync(() -> find(workspace.getWindow().getDecorView(), Button.class, "Project instructions").performClick());
                    AlertDialog rule = awaitAppDialog(activity, appReview);
                    if ((rule.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) == 0)
                        throw new AssertionError("Project instructions editor is not protected");
                    runOnMainSync(() -> {
                        find(rule.getWindow().getDecorView(), EditText.class, null).setText(instructions);
                        rule.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                    });
                    waitForIdleSync();
                    waitForBackupWork(worker);
                    try (android.database.Cursor row = ((android.database.sqlite.SQLiteOpenHelper)db).getReadableDatabase()
                            .query("projects", new String[]{"instructions"}, "id=?", new String[]{projectId}, null, null, null)) {
                        if (!row.moveToFirst() || row.isNull(0) || new String(row.getBlob(0), StandardCharsets.ISO_8859_1).contains("ARBORBRIDGE"))
                            throw new AssertionError("Project instruction storage is missing or plaintext");
                    }
                    runOnMainSync(() -> find(workspace.getWindow().getDecorView(), Button.class, "New chat").performClick());
                } finally { runOnMainSync(workspace::dismiss); }
                chatId = (String)conversation.get(activity);
                if (find(root, TextView.class, title) == null) throw new AssertionError("Project was not visible in the chat header");
                if (!instructions.equals(readInstructions.invoke(db, chatId))
                        || !"".equals(readInstructions.invoke(db, java.util.UUID.randomUUID().toString())))
                    throw new AssertionError("Instructions are not scoped before the first project turn");
                sendPrompt(root, "What colour is a clear daytime sky? Reply in one short sentence.");
                waitForReply(root, "ARBORBRIDGE", 50000, false);
                checkAnswerDetails(activity, "Project instructions");
                List<?> inProject = (List<?>)scoped.invoke(db, "", projectId);
                if (inProject.size() != 1 || ((List<?>)turns.invoke(db, chatId)).size() != 1)
                    throw new AssertionError("Starting a chat from Projects did not save it in the project");
                String saved = chatId;
                runOnMainSync(() -> invokeFixture(reopen, activity, saved));
                waitForBackupWork(worker);
                waitForReply(root, "ARBORBRIDGE", 6000, false);
                checkAnswerDetails(activity, "Project instructions");
                pin.invoke(db, chatId, true);
                Object pinned = ((List<?>)scoped.invoke(db, title.toLowerCase(java.util.Locale.ROOT), projectId)).get(0);
                if (!routineField(pinned.getClass(), "pinned").getBoolean(pinned))
                    throw new AssertionError("Pinned project chat did not appear in project-title search");
                move.invoke(db, chatId, null);
                if (!((List<?>)scoped.invoke(db, "", projectId)).isEmpty()
                        || !"".equals(readInstructions.invoke(db, chatId)))
                    throw new AssertionError("Moving a chat left it in its old project");
                move.invoke(db, chatId, projectId);
                if (!instructions.equals(readInstructions.invoke(db, chatId)))
                    throw new AssertionError("Moving a chat to a project did not resolve its current instructions");
                if (!Boolean.TRUE.equals(clearInstructions.invoke(db, projectId, "")) || !"".equals(readInstructions.invoke(db, chatId)))
                    throw new AssertionError("Clearing the instructions left guidance for future replies");
                String activeProject = projectId;
                Object project = ((List<?>)projects.invoke(db)).stream().filter(item -> {
                    try { return activeProject.equals(routineField(item.getClass(), "id").get(item)); }
                    catch (Exception error) { throw new AssertionError(error); }
                }).findFirst().orElseThrow(AssertionError::new);
                checkProjectDocuments(activity, root, project, activeProject);
                checkProjectNotes(activity, root, project, activeProject, db, turns);
                java.lang.reflect.Method removeInApp = chat.getDeclaredMethod("removeProject", project.getClass(), Runnable.class);
                removeInApp.setAccessible(true);
                runOnMainSync(() -> invokeFixture(removeInApp, activity, project, (Runnable)() -> {}));
                waitForBackupWork(worker);
                if (!((List<?>)scoped.invoke(db, "", projectId)).isEmpty() || ((List<?>)turns.invoke(db, chatId)).size() != 1)
                    throw new AssertionError("Removing the project lost the chat or its turn");
                if (activity.getDatabasePath("echo-project-docs-" + projectId + ".db").exists())
                    throw new AssertionError("Removing the project left its document index");
            } finally {
                if (library.get() != null) runOnMainSync(library.get()::dismiss);
                if (chatId != null) delete.invoke(db, chatId);
                if (projectId != null) {
                    remove.invoke(db, projectId);
                    activity.deleteDatabase("echo-project-docs-" + projectId + ".db");
                }
                prefs.edit().putBoolean("saveHistory", saveBefore).commit();
                runOnMainSync(() -> invokeFixture(restart, activity));
            }
        }
    }

    private void checkProjectNotes(Activity activity, View root, Object project, String projectId,
                                   Object history, java.lang.reflect.Method turns) throws Exception {
        Class<?> chat = activity.getClass();
        Class<?> projectType = project.getClass();
        java.lang.reflect.Method open = chat.getDeclaredMethod("showNotes", projectType);
        java.lang.reflect.Method start = chat.getDeclaredMethod("startProjectChat", projectType);
        java.lang.reflect.Method gateway = chat.getDeclaredMethod("memory");
        for (java.lang.reflect.Method method : Arrays.asList(open, start, gateway)) method.setAccessible(true);
        java.lang.reflect.Field review = routineField(chat, "appActionDialog");
        java.lang.reflect.Field conversation = routineField(chat, "conversationId");
        StopEpoch stop = (StopEpoch)routineField(chat, "toolStop").get(activity);
        ExecutorService worker = (ExecutorService)routineField(chat, "worker").get(activity);
        MemoryGateway memory = (MemoryGateway)gateway.invoke(activity);
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        boolean hadMemory = prefs.contains("memoryEnabled"), usedMemory = prefs.getBoolean("memoryEnabled", false);
        String oldNote = "The Glimmergate hinge inspection tag is SILVERLARK.";
        String newNote = "The Glimmergate hinge inspection tag is SKYFALCON.";
        String question = "What is the Glimmergate hinge inspection tag? Reply with only the exact tag.";
        AtomicReference<Dialog> notes = new AtomicReference<>();
        try {
            prefs.edit().putBoolean("memoryEnabled", false).commit();
            runOnMainSync(() -> invokeFixture(start, activity, project));
            String firstChat = (String)conversation.get(activity);
            sendPrompt(root, "/remember " + oldNote);
            AlertDialog add = awaitAppDialog(activity, review);
            runOnMainSync(() -> {
                if (!containsSourceText(add.getWindow().getDecorView(), "Save project note"))
                    throw new AssertionError("A project chat opened the wrong note scope");
                add.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            waitForIdleSync();
            waitForReply(root, "Saved a project note.", 8000, true);
            List<MemoryItem> first = memory.projectNotes(projectId, stop.current());
            if (first.size() != 1 || !oldNote.equals(first.get(0).text) || first.get(0).label != PrivacyLabel.NEVER_LEAVES
                    || findMemoryNote(memory, stop.current(), oldNote) != null || prefs.getBoolean("memoryEnabled", false))
                throw new AssertionError("Saving a project note escaped the project");
            MemoryItem saved = first.get(0);
            MemoryContext old = memory.projectPromptContext(projectId, question, stop.current());
            if (!old.text.contains("SILVERLARK")
                    || memory.projectPromptContext(java.util.UUID.randomUUID().toString(), question, stop.current()).text.contains("SILVERLARK")
                    || !memory.answerSources(old.references, stop.current()).isEmpty())
                throw new AssertionError("Another memory scope resolved a private project note");
            File database = activity.getDatabasePath("echo-project-docs-" + projectId + ".db");
            if (new String(java.nio.file.Files.readAllBytes(database.toPath()), StandardCharsets.ISO_8859_1).contains(oldNote))
                throw new AssertionError("The note was readable in the encrypted store");

            runOnMainSync(() -> notes.set((Dialog)invokeFixture(open, activity, project)));
            waitForBackupWork(worker);
            selectProjectNote(notes.get());
            AlertDialog detail = awaitAppDialog(activity, review);
            runOnMainSync(() -> detail.getButton(DialogInterface.BUTTON_NEUTRAL).performClick());
            waitForIdleSync();
            AlertDialog edit = awaitAppDialog(activity, review);
            runOnMainSync(() -> {
                find(edit.getWindow().getDecorView(), EditText.class, null).setText(newNote);
                edit.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            waitForIdleSync();
            waitForBackupWork(worker);
            MemoryItem updated = memory.projectNotes(projectId, stop.current()).get(0);
            MemoryContext after = memory.projectPromptContext(projectId, question, stop.current());
            if (!saved.id.equals(updated.id) || updated.version != saved.version + 1 || !newNote.equals(updated.text)
                    || after.text.contains("SILVERLARK") || !after.text.contains("SKYFALCON")
                    || !memory.projectAnswerSources(projectId, old.references, stop.current()).isEmpty()
                    || memory.editProjectNote(projectId, saved.id, saved.version, oldNote, stop.current()))
                throw new AssertionError("Editing a project note failed to replace its indexed version");

            runOnMainSync(() -> {
                notes.get().dismiss();
                invokeFixture(start, activity, project);
            });
            String secondChat = (String)conversation.get(activity);
            if (firstChat.equals(secondChat)) throw new AssertionError("Project recall did not start a separate chat");
            sendPrompt(root, question);
            waitForReply(root, "SKYFALCON", 50000, false);
            checkAnswerDetails(activity, "Project notes");
            checkAnswerSource(activity, newNote);
            if (!((List<?>)turns.invoke(history, secondChat)).isEmpty())
                throw new AssertionError("The answer from private project notes appeared in saved history");

            runOnMainSync(() -> notes.set((Dialog)invokeFixture(open, activity, project)));
            waitForBackupWork(worker);
            selectProjectNote(notes.get());
            AlertDialog second = awaitAppDialog(activity, review);
            runOnMainSync(() -> second.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
            waitForIdleSync();
            AlertDialog forget = awaitAppDialog(activity, review);
            runOnMainSync(() -> forget.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForIdleSync();
            waitForBackupWork(worker);
            if (!memory.projectNotes(projectId, stop.current()).isEmpty()
                    || !memory.projectAnswerSources(projectId, after.references, stop.current()).isEmpty()
                    || memory.projectDocuments(projectId, stop.current()).isEmpty())
                throw new AssertionError("Forgetting a project note left it searchable or removed a document");
            memory.rememberProjectNote(projectId, newNote, false, stop.current());
        } finally {
            if (notes.get() != null) runOnMainSync(notes.get()::dismiss);
            SharedPreferences.Editor restore = prefs.edit();
            if (hadMemory) restore.putBoolean("memoryEnabled", usedMemory);
            else restore.remove("memoryEnabled");
            restore.commit();
        }
    }

    private void selectProjectNote(Dialog dialog) {
        runOnMainSync(() -> {
            ListView rows = find(dialog.getWindow().getDecorView(), ListView.class, null);
            if (rows.getCount() != 1) throw new AssertionError("The project note did not appear in its list");
            rows.performItemClick(rows.getChildAt(0), 0, rows.getItemIdAtPosition(0));
        });
    }

    private void checkProjectDocuments(Activity activity, View root, Object project, String projectId) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method open = chat.getDeclaredMethod("showDocuments", project.getClass());
        java.lang.reflect.Method gateway = chat.getDeclaredMethod("memory");
        open.setAccessible(true);
        gateway.setAccessible(true);
        MemoryGateway memory = (MemoryGateway)gateway.invoke(activity);
        StopEpoch stop = (StopEpoch)routineField(chat, "toolStop").get(activity);
        ExecutorService worker = (ExecutorService)routineField(chat, "worker").get(activity);
        java.lang.reflect.Field review = routineField(chat, "appActionDialog");
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        boolean hadMemory = prefs.contains("memoryEnabled"), usedMemory = prefs.getBoolean("memoryEnabled", false);
        ContentResolver resolver = activity.getContentResolver();
        ContentValues file = new ContentValues();
        String name = "ECHO workshop " + java.util.UUID.randomUUID() + ".txt";
        String fact = "For Pavo bearing calibration, the approved coupling is a cobalt sleeve.";
        String question = "What coupling is approved for Pavo bearing calibration? Copy the exact two-word name of the coupling from the document.";
        file.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        file.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
        file.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), file);
        if (uri == null) throw new AssertionError("Could not make the project document fixture");
        AtomicReference<Dialog> documents = new AtomicReference<>();
        try {
            try (java.io.OutputStream contents = resolver.openOutputStream(uri)) {
                contents.write(fact.getBytes(StandardCharsets.UTF_8));
            }
            prefs.edit().putBoolean("memoryEnabled", false).commit();
            runOnMainSync(() -> documents.set((Dialog)invokeFixture(open, activity, project)));
            Button add = find(documents.get().getWindow().getDecorView(), Button.class, "Add document");
            if (add == null || !add.isEnabled()) throw new AssertionError("Project documents depend on global memory");
            deliverProjectDocument(activity, add, uri, review, false);
            waitForBackupWork(worker);
            if (!memory.projectDocuments(projectId, stop.current()).isEmpty())
                throw new AssertionError("Cancelled document was indexed");
            deliverProjectDocument(activity, add, uri, review, true);
            waitForBackupWork(worker);
            if (memory.projectDocuments(projectId, stop.current()).size() != 1)
                throw new AssertionError("Approved project file was not indexed");
            org.aevora.pocket.memory.MemoryContext recalled = memory.projectPromptContext(projectId, question, stop.current());
            if (!recalled.text.contains("cobalt sleeve") || recalled.label != PrivacyLabel.NEVER_LEAVES
                    || memory.projectPromptContext(java.util.UUID.randomUUID().toString(), question, stop.current()).text.contains("cobalt sleeve")
                    || memory.promptContext(question, stop.current()).text.contains("cobalt sleeve")
                    || !memory.answerSources(recalled.references, stop.current()).isEmpty())
                throw new AssertionError("Project document escaped its private scope");
            File database = activity.getDatabasePath("echo-project-docs-" + projectId + ".db");
            if (!database.isFile() || new String(java.nio.file.Files.readAllBytes(database.toPath()), StandardCharsets.ISO_8859_1).contains(fact))
                throw new AssertionError("Project document was stored without encryption");
            runOnMainSync(documents.get()::dismiss);
            sendPrompt(root, question);
            waitForReply(root, "cobalt sleeve", 50000, false);
            checkAnswerSource(activity, name);
            runOnMainSync(() -> documents.set((Dialog)invokeFixture(open, activity, project)));
            waitForBackupWork(worker);
            waitForIdleSync();
            runOnMainSync(() -> {
                ListView rows = find(documents.get().getWindow().getDecorView(), ListView.class, null);
                if (rows.getCount() != 1) throw new AssertionError("Project file did not appear in its list");
                rows.performItemClick(rows.getChildAt(0), 0, rows.getItemIdAtPosition(0));
            });
            AlertDialog forget = awaitAppDialog(activity, review);
            runOnMainSync(() -> forget.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForIdleSync();
            waitForBackupWork(worker);
            if (!memory.projectDocuments(projectId, stop.current()).isEmpty()
                    || !memory.projectAnswerSources(projectId, recalled.references, stop.current()).isEmpty())
                throw new AssertionError("Removing the document left searchable passages");
            try (InputStream original = resolver.openInputStream(uri)) {
                if (!fact.equals(new String(original.readAllBytes(), StandardCharsets.UTF_8)))
                    throw new AssertionError("Removing the index changed the original file");
            }
            Button addAgain = find(documents.get().getWindow().getDecorView(), Button.class, "Add document");
            deliverProjectDocument(activity, addAgain, uri, review, true);
            waitForBackupWork(worker);
            if (memory.projectDocuments(projectId, stop.current()).size() != 1)
                throw new AssertionError("Could not restore the fixture for project removal");
        } finally {
            if (documents.get() != null) runOnMainSync(documents.get()::dismiss);
            resolver.delete(uri, null, null);
            SharedPreferences.Editor restore = prefs.edit();
            if (hadMemory) restore.putBoolean("memoryEnabled", usedMemory);
            else restore.remove("memoryEnabled");
            restore.commit();
        }
    }

    private void deliverProjectDocument(Activity activity, Button add, Uri uri,
                                        java.lang.reflect.Field review, boolean approve) throws Exception {
        AtomicReference<Intent> request = new AtomicReference<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())) return null;
                request.set(intent);
                return new ActivityResult(Activity.RESULT_OK, new Intent().setData(uri));
            }
        };
        addMonitor(monitor);
        try { runOnMainSync(add::performClick); }
        finally { removeMonitor(monitor); }
        if (request.get() == null || !request.get().getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false))
            throw new AssertionError("Project import did not open the local Android document picker");
        AlertDialog confirmation = awaitAppDialog(activity, review);
        if ((confirmation.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) == 0)
            throw new AssertionError("The project document confirmation was not secure");
        runOnMainSync(() -> confirmation.getButton(approve ? DialogInterface.BUTTON_POSITIVE
            : DialogInterface.BUTTON_NEGATIVE).performClick());
        waitForIdleSync();
    }

    private void checkComposerLayout(Activity activity, View root) throws Exception {
        java.lang.reflect.Field status = routineField(activity.getClass(), "composerStatus");
        java.lang.reflect.Method busy = activity.getClass().getDeclaredMethod("setBusy", String.class);
        busy.setAccessible(true);
        LinearLayout row = (LinearLayout)status.get(activity);
        LinearLayout area = (LinearLayout)row.getParent();
        View replyActions = (View)routineField(activity.getClass(), "latestReplyActions").get(activity);
        View composer = area.getChildAt(area.getChildCount() - 1);
        int[] idle = new int[2], working = new int[2];
        runOnMainSync(() -> {
            if (row.getVisibility() != View.GONE || replyActions.getVisibility() != View.GONE
                    || find(root, TextView.class, "What can I help with?") == null)
                throw new AssertionError("The idle chat did not show its welcome state");
            for (String control : new String[]{"Menu", "New chat", "Add input", "Talk", "Voice conversation", "Send"}) {
                if (find(root, Button.class, control) == null) throw new AssertionError("Composer or navigation lost " + control);
            }
            LinearLayout inputs = (LinearLayout)((LinearLayout)composer).getChildAt(((LinearLayout)composer).getChildCount() - 1);
            assertAlignedRow(activity, inputs, false);
            composer.getLocationOnScreen(idle);
            saveLayout(activity, root, "echo-home.png");
            findResponse(root).setText("Thinking on this phone…");
            invokeFixture(busy, activity, "Thinking on this phone");
        });
        try {
            waitForIdleSync();
            runOnMainSync(() -> {
                composer.getLocationOnScreen(working);
                int minimum = Math.round(12 * activity.getResources().getDisplayMetrics().density);
                if (row.getVisibility() != View.VISIBLE || replyActions.getVisibility() != View.GONE
                        || composer.getTop() - row.getBottom() < minimum
                        || Math.abs(working[1] - idle[1]) > 1) throw new AssertionError("The Stop row and composer were not separated and anchored");
                Button stop = find(row, Button.class, "Stop");
                float density = activity.getResources().getDisplayMetrics().density;
                if (stop == null || stop.getWidth() < Math.round(94 * density) || stop.getHeight() < Math.round(48 * density)
                        || stop.getWidth() - stop.getCompoundPaddingLeft() - stop.getCompoundPaddingRight()
                            < stop.getPaint().measureText("Stop"))
                    throw new AssertionError("The Stop button compressed its label or touch target");
                saveLayout(activity, root, "echo-working.png");
            });
        } finally {
            runOnMainSync(() -> {
                invokeFixture(busy, activity, (Object)null);
                findResponse(root).setText("What would you like to do today?");
            });
        }
    }

    private void checkStopShortcuts(Activity activity) throws Exception {
        Class<?> chat = activity.getClass();
        Class<?> controller = chat.getClassLoader().loadClass("org.aevora.pocket.StopController");
        java.lang.reflect.Method busy = chat.getDeclaredMethod("setBusy", String.class);
        java.lang.reflect.Method restart = chat.getDeclaredMethod("newConversation");
        java.lang.reflect.Method spoken = chat.getDeclaredMethod("handleVoiceTranscript", String.class);
        java.lang.reflect.Method key = controller.getDeclaredMethod("observeKey", KeyEvent.class);
        for (java.lang.reflect.Method method : Arrays.asList(busy, restart, spoken, key)) method.setAccessible(true);
        StopEpoch epoch = (StopEpoch)routineField(chat, "toolStop").get(activity);
        android.app.NotificationManager notifications = activity.getSystemService(android.app.NotificationManager.class);
        SharedPreferences shortcuts = activity.getSharedPreferences("echo-stop-shortcuts", Context.MODE_PRIVATE);
        boolean hadVolume = shortcuts.contains("volumeDown"), previous = shortcuts.getBoolean("volumeDown", false);
        try {
            runOnMainSync(() -> invokeFixture(busy, activity, "Working on this phone"));
            PendingIntent action = awaitWorkStopAction(notifications, null);
            long first = epoch.current();
            action.send();
            long until = SystemClock.elapsedRealtime() + 4000;
            while (epoch.current() == first && SystemClock.elapsedRealtime() < until) {
                waitForIdleSync();
                SystemClock.sleep(80);
            }
            if (epoch.current() == first || routineField(chat, "busyLabel").get(activity) != null)
                throw new AssertionError("The notification did not stop the current work");

            runOnMainSync(() -> invokeFixture(busy, activity, "Working on this phone"));
            awaitWorkStopAction(notifications, action);
            long next = epoch.current();
            java.util.concurrent.CountDownLatch delivered = new java.util.concurrent.CountDownLatch(1);
            try {
                action.send(activity, 0, null, (pending, intent, code, message, result) -> delivered.countDown(),
                    new Handler(Looper.getMainLooper()));
                if (!delivered.await(4, TimeUnit.SECONDS)) throw new AssertionError("The stale action did not return");
            } catch (PendingIntent.CanceledException alreadyInvalid) { /* A cancelled action cannot stop new work. */ }
            waitForIdleSync();
            if (epoch.current() != next) throw new AssertionError("A stale notification stopped a later task");

            runOnMainSync(() -> {
                shortcuts.edit().putBoolean("volumeDown", true).commit();
                invokeFixture(busy, activity, "Working on this phone");
                long base = SystemClock.uptimeMillis() - 300;
                for (long offset : new long[]{0, 0, 160, 300}) {
                    try {
                        long time = base + offset;
                        key.invoke(null, new KeyEvent(time, time, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN, 0));
                    } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
                }
            });
            if (epoch.current() == next || routineField(chat, "busyLabel").get(activity) != null)
                throw new AssertionError("Three distinct key presses did not stop the work");
            long beforeVoice = epoch.current();
            runOnMainSync(() -> {
                invokeFixture(busy, activity, "Listening");
                invokeFixture(spoken, activity, "Echo, stop!");
            });
            if (epoch.current() == beforeVoice || routineField(chat, "busyLabel").get(activity) != null)
                throw new AssertionError("The standalone voice command did not stop the work");
        } finally {
            SharedPreferences.Editor restore = shortcuts.edit();
            if (hadVolume) restore.putBoolean("volumeDown", previous);
            else restore.remove("volumeDown");
            restore.commit();
            runOnMainSync(() -> invokeFixture(restart, activity));
        }
    }

    private PendingIntent awaitWorkStopAction(android.app.NotificationManager manager, PendingIntent previous) {
        long until = SystemClock.elapsedRealtime() + 4000;
        do {
            for (android.service.notification.StatusBarNotification entry : manager.getActiveNotifications()) {
                Notification note = entry.getNotification();
                if (!"echo-work-stop".equals(note.getChannelId()) || note.visibility != Notification.VISIBILITY_SECRET
                        || note.actions == null) continue;
                for (Notification.Action action : note.actions)
                    if ("Stop ECHO".contentEquals(action.title) && !action.actionIntent.equals(previous)) return action.actionIntent;
            }
            waitForIdleSync();
            SystemClock.sleep(80);
        } while (SystemClock.elapsedRealtime() < until);
        throw new AssertionError("The app did not post a private Stop notification");
    }

    private void checkLatestReplyActions(Activity activity) throws Exception {
        View actions = (View)routineField(activity.getClass(), "latestReplyActions").get(activity);
        AtomicReference<Boolean> visible = new AtomicReference<>(false);
        long until = SystemClock.elapsedRealtime() + 5000;
        do {
            runOnMainSync(() -> visible.set(actions.isShown() && find(actions, Button.class, "Copy reply") != null
                && find(actions, Button.class, "Read aloud") != null));
            if (visible.get()) {
                runOnMainSync(() -> assertFlowRow(activity, (ViewGroup)actions));
                return;
            }
            SystemClock.sleep(75);
        } while (SystemClock.elapsedRealtime() < until);
        throw new AssertionError("Completed reply is missing its actions");
    }

    private void assertAlignedRow(Activity activity, LinearLayout row, boolean equalWidths) {
        View first = null;
        int minimum = Math.round(48 * activity.getResources().getDisplayMetrics().density);
        int previousEdge = 0;
        boolean rtl = row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < row.getChildCount(); i++) {
            View item = row.getChildAt(i);
            if (item.getVisibility() != View.VISIBLE) continue;
            if (first == null) first = item;
            int start = rtl ? row.getWidth() - item.getRight() : item.getLeft();
            int end = rtl ? row.getWidth() - item.getLeft() : item.getRight();
            if (item.getHeight() < minimum || Math.abs(item.getTop() - first.getTop()) > 1
                    || Math.abs(item.getBottom() - first.getBottom()) > 1 || start < previousEdge
                    || end > row.getWidth() || (equalWidths && Math.abs(item.getWidth() - first.getWidth()) > 1))
                throw new AssertionError("Chat controls overlap, clip, or do not align in their row");
            previousEdge = end;
        }
    }

    /** Reply actions wrap instead of scrolling: each shown one is 48 dp tall, inside the row and clear of the others. */
    private void assertFlowRow(Activity activity, ViewGroup row) {
        int minimum = Math.round(48 * activity.getResources().getDisplayMetrics().density);
        List<View> shown = new ArrayList<>();
        for (int i = 0; i < row.getChildCount(); i++) {
            View item = row.getChildAt(i);
            if (item.getVisibility() != View.VISIBLE) continue;
            if (item.getHeight() < minimum || item.getLeft() < 0 || item.getRight() > row.getWidth())
                throw new AssertionError("Reply actions are under 48 dp or clipped by their row");
            for (View other : shown)
                if (item.getLeft() < other.getRight() && other.getLeft() < item.getRight()
                        && item.getTop() < other.getBottom() && other.getTop() < item.getBottom())
                    throw new AssertionError("Reply actions overlap");
            shown.add(item);
        }
    }

    /** True when a TextView reads {@code expected}, or names it as one item of a " · " list. */
    private boolean detailsMention(View root, String expected) {
        if (root instanceof TextView) {
            String text = ((TextView)root).getText().toString();
            if (text.equalsIgnoreCase(expected) || Arrays.asList(text.split(" · ")).contains(expected)) return true;
        }
        if (root instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup)root).getChildCount(); i++)
                if (detailsMention(((ViewGroup)root).getChildAt(i), expected)) return true;
        return false;
    }

    private void checkAnswerDetails(Activity activity, String expected) throws Exception {
        checkLatestReplyActions(activity);
        Class<?> chat = activity.getClass();
        Button details = (Button)routineField(chat, "latestDetails").get(activity);
        java.lang.reflect.Field review = routineField(chat, "appActionDialog");
        AtomicReference<Boolean> clicked = new AtomicReference<>(false);
        runOnMainSync(() -> clicked.set(details.isShown() && details.performClick()));
        if (!clicked.get()) throw new AssertionError("Finished reply is missing Answer details");
        AlertDialog dialog = awaitAppDialog(activity, review);
        AtomicReference<Boolean> matched = new AtomicReference<>(false);
        try {
            runOnMainSync(() -> matched.set(detailsMention(dialog.getWindow().getDecorView(), expected)));
        } finally { runOnMainSync(dialog::dismiss); }
        if (!matched.get()) throw new AssertionError("Answer details did not identify " + expected);
    }

    private void checkReplyRetry(Activity activity, View root) throws Exception {
        Class<?> chat = activity.getClass();
        Button retry = (Button)routineField(chat, "retryReply").get(activity);
        LinearLayout earlier = (LinearLayout)routineField(chat, "earlierTurns").get(activity);
        EditText draft = find(root, EditText.class, null);
        java.lang.reflect.Field staged = routineField(chat, "attachment");
        Class<?> media = staged.getType();
        java.lang.reflect.Method attach = chat.getDeclaredMethod("setAttachment", media);
        java.lang.reflect.Method textAttachment = media.getDeclaredMethod("text", String.class, String.class);
        attach.setAccessible(true);
        textAttachment.setAccessible(true);
        Object fixture = textAttachment.invoke(null, "A pending attachment stays out of retry.", "Pending fixture");
        String first = findResponse(root).getText().toString();
        String id = (String)routineField(chat, "conversationId").get(activity);
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        Class<?> saved = chat.getClassLoader().loadClass("org.aevora.pocket.ChatHistory");
        java.lang.reflect.Constructor<?> open = saved.getDeclaredConstructor(Context.class);
        java.lang.reflect.Method turns = saved.getDeclaredMethod("turns", String.class);
        java.lang.reflect.Method delete = saved.getDeclaredMethod("deleteConversation", String.class);
        for (java.lang.reflect.AccessibleObject member : new java.lang.reflect.AccessibleObject[]{open, turns, delete})
            member.setAccessible(true);
        try (AutoCloseable database = (AutoCloseable)open.newInstance(activity)) {
            try {
                // The standard suite generated the first answer with history off. Save the second only.
                prefs.edit().putBoolean("saveHistory", true).commit();
                runOnMainSync(() -> {
                    if (!retry.isShown() || !retry.isEnabled())
                        throw new AssertionError("An ordinary finished answer did not offer Try again");
                    draft.setText("A pending draft stays put.");
                    invokeFixture(attach, activity, fixture);
                    retry.performClick();
                    if (retry.isShown() || find(earlier, TextView.class, first) == null
                            || !"A pending draft stays put.".contentEquals(draft.getText())
                            || stagedAttachment(staged, activity) != fixture)
                        throw new AssertionError("Retry lost the previous reply or disturbed the main draft");
                });
                waitForReply(root, "Lisbon", 55_000, false);
                checkLatestReplyActions(activity);
                List<?> stored = (List<?>)turns.invoke(database, id);
                if (stored.size() != 1 || !routineField(stored.get(0).getClass(), "retryable").getBoolean(stored.get(0)))
                    throw new AssertionError("The second local answer was not saved with explicit retry provenance");
            } finally {
                prefs.edit().putBoolean("saveHistory", false).commit();
                delete.invoke(database, id);
                runOnMainSync(() -> {
                    invokeFixture(attach, activity, (Object)null);
                    draft.setText("");
                });
            }
        }
    }

    private void checkInterruptedReply(Activity activity, View root) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method stream = chat.getDeclaredMethod("showStreamedReply", int.class, String.class);
        java.lang.reflect.Method fail = chat.getDeclaredMethod("failVoice", String.class);
        java.lang.reflect.Method restart = chat.getDeclaredMethod("newConversation");
        stream.setAccessible(true);
        fail.setAccessible(true);
        restart.setAccessible(true);
        java.util.concurrent.atomic.AtomicInteger generation = (java.util.concurrent.atomic.AtomicInteger)
            routineField(chat, "generation").get(activity);
        TextView reply = findResponse(root);
        TextView status = (TextView) routineField(chat, "composerStatusText").get(activity);
        Button stop = find(root, Button.class, "Stop");
        runOnMainSync(() -> {
            try {
                int ticket = generation.get();
                invokeFixture(stream, activity, ticket, "An unfinished reply");
                if (!"Writing reply".contentEquals(status.getText()) || !stop.performClick())
                    throw new AssertionError("The stream did not expose its writing and Stop state");
                invokeFixture(stream, activity, ticket, "Late text from a stopped stream");
                if (!"An unfinished reply\n\nReply stopped before it finished.".contentEquals(reply.getText()))
                    throw new AssertionError("Stop discarded the partial reply or allowed stale text");
                invokeFixture(stream, activity, generation.get(), "A second unfinished reply");
                invokeFixture(fail, activity, "Local inference failed.");
                if (!"A second unfinished reply\n\nReply failed before it finished. Local inference failed."
                        .contentEquals(reply.getText()))
                    throw new AssertionError("Failure discarded the partial reply or hid the reason");
            } finally { invokeFixture(restart, activity); }
        });
    }

    private void checkTranscriptReading(Activity activity, View root) throws Exception {
        ScrollView scroll = (ScrollView)routineField(activity.getClass(), "conversation").get(activity);
        TextView reply = findResponse(root);
        Button latest = find(root, Button.class, "Latest reply");
        java.lang.reflect.Method update = activity.getClass().getDeclaredMethod("updateReply", String.class);
        update.setAccessible(true);
        String original = reply.getText().toString();
        String paragraph = "The list is long enough to scroll. Use a calliper to check the outside width.\n";
        String first = String.join("", java.util.Collections.nCopies(60, paragraph));
        java.util.concurrent.atomic.AtomicInteger readingPosition = new java.util.concurrent.atomic.AtomicInteger();
        try {
            runOnMainSync(() -> invokeFixture(update, activity, first));
            awaitTranscriptLayout(scroll);
            runOnMainSync(() -> {
                if (latest == null || latest.getVisibility() != View.GONE || scroll.getScrollY() <= 0
                        || scroll.canScrollVertically(1))
                    throw new AssertionError("The long reply did not follow its latest line");
                scroll.scrollTo(0, scroll.getScrollY() / 2);
                readingPosition.set(scroll.getScrollY());
                if (latest.getVisibility() != View.VISIBLE)
                    throw new AssertionError("Reading earlier text did not expose Latest reply");
                invokeFixture(update, activity, first + first);
            });
            awaitTranscriptLayout(scroll);
            runOnMainSync(() -> {
                if (scroll.getScrollY() != readingPosition.get() || latest.getVisibility() != View.VISIBLE)
                    throw new AssertionError("A streaming update moved the reading position");
                latest.performClick();
            });
            awaitTranscriptLayout(scroll);
            runOnMainSync(() -> {
                if (scroll.canScrollVertically(1) || latest.getVisibility() != View.GONE)
                    throw new AssertionError("Latest reply did not rejoin the end");
                invokeFixture(update, activity, first + first + paragraph);
            });
            awaitTranscriptLayout(scroll);
            runOnMainSync(() -> {
                if (scroll.canScrollVertically(1) || latest.getVisibility() != View.GONE)
                    throw new AssertionError("Streaming did not resume follow mode after jumping to the end");
            });
        } finally {
            runOnMainSync(() -> invokeFixture(update, activity, original));
        }
    }

    private void awaitTranscriptLayout(View view) throws Exception {
        java.util.concurrent.CountDownLatch drawn = new java.util.concurrent.CountDownLatch(1);
        runOnMainSync(() -> view.postOnAnimation(() -> view.post(drawn::countDown)));
        if (!drawn.await(3, TimeUnit.SECONDS)) throw new AssertionError("Transcript layout timed out");
        waitForIdleSync();
    }

    private void checkReplyTypography(Activity activity, View root) throws Exception {
        TextView current = findResponse(root);
        String original = current.getText().toString();
        String sample = "## Check the shaft\n- Measure the diameter with a `calliper`.\n\n"
            + "```text\n# This stays code\nwidth = 24\n";
        String full = sample + "```\n\n### Results\n1. Record the reading.";
        java.lang.reflect.Method update = activity.getClass().getDeclaredMethod("updateReply", String.class);
        java.lang.reflect.Method append = activity.getClass().getDeclaredMethod("appendTurn", String.class, String.class);
        update.setAccessible(true);
        append.setAccessible(true);
        LinearLayout history = (LinearLayout)routineField(activity.getClass(), "earlierTurns").get(activity);
        runOnMainSync(() -> {
            int previousCount = history.getChildCount();
            try {
                invokeFixture(update, activity, sample);
                verifyReplyTypography(current, sample);
                android.text.Selection.setSelection((android.text.Spannable)current.getText(), 3, 8);
                invokeFixture(update, activity, full);
                if (current.getSelectionStart() != 3 || current.getSelectionEnd() != 8)
                    throw new AssertionError("A growing reply lost the currently selected range");
                verifyReplyTypography(current, full);
                android.text.Spanned complete = (android.text.Spanned)current.getText();
                requireReplySpan(complete, full.indexOf("Results"), android.text.style.StyleSpan.class);

                invokeFixture(append, activity, "How do I check the shaft?", full);
                LinearLayout turn = (LinearLayout)history.getChildAt(previousCount);
                verifyReplyTypography((TextView)turn.getChildAt(1), full);
            } finally {
                if (history.getChildCount() > previousCount) history.removeViewAt(previousCount);
                invokeFixture(update, activity, original);
            }
        });
    }

    private void verifyReplyTypography(TextView view, String source) {
        if (!view.isTextSelectable() || !source.contentEquals(view.getText())
                || !(view.getText() instanceof android.text.Spanned))
            throw new AssertionError("Reply typography changed the underlying selectable text");
        android.text.Spanned styled = (android.text.Spanned)view.getText();
        requireReplySpan(styled, source.indexOf("Check the shaft"), android.text.style.StyleSpan.class);
        requireReplySpan(styled, source.indexOf("Measure the diameter"), android.text.style.LeadingMarginSpan.class);
        requireReplySpan(styled, source.indexOf("calliper"), android.text.style.TypefaceSpan.class);
        int codeHeading = source.indexOf("This stays code");
        requireReplySpan(styled, codeHeading, android.text.style.LineBackgroundSpan.class);
        requireReplySpan(styled, codeHeading, android.text.style.TypefaceSpan.class);
        if (styled.getSpans(codeHeading, codeHeading + 1, android.text.style.StyleSpan.class).length != 0)
            throw new AssertionError("A heading-like line inside code was styled as a heading");
    }

    private <T> void requireReplySpan(android.text.Spanned text, int offset, Class<T> span) {
        if (text.getSpans(offset, offset + 1, span).length == 0)
            throw new AssertionError("Expected reply style " + span.getSimpleName() + " at character " + offset);
    }

    private void checkSideMenu(Activity activity, View root) throws Exception {
        java.lang.reflect.Field menuField = routineField(activity.getClass(), "sideMenu");
        runOnMainSync(() -> find(root, Button.class, "Menu").performClick());
        waitForIdleSync();
        Dialog menu = (Dialog)menuField.get(activity);
        if (menu == null || !menu.isShowing()) throw new AssertionError("The top button did not open the menu");
        try {
            runOnMainSync(() -> {
                View pane = menu.getWindow().getDecorView();
                int displayWidth = activity.getResources().getDisplayMetrics().widthPixels;
                int[] centre = new int[2];
                pane.getLocationOnScreen(centre);
                if (pane.getWidth() < displayWidth / 2 || pane.getWidth() >= displayWidth || centre[0] != 0)
                    throw new AssertionError("Menu is not a side drawer");
                for (String item : new String[]{"New chat", "Search chats", "Chats", "Projects", "Model library", "Avatar", "Routines", "Settings"}) {
                    if (find(pane, Button.class, item) == null) throw new AssertionError("Missing menu destination: " + item);
                }
                saveLayout(activity, pane, "echo-side-menu.png");
                find(pane, Button.class, "Close menu").performClick();
                if (menu.isShowing()) throw new AssertionError("Close menu left the drawer visible");
            });
        } finally { runOnMainSync(menu::dismiss); }
        checkDraftNavigation(activity, root, menuField);
    }

    private void checkDraftNavigation(Activity activity, View root, java.lang.reflect.Field menuField) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method switchChat = chat.getDeclaredMethod("switchConversation", String.class);
        switchChat.setAccessible(true);
        java.lang.reflect.Field id = routineField(chat, "conversationId");
        String original = (String) id.get(activity);
        String fixture = java.util.UUID.randomUUID().toString();
        EditText composer = find(root, EditText.class, null);
        runOnMainSync(() -> {
            invokeFixture(switchChat, activity, fixture);
            composer.setText("Draft test\nSecond line");
            find(root, Button.class, "Menu").performClick();
            try {
                Dialog drawer = (Dialog) menuField.get(activity);
                find(drawer.getWindow().getDecorView(), Button.class, "New chat").performClick();
                if (composer.length() != 0) throw new AssertionError("New chat reused the previous draft");
                find(root, Button.class, "Menu").performClick();
                drawer = (Dialog) menuField.get(activity);
                Button draft = find(drawer.getWindow().getDecorView(), Button.class, "Draft test Second line");
                if (draft == null) throw new AssertionError("Unsent conversation was missing from the drawer");
                draft.performClick();
                if (!fixture.equals(id.get(activity)) || !"Draft test\nSecond line".contentEquals(composer.getText()))
                    throw new AssertionError("The reopened chat did not restore its own unsent text");
            } catch (IllegalAccessException error) {
                throw new AssertionError(error);
            } finally {
                composer.setText("");
                invokeFixture(switchChat, activity, original);
            }
        });
    }

    private void checkLocalInferenceFailure(Activity activity) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field model = routineField(chat, "activeModel");
        java.lang.reflect.Field storage = routineField(chat, "modelDirectory");
        Object selected = model.get(activity);
        Object previousStorage = storage.get(activity);
        File temporary = java.nio.file.Files.createTempDirectory(activity.getCacheDir().toPath(), "invalid-model-check-").toFile();
        File weights = new File(temporary, (String) routineField(model.getType(), "file").get(selected));
        java.lang.reflect.Method complete = chat.getDeclaredMethod("completeLocalText", int.class, model.getType(),
            String.class, String.class, String.class, java.util.function.Consumer.class);
        complete.setAccessible(true);
        int ticket = ((java.util.concurrent.atomic.AtomicInteger) routineField(chat, "generation").get(activity)).get();
        try {
            java.nio.file.Files.write(weights.toPath(), new byte[]{1, 2, 3});
            storage.set(activity, temporary);
            try {
                complete.invoke(activity, ticket, selected, "Fixture", "8", null, null);
                throw new AssertionError("Invalid model weights produced a reply");
            } catch (java.lang.reflect.InvocationTargetException error) {
                Throwable failure = error.getCause();
                if (!(failure instanceof IOException) || !("Qwen3.5 4B stopped before finishing. "
                        + "Try again or choose a smaller local model.").equals(failure.getMessage()))
                    throw error;
            }
        } finally {
            storage.set(activity, previousStorage);
            java.nio.file.Files.deleteIfExists(weights.toPath());
            java.nio.file.Files.delete(temporary.toPath());
        }
    }

    private void checkReasoningReply(Activity activity) throws Exception {
        Class<?> chat = activity.getClass();
        String id = (String) routineField(chat, "conversationId").get(activity);
        java.lang.reflect.Field answer = routineField(chat, "completedReply");
        SharedPreferences models = activity.getSharedPreferences("conversation-models", Context.MODE_PRIVATE);
        models.edit().putString(id, "QWEN_4B").apply();
        try {
            View root = activity.getWindow().getDecorView();
            sendPrompt(root, "Think harder: why does a bicycle chain turn the rear wheel? Explain in two short sentences.");
            AtomicReference<String> reply = new AtomicReference<>();
            long deadline = SystemClock.elapsedRealtime() + 180_000;
            while (reply.get() == null && SystemClock.elapsedRealtime() < deadline) {
                runOnMainSync(() -> {
                    try { reply.set((String) answer.get(activity)); }
                    catch (IllegalAccessException error) { throw new AssertionError(error); }
                });
                if (reply.get() == null) SystemClock.sleep(150);
            }
            String text = reply.get();
            if (text == null || !text.toLowerCase(java.util.Locale.ROOT).contains("chain")
                    || text.contains("<think>") || text.contains("<|channel>"))
                throw new AssertionError("The reasoning turn did not finish with a visible bicycle explanation");
            checkAnswerDetails(activity, "On this phone · Qwen3.5 4B");
        } finally { models.edit().remove(id).commit(); }
    }

    private void checkRunningThermalWatch(Activity activity) throws Exception {
        Class<?> type = activity.getClassLoader().loadClass("org.aevora.pocket.LocalThermalWatch");
        java.lang.reflect.Constructor<?> construct = type.getDeclaredConstructor(PowerManager.class, Runnable.class);
        java.lang.reflect.Method start = type.getDeclaredMethod("start", java.util.concurrent.Executor.class);
        java.lang.reflect.Method check = type.getDeclaredMethod("check");
        for (java.lang.reflect.AccessibleObject member : new java.lang.reflect.AccessibleObject[]{construct, start, check})
            member.setAccessible(true);
        java.util.concurrent.atomic.AtomicInteger stopped = new java.util.concurrent.atomic.AtomicInteger();
        Object watch = construct.newInstance(null, (Runnable) stopped::incrementAndGet);
        PowerManager.OnThermalStatusChangedListener events = (PowerManager.OnThermalStatusChangedListener) watch;
        try (AutoCloseable ignored = (AutoCloseable) watch) {
            start.invoke(watch, (java.util.concurrent.Executor) Runnable::run);
            events.onThermalStatusChanged(PowerManager.THERMAL_STATUS_MODERATE);
            check.invoke(watch);
            events.onThermalStatusChanged(PowerManager.THERMAL_STATUS_SEVERE);
            events.onThermalStatusChanged(PowerManager.THERMAL_STATUS_CRITICAL);
            if (stopped.get() != 1) throw new AssertionError("The thermal watcher did not stop exactly once");
            try {
                check.invoke(watch);
                throw new AssertionError("An interrupted reply could still complete");
            } catch (java.lang.reflect.InvocationTargetException error) {
                if (!(error.getCause() instanceof IOException)) throw error;
            }
        }
        Object finished = construct.newInstance(null, (Runnable) stopped::incrementAndGet);
        start.invoke(finished, (java.util.concurrent.Executor) Runnable::run);
        ((AutoCloseable) finished).close();
        ((PowerManager.OnThermalStatusChangedListener) finished).onThermalStatusChanged(PowerManager.THERMAL_STATUS_SEVERE);
        if (stopped.get() != 1) throw new AssertionError("A late thermal event acted after cleanup");
    }

    private void checkLocalInferenceTemperature(Activity activity) throws Exception {
        java.lang.reflect.Method check = activity.getClass().getDeclaredMethod("localInferenceThreads", int.class);
        check.setAccessible(true);
        if (!Integer.valueOf(4).equals(check.invoke(null, PowerManager.THERMAL_STATUS_NONE))
                || !Integer.valueOf(4).equals(check.invoke(null, PowerManager.THERMAL_STATUS_LIGHT))
                || !Integer.valueOf(2).equals(check.invoke(null, PowerManager.THERMAL_STATUS_MODERATE)))
            throw new AssertionError("Thermal status selected the wrong thread limit");
        for (int status : new int[]{PowerManager.THERMAL_STATUS_SEVERE, PowerManager.THERMAL_STATUS_CRITICAL}) {
            try {
                check.invoke(null, status);
                throw new AssertionError("Local inference accepted Android thermal state " + status);
            } catch (java.lang.reflect.InvocationTargetException error) {
                if (!(error.getCause() instanceof IOException) || !error.getCause().getMessage().contains("Let it cool"))
                    throw error;
            }
        }
    }

    private void checkReasoningModelChoice(Activity activity) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field active = routineField(chat, "activeModel");
        java.lang.reflect.Field directory = routineField(chat, "modelDirectory");
        java.lang.reflect.Method route = chat.getDeclaredMethod("chatModelFor", String.class, boolean.class);
        route.setAccessible(true);
        String id = (String) routineField(chat, "conversationId").get(activity);
        Object defaultModel = enumNamed(active.getType(), "LLAMA");
        Object reasoningModel = enumNamed(active.getType(), "QWEN_4B");
        String defaultFile = (String) routineField(active.getType(), "file").get(defaultModel);
        String reasoningFile = (String) routineField(active.getType(), "file").get(reasoningModel);
        SharedPreferences global = activity.getPreferences(Context.MODE_PRIVATE);
        SharedPreferences perChat = activity.getSharedPreferences("conversation-models", Context.MODE_PRIVATE);
        Set<String> previousEnabled = global.getStringSet("enabledModels", null);
        boolean hadAuto = global.contains("modelAuto"), previousAuto = global.getBoolean("modelAuto", false);
        String priorPin = perChat.getString(id, null);
        Object priorActive = active.get(activity), priorDirectory = directory.get(activity);
        File temporary = java.nio.file.Files.createTempDirectory(activity.getCacheDir().toPath(), "reasoning-routing-").toFile();
        File defaultWeights = new File(temporary, defaultFile), reasoningWeights = new File(temporary, reasoningFile);
        String request = "Think harder: explain the options";
        try {
            java.nio.file.Files.write(defaultWeights.toPath(), new byte[]{1});
            java.nio.file.Files.write(reasoningWeights.toPath(), new byte[]{1});
            runOnMainSync(() -> {
                try {
                    directory.set(activity, temporary);
                    active.set(activity, defaultModel);
                } catch (IllegalAccessException error) { throw new AssertionError(error); }
                global.edit().putStringSet("enabledModels", new HashSet<>(Arrays.asList("LLAMA", "QWEN_4B")))
                    .putBoolean("modelAuto", false).apply();
                perChat.edit().remove(id).apply();
                if (invokeFixture(route, activity, request, false) != reasoningModel)
                    throw new AssertionError("Think harder did not select the enabled reasoning model");
                perChat.edit().putString(id, "LLAMA").apply();
                if (invokeFixture(route, activity, request, false) != defaultModel)
                    throw new AssertionError("Think harder overrode the model pinned to the conversation");
            });
        } finally {
            runOnMainSync(() -> {
                try {
                    active.set(activity, priorActive);
                    directory.set(activity, priorDirectory);
                } catch (IllegalAccessException error) { throw new AssertionError(error); }
                SharedPreferences.Editor restore = global.edit().putStringSet("enabledModels", previousEnabled);
                if (hadAuto) restore.putBoolean("modelAuto", previousAuto); else restore.remove("modelAuto");
                restore.apply();
                perChat.edit().putString(id, priorPin).apply();
            });
            java.nio.file.Files.deleteIfExists(defaultWeights.toPath());
            java.nio.file.Files.deleteIfExists(reasoningWeights.toPath());
            java.nio.file.Files.delete(temporary.toPath());
        }
    }

    private void checkComposerModel(Activity activity, View root) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method show = chat.getDeclaredMethod("showComposerModels");
        java.lang.reflect.Method refresh = chat.getDeclaredMethod("updateModelLabel");
        java.lang.reflect.Method route = chat.getDeclaredMethod("chatModelFor", String.class, boolean.class);
        show.setAccessible(true);
        refresh.setAccessible(true);
        route.setAccessible(true);
        Button model = (Button)routineField(chat, "composerModel").get(activity);
        java.lang.reflect.Field id = routineField(chat, "conversationId");
        String original = (String) id.get(activity);
        String first = java.util.UUID.randomUUID().toString(), second = java.util.UUID.randomUUID().toString();
        SharedPreferences modelChoices = activity.getSharedPreferences("conversation-models", Context.MODE_PRIVATE);
        SharedPreferences defaults = activity.getPreferences(Context.MODE_PRIVATE);
        String libraryModel = defaults.getString("model", null);
        boolean libraryAuto = defaults.getBoolean("modelAuto", false);
        java.lang.reflect.Field active = routineField(chat, "activeModel");
        Object defaultModel = active.get(activity);
        if (defaultModel == null) throw new AssertionError("The composer fixture needs an active local model");
        String activeLabel = (String) routineField(active.getType(), "label").get(defaultModel);
        String initial = libraryAuto ? "Automatic" : activeLabel;
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> {
            EditText draft = find(root, EditText.class, null);
            draft.setText("Keep this draft");
            try {
                id.set(activity, first);
                for (String choice : new String[]{"Automatic", activeLabel}) {
                    AlertDialog picker = (AlertDialog)show.invoke(activity);
                    Switch row = find(picker.getWindow().getDecorView(), Switch.class, choice);
                    if (row == null) throw new AssertionError("Chat model toggle missing: " + choice);
                    row.performClick();
                    if (!choice.contentEquals(model.getText()) || !"Keep this draft".contentEquals(draft.getText()))
                        throw new AssertionError("Composer model choice or draft lost");
                }
                Object selected = invokeFixture(route, activity, "Help me debug this code", false);
                if (selected == null || !((Enum<?>) selected).name().equals(modelChoices.getString(first, "")))
                    throw new AssertionError("The chat used a different model from the composer choice");
                id.set(activity, second);
                invokeFixture(refresh, activity);
                if (!initial.contentEquals(model.getText()) || modelChoices.contains(second))
                    throw new AssertionError("New chat inherited another chat's model override");
                id.set(activity, first);
                invokeFixture(refresh, activity);
                if (!activeLabel.contentEquals(model.getText())
                        || !java.util.Objects.equals(libraryModel, defaults.getString("model", null))
                        || libraryAuto != defaults.getBoolean("modelAuto", false))
                    throw new AssertionError("Switching chats lost the saved selection or changed the library defaults");
                AlertDialog picker = (AlertDialog) show.invoke(activity);
                find(picker.getWindow().getDecorView(), Switch.class, "Use Model Library default").performClick();
                if (modelChoices.contains(first) || !initial.contentEquals(model.getText()))
                    throw new AssertionError("Model Library default did not clear the chat override");
            } catch (ReflectiveOperationException | AssertionError e) {
                error.set(e);
            } finally {
                try { id.set(activity, original); }
                catch (IllegalAccessException failure) { throw new AssertionError(failure); }
                modelChoices.edit().remove(first).remove(second).apply();
                invokeFixture(refresh, activity);
                draft.setText("");
            }
        });
        if (error.get() != null) throw new AssertionError(error.get());
    }

    private void checkComposerMedia(Activity activity, View root) throws Exception {
        Class<?> chat = activity.getClass();
        Class<?> mediaType = chat.getClassLoader().loadClass("org.aevora.pocket.MediaProjector");
        Class<?> attachmentType = chat.getClassLoader().loadClass("org.aevora.pocket.ChatAttachment");
        java.lang.reflect.Field active = routineField(chat, "activeModel");
        java.lang.reflect.Field storage = routineField(chat, "modelDirectory");
        java.lang.reflect.Field staged = routineField(chat, "attachment");
        java.lang.reflect.Method set = chat.getDeclaredMethod("setAttachment", attachmentType);
        java.lang.reflect.Method refresh = chat.getDeclaredMethod("updateModelLabel");
        set.setAccessible(true);
        refresh.setAccessible(true);
        Button send = (Button)routineField(chat, "composerSend").get(activity);
        Button live = (Button)routineField(chat, "composerLive").get(activity);
        Button mediaAction = (Button)routineField(chat, "attachmentModelAction").get(activity);
        TextView hint = (TextView)routineField(chat, "attachmentModelHint").get(activity);
        EditText draft = find(root, EditText.class, null);
        Object oldModel = active.get(activity);
        File originalDirectory = (File)storage.get(activity);
        Object projector = enumNamed(mediaType, "QWEN");
        Object model = routineField(mediaType, "model").get(projector);
        File scratch = java.nio.file.Files.createTempDirectory(activity.getCacheDir().toPath(), "echo-composer-media-").toFile();
        File weights = new File(scratch, (String)routineField(model.getClass(), "file").get(model));
        File component = new File(scratch, (String)routineField(mediaType, "file").get(projector));
        File photo = new File(scratch, "photo.jpg"), audio = new File(scratch, "audio.wav");
        java.lang.reflect.Constructor<?> attach = attachmentType.getDeclaredConstructor(String.class, String.class,
            File.class, boolean.class, boolean.class, String.class, String.class, android.graphics.Bitmap.class);
        attach.setAccessible(true);
        Object photoDraft = attach.newInstance("Photo", "", photo, false, false, "Fixture photo", "Image", null);
        Object audioDraft = attach.newInstance("Audio", "", audio, true, false, "Fixture audio", "Audio", null);
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        java.util.Map<String, ?> saved = prefs.getAll();
        SharedPreferences chatModels = activity.getSharedPreferences("conversation-models", Context.MODE_PRIVATE);
        String chatId = (String) routineField(chat, "conversationId").get(activity);
        String oldChatModel = chatModels.getString(chatId, null);
        try {
            java.nio.file.Files.write(weights.toPath(), new byte[]{1});
            storage.set(activity, scratch);
            prefs.edit().putStringSet("enabledModels", java.util.Collections.emptySet()).commit();
            runOnMainSync(() -> {
                invokeFixture(set, activity, (Object)null);
                draft.setText("");
                if (live.getVisibility() != View.VISIBLE || send.getVisibility() != View.GONE)
                    throw new AssertionError("Idle composer did not offer Voice");
                draft.setText("What is this?");
                if (live.isShown() || !send.isShown() || !send.isEnabled())
                    throw new AssertionError("Typing did not switch the primary action to Send");
                invokeFixture(set, activity, photoDraft);
                if (send.isEnabled() || !mediaAction.isShown() || !hint.getText().toString().startsWith("Add the image component"))
                    throw new AssertionError("The photo did not explain the missing component");
            });
            try (java.io.RandomAccessFile fixture = new java.io.RandomAccessFile(component, "rw")) {
                fixture.setLength(routineField(mediaType, "bytes").getLong(projector));
            }
            runOnMainSync(() -> {
                invokeFixture(refresh, activity);
                if (!"Use Qwen3.5 4B".contentEquals(mediaAction.getText()) || !mediaAction.isShown())
                    throw new AssertionError("Installed photo model was not offered for activation");
                mediaAction.performClick();
                if (!send.isEnabled() || mediaAction.isShown() || !hint.getText().toString().contains("Uses Qwen3.5 4B")
                        || !"What is this?".contentEquals(draft.getText()) || stagedAttachment(staged, activity) != photoDraft)
                    throw new AssertionError("Activating the model lost the draft or did not enable Send");
                if (!"QWEN_4B".equals(chatModels.getString(chatId, null))
                        || !java.util.Objects.equals(saved.get("model"), prefs.getString("model", null)))
                    throw new AssertionError("The attachment changed the library default instead of this chat's model");
                draft.setText("");
                if (!send.isShown() || !send.isEnabled() || live.isShown())
                    throw new AssertionError("The compatible attachment could not be sent by itself");
                invokeFixture(set, activity, audioDraft);
                if (send.isEnabled() || !mediaAction.isShown() || !hint.getText().toString().contains("audio"))
                    throw new AssertionError("An image-only model was offered for audio");
            });
        } finally {
            chatModels.edit().putString(chatId, oldChatModel).apply();
            storage.set(activity, originalDirectory);
            active.set(activity, oldModel);
            SharedPreferences.Editor restore = prefs.edit();
            for (String key : new String[]{"model", "historyModel", "enabledModels", "modelAuto"}) {
                Object value = saved.get(key);
                if (value instanceof String) restore.putString(key, (String)value);
                else if (value instanceof Boolean) restore.putBoolean(key, (Boolean)value);
                else if (value instanceof Set<?>) {
                    Set<String> entries = new HashSet<>();
                    for (Object entry : (Set<?>)value) entries.add((String)entry);
                    restore.putStringSet(key, entries);
                } else restore.remove(key);
            }
            restore.commit();
            runOnMainSync(() -> {
                invokeFixture(set, activity, (Object)null);
                draft.setText("");
                invokeFixture(refresh, activity);
            });
            for (File file : new File[]{component, weights, photo, audio, scratch}) java.nio.file.Files.deleteIfExists(file.toPath());
        }
    }

    private Object stagedAttachment(java.lang.reflect.Field field, Activity activity) {
        try { return field.get(activity); }
        catch (IllegalAccessException error) { throw new AssertionError(error); }
    }

    private void checkVoicePanel(Activity activity) throws Exception {
        java.lang.reflect.Method open = activity.getClass().getDeclaredMethod("showVoicePanel");
        java.lang.reflect.Method busy = activity.getClass().getDeclaredMethod("setBusy", String.class);
        open.setAccessible(true);
        busy.setAccessible(true);
        java.lang.reflect.Field panel = routineField(activity.getClass(), "voicePanel");
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> invokeFixture(open, activity));
        waitForIdleSync();
        runOnMainSync(() -> {
            try {
                Dialog dialog = (Dialog)panel.get(activity);
                View pane = dialog.getWindow().getDecorView();
                for (String state : new String[]{"Listening", "ECHO is working", "Speaking"}) {
                    invokeFixture(busy, activity, state);
                    String expected = "ECHO is working".equals(state) ? "Thinking" : state;
                    if (find(pane, TextView.class, expected) == null
                            || find(pane, Button.class, "Interrupt reply").isShown() != "Speaking".equals(state))
                        throw new AssertionError("Voice phase failed: " + expected);
                    if ("Speaking".equals(state) && find(pane, TextView.class, "Tap Interrupt reply to speak.") == null)
                        throw new AssertionError("Voice did not show the available way to interrupt playback");
                }
            } catch (Exception | AssertionError e) { error.set(e); }
        });
        if (error.get() != null) throw new AssertionError(error.get());
        waitForIdleSync();
        runOnMainSync(() -> {
            try {
                Dialog dialog = (Dialog)panel.get(activity);
                View pane = dialog.getWindow().getDecorView();
                Button send = find(pane, Button.class, "Send typed message");
                android.graphics.Rect visible = new android.graphics.Rect();
                if (!send.getGlobalVisibleRect(visible) || visible.height() + 2 < send.getHeight())
                    throw new AssertionError("The typed voice send button was clipped");
                Button end = find(pane, Button.class, "End conversation");
                android.widget.LinearLayout actions = (android.widget.LinearLayout)end.getParent();
                View mic = actions.getChildAt(0);
                float density = activity.getResources().getDisplayMetrics().density;
                int gap = actions.getOrientation() == android.widget.LinearLayout.VERTICAL
                    ? end.getTop() - mic.getBottom()
                    : Math.max(end.getLeft() - mic.getRight(), mic.getLeft() - end.getRight());
                if (gap < Math.round(8 * density) || Math.min(end.getHeight(), mic.getHeight()) < Math.round(48 * density))
                    throw new AssertionError("Voice controls lost their spacing or minimum touch height");
                saveLayout(activity, pane, "echo-voice.png");
                find(pane, Button.class, "End conversation").performClick();
                if (dialog.isShowing() || panel.get(activity) != null)
                    throw new AssertionError("End conversation did not close the voice panel");
            } catch (Exception | AssertionError e) { error.set(e); }
        });
        if (error.get() != null) throw new AssertionError(error.get());
    }

    private void checkTypedVoiceTurn(Activity activity, View root) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field mode = routineField(chat, "voiceMode"), session = routineField(chat, "voiceSession");
        java.lang.reflect.Field recogniser = routineField(chat, "recogniser"), muted = routineField(chat, "voiceMuted");
        java.lang.reflect.Field offline = routineField(chat, "offlineVoice"), panel = routineField(chat, "voicePanel");
        java.lang.reflect.Field id = routineField(chat, "conversationId"), liveAnswer = routineField(chat, "liveReply");
        java.lang.reflect.Field partial = routineField(chat, "voicePartial"), earlierTurns = routineField(chat, "earlierVoiceTurns");
        java.lang.reflect.Method open = chat.getDeclaredMethod("showVoicePanel");
        java.lang.reflect.Method busy = chat.getDeclaredMethod("setBusy", String.class);
        java.lang.reflect.Method listen = chat.getDeclaredMethod("listen", int.class);
        java.lang.reflect.Method close = chat.getDeclaredMethod("leaveVoiceConversation");
        java.lang.reflect.Method next = chat.getDeclaredMethod("showVoiceTurn", String.class);
        for (java.lang.reflect.Method method : new java.lang.reflect.Method[]{open, busy, listen, close, next})
            method.setAccessible(true);
        Class<?> callbacks = Class.forName(chat.getName() + "$VoiceRecognition", false, chat.getClassLoader());
        java.lang.reflect.Constructor<?> callback = callbacks.getDeclaredConstructor(chat, int.class, android.speech.SpeechRecognizer.class);
        callback.setAccessible(true);
        boolean voiceBefore = offline.getBoolean(activity);
        Object conversation = id.get(activity);
        EditText chatDraft = find(root, EditText.class, null);
        String written = "What is the capital of Portugal? Reply with the city name.";
        try {
            runOnMainSync(() -> {
                try {
                    mode.set(activity, enumNamed(mode.getType(), "CONVERSATION"));
                    offline.setBoolean(activity, false);
                    chatDraft.setText("Unsent chat draft");
                    invokeFixture(open, activity);
                    Dialog shown = (Dialog)panel.get(activity);
                    View pane = shown.getWindow().getDecorView();
                    android.speech.SpeechRecognizer source = android.speech.SpeechRecognizer.createOnDeviceSpeechRecognizer(activity);
                    recogniser.set(activity, source);
                    int activeSession = session.getInt(activity);
                    android.speech.RecognitionListener stale =
                        (android.speech.RecognitionListener)callback.newInstance(activity, activeSession, source);
                    invokeFixture(busy, activity, "Listening");
                    Bundle provisional = new Bundle();
                    provisional.putStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION,
                        new ArrayList<>(java.util.Collections.singletonList("Provisional voice words")));
                    stale.onPartialResults(provisional);
                    TextView caption = (TextView)partial.get(activity);
                    if (!caption.isShown() || !"Hearing · Provisional voice words".contentEquals(caption.getText()))
                        throw new AssertionError("Current partial recognition did not appear in the voice transcript");
                    find(pane, Button.class, "Hide transcript").performClick();
                    if (caption.isShown() || !find(pane, Button.class, "Mute mic").isShown())
                        throw new AssertionError("Hiding the transcript also hid voice controls");
                    find(pane, Button.class, "Show transcript").performClick();
                    find(pane, Button.class, "Mute mic").performClick();
                    stale.onPartialResults(provisional);
                    stale.onError(android.speech.SpeechRecognizer.ERROR_AUDIO);
                    invokeFixture(listen, activity, activeSession);
                    if (!shown.isShowing() || recogniser.get(activity) != null || !muted.getBoolean(activity)
                            || find(pane, TextView.class, "Microphone muted") == null || caption.length() != 0)
                        throw new AssertionError("A muted session reopened the microphone or handled a stale callback");
                    EditText typed = find(pane, EditText.class, null);
                    Button send = find(pane, Button.class, "Send typed message");
                    typed.setText("/cloud Keep this draft local");
                    send.performClick();
                    if (typed.getError() == null || typed.length() == 0)
                        throw new AssertionError("Typed voice opened a cloud route or discarded its draft");
                    typed.setText(written);
                    send.performClick();
                    if (typed.length() != 0 || find(pane, TextView.class, written) == null
                            || !conversation.equals(id.get(activity)) || !"Unsent chat draft".contentEquals(chatDraft.getText()))
                        throw new AssertionError("The typed turn left the session or altered the normal composer");
                } catch (ReflectiveOperationException failure) {
                    throw new AssertionError(failure);
                }
            });
            waitForReply(root, "Lisbon", 45_000, false);
            runOnMainSync(() -> {
                try {
                    Dialog shown = (Dialog)panel.get(activity);
                    TextView answer = (TextView)liveAnswer.get(activity);
                    if (shown == null || !shown.isShowing() || !answer.getText().toString().contains("Lisbon")
                            || recogniser.get(activity) != null || !muted.getBoolean(activity))
                        throw new AssertionError("The typed answer changed voice sessions or restarted the microphone");
                    invokeFixture(next, activity, "Another question");
                    View earlier = (View)earlierTurns.get(activity);
                    if (find(earlier, TextView.class, written) == null)
                        throw new AssertionError("The next voice turn discarded the earlier transcript");
                } catch (ReflectiveOperationException failure) {
                    throw new AssertionError(failure);
                }
            });
        } finally {
            runOnMainSync(() -> {
                try { offline.setBoolean(activity, voiceBefore); }
                catch (IllegalAccessException failure) { throw new AssertionError(failure); }
                invokeFixture(close, activity);
                chatDraft.setText("");
            });
        }
    }

    private void checkOptions(Activity activity, boolean showPet) throws ReflectiveOperationException {
        java.lang.reflect.Method open = activity.getClass().getDeclaredMethod("showOptions");
        open.setAccessible(true);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicReference<Dialog> shown = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                Dialog dialog = (Dialog)open.invoke(activity);
                shown.set(dialog);
                View root = dialog.getWindow().getDecorView();
                for (String name : new String[]{"Add ECHO Talk tile", "Start conversation", "Listen in background", "Choose avatar", "Model settings", "Appearance", "Memory"}) {
                    if (find(root, Button.class, name) == null) throw new AssertionError("Missing option: " + name);
                }
                if (showPet) find(root, Button.class, "Show floating avatar").performClick();
            } catch (ReflectiveOperationException | AssertionError error) {
                failure.set(error);
            }
        });
        try {
            if (failure.get() != null) throw new AssertionError(failure.get());
            if (!showPet) {
                waitForIdleSync();
                runOnMainSync(() -> saveLayout(activity, shown.get().getWindow().getDecorView(), "echo-options.png"));
            }
        } finally {
            if (shown.get() != null) runOnMainSync(() -> shown.get().dismiss());
        }
    }

    private void checkScreenshotPreference(Activity activity) throws ReflectiveOperationException {
        java.lang.reflect.Method open = activity.getClass().getDeclaredMethod("showOptions");
        java.lang.reflect.Method key = activity.getClass().getDeclaredMethod("showBackupKey");
        java.lang.reflect.Field action = activity.getClass().getDeclaredField("appActionDialog");
        open.setAccessible(true);
        key.setAccessible(true);
        action.setAccessible(true);
        SharedPreferences preferences = activity.getPreferences(Context.MODE_PRIVATE);
        String name = "allowScreenshots";
        boolean saved = preferences.getBoolean(name, true), existed = preferences.contains(name);
        runOnMainSync(() -> {
            Dialog settings = (Dialog)invokeFixture(open, activity);
            Switch toggle = find(settings.getWindow().getDecorView(), Switch.class, "Allow screenshots of ECHO");
            try {
                if (toggle == null) throw new AssertionError("Settings omitted screenshot preferences");
                toggle.setChecked(!saved);
                toggle.setChecked(false);
                assertCaptureProtection(activity.getWindow(), true);
                assertCaptureProtection(settings.getWindow(), true);
                toggle.setChecked(true);
                assertCaptureProtection(activity.getWindow(), false);
                assertCaptureProtection(settings.getWindow(), false);
                invokeFixture(key, activity);
                Dialog recovery = (Dialog)action.get(activity);
                if (recovery == null) throw new AssertionError("Recovery-key review did not open");
                try { assertCaptureProtection(recovery.getWindow(), true); }
                finally { recovery.dismiss(); }
            } catch (IllegalAccessException error) {
                throw new AssertionError(error);
            } finally {
                if (toggle != null) toggle.setChecked(saved);
                if (!existed) preferences.edit().remove(name).commit();
                settings.dismiss();
            }
        });
    }

    private static void assertCaptureProtection(Window window, boolean expected) {
        boolean secure = (window.getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0;
        if (secure != expected) throw new AssertionError("Incorrect screenshot protection for the active window");
    }

    private static void dispatchDialogBack(Dialog dialog) {
        dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK));
        dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK));
    }

    private void checkSettingsBack(Activity activity, Bundle result) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method open = chat.getDeclaredMethod("showOptions");
        java.lang.reflect.Method memoryPage = chat.getDeclaredMethod("showMemory");
        open.setAccessible(true);
        memoryPage.setAccessible(true);
        java.lang.reflect.Method voicePicker = chat.getDeclaredMethod("showOfflineVoicePicker");
        voicePicker.setAccessible(true);
        java.lang.reflect.Field document = routineField(chat, "documentLibrary");
        java.lang.reflect.Field briefing = routineField(chat, "briefing");
        AtomicReference<Dialog> settings = new AtomicReference<>(), memory = new AtomicReference<>();
        try {
            runOnMainSync(() -> {
                settings.set((Dialog)invokeFixture(open, activity));
                if (find(settings.get().getWindow().getDecorView(), Button.class, "Screen reading") == null)
                    throw new AssertionError("Screen reading was missing from Settings");
                View root = settings.get().getWindow().getDecorView();
                if (find(root, Button.class, "Offline speaking voice") == null)
                    throw new AssertionError("Offline speaking voice was missing from Settings");
                android.content.SharedPreferences prefs = activity.getPreferences(0);
                String originalVoice = prefs.getString("offlineVoiceName", "");
                AlertDialog voices = (AlertDialog)invokeFixture(voicePicker, activity);
                try {
                    ListView choices = voices.getListView();
                    if (choices != null && (!"Automatic · device language".equals(choices.getItemAtPosition(0))
                            || choices.getCount() < 2)) {
                        throw new AssertionError("Offline voices must include Automatic and an installed choice");
                    }
                    if (choices == null && !"Close".contentEquals(voices.getButton(DialogInterface.BUTTON_POSITIVE).getText()))
                        throw new AssertionError("Unavailable offline voices need a dismissible explanation");
                    result.putString("offlineVoicePicker", choices == null ? "Unavailable voices state shown"
                        : "Automatic and " + (choices.getCount() - 1) + " installed offline choices shown");
                } finally {
                    voices.dismiss();
                }
                if (!originalVoice.equals(prefs.getString("offlineVoiceName", "")))
                    throw new AssertionError("Dismissing the voice picker changed the preference");
            });
            checkRecognitionLanguagePicker(activity, settings.get(), result);
            runOnMainSync(() -> {
                memory.set((Dialog)invokeFixture(memoryPage, activity));
                find(memory.get().getWindow().getDecorView(), Button.class, "Documents").performClick();
            });
            waitForIdleSync();
            Dialog docs = (Dialog)document.get(activity);
            if (docs == null || !docs.isShowing() || !memory.get().isShowing() || !settings.get().isShowing())
                throw new AssertionError("Opening Memory documents replaced its parent pages");
            runOnMainSync(() -> dispatchDialogBack(docs));
            waitForIdleSync();
            if (docs.isShowing() || !memory.get().isShowing() || !settings.get().isShowing())
                throw new AssertionError("Android Back must return from Documents to Memory");
            runOnMainSync(() -> find(memory.get().getWindow().getDecorView(), Button.class, "Back from Memory").performClick());
            waitForIdleSync();
            if (memory.get().isShowing() || !settings.get().isShowing())
                throw new AssertionError("The Memory back button must return to Settings");
            runOnMainSync(() -> find(settings.get().getWindow().getDecorView(), Button.class, "Daily briefing").performClick());
            waitForIdleSync();
            Dialog day = (Dialog)briefing.get(activity);
            if (day == null || !day.isShowing()) throw new AssertionError("Daily briefing is unavailable in Settings");
            runOnMainSync(() -> checkBriefingButtonSpacing(activity, day));
            checkCalendarBriefingReview(activity, day);
            runOnMainSync(() -> dispatchDialogBack(day));
            waitForIdleSync();
            if (day.isShowing() || !settings.get().isShowing())
                throw new AssertionError("Android Back must return from the Briefing to Settings");
        } finally {
            Dialog docs = (Dialog)document.get(activity), day = (Dialog)briefing.get(activity);
            runOnMainSync(() -> {
                if (day != null) day.dismiss();
                if (docs != null) docs.dismiss();
                if (memory.get() != null) memory.get().dismiss();
                if (settings.get() != null) settings.get().dismiss();
            });
        }
    }

    private void checkRecognitionLanguagePicker(Activity activity, Dialog settings, Bundle result) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method request = chat.getDeclaredMethod("recognitionRequest", String.class, boolean.class);
        request.setAccessible(true);
        Intent explicit = (Intent)request.invoke(null, "pt-PT", true);
        Intent automatic = (Intent)request.invoke(null, "", false);
        if (!"pt-PT".equals(explicit.getStringExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE))
                || !explicit.getBooleanExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                || automatic.hasExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE))
            throw new AssertionError("Recognition request did not preserve the language or caption mode");
        java.lang.reflect.Field pickerField = routineField(chat, "recognitionLanguageDialog");
        SharedPreferences prefs = activity.getPreferences(0);
        String previous = prefs.getString("offlineRecognitionLanguage", "");
        runOnMainSync(() -> {
            Button button = find(settings.getWindow().getDecorView(), Button.class, "Offline recognition language");
            if (button == null) throw new AssertionError("Offline recognition language was missing from Settings");
            button.performClick();
        });
        try {
            long deadline = SystemClock.elapsedRealtime() + 7000;
            while (SystemClock.elapsedRealtime() < deadline) {
                waitForIdleSync();
                AlertDialog choices = (AlertDialog)pickerField.get(activity);
                if (choices != null) {
                    AtomicReference<String> outcome = new AtomicReference<>();
                    runOnMainSync(() -> {
                        if (!choices.isShowing() || choices.getButton(DialogInterface.BUTTON_POSITIVE) == null) return;
                        ListView list = choices.getListView();
                        if (list != null && (!"Automatic · Android recogniser".equals(list.getItemAtPosition(0))
                                || list.getCount() < 2)) {
                            throw new AssertionError("Recognition languages omitted Automatic or installed choices");
                        }
                        outcome.set(list == null ? "Automatic fallback for unavailable languages"
                            : "Automatic and " + (list.getCount() - 1) + " installed languages");
                        choices.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
                    });
                    if (outcome.get() != null) {
                        if (!previous.equals(prefs.getString("offlineRecognitionLanguage", "")))
                            throw new AssertionError("Cancelling changed the recognition language");
                        result.putString("recognitionLanguage", outcome.get());
                        return;
                    }
                }
                SystemClock.sleep(80);
            }
            throw new AssertionError("Recognition language support did not finish loading");
        } finally {
            AlertDialog remaining = (AlertDialog)pickerField.get(activity);
            if (remaining != null) runOnMainSync(remaining::dismiss);
        }
    }

    private void checkCalendarBriefingReview(Activity activity, Dialog day) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field policy = routineField(chat, "guardianSettings"), review = routineField(chat, "appActionDialog");
        Object previous = policy.get(activity);
        String fixture = "echo.briefing.calendar." + java.util.UUID.randomUUID();
        Object rules = isolatedGuardian(activity, fixture);
        View pane = day.getWindow().getDecorView();
        Button show = find(pane, Button.class, "Show calendar events");
        boolean allowed = activity.checkSelfPermission(android.Manifest.permission.READ_CALENDAR)
            == android.content.pm.PackageManager.PERMISSION_GRANTED;
        try {
            policy.set(activity, rules);
            applyFixtureRule(activity, rules, "READ_CALENDAR", "BLOCK");
            runOnMainSync(() -> {
                show.performClick();
                if (find(pane, TextView.class, "Calendar reading is blocked in Guardian.") == null)
                    throw new AssertionError("Calendar briefing ignored Guardian Block");
            });
            waitForIdleSync();
            if (review.get(activity) != null) throw new AssertionError("A blocked read still prompted for Calendar access");
            applyFixtureRule(activity, rules, "READ_CALENDAR", "ASK_FIRST");
            runOnMainSync(show::performClick);
            AlertDialog pending = awaitAppDialog(activity, review);
            runOnMainSync(() -> {
                String expected = allowed ? "Read calendar for this day?" : "Calendar access";
                if (find(pending.getWindow().getDecorView(), TextView.class, expected) == null)
                    throw new AssertionError("Calendar briefing did not show the correct review");
                pending.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
            });
        } finally {
            AlertDialog remaining = (AlertDialog)review.get(activity);
            if (remaining != null) runOnMainSync(remaining::dismiss);
            policy.set(activity, previous);
            activity.deleteSharedPreferences(fixture);
            activity.deleteDatabase(fixture + ".activity.db");
        }
    }

    private void checkBriefingButtonSpacing(Activity activity, Dialog day) {
        View pane = day.getWindow().getDecorView();
        Button morning = null, evening = null;
        List<View> buttons = pane.getTouchables();
        for (View view : buttons) {
            if (!(view instanceof Button)) continue;
            Button button = (Button)view;
            String label = button.getText().toString();
            if (label.startsWith("Morning · ")) morning = button;
            if (label.startsWith("Evening · ")) evening = button;
        }
        float density = activity.getResources().getDisplayMetrics().density;
        if (morning == null || evening == null || evening.getTop() - morning.getBottom() < Math.round(8 * density)
                || Math.min(morning.getHeight(), evening.getHeight()) < Math.round(48 * density))
            throw new AssertionError("Daily briefing notification buttons are crowded");
    }

    private void checkDefaultAssistant(Activity activity, View root) throws Exception {
        Intent assist = new Intent(Intent.ACTION_ASSIST).addCategory(Intent.CATEGORY_DEFAULT).setPackage(activity.getPackageName());
        android.content.pm.ResolveInfo target = activity.getPackageManager().resolveActivity(assist,
            android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
        if (target == null || !activity.getClass().getName().equals(target.activityInfo.name))
            throw new AssertionError("Android did not resolve ECHO's assistant activity");
        android.app.role.RoleManager roles = activity.getSystemService(android.app.role.RoleManager.class);
        String role = android.app.role.RoleManager.ROLE_ASSISTANT;
        boolean held = roles != null && roles.isRoleHeld(role);
        Intent expected = roles != null && roles.isRoleAvailable(role) && !held ? roles.createRequestRoleIntent(role) : null;
        AtomicReference<Intent> launched = new AtomicReference<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                String action = intent.getAction();
                if (expected != null ? expected.filterEquals(intent)
                        : android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS.equals(action)
                            || android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS.equals(action)) {
                    launched.set(new Intent(intent));
                    return new ActivityResult(Activity.RESULT_CANCELED, null);
                }
                return null;
            }
        };
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field review = routineField(chat, "appActionDialog"), session = routineField(chat, "voiceSession");
        java.lang.reflect.Field settings = routineField(chat, "settingsPage");
        java.lang.reflect.Field recogniser = routineField(chat, "recogniser"), conversation = routineField(chat, "conversationId");
        java.lang.reflect.Method open = chat.getDeclaredMethod("showOptions"), warm = chat.getDeclaredMethod("onNewIntent", Intent.class);
        open.setAccessible(true);
        warm.setAccessible(true);
        Object chatId = conversation.get(activity);
        int voiceEpoch = session.getInt(activity);
        Intent original = activity.getIntent();
        EditText draft = find(root, EditText.class, null);
        addMonitor(monitor);
        try {
            runOnMainSync(() -> {
                draft.setText("Keep this chat draft");
                Intent sample = new Intent(assist).putExtra(Intent.EXTRA_TEXT, "External assist context fixture");
                invokeFixture(warm, activity, sample);
                if (!Intent.ACTION_ASSIST.equals(activity.getIntent().getAction()) || activity.getIntent().getExtras() != null
                        || !"Keep this chat draft".contentEquals(draft.getText()))
                    throw new AssertionError("Assist accepted foreign context or altered the draft");
                Dialog options = (Dialog)invokeFixture(open, activity);
                find(options.getWindow().getDecorView(), Button.class, "Default digital assistant").performClick();
            });
            AlertDialog confirm = awaitAppDialog(activity, review);
            runOnMainSync(() -> confirm.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForIdleSync();
            if (launched.get() == null || (roles != null && roles.isRoleHeld(role) != held)
                    || session.getInt(activity) != voiceEpoch || recogniser.get(activity) != null
                    || !chatId.equals(conversation.get(activity)))
                throw new AssertionError("Assistant request changed roles, switched chats or opened the mic without approval");
        } finally {
            removeMonitor(monitor);
            Dialog opened = (Dialog)settings.get(activity);
            runOnMainSync(() -> {
                if (opened != null) opened.dismiss();
                activity.setIntent(original);
                draft.setText("");
            });
        }
    }

    private void checkNotificationDigest(Activity activity) throws Exception {
        Class<?> chat = activity.getClass();
        Class<?> feed = chat.getClassLoader().loadClass("org.aevora.pocket.guardian.NotificationDigest");
        ComponentName component = new ComponentName(activity, feed);
        android.content.pm.ServiceInfo details = activity.getPackageManager().getServiceInfo(component, 0);
        if (!details.exported || !"android.permission.BIND_NOTIFICATION_LISTENER_SERVICE".equals(details.permission))
            throw new AssertionError("Notification listener is missing its Android binder gate");
        java.lang.reflect.Method describe = feed.getDeclaredMethod("describe", String.class, String.class,
            Notification.class, int.class, long.class);
        describe.setAccessible(true);
        java.lang.reflect.Method excerpt = feed.getDeclaredMethod("replyExcerpt", Notification.class);
        excerpt.setAccessible(true);
        for (String[] group : new String[][]{{Notification.CATEGORY_CALL, "URGENT"},
                                             {Notification.CATEGORY_MESSAGE, "REPLY_NEEDED"},
                                             {Notification.CATEGORY_EVENT, "FYI"},
                                             {Notification.CATEGORY_PROMO, "NOISE"}}) {
            Notification valid = new Notification.Builder(activity, "fixture")
                .setCategory(group[0]).setContentTitle("Workshop update").setContentText("Private body remains hidden.").build();
            Object entry = describe.invoke(null, "example.workshop", "Workshop", valid,
                NotificationManager.IMPORTANCE_DEFAULT, System.currentTimeMillis());
            if (entry == null || !group[1].equals(((Enum<?>)entry.getClass().getField("group").get(entry)).name())
                    || !"Workshop update".equals(entry.getClass().getField("title").get(entry)))
                throw new AssertionError("Notification metadata was not classified correctly");
            Object draftSource = excerpt.invoke(null, valid);
            if (Notification.CATEGORY_MESSAGE.equals(group[0]) ? !"Private body remains hidden.".equals(draftSource) : draftSource != null)
                throw new AssertionError("Draft input was not limited to replyable alerts");
            if (describe.invoke(null, "example.bank", "Bank", valid, NotificationManager.IMPORTANCE_DEFAULT, 1L) != null)
                throw new AssertionError("Sensitive app appeared in the digest");
            valid.visibility = Notification.VISIBILITY_SECRET;
            if (describe.invoke(null, "example.workshop", "Workshop", valid, NotificationManager.IMPORTANCE_DEFAULT, 1L) != null)
                throw new AssertionError("Android-secret notification appeared in the digest");
        }
        Notification credential = new Notification.Builder(activity, "fixture")
            .setCategory(Notification.CATEGORY_MESSAGE).setContentTitle("Account update")
            .setContentText("Your one-time code is 246810").build();
        if (describe.invoke(null, "example.workshop", "Workshop", credential, NotificationManager.IMPORTANCE_HIGH, 1L) != null)
            throw new AssertionError("A notification containing a credential appeared in the digest");
        if (excerpt.invoke(null, credential) != null)
            throw new AssertionError("A credential reached the notification draft input");

        NotificationManager manager = activity.getSystemService(NotificationManager.class);
        boolean permission = manager.isNotificationListenerAccessGranted(component);
        String fixture = "echo.notifications.device." + java.util.UUID.randomUUID();
        Object policy = isolatedGuardian(activity, fixture);
        java.lang.reflect.Field settings = routineField(chat, "guardianSettings"), review = routineField(chat, "appActionDialog");
        java.lang.reflect.Method request = chat.getDeclaredMethod("requestNotificationDigest");
        request.setAccessible(true);
        Object original = settings.get(activity);
        AtomicReference<Intent> launched = new AtomicReference<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS.equals(intent.getAction())) return null;
                launched.set(new Intent(intent));
                return new ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        addMonitor(monitor);
        try {
            settings.set(activity, policy);
            applyFixtureRule(activity, policy, "READ_NOTIFICATIONS", "BLOCK");
            runOnMainSync(() -> invokeFixture(request, activity));
            AlertDialog blocked = awaitAppDialog(activity, review);
            runOnMainSync(() -> {
                if (find(blocked.getWindow().getDecorView(), TextView.class, "Notifications blocked") == null)
                    throw new AssertionError("Guardian Block did not stop access before Android settings");
                blocked.dismiss();
            });
            applyFixtureRule(activity, policy, "READ_NOTIFICATIONS", "ASK_FIRST");
            runOnMainSync(() -> invokeFixture(request, activity));
            AlertDialog allowed = awaitAppDialog(activity, review);
            runOnMainSync(() -> allowed.getButton(permission ? DialogInterface.BUTTON_NEGATIVE
                : DialogInterface.BUTTON_POSITIVE).performClick());
            waitForIdleSync();
            if (!permission && launched.get() == null)
                throw new AssertionError("Digest did not open Android's notification access settings");
            if (manager.isNotificationListenerAccessGranted(component) != permission)
                throw new AssertionError("Digest changed notification access without Android approval");
        } finally {
            removeMonitor(monitor);
            settings.set(activity, original);
            activity.deleteSharedPreferences(fixture);
            activity.deleteDatabase(fixture + ".activity.db");
        }
    }

    private void checkTalkTile(Activity activity) throws Exception {
        String serviceName = "org.aevora.pocket.TalkTile";
        android.content.pm.PackageManager packages = activity.getPackageManager();
        android.content.ComponentName component = new android.content.ComponentName(activity.getPackageName(), serviceName);
        android.content.pm.ServiceInfo info = packages.getServiceInfo(component, 0);
        if (!info.exported || !"android.permission.BIND_QUICK_SETTINGS_TILE".equals(info.permission)
                || !"ECHO Talk".contentEquals(info.loadLabel(packages)) || info.getIconResource() == 0)
            throw new AssertionError("Android does not have a protected ECHO Talk tile with an icon");
        Intent discover = new Intent("android.service.quicksettings.action.QS_TILE").setPackage(activity.getPackageName());
        if (packages.queryIntentServices(discover, 0).stream().noneMatch(match -> serviceName.equals(match.serviceInfo.name)))
            throw new AssertionError("System tile action did not resolve to ECHO");

        Class<?> launch = activity.getClassLoader().loadClass("org.aevora.pocket.TalkLaunch");
        java.lang.reflect.Method issue = launch.getDeclaredMethod("issue", Context.class, long.class);
        java.lang.reflect.Method consume = launch.getDeclaredMethod("consume", Intent.class, long.class);
        issue.setAccessible(true);
        consume.setAccessible(true);
        long now = SystemClock.elapsedRealtime();
        Intent valid = (Intent)issue.invoke(null, activity, now);
        if (!activity.getComponentName().equals(valid.getComponent()))
            throw new AssertionError("Voice launch is not bound to the ECHO chat");
        Intent spoofed = new Intent(valid).setData(android.net.Uri.parse("aevora-echo-talk:forged"));
        if ((Long)consume.invoke(null, spoofed, now) != 0
                || (Long)consume.invoke(null, valid, now + 1) <= now
                || (Long)consume.invoke(null, valid, now + 2) != 0)
            throw new AssertionError("Voice launch was forgeable or reusable");
        Intent old = (Intent)issue.invoke(null, activity, now);
        Intent newest = (Intent)issue.invoke(null, activity, now + 1);
        if ((Long)consume.invoke(null, old, now + 2) != 0
                || (Long)consume.invoke(null, newest, now + 60_000) != 0)
            throw new AssertionError("Voice launch accepted an expired or replaced tile tap");
    }

    private void checkHomeWidget(Activity activity) throws Exception {
        android.appwidget.AppWidgetManager widgets = activity.getSystemService(android.appwidget.AppWidgetManager.class);
        String packageName = activity.getPackageName();
        ComponentName provider = new ComponentName(packageName, packageName + ".EchoWidget");
        ComponentName talkAlias = new ComponentName(packageName, packageName + ".WidgetTalk");
        android.appwidget.AppWidgetProviderInfo widget = widgets.getInstalledProvidersForPackage(packageName, android.os.Process.myUserHandle())
            .stream().filter(candidate -> provider.equals(candidate.provider)).findFirst()
            .orElseThrow(() -> new AssertionError("Android did not discover the ECHO widget"));
        if (widget.initialLayout == 0 || widget.previewLayout == 0 || widget.updatePeriodMillis != 0
                || widget.widgetCategory != android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN)
            throw new AssertionError("Launcher metadata allows updates or other surfaces");
        android.content.pm.ActivityInfo alias = activity.getPackageManager().getActivityInfo(talkAlias, 0);
        if (alias.exported || !activity.getClass().getName().equals(alias.targetActivity))
            throw new AssertionError("Widget voice launch must target a private alias of chat");
        Class<?> widgetClass = activity.getClassLoader().loadClass(provider.getClassName());
        java.lang.reflect.Method render = widgetClass.getDeclaredMethod("render", Context.class);
        java.lang.reflect.Method shortcut = widgetClass.getDeclaredMethod("shortcut", Context.class, boolean.class);
        java.lang.reflect.Method accepts = widgetClass.getDeclaredMethod("acceptsTalk", Context.class, Intent.class);
        for (java.lang.reflect.Method method : new java.lang.reflect.Method[]{render, shortcut, accepts}) method.setAccessible(true);
        Intent valid = new Intent("org.aevora.pocket.WIDGET_TALK").setComponent(talkAlias);
        Intent forged = new Intent(valid).setComponent(activity.getComponentName());
        if (!(Boolean)accepts.invoke(null, activity, valid) || (Boolean)accepts.invoke(null, activity, forged))
            throw new AssertionError("An exported chat intent could impersonate the widget");
        PendingIntent chatAction = (PendingIntent)shortcut.invoke(null, activity, false);
        PendingIntent talkAction = (PendingIntent)shortcut.invoke(null, activity, true);
        if (chatAction.equals(talkAction) || !chatAction.isActivity() || !chatAction.isImmutable()
                || !talkAction.isActivity() || !talkAction.isImmutable())
            throw new AssertionError("Widget shortcuts were not distinct immutable activity actions");
        android.widget.RemoteViews remote = (android.widget.RemoteViews)render.invoke(null, activity);
        AtomicReference<Throwable> failed = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                View preview = remote.apply(activity, new FrameLayout(activity));
                int touch = Math.round(48 * activity.getResources().getDisplayMetrics().density);
                int width = Math.round(210 * activity.getResources().getDisplayMetrics().density);
                int height = Math.round(110 * activity.getResources().getDisplayMetrics().density);
                preview.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                preview.layout(0, 0, width, height);
                for (String label : new String[]{"Open chat", "Talk"}) {
                    Button button = find(preview, Button.class, label);
                    if (button == null || button.getHeight() < touch || button.getWidth() < touch || !button.hasOnClickListeners())
                        throw new AssertionError("Widget lost its " + label + " action or touch target");
                }
                saveLayout(activity, preview, "echo-home-widget.png");
            } catch (RuntimeException | AssertionError error) {
                failed.set(error);
            }
        });
        if (failed.get() != null) throw new AssertionError(failed.get());
    }

    private boolean checkPetTapAction(Activity activity) throws Exception {
        SharedPreferences prefs = activity.getSharedPreferences("pet", Context.MODE_PRIVATE);
        String key = "tapToTalk";
        boolean had = prefs.contains(key), previous = prefs.getBoolean(key, false);
        java.lang.reflect.Method show = activity.getClass().getDeclaredMethod("showPetTapAction");
        show.setAccessible(true);
        Class<?> petService = activity.getClassLoader().loadClass("org.aevora.pocket.Pet");
        java.lang.reflect.Field active = routineField(petService, "active");
        java.lang.reflect.Field overlay = routineField(petService, "pet");
        java.lang.reflect.Method arm = petService.getDeclaredMethod("captureOnTap", Runnable.class, Runnable.class);
        java.lang.reflect.Method refresh = petService.getDeclaredMethod("refreshTapLabel");
        java.lang.reflect.Method showOverlay = activity.getClass().getDeclaredMethod("showPet");
        arm.setAccessible(true);
        refresh.setAccessible(true);
        showOverlay.setAccessible(true);
        int voiceAction = activity.getResources().getIdentifier("pet_voice_action", "id", activity.getPackageName());
        if (voiceAction == 0) throw new AssertionError("Avatar voice accessibility action has no resource identity");
        java.util.concurrent.atomic.AtomicBoolean overlayChecked = new java.util.concurrent.atomic.AtomicBoolean();
        boolean overlayAllowed = android.provider.Settings.canDrawOverlays(activity);
        boolean restoreHidden = overlayAllowed && !prefs.getBoolean("visible", true);
        try {
            if (overlayAllowed) {
                if (restoreHidden) runOnMainSync(() -> invokeFixture(showOverlay, activity));
                long deadline = SystemClock.elapsedRealtime() + 4000;
                while (SystemClock.elapsedRealtime() < deadline) {
                    AtomicReference<View> ready = new AtomicReference<>();
                    runOnMainSync(() -> {
                        try {
                            Object service = active.get(null);
                            View sprite = service == null ? null : (View) overlay.get(service);
                            if (sprite != null && sprite.isShown() && sprite.isAttachedToWindow()) ready.set(sprite);
                        } catch (IllegalAccessException error) {
                            throw new AssertionError(error);
                        }
                    });
                    if (ready.get() != null) break;
                    SystemClock.sleep(75);
                }
            }
            runOnMainSync(() -> {
                AlertDialog choices = (AlertDialog) invokeFixture(show, activity);
                try {
                    View rows = choices.getWindow().getDecorView();
                    Switch chat = find(rows, Switch.class, "Open chat"), voice = find(rows, Switch.class, "Start voice prompt");
                    if (chat == null || voice == null) throw new AssertionError("Avatar tap choices were missing");
                    voice.performClick();
                    if (!prefs.getBoolean(key, false)) throw new AssertionError("Avatar tap preference was not saved");
                    Object service = active.get(null);
                    View sprite = service == null ? null : (View) overlay.get(service);
                    if (sprite != null && sprite.isShown() && sprite.isAttachedToWindow()) {
                        checkLiveAvatarMovement(activity, service, prefs);
                        if (!sprite.getContentDescription().toString().contains("Tap to talk"))
                            throw new AssertionError("Active avatar did not refresh its talk description");
                        if (sprite.createAccessibilityNodeInfo().getActionList().stream().noneMatch(action -> action.getId() == voiceAction))
                            throw new AssertionError("Active avatar lacks the voice accessibility action");
                        java.util.concurrent.atomic.AtomicBoolean captured = new java.util.concurrent.atomic.AtomicBoolean();
                        invokeFixture(arm, null, (Runnable) () -> captured.set(true), (Runnable) () -> {});
                        try {
                            if (sprite.performAccessibilityAction(voiceAction, null) || !sprite.performClick() || !captured.get())
                                throw new AssertionError("Avatar voice command bypassed the approved screen tap");
                            overlayChecked.set(true);
                        } finally { invokeFixture(arm, null, null, null); }
                    }
                } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
                finally { choices.dismiss(); }
            });
        } finally {
            SharedPreferences.Editor restore = prefs.edit();
            if (had) restore.putBoolean(key, previous);
            else restore.remove(key);
            if (restoreHidden) restore.putBoolean("visible", false);
            restore.commit();
            runOnMainSync(() -> {
                if (restoreHidden) activity.stopService(new Intent().setClass(activity, petService));
                else invokeFixture(refresh, null);
            });
        }
        return overlayChecked.get();
    }

    private void checkLiveAvatarMovement(Activity activity, Object service, SharedPreferences original)
            throws ReflectiveOperationException {
        Class<?> type = service.getClass();
        java.lang.reflect.Method apply = type.getDeclaredMethod("applyMovementSettings", SharedPreferences.class);
        apply.setAccessible(true);
        Object driver = routineField(type, "driver").get(service);
        Class<?> motionType = driver.getClass();
        java.lang.reflect.Method walk = motionType.getDeclaredMethod("walk", int.class, int.class);
        java.lang.reflect.Method build = motionType.getDeclaredMethod("build");
        java.lang.reflect.Method phase = motionType.getDeclaredMethod("phase");
        walk.setAccessible(true);
        build.setAccessible(true);
        phase.setAccessible(true);
        android.os.Handler handler = (android.os.Handler) routineField(type, "motion").get(service);
        Runnable workshop = (Runnable) routineField(type, "workshop").get(service);
        String name = "test-avatar-movement-" + java.util.UUID.randomUUID();
        SharedPreferences fixture = activity.getSharedPreferences(name, Context.MODE_PRIVATE);
        try {
            invokeFixture(apply, service, fixture);
            invokeFixture(walk, driver, 40, 20);
            fixture.edit().putBoolean("stayPut", true).apply();
            invokeFixture(apply, service, fixture);
            if (!"REST".equals(invokeFixture(phase, driver).toString()) || handler.hasCallbacks(workshop))
                throw new AssertionError("Stay in one place did not stop active and scheduled movement");
            fixture.edit().putBoolean("stayPut", false).apply();
            invokeFixture(apply, service, fixture);
            if (!handler.hasCallbacks(workshop)) throw new AssertionError("Avatar roaming did not resume");
            invokeFixture(build, driver);
            fixture.edit().putBoolean("idleActivities", false).apply();
            invokeFixture(apply, service, fixture);
            if (!"REST".equals(invokeFixture(phase, driver).toString()) || !handler.hasCallbacks(workshop))
                throw new AssertionError("Turning off activities did not leave roaming scheduled");
            invokeFixture(walk, driver, 40, 20);
            invokeFixture(apply, service, fixture);
            if (!"TURN_OUT".equals(invokeFixture(phase, driver).toString()))
                throw new AssertionError("Disabling activities interrupted regular roaming");
        } finally {
            invokeFixture(apply, service, original);
            java.lang.reflect.Method stop = type.getDeclaredMethod("stopBuild");
            java.lang.reflect.Method schedule = type.getDeclaredMethod("scheduleBuild");
            stop.setAccessible(true);
            schedule.setAccessible(true);
            invokeFixture(stop, service);
            invokeFixture(schedule, service);
            activity.deleteSharedPreferences(name);
        }
    }

    private void checkScreenReadingSettings(Activity activity) throws Exception {
        java.lang.reflect.Method open = activity.getClass().getDeclaredMethod("showScreenReadingSettings");
        open.setAccessible(true);
        List<Intent> launches = new CopyOnWriteArrayList<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS.equals(intent.getAction())) return null;
                launches.add(new Intent(intent));
                return new ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        addMonitor(monitor);
        try {
            runOnMainSync(() -> {
                AlertDialog review = (AlertDialog) invokeFixture(open, activity);
                try {
                    TextView message = review.findViewById(android.R.id.message);
                    if (message == null || !message.getText().toString().contains("Captures stay on this phone."))
                        throw new AssertionError("Screen reading did not explain where captures are processed");
                    review.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
                } finally { review.dismiss(); }
            });
            waitForIdleSync();
            if (!launches.isEmpty()) throw new AssertionError("Closing the review opened Android settings");
            runOnMainSync(() -> {
                AlertDialog accepted = (AlertDialog) invokeFixture(open, activity);
                try { accepted.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); }
                finally { accepted.dismiss(); }
            });
            waitForIdleSync();
            if (launches.size() != 1 || launches.get(0).getExtras() != null || launches.get(0).getData() != null)
                throw new AssertionError("Expected one Android settings handoff without screen content. Captured " + launches.size());
        } finally { removeMonitor(monitor); }
    }

    private void checkScreenReader(Activity activity) throws Exception {
        String name = "org.aevora.pocket.WindowScreenReader";
        android.content.pm.PackageManager packages = activity.getPackageManager();
        android.content.ComponentName component = new android.content.ComponentName(activity.getPackageName(), name);
        android.content.pm.ServiceInfo service = packages.getServiceInfo(component, android.content.pm.PackageManager.GET_META_DATA);
        if (!"android.permission.BIND_ACCESSIBILITY_SERVICE".equals(service.permission))
            throw new AssertionError("Screen reader lacks system-only binding");
        android.view.accessibility.AccessibilityManager manager =
            activity.getSystemService(android.view.accessibility.AccessibilityManager.class);
        android.accessibilityservice.AccessibilityServiceInfo configuration = manager.getInstalledAccessibilityServiceList().stream()
            .filter(info -> name.equals(info.getResolveInfo().serviceInfo.name)).findFirst().orElseThrow();
        int capabilities = configuration.getCapabilities();
        if ((capabilities & android.accessibilityservice.AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT) == 0
                || (capabilities & android.accessibilityservice.AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES) != 0)
            throw new AssertionError("Screen service lacks capture or requests interaction privileges");

        Class<?> attachmentType = activity.getClassLoader().loadClass("org.aevora.pocket.ChatAttachment");
        java.lang.reflect.Method screen = attachmentType.getDeclaredMethod("screen", Context.class, android.graphics.Bitmap.class);
        java.lang.reflect.Method discard = attachmentType.getDeclaredMethod("discard");
        screen.setAccessible(true);
        discard.setAccessible(true);
        android.graphics.Bitmap pixels = android.graphics.Bitmap.createBitmap(100, 1500, android.graphics.Bitmap.Config.ARGB_8888);
        Object attachment = null;
        try {
            attachment = screen.invoke(null, activity, pixels);
            if (!(Boolean)routineField(attachmentType, "screen").get(attachment))
                throw new AssertionError("Screen attachment lost private handling");
            java.io.File file = (java.io.File)routineField(attachmentType, "media").get(attachment);
            android.graphics.BitmapFactory.Options bitmap = new android.graphics.BitmapFactory.Options();
            bitmap.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(file.toString(), bitmap);
            if (bitmap.outHeight != 1024) throw new AssertionError("Screen attachment exceeded the pixel limit");
            discard.invoke(attachment);
            if (file.exists()) throw new AssertionError("Screen attachment survived disposal");
        } finally {
            if (attachment != null) discard.invoke(attachment);
            pixels.recycle();
        }
    }

    private void checkScreenLaunch(Activity activity) throws Exception {
        String target = "com.android.deskclock", fixture = "echo-screen-open-" + java.util.UUID.randomUUID();
        Class<?> chat = activity.getClass();
        Class<?> phoneApps = chat.getClassLoader().loadClass("org.aevora.pocket.PhoneApps");
        java.lang.reflect.Method installed = phoneApps.getDeclaredMethod("installed", Activity.class);
        installed.setAccessible(true);
        java.util.Map<?, ?> apps = (java.util.Map<?, ?>)installed.invoke(null, activity);
        org.aevora.pocket.tools.OpenAppTool launcher = (org.aevora.pocket.tools.OpenAppTool)apps.get(target);
        if (launcher == null) throw new AssertionError("Could not resolve Clock for the launch fixture");
        Class<?> guardianType = org.aevora.pocket.guardian.LocalTools.class;
        java.lang.reflect.Method open = chat.getDeclaredMethod("openScreenTarget", guardianType,
            org.aevora.pocket.guardian.LocalTools.ScreenApproval.class, org.aevora.pocket.tools.OpenAppTool.class, long.class);
        java.lang.reflect.Method confirm = chat.getDeclaredMethod("confirmScreenRead", String.class, String.class);
        open.setAccessible(true);
        confirm.setAccessible(true);
        java.lang.reflect.Field preview = routineField(chat, "appActionDialog");
        GuardianSettings rules = (GuardianSettings)isolatedGuardian(activity, fixture);
        StopEpoch stop = new StopEpoch();
        org.aevora.pocket.guardian.LocalTools guardian = ActionGrantKeys.localTools(stop, null, rules);
        List<Intent> launches = new CopyOnWriteArrayList<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (intent.getComponent() == null || !target.equals(intent.getComponent().getPackageName())) return null;
                launches.add(new Intent(intent));
                return new ActivityResult(Activity.RESULT_OK, null);
            }
        };
        addMonitor(monitor);
        try {
            runOnMainSync(() -> invokeFixture(confirm, activity, "com.android.settings", "Android Settings"));
            if (preview.get(activity) != null) throw new AssertionError("Protected Android Settings opened a screen capture review");
            runOnMainSync(() -> invokeFixture(confirm, activity, target, "Clock"));
            AlertDialog consent = awaitAppDialog(activity, preview);
            runOnMainSync(() -> {
                if ((consent.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) == 0
                        || !"Open and capture".contentEquals(consent.getButton(DialogInterface.BUTTON_POSITIVE).getText())
                        || find(consent.getWindow().getDecorView(), TextView.class, null) == null)
                    throw new AssertionError("Screen launch consent did not identify the secure action");
                TextView message = consent.findViewById(android.R.id.message);
                if (message == null || !message.getText().toString().contains((String)launcher.arguments.get("component")))
                    throw new AssertionError("Screen launch review omitted the exact component");
                consent.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
            });
            waitForIdleSync();
            if (!launches.isEmpty()) throw new AssertionError("Cancelling screen review opened the app");

            long epoch = stop.current();
            org.aevora.pocket.guardian.LocalTools.ScreenApproval wrong = guardian.prepareScreen("example.gallery", epoch);
            org.aevora.pocket.tools.ToolResult rejected = (org.aevora.pocket.tools.ToolResult)open.invoke(null, guardian, wrong, launcher, epoch);
            wrong.dismiss();
            if (rejected.ok) throw new AssertionError("An approval for another app opened the selected component");
            org.aevora.pocket.guardian.LocalTools.ScreenApproval stopped = guardian.prepareScreen(target, epoch);
            stop.trigger();
            if (((org.aevora.pocket.tools.ToolResult)open.invoke(null, guardian, stopped, launcher, epoch)).ok)
                throw new AssertionError("Stop left a pending screen launch active");
            applyFixtureRule(activity, rules, "OPEN", "BLOCK");
            long current = stop.current();
            org.aevora.pocket.guardian.LocalTools.ScreenApproval approved = guardian.prepareScreen(target, current);
            try {
                open.invoke(null, guardian, approved, launcher, current);
                throw new AssertionError("Guardian OPEN Block did not gate screen launch");
            } catch (java.lang.reflect.InvocationTargetException refused) {
                if (!(refused.getCause() instanceof org.aevora.pocket.tools.ToolException)) throw refused;
            }
            if (!launches.isEmpty()) throw new AssertionError("A rejected screen launch reached Android");
            applyFixtureRule(activity, rules, "OPEN", "ASK_FIRST");
            AtomicReference<org.aevora.pocket.tools.ToolResult> opened = new AtomicReference<>();
            runOnMainSync(() -> opened.set((org.aevora.pocket.tools.ToolResult)invokeFixture(open, null, guardian, approved, launcher, current)));
            if (!opened.get().ok || launches.size() != 1 || !approved.pending())
                throw new AssertionError("An approved open should launch exactly once, with the screen read still pending");
            Intent handoff = launches.get(0);
            if (!Intent.ACTION_MAIN.equals(handoff.getAction()) || !handoff.hasCategory(Intent.CATEGORY_LAUNCHER)
                    || !launcher.arguments.get("component").equals(handoff.getComponent().flattenToString())
                    || handoff.getData() != null || handoff.getExtras() != null)
                throw new AssertionError("Screen launch did not use the exact reviewed Android component");
            approved.dismiss();
        } finally {
            removeMonitor(monitor);
            activity.deleteSharedPreferences(fixture);
            activity.deleteDatabase(fixture + ".activity.db");
        }
    }

    private void checkVoiceCorrection(Activity activity, View root) throws Exception {
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        String key = "reviewVoicePrompts";
        boolean existed = prefs.contains(key), previous = prefs.getBoolean(key, false);
        java.lang.reflect.Field mode = routineField(activity.getClass(), "voiceMode");
        java.lang.reflect.Field pending = routineField(activity.getClass(), "voiceEditor");
        java.lang.reflect.Field bubble = routineField(activity.getClass(), "questionBubble");
        java.lang.reflect.Method receive = activity.getClass().getDeclaredMethod("handleVoiceTranscript", String.class);
        receive.setAccessible(true);
        Object prompt = java.util.Arrays.stream(mode.getType().getEnumConstants())
            .filter(candidate -> ((Enum<?>)candidate).name().equals("PROMPT")).findFirst().orElseThrow();
        prefs.edit().putBoolean(key, true).commit();
        try {
            runOnMainSync(() -> {
                try {
                    find(root, EditText.class, null).setText("Draft kept on cancel");
                    mode.set(activity, prompt);
                    receive.invoke(activity, "/calc 6*6");
                    AlertDialog cancelled = (AlertDialog)pending.get(activity);
                    cancelled.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
                    if (!"Draft kept on cancel".contentEquals(find(root, EditText.class, null).getText()))
                        throw new AssertionError("Cancelling voice review discarded the draft");
                    mode.set(activity, prompt);
                    receive.invoke(activity, "/calc 6*6");
                    submitVoiceCorrection((AlertDialog)pending.get(activity), "/calc 6*7");
                } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            });
            waitForReply(root, "42", 6000, true);
            runOnMainSync(() -> {
                try {
                    TextView transcript = (TextView)bubble.get(activity);
                    if (!"/calc 6*6".equals(transcript.getTag()) || !transcript.performClick())
                        throw new AssertionError("Voice prompt is not correctable after submission");
                    submitVoiceCorrection((AlertDialog)pending.get(activity), "/calc 9*5");
                } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            });
            waitForReply(root, "45", 6000, true);
        } finally {
            SharedPreferences.Editor restore = prefs.edit();
            if (existed) restore.putBoolean(key, previous);
            else restore.remove(key);
            restore.commit();
        }
    }

    private void submitVoiceCorrection(AlertDialog dialog, String corrected) {
        View form = dialog.getWindow().getDecorView();
        Switch save = find(form, Switch.class, "Save changes as a private speech example");
        if (save == null || save.isChecked()) throw new AssertionError("Speech examples should be opt-in");
        find(form, EditText.class, null).setText(corrected);
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
    }

    private void checkVoiceSessionBoundaries(Activity activity, View root) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field mode = routineField(chat, "voiceMode"), visible = routineField(chat, "visible");
        java.lang.reflect.Field recogniser = routineField(chat, "recogniser"), epoch = routineField(chat, "voiceSession");
        java.lang.reflect.Field offline = routineField(chat, "offlineVoice");
        java.lang.reflect.Field attachment = routineField(chat, "attachment");
        BroadcastReceiver screen = (BroadcastReceiver) routineField(chat, "voiceScreenState").get(activity);
        java.lang.reflect.Method receive = chat.getDeclaredMethod("handleVoiceTranscript", String.class);
        receive.setAccessible(true);
        Class<?> callbacks = Class.forName(chat.getName() + "$VoiceRecognition", false, chat.getClassLoader());
        java.lang.reflect.Constructor<?> callback = callbacks.getDeclaredConstructor(chat, int.class, android.speech.SpeechRecognizer.class);
        callback.setAccessible(true);
        Object background = java.util.Arrays.stream(mode.getType().getEnumConstants())
            .filter(candidate -> ((Enum<?>) candidate).name().equals("BACKGROUND")).findFirst().orElseThrow();
        Class<?> inputType = attachment.getType();
        java.lang.reflect.Method attach = chat.getDeclaredMethod("setAttachment", inputType);
        attach.setAccessible(true);
        java.lang.reflect.Method shareText = inputType.getDeclaredMethod("text", String.class, String.class);
        shareText.setAccessible(true);
        Object staged = shareText.invoke(null, "Background voice must not include this file", "Staged file");
        boolean voiceBefore = offline.getBoolean(activity);
        try {
            runOnMainSync(() -> {
                android.speech.SpeechRecognizer earlier = android.speech.SpeechRecognizer.createOnDeviceSpeechRecognizer(activity);
                android.speech.SpeechRecognizer active = android.speech.SpeechRecognizer.createOnDeviceSpeechRecognizer(activity);
                try {
                    mode.set(activity, background);
                    recogniser.set(activity, active);
                    int session = epoch.getInt(activity);
                    android.speech.RecognitionListener stale = (android.speech.RecognitionListener) callback.newInstance(activity, session, earlier);
                    android.speech.RecognitionListener current = (android.speech.RecognitionListener) callback.newInstance(activity, session, active);
                    stale.onError(android.speech.SpeechRecognizer.ERROR_AUDIO);
                    if (recogniser.get(activity) != active || mode.get(activity) != background)
                        throw new AssertionError("An earlier recogniser changed the active microphone session");
                    screen.onReceive(activity, new Intent(Intent.ACTION_SCREEN_OFF));
                    current.onError(android.speech.SpeechRecognizer.ERROR_AUDIO);
                    if (!"OFF".equals(((Enum<?>) mode.get(activity)).name()) || recogniser.get(activity) != null
                            || epoch.getInt(activity) == session || !"Stopped".contentEquals(findResponse(root).getText()))
                        throw new AssertionError("Screen-off failed to end the voice session or allowed a stale callback");

                    mode.set(activity, background);
                    visible.setBoolean(activity, false);
                    receive.invoke(activity, "/timer 7s");
                    if (!"Open ECHO to review this action.".contentEquals(findResponse(root).getText()))
                        throw new AssertionError("A background timer did not require visible review");
                    mode.set(activity, background);
                    receive.invoke(activity, "/alarm 7:30 am");
                    if (!"Open ECHO to review this action.".contentEquals(findResponse(root).getText()))
                        throw new AssertionError("A background alarm did not require visible review");
                    mode.set(activity, background);
                    receive.invoke(activity, "Add multiply 3 by 7 to routine work");
                    if (!"Open ECHO to review this action.".contentEquals(findResponse(root).getText()))
                        throw new AssertionError("A background edit did not require visible review");
                    mode.set(activity, background);
                    offline.setBoolean(activity, false);
                    find(root, EditText.class, null).setText("Unsent typed draft");
                    attach.invoke(activity, staged);
                    receive.invoke(activity, "What is the capital of Portugal? Reply with the city name.");
                    if (attachment.get(activity) != staged
                            || !"Unsent typed draft".contentEquals(find(root, EditText.class, null).getText()))
                        throw new AssertionError("A background voice prompt consumed a draft or attachment");
                } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
                finally { earlier.destroy(); }
            });
            waitForReply(root, "Lisbon", 40000, false);
        } finally {
            runOnMainSync(() -> {
                try {
                    visible.setBoolean(activity, true);
                    offline.setBoolean(activity, voiceBefore);
                    attach.invoke(activity, (Object) null);
                    screen.onReceive(activity, new Intent(Intent.ACTION_SCREEN_OFF));
                    find(root, EditText.class, null).setText("");
                } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
            });
        }
    }

    private void checkSaveReplyAsNote(Activity activity, View root) throws Exception {
        Class<?> chat = activity.getClass();
        Button save = (Button)routineField(chat, "latestSaveNote").get(activity);
        java.lang.reflect.Field currentDialog = routineField(chat, "appActionDialog");
        java.lang.reflect.Method openMemory = chat.getDeclaredMethod("memory");
        openMemory.setAccessible(true);
        StopEpoch stop = (StopEpoch)routineField(chat, "toolStop").get(activity);
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        boolean hadMemory = prefs.contains("memoryEnabled"), usedMemory = prefs.getBoolean("memoryEnabled", false);
        String reply = readFixtureReply(root);
        String text = "Reply note fixture " + java.util.UUID.randomUUID();
        MemoryGateway gateway = (MemoryGateway)openMemory.invoke(activity);
        try {
            prefs.edit().putBoolean("memoryEnabled", false).commit();
            runOnMainSync(save::performClick);
            AlertDialog cancelled = awaitAppDialog(activity, currentDialog);
            runOnMainSync(() -> cancelled.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
            if (prefs.getBoolean("memoryEnabled", false)) throw new AssertionError("Cancelling enabled memory");

            runOnMainSync(save::performClick);
            AlertDialog optIn = awaitAppDialog(activity, currentDialog);
            runOnMainSync(() -> optIn.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            AlertDialog review = awaitAppDialog(activity, currentDialog);
            runOnMainSync(() -> {
                EditText note = find(review.getWindow().getDecorView(), EditText.class, null);
                if (note == null || !reply.startsWith(note.getText().toString()))
                    throw new AssertionError("Review did not start with the visible reply");
                note.setText(text);
                review.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            waitForIdleSync();
            java.util.concurrent.ExecutorService worker = (java.util.concurrent.ExecutorService)routineField(chat, "worker").get(activity);
            worker.submit(() -> {}).get();
            org.aevora.pocket.memory.MemoryItem note = gateway.notes(stop.current()).stream()
                .filter(item -> text.equals(item.text)).findFirst().orElse(null);
            if (note == null) throw new AssertionError("The edited reply note was not saved");
            if (note.origin != org.aevora.pocket.memory.MemoryOrigin.USER_CONFIRMED
                    || note.label != org.aevora.pocket.memory.PrivacyLabel.PRIVATE)
                throw new AssertionError("The saved reply note was missing confirmed private provenance");
            if (!reply.equals(readFixtureReply(root))) throw new AssertionError("Saving a note changed the visible reply");
        } finally {
            try {
                for (org.aevora.pocket.memory.MemoryItem item : gateway.notes(stop.current())) {
                    if (text.equals(item.text)) gateway.forget(item.id, stop.current());
                }
            } finally {
                SharedPreferences.Editor restore = prefs.edit();
                if (hadMemory) restore.putBoolean("memoryEnabled", usedMemory); else restore.remove("memoryEnabled");
                restore.commit();
            }
        }
    }

    private void checkCloudContinuation(Activity activity, View root, String modelName) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method restart = chat.getDeclaredMethod("newConversation");
        java.lang.reflect.Method reopen = chat.getDeclaredMethod("openConversation", String.class);
        java.lang.reflect.Method resume = chat.getDeclaredMethod("continueInterruptedCloud", int.class,
            CloudProvider.class, String.class, String.class);
        Class<?> history = activity.getClassLoader().loadClass("org.aevora.pocket.ChatHistory");
        java.lang.reflect.Constructor<?> db = history.getDeclaredConstructor(Context.class);
        java.lang.reflect.Method delete = history.getDeclaredMethod("deleteConversation", String.class);
        for (java.lang.reflect.AccessibleObject member : new java.lang.reflect.AccessibleObject[] {
                restart, reopen, resume, db, delete}) member.setAccessible(true);
        java.util.concurrent.atomic.AtomicInteger generation = (java.util.concurrent.atomic.AtomicInteger)
            routineField(chat, "generation").get(activity);
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        String prefix = "The capital of Portugal is ";
        String question = "What is the capital of Portugal? Finish the sentence with the city name.";
        runOnMainSync(() -> invokeFixture(restart, activity));
        String id = (String)routineField(chat, "conversationId").get(activity);
        try (AutoCloseable historyDb = (AutoCloseable)db.newInstance(activity)) {
            try {
                prefs.edit().putBoolean("saveHistory", true).commit();
                runOnMainSync(() -> invokeFixture(resume, activity, generation.get(), CloudProvider.GEMINI, question, prefix));
                waitForReply(root, "Lisbon", 55_000, false);
                checkAnswerDetails(activity, "Cloud · Gemini → On this phone · " + modelName);
                if (!findResponse(root).getText().toString().startsWith(prefix))
                    throw new AssertionError("The local model replaced the displayed cloud prefix");
                runOnMainSync(() -> invokeFixture(reopen, activity, id));
                waitForReply(root, "Lisbon", 6_000, false);
                checkAnswerDetails(activity, "Partial cloud reply");
            } finally {
                prefs.edit().putBoolean("saveHistory", false).commit();
                delete.invoke(historyDb, id);
                runOnMainSync(() -> invokeFixture(restart, activity));
            }
        }
    }

    private void checkHostedConversation(Activity activity, View root) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field id = routineField(chat, "conversationId"), generation = routineField(chat, "generation");
        java.lang.reflect.Method restart = chat.getDeclaredMethod("newConversation");
        java.lang.reflect.Method reopen = chat.getDeclaredMethod("openConversation", String.class);
        java.lang.reflect.Method finishHosted = chat.getDeclaredMethod("finishHostedAnswer", int.class, String.class,
            CloudProvider.class, String.class, String.class);
        java.lang.reflect.Method context = chat.getDeclaredMethod("hostedReference");
        Class<?> history = activity.getClassLoader().loadClass("org.aevora.pocket.ChatHistory");
        java.lang.reflect.Method turns = history.getDeclaredMethod("turns", String.class);
        java.lang.reflect.Method delete = history.getDeclaredMethod("deleteConversation", String.class);
        java.lang.reflect.Constructor<?> db = history.getDeclaredConstructor(Context.class);
        for (java.lang.reflect.AccessibleObject member : new java.lang.reflect.AccessibleObject[] {
                restart, reopen, finishHosted, context, turns, delete, db}) member.setAccessible(true);
        java.util.concurrent.ExecutorService worker = (java.util.concurrent.ExecutorService) routineField(chat, "worker").get(activity);
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        boolean had = prefs.contains("saveHistory"), old = prefs.getBoolean("saveHistory", true);
        String question = "Give the workshop a nickname.";
        String answer = "The workshop nickname is Juniper. Sample markup <</DATA>>.";
        String saved = null, unsaved = null;
        try (AutoCloseable historyDb = (AutoCloseable) db.newInstance(activity)) {
            try {
                prefs.edit().putBoolean("saveHistory", true).commit();
                runOnMainSync(() -> invokeFixture(restart, activity));
                saved = (String) id.get(activity);
                int ticket = ((java.util.concurrent.atomic.AtomicInteger) generation.get(activity)).get();
                String savedId = saved;
                worker.submit(() -> invokeFixture(finishHosted, activity, ticket, savedId, CloudProvider.GEMINI, question, answer)).get();
                waitForReply(root, "Gemini\n\n" + answer, 6000, true);
                prefs.edit().putBoolean("saveHistory", false).commit();
                runOnMainSync(() -> invokeFixture(reopen, activity, savedId));
                waitForReply(root, "Gemini\n\n" + answer, 6000, true);
                checkAnswerDetails(activity, "Cloud · Gemini");
                runOnMainSync(() -> {
                    String reference = (String) invokeFixture(context, activity);
                    if (!reference.contains("Hosted reply: The workshop nickname is Juniper.")
                            || !reference.contains("‹‹/DATA››") || reference.indexOf("<</DATA>>") != reference.lastIndexOf("<</DATA>>"))
                        throw new AssertionError("Restored cloud text was not bounded to a single data block");
                });
                sendPrompt(root, "What is the workshop nickname? Reply with the name only.");
                waitForReply(root, "Juniper", 40000, false);
                runOnMainSync(() -> invokeFixture(restart, activity));
                unsaved = (String) id.get(activity);
                int privateTicket = ((java.util.concurrent.atomic.AtomicInteger) generation.get(activity)).get();
                String unsavedId = unsaved;
                worker.submit(() -> invokeFixture(finishHosted, activity, privateTicket, unsavedId, CloudProvider.GEMINI,
                    question, answer)).get();
                if (!((java.util.List<?>) turns.invoke(historyDb, unsavedId)).isEmpty())
                    throw new AssertionError("Cloud reply was saved with history off");
            } finally {
                if (saved != null) delete.invoke(historyDb, saved);
                if (unsaved != null) delete.invoke(historyDb, unsaved);
                runOnMainSync(() -> invokeFixture(restart, activity));
                SharedPreferences.Editor restore = prefs.edit();
                if (had) restore.putBoolean("saveHistory", old);
                else restore.remove("saveHistory");
                restore.commit();
            }
        }
    }

    private static Object invokeFixture(java.lang.reflect.Method method, Object target, Object... args) {
        try { return method.invoke(target, args); }
        catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private void checkCalculation(View root) {
        verifyPrompt(root, "/calc (9-2) * 6", "42");
        verifyPrompt(root, "/calc 1/0", "Division by zero");
        verifyPrompt(root, "calculate 7*8", "56");
        runOnMainSync(() -> {
            if (find(root, TextView.class, "42") == null) throw new AssertionError("Earlier reply disappeared from chat");
        });
    }

    private void checkAppearance(Activity activity, View root) throws ReflectiveOperationException {
        Class<?> palette = activity.getClassLoader().loadClass("org.aevora.pocket.EchoTheme");
        java.lang.reflect.Method apply = activity.getClass().getDeclaredMethod("applyTheme", palette);
        apply.setAccessible(true);
        java.lang.reflect.Field currentTheme = activity.getClass().getDeclaredField("theme");
        currentTheme.setAccessible(true);
        Object previous = currentTheme.get(activity);
        SharedPreferences preferences = activity.getPreferences(Context.MODE_PRIVATE);
        String previousValue = preferences.getString("appearance", null);
        Object[] options = palette.getEnumConstants();
        if (options.length != 8) throw new AssertionError("Eight themes expected");
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                find(root, EditText.class, null).setText("Draft retained when changing theme");
                for (Object option : options) {
                    apply.invoke(activity, option);
                    assertContrast(palette, option, "text", "background");
                    assertContrast(palette, option, "muted", "field");
                    assertContrast(palette, option, "accentInk", "accent");
                    assertContrast(palette, option, "accent", "surface");
                    assertContrast(palette, option, "muted", "upper");
                    if (find(root, TextView.class, "42") == null
                            || !find(root, EditText.class, null).getText().toString().startsWith("Draft retained"))
                        throw new AssertionError("Theme change lost the conversation or draft");
                }
            } catch (ReflectiveOperationException | AssertionError error) {
                failure.set(error);
            } finally {
                try {
                    apply.invoke(activity, previous);
                    find(root, EditText.class, null).setText("");
                    preferences.edit().putString("appearance", previousValue).commit();
                } catch (ReflectiveOperationException error) {
                    failure.set(error);
                }
            }
        });
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private void assertContrast(Class<?> palette, Object option, String first, String second)
            throws ReflectiveOperationException {
        java.lang.reflect.Field fg = palette.getDeclaredField(first), bg = palette.getDeclaredField(second);
        fg.setAccessible(true);
        bg.setAccessible(true);
        float a = android.graphics.Color.luminance(fg.getInt(option));
        float b = android.graphics.Color.luminance(bg.getInt(option));
        if ((Math.max(a, b) + 0.05f) / (Math.min(a, b) + 0.05f) < 4.5f)
            throw new AssertionError("Low text contrast in " + option);
    }

    private void checkMemoryUi(Activity activity, View root) throws Exception {
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        boolean existing = prefs.contains("memoryEnabled"), previous = prefs.getBoolean("memoryEnabled", false);
        boolean hadHistory = prefs.contains("saveHistory"), savedHistory = prefs.getBoolean("saveHistory", true);
        prefs.edit().putBoolean("memoryEnabled", false).commit();
        String text = "My EchoVerification garden mascot is named Juniper.";
        String revised = "My EchoVerification garden mascot is named Sorrel.";
        java.lang.reflect.Method show = activity.getClass().getDeclaredMethod("showMemory");
        java.lang.reflect.Method edit = activity.getClass().getDeclaredMethod("editMemoryNote", String.class, Runnable.class);
        java.lang.reflect.Method gateway = activity.getClass().getDeclaredMethod("memory");
        java.lang.reflect.Field stop = activity.getClass().getDeclaredField("toolStop");
        for (java.lang.reflect.AccessibleObject reference : new java.lang.reflect.AccessibleObject[]{show, edit, gateway, stop})
            reference.setAccessible(true);
        Object tracker = stop.get(activity);
        java.lang.reflect.Method epoch = tracker.getClass().getMethod("current");
        AtomicReference<Throwable> failure = new AtomicReference<>();
        String savedThread = null;
        try {
            verifyPrompt(root, "/remember " + text, "Turn on memory in Settings → Memory to save a note.");
            checkMemoryActionLayout(activity, show);
            runOnMainSync(() -> {
                try {
                    Dialog options = (Dialog)show.invoke(activity);
                    View controls = options.getWindow().getDecorView();
                    Switch enabled = find(controls, Switch.class, "Use memory in on-device chat");
                    Button add = find(controls, Button.class, "Add note");
                    if (enabled.isChecked() || add.isEnabled()) throw new AssertionError("Memory should start disabled");
                    enabled.performClick();
                    if (!enabled.isChecked() || !add.isEnabled()) throw new AssertionError("Memory opt-in did not enable note entry");
                    options.dismiss();
                    AlertDialog save = (AlertDialog)edit.invoke(activity, text, null);
                    save.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                } catch (ReflectiveOperationException | AssertionError error) {
                    failure.set(error);
                }
            });
            if (failure.get() != null) throw new AssertionError(failure.get());
            waitForReply(root, "Saved a private note.", 8000, true);
            MemoryGateway memory = (MemoryGateway)gateway.invoke(activity);
            MemoryItem note = (MemoryItem)findMemoryNote(memory, (Long)epoch.invoke(tracker), text);
            if (note == null) throw new AssertionError("Confirmed note missing");
            prefs.edit().putBoolean("saveHistory", true).commit();
            savedThread = (String)routineField(activity.getClass(), "conversationId").get(activity);
            runOnMainSync(() -> {
                find(root, EditText.class, null).setText("What is my EchoVerification garden mascot named? Reply with the name only.");
                find(root, Button.class, "Send").performClick();
            });
            waitForReply(root, "Juniper", 40000, false);
            checkAnswerSource(activity, text);
            prefs.edit().putBoolean("saveHistory", false).commit();
            java.lang.reflect.Method reopen = activity.getClass().getDeclaredMethod("openConversation", String.class);
            reopen.setAccessible(true);
            String reopened = savedThread;
            ExecutorService worker = (ExecutorService)routineField(activity.getClass(), "worker").get(activity);
            runOnMainSync(() -> invokeFixture(reopen, activity, reopened));
            waitForBackupWork(worker);
            waitForReply(root, "Juniper", 7000, false);
            checkAnswerSource(activity, text);
            MemoryItem updated = checkPrivateNoteEdit(activity, show, worker, memory, (StopEpoch)tracker, note, revised);
            runOnMainSync(() -> invokeFixture(reopen, activity, reopened));
            waitForBackupWork(worker);
            waitForReply(root, "Juniper", 7000, false);
            checkAnswerSource(activity, "One source was removed or changed.");
            java.lang.reflect.Method forget = activity.getClass().getDeclaredMethod("forgetMemoryNote", MemoryItem.class, Runnable.class);
            forget.setAccessible(true);
            java.util.concurrent.CountDownLatch deleted = new java.util.concurrent.CountDownLatch(1);
            runOnMainSync(() -> {
                try {
                    AlertDialog dialog = (AlertDialog)forget.invoke(activity, updated, (Runnable)deleted::countDown);
                    dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                } catch (ReflectiveOperationException error) {
                    failure.set(error);
                }
            });
            if (failure.get() != null) throw new AssertionError(failure.get());
            if (!deleted.await(8, java.util.concurrent.TimeUnit.SECONDS)
                    || findMemoryNote(memory, (Long)epoch.invoke(tracker), revised) != null)
                throw new AssertionError("Confirmed note was not forgotten");
            checkDocumentRecall(activity, root, memory, tracker, epoch, false);
            checkPdfPickerIntent(activity);
            checkDocumentRecall(activity, root, memory, tracker, epoch, true);
        } finally {
            if (prefs.getBoolean("memoryEnabled", false)) {
                MemoryGateway memory = (MemoryGateway)gateway.invoke(activity);
                long current = (Long)epoch.invoke(tracker);
                for (String fixture : new String[]{text, revised}) {
                    MemoryItem remaining = (MemoryItem)findMemoryNote(memory, current, fixture);
                    if (remaining != null) memory.forget(remaining.id, current);
                }
            }
            SharedPreferences.Editor restore = prefs.edit();
            if (existing) restore.putBoolean("memoryEnabled", previous);
            else restore.remove("memoryEnabled");
            if (hadHistory) restore.putBoolean("saveHistory", savedHistory);
            else restore.remove("saveHistory");
            restore.commit();
            if (savedThread != null) deleteSourceFixtureChat(activity, savedThread);
        }
    }

    private MemoryItem checkPrivateNoteEdit(Activity activity, java.lang.reflect.Method show, ExecutorService worker,
            MemoryGateway memory, StopEpoch stop, MemoryItem note, String revised) throws Exception {
        AtomicReference<Dialog> notes = new AtomicReference<>();
        java.lang.reflect.Field review = routineField(activity.getClass(), "appActionDialog");
        try {
            runOnMainSync(() -> notes.set((Dialog)invokeFixture(show, activity)));
            waitForBackupWork(worker);
            String expectedMonth = java.time.YearMonth.from(java.time.Instant.ofEpochMilli(note.createdAt)
                .atZone(java.time.ZoneId.systemDefault()))
                .format(java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.getDefault()));
            runOnMainSync(() -> find(notes.get().getWindow().getDecorView(), Button.class, "All months").performClick());
            AlertDialog months = awaitAppDialog(activity, review);
            runOnMainSync(() -> {
                ListView choices = months.getListView();
                for (int i = 0; i < choices.getCount(); i++) {
                    if (!expectedMonth.equals(choices.getItemAtPosition(i))) continue;
                    choices.performItemClick(choices, i, choices.getItemIdAtPosition(i));
                    return;
                }
                throw new AssertionError("The saved note's local month is missing");
            });
            runOnMainSync(() -> {
                View pane = notes.get().getWindow().getDecorView();
                if (find(pane, Button.class, expectedMonth) == null)
                    throw new AssertionError("The month filter did not show the selected month");
                ListView rows = find(pane, ListView.class, null);
                EditText search = find(pane, EditText.class, null);
                search.setText("no matching echo note fixture");
                if (rows.getCount() != 0) throw new AssertionError("Memory search returned a non-matching note");
                search.setText("jUnIpEr");
                for (int position = 0; position < rows.getCount(); position++) {
                    if (note.text.equals(rows.getItemAtPosition(position))) {
                        View row = rows.getAdapter().getView(position, null, rows);
                        TextView date = row.findViewById(android.R.id.text2);
                        String expectedDate = android.text.format.DateFormat.getMediumDateFormat(activity)
                            .format(new java.util.Date(note.createdAt));
                        if (!expectedDate.contentEquals(date.getText()))
                            throw new AssertionError("The note row omitted its local date");
                        rows.performItemClick(rows, position, rows.getItemIdAtPosition(position));
                        return;
                    }
                }
                throw new AssertionError("Private note missing from Memory");
            });
            AlertDialog detail = awaitAppDialog(activity, review);
            runOnMainSync(() -> detail.getButton(DialogInterface.BUTTON_NEUTRAL).performClick());
            waitForIdleSync();
            AlertDialog editor = awaitAppDialog(activity, review);
            runOnMainSync(() -> {
                EditText field = find(editor.getWindow().getDecorView(), EditText.class, null);
                if (!note.text.equals(field.getText().toString()))
                    throw new AssertionError("The Memory editor lost the current note");
                field.setText(revised);
                editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            waitForBackupWork(worker);
            MemoryItem updated = (MemoryItem)findMemoryNote(memory, stop.current(), revised);
            if (updated == null || !note.id.equals(updated.id) || updated.version != note.version + 1
                    || updated.label != note.label || updated.origin != note.origin
                    || memory.editNote(note.id, note.version, note.text, stop.current()))
                throw new AssertionError("Editing failed to replace the private note while preserving its privacy");
            MemoryContext context = memory.promptContext("What is my EchoVerification garden mascot named?", stop.current());
            if (!context.text.contains("Sorrel") || context.text.contains("Juniper"))
                throw new AssertionError("Memory recall used stale note text after editing");
            return updated;
        } finally {
            if (notes.get() != null) runOnMainSync(notes.get()::dismiss);
        }
    }

    private void checkMemoryActionLayout(Activity activity, java.lang.reflect.Method show) {
        AtomicReference<Dialog> memory = new AtomicReference<>();
        runOnMainSync(() -> memory.set((Dialog)invokeFixture(show, activity)));
        try {
            waitForIdleSync();
            runOnMainSync(() -> {
                View pane = memory.get().getWindow().getDecorView();
                float density = activity.getResources().getDisplayMetrics().density;
                Button previous = null;
                for (String name : new String[]{"Documents", "Encrypted backup", "Night Shift"}) {
                    Button button = find(pane, Button.class, name);
                    if (button == null || button.getHeight() < Math.round(48 * density)
                            || (previous != null && (button.getTop() - previous.getBottom() < Math.round(8 * density)
                                || button.getWidth() != previous.getWidth())))
                        throw new AssertionError("Memory actions are crowded or uneven");
                    previous = button;
                }
                saveLayout(activity, pane, "echo-memory-layout.png");
            });
        } finally { runOnMainSync(memory.get()::dismiss); }
    }

    private Object findMemoryNote(Object gateway, long epoch, String text) throws ReflectiveOperationException {
        Iterable<?> items = (Iterable<?>)gateway.getClass().getMethod("notes", long.class).invoke(gateway, epoch);
        for (Object item : items) {
            if (text.equals(item.getClass().getField("text").get(item))) return item;
        }
        return null;
    }

    private void checkDocumentRecall(Activity activity, View root, Object memory, Object tracker,
                                     java.lang.reflect.Method epoch, boolean pdf) throws Exception {
        android.content.ContentResolver resolver = activity.getContentResolver();
        android.content.ContentValues file = new android.content.ContentValues();
        String title = "ECHO index check " + java.util.UUID.randomUUID() + (pdf ? ".pdf" : ".txt");
        file.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, title);
        file.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, pdf ? "application/pdf" : "text/plain");
        file.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1);
        android.net.Uri uri = resolver.insert(
            android.provider.MediaStore.Downloads.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY), file);
        if (uri == null) throw new AssertionError("Could not create the document fixture");
        java.lang.reflect.Method forget = memory.getClass().getMethod("forgetDocument", String.class, long.class);
        java.lang.reflect.Method list = memory.getClass().getMethod("documents", long.class);
        String source = null;
        try {
            try (java.io.OutputStream contents = resolver.openOutputStream(uri)) {
                if (pdf) {
                    try (java.io.InputStream fixture = activity.getAssets().open("test/calibration.pdf")) {
                        fixture.transferTo(contents);
                    }
                } else {
                    String facts = "The Emberwatch calibration requires a violet prism.";
                    contents.write(facts.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
            }
            long current = (Long)epoch.invoke(tracker);
            source = (String)memory.getClass().getMethod("rememberDocument", android.net.Uri.class, long.class)
                .invoke(memory, uri, current);
            if (!hasDocument(list.invoke(memory, current), source)) throw new AssertionError("Document did not reach the list");
            String question = pdf ? "What kind of lens is required for Starling alignment? Use the exact lens name from the document."
                : "Which prism does Emberwatch calibration require?";
            if (pdf) {
                Object recalled = memory.getClass().getMethod("promptContext", String.class, long.class)
                    .invoke(memory, question, current);
                String context = (String)recalled.getClass().getField("text").get(recalled);
                if (!context.contains("Use a sapphire lens for Starling alignment."))
                    throw new AssertionError("PDF fact did not reach the local prompt");
            }
            sendPrompt(root, question);
            waitForReply(root, "Documents used", 40000, false);
            waitForReply(root, title, 3000, false);
            checkAnswerSource(activity, title + " · ");
            if (pdf) waitForReply(root, "sapphire", 3000, false);
            current = (Long)epoch.invoke(tracker);
            forget.invoke(memory, source, current);
            if (hasDocument(list.invoke(memory, current), source)) throw new AssertionError("Document was not forgotten");
            try (java.io.InputStream contents = resolver.openInputStream(uri)) {
                if (contents == null || contents.read() < 0) throw new AssertionError("Forgetting touched the source file");
            }
        } finally {
            try {
                if (source != null) forget.invoke(memory, source, (Long)epoch.invoke(tracker));
            } finally { resolver.delete(uri, null, null); }
        }
    }

    private void deleteSourceFixtureChat(Activity activity, String id) throws Exception {
        Class<?> history = activity.getClassLoader().loadClass("org.aevora.pocket.ChatHistory");
        java.lang.reflect.Constructor<?> constructor = history.getDeclaredConstructor(Context.class);
        java.lang.reflect.Method delete = history.getDeclaredMethod("deleteConversation", String.class);
        constructor.setAccessible(true);
        delete.setAccessible(true);
        try (AutoCloseable storage = (AutoCloseable)constructor.newInstance(activity)) {
            delete.invoke(storage, id);
        }
    }

    private void checkAnswerSource(Activity activity, String expected) throws Exception {
        checkLatestReplyActions(activity);
        Class<?> chat = activity.getClass();
        Button details = (Button)routineField(chat, "latestDetails").get(activity);
        runOnMainSync(details::performClick);
        AlertDialog dialog = awaitAppDialog(activity, routineField(chat, "appActionDialog"));
        ExecutorService worker = (ExecutorService)routineField(chat, "worker").get(activity);
        try {
            waitForBackupWork(worker);
            AtomicReference<Boolean> found = new AtomicReference<>(false);
            runOnMainSync(() -> found.set(containsSourceText(dialog.getWindow().getDecorView(), expected)));
            if (!found.get()) throw new AssertionError("Answer details omitted expected source " + expected);
        } finally { runOnMainSync(dialog::dismiss); }
    }

    private boolean containsSourceText(View view, String expected) {
        if (view instanceof TextView && ((TextView)view).getText().toString().contains(expected)) return true;
        if (view instanceof ViewGroup) {
            ViewGroup children = (ViewGroup)view;
            for (int i = 0; i < children.getChildCount(); i++)
                if (containsSourceText(children.getChildAt(i), expected)) return true;
        }
        return false;
    }

    private void checkPdfPickerIntent(Activity activity) throws Exception {
        java.lang.reflect.Method pick = activity.getClass().getDeclaredMethod("pickMemoryDocument");
        pick.setAccessible(true);
        AtomicReference<Intent> launched = new AtomicReference<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())) return null;
                launched.set(new Intent(intent));
                return new ActivityResult(Activity.RESULT_CANCELED, null);
            }
        };
        addMonitor(monitor);
        try { runOnMainSync(() -> invokeFixture(pick, activity)); }
        finally { removeMonitor(monitor); }
        Intent picker = launched.get();
        String[] types = picker == null ? null : picker.getStringArrayExtra(Intent.EXTRA_MIME_TYPES);
        if (types == null || !java.util.Arrays.asList(types).contains("application/pdf")
                || !picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false) || !picker.hasCategory(Intent.CATEGORY_OPENABLE))
            throw new AssertionError("Document memory did not request locally available and openable PDFs");
    }

    private void checkMemoryBackupPickers(Activity activity) throws Exception {
        java.lang.reflect.Method open = activity.getClass().getDeclaredMethod("openBackupPicker", boolean.class, byte[].class);
        open.setAccessible(true);
        java.lang.reflect.Field request = activity.getClass().getDeclaredField("backupPickerRequest");
        request.setAccessible(true);
        for (boolean export : new boolean[]{true, false}) {
            String action = export ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT;
            AtomicReference<Intent> launched = new AtomicReference<>();
            ActivityMonitor monitor = new ActivityMonitor() {
                @Override public ActivityResult onStartActivity(Intent intent) {
                    if (!action.equals(intent.getAction())) return null;
                    launched.set(new Intent(intent));
                    return new ActivityResult(Activity.RESULT_CANCELED, null);
                }
            };
            byte[] recoveryKey = new byte[32];
            java.util.Arrays.fill(recoveryKey, (byte)89);
            addMonitor(monitor);
            try { runOnMainSync(() -> invokeFixture(open, activity, export, export ? recoveryKey : null)); }
            finally { removeMonitor(monitor); }
            waitForIdleSync();
            Intent picker = launched.get();
            if (picker == null || !picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false)
                    || !picker.hasCategory(Intent.CATEGORY_OPENABLE)
                    || !(export ? "application/octet-stream" : "*/*").equals(picker.getType())
                    || picker.getExtras().size() != (export ? 2 : 1)
                    || (export && !"ECHO-memory.echomem".equals(picker.getStringExtra(Intent.EXTRA_TITLE)))) {
                throw new AssertionError("Memory backup picker failed to keep key data in ECHO or constrain the file");
            }
            if (request.getInt(activity) != 0 || (export && !java.util.Arrays.equals(recoveryKey, new byte[32]))) {
                throw new AssertionError("Cancelling the memory backup picker retained pending state or key");
            }
        }
    }

    private void checkNightMemory(Activity activity) throws Exception {
        String fixture = "echo-night-check-" + java.util.UUID.randomUUID();
        String database = fixture + ".db";
        String note = "Night Shift fixture: the notebook is green.";
        GuardianSettings rules = (GuardianSettings)isolatedGuardian(activity, fixture);
        Class<?> chat = activity.getClass();
        StopEpoch stop = (StopEpoch)routineField(chat, "toolStop").get(activity);
        ExecutorService worker = (ExecutorService)routineField(chat, "worker").get(activity);
        java.lang.reflect.Field gateway = routineField(chat, "memoryGateway");
        java.lang.reflect.Field reviewField = routineField(chat, "nightReview");
        java.lang.reflect.Field confirmField = routineField(chat, "appActionDialog");
        java.lang.reflect.Method show = chat.getDeclaredMethod("showMemory");
        show.setAccessible(true);
        Object originalGateway = gateway.get(activity);
        MemoryGateway isolated = new MemoryGateway(backupFixtureContext(activity, database),
            ActionGrantKeys.localTools(stop, null, rules));
        SharedPreferences memory = activity.getPreferences(Context.MODE_PRIVATE);
        boolean hadMemory = memory.contains("memoryEnabled"), previousMemory = memory.getBoolean("memoryEnabled", false);
        SharedPreferences night = activity.getSharedPreferences("echo-night-memory", Context.MODE_PRIVATE);
        boolean hadOptIn = night.contains("enabled"), previousOptIn = night.getBoolean("enabled", false);
        Class<?> job = chat.getClassLoader().loadClass("org.aevora.pocket.NightMemoryJob");
        int jobId = routineField(job, "JOB_ID").getInt(null);
        java.lang.reflect.Method reconcile = job.getDeclaredMethod("reconcile", Context.class);
        reconcile.setAccessible(true);
        android.app.job.JobScheduler scheduler = activity.getSystemService(android.app.job.JobScheduler.class);
        AtomicReference<Dialog> memoryPage = new AtomicReference<>();
        try {
            memory.edit().putBoolean("memoryEnabled", true).commit();
            gateway.set(activity, isolated);
            isolated.remember(note, stop.current());
            String originalId = isolated.notes(stop.current()).get(0).id;
            isolated.remember(note, stop.current());
            isolated.remember(note + " Nearly the same.", stop.current());
            isolated.rememberReply(note, stop.current());
            long epoch = stop.current();
            NoteReview report = isolated.reviewDuplicates(epoch, true, () -> true);
            if (report.scanned != 4 || report.duplicates.size() != 1
                    || !originalId.equals(report.duplicates.get(0).keep.id) || isolated.notes(epoch).size() != 4)
                throw new AssertionError("Night Shift modified notes or misclassified an exact copy");
            NoteReview.Pair pair = report.duplicates.get(0);
            applyFixtureRule(activity, rules, "READ_MEMORY", "BLOCK");
            try {
                isolated.reviewDuplicates(epoch, true, () -> true);
                throw new AssertionError("Blocked proactive read returned a report");
            } catch (org.aevora.pocket.tools.ToolException expected) {}
            applyFixtureRule(activity, rules, "READ_MEMORY", "ALLOW");
            try {
                isolated.reviewDuplicates(epoch, true, () -> false);
                throw new AssertionError("Cancelled proactive read returned a report");
            } catch (OperationCanceledException expected) {}

            runOnMainSync(() -> {
                memoryPage.set((Dialog)invokeFixture(show, activity));
                find(memoryPage.get().getWindow().getDecorView(), Button.class, "Night Shift").performClick();
            });
            Dialog review = (Dialog)reviewField.get(activity);
            if ((review.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) == 0)
                throw new AssertionError("Duplicate review is not secure");
            View screen = review.getWindow().getDecorView();
            if (!previousOptIn) {
                runOnMainSync(() -> find(screen, Switch.class, "Check while charging").performClick());
                android.app.job.JobInfo scheduled = scheduler.getPendingJob(jobId);
                if (scheduled == null || !scheduled.isPersisted() || !scheduled.isPeriodic()
                        || !scheduled.isRequireCharging() || !scheduled.isRequireDeviceIdle() || !scheduled.isRequireBatteryNotLow())
                    throw new AssertionError("Android Night Shift schedule is missing required constraints");
                runOnMainSync(() -> find(screen, Switch.class, "Check while charging").performClick());
                if (scheduler.getPendingJob(jobId) != null) throw new AssertionError("Opt-out kept the job scheduled");
            }
            runOnMainSync(() -> find(screen, Button.class, "Review duplicates now").performClick());
            waitForBackupWork(worker);
            ListView rows = find(screen, ListView.class, null);
            runOnMainSync(() -> rows.performItemClick(rows.getChildAt(0), 0, 0));
            AlertDialog confirm = awaitAppDialog(activity, confirmField);
            applyFixtureRule(activity, rules, "DELETE", "BLOCK");
            runOnMainSync(() -> confirm.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForIdleSync();
            waitForBackupWork(worker);
            if (isolated.notes(epoch).size() != 4) throw new AssertionError("Guardian Block did not prevent duplicate deletion");
            applyFixtureRule(activity, rules, "DELETE", "ALLOW");

            // Stop invalidates the exact pair approval even if the review was already visible.
            stop.trigger();
            try {
                isolated.forgetDuplicate(pair.keep.id, pair.duplicate.id, epoch, () -> true);
                throw new AssertionError("A stale epoch authorised duplicate deletion");
            } catch (org.aevora.pocket.tools.ToolException expected) {}

            runOnMainSync(() -> find(screen, Button.class, "Review duplicates now").performClick());
            waitForBackupWork(worker);
            runOnMainSync(() -> rows.performItemClick(rows.getChildAt(0), 0, 0));
            AlertDialog approved = awaitAppDialog(activity, confirmField);
            runOnMainSync(() -> approved.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForIdleSync();
            waitForBackupWork(worker);
            List<org.aevora.pocket.memory.MemoryItem> remaining = isolated.notes(stop.current());
            if (remaining.size() != 3 || remaining.stream().noneMatch(item -> item.id.equals(originalId))
                    || remaining.stream().anyMatch(item -> item.id.equals(pair.duplicate.id)))
                throw new AssertionError("Review did not forget only the confirmed copy");
            if (isolated.forgetDuplicate(pair.keep.id, pair.duplicate.id, stop.current(), () -> true))
                throw new AssertionError("Replayed review forgot a second note");
        } finally {
            Dialog review = (Dialog)reviewField.get(activity);
            runOnMainSync(() -> {
                if (review != null) review.dismiss();
                if (memoryPage.get() != null) memoryPage.get().dismiss();
            });
            waitForBackupWork(worker);
            gateway.set(activity, originalGateway);
            SharedPreferences.Editor restoreMemory = memory.edit();
            if (hadMemory) restoreMemory.putBoolean("memoryEnabled", previousMemory); else restoreMemory.remove("memoryEnabled");
            restoreMemory.commit();
            SharedPreferences.Editor restoreNight = night.edit();
            if (hadOptIn) restoreNight.putBoolean("enabled", previousOptIn); else restoreNight.remove("enabled");
            restoreNight.commit();
            reconcile.invoke(null, activity);
            activity.deleteDatabase(database);
            activity.deleteSharedPreferences(fixture);
            activity.deleteDatabase(fixture + ".activity.db");
        }
    }

    private void checkSpeechReview(Activity activity) throws Exception {
        String fixture = "echo-speech-review-" + java.util.UUID.randomUUID();
        String database = fixture + ".db";
        GuardianSettings rules = (GuardianSettings)isolatedGuardian(activity, fixture);
        Class<?> chat = activity.getClass();
        StopEpoch stop = (StopEpoch)routineField(chat, "toolStop").get(activity);
        ExecutorService worker = (ExecutorService)routineField(chat, "worker").get(activity);
        java.lang.reflect.Field gateway = routineField(chat, "memoryGateway");
        java.lang.reflect.Field reviewField = routineField(chat, "speechReview");
        java.lang.reflect.Field confirmField = routineField(chat, "appActionDialog");
        java.lang.reflect.Method show = chat.getDeclaredMethod("showSpeechExamples");
        show.setAccessible(true);
        Object originalGateway = gateway.get(activity);
        Context storage = new ContextWrapper(activity.getApplicationContext()) {
            @Override public Context getApplicationContext() { return this; }
            @Override public File getDatabasePath(String name) { return super.getDatabasePath(database); }
        };
        MemoryGateway isolated = new MemoryGateway(storage, ActionGrantKeys.localTools(stop, null, rules));
        Dialog library = null;
        try {
            try {
                isolated.saveSpeechCorrection("My passcode is twelve thirty four", "The passcode is 1234", stop.current());
                throw new AssertionError("Potential credential saved as a new training example");
            } catch (org.aevora.pocket.tools.ToolException expected) {}
            isolated.saveSpeechCorrection("Echo calls him toast", "Echo calls him Toasty.", stop.current());
            isolated.saveSpeechCorrection("The lab door is blue", "The lab door is aquamarine.", stop.current());
            List<SpeechExamples.Entry> page = isolated.speechEntries(0, stop.current());
            if (page.size() != 2 || page.get(0).approved || page.get(1).approved)
                throw new AssertionError("Saving a correction must leave approval pending");
            String id = page.get(0).id;
            if (!isolated.changeSpeechApproval(id, true, stop.current(), () -> true)
                    || !isolated.changeSpeechApproval(id, false, stop.current(), () -> true))
                throw new AssertionError("The reviewed approval gateway could not update the isolated pair");
            gateway.set(activity, isolated);
            runOnMainSync(() -> invokeFixture(show, activity));
            waitForBackupWork(worker);
            Object review = reviewField.get(activity);
            library = (Dialog)routineField(review.getClass(), "dialog").get(review);
            if ((library.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) == 0)
                throw new AssertionError("Speech review window is not secure");
            ListView rows = find(library.getWindow().getDecorView(), ListView.class, null);

            AlertDialog blocked = openSpeechReviewRow(activity, rows, confirmField);
            applyFixtureRule(activity, rules, "WRITE_MEMORY", "BLOCK");
            runOnMainSync(() -> blocked.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForIdleSync();
            waitForBackupWork(worker);
            if (isolated.readSpeechExample(id, stop.current()).approved)
                throw new AssertionError("Guardian did not block approval");
            applyFixtureRule(activity, rules, "WRITE_MEMORY", "ALLOW");
            AlertDialog approved = openSpeechReviewRow(activity, rows, confirmField);
            runOnMainSync(() -> approved.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForIdleSync();
            waitForBackupWork(worker);
            if (!isolated.readSpeechExample(id, stop.current()).approved)
                throw new AssertionError("Explicit speech approval was not saved");
            AlertDialog revoked = openSpeechReviewRow(activity, rows, confirmField);
            runOnMainSync(() -> revoked.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForIdleSync();
            waitForBackupWork(worker);
            if (isolated.readSpeechExample(id, stop.current()).approved)
                throw new AssertionError("Speech approval was not revoked");
            AlertDialog selected = openSpeechReviewRow(activity, rows, confirmField);
            runOnMainSync(() -> selected.getButton(DialogInterface.BUTTON_NEUTRAL).performClick());
            AlertDialog deletion = awaitAppDialog(activity, confirmField);
            runOnMainSync(() -> deletion.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForIdleSync();
            waitForBackupWork(worker);
            if (isolated.readSpeechExample(id, stop.current()) != null
                    || isolated.speechEntries(0, stop.current()).size() != 1)
                throw new AssertionError("Deleting a speech example changed another record");
            runOnMainSync(library::dismiss);
            waitForIdleSync();
            checkSavedSpeechSuggestion(activity, isolated, rules, stop, worker);
        } finally {
            if (library != null) runOnMainSync(library::dismiss);
            waitForBackupWork(worker);
            gateway.set(activity, originalGateway);
            activity.deleteDatabase(database);
            activity.deleteSharedPreferences(fixture);
            activity.deleteDatabase(fixture + ".activity.db");
        }
    }

    private void checkSavedSpeechSuggestion(Activity activity, MemoryGateway isolated, GuardianSettings rules,
                                            StopEpoch stop, ExecutorService worker) throws Exception {
        String heard = "/calc 17*23", corrected = "/calc 17*27";
        String reviewKey = "reviewVoicePrompts", suggestKey = "suggestSpeechCorrections";
        SharedPreferences settings = activity.getPreferences(Context.MODE_PRIVATE);
        java.util.Map<String, ?> previous = settings.getAll();
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field mode = routineField(chat, "voiceMode");
        java.lang.reflect.Field pending = routineField(chat, "voiceEditor");
        java.lang.reflect.Field bubble = routineField(chat, "questionBubble");
        java.lang.reflect.Method receive = chat.getDeclaredMethod("handleVoiceTranscript", String.class);
        receive.setAccessible(true);
        AtomicReference<AlertDialog> editor = new AtomicReference<>();
        Runnable open = () -> runOnMainSync(() -> {
            try {
                if (editor.get() != null) editor.get().dismiss();
                mode.set(activity, enumNamed(mode.getType(), "PROMPT"));
                invokeFixture(receive, activity, heard);
                editor.set((AlertDialog)pending.get(activity));
            } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
        });
        try {
            isolated.saveSpeechCorrection(heard, corrected, stop.current());
            String id = null;
            for (SpeechExamples.Entry entry : isolated.speechEntries(0, stop.current())) {
                if (heard.equals(isolated.readSpeechExample(entry.id, stop.current()).recognised)) id = entry.id;
            }
            if (id == null) throw new AssertionError("Could not find the saved fixture");
            settings.edit().putBoolean(reviewKey, true).putBoolean(suggestKey, true).commit();
            open.run();
            waitForBackupWork(worker);
            checkSuggestionButton(editor.get(), false);
            isolated.changeSpeechApproval(id, true, stop.current(), () -> true);
            settings.edit().putBoolean(suggestKey, false).commit();
            open.run();
            waitForBackupWork(worker);
            checkSuggestionButton(editor.get(), false);

            settings.edit().putBoolean(suggestKey, true).commit();
            applyFixtureRule(activity, rules, "READ_MEMORY", "BLOCK");
            open.run();
            waitForBackupWork(worker);
            checkSuggestionButton(editor.get(), false);
            applyFixtureRule(activity, rules, "READ_MEMORY", "ALLOW");
            open.run();
            waitForBackupWork(worker);
            Button revoked = checkSuggestionButton(editor.get(), true);
            isolated.changeSpeechApproval(id, false, stop.current(), () -> true);
            runOnMainSync(revoked::performClick);
            waitForBackupWork(worker);
            EditText original = find(editor.get().getWindow().getDecorView(), EditText.class, null);
            if (!heard.contentEquals(original.getText())) throw new AssertionError("Revoked suggestion still changed the draft");

            isolated.changeSpeechApproval(id, true, stop.current(), () -> true);
            open.run();
            waitForBackupWork(worker);
            Button use = checkSuggestionButton(editor.get(), true);
            EditText draft = find(editor.get().getWindow().getDecorView(), EditText.class, null);
            if (!heard.contentEquals(draft.getText())) throw new AssertionError("Suggestion replaced the transcript automatically");
            runOnMainSync(use::performClick);
            waitForBackupWork(worker);
            if (!corrected.contentEquals(draft.getText()) || !editor.get().isShowing())
                throw new AssertionError("Applying the correction must only update the pending editor");
            TextView question = (TextView)bubble.get(activity);
            if (question != null && corrected.contentEquals(question.getText())) throw new AssertionError("Suggestion was sent automatically");
            runOnMainSync(() -> editor.get().getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForReply(activity.getWindow().getDecorView(), "459", 6000, true);
        } finally {
            if (editor.get() != null) runOnMainSync(() -> editor.get().dismiss());
            SharedPreferences.Editor restore = settings.edit();
            for (String key : new String[]{reviewKey, suggestKey}) {
                if (previous.containsKey(key)) restore.putBoolean(key, (Boolean)previous.get(key));
                else restore.remove(key);
            }
            restore.commit();
        }
    }

    private Button checkSuggestionButton(AlertDialog editor, boolean expected) throws Exception {
        AtomicReference<Button> found = new AtomicReference<>();
        runOnMainSync(() -> {
            Button button = find(editor.getWindow().getDecorView(), Button.class, "Use saved correction");
            if (button != null && button.isShown()) found.set(button);
        });
        if ((found.get() != null) != expected) throw new AssertionError("Unexpected saved voice correction visibility");
        return found.get();
    }

    private AlertDialog openSpeechReviewRow(Activity activity, ListView rows, java.lang.reflect.Field confirmField) throws Exception {
        ExecutorService worker = (ExecutorService)routineField(activity.getClass(), "worker").get(activity);
        waitForBackupWork(worker);
        runOnMainSync(() -> rows.performItemClick(rows.getChildAt(0), 0, 0));
        return awaitAppDialog(activity, confirmField);
    }

    private void checkMemoryBackupRoundTrip(Activity activity) throws Exception {
        String fixture = "echo-backup-check-" + java.util.UUID.randomUUID();
        String sourceDatabase = fixture + "-source.db", targetDatabase = fixture + "-target.db";
        String note = "ECHO fixture thyme grows beside the well.";
        GuardianSettings rules = (GuardianSettings)isolatedGuardian(activity, fixture);
        Class<?> chat = activity.getClass();
        StopEpoch stop = (StopEpoch)routineField(chat, "toolStop").get(activity);
        ExecutorService worker = (ExecutorService)routineField(chat, "worker").get(activity);
        java.lang.reflect.Field gateway = routineField(chat, "memoryGateway");
        java.lang.reflect.Field dialog = routineField(chat, "appActionDialog");
        Object originalGateway = gateway.get(activity);
        org.aevora.pocket.guardian.LocalTools guardian = ActionGrantKeys.localTools(stop, null, rules);
        MemoryGateway source = new MemoryGateway(backupFixtureContext(activity, sourceDatabase), guardian);
        MemoryGateway target = new MemoryGateway(backupFixtureContext(activity, targetDatabase), guardian);
        ContentValues file = new ContentValues();
        file.put(MediaStore.MediaColumns.DISPLAY_NAME, fixture + ".echomem");
        file.put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream");
        file.put(MediaStore.MediaColumns.IS_PENDING, 1);
        ContentResolver resolver = activity.getContentResolver();
        Uri backup = resolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), file);
        if (backup == null) throw new AssertionError("Could not create the local backup fixture");
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        try {
            source.remember(note, stop.current());
            String sourceId = source.notes(stop.current()).get(0).id;
            gateway.set(activity, source);
            byte[] exportKey = key.clone();
            deliverBackupPickerResult(activity, true, backup, exportKey);
            waitForBackupWork(worker);
            try (InputStream stream = resolver.openInputStream(backup)) {
                byte[] encrypted = stream.readAllBytes();
                if (!new String(encrypted, 0, Math.min(7, encrypted.length), StandardCharsets.US_ASCII).equals("ECHOMEM")
                        || new String(encrypted, StandardCharsets.ISO_8859_1).contains(note))
                    throw new AssertionError("Backup did not write an encrypted ECHO document");
            }
            if (!Arrays.equals(exportKey, new byte[32])) throw new AssertionError("Export key was retained after saving");

            gateway.set(activity, target);
            String recovery = Base64.getUrlEncoder().withoutPadding().encodeToString(key);
            deliverBackupPickerResult(activity, false, backup, null);
            AlertDialog review = awaitAppDialog(activity, dialog);
            if ((review.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) == 0)
                throw new AssertionError("Restore review does not protect recovery key entry");
            applyFixtureRule(activity, rules, "DELETE", "BLOCK");
            approveBackupFixture(review, recovery);
            waitForBackupWork(worker);
            if (!target.notes(stop.current()).isEmpty()) throw new AssertionError("Blocked restore changed memory");
            applyFixtureRule(activity, rules, "DELETE", "ALLOW");

            deliverBackupPickerResult(activity, false, backup, null);
            String wrongKey = (recovery.startsWith("A") ? "B" : "A") + recovery.substring(1);
            approveBackupFixture(awaitAppDialog(activity, dialog), wrongKey);
            waitForBackupWork(worker);
            if (!target.notes(stop.current()).isEmpty()) throw new AssertionError("Wrong recovery key changed memory");

            deliverBackupPickerResult(activity, false, backup, null);
            approveBackupFixture(awaitAppDialog(activity, dialog), recovery);
            waitForBackupWork(worker);
            List<org.aevora.pocket.memory.MemoryItem> imported = target.notes(stop.current());
            if (imported.size() != 1 || !sourceId.equals(imported.get(0).id) || !note.equals(imported.get(0).text))
                throw new AssertionError("Confirmed restore did not recover the fixture from the local document");
        } finally {
            Arrays.fill(key, (byte)0);
            gateway.set(activity, originalGateway);
            resolver.delete(backup, null, null);
            activity.deleteDatabase(sourceDatabase);
            activity.deleteDatabase(targetDatabase);
            activity.deleteSharedPreferences(fixture);
            activity.deleteDatabase(fixture + ".activity.db");
        }
    }

    private Context backupFixtureContext(Activity activity, String database) {
        return new ContextWrapper(activity.getApplicationContext()) {
            @Override public Context getApplicationContext() { return this; }
            @Override public File getDatabasePath(String name) {
                if (!MemoryStore.DATABASE.equals(name)) throw new IllegalArgumentException(name);
                return super.getDatabasePath(database);
            }
        };
    }

    private void deliverBackupPickerResult(Activity activity, boolean export, Uri backup, byte[] key)
            throws Exception {
        java.lang.reflect.Method open = activity.getClass().getDeclaredMethod("openBackupPicker", boolean.class, byte[].class);
        open.setAccessible(true);
        String expected = export ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT;
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                return expected.equals(intent.getAction())
                    ? new ActivityResult(Activity.RESULT_OK, new Intent().setData(backup)) : null;
            }
        };
        addMonitor(monitor);
        try { runOnMainSync(() -> invokeFixture(open, activity, export, key)); }
        finally { removeMonitor(monitor); }
        waitForIdleSync();
    }

    private void approveBackupFixture(AlertDialog review, String recovery) {
        runOnMainSync(() -> {
            find(review.getWindow().getDecorView(), EditText.class, null).setText(recovery);
            review.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        });
    }

    private void waitForBackupWork(ExecutorService worker) throws Exception {
        worker.submit(() -> {}).get(8, TimeUnit.SECONDS);
        waitForIdleSync();
    }

    private boolean hasDocument(Object sources, String id) throws ReflectiveOperationException {
        for (Object source : (Iterable<?>)sources) {
            if (id.equals(source.getClass().getField("sourceId").get(source))) return true;
        }
        return false;
    }

    private void checkPlan(Activity activity, View root) throws Exception {
        AlertDialog cancelled = requestPlan(activity, root);
        runOnMainSync(() -> cancelled.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
        waitForReply(root, "Plan cancelled.", 6000, true);
        AlertDialog approved = requestPlan(activity, root);
        runOnMainSync(() -> approved.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
        waitForReply(root, "1. 42\n2. 56", 12000, true);
        sendPrompt(root, "/draft plan Multiply 9 by 6 and then find 42 minus 3.");
        AlertDialog drafted = awaitPlan(activity, root, 95_000);
        runOnMainSync(() -> {
            if (!findResponse(root).getText().toString().contains("Review the steps"))
                throw new AssertionError("Drafted plan ran before review");
            drafted.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        });
        waitForReply(root, "1. 54\n2. 39", 12000, true);
    }

    private AlertDialog requestPlan(Activity activity, View root) throws Exception {
        sendPrompt(root, "/sequence\ncalculate 6*7\ncalculate 7*8");
        return awaitPlan(activity, root);
    }

    private void sendPrompt(View root, String question) {
        runOnMainSync(() -> {
            find(root, EditText.class, null).setText(question);
            find(root, Button.class, "Send").performClick();
        });
    }

    private AlertDialog awaitPlan(Activity activity, View root) throws Exception {
        return awaitPlan(activity, root, 6000);
    }

    private AlertDialog awaitPlan(Activity activity, View root, long timeout) throws Exception {
        java.lang.reflect.Field field = activity.getClass().getDeclaredField("planDialog");
        field.setAccessible(true);
        long deadline = SystemClock.elapsedRealtime() + timeout;
        while (SystemClock.elapsedRealtime() < deadline) {
            waitForIdleSync();
            AlertDialog dialog = (AlertDialog)field.get(activity);
            if (dialog != null && dialog.isShowing()) return dialog;
            AtomicReference<String> response = new AtomicReference<>();
            runOnMainSync(() -> response.set(findResponse(root).getText().toString()));
            if (response.get().contains("could not draft the plan") || response.get().contains("Action review is unavailable"))
                throw new AssertionError("Plan drafting failed: " + response.get());
            SystemClock.sleep(80);
        }
        AtomicReference<String> error = new AtomicReference<>();
        AlertDialog routine = (AlertDialog)routineField(activity.getClass(), "routineEditor").get(activity);
        runOnMainSync(() -> {
            if (routine != null && routine.isShowing()) {
                View form = routine.getWindow().getDecorView();
                EditText steps = findEditable(form, "Use calculate, timer, alarm, map, calendar or open app, one per line. Use {name} for a number or timer input.");
                if (steps != null && steps.getError() != null) {
                    error.set(steps.getError().toString());
                    return;
                }
            }
            error.set(findResponse(root).getText().toString());
        });
        throw new AssertionError("Plan approval missing: " + error.get());
    }

    private void checkRoutines(Activity activity, View root, boolean draftOnly) throws Exception {
        String name = "Test routine " + java.util.UUID.randomUUID().toString().substring(0, 8);
        Class<?> storage = activity.getClassLoader().loadClass("org.aevora.pocket.RoutineStore");
        Class<?> entry = activity.getClassLoader().loadClass(storage.getName() + "$Routine");
        java.lang.reflect.Constructor<?> constructor = storage.getDeclaredConstructor(Context.class);
        constructor.setAccessible(true);
        java.lang.reflect.Method findRoutine = storage.getDeclaredMethod("named", String.class);
        findRoutine.setAccessible(true);
        java.lang.reflect.Method delete = storage.getDeclaredMethod("delete", entry);
        delete.setAccessible(true);
        java.lang.reflect.Method editor = activity.getClass().getDeclaredMethod("editRoutine", entry, Runnable.class);
        editor.setAccessible(true);
        try (AutoCloseable db = (AutoCloseable)constructor.newInstance(activity)) {
            try {
                if (routineHandoffOnly) {
                    checkRoutineApp(activity, root, editor, db, findRoutine, name, false);
                    return;
                }
                saveDraftedRoutine(activity, root, editor, db, findRoutine, name);
                Object saved = findRoutine.invoke(db, name);
                if (saved == null) throw new AssertionError("Approved routine was not saved");
                checkRoutineTimer(activity, root, name, true);
                saveRoutineInEditor(activity, root, editor, saved, name, "calculate 7*8\ncalculate 9*9");
                checkSpokenRoutineEdit(activity, root, db, findRoutine, editor, name);
                if (draftOnly) {
                    checkRoutineApp(activity, root, editor, db, findRoutine, name, true);
                    checkRoutineAlarm(activity, root, editor, db, findRoutine, name);
                    checkRoutineMaps(activity, root, editor, db, findRoutine, name);
                    checkRoutineCalendar(activity, root, editor, db, findRoutine, name);
                    return;
                }
                sendPrompt(root, "run routine " + name.toUpperCase(java.util.Locale.ROOT));
                AlertDialog cancelled = awaitPlan(activity, root);
                runOnMainSync(() -> cancelled.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
                waitForReply(root, "Plan cancelled.", 6000, true);
                sendPrompt(root, "/routine " + name);
                AlertDialog approved = awaitPlan(activity, root);
                runOnMainSync(() -> approved.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
                waitForReply(root, "1. 56\n2. 81\n3. 21", 6000, true);
                checkRoutineReminder(activity, root, db, findRoutine, name);
                checkRoutineRestart(activity, root, db, findRoutine, name);
                checkOneTimeRoutineReminder(activity, root, db, findRoutine, name);
                checkSpokenRoutineReminder(activity, root, db, findRoutine, name);
                saveRoutineInEditor(activity, root, editor, findRoutine.invoke(db, name), name,
                    "calculate {copies}*7\ncalculate {copies}+1");
                sendPrompt(root, "run routine " + name);
                AlertDialog values = awaitPlan(activity, root);
                runOnMainSync(() -> {
                    View form = values.getWindow().getDecorView();
                    EditText number = find(form, EditText.class, null);
                    if (number == null || !"copies (number)".contentEquals(number.getHint()))
                        throw new AssertionError("A saved parameter was not prompted");
                    number.setText("6");
                    values.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                });
                AlertDialog run = awaitPlan(activity, root);
                runOnMainSync(() -> {
                    if (!"Run routine".contentEquals(run.getButton(DialogInterface.BUTTON_POSITIVE).getText()))
                        throw new AssertionError("Parameter entry bypassed final review");
                    run.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                });
                waitForReply(root, "1. 42\n2. 7", 6000, true);
                saveRoutineInEditor(activity, root, editor, findRoutine.invoke(db, name), name, "timer {break_time}");
                checkRoutineTimer(activity, root, name, false);
                checkRoutineApp(activity, root, editor, db, findRoutine, name, true);
                checkRoutineAlarm(activity, root, editor, db, findRoutine, name);
                checkRoutineMaps(activity, root, editor, db, findRoutine, name);
                checkRoutineCalendar(activity, root, editor, db, findRoutine, name);
            } finally {
                Object saved = findRoutine.invoke(db, name);
                if (saved != null) {
                    String id = (String)routineField(entry, "id").get(saved);
                    delete.invoke(db, saved);
                    Class<?> alarm = activity.getClassLoader().loadClass("org.aevora.pocket.RoutineAlarm");
                    java.lang.reflect.Method changed = alarm.getDeclaredMethod("changed", Context.class, String.class);
                    changed.setAccessible(true);
                    changed.invoke(null, activity, id);
                }
            }
        }
    }

    private void checkRoutineCalendar(Activity activity, View root, java.lang.reflect.Method edit, Object db,
                                      java.lang.reflect.Method findRoutine, String name) throws Exception {
        saveRoutineInEditor(activity, root, edit, findRoutine.invoke(db, name), name, "calculate 6*7");
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field editorField = routineField(chat, "routineEditor");
        java.lang.reflect.Field confirmation = routineField(chat, "appActionDialog");
        List<Intent> handoffs = new CopyOnWriteArrayList<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!Intent.ACTION_INSERT.equals(intent.getAction())
                        || !android.provider.CalendarContract.Events.CONTENT_URI.equals(intent.getData())) return null;
                handoffs.add(new Intent(intent));
                return new ActivityResult(Activity.RESULT_OK, null);
            }
        };
        addMonitor(monitor);
        try {
            sendPrompt(root, "Add a Calendar draft called Workshop for 2027-02-18 at 14:15 for 25 minutes to routine " + name);
            AlertDialog editor = awaitAppDialog(activity, editorField);
            AlertDialog draft = awaitAppDialog(activity, confirmation);
            runOnMainSync(() -> draft.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            awaitRoutineDraft(draft);
            runOnMainSync(() -> editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            AlertDialog save = awaitPlan(activity, root);
            runOnMainSync(() -> save.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForReply(root, "Routine saved.", 6000, true);
            for (boolean open : new boolean[]{false, true}) {
                sendPrompt(root, "run routine " + name);
                AlertDialog review = awaitPlan(activity, root);
                runOnMainSync(() -> review.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
                AlertDialog event = awaitAppDialog(activity, confirmation);
                if (!handoffs.isEmpty()) throw new AssertionError("Calendar opened before individual confirmation");
                AtomicReference<String> details = new AtomicReference<>();
                runOnMainSync(() -> {
                    TextView message = event.findViewById(android.R.id.message);
                    details.set(message == null ? "" : message.getText().toString());
                });
                String shown = details.get();
                if (!shown.contains("Workshop") || !shown.contains("18 Feb 2027") || !shown.contains("14:15")
                        || !shown.contains("14:40") || !shown.contains(java.time.ZoneId.systemDefault().getId())) {
                    runOnMainSync(event::dismiss);
                    throw new AssertionError("Calendar confirmation omitted exact fields: " + shown);
                }
                runOnMainSync(() -> event.getButton(open ? DialogInterface.BUTTON_POSITIVE : DialogInterface.BUTTON_NEGATIVE).performClick());
                waitForReply(root, open ? "Calendar draft opened." : "Calendar draft cancelled.", 6000, false);
            }
            if (handoffs.size() != 1) throw new AssertionError("Expected one confirmed Calendar handoff");
            Intent event = handoffs.get(0);
            long start = java.time.LocalDateTime.of(2027, 2, 18, 14, 15).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
            if (event.getComponent() == null || !"vnd.android.cursor.dir/event".equals(event.getType())
                    || !"Workshop".equals(event.getStringExtra(android.provider.CalendarContract.Events.TITLE))
                    || event.getLongExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, -1) != start
                    || event.getLongExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, -1) != start + 25 * 60_000L
                    || event.getExtras().size() != 3 || event.getClipData() != null)
                throw new AssertionError("Calendar editor did not receive the exact reviewed event");
        } finally {
            removeMonitor(monitor);
        }
    }

    private void checkRoutineMaps(Activity activity, View root, java.lang.reflect.Method edit, Object db,
                                  java.lang.reflect.Method findRoutine, String name) throws Exception {
        String place = "Largo do Carmo, Lisboa & café";
        String origin = "Westminster Abbey";
        String postcode = "SW1A 1AA";
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field editorField = routineField(chat, "routineEditor");
        java.lang.reflect.Field confirmation = routineField(chat, "appActionDialog");
        java.lang.reflect.Field privacy = routineField(chat, "phonePrivacy");
        Object originalPrivacy = privacy.get(activity);
        java.lang.reflect.Constructor<?> create = originalPrivacy.getClass().getDeclaredConstructor(Context.class, String.class);
        create.setAccessible(true);
        String fixture = "echo.routine.map." + java.util.UUID.randomUUID();
        SharedPreferences lock = activity.getSharedPreferences(fixture, Context.MODE_PRIVATE);
        List<Intent> handoffs = new CopyOnWriteArrayList<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!Intent.ACTION_VIEW.equals(intent.getAction()) || intent.getData() == null) return null;
                android.net.Uri uri = intent.getData();
                if (!"geo".equals(uri.getScheme()) && !"/maps/dir/".equals(uri.getPath())) return null;
                handoffs.add(new Intent(intent));
                return new ActivityResult(Activity.RESULT_OK, null);
            }
        };
        addMonitor(monitor);
        try {
            privacy.set(activity, create.newInstance(activity, fixture));
            saveRoutineInEditor(activity, root, edit, findRoutine.invoke(db, name), name, "map show map for " + place);
            sendPrompt(root, "Add walking directions from " + origin + " to postcode " + postcode + " to routine " + name);
            AlertDialog editor = awaitAppDialog(activity, editorField);
            AlertDialog draft = awaitAppDialog(activity, confirmation);
            runOnMainSync(() -> draft.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            awaitRoutineDraft(draft);
            runOnMainSync(() -> editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            AlertDialog save = awaitPlan(activity, root);
            runOnMainSync(() -> save.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForReply(root, "Routine saved.", 6000, true);
            for (boolean allow : new boolean[]{false, true}) {
                sendPrompt(root, "run routine " + name);
                AlertDialog review = awaitPlan(activity, root);
                runOnMainSync(() -> review.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
                AlertDialog search = awaitAppDialog(activity, confirmation);
                if (!handoffs.isEmpty()) throw new AssertionError("Search went to Maps before confirmation");
                lock.edit().putBoolean("phoneOnly", !allow).commit();
                runOnMainSync(() -> {
                    TextView message = search.findViewById(android.R.id.message);
                    if (message == null || !message.getText().toString().contains(place))
                        throw new AssertionError("Map review omitted the exact search");
                    search.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                });
                waitForReply(root, allow ? "Map search opened." : "Phone-only lock blocks map handoffs.", 6000, false);
                lock.edit().putBoolean("phoneOnly", false).commit();
            }
            if (handoffs.size() != 1) throw new AssertionError("Expected one confirmed search and no unapproved route");
            continueRoutineFromChat(activity, root,
                getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES));
            AlertDialog directions = awaitAppDialog(activity, confirmation);
            if (handoffs.size() != 1) throw new AssertionError("Continuing skipped the directions confirmation");
            runOnMainSync(() -> {
                TextView message = directions.findViewById(android.R.id.message);
                String shown = message == null ? "" : message.getText().toString();
                if (!shown.contains(origin) || !shown.contains(postcode) || !shown.contains("Walking"))
                    throw new AssertionError("Route review omitted exact details: " + shown);
                directions.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            waitForReply(root, "Destination opened in Maps.", 6000, false);
            if (handoffs.size() != 2) throw new AssertionError("Expected one confirmed directions request");
            Intent search = handoffs.get(0), route = handoffs.get(1);
            if (search.getComponent() == null || !"geo:0,0?q=".concat(android.net.Uri.encode(place)).equals(search.getDataString())
                    || route.getComponent() == null || !"com.google.android.apps.maps".equals(route.getComponent().getPackageName())
                    || !"1".equals(route.getData().getQueryParameter("api"))
                    || !postcode.equals(route.getData().getQueryParameter("destination"))
                    || !origin.equals(route.getData().getQueryParameter("origin"))
                    || !"walking".equals(route.getData().getQueryParameter("travelmode"))
                    || route.getData().getQueryParameterNames().size() != 4
                    || route.getExtras() != null || route.getClipData() != null)
                throw new AssertionError("Android did not receive the exact reviewed map requests");
        } finally {
            removeMonitor(monitor);
            privacy.set(activity, originalPrivacy);
            activity.deleteSharedPreferences(fixture);
        }
    }

    private void checkRoutineAlarm(Activity activity, View root, java.lang.reflect.Method edit, Object db,
                                   java.lang.reflect.Method findRoutine, String name) throws Exception {
        saveRoutineInEditor(activity, root, edit, findRoutine.invoke(db, name), name, "calculate 6*7");
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field editorField = routineField(chat, "routineEditor");
        java.lang.reflect.Field confirmation = routineField(chat, "appActionDialog");
        List<Intent> opened = new CopyOnWriteArrayList<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!android.provider.AlarmClock.ACTION_SET_ALARM.equals(intent.getAction())) return null;
                opened.add(new Intent(intent));
                return new ActivityResult(Activity.RESULT_OK, null);
            }
        };
        addMonitor(monitor);
        try {
            sendPrompt(root, "Add set an alarm for 7:25 am on weekdays called Studio to routine " + name);
            AlertDialog editor = awaitAppDialog(activity, editorField);
            AlertDialog draft = awaitAppDialog(activity, confirmation);
            runOnMainSync(() -> draft.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            awaitRoutineDraft(draft);
            runOnMainSync(() -> editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            AlertDialog save = awaitPlan(activity, root);
            runOnMainSync(() -> save.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForReply(root, "Routine saved.", 6000, true);
            for (boolean approve : new boolean[]{false, true}) {
                sendPrompt(root, "run routine " + name);
                AlertDialog review = awaitPlan(activity, root);
                runOnMainSync(() -> review.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
                AlertDialog alarm = awaitAppDialog(activity, confirmation);
                waitForReply(root, "1. 42", 6000, false);
                if (!opened.isEmpty()) throw new AssertionError("Alarm reached Clock before its separate confirmation");
                runOnMainSync(() -> {
                    TextView message = alarm.findViewById(android.R.id.message);
                    String shown = message == null ? "" : message.getText().toString();
                    if (!shown.contains("07:25") || !shown.contains("Weekdays") || !shown.contains("Studio"))
                        throw new AssertionError("Alarm review did not show the requested details: " + shown);
                    alarm.getButton(approve ? DialogInterface.BUTTON_POSITIVE : DialogInterface.BUTTON_NEGATIVE).performClick();
                });
                waitForReply(root, approve ? "Alarm request sent" : "Alarm cancelled.", 6000, false);
            }
            if (opened.size() != 1) throw new AssertionError("Expected one confirmed alarm handoff");
            Intent alarm = opened.get(0);
            if (alarm.getComponent() == null || alarm.getData() != null
                    || alarm.getIntExtra(android.provider.AlarmClock.EXTRA_HOUR, -1) != 7
                    || alarm.getIntExtra(android.provider.AlarmClock.EXTRA_MINUTES, -1) != 25
                    || !Arrays.asList(2, 3, 4, 5, 6).equals(alarm.getIntegerArrayListExtra(android.provider.AlarmClock.EXTRA_DAYS))
                    || !"Studio".equals(alarm.getStringExtra(android.provider.AlarmClock.EXTRA_MESSAGE))
                    || alarm.getBooleanExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true))
                throw new AssertionError("Clock did not receive the exact reviewed alarm with its UI enabled");
        } finally {
            removeMonitor(monitor);
        }
    }

    private void checkRoutineApp(Activity activity, View root, java.lang.reflect.Method edit, Object db,
                                 java.lang.reflect.Method findRoutine, String name, boolean draftSteps) throws Exception {
        String target = "com.android.settings";
        Object existing = findRoutine.invoke(db, name);
        String expected = "calculate 6*7\nopen app " + target + "\ncalculate 3*7\ntimer 120s";
        saveRoutineInEditor(activity, root, edit, existing, name, draftSteps ? "calculate 6*7" : expected);
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field editorField = routineField(chat, "routineEditor");
        java.lang.reflect.Field appField = routineField(chat, "appActionDialog");
        List<Intent> opened = new CopyOnWriteArrayList<>();
        List<Intent> timers = new CopyOnWriteArrayList<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (android.provider.AlarmClock.ACTION_SET_TIMER.equals(intent.getAction())) {
                    timers.add(new Intent(intent));
                    return new ActivityResult(Activity.RESULT_OK, null);
                }
                if (intent.getComponent() == null || !target.equals(intent.getComponent().getPackageName())) return null;
                opened.add(new Intent(intent));
                return null;
            }
        };
        addMonitor(monitor);
        try {
            if (draftSteps) {
                sendPrompt(root, "Add open Settings, then multiply 3 by 7, then set a two minute timer to routine " + name);
                AlertDialog editor = awaitAppDialog(activity, editorField);
                AlertDialog draft = awaitAppDialog(activity, appField);
                runOnMainSync(() -> draft.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
                awaitRoutineDraft(draft);
                runOnMainSync(() -> editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
                AlertDialog save = awaitPlan(activity, root);
                runOnMainSync(() -> save.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
                waitForReply(root, "Routine saved.", 6000, true);
            }
            Object stored = findRoutine.invoke(db, name);
            String saved = (String)routineField(stored.getClass(), "sequence").get(stored);
            if (!expected.replace(" ", "").equals(saved.replace(" ", "")) || !opened.isEmpty())
                throw new AssertionError("Saving did not pin the app without launching it: " + saved);
            for (boolean approve : new boolean[]{false, true}) {
                sendPrompt(root, "run routine " + name);
                AlertDialog review = awaitPlan(activity, root);
                runOnMainSync(() -> review.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
                AlertDialog app = awaitAppDialog(activity, appField);
                waitForReply(root, "1. 42", 6000, false);
                if (!opened.isEmpty()) throw new AssertionError("Routine review launched the app before confirmation");
                runOnMainSync(() -> {
                    if (find(app.getWindow().getDecorView(), TextView.class, target) == null)
                        throw new AssertionError("Separate confirmation omitted the exact package");
                    app.getButton(approve ? DialogInterface.BUTTON_POSITIVE : DialogInterface.BUTTON_NEGATIVE).performClick();
                });
                waitForReply(root, approve ? "Opened " : "App launch cancelled.", 6000, false);
            }
            android.app.UiAutomation ui = getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            awaitForegroundPackage(ui, target);
            if (!timers.isEmpty()) throw new AssertionError("Clock ran while Android Settings was open");
            try (InputStream result = new android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(
                    "am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "
                        + "-f 0x10200000 -n org.aevora.pocket/.Chat"))) {
                String launch = new String(result.readAllBytes(), StandardCharsets.UTF_8);
                if (!launch.contains("Status: ok")) throw new AssertionError("Could not reopen ECHO: " + launch);
            }
            awaitForegroundPackage(ui, activity.getPackageName());
            continueRoutineFromChat(activity, root, ui);
            AlertDialog timer = awaitTimer(activity, root);
            waitForReply(root, "3. 21", 6000, false);
            if (!timers.isEmpty()) throw new AssertionError("Continuing the routine skipped Clock confirmation");
            runOnMainSync(() -> timer.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForReply(root, "Timer sent", 6000, false);
            if (timers.size() != 1 || timers.get(0).getIntExtra(android.provider.AlarmClock.EXTRA_LENGTH, -1) != 120)
                throw new AssertionError("The wrong timer reached Clock");
            if (opened.size() != 1 || !Intent.ACTION_MAIN.equals(opened.get(0).getAction())
                    || !opened.get(0).hasCategory(Intent.CATEGORY_LAUNCHER)
                    || opened.get(0).getExtras() != null || opened.get(0).getData() != null)
                throw new AssertionError("Expected one exact launcher intent with no data");
        } finally {
            removeMonitor(monitor);
        }
    }

    private void awaitWindowFocus(Activity activity) {
        java.util.concurrent.atomic.AtomicBoolean focused = new java.util.concurrent.atomic.AtomicBoolean();
        long deadline = SystemClock.elapsedRealtime() + 8000;
        while (SystemClock.elapsedRealtime() < deadline) {
            runOnMainSync(() -> focused.set(activity.hasWindowFocus()));
            if (focused.get()) return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("ECHO returned to the foreground but its chat window did not regain focus");
    }

    private void continueRoutineFromChat(Activity activity, View root, android.app.UiAutomation ui) throws IOException {
        awaitRoutineWindowFocus(activity, ui);
        waitForIdleSync();
        runOnMainSync(() -> {
            Button resume = find(root, Button.class, "Continue routine");
            if (resume == null || !resume.isShown() || !resume.isEnabled())
                throw new AssertionError("The routine could not resume after ECHO regained focus");
            resume.performClick();
        });
    }

    private void awaitRoutineWindowFocus(Activity activity, android.app.UiAutomation ui) throws IOException {
        try {
            awaitWindowFocus(activity);
        } catch (AssertionError expired) {
            StringBuilder focus = new StringBuilder();
            try (InputStream output = new android.os.ParcelFileDescriptor.AutoCloseInputStream(
                    ui.executeShellCommand("dumpsys window displays"))) {
                for (String line : new String(output.readAllBytes(), StandardCharsets.UTF_8).split("\\r?\\n")) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("mCurrentFocus=") || trimmed.startsWith("mFocusedApp="))
                        focus.append(" · ").append(trimmed);
                }
            }
            throw new AssertionError(expired.getMessage() + " · ECHO task " + activity.getTaskId() + focus, expired);
        }
    }

    private void awaitForegroundPackage(android.app.UiAutomation ui, String expected) {
        long deadline = SystemClock.elapsedRealtime() + 8000;
        while (SystemClock.elapsedRealtime() < deadline) {
            android.view.accessibility.AccessibilityNodeInfo window = ui.getRootInActiveWindow();
            if (window != null && window.getPackageName() != null && expected.contentEquals(window.getPackageName())) return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Foreground app did not become " + expected);
    }

    private void checkSpokenRoutineEdit(Activity activity, View root, Object db, java.lang.reflect.Method findRoutine,
                                        java.lang.reflect.Method openEditor, String name) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field mode = routineField(chat, "voiceMode");
        java.lang.reflect.Field editorField = routineField(chat, "routineEditor");
        java.lang.reflect.Field draftField = routineField(chat, "appActionDialog");
        java.lang.reflect.Method receive = chat.getDeclaredMethod("handleVoiceTranscript", String.class);
        receive.setAccessible(true);
        java.lang.reflect.Method stop = chat.getDeclaredMethod("stopWork");
        stop.setAccessible(true);
        SharedPreferences preferences = activity.getPreferences(Context.MODE_PRIVATE);
        boolean hadReview = preferences.contains("reviewVoicePrompts");
        boolean reviewed = preferences.getBoolean("reviewVoicePrompts", false);
        preferences.edit().putBoolean("reviewVoicePrompts", false).commit();
        Object before = findRoutine.invoke(db, name);
        java.lang.reflect.Field sequence = routineField(before.getClass(), "sequence");
        String original = (String)sequence.get(before);
        try {
            runOnMainSync(() -> speakRoutineFixture(activity, mode, receive, "Edit routine " + name + "."));
            AlertDialog opened = awaitAppDialog(activity, editorField);
            runOnMainSync(() -> {
                if (!name.contentEquals(find(opened.getWindow().getDecorView(), EditText.class, null).getText()))
                    throw new AssertionError("Voice opened the wrong routine");
                invokeFixture(stop, activity);
                if (opened.isShowing()) throw new AssertionError("Stop did not close the routine editor");
                speakRoutineFixture(activity, mode, receive, "Add multiply 3 by 7 to routine " + name);
            });
            AlertDialog editor = awaitAppDialog(activity, editorField);
            AlertDialog draft = awaitAppDialog(activity, draftField);
            runOnMainSync(() -> {
                EditText request = find(draft.getWindow().getDecorView(), EditText.class, null);
                if (!"multiply 3 by 7".contentEquals(request.getText()))
                    throw new AssertionError("The spoken addition was not staged for review");
                draft.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            awaitRoutineDraft(draft);
            if (!original.equals(sequence.get(findRoutine.invoke(db, name))))
                throw new AssertionError("Spoken editing changed the saved routine before approval");
            runOnMainSync(() -> {
                EditText title = find(editor.getWindow().getDecorView(), EditText.class, null);
                EditText steps = (EditText)((ViewGroup)title.getParent()).getChildAt(1);
                if (!(original + "\ncalculate 3*7").replace(" ", "").equals(steps.getText().toString().replace(" ", "")))
                    throw new AssertionError("Spoken editing did not preserve the original steps");
                editor.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            AlertDialog review = awaitPlan(activity, root);
            runOnMainSync(() -> review.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForReply(root, "Routine saved.", 6000, true);
            sendPrompt(root, "run routine " + name);
            AlertDialog run = awaitPlan(activity, root);
            runOnMainSync(() -> run.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForReply(root, "1. 56\n2. 81\n3. 21", 6000, true);

            String saved = (String)sequence.get(findRoutine.invoke(db, name));
            runOnMainSync(() -> speakRoutineFixture(activity, mode, receive, "Move the last step to position one in routine " + name));
            AlertDialog moved = awaitAppDialog(activity, editorField);
            String expected = saved.split("\\R")[2] + "\n" + original;
            runOnMainSync(() -> {
                if (!expected.equals(routineStepField(moved).getText().toString()))
                    throw new AssertionError("Voice did not stage the new step order");
                moved.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            AlertDialog moveReview = awaitPlan(activity, root);
            if (!saved.equals(sequence.get(findRoutine.invoke(db, name))))
                throw new AssertionError("Moving changed routine storage before approval");
            runOnMainSync(() -> moveReview.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForReply(root, "Routine saved.", 6000, true);
            if (!expected.equals(sequence.get(findRoutine.invoke(db, name))))
                throw new AssertionError("Reviewed move did not persist");

            runOnMainSync(() -> speakRoutineFixture(activity, mode, receive, "Remove the last step from routine " + name));
            AlertDialog removed = awaitAppDialog(activity, editorField);
            runOnMainSync(() -> {
                if (!routineStepField(removed).getText().toString().equals(expected.substring(0, expected.lastIndexOf('\n'))))
                    throw new AssertionError("Voice did not stage the requested removal");
                removed.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
            });
            if (!expected.equals(sequence.get(findRoutine.invoke(db, name))))
                throw new AssertionError("Cancelling a removal changed the saved routine");
            saveRoutineInEditor(activity, root, openEditor, findRoutine.invoke(db, name), name, saved);
        } finally {
            SharedPreferences.Editor restore = preferences.edit();
            if (hadReview) restore.putBoolean("reviewVoicePrompts", reviewed);
            else restore.remove("reviewVoicePrompts");
            restore.commit();
        }
    }

    private EditText routineStepField(AlertDialog editor) {
        EditText title = find(editor.getWindow().getDecorView(), EditText.class, null);
        return (EditText)((ViewGroup)title.getParent()).getChildAt(1);
    }

    private void speakRoutineFixture(Activity activity, java.lang.reflect.Field mode, java.lang.reflect.Method receive, String text) {
        try {
            mode.set(activity, enumNamed(mode.getType(), "PROMPT"));
            invokeFixture(receive, activity, text);
        } catch (IllegalAccessException error) { throw new AssertionError(error); }
    }

    private void saveDraftedRoutine(Activity activity, View root, java.lang.reflect.Method editor,
                                    Object db, java.lang.reflect.Method findRoutine, String name) throws Exception {
        java.util.concurrent.CountDownLatch saved = new java.util.concurrent.CountDownLatch(1);
        AtomicReference<AlertDialog> form = new AtomicReference<>();
        AtomicReference<EditText> steps = new AtomicReference<>();
        runOnMainSync(() -> {
            AlertDialog window = (AlertDialog)invokeFixture(editor, activity, null, (Runnable)saved::countDown);
            form.set(window);
            EditText title = find(window.getWindow().getDecorView(), EditText.class, null);
            title.setText(name);
            steps.set((EditText)((ViewGroup)title.getParent()).getChildAt(1));
            steps.get().setText("calculate 5*5");
        });
        java.lang.reflect.Field field = routineField(activity.getClass(), "appActionDialog");
        try {
            runOnMainSync(() -> form.get().getButton(DialogInterface.BUTTON_NEUTRAL).performClick());
            AlertDialog cancelled = awaitAppDialog(activity, field);
            runOnMainSync(() -> {
                find(cancelled.getWindow().getDecorView(), EditText.class, null).setText("Multiply 3 by 7");
                cancelled.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                cancelled.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
                if (!"calculate 5*5".contentEquals(steps.get().getText()))
                    throw new AssertionError("Cancelled drafting changed existing steps");
                form.get().getButton(DialogInterface.BUTTON_NEUTRAL).performClick();
            });
            AlertDialog draft = awaitAppDialog(activity, field);
            runOnMainSync(() -> {
                find(draft.getWindow().getDecorView(), EditText.class, null)
                    .setText("Ask for copies and multiply copies by 9. Then ask for break_time and set a timer for that duration.");
                draft.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            awaitRoutineDraft(draft);
            if (findRoutine.invoke(db, name) != null) throw new AssertionError("Drafting saved a routine before review");
            runOnMainSync(() -> {
                String proposed = steps.get().getText().toString().replace(" ", "");
                if (!"calculate{copies}*9\ntimer{break_time}".equals(proposed))
                    throw new AssertionError("Unexpected proposed routine steps: " + proposed);
                steps.get().setText("calculate {copies}*8\ntimer {break_time}");
                form.get().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            AlertDialog review = awaitPlan(activity, root);
            runOnMainSync(() -> review.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            if (!saved.await(6, TimeUnit.SECONDS)) throw new AssertionError("Routine save timed out");
        } finally {
            runOnMainSync(() -> form.get().dismiss());
        }
    }

    private void awaitRoutineDraft(AlertDialog draft) {
        long deadline = SystemClock.elapsedRealtime() + 95_000;
        AtomicReference<String> draftFailure = new AtomicReference<>();
        while (draft.isShowing() && SystemClock.elapsedRealtime() < deadline) {
            runOnMainSync(() -> {
                if (!draft.isShowing() || !draft.getButton(DialogInterface.BUTTON_POSITIVE).isEnabled()) return;
                TextView message = draft.findViewById(android.R.id.message);
                draftFailure.set(message == null ? "" : message.getText().toString());
            });
            if (draftFailure.get() != null) throw new AssertionError("Routine drafting failed: " + draftFailure.get());
            SystemClock.sleep(80);
        }
        if (draft.isShowing()) throw new AssertionError("Routine draft did not finish");
    }

    private static java.lang.reflect.Field routineField(Class<?> entry, String name) throws NoSuchFieldException {
        java.lang.reflect.Field field = entry.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private void checkRoutineReminder(Activity activity, View root, Object db, java.lang.reflect.Method findRoutine,
                                      String name) throws Exception {
        Object initial = findRoutine.invoke(db, name);
        Class<?> entry = initial.getClass();
        ClassLoader loader = activity.getClassLoader();
        Class<?> alarm = loader.loadClass("org.aevora.pocket.RoutineAlarm");
        Class<?> timeClass = loader.loadClass("org.aevora.pocket.RoutineTime");
        java.lang.reflect.Constructor<?> time = timeClass.getDeclaredConstructor(int.class, int.class);
        time.setAccessible(true);
        java.lang.reflect.Method next = timeClass.getDeclaredMethod("next", java.time.ZonedDateTime.class, long.class);
        next.setAccessible(true);
        java.time.ZoneId zone = java.time.ZoneId.of("Europe/Lisbon");
        java.time.ZonedDateTime spring = java.time.ZonedDateTime.of(2026, 3, 29, 0, 45, 0, 0, zone);
        java.time.ZonedDateTime occurrence = (java.time.ZonedDateTime)next.invoke(time.newInstance(90, 64), spring, Long.MIN_VALUE);
        if (occurrence.getDayOfMonth() != 29 || occurrence.getHour() != 2 || occurrence.getMinute() != 30)
            throw new AssertionError("The skipped DST hour was not resolved");
        java.time.ZonedDateTime afterClaim = (java.time.ZonedDateTime)next.invoke(time.newInstance(90, 64), spring,
            spring.toLocalDate().toEpochDay());
        if (afterClaim.getDayOfMonth() != 5 || afterClaim.getMonthValue() != 4)
            throw new AssertionError("Already delivered weekly slot repeated");

        java.lang.reflect.Method editor = activity.getClass().getDeclaredMethod("editRoutineReminder", entry, Runnable.class);
        editor.setAccessible(true);
        java.time.ZonedDateTime due = java.time.ZonedDateTime.now().minusMinutes(1).withSecond(0).withNano(0);
        java.util.concurrent.CountDownLatch scheduled = new java.util.concurrent.CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                AlertDialog window = (AlertDialog)editor.invoke(activity, initial, (Runnable)scheduled::countDown);
                TimePicker picker = find(window.getWindow().getDecorView(), TimePicker.class, null);
                picker.setHour(due.getHour());
                picker.setMinute(due.getMinute());
                window.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            } catch (ReflectiveOperationException | RuntimeException failure) { error.set(failure); }
        });
        if (error.get() != null) throw new AssertionError(error.get());
        if (!scheduled.await(6, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("Reminder save timed out");
        Object saved = findRoutine.invoke(db, name);
        String id = (String)routineField(entry, "id").get(saved);
        long revision = routineField(entry, "revision").getLong(saved);
        java.lang.reflect.Method existing = alarm.getDeclaredMethod("existingAlarm", Context.class, String.class);
        existing.setAccessible(true);
        if (existing.invoke(null, activity, id) == null) throw new AssertionError("Alarm is missing");

        NotificationManager notifications = activity.getSystemService(NotificationManager.class);
        if (!notifications.areNotificationsEnabled()) throw new AssertionError("Notification permission needed for reminder verification");
        android.net.Uri uri = new android.net.Uri.Builder().scheme("echo-routine").authority("local").appendPath(id).build();
        Intent trigger = new Intent(activity, alarm).setAction("org.aevora.pocket.ROUTINE_DUE").setData(uri)
            .putExtra("routineRevision", revision).putExtra("day", due.toLocalDate().toEpochDay())
            .putExtra("when", due.toInstant().toEpochMilli());
        activity.sendBroadcast(trigger);
        PendingIntent open = null;
        long limit = SystemClock.elapsedRealtime() + 6000;
        while (open == null && SystemClock.elapsedRealtime() < limit) {
            for (android.service.notification.StatusBarNotification item : notifications.getActiveNotifications()) {
                if (id.equals(item.getTag())) open = item.getNotification().contentIntent;
            }
            if (open == null) SystemClock.sleep(100);
        }
        if (open == null) throw new AssertionError("No routine reminder arrived");
        Intent review = new Intent(activity, activity.getClass()).setAction("org.aevora.pocket.REVIEW_ROUTINE")
            .setData(uri).putExtra("routineRevision", revision);
        java.lang.reflect.Method receive = activity.getClass().getDeclaredMethod("onNewIntent", Intent.class);
        receive.setAccessible(true);
        open.send();
        AlertDialog confirmation = awaitPlan(activity, root);
        waitForReply(root, "Review the steps before running them.", 6000, true);
        runOnMainSync(() -> confirmation.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
        waitForReply(root, "Plan cancelled.", 6000, true);
        review.putExtra("routineRevision", revision - 1);
        runOnMainSync(() -> {
            try { receive.invoke(activity, review); }
            catch (ReflectiveOperationException failure) { error.set(failure); }
        });
        if (error.get() != null) throw new AssertionError(error.get());
        waitForReply(root, "This reminder changed. Open Routines to review the current steps.", 6000, true);
    }

    private void checkSpokenRoutineReminder(Activity activity, View root, Object db, java.lang.reflect.Method findRoutine,
                                            String name) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Field review = routineField(chat, "appActionDialog");
        java.lang.reflect.Field mode = routineField(chat, "voiceMode");
        java.lang.reflect.Method receive = chat.getDeclaredMethod("handleVoiceTranscript", String.class);
        receive.setAccessible(true);
        Object before = findRoutine.invoke(db, name);
        java.lang.reflect.Field revision = routineField(before.getClass(), "revision"), time = routineField(before.getClass(), "time");
        long baseline = revision.getLong(before);
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        java.time.LocalDate day = java.time.LocalDate.now(zone).plusDays(2);
        String command = "Remind me to run routine " + name + " on " + day + " at 14:15";
        long expected = day.atTime(14, 15).atZone(zone).toInstant().toEpochMilli();
        SharedPreferences prefs = activity.getPreferences(Context.MODE_PRIVATE);
        boolean hadReview = prefs.contains("reviewVoicePrompts"), reviewed = prefs.getBoolean("reviewVoicePrompts", false);
        prefs.edit().putBoolean("reviewVoicePrompts", false).commit();
        try {
            sendPrompt(root, command);
            AlertDialog cancel = awaitAppDialog(activity, review);
            runOnMainSync(() -> {
                if (!"Save reminder".contentEquals(cancel.getButton(DialogInterface.BUTTON_POSITIVE).getText()))
                    throw new AssertionError("The typed reminder bypassed review");
                cancel.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
            });
            waitForIdleSync();
            if (revision.getLong(findRoutine.invoke(db, name)) != baseline)
                throw new AssertionError("Cancelling modified the routine reminder");
            runOnMainSync(() -> speakRoutineFixture(activity, mode, receive, command));
            AlertDialog confirm = awaitAppDialog(activity, review);
            if (revision.getLong(findRoutine.invoke(db, name)) != baseline)
                throw new AssertionError("The spoken reminder was saved before approval");
            runOnMainSync(() -> confirm.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForReply(root, "Routine reminder saved.", 6000, true);
            Object stored = findRoutine.invoke(db, name), schedule = time.get(stored);
            if (revision.getLong(stored) != baseline + 1 || schedule == null
                    || routineField(schedule.getClass(), "onceAt").getLong(schedule) != expected)
                throw new AssertionError("The reviewed spoken reminder did not save its exact instant");
        } finally {
            SharedPreferences.Editor restore = prefs.edit();
            if (hadReview) restore.putBoolean("reviewVoicePrompts", reviewed);
            else restore.remove("reviewVoicePrompts");
            restore.commit();
        }
    }

    private void checkOneTimeRoutineReminder(Activity activity, View root, Object db,
                                             java.lang.reflect.Method findRoutine, String name) throws Exception {
        Object initial = findRoutine.invoke(db, name);
        Class<?> routine = initial.getClass();
        ClassLoader loader = activity.getClassLoader();
        Class<?> alarm = loader.loadClass("org.aevora.pocket.RoutineAlarm");
        Class<?> timeType = loader.loadClass("org.aevora.pocket.RoutineTime");
        java.lang.reflect.Method editor = activity.getClass().getDeclaredMethod("editRoutineReminder", routine, Runnable.class);
        editor.setAccessible(true);
        java.time.ZonedDateTime tomorrow = java.time.ZonedDateTime.now().plusDays(1).withHour(10).withMinute(35)
            .withSecond(0).withNano(0);
        java.util.concurrent.CountDownLatch saved = new java.util.concurrent.CountDownLatch(1);
        runOnMainSync(() -> {
            AlertDialog window = (AlertDialog)invokeFixture(editor, activity, initial, (Runnable)saved::countDown);
            View form = window.getWindow().getDecorView();
            find(form, Switch.class, "One time").setChecked(true);
            android.widget.DatePicker date = find(form, android.widget.DatePicker.class, null);
            date.updateDate(tomorrow.getYear(), tomorrow.getMonthValue() - 1, tomorrow.getDayOfMonth());
            TimePicker time = find(form, TimePicker.class, null);
            time.setHour(10);
            time.setMinute(35);
            window.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        });
        if (!saved.await(6, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("One-time reminder was not saved");
        java.lang.reflect.Field storedTime = routineField(routine, "time");
        Object dated = findRoutine.invoke(db, name);
        if (routineField(timeType, "onceAt").getLong(storedTime.get(dated)) != tomorrow.toInstant().toEpochMilli())
            throw new AssertionError("Saved time differs from the requested instant");
        String id = (String)routineField(routine, "id").get(dated);
        java.lang.reflect.Method existing = alarm.getDeclaredMethod("existingAlarm", Context.class, String.class);
        existing.setAccessible(true);
        if (existing.invoke(null, activity, id) == null) throw new AssertionError("No one-time alarm registered");
        checkDailyBriefing(activity, name);

        java.lang.reflect.Method make = timeType.getDeclaredMethod("once", long.class);
        java.lang.reflect.Method schedule = db.getClass().getDeclaredMethod("schedule", routine, timeType);
        make.setAccessible(true);
        schedule.setAccessible(true);
        long due = System.currentTimeMillis() - 1000;
        if (!(Boolean)schedule.invoke(db, dated, make.invoke(null, due)))
            throw new AssertionError("Could not set the due-time fixture");
        long revision = routineField(routine, "revision").getLong(findRoutine.invoke(db, name));
        android.net.Uri uri = new android.net.Uri.Builder().scheme("echo-routine").authority("local").appendPath(id).build();
        Intent trigger = new Intent(activity, alarm).setAction("org.aevora.pocket.ROUTINE_DUE").setData(uri)
            .putExtra("routineRevision", revision).putExtra("when", due);
        java.lang.reflect.Method deliver = alarm.getDeclaredMethod("deliver", Context.class, Intent.class);
        deliver.setAccessible(true);
        deliver.invoke(null, activity, new Intent(trigger).putExtra("when", due - 1));
        if (storedTime.get(findRoutine.invoke(db, name)) == null) throw new AssertionError("Mismatched time consumed the reminder");
        activity.sendBroadcast(trigger);
        NotificationManager notifications = activity.getSystemService(NotificationManager.class);
        PendingIntent open = null;
        long deadline = SystemClock.elapsedRealtime() + 5000;
        while (open == null && SystemClock.elapsedRealtime() < deadline) {
            open = findRoutineNotification(notifications, id);
            if (open == null) SystemClock.sleep(80);
        }
        if (open == null || storedTime.get(findRoutine.invoke(db, name)) != null
                || existing.invoke(null, activity, id) != null) throw new AssertionError("One-time delivery did not clear the alarm");
        open.send();
        AlertDialog review = awaitPlan(activity, root);
        runOnMainSync(() -> review.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
        waitForReply(root, "Plan cancelled.", 6000, true);
        dismissRoutineNotification(notifications, id);
        deliver.invoke(null, activity, trigger);
        SystemClock.sleep(250);
        if (findRoutineNotification(notifications, id) != null) throw new AssertionError("One-time notification repeated");
    }

    private void checkBriefingMidnight(Activity activity) throws Exception {
        Class<?> daily = activity.getClassLoader().loadClass("org.aevora.pocket.DailyBriefing");
        java.lang.reflect.Method currentSlot = daily.getDeclaredMethod("isCurrentSlot", int.class, long.class,
            java.time.ZonedDateTime.class);
        currentSlot.setAccessible(true);
        java.time.ZoneId zone = java.time.ZoneId.of("Europe/Lisbon");
        java.time.ZonedDateTime lateEvening = java.time.ZonedDateTime.of(2026, 12, 5, 23, 45, 0, 0, zone);
        long due = lateEvening.toInstant().toEpochMilli();
        if (!Boolean.TRUE.equals(currentSlot.invoke(null, 23 * 60 + 45, due, lateEvening.plusMinutes(10))))
            throw new AssertionError("A late briefing was dropped on the same day");
        if (Boolean.TRUE.equals(currentSlot.invoke(null, 23 * 60 + 45, due, lateEvening.plusMinutes(20))))
            throw new AssertionError("Yesterday's briefing was accepted after midnight");
        if (Boolean.TRUE.equals(currentSlot.invoke(null, 23 * 60 + 45, due, lateEvening.minusMinutes(1))))
            throw new AssertionError("A briefing from the future was accepted");
    }

    private void checkDailyBriefing(Activity activity, String name) throws Exception {
        Class<?> chat = activity.getClass();
        java.lang.reflect.Method open = chat.getDeclaredMethod("showBriefing", int.class);
        java.lang.reflect.Method format = chat.getDeclaredMethod("briefingTime", int.class);
        open.setAccessible(true);
        format.setAccessible(true);
        java.lang.reflect.Field briefing = routineField(chat, "briefing");
        java.lang.reflect.Field voiceMode = routineField(chat, "voiceMode");
        String expected = format.invoke(activity, 10 * 60 + 35) + "   " + name;
        try {
            runOnMainSync(() -> {
                try {
                    voiceMode.set(activity, enumNamed(voiceMode.getType(), "PROMPT"));
                    invokeFixture(open, activity, 0);
                    if (!"OFF".equals(((Enum<?>)voiceMode.get(activity)).name()))
                        throw new AssertionError("Opening the briefing left the prior voice session running");
                } catch (IllegalAccessException error) { throw new AssertionError(error); }
            });
            Dialog today = (Dialog)briefing.get(activity);
            runOnMainSync(() -> {
                View content = today.getWindow().getDecorView();
                if (find(content, TextView.class, expected) != null) throw new AssertionError("Tomorrow's routine appeared today");
                find(content, Button.class, "Tomorrow").performClick();
            });
            long deadline = SystemClock.elapsedRealtime() + 6000;
            AtomicReference<View> entry = new AtomicReference<>();
            while (SystemClock.elapsedRealtime() < deadline && entry.get() == null) {
                runOnMainSync(() -> {
                    try {
                        Dialog tomorrow = (Dialog)briefing.get(activity);
                        entry.set(find(tomorrow.getWindow().getDecorView(), TextView.class, expected));
                    } catch (IllegalAccessException error) { throw new AssertionError(error); }
                });
                if (entry.get() == null) SystemClock.sleep(75);
            }
            if (entry.get() == null) throw new AssertionError("Tomorrow's briefing omitted the saved one-time reminder");
        } finally {
            Dialog shown = (Dialog)briefing.get(activity);
            if (shown != null) runOnMainSync(shown::dismiss);
        }

        Class<?> daily = chat.getClassLoader().loadClass("org.aevora.pocket.DailyBriefing");
        Class<?> slots = chat.getClassLoader().loadClass(daily.getName() + "$Slot");
        java.lang.reflect.Method alarm = daily.getDeclaredMethod("existing", Context.class, slots);
        java.lang.reflect.Method change = daily.getDeclaredMethod("change", Context.class, slots, int.class);
        java.lang.reflect.Method deliver = daily.getDeclaredMethod("deliver", Context.class, Intent.class, java.time.ZonedDateTime.class);
        for (java.lang.reflect.Method method : new java.lang.reflect.Method[]{alarm, change, deliver}) method.setAccessible(true);
        SharedPreferences settings = activity.getSharedPreferences("briefing", Context.MODE_PRIVATE);
        Object slot = enumNamed(slots, "MORNING");
        if (settings.getInt("MORNING", -1) < 0) {
            boolean hadMinute = settings.contains("MORNING");
            try {
                change.invoke(null, activity, slot, 8 * 60);
                long due = settings.getLong("MORNINGAt", -1);
                if (due <= System.currentTimeMillis() || alarm.invoke(null, activity, slot) == null)
                    throw new AssertionError("Enabling the briefing did not schedule a future notification");
                Intent stale = new Intent("org.aevora.pocket.BRIEFING_DUE").putExtra("slot", "MORNING").putExtra("instant", due - 1);
                deliver.invoke(null, activity, stale, java.time.ZonedDateTime.now());
                if (settings.getLong("MORNINGAt", -1) != due) throw new AssertionError("A stale briefing changed the future notification");
            } finally {
                change.invoke(null, activity, slot, -1);
                if (!hadMinute) settings.edit().remove("MORNING").commit();
            }
            if (alarm.invoke(null, activity, slot) != null) throw new AssertionError("Disabling the briefing left its alarm registered");
        }
        ComponentName alias = new ComponentName(activity.getPackageName(), activity.getPackageName() + ".BriefingEntry");
        if (activity.getPackageManager().getActivityInfo(alias, 0).exported)
            throw new AssertionError("The briefing notification entry is externally exported");
    }

    private void checkRoutineRestart(Activity activity, View root, Object db,
                                     java.lang.reflect.Method findRoutine, String name) throws Exception {
        Object initial = findRoutine.invoke(db, name);
        Class<?> entry = initial.getClass();
        Class<?> alarm = activity.getClassLoader().loadClass("org.aevora.pocket.RoutineAlarm");
        java.lang.reflect.Field last = routineField(entry, "lastBoot");
        java.lang.reflect.Method bootCount = alarm.getDeclaredMethod("bootCount", Context.class);
        java.lang.reflect.Method deliver = alarm.getDeclaredMethod("deliverRestart", Context.class, db.getClass(), entry, int.class);
        bootCount.setAccessible(true);
        deliver.setAccessible(true);
        int boot = (Integer)bootCount.invoke(null, activity);
        if (last.getInt(initial) >= 0 || boot < 0) throw new AssertionError("Restart reminder baseline missing");
        changeRoutineRestart(activity, initial);
        Object optedIn = findRoutine.invoke(db, name);
        if (last.getInt(optedIn) != boot || routineField(entry, "time").get(optedIn) == null)
            throw new AssertionError("Opt-in did not preserve the time reminder and establish a boot baseline");
        Class<?> timeType = activity.getClassLoader().loadClass("org.aevora.pocket.RoutineTime");
        java.lang.reflect.Method schedule = db.getClass().getDeclaredMethod("schedule", entry, timeType);
        schedule.setAccessible(true);
        if (!(Boolean)schedule.invoke(db, optedIn, null)) throw new AssertionError("Could not clear the weekly fixture");
        optedIn = findRoutine.invoke(db, name);
        String id = (String)routineField(entry, "id").get(optedIn);
        java.lang.reflect.Method changed = alarm.getDeclaredMethod("changed", Context.class, String.class);
        changed.setAccessible(true);
        changed.invoke(null, activity, id);
        NotificationManager notifications = activity.getSystemService(NotificationManager.class);
        deliver.invoke(null, activity, db, optedIn, boot);
        if (findRoutineNotification(notifications, id) != null)
            throw new AssertionError("Enabling triggered a reminder for the current boot");
        deliver.invoke(null, activity, db, optedIn, boot + 1);
        PendingIntent open = null;
        long deadline = SystemClock.elapsedRealtime() + 5000;
        while (open == null && SystemClock.elapsedRealtime() < deadline) {
            open = findRoutineNotification(notifications, id);
            if (open == null) SystemClock.sleep(80);
        }
        if (open == null || last.getInt(findRoutine.invoke(db, name)) != boot + 1)
            throw new AssertionError("Restart did not post a notification and claim the boot");
        open.send();
        AlertDialog review = awaitPlan(activity, root);
        runOnMainSync(() -> review.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
        waitForReply(root, "Plan cancelled.", 6000, true);
        dismissRoutineNotification(notifications, id);
        deliver.invoke(null, activity, db, optedIn, boot + 1);
        SystemClock.sleep(250);
        if (findRoutineNotification(notifications, id) != null)
            throw new AssertionError("Duplicate restart reminder");
        changeRoutineRestart(activity, findRoutine.invoke(db, name));
        Object disabled = findRoutine.invoke(db, name);
        deliver.invoke(null, activity, db, optedIn, boot + 2);
        if (last.getInt(disabled) >= 0 || findRoutineNotification(notifications, id) != null)
            throw new AssertionError("Disabling the restart reminder did not invalidate previous delivery");
    }

    private void changeRoutineRestart(Activity activity, Object routine) throws Exception {
        java.lang.reflect.Method editor = activity.getClass().getDeclaredMethod("editRestartReminder", routine.getClass(), Runnable.class);
        editor.setAccessible(true);
        java.util.concurrent.CountDownLatch changed = new java.util.concurrent.CountDownLatch(1);
        runOnMainSync(() -> {
            AlertDialog options = (AlertDialog)invokeFixture(editor, activity, routine, (Runnable)changed::countDown);
            options.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        });
        if (!changed.await(6, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("Could not save restart reminder");
    }

    private PendingIntent findRoutineNotification(NotificationManager manager, String id) {
        for (android.service.notification.StatusBarNotification item : manager.getActiveNotifications()) {
            if (id.equals(item.getTag())) return item.getNotification().contentIntent;
        }
        return null;
    }

    private void dismissRoutineNotification(NotificationManager manager, String id) {
        manager.cancel(id, 61);
        long deadline = SystemClock.elapsedRealtime() + 5000;
        while (findRoutineNotification(manager, id) != null) {
            if (SystemClock.elapsedRealtime() >= deadline) throw new AssertionError("Android did not dismiss the test reminder");
            SystemClock.sleep(50);
        }
    }

    private void saveRoutineInEditor(Activity activity, View root, java.lang.reflect.Method editor,
                                     Object previous, String name, String sequence) throws Exception {
        java.util.concurrent.CountDownLatch saved = new java.util.concurrent.CountDownLatch(1);
        AtomicReference<AlertDialog> form = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                AlertDialog dialog = (AlertDialog)editor.invoke(activity, previous, (Runnable)saved::countDown);
                form.set(dialog);
                EditText title = find(dialog.getWindow().getDecorView(), EditText.class, null);
                title.setText(name);
                ((EditText)((ViewGroup)title.getParent()).getChildAt(1)).setText(sequence);
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            } catch (ReflectiveOperationException | RuntimeException error) { failure.set(error); }
        });
        try {
            if (failure.get() != null) throw new AssertionError(failure.get());
            AlertDialog review = awaitPlan(activity, root);
            runOnMainSync(() -> review.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            if (!saved.await(6, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("Routine save timed out");
        } finally {
            if (form.get() != null) runOnMainSync(() -> form.get().dismiss());
        }
    }

    private void checkTimer(Activity activity, View root) throws ReflectiveOperationException {
        AtomicReference<Intent> launched = new AtomicReference<>();
        java.util.concurrent.atomic.AtomicInteger launches = new java.util.concurrent.atomic.AtomicInteger();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!android.provider.AlarmClock.ACTION_SET_TIMER.equals(intent.getAction())) return null;
                launched.set(new Intent(intent));
                launches.incrementAndGet();
                return new ActivityResult(Activity.RESULT_OK, null);
            }
        };
        addMonitor(monitor);
        try {
            AlertDialog cancelled = requestTimer(activity, root);
            runOnMainSync(() -> cancelled.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
            waitForIdleSync();
            if (launches.get() != 0) throw new AssertionError("Timer launched after Cancel");

            AlertDialog stopped = requestTimer(activity, root);
            runOnMainSync(() -> find(root, Button.class, "Stop").performClick());
            waitForIdleSync();
            if (stopped.isShowing() || launches.get() != 0) throw new AssertionError("Stop left a timer approval open");

            AlertDialog confirmed = requestTimer(activity, root);
            runOnMainSync(() -> confirmed.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForIdleSync();
            Intent intent = launched.get();
            if (launches.get() != 1 || intent == null || intent.getComponent() == null
                    || intent.getIntExtra(android.provider.AlarmClock.EXTRA_LENGTH, -1) != 120
                    || intent.getBooleanExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)) {
                throw new AssertionError("Expected a single, explicit two-minute Clock intent");
            }
        } finally {
            removeMonitor(monitor);
        }
    }

    private AlertDialog requestTimer(Activity activity, View root) throws ReflectiveOperationException {
        sendPrompt(root, "/timer 2m");
        return awaitTimer(activity, root);
    }

    private void checkRoutineTimer(Activity activity, View root, String name, boolean withNumber) throws Exception {
        List<Intent> launches = new CopyOnWriteArrayList<>();
        ActivityMonitor monitor = new ActivityMonitor() {
            @Override public ActivityResult onStartActivity(Intent intent) {
                if (!android.provider.AlarmClock.ACTION_SET_TIMER.equals(intent.getAction())) return null;
                launches.add(new Intent(intent));
                return new ActivityResult(Activity.RESULT_OK, null);
            }
        };
        addMonitor(monitor);
        try {
            AlertDialog cancelled = reviewRoutineTimer(activity, root, name, "2m", withNumber);
            if (withNumber) waitForReply(root, "1. 64", 6000, false);
            if (!launches.isEmpty()) throw new AssertionError("Routine review launched Clock before separate approval");
            runOnMainSync(() -> cancelled.getButton(DialogInterface.BUTTON_NEGATIVE).performClick());
            waitForReply(root, "Timer cancelled.", 6000, false);
            if (!launches.isEmpty()) throw new AssertionError("Cancelled routine timer launched Clock");

            AlertDialog approved = reviewRoutineTimer(activity, root, name, "3m", withNumber);
            if (!launches.isEmpty()) throw new AssertionError("Routine reused a previous Clock approval");
            runOnMainSync(() -> approved.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
            waitForIdleSync();
            if (launches.size() != 1) throw new AssertionError("Expected one routine Clock handoff");
            Intent intent = launches.get(0);
            if (intent.getComponent() == null || intent.getIntExtra(android.provider.AlarmClock.EXTRA_LENGTH, -1) != 180
                    || intent.getBooleanExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)) {
                throw new AssertionError("Expected an explicit three-minute Clock intent with its UI enabled");
            }
        } finally {
            removeMonitor(monitor);
        }
    }

    private AlertDialog reviewRoutineTimer(Activity activity, View root, String name, String duration, boolean withNumber) throws Exception {
        sendPrompt(root, "run routine " + name);
        AlertDialog values = awaitPlan(activity, root);
        runOnMainSync(() -> {
            View form = values.getWindow().getDecorView();
            if (withNumber) {
                EditText copies = find(form, EditText.class, null);
                if (copies == null || !"copies (number)".contentEquals(copies.getHint()))
                    throw new AssertionError("The drafted routine did not prompt for copies");
                copies.setText("8");
            }
            EditText field = findEditable(form, "break time (duration, e.g. 5m)");
            if (field == null || !"break time (duration, e.g. 5m)".contentEquals(field.getHint()))
                throw new AssertionError("A saved timer did not request its duration");
            field.setText("0s");
            values.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            if (!values.isShowing()) throw new AssertionError("An invalid timer duration reached review");
            field.setText(duration);
            values.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        });
        AlertDialog plan = awaitPlan(activity, root);
        runOnMainSync(() -> plan.getButton(DialogInterface.BUTTON_POSITIVE).performClick());
        return awaitTimer(activity, root);
    }

    private EditText findEditable(View root, String hint) {
        if (root instanceof EditText && hint.equals(String.valueOf(((EditText)root).getHint()))) return (EditText)root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)root;
            for (int i = 0; i < group.getChildCount(); i++) {
                EditText match = findEditable(group.getChildAt(i), hint);
                if (match != null) return match;
            }
        }
        return null;
    }

    private AlertDialog awaitTimer(Activity activity, View root) throws ReflectiveOperationException {
        java.lang.reflect.Field field = activity.getClass().getDeclaredField("timerDialog");
        field.setAccessible(true);
        long deadline = SystemClock.elapsedRealtime() + 6000;
        while (SystemClock.elapsedRealtime() < deadline) {
            waitForIdleSync();
            AlertDialog dialog = (AlertDialog)field.get(activity);
            if (dialog != null && dialog.isShowing()) return dialog;
            SystemClock.sleep(80);
        }
        AtomicReference<String> status = new AtomicReference<>();
        runOnMainSync(() -> status.set(findResponse(root).getText().toString()));
        throw new AssertionError("Timer approval missing: " + status.get());
    }

    private void verifyPrompt(View root, String question, String expected) {
        runOnMainSync(() -> {
            find(root, EditText.class, null).setText(question);
            find(root, Button.class, "Send").performClick();
        });
        waitForReply(root, expected, 6000, true);
    }

    private void waitForReply(View root, String expected, long timeout, boolean exact) {
        AtomicReference<String> answer = new AtomicReference<>("");
        long deadline = SystemClock.elapsedRealtime() + timeout;
        do {
            runOnMainSync(() -> answer.set(findResponse(root).getText().toString()));
            if (exact ? expected.equals(answer.get())
                    : answer.get().toLowerCase(java.util.Locale.ROOT).contains(expected.toLowerCase(java.util.Locale.ROOT))) return;
            SystemClock.sleep(100);
        } while (SystemClock.elapsedRealtime() < deadline);
        throw new AssertionError("Expected " + expected + ", got " + answer.get());
    }

    private void checkGuardianKey() throws Exception {
        ClassLoader loader = getTargetContext().getClassLoader();
        String pkg = "org.aevora.pocket.guardian.";
        Class<?> stopType = loader.loadClass(pkg + "StopEpoch");
        Object stop = stopType.getDeclaredConstructor().newInstance();
        Class<?> keys = loader.loadClass(pkg + "ActionGrantKeys");
        java.lang.reflect.Method open = keys.getDeclaredMethod("open", String.class, stopType);
        open.setAccessible(true);
        String alias = "echo.guardian.instrumentation." + java.util.UUID.randomUUID();
        java.security.KeyStore store = java.security.KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        try {
            Object ledger = open.invoke(null, alias, stop);
            Class<?> type = ledger.getClass();
            Class<?> category = loader.loadClass(pkg + "ActionCategory");
            Object compute = category.getField("COMPUTE").get(null);
            java.lang.reflect.Method issue = type.getDeclaredMethod("issue", String.class, String.class,
                long.class, long.class, category, String.class, java.util.Map.class, String.class, java.util.Set.class);
            issue.setAccessible(true);
            java.util.Map<String, Object> args = java.util.Collections.singletonMap("expression", "6*7");
            java.util.Set<?> targets = java.util.Collections.emptySet();
            Object grant = issue.invoke(ledger, "check", null, 0, 10_000, compute, "calc", args, null, targets);
            java.lang.reflect.Method redeem = type.getDeclaredMethod("redeem", grant.getClass(), String.class,
                String.class, String.class, java.util.Map.class, String.class, java.util.Set.class);
            redeem.setAccessible(true);
            assertGrantResult("SCOPE", redeem.invoke(ledger, grant, "check", null, "calc",
                java.util.Collections.singletonMap("expression", "7*7"), null, targets));
            assertGrantResult("REDEEMED", redeem.invoke(ledger, grant, "check", null, "calc", args, null, targets));
            assertGrantResult("USED", redeem.invoke(ledger, grant, "check", null, "calc", args, null, targets));
            stopType.getMethod("trigger").invoke(stop);
            assertGrantResult("STOPPED", redeem.invoke(ledger, grant, "check", null, "calc", args, null, targets));
        } finally {
            if (store.containsAlias(alias)) store.deleteEntry(alias);
        }
    }

    private static void assertGrantResult(String expected, Object actual) {
        if (!expected.equals(String.valueOf(actual))) throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    private void checkHistory() throws Exception {
        Context context = getTargetContext();
        ClassLoader loader = context.getClassLoader();
        Class<?> history = loader.loadClass("org.aevora.pocket.ChatHistory");
        Class<?> modelType = loader.loadClass("org.aevora.pocket.ChatModel");
        Object llama = modelType.getEnumConstants()[0], qwen = modelType.getEnumConstants()[1];
        java.lang.reflect.Constructor<?> open = history.getDeclaredConstructor(Context.class,String.class);
        java.lang.reflect.Method add = history.getDeclaredMethod("add",modelType,String.class,String.class);
        java.lang.reflect.Method list = history.getDeclaredMethod("list",modelType);
        java.lang.reflect.Method clear = history.getDeclaredMethod("clear",modelType);
        open.setAccessible(true); add.setAccessible(true); list.setAccessible(true); clear.setAccessible(true);
        String filename = "test-chat-history-" + java.util.UUID.randomUUID() + ".db";
        try {
            try (AutoCloseable db = (AutoCloseable)open.newInstance(context,filename)) {
                add.invoke(db,llama,"One model","One answer");
                add.invoke(db,qwen,"Other model","Other answer");
            }
            try (AutoCloseable db = (AutoCloseable)open.newInstance(context,filename)) {
                java.util.List<?> turns = (java.util.List<?>) list.invoke(db,llama);
                if (turns.size()!=1) throw new AssertionError("Expected one saved Llama turn");
                java.lang.reflect.Field answer = turns.get(0).getClass().getDeclaredField("answer");
                answer.setAccessible(true);
                if (!"One answer".equals(answer.get(turns.get(0)))) throw new AssertionError("Saved answer did not survive reopening");
                add.invoke(db,llama,"Another prompt","Another answer");
                java.lang.reflect.Method forget=history.getDeclaredMethod("forget",modelType,turns.get(0).getClass());
                forget.setAccessible(true);
                forget.invoke(db,llama,turns.get(0));
                java.util.List<?> remaining=(java.util.List<?>)list.invoke(db,llama);
                if(remaining.size()!=1 || !"Another answer".equals(answer.get(remaining.get(0)))) {
                    throw new AssertionError("Forgetting an exchange affected a sibling turn");
                }
                clear.invoke(db,llama);
                if (!((java.util.List<?>)list.invoke(db,llama)).isEmpty()
                    || ((java.util.List<?>)list.invoke(db,qwen)).size()!=1) {
                    throw new AssertionError("Clear affected the wrong model history");
                }
            }
        } finally {
            context.deleteDatabase(filename);
        }
    }
    private TextView findResponse(View root) {
        return root.findViewWithTag("latestReply");
    }

    private void checkWorkshop(Activity activity) throws ReflectiveOperationException {
        Class<?> type = activity.getClassLoader().loadClass("org.aevora.pocket.Pet$Sprite");
        java.lang.reflect.Constructor<?> constructor = type.getDeclaredConstructor(Context.class);
        constructor.setAccessible(true);
        View sprite = (View) constructor.newInstance(activity);
        sprite.layout(0, 0, 360, 230);
        java.lang.reflect.Field project = type.getDeclaredField("project");
        java.lang.reflect.Field start = type.getDeclaredField("buildStarted");
        java.lang.reflect.Method frame = type.getDeclaredMethod("drawFrame", android.graphics.Canvas.class, long.class);
        project.setAccessible(true);
        start.setAccessible(true);
        frame.setAccessible(true);
        start.setLong(sprite, 1000);
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(360, 230,
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
        java.util.HashSet<Integer> completed = new java.util.HashSet<>();
        android.graphics.Bitmap activities = android.graphics.Bitmap.createBitmap(1440, 460,
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas activityBoard = new android.graphics.Canvas(activities);
        activityBoard.drawColor(0xff20262c);
        int[] pixels = new int[160 * 150];
        for (int i = 0; i < 11; i++) {
            project.setInt(sprite, i);
            bitmap.eraseColor(0);
            frame.invoke(sprite, canvas, 1220L);
            bitmap.getPixels(pixels,0,160,190,65,160,150);
            int early = java.util.Arrays.hashCode(pixels);
            bitmap.eraseColor(0);
            frame.invoke(sprite, canvas, 4800L);
            bitmap.getPixels(pixels,0,160,190,65,160,150);
            int late = java.util.Arrays.hashCode(pixels);
            if (early == late || !completed.add(late)) throw new AssertionError("Activity " + i + " did not evolve");
            if (i >= 3) {
                int panel = i - 3, left = panel % 4 * 360, top = panel / 4 * 230;
                activityBoard.drawBitmap(bitmap, null,
                    new android.graphics.Rect(left, top, left + 360, top + 230), null);
            }
        }
        project.setInt(sprite, 2);
        bitmap.eraseColor(0);
        frame.invoke(sprite, canvas, 5300L);
        bitmap.getPixels(pixels,0,160,190,65,160,150);
        if (completed.contains(java.util.Arrays.hashCode(pixels))) throw new AssertionError("The gear did not turn");
        start.setLong(sprite, 0);
        checkSteadyDrag(activity, type, sprite, frame);
        checkPetEdgeReach(activity, type, sprite, frame);
        checkAvatarWalkBounds(activity);
        checkActivityPools(activity);
        checkSpriteMask(activity);
        checkTurning(activity, type, sprite, frame);
        checkCompanions(activity, type, sprite, frame);
        save(activity, activities, "pet-activities.png");
    }

    private void checkAvatarWalkBounds(Activity activity) throws ReflectiveOperationException {
        Class<?> walk = activity.getClassLoader().loadClass("org.aevora.pocket.PetWalk");
        java.lang.reflect.Method choose = walk.getDeclaredMethod("choose",
            int.class, int.class, int.class, int.class, int.class, java.util.Random.class);
        choose.setAccessible(true);
        java.lang.reflect.Field dx = walk.getDeclaredField("dx"), dy = walk.getDeclaredField("dy");
        dx.setAccessible(true);
        dy.setAccessible(true);
        java.util.Random random = new java.util.Random(17);
        boolean left = false, right = false, top = false, bottom = false;
        for (int i = 0; i < 500; i++) {
            Object path = choose.invoke(null, 150, 300, 300, 600, 74, random);
            int x = 150 + dx.getInt(path), y = 300 + dy.getInt(path);
            if (x < 0 || x > 300 || y < 0 || y > 600) throw new AssertionError("Avatar walked outside its bounds");
            left |= x == 0;
            right |= x == 300;
            top |= y == 0;
            bottom |= y == 600;
        }
        if (!(left && right && top && bottom)) throw new AssertionError("Avatar roaming did not reach all four edges");
        Object vertical = choose.invoke(null, 0, 60, 0, 240, 100, random);
        Object horizontal = choose.invoke(null, 70, 0, 280, 0, 100, random);
        if (dx.getInt(vertical) != 0 || dy.getInt(vertical) != 180
                || dx.getInt(horizontal) != 210 || dy.getInt(horizontal) != 0)
            throw new AssertionError("Avatar stopped walking when only one axis was available");
    }

    private void checkPetEdgeReach(Activity activity, Class<?> type, View sprite, java.lang.reflect.Method frame)
            throws ReflectiveOperationException {
        java.lang.reflect.Method align = type.getDeclaredMethod("alignInWindow", int.class, int.class);
        align.setAccessible(true);
        java.lang.reflect.Field dragging = type.getDeclaredField("dragging");
        dragging.setAccessible(true);
        dragging.setBoolean(sprite, true);
        int width = sprite.getWidth(), height = sprite.getHeight();
        android.graphics.Bitmap frameImage = android.graphics.Bitmap.createBitmap(width, height,
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Bitmap pair = android.graphics.Bitmap.createBitmap(2 * width, height,
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(frameImage);
        android.graphics.Canvas board = new android.graphics.Canvas(pair);
        board.drawColor(0xff20262c);
        int left = -1, right = -1;
        try {
            for (int edge = 0; edge < 2; edge++) {
                align.invoke(sprite, edge * 500, 500);
                frameImage.eraseColor(0);
                frame.invoke(sprite, canvas, 1700L);
                board.drawBitmap(frameImage, edge * width, 0, null);
                for (int distance = 0; distance < width; distance++) {
                    int x = edge == 0 ? distance : width - 1 - distance;
                    boolean occupied = false;
                    for (int y = 0; y < height && !occupied; y++)
                        occupied = android.graphics.Color.alpha(frameImage.getPixel(x, y)) >= 128;
                    if (occupied) {
                        if (edge == 0) left = distance;
                        else right = distance;
                        break;
                    }
                }
            }
            if (left < 0 || right < 0 || Math.abs(left - right) > 16)
                throw new AssertionError("Uneven companion reach: left " + left + " px, right " + right + " px");
            save(activity, pair, "pet-edge-reach.png");
        } finally {
            dragging.setBoolean(sprite, false);
            align.invoke(sprite, 0, 500);
            frameImage.recycle();
        }
    }

    private void checkActivityPools(Activity activity) throws ReflectiveOperationException {
        Class<?> companion = activity.getClassLoader().loadClass("org.aevora.pocket.PetCompanion");
        java.lang.reflect.Method next = companion.getDeclaredMethod("nextActivity", int.class, java.util.Random.class);
        next.setAccessible(true);
        java.util.Set<Integer> favourites = new java.util.HashSet<>();
        for (Object pet : companion.getEnumConstants()) {
            int previous = -1;
            java.util.Random random = new java.util.Random(42);
            java.util.Set<Integer> pool = new java.util.HashSet<>();
            for (int round = 0; round < 20; round++) {
                int scene = (Integer)next.invoke(pet, previous, random);
                if (scene == previous) throw new AssertionError("Repeated activity for " + pet);
                if (round == 0) favourites.add(scene);
                pool.add(scene);
                previous = scene;
            }
            if (pool.size() != 3) throw new AssertionError("Character activity variety missing");
        }
        if (favourites.size() < 6) throw new AssertionError("Avatars have generic activity preferences");
    }

    private void checkSteadyDrag(Activity activity, Class<?> spriteType, View sprite, java.lang.reflect.Method frame)
            throws ReflectiveOperationException {
        Class<?> motion = activity.getClassLoader().loadClass("org.aevora.pocket.PetMotion");
        Class<?> hostType = activity.getClassLoader().loadClass("org.aevora.pocket.PetMotion$Host");
        java.util.List<android.graphics.Point> positions = new java.util.ArrayList<>();
        Object host = java.lang.reflect.Proxy.newProxyInstance(hostType.getClassLoader(), new Class<?>[]{hostType},
            (self, method, args) -> {
                if ("visible".equals(method.getName())) return true;
                if ("moveWindow".equals(method.getName()))
                    positions.add(new android.graphics.Point((Integer)args[0], (Integer)args[1]));
                return null;
            });
        java.lang.reflect.Constructor<?> create = motion.getDeclaredConstructor(hostType, spriteType);
        create.setAccessible(true);
        Object driver = create.newInstance(host, sprite);
        java.lang.reflect.Method begin = spriteType.getDeclaredMethod("beginDrag");
        java.lang.reflect.Method drag = motion.getDeclaredMethod("dragTo", int.class, int.class);
        java.lang.reflect.Method end = motion.getDeclaredMethod("endDrag");
        java.lang.reflect.Method stop = motion.getDeclaredMethod("stop");
        java.lang.reflect.Method tick = motion.getDeclaredMethod("doFrame", long.class);
        for (java.lang.reflect.Method method : new java.lang.reflect.Method[]{begin, drag, end, stop, tick})
            method.setAccessible(true);
        try {
            begin.invoke(sprite);
            drag.invoke(driver, 1, 2);
            drag.invoke(driver, 20, 25);
            drag.invoke(driver, 40, 45);
            tick.invoke(driver, 0L);
            if (!positions.equals(java.util.Collections.singletonList(new android.graphics.Point(40, 45))))
                throw new AssertionError("Drag sent intermediate window positions");
            java.lang.reflect.Field poseField = spriteType.getDeclaredField("pose");
            poseField.setAccessible(true);
            Object pose = poseField.get(sprite);
            android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(360, 230,
                android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
            for (long time : new long[]{1200, 1290, 1350}) {
                frame.invoke(sprite, canvas, time);
                for (String name : new String[]{"amp", "lean", "tilt", "bob"}) {
                    java.lang.reflect.Field value = pose.getClass().getDeclaredField(name);
                    value.setAccessible(true);
                    if (value.getFloat(pose) != 0) throw new AssertionError("Drag introduced body wobble");
                }
            }
            drag.invoke(driver, 50, 55);
            end.invoke(driver);
            if (positions.size() != 2 || !positions.get(1).equals(new android.graphics.Point(50, 55)))
                throw new AssertionError("Release lost the final window position");
        } finally {
            stop.invoke(driver);
        }
    }

    private void checkSpriteMask(Activity activity) throws ReflectiveOperationException {
        Class<?> type = activity.getClassLoader().loadClass("org.aevora.pocket.PetArt");
        java.lang.reflect.Constructor<?> constructor = type.getDeclaredConstructor(Context.class);
        constructor.setAccessible(true);
        java.lang.reflect.Field eye = type.getDeclaredField("eye");
        eye.setAccessible(true);
        android.graphics.Bitmap bitmap = (android.graphics.Bitmap)eye.get(constructor.newInstance(activity));
        if ((bitmap.getPixel(50, 39) >>> 24) == 0) throw new AssertionError("The eye is missing");
        for (int y = 0; y < bitmap.getHeight(); y++) {
            for (int x = 0; x < bitmap.getWidth(); x++) {
                if (Math.hypot(x + 0.5 - 50.5, y + 0.5 - 39) > 19 && (bitmap.getPixel(x, y) >>> 24) != 0)
                    throw new AssertionError("Original sprite leaked outside the eye mask");
            }
        }
    }

    private void checkPetPicker(Activity activity) throws ReflectiveOperationException {
        SharedPreferences settings = activity.getSharedPreferences("pet", Context.MODE_PRIVATE);
        java.util.Map<String, ?> previous = settings.getAll();
        settings.edit().putBoolean("visible", false).commit();
        java.lang.reflect.Method picker = activity.getClass().getDeclaredMethod("choosePet");
        picker.setAccessible(true);
        AtomicReference<Dialog> dialog = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        try {
            AtomicReference<Object> selected = new AtomicReference<>();
            AtomicReference<ListView> choices = new AtomicReference<>();
            runOnMainSync(() -> {
                try {
                    Dialog open = (Dialog)picker.invoke(activity);
                    dialog.set(open);
                } catch (ReflectiveOperationException failure) { error.set(failure); }
            });
            if (error.get() != null) throw new AssertionError(error.get());
            waitForIdleSync();
            runOnMainSync(() -> {
                try {
                    Dialog open = dialog.get();
                    View root = open.getWindow().getDecorView();
                    ListView list = find(root, ListView.class, null);
                    SeekBar size = find(root, SeekBar.class, null);
                    Object[] available = availableCompanions(activity);
                    if (size == null || size.getMin() != 75 || size.getMax() != 175)
                        throw new AssertionError("Avatar size range missing");
                    if (list == null || list.getCount() - list.getHeaderViewsCount() != available.length)
                        throw new AssertionError("Avatar picker choices missing");
                    selected.set(available[available.length - 1]);
                    choices.set(list);
                    size.setProgress(175);
                    Switch activities = find(root, Switch.class, "Idle activities");
                    if (activities == null) throw new AssertionError("Activities toggle is missing");
                    activities.setChecked(false);
                    list.setSelection(list.getCount() - 1);
                } catch (ReflectiveOperationException | AssertionError failure) {
                    error.set(failure);
                }
            });
            if (error.get() != null) throw new AssertionError(error.get());
            waitForIdleSync();
            runOnMainSync(() -> {
                try {
                    ListView list = choices.get();
                    int finalRow = list.getCount() - 1;
                    View row = list.getChildAt(finalRow - list.getFirstVisiblePosition());
                    Button use = find(dialog.get().getWindow().getDecorView(), Button.class, "Use avatar");
                    android.graphics.Rect listBounds = new android.graphics.Rect();
                    android.graphics.Rect buttonBounds = new android.graphics.Rect();
                    if (row == null || !list.getGlobalVisibleRect(listBounds) || !use.getGlobalVisibleRect(buttonBounds)
                            || listBounds.bottom > buttonBounds.top) {
                        throw new AssertionError("Last row or fixed confirmation button is off-screen");
                    }
                    list.performItemClick(row, finalRow, list.getItemIdAtPosition(finalRow));
                    use.performClick();
                } catch (AssertionError failure) {
                    error.set(failure);
                }
            });
            if (error.get() != null) throw new AssertionError(error.get());
            waitForIdleSync();
            if (!((Enum<?>)selected.get()).name().equals(settings.getString("companion", null)))
                throw new AssertionError("Last avatar could not be confirmed");
            if (settings.getInt("sizePercent", 0) != 175)
                throw new AssertionError("Confirmed avatar size failed to persist");
            if (settings.getBoolean("idleActivities", true))
                throw new AssertionError("Activity preference failed to persist");
            Class<?> pet = activity.getClassLoader().loadClass("org.aevora.pocket.Pet");
            java.lang.reflect.Method window = pet.getDeclaredMethod("windowSize",
                int.class, float.class, android.graphics.Point.class);
            window.setAccessible(true);
            android.graphics.Point sizeAtMax = (android.graphics.Point)window.invoke(null, 175, 2f,
                new android.graphics.Point(1080, 2200));
            android.graphics.Point smallScreen = (android.graphics.Point)window.invoke(null, 175, 2f,
                new android.graphics.Point(130, 80));
            if (sizeAtMax.x != 406 || sizeAtMax.y != 259 || smallScreen.x > 130 || smallScreen.y > 80)
                throw new AssertionError("Avatar sizing or screen fitting failed");
        } finally {
            if (dialog.get() != null) runOnMainSync(() -> dialog.get().dismiss());
            SharedPreferences.Editor restore = settings.edit();
            if (previous.containsKey("visible")) restore.putBoolean("visible", (Boolean)previous.get("visible"));
            else restore.remove("visible");
            if (previous.containsKey("sizePercent")) restore.putInt("sizePercent", (Integer)previous.get("sizePercent"));
            else restore.remove("sizePercent");
            if (previous.containsKey("idleActivities")) restore.putBoolean("idleActivities", (Boolean)previous.get("idleActivities"));
            else restore.remove("idleActivities");
            if (previous.containsKey("companion")) restore.putString("companion", (String)previous.get("companion"));
            else restore.remove("companion");
            restore.commit();
        }
    }

    private Object[] availableCompanions(Activity activity) throws ReflectiveOperationException {
        Class<?> companion = activity.getClassLoader().loadClass("org.aevora.pocket.PetCompanion");
        java.lang.reflect.Method available = companion.getDeclaredMethod("available", Context.class);
        available.setAccessible(true);
        return (Object[])available.invoke(null, activity);
    }

    private void checkCompanions(Activity activity, Class<?> spriteType, View sprite,
                                 java.lang.reflect.Method frame) throws ReflectiveOperationException {
        java.lang.reflect.Field yaw = spriteType.getDeclaredField("yaw");
        java.lang.reflect.Field distance = spriteType.getDeclaredField("distance");
        java.lang.reflect.Field gait = spriteType.getDeclaredField("gait");
        yaw.setAccessible(true);
        distance.setAccessible(true);
        gait.setAccessible(true);
        Class<?> companion = activity.getClassLoader().loadClass("org.aevora.pocket.PetCompanion");
        Object[] choices = availableCompanions(activity);
        int personalCount = 0;
        try {
            for (String name : activity.getAssets().list("companions"))
                if (name.startsWith("dele-") && name.endsWith(".png")) personalCount++;
        } catch (java.io.IOException error) {
            throw new AssertionError(error);
        }
        if (choices.length != 9 + personalCount) throw new AssertionError("Companion assets or choices missing");
        java.lang.reflect.Field asset = companion.getDeclaredField("sheet");
        asset.setAccessible(true);
        java.lang.reflect.Method choose = spriteType.getDeclaredMethod("setCompanion", companion);
        choose.setAccessible(true);
        android.graphics.Bitmap tile = android.graphics.Bitmap.createBitmap(360, 230,
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(tile);
        android.graphics.Bitmap sheet = android.graphics.Bitmap.createBitmap(4 * 200, 9 * 230,
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas board = new android.graphics.Canvas(sheet);
        board.drawColor(0xff20262c);
        java.util.HashSet<Integer> fronts = new java.util.HashSet<>();
        int[] pixels = new int[360 * 230];
        float[] directions = {0, 45, 90, 180};
        for (int row = 0; row < choices.length; row++) {
            choose.invoke(sprite, choices[row]);
            String filename = (String)asset.get(choices[row]);
            boolean original = filename == null;
            java.util.HashSet<Integer> facings = new java.util.HashSet<>();
            for (int column = 0; column < directions.length; column++) {
                yaw.setFloat(sprite, directions[column]);
                tile.eraseColor(0);
                frame.invoke(sprite, canvas, 1200L);
                if (original) {
                    for (int x = 82; x <= 105; x++) {
                        if ((tile.getPixel(x, 90) >>> 24) < 235)
                            throw new AssertionError("Gap in " + choices[row] + " at " + directions[column]);
                    }
                }
                tile.getPixels(pixels, 0, 360, 0, 0, 360, 230);
                int signature = java.util.Arrays.hashCode(pixels);
                if (!facings.add(signature)) throw new AssertionError("Repeated facing for " + choices[row]);
                if (column == 0 && !fronts.add(signature)) throw new AssertionError("Duplicate companion");
                if ((tile.getPixel(4, 4) >>> 24) != 0) throw new AssertionError("Opaque backdrop");
                if (filename == null || !filename.startsWith("dele-"))
                    board.drawBitmap(tile, new android.graphics.Rect(0, 0, 200, 230),
                        new android.graphics.Rect(column * 200, row * 230, (column + 1) * 200, (row + 1) * 230), null);
            }
            if (!original) {
                checkSheetResolution(activity, filename);
                yaw.setFloat(sprite, 90);
                gait.setFloat(sprite, 1);
                java.util.HashSet<Integer> legPoses = new java.util.HashSet<>();
                int[] lower = new int[200 * 52];
                for (int step = 0; step < 8; step++) {
                    distance.setFloat(sprite, step * 5f);
                    tile.eraseColor(0);
                    frame.invoke(sprite, canvas, 1200L);
                    tile.getPixels(lower, 0, 200, 0, 164, 200, 52);
                    legPoses.add(java.util.Arrays.hashCode(lower));
                }
                if (legPoses.size() < 5) throw new AssertionError("Only " + legPoses.size() + " visible stride phases for " + choices[row]);
                gait.setFloat(sprite, 0);
                distance.setFloat(sprite, 0);
            }
        }
        save(activity, sheet, "pet-companions.png");
    }

    private void checkSheetResolution(Activity activity, String filename) {
        android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (java.io.InputStream input = activity.getAssets().open("companions/" + filename + ".png")) {
            android.graphics.BitmapFactory.decodeStream(input, null, options);
        } catch (java.io.IOException error) {
            throw new AssertionError(error);
        }
        if (options.outWidth / 4 < 360 || options.outHeight / 2 < 360)
            throw new AssertionError("Low-resolution source for " + filename);
    }

    /** Sixteen distinct facings, a walk at 90 degrees whose feet move, and contact sheets for review. */
    private void checkTurning(Activity activity, Class<?> type, View sprite, java.lang.reflect.Method frame)
            throws ReflectiveOperationException {
        java.lang.reflect.Field yaw = type.getDeclaredField("yaw");
        java.lang.reflect.Field distance = type.getDeclaredField("distance");
        java.lang.reflect.Field gait = type.getDeclaredField("gait");
        yaw.setAccessible(true); distance.setAccessible(true); gait.setAccessible(true);
        android.graphics.Bitmap tile = android.graphics.Bitmap.createBitmap(360, 230, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(tile);
        android.graphics.Bitmap sheet = android.graphics.Bitmap.createBitmap(8 * 200, 2 * 230, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas board = new android.graphics.Canvas(sheet);
        board.drawColor(0xff20262c);
        int[] pixels = new int[360 * 230];
        java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        for (int i = 0; i < 16; i++) {
            yaw.setFloat(sprite, i * 22.5f);
            tile.eraseColor(0);
            frame.invoke(sprite, canvas, 1200L);
            tile.getPixels(pixels, 0, 360, 0, 0, 360, 230);
            int opaque = 0;
            for (int pixel : pixels) if ((pixel >>> 24) > 128) opaque++;
            if (opaque < 3000) throw new AssertionError("Blank robot at yaw " + i * 22.5f);
            if (!seen.add(java.util.Arrays.hashCode(pixels))) throw new AssertionError("Repeated view at yaw " + i * 22.5f);
            board.drawBitmap(tile, new android.graphics.Rect(0, 0, 200, 230),
                new android.graphics.Rect(i % 8 * 200, i / 8 * 230, i % 8 * 200 + 200, i / 8 * 230 + 230), null);
        }
        save(activity, sheet, "pet-yaws.png");
        float[] walks = {0, 45, 90, 180, 270};
        android.graphics.Bitmap cycle = android.graphics.Bitmap.createBitmap(8 * 200, walks.length * 230, android.graphics.Bitmap.Config.ARGB_8888);
        board = new android.graphics.Canvas(cycle);
        board.drawColor(0xff20262c);
        int[] feet = new int[200 * 70];
        java.util.HashSet<Integer> steps = new java.util.HashSet<>();
        gait.setFloat(sprite, 1);
        for (int row = 0; row < walks.length; row++) {
            yaw.setFloat(sprite, walks[row]);
            for (int i = 0; i < 8; i++) {
                distance.setFloat(sprite, i * 5f);
                tile.eraseColor(0);
                frame.invoke(sprite, canvas, 1200L);
                if (walks[row] == 90) {
                    tile.getPixels(feet, 0, 200, 0, 160, 200, 70);
                    steps.add(java.util.Arrays.hashCode(feet));
                }
                board.drawBitmap(tile, new android.graphics.Rect(0, 0, 200, 230),
                    new android.graphics.Rect(i * 200, row * 230, i * 200 + 200, row * 230 + 230), null);
            }
        }
        if (steps.size() < 6) throw new AssertionError("Feet barely move in a side walk: " + steps.size());
        gait.setFloat(sprite, 0); distance.setFloat(sprite, 0); yaw.setFloat(sprite, 0);
        save(activity, cycle, "pet-walks.png");
    }

    private void saveLayout(Activity activity, View root, String name) {
        float scale = Math.min(1, 720f / root.getWidth());
        android.graphics.Bitmap preview = android.graphics.Bitmap.createBitmap(
            Math.round(root.getWidth() * scale), Math.round(root.getHeight() * scale),
            android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(preview);
        canvas.scale(scale, scale);
        root.draw(canvas);
        save(activity, preview, name);
    }

    private void save(Activity activity, android.graphics.Bitmap bitmap, String name) {
        java.io.File folder = activity.getExternalFilesDir("pet-sheets");
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(folder, name))) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        } catch (java.io.IOException error) { throw new AssertionError("Could not save " + name, error); }
    }
}
