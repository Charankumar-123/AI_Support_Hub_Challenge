# E-Desk Real-Time Voice Chat Pipeline — High-Level & Low-Level Architecture

This document explains the end-to-end **full-duplex real-time voice chat pipeline** in **E-Desk**, covering both **high-level system topology & sequence** and **low-level code-level execution flows** across the React frontend, API Gateway, Voice Streaming Service, AI RAG Policy Service, Core Platform Service, and external speech/LLM providers.

---

## 1. High-Level Architecture

### 1.1 System Component Topology

```mermaid
flowchart LR
    subgraph Clients["1. Customer Channels"]
        Browser["Browser Web Voice\n(React + AudioWorklet 16kHz PCM16)"]
        Phone["Phone Caller\n(Twilio / Exotel PSTN)"]
    end

    subgraph Edge["2. Edge Ingress & Discovery"]
        Gateway["api-gateway-service (:8080)\nZero-Trust Filter + 4MB WS Frame Limit"]
        Eureka["discovery-service (:8761)\nEureka Service Registry"]
    end

    subgraph Voice["3. Real-Time Media Plane"]
        VoiceSvc["voice-streaming-service (:8084)\nSpring WebFlux Reactive WebSockets"]
    end

    subgraph Speech["4. External Speech Providers"]
        DG_STT["Deepgram Live STT\nwss://api.deepgram.com/v1/listen\n(Nova-2 · 750ms endpointing)"]
        DG_TTS["Deepgram Aura-2 TTS\nhttps://api.deepgram.com/v1/speak\n(Sentence-level audio synthesis)"]
    end

    subgraph Intelligence["5. AI & Knowledge Plane"]
        AiSvc["ai-rag-policy-service (:8082)\nRAG + Guardrails + Tool Policy"]
        AiDB[("ai_knowledge_db\n(tenant_<key> schema)")]
        LLM["LLM Provider\nOllama (Primary) / OpenAI (Optional)"]
    end

    subgraph Core["6. Control Plane & System of Record"]
        CoreSvc["core-platform-service (:8081)\nConversations, Tickets, OTP & Billing"]
        CoreDB[("core_platform_db\n(public + tenant_<key> schemas)")]
    end

    Browser -->|"WSS /ws/voice/browser/{tenantKey}"| Gateway
    Phone -->|"HTTPS Webhook + WSS Media Stream"| Gateway
    Gateway -->|"lb:ws://voice-streaming-service"| VoiceSvc
    Gateway -.->|"Service Lookup"| Eureka
    VoiceSvc -.->|"DiscoveryClient Lookup"| Eureka

    VoiceSvc <-->|"Live PCM16 / Interim & Final Transcripts"| DG_STT
    VoiceSvc <-->|"Sentence Text / Audio Chunks"| DG_TTS

    VoiceSvc -->|"NDJSON Stream /api/v1/ai/internal/orchestrate-stream"| AiSvc
    AiSvc <-->|"Bounded PUBLISHED RAG + 30s Config Cache"| AiDB
    AiSvc <-->|"Streaming Token Generation"| LLM

    VoiceSvc -->|"Async Persist /api/v1/internal/channels/{tenantKey}/web-voice/record-turn"| CoreSvc
    VoiceSvc -->|"Idempotent Call-End Billing /api/v1/billing/internal/meter-voice-call"| CoreSvc
    VoiceSvc -->|"DTMF OTP Verify /api/v1/public/channels/{tenantKey}/verify/confirm-otp"| CoreSvc
    CoreSvc <-->|"Conversations, Tickets, Pessimistic Wallet Lock"| CoreDB
```

### 1.2 High-Level End-to-End Sequence

```mermaid
sequenceDiagram
    autonumber
    actor Customer
    participant Client as "Browser / Telephony Client"
    participant GW as "API Gateway (:8080)"
    participant Voice as "Voice Streaming Service (:8084)"
    participant STT as "Deepgram Live STT"
    participant AI as "AI RAG Policy Service (:8082)"
    participant LLM as "Ollama / OpenAI"
    participant TTS as "Deepgram Aura-2 TTS"
    participant Core as "Core Platform Service (:8081)"

    Note over Customer,Core: Phase 1 — Connection & Greeting
    Customer->>Client: Click "Start Voice Call" (or dial Twilio number)
    Client->>GW: Open WebSocket /ws/voice/{provider}/{tenantKey}
    GW->>Voice: Forward WebSocket (4MB frame limit)
    Voice->>STT: Open persistent Deepgram Live WebSocket + 5s KeepAlive
    Voice->>TTS: Synthesize welcome greeting
    TTS-->>Voice: Greeting audio bytes
    Voice-->>Client: greeting metadata + audio_chunk (Base64)
    Client-->>Customer: Plays greeting audio

    Note over Customer,Core: Phase 2 — Full-Duplex Streaming Voice Turn
    Customer->>Client: Speaks question ("What room categories do you have?")
    Client->>Voice: Continuous 16kHz PCM16 frames (pcm_chunk)
    Voice->>STT: Stream binary PCM16 audio
    STT-->>Voice: interim_transcript (live captions)
    Voice-->>Client: interim_transcript
    STT-->>Voice: speech_final ("What room categories do you have?")
    Voice-->>Client: user_transcript + thinking

    Voice->>AI: POST /api/v1/ai/internal/orchestrate-stream (NDJSON)
    AI->>LLM: Stream prompt (System Guardrails + Top-4 RAG + History)
    loop For each completed sentence from LLM
        LLM-->>AI: Token stream -> Sentence boundary detected
        AI-->>Voice: NDJSON {"type":"sentence","text":"..."}
        Voice-->>Client: ai_sentence (live transcript bubble)
        Voice->>TTS: Synthesize single sentence immediately
        TTS-->>Voice: Audio bytes
        Voice-->>Client: audio_chunk (queued for gapless playback)
        Client-->>Customer: Speaks Sentence #1 while Sentence #2 is still generating
    end
    AI-->>Voice: NDJSON {"type":"done","data":{intent, sentiment, summary, actionTriggered}}
    Voice-->>Client: ai_turn_done

    Note over Voice,Core: Phase 3 — Async Persistence (Zero Audio Latency Impact)
    Voice--)Core: Async POST /api/v1/internal/channels/{tenantKey}/web-voice/record-turn
    Core-->>Core: Save Conversation + Messages + Action/Escalation Ticket (if triggered)

    Note over Customer,Core: Phase 4 — Call Termination & Exact Pro-Rata Billing
    Customer->>Client: Clicks "End Call" or says "Goodbye" (auto_hangup)
    Client->>Voice: {"event":"stop"} (or WebSocket close)
    Voice->>STT: CloseStream + cancel KeepAlive future
    Voice->>Core: POST /api/v1/billing/internal/meter-voice-call (1 Credit = 1 Min pro-rata)
    Core-->>Voice: creditsCharged + balanceAfter
    Voice-->>Client: call_ended summary
```

### 1.3 Why This Architecture Achieves Low Latency
1. **Zero-Blocking Media Path:** `voice-streaming-service` talks **directly** to `ai-rag-policy-service` over an NDJSON stream (`/orchestrate-stream`) instead of waiting on `core-platform-service` database transactions during a live turn.
2. **Sentence-Level Pipelining:** As soon as Sentence #1 finishes streaming from Ollama/OpenAI, Deepgram Aura-2 synthesizes Sentence #1 and streams it to the browser while the LLM is still generating Sentence #2.
3. **30-Second Per-Tenant Config Cache:** `AiOrchestrationService` caches active AI agent persona, guardrails, and enabled tools per `tenant_<key>` (evicted immediately when an admin edits AI Studio).
4. **Async Transcript & Ticket Persistence:** Conversation messages, rolling summaries, and action-driven tickets are persisted asynchronously to `core-platform-service` after the turn completes (`0ms` added to voice latency).

### 1.4 Where Response Voice Audio Comes From (Server-Streamed vs. Browser Fallback)
- **Primary Mode (`DEEPGRAM_API_KEY` configured — Streamed from `voice-streaming-service`):**
  - As each sentence completes from the LLM stream, `VoiceMediaStreamWebSocketHandler` synthesizes that sentence via `DeepgramTtsStrategy` (Deepgram Aura-2) and streams Base64 audio frames (`{"event":"audio_chunk","payload":"..."}`) over the WebSocket to the browser.
  - `RealtimeVoiceCallPanel.tsx` queues each incoming `audio_chunk` in `audioQueueRef` and plays them back-to-back via `HTMLAudioElement` (`drainAudioQueue`). The UI badge displays **`Deepgram Live STT + Aura-2`**.
- **Automatic Fallback Mode (`DEEPGRAM_API_KEY` missing — Local Browser TTS):**
  - When `ttsStrategy.isConfigured()` is `false`, `voice-streaming-service` sends `hasAudio: false` (`ttsProvider: "BROWSER_FALLBACK"`) without `audio_chunk` frames.
  - `RealtimeVoiceCallPanel.tsx` falls back to `window.speechSynthesis.speak(...)` locally in the browser, and the UI badge displays **`Browser Voice`**.

### 1.5 Who Talks to Whom (Central Hub Model & Background Persistence)
`voice-streaming-service` acts as the **central hub** during a live voice call—neither the browser, `ai-rag-policy-service`, nor `core-platform-service` ever connects directly to Deepgram:

1. **`voice-streaming-service` → `ai-rag-policy-service`:** Sends the caller's transcribed question as **text**.
2. **`ai-rag-policy-service` → `voice-streaming-service`:** Streams the AI's reply back as **text sentences** (it never calls Deepgram).
3. **`voice-streaming-service` → Deepgram TTS:** Sends each reply text sentence to convert it into speech.
4. **Deepgram TTS → `voice-streaming-service`:** Returns the synthesized **audio bytes**.
5. **`voice-streaming-service` → Browser / Phone:** Streams the **audio bytes** over WebSocket to the caller's speaker.
6. **`voice-streaming-service` → `core-platform-service` (`/api/v1/internal/channels/{tenantKey}/web-voice/record-turn`, async):** Because `core-platform-service` was bypassed during the live turn for speed, `voice-streaming-service` sends a background JSON summary after the turn finishes so `core-platform-service` saves the `Conversation`, `CUSTOMER` + `AI` `ConversationMessages`, and any action/escalation `Ticket` into `tenant_<key>` (and returns `conversationId` so subsequent turns stay grouped in one thread).

---

## 2. Low-Level Component & File Inventory

### 2.1 Frontend (`frontend-web`)
| File | Key Symbols | Responsibility |
| --- | --- | --- |
| `frontend-web/src/pages/support/RealtimeVoiceCallPanel.tsx` | `RealtimeVoiceCallPanel`, `handleAudioSamples`, `triggerBargeIn`, `drainAudioQueue`, `downsampleToInt16Base64` | Manages WebSocket lifecycle, mic permission, `AudioWorkletNode` capture, RMS voice-energy barge-in (`rms > 0.065` for 3 frames), gapless audio playback queue, live captions, `auto_hangup`, and inline step-up OTP UI. |
| `frontend-web/public/pcm16-capture-worklet.js` | `Pcm16CaptureWorkletProcessor` | Dedicated Web Audio rendering-thread `AudioWorkletProcessor` buffering 4096 `Float32` samples off the main UI thread (with automatic `ScriptProcessorNode` fallback if `audioWorklet` is unavailable). |

### 2.2 API Gateway (`api-gateway-service`)
| File | Key Symbols | Responsibility |
| --- | --- | --- |
| `api-gateway-service/src/main/resources/application.yml` | `voice-streaming-ws-routes`, `max-frame-payload-length: 4194304` | Routes `/ws/voice/**` to `lb:ws://voice-streaming-service` and `/api/v1/voice/**` to `lb://voice-streaming-service` with a 4 MB WebSocket frame limit. |
| `api-gateway-service/src/main/java/com/supportplatform/gateway/filter/ZeroTrustGatewaySecurityFilter.java` | `filter(...)` | Blocks all external requests containing `/internal/` (`403 FORBIDDEN`), strips spoofable headers, injects `X-Internal-Gateway-Secret` and W3C `X-Trace-Id`/`X-Span-Id`, and allows public `/ws/voice/` and `/api/v1/voice/public/` ingress. |

### 2.3 Voice Streaming Service (`voice-streaming-service`, `:8084`)
| File | Key Symbols | Responsibility |
| --- | --- | --- |
| `voice-streaming-service/.../modules/ws/VoiceWebSocketConfig.java` | `webSocketHandlerMapping`, `handlerAdapter` | Registers `/ws/voice/{provider}/{tenantKey}` WebFlux WebSocket handler with 4 MB max frame size. |
| `voice-streaming-service/.../modules/ws/VoiceMediaStreamWebSocketHandler.java` | `handle`, `handleInbound`, `runStreamingLlmToTtsTurn`, `emitGreeting`, `isGoodbyeUtterance` | Full-duplex session loop: manages `AtomicLong turnGeneration` (for instant barge-in cancellation), shared pooled `HttpClient` + daemon `ScheduledExecutorService` (`@PreDestroy`), Deepgram Live STT wiring, sentence-by-sentence TTS emission, and `doFinally` call-end metering. |
| `voice-streaming-service/.../modules/transport/VoiceTransportAdapterFactory.java` & Adapters | `BrowserVoiceWebSocketAdapter`, `TwilioMediaStreamAdapter`, `ExotelMediaStreamAdapter` | **Strategy + Factory Pattern** normalizing provider-specific WebSocket JSON frames (`start`, `pcm_chunk`, `audio_chunk`, `barge_in`, `dtmf`, `stop`) into `VoiceTransportEvent` and encoding outbound audio/clear frames. |
| `voice-streaming-service/.../modules/speech/DeepgramLiveSttClient.java` | `connectInternal`, `sendPcmAudio`, `handleDeepgramMessage`, `endsWithIncompleteConnector`, `scheduleDeferredFlush`, `close` | Persistent Deepgram Nova-2 WebSocket client (`linear16`, `16kHz`, `endpointing=750ms`, `utterance_end_ms=1400ms`), trailing-word incomplete-sentence guard (holds 1100ms on connectors like *"from"*, *"and"*, *"need"*), 5s `KeepAlive` heartbeat on shared scheduler, and transparent auto-reconnect. |
| `voice-streaming-service/.../modules/speech/DeepgramTtsStrategy.java` & `DeepgramSttStrategy.java` | `synthesizeSpeech`, `transcribeAudio` | Strategy implementations for Deepgram Aura-2 TTS (`aura-asteria-en`) and one-shot REST STT fallback. |
| `voice-streaming-service/.../modules/session/VoiceSessionStateMachine.java` | `startSession`, `appendDtmfDigit`, `verifyDtmfOtpWithCore`, `streamTurnDirectlyFromAi`, `persistStreamedTurnAsync`, `endAndMeterSession`, `endAndMeterSessionByCallId`, `meterExactProRataCall`, `resolveTenantKeyByPhoneNumber` | Owns session state (`LISTENING`, `THINKING`, `SPEAKING`, `DTMF_AUTH_PENDING`, `ENDED`), rolling 6-message in-memory history, Eureka `DiscoveryClient` round-robin URL resolution, cryptographic DTMF OTP verification against core, NDJSON streaming from AI, async turn persistence, and Resilience4j 3-attempt idempotent billing metering. |
| `voice-streaming-service/.../modules/api/VoicePublicController.java` | `handleGlobalTwilioIncomingCall`, `handleTwilioIncomingCall`, `endWebVoiceCall`, `getCapabilities` | Twilio TwiML webhooks (global `To`-number routing & tenant-scoped) protected by `TwilioSignatureVerifier`, plus server-authoritative `end-call` endpoint (`@Valid EndWebVoiceCallRequestDto`). |
| `voice-streaming-service/.../modules/security/TwilioSignatureVerifier.java` | `verify`, `computeSignature`, `resolveCanonicalUrl` | Official Twilio `X-Twilio-Signature` HMAC-SHA1 verification with constant-time `MessageDigest.isEqual`. |

### 2.4 AI RAG Policy Service (`ai-rag-policy-service`, `:8082`)
| File | Key Symbols | Responsibility |
| --- | --- | --- |
| `ai-rag-policy-service/.../modules/orchestrator/controller/AiOrchestrationController.java` | `orchestrateTurnStream`, `orchestrateTurn`, `summarizeConversation` | Internal endpoints verifying `X-Internal-Gateway-Secret`, setting `TenantContextHolder` from `X-Tenant-Schema`, and streaming NDJSON (`StreamingResponseBody`) sentence frames + final `done` metadata. |
| `ai-rag-policy-service/.../modules/orchestrator/service/AiOrchestrationService.java` | `orchestrateTurnStream`, `loadCachedTenantContext`, `evictTenantCache`, `matchTool` | 30s per-tenant cache for active agent/config/tools (evicted by `AiStudioService`), RAG grounding, UTC date injection, risk-gated tool matching, sentence boundary detection, and rolling summary generation. |
| `ai-rag-policy-service/.../modules/orchestrator/service/TenantRagRetrievalService.java` | `retrieveRelevantPublicChunks`, `score`, `formatChunk` | Bounded DB-filtered retrieval (`PUBLISHED` + `PUBLIC_CUSTOMER`, max 100 docs / 250 chunks), keyword + title scoring with `POLICY_DOC` / `FAQ` priority boost, returning Top-4 formatted chunks. |
| `ai-rag-policy-service/.../modules/orchestrator/strategy/LlmProviderFactory.java` & Strategies | `OllamaLlmProviderStrategy`, `OpenAiLlmProviderStrategy` | **Strategy + Factory Pattern** for streaming LLM token generation (`stream: true` over NDJSON/SSE) with Ollama primary and OpenAI/Groq optional. |

### 2.5 Core Platform Service (`core-platform-service`, `:8081`)
| File | Key Symbols | Responsibility |
| --- | --- | --- |
| `core-platform-service/.../modules/omnichannel/controller/OmnichannelInternalController.java` | `recordStreamedVoiceTurn` | Internal-only `POST /api/v1/internal/channels/{tenantKey}/web-voice/record-turn` enforcing constant-time `X-Internal-Gateway-Secret` and `@Valid RecordStreamedVoiceTurnRequestDto`. |
| `core-platform-service/.../modules/omnichannel/service/OmnichannelOrchestrationService.java` | `recordStreamedVoiceTurn`, `requestStepUpOtp`, `confirmStepUpOtp` | Persists streamed voice conversations/messages inside `tenant_<key>`, enforces strict action-driven ticket creation (no ticket for pure Q&A; ticket raised only when `actionTriggered || requiresHumanInvolvement`), and verifies SHA-256 OTP hashes with 5-attempt lockout. |
| `core-platform-service/.../modules/billing/service/VoiceCreditMeteringService.java` | `meterVoiceCall`, `calculateProRataCredits` | Exact pro-rata `BigDecimal` metering (`1.00 Credit = 1 Connected Minute`), acquiring `@Lock(LockModeType.PESSIMISTIC_WRITE)` on `CreditWalletEntity` (`findByOrganizationIdForUpdate`) with idempotency-key deduplication in `credit_ledger_entries`. |
| `core-platform-service/.../modules/tenant/service/TenantPhoneRoutingService.java` | `resolveTenantByPhone` | Maps inbound Twilio dialed phone numbers (`public.tenant_phone_numbers`) to the owning active `tenantKey`. |

---

## 3. Low-Level Code Sequence Diagrams

### 3.1 Sequence A — Browser Full-Duplex Voice Turn (Method-by-Method)

```mermaid
sequenceDiagram
    autonumber
    participant Worklet as "pcm16-capture-worklet.js\nPcm16CaptureWorkletProcessor"
    participant UI as "RealtimeVoiceCallPanel.tsx"
    participant WS as "VoiceMediaStreamWebSocketHandler"
    participant Adapter as "BrowserVoiceWebSocketAdapter"
    participant DG as "DeepgramLiveSttClient"
    participant SM as "VoiceSessionStateMachine"
    participant AICtrl as "AiOrchestrationController"
    participant AISvc as "AiOrchestrationService"
    participant RAG as "TenantRagRetrievalService"
    participant LLM as "OllamaLlmProviderStrategy"
    participant TTS as "DeepgramTtsStrategy"
    participant Core as "OmnichannelInternalController\n+ OmnichannelOrchestrationService"

    Worklet->>UI: port.postMessage(Float32Array[4096])
    UI->>UI: handleAudioSamples() -> RMS check + downsampleToInt16Base64(16kHz)
    UI->>WS: ws.send({"event":"pcm_chunk","payload":b64})
    WS->>Adapter: parseInboundFrame(payload) -> PCM_CHUNK
    WS->>DG: sendPcmAudio(pcm16Bytes)
    DG->>DG: webSocket.sendBinary(ByteBuffer)

    Note over DG: Deepgram Nova-2 returns Results JSON
    DG->>DG: handleDeepgramMessage(json)
    alt speech_final && endsWithIncompleteConnector()
        DG->>DG: scheduleDeferredFlush(1100ms) on sharedScheduler
    else speech_final (complete sentence) or UtteranceEnd
        DG->>WS: onFinalUtterance.accept(finalUtterance)
    end

    WS->>UI: sink.tryEmitNext({"event":"user_transcript"})
    WS->>WS: myGen = turnGeneration.incrementAndGet()
    WS->>UI: sink.tryEmitNext({"event":"thinking"})
    WS->>SM: streamTurnDirectlyFromAi(ctx, transcriptText, onSentence)
    SM->>SM: resolveAiBaseUrl() via DiscoveryClient ("ai-rag-policy-service")
    SM->>AICtrl: POST /api/v1/ai/internal/orchestrate-stream\n[X-Internal-Gateway-Secret, X-Tenant-Schema]

    AICtrl->>AICtrl: Verify secret + TenantContextHolder.setTenantSchema(...)
    AICtrl->>AISvc: orchestrateTurnStream(tenantSchema, req, onSentence)
    AISvc->>AISvc: loadCachedTenantContext(tenantSchema) [30s ConcurrentHashMap]
    AISvc->>RAG: retrieveRelevantPublicChunks(message, 4)\n[Bounded DB query: PUBLISHED + PUBLIC_CUSTOMER]
    RAG-->>AISvc: Top-4 chunks ([POLICY_DOC · Title] ...)
    AISvc->>LLM: streamChat(systemPrompt, history, message, onToken)

    loop Each completed sentence detected in token stream
        LLM-->>AISvc: token -> sentence boundary (., ?, !)
        AISvc-->>AICtrl: onSentence.accept(sentence)
        AICtrl-->>SM: NDJSON line {"type":"sentence","text":sentence}
        SM->>WS: onSentence.accept(sentence)
        alt turnGeneration.get() == myGen (not barged-in)
            WS->>UI: sink.tryEmitNext({"event":"ai_sentence","text":sentence})
            WS->>TTS: synthesizeSpeech(sentence, "mp3", 16000)
            TTS-->>WS: audio bytes
            WS->>UI: sink.tryEmitNext({"event":"audio_chunk","payload":b64})
            UI->>UI: audioQueueRef.push(b64) -> drainAudioQueue()
        end
    end

    AICtrl-->>SM: NDJSON line {"type":"done","data":{intent, sentiment, summary, actionTriggered}}
    SM->>SM: Update ctx.recentHistory (max 6 turns)
    SM--)Core: CompletableFuture.runAsync -> persistStreamedTurnAsync()\nPOST /api/v1/internal/channels/{tenantKey}/web-voice/record-turn
    Core->>Core: Verify X-Internal-Gateway-Secret + @Valid RecordStreamedVoiceTurnRequestDto
    Core->>Core: Save Conversation + CUSTOMER/AI Messages + Ticket (only if action/escalation)
    SM-->>WS: VoiceTurnOutcome
    WS->>UI: sink.tryEmitNext({"event":"ai_turn_done",...})
```

---

### 3.2 Sequence B — Barge-In, DTMF Step-Up OTP Verification & Server-Authoritative Billing

```mermaid
sequenceDiagram
    autonumber
    participant UI as "RealtimeVoiceCallPanel.tsx"
    participant WS as "VoiceMediaStreamWebSocketHandler"
    participant SM as "VoiceSessionStateMachine"
    participant CoreOTP as "OmnichannelIngressController\n+ OmnichannelOrchestrationService"
    participant CoreBill as "VoiceCreditMeteringController\n+ VoiceCreditMeteringService"
    participant DB as "PostgreSQL\n(credit_wallets + credit_ledger_entries)"

    Note over UI,WS: 1. Instant Automatic Voice Barge-In
    UI->>UI: phase === SPEAKING && rms > 0.065 (3 consecutive frames)
    UI->>UI: triggerBargeIn() -> stopAudioPlayback() + clear audioQueueRef
    UI->>WS: ws.send({"event":"barge_in"})
    WS->>WS: turnGeneration.incrementAndGet()\n(all in-flight LLM/TTS callbacks with old myGen drop immediately)
    WS->>WS: ctx.setState(VoiceSessionState.LISTENING)

    Note over WS,CoreOTP: 2. Cryptographic 6-Digit DTMF Step-Up Verification
    WS->>SM: appendDtmfDigit(ctx, digit) [digits 1..5 -> PENDING_MORE_DIGITS]
    WS->>SM: appendDtmfDigit(ctx, digit6)
    SM->>SM: resolveCoreBaseUrl() via DiscoveryClient ("core-platform-service")
    SM->>CoreOTP: POST /api/v1/public/channels/{tenantKey}/verify/confirm-otp\n{channelType, senderHandle, otpCode}
    CoreOTP->>CoreOTP: Constant-time SHA-256 hash match (max 5 failed attempts -> 429)
    alt Verified (HTTP 200 & data.verified == true)
        CoreOTP-->>SM: {"verified":true,"verificationLevel":"OTP_VERIFIED"}
        SM->>SM: ctx.setCustomerVerified(true) -> return VERIFIED
        WS->>UI: emitGreeting("Thank you. Your verification code is confirmed.")
    else Invalid / Expired
        CoreOTP-->>SM: HTTP 401 / 400
        SM->>SM: ctx.setCustomerVerified(false) -> return INVALID_OR_EXPIRED
        WS->>UI: emitGreeting("That verification code was invalid or expired...")
    end

    Note over UI,DB: 3. Call End & Idempotent Pro-Rata Credit Metering
    UI->>WS: ws.send({"event":"stop"}) (or WebSocket disconnect triggers doFinally)
    WS->>WS: liveStt.close() (cancels keepAliveFuture & deferredFlushFuture on sharedScheduler)
    WS->>SM: endAndMeterSession(wsSessionId)
    SM->>SM: seconds = ctx.connectedSeconds() [server-authoritative clock]
    SM->>CoreBill: Resilience4j Retry (max 3 attempts)\nPOST /api/v1/billing/internal/meter-voice-call\n{tenantKey, callSessionId, connectedSeconds, idempotencyKey}
    CoreBill->>DB: SELECT ... FROM credit_wallets WHERE organization_id=? FOR UPDATE\n(@Lock(PESSIMISTIC_WRITE))
    CoreBill->>DB: Check existsByIdempotencyKey(idempotencyKey)
    CoreBill->>DB: Deduct BigDecimal(seconds / 60, scale=2, HALF_UP) + INSERT ledger row
    CoreBill-->>SM: {creditsCharged, balanceAfter, idempotentReplay}
    SM-->>WS: metering result map
    WS-->>UI: {"event":"call_ended","connectedSeconds":...,"creditsCharged":...}
```

---

### 3.3 Sequence C — Global Multi-Tenant Twilio Inbound Telephony Routing

```mermaid
sequenceDiagram
    autonumber
    participant Twilio as "Twilio Cloud Telephony"
    participant GW as "API Gateway (:8080)"
    participant Ctrl as "VoicePublicController"
    participant Sig as "TwilioSignatureVerifier"
    participant SM as "VoiceSessionStateMachine"
    participant CoreRoute as "TenantPhoneRoutingController\n+ TenantPhoneRoutingService"
    participant WS as "VoiceMediaStreamWebSocketHandler\n+ TwilioMediaStreamAdapter"

    Twilio->>GW: POST /api/v1/voice/public/twilio/incoming\n[Form: To=+91..., From=+91..., Header: X-Twilio-Signature]
    GW->>Ctrl: Forward request
    Ctrl->>Sig: verify(canonicalUrl, formData, X-Twilio-Signature)
    alt Invalid HMAC-SHA1 Signature
        Sig-->>Ctrl: false
        Ctrl-->>Twilio: HTTP 403 <Response><Reject /></Response>
    else Valid Signature
        Sig-->>Ctrl: true
        Ctrl->>SM: resolveTenantKeyByPhoneNumber(To)
        SM->>CoreRoute: GET /api/v1/public/internal/routing/resolve-phone?phone={To}
        CoreRoute-->>SM: {"tenantKey":"eoxys"} (from public.tenant_phone_numbers)
        Ctrl-->>Twilio: HTTP 200 TwiML\n<Response><Connect><Stream url="wss://.../ws/voice/twilio/eoxys"/></Connect></Response>
        Twilio->>WS: Open Bidirectional Media Stream WSS /ws/voice/twilio/eoxys
        WS->>WS: TwilioMediaStreamAdapter handles 8kHz mulaw frames + DTMF + barge-in clear
    end
```

---

## 4. Key Reliability, Security & Concurrency Guarantees

| Concern | Implementation |
| --- | --- |
| **Multi-Tenant Isolation** | Every AI/Core request carries `X-Tenant-Schema` / `tenantKey`, validated by `TenantIdentifierValidator` and scoped via `TenantContextHolder` (`try / finally { clear(); }`) into isolated `tenant_<key>` schemas. |
| **Zero-Trust Internal Boundaries** | `ZeroTrustGatewaySecurityFilter` blocks any external path containing `/internal/` (`403`). `OmnichannelInternalController`, `AiOrchestrationController`, and `VoiceCreditMeteringController` enforce constant-time `X-Internal-Gateway-Secret` checks. |
| **Webhook & Auth Security** | Twilio webhooks verify `X-Twilio-Signature` (HMAC-SHA1). DTMF 6-digit codes are verified cryptographically against `confirmStepUpOtp` (SHA-256 + 5-attempt lockout). |
| **Server-Authoritative Billing** | Call duration is computed strictly from server-side `VoiceSessionContext.connectedAt` (client-supplied durations are ignored). `VoiceCreditMeteringService` uses `@Lock(LockModeType.PESSIMISTIC_WRITE)` + idempotency keys (`voice_call:{tenantKey}:{callSessionId}`) with Resilience4j 3-attempt retry on transient 5xx/IO failures. |
| **Resource & Thread Safety** | `VoiceMediaStreamWebSocketHandler` shares a single pooled `HttpClient` and 2-thread daemon `ScheduledExecutorService` across all concurrent `DeepgramLiveSttClient` instances, eliminating per-call thread/socket leaks. |
| **Barge-In Consistency** | `AtomicLong turnGeneration` guards every async sentence & TTS callback so interrupting the AI immediately discards any in-flight audio from the superseded turn. |
