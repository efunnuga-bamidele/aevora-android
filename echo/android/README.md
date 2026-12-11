# Aevora ECHO

In **Model library**, use **Remove** on an installed model to recover the space it uses on this phone. The confirmation can also remove its photo or audio component. Use **Remove component** to remove just that component. Removed files can be downloaded again or imported from your model folder.

This arm64 Android development build opens a local chat from Dele's robot. After eight seconds of idle time it walks to a randomly chosen spot and assembles a project at its workbench. It cycles through a block wall, a car and a mechanical assembly with a moving gear, pausing between projects. Touching the pet interrupts the walk or build. Mint indicates listening, amber indicates a response is being generated and lilac indicates speech playback. Tap the robot to open chat, drag it to reposition it, or hold it to hide it. Show floating pet restores it. Locking the screen hides the sprite until unlock. Talk requests Android's on-device recogniser. Spoken answers use an installed offline system voice.

**Talk** submits one prompt. **Voice conversation** listens again after each spoken answer while ECHO is visible. Use **Interrupt reply** while ECHO is speaking to take the next turn. **Listen in background** starts a microphone foreground service from the open app, with a Stop listening notification and a 15-minute limit. It accepts local questions while you use another app. Open ECHO for requests that need a review or a screen frame. Background voice leaves typed drafts and attachments in the composer. Say “stop listening” during either conversation mode, use **Stop**, or turn off the screen to end the session. Both conversation modes need an installed offline Android voice. [Future model downloads](../docs/HUGGING-FACE-MODELS.md)

Choose **Options → Add ECHO Talk tile** and approve the Android prompt, or add **ECHO Talk** in the Quick Settings editor. Tapping it opens ECHO and starts one on-device voice prompt when the phone is unlocked. The normal Android microphone permission applies. [Android Quick Settings tile](https://developer.android.com/reference/android/service/quicksettings/TileService)

Choose **Options → Voice → Add home-screen widget** and confirm with your launcher. You can also add **ECHO shortcuts** from the launcher’s widget picker. **Open chat** opens ECHO. **Talk** starts one on-device voice prompt when the phone is unlocked and Android microphone access is available. [Android home-screen widgets](https://developer.android.com/develop/ui/views/appwidgets/overview)

Choose **Options → Voice → Default digital assistant** to select ECHO with Android’s confirmation. Your phone’s system assistant shortcut can then open ECHO chat. **Talk** and **Voice conversation** start the mic separately. ECHO ignores context supplied with the system shortcut. Use the Android default-apps settings to switch back. [Android assistant role](https://source.android.com/docs/core/permissions/android-roles)

Open **Menu → Notifications** for an on-demand digest. Enable **ECHO notification digest** from Android’s Notification access screen and approve a read in ECHO. It groups up to 40 active notification titles from the previous 24 hours into **Urgent**, **Reply needed**, **FYI** and **Noise**. Message bodies stay out of the view. ECHO filters known sensitive apps and likely credential alerts. **Guardian → Read notifications** controls whether the digest can read. [Android notification listener](https://developer.android.com/reference/android/service/notification/NotificationListenerService)

In **Options → Pet tap action**, choose **Open chat** or **Start voice prompt**. The voice shortcut opens ECHO for one prompt. Holding the pet hides it. When a screen capture is armed, the tap is reserved for that capture. The pet also exposes a **Start voice prompt** accessibility action while it is visible and available.

Turn on **Options → Review Talk transcripts before sending** to edit a one-shot dictation before it runs. Tap a dictated message in the open chat to correct it and run it again. The correction editor can save the two text versions as a private, encrypted speech example when you tick the checkbox. **Options → Speech training examples** shows the count and lets you clear them.

On the POCO X7, the CPU reference runtime uses Llama 3.2 3B by default. Model settings offers nineteen GGUFs from Ollama and Hugging Face. Download over Wi-Fi or import from a folder, then activate the desired models. Auto selection chooses a single active model per prompt. Chat and speech stay on-device. **Chats** opens the search and conversation list. Hold a saved chat to rename, categorise or delete it. Each chat saves up to 200 completed exchanges in private app storage when history is enabled. Reopening a chat restores its transcript and the preceding exchange for local inference. Conversation storage is independent of model selection. Speech availability depends on the installed voice and recognition language packs.

Open the top-left **Menu** for chats, the model library, companions, routines and Options. The sidebar shows up to five recent chats when conversation history is on. **New chat** is also available at the top right.

The composer’s **+** menu attaches an image, a short WAV, MP3, FLAC or M4A clip, or a plain-text file. It can also open the Android camera. Use Android’s Share sheet to bring an image, supported audio clip, selected text or plain-text file into the composer. The card shows the filename and a thumbnail, text excerpt or clip duration. Tap it to open the larger image, full excerpt or audio playback. Use its separate Remove button to clear the attachment. Add a question and choose **Send** to use the attachment in your next on-device reply. Audio clips can be up to 30 seconds and must be under 8 MB. ECHO converts AAC in M4A recordings to WAV on the phone. Use Android’s text selection menu to copy or paste and to clear the draft. Hold a sent prompt to copy it or bring it back into the composer for editing and resending. Qwen3.5 handles photos with its projector. Gemma 4 E2B and E4B accept photo or audio input with their matching projectors. Import projectors from **Model settings** or the connected models folder. `python android/test_device.py --vision-only` verifies Qwen3.5 with a synthetic image.

Type or say `find app Settings` or `open app Settings`. ECHO searches installed apps and shows the target before opening it. Choose **Set nickname** to give that app a local shortcut such as `phone controls`, then say `open phone controls`. Save an empty nickname to remove it. **Options → Guardian → Open installed apps** controls app launches globally or by app.

Use `search google play for trail maps` to look up apps, or `open play listing com.google.android.apps.maps` when you know the package name. If an installed-app lookup comes up empty, ECHO can offer to review a store search. The review shows the link sent to Google Play. Phone-only lock blocks this handoff. Google Play handles downloads and installation. [Google Play links](https://developer.android.com/distribute/marketing-tools/linking-to-google-play)

Try `draft calendar event Team review` to open the event fields, or type `draft calendar event Team review | 2027-01-20 15:30 | 45` to provide a local start time and duration in minutes. Choose a calendar if several are installed. Review the draft in ECHO, then edit and save it in Calendar. Phone-only lock blocks the handoff because a calendar may sync. [Android Calendar intents](https://developer.android.com/identity/providers/calendar-provider#intents)

Say or type `set an alarm for 7:30 am`, or use `/alarm 07:30 on weekdays called Wake up`. ECHO shows the time, repeat days and optional label before sending the request to Clock. You can also use `on weekends`, `on daily` or comma-separated day names. [Android Clock intents](https://developer.android.com/guide/components/intents-common#CreateAlarm)

Use `dial +1 202 555 0123` to review a number and open the default dialler. Use `draft sms to +1 202 555 0123 | Running five minutes late` to review the number and text before opening the default SMS app. Finish the call or message in that app. Phone-only lock blocks both handoffs. [Android phone and messaging intents](https://developer.android.com/guide/components/intents-common)

Use `dial contact` or `draft sms to contact | Running five minutes late` to choose one phone number from Android Contacts before reviewing. Guardian’s **Select contact numbers** rule controls access to the picker.

Use `draft email` for the email form or type `draft email to name@example.com | Subject | Message`. Choose an email app if Android offers several, review the recipient, subject and message in ECHO, then open the draft. Sending happens in the selected email app. Guardian’s **Draft messages** rule and phone-only lock apply. [Android email intents](https://developer.android.com/guide/components/intents-common#Email)

Use `show map for Largo do Carmo, Lisboa` to search an installed map app. Say or type `Open Google Maps` to open the app, or `Give me directions to postcode SW1A 1AA` to open its Directions screen with the destination filled in. Review the destination and the app before opening it. Google Maps handles the starting point and route. Guardian and phone-only lock apply. [Android map intents](https://developer.android.com/guide/components/intents-common#Maps) · [Google Maps Directions URLs](https://developers.google.com/maps/documentation/urls/get-started#directions-action)

Finished replies show **Copy reply** and **Read aloud** beneath the text, including when you reopen a chat. Read aloud uses an installed offline Android voice.

When a reply grows, chat follows the latest line while you are at the bottom. Scroll up to keep reading an earlier passage and tap **Latest reply** to return to the end.

Replies use distinct styles for headings, list items, inline code and fenced code blocks. The original text remains selectable and **Copy reply** retains the original punctuation and formatting markers. The same styles appear when you reopen a chat.

**Try again** under the latest eligible reply runs the original question through the current on-device model. The earlier answer stays above the new one, and the composer keeps its draft. ECHO offers this for ordinary text replies it can identify as local, including newly saved replies you reopen.

Open **Answer details** to see the recorded producer and the kinds of context ECHO supplied, such as a text attachment, saved context or indexed document passages. The details are available on recent replies and saved replies with recorded information. Screen- and document-backed replies stay in the current session.

**Take a photo** requests the original image from the Android camera and prepares it locally for the model, up to 1,024 pixels on its longest side. Cancelling the capture removes its temporary output. A finished photo waits in the composer for **Send**.

For Qwen3.5 4B and Gemma 4, **Model settings → Download component** installs the matching media file over Wi-Fi. ECHO verifies the file before showing it as installed. **Import** accepts a matching file already on the phone. Phone-only lock disables the download button and keeps local import available.

On Android 14 or newer, choose **+ → App screen** to attach one window to an on-device vision question. Enable **ECHO screen reading** in Android Accessibility, choose an app and approve **Arm capture**. Switch to that app and tap the pet within 45 seconds. Ask a question when the screen chip appears in ECHO. Android-protected windows and apps blocked by Guardian are refused. ECHO skips saving screen-backed replies in chat history. [Android window capture](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#takeScreenshotOfWindow(int,%20java.util.concurrent.Executor,%20android.accessibilityservice.AccessibilityService.TakeScreenshotCallback))

For a follow-up, choose **Capture again**, open the same app and tap the pet for a fresh frame. You can type the question or use **Talk** after the frame attaches. ECHO uses the previous screen answer as reference in that session. **End screen questions** closes the session, and five minutes of inactivity clears it automatically.

## Local build and device checks

Run `python android/build.py` from the mobile project directory on the configured Windows build host. The script uses Python 3.11+, JDK 17, Android platform 35 and build tools 35.0.0, the user's Android debug signing key, and the SHA-256-pinned llama.cpp b12904 Android archive. The GitHub repository stores source and sprite artwork. Model weights, APKs, signing keys and private device data stay outside Git.

`python android/build.py --install` builds, checks the device identity, installs the APK, provisions any recognised local Ollama weights and Qwen projector under the app’s UID, verifies the copies and launches Aevora. Android may request confirmation on the handset. Manual provisioning is available through **Model settings → Model files → Import a GGUF**.

`python android/test_device.py` builds and installs the instrumented app on the authorised POCO X7, runs both suites, then restores the regular debug APK and opens ECHO. Use `--with-vision` to include the Qwen image test. With the Gemma 4 E2B weights and component installed, `--audio-only path-to-clip.wav --audio-word pineapple` checks a WAV that says “pineapple”. Choose the expected word to match the recording. The test runner verifies the fixture copy over USB and removes it afterwards.

## Review and outstanding coverage

The existing M0 runs establish model throughput. They do not measure full voice-turn latency. The assistant was tested independently of the PC after model provisioning using Android instrumentation and the packaged engine. Hands-free wake detection, broader Guardian actions, persistent memory, training and provider routing remain pending. Live human speech, spoken output and drag/hold gestures need handset acceptance. Dele retains release approval.


Open the menu at the top of Chat for **Options**, **Model library**, **Chats** and **Companion**. **Choose pet** keeps **Use pet** visible while the list scrolls. The preview and size slider sit above the list. Clear **Idle activities** and choose **Use pet** to keep the companion walking without its activity props.

Open **Options → Routines → New routine** to name and review a local command sequence. Enter one command per line, such as `calculate 6*7` followed by `timer 2m`. A timer goes last. Say or type `run routine` followed by its name, then confirm the steps shown by ECHO. A Clock handoff asks for a separate confirmation. To edit or delete a routine, select it in the Routines list.

Use `calculate {copies}*7` or `timer {break_time}` to ask for a value on each run. Reusing an input name in several calculations uses the same number throughout that run. For a timer, the input must be the whole duration. ECHO shows the completed steps for review before running them.

Select a saved routine and choose **Set reminder** to pick a time and repeat days. Reminders follow the phone’s time zone and require Android notification permission. Android may deliver them after the selected time. Tap a reminder to open the review, then choose **Run routine**. To turn it off, open **Set reminder → Remove**.

In **Set reminder**, enable **One time** and pick a date for a single notification. This replaces that routine’s weekly time reminder. ECHO keeps the chosen instant if the phone’s time zone changes. The separate restart reminder can stay enabled.

Choose **After restart → Turn on** to receive a routine reminder after you unlock the phone following a restart. Tap the notification to review the routine before running it. The restart reminder can be enabled alongside the time reminder. Use **After restart → Turn off** to remove it.

**Options → Cloud** lets you choose OpenAI, Gemini or Claude, add a key for that provider and enable reviewed text requests. The switch starts off. Use the **Ask** button for your chosen provider or type `/cloud`, `/gemini` or `/claude` followed by your question. Check the exact question and destination before sending. Attachments, saved notes and earlier messages stay on the phone. API charges depend on your provider account. [OpenAI model](https://developers.openai.com/api/docs/models/gpt-6.1-terra) · [Gemini API](https://aistudio.google.com/api-reference/interactions-api) · [Claude Messages API](https://platform.claude.com/docs/en/api/messages/create)

When Cloud is enabled, ECHO can suggest a configured provider for a detailed typed question such as comparing alternatives or reviewing trade-offs. It uses recent successful requests on the same connection type and checks spending caps. **Review cloud request** offers **Keep on phone** and shows the exact text and destination before **Send**. A short question or routine voice prompt stays on the phone unless you ask for cloud help.

When **Save conversation history** is on, completed hosted replies appear in the current saved chat with their provider name. ECHO can use the previous hosted exchange as reference for a local follow-up, including after you reopen that chat. A later hosted request still shows the exact text it would send in the review.

**Options → Privacy → Turn on phone-only lock** blocks new hosted requests and cancels ECHO’s model downloads. Installed models stay available and Android’s local file providers can still supply attachments and model files. **Protect with screen lock** requires Android authentication to turn off the lock or remove protection.

**Options → Guardian** shows the global rules ECHO applies to supported actions. Choose **Allow**, **Ask first**, **Block** or **Use default** where available, or apply the **Conversation**, **Observer** or **Assistant** preset. **Protect with screen lock** requires Android authentication to remove protection or make that permission more permissive. Cloud sends, timer handoffs and screen captures still show their existing approvals.

Under **Guardian → App-specific rules**, choose a screen app or the Clock handler. A temporary rule overrides that app’s permanent rule until it expires or is used. **Use global rule** removes the app’s override. A one-use rule is consumed when Guardian issues the corresponding grant.

**Guardian → Activity log** shows the latest 100 recorded decisions and outcomes. Entries include the action, status, time and destination where applicable. The log stays on this phone and stores action metadata only.

**Options → Cloud → Monthly spending** shows estimated usage for the selected provider. Choose **Set spending limit** to cap ECHO’s requests from this phone in USD. Use **0** to block that provider. Each allowance renews at the start of a UTC month. Your provider’s billing page shows charges across your account.

In **Options → Memory**, switch on **Use memory in on-device chat**, then open **Documents → Add document**. Pick a local text or Markdown file up to 5 MB. Devices with Android PDF text extraction also accept text-based PDFs. Confirm **Remember** to index the text on this phone. A local reply lists the document passages it received. These replies are kept out of saved chat history. To remove the index, select the document and confirm **Forget**. The original file stays in place.

Open **Options → Memory → Encrypted backup** to save eligible memory to a file on this phone. Keep the recovery key separately. ECHO shows it when you create the backup and does not retain it after the operation. To restore, select the file, enter the key, and review the merge. Newer saved items and deletion records can change this phone’s memory. Phone-only records and indexed documents are excluded. [Android local file picker](https://developer.android.com/training/data-storage/shared/documents-files)

For text questions beginning with `think harder` or `reason through`, ECHO can suggest a provider on a validated, unmetered connection using recent approved requests. The review offers **Keep on phone**. If ECHO has no eligible provider, or an approved request fails, it answers locally. Questions with attachments, enabled memory or background dictation use the existing local path. [Android network status](https://developer.android.com/develop/connectivity/network-ops/reading-network-state)

Type `/calc (9-2)*6` or `calculate (9-2)*6` to run the offline calculator through Guardian. Tools that need approval still require the approval interface before they can be exposed to chat.


Use **Pets** in the chat header for the companion picker. Earlier completed replies stay visible in the current chat. **Options → New chat** starts a fresh conversation. Pets roam between seven idle activities, including gardening, stargazing, painting and silent music mixing.

Type `/timer 2m` or `set a timer for 2 minutes`, review the destination and duration, then select **Open Clock**. ECHO hands over to the selected Android Clock with its normal interface. [Android timer intent](https://developer.android.com/guide/components/intents-common#CreateTimer)


**Menu → Options → Appearance** previews eight palettes. Daylight, Dawn and Porcelain are light themes. Midnight, Forest, Violet, Graphite and Ember are dark themes. Stop appears above the composer while ECHO is working or listening.

Tap the model name in the composer to choose an active local model or Automatic. A draft stays in the input when the model changes. The Model library manages downloads and activation.

The primary composer button opens Voice conversation when the draft is empty and changes to **Send** when there is text or an attachment. **Talk** remains available for one spoken prompt. For a photo or audio clip, the preview names the local model that will handle it. If it needs another model or a media component, ECHO keeps the draft and offers an installed compatible model or opens the Model library. Sending only an attachment requests a description of a photo or clip, or a summary of attached text.

`python android/test_device.py --media-matrix <wav> --audio-word <word>` exercises local photos with Qwen3.5 4B, Gemma 4 E2B and Gemma 4 E4B, and a spoken WAV with both Gemma variants. Use a short fixture recording of the expected word. The matching weights and media components must already be installed. The runner restores the regular APK when it finishes.

Tap the waveform in the composer or **Voice conversation** on the chat home for hands-free spoken turns. The live view shows whether ECHO is listening, thinking or speaking. Interrupt reply returns to listening. End conversation, Android Back or saying “stop listening” ends the session. The microphone button offers a single spoken prompt. Voice conversation needs Android's on-device recogniser, a compatible offline voice and microphone access.

While Voice conversation is open, **Mute mic** stops recognition and **Unmute mic** resumes it when ECHO is ready for the next turn. Tap **Type a message** to mute the mic and send an on-device typed turn in the same chat. The live transcript shows the reply. ECHO keeps the microphone muted after a typed turn until you reopen it, and preserves the regular composer’s draft.

In Voice conversation, **Capture app screen** opens the same Android and Guardian approval flow as **+ → App screen**. After approval, open the selected app and tap the pet. When ECHO returns with the frame, Voice conversation opens muted with its typed draft. Type or unmute and speak a question about that frame. Each follow-up needs **Capture another frame**.

**Options → Memory** lets you opt in to private notes and manage them. Add a note there or type `/remember …` and confirm the text. When enabled, relevant notes are used for on-device replies. Turn memory off to stop using notes in chat. To remove a note, open it and confirm Forget.
