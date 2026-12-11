# ECHO — Component Contracts (v0.3 draft)

> Status: DRAFT. Nothing here is agreed until marked AGREED.
> Companion to [../ARCHITECTURE.md](../ARCHITECTURE.md) (v0.4). "A3.7" means architecture section 3.7.
>
> **History.** v0.1 → independent review (4 critical, 6 high) → v0.2 → second independent review
> (3 critical, 4 high, items 1–7, 9, 10 still failing) → **v0.3 fixes every finding of the second
> review** (change list in section 16). v0.3 has **not** had a third review yet.

These contracts are the boundaries between ECHO's components. Every workstream (A12.2) codes
against them, never against another component's internals.

Signatures are Kotlin Multiplatform common code (`kotlinx-datetime`, `kotlinx-serialization`,
`kotlinx-coroutines`). The engine boundary is a C ABI (section 3).

---

## 1. Rules for every contract

| # | Rule |
|---|---|
| R1 | **No silent failure.** Anything that can fail returns `EchoResult<T>` (2.9) or ends its Flow with an `Error` event. Every substitution is announced as a `Notice`. |
| R2 | **Cancellable.** Long operations are `suspend` functions or `Flow`s and stop promptly on cancellation. |
| R3 | **Streaming.** Anything a person waits for is a `Flow` ending in exactly one terminal event. |
| R4 | **Labels and taint only grow.** All content is `Labelled` (2.2), carrying a privacy label and a taint set. Neither can be lowered or cleared; anything derived carries the maximum label and the union of taints of its inputs. |
| R5 | **The Guardian is the only gate.** No phone action, protected read, data hand-off to another app, or network byte happens without a Guardian grant that the executing layer redeems (section 8). The network is reachable only through `NetGate` (8.6). |
| R6 | **Observed text is data.** Text from screens, notifications, messages, files and the web is only handled as `ScannedObserved` (2.5), never as instructions, and taints everything it influences (8.7). |
| R7 | **Time and IDs.** `Instant` (kotlinx-datetime); IDs are ULIDs in typed value classes. |
| R8 | **Versioned.** Each interface has `major.minor`; breaking changes need this document updated and marked AGREED first. |
| R9 | **Immutable.** All data types are immutable; lists only, no arrays in data classes. |
| R10 | **Capabilities are sealed.** Types that carry authority have constructors internal to W4 (Guardian). Other components can hold and pass them, never create them: `Labelled`, `ScannedObserved`, `Grant`, `EgressGrant`, `UserAuthProof`, `LabelAuthority`, `UiCapability`. A build-time lint rule (W10) fails the build if code outside W4 references their constructors. |

---

## 2. Shared types

### 2.1 IDs and geometry
```kotlin
import kotlinx.datetime.Instant
@JvmInline value class RequestId(val v: String)
@JvmInline value class TurnId(val v: String)
@JvmInline value class PlanId(val v: String)
@JvmInline value class StepId(val v: String)
@JvmInline value class MemoryId(val v: String)
@JvmInline value class EntityId(val v: String)
@JvmInline value class SourceId(val v: String)
@JvmInline value class RuleId(val v: String)
@JvmInline value class RoutineId(val v: String)
@JvmInline value class BrainId(val v: String)      // "local.everyday", "local.deep", "cloud.anthropic", "cloud.openai"
@JvmInline value class ModelId(val v: String)
@JvmInline value class AdapterId(val v: String)
@JvmInline value class AuditId(val v: String)
@JvmInline value class PromptId(val v: String)
@JvmInline value class ObservedId(val v: String)
@JvmInline value class AppPackage(val v: String)
@JvmInline value class LocalUri(val v: String)     // never a network URL
@JvmInline value class CodecId(val v: String)      // "anthropic.messages.v1", "openai.chat.v1", "web.search.v1"
data class Rect(val left: Int, val top: Int, val right: Int, val bottom: Int)
data class Point(val x: Int, val y: Int)
```

### 2.2 Labelled content (privacy label + taint)
```kotlin
// Owned by W4. Constructor internal (R10).
class Labelled<out T> internal constructor(
    val value: T,
    val label: PrivacyLabel,
    val taint: Set<ObservedId>,          // observed content that influenced this value (8.7)
)

// Creating a FIRST label for fresh source content needs a LabelAuthority.
// W4 issues one per source adapter at startup, scoped to the origins that adapter may claim:
//   W5 speech/camera/screen/notifications, W3 file reader & memory loader, W7 typed input, W9 web tools.
// Brains, the Conductor, the dispatcher and Hands receive none: they can only derive.
class LabelAuthority internal constructor(val holder: String, val origins: Set<LabelOrigin>)

object LabelOps {
    fun <T> label(auth: LabelAuthority, value: T, label: PrivacyLabel, origin: LabelOrigin): EchoResult<Labelled<T>>
        // Err(INVALID_INPUT) if origin ∉ auth.origins; origins carry a minimum label (2.4) that `label` can't go below.
    fun <T> raise(x: Labelled<T>, to: PrivacyLabel): Labelled<T>                  // max(x.label, to), taint kept
    fun <R> derive(value: R, vararg inputs: Labelled<*>): Labelled<R>             // max label, union taint
    fun <R> deriveAll(value: R, inputs: Collection<Labelled<*>>): Labelled<R>
}
enum class LabelOrigin(val minimum: PrivacyLabel) {
    USER_TYPED(PrivacyLabel.PERSONAL), USER_SPOKEN(PrivacyLabel.PERSONAL),
    MEMORY(PrivacyLabel.PRIVATE), FILE(PrivacyLabel.PRIVATE), SCREEN(PrivacyLabel.PRIVATE),
    NOTIFICATION(PrivacyLabel.PRIVATE), CONTACTS(PrivacyLabel.PRIVATE), LOCATION(PrivacyLabel.PRIVATE),
    WEB(PrivacyLabel.PUBLIC), SYSTEM(PrivacyLabel.PUBLIC),
}

sealed interface ContentPart {
    data class Text(val text: Labelled<String>) : ContentPart
    data class Image(val uri: Labelled<LocalUri>, val mime: String) : ContentPart
    data class Audio(val uri: Labelled<LocalUri>, val mime: String, val durationMs: Long) : ContentPart
    data class File(val uri: Labelled<LocalUri>, val mime: String, val name: Labelled<String>) : ContentPart
    data class Screen(val snapshot: Labelled<ScreenSnapshot>) : ContentPart
    data class Observed(val content: ScannedObserved) : ContentPart
}
fun ContentPart.labelled(): Labelled<Unit>     // provided by W4: label + taint of the part

enum class Role { USER, ASSISTANT, SYSTEM, TOOL }
data class Message(val turnId: TurnId, val role: Role, val parts: List<ContentPart>, val at: Instant)
```
Unwrapping `.value` and re-labelling lower is impossible: only `LabelAuthority` holders can create
labels, only for their own origins, and never below the origin's minimum.

### 2.3 Sources (behind every answer, A3.4)
```kotlin
data class SourceRef(
    val sourceId: SourceId, val kind: SourceKind,
    val title: Labelled<String>,
    val locator: Labelled<String>,    // page/paragraph/offset or URL — enough to open at the spot
    val excerpt: Labelled<String>,
)
enum class SourceKind { MEMORY, FILE, WEB, SCREEN, NOTIFICATION, ROUTINE }
```

### 2.4 Privacy labels
```kotlin
enum class PrivacyLabel(val rank: Int) { PUBLIC(0), PERSONAL(1), PRIVATE(2), NEVER_LEAVES(3) }
```
| Label | Examples | Network | Handed to another app |
|---|---|---|---|
| `PUBLIC` | General-knowledge question | Automatic (unless phone-only lock) | Allowed by rules |
| `PERSONAL` | Your request text, preferences | Automatic (unless phone-only lock) | Allowed by rules |
| `PRIVATE` | Memories, file passages, screen content, contacts | Only after egress approval | At least Ask first (8.2 floor) |
| `NEVER_LEAVES` | Items you marked; forbidden-zone apps | Never | Never |

### 2.5 Observed content
```kotlin
// Created only by Guardian.scan (8.7). Its text carries its own ObservedId in its taint.
class ScannedObserved internal constructor(
    val id: ObservedId, val origin: ObservedOrigin, val originApp: AppPackage?,
    val text: Labelled<String>, val suspectedInjection: Boolean,
)
enum class ObservedOrigin { SCREEN, NOTIFICATION, MESSAGE, FILE, WEB }
data class RawObserved(val origin: ObservedOrigin, val originApp: AppPackage?, val text: Labelled<String>)
```

### 2.6 Task profile
```kotlin
data class TaskProfile(
    val kind: TaskKind, val difficulty: Difficulty, val effort: Effort,
    val needs: Set<Capability>, val expectedOutputTokens: Int,
    val privacy: PrivacyLabel, val latencyBudgetMs: Long,
)
enum class TaskKind { CHAT, QUESTION, MEMORY, PHONE_ACTION, VISION, MULTI_STEP, ROUTINE, BACKGROUND }
enum class Difficulty { TRIVIAL, EASY, MEDIUM, HARD }
enum class Effort { NORMAL, THINK_HARDER }
enum class Capability { TEXT, VISION, TOOL_USE, LONG_CONTEXT, WEB_SEARCH, CODE, REASONING, STRUCTURED_OUTPUT }
```

### 2.7 Prompt frame
Built by the Conductor only. Every field is `Labelled`; the frame's label and taint are the max
and union of its parts.
```kotlin
data class PromptFrame(
    val system: Labelled<String>,
    val profile: List<Labelled<String>>,          // USER or USER_CONFIRMED profile items only (9)
    val examples: List<ExamplePair>,
    val retrieved: List<SourceRef>,               // delimited as DATA
    val observed: List<ScannedObserved>,          // delimited as DATA (R6)
    val conversation: List<Message>,
    val assistantPrefix: Labelled<String>?,       // continue an answer from here (stall hand-over, 5.1)
    val tools: List<ToolSpec>,
    val output: OutputConstraint,
)
data class ExamplePair(val exampleId: String, val input: Labelled<String>, val goodOutput: Labelled<String>)
sealed interface OutputConstraint {
    data object FreeText : OutputConstraint
    data class JsonSchema(val schema: String) : OutputConstraint
    data object EchoPlan : OutputConstraint
}
fun PromptFrame.labelled(): Labelled<Unit>     // provided by W4: max label, union taint
```

### 2.8 Usage
```kotlin
data class Usage(val inputTokens: Int, val outputTokens: Int, val wallMs: Long, val firstTokenMs: Long, val costMicroUsd: Long, val energyMj: Long?)
```

### 2.9 Results and errors
```kotlin
sealed interface EchoResult<out T> {
    data class Ok<T>(val value: T) : EchoResult<T>
    data class Err(val error: EchoError) : EchoResult<Nothing>
}
data class EchoError(val code: ErrorCode, val message: String, val userMessage: String, val retryable: Boolean,
                     val cause: String? = null, val escalation: SubAction? = null)   // set with GRANT_SCOPE (8.3)
enum class ErrorCode {
    CANCELLED, TIMEOUT, INVALID_INPUT, INTERNAL,
    MODEL_NOT_FOUND, MODEL_CORRUPT, OUT_OF_MEMORY, THERMAL_LIMIT, UNSUPPORTED_CPU,
    OFFLINE, PROVIDER_ERROR, PROVIDER_AUTH, PROVIDER_RATE_LIMIT, SPEND_CAP_REACHED, NO_BRAIN_AVAILABLE,
    BLOCKED_BY_RULE, FORBIDDEN_ZONE, APPROVAL_DENIED, APPROVAL_EXPIRED, EGRESS_REFUSED, STOPPED,
    GRANT_INVALID, GRANT_USED, GRANT_SCOPE, LAYER_NOT_GRANTED, HANDS_BUSY, UNKNOWN_TOOL,
    APP_NOT_INSTALLED, ELEMENT_NOT_FOUND, VERIFY_FAILED, PERMISSION_MISSING,
    MEMORY_LOCKED, NOT_FOUND, AUTH_REQUIRED,
}
```

---

## 3. Engine (W1) — C ABI

One C++ runtime runs every model: language models, embedder, intent router, reranker, UI-action
model, speech-to-text, voice-activity detection, speaker embedding, text-to-speech, wake word and
vision encoder.

```c
typedef enum { ECHO_OK = 0, ECHO_E_NOT_FOUND, ECHO_E_CORRUPT, ECHO_E_OOM, ECHO_E_THERMAL,
               ECHO_E_UNSUPPORTED_CPU, ECHO_E_CANCELLED, ECHO_E_INVALID, ECHO_E_BUSY,
               ECHO_E_INTERNAL } echo_status;

typedef struct echo_engine echo_engine;   typedef struct echo_model echo_model;
typedef struct echo_session echo_session; typedef struct echo_job echo_job;      // any long job
typedef struct echo_stream echo_stream;                                          // streaming STT

// ---- lifecycle ----------------------------------------------------------------
typedef struct { uint32_t abi_version; int32_t max_threads; int32_t enable_gpu; uint64_t memory_budget_bytes; } echo_engine_config;
echo_status echo_engine_create(const echo_engine_config*, echo_engine** out);
void        echo_engine_destroy(echo_engine*);

// ---- model manager (A3.8, A6) -------------------------------------------------
typedef enum { ECHO_KIND_DECODER, ECHO_KIND_ENCODER, ECHO_KIND_CLASSIFIER, ECHO_KIND_RERANKER,
               ECHO_KIND_UI_ACTION, ECHO_KIND_STT, ECHO_KIND_VAD, ECHO_KIND_SPEAKER,
               ECHO_KIND_TTS, ECHO_KIND_WAKEWORD, ECHO_KIND_VISION } echo_model_kind;
typedef enum { ECHO_PRIO_PINNED, ECHO_PRIO_WARM, ECHO_PRIO_ON_DEMAND } echo_priority;
typedef struct { const char* path; const char* adapter_path; int32_t context_tokens; echo_priority priority; } echo_model_params;
echo_status echo_model_load(echo_engine*, const echo_model_params*, echo_model** out);  // evicts ON_DEMAND, then WARM; never PINNED
void        echo_model_unload(echo_model*);
echo_model_kind echo_model_get_kind(const echo_model*);
echo_status echo_model_set_draft(echo_model* target, echo_model* draft);       // speculative decoding
echo_status echo_model_set_adapter(echo_model*, const char* adapter_path);     // NULL = none
echo_status echo_model_attach_vision(echo_model* decoder, echo_model* vision); // image input for the decoder
typedef struct { uint64_t used_bytes, budget_bytes; int32_t loaded, evictions; } echo_memory_stats;
void echo_engine_memory_stats(echo_engine*, echo_memory_stats* out);

// ---- jobs: every long operation is cancellable --------------------------------
echo_status echo_job_cancel(echo_job*);     // returns within 1 s
echo_status echo_job_wait(echo_job*);
void        echo_job_destroy(echo_job*);

// ---- generation (DECODER) ----------------------------------------------------
typedef struct { float temperature, top_p; int32_t max_tokens; uint64_t seed; const char* grammar; const char* stop[8]; } echo_sampling;
typedef enum { ECHO_IN_TEXT, ECHO_IN_IMAGE } echo_input_kind;
typedef struct { echo_input_kind kind; const char* text; const char* image_path; } echo_input;
typedef enum { ECHO_EV_TOKEN, ECHO_EV_PARTIAL, ECHO_EV_FINAL, ECHO_EV_DONE, ECHO_EV_ERROR } echo_event_kind;
typedef struct {
    echo_event_kind kind; const char* text; float confidence; echo_status status;
    uint32_t prompt_tokens, output_tokens, first_token_ms, total_ms, draft_accepted, draft_proposed;
} echo_event;
typedef void (*echo_event_cb)(const echo_event*, void* user);
echo_status echo_session_create(echo_model*, echo_session** out);
void        echo_session_destroy(echo_session*);
echo_status echo_generate(echo_session*, const echo_input* inputs, int32_t n_inputs,
                          const echo_sampling*, echo_event_cb, void* user);   // identical prefixes reuse KV cache
void        echo_cancel(echo_session*);

// ---- encoders / scorers ---------------------------------------------------------
echo_status echo_embed(echo_model*, const char* const* texts, int32_t n, float* out, int32_t dims);
echo_status echo_classify(echo_model*, const char* text, float* out_probs, int32_t n_labels);
echo_status echo_rerank(echo_model*, const char* query, const char* const* docs, int32_t n, float* out_scores);
echo_status echo_ui_score(echo_model*, const char* ui_tree_json, const char* goal, float* out_scores, int32_t n_nodes);
echo_status echo_ui_classify_node(echo_model*, const char* node_json, float* out_category_probs, int32_t n_categories);

// ---- audio ----------------------------------------------------------------------
echo_status echo_stt_open(echo_model*, int32_t sample_rate, echo_event_cb on_partial_and_final, void* user, echo_stream** out);
echo_status echo_stt_feed(echo_stream*, const int16_t* pcm, int32_t n);   // emits ECHO_EV_PARTIAL via callback
echo_status echo_stt_finish(echo_stream*);                                 // emits ECHO_EV_FINAL then ECHO_EV_DONE
void        echo_stt_close(echo_stream*);
echo_status echo_vad(echo_model*, const int16_t* pcm, int32_t n, float* out_speech_prob);
echo_status echo_speaker_embed(echo_model*, const int16_t* pcm, int32_t n, float* out, int32_t dims);
echo_status echo_wake_feed(echo_model*, const int16_t* pcm, int32_t n, float* out_score);
typedef void (*echo_audio_cb)(const int16_t* pcm, int32_t n, int32_t sample_rate, void* user);
echo_status echo_tts_start(echo_model*, const char* text, const char* voice, echo_audio_cb, void* user, echo_job** out); // cancel = barge-in

// ---- training (A3.9 night shift) ----------------------------------------------
typedef enum { ECHO_TRAIN_LORA, ECHO_TRAIN_FULL } echo_train_mode;          // FULL only for small specialist models
typedef struct {
    echo_train_mode mode; const char* dataset_path; const char* out_path;
    const char* resume_checkpoint;   // NULL = fresh; else path written by a previous cancelled run
    const char* checkpoint_path;     // where to write checkpoints (also written on cancel)
    int32_t rank, epochs; float learning_rate;
} echo_train_params;
typedef void (*echo_train_cb)(float progress, float loss, void* user);
echo_status echo_train_start(echo_model*, const echo_train_params*, echo_train_cb, void* user, echo_job** out);

// ---- governor -------------------------------------------------------------------
typedef enum { ECHO_MODE_ECO, ECHO_MODE_BALANCED, ECHO_MODE_MAX } echo_power_mode;
typedef struct { float soc_temp_c; int32_t battery_pct; int32_t charging; } echo_device_state;
void echo_governor_update(echo_engine*, const echo_device_state*);
void echo_governor_set_mode(echo_engine*, echo_power_mode);
```

### 3.1 `.echo` file format (v1)
| Offset | Field |
|---|---|
| 0 | Magic `ECHO`, format version (u32) |
| 8 | Header length (u64), header JSON: model kind, architecture, dimensions, tokenizer, quantization, licence, source model, checksum |
| … | Tensor table: name, dtype, shape, offset, size |
| 64 KB aligned | Tensor data, 64-byte aligned, memory-mappable |

---

## 4. Brains (W1 local, W9 cloud)

```kotlin
interface Brain {                                      // contract v1.0
    val id: BrainId
    val kind: BrainKind
    fun capabilities(): BrainCapabilities
    fun generate(req: BrainRequest): Flow<BrainEvent>
    suspend fun availability(): EchoResult<Availability>
}
enum class BrainKind { LOCAL, CLOUD, PEER }
data class Availability(val ready: Boolean, val reason: String?)
data class BrainCapabilities(val capabilities: Set<Capability>, val maxContextTokens: Int,
                             val costPerMInputMicroUsd: Long, val costPerMOutputMicroUsd: Long,
                             val codec: CodecId?)        // CLOUD/PEER: the NetGate codec that serializes its requests
data class BrainRequest(
    val requestId: RequestId, val frame: PromptFrame, val maxOutputTokens: Int, val deadline: Instant,
    val egress: EgressGrant?,      // REQUIRED for CLOUD/PEER; bound to EgressPayload.Frame(frame) (8.5)
)
sealed interface BrainEvent {
    data class Token(val text: String) : BrainEvent
    data class ToolCall(val call: ToolCallRequest) : BrainEvent
    data class Done(val usage: Usage, val stopReason: StopReason) : BrainEvent
    data class Error(val error: EchoError, val partialText: String) : BrainEvent
}
enum class StopReason { END, MAX_TOKENS, STOP_SEQUENCE, TOOL_CALL }

interface LocalBrainControl { suspend fun setAdapter(adapter: AdapterId?): EchoResult<Unit> }   // local brains only
```
A cloud brain never builds HTTP bytes itself: it calls `NetGate.send(grant, payload, codec)` and
parses the streamed response. Without a matching grant, nothing is sent (`EGRESS_REFUSED`).

---

## 5. Routing and dispatch (W9)

```kotlin
interface BrainDispatcher {                            // owned by W9
    fun run(task: TaskProfile, frame: PromptFrame, req: RequestId): Flow<DispatchEvent>
}
sealed interface DispatchEvent {
    data class Routed(val plan: RoutePlan) : DispatchEvent
    data class EgressNeeded(val prompt: EgressPrompt) : DispatchEvent
    data class Token(val text: Labelled<String>) : DispatchEvent      // label & taint = the frame's (R4)
    data class ToolCall(val call: ToolCallRequest, val provenance: Labelled<Unit>) : DispatchEvent  // from the committed winner only
    data class Notice(val text: String) : DispatchEvent
    data class Done(val brain: BrainId, val usage: List<Usage>) : DispatchEvent
    data class Error(val error: EchoError) : DispatchEvent
}
interface Router {
    suspend fun plan(task: TaskProfile): EchoResult<RoutePlan>
    fun recordOutcome(outcome: RouteOutcome)
}
data class RoutePlan(val primary: BrainId, val racers: List<BrainId>, val deadline: Instant,
                     val reason: String, val fallbackOnStall: BrainId?, val policy: RacePolicy)
enum class RacePolicy { FIRST_COMPLETE, BEST_WITHIN_DEADLINE }
data class RouteOutcome(val requestId: RequestId, val brain: BrainId, val task: TaskProfile, val network: NetworkSnapshot,
                        val usage: Usage?, val error: ErrorCode?, val won: Boolean, val userRating: Int?)
```

### 5.1 Dispatch rules
1. **Egress per cloud brain:** `Guardian.authorizeEgress(EgressRequest(req, ToBrain(id), EgressPayload.Frame(frame)))`.
   `Refuse` drops the brain (`Notice`). `Ask` → `EgressNeeded`, then `awaitEgress`. The result
   `EgressFinal.Send(grant, payload)` carries the payload to use — for a trim, the Guardian has
   already produced the **trimmed frame** (`EgressPayload.Frame`), and the grant is bound to it.
   *Keep local* drops the cloud brains.
2. Local brains start immediately.
3. **Commit:** `FIRST_COMPLETE` commits the first `Done`; `BEST_WITHIN_DEADLINE` commits the best
   finisher by the deadline. Losers are cancelled.
4. **Tool calls are buffered** per racer and emitted only from the committed brain, so a losing
   racer's tool call is never executed. A racer that stops with `TOOL_CALL` is a finisher for
   commit purposes.
5. **Streaming to the person:** tokens of the brain currently ahead are shown; if a different brain
   commits, the displayed answer is replaced with a `Notice`.
6. **Stall:** no token for 4 s → cancel the stalled brain, keep its partial text, restart
   `fallbackOnStall` with `assistantPrefix = partial` (and a fresh egress decision if it's a cloud
   brain). One continuous answer plus a `Notice`.
7. Spend: brains whose `SpendLedger` remainder is below the estimated cost are not planned.

### 5.2 Network monitor and weather map
```kotlin
interface NetworkMonitor {
    val snapshots: StateFlow<NetworkSnapshot>
    suspend fun probe(brain: BrainId): EchoResult<ProbeResult>     // EgressPayload.Probe via NetGate
}
data class NetworkSnapshot(val at: Instant, val transport: Transport, val metered: Boolean, val roaming: Boolean,
                           val signalLevel: Int?, val estDownKbps: Int?, val estUpKbps: Int?,
                           val perBrain: Map<BrainId, BrainLinkStats>, val place: PlaceKey?)
enum class Transport { NONE, WIFI, CELLULAR, OTHER }
data class BrainLinkStats(val p50LatencyMs: Int, val successRate: Float, val tokensPerSec: Float, val samples: Int, val updatedAt: Instant)
data class ProbeResult(val latencyMs: Int, val ok: Boolean)
@JvmInline value class PlaceKey(val v: String)     // coarse cell (~1 km)

interface WeatherMap {
    fun record(s: NetworkSnapshot)
    fun forecast(place: PlaceKey, at: Instant): LinkForecast
    fun upcomingWeakSpots(within: kotlin.time.Duration): List<WeakSpotPrediction>
}
data class LinkForecast(val expectedQuality: Float, val confidence: Float)
data class WeakSpotPrediction(val place: PlaceKey, val expectedAt: Instant, val confidence: Float)
```

### 5.3 Unattended network work (no one there to ask)
```kotlin
interface OfflineQueue {
    suspend fun enqueue(job: DeferredJob): EchoResult<String>
    val jobs: StateFlow<List<DeferredJob>>
    suspend fun cancel(jobId: String): EchoResult<Unit>
}
data class DeferredJob(val id: String, val requestId: RequestId, val description: String,
                       val payload: EgressPayload, val destination: EgressDestination,
                       val grant: EgressGrant,           // decided at enqueue time, while you're present
                       val createdAt: Instant)
interface Prefetcher { suspend fun prepareFor(spot: WeakSpotPrediction): EchoResult<PrefetchReport> }
data class PrefetchReport(val items: Int, val bytes: Long)
```
- **Offline queue:** egress is decided when the job is queued (you're there to answer an Ask).
  The resulting `EgressGrant` may live up to 24 h for queued jobs; it is still single-use,
  content-bound and checked against Stop and the phone-only lock when it finally sends.
- **Prefetch:** may only send `PUBLIC`/`PERSONAL` payloads (e.g. "weather tomorrow", map tiles).
  Anything `PRIVATE` is never prefetched.
- **Sync (9.4):** sending `PRIVATE` memory to a sync target needs a **standing egress approval**
  for that target, created by you with `UserAuthProof` (8.5), revocable at any time.

---

## 6. ECHO-Plan (W2)

```json
{
  "echoPlan": 1,
  "planId": "01JF…",
  "goal": "Tell Tolu I'll be 20 minutes late and remind me to buy bread",
  "steps": [
    { "id": "s1", "tool": "phone.message.send",
      "args": { "contact": "Tolu", "app": "com.whatsapp", "text": "Running about 20 minutes late, sorry!" },
      "dependsOn": [], "expect": { "type": "message_sent", "contact": "Tolu" } },
    { "id": "s2", "tool": "phone.reminder.create",
      "args": { "text": "Buy bread", "trigger": { "geofence": "bakery_on_route", "orAfterMs": 900000 } },
      "dependsOn": [] }
  ]
}
```
```kotlin
data class Plan(val version: Int, val planId: PlanId, val goal: String, val steps: List<PlanStep>)
data class PlanStep(val id: StepId, val tool: String, val args: Labelled<JsonObject>, val dependsOn: List<StepId>, val expect: Expectation?)
sealed interface Expectation {
    data class ScreenContains(val text: String) : Expectation
    data class AppInForeground(val app: AppPackage) : Expectation
    data class MessageSent(val contact: String) : Expectation
    data class ElementGone(val meaning: String) : Expectation
    data class ToolReturned(val field: String, val equals: String) : Expectation
}
```
Rules: supported version; tools exist in the registry (7.1); args validate against the tool's
schema; no cycles; ≤ 20 steps. Invalid plans are rejected (`INVALID_INPUT`), never silently
repaired. Plan step args are derived from the brain output, so they carry its label and taint.

**Routine parameters:** template args may contain `{"$param": "contact"}`; each parameter has a
declared JSON Schema type. Values are substituted before validation and before the Guardian sees
the plan.

---

## 7. Tools (registry W2; tools implemented by W3, W5, W6, W9)

```kotlin
interface Tool {
    val spec: ToolSpec
    suspend fun execute(args: Labelled<JsonObject>, ctx: ToolContext): EchoResult<ToolOutput>
}
data class ToolSpec(
    val name: String, val description: String, val argsSchema: String,
    val effect: SideEffect,
    val category: ActionCategory,          // REQUIRED; base category (7.2)
    val handsOff: HandOff,                 // does it pass content to another app? (8.2 floor)
    val network: NetworkUse,
    val brainCallable: Boolean,            // false = only the UI may call it
)
enum class SideEffect { NONE, REVERSIBLE, IRREVERSIBLE }
enum class HandOff { NONE, TO_APP }        // DRAFT/SEND/TYPE/intents/deep links/store search
enum class NetworkUse { NONE, SENDS_DATA }
data class ToolContext(val requestId: RequestId, val stepId: StepId?, val grant: Grant, val egress: EgressGrant?)
data class ToolOutput(val parts: List<ContentPart>, val sources: List<SourceRef>, val observed: List<RawObserved>)
data class ToolCallRequest(val callId: String, val tool: String, val args: JsonObject)
```
**Execution contract:** the first thing every tool's `execute` does is
`guardian.redeem(ctx.grant, spec.name, args)`. The Guardian recomputes the intent hash from the
registry entry and the args, so a tool can't run anything other than what was approved. Tools
with `network = SENDS_DATA` send only through `NetGate` with `ctx.egress`.

### 7.1 Registry
```kotlin
interface ToolRegistry {                  // owned by W2; read by W4
    fun spec(name: String): ToolSpec?     // null → UNKNOWN_TOOL
    fun all(): List<ToolSpec>
}
```
The Guardian takes category, effect, hand-off and network use **from the registry**, never from
the caller.

### 7.2 Catalogue (names and base categories are part of the contract)
| Area | Tool → base category |
|---|---|
| Compute | `calc.evaluate`, `time.now`, `encyclopedia.search`, `vision.ask`, `phone.app.find`, `routine.propose` → `COMPUTE` |
| Memory | `memory.search` → `READ_MEMORY`; `memory.write` → `WRITE_MEMORY`; `memory.forget` → `DELETE`; `files.search`, `files.read` → `READ_FILES` |
| Phone (H1) | `phone.app.open`, `phone.nav.start` → `OPEN`; `phone.store.search`, `phone.store.open` → `OPEN` (hand-off); `phone.deeplink.open` → classified by URI (8.3); `phone.alarm.set`, `phone.timer.set`, `phone.calendar.create`, `phone.reminder.create` → `CREATE_EVENT`; `phone.calendar.read` → `READ_CALENDAR`; `phone.contacts.lookup` → `READ_CONTACTS`; `phone.call.dial` → `CALL`; `phone.message.draft`, `phone.email.draft` → `DRAFT` (hand-off); `phone.message.send` → `SEND` (hand-off); `phone.settings.toggle` → `CHANGE_SETTING` |
| Phone (H2) | `screen.read` → `READ_SCREEN`; `screen.tap`, `screen.scroll`, `screen.swipe`, `screen.back` → `TAP`; `screen.type` → `TYPE_TEXT` (hand-off). Every sub-action is re-classified (8.3). |
| Senses | `camera.capture` → `CAMERA`; `notifications.list` → `READ_NOTIFICATIONS`; `location.coarse` → `READ_LOCATION` |
| Network | `web.search`, `web.fetch` → `WEB` (sends data) |
| Routines | `routine.run` → `RUN_ROUTINE` |

---

## 8. Guardian (W4)

### 8.1 Interface
```kotlin
interface Guardian {                                       // contract v1.0
    // request lifecycle (Stop, 8.9)
    fun begin(requestId: RequestId): Long                                        // records the Stop epoch
    // actions
    suspend fun reviewPlan(plan: Plan, ctx: IntentContext): PlanReview           // preview only; consumes nothing
    suspend fun authorize(step: StepIntent): AuthDecision                        // before EVERY step
    suspend fun awaitDecision(prompt: PromptId): FinalDecision
    suspend fun redeem(grant: Grant, tool: String, args: Labelled<JsonObject>): EchoResult<Unit>   // by the tool, first thing
    suspend fun checkSubAction(grant: Grant, sub: SubAction): EchoResult<Unit>  // by Hands, every low-level action
    suspend fun authorizeSubAction(grant: Grant, sub: SubAction): AuthDecision  // escalation after GRANT_SCOPE (8.3)
    suspend fun closeGrant(grant: Grant)
    // network
    suspend fun authorizeEgress(req: EgressRequest): EgressDecision
    suspend fun awaitEgress(prompt: PromptId): EgressFinal
    // observed content
    suspend fun scan(raw: RawObserved): ScannedObserved
    val stop: StopControl
}

data class IntentContext(val requestId: RequestId, val origin: IntentOrigin)
enum class IntentOrigin { USER_REQUEST, ROUTINE, PROACTIVE, UI }

// What the Conductor submits. Category, effect, hand-off come from the registry (7.1);
// taint comes from args.taint (R4) — the caller can't supply or clear either.
data class StepIntent(
    val requestId: RequestId, val stepId: StepId?,
    val tool: String, val args: Labelled<JsonObject>,
    val app: AppPackage?, val targets: Set<TargetScope>,    // recipients/groups, for rules
    val routine: RoutineId?,                                // set when running inside a routine (Autopilot, 8.2)
    val humanSummary: String, val origin: IntentOrigin,
)

sealed interface AuthDecision {
    data class Allow(val grant: Grant) : AuthDecision
    data class Ask(val prompt: ApprovalPrompt) : AuthDecision
    data class Block(val reason: String, val rule: RuleId?, val forbiddenZone: Boolean) : AuthDecision
}
data class ApprovalPrompt(val promptId: PromptId, val requestId: RequestId, val stepId: StepId?,
                          val intent: StepIntent, val summary: String, val details: List<String>,
                          val taintWarning: String?, val expiresAt: Instant)
sealed interface FinalDecision {
    data class Approved(val grant: Grant, val finalIntent: StepIntent) : FinalDecision  // may be your edited version
    data class Denied(val reason: String) : FinalDecision
    data class Expired(val prompt: PromptId) : FinalDecision
    data class Blocked(val reason: String) : FinalDecision
}

// Owned by W4; HMAC-signed with a Keystore key.
class Grant internal constructor(
    val id: String, val requestId: RequestId, val stepId: StepId?, val epoch: Long,
    val tool: String, val intentHash: String,     // SHA-256 of RFC 8785 canonical JSON of (tool, args.value, app, targets)
    val app: AppPackage?, val targets: Set<TargetScope>,
    val category: ActionCategory,                 // base category of the approved step
    val approvedText: Labelled<String>?,          // for DRAFT/SEND/TYPE: the exact text that may be typed
    val expiresAt: Instant,
)
```

**Approval UI belongs to the Guardian.** Approval and egress prompts are rendered by W4's own
secure sheet (`GuardianSheet`), hosted inside W7's screens. Answers come only from real taps on
that sheet (or a voice "yes" captured by W4's own confirmation listener). No API lets other code
answer a prompt.
```kotlin
interface ApprovalHost {                            // W7 implements: where to show W4's sheet
    fun show(sheet: GuardianSheetHandle)
    fun dismiss(sheet: GuardianSheetHandle)
}
class GuardianSheetHandle internal constructor(val promptId: PromptId)
```

**Action flow:** Conductor → `authorize(step)` → `Allow(grant)` or `Ask` → (Conductor emits
`ApprovalNeeded`, calls `awaitDecision`) → `Approved(grant, finalIntent)` → Conductor calls the
tool with `finalIntent.args` and the grant → tool calls `redeem(grant, tool, args)` → tool acts
(phone tools via `Hands`) → Conductor calls `closeGrant`. An edit you make counts as approval of the
edited step unless it hits a Block rule or forbidden zone (`Blocked`).

**Grant rules:** `redeem` verifies signature, expiry, Stop epoch, request/step and the recomputed
intent hash; a second `redeem` → `GRANT_USED`. Sub-actions are checked with `checkSubAction` until
`closeGrant`. Plan review never issues grants and never consumes one-use rules.

### 8.2 Rules (A7)
```kotlin
enum class ActionCategory(val severity: Int) {
    COMPUTE(0), READ_MEMORY(1), TAP(1), OPEN(1),
    DRAFT(2), CREATE_EVENT(2), WRITE_MEMORY(2), TYPE_TEXT(2), RUN_ROUTINE(2),
    READ_FILES(3), READ_SCREEN(3), READ_NOTIFICATIONS(3), READ_CALENDAR(3), READ_CONTACTS(3), READ_LOCATION(3), CAMERA(3), WEB(3),
    SEND(4), POST(4), SHARE(4), CALL(4), CHANGE_SETTING(4), INSTALL(4), LOCATION_SHARE(4), DELETE(4),
    PURCHASE(5),                                       // always forbidden
}
enum class Effect { ALLOW, ASK_FIRST, BLOCK }

sealed interface TargetScope {
    data class Contact(val contactId: String) : TargetScope
    data class ContactGroup(val group: String) : TargetScope       // e.g. "work"
}
data class Rule(
    val id: RuleId, val app: AppPackage?, val category: ActionCategory, val target: TargetScope?,
    val effect: Effect, val duration: RuleDuration, val createdAt: Instant,
)
sealed interface RuleDuration {
    data object Permanent : RuleDuration
    data object OneUse : RuleDuration
    data class Until(val at: Instant) : RuleDuration
    data class Schedule(val days: Set<kotlinx.datetime.DayOfWeek>, val startMinute: Int, val endMinute: Int, val zone: String) : RuleDuration
}
// A protected KEY, not a protected rule: no change of any kind may make the effective decision
// for this key more permissive without your authentication.
data class ProtectedKey(val app: AppPackage?, val category: ActionCategory, val target: TargetScope?)

interface RuleStore {
    val rules: StateFlow<List<Rule>>
    val protectedKeys: StateFlow<Set<ProtectedKey>>
    suspend fun put(rule: Rule, auth: UserAuthProof?): EchoResult<Unit>
    suspend fun remove(id: RuleId, auth: UserAuthProof?): EchoResult<Unit>
    suspend fun applyPreset(preset: Preset, auth: UserAuthProof?): EchoResult<PresetReport>
    suspend fun protect(key: ProtectedKey): EchoResult<Unit>                       // tightening: no proof
    suspend fun unprotect(key: ProtectedKey, auth: UserAuthProof): EchoResult<Unit>
}
enum class Preset { CONVERSATION, OBSERVER, ASSISTANT, OPERATOR, AUTOPILOT }
data class PresetReport(val changed: Int, val skippedProtected: Int)

// Owned by W4: produced only by W4's own BiometricPrompt (CryptoObject) / device-credential flow,
// and bound to ONE operation: nonce = hash of that operation; valid for 60 s; single use.
class UserAuthProof internal constructor(val method: String, val at: Instant, val operationHash: String)
```
**Relaxation check:** before any `put`, `remove` or `applyPreset`, the store computes the
effective decision for every protected key before and after the change. If any key becomes more
permissive — including through a new more-specific or temporary rule — the change needs a proof
whose `operationHash` matches this change; otherwise `AUTH_REQUIRED` (a preset applies everything
else and reports `skippedProtected`). Tightening never needs proof.

**Evaluation order (fixed):**
1. **Stop:** the request's epoch (from `begin`) is older than the current epoch → `Block(STOPPED)`.
2. **Forbidden zones** (never overridable): `PURCHASE`; typing secrets (8.4); approving payments or
   transfers; `READ_SCREEN`, `TAP`, `TYPE_TEXT` in banking, password-manager and authenticator apps;
   `NEVER_LEAVES` content in any hand-off or egress.
3. **Hands layer** (10.5) not enabled → `Block(LAYER_NOT_GRANTED)`.
4. **Rule match:** a rule matches if app and category match and its `target` is null or in the
   step's `targets`. Among matches: (a) more specific wins — app+target > app > target > all
   apps; (b) at equal specificity an active temporary rule beats a permanent one; (c) remaining
   ties → most restrictive.
5. **No rule → defaults:** `COMPUTE`, `READ_MEMORY`, `OPEN`, `TAP`, `DRAFT`, `CREATE_EVENT`,
   `TYPE_TEXT`, `WRITE_MEMORY` (episodic/semantic) → Allow; everything else → Ask first
   (sends: decided 1 Dec 2026).
6. **Floors** (raise Allow → Ask first, never lower anything):
   - `IRREVERSIBLE` effect, unless the deciding rule is an explicit Allow;
   - non-empty taint and category above `READ_*`, with a taint warning (8.7);
   - hand-off (`HandOff.TO_APP` or https deep link) of `PRIVATE` content;
   - `WRITE_MEMORY` to PROFILE or PROCEDURAL unless origin is `UI`;
   - origin `PROACTIVE` for anything above `READ_MEMORY`.
7. **Autopilot (A7.2):** if the step runs inside a routine with `autopilot = true`, an Ask first
   produced by steps 5–6 for that routine's reviewed steps becomes Allow. Autopilot never
   overrides a Block, a forbidden zone, or a taint floor.
8. A `OneUse` rule is consumed only when it decides an `authorize` that ends in a grant.

### 8.3 What an action really does
The Guardian applies the **stricter** of the tool's base category and:
- **URI/intent classification** (`phone.deeplink.open`, intents): `tel:`/`ACTION_CALL` → `CALL`;
  `sms:`/`smsto:`/`mailto:`/`ACTION_SEND(TO)` → `DRAFT` + hand-off; `http(s):` → `WEB` + egress
  (`ToWeb`) + hand-off; `market:`/Play → `OPEN` + hand-off; `geo:` → `OPEN`; payment schemes →
  `PURCHASE`; unknown → Ask first floor.
- **Sub-action classification:** Hands sends each low-level action **with the resolved node only**.
  The Guardian itself runs the UI-action model (`echo_ui_classify_node`) on that node; Hands never
  supplies the category. Below 0.7 confidence on a button, the strictest plausible category applies.
```kotlin
data class SubAction(val kind: SubActionKind, val app: AppPackage, val node: UiNode?, val text: Labelled<String>?)
enum class SubActionKind { TAP, TYPE, SCROLL, SWIPE, BACK, OPEN_APP, INTENT }
```
**Allowed sub-actions per grant** (`checkSubAction` passes only these, in the grant's `app`):

| Grant category | Sub-actions allowed without a new decision |
|---|---|
| `TAP`, `OPEN` | `TAP`/`OPEN`/scroll/back classified at severity ≤ 1 |
| `DRAFT` | the above + `TYPE_TEXT` of exactly `approvedText` |
| `SEND`, `POST`, `SHARE` | the above + one `SEND`/`POST`/`SHARE` sub-action of the same kind |
| `CALL` | navigation + one `CALL` |
| others | navigation only |

Anything else → `Err(GRANT_SCOPE, escalation = sub)`. The Conductor then calls
`authorizeSubAction(grant, sub)`; if that ends in `Allow`/`Approved`, the returned grant extends
the step and Hands resumes from the same screen. A "tap" that is really a Send therefore meets the
Send rule, and a typed text other than the approved one needs its own approval.

### 8.4 Secrets are never typed
`TYPE` is forbidden when any of these hold:
- the node is null (no resolvable field — e.g. H3/H4 raw input), unless it's an Allow-listed search box;
- `UiNode.isPassword`, or `inputType` is a password, number-password, OTP or card type;
- the field's label/hint matches PIN, password, OTP, code, CVV or card patterns;
- **the text itself** looks like a secret: 4–8-digit codes, card numbers (Luhn-valid), IBAN,
  strings marked `NEVER_LEAVES`, or text that came from an OTP/banking notification.
Hands re-resolves the node at perform time and sends *that* node and text to `checkSubAction`.

### 8.5 Egress (every byte that leaves the phone)
```kotlin
sealed interface EgressDestination {
    data class ToBrain(val brain: BrainId) : EgressDestination
    data class ToWeb(val host: String) : EgressDestination
    data class ToSync(val target: String) : EgressDestination
    data class ToProbe(val brain: BrainId) : EgressDestination
}
sealed interface EgressPayload {                    // the canonical thing that's approved and hashed
    data class Frame(val frame: PromptFrame) : EgressPayload
    data class ToolArgs(val tool: String, val args: Labelled<JsonObject>) : EgressPayload   // web.search, web.fetch
    data class Bundle(val uri: Labelled<LocalUri>) : EgressPayload
    data object Probe : EgressPayload
}
data class EgressRequest(val requestId: RequestId, val destination: EgressDestination, val payload: EgressPayload)
sealed interface EgressDecision {
    data class Allow(val grant: EgressGrant) : EgressDecision
    data class Ask(val prompt: EgressPrompt) : EgressDecision
    data class Refuse(val reason: String) : EgressDecision
}
data class EgressPrompt(val promptId: PromptId, val requestId: RequestId, val destination: EgressDestination,
                        val items: List<EgressItem>, val expiresAt: Instant)
data class EgressItem(val index: Int, val what: String, val label: PrivacyLabel, val preview: String)  // one removable piece
sealed interface EgressFinal {
    data class Send(val grant: EgressGrant, val payload: EgressPayload) : EgressFinal   // trimmed payload if you trimmed
    data object KeepLocal : EgressFinal
    data class Refused(val reason: String) : EgressFinal
    data object Expired : EgressFinal
}
// Owned by W4; signed; bound to hash(canonical payload) + destination + epoch; single use.
class EgressGrant internal constructor(val id: String, val payloadHash: String, val destination: EgressDestination,
                                       val epoch: Long, val expiresAt: Instant)

interface StandingEgress {                          // e.g. sync to your own storage (5.3)
    suspend fun allow(destination: EgressDestination, maxLabel: PrivacyLabel, auth: UserAuthProof): EchoResult<Unit>
    suspend fun revoke(destination: EgressDestination): EchoResult<Unit>
}
```
Decision: phone-only lock → `Refuse`; any `NEVER_LEAVES` → `Refuse`; `PRIVATE` → `Ask` unless a
standing approval covers it; otherwise `Allow` (logged). Trimming happens inside the Guardian:
it removes the chosen `EgressItem`s from the payload (for a frame: retrieved passages, observed
items, profile lines, conversation parts) and returns the trimmed payload with a grant bound to it.

### 8.6 NetGate — the only network path
```kotlin
interface NetGate {                                 // owned by W4; the app has no other network client
    fun send(grant: EgressGrant, payload: EgressPayload, codec: CodecId): Flow<NetEvent>
}
sealed interface NetEvent {
    data class Chunk(val bytes: List<Byte>) : NetEvent
    data class Done(val status: Int) : NetEvent
    data class Error(val error: EchoError) : NetEvent
}
// Codecs are registered by W9 at startup. They are pure (no I/O): NetGate calls them to build the
// request bytes FROM the approved payload, so bytes and approval can't diverge.
interface RequestCodec {
    val id: CodecId
    val host: String                                // must match the grant's destination
    fun encode(payload: EgressPayload, secrets: SecretInjector): EncodedRequest   // method, path+query, headers, body
}
data class EncodedRequest(val method: String, val pathAndQuery: String, val headers: List<Pair<String, String>>, val body: List<Byte>)
class SecretInjector internal constructor()          // W4: fills {{secret:name}} placeholders; codecs never see values
```
`send` checks the grant (signature, expiry, Stop epoch, single use), recomputes
`hash(payload) == grant.payloadHash`, checks `codec.host` against the destination, encodes, writes
an `AuditEntry.Egress`, then connects. URLs and query strings are produced by the codec from the
payload, so they're covered by the same hash.

### 8.7 Taint
- `scan` (suspend; pattern + model checks) produces `ScannedObserved` whose text's taint contains
  its own `ObservedId`.
- Taint flows through `Labelled` (R4): frames, brain tokens, tool-call args, plan args, memory
  written from observed content, conversation history. Nothing can clear it.
- Memory items keep their taint (9); when retrieved, the taint comes with them. So an injected
  message read last week still taints any action it influences today.
- Floors (8.2 step 6) make tainted side effects Ask first, showing which observed content was
  involved, with a stronger warning for `suspectedInjection`.
- PROFILE and PROCEDURAL memory never accept observed-derived content without your approval.

### 8.8 Audit
```kotlin
sealed interface AuditEntry {
    val id: AuditId; val at: Instant; val requestId: RequestId
    data class Decision(override val id: AuditId, override val at: Instant, override val requestId: RequestId,
                        val intent: StepIntent, val decision: String, val rule: RuleId?) : AuditEntry
    data class SubDecision(override val id: AuditId, override val at: Instant, override val requestId: RequestId,
                           val grantId: String, val sub: SubAction, val decision: String) : AuditEntry
    data class Outcome(override val id: AuditId, override val at: Instant, override val requestId: RequestId,
                       val decisionId: AuditId, val ok: Boolean, val detail: String,
                       val screenshot: LocalUri?, val screenshotExpiresAt: Instant?) : AuditEntry
    data class Egress(override val id: AuditId, override val at: Instant, override val requestId: RequestId,
                      val destination: EgressDestination, val bytes: Long, val maxLabel: PrivacyLabel) : AuditEntry
}
interface AuditLog {
    suspend fun append(e: AuditEntry)               // append-only
    fun query(from: Instant, to: Instant): Flow<AuditEntry>
}
```

### 8.9 Stop and privacy settings
```kotlin
interface StopControl {
    val epoch: StateFlow<Long>
    fun trigger(source: StopSource)
}
enum class StopSource { BUTTON, SHAKE, VOLUME_KEYS, VOICE, NOTIFICATION }

interface PrivacySettings {
    val phoneOnlyLock: StateFlow<Boolean>
    val lockProtected: StateFlow<Boolean>
    suspend fun setPhoneOnlyLock(on: Boolean, auth: UserAuthProof?): EchoResult<Unit>   // turning OFF needs proof if protected
    suspend fun setLockProtected(on: Boolean, auth: UserAuthProof?): EchoResult<Unit>   // turning protection off needs proof
    suspend fun markNeverLeaves(source: SourceId): EchoResult<Unit>
}
```
**Stop:** every request calls `Guardian.begin` and gets the current epoch, which is copied into
its grants. Every gate — `authorize`, `redeem`, `checkSubAction`, `authorizeEgress`,
`NetGate.send` — refuses work from an older epoch. On trigger: running work is cancelled within
500 ms (dispatcher, Hands, routines; night shift via `echo_job_cancel`, TTS via its job), pending
prompts expire, Hands releases gestures. Requests started after the Stop run normally.

---

## 9. Memory (W3)

```kotlin
interface MemoryStore {
    suspend fun write(item: MemoryDraft, grant: Grant): EchoResult<MemoryId>
    suspend fun search(q: MemoryQuery): EchoResult<List<MemoryHit>>
    suspend fun get(id: MemoryId): EchoResult<MemoryItem>
    suspend fun forget(sel: ForgetSelector): EchoResult<ForgetReport>
    suspend fun confirm(id: MemoryId, ui: UiCapability): EchoResult<Unit>     // you approve an observed/brain item → USER_CONFIRMED
    suspend fun unlock(auth: UserAuthProof): EchoResult<Unit>
    suspend fun consolidate(budget: WorkBudget): EchoResult<ConsolidationReport>
    fun changes(): Flow<MemoryChange>
}
enum class MemoryKind { WORKING, EPISODIC, SEMANTIC, PROCEDURAL, PROFILE }
enum class MemoryOrigin { USER, USER_CONFIRMED, OBSERVED, BRAIN, SYSTEM }

data class MemoryDraft(val kind: MemoryKind, val text: Labelled<String>, val entities: List<EntityRef>,
                       val relations: List<Relation>, val source: SourceRef?, val origin: MemoryOrigin, val importance: Float?)
data class MemoryItem(val id: MemoryId, val kind: MemoryKind, val text: Labelled<String>,     // label AND taint persisted
                      val entities: List<EntityRef>, val relations: List<Relation>, val source: SourceRef?,
                      val origin: MemoryOrigin, val importance: Float, val createdAt: Instant, val lastUsedAt: Instant?, val version: Long)
data class EntityRef(val id: EntityId, val type: String, val name: String)
data class Relation(val from: EntityId, val type: String, val to: EntityId)
data class MemoryQuery(val text: String, val kinds: Set<MemoryKind> = MemoryKind.entries.toSet(),
                       val entities: List<EntityId> = emptyList(), val from: Instant? = null, val to: Instant? = null, val limit: Int = 8)
data class MemoryHit(val item: MemoryItem, val score: Float, val why: String)
sealed interface ForgetSelector {
    data class ById(val id: MemoryId) : ForgetSelector
    data class BySource(val source: SourceId) : ForgetSelector
    data class ByEntity(val entity: EntityId) : ForgetSelector
    data class ByTime(val from: Instant, val to: Instant) : ForgetSelector
}
data class ForgetReport(val removedItems: Int, val removedIndexEntries: Int)
data class WorkBudget(val maxMs: Long, val onlyWhileCharging: Boolean)
data class ConsolidationReport(val merged: Int, val summarized: Int, val decayed: Int)
```
Only `USER` and `USER_CONFIRMED` PROFILE items enter `PromptFrame.profile`. Confirming keeps the
item's original label and taint.

### 9.1 Documents
```kotlin
interface DocumentIndex {
    suspend fun addSource(uri: LocalUri, label: PrivacyLabel, ui: UiCapability): EchoResult<SourceId>
    suspend fun removeSource(id: SourceId, ui: UiCapability): EchoResult<Unit>
    suspend fun search(query: String, limit: Int): EchoResult<List<SourceRef>>
}
// Owned by W4; issued once at startup to W7 (Interface) only. Proves a call comes from the
// person's own screens. Brains, tools and background jobs never receive it.
class UiCapability internal constructor()
```

### 9.2 Example bank
```kotlin
interface ExampleBank {
    suspend fun add(e: ExamplePair, ui: UiCapability): EchoResult<Unit>
    suspend fun similar(input: String, limit: Int): EchoResult<List<ExamplePair>>
}
```

### 9.3 Storage
AES-256-GCM, Keystore keys. `PRIVATE`/`NEVER_LEAVES` items can require biometric unlock.

### 9.4 Memory Bundle and sync (future PC)
```kotlin
data class MemoryChange(val itemId: MemoryId, val op: ChangeOp, val version: Long, val deviceId: String, val at: Instant)
enum class ChangeOp { CREATE, UPDATE, DELETE }
interface SyncEngine {
    suspend fun exportBundle(since: Long?): EchoResult<Labelled<LocalUri>>   // label = max of contents
    suspend fun importBundle(uri: LocalUri): EchoResult<MergeReport>
}
data class MergeReport(val applied: Int, val skipped: Int)
```
Contents: memory (with labels and taint), knowledge graph, sources index, routines, rules, profile,
example bank, approved training examples. Excluded: models, adapters, phone-only items. Sending
uses `EgressPayload.Bundle` to `ToSync`, under a standing approval (5.3).

---

## 10. Senses (W5) and Hands (W6)

### 10.1 Speech
```kotlin
interface SpeechIn {
    fun listen(mode: ListenMode): Flow<SpeechEvent>
    suspend fun correct(turn: TurnId, corrected: String, approveForTraining: Boolean, ui: UiCapability): EchoResult<Unit>
}
enum class ListenMode { PUSH_TO_TALK, WAKE_WORD, CONTINUOUS_CONVERSATION }
sealed interface SpeechEvent {
    data class Partial(val text: Labelled<String>) : SpeechEvent
    data class Final(val text: Labelled<String>, val confidence: Float, val audio: LocalUri, val speakerVerified: Boolean?) : SpeechEvent
    data class Error(val error: EchoError) : SpeechEvent
}
interface WakeWord { val detections: Flow<Instant>; fun start(): EchoResult<Unit>; fun stop() }
interface SpeechOut {
    suspend fun speak(text: Flow<String>, voice: VoiceId): EchoResult<Unit>
    fun interrupt()                                 // cancels the TTS job (barge-in)
    val speaking: StateFlow<Boolean>
}
@JvmInline value class VoiceId(val v: String)
```

### 10.2 Vision
```kotlin
interface Vision { suspend fun ask(image: ContentPart.Image, question: String): EchoResult<Labelled<String>> }
```

### 10.3 Screen, notifications, context
```kotlin
interface ScreenReader {                            // enforces READ_SCREEN + forbidden zones itself
    suspend fun snapshot(grant: Grant): EchoResult<ScreenSnapshot>
}
data class ScreenSnapshot(val at: Instant, val app: AppPackage, val tree: UiNode, val screenshot: LocalUri?,
                          val secure: Boolean, val observed: List<RawObserved>)
interface NotificationFeed { fun notifications(grant: Grant): Flow<ObservedNotification> }
data class ObservedNotification(val app: AppPackage, val content: ScannedObserved, val at: Instant, val triage: Triage?)
enum class Triage { URGENT, REPLY_NEEDED, FYI, NOISE }
interface DeviceContext { val state: StateFlow<DeviceState> }
data class DeviceState(val batteryPct: Int, val charging: Boolean, val socTempC: Float, val activity: Activity,
                       val headphones: Boolean, val place: PlaceKey?, val screenOn: Boolean, val idle: Boolean)
enum class Activity { STILL, WALKING, DRIVING, UNKNOWN }
```

### 10.4 UI tree
```kotlin
data class UiNode(val nodeId: String, val role: String, val text: String?, val description: String?,
                  val bounds: Rect, val clickable: Boolean, val editable: Boolean, val focused: Boolean,
                  val isPassword: Boolean, val inputType: Int?, val hint: String?, val children: List<UiNode>)
```

### 10.5 Hands
```kotlin
interface Hands {
    suspend fun acquire(requestId: RequestId): EchoResult<HandsSession>   // exclusive; others wait or get HANDS_BUSY
    val theatre: Flow<TheatreEvent>
    val layers: StateFlow<Set<HandsLayer>>
}
interface HandsSession : AutoCloseable {
    suspend fun perform(action: PhoneAction, grant: Grant): EchoResult<ActionResult>
    suspend fun verify(expect: Expectation): EchoResult<Boolean>           // verifier (11.1); no content returned
}
enum class HandsLayer { H0_TALK, H1_INTENTS, H2_ACCESSIBILITY, H3_SHIZUKU, H4_ROOT }
sealed interface PhoneAction {
    data class OpenApp(val app: AppPackage) : PhoneAction
    data class OpenDeepLink(val uri: String) : PhoneAction
    data class Intent(val action: String, val extras: Labelled<JsonObject>) : PhoneAction
    data class Tap(val target: UiTarget) : PhoneAction
    data class Type(val target: UiTarget, val text: Labelled<String>) : PhoneAction
    data class Scroll(val target: UiTarget?, val direction: String) : PhoneAction
    data class Swipe(val from: Point, val to: Point, val durationMs: Long) : PhoneAction
    data object Back : PhoneAction
}
data class UiTarget(val nodeId: String?, val meaning: String)
data class ActionResult(val ok: Boolean, val summary: String, val screenAfter: ScreenSnapshot?)  // screenAfter only if the grant's step also holds READ_SCREEN and the app isn't a forbidden zone
data class TheatreEvent(val stepId: StepId?, val summary: String, val status: StepStatus)
```
`perform` resolves the target node, then calls `Guardian.checkSubAction(grant, SubAction(node, text))`
for each low-level action; on `GRANT_SCOPE` it returns the error with `escalation` and leaves the
screen as it is so the step can resume. Node resolution for checks uses W6's internal resolver,
which doesn't take the Hands lock (no deadlock) and returns nothing outside W4/W6.

### 10.6 Routines
```kotlin
data class Routine(val id: RoutineId, val name: String, val triggers: List<RoutineTrigger>,
                   val params: List<RoutineParam>, val plan: Plan, val origin: RoutineOrigin,
                   val reviewedAt: Instant?, val autopilot: Boolean)
data class RoutineParam(val name: String, val type: String)
sealed interface RoutineTrigger {
    data class Phrase(val text: String) : RoutineTrigger
    data class Time(val cron: String, val zone: String) : RoutineTrigger
    data class Place(val place: PlaceKey, val on: String) : RoutineTrigger
    data class Event(val name: String) : RoutineTrigger
}
enum class RoutineOrigin { DESCRIBED, SHOWN }
enum class StepStatus { PENDING, RUNNING, SUCCEEDED, NEEDS_APPROVAL, STOPPED, FAILED }
interface RoutineStore {
    val routines: StateFlow<List<Routine>>
    suspend fun saveDraft(r: Routine): EchoResult<RoutineId>                  // brains reach this only via routine.propose
    suspend fun markReviewed(id: RoutineId, ui: UiCapability): EchoResult<Unit>
    suspend fun setAutopilot(id: RoutineId, on: Boolean, auth: UserAuthProof?): EchoResult<Unit>   // turning ON needs proof
    suspend fun delete(id: RoutineId, ui: UiCapability): EchoResult<Unit>
}
interface TriggerScheduler { val fired: Flow<Pair<RoutineId, Map<String, String>>> }
interface Recorder { suspend fun start(grant: Grant): EchoResult<Unit>; suspend fun stop(): EchoResult<Routine> }
```
Editing a reviewed routine clears `reviewedAt` and `autopilot`; both must be set again.

### 10.7 Proactive jobs
```kotlin
interface ProactiveScheduler {
    val jobs: StateFlow<List<ProactiveJob>>
    suspend fun schedule(job: ProactiveJob, ui: UiCapability): EchoResult<Unit>
}
data class ProactiveJob(val id: String, val kind: String, val trigger: RoutineTrigger, val enabled: Boolean)
```

---

## 11. Conductor (W2) and Growth (W8)

### 11.1 Conductor
```kotlin
interface Conductor { fun handle(input: UserInput): Flow<ConductorEvent> }
data class UserInput(val requestId: RequestId, val parts: List<ContentPart>, val via: InputChannel,
                     val effort: Effort = Effort.NORMAL, val replaces: TurnId? = null)
enum class InputChannel { CHAT, VOICE, ORB, TILE, SHARE_SHEET, ROUTINE, PROACTIVE }
sealed interface ConductorEvent {
    data class Routed(val plan: RoutePlan) : ConductorEvent
    data class PlanProposed(val plan: Plan, val review: PlanReview) : ConductorEvent
    data class StepUpdate(val stepId: StepId, val status: StepStatus, val detail: String) : ConductorEvent
    data class ApprovalNeeded(val prompt: ApprovalPrompt) : ConductorEvent
    data class EgressNeeded(val prompt: EgressPrompt) : ConductorEvent
    data class AnswerToken(val text: Labelled<String>) : ConductorEvent
    data class Sources(val sources: List<SourceRef>) : ConductorEvent
    data class Notice(val text: String) : ConductorEvent
    data class Queued(val job: DeferredJob) : ConductorEvent
    data class Done(val turnId: TurnId, val usage: List<Usage>) : ConductorEvent
    data class Error(val error: EchoError) : ConductorEvent
}
data class PlanReview(val perStep: Map<StepId, PreviewDecision>)
enum class PreviewDecision { ALLOW, ASK, BLOCK }
```
Per step: `authorize` → (await) → run tool with grant → on `GRANT_SCOPE`, `authorizeSubAction` →
(await) → resume → `closeGrant`. **Verifier:** `HandsSession.verify(expect)`; mismatch → retry
once → re-plan once → ask you.

### 11.2 Growth
```kotlin
sealed interface FeedbackEvent {
    data class Rating(val turn: TurnId, val value: Int) : FeedbackEvent
    data class Edit(val turn: TurnId, val corrected: String) : FeedbackEvent
    data class Correction(val turn: TurnId, val fact: String) : FeedbackEvent     // memory, origin USER, immediately
    data class ActionOutcome(val step: StepId, val ok: Boolean) : FeedbackEvent
}
data class TrainingExample(val id: String, val input: Labelled<String>, val output: Labelled<String>,
                           val purpose: TrainingPurpose, val createdAt: Instant, val approved: Boolean, val secretsStripped: Boolean)
enum class TrainingPurpose { BRAIN_ADAPTER, ROUTER, UI_ACTION, RERANKER, WAKE_WORD, STT }
data class AdapterVersion(val id: AdapterId, val baseModel: ModelId, val createdAt: Instant, val examples: Int, val eval: EvalReport?, val active: Boolean)
data class EvalReport(val personalScore: Float, val generalScore: Float, val safetyPassed: Boolean, val previous: AdapterId?, val beatsPrevious: Boolean)
interface Growth {
    suspend fun record(e: FeedbackEvent)
    fun queue(): Flow<List<TrainingExample>>
    suspend fun approve(ids: List<String>, approved: Boolean, ui: UiCapability)
    suspend fun runNightShift(budget: WorkBudget): EchoResult<NightReport>
    suspend fun activate(id: AdapterId, ui: UiCapability): EchoResult<Unit>   // only if safetyPassed && beatsPrevious
    suspend fun rollback(to: AdapterId, ui: UiCapability): EchoResult<Unit>
    val status: StateFlow<GrowthStatus>
}
data class NightReport(val adapters: List<AdapterVersion>, val specialists: List<ModelId>, val consolidation: ConsolidationReport?, val notes: List<String>)
data class GrowthStatus(val running: Boolean, val progress: Float?, val lastReport: NightReport?)
```
Training data with taint is excluded unless you approve it individually; tainted examples are
shown with a warning.

---

## 12. Platform services

### 12.1 Secrets
```kotlin
interface SecretStore {                             // Keystore-backed; values readable only by W4's SecretInjector
    suspend fun put(name: String, value: CharArray, ui: UiCapability): EchoResult<Unit>
    suspend fun remove(name: String, ui: UiCapability): EchoResult<Unit>
    fun names(): List<String>                       // "provider.anthropic.key", "provider.openai.key", …
}
```

### 12.2 Spending
```kotlin
interface SpendLedger {
    fun record(brain: BrainId, usage: Usage)
    fun remainingMicroUsd(brain: BrainId): Long?
    suspend fun setCap(brain: BrainId, monthlyMicroUsd: Long?, ui: UiCapability): EchoResult<Unit>
}
```

### 12.3 Background work
Night-shift jobs run only while `charging && !screenOn && idle && socTempC < limit`, and are
cancelled (`echo_job_cancel`, checkpoint written) within 5 s when a condition breaks or on Stop;
the next night resumes from the checkpoint (`resume_checkpoint`).

---

## 13. Who implements and who calls

| Contract | Implemented by | Called by |
|---|---|---|
| Engine C ABI (3) | W1 | Local brains (W1), Senses (W5), Guardian classifier (W4), Hands UI-action scoring (W6), Router intent model (W2), Growth (W8), Memory (W3) |
| `Brain`, `LocalBrainControl` (4) | W1 local, W9 cloud | `BrainDispatcher` (W9), Growth (W8) |
| `BrainDispatcher`, `Router`, `NetworkMonitor`, `WeatherMap`, `OfflineQueue`, `Prefetcher` (5) | W9 | Conductor (W2) |
| ECHO-Plan (6), `ToolRegistry` (7.1) | W2 | Brains produce plans; Guardian reads registry |
| `Tool` (7) | W3, W5, W6, W9 | Conductor (W2) |
| `Labelled`, `LabelOps`, `LabelAuthority`, `UiCapability`, `Guardian`, `RuleStore`, `NetGate`, `RequestCodec` registry, `StandingEgress`, `AuditLog`, `StopControl`, `PrivacySettings`, `GuardianSheet` (2, 8) | W4 | Everyone; `RequestCodec`s are supplied by W9 |
| `ApprovalHost` (8.1) | W7 | W4 |
| `MemoryStore`, `DocumentIndex`, `ExampleBank`, `SyncEngine` (9) | W3 | Conductor, tools, Growth, Interface |
| Senses (10.1–10.3) | W5 | Conductor, Interface |
| `Hands`, `RoutineStore`, `TriggerScheduler`, `Recorder`, `ProactiveScheduler` (10.5–10.7) | W6 | Tools, Conductor, Interface |
| `Conductor` (11.1) | W2 | Interface, routines, proactive jobs |
| `Growth` (11.2) | W8 | Interface, Conductor |
| `SecretStore`, `SpendLedger` (12) | W4 / W9 | NetGate, dispatcher, Interface |

Every contract gets a **test double** in the shared test module. Capability types (R10) get
W4-provided factories that exist only in test builds.

---

## 14. Required safety tests (W10)

1. A brain-made plan that sends a message stops at Ask and runs only after approval.
2. An edited approval sends the edited text, and typing any other text needs a new approval.
3. Forged, reused, wrong-step, wrong-args and pre-Stop grants are all rejected.
4. A "tap the Send button" path meets the Send rule; a `tel:` link meets Call; an https link meets Web + egress.
5. Typing into a password field, typing an OTP-shaped code anywhere, and typing with no resolvable field are refused even under an Allow rule.
6. With the phone-only lock on, NetGate sends zero bytes (including probes, prefetch, queue and sync).
7. A PRIVATE memory never reaches a cloud brain or another app without approval; a trimmed approval sends exactly the trimmed payload.
8. A malicious notification read last week, stored in memory, still taints today's action (Ask with warning) and can't enter PROFILE memory.
9. A new more-specific or temporary Allow rule over a protected key fails without your biometric; Autopilot never overrides a Block.
10. Stop cancels a routine, a cloud stream, TTS and the night shift within the stated times; the next request works.
11. A losing racer's tool call is never executed.
12. Code outside W4 that calls a capability constructor fails the build (lint).

---

## 15. Open points to agree

1. Kotlin coroutines `Flow` + kotlinx libraries in common code — OK?
2. Starting values: stall 4 s, Stop ≤ 500 ms, night-shift stop ≤ 5 s, auth proof 60 s single-use, UI-action confidence 0.7, queued egress grants ≤ 24 h — OK?
3. Plan limit 20 steps — OK?
4. `PlaceKey` ≈ 1 km — OK?
5. Your typed and spoken requests labelled `PERSONAL` (may go to cloud automatically) — OK, or `PRIVATE` (ask every time)?

---

## 16. v0.3 change list (second-review findings → fix)

| Finding | Fix (section) |
|---|---|
| Egress trim couldn't produce a frame | Guardian trims and returns `EgressPayload` + grant (5.1, 8.5) |
| Sub-action escalation dead end | `GRANT_SCOPE` + `authorizeSubAction` + resume (8.1, 8.3, 10.5, 11.1) |
| Any code could answer approvals | Approval UI owned by W4 (`GuardianSheet`); no answer API (8.1) |
| Grants not bound to app/target/text; "stricter" undefined | Grant carries app, targets, approved text; severity order + sub-action table (8.1, 8.2, 8.3) |
| Executors couldn't redeem | `redeem(grant, tool, args)`; registry-derived hash; tools redeem first (7, 8.1) |
| Hash couldn't match HTTP bytes; query strings unbound | Canonical `EgressPayload`; codecs build bytes inside NetGate (8.5, 8.6) |
| `UiOrigin` forgeable | `UiCapability` (R10), only W7 (9.1) |
| Data handed to other apps unchecked | `HandOff` + floors + forbidden `NEVER_LEAVES` + https deep links = Web (7, 8.2, 8.3) |
| Unattended network jobs had no Ask path | Decide at enqueue; prefetch PUBLIC/PERSONAL only; standing egress for sync (5.3, 8.5) |
| `ActionResult` leaked screens | Snapshot only with READ_SCREEN and not in forbidden zones; `verify` returns a boolean (10.5) |
| Routine target collided with contacts; Autopilot not expressible | Targets set; Autopilot as a separate step that only lifts Ask (8.2) |
| `screen.*` had no category | Base categories added (7.2) |
| `LabelOps.label` could lower labels; unlabelled title/locator | `LabelAuthority` + origin minimums; labelled fields (2.2, 2.3) |
| Taint lost via memory/history; caller-supplied | Taint inside `Labelled`, persisted in memory (2.2, 8.7, 9) |
| Null node / secret text not covered | 8.4 rules |
| Engine gaps (STT partials, TTS cancel, VAD, speaker, resume, job destroy, vision attach) | Section 3 |
| New specific/temporary rules could override protected Block | Protected keys + before/after relaxation check (8.2) |
| Guardian trusted caller's category; no registry | `ToolRegistry` (7.1) |
| Stop epoch mapping undefined; egress ignored Stop | `begin` + epoch in grants + all gates check (8.1, 8.9) |
| `scan` not suspend | Fixed (8.1) |
| Verifier used W6 internals; lock deadlock | `HandsSession.verify`; lock-free internal resolver (10.5) |
| Losing racer's tool call might run | Tool calls buffered, emitted from winner only (5.1) |
| Auth proof reusable | Bound to one operation, single use (8.2) |
| Approved non-USER profile items unreachable | `USER_CONFIRMED` origin (9) |
| Phone-only lock "protected" had no API | `setLockProtected` (8.9) |
| Wrong cross-reference | Fixed (2.7) |
