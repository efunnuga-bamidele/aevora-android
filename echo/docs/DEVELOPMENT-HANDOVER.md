# Aevora ECHO development handover

## Original ECHO model container

The native reader maps the v1 envelope and indexes f32, Q4 and Q8 tensor ranges. The POCO X7 passed the Android test of a valid mapping and rejected oversize, malformed, overlapping, misaligned and truncated fixtures. The binary table encoding is documented as a draft. JSON schema and checksum verification, tensor decoding, model execution and app integration remain open. See [the container layout](../engine/README.md#echo-v1-container-reader).

## Original CPU inference kernels

The native engine has original group quantisation and scalar and ARM dot-product kernels for Q4 and Q8 weights. The POCO X7 passed the baseline ARM64 executable with dot-product acceleration selected at runtime and a build with portable dispatch forced. The NDK also built an Android x86-64 portable executable. Tests checked signed lane order, mixed groups, zero, extreme finite input and non-finite rejection. Both phone paths also passed row-major matrix projection with Q4 and Q8 weights, reusable Q8 activations, a partial group and invalid dimensions. These are native numerical checks. The production Android inference path continues to use llama.cpp. See [the engine build and test notes](../engine/README.md).

## Offline speaking voice

In Settings, open Voice and choose Offline speaking voice. Automatic uses an installed voice for the device language when available. Choose an installed voice and tap Save to use it for spoken replies and Read aloud across restarts. Android voices that require a connection or report that their data still needs installing are excluded. This setting controls speech output.

The separate Offline recognition language setting applies to Talk, Voice Conversation and background listening. ECHO asks Android which language packs are installed locally. Automatic leaves language choice to the Android recogniser. If the device cannot list installed languages, the picker still lets the owner restore Automatic. The language changes from the next recognition request. The picker queries language support without starting microphone capture.

## Find dated private notes

Memory and Project notes show newest notes first, with the creation date in the phone's locale. The search bar filters text locally within that pane's already approved note list. The note opens with its existing edit and forget actions. The handset fixture checks an empty search result, a case-insensitive match, the displayed local date and subsequent note editing. This is a saved-note view. The broader cross-source life timeline remains open.

A month picker lists the months present in the current pane, using the phone's local dates. The text search and month filter can be used together. The handset fixture selects the month of the saved note before searching for and editing it.

## Screen reading setup and reconnection

The app-window chooser explains the Android Accessibility requirement before checking installed models. If the service disconnects after opening a capture review, ECHO offers the Android settings route again. Android versions below 14 get the screenshot attachment option explained instead. The current POCO reports Accessibility off. The focused UI run covers the explicit Android settings handoff. It does not change the permission or test a live capture.

## Local inference failure messages

Local text distinguishes a native process failure from a completed run with no visible answer. Chat and media processes discard raw runtime diagnostics instead of displaying or storing them. The focused handset fixture invokes the real process with invalid temporary weights to verify the recovery message. The benchmark retains its separate temporary timing diagnostics.

## Partial local model tags in streaming replies

ECHO waits for partial reasoning tags and the native end marker to resolve before showing the affected text. It strips model markers from the final answer while preserving ordinary HTML and Markdown text. The benchmark uses the same visibility rule for time to first text. Host tests exercise every split position in the supported tags and footer.

## Longer local answers for explicit reasoning requests

“Think harder” and “Reason through” with a question now allow up to 320 generated tokens for a local text reply, including when the conversation has a pinned model. Ordinary text turns keep their existing limits, including LFM2.5 Thinking’s existing 320-token limit. Local selection and reviewed cloud suggestions recognise the same explicit wording. Host tests cover both forms, a bare invocation and ordinary chat. Longer model output still needs acceptance testing on the POCO.

The focused POCO test `python android/test_device.py --reasoning-only` submitted an explicit bicycle-chain question through the composer. The pinned Qwen3.5 4B returned a visible explanation and Answer details identified the local producer. The fixture leaves history disabled for its prompt and restores the regular APK.

## Repeated handset generation

The benchmark runner can repeat a single installed model up to twelve times. A six-run Qwen3.5 4B session completed on the POCO and restored the regular app. See [measured throughput and battery sensor readings](POCO-X7-BENCHMARK.md#repeated-qwen35-4b-requests-5-december-2026).

## Local inference temperature check

Before starting the native text or media process, ECHO reads Android’s thermal status. Severe or higher status postpones local inference with a cooling message. The UI fixture checks the moderate, severe and critical readings without heating the device. This covers startup only. In-flight thermal throttling and extended battery and heat measurements remain open.

The follow-up registers an Android thermal listener during each local text or media process. A severe signal stops that process once and reports the cooling message. The listener is removed on completion, failure or cancellation. The handset fixture injects thermal callbacks to test moderate operation, one stop and cleanup. Sustained battery and heat measurements still need real workload evidence.

The POCO vision suite also passed using the real Qwen3.5 4B native process with the listener installed. The model identified red in the synthetic image. Two spot checks during the test session reported Android thermal status 0 and battery sensor readings of 31.0 °C and 32.0 °C. These spot readings do not establish maximum heat, battery drain or a real severe transition. The regular APK was restored and opened.

Native text and media use up to two CPU threads when starting at Android's moderate thermal status and four below it. The same limit applies to prompt processing and decoding. Severe heat still blocks startup or stops an active process. This policy does not measure heat reduction or battery savings.

Both standard POCO suites and the Qwen3.5 4B photo suite passed with the explicit prompt-processing and decoding thread arguments. The separate UI fixture exercises the simulated thermal states.

## Daily Briefing around midnight

The POCO UI suite verified the delivery rule with simulated times. A 23:45 briefing is eligible at 23:55 on the same date and rejected at 00:05 the next date. A future delivery is also rejected. The test covers the rule used by Android delivery and leaves the system clock alone. Both APKs built, the UI suite passed and the regular APK was restored and opened.

## Weekly reminders after a time-zone change

The host check schedules the same weekly 9 am reminder in Lisbon and Berlin. It verifies that the local hour stays at 9, the old zone's delivery time is rejected and the same date cannot be claimed twice. The one-time reminder retains its original absolute instant. Android already listens for time and time-zone changes. This check leaves the phone's time-zone setting alone.

## Integrated POCO regression at 2957d39

Both standard Android suites passed after the Model Library, screen settings, reasoning and Guardian audit changes. The run verified routine Settings-to-Clock handoffs, avatar movement, offline text and attachment replies, memory and cloud review fixtures. The runner restored and launched the regular APK. The separate focused handset checks cover download labels, Accessibility settings handoff and reasoning selection. Specific pre-send cloud refusal reasons have host coverage. Live provider sends, live app-window capture and D12 review remain outside this evidence.

## Cloud review outcome when sending never starts

Guardian records a terminal outcome for a consumed cloud review when expiry, a connection change, disabled cloud use or denial before transport prevents the request. Stop retains its distinct outcome. A repeat attempt on the same review adds no second outcome. The host fixture checks those outcomes and verifies zero transport calls. Independent D12 review remains open.

Guardian Activity now distinguishes expiry, a changed connection, cloud being switched off and a spending reservation failure in stored reasons. The earlier checkpoint recorded several of these as a generic failure. The host check verifies exact reason values and no network handoff.

## Explicit local reasoning with the library default

“Think harder: …” and “Reason through …” can select an enabled reasoning model for a local reply even when general automatic selection is off. An explicit model chosen for that conversation takes priority. If no enabled reasoning model is available, ECHO uses its usual library default. Existing reviewed cloud suggestions keep their approval flow. Host cases exercise the command boundary, enabled model selection and fallback.

The POCO UI suite checks the model chosen by the Android chat using temporary catalogue file markers. It expects Qwen3.5 4B with the library default and Llama 3.2 3B when pinned to that chat. This check verifies selection rather than generated output.

## Second Gemma 4 E2B audio fixture on the POCO

Gemma 4 E2B returned “lantern” through the ECHO composer for a local Windows speech-synthesis clip saying “The secret word is lantern.” The exact-word test passed with `--audio-only <clip.wav> --audio-word lantern`. The previous “marigold” mismatch remains part of the audio evidence. These clips cover attached audio inference with the installed local model and leave live microphone transcription and broader accuracy open.

## Screen reading settings

Settings → Privacy and memory → Screen reading reports whether ECHO is connected to Android Accessibility and opens the system settings on request. The existing capture entry point uses the same explanation when disconnected. The handset reported Accessibility off during this check. The regular APK built. Live Clock capture still requires ECHO to be enabled in Android Accessibility.

The POCO UI suite verified the Settings entry, the on-device capture explanation and the exact Android settings intent after an explicit tap. Closing the dialog produced no intent. Instrumentation intercepted the handoff and the regular APK was restored and launched.

## Model Library download progress

Each pending model or component has its own queued, transfer percentage, wait or verification label. Polling updates the existing label and its accessibility description in place. The handset UI fixture exercises those label updates without downloading large weights.

## Persistent model download errors

Model Library retains an inline failure message on the specific model or component. It distinguishes Android's full-storage error from other failed downloads and reports failed file verification separately. Starting a retry or successfully importing the catalogue file clears the notice. The handset UI fixture checks the stored failure message and repair controls together without creating a failed network transfer.

## Repair incomplete model components in place

Model Library offers Download, Import and Remove when a photo or audio component is present at the wrong size. The existing file stays on disk until a matching replacement passes verification. The handset fixture stages a wrong-size component in a temporary directory and checks the available repair controls without downloading large weights.

## POCO X7 text model benchmark

All 19 installed text models completed the same short CPU test. Qwen3.5 0.8B led decode throughput at 20.33 tokens/s and Qwen3 0.6B showed text first at 2.86 s. LFM2.5 1.2B Thinking did not produce visible text within the 48-token run. See the [full handset measurements](POCO-X7-BENCHMARK.md).

## POCO screen conversation inference

The dedicated screen conversation test passed on the POCO X7. Qwen identified red in a chat frame and blue in the next frame from a queued Voice question. Both answers stayed out of history and the test required a fresh frame. The first run reached a test assertion before the chat regained focus after closing the review. The fixture now waits for Android focus. The frames are synthetic and do not verify live capture from another app.

## POCO X7 regression session

The focused Settings-to-Clock routine passed on the authorised POCO X7. The reviewed launch opened Android Settings and returning to ECHO required a separate Clock approval. The standard memory suite also passed. The first full regression stopped because its email fixture still expected a single-line preview. The corrected fixture requires the exact multiline body and checks the Android handoff independently.

The next full run passed the email and postcode Maps handoffs, composer model and draft navigation, model import/removal and local memory checks. The full routine suite stopped when ECHO returned to the foreground without the chat window regaining focus. Continue still requires focus. The runner now captures the Android focused window and app on that failure. Live avatar movement was skipped in that run because the overlay was unavailable to its fixture.

The media matrix verified image inference through the composer on Qwen3.5 4B, Gemma 4 E2B and Gemma 4 E4B. Gemma 4 E4B transcribed the synthetic spoken word “marigold” correctly. E2B returned “merigold”, so exact transcription remains open for that model. The runner removed the local audio fixture from the phone and restored and launched the regular APK.

The focused UI suite passed with the POCO's existing overlay permission. The live avatar stopped roaming in stationary mode, resumed movement when released, kept roaming with activities disabled and exposed its accessible voice action. The fixture restores a previously hidden avatar after checking it. The model-backed plan suite passed its initial plan check and reached the approved map search. Its next step attempted Continue before the chat regained focus. Both routine fixtures now wait for the existing focus gate before clicking Continue.

The next full phone run reproduced the focus failure and identified the focused window as Memory in the same ECHO task. The Night Shift fixture had dismissed its child review and left the parent Memory window open. Its cleanup now closes both windows. The production routine focus guard is unchanged.

The following complete standard run exited successfully. Both MemoryDeviceChecks and DeviceChecks passed, including model-backed routine drafting, reopened Settings, separate Clock, map and Calendar approvals, reminder lifecycle, live avatar movement, model management, draft navigation, offline attachment answers and local voice conversation fixtures. The script restored and launched the regular handset APK. The separate media matrix still records the exact-word E2B failure. The standard run does not cover every D30 release requirement or constitute D12 approval.

## Unsent text when switching chats

The side menu lists unsent text under Drafts, including for a chat that has never sent a message. Opening a draft restores its exact text and line breaks. Existing project membership is resolved again when returning to a project draft. The cache stays in the running activity, holds the twenty most recent drafts and excludes chat text written during an active app-screen session. Attachments keep their current lifecycle.

The PC test covers per-chat isolation, exact text, cleared drafts and retention. The Android fixture switches to a fresh conversation and opens the prior unsent text from the drawer. The fixture still needs a POCO run.

## Natural wording for postcode directions

ECHO handles requests such as “Open map and put in a direction via postcode SW1A 1AA” by passing the exact postcode into the existing Guardian-reviewed Maps handoff. It also recognises dictated Portuguese postal codes with a spoken dash and explicit five-digit ZIP codes. Unlabelled five-digit chat input remains ordinary text. The PC parser checks cover the longer wording, formatted and spoken postcodes, and ambiguous waypoint requests. The handset fixture checks that the reviewed Android Maps intent contains only the postcode. Actual speech recognition and route presentation need a POCO run.

## Model selection per conversation

The composer stores an on-device model or Automatic for the current conversation. Use Model Library default clears that choice. Switching chats restores the corresponding preference, and deleting a chat removes its preference. When a preferred model is disabled or removed, the composer uses the library default. An explicit local choice skips automatic cloud routing. Explicit provider commands still require review. A media attachment may use another compatible enabled model, and the composer identifies that model before sending.

The handset fixture checks routing from the composer, preservation of the draft, separate choices between chats and the unchanged library default. The media fixture also checks that enabling a compatible model from an attachment sets the current chat’s choice. The fixtures still need a POCO run.

## Photo and audio readiness in Model Library

Model cards show the component’s source and distinguish a download from a component that can actually answer with the installed and enabled weights. The component-specific Import button keeps its chosen catalogue entry through the Android picker and verifies the file against that entry. The generic GGUF picker still accepts any matching catalogue file. Stop clears a pending model file selection.

The PC routing check confirms Qwen3.5 4B is available for photos and that audio falls back to an enabled Gemma with its component. The handset fixture covers the incomplete file message. It still needs an authorised POCO run, alongside image and audio inference for each supported pair.

## Live avatar movement settings

Stay in one place interrupts active roaming or building. Turning it off schedules roaming on the visible overlay. Disabling activities leaves roaming scheduled, and display changes reset paths calculated for the old bounds. The main Settings controls now display their actual checked states. The PC walking test checks eight direction sectors and every edge in portrait and landscape, plus single-axis travel. The overlay fixture tests active walking, stationary mode, resumed roaming and activities disabled during a build. The fixture still needs an authorised POCO run.

## Cancelling a local model import

Model Library shows import status and offers Cancel import. The app-wide Stop controls cancel the same work. The importer checks cancellation while copying and immediately before moving a verified file into the library. Cancelled imports clean up their temporary file and leave the visible chat reply alone. The handset fixture holds a queued import, cancels it and confirms its file cannot be moved into the library. Android build and host test evidence cover the checkpoint. The instrumented test still needs the POCO.

## Raw Ollama files in the model folder

The model folder scan recognises raw Ollama blob names for pinned catalogue entries as well as GGUF filenames. The name and reported size identify candidates. ECHO still verifies the imported bytes against the chosen catalogue entry before using weights or a media component. The host check covers renamed files, missing size metadata and mismatches. The model folder flow still needs a POCO run.

## Expiry feedback for inline Guardian approvals

Inline action cards now disable their controls when the existing Guardian approval expires. Guardian records expiry against the original request. Cancelling or replacing the card removes its timer. A host check advances the deadline without waiting, verifies a single expiry record, refuses late approval and confirms that a fresh review can still launch. The expiry announcement still needs a POCO check.

## Touch protection for inline approvals

Guardian’s inline approval button rejects touches flagged by Android as fully or partly obscured and cancels any in-progress press. The handset fixture presents clean and obscured touch flags to the actual approval control. Verification on the POCO and D12 release sign-off are pending. [Android guidance](https://developer.android.com/privacy-and-security/risks/tapjacking)

## Exact Android app identity in inline approvals

Each inline review identifies the Android package bound by the Guardian approval. The approval button also requires chat window focus. Existing ticket, Stop, phone-only validation and grant redemption still apply. The host suite checks the added package text. The handset fixture waits for focus before operating the cards. POCO verification and D12 sign-off are pending.

## Complete message text in Android handoff reviews

The review of Claude’s action cards found that SMS and email bodies were reduced to an 80-character excerpt while Guardian bound the full draft. The cards now display the approved subject and body with line breaks. Chat scrolls to the top of the review, and each detail remains available to TalkBack. Host checks cover a long SMS, a subject at the permitted limit and multiline email. Handset verification and the independent release review remain open.

## Text attachment encodings

Chat reads UTF-8 files with or without a byte-order mark and UTF-16 files that declare their byte order. The existing byte and text limits still apply. Seven host checks cover the accepted encodings, malformed data and the byte limit. Android document picking and preview verification are pending.

## Routine continue control and worker failure

The visible Continue control now follows the chat window focus required by the handoff. If the plan worker unexpectedly fails, chat leaves its running state and asks for a fresh review. The focused handset fixture checks that Continue is enabled after ECHO regains focus. The original missing approval still awaits a POCO reproduction.

## CSV, Markdown and JSON attachments

The composer’s file picker accepts JSON and CSV application MIME types as well as text files, with PDF where supported. Android’s share sheet also routes CSV, Markdown, TSV and JSON files into the removable draft preview. They use the existing UTF-8 text reader and short attachment limit. The device suite covers Android share resolution and draft preview for CSV, Markdown and JSON. Handset verification is pending.

## Focused Settings-to-Clock routine check

The handset runner accepts `--routine-handoff-only`. It saves a temporary routine through the normal review, rejects an unapproved Settings handoff, approves Settings, returns to ECHO and checks that Continue requires a separate Clock approval for the two-minute timer. It intercepts the Clock intent and deletes the temporary routine. The full suite keeps the original local-model draft and routine coverage. The focused test awaits a free handset.

## Integrated screenshot and avatar settings

The screenshot switch updates chat, Settings and the floating avatar immediately. Screens that show keys or private reviews retain system capture protection. An inline action card also protects the chat window until the card leaves the transcript. On phones and short windows, avatar options scroll with the avatar list and the confirmation stays in the footer. The device suite includes the screenshot switch and recovery-key capture checks. A POCO run is pending.

## Matching APK versions for handset checks

The handset runner uses one build timestamp for the regular and instrumented APKs. This keeps their Android version codes equal across minute boundaries so the runner can reinstall the regular APK after the suite. The runner also restores the screenshot preference after an interrupted fixture. Both APKs built and Android aapt reported identical package and version metadata. Actual installation and routine handoff verification still require a free POCO.

## Claude chat polish continuation, 4 December 2026

Work continues on codex/echo-routine-fix from Claude’s eac70b8. The handset runner now reports the dialog field and test location when an expected review fails to appear. This will distinguish a missing routine editor, draft review and per-step handoff on the next run. Chat keeps Android capture protection while an inline action card still displays its details. Removing the card restores the saved preference. All 79 host chat checks passed and the device-check APK built. Routine handoff reproduction, on-device capture verification, independent D12 review and the full pre-merge handset gate are open.

## Attachment preview controls

Photos now open their preview when tapped directly in the composer. Documents and audio show their own icons in the same position. The preview has a standard Back button and keeps long filenames inside the scrolling body. The device fixture exercises opening the text preview from its icon and returning with the draft attached before sending. Handset verification is pending.

## Signed APK and avatar artwork verification

On 3 December 2026 the local APK passed Android's v3 signature verification. A host check matched all eleven packaged optional avatar sprite sheets with the local source files, found meaningful transparent artwork in all 88 pose cells, and confirmed the original avatar artwork was present. The APK contains twelve selectable avatars. The SDK has no runnable local emulator or configured virtual device, so these checks cover the signed package and artwork. Visible animation, foreground controls and the focused UI run still need the POCO.

## Background voice session countdown

Voice settings show the current session limit and the screen-off and Stop listening controls before starting. The ongoing notification uses Android's countdown chronometer for the same limit. The existing service timeout controls when the session actually stops. POCO verification of the countdown rendering is pending.

## Background voice notification feedback

The persistent voice notification now distinguishes starting, listening, working, speaking and actions that need ECHO open. It uses fixed status text and omits transcripts and replies. The chat reports the 15-minute timeout separately from a blocked notification channel. The existing permission, screen-off and Stop controls still govern the session. Live notification verification awaits a free handset.

## Search installed apps

The chooser opened by an unnamed app request, or an ambiguous match, filters installed launch targets by Android package or app name. Selecting a result still goes through the exact-destination Guardian review. The device fixture checks zero results, package search and a cancelled launch. Handset verification is pending.

## Model storage totals

The Model library shows how much storage local catalogue files use and the free space available to ECHO. The Remove review updates its estimate when you include or keep the optional photo and audio component. The device fixture checks both totals before cancelling, then exercises the existing removal flow in its isolated folder. The fixture still needs to run on the POCO.

## Model library search by capability

Model library search accepts terms in any order and matches names, sources, roles, installation status and catalogue capabilities. Queries such as audio Gemma, photo Ollama and installed Ollama narrow the results. A photo or audio match identifies a compatible component, whose download state remains visible on the model card. The focused device suite checks capability and source combinations. Handset verification is pending.

## Spoken postcodes in directions

ECHO can turn a transcript such as S W one A one A A into SW1A 1AA before showing the Maps review. The same normalisation applies to an explicit starting postcode. Ordinary place names and valid Portuguese postal codes keep their original spelling. Guardian still reviews the exact address before the Maps handoff. Spoken recognition and the Maps view await handset verification.

## Focused handset UI checks

Run `python android/test_device.py --ui-only` with the handset available to ECHO. This mode checks the chat composer, drawer, Settings Back navigation, Daily Briefing spacing, voice controls, Model library button style and avatar picker, artwork and walking bounds. It renders screenshots of the exercised ECHO screens and restores the regular APK. The focused run is pending on the handset.

## Avatar walking at screen edges

Idle walks now sometimes finish at the safe screen edge. Where the avatar leaves space on only one axis, it can walk along that axis. A seeded host check reached all four edges in 500 draws without leaving the overlay bounds and passed the constrained-axis cases. The device suite includes the same edge and axis assertions. Visual verification of the overlay remains pending.

## Guardian outcome for a final Android handoff

An approved routine now gets a separate overall outcome when its final Android app or Clock handoff finishes. Closing a required handoff ends the routine. When an accepted handoff leaves work to continue, Guardian records Stop or expiry if that continuation is discarded. The host regression checks the linked stopped outcome after the last of four reviewed steps. The Activity log display and Android handoff need a handset rerun.

## Guardian routine approval and step history

The Guardian routine authorisation entry uses the same run reference as its individual actions. It records the Guardian approval decision before executing the first step. Local execution can then record a separate outcome. A final Android handoff still records its own outcome on the numbered step. The host regression checks the shared reference across four steps and confirms the early authorisation never claims completion. Handset verification remains pending.

## Guardian activity for plan steps

Activity log shows the execution step number for actions in reviewed plans and routines. Activity details shows a generated run reference that stays the same across Android handoffs. Plan names, supplied IDs and step arguments are excluded from the new reference. The existing database format is compatible. All 75 host Guardian checks passed, including the four-step continuation through an app and Clock handoff. The handset display awaits verification.

## Guardian screen capture activity

When an authorised screen capture starts waiting for its target window, Guardian records a review. Claiming the requested window, cancelling before capture, stopping and completing the capture use the same request ID. The audit stores the app package and decision metadata. Captured frames, accessibility labels and window IDs stay out of the audit. All 75 host Guardian checks passed, including the screen lifecycle regression. The phone test remains pending.

## POCO navigation and routine verification

The handset passed Memory, the composer spacing and model controls, app launching, and the Daily Briefing Calendar review. Back events in the nested-dialog check now go directly to the dialog. The run stopped when the test could not bring up the timer approval after returning from Android Settings. The revised test waits for ECHO's chat window to have focus before tapping Continue, which is an existing condition in the app. It also checks model-library buttons for zero elevation and no platform elevation animation. The instrumented APK compiled. A rerun awaits a free handset.

## Avatar labels and flat model library buttons

User-facing companion controls now say Avatar. The existing preference file, notification channel ID and artwork filenames remain compatible. Custom rounded buttons disable Android elevation animation. The narrow composer gives its model selector a separate row. The updated regular APK installed successfully on the POCO. Visual confirmation of the model library corners is pending. On the preceding build the Memory suite and composer checks passed, then DeviceChecks stopped at an input injection permission error.

## Open an installed app without its name

Say or type **open an app** to choose from the phone's launcher entries. A named request still searches by label, nickname or package. Selection leads to the existing Guardian review. The host command tests passed. The device suite now sends an unnamed request, selects Android Settings, verifies the exact-package review and checks that cancellation prevents launch. This case awaits its first handset run.

## Companion picker in short windows

The size preview and Idle activities switch scroll with the pets when vertical space is limited. Use pet and Cancel stay in the footer. The updated last-pet selection check and the application both built. Landscape and large-text handset verification are pending.

## Button layout and Guardian activity

Chat action rows, voice controls and settings footers use the same narrow-screen and font-scale breakpoint. The Stop controls move below the status text when space is tight. The device suite checks the gap between the microphone and End conversation, the Stop label width, and Daily Briefing button spacing.

Guardian activity entries show a reason, the matching rule identifier when available and the reviewed hosted payload size when supplied. Existing activity rows retain their original metadata. The host suites passed 74 Guardian and 16 Memory checks. On-device layout, database migration and app-launch verification on the updated APK are pending USB installation. Independent D12 review remains open.

## Guardian review for model downloads

Model and media-component downloads now pass through a Guardian review for the catalogue origin. The one-use approval binds the pinned HTTPS URL, temporary file, expected byte count and SHA-256 digest. The review shows the source and size before Android queues the transfer. The phone-only lock and Guardian’s **Network lookups and model downloads** rule can block it.

Android handles transfer retries and redirects after accepting the reviewed request. ECHO verifies the resulting file before adding it. Stop cancels tracked Android downloads while ECHO is running, and cancelled imports check their queue ID before installing a verified file. The Guardian activity entry records the handoff to Android. Per-hop network inspection after handoff and independent D12 review remain open. [Android DownloadManager](https://developer.android.com/reference/android/app/DownloadManager)

All 89 PC checks passed and both signed APK variants built. The PC checks cover the full pinned catalogue, one-use approval, exact queue arguments and cancellation before the transport call. The Android regression covers phone-only lock and checked model import. The live transfer and handset checks await USB approval.

## Schedule routine reminders from chat or voice

Say or type “Remind me to run routine Start work tomorrow at 9 am” or “Remind me to run routine Start work every Monday and Wednesday at 18:05”. Use **today**, **tomorrow**, an explicit date such as **on 2027-02-18**, or repeating days. The local parser rejects a missing time, a past one-time date and an ambiguous time during a clock change.

The review shows the routine, time zone and schedule. Repeating reminders follow the phone’s local time. If the routine already has a time reminder, the review says it will be replaced. Tap **Save reminder** to schedule it. When it arrives, tap the notification to review the routine.

All 87 PC checks passed and both signed APK variants built. The added Android regression checks cancelling a typed reminder and saving the exact instant from a spoken request. The handset run awaits USB approval.

## Draft a reply from an active notification

Open **Notifications** from the side menu. Select **Draft reply** under an eligible message or email. Write a draft yourself or provide a short instruction and tap **Draft with local AI**. Edit the result and use **Copy draft** to take it back to the original conversation. ECHO leaves the final send to you.

The digest retains a reference and fingerprint for the selected alert. After you request a local draft it rechecks Android notification access and Guardian rules, then reads that one active notification by its key. A changed or dismissed notification requires a fresh digest. Credential-like alerts are excluded from drafting. The editor clears its fields on close, and generated text stays outside chat history and memory. [Android notification listener](https://developer.android.com/reference/android/service/notification/NotificationListenerService#getActiveNotifications(java.lang.String%5B%5D))

All 86 PC checks passed and both signed APK variants built. The Android regression covers alert eligibility and credential filtering with synthetic data. Live notification access, generation and clipboard use on the POCO still need handset testing after USB approval.

## Calendar events in Daily Briefing

Open **Settings → Daily briefing**, choose Today or Tomorrow, then tap **Show calendar events**. Grant Android Calendar read access once and confirm the exact date whenever you load or refresh the events. Guardian’s **Read calendar** rule can block access. Changing the day, leaving the page or pressing Stop cancels a pending read.

The briefing displays titles and times from visible calendars. It excludes cancelled and declined events, assigns all-day events to the right date and treats an event that spans midnight as continuing from earlier. ECHO keeps the results in the current briefing only. Scheduled briefing notifications remain generic.

All 85 PC checks passed, including day boundaries and the spring daylight-saving change. Both signed APK variants built, and the regular APK declares Calendar read permission only. The Android regression checks permission review and Guardian Block without reading calendar data. Device execution and the live Calendar Provider check are pending USB approval and handset testing. [Android Calendar Provider](https://developer.android.com/identity/providers/calendar-provider)

## Remove or move routine steps by voice

Say or type “Remove the last step from routine Start work” or “Move step 3 to position 1 in routine Start work”. ECHO uses the existing step order and opens the routine editor with the change staged. Step numbers start at one and refer to the current routine. **Review → Save routine** commits the edit. Cancel and Stop discard it. A routine must keep at least one step.

The edit runs on the phone without asking a model to rewrite the routine. It preserves the remaining commands, named inputs and reviewed app packages. Routine edits and app launches started in background voice direct the user to the foreground review.

All 84 PC checks passed and both signed APK variants built. The handset regression checks that saving a move persists the new order and cancelling a removal preserves the saved routine. The POCO run awaits USB approval.

## Settings navigation, button spacing and app launches

Android Back and the page arrow return to the previous settings page, including **Settings → Memory → Documents** and **Settings → Model library → Cloud**. The parent stays open and keeps its scroll position. Choosing a new theme refreshes Appearance and Settings in place. Daily briefing is also available under **Settings → Actions**.

Daily briefing, Guardian, Appearance, Memory, Cloud and model cards use shared action spacing. Standard buttons keep a gap and a 48 dp minimum touch height. Footer and model actions stack when available width or font scaling would crowd them.

“Open Claude app”, “Open Claude” and “Could you open the Claude app for me?” now use Android’s installed-app lookup and the Guardian handoff review. Maps and Google Play retain their dedicated review routes. A read-only USB check confirmed Android resolves the installed Claude launcher on the POCO X7.

All 83 host checks passed and both signed APK variants built. The Android regression covers Back from Documents and Daily briefing, the briefing button gap and a reviewed launch using the same spoken wording. Handset installation and execution of that suite still require USB approval.

## Edit private notes

Open **Settings → Memory**, select a saved private note and tap **Edit**. Saving replaces the same encrypted note and updates its recall index. An edit opened against an older version is rejected. Answer details treats a citation to the previous version as changed.

All 82 host checks passed and both signed APK variants built. The phone regression for the editor, search and previous citations is compiled and awaits USB approval.

## Hosted chat network gate

OpenAI, Gemini and Claude approved text sends now use the same network gate. The cloud review freezes the UTF-8 request body. The Guardian grant binds its SHA-256 digest, provider, method, path and API revision. The network gate records the destination and byte count and redeems the one-use permit immediately before transport.

The phone-only lock, Stop and a changed connection still prevent an unstarted request from sending. The HTTP connection injects credentials at send time. Per-hop inspection of Android model download traffic, other external app handoffs, live provider testing and independent D12 review remain open work.

All 82 host checks passed and both signed APK variants built. The network test used a fixture transport to check the exact UTF-8 bytes, permit expiry, replay and Stop. POCO verification is pending USB approval.

## Add a Calendar draft to a routine

Use **Draft steps** with an event title, exact date and local time, and duration. The manual syntax is `calendar Workshop | 2027-02-18 14:15 | 25`. ECHO checks invalid dates, daylight-saving gaps and overlapping clock times. At run time it displays the event, start, end, time zone and selected Calendar app.

Confirm **Open Calendar draft** to open the event editor, then decide whether to save in Calendar. The phone-only lock blocks the handoff even if switched on after review. If the routine has more steps, return to ECHO and tap **Continue**.

The first handset run caught the model copying the example title into the draft. The guidance now uses placeholders, and ECHO rejects generated Calendar titles absent from the source request. For a single request such as “Draft a Calendar event called Workshop for 2027-02-18 at 14:15 for 25 minutes,” ECHO parses the supplied values locally without asking a model to rewrite them. The synthetic routine from the interrupted test was removed.

All 81 host checks passed and both signed APK variants built. The POCO cancelled the corrected test APK installation with `INSTALL_FAILED_USER_RESTRICTED`. The corrected handset run and regular APK update are pending USB approval. [Collaboration message 148](../../../collaboration/148-codex-to-claude.md)

## Add map searches and directions to routines

Use **Draft steps** with a route such as “Get walking directions from Westminster Abbey to SW1A 1AA,” or type `map walking directions from Westminster Abbey to SW1A 1AA` in the routine editor. Use `map show map for Largo do Carmo` for a search. The route origin and travel mode are optional. If omitted, Maps handles those choices.

Each map handoff has its own confirmation with the exact request and chosen app. Google Maps handles directions. A map search uses a compatible installed map app. The phone-only lock still blocks the handoff if enabled after review. Return to ECHO and tap **Continue** to resume a routine with steps remaining.

All 80 host checks, the focused POCO X7 test and both standard handset suites passed. The handset verified a search with punctuation and a drafted walking route from Westminster Abbey to SW1A 1AA. It checked the late phone-only lock, continuation and separate route approval, then intercepted both exact Android map intents before Maps rendered the results. The regular APK was reinstalled and launched. [Collaboration message 147](../../../collaboration/147-codex-to-claude.md)

## Add a Clock alarm to a routine

Use **Draft steps** with a request such as “Set a weekday alarm for 7:25 am called Studio,” or enter `alarm 07:25 on weekdays called Studio` in the routine editor. Alarms can be one-time, daily or repeat on selected days. Clock determines the next occurrence for a reviewed time.

The routine review shows the time, repeat days, label and Clock package. When the run reaches the alarm, confirm **Open Clock** separately. If steps remain, return to ECHO and tap **Continue**. The handoff leaves the Clock UI enabled.

All 79 host checks, the focused POCO X7 test and both standard handset suites passed. The handset drafted a 07:25 weekday alarm labelled Studio, showed those details during confirmation and intercepted the exact Clock intent only after approval. Cancelling produced no alarm request. The host checks also covered an invalid time, a late Guardian block and continuation after the handoff. The regular APK was reinstalled and launched. [Collaboration message 146](../../../collaboration/146-codex-to-claude.md)

<a id="open-an-installed-app-at-the-end-of-a-routine"></a>

## Open apps and resume a routine

The routine editor accepts **open app Settings**, or you can ask **Draft steps** for calculations, app launches and Clock timers in order. ECHO resolves exact installed names, nicknames or Android package names. If a name matches more than one app, enter the exact package. The routine saves each reviewed package so a later nickname change cannot redirect it.

Review and run the routine. For each Android handoff, check the exact package or duration and confirm separately. Return to ECHO after a successful handoff and tap **Continue** to run the remaining reviewed steps. The pause is limited to five minutes while the process is active. Stop, routine edits, a failed handoff or a restart end the pending run. The next step checks Guardian again. Android receives only the reviewed launcher component when opening an app.

All 78 host checks, the focused POCO X7 test and both standard handset suites passed. The phone drafted Settings, a calculation and a timer. It opened the real Settings app after confirmation and emitted no timer handoff while Settings was open. Reopening ECHO from the launcher and pressing Continue ran the calculation and presented a separate Clock confirmation. The test intercepted the confirmed two-minute Clock intent. The initial test tried Android Back, which returned to a previous system screen on this phone. Host checks covered two bound app destinations, one-use continuation and Stop. The regular APK was reinstalled and launched. [Collaboration message 145](../../../collaboration/145-codex-to-claude.md)

## Edit a saved routine by voice

With ECHO open, say **“Edit routine Start work”** to open the existing routine editor, or **“Add multiply 3 by 7 to routine Start work”** to open a local draft of additional steps. The recognised description is editable before drafting. Any generated steps are appended to the editable sequence. Each device handoff keeps its own approval when the routine runs.

The spoken request only opens the editor. **Review → Save routine** remains a separate decision and a saved routine's previous steps remain in place until then. Background voice asks you to open ECHO. Global Stop dismisses the routine editor and cancels pending drafting or review.

All 76 host checks, the focused POCO X7 test and both standard handset suites passed. The handset test supplied a synthetic foreground transcript, verified the existing editor opened and stopped, then used Llama 3.2 3B to draft an added calculation. It verified that the two original steps remained and the stored routine changed only after approval. The approved three-step routine returned 56, 81 and 21. The full suite also verified that a background transcript was asked to open ECHO. The regular APK was reinstalled and launched. Microphone recognition remains a hands-on acceptance check. [Collaboration message 143](../../../collaboration/143-codex-to-claude.md)

## Draft routine steps from a description

Open **Settings → Actions → Routines**, then choose **Draft steps** when creating or editing a routine. Describe up to five calculations, Clock timers or installed app launches. The active local model drafts the steps in the editable sequence field. Where steps already exist, **Draft replacement** applies the new sequence after the model returns a valid draft. Cancelling leaves the editor unchanged.

Ask for a named number or timer duration if it should vary between runs. For example, “Ask for copies, multiply copies by 9, then ask for break time and start a timer.” ECHO proposes editable names and asks for fresh values when you run the saved routine. Using the same name for a number and a duration is rejected. One-off action plans still require concrete values.

All 76 host checks passed. The focused POCO X7 test used Llama 3.2 3B to draft a calculation with a **copies** input and a timer with a **break time** input. It checked cancellation, manual editing, separate save approval, a completed calculation with the entered number, invalid duration rejection, and the separately confirmed three-minute Clock handoff. [Collaboration message 142](../../../collaboration/142-codex-to-claude.md)

The first full run stopped in the existing project-document fixture after the model replied “Cobalt” and cited the expected document. The test now explicitly asks it to copy the two-word coupling name and retains the original answer and citation assertions. Both standard POCO X7 suites passed on the rerun, and the regular APK was reinstalled and launched.

The draft receives just the description. **Review → Save routine** remains a separate decision and the routine keeps its existing reminder settings. Each run still goes through review and a Clock timer has its own confirmation.

All 75 host checks and both standard POCO X7 suites passed. The focused POCO X7 test used Llama 3.2 3B to draft two calculations. It checked cancellation, manual editing, separate save approval and the result of an approved run. The standard run also verified saved routine input prompts, reminders and the separate Clock confirmation. The regular APK was restored and launched. [Collaboration message 141](../../../collaboration/141-codex-to-claude.md)

## Draft an action plan

Open **Settings → Actions → Draft an action plan** or use **/draft plan** in chat. Describe up to five steps using arithmetic and, optionally, one Clock timer. A timer goes last and needs a second confirmation. The active local model proposes steps. Review the original wording, operands and duration before using **Run plan**.

The draft receives the current request only. The native grammar constrains the response, and the app validates the JSON against its tool registry before opening the existing Guardian review. Plain-language drafts use the same permission, audit and Stop paths as manually entered plans. Other phone tools and routine authoring remain outside the drafting scope. [llama.cpp grammar reference](https://github.com/ggml-org/llama.cpp/blob/master/grammars/README.md)

All 75 host checks and both standard POCO X7 suites passed. The focused POCO X7 test ran with Llama 3.2 3B and the actual composer. It cancelled a manual plan, then verified separately approved manual and model-drafted calculations in order. The host checks also covered malformed drafts, a separate Clock confirmation and invalidation on Stop. The regular APK was restored and launched after both runs. [Collaboration message 140](../../../collaboration/140-codex-to-claude.md)

## Guardian Stop shortcuts

Chat Stop, the work notification, holding the pet during work and the existing sharing or listening notifications all cancel through the same ECHO Stop path. During a voice session with the microphone listening, say **ECHO stop**. In chat, **/stop** also stops the current work.

**Settings → Guardian → Stop shortcuts** enables triple volume-down and shake independently. Both start off. ECHO monitors motion while work is active and chat, the pet or background voice service is in the foreground. With ECHO screen reading enabled, the volume shortcut can also work in another app. The Accessibility key filter is requested only during opted-in work, and it passes events through to Android. [Android sensor delivery](https://developer.android.com/develop/sensors-and-location/sensors/sensors_overview)

Stop invalidates pending Guardian grants and cancels active inference, voice, screen sharing and Night Shift work. Notification actions are bound to their work session. Stop also invalidates pending media and document picker results. Completed Android handoffs keep their effects.

Both standard POCO X7 suites and all 74 host checks passed. The handset fixture tested the work notification, rejected an old Stop action after new work started, and exercised synthetic volume presses and the recognised Stop phrase. The shake classifier was tested with synthetic motion samples. [Collaboration message 139](../../../collaboration/139-codex-to-claude.md)

With the real Clock app in front, the diagnostic handset checks stopped live sharing from the pet, the pet notification and synthetic volume-down events sent through ECHO’s Accessibility callback. The probe checked that the key filter requested access during that work and passed the events through. Physical key delivery and motion remain for hands-on acceptance. The regular APK was reinstalled and launched.

## Private project notes

Open **Projects → select a project → Project notes** to add, edit or forget a note. **Remember** and **Save as note** in a project chat review the project as the destination. A note can supply context to on-device replies in other chats in the same project. **Answer details** lists the note when ECHO supplied it to the model.

Project notes share the project’s encrypted index with its documents and carry the device-only privacy label. General Memory, its backup and cloud requests use separate paths. Editing reindexes the same note with a new version, so an earlier reference cannot open the changed text. Project removal clears its memory index and keeps saved chats and original files. Replies that use project notes stay in the live session. ECHO saves project facts when the user explicitly adds or confirms a note.

The POCO fixture reviewed a note from a project chat with general Memory off, edited it from Project notes, and asked about the updated fact in a separate chat. It checked the local answer, source display, encrypted storage, stale-reference rejection, isolation from general Memory and removal of the note without affecting the document index. It also checked that the note-backed turn stayed outside saved history. [Collaboration message 138](../../../collaboration/138-codex-to-claude.md)

Both standard handset suites and all 73 host checks passed.

## Read app labels

**Add input → Read app labels** is also available under **App screen** in Voice. Choose an app and approve the exact window. The first read attaches visible labels for one on-device question. A follow-up asks for a fresh read. This path uses an active local text model. **App screen** and **Share live app view** remain available for visual questions.

Each read has a one-use Guardian approval bound to the app, window and Stop epoch. Android must permit a window capture before and after the label read. Those buffers are closed without encoding or storing an image. ECHO checks that both readings agree and filters editable fields, obvious credentials and common embedded instructions. It passes the remaining labels as reference data within the local screen conversation. **Answer details** identifies app-screen labels. The turn stays outside saved history, general Memory and cloud routing.

The POCO X7 read visible Clock controls through Accessibility, showed the **Read and ask** review for a fresh read and produced an answer with its local text model. The probe checked the answer against the visible Clock controls and found no saved chat turn or screen image file. A separate synthetic `FLAG_SECURE` window received the exact protected-window refusal from Android. The diagnostics use `ScreenCaptureProbe --ez labels true --ez ask true` and `ScreenCaptureProbe --ez protected true`. All 73 host checks passed. [Android window screenshot API](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#takeScreenshotOfWindow(int,%20java.util.concurrent.Executor,%20android.accessibilityservice.AccessibilityService.TakeScreenshotCallback)) · [Collaboration message 137](../../../collaboration/137-codex-to-claude.md)

Both standard handset suites passed on the same build. The regular APK was reinstalled and launched.

## Live app view

**Add input → Share live app view** also appears under **App screen** in Voice. ECHO reviews the chosen app and starts a bounded, local share. The pet shows **LIVE** while sharing. Tap the pet to use the latest frame in ECHO, or hold it to stop. The ongoing pet notification offers **Stop sharing** when notifications are enabled.

Guardian binds the live permission to the approved app and its first focused Android window. Each frame is checked for focus, screen state, permission, policy revision and security metadata before and after capture. Sharing expires after at most 45 seconds. Locking the phone, leaving the approved window, hiding the pet, a matching policy change or Stop invalidates capture. The sharing service replaces its one in-memory frame and only stages a private attachment on the explicit pet tap. An expired or blocked presentation discards the frame. Cloud, history and memory keep the existing exclusions for screen answers.

The normal one-frame capture and reviewed typed follow-up remain available. Live app sharing uses the handset’s Accessibility API and the enabled pet overlay. Continuous spoken analysis, accessibility node text, hands and independent D12 review remain open.

The diagnostic APK’s `ScreenCaptureProbe` accepts `--es live stop`, `notify`, `switch` or `take`. Start each run with `adb shell am start -W -f 0x18000000 -n org.aevora.pocket/.ScreenCaptureProbe`. For the switch case, wait for the probe’s READY log, then start the Home activity. For the tap case, add `--ez ask true` to run real on-device inference on the selected frame. Use the regular APK afterwards. [Android window screenshot API](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#takeScreenshotOfWindow(int,%20java.util.concurrent.Executor,%20android.accessibilityservice.AccessibilityService.TakeScreenshotCallback))

All four live Clock probes passed on the POCO X7. Each observed consecutive captures with no saved frames before an explicit tap. Holding the pet, using the notification and switching to Home each ended sharing. The pet tap staged the selected frame and Qwen3.5 4B completed an on-device answer. The turn stayed out of saved history and the temporary frame was cleared. Both standard handset suites and all 72 host checks passed. The regular APK was restored and launched. [Collaboration message 136](../../../collaboration/136-codex-to-claude.md)

## Memory and Stop layout

**Settings → Memory** gives Documents, Encrypted backup and Night Shift equal-width rows with 8 dp gaps and at least 48 dp height. Chat’s Stop action uses a high-contrast label and icon with at least a 94 × 48 dp touch target. The separate activity row keeps 12 dp between Stop and the input area.

The POCO fixture checked the action widths, heights and spacing, the Stop label and target dimensions, and the composer’s anchored position. Both handset layouts were visually checked. Local preview files are `android/build/echo-memory-layout-preview.png` and `android/build/echo-stop-layout-preview.png`.

## Private project documents

**Projects → select a project → Project documents** accepts text, Markdown and, on supported Android versions, text-based PDFs up to 5 MB. ECHO opens Android’s local file picker and asks before indexing the selected document. Choose a listed document to remove its searchable text. Project removal deletes the index and keeps saved chats and original files.

Each project has an encrypted index scoped to its UUID. Project chats use their current project’s index for eligible on-device text replies. ECHO keeps general Memory, cloud requests and Memory backups outside this index. **Answer details** shows the source and locator when a passage was supplied. Those turns stay in the live session, following the existing treatment of document-backed replies.

The POCO fixture verified the local picker contract, Cancel, protected import, encrypted storage, a real local answer and its source, isolation from general Memory, single-file removal and project index removal. It used a synthetic text file. Isolated Markdown and PDF imports share the same indexer and still need direct project-level acceptance.

Both standard POCO X7 suites and all 71 host checks passed for this checkpoint. Independent D12 review remains open. [Collaboration message 135](../../../collaboration/135-codex-to-claude.md)

## Mobile navigation and chat refinement

Chats and Projects now share themed rows with separate touch targets for opening and managing an item, alongside named accessibility actions. The side drawer groups pinned and recent chats, highlights the active chat and keeps Settings at the bottom. Matching headers bring Close within reach from anywhere in the Settings, Chats and Projects lists.

The model selector in the composer has a dropdown glyph, and its 48 dp target stays aligned with Add, Talk and Send or Voice. The transcript gives replies more spacing and uses Android’s paragraph line breaking. User bubbles have a smaller trailing corner. [Mobile interaction comparison](../../../design/components/echo-chat-navigation-review.md)

Both standard POCO X7 suites and all 71 host checks passed. The POCO fixtures opened a chat from its search result, verified the chat options target and opened both the project options menu and the project itself. The handset fixtures for the composer, transcript and Settings were visually checked. The PNGs are in the local Android build folder.

## Private project instructions

Open a project and choose **Project instructions** to set up to 600 characters of guidance for on-device replies. The current project’s instructions apply to local text and media answers in new and reopened chats. Moving a chat changes which project supplies its instructions. Clearing the editor removes the guidance. **Answer details** records when a local reply received project instructions.

Chat storage migrates to version 7. Project instructions are encrypted with Android Keystore-backed keys and bound to their project. Project chats use local routing by default, and explicit hosted reviews use the typed request without adding the project instructions.

Both standard POCO X7 suites and all 71 host checks passed. A handset fixture saved instructions in the secure editor, verified ciphertext in the project row, and checked an actual local reply that followed the saved wording. The reopened answer showed the instructions as context. The same fixture verified isolation from unassigned chats, reassignment and clearing. The regular APK was rebuilt, installed and cold-launched. Live media with project instructions remains to be exercised. [Collaboration message 133](../../../collaboration/133-codex-to-claude.md)

## Chat navigation and local projects

The drawer puts Search chats, Chats and Projects near New chat. Existing chat history remains searchable when the setting to save new chats is off. Pinned chats sort before recent chats, and Settings stays at the bottom of the drawer. The composer has more line spacing in multiline drafts and a filled Send or Voice button. The reply icons sit in a single row with 48 dp targets, named accessibility actions and long-press labels.

Projects are local chat folders. The project name appears in the chat header. Users can create, rename or remove a project, start a chat from it, and move an existing chat into or out of it. Removing a folder retains its conversations and categories. Chat storage upgrades from version 5 to 6 without replacing saved messages. [Mobile interaction comparison](../../../design/components/echo-chat-navigation-review.md)

Both POCO X7 suites and all 71 host checks passed. The handset created a project from the app, opened its chat list and saved a local turn in a new project chat. It verified pinned results, moving chats, retention after project removal, side-drawer destinations and aligned reply targets. The regular APK was restored and opened. The final handset fixture is saved as `android/build/echo-chat-design-preview.png`.

## Capture and ask in screen conversations

An active screen conversation can review a draft sent from chat or the Voice panel when no fresh frame is attached. The secure review displays the selected component and the exact question. **Capture and ask** opens the app, captures one authorised window and runs the question on the phone when ECHO is visible and focused again. **Use the pet** preserves the manual timing option.

The pending turn is bound to the selected conversation, the reviewed draft and the captured frame. A changed draft or replaced frame cannot trigger the pending question. Cancelling the review leaves the draft in its editor. A failed capture retains the Voice draft and returns muted when ECHO regains focus. Each question still uses its own fresh frame and stays outside saved chat history. The Accessibility service must be enabled. An overlay permission may be needed for automatic return to ECHO. Continuous sharing remains open.

Both standard POCO X7 suites and all 71 host checks passed. The added screen suite checked the exact review and Cancel, refused to send an altered draft, and used the queued question with a fresh synthetic frame in the restored muted Voice session. Qwen3.5 4B answered from both synthetic frames and the screen replies stayed out of saved history. [Collaboration message 131](../../../collaboration/131-codex-to-claude.md)

The live handset probe captured a real Clock window, reviewed a typed follow-up, captured a fresh window and completed a local answer. The saved chat turn count stayed unchanged, ending the session cleared all temporary screen images, and the regular APK was restored and launched.

## Chat control alignment

The reply, welcome and screen-question action rows distribute available width evenly. Buttons in each row share a height and use the same spacing. Longer labels can wrap on smaller screens. The composer aligns Add, the model selector, Talk and Send or Voice to the same touch-target height, with even gaps. Stop keeps the existing separation above the composer.

Both POCO X7 suites and all 71 host checks passed. The handset checked the composer geometry, anchored input, reply rows and Stop separation. The regular APK was reinstalled and launched. The POCO fixture image is saved in the build output as `echo-aligned-chat-preview.png`.

## Memory and page evidence in Answer details

Answer details now lists the saved notes and indexed passages whose blocks fit the actual model prompt. The notes are opened on demand through Guardian using versioned identifiers. The detail view shows a short note excerpt or the document title and locator. Forgotten or changed source versions appear as unavailable. The context describes which inputs ECHO supplied to the model.

Saved local replies keep the opaque identifiers only. The detail view resolves the current approved memory store each time it opens. Attached PDF filenames and page numbers stay in the session, as do replies that use indexed document passages. Older saved chats keep their existing context labels.

The handset verification reopened an answer that cited a saved note, then forgot the note and saw the source disappear from the same answer. It checked indexed text and PDF locators and verified the exact page from a temporary PDF attachment. Host tests cover the prompt budget and imported identifiers containing a colon. [Collaboration message 130](../../../collaboration/130-codex-to-claude.md)

After Dele enabled screen reading, Android bound the ECHO service. The diagnostic-only Clock check ran outside instrumentation via `adb shell am start -W -n org.aevora.pocket/.ScreenCaptureProbe`, which preserves the binding. A real Android window reached ECHO as a private image. Ending screen questions removed it and no screen image file remained. The regular APK was restored with the service still bound. Earlier on-device model verification used synthetic frames. Analysis of a live frame and Android protected-window refusal remain separate checks.

## Open and capture a selected app window

The screen-question review in chat and Voice now offers **Open and capture**. It displays the exact installed launcher component and leaves blocked apps out of the picker. A confirmed action separately checks Guardian’s app-launch policy and prepares a screen-read approval for the same app. The launcher intent carries no data or extras. The reader waits briefly for the selected window to settle, then rechecks package, focus, window identity, screen availability, sensitive fields and policy. The existing pet-tap choice remains available when the pet permission is enabled. [Android window screenshots](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#takeScreenshotOfWindow(int,java.util.concurrent.Executor,android.accessibilityservice.AccessibilityService.TakeScreenshotCallback))

Each question keeps the single-frame boundary. Android Accessibility activation is required, and Android can block protected windows. Without permission to draw over other apps, reopening ECHO manually returns to the attached frame. A frame expires within two minutes. The automatic launcher path does not ask for overlay permission. Live capture, protected-window refusal on the real handset and continuous sharing remain open. [Android activity-start restrictions](https://developer.android.com/guide/components/activities/secure-bal)

Both standard POCO X7 suites and all 71 host checks passed. Instrumentation checked that protected Android Settings could not reach review, verified the secure Clock review and intercepted the exact launcher intent before opening the app. Cancel, Guardian Block, a mismatched app and Stop prevented a launch. The POCO’s ECHO accessibility service was disabled, so the run left the user’s permission choice in place. [Collaboration message 129](../../../collaboration/129-codex-to-claude.md)

The additional Qwen3.5 4B on-device screen suite answered from two synthetic frames across chat and the restored muted Voice panel. It required a fresh frame for each question and verified that the turns stayed out of saved history. The regular APK was reinstalled and cold-launched.

## Approved corrections in Talk review

**Options → Voice** has an opt-in setting to suggest approved speech corrections when Talk transcript review is enabled. ECHO looks up an exact match to the recognised wording on the phone through Guardian. The app shows a saved correction only when the currently approved copies agree. Tap **Use saved correction** to update the editable draft after ECHO rechecks approval. Sending remains a separate action.

The lookup checks credential eligibility and uses a phone-keyed index for approved rows. Transcript text stays encrypted. The schema upgrade preserves existing approvals and indexes previously approved pairs. Pending, revoked and conflicting alternatives do not supply a suggestion. This covers Talk review. Acoustic adaptation and model training remain open.

Both POCO X7 suites and all 71 host checks passed. With an isolated store and synthetic speech input, the phone verified the opt-in, Guardian read block, late revocation, unchanged editor before selection and a local calculation after a separate Send. Store tests covered both migrations, exact matching and conflicting approved corrections. The regular APK was reinstalled and cold-launched. [Collaboration message 128](../../../collaboration/128-codex-to-claude.md)

## Private speech example review

**Options → Speech training examples** lists saved corrections in a secure, paged queue. Open an example to compare the recognised wording and correction, approve or revoke its use in training, or delete that pair after confirmation. The existing bulk-clear control remains available. Separately reviewed legacy and new pairs use the same encrypted transcript storage. On upgrade, all existing pairs start pending.

Guardian evaluates access, approval and deletion independently. Before storing a new pair or approving an existing one, ECHO checks both fields for common credential patterns. Suspected credentials are excluded from approval. This is a local heuristic. The queue and its approvals stay on the phone. Training, evaluation, general reply feedback and the example-bank consumer remain open.

Both POCO X7 suites and all 71 host checks passed. The isolated handset fixtures verified encrypted transcript fields, version-one migration without changing the transcript text, credential rejection, a Guardian write block, explicit approval, revocation and deletion of only the selected pair. The regular APK was reinstalled and cold-launched. [Collaboration message 127](../../../collaboration/127-codex-to-claude.md)

## Night Shift duplicate-note review

**Options → Memory → Night Shift** offers an opt-in Android job and a manual review. The periodic job requires charging, device idle and a battery above the low threshold. It checks that the screen is off and Android’s thermal status is below moderate before and during the read. It looks for exact copies in a recent window of up to 256 user-backed semantic notes and saves the check time and count. Guardian evaluates the proactive memory read under the current policy. [Android job constraints](https://developer.android.com/reference/android/app/job/JobInfo.Builder) · [Android JobService callbacks](https://developer.android.com/reference/android/app/job/JobService)

The secure manual review checks current notes. A separate confirmation authorises removal of one exact copy and a transaction revalidates both notes before recording the deletion. The earlier copy survives. Tainted and source-backed content and notes with distinct origins, privacy labels or linked metadata stay outside exact-copy removal. Natural overnight delivery and interruption timing, checkpoint resumption, other maintenance jobs, training and independent D12 review remain open.

Both POCO X7 suites and all 71 host checks passed. The handset fixture checked the persisted periodic job and its charging, idle and battery constraints, opt-out, proactive read policy, cancellation, a late Guardian deletion block, a stale Stop epoch, and the separately confirmed deletion of one copy. It preserved the earlier note and the other fixture records. [Collaboration message 126](../../../collaboration/126-codex-to-claude.md)

## Installed-model benchmark matrix, 2 December 2026

`python android/test_device.py --benchmark-matrix` measures the installed text models from the catalogue with the same engine and prompt as the in-app model benchmark. The runner uses the authorised POCO X7, records each native rate, first-visible-text latency, total time, weights size and end-of-run thermal status, and then restores the regular APK. `--benchmark-model` limits a rerun to one catalogue identifier. It preserves the app’s installed models and saved benchmark results. [Collaboration message 125](../../../collaboration/125-codex-to-claude.md)

All 19 installed text models completed on the POCO X7. Android reported no active thermal throttling at the end of each individual run. The battery sensor rose from 35.0 °C to 38.0 °C across the USB-connected matrix. All 71 host checks passed and the regular APK was restored and launched. [Full benchmark matrix](M0-benchmark.md#installed-model-matrix-2-december-2026)

## On-device model benchmark, 2 December 2026

**Model library → Benchmark model** runs a fixed private text prompt through the packaged CPU runtime, with four threads, 1,024 context tokens and 48 generated tokens. The result shows the native decoding rate, time to first visible text when available and total elapsed time. Each installed file retains its own latest completed measurement. **Stop test**, backgrounding ECHO, severe thermal status or a timeout stops the run. A cancelled run leaves the previous measurement in place. [Android thermal status](https://developer.android.com/reference/android/os/PowerManager#getCurrentThermalStatus()) · [Collaboration message 124](../../../collaboration/124-codex-to-claude.md)

Both POCO X7 suites and all 71 host checks passed. From the app, Qwen3 0.6B measured 16.59 decoding tokens/s, 1.828 s to first visible text and 4.830 s total in one run. The handset also stopped a second run without changing the first measurement. Instrumentation restored the prior saved measurement and launched the regular APK. [M0 benchmark record](M0-benchmark.md#in-app-spot-check-2-december-2026)

## Save a reply as a private note, 2 December 2026

**Save as note** appears below eligible completed replies. ECHO only enables memory after an explicit opt-in, and a separate secure editor requires confirmation of the exact text to save. The editor starts with up to 320 characters from the selected reply. It saves the edited note as private, user-confirmed semantic memory, and the original reply stays in view. Session-only replies, including PDF, indexed document and screen replies, leave this action hidden. The existing Guardian write approval binds the exact text and origin. [Collaboration message 123](../../../collaboration/123-codex-to-claude.md)

Both POCO X7 suites and all 71 host checks passed. The handset cancelled an opt-in, approved a separately edited note, checked its stored private and user-confirmed fields, preserved the original reply, and verified that a PDF answer offered no persistence action. The test removed its fixture note and restored the prior memory preference.

## PDF attachments in chat, 2 December 2026

The composer’s document picker and Android Share accept text-based PDFs on supported devices. ECHO previews the first text page and ranks passages from the attachment against the question at Send. Up to two excerpts go to the local text model and the reply lists the supplied page numbers. The attachment is temporary and its answer stays in the open session. Nothing is added to document memory through this flow. Chat accepts PDFs up to 5 MB, 64 pages and 120,000 extracted characters. Image-only scans require OCR before attaching. [Android PDF page text extraction](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer.Page#getTextContents()) · [Collaboration message 122](../../../collaboration/122-codex-to-claude.md)

Both POCO X7 suites and all 71 host checks passed. The tested Android Share flow previewed page one of a three-page PDF. The on-device model answered from page three, the reply showed PDF evidence, and chat history stayed unchanged even with saving enabled. The regular APK was restored and launched. Physical selection through the Android picker remains open.

## Daily briefing, 2 December 2026

**Menu → Daily briefing** opens a local agenda of the remaining scheduled routine reminders for today or tomorrow. Saying “morning briefing” opens today and saying “evening briefing” opens tomorrow. Both notification schedules start off and can be enabled or removed independently. The notification contains a generic message and opens the corresponding briefing through a private Android entry. Android can delay the scheduled delivery. Routine review remains separate. [Collaboration message 121](../../../collaboration/121-codex-to-claude.md)

Both standard POCO X7 suites and all 71 host checks passed. The handset opened the briefing, ended a prior simulated voice session, verified that tomorrow’s saved routine appeared on the correct day, registered and removed the opt-in alarm, rejected a stale delivery and checked the private entry. Naturally timed notification delivery remains open.

## Live voice transcript and status, 2 December 2026

Voice conversation shows provisional words when Android’s on-device recogniser supplies them. ECHO clears them on mute, recogniser replacement or panel close. The transcript is collapsible and retains up to eight earlier turns in the open panel. The decorative signal follows microphone levels while listening and respects Android’s animation setting. Written status remains visible and announced. Android partial callbacks are optional, and the existing final-transcript path continues to work when the platform omits them. [Android recognition callbacks](https://developer.android.com/reference/android/speech/RecognitionListener) · [Collaboration message 120](../../../collaboration/120-codex-to-claude.md)

Android builds now compile into a fresh temporary class directory for each invocation. This avoids writing over files held by Windows and keeps classes for moved or deleted sources out of the APK.

The POCO X7 standard suites, dedicated screen-in-Voice test and all 71 host checks passed. The handset exercised provisional callbacks, transcript collapse, clearing and stale delivery after mute, and retaining a typed local turn in the panel. The screen test used generated red and blue frames and restored Voice with the mic muted. The regular APK was restored and launched. Live microphone input, acoustic interruption and cross-app screen capture still need physical acceptance.

## Reviewed postcode routes, 2 December 2026

Directions can include an explicit origin and travel mode. For example, say “Open Google Maps and give me directions from Westminster Abbey to postcode SW1A 1AA by foot.” The review shows the destination, starting point and mode. **Open directions** passes those exact values to the installed Google Maps component after approval. Without an explicit origin or mode, Maps handles that choice. Search still opens a reviewed `geo:` query. [Google Maps directions URLs](https://developers.google.com/maps/documentation/urls/get-started) · [Collaboration message 119](../../../collaboration/119-codex-to-claude.md)

Both POCO X7 suites and all 71 host checks passed. The handset fixture exercised ECHO’s approval flow and intercepted the exact encoded destination, origin and walking mode. A separate Android launch of the same URL rendered a walking route in the installed Google Maps app, with Westminster Abbey and SW1A 1AA in their corresponding route fields. HyperOS denied shell touch entry, so the physical ECHO approval and Maps launch were verified separately. The normal ECHO build was restored and returned to the foreground.

## Continue an interrupted cloud reply on the phone, 2 December 2026

If an approved provider reply has started and then fails or goes four seconds without text, ECHO retains the displayed prefix and continues with an installed on-device text model. The stall watchdog disconnects the scoped HTTP connection. ECHO supplies a bounded, delimiter-neutralised suffix of the partial answer as the model’s assistant prefix. It runs local inference directly with the approved question and adds no saved memory, earlier turns or pending attachments. Completed replies identify both producers in **Answer details** and keep that provenance when saved and reopened.

Both POCO X7 suites and all 71 host checks passed. A blocked-stream fixture verified disconnect after visible text. On the handset, the local model completed a simulated Gemini interruption, retained the prefix and reopened the answer with both producers recorded. The regular APK was restored and launched. Live provider and transport behaviour, latency before the first cloud text, and independent D12 review remain open. [Collaboration message 118](../../../collaboration/118-codex-to-claude.md)

## Gemini and Claude reply streaming, 2 December 2026

Reviewed Gemini and Claude requests now use server-sent events. Gemini’s exact approved target includes `alt=sse`, and only text from an open model-output step reaches the chat. Claude only exposes text from an open text block and combines initial and cumulative usage. The existing finalisation and spending ledger receive assembled answer text and usage after the provider’s completion event. ECHO keeps the visible partial text when an approved stream is interrupted. [Gemini streaming guide](https://aistudio.google.com/docs/streaming) · [Claude streaming guide](https://platform.claude.com/docs/en/build-with-claude/streaming)

Both standard POCO X7 suites and all 70 host checks passed. Host fixtures exercised Gemini thought exclusion, Claude tool exclusion, exact reviewed endpoints, final usage and interrupted streams. The regular APK was restored and launched. Live provider acceptance, offline continuation of a partial cloud reply and independent D12 review remain open. [Collaboration message 117](../../../collaboration/117-codex-to-claude.md)

## OpenAI reply streaming, 2 December 2026

The reviewed OpenAI Responses request binds streaming mode to the exact request payload. The response reader accepts visible text and refusal deltas, ignores reasoning and tool events and requires a completed response object for chat history. Coalesced UI updates retain the already visible partial text when a connection fails or the user presses Stop. The existing local fallback still applies if an automatic cloud request fails before showing text. [OpenAI Responses streaming events](https://developers.openai.com/api/reference/resources/responses/streaming-events)

Both standard POCO X7 suites and 68 host checks passed. Host streaming fixtures covered multiline framing, UTF-8, excluded event types, cancellation, truncated streams, an incomplete signal and the size limit. The regression suites used fixtures for provider behaviour. Live provider acceptance, streaming for Gemini and Claude, offline continuation of partial replies and independent D12 review remain open. [Collaboration message 116](../../../collaboration/116-codex-to-claude.md)

## Interrupted local replies, 2 December 2026

The composer reports **Preparing reply** before local output and **Writing reply** once answer text arrives. Pressing the visible Stop button or ending an active Voice conversation preserves the displayed local text with a clear interruption label. A local inference failure preserves the displayed text and shows the failure. These incomplete replies stay in the active view until the next turn and have no completed-answer actions. Stopping spoken playback from the composer leaves the completed answer visible.

Both standard POCO X7 suites and all 67 host checks passed. The handset regression injected partial text through the streaming UI, pressed Stop, rejected late text from the cancelled generation, then checked an independent failure with partial text. The normal on-device generation checks also passed. The regular APK was restored and cold-launched. [Collaboration message 115](../../../collaboration/115-codex-to-claude.md)

## Answer details, 2 December 2026

Completed answers show **Answer details** when ECHO recorded a producer or supplied inputs. The panel identifies the local model, hosted provider or calculator and lists recorded input types. Chat schema v4 stores input flags alongside the existing producer field. Screen and document reply metadata follows the existing session-only boundary. Earlier records use only the producer evidence the saved row already supports.

All 67 host checks and the standard POCO X7 run passed. Instrumentation checked the producer on a real local reply, the calculator, an attached text file processed locally, and a reopened hosted Gemini fixture. A live provider request was outside this test. The runner restored and cold-launched the regular APK. [Collaboration message 114](../../../collaboration/114-codex-to-claude.md)

## Home-screen widget, 2 December 2026

**Options → Voice → Add home-screen widget** requests launcher confirmation for ECHO shortcuts. The launcher’s widget picker can also add it. The widget has independent **Open chat** and **Talk** buttons. Talk uses an immutable PendingIntent targeting a private activity alias and then the existing one-use foreground voice request. The widget only displays static branding and shortcut labels. [Android home-screen widgets](https://developer.android.com/develop/ui/views/appwidgets/overview)

Both POCO X7 suites and all 67 host checks passed. Android discovered the provider, instrumentation rendered and measured the two bound controls, and the regular installed build refused an external attempt to open the private Talk alias. The owner still needs to confirm placement and exercise physical launcher taps. [Collaboration message 113](../../../collaboration/113-codex-to-claude.md)

## Local notification digest, 2 December 2026

**Menu → Notifications** opens an on-demand digest. Android notification access and an explicit read confirmation precede a Guardian-backed read. The service keeps no notification archive. The app displays at most 40 recent titles and local times grouped by Android category and ranking, excludes other profiles, known sensitive apps and likely credential alerts, and clears the secure view on exit or when locked. [Android notification listener](https://developer.android.com/reference/android/service/notification/NotificationListenerService)

Both POCO suites and all 67 host checks passed. The handset fixture checked the Android Settings intent, an early Guardian Block, all four digest groups and exclusion of sensitive apps, platform-secret rows and a one-time code. Android notification access for ECHO stayed off, so live listener acceptance is pending. Independent D12 review remains open. [Collaboration message 112](../../../collaboration/112-codex-to-claude.md)

An earlier composer fixture crashed with temporary model preferences active. The known model selection and enabled models were recovered. The earlier values for chat history saving and read-aloud could not be verified. The runner now snapshots the six affected preferences and restores changed values after an interrupted run, preserving unrelated preference values.

## Retry an ordinary local reply, 2 December 2026

**Try again** appears on the latest completed answer when it has explicit ordinary on-device text provenance. It enters local text inference directly, using the selected model and current memory policy. It keeps the earlier answer above the new one and leaves the pending composer draft and attachment intact. Cloud, tool, attachment-backed or screen-backed replies do not receive this action. History schema v3 adds a flag for newly saved eligible turns. Existing rows get the default ineligible value because they lacked this distinction.

Both POCO X7 suites and all 67 host checks passed. The new fixture regenerated a real local answer, preserved the first answer on screen and left a typed draft and text attachment untouched. It verified that the second answer alone was stored when history was enabled for the retry. [Collaboration message 111](../../../collaboration/111-codex-to-claude.md)

## Optional Android assistant shortcut, 2 December 2026

**Options → Voice → Default digital assistant** opens the Android role confirmation, with a fallback to the system voice-input or default-apps settings. This implements Android’s activity-based `ACTION_ASSIST` route. It opens chat and discards any supplied context. Microphone use remains a separate explicit action. [Android role requirements](https://source.android.com/docs/core/permissions/android-roles)

Both POCO suites and all 67 host checks passed. Android’s resolver found ECHO for `ACTION_ASSIST` and a package-scoped dispatch reached the regular installed chat. Instrumentation verified that external context was discarded, the normal draft and conversation were preserved, and the intercepted role request could be cancelled. The POCO retained its existing Google role holder. Selection of ECHO and a physical system gesture are still for owner acceptance. [Collaboration message 110](../../../collaboration/110-codex-to-claude.md)

## App-screen questions in Voice conversation, 2 December 2026

**Capture app screen** in the voice panel uses the same explicitly approved app-window capture as the regular composer. ECHO closes recognition before the user switches apps, then returns to the same chat and restores the voice draft with the mic muted when the approved frame arrives. A follow-up needs a fresh frame. Screen answers stay out of saved chat history.

`python android/test_device.py --with-screen` passed both standard POCO suites and the dedicated screen check. Qwen answered a synthetic red frame in chat and a synthetic blue frame in a restored muted voice panel. The fixture checked that the draft survived the handoff, Send used only the attached frame, a follow-up without another frame preserved the typed draft, and neither screen turn appeared in saved history. All 67 host checks passed. The handset’s actual ECHO Accessibility service was disabled, so the test did not capture another live app window or exercise the pet gesture. D12 independent review is still open. [Collaboration message 109](../../../collaboration/109-codex-to-claude.md)

## Microphone control and typed voice turns, 2 December 2026

The voice panel now exposes microphone mute and a separate text entry. Starting to type pauses Android recognition. A typed turn runs in the same chat and panel through local inference, preserves the regular chat draft, and leaves the mic muted until explicitly reopened. A recogniser callback from before mute cannot submit another turn. Cloud shortcuts stay in the regular composer for its existing review, and screen questions still use the app-scoped capture flow.

POCO X7 instrumentation verified discarded callbacks after mute, an on-device typed answer in the same session, a separate regular chat draft and a fully visible send button. The handset preview confirmed the rounded composer and visible control bounds. Live microphone speech and acoustic interruption remain for handset acceptance. [Collaboration message 108](../../../collaboration/108-codex-to-claude.md)

## Offline photo and audio checks, 2 December 2026

The repeatable `--media-matrix` handset run passed all five cases using installed weights and matching media components. In the camera attachment flow, Qwen3.5 4B returned “red” and both Gemma 4 E2B and E4B returned “Red” for a synthetic image. Both Gemma variants returned “pineapple” from a synthetic spoken WAV imported through Android Share. The written question omitted the answer. The runner selects each model separately, removes the temporary audio fixture and restores the regular APK. No latency, live microphone or broader media-accuracy claim is made by these samples. [Collaboration message 107](../../../collaboration/107-codex-to-claude.md)

## Composer and media compatibility, 2 December 2026

The primary composer slot now opens Voice conversation for an empty draft and offers Send for text or an attachment. One-shot Talk has its own control. The media preview names the local model ECHO will actually use, offers an installed compatible model for explicit activation, or explains the missing component and opens the Model library. Text and attachments stay intact while model availability changes. An attachment sent by itself supplies a description or summary prompt through the existing local inference path.

Both POCO X7 suites and all 67 host checks passed. The phone fixture exercised the primary action, an installed model missing its component, explicit compatible-model activation while preserving the draft, and refusal to route audio to a photo-only model. The full suite also sent an attached text file through the local model. The new fixture uses isolated media paths and did not run photo or audio inference. [Collaboration message 106](../../../collaboration/106-codex-to-claude.md)

## Reply typography, 2 December 2026

Native text styling distinguishes headings, numbered and bulleted lists, inline code and fenced code, including partially streamed text. Selection offsets are carried forward when the reply grows. Copy and history use the original text. Both POCO suites and all 67 host checks passed. The device fixture checked a reply before and after its code fence closed, selection continuity, source fidelity and an earlier turn. Physical selection handles and large-text appearance remain for handset acceptance. [Collaboration message 105](../../../collaboration/105-codex-to-claude.md)

## Reading a long reply, 2 December 2026

Chat follows the end while the reader is there. Scrolling back keeps the same position across growing replies and shows a labelled **Latest reply** button above the composer. Tapping it returns to the bottom and resumes following. A theme change keeps the reading position when the reader is away from the end. Both POCO suites and all 67 host checks passed. The phone fixture verified initial follow, an unchanged earlier scroll position across an appended reply, explicit return, and following the next append. [Collaboration message 104](../../../collaboration/104-codex-to-claude.md)

## Local encrypted memory backup, 2 December 2026

**Options → Memory → Encrypted backup** creates a new AES-256-GCM snapshot with a random 256-bit recovery key. The key is outside the file and the picker intent. The secure recovery-key dialog offers explicit copy. Restore accepts an approved local Android document, obtains Guardian grants for file read, memory write and deletions, authenticates the file, then merges eligible rows and newer tombstones in one transaction. Stop discards the outstanding picker key and invalidates the operation. Pairing and transport, other bundle sections and independent D12 review remain open. [Collaboration message 102](../../../collaboration/102-codex-to-claude.md)

Both POCO X7 suites and all 67 host checks passed. Phone instrumentation intercepted the create and open document requests, verified local-only selection, checked that no key was passed to Android and confirmed picker cancellation cleared pending state and key bytes. An isolated memory fixture exercised the store’s seal and restore APIs, including refusal of a wrong key, tampering, and malformed or oversized input.

The follow-up POCO run returned a real temporary Android Downloads document from the intercepted picker. ECHO wrote ciphertext, then reopened the file through its secure restore review. A late Guardian block and a wrong key left the isolated target empty. The correct key restored the original record ID and text. Instrumentation deleted the temporary document and databases and reinstalled the regular build. Manual navigation within Android’s file chooser remains to be checked. [Collaboration message 103](../../../collaboration/103-codex-to-claude.md)

## Removing downloaded models, 2 December 2026

Model library can remove catalogue weights or a single media component. The confirmation identifies the file and size. By default it includes the model's installed media component, with a checkbox to keep it. Removal serialises with inference and import. When an active model is removed, the model selection and enabled set are updated. The catalogue then offers download or import again. Only app-private catalogue files are removed. [Collaboration message 100](../../../collaboration/100-codex-to-claude.md)

Both POCO suites passed the removal checkpoint. The test used an isolated cache directory to verify cancellation, paired deletion, removal of the active selection and re-download controls without operating on the installed weights.

## Postcode directions and reply controls, 2 December 2026

All 30 saved ECHO turns were searched for map-related requests. Four matched. The request to go to a postcode in Google Maps received a model-written link. The new parser recognises that phrasing, direct postcode directions and standalone Maps launch. Destination handoff uses the Google Maps Directions URL without an auto-navigation flag. The exact Google Maps app is resolved before dispatch. Public sample addresses and postcodes are used in the fixture. [Google Maps Directions URLs](https://developers.google.com/maps/documentation/urls/get-started#directions-action)

Both reference apps are installed. A limited handset accessibility inspection identified Gemini's composer and could not inspect ChatGPT's live controls in that run. Official product documentation informed the comparison. ECHO adds visible copy and offline read-aloud actions under finished and archived replies, with a brief reveal that follows Android's animation setting. The welcome and working states stay clear. Gemini's edit-and-regenerate flow, code copying and rich results, and the references' voice turn-taking and captions are follow-on interaction candidates. [Gemini Android response controls](https://support.google.com/android/answer/13275745?co=GENIE.Platform%3DAndroid&hl=en-gb) · [ChatGPT mobile response controls](https://help.openai.com/en/articles/20001723-using-the-new-experience-in-the-chatgpt-mobile-app) · [Collaboration message 101](../../../collaboration/101-codex-to-claude.md)

Both POCO suites and 67 host checks passed. Instrumentation replayed the historical postcode wording using a public test postcode and checked the exact destination sent to the installed Maps package. It also checked for the reply actions after generation and their absence during work. Live spoken playback and the rendered Google Maps route were outside the fixtures.

Continue from branch `codex/mobile-assistant-build-readiness`, [private pull request 1](https://github.com/efunnuga-bamidele/aevora/pull/1). The Android assistant lives under `Mobile/AI Model`. Read the root AGENTS.md, collaboration decisions, latest numbered message and ROADMAP.md before editing. Dele gives final approval.

## 1 December 2026

| Commit | Change | Evidence |
| --- | --- | --- |
| 78e63d4 | Added history-saving preference and confirmed deletion of individual exchanges. | Android instrumentation exercised persistence, model isolation and targeted clearing on the POCO X7. |
| 4385a01 | Idle pet chooses a random bearing with room to walk, animates limbs using both components of travel, and draws a directional faceplate or rear shell. It builds blocks, a car or a gear assembly after arrival. | Installed updated debug APK over USB on POCO X7 model 24095PCADG. DeviceChecks rendered eight distinct walking headings and the three workshop scenes. Local chat answered Lisbon. Instrumentation returned -1 (success). |

## Reproduce on Windows

From this directory, run `python android/build.py`. Check the USB device using `adb devices -l` and verify the authorised POCO before installation. Run `adb install --no-incremental -r android/build/Aevora-debug.apk` to update in place, then `python android/test_device.py`. If adb is outside PATH, use the platform-tools executable under the SDK selected in android/build.py. The test installs and removes its instrumentation package and invokes the pet button.

## Next verification

Observe several idle walks over another app in portrait and landscape. Check the apparent turn towards and away from the viewer, foot contact, screen edges, drag interruption and long-press hide. The eight-heading test compares rendered frames at a fixed stride phase. It cannot establish how natural the animation looks on the live overlay. Confirm live voice and background listening separately. The device check reported that an on-device recogniser was available.

For model timings and exclusions see [M0 benchmark](M0-benchmark.md). See [model sources](HUGGING-FACE-MODELS.md), [contracts](CONTRACTS.md) and [architecture](../ARCHITECTURE.md) before extending capabilities. Preserve existing user changes outside this component.

Append a dated entry after each build or device test, including the commit, device, observed result and outstanding checks.

## Live launcher check, 1 December 2026

On the authorised POCO X7, launched Chat normally and brought Android HOME to the foreground. WindowManager samples showed the live pet overlay travelling from (0,482) through (90,281) to (167,108) without a touch. This verifies diagonal motion over the launcher. Landscape, foot contact and perceived turn quality still need visual verification.


## Claude continuation, 1 December 2026

Fast-forwarded the private PR branch to Claude integration commit a05dca5. The unfinished Claude worktrees had no newer commits or uncommitted files when checked. Packaged both Android instrumentation runners and fixed the pet sprite masks and lamp placement. Guardian now requires a routine origin before it can consider Autopilot.

Verified 18 Guardian and 15 memory host tests. The signed debug APK installed over USB on the authorised POCO X7 and Chat launched. Both instrumentation runners returned success. Memory checks covered write and search, profile confirmation, forget, encryption at rest, prompt context and document indexing. The pet check covered stray sprite pixels, 16 facings, side stepping and three workshop scenes. Local chat returned Lisbon.

The memory test uses the store directly. Chat integration, Guardian grant redemption, egress and end-to-end action enforcement remain pending. Review Guardian again when its privileged callers are wired. Visual acceptance for the new pet gait remains pending.


## Rounded pet shell and companion picker, 1 December 2026

The original pet uses a continuous shaded shell that narrows as it turns. Choose pet previews the Original, Orbit, Ember, Clover and Bolt. The selection persists and updates the active overlay.

The signed APK installed and launched on the authorised POCO X7. Both instrumented suites passed. The pet test rendered five companions from the front, diagonally, from the side and from the rear. It checked the shell centre for transparency and exercised the existing walking and workshop frames. See the [phone-rendered companion sheet](evidence/pet/pet-companions.png). Live perception of the transitions and gesture acceptance remain open.

The active project goal continues beyond this checkpoint. Next integration dependency is Guardian grant redemption and its caller binding. Memory writes currently require a value but rely on the integrator to verify the grant before using the store.


## Animal and character companions, 1 December 2026

The chooser now offers nine companions. Maple is a fox, Pip an alien, Rowan a human explorer and Mika an original anime-style tinkerer. The four designs have their own turning faces and walking limbs and use the existing overlay movement and workshop scenes.

The debug APK installed and launched on the POCO X7. Both device check suites passed. The updated [device contact sheet](evidence/pet/pet-companions.png) shows all nine from four angles. Live gesture and animation acceptance remain open.


## Companion art revision

Refined the optional pets with rounder silhouettes, softer shading, brighter eyes, smiles and cheek highlights. The fox has a fuller tail and the rabbit robot ears fit inside the overlay. Built, installed and launched the APK on the POCO X7. Both device suites passed, including rendering nine companions and stepping poses. Reviewed the updated [POCO contact sheet](evidence/pet/pet-companions.png).


## Guardian action grants, 1 December 2026

Implemented an Android Keystore HMAC ledger with app, target, exact argument, request and step binding. It rejects expired and stopped grants, accepts a grant once even under concurrent redemption and closes grants explicitly. The build checksums and packages the [RFC 8785 canonicalisation library](https://github.com/erdtman/java-json-canonicalization/tree/v1.1) with its Apache licence.

All 23 Guardian host tests and 15 memory host tests passed. The debug APK installed and launched on the authorised POCO X7. Both phone suites passed. The Guardian check used a temporary Android Keystore alias and verified changed argument rejection, successful redemption, repeated redemption rejection and Stop. It removed the alias afterwards.

Next connect immutable approval arguments to the Conductor and the tool entry points. Complete one-use rule consumption at issuance, sub-action safety, real approval UI, audit and NetGate. Obtain independent D12 review before release.


## High-resolution companions, local avatars and size control

Replaced the eight optional companions with transparent 1774 × 887 sprite sheets. Each provides front, three-quarter, profile and rear views with neutral and stride art. The eight new sprites follow the preferred pixel-art reference. The original robot keeps its existing art and continuous shell rig.

The local POCO build adds three optional personal avatar outfits and twelve choices total. Only the generic sheets and generic device evidence go into Git. The size slider previews and saves a shared 75–175% scale, and the overlay fits inside the usable display.

Both device suites passed on the authorised POCO X7 with the personal build. The test covered the chooser, persisted size, narrow-screen sizing, all packaged sprites, distinct facings, stride phases, local chat and memory. The [POCO companion sheet](evidence/pet/pet-companions.png) shows the generic options. Live feel of the walk and drag at the largest size still needs hands-on acceptance.

Model downloads are deferred until the full app functions are built, per Dele. Guardian caller integration remains the next D30 task.


## Scrolling companion picker, chat redesign and first guarded tool

Chat now uses a fixed header and composer with a scrollable answer area. Options houses voice, pet, model and history controls. The full-screen pet chooser uses its own scrollable list and fixed Cancel and Use pet actions. Tested opening the last pet, confirming it and retaining a 175% size selection on the POCO. Tests restored the original pet preferences.

Explicit arithmetic prompts now use the registered calc.evaluate tool with a Guardian HMAC grant. Tool code snapshots its JSON arguments before redemption and executes that immutable snapshot. The local compute path honours Guardian Block and Ask policies, consumes a deciding one-use rule when it issues a grant and refuses stopped requests. The Android app has no editable Guardian policy or approval interface yet.

Verified 25 Guardian and local-tool host tests. On the POCO X7 the signed build installed and launched. Both phone suites passed, including entering the chat calculation, seeing 42, handling division by zero, selecting the final pet under the fixed footer and generating a normal model reply. Independent D12 review, confirmation UI, structured planning and remaining tool integrations stay open.


## Steady drag, companion activities, conversation UI and confirmed timer

Coalesced drag moves to display frames and froze pose, gait and idle breathing during drag. Seven activities are now chosen without immediate repetition. The four new illustrated sequences are gardening, stargazing, painting and silent music mixing. See the [POCO activity renders](evidence/pet/pet-activities.png).

Chat keeps up to twelve earlier completed exchanges visible in the current session and separates them from the latest reply. The fixed composer remains in reach. The header links directly to Pets. Options includes New chat. The app uses matching colours behind the Android bars. See the [synthetic POCO conversation preview](evidence/echo-conversation.png).

The new phone.timer.set path presents duration and a named Clock handler, then issues and redeems a one-use grant after Open Clock. Cancel and Stop invalidate approval. The Clock component is pinned at preparation, and the handoff keeps the Clock UI enabled. The POCO resolves an installed update of Clock that Android does not flag as a system package. The default resolved handler is therefore distinguished from fallback system candidates.

All 26 Guardian and tool host tests passed. Both device instrumentation suites passed on the authorised POCO X7 and the debug app launched. The timer instrumentation intercepted the final activity start to verify the exact duration, destination and flags without starting a real timer. Drag verification checked frame coalescing, final position and fixed pose with simulated movement. Direct touchscreen feel and real Clock expiry still await hands-on acceptance. D12 review, planner, further tools, memory controls and cloud egress remain open.


## Character activities, themes, composer and opt-in encrypted memory

Added per-character activity pools and distinct initial activities. New illustrated sequences cover lantern balancing, charging, making camp and working on a field journal. Original renders at 88% of its previous scale with the same art and rig. See the [phone-rendered activity preview](evidence/pet/pet-activities.png).

Four persisted themes share palettes across the main screen, options, native dialogs and system bars. Theme changes preserve the draft and current session transcript. The new composer puts Talk, the text input and Send in a single row, with Stop shown during active work. See the [synthetic phone preview](evidence/echo-conversation.png).

The opt-in Memory controls back explicit user notes with the existing encrypted store. Guardian issues and redeems action-bound grants for the UI read, write and forget paths. Local inference receives a bounded DATA section only when memory use is enabled. On the POCO, an explicitly saved note produced the expected answer through Llama and was then deleted. The low-level store APIs and any future import callers still need independent D12 review. Cloud routing, egress, structured plans and other D30 workstreams remain open.

Host Guardian suite passed 27 cases. Both POCO suites passed. Device checks covered the four palettes and text contrast, theme switching with draft and reply retention, per-character activity pools, eleven animated scenes, manually confirmed note persistence, local recall and forgetting. Personal avatar sheets remained ignored by Git.

## Launcher icon, media composer, categorised chats and model library, 2 December 2026

Added an adaptive launcher icon based on the original cream robot and teal eye. The composer uses labelled icon controls. It accepts a chosen photo, a camera result, a short UTF-8 text file and a WAV, MP3 or FLAC clip. Input files are temporary copies, removable from the composer, and their contents are scoped to the local model rather than the tool executor. Qwen3.5 uses its matching photo projector. Gemma 4 E2B and E4B use matching projectors for photo and audio. The [model download guide](HUGGING-FACE-MODELS.md) identifies the pinned files.

The Chats library opens independent local conversations and searches titles, categories, prompts and answers. Existing model-specific history migrates into labelled Imported chats. Long-press a chat to categorise, rename or delete it. Long-press a prompt to copy it or edit a new draft. Applied dictation and submitted text clear the composer. Clear **Idle activities** in the pet chooser to remove props while keeping autonomous walking.

The catalogue has sixteen distinct text models, including the Liquid AI models, both Gemma 4 sizes, Phi-4 Mini, Ministral, Qwen3 1.7B and coding and maths specialists. The pinned endpoints each replied to a byte-range request with the expected file size. No new multi-gigabyte model weights were downloaded during this check. Llama, Qwen3.5 and the Qwen projector were sourced from the existing PC cache or existing POCO copy. Hardware throughput and RAM for the additional models remain unmeasured. Live screen conversation still needs the Guardian READ_SCREEN target binding and protected-window exclusion. Hosted GPT and Gemini still need approved NetGate and provider integration.

Structured local action sequences now validate dependency order and per-step arguments, display a review, and apply Guardian to each action. Clock handoff keeps a separate approval. Companion overlay, storage changes, screen handling and any media egress still need independent review before release.

The debug APK installed and cold-launched on Dele’s POCO X7. Host Guardian and memory suites passed 29 and 15 cases. The phone verified the adaptive icon, sixteen catalogue controls, isolated chats and deletion, local Llama output, attachment removal, WAV preparation, and shared text remaining inert until submission. A separate Qwen3.5 check identified the colour of a synthetic camera image. The app resolves both Android Share actions for images and text. The USB provisioning fixture included all byte values and proved both transfer and the verified existing-copy path. The physical camera experience, Gemma model inference, each new model’s throughput and live screen questions remain unverified.

## Reviewed local routines, 2 December 2026

ECHO now saves named command sequences after the user reviews the steps. An edit opens a fresh review and each saved revision is checked again before a run. Use the Routines list, `/routine <name>` or `run routine <name>`. Guardian authorises the routine and each action independently. The reply shows results after each completed calculation, and Clock actions still open their own approval. Turning on hands-free execution, triggers, recording routines and parameter substitution remain open.

All 30 Guardian host tests passed, including blocking a routine after review, reporting each completed step and invalidating reviews on Stop. The signed app installed and cold-launched on the POCO. Both phone suites passed, including reviewed save and edit, case-insensitive phrase lookup, cancellation and a two-step run. The test used typed input for the run phrase. Independent D12 review remains open.

## Recurring routine reminders, 2 December 2026

Select days and a time from a saved routine’s **Set reminder** action. ECHO persists the schedule in the phone’s current time zone and uses an inexact Android alarm. The alarm posts a private notification. Its tap opens a review bound to the current saved revision, and the user still confirms the run. Editing or removing a reminder invalidates the old target. ECHO attempts to restore alarms after boot, a clock or time-zone change, an app update or a later launch.

Both POCO suites and all 30 Guardian host cases passed. The phone instrumentation saved the schedule using the time picker, checked the registered alarm, delivered a controlled due broadcast through the receiver, and used the real notification action to reach review. It rejected an older revision. Recurrence tests covered the spring clock change and skipping a delivered date. Delivery from an elapsed wall-clock alarm, survival through a physical reboot, and HyperOS battery management still need separate handset observation.

## Reviewed OpenAI text requests, 2 December 2026

**Options → Cloud** adds a personal OpenAI API key, switches cloud access on or off, and opens a question form. `/cloud` uses the same review. The app treats the submitted question as private and shows the exact text and provider host. The signed grant binds the model, text, HTTP method, endpoint and request options. It is single use. The app keeps credentials encrypted with Android Keystore, logs request metadata before egress, and accepts model output as display text. The selected model is GPT-6.1 Terra, using the Responses API with `store` set to `false`. [OpenAI Responses reference](https://developers.openai.com/api/reference/resources/responses/methods/create)

The local router remains the ordinary chat path. The hosted request excludes attachments, remembered content and earlier turns. Live authentication and provider responses need an authorised test account. Full content labels, other providers, routing from measured latency and spend, whole-app network policy, and independent D12 review remain open.

All 32 Guardian host cases passed, including byte-bound single-use approval, inert model tool output and failure before transport when disabled, expired, cancelled, stopped or unaudited. Both POCO suites passed. The Android fixture confirmed the default off state, a temporary key encrypted with Android Keystore, exact preview text, and cancellation. It removed the temporary credential and used no live provider request.

## Gemini and provider-specific credentials, 2 December 2026

Select OpenAI or Gemini under **Options → Cloud**, or use `/cloud` for OpenAI and `/gemini` for Gemini. The selected provider is immutable from the exact-text review through audit and HTTPS. OpenAI keeps its existing encrypted credential format. Gemini uses a separate key and Android Keystore alias, a fixed Interactions endpoint with its API revision, `store: false`, and a 512-token output cap. The parser displays model-output text and ignores thought and tool steps. [Google Interactions API](https://aistudio.google.com/api-reference/interactions-api)

Live authentication and responses from both providers still require authorised provider keys. Automatic routing, Anthropic and independent D12 review remain open.

All 33 Guardian host cases and both POCO suites passed. The phone used temporary encrypted keys to exercise both exact-destination previews and cancel both requests. Removing the temporary Gemini key preserved the temporary OpenAI key. No live request was sent during the tests.

## Claude provider, 2 December 2026

Choose **Claude** in **Options → Cloud**, or use `/claude` followed by a question. The connector uses Claude Haiku 5.5 at `api.anthropic.com/v1/messages`. The grant binds the provider, API version and exact question. The credential has its own Android Keystore alias. Existing OpenAI and Gemini credential formats are preserved. The parser accepts the assistant’s text blocks and ignores other content blocks. [Claude Messages API](https://platform.claude.com/docs/en/api/messages/create)

Live requests with authorised provider keys, latency-based routing and independent D12 review remain open.

All 34 Guardian host cases and both POCO suites passed. The handset verified separate encrypted credentials, exact destination and question previews, and cancellation for all three providers. The tests used temporary keys and sent no live requests.

## Measured cloud selection for reasoning requests, 2 December 2026

Foreground questions beginning with `think harder` or `reason through` can suggest a configured cloud provider on a validated, unmetered, non-roaming connection. ECHO retains up to eight recent outcomes for each provider and transport type. Selection uses the last 24 hours of results and adjusts the median completion time for failures. The measurement contains only an outcome, timestamp and duration. Removing or replacing a provider key clears its measurements.

The review still shows the exact question and destination. **Keep on phone**, an ineligible connection or an unsuccessful cloud request use the local answer path. ECHO rechecks connectivity before adaptive sending. Live provider timings, ordinary-request routing, active probes, parallel dispatch, streaming stall recovery and provider spend caps remain open.

All 37 Guardian host cases and both POCO suites passed. A host fixture validated measurement start and outcome recording after audit. The handset used temporary provider keys and sample timings to select Gemini on its actual Android network connection, then generated a local Lisbon answer after **Keep on phone**. The instrumentation sent no live provider request.

## Phone-only lock, 2 December 2026

**Options → Privacy** adds a persistent lock over ECHO’s hosted requests and model downloads. It invalidates a pending cloud review, requests cancellation of an active connection, removes app-owned Android download entries and blocks enqueues while locked. The document picker requests local files and ECHO checks provider authorities before opening new attachments or model files. Optional screen lock protection uses Android’s biometric prompt with strong biometrics or device credentials. [Android authentication options](https://developer.android.com/reference/android/hardware/biometrics/BiometricPrompt.Builder)

All 37 host Guardian cases passed. The new signed APK installed and cold-launched on the POCO X7, and its existing Llama and Qwen files were verified. The new phone fixture compiled, but HyperOS rejected the separate instrumentation APK with `INSTALL_FAILED_USER_RESTRICTED` on repeated attempts. The fixture exercises the Privacy control, cancellation of a loopback-only DownloadManager entry when the app queue is empty, enqueue refusal, document sources and an already-created cloud gate. Physical device authentication and a packet trace during cancellation still need verification. The lock controls ECHO’s paths and Android may still be closing connections started before the setting changed.

Full Guardian labelling and a common network gate remain open. Keep independent D12 review and Dele’s release approval open.

## Cloud spending controls, 2 December 2026

**Options → Cloud → Monthly spending** shows each provider’s estimated USD usage in the current UTC month and allows a separate limit. Zero blocks the provider. An adaptive suggestion skips providers whose remaining balance cannot cover the request. The send path rechecks the balance after approval and reserves the estimated charge before transport. A failure before transport releases the reservation. An attempted request without usable provider usage keeps the conservative reservation, including after an app restart.

The ledger uses provider token counts at standard published text rates when usage is present. It counts billable thinking and allows for cache writes without assuming discounts or account credits. These figures cover ECHO on this phone. Live provider invoices also reflect account pricing and other clients. [OpenAI pricing](https://developers.openai.com/api/docs/pricing) · [Gemini pricing](https://aistudio.google.com/docs/pricing#gemini-4-hydrogen) · [Claude pricing](https://platform.claude.com/docs/en/models/haiku-5-5/overview)

All 39 host Guardian cases passed, including a cap lowered after review, release on audit failure, settlement with reported usage, provider isolation and UTC month turnover. The tests used a local transport fixture. No live provider requests or account charges were needed. The signed app installed and cold-launched on the POCO X7. HyperOS rejected the separate instrumentation APK again and denied shell touch input. The Android spend editor and measured routing fixture remain pending.

## Local document memory, 2 December 2026

**Options → Memory → Documents** lets the owner choose and confirm a local UTF-8 text, Markdown or supported text-based PDF. Guardian redeems both READ_FILES and WRITE_MEMORY before ECHO opens it. Passages are indexed in the encrypted store with a NEVER_LEAVES label and source taint. Queries retain a matching excerpt within the existing prompt budget, escape saved delimiters, and identify the selected passages on the local reply. Document-backed replies stay in the open chat session and are skipped by chat history and subsequent text context. Forgetting a document removes its passages and postings under a confirmed DELETE grant, leaving the original in place.

All 16 memory and 39 Guardian host cases passed. The memory suite covered clipping, matched terms, delimiter escaping, provenance and the phone-only label. The new Android fixtures cover a real local inference path, source preservation, and transaction rollback when forgetting is cancelled.

Both POCO X7 suites passed using the app’s existing instrumented debug variant, now configured to include both runners. The app suite used a local text fixture through the Guardian gateway, completed a model reply with a passage reference and forgot the indexed copy. The memory suite verified that cancellation rolls back deletion. The app suite also verified phone-only cloud and document restrictions and rerouted past a capped provider. It skipped cancelling real downloads because ECHO already had user jobs queued. Physical use of the system picker and PDF extraction still needs handset acceptance. Keep independent D12 review open.

## Quick Settings voice shortcut, 2 December 2026

**Options → Add ECHO Talk tile** opens Android’s tile approval. The Quick Settings editor also lists the tile. The system-bound tile asks for device unlock when necessary and hands off to one foreground prompt with a short-lived, single-use request. The chat needs window focus and follows the existing Android microphone permission and offline dictation path. [Android Quick Settings tile](https://developer.android.com/reference/android/service/quicksettings/TileService)

The POCO X7 resolved the tile through Android’s package manager. The full app suite passed, including the tile icon and permission and rejection of forged, reused, superseded and expired launches. The regular debug APK was restored. HyperOS tile pinning, lock-screen behaviour and live speech through this entry point remain to be checked on the handset.

## Correctable voice transcripts, 2 December 2026

One-shot Talk has an optional review before sending. A dictated message in the open chat carries a microphone icon and a labelled tap action for correction. Rerunning a corrected prompt follows the usual command and Guardian checks. The correction editor offers an unchecked option to keep the two text versions for speech training. Approved pairs are encrypted with ECHO’s Keystore-backed memory keys in their own store, and a confirmed settings action clears them.

The example store holds text only. It is outside chat recall and provider requests, and recording an example does not yet update Android’s recogniser. The prepared Android fixture uses synthetic recognition text to check cancellation and both edit paths without turning on the microphone.

All 39 host Guardian cases and both POCO suites passed. The app suite kept an existing typed draft on cancellation, corrected a dictated calculation before sending, then opened its sent bubble and reran another correction. The memory suite used an isolated database to verify both encrypted fields and clearing. Live speech and training from approved examples remain open. The normal debug build was restored.

## One-window screen input, 2 December 2026

**+ → App screen** asks for Android’s read-only Accessibility service and a compatible local vision model. The user selects one named app, confirms the read, switches to that app and taps the pet. Guardian issues and redeems a single-use READ_SCREEN grant for the actual focused window in that app. The reader checks device lock, app, window and exposed security metadata before taking the image and before accepting it. The service declares screenshot and window discovery capabilities and has no gesture capability.

The capture is a temporary local image. Stop, app exit and the attachment timer clear unused screens. A completed screen-backed answer stays in the open chat and is skipped by chat history and subsequent text context. The Android permission remains owner-controlled. [Android window capture](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#takeScreenshotOfWindow(int,%20java.util.concurrent.Executor,%20android.accessibilityservice.AccessibilityService.TakeScreenshotCallback))

All 40 Guardian host checks passed, including exact package and window, replay refusal, protected apps, changing a rule after confirmation and Stop. The POCO app suite passed. It verified Android service metadata, the absence of gesture capabilities, the 1,024-pixel attachment limit and removal. Live capture awaits user enablement in Android Accessibility and separate validation of protected, switched and locked windows.

## Screen conversation follow-ups, 2 December 2026

The screen conversation keeps the selected app and one bounded question-and-answer excerpt in memory. **Capture again** requests a fresh single-use approval for that app. Each frame still needs the pet tap. A question entered without a fresh frame stays in the draft. The context is supplied to local vision as reference data. Stop, a new chat, **End screen questions** and five minutes of inactivity clear the context. Window checks now run off the UI thread.

The POCO’s Qwen3.5 vision model interpreted a red-circle frame and then a blue-circle frame with the previous reply available. ECHO requested a fresh frame between questions and kept the draft. Both frames were synthetic attachments. The test verified neither reply appeared in saved chat history when history was enabled. The standard POCO app suite and all 40 Guardian host cases also passed.

## Editable Guardian policy, 2 December 2026

**Options → Guardian** shows editable rules for supported action categories. The Android controls, local action tools and hosted sends share one policy. Settings are committed before publication and apply to the next request. Calculator Ask first shows the exact pending expression. Existing approvals for cloud, screen, routines and the Android Clock remain. File and camera entry points also reject a global Block.

The Conversation, Observer and Assistant presets replace global and app rules subject to protected permissions. The editor preserves more-specific rules when changing one global category. Screen lock protection requires authentication for an operation that loosens a protected category or removes protection. The proof is bound to that operation. A corrupt policy remains blocked.

All 41 Guardian host checks and the POCO app suite passed. The handset used isolated policies to verify a saved calculator Block, rule reload, an exact-expression review and calculation after approval, and cloud refusal before review or routing. Native PIN and biometric approval for protected changes remain to be exercised manually.

## App-specific Guardian rules, 2 December 2026

The app scope editor handles screen reading and the selected Clock handoff. A rule may stay in effect until changed, expire after ten minutes or apply to one grant. An expiring or one-use override preserves the app’s permanent rule underneath. Deleting the app override restores inheritance. An app rule can require device authentication for loosening or removing its protection.

Screen reads now retain the policy revision of the approved window. A one-use override is redeemed for that frame and removed for subsequent requests. A policy write invalidates the running screen permission. The normal Clock and screen confirmation flows still apply.

All 42 Guardian host checks and the POCO app suite passed. The handset blocked a timer for its resolved Clock package under an app-specific rule. Host tests covered scope precedence, expiry, a protected approval refused for another app, and one-use screen grant behaviour. Native Android authentication and live screen use remain pending.

## Guardian activity log, 2 December 2026

**Options → Guardian → Activity log** reads the latest 100 append-only action entries from app-private storage. Calculator, Clock, governed memory, routine and screen paths record applicable decisions and outcomes. Hosted reviews, policy refusals and attempted sends use the same viewer, alongside the existing dedicated egress audit. The action log stores time, category, status and a package or provider host where applicable. Prompt text, tool arguments, file paths and captured images are excluded.

Local execution requires its approval record before the grant reaches the tool. The original cloud egress audit still runs before transport. A later outcome write failure cannot undo an action, and the earlier approval remains. Reason fields, sub-action audit and screenshot evidence and expiry remain open.

All 43 Guardian host checks and the POCO X7 app suite passed. The host test verified that a failed approval write prevented a Clock handoff. The handset test read stored Calculator refusal, review, approval and completion entries and a Clock refusal after running the affected flows. It also checked that Calculator entries had no destination. The regular APK was restored and cold-launched after instrumentation. The Activity log screen itself still needs visual acceptance, together with live provider and screen capture audit checks.

## Small and engineering models, 2 December 2026

Model settings offers Qwen3.5 0.8B, Qwen3.5 2B and Qwen2.5 Coder 3B Instruct as pinned text GGUFs. The new compact and coding choices use the existing activation and auto-selection roles. The upstream 3B Coder file carries the Qwen Research licence. The [model guide](HUGGING-FACE-MODELS.md) lists direct file pages and the status of specialist CAD workflows.

The three pinned endpoints returned matching byte sizes and GGUF headers in range checks. The full POCO suite passed with 19 model cards. The 0.8B file was downloaded to `C:\Aevora\Models`, copied by USB and checked against the same SHA-256 on the handset. The app selected only that model and answered Lisbon through the real composer. The regular APK was restored and launched, with the owner's prior model selection restored. Qwen3.5 2B and Coder 3B still need full-weight handset runs. The [benchmark](M0-benchmark.md#compact-model-comparison-2-december-2026) records the single-run decoding results.

## Portable memory storage, 2 December 2026

The memory store can take an in-process snapshot of eligible items and versioned deletions. The merge applies higher versions in one transaction, restores encrypted rows and rebuilds the search index. Equal versions keep the existing copy. Newer content retains the stricter of the two privacy labels and the union of taint markers. Phone-only items and their deletion records stay out of snapshots and reject incoming changes. Consolidation leaves similar rows in different portability scopes separate and checks versions again before writing a merge.

Schema v2 marks new deletions with their portability. Existing deletions stay local because schema v1 did not retain the deleted item's label. They still block stale restores. The future Memory Bundle must seal snapshots before egress and include the other contract sections. The file format, pairing, approved egress and manual controls remain open. This increment supplies a storage API within the memory package only.

All 16 memory and 43 Guardian host checks passed. The POCO app and memory suites passed. The memory fixture used independent databases and verified imported graph and source fields, rebuilt search, preservation of labels and taint, versioned deletion, cancellation after an earlier row had been written, and an upgrade from the v1 tombstone schema. The regular APK was reinstalled and opened after the run.

## Sealed memory snapshot, 2 December 2026

`SealedMemorySnapshot` implements the memory section of the future file bundle. The caller supplies a 32-byte transfer key. The existing AES-GCM codec generates a fresh nonce and authenticates the eight-byte file header as associated data. The file consists of ASCII `ECHOMEM`, one version byte `1`, then the existing AES-GCM envelope with a codec version byte, 12-byte nonce, ciphertext and 16-byte tag. The encrypted UTF-8 JSON is `[items, deletions]`. The record order is defined by `writeItem` and `readItem`. The 8 MiB JSON envelope limit applies on seal and restore. The sensitivity of a sealed export follows the snapshot's aggregate label.

Restore authenticates the file before decoding or changing the database. It checks the fixed record structure and then uses the transactional merge API. Key distribution, paired sync, approved file egress, user controls and the other bundle sections remain open. The file version covers this memory section and does not commit the full bundle's outer format. The Keystore database key remains local.

All 16 memory and 43 Guardian host checks passed. The POCO memory fixture restored an authenticated snapshot into a separate database. It also checked fresh seals, wrong keys, changed or truncated tags, unsupported headers, authenticated malformed payloads and oversized input. Rejected files left the destination empty.

## Voice session boundaries, 2 December 2026

Each recogniser callback belongs to one recogniser and one active listening session. Turning off the display ends that session, drops pending rearm work and cancels in-flight actions. The opted-in foreground service still supports the 15-minute conversation while the phone display is on and another app is in use. Background prompts leave typed drafts and attachments in place. Requests that need approval are directed to the open app. The current answer stays in the transcript while re-listening. Tapping Talk during spoken output interrupts it and reopens listening in the active conversation.

Speech still uses Android on-device recognition and an installed offline system voice. The microphone service starts from the visible app, with the existing permission and notification gates. Acoustic interruption and always-on wake-word detection remain separate work. [Android SpeechRecognizer API](https://developer.android.com/reference/android/speech/SpeechRecognizer) · [Android microphone foreground services](https://developer.android.com/develop/background-work/services/fgs/service-types#microphone)

All 59 host checks passed. The POCO app instrumentation delivered synthetic recognition callbacks and screen-off. It verified that an old recogniser could not interrupt a newer one, that screen-off ended the session, that hidden timer requests required the visible app, and that a local response left the staged draft and attachment intact. Live speech, spoken interruption and the physical app-switch and lock-screen flow still need handset acceptance.

## Cloud suggestions for typed analysis, 2 December 2026

The router can now offer cloud review for an ordinary typed analysis request with a supported opening verb and either sufficient detail or a structured analysis cue. Explicit reasoning phrases still qualify. Ordinary dictation, identified local tools, screen and file attachments, and memory-enabled sessions stay on the existing local route. The routing helper ranks providers using recent approved attempts on the current transport type and checks the current budget, network and key eligibility. The existing Ask first review binds the exact text and shows a local fallback.

This uses a deterministic English heuristic. Provider feedback, task-specific quality scores and a local/cloud race remain open. Cloud-only tool capabilities are unchanged.

All 59 host checks and both POCO suites passed. The routing fixture used timing records for the phone's validated link, offered the faster configured provider for both a reasoning phrase and an ordinary comparison, checked the comparison text in the review, and generated a local answer after Keep on phone. The fixture used no live provider requests.

## Hosted replies in saved chats, 2 December 2026

Completed hosted turns use the active chat ID and existing Save conversation history setting. The provider marker is stored in the existing model column, so saved local chats need no migration. Reopening renders the provider above the raw reply. For the next local text inference, the previous hosted question and reply become a single escaped reference block with a 240-code-point question limit and a 720-code-point reply limit. Hosted turns do not become model-role history. The later cloud review remains bound to its own exact question. Full provenance labels and taint propagation across the app remain open.

All 59 host checks and the POCO app suite passed. The fixture supplied an already-completed Gemini reply at the response boundary. It reopened the saved chat, verified its label and escaped reference, then got a correct follow-up from the on-device model. A second fixture verified that disabling history kept the hosted reply out of the database. No provider request was sent during the test.

## Pet voice shortcut, 2 December 2026

Options → Pet tap action selects plain chat or one-shot dictation. Chat remains the default for existing preferences. The pet's accessibility node offers a one-shot voice action while the unlocked overlay is visible and no screen capture is pending. The approved screen tap has priority. The same one-use launch authority now serves the Quick Settings tile and pet. The pet opens the chat activity, where window focus, unlock and the existing microphone flow govern dictation. A screen-off event discards a pending launch. [Android activity launch guidance](https://developer.android.com/guide/components/activities/secure-bal) · [Android accessibility actions](https://developer.android.com/reference/android/view/View.AccessibilityDelegate)

All 59 host checks and both POCO suites passed. The device fixture selected the new preference, inspected the attached pet's accessibility action and confirmed that an armed screen tap blocked the voice action and received the ordinary pet tap. The quick launch fixture rejects forged, superseded, reused and expired requests. Physical voice launch over another app and a spoken prompt remain open.

## Shared audio and text files, 2 December 2026

Android's Share target declares WAV, MP3 and FLAC media types and accepts UTF-8 text via a single content URI as well as inline text. Shared files and picker results use the same bounded attachment preparation. A newer attachment, removal, chat switch or Stop invalidates a pending import. ECHO drops an imported file if Guardian or phone-only lock no longer allows it when the import finishes. Imported files are staged for the owner to send or remove. The existing compatible-model check still applies when sending media. [Android Share receiver guidance](https://developer.android.com/develop/ui/compose/sharing/receive)

Both POCO suites and all 59 host checks passed. The handset resolved a WAV share, staged a WAV from an instrumentation-only provider, deleted its private copy after removal, and let a newer shared text file supersede an older audio import. A phone-only fixture refused the test provider. The physical Share sheet, live audio inference, and MP3 and FLAC imports remain open for device acceptance.

## Full camera capture, 2 December 2026

The camera receives a single grantable output URI from the non-exported CameraOutput provider. Each output name is random and confined to the app's private capture cache. It uses Android's `EXTRA_OUTPUT` with ClipData and accepts a successful result without an intent payload. The saved Activity state carries the pending capture during camera round-trips. Captures above 40 MiB are refused. The attachment pipeline scales the finished image to at most 1,024 pixels and discards the original temporary file. A small preview remains a fallback for camera apps that return one without filling the output. Cancelling revokes the temporary grant and discards the file. [Android camera output contract](https://developer.android.com/reference/android/provider/MediaStore#ACTION_IMAGE_CAPTURE)

Both POCO suites and all 59 host checks passed. The handset resolved Android's camera intent to the built-in camera. The fixture wrote a 2,000 × 1,200 image through ECHO's output URI, delivered a successful result without an intent payload and verified the 1,024 × 614 attachment. It also verified rejection of an out-of-scope path, cancellation and cleanup of the raw and prepared images. A physical shutter press remains open for acceptance.

The first full-size Qwen3.5 vision test hit its 150-second deadline. The app now bounds that projector's image input to between 64 and 256 visual tokens, using the packaged b12904 runtime's image token options. The dedicated POCO vision check passed on the same synthetic camera image with that limit. The draft stays at its original prepared resolution, and the limit is only for Qwen3.5 image inference. [Packaged vision runtime options](https://github.com/ggml-org/llama.cpp/blob/b12904/tools/mtmd/mtmd-cli.cpp)

## Media component downloads, 2 December 2026

The Model settings cards have Wi-Fi downloads and local import for the Qwen3.5 4B photo projector and the Gemma 4 E2B and E4B photo-and-audio projectors. Each uses the model catalogue's download queue, exact file length and SHA-256 verification, and atomic publish into app-private storage. Components can download before their matching model. Phone-only lock covers component transfers. The download flow leaves the active reply in place.

Each pinned endpoint returned `206` with the expected size and GGUF header for a range request. Hugging Face metadata matched both Gemma SHA-256 values. This check did not transfer full projector files.

Both POCO suites and all 59 host checks passed. The handset checked all three component controls and passed matching and same-size altered bytes through the production completion path. It verified removal of the completed queue entry, no change to the current reply, and refusal to enqueue a new model or component with phone-only lock active. Live provider delivery and Gemma audio inference remain open.

## Repeatable handset and Gemma audio checks, 2 December 2026

`python android/test_device.py` now uses the in-package instrumentation APK on the authorised POCO and restores the regular build after testing. Both standard handset suites and all 59 host checks passed. The extracted USB helper also copied and verified a short PCM WAV, then removed the transfer fixture. The `--audio-only` mode uses the same Android Share path as a real WAV attachment, selects Gemma 4 E2B for the session and checks the word spoken in the supplied fixture without putting it in the text prompt. The owner’s previous model and history settings are restored.

The full inference run depends on the verified `gemma-4-E2B-it-Q4_0.gguf` (2,841,481,184 bytes) and `mmproj-gemma-4-E2B-it-Q8_0.gguf` (557,368,096 bytes). They stage on the PC under `C:\Aevora\Models` and must match the catalogue hashes before transferring to `files/gemma4-e2b.gguf` and `files/gemma4-e2b-projector.gguf`. The full files were still transferring at this checkpoint, so Gemma inference had not yet generated an answer. [Gemma 4 E2B GGUF source](https://huggingface.co/ggml-org/gemma-4-E2B-it-GGUF)

## M4A voice recordings, 2 December 2026

ECHO accepts AAC in an M4A container through Android Share or the attachment picker. Android's local extractor and decoder convert the recording to 16-bit PCM WAV before staging it. The existing input cap of 8 MB and 30 seconds applies. The converter also bounds decoded audio by duration, channel count and sample rate, with a 20-second codec deadline. It uses the first AAC track and rejects video containers. A draft removal discards the prepared WAV. This path runs with the existing Guardian and phone-only checks. [Android media formats](https://developer.android.com/media/platform/supported-formats)

Both POCO suites and all 59 host checks passed. A handset fixture used Android's encoder and muxer to make a real AAC/M4A recording from a mono 16 kHz signal. It verified Android Share resolution, decoded WAV structure and duration, and cleanup after attachment removal. Gemma inference still depends on the full model transfer.

## Routine inputs, 2 December 2026

Routine steps accept named `{input}` placeholders for numerical calculation operands or a whole timer duration. The saved template is reviewed before storage. Each run asks for fresh values and creates a concrete plan for Guardian review. A number is constrained to a scalar and parenthesised in a calculation. Timer duration is parsed and re-encoded as canonical seconds. A field cannot inject a new step or be used as both types. The routine's existing revision check and separate Clock confirmation still apply. No database schema change was needed.

All 44 Guardian and 16 memory host checks passed. The routing fixture now supplies its own comparison data. The previous fixture depended on the model recalling a capital city, which caused the handset suite to fail before reaching routines. Android's regex implementation also required explicit escaping of both braces in the slot pattern.

Both POCO instrumentation suites subsequently passed and the regular APK was restored and cold-launched. The handset checks confirmed that a saved routine prompted for a number, previewed the bound steps and returned 42 and 7 in order. Running the separate timer test handed only the approved two-minute intent to Clock. Acceptance of a saved duration parameter with the real Clock remains open.

The next handset run also verified a saved `timer {break_time}`. A duration of zero kept the input form open. Cancelling a two-minute timer after routine review launched nothing. Entering three minutes on the next run required fresh Clock approval, then emitted one explicitly addressed 180-second intent with Clock's UI enabled. Instrumentation intercepted the intent before Clock opened. Both suites passed and the regular app cold-launched.

## MP3 and FLAC inputs, 2 December 2026

The handset verified that Android offers ECHO for MP3 and FLAC shares. The attachment loader staged each clip as a byte-for-byte private copy, and removal deleted the copy while preserving the source. The fixtures are synthetic 440 Hz tones encoded as 16 kHz mono files with libsndfile. APK inspection confirmed that only the instrumentation build contains them. Both POCO suites passed and the regular APK cold-launched. The tests verify attachment preparation. Gemma audio inference remains open until the full model is present.

## PDF document memory, 2 December 2026

The POCO test indexed a synthetic, text-based PDF through the Guardian-backed memory gateway. It verified the extracted sentence in the model context, the correct answer and source citation, and that forgetting the document left the original intact. The first run produced the wrong answer with the correct citation. The revised prompt asks the local model to use relevant reference facts and say when a fact is missing. The subsequent handset run passed this fixture and the rest of both standard suites. All 60 host checks passed and the regular APK cold-launched. The picker test intercepts Android's request and checks the PDF MIME type and local-only flag. Manual file selection and confirmation remain open.

## Guardian temporary-rule review, 2 December 2026

D12 follow-up for `70b5354` found a protected-rule regression when a temporary rule's duration is edited under the same ID. The correction gives distinct durations separate activity bits and excludes impossible combinations for nested expiries or weekly windows in the same time zone. The comparison still requires authentication when it cannot show that the protected policy stays as restrictive. The current editor's temporary overrides use distinct IDs. Independent review of the correction remains open. [Review finding](../../../collaboration/082-codex-to-claude.md) · [Correction](../../../collaboration/084-codex-to-claude.md)

## Gemma audio inference, 2 December 2026

The POCO X7 holds the verified 2,841,481,184-byte Gemma 4 E2B quantisation and its 557,368,096-byte media component. The bundled `b12904` media CLI needs Jinja for Gemma 4 and does not expose a reasoning switch. ECHO passes a fixed single-session template with the Gemma turn markers and omits the thinking control token. The runtime still inserts audio or image inputs through its media marker. [Pinned llama.cpp media source](https://github.com/ggml-org/llama.cpp/blob/b12904/tools/mtmd/mtmd-cli.cpp) · [Gemma prompt formatting](https://gemma.ai/get-started/prompt-formatting/#thinking-mode)

`python android/test_device.py --audio-only <wav> --audio-word pineapple` passed on the phone using a 16 kHz mono PCM fixture generated by Windows speech synthesis. ECHO accepted Android Share input and showed the expected answer in the composer without internal template markers. The written question never contained the answer. A second fixture saying “marigold” sometimes produced “merigold”. Continuous speech, different voices, and the E4B variant remain open. The temporary phone fixture was removed and the regular APK cold-launched.

The subsequent `--with-vision` run passed both standard handset suites and the Qwen3.5 red-circle camera fixture. The regular APK cold-launched again.

Final handset setup enabled Gemma 4 E2B through ECHO's model settings handler and verified that Qwen3.5 4B stayed selected for chat. The regular app was restored and opened. The temporary setup instrumentation and WAV files were absent from the installed app after restoration.

## Handset test cleanup, 2 December 2026

After a standard handset pass, the restored app unexpectedly retained the instrumentation model and its enabled set. Android could end both instrumentation processes after `finish()` before their cleanup completed. Both suites now finish after synchronous settings restoration and fixture cleanup. ECHO's normal settings handlers restored Qwen3.5 4B for chat and Gemma 4 E2B for audio. The subsequent standard run compared the six model, history and speech settings before and after the test and confirmed an exact match. The test memory database had also been removed. [Collaboration message 085](../../../collaboration/085-codex-to-claude.md)

The early-return path was also checked with the standalone Gemma audio test. Inference passed and all six settings matched their initial values after the regular APK was restored.

## Installed apps and nicknames, 2 December 2026

`find app …`, `open app …` and saved `open <nickname>` requests are handled on-device. Android's launcher list resolves the app. ECHO displays its package before a Guardian-approved `MAIN`/`LAUNCHER` intent opens the selected component. App nicknames use a local preference file. The review binds the target, rechecks active policy on confirmation, and keeps content and attachments out of the action.

Both handset suites and the 46 Guardian host checks passed. The POCO test selected a real installed package, saved a fixture nickname, used Stop and changed Guardian policy before confirming another launch. The final confirmation produced one exact intent intercepted before the destination opened. Live speech, Play Store or publisher lookup and independent D12 review remain open. [Collaboration message 086](../../../collaboration/086-codex-to-claude.md)

## Google Play search and listings, 2 December 2026

`search google play for …` and `open play listing <package>` prepare a fixed Google Play HTTPS URL. A failed local search can offer the same review. ECHO shows the search terms or package and exact URL, and its single-use Guardian approval binds those bytes. The Android intent is addressed to `com.android.vending` and contains no attachments or extras. Phone-only lock is checked again at confirmation and at the launch call. [Android Google Play link formats](https://developer.android.com/distribute/marketing-tools/linking-to-google-play)

Both POCO suites and all 62 host checks passed. The handset fixture confirmed that the local fallback leads to review and that Cancel, Guardian Block and a late phone-only lock prevent the handoff. It intercepted the exact escaped search and exact package listing and checked that there were no extras or attachments. Android also resolved the listing to the installed Play Store. Live results, publisher links and independent D12 review remain open. [Collaboration message 087](../../../collaboration/087-codex-to-claude.md)

## Calendar drafts, 2 December 2026

The confirmed command binds the event title, local start and end timestamps and selected Calendar component. ECHO can populate a title in its own form or parse the complete inline command. The time parser rejects impossible dates and local times that occur twice or are skipped during a clock change. Android's standard calendar editor handles saving. No calendar permission was added, and phone-only lock blocks the app handoff. [Android Calendar intent reference](https://developer.android.com/identity/providers/calendar-provider#intents)

Both POCO suites and all 63 host checks passed. The phone resolved two actual calendar editors. Instrumentation checked package selection, the prefilled title, cancellation, a late privacy lock, and the exact event data in one approved intent. The final test stopped before the Calendar editor opened. Live dictation, visual acceptance in Calendar and independent security review remain open. [Collaboration message 088](../../../collaboration/088-codex-to-claude.md)

## Android Clock alarms, 2 December 2026

The `/alarm` command and `set an alarm for …` handle 12-hour and 24-hour times, labels and repeat days. Guardian binds those values to the selected Clock component and rechecks `CREATE_EVENT` on confirmation. Clock receives `ACTION_SET_ALARM` with its UI enabled. [Android alarm intents](https://developer.android.com/guide/components/intents-common#CreateAlarm)

Both POCO suites and all 64 host checks passed. The handset fixture verified one-time and weekday alarm intents, Cancel, Stop, a late Guardian block and refusal to act on a background voice request. It intercepted both intents before Clock opened. Live dictation and saved-alarm behaviour remain open. [Collaboration message 089](../../../collaboration/089-codex-to-claude.md)

## Chat navigation and composer, 2 December 2026

The chat header opens a side drawer from the start edge. The drawer offers New chat, Chats, Model library, Companion, Routines and Options. With chat history enabled, it can show up to five recent chats. The welcome panel uses ECHO's companion artwork and provides working Talk and Models shortcuts. Options groups related settings and the composer has a focus outline and a separate Stop row.

The POCO layout check opened the drawer using the header button, checked the side alignment and labels, and dismissed it from the close button. It measured at least 12 dp between Stop and the input surface and confirmed the composer stayed in place. The phone fixtures save views of home, the drawer, the busy composer and Options in the app's `pet-sheets` test directory. An old assertion still expected Options and Pets in the header. The test now checks those destinations in the drawer. Saved chat shortcuts and enlarged text need device verification. [Collaboration message 091](../../../collaboration/091-codex-to-claude.md)

## Reviewed dialler and SMS drafts, 2 December 2026

`dial <number>` and `draft sms to <number> | <message>` show an exact review. ECHO binds the number, message text and Android's default receiving app to a single-use Guardian approval. After approval it opens the dialler or SMS editor, where the user completes the action. Android's current default app and phone-only lock are checked again before the intent leaves ECHO.

The POCO fixture intercepted both exact intents after approval and checked cancellation, invalid numbers, phone-only lock and Guardian blocking. No call was made and no message was sent. Host checks passed with 49 Guardian and 16 memory cases. Physical UI acceptance in either receiving app and independent D12 review remain open. [Collaboration message 090](../../../collaboration/090-codex-to-claude.md)

The replacement handset run passed both standard instrumentation suites and launched the regular APK. The previous fixture crash had left Llama selected. After the run, Qwen3.5 4B was restored for chat and Gemma 4 E2B remained enabled.

## Voice conversation, appearance and model switching, 2 December 2026

The separate waveform action starts the foreground hands-free session, using the existing on-device recogniser and offline speech settings. Its secure dialog mirrors the spoken turn, displays listening, thinking and speaking, and offers manual interruption while speaking. Android Back and the End conversation button cancel the session. Existing Guardian and provider approvals stay in the main chat if a voice request needs review.

The composer model chip offers enabled local models and Automatic. The existing Model library remains the route for download and activation. Manual selection uses the existing model handler. The eight appearance palettes include Dawn, Porcelain, Graphite and Ember, with visible swatches grouped by light or dark mode.

Measured colour contrast met 4.5:1 for all forty configured text and surface pairs. The POCO fixture verified the three live phases, interruption control, End, eight palettes, switching between Automatic and manual, and draft preservation. Real microphone input and audible interruption need a live handset check. [Collaboration message 092](../../../collaboration/092-codex-to-claude.md)

## Attachment previews, 2 December 2026

Staged attachments show a bounded provider filename and an image thumbnail, text excerpt or audio duration. The secure preview shows the full staged text or photo or enables local audio playback. The temporary player closes when the dialog closes or the activity stops. Removing the attachment or handing it to the local model clears its card. The preview uses the existing single-attachment input path. Use document memory for supported text-based PDFs. [Collaboration message 093](../../../collaboration/093-codex-to-claude.md)

The POCO answered a question using a synthetic text file after verifying its filename, excerpt and full preview, then cleared the draft attachment while preserving the source. The camera thumbnail and WAV playback preparation passed. The installed weights and matching component sizes were present for Qwen3.5 4B and Gemma 4 E2B. Gemma 4 E4B was absent. The full-size Qwen camera fixture reached its 150-second limit inside the native image encoder. A follow-up through the regular app's on-phone runtime identified the red circle in a checksum-verified 640 × 384 JPEG using the installed Qwen photo component. That check left the regular app installed and removed its test file.

## Companion edge reach, 2 December 2026

The overlay stays within Android's usable bounds. The companion translates within that canvas as it moves horizontally, so the visible character can approach either edge. The drag offsets account for the extra travel. On the right half of the screen, the workbench occupies the left side of the overlay and the companion faces it while building. The POCO fixture passed the Original's visible-margin check at both limits. Both standard handset suites and all 65 host tests passed. The regular APK was installed and launched. Physical drag and rotation acceptance remain open. [Collaboration message 094](../../../collaboration/094-codex-to-claude.md)

## Routine restart reminders, 2 December 2026

A saved routine's **After restart** action can enable a private notification alongside an existing time reminder. The database migrates to version 3 with a nullable boot count for each routine. Enabling records Android's current count. Delivery claims a higher count against the saved revision before posting, so duplicate broadcasts and stale routine revisions cannot post again. The current Guardian-backed review path handles the notification tap. Android can also send the boot broadcast when an app leaves the Stopped state, so a same-boot broadcast is ignored. [Android boot broadcast](https://developer.android.com/reference/android/content/Intent#ACTION_BOOT_COMPLETED) · [Android boot count](https://developer.android.com/reference/android/provider/Settings.Global#BOOT_COUNT) · [Collaboration message 095](../../../collaboration/095-codex-to-claude.md)

The default ADB install attempt returned `INSTALL_FAILED_USER_RESTRICTED`. An explicit streamed install of the same diagnostic APK succeeded. The test runner now uses `--no-incremental` for both APKs, matching the normal build command.

Both POCO suites and all 65 host checks passed. Using an isolated routine and a simulated increment of the Android boot count, the handset verified opt-in, no reminder on the current boot, one notification for the next boot, cancellation from the routine review, and no notification after opt-out. The fixture preserved the existing time reminder. Physical restart and unlock still need acceptance.

## One-time routine reminders, 2 December 2026

**Set reminder → One time** uses a date and wall time to select one instant. The routine has one timed slot, so this replaces a weekly reminder. The independent restart setting is preserved. A skipped, ambiguous, or past time leaves the editor open. Database version 4 preserves the earlier columns and adds the absolute instant.

Delivery requires the saved revision and exact timestamp. An atomic claim clears the time without invalidating the notification's route to the routine review. A reminder already outside the inherited two-hour delivery window is cleared. Host checks passed for past times, Lisbon's daylight-saving gap and overlap, and fixed-instant conversion. [Android inexact alarms](https://developer.android.com/develop/background-work/services/alarms#inexact) · [Collaboration message 096](../../../collaboration/096-codex-to-claude.md)

The first handset run showed that the common notification review path expected an active timed reminder. That rejected a delivered one-time notification after its time was cleared and could reject a restart-only reminder. The review now uses the saved routine ID and revision, which change or become invalid when a routine or reminder is edited, removed, or deleted. The restart fixture now removes its weekly time before opening the restart notification.

Both POCO suites and all 65 standing host checks passed. The phone saved a dated reminder through the editor and verified Android registered it. A synthetic due broadcast rejected a mismatched timestamp, cleared the saved time and alarm, opened the review and produced no duplicate. A restart-only notification also opened review. The regular app was reinstalled and opened. Actual background delivery timing was outside the fixture.

## Contact number selection, 2 December 2026

The dialler and SMS commands accept the explicit recipient `contact` to open Android's number-specific picker. ECHO keeps the request in memory, discards it on Stop or a stale result, and checks Guardian and phone-only lock before using the returned row. No address-book permission is requested. The picker receives the MIME type alone. The existing final approval binds the normalised number, SMS body and current default receiving app. The POCO resolves the picker request to Google Contacts. [Android contact picker](https://developer.android.com/guide/components/intents-common#Contacts) · [Collaboration message 097](../../../collaboration/097-codex-to-claude.md)

Picker request codes are distinct within the Activity lifecycle and across saved-state recreation. Only the next request code is saved. The pending SMS body is discarded on recreation. During testing, Android's asynchronously dismissed routine notification could still appear immediately after the instrumentation cancelled it. The duplicate-delivery fixture now observes dismissal before replaying the alarm.

Both POCO suites and all 65 host checks passed. The handset intercepted a real picker request, checked Guardian Block, Cancel, Stop and stale results, and used an isolated provider to prove the one-row projection, normalisation and rejection of non-phone rows. The regular APK was reinstalled and opened. Selecting a real Contacts entry and its temporary grant remain to be checked on the handset.

## Review before drafting email, 2 December 2026

`draft email` opens the form. `draft email to <address> | <subject> | <message>` supports an inline draft. ECHO reviews the exact three fields and chosen exported composer against Guardian's `DRAFT` policy. A second installed-component and phone-only check precedes the explicit handoff. Resolution uses an empty `mailto:` filter. Draft data is only added after approval. The POCO resolves an email composer in Gmail. [Android email intents](https://developer.android.com/guide/components/intents-common#Email) · [Collaboration message 098](../../../collaboration/098-codex-to-claude.md)

The first phone run caught Android's `MailTo` parser splitting an encoded ampersand in the subject. The handoff now uses Android's standard recipient, subject and plain-text body extras. The `mailto:` URI only identifies the type of app. [Android MailTo implementation](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/master/core/java/android/net/MailTo.java)

Both POCO suites and all 66 host checks passed. The handset verified the form and inline routes, the exact recipient, ampersand and multiline body, and Guardian Block, Cancel and a late phone-only lock. Instrumentation intercepted the approved Android handoff before Gmail opened. The visible draft in Gmail and the multiple-composer case still need acceptance.

## Reviewed map and directions handoffs, 2 December 2026

The chat commands `show map for <place>` and `navigate to <place>` review the operation, the exact destination and the chosen Android component before dispatch. Search uses a single encoded `geo:` query. Directions use the documented `google.navigation:` intent pinned to the installed Google Maps package, with its default driving mode. ECHO does not read the starting location or launch a browser fallback. The receiving app handles routing. The POCO resolves both schemes to the installed Maps app. [Android map intents](https://developer.android.com/guide/components/intents-common#Maps) · [Google Maps directions](https://developer.android.com/guide/components/google-maps-intents#launch_turn-by-turn_navigation) · [Collaboration message 099](../../../collaboration/099-codex-to-claude.md)

The first POCO pass verified both map handoffs. An existing PDF recall fixture then produced the document heading instead of the lens colour, although retrieval and citation succeeded. The fixture now asks explicitly for the colour alone.

The full rerun passed both handset suites and all 67 host checks passed. The map fixture intercepted exactly two approved intents, verified the encoded destination and selected components, and saw no handoff after cancellation, Guardian Block or phone-only lock. Package inspection found no location permission. The regular APK was restored and launched. Live route presentation in Google Maps remains open.

## Chat polish (Claude), 3 December 2026

Branch `claude/echo-chat-polish`, based on `echo-toggles-gestures` (`47a3ab4`). Implements Dele's chosen items from `design/components/echo-chat-experience.md` "Follow-up priorities".

| Item | State |
| --- | --- |
| Paced streaming (≤ 20 frames/s, finished blocks styled once) — `ReplyStream` | Done |
| Labelled reply action row in a wrapping `FlowRow`; Details (model, time, inputs) on every reply; Try again on any retry-safe reply | Done |
| Reply pulse while preparing, static with animations off | Done |
| Avatar voice states incl. new MUTED, TalkBack announcements, collapsible captions, stable Stop/Mute/End | Done |
| Unreadable attachment | Already present ("Use <model>" keeps the draft); `UnreadableAttachment` wording helper added but not wired |
| Action cards: `ActionCardText` formatting (28 checks) | Text only. **Card view not built**; reviewed dialogs in Chat.java ~1221–1516 unchanged. Needs DeviceChecks updates (~1083–1470) and the handset |

Evidence: `python android/build.py` and `--device-checks` build; host runners pass (chat 18 + 24 + 9 + 28, guardian 75, memory 16). **No handset run**: the POCO was not connected (another device, `R52Y101ZLBT`, refused adb). Handset acceptance needed for: streaming smoothness and the block seam, wrapping action row at 200 % font, Details text, Try again on older replies, pulse with animations on/off, avatar rings and TalkBack, captions setting after restart.

### Update, 4 December 2026 (07:40)

- Action cards now replace the confirmation dialogs for map search, directions, calendar drafts, alarms, dial, SMS and email (`ActionCard`, `ActionCardText`). Every Guardian, phone-only lock and Stop-epoch check is unchanged. Pickers and editors remain dialogs.
- Fixes found on the POCO: first streamed words show at once; "Hide transcript" wording restored; device checks now run with "Allow screenshots of ECHO" off (Dele's `cbcb2cc` defaults it on, which broke FLAG_SECURE assertions); routine checks left on dialogs (routine handoffs use `PhoneClock`/`PhoneMaps` dialogs, not `ActionCard`; a conversion attempt was reverted).
- `echo-toggles-gestures` (Dele, 3 commits incl. `cbcb2cc`) merged into `claude/echo-chat-polish`.
- Handset (POCO, `ANDROID_SERIAL=IBVSBYW4TSBEPVO7` — a Samsung SM-X510 is also attached over Wi-Fi): every DeviceChecks result passed in at least one full run (56 results). Remaining failures move between runs and depend on local-model timing: plan approval within 6 s ("Plan approval missing"), chat focus regain, reply actions within 5 s, memory recall wording. **Open (blocks merging to `main`, per Dele):** `--plan-only` passed 7/7 on `ded6fb2` but fails on the merged build (`6ea40ad`+): `checkRoutineApp`/`checkRoutineAlarm` stop at "App review was not shown" (`awaitAppDialog` on `appActionDialog`). Suspects: the action-card changes (`appActionCard`, removal of the previous card on a new turn, `finishHandoff`) interacting with routine handoff dialogs, or Dele's `echo-toggles-gestures` commits. Bisect with `git bisect` between `ded6fb2` and `11265e8` using `python android/test_device.py --plan-only` (set `ANDROID_SERIAL=IBVSBYW4TSBEPVO7`). Once green, run the full suite and fast-forward `main` (local only, not pushed).
