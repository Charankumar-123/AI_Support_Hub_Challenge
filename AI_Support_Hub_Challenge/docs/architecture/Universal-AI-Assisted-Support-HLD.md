# AI-Powered Universal Support & Service Orchestration Platform
## Detailed High-Level Design (HLD) — 5-Service Microservices Blueprint

| Attribute | Details |
| :--- | :--- |
| **Document Version** | 2.0 (5-Service Microservices + Eureka Discovery + `public` Control Plane / `tenant_<id>` Schema Edition) |
| **Date** | 18 November 2026 |
| **Aligned Specification** | [Universal-AI-Assisted-Support-SRS-v2.0.md](file:///d:/Office/Project/ai-support-hub/docs/requirement-docs/Universal-AI-Assisted-Support-SRS-v2.0.md) |
| **Engineering Standards** | [AGENTS.md](file:///d:/Office/Project/ai-support-hub/AGENTS.md) |
| **Topology Classification** | **5 Core Domain-Aligned Microservices + `discovery-service` (Eureka)** + **Embedded Client SDK (`ai-support-spring-boot-starter`)** + **Standalone Customer-Side Connector (`ai-support-connector`)** |
| **Tenancy & DB Classification** | **Database-Per-Service** (`core_platform_db`, `ai_knowledge_db`, `integration_tunnel_db`) with **`public` Schema for Control Plane / Global Catalog** (`classpath:db/migration/public`) and **`tenant_<id>` Schemas for Tenant Data Plane** (`classpath:db/migration/tenants` via `TenantFlywayMigrationRunner`) |

---

## 1. Cross-Verification Matrix (SRS v2.0 $\leftrightarrow$ 5-Service HLD Coverage)

| # | Microservice / Component | Owned Database & Schema Layout | Core Responsibilities & SRS Coverage |
| :--- | :--- | :--- | :--- |
| **0** | **`discovery-service`**<br>*(Spring Cloud Netflix Eureka)* | *In-Memory Registry (Stateless)* | Registers dynamic HTTP and gRPC ports for all 5 services in Local/Docker/On-Premises VM deployments (Kubernetes Native DNS supported via `@Profile("k8s")`). |
| **1** | **`api-gateway-service`**<br>*(Spring Cloud Gateway)* | *Redis Cluster Only (Rate Limits & Token Revocation)* | **Sec 4 & 19.1:** TLS 1.3 termination, strips spoofed `X-Tenant-ID`/`X-User-ID` headers, validates JWT/JWKS, enforces subscription `entitlements` route guards (`403 Forbidden`), generates W3C `traceId`/`spanId`. |
| **2** | **`core-platform-service`**<br>*(Merged Control Plane + Support Core)* | **`core_platform_db` (PostgreSQL)**<br>• `public`: `organizations`, `subscriptions`, `credit_wallets`, `credit_ledger_entries`, `credit_rate_cards`, `tenant_quotas`, `invoices`, `usage_records`, `platform_users`<br>• `tenant_<id>`: `users`, `roles`, `departments`, `support_teams`, `customers`, `customer_identities`, `conversations`, `conversation_messages`, `voice_call_sessions`, `tickets`, `ticket_comments`, `attachments`, `sla_policies`, `approval_requests`, `audit_logs` | **Sec 4, 5, 14, 16:** IAM/RBAC (`@PreAuthorize`), Tenant Lifecycle & **`TenantProvisioningSagaOrchestrator`**, Hybrid Subscription + Usage Credit Wallet (`SUCCEEDED`-only tool credit debit & auto-recharge), Omnichannel Customer & Identity Mapping, Conversations (`Redis Redlock` takeover guard), Configurable Ticket & SLA Engine, Real-Time WebSocket/STOMP Agent Workspace, Notifications, and Audit Logging. |
| **3** | **`ai-rag-policy-service`**<br>*(AI Orchestrator, RAG, Tool Registry & Policy Engine)* | **`ai_knowledge_db` (PostgreSQL + `pgvector`)**<br>• `public`: `tool_definitions` (Global Catalog), `vector` & `pg_trgm` extensions<br>• `tenant_<id>`: `ai_agents`, `ai_config_versions`, `knowledge_documents`, `knowledge_chunks` (`pgvector` HNSW), `organization_tools`, `tool_executions`, `workflows`, `workflow_executions` | **Sec 6, 7, 11, 13, 15:** AI Orchestrator, Multi-Provider LLM Router with Outbound PII Scrubber, Hybrid `pgvector` + BM25 RAG Search, Standardized Tool Registry, Deterministic Policy & Risk Guard Chain (`LOW`/`MED`/`HIGH`), **`ToolExecutionSagaOrchestrator`**, and Deterministic DAG Workflow Engine. |
| **4** | **`integration-tunnel-service`**<br>*(DMZ Execution Dispatcher & Outbound Tunnel Hub)* | **`integration_tunnel_db` (PostgreSQL + Redis)**<br>• `public`: Connector cluster metadata<br>• `tenant_<id>`: `integrations`, `integration_mappings`, `connectors`, `connector_credentials`, `inbound_webhook_events` | **Sec 8, 9, 10, 15.2:** Protocol-Agnostic Tool Execution Dispatcher (`X-Idempotency-Key`, Resilience4j `@CircuitBreaker`/`@Retry`), 6 Outbound Auth Modes, JSONata/JMESPath Payload Transformer, Persistent Outbound mTLS Tunnel Hub for **Embedded SDKs** & **Customer Connectors**, and HMAC Inbound Webhook Receiver. |
| **5** | **`voice-streaming-service`**<br>*(Real-Time Telephony & WebRTC Media Server)* | **Redis Cluster**<br>*(Encrypted Ephemeral Voice Session Store; persists `VoiceCallSession` to `core-platform-service` via gRPC)* | **Sec 12:** Full-Duplex SIP/Twilio & LiveKit WebRTC Audio Streaming, VAD Barge-In Interruption Controller, Filler Audio Player, Streaming STT/TTS Adapters, DTMF Keypad Collector, **4-Flow Voice Authentication & Token Bridge**, and Warm Call Transfer to Human Agents. |

---

## 2. Diagram 1: Master 5-Service End-to-End High-Level Architecture (Macro HLD)

```mermaid

flowchart TB

    %% ==========================================
    %% 1. TOUCHPOINTS & CHANNELS PLANE
    %% ==========================================

    subgraph Plane1["1. TOUCHPOINTS, CHANNELS & EXTERNAL INGRESS PLANE"]
        direction LR

        EndUserWeb["End Customer: Web Chat Widget (JS / React)"]
        EndUserMobile["End Customer: Mobile App SDK (Flutter - Chat & WebRTC Voice)"]
        EndUserPhone["End Customer: PSTN / SIP Phone Call (Speech + DTMF Keypad)"]
        EndUserEmail["End Customer: Email & WhatsApp / Messaging"]

        AgentSPA["Support Agent & Supervisor Workspace (React SPA)"]
        OrgAdminSPA["Organization Admin Console (React SPA)"]
        PlatformAdminSPA["Platform Super Admin Console (React SPA)"]

        ExtWebhookSource["External Client System Webhooks (Async Events)"]
    end


    %% ==========================================
    %% 2. DISCOVERY, EDGE GATEWAY & VOICE PLANE
    %% ==========================================

    subgraph Plane2["2. SERVICE DISCOVERY, EDGE GATEWAY & REAL-TIME VOICE SERVICE PLANE"]
        direction LR

        Eureka["0. discovery-service (Spring Cloud Eureka - Dynamic HTTP & gRPC Registry)"]

        APIGW["1. api-gateway-service (TLS 1.3, Strip X-Tenant-ID / X-User-ID, JWT / JWKS Auth, Rate Limiting, Entitlement Guard, W3C TraceId)"]

        subgraph VoiceSvc["5. voice-streaming-service (Isolated Real-Time Audio & Voice Auth Microservice)"]
            direction TB

            SIPWebRTC["SIP Trunk / Twilio & LiveKit WebRTC Media Server"]
            VADBargeIn["Full-Duplex Audio Controller (VAD Barge-In & Filler Audio Player)"]
            STTAdapter["Streaming STT Adapter (Deepgram / Whisper) & DTMF Keypad Collector"]
            VoiceAuthBridge["VoiceCallSession State Machine & 4-Flow Voice Auth / Token Bridge"]
            TTSAdapter["Streaming TTS Adapter (ElevenLabs / Azure / Piper) & Warm Transfer"]
        end
    end


    %% ==========================================
    %% 3. CORE DOMAIN MICROSERVICES PLANE
    %% ==========================================

    subgraph Plane3["3. CORE DOMAIN & INTELLIGENCE MICROSERVICES PLANE (gRPC HTTP/2 + Kafka)"]
        direction LR

        subgraph CoreSvc["2. core-platform-service (Merged Control Plane + Support Core)"]
            direction TB

            CPMods["Control Plane Modules (public schema): IAM, Organizations, Subscriptions, Quotas, Invoices, TenantProvisioningSagaOrchestrator"]

            SupMods["Support Core Modules (tenant_id schema): Customers, CustomerIdentity, Conversations (Redlock Takeover), Tickets, SLAs, Agent Workspace, WebSocket / STOMP Broker, Notifications, AuditLog"]

            CoreGrpc["Interservice gRPC Server & Client: Customer / Ticket / Approval / Provisioning RPCs"]
        end


        subgraph AISvc["3. ai-rag-policy-service (AI Orchestrator, RAG, Tool Registry & Policy Engine)"]
            direction TB

            AICatalogMod["Global Tool Catalog Module (public schema): Standardized ToolDefinitions"]

            AITenantMods["Tenant AI Modules (tenant_id schema): AI Orchestrator, Multi-LLM Router, PII Scrubber, Hybrid pgvector + BM25 RAG, Policy Guard Chain (LOW / MED / HIGH), ToolExecutionSagaOrchestrator, DAG Workflows"]

            AIGrpc["Interservice gRPC Server & Client: AI Turn, RAG Search, Schema Sync, Provisioning RPCs"]
        end


        subgraph IntSvc["4. integration-tunnel-service (Isolated DMZ Execution & Tunnel Hub)"]
            direction TB

            ToolExec["Tool Execution Dispatcher (X-Idempotency-Key, Resilience4j CircuitBreaker, Retry, JSONata Transformer)"]

            AuthPipeline["Pluggable Outbound Auth Pipeline (1: SDK Context, 2: User JWT, 3: Client OTP Bridge, 4: OAuth2 / RFC8693, 5: Custom Login, 6: API Key / HMAC)"]

            TunnelHub["Connector & SDK Tunnel Hub (Outbound mTLS Registry, Ed25519 Command Signer, Redis Pub/Sub Pod Router) & Inbound Webhook Receiver"]

            IntGrpc["Interservice gRPC Server & Client: ExecuteTool, PreCheckOwnership, ProvisionTenant RPCs"]
        end
    end


    %% ==========================================
    %% 4. CLIENT ORGANIZATION ENVIRONMENT PLANE
    %% ==========================================

    subgraph Plane4["4. CLIENT ORGANIZATION ENVIRONMENT PLANE (Cloud or Private Network)"]
        direction LR

        subgraph PathSDK["Path A (Primary): Client App + Embedded Support SDK"]
            direction TB

            SDKFilter["SDK Security Filter (HMAC / mTLS Verifier, Idempotency Cache, Bulkhead Pool)"]

            SDKSchema["Startup Schema Auto-Registrar (SupportAction Reflection -> Tool Registry)"]

            SDKSecBridge["SecurityContextBridge (Hydrates Spring SecurityContext / ThreadLocal from verifiedCustomerId)"]

            SDKHandlers["@SupportAction Service-Layer Overrides (Handles REQUIRES_ADDITIONAL_INPUT & Calls Domain Service)"]

            ClientServiceLayer["Client Existing Service Layer (OrderService / BookingService / HISService)"]
        end


        subgraph PathConn["Path B (Private / Legacy): Standalone Customer-Side Connector"]
            direction TB

            ConnAgent["Support Connector Binary (Outbound mTLS Client, Action Allowlist, Signature Verifier)"]

            LocalVault["Customer Local Secret Store (HashiCorp Vault / AWS SM / Local Env)"]

            InternalAPIs["Internal Private REST / SOAP / Approved DB Stored Procedures"]
        end


        subgraph PathDirect["Path C (No-Code Cloud): Direct Client APIs"]
            direction TB

            PublicREST["Client Public REST / OpenAPI Endpoints"]

            ClientAuthAPI["Client Existing Auth / OTP APIs (send-otp / verify-otp / login)"]

            ExternalMCP["Customer MCP Server"]
        end
    end


    %% ==========================================
    %% 5. DATABASE, BROKERS & OBSERVABILITY PLANE
    %% ==========================================

    subgraph Plane5["5. DATABASE-PER-SERVICE (public + tenant_id), MESSAGING & OBSERVABILITY PLANE"]
        direction LR

        CoreDB["core_platform_db (PostgreSQL)<br/>public: Control Plane Tables<br/>tenant_id: Support & Ticket Tables"]

        AIDB["ai_knowledge_db (PostgreSQL + pgvector)<br/>public: Global Tool Catalog<br/>tenant_id: AI Configs, RAG Chunks & Executions"]

        IntDB["integration_tunnel_db (PostgreSQL)<br/>public: Cluster Metadata<br/>tenant_id: Integrations, Mappings & Connectors"]

        RedisCluster["Redis Cluster (Encrypted Voice / Session Tokens, Redlock, Rate Limits, Tunnel Routing, Cache)"]

        Broker[["Apache Kafka (Domain Events, CQRS, Immutable Compliance Audit) & RabbitMQ (Async Tasks & DLQ)"]]

        ObjectStore["Encrypted S3 Object Storage (Knowledge Docs, Attachments, Call Audio + ClamAV Scanner)"]

        LLMGateway["Multi-Provider LLM Gateway (OpenAI / Anthropic / Gemini / Local On-Prem vLLM & Ollama)"]

        ObsStack["Observability Stack (OpenTelemetry Collector -> Tempo Tracing, Prometheus Metrics, Loki Scrubbed MDC Logs)"]
    end


    %% ==========================================
    %% 6. CONNECTIONS ACROSS PLANES
    %% ==========================================

    %% External ingress

    EndUserWeb --> APIGW
    EndUserMobile --> APIGW
    AgentSPA --> APIGW
    OrgAdminSPA --> APIGW
    PlatformAdminSPA --> APIGW

    EndUserPhone <--> SIPWebRTC
    EndUserMobile <-->|"Pre-Auth WebRTC"| SIPWebRTC

    EndUserEmail --> APIGW
    ExtWebhookSource --> APIGW


    %% Service discovery

    APIGW -.->|"Register / Discover"| Eureka
    CoreSvc -.->|"Register / Discover"| Eureka
    AISvc -.->|"Register / Discover"| Eureka
    IntSvc -.->|"Register / Discover"| Eureka
    VoiceSvc -.->|"Register / Discover"| Eureka


    %% Voice processing pipeline

    SIPWebRTC <--> VADBargeIn
    VADBargeIn --> STTAdapter
    STTAdapter --> VoiceAuthBridge
    VoiceAuthBridge --> TTSAdapter
    TTSAdapter --> VADBargeIn


    %% API Gateway routing

    APIGW -->|"REST / WebSocket"| CoreSvc
    APIGW -->|"REST / WebSocket"| AISvc
    APIGW -->|"REST / WebSocket"| IntSvc


    %% gRPC interservice communication

    VoiceSvc <-->|"gRPC HTTP/2"| CoreGrpc
    VoiceSvc <-->|"gRPC HTTP/2"| AIGrpc

    CoreGrpc <-->|"gRPC HTTP/2 + Kafka Events"| AIGrpc
    AIGrpc <-->|"gRPC HTTP/2 + Kafka Events"| IntGrpc


    %% AI and LLM integration

    AITenantMods <--> LLMGateway


    %% SDK integration - Path A

    AuthPipeline -->|"Direct Webhook Mode"| SDKFilter

    TunnelHub <-->|"Outbound mTLS Tunnel Mode"| SDKFilter

    SDKSchema -.->|"Boot Schema Sync via Gateway"| APIGW

    SDKFilter --> SDKSecBridge
    SDKSecBridge --> SDKHandlers
    SDKHandlers --> ClientServiceLayer


    %% Connector integration - Path B

    TunnelHub <-->|"Outbound mTLS Tunnel"| ConnAgent

    ConnAgent --> LocalVault
    LocalVault --> InternalAPIs


    %% Direct API integration - Path C

    AuthPipeline -->|"REST / OAuth2 / User JWT / HMAC"| PublicREST
    AuthPipeline --> ExternalMCP

    VoiceAuthBridge -->|"Flow A: OTP Handshake via IntSvc"| ClientAuthAPI


    %% Database and infrastructure connections

    CoreSvc --> CoreDB
    CoreSvc --> RedisCluster
    CoreSvc --> Broker
    CoreSvc --> ObjectStore

    AISvc --> AIDB
    AISvc --> RedisCluster
    AISvc --> Broker
    AISvc --> ObjectStore

    IntSvc --> IntDB
    IntSvc --> RedisCluster
    IntSvc --> Broker

    VoiceSvc --> RedisCluster
    VoiceSvc --> ObjectStore


    %% Observability

    Plane2 -.->|"W3C TraceContext + MDC Logs"| ObsStack
    Plane3 -.->|"W3C TraceContext + MDC Logs"| ObsStack

```

---

## 3. Diagram 2: Internal Module Boundaries & `interservice/` gRPC Isolation Across the 5 Services

Per [AGENTS.md](file:///d:/Office/Project/ai-support-hub/AGENTS.md) and `.agents/skills/springboot-distributed-backend/SKILL.md`, each microservice isolates its external REST controllers (`modules/<module>/controller/`) from internal service-to-service communication (`modules/<module>/interservice/server/` and `interservice/client/`), propagating W3C `traceId`, `spanId`, `user-id`, and `tenant-id` across every gRPC hop and Kafka/RabbitMQ message header.

```mermaid
flowchart TB
    subgraph Svc0_1["Edge & Discovery Services"]
        Discovery["0. discovery-service (Eureka Server: HTTP + gRPC Port Metadata)"]
        Gateway["1. api-gateway-service (JwtAuthenticationFilter, HeaderStrippingFilter, EntitlementRouteFilter, TraceIdFilter)"]
    end

    subgraph Svc2["2. core-platform-service (`core_platform_db`)"]
        direction TB
        C_Global["global/ (MultiTenantConnectionProvider: 'public' vs 'tenant_<id>', TenantFlywayMigrationRunner, GrpcTraceInterceptors)"]
        C_Public["Control Plane Modules (`@Table(schema='public')`):<br/>• modules/iam (Platform Auth)<br/>• modules/tenant (Organizations & TenantProvisioningSagaOrchestrator)<br/>• modules/billing (Subscriptions, Quotas, Invoices, OfflineLicenseVerifier)"]
        C_Tenant["Tenant Support Modules (`SET search_path TO tenant_<id>`):<br/>• modules/customer (Customers, CustomerIdentity)<br/>• modules/conversation (Conversations, Messages, RedlockTakeover)<br/>• modules/ticket (Tickets, SLAs, BusinessHours, Attachments)<br/>• modules/workspace (Agent Queues, WebSocket Broker, Approvals)<br/>• modules/notification & modules/audit"]
        C_Inter["modules/*/interservice/ (gRPC Server & Client + Resilience4j CircuitBreakers)"]
    end

    subgraph Svc3["3. ai-rag-policy-service (`ai_knowledge_db` + `pgvector`)"]
        direction TB
        A_Global["global/ (MultiTenantConnectionProvider: 'public' vs 'tenant_<id>', TenantFlywayMigrationRunner, GrpcTraceInterceptors)"]
        A_Public["Global Catalog Module (`@Table(schema='public')`):<br/>• modules/toolcatalog (Standardized ToolDefinitions)"]
        A_Tenant["Tenant Intelligence Modules (`SET search_path TO tenant_<id>`):<br/>• modules/ai (AIOrchestrator, SlotEngine, PII Scrubber, Multi-LLM Router)<br/>• modules/knowledge (ClamAV Scan, Chunker, pgvector + BM25 Hybrid Search)<br/>• modules/policy (PolicyGuardChain, OwnershipPreCheck, ToolExecutionSagaOrchestrator)<br/>• modules/workflow (Deterministic DAG Engine)"]
        A_Inter["modules/*/interservice/ (gRPC Server & Client + Resilience4j CircuitBreakers)"]
    end

    subgraph Svc4["4. integration-tunnel-service (`integration_tunnel_db`)"]
        direction TB
        I_Global["global/ (MultiTenantConnectionProvider: 'public' vs 'tenant_<id>', TenantFlywayMigrationRunner, GrpcTraceInterceptors)"]
        I_Tenant["Tenant Integration Modules (`SET search_path TO tenant_<id>`):<br/>• modules/mapping (Integrations, IntegrationMappings, JSONata Transformer)<br/>• modules/executor (ToolExecutionDispatcher, 6 OutboundAuthStrategies)<br/>• modules/tunnel (ConnectorTunnelHub, Ed25519 Signer, Redis Pub/Sub Router)<br/>• modules/webhook (InboundWebhookReceiver)"]
        I_Inter["modules/*/interservice/ (gRPC Server & Client)"]
    end

    subgraph Svc5["5. voice-streaming-service (Redis Ephemeral State)"]
        direction TB
        V_Core["Voice Modules:<br/>• modules/media (SIP/Twilio & LiveKit WebRTC, VAD Barge-In, Filler Audio)<br/>• modules/speech (Streaming STT, Streaming TTS, DTMF Collector)<br/>• modules/voiceauth (4-Flow Voice Auth & Token Bridge)<br/>• modules/interservice (gRPC Clients to Core & AI Services)"]
    end

    Gateway -.-> Discovery
    Svc2 & Svc3 & Svc4 & Svc5 -.-> Discovery
    Gateway -->|HTTP / WS| Svc2 & Svc3 & Svc4
    V_Core <==>|gRPC HTTP/2| C_Inter & A_Inter
    C_Inter <==>|gRPC HTTP/2 + Kafka| A_Inter
    A_Inter <==>|gRPC HTTP/2 + Kafka| I_Inter
    C_Inter <==>|gRPC Tenant Provisioning Saga| I_Inter
```

---

## 4. Diagram 3: Real-Time Voice Support & 4-Flow Voice Authentication Bridge HLD

```mermaid
sequenceDiagram
    autonumber
    actor Caller as End User (PSTN Phone or In-App WebRTC)
    participant VoiceSvc as 5. voice-streaming-service (VAD, STT, TTS, DTMF & Auth Bridge)
    participant Redis as Redis Cluster (Encrypted Voice Session Store)
    participant AISvc as 3. ai-rag-policy-service (AI Orchestrator & Policy Engine)
    participant IntSvc as 4. integration-tunnel-service (Auth Adapter & SDK/Connector Hub)
    participant CoreSvc as 2. core-platform-service (Customer & Conversation SSOT)
    participant ClientSDK as Client Embedded SDK / Auth & Workflow API

    Caller->>VoiceSvc: Connects Call (PSTN Caller ANI: +91-9876543210 OR WebRTC Token)
    VoiceSvc->>CoreSvc: gRPC: InitVoiceConversation(tenantId, callSid, callerAni)

    alt Flow D: In-App WebRTC Call (Caller already logged into Client Mobile/Web App)
        VoiceSvc->>Redis: Store Verified Customer ID + Encrypted User JWT (TTL = Call Duration)
    else PSTN / SIP Phone Call (Unverified ANI at Call Start)
        VoiceSvc->>Redis: Store Session (ani = +91-9876543210, verification = UNVERIFIED)
    end

    Caller->>VoiceSvc: Speaks: "Cancel my order ORD-123"
    VoiceSvc->>AISvc: gRPC: ProcessVoiceTurn(transcript="Cancel my order ORD-123", sessionContext)
    AISvc->>AISvc: Select Tool: cancel_order(orderId="ORD-123") [Risk = MEDIUM, Requires OTP_OR_SESSION]

    opt Lazy Step-Up Authentication (Triggered ONLY if Session is UNVERIFIED)
        AISvc-->>VoiceSvc: Status = AWAITING_VERIFICATION
        alt Flow A: Client Has Native OTP API (/send-otp & /verify-otp)
            VoiceSvc->>IntSvc: gRPC: TriggerClientOtp(phone: +91-9876543210)
            IntSvc->>ClientSDK: POST /client-auth/send-otp
            VoiceSvc->>Caller: TTS: "I sent a 4-digit code to your phone. Please say it or enter it on your keypad."
            Caller->>VoiceSvc: Enters DTMF "4829#" (or speaks "4-8-2-9")
            VoiceSvc->>IntSvc: gRPC: VerifyClientOtp(phone, otp: "4829") [Never sent to LLM!]
            IntSvc->>ClientSDK: POST /client-auth/verify-otp
            ClientSDK-->>IntSvc: Returns Real Client End-User JWT (Bearer eyJ...)
            IntSvc-->>VoiceSvc: Verified CustomerId="CUSTOMER-8821" + Encrypted User JWT
            VoiceSvc->>Redis: Bind verifiedCustomerId="CUSTOMER-8821" + Encrypted User JWT
        else Flow B / Flow C: Platform Voice OTP / Support PIN Verification
            VoiceSvc->>CoreSvc: gRPC: SendPlatformVoiceOtp(phone: +91-9876543210)
            Caller->>VoiceSvc: Enters DTMF "7391#"
            VoiceSvc->>CoreSvc: gRPC: VerifyPlatformVoiceOtp(code="7391") -> Resolves CUSTOMER-8821
            VoiceSvc->>Redis: Bind verifiedCustomerId="CUSTOMER-8821" (verification = OTP_VERIFIED)
        end
    end

    AISvc-->>VoiceSvc: Request Confirmation: "Please confirm cancelling order ORD-123 and share the reason."
    Caller->>VoiceSvc: "Yes, cancel it, ordered by mistake."
    VoiceSvc->>AISvc: gRPC: ConfirmToolExecution(pendingExecutionId, reason="Ordered by mistake")

    par Latency Masking Filler Audio
        AISvc-->>VoiceSvc: Emit Filler Signal
        VoiceSvc->>Caller: Plays Filler TTS: "One moment while I cancel order ORD-123..."
    and Verified Tool Execution via integration-tunnel-service
        AISvc->>IntSvc: gRPC: ExecuteApprovedTool(cancel_order, verifiedCustomerId="CUSTOMER-8821", idempotencyKey)
        IntSvc->>ClientSDK: Invoke @SupportAction("cancel_order") or REST API
        ClientSDK-->>IntSvc: 200 OK { status: "SUCCEEDED", refundAmount: "$45.00" }
        IntSvc-->>AISvc: VerifiedExecutionResult(SUCCEEDED)
        AISvc->>CoreSvc: gRPC / Kafka: RecordToolExecutionAndAuditLog
    end

    AISvc-->>VoiceSvc: Final Response: "Your order ORD-123 has been cancelled and a $45 refund is initiated."
    VoiceSvc->>Caller: Streams Spoken Confirmation (with VAD Barge-In Active)
```

---

## 5. Diagram 4: Client Integration, Embedded SDK (`@SupportAction`) & Outbound Connector Security HLD

```mermaid
flowchart TB
    subgraph AISvcPolicy["3. ai-rag-policy-service (Policy & Execution Saga)"]
        PE["Policy & Risk Guard Chain (Verified Session: tenantId, verifiedCustomerId='CUSTOMER-8821')"]
        CtxInject["Context-Bound Parameter Injector (Injects verifiedCustomerId from Session, Never from LLM)"]
        ExecSaga["ToolExecutionSagaOrchestrator (Coordinates Execution + Core Ticket Escalation on Failure)"]
    end

    subgraph IntSvcExec["4. integration-tunnel-service (DMZ Execution & Tunnel Hub)"]
        PreCheck["Pre-Execution Ownership Guard (For Direct REST/Connector: Calls get_order -> Asserts order.customerId == CUSTOMER-8821)"]
        Dispatcher["Unified Tool Execution Dispatcher (Generates X-Idempotency-Key, CircuitBreaker, Timeout)"]
        TunnelHub["Connector & SDK Tunnel Gateway (Ed25519 Command Signer + Redis Pub/Sub Pod Router)"]
    end

    subgraph ClientSDKApp["Path 1: Client Application with Embedded Support SDK (Spring Boot / Node / Python / .NET)"]
        direction TB
        SDKBoot["Startup Schema Introspector (Scans @SupportAction DTOs -> Computes Hash -> Auto-Registers Schema in Platform)"]
        SDKIngress["SDK Transport Receiver (Mode A: Dedicated /internal/ai-support/v1/execute OR Mode B: Outbound mTLS Tunnel)"]
        SDKGuard["SDK Security & Reliability Filter (Verifies Platform HMAC/mTLS Signature, Deduplicates X-Idempotency-Key, Bulkhead Pool)"]
        SecBridge["SecurityContextBridge (Loads Client UserDetails for 'CUSTOMER-8821' into Spring SecurityContextHolder / ThreadLocal)"]
        ActionHandler["@SupportAction('cancel_order') Handler Method"]
        DynamicSlot{"Needs Conditional DB Field? (e.g. Prepaid Refund Method)"}
        DomainSvc["Client Internal Service Layer (orderService.cancelOrderForCustomer)"]
    end

    subgraph ClientConnectorEnv["Path 2: Customer Private Network with Standalone Connector"]
        direction TB
        ConnDaemon["Support Connector Daemon (Outbound mTLS Tunnel, Verifies Command Signature & Local Allowlist)"]
        VaultRef["Local Secret Resolver (Fetches Credentials from Local HashiCorp Vault / Env - Never Stored in Cloud)"]
        LegacyApp["Internal Private REST / SOAP / Approved DB Stored Procedures"]
    end

    subgraph ClientDirectREST["Path 3: Client Public REST / OpenAPI Endpoints"]
        direction TB
        AuthDecorators["Pluggable Auth Decorator (Forwarded User JWT | Bridged OTP JWT | OAuth2 RFC8693 | Custom Login Token | HMAC)"]
        Transformer["JSONata / JMESPath Request & Response Transformer + Output PII Scrubber"]
        PublicAPI["Client Existing REST Controller (POST /api/orders/{id}/cancel)"]
    end

    PE --> CtxInject --> ExecSaga
    ExecSaga ==>|gRPC ExecuteApprovedTool| Dispatcher
    SDKBoot -.->|Auto-Publishes Tool Schema v1/v2 on App Startup| PE

    %% Path 1 Flow
    Dispatcher -->|Webhook or Tunnel| TunnelHub
    TunnelHub ==>|Signed SupportExecutionContext| SDKIngress
    SDKIngress --> SDKGuard --> SecBridge --> ActionHandler --> DynamicSlot
    DynamicSlot -->|Missing Field| ReturnPrompt["Return Status: REQUIRES_ADDITIONAL_INPUT (AI Prompts User & Re-Invokes)"]
    DynamicSlot -->|All Fields Present| DomainSvc
    DomainSvc -->|Clears SecurityContext in finally| ReturnSuccess["Return Status: SUCCEEDED (Verified Output DTO)"]

    %% Path 2 Flow
    TunnelHub ==>|Signed Canonical Command over Outbound mTLS| ConnDaemon
    ConnDaemon --> VaultRef --> LegacyApp

    %% Path 3 Flow
    Dispatcher --> PreCheck --> AuthDecorators --> Transformer --> PublicAPI
```

---

## 6. Diagram 5: Database-Per-Service Schema Layout (`public` Control Plane + `tenant_<id>` Data Plane) & Deployment Topologies

This diagram shows how each stateful microservice (`core-platform-service`, `ai-rag-policy-service`, `integration-tunnel-service`) owns its own database where:
- **`public` schema** holds global Control Plane / Catalog tables (`@Table(schema = "public")`, migrated via `classpath:db/migration/public`).
- **`tenant_<id>` schemas** hold all tenant-isolated business and vector tables (migrated programmatically via `TenantFlywayMigrationRunner` from `classpath:db/migration/tenants`).

```mermaid
flowchart TB
    subgraph SaaSCloud["DEPLOYMENT MODEL A: MULTI-TENANT CLOUD SAAS (5 Microservices + Eureka)"]
        direction TB

        subgraph CoreDB["Database 1: core_platform_db (Owned by 2. core-platform-service)"]
            CorePublic["schema: public (Control Plane)<br/>• organizations, subscriptions, credit_wallets, credit_ledger_entries, credit_rate_cards, tenant_quotas, invoices, payment_transactions, usage_records, platform_users<br/>• Migrated via classpath:db/migration/public"]
            CoreTenantA["schema: tenant_org_a (Tenant Data Plane)<br/>• users, roles, departments, support_teams, customers, customer_identities, conversations, tickets, sla_policies, approval_requests, audit_logs<br/>• Migrated via classpath:db/migration/tenants"]
            CoreTenantB["schema: tenant_org_b (Tenant Data Plane)<br/>• Isolated Tenant Tables + flyway_schema_history"]
        end

        subgraph AIDB["Database 2: ai_knowledge_db (Owned by 3. ai-rag-policy-service)"]
            AIPublic["schema: public (Global AI Catalog & Extensions)<br/>• global_tool_definitions, pgvector & pg_trgm extensions<br/>• Migrated via classpath:db/migration/public"]
            AITenantA["schema: tenant_org_a (Tenant AI & Vector Plane)<br/>• ai_agents, ai_config_versions, knowledge_documents, knowledge_chunks (pgvector HNSW), organization_tools, tool_executions, workflows<br/>• Migrated via classpath:db/migration/tenants"]
            AITenantB["schema: tenant_org_b (Tenant AI & Vector Plane)<br/>• Isolated Tenant AI/Vector Tables + flyway_schema_history"]
        end

        subgraph IntDB["Database 3: integration_tunnel_db (Owned by 4. integration-tunnel-service)"]
            IntPublic["schema: public (Global Tunnel Metadata)<br/>• connector_cluster_nodes<br/>• Migrated via classpath:db/migration/public"]
            IntTenantA["schema: tenant_org_a (Tenant Integration Plane)<br/>• integrations, integration_mappings, connectors, connector_credentials, inbound_webhook_events<br/>• Migrated via classpath:db/migration/tenants"]
            IntTenantB["schema: tenant_org_b (Tenant Integration Plane)<br/>• Isolated Tenant Integration Tables + flyway_schema_history"]
        end
    end

    subgraph OnPremEnv["DEPLOYMENT MODEL B: PRIVATE / AIR-GAPPED ENTERPRISE DEPLOYMENT"]
        direction TB
        OnPremCluster["Same 5 Services via Docker Compose / Helm (profile: onprem)"]
        LicenseGuard["Offline Cryptographic License Verifier inside core-platform-service (Ed25519 Signed License File)"]
        LocalAI["Local On-Prem AI Stack (vLLM / Ollama LLM + Local Whisper STT + Local Piper TTS)"]
        OnPremDBs[("Customer-Hosted PostgreSQL + pgvector + Redis + Kafka/RabbitMQ + MinIO")]

        OnPremCluster --> LicenseGuard
        OnPremCluster <--> LocalAI
        OnPremCluster --> OnPremDBs
    end
```
