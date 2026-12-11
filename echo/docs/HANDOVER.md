# ECHO — handover for the next agent (ChatGPT, Codex or Claude)

> Keep this file current after every working block. Paste it into ChatGPT/Codex to continue
> without the previous conversation. Last updated: 5 December 2026 (Codex continuation).

## 1. What ECHO is
Aevora ECHO: an on-device AI assistant for Dele's POCO X7 (Dimensity 7300 Ultra, 12 GB, Android 16 /
HyperOS 3.0), with a floating robot pet. Design: [`../ARCHITECTURE.md`](../ARCHITECTURE.md) (v0.4).
Component contracts: [`CONTRACTS.md`](CONTRACTS.md) (v0.3, two independent reviews, third pending).
Measured model speeds: [`M0-benchmark.md`](M0-benchmark.md) (3B ≈ 5.3 tok/s sustained, 4B ≈ 3.7; 8B not measured).

### Current release evidence

Continue from `codex/echo-routine-fix`, the private checkpoint based on Claude's chat integration. The default user checkout contains separate changes. The POCO runs below are internal debug verification. D12 review and Dele's release approval remain open.

| D30 workstream | Evidence and remaining work |
| --- | --- |
| W1 Engine | All 19 installed models completed the [POCO CPU benchmark](POCO-X7-BENCHMARK.md). The packaged runtime is llama.cpp. The original runtime, model format, acceleration kernels and sustained heat and battery verification remain open. |
| W2 Conductor | Standard handset suite verified local text, structured plans, dependency ordering and per-step approval. Broader intent and tool verification remain open. |
| W3 Memory | Both standard handset suites passed encrypted persistence, restore, forgetting and cited text and PDF recall. Full relationship and timeline experiences and portable pairing remain open. |
| W4 Guardian | Handset fixtures exercised keystore grants, phone-only mode, cancellation and late policy checks. Full content labels, shared egress coverage and independent D12 review remain open. |
| W5 Voice and senses | Handset fixtures exercised local voice sessions and staged attachments. All three supported photo pairs passed. Gemma 4 E4B passed exact audio transcription. E2B passed “lantern” and returned “merigold” for “marigold”. Synthetic screen frames passed in Chat and Voice. Live cross-app capture on the current build, acoustic interruption, custom wake word and live translation remain open. |
| W6 Hands and routines | Handset verified Settings followed by separately approved Clock, Maps and Calendar handoffs, routine drafting and time or restart reminders. Recorded skills, place triggers, broad cross-app interaction and real delivery in third-party apps remain open. |
| W7 Interface | Handset verified live avatar movement preferences, companion facings and edge reach, draft navigation and composer controls. Owner visual and accessibility acceptance remains open. |
| W8 Models and growth | Download verification and exact approved speech corrections have handset coverage. Specialist models, on-phone adapter training and the evaluation and rollback pipeline remain open. |
| W9 Cloud and network | Fixtures verified provider review, local continuation, preference-based routing and cost caps. Live provider runs, racing, the network weather map, prefetch and offline queue remain open. |
| W10 Quality | Standard, focused UI, synthetic screen and fixed CPU matrix runs passed. Exact E2B audio, real capture and microphone trials, sustained heat and battery measurements and the remaining feature-catalogue acceptance checks remain open. |

See [development evidence](DEVELOPMENT-HANDOVER.md) for the fixture scope and known failures.

On 5 December 2026 both standard POCO suites passed with app checkpoint `205c1d9` and an added test diagnostic for routine editor errors. They covered offline chat, model-drafted routine approval, Android handoffs, the saved-note month filter, the avatar and cloud review fixtures. The runner restored and launched the regular APK. An earlier run intermittently failed to reach approval for a model-drafted routine. The passing run does not explain that failure. The shipping gate in architecture §12.1 requires acceptance for the entire §5 catalogue and the full safety suite. The remaining scope includes permissioned web search, recorded skills, place triggers, the specialist training loop and the original inference runtime. Those items require implementation and evidence. Android currently reports Accessibility off, which blocks a new live Clock capture check. The D12 review and Dele’s release approval remain separate gates.

## 2. Owner instructions (Dele, 1 Dec 2026, in the Claude session)
- Build everything as **one integrated design, not stages**; wants to see it all done by morning.
- **Phone-only** for now; no dependence on a PC. A PC may join later (portable memory designed in).
- Cloud brains: Claude, OpenAI and other APIs, chosen **automatically** by measured network
  conditions; he does not want to choose what does what.
- Sends default to **Ask first**.
- Prefer original components over existing tools.
- Always keep this handover current.
- **Decision record:** recorded as **D30** in `collaboration/DECISIONS.md` — APPROVED (Dele, 1 Dec
  2026; recorded by Claude on his instruction "Record D30"), on branch `claude/echo-overnight`.

## 3. Where the code is
| Branch | What |
|---|---|
| `codex/echo-routine-fix` | Current private Android continuation from Claude's chat integration. |
| `codex/mobile-assistant-build-readiness` (PR 1, private) | Continuation branch for the private PR. Includes Claude's integration tip `a05dca5` and subsequent fixes. |
| `claude/echo-overnight` | Integration branch for the overnight build (from `4767710`). Workstream branches merge here. |
| worktree branches `worktree-agent-*` | One per workstream (pet 360°, Guardian, memory, phone tools; later router/cloud, screen agent, routines). Merged into `claude/echo-overnight` after tests. |

App: `Mobile/AI Model/android/`, plain Java 8 source, no Gradle. Package `org.aevora.pocket`.
Note: the contracts are written in Kotlin; the app is Java. Contracts are implemented in Java in
this app for now (same semantics); a Kotlin Multiplatform core remains the long-term plan.

## 4. Build and test (Windows host)
From `Mobile/AI Model`:
- Build: `python android/build.py` (JDK 17 at `%USERPROFILE%\java\17.0.13+11`, SDK `%USERPROFILE%\Android\sdk`, cached llama.cpp archive in `%TEMP%\echo-m0`).
- Install on the phone: `adb install --no-incremental -r android/build/Aevora-debug.apk` (or `python android/build.py --install` for first install + model provisioning).
- Device checks: `python android/test_device.py`.
- PC unit tests: `python android/test/unit/run_*_tests.py` (added by the overnight workstreams).
- `adb shell input …` is blocked on this phone (MIUI security setting); screenshots via `adb exec-out screencap -p` work.

## 5. Overnight workstreams (status)
| # | Workstream | Status |
|---|---|---|
| 1 | Chat shell and walking companions | Top-left side menu with quick chat search, pinned and recent chats, and local projects with encrypted reply instructions, documents and notes. Settings and nested pages retain their parent and scroll position. Appearance offers eight themes. The chat has a composer model selector and a 12 dp gap above the media composer during activity. The pet picker includes a live preview. One primary composer button switches from Voice to Send and shows the actual media model or missing requirement with the draft intact. Growing replies preserve the earlier reading position and provide a Latest reply button. Reply headings, lists and code have distinct typography with selectable source. Try again regenerates the latest eligible local text reply while preserving the original turn. Answer details reports the producer, recorded context types, memory sources supplied and attachment pages. Broader tool outcomes remain open. Twelve local companions have role-specific activity pools, eleven rendered scenes and steadier drag. The Idle activities switch leaves roaming enabled. |
| 2a | Guardian rules engine (categories, rules, specificity, temporary vs permanent, forbidden zones, floors, autopilot, protected keys + bound auth proof, presets, JSON persistence, Stop epoch) | **merged** `70b5354`; 18 PC tests pass |
| 2b | Guardian grants, approvals and audit | HMAC-bound actions, persisted global rules, app-level screen and Clock rules, temporary overrides, protection and three presets have Android controls. The activity viewer shows app-local reasons, matched rule IDs where available, reviewed hosted payload size and linked screen capture reviews and outcomes. Contact and group scopes, schedules, sub-action audit, evidence fields and remaining callers are open. |
| 2c | Guardian labels/taint (`Labelled`, `LabelAuthority`), egress decisions + trimming, NetGate with codecs and secret injection | The phone-only lock gates hosted requests and model downloads. Optional Android authentication protects turning it off. Chat, Voice, the pet and notifications route through the same Stop path, with optional shake and triple volume-down shortcuts. Hosted text uses a shared gate that binds the frozen request and redeems a one-use permit before transport. Model and media downloads bind the pinned request in a Guardian review before Android takes over. Shared content labelling, trimming, post-handoff download inspection and other egress coverage, and independent D12 review remain open. |
| 3a | Memory pure logic (ULID, Porter stemmer, tokeniser, BM25 ranking, Jaccard, passage splitter, bundle merge, AES-GCM, keyed token hashes) | **merged** `d40b6b2`; 14 PC tests pass |
| 3b | Memory Keystore keys + encrypted SQLite store (write/search/forget/profile gating/confirm/consolidate/vacuum) | **merged** `d7a1da3`; Keystore and encrypted SQLite device check passed |
| 3c | Memory prompt and chat controls | Encrypted explicit notes can be added, edited, used and forgotten. Eligible replies can start an editable, private note and require a separate save confirmation. Chat recall is off by default. POCO text and PDF fixtures verified local indexing through Guardian, cited answers and forgetting. Text-based PDFs can also be previewed and answered as session-only attachments. Manual picker selection, OCR and broader memory controls remain open. |
| 3d | MemoryBundle export/import (JSON, sealed, tombstones) | **Memory → Encrypted backup** saves eligible memory, graph and source data and versioned deletions to a local file. Restore asks for the separate recovery key and approval before an authenticated transactional merge. Phone-only records stay local. Cross-device pairing, key transport, other bundle sections and independent D12 review remain open. |
| 4 | Phone tools and structured plans | Guarded calculator, confirmed Clock alarms and timers, reviewed Calendar and email drafts, dialler and SMS drafts with typed or contact-picker numbers, map search and Google Maps directions, installed apps and nicknames, and Google Play lookup. Natural app commands such as “Open Claude app” use the same exact-destination review. ECHO reviews local action sequences with validated steps and dependencies. `/draft plan` proposes up to five steps using arithmetic and, optionally, a final Clock timer on the phone. Every step is shown before execution and Clock keeps its separate confirmation. Broader model-drafted actions, contact-name resolution by ECHO, publisher links, remaining intents and independent D12 review stay open. |

**If Claude stopped mid-work:** look in each worktree listed above (`git -C <path> log --oneline -3` and `git -C <path> status`). Committed work: merge the branch into `claude/echo-overnight` after its unit tests and `python android/build.py` pass. Uncommitted work: review, test, then commit before merging. Codex checked the listed worktrees. No newer commits or uncommitted files were present at inspection. The continuation is based on `a05dca5`.
| 5 | Conductor + adaptive router + cloud brains (Anthropic/OpenAI via NetGate), egress preview, approval sheet, rules screen | The local model library offers nineteen GGUFs and automatic local selection. OpenAI, Gemini and Claude stream reviewed text sends with separate credentials. Explicit reasoning and qualifying typed comparisons can suggest a configured cloud provider from recent results on the same transport type. A local model can continue an interrupted cloud reply, and Answer details shows both producers. Completed hosted replies follow chat history settings and can inform the next local turn. Per-provider caps filter routing and reserve estimated charges before egress. Live provider verification, richer task scoring, racing, probes, full content labels and common egress coverage remain open. |
| 6 | Screen agent (accessibility service, action theatre, Stop) | An app-scoped screen conversation captures a single frame, follows a reviewed window for up to 45 seconds, or reads its visible accessibility labels. The LIVE pet returns the frame on tap and stops on hold. The ongoing notification also offers Stop. The typed capture or label review binds the question to fresh window content. Each grant binds the package, exact window and Stop epoch. One previous reply is kept in memory for follow-ups. Voice returns muted. Ongoing spoken analysis and Hands remain open. Independent D12 review stays open. |
| 7 | Routines, notification triage, proactive briefing, night shift | Named routines support reviewed creation and editing, a run phrase, numeric and duration inputs, per-step results, one-time or weekly time reminders and an opt-in phone restart reminder. Foreground voice and typed chat can review a one-time or repeating time reminder using the saved routine name. The editor can draft ordered calculations, Clock timers and alarms, installed app launches, map requests and Calendar drafts using the active local model, with named numbers or a duration requested at run time. ECHO parses single Calendar requests with an explicit title, date, time and duration directly. Android handoffs each require separate confirmation. Return to ECHO and tap Continue to run the remaining steps. App launches pin each reviewed package. Reminders open the review or the value prompt for a parameterised routine. Clock handoffs retain their confirmation. The on-demand notification digest groups active notification titles after Android and Guardian approval. An eligible message or email can open an editable local reply draft with explicit copy. Daily briefing shows today’s and tomorrow’s remaining routine reminders with optional morning and evening notifications. A separate permission and date review lets it show visible Calendar events locally. Memory → Night Shift offers opt-in read-only duplicate checks and separate, confirmed removal of an exact copy. Foreground voice can open a routine editor, draft additions, or stage removing and moving a numbered step. The existing review is required to save changes. Drafting broader actions, broader memory maintenance, resumable Night Shift work, live listener and briefing delivery, additional briefing sources, recording, place triggers, further events and Autopilot remain open. |
| 8 | Voice shortcuts and ambient entry points | The composer, Android Quick Settings, optional pet tap and launcher widget offer one-shot dictation. The widget also opens chat. An optional Android default-assistant role opens chat with the system shortcut. A separate waveform action opens the hands-free screen with live status, transcript, microphone mute and reply interruption. A typed on-device turn shares the voice session and chat. The short background session ends at screen-off and keeps pending attachments out of its prompts. Optional transcript review saves private correction pairs. Speech training examples supports per-pair review, approval, revocation and deletion. An opt-in Talk review setting suggests an exact approved correction for manual use. The POCO answered a synthetic photo with Qwen3.5 4B and both Gemma 4 variants, and a synthetic spoken clip with both Gemmas. Owner-confirmed widget placement, system shortcut, physical tile and pet launch, live voice, acoustic interruption, wake word and the training consumer remain open. |

## 6. Not achievable overnight (honest)
- ECHO's **own inference engine** (C++ runtime, `.echo` format, Vulkan kernels) — the app still uses llama.cpp as the engine.
- **Trained specialist models** (wake word, router, UI-action, reranker) and on-phone adapter training — need data from real use and many hours of compute.
- Independent **Codex security review** of Guardian/NetGate/screen agent (required by D12 before release).

## 7. Paste this into Codex / ChatGPT to continue

> Continue the Aevora ECHO overnight build. In the repo at `C:\Users\efunn\Documents\Project OS`,
> check out branch `claude/echo-overnight` (integration branch; Claude's workstream branches are
> named `worktree-agent-*` — merge any with unmerged commits after their tests pass). Read
> `AGENTS.md`, `collaboration/DECISIONS.md` (D30 approves this build), then
> `Mobile/AI Model/docs/HANDOVER.md` sections 3–6. Pick the first workstream in section 5 not marked
> done, build it in `Mobile/AI Model/android/` (Java 8, no Gradle), run its unit tests and
> `python android/build.py`, install on the POCO X7 over USB and run `python android/test_device.py`.
> Update the section 5 table and append a dated entry to `docs/DEVELOPMENT-HANDOVER.md` after each
> step. Security code (Guardian, NetGate, screen agent) also needs your independent review (D12).

## 8. Next steps for whoever continues
Continue on the PR branch in section 3. Extend Guardian grants and explicit confirmation to the remaining callers, then integrate NetGate and review its call sites. Chat exposes opt-in local notes and categorised conversations. Follow `AGENTS.md`, UK English, no placeholders,
one task → one branch → one PR, measured (not estimated) performance claims.

### Companion art and model download instructions

Use the shipped Maple, Pip, Rowan and Mika sheets as the quality reference for new companions. Keep the crisp pixel-art contours, readable faces, consistent proportions and transparent surroundings, with a neutral and a stride pose at front, three-quarter, profile and rear. Review a phone-rendered contact sheet before choosing new artwork. The original robot continues to use the original art and continuous shell rig.

The personal avatar sheets are optional local files ignored by Git. The build includes them when present and the chooser shows only packaged companions. Keep original photos and generated personal likenesses out of Git and shared evidence.

Dele asked to revisit model downloads after the app functions are built. At that point check the models already available on the PC and POCO and use USB copies before downloading missing compatible models.
