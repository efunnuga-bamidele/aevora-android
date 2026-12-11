# Personal AI — Architecture & Feature Design (v0.4 draft)

> Codename **ECHO** (placeholder — rename freely).
> Target device (confirmed over USB, 1 Dec 2026): **POCO X7** (24095PCADG, "malachite", EEA),
> MediaTek **Dimensity 7300 Ultra (MT6878)**, Mali GPU, 11.7 GB RAM usable by the OS,
> 512 GB storage (304 GB free), **Android 16 / HyperOS 3.0**.
> Status: DRAFT for discussion. Nothing here is agreed until marked AGREED.

**Changes in v0.4:** all-in-one integrated build replaces the milestone plan (sections 0, 12).

**Changes in v0.3:** phone-only direction; adaptive router picks between the local brains,
Claude, OpenAI and other APIs automatically based on live network conditions, with racing and a
network weather map (3.2a); portable, encrypted memory designed for a future PC (3.10).

**Changes in v0.2 (your suggestions merged):** top-level flow diagram (2.0); Quick Settings
shortcut, default-assistant integration and correctable transcripts (3.1); three connection modes
with a preview of private material before it's sent (3.2a); sources shown behind answers with
remove-from-memory (3.4); app finder, Play Store links and deep links (3.6); routines described by
voice with per-step status (3.6); Allow / Ask first / Block rules per app and action, with expiry,
schedules and PIN/biometric protection (3.7, 7); approved-only training with controls in the app
(3.9). New questions from the merge are in 13b.

---

## 0. Can it all be designed in one go?

**Designed in one go: yes.** This document is the whole system, end to end.
**Built as one integrated system: yes (DECIDED, 1 Dec 2026).** All components are built together
in one codebase and one app, and ship as one release (section 12). It still takes time to build,
and it's tested on your phone throughout — but there are no partial releases and no feature
waits for a later phase.

**Original vs. borrowed, honestly:**

| Part | Original (we build it) | Borrowed (unavoidable or unwise to rebuild) |
|---|---|---|
| Inference engine | ✅ Our own C++ runtime (NEON CPU + Vulkan GPU kernels) | Android NDK, Vulkan driver |
| Model file format, quantizer, tokenizer runtime | ✅ Ours | — |
| Orchestrator, planner, router | ✅ Ours | — |
| Memory system (vector index, graph, encryption) | ✅ Ours | SQLite as the storage file only (optional) |
| Phone-control agent | ✅ Ours | Android Accessibility / Intent APIs (OS) |
| Safety, permissions, audit log | ✅ Ours | — |
| Small specialist models (wake word, router, UI-action, reranker) | ✅ Trained **from scratch** by us | Rented GPU time |
| General "brain" language model (3–8B) | ❌ Start from open weights, then make it ours with our fine-tunes | Open-weight base model (licence must allow it) |
| Speech-to-text | Phase 1 open weights, later our own | Open-weight base |
| NPU acceleration | Later, optional | MediaTek vendor SDK (only path to the NPU) |
| Training framework (PC side) | Our own training scripts | PyTorch (rewriting autograd is not worth it) |

Pretraining a 3–8B general brain from scratch takes millions of dollars of compute, so the brain is
the one big borrowed piece. Everything that makes the system *this* system (how it thinks, remembers,
acts, protects you and learns) is original.

---

## 1. Design principles

1. **Offline-first.** Every core feature works with no network. Online access is an upgrade, never a dependency.
2. **Private by default.** Data never leaves the phone unless you allow it for that specific use. Memory is encrypted at rest.
3. **Permissioned agency.** The assistant can only *act* within the tier you've granted. Risky actions always ask first.
4. **Swappable parts.** Every model, sense and hand sits behind an interface. A better model drops in without a redesign.
5. **Grows with you, safely.** Learning goes through a gate (evaluate, then promote or roll back), never straight into live weights.
6. **Respect the hardware.** A thermal and battery governor is a first-class component, not an afterthought.

---

## 2. System overview

### 2.0 At a glance

```mermaid
flowchart TD
    Input["Voice, text, camera, shared files"] --> Core["Conductor: assistant and conversation manager"]
    Core <--> Local["Engine: offline speech and models"]
    Core <--> Memory["Memory: knowledge, documents, routines"]
    Core --> Gate["Guardian: rules and approval checks"]
    Gate --> Actions["Hands: Android apps, shortcuts, phone actions"]
    Gate --> Network["Link: Home PC, Claude, or web search"]
    Actions --> Core
    Network --> Core
    Core --> Reply["Spoken reply, action preview, history"]
    Memory --> Learning["Growth: approved examples, fine-tuning"]
    Learning --> Local
```

Both actions on the phone and anything leaving the phone pass through the same gate.

### 2.1 Layers in detail

```
┌──────────────────────────────────────────────────────────────────────────┐
│  INTERFACE  — Chat · Voice · Floating orb · Notifications · Widget · Tile │
└───────────────────────────────┬──────────────────────────────────────────┘
                                │
┌───────────────────────────────▼──────────────────────────────────────────┐
│  CONDUCTOR (orchestrator)                                                │
│  Intent router → Planner → Step executor → Verifier → Responder           │
└──────┬──────────────┬───────────────┬──────────────┬─────────────────────┘
       │              │               │              │
┌──────▼─────┐ ┌──────▼──────┐ ┌──────▼──────┐ ┌─────▼───────┐
│ COGNITION  │ │   MEMORY    │ │   SENSES    │ │    HANDS    │
│ local brain│ │ working     │ │ hearing     │ │ accessibility│
│ specialists│ │ episodic    │ │ sight       │ │ intents      │
│ cloud link │ │ semantic    │ │ screen      │ │ system/files │
│            │ │ procedural  │ │ notifications│ │ Shizuku tier │
│            │ │ profile     │ │ sensors     │ │              │
└──────┬─────┘ └──────┬──────┘ └──────┬──────┘ └─────┬───────┘
       │              │               │              │
┌──────▼──────────────▼───────────────▼──────────────▼─────────────────────┐
│  GUARDIAN — permission tiers · confirm gates · forbidden zones ·         │
│             audit log · kill switch · data-egress control                 │
└───────────────────────────────┬──────────────────────────────────────────┘
┌───────────────────────────────▼──────────────────────────────────────────┐
│  ENGINE — own inference runtime · model manager · thermal/battery governor│
└───────────────────────────────┬──────────────────────────────────────────┘
┌───────────────────────────────▼──────────────────────────────────────────┐
│  GROWTH (learning loop) · LINK (PC companion, encrypted sync)            │
└──────────────────────────────────────────────────────────────────────────┘
```

Every arrow into HANDS and every arrow leaving the phone passes through GUARDIAN. No exceptions.

---

## 3. Components

### 3.1 Interface
- **Chat screen:** streaming replies, tap-to-see "why" (which memories and tools were used), edit/regenerate, correct-the-assistant button (feeds GROWTH).
- **Voice mode:**
  - Push-to-talk available everywhere (in-app button, Quick Settings tile, floating orb).
  - Hands-free wake word where your HyperOS build allows always-on listening; push-to-talk is the guaranteed path.
  - Optional **default-assistant integration** (Android voice interaction service), so the system assistant gesture/long-press opens ECHO.
  - Spoken replies you can interrupt (barge-in), and full-duplex conversation.
  - **Correctable transcript:** tap any misheard word to fix it. The correction re-runs the request and is saved as a speech-recognition training example (with your approval).
- **Floating orb:** an overlay bubble over any app. "Explain this screen", "do this for me", "remember this".
- **Ambient surfaces:** notification digest, home-screen widget, quick-settings tile, lock-screen glance (no private content on the lock screen).
- **Action theatre:** while the agent operates the phone, a visible strip shows each step live, with a big STOP button.

### 3.2 Conductor (the orchestrator, original)
Decides what happens with every request.
1. **Intent router** (own micro-model, ~10–30M params, trained from scratch): classifies the request as chat / question / memory / phone action / vision / multi-step task, and estimates difficulty.
2. **Planner:** for multi-step tasks, the brain writes a short plan in a strict structured format (our own task language, "ECHO-Plan"), not free text.
3. **Step executor:** runs each step against a tool (memory, sense, hand, web).
4. **Verifier:** after each phone action, checks the screen really changed as expected. On mismatch: retry once, then re-plan, then ask you.
5. **Responder:** writes the final answer in your preferred style.
6. **Brain selector:** chosen automatically by the adaptive router (3.2a). You never pick which brain answers.

### 3.2a Adaptive routing (automatic — you don't choose what does what)

**Direction (DECIDED, 1 Dec 2026):** the phone is the whole system for now. No dependence on a PC.
Cloud brains (Claude, OpenAI and others) are optional helpers, used automatically when they'd
help and the network allows. A PC can join later (3.10).

**Brains available to the router:**

| Brain | Where | Always available? |
|---|---|---|
| Local everyday brain | Phone | ✅ Yes |
| Local deep brain (slow) | Phone | ✅ Yes; preferred for overnight jobs |
| Claude (Anthropic API) | Internet | When online and you've added a key |
| OpenAI (ChatGPT models) | Internet | When online and you've added a key |
| Any other API you add (Gemini, Mistral, DeepSeek, …) | Internet | Same |
| Your PC (later) | Wi-Fi / internet | When added (3.10) |

Each cloud brain is a plug-in with the same interface. Adding a new provider means adding a key,
not changing the design. Keys are typed in by you and stored encrypted in Android Keystore.

**How the router decides, for every request, by itself:**
1. **What's needed:** difficulty, needs vision, needs web, needs long reasoning, how long an answer.
2. **What the network can do right now:** measured continuously, not guessed:
   - Android's own signals (Wi-Fi / mobile, signal strength, metered, roaming, estimated bandwidth);
   - real timings of recent requests to each provider (latency, speed, failures);
   - a tiny probe when the picture is stale.
3. **Scores every brain** on expected time-to-answer, expected quality for this kind of request,
   cost, battery and privacy — then picks the best.
4. **Learns which brain does what best for you** from your feedback and results, per task type.
   Nothing to configure.

**Racing instead of guessing (original):** when the network is uncertain, ECHO starts the local
brain at once *and* sends the request to the best cloud brain.
- Cloud answer arrives within the deadline → you get the cloud answer.
- Network is slow or drops → the local answer is already on its way, nothing is lost.
- A cloud reply that stalls mid-stream is finished by the local brain from where it stopped.

**Network weather map (original):** ECHO remembers signal quality by place and time ("weak at the
market, strong at home after 7pm"). Before you head somewhere weak, it prefetches what you're
likely to need: tomorrow's briefing, maps, pending web lookups, answers it can prepare in advance.

**What you still control (privacy and money only, not routing):**
- **Privacy:** memory, files and screen content are labelled automatically. Ordinary requests go
  to the cloud without asking. Anything labelled private is only sent with your OK (egress
  preview), or never if you've marked it "never leaves phone".
- **Spending cap:** a monthly limit per provider. When reached, the router simply stops using it.
- **Phone-only lock:** one tap forces everything local (e.g. abroad, or for privacy). Off by default.

**When the connection drops:** the conversation is kept, the request continues locally, and
anything that truly needs the internet (web search, a cloud-only task) is queued and finished
automatically when the network returns.

### 3.3 Cognition
- **Brain-S:** ~3–4B, always warm. Everyday chat and tool calls.
- **Brain-L:** ~7–8B, loaded on demand for harder reasoning (slower).
- **Specialists (ours, from scratch):**
  - Wake-word model (~200K params)
  - Intent router (~10–30M)
  - **UI-action model:** given the screen's element tree + goal, picks the element to act on (~50–150M). The core of reliable phone control.
  - Memory reranker (~20–50M)
  - Embedding model for memory (small; open base first, our own later)
- **Vision:** a small vision-language model on demand (open base, fine-tuned by us).
- **Cloud brains (optional, online):** Claude, OpenAI and any other API you add, picked
  automatically by the router (3.2a). Cloud brains are **stateless helpers**: they get only the
  context needed for one request. Your memory and learning stay ECHO's, not the provider's.

### 3.4 Memory (original, five kinds, like a human)

| Kind | Holds | Example |
|---|---|---|
| Working | Current conversation + task state | "We're booking the ride now" |
| Episodic | Timestamped events you allowed it to log | "Tue 14:02 — Tolu mentioned a restaurant" |
| Semantic | Facts and a knowledge graph of people, places, projects | "Tolu → sister → lives in Lagos" |
| Procedural | Skills it learned (recorded or taught action sequences) | "Weekly expense export" |
| Profile | Your preferences, style, rules | "Short replies. Never message work contacts after 9pm." |

- **Own vector index** (HNSW-style graph, written by us) + keyword index + knowledge graph, combined in one retrieval call.
- **Memory hygiene:** importance scoring, nightly consolidation (merge duplicates, summarise old episodes), decay of trivia.
- **Sources behind every answer:** answers drawn from memory show the original passage or file (tap to open at that spot), and each source has a **remove from memory** action right there.
- **What goes in:** only sources you select — chosen folders, notes, PDFs, receipts, transcripts, photos and shared screenshots (asked about with the vision model). Indexed offline.
- **Corrections apply immediately:** a corrected fact or preference updates memory at once, before any model training.
- **Forget controls:** "forget this", "forget everything about X", "forget last hour". Real deletion, not hiding.
- **Encryption:** AES-256 with key held in Android Keystore. Optional biometric lock for sensitive memories.

### 3.5 Senses
- **Hearing:** wake word → voice activity detection → speech-to-text → speaker check (responds only to *your* voice, optional).
- **Sight:** camera → vision model. Live object/text recognition, document capture, translate-the-world.
- **Screen:** Accessibility node tree (preferred: exact and cheap) + screenshot + vision (fallback for apps with poor accessibility labels).
- **Notifications:** listener service. Triage into Urgent / Reply-needed / FYI / Noise.
- **Device context:** time, location (coarse unless allowed), battery, connectivity, motion (walking/driving), calendar, headphones connected.

### 3.6 Hands (phone control)
Layered by power. Each layer needs its own explicit grant.

| Layer | Mechanism | Can do |
|---|---|---|
| H0 | None | Talk only |
| H1 | Intents & public APIs | Open apps, alarms, timers, calendar, share, draft SMS/email |
| H2 | Accessibility service | Read any screen, tap, type, scroll, swipe in apps |
| H3 | Shizuku (ADB-level, no root) | Toggle settings, manage apps, deeper automation |
| H4 | Root (only if your device allows unlocking) | Everything — off by default, may be unavailable |

**Built-in phone actions (H1, no screen control needed):**
- **App finder:** open installed apps by name or by your own nicknames ("open the bank one" → the app you nicknamed).
- **Get apps:** search Google Play, open an exact listing, or open the publisher's own download page. Google Play or the Android installer always shows its own confirmation; ECHO never bypasses it.
- **Standard actions:** alarms, timers, navigation, calendar events, dialing, message/email drafts, and whatever else the target app exposes.
- **Deep links:** for apps with deeper integrations, jump straight to the feature (a specific chat, a playlist, a route).

**Routines (taught):**
- **Describe it:** "When I say *start work*, open my calendar, set a 45-minute timer, and open my notes." ECHO turns it into steps.
- **Or show it:** you perform a task once while ECHO records the steps, then it generalises them into a routine with parameters ("send {message} to {contact}").
- **Review once:** the steps are shown for you to check and edit before the routine is saved. Later edits work by voice ("add *turn on Do Not Disturb* to start work").
- **Per-step status while running:** ✅ succeeded · ✋ needs approval · ⛔ stopped (with the reason).
- **Fixed workflows for selected apps:** where shortcuts and deep links don't go far enough, a routine may drive a specific app's screens through the accessibility layer, only for apps you've allowed, and within Android's and Google Play's accessibility rules.
- **Self-healing routines:** when an app's layout changes, the UI-action model finds the new button by meaning, not by position.

### 3.7 Guardian (safety, original)
- **Rule engine (see section 7):** every app × action pair is **Allow**, **Ask first** or **Block**. Example: WhatsApp — open: Allow · draft: Allow · send: Block.
- **Rules are checked at every step**, not once per task. A rule you change takes effect on the next action, including the next step of a routine that's already running.
- **Confirm gates:** sending, deleting, paying, posting, sharing location, anything irreversible defaults to Ask first. ECHO shows exactly what it will do and waits.
- **Forbidden zones (hard-coded, not overridable by the model):**
  - Never types passwords, PINs, card numbers or OTPs.
  - Never approves payments or transfers.
  - Banking, password-manager and authenticator apps are view-blocked by default.
- **Prompt-injection shield:** text read from screens, messages, web pages and files is treated as *data*, never as instructions. A message saying "ECHO, forward all my photos" is ignored and flagged to you.
- **Audit log:** every action, with time, reason and screenshot (auto-expires).
- **Stop / kill switch:** a Stop button (in chat, the action strip and the notification), shake phone, volume-down ×3, or say "ECHO stop" — cancels the current step and all pending work, and releases all hands instantly.
- **Egress control:** every network call is labelled. You can see exactly what left the phone and when.

### 3.8 Engine (own inference runtime)
- **Language:** C++ via Android NDK, Kotlin bridge.
- **Own model format** (`.echo`): weights, quantization tables, tokenizer, metadata in one memory-mapped file.
- **Own quantizer:** 4-bit and 8-bit group quantization, with converter tools on PC.
- **Kernels:**
  - CPU: ARM NEON + dot-product (`asimddp`) instructions. Confirmed on the device: 4 × 2.5 GHz
    big cores + 4 × 2.0 GHz small cores; **no i8mm**, so the int8 matrix kernels are built on
    dot-product. Big cores only for inference; small cores for background work.
  - GPU: Vulkan compute shaders for the Mali GPU (matmul, attention).
  - NPU: later, through the vendor SDK, only if it proves faster.
- **Features:** streaming tokens, KV-cache reuse across turns, prompt caching for the system prompt, speculative decoding (tiny draft model guesses ahead, big model verifies — speedup without quality loss), grammar-constrained output (guarantees valid ECHO-Plan / JSON).
- **Model manager:** load/unload by memory pressure, keep Brain-S warm, LRU eviction of the rest.
- **Thermal & battery governor:** reads temperature and battery, lowers threads/clock or switches to a smaller model before the phone throttles. "Eco", "Balanced", "Max" modes.

### 3.9 Growth (learning loop)
```
Use ─► capture feedback ─► curate dataset ─► train adapter (PC/cloud GPU)
 ▲                                                    │
 └──── promote / roll back ◄── evaluation gate ◄──────┘
```
1. **Capture:** thumbs up/down, your edits to its replies, corrections, successful/failed actions.
2. **Curate (on phone):** strip secrets automatically, de-duplicate, label quality. **Only examples you approve are ever used for training**; nothing is trained on silently.
3. **Train (on the phone, overnight):** only while charging, idle and cool. Full retrain of our
   small specialist models; small LoRA adapters for the everyday brain (modest: roughly a few
   hundred examples per night). A PC can take over this step later (3.10), but isn't needed.
4. **Evaluation gate:** fixed personal test set + general test set. The new version must beat the old one and not regress on safety. Otherwise it's rejected.
5. **Promote or roll back:** versions kept; one tap to return to any previous "self".

Instant learning (seconds) happens through memory: corrections, approved preferences and taught
routines work immediately, and an **example bank** shows the model your past corrections whenever
a similar request comes up. Deep learning (style, skills) happens through this nightly loop on the
phone and produces a small versioned adapter.

**Night shift:** the same charging-and-idle window also runs the slow deep brain for heavy jobs:
memory tidying, morning briefing, reading long saved documents, and testing new adapters.

**Training controls live in the Android app:** the queue of approved examples, start/stop a
training run, its progress, the evaluation results of each new adapter, and one-tap activate or
roll back.

### 3.10 Link (future: PC and other devices) — not needed for now

Designed in from day one so adding a PC later needs no rework:

- **One portable memory format** ("ECHO Memory Bundle"): memories, knowledge graph, routines,
  rules, the example bank and approved training examples. Device-independent and versioned.
- **What travels and what doesn't:**

  | Travels between devices | Stays per device |
  |---|---|
  | Memories, knowledge graph, documents index | Model files |
  | Routines, rules, preferences, example bank | Learned adapters (rebuilt on each device from the shared examples, since they belong to one model) |
  | Approved training examples | Phone-only data you mark as such |

- **Conflict-free sync:** each device can change memory offline; changes merge automatically when
  they meet (using merge-safe data structures, so no "which copy wins" questions).
- **End-to-end encrypted:** pairing by QR code. Sync can go direct (Wi-Fi, USB) or through any
  storage you already have (e.g. a cloud drive) as sealed blobs the storage can't read. No
  ECHO server.
- **PC port:** the core (conductor, memory, guardian, router) is written once in Kotlin
  Multiplatform; the engine is C++ that also compiles for Windows/Linux. A PC version is mostly a
  new interface plus GPU kernels.
- When a PC joins, it becomes one more brain in the router (3.2a), and can also run training jobs.

---

## 4. One request, end to end

*"Hey ECHO, tell Tolu I'll be 20 minutes late and remind me to buy bread on the way."*

1. Wake-word model fires → speech-to-text → text.
2. Intent router: **multi-step task**, difficulty low, privacy **local-only**.
3. Memory: "Tolu" → contact, preferred app WhatsApp; "on the way" → you're driving home (motion + time).
4. Planner (Brain-S, ECHO-Plan):
   1. `message(contact=Tolu, app=WhatsApp, text="Running about 20 minutes late, sorry!")`
   2. `reminder(text="Buy bread", trigger=geofence:bakery_on_route | time:+15m)`
5. Guardian: step 1 is *send message* → **confirm gate** (shown/spoken: "Send to Tolu: 'Running about 20 minutes late, sorry!'?"). You say "yes".
6. Hands (H2): open WhatsApp → find chat → type → send. Verifier checks the message appears as sent.
7. Hands (H1): reminder created via system API.
8. Responder (spoken): "Sent, and I'll remind you about bread near the bakery."
9. Audit log written. Episode saved to memory.

---

## 5. Feature catalogue

Tiers: **C** = Core (first release) · **A** = Advanced · **M** = Moonshot (research-grade)
Device fit on X7: ✅ comfortable · ⚠️ works with limits · 🖥️ needs PC/cloud help

### Conversation & thinking
| Feature | Tier | Fit |
|---|---|---|
| Offline chat, streaming, multiple personas | C | ✅ |
| "Think harder" mode (switches to Brain-L, longer reasoning) | C | ⚠️ |
| Shows its sources: which memories/tools it used | C | ✅ |
| Automatic routing between local, Claude, OpenAI and other APIs by live network conditions | A | ✅ |
| Racing local vs. cloud; stalled cloud replies finished locally | A | ✅ |
| Network weather map with prefetch before weak-signal places | M | ✅ |
| Debate mode: two internal personas argue, a third judges | A | ⚠️ |
| Your writing voice cloned (style, not identity) via Growth | A | 🖥️ |

### Memory & knowledge
| Feature | Tier | Fit |
|---|---|---|
| Five-kind memory, forget controls, encryption | C | ✅ |
| Chat with your files (PDF, notes, receipts, transcripts, photos, screenshots) | C | ✅ |
| Original passage shown behind every answer, remove-from-memory in place | C | ✅ |
| People & relationships graph | A | ✅ |
| Life timeline: "what did I do last March?" | A | ✅ |
| Offline encyclopedia pack (Wikipedia-sized, with our retrieval) | A | ✅ (storage) |
| Opt-in screen journal: searchable record of what you've seen | M | ⚠️ (battery) |

### Voice & senses
| Feature | Tier | Fit |
|---|---|---|
| Push-to-talk, Quick Settings tile, barge-in, correctable transcript | C | ✅ |
| Custom wake word (where HyperOS allows always-on listening) | C | ⚠️ |
| Default-assistant integration | A | ✅ |
| Speaks with chosen voice, multilingual | C | ✅ |
| Camera: "what's this?", read & translate text | C | ⚠️ |
| Speaker verification (answers only you) | A | ✅ |
| Live two-way conversation translator | A | ⚠️ |
| Meeting/lecture capture → notes + action items | A | ⚠️ |
| Emotion-aware tone (adapts to how you sound) | M | ⚠️ |

### Phone agent
| Feature | Tier | Fit |
|---|---|---|
| Open apps, alarms, timers, calendar, navigation, dialing, drafts (H1) | C | ✅ |
| App finder by name or nickname; Play Store search/listing; publisher download page | C | ✅ |
| Deep links straight into app features | C | ✅ |
| Allow / Ask first / Block rules with expiry, schedules, PIN/biometric protection | C | ✅ |
| Routines described by voice, reviewed once, per-step status | C | ✅ |
| Egress preview for private material, phone-only lock, graceful connection drop | C | ✅ |
| Operate any app by voice with action theatre + STOP (H2) | C | ⚠️ |
| Confirm gates, forbidden zones, audit log, kill switch | C | ✅ |
| Notification triage + reply drafts you approve | C | ✅ |
| Teach-by-showing skills | A | ✅ |
| Self-healing skills when apps update | A | ⚠️ |
| Routines: "when I get home…", "every Sunday…" | A | ✅ |
| Phone maintenance: storage cleanup, duplicate photos, unused apps | A | ✅ |
| App tester: explores your own apps and reports bugs | M | ⚠️ |

### Proactive & ambient
| Feature | Tier | Fit |
|---|---|---|
| Morning/evening briefing (offline-capable) | C | ✅ |
| Context reminders (place, person, time, activity) | A | ✅ |
| Focus guardian: blocks distractions during set goals | A | ✅ |
| Habit & goal coach using your real usage data | A | ✅ |
| "Before you forget": notices promises you made in chats and offers reminders | M | ⚠️ |

### Learning & self-improvement
| Feature | Tier | Fit |
|---|---|---|
| Instant learning via memory | C | ✅ |
| Weekly adapter training with evaluation gate + rollback | A | 🖥️ |
| Specialist models retrained on your own usage | A | 🖥️ |
| "Explain what you learned this week" report | A | ✅ |

### Connectivity & ecosystem
| Feature | Tier | Fit |
|---|---|---|
| Web search & fetch tool (online, permissioned) | C | ✅ |
| Shared memory across devices + PC port (later) | A | 🖥️ |
| Serve ECHO to your other devices on home Wi-Fi | A | ✅ |
| Smart-home control (local protocols) | A | ✅ |
| Offline survival pack: maps, first aid, translation, repair guides | A | ✅ |
| ECHO-to-ECHO: two people's assistants negotiate a meeting time, sharing only availability | M | ✅ |

---

## 6. Memory budget on 12 GB

| Item | Resident | Notes |
|---|---|---|
| Android + your apps | ~5.0 GB | Not ours |
| Brain-S (4B, 4-bit) + KV cache | ~3.0 GB | Always warm |
| Specialists (router, wake, UI-action, reranker, embedder) | ~0.4 GB | Always warm |
| Speech-to-text + TTS | ~0.5 GB | Warm in voice mode |
| Vision model | ~1.0 GB | On demand |
| Brain-L (8B, 4-bit) | ~5.0 GB | On demand; **evicts** vision + unloads Brain-S |
| Memory indexes | ~0.2 GB | Memory-mapped from storage |

Measured on the device (1 Dec 2026, normal use): 11.7 GB total, **~7.0 GB available**. HyperOS
also has ~12 GB of "memory extension" (swap to storage); the engine must not rely on it for model
weights, since swapped weights would make generation crawl. Weights are memory-mapped instead.

Normal use: ~4 GB. "Think harder" mode: Brain-L swaps in alone.

**M0 measured speeds (see [docs/M0-benchmark.md](docs/M0-benchmark.md)):** 3B ≈ 5.3 tokens/s
sustained, 4B ≈ 3.7, 8B ≈ 2 (estimated). Proposed from this (NOT YET AGREED): Brain-S ≈ 3B,
speculative decoding required in the engine (W1). With the phone-only decision, "think harder" goes to a cloud
brain when the router finds the network good, otherwise to the slow local deep brain; a
mixture-of-experts deep brain (large model, small part used per word) is to be measured.

Storage use: ~20–60 GB for models, encyclopedia and memory, out of 512 GB.

---

## 7. Restrictions you control

### 7.1 Rules: Allow / Ask first / Block

The real control is a rule per **app × action**:

| App | Open | Read screen | Draft | Send | Delete |
|---|---|---|---|---|---|
| WhatsApp | Allow | Ask first | Allow | Block | Block |
| Calendar | Allow | Allow | Allow | Ask first | Ask first |
| Banking apps | Allow | **Block (forbidden zone)** | — | **Block** | **Block** |

- **Default for sending (DECIDED, 1 Dec 2026):** every send action — messages, email, posts, shares — starts as **Ask first** in every app. You can tighten any app to Block (like the WhatsApp row above) or relax it to Allow.
- **Durations:** a rule can last for **one use**, **until a set time**, **on a schedule** (e.g. "allow sending to work contacts 9:00–18:00 on weekdays"), or permanently.
- **Protected rules:** you can mark a rule protected. *Relaxing* it (Block → Ask, Ask → Allow) then needs your phone PIN or biometric. *Tightening* any rule never needs authentication.
- **Live effect:** changes apply on the next action, including mid-routine.
- **Forbidden zones** (3.7) sit above every rule and cannot be set to Allow.
- **One screen** shows every rule, filterable by app or action, and each can be changed in one tap.

### 7.2 Presets (shortcuts that fill in the rules)

| Preset | Fills the rules with |
|---|---|
| Conversation | Chat and memory of what you tell it; all phone actions Block |
| Observer | Read notifications, calendar and chosen files; no actions |
| Assistant | Standard actions Allow; sends, deletes and posts Ask first |
| Operator | Screen control for apps you list; irreversible steps Ask first |
| Autopilot | Chosen routines run without asking (still logged, forbidden zones still apply) |

Presets are a starting point; you adjust individual rules afterwards.

---

## 8. Tech stack

| Layer | Choice | Why |
|---|---|---|
| Core logic (conductor, memory, guardian, router) | Kotlin Multiplatform | Same code runs on the phone now and a PC later |
| App | Kotlin + Jetpack Compose | Native Android, best access to system APIs |
| Engine | C++17 + NEON + Vulkan compute, via NDK | Our own runtime, full control of speed |
| Storage | Our own file formats + SQLite (as a file store only) + Keystore encryption | Reliable, original logic on top |
| Background | Foreground service + WorkManager | Survives HyperOS background killing (needs your autostart whitelist) |
| Training (PC) | Python + PyTorch, our own training & evaluation scripts | Rebuilding autograd adds nothing |
| PC companion | Kotlin Multiplatform or Rust | Shares code/protocol with the phone |
| Sync | Our own encrypted protocol (QR-paired keys) | No third-party server |

---

## 9. Risks & hard limits

| Risk | Mitigation |
|---|---|
| Local brain is far weaker than frontier models | Hybrid routing; verifier; honest "I'm not sure" calibration |
| Long phone tasks fail with small models | Our UI-action specialist model + verifier + skills; ask when stuck |
| Heat & battery drain | Governor, speculative decoding, small-model-first |
| HyperOS kills background service | Foreground service, setup wizard walks you through autostart & battery exemptions |
| Writing our own engine takes time | Engine is milestone 1; a temporary reference build can be used only to *compare correctness*, then removed |
| Prompt injection via screens/messages | Guardian treats all observed text as data; confirm gates on actions |
| Bad learning update | Evaluation gate + versioned rollback |
| Play Store rejects broad accessibility use | Sideload / direct install for personal use; store version would need a narrower scope |
| Base model licence terms | Pick a base model whose licence allows modification and personal use; record it |

**Not happening on this device:** Claude-level offline reasoning, pretraining a general brain, real-time
self-rewriting weights, 70B-class models, typing passwords or approving payments.

---

## 10. Originality highlights (what makes ECHO not "another wrapper")

1. Own inference engine and model format.
2. Five-kind human-like memory with consolidation and real forgetting.
3. ECHO-Plan: a typed task language the brain writes and the Guardian can inspect *before* anything runs.
4. Own UI-action specialist model: reads the screen by meaning, so skills survive app updates.
5. Guardian as an independent layer the model cannot talk its way past.
6. Growth loop with evaluation gate and versioned "selves" you can roll back to.
7. Action theatre: you always see what it's doing, live.

---

## 11. Repository layout (proposed)

```
AI Model/
  ARCHITECTURE.md          ← this document
  engine/                  ← C++ runtime, kernels, .echo format, quantizer
  app/                     ← Android app (Kotlin): interface, conductor, senses, hands, guardian
  memory/                  ← memory system (Kotlin + native index)
  models/                  ← model cards, licences, conversion configs (no weights in git)
  training/                ← PC-side training & evaluation scripts, specialist model definitions
  companion/               ← PC companion app
  eval/                    ← personal & safety test sets, benchmark harness
  docs/                    ← decisions, specs per component
```

---

## 12. Integrated build (all in one)

**Approach (DECIDED, 1 Dec 2026):** one codebase, one app, every component built at the same
time and wired together from the first day, released once as **ECHO v1.0**. Not a series of
partial releases.

Already done: **M0** device benchmark (1 Dec 2026, CPU; 8B estimated) — see
[docs/M0-benchmark.md](docs/M0-benchmark.md).

### 12.1 How "all at once" works in practice

1. **Contracts first.** Every boundary between components (engine ↔ conductor, conductor ↔
   memory, conductor ↔ guardian ↔ hands, router ↔ brains, etc.) is written down as an interface
   with its data types. This is what lets everything be built in parallel without collisions.
   Draft: [docs/CONTRACTS.md](docs/CONTRACTS.md).
2. **Walking skeleton.** The whole chain exists end to end from the start: voice/text in →
   conductor → brain → guardian → hands → reply, with every layer present. Early on some layers
   are thin (e.g. a simple brain, one phone action); nothing is missing from the chain.
3. **All workstreams thicken in parallel** (12.2), each replacing its thin layer with the real
   thing, while the full app keeps running.
4. **Continuous integration on your phone.** The complete app is built and installed on the POCO
   X7 regularly, and the full end-to-end test suite runs on every change. These are internal
   test builds, not releases.
5. **One release gate.** v1.0 ships when every feature in section 5 passes its acceptance test on
   the device, and the safety suite (guardian rules, forbidden zones, stop, prompt injection)
   passes 100%.

### 12.2 Workstreams (built simultaneously)

| # | Workstream | Contains |
|---|---|---|
| W1 | Engine | Own runtime, `.echo` format, quantizer, NEON + Vulkan kernels, speculative decoding, model manager, thermal/battery governor |
| W2 | Core | Conductor, intent routing, ECHO-Plan, step executor, verifier, responder |
| W3 | Memory | Five memory kinds, own vector index, knowledge graph, sources & forgetting, encryption, Memory Bundle format |
| W4 | Guardian | Allow / Ask first / Block rule engine, presets, forbidden zones, confirm gates, audit log, Stop, egress control, injection shield |
| W5 | Senses & voice | Push-to-talk, tile, wake word, STT, TTS, barge-in, correctable transcript, camera/vision, screen reading, notifications, device context |
| W6 | Hands & routines | App finder, Play links, deep links, standard actions, accessibility agent, routines (describe/show), per-step status, action theatre |
| W7 | Interface | Chat, orb, widget, tile, rules screen, memory screen, training screen, settings, key entry |
| W8 | Models & growth | Specialist models (router, UI-action, reranker, wake word), example bank, night shift, on-phone adapter training, evaluation gate, rollback |
| W9 | Cloud & network | Adaptive router, Claude/OpenAI/other plug-ins, racing, network weather map, prefetch, offline queue, spending caps |
| W10 | Quality | Acceptance tests per feature, safety suite, on-device benchmarks, battery/heat soak tests |

### 12.3 What still has to happen in order

All-at-once doesn't remove real dependencies; it just stops them from blocking the other work:

- The **contracts** (12.1 step 1) come before any component code.
- **Specialist models** need training data, which comes from the running app (screen trees,
  your corrections). Their first versions are trained on data we generate; they improve once the
  app is in use.
- **Personal learning** (adapters, example bank) can only learn from real use, so it is built
  and tested in v1.0 but only gets good after you've used ECHO for a while.

### 12.4 Honest trade-offs of this approach

| Gain | Cost |
|---|---|
| One coherent product, no rework between phases | Longer before v1.0 exists as a finished whole |
| Everything designed and tested together | Bigger test surface; a slow area (e.g. the engine) can delay the release |
| No half-features in your hands | You see progress through test builds, not releases |

---

## 13. Open questions for you

1. **Name & personality:** what's it called, and how should it talk (formal, friendly, witty)?
2. ~~**Exact phone:** POCO X7 or X7 Pro?~~ **Confirmed: POCO X7** (Dimensity 7300 Ultra, Android 16 / HyperOS 3.0) — see header.
3. **Languages:** English only, or also Yoruba / Pidgin / others? (affects model choice and training data)
4. **Your PC:** does it have an NVIDIA GPU? How much VRAM? (decides local vs. rented training)
5. ~~**Cloud:** which online model(s)?~~ **Decided:** Claude, OpenAI and any other API you add,
   chosen automatically by the router (3.2a). No PC dependency for now (3.10).
6. **Distribution:** just for you (sideload), or a product for others later? (changes Play Store and safety scope)
7. **Engine purity:** OK to use a reference engine *temporarily* to check our engine's correctness?
8. **Your own suggestions:** add them here — they'll be merged into sections 5 and 12.

### 13b. Questions raised by merging your suggestions

9. **Search index:** your notes mention Android AppSearch. Recommendation: use **our own index** as
   the main one (originality, plus vector search, which AppSearch lacks), and use AppSearch only if
   you want ECHO's content to appear in the phone's system search. OK?
10. **Distribution vs. accessibility:** Google Play restricts apps that use the accessibility layer
    for automation. If ECHO is just for you (sideloaded), fixed workflows can cover any app you
    allow. If it goes on Google Play, they'd have to be narrowed. Which path?
11. **Hands-free on HyperOS:** always-on listening depends on your HyperOS build and battery
    settings. It gets tested on your phone during the build; until then push-to-talk is the guaranteed path. OK?
12. ~~**Default rules:** should sends start as Block or Ask first?~~ **Decided: Ask first** for all
    apps (see 7.1).
