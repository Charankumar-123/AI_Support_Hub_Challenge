# AI-Powered Universal Support & Service Orchestration Platform
## Detailed Low-Level Design (LLD), SOLID Principles & Design Patterns Specification

| Attribute | Details |
| :--- | :--- |
| **Document Version** | 2.0 (5-Service Microservices + Eureka Discovery + `public` Control Plane / `tenant_<id>` Schema Edition) |
| **Date** | 18 November 2026 |
| **Aligned Documents** | [Universal-AI-Assisted-Support-SRS-v2.0.md](file:///d:/Office/Project/ai-support-hub/docs/requirement-docs/Universal-AI-Assisted-Support-SRS-v2.0.md), [Universal-AI-Assisted-Support-HLD.md](file:///d:/Office/Project/ai-support-hub/docs/architecture/Universal-AI-Assisted-Support-HLD.md) |
| **Engineering Standards** | [AGENTS.md](file:///d:/Office/Project/ai-support-hub/AGENTS.md) |
| **Backend Stack** | Java 21, Spring Boot 3.x, Spring Cloud (Gateway, Netflix Eureka, LoadBalancer), gRPC (Protobuf over HTTP/2), Resilience4j, Flyway, PostgreSQL 16 (`pgvector`), Redis Cluster, RabbitMQ & Apache Kafka |
| **Frontend & Mobile Stack** | React 18+ (TypeScript, TanStack Query, Zustand, TailwindCSS), Flutter 3.x (Dart, Riverpod/BLoC) |

---

## Table of Contents
1. [5-Service Repository Layout, `interservice/` Isolation & Dual-Schema Flyway](#1-5-service-repository-layout-interservice-isolation--dual-schema-flyway)
2. [SOLID Principles Mapped to System Components](#2-solid-principles-mapped-to-system-components)
3. [Feature-Driven LLD Design Patterns Catalog](#3-feature-driven-lld-design-patterns-catalog)
4. [LLD Diagram 1: Policy Chain, Tool Execution Saga & Pluggable Auth Class Diagram](#4-lld-diagram-1-policy-chain-tool-execution-saga--pluggable-auth-class-diagram)
5. [LLD Diagram 2: Primary Embedded Support SDK (`@SupportAction`) Internal Class Diagram](#5-lld-diagram-2-primary-embedded-support-sdk-internal-class-diagram)
6. [LLD Diagram 3: Voice Session, 4-Flow Auth Bridge & AI Orchestration Class Diagram](#6-lld-diagram-3-voice-session-4-flow-auth-bridge--ai-orchestration-class-diagram)
7. [LLD Diagram 4: State Machines for `ToolExecution` & `Ticket` (State Pattern)](#7-lld-diagram-4-state-machines-for-toolexecution--ticket)
8. [LLD Diagram 5: Cross-Service Tenant Provisioning Saga & `public` / `tenant_<id>` Flyway Architecture](#8-lld-diagram-5-cross-service-tenant-provisioning-saga--public--tenant_id-flyway-architecture)
9. [LLD Diagram 6: Database-Per-Service Entity-Relationship Diagram (`public` vs `tenant_<id>`)](#9-lld-diagram-6-database-per-service-entity-relationship-diagram)
10. [Standard Code Contracts (Dual-Schema Routing, Envelopes, Two-Tier DTOs & SDK Invoker)](#10-standard-code-contracts-dual-schema-routing-envelopes-two-tier-dtos--sdk-invoker)

---

## 1. 5-Service Repository Layout, `interservice/` Isolation & Dual-Schema Flyway

### 1.1 Strict Layer Isolation & File Size Ceilings
Every microservice enforces unidirectional dependency flow and strict separation between external REST controllers (`controller/`) and internal service-to-service communication (`interservice/server/` and `interservice/client/`):
- `Controller / Endpoint` ($\le 100\text{--}150$ lines) $\rightarrow$ `Domain Service` ($\le 300$ lines, methods $\le 25$ lines) $\rightarrow$ `Repository / Outbound Port` (`FetchType.LAZY`, mandatory `Pageable` with `size <= 100`).

### 1.2 Multi-Service Workspace Directory Tree
```text
ai-support-hub/
├── discovery-service/                             # 0. Spring Cloud Netflix Eureka Server (HTTP & gRPC Registry)
├── api-gateway-service/                           # 1. Spring Cloud Gateway (Zero-Trust JWT, Header Strip, Entitlements, TraceId)
├── core-platform-service/                         # 2. Merged Control Plane (public) + Support Core (tenant_<id>)
│   ├── src/main/java/com/supportplatform/core/
│   │   ├── global/                                # MultiTenantConnectionProvider, PublicAndTenantFlywayConfig, GrpcTraceInterceptors, APIResponse<T>
│   │   └── modules/
│   │       ├── iam/                               # public.platform_users & tenant_<id>.users, roles, permissions
│   │       ├── tenant/                            # public.organizations + saga/TenantProvisioningSagaOrchestrator
│   │       ├── billing/                           # public.subscriptions, credit_wallets, credit_ledger_entries, credit_rate_cards, tenant_quotas, invoices, OfflineLicenseVerifier
│   │       ├── customer/                          # tenant_<id>.customers, customer_identities + interservice/server & client
│   │       ├── conversation/                      # tenant_<id>.conversations, messages, RedlockTakeover + interservice/
│   │       ├── ticket/                            # tenant_<id>.tickets, comments, attachments, sla_policies + interservice/
│   │       ├── workspace/                         # WebSocket/STOMP Broker, Agent Queues, approval_requests
│   │       ├── notification/                      # RabbitMQ async email/SMS/WhatsApp senders
│   │       └── audit/                             # tenant_<id>.audit_logs & Kafka compliance audit streamer
│   └── src/main/resources/db/migration/
│       ├── public/                                # V1__init_control_plane_tables.sql (organizations, subscriptions, quotas...)
│       └── tenants/                               # V1__init_tenant_support_tables.sql (customers, conversations, tickets...)
├── ai-rag-policy-service/                         # 3. AI Orchestrator, pgvector RAG, Tool Registry, Policy & Execution Saga
│   ├── src/main/java/com/supportplatform/ai/
│   │   ├── global/                                # MultiTenantConnectionProvider, TenantFlywayMigrationRunner, GrpcTraceInterceptors
│   │   └── modules/
│   │       ├── toolcatalog/                       # public.tool_definitions (Global Catalog) + tenant_<id>.organization_tools
│   │       ├── orchestrator/                      # AIOrchestratorService, SlotFillingEngine, PiiScrubber, MultiLlmRouter + interservice/
│   │       ├── knowledge/                         # tenant_<id>.knowledge_documents & knowledge_chunks (pgvector HNSW + BM25)
│   │       ├── policy/                            # PolicyGuardChain, OwnershipPreCheck + saga/ToolExecutionSagaOrchestrator
│   │       └── workflow/                          # tenant_<id>.workflows, workflow_executions (Deterministic DAG Engine)
│   └── src/main/resources/db/migration/
│       ├── public/                                # V1__init_extensions_and_global_tools.sql (vector, pg_trgm, tool_definitions)
│       └── tenants/                               # V1__init_tenant_ai_and_pgvector_tables.sql (ai_agents, knowledge_chunks...)
├── integration-tunnel-service/                    # 4. DMZ Tool Executor, 6 Outbound Auth Modes, SDK & Connector mTLS Hub
│   ├── src/main/java/com/supportplatform/integration/
│   │   ├── global/                                # MultiTenantConnectionProvider, TenantFlywayMigrationRunner, GrpcTraceInterceptors
│   │   └── modules/
│   │       ├── mapping/                           # tenant_<id>.integrations, integration_mappings, JsonataTransformer
│   │       ├── executor/                          # ToolExecutionDispatcher, 6 OutboundAuthStrategies + interservice/server/
│   │       ├── tunnel/                            # ConnectorTunnelHub, Ed25519CommandSigner, RedisPubSubRouter
│   │       └── webhook/                           # InboundWebhookController (HMAC-SHA256 verified)
│   └── src/main/resources/db/migration/
│       ├── public/                                # V1__init_tunnel_cluster_metadata.sql
│       └── tenants/                               # V1__init_tenant_integrations_and_connectors.sql
├── voice-streaming-service/                       # 5. Real-Time SIP/WebRTC Audio, VAD, STT/TTS, DTMF & 4-Flow Voice Auth Bridge
├── ai-support-spring-boot-starter/                # Primary Embedded Support SDK for Client Java Applications (@SupportAction)
└── ai-support-connector/                          # Standalone Customer-Side Outbound Connector Binary
```

---

## 2. SOLID Principles Mapped to System Components

| Principle | Architectural Application in This Project | Concrete Classes / Interfaces |
| :--- | :--- | :--- |
| **S — Single Responsibility (SRP)** | AI intent extraction (`ai-rag-policy-service`), deterministic policy evaluation, payload transformation, protocol transport (`integration-tunnel-service`), and ticket/audit persistence (`core-platform-service`) are isolated into cohesive classes ($\le 300$ lines per service, $\le 25$ lines per method). | `AIOrchestratorServiceImpl`, `PolicyEvaluationEngine`, `JsonataPayloadTransformer`, `ToolExecutionDispatcher`, `AuditLogServiceImpl`. |
| **O — Open/Closed (OCP)** | Adding a new integration protocol, a new client authentication scheme, a new Voice Auth flow, or a new LLM vendor requires **zero modification** to existing orchestrators or dispatchers—only a new `@Component` implementing the strategy port. | `ToolProtocolExecutor`, `OutboundAuthStrategy`, `VoiceAuthBridgeStrategy`, `LlmProviderPort`, `TicketRoutingStrategy`. |
| **L — Liskov Substitution (LSP)** | Every implementation of `ToolProtocolExecutor` (`EmbeddedSdkExecutor`, `RestOpenApiExecutor`, `ConnectorTunnelExecutor`, `McpProtocolExecutor`, `SoapExecutor`, `ReadOnlyDbExecutor`) honors the exact same contract: accepts an `ApprovedToolCommand`, respects `timeoutMs` & `idempotencyKey`, and returns a deterministic `VerifiedExecutionResult`. | `ToolProtocolExecutor.execute(ApprovedToolCommand)` always returns `VerifiedExecutionResult` (`SUCCEEDED`, `REQUIRES_ADDITIONAL_INPUT`, `FAILED`, `TIMED_OUT`). |
| **I — Interface Segregation (ISP)** | Clients never depend on methods they do not use. Tool Registry access is segregated into read-only catalog lookup for the AI Orchestrator vs. schema registration for the Embedded SDK startup sync vs. admin CRUD. | `ToolCatalogQueryPort`, `ToolSchemaRegistrationPort`, `ToolAdminCommandService`. |
| **D — Dependency Inversion (DIP)** | High-level domain services and Saga Orchestrators depend exclusively on domain ports and `interservice/client/*` interfaces—never directly on third-party HTTP/gRPC stubs or vendor SDKs. | Constructor-injected interfaces via `@RequiredArgsConstructor`. |

---

## 3. Feature-Driven LLD Design Patterns Catalog

| Design Pattern | Problem Solved in This Platform | Key Classes & Location |
| :--- | :--- | :--- |
| **1. Strategy + Factory Pattern** | Dynamically selecting the execution protocol (`EMBEDDED_SDK`, `REST`, `CONNECTOR`, `MCP`, `SOAP`), outbound auth adapter (Modes 1–6), Voice Auth flow (Flows A–D), LLM provider, or Ticket routing algorithm per tenant config. | `ToolProtocolExecutor` + `ToolExecutorFactory` (`integration-tunnel-service`); `VoiceAuthBridgeStrategy` (`voice-streaming-service`); `LlmProviderPort` (`ai-rag-policy-service`). |
| **2. Chain of Responsibility Pattern** | Enforcing sequential, deterministic security gates on every AI-requested tool call (`Schema` $\rightarrow$ `Context Injection` $\rightarrow$ `Caller Verification` $\rightarrow$ `Ownership Pre-Check` $\rightarrow$ `Risk Tier Gate`). | `PolicyGuardHandler` chain (`ai-rag-policy-service`). |
| **3. Centralized Saga Orchestrator Pattern (In-Service)** | Coordinating multi-service distributed transactions with explicit compensating rollback steps **without needing a separate Saga server**:<br>• **Saga 1:** Provisioning `tenant_<id>` schemas across all 3 service DBs (`core-platform-service`).<br>• **Saga 2:** Coordinating tool execution with `integration-tunnel-service` and ticket/approval creation in `core-platform-service` (`ai-rag-policy-service`). | `TenantProvisioningSagaOrchestrator` (`core-platform-service/modules/tenant/saga/`); `ToolExecutionSagaOrchestrator` (`ai-rag-policy-service/modules/policy/saga/`). |
| **4. State Pattern** | Managing deterministic lifecycle transitions and preventing illegal state jumps in `ToolExecution`, `Ticket`, and `VoiceCallSession`. | `ToolExecutionStateHandler`, `TicketLifecycleState`. |
| **5. Template Method + Bridge Pattern** | Standardizing the invariant execution lifecycle inside the **Client Embedded SDK** while bridging host-specific `SecurityContext` hydration and service-layer invocation. | `AbstractSupportActionInvoker` + `SecurityContextBridge` (`ai-support-spring-boot-starter`). |
| **6. Decorator + AOP Aspect Pattern** | Wrapping storage, gRPC clients, LLM calls, and sensitive endpoints with Antivirus scanning, PII redaction, Resilience4j circuit breaking, W3C trace propagation, and immutable compliance audit logging. | `ClamAvScanningStorageDecorator`, `PiiRedactingLlmDecorator`, `GrpcClientTraceInterceptor`, `@AuditSensitiveAccess` Aspect. |
| **7. Observer / Domain Event Pattern** | Decoupling core transactions from asynchronous side effects via `@TransactionalEventListener(phase = AFTER_COMMIT)`, Kafka domain streams, and RabbitMQ task queues. | `TenantProvisionedEvent`, `ToolExecutionCompletedEvent`, `TicketEscalatedEvent`. |

---

## 4. LLD Diagram 1: Policy Chain, Tool Execution Saga & Pluggable Auth Class Diagram

This diagram shows how **`ai-rag-policy-service`** runs the **Chain of Responsibility (`PolicyGuardHandler`)** and **`ToolExecutionSagaOrchestrator`**, invoking **`integration-tunnel-service`** over resilient gRPC (`interservice/`) to execute tools via the **Strategy + Factory Pattern**.

```mermaid
classDiagram
    direction TB

    %% ==========================================
    %% SERVICE 3: ai-rag-policy-service
    %% ==========================================
    class AIOrchestratorServiceImpl {
        -ToolCatalogQueryPort toolCatalogPort
        -PolicyEvaluationEngine policyEngine
        -ToolExecutionSagaOrchestrator executionSaga
        -LlmProviderRouter llmRouter
        +processCustomerTurn(TurnRequest request) APIResponse~TurnResponseDto~
    }

    class PolicyEvaluationEngine {
        -List~PolicyGuardHandler~ guardChain
        +evaluate(ToolInvocationProposal proposal, VerifiedSessionContext session) PolicyDecision
    }

    class PolicyGuardHandler {
        <<interface>>
        +getOrder() int
        +evaluate(ToolInvocationContext ctx, PolicyGuardChain chain) PolicyDecision
    }

    class JsonSchemaValidationGuard {
        +evaluate(ToolInvocationContext ctx, PolicyGuardChain chain) PolicyDecision
    }

    class ContextBoundParameterGuard {
        +evaluate(ToolInvocationContext ctx, PolicyGuardChain chain) PolicyDecision
    }

    class CallerVerificationLevelGuard {
        +evaluate(ToolInvocationContext ctx, PolicyGuardChain chain) PolicyDecision
    }

    class ResourceOwnershipPreCheckGuard {
        -IntegrationExecutionGrpcClient integrationGrpcClient
        +evaluate(ToolInvocationContext ctx, PolicyGuardChain chain) PolicyDecision
    }

    class RiskTierDecisionGuard {
        +evaluate(ToolInvocationContext ctx, PolicyGuardChain chain) PolicyDecision
    }

    class ToolExecutionSagaOrchestrator {
        -ToolExecutionRepository executionRepo
        -IntegrationExecutionGrpcClient integrationGrpcClient
        -CoreSupportGrpcClient coreSupportGrpcClient
        +executeApprovedToolSaga(ApprovedToolCommand cmd) VerifiedExecutionResult
        -compensateOnExecutionFailure(ToolExecution exec, String reason) void
    }

    %% ==========================================
    %% SERVICE 4: integration-tunnel-service
    %% ==========================================
    class IntegrationExecutionGrpcServerImpl {
        -ToolExecutionDispatcher dispatcher
        +executeTool(GrpcExecuteToolRequest req, StreamObserver obs) void
        +verifyResourceOwnership(GrpcPreCheckRequest req, StreamObserver obs) void
    }

    class ToolExecutionDispatcher {
        -ToolExecutorFactory executorFactory
        +dispatch(ApprovedToolCommand command) VerifiedExecutionResult
    }

    class ToolExecutorFactory {
        -Map~IntegrationType, ToolProtocolExecutor~ executors
        +getExecutor(IntegrationType type) ToolProtocolExecutor
    }

    class ToolProtocolExecutor {
        <<interface>>
        +supports() IntegrationType
        +execute(ApprovedToolCommand command) VerifiedExecutionResult
    }

    class EmbeddedSdkExecutor {
        -SdkHmacSigner hmacSigner
        -ConnectorTunnelHub tunnelHub
        +execute(ApprovedToolCommand command) VerifiedExecutionResult
    }

    class RestOpenApiExecutor {
        -OutboundAuthStrategyFactory authFactory
        -JsonataPayloadTransformer transformer
        +execute(ApprovedToolCommand command) VerifiedExecutionResult
    }

    class ConnectorTunnelExecutor {
        -ConnectorTunnelHub tunnelHub
        -Ed25519CommandSigner commandSigner
        +execute(ApprovedToolCommand command) VerifiedExecutionResult
    }

    class OutboundAuthStrategyFactory {
        -Map~AuthStrategyType, OutboundAuthStrategy~ strategies
        +getStrategy(AuthStrategyType type) OutboundAuthStrategy
    }

    class OutboundAuthStrategy {
        <<interface>>
        +supports() AuthStrategyType
        +decorateRequest(MutableHttpRequest req, IntegrationAuthConfig cfg, VerifiedSessionContext session) void
    }

    AIOrchestratorServiceImpl --> PolicyEvaluationEngine
    AIOrchestratorServiceImpl --> ToolExecutionSagaOrchestrator
    PolicyEvaluationEngine --> PolicyGuardHandler
    PolicyGuardHandler <|.. JsonSchemaValidationGuard
    PolicyGuardHandler <|.. ContextBoundParameterGuard
    PolicyGuardHandler <|.. CallerVerificationLevelGuard
    PolicyGuardHandler <|.. ResourceOwnershipPreCheckGuard
    PolicyGuardHandler <|.. RiskTierDecisionGuard

    ToolExecutionSagaOrchestrator ==> IntegrationExecutionGrpcServerImpl : "gRPC over HTTP/2 (interservice/)"
    IntegrationExecutionGrpcServerImpl --> ToolExecutionDispatcher
    ToolExecutionDispatcher --> ToolExecutorFactory
    ToolExecutorFactory --> ToolProtocolExecutor
    ToolProtocolExecutor <|.. EmbeddedSdkExecutor
    ToolProtocolExecutor <|.. RestOpenApiExecutor
    ToolProtocolExecutor <|.. ConnectorTunnelExecutor
    RestOpenApiExecutor --> OutboundAuthStrategyFactory
    OutboundAuthStrategyFactory --> OutboundAuthStrategy
```

---

## 5. LLD Diagram 2: Primary Embedded Support SDK (`@SupportAction`) Internal Class Diagram

```mermaid
classDiagram
    direction TB

    class StartupActionScanner {
        -ApplicationContext springContext
        -JsonSchemaGenerator schemaGenerator
        -SchemaSyncClient syncClient
        +onApplicationEvent(ContextRefreshedEvent event) void
        -scanSupportControllers() List~SupportActionMetadata~
        -computeSchemaHash(List~SupportActionMetadata~ actions) String
    }

    class SupportActionDescriptor {
        -String actionName
        -RiskLevel riskLevel
        -boolean requiresConfirmation
        -Object targetBean
        -Method targetMethod
        -JsonNode inputJsonSchema
        -JsonNode outputJsonSchema
    }

    class AbstractSupportActionInvoker {
        <<abstract>>
        -SdkSignatureVerifier signatureVerifier
        -SdkIdempotencyStore idempotencyStore
        -SecurityContextBridge securityContextBridge
        -ExecutorService bulkheadThreadPool
        +invokeAction(SignedSdkRequest request) SupportActionResult~Object~
        #verifySignatureAndTimestamp(SignedSdkRequest request) void
        #checkIdempotency(String idempotencyKey) Optional~SupportActionResult~
        #executeTargetMethod(SupportExecutionContext ctx, Map~String,Object~ args)* SupportActionResult~Object~
    }

    class ReflectiveSupportActionInvoker {
        -Map~String, SupportActionDescriptor~ registry
        #executeTargetMethod(SupportExecutionContext ctx, Map~String,Object~ args) SupportActionResult~Object~
    }

    class SecurityContextBridge {
        <<interface>>
        +hydrateContext(SupportExecutionContext supportContext) void
        +clearContext() void
    }

    class SpringSecurityContextBridgeImpl {
        -SupportCustomerUserDetailsResolver userDetailsResolver
        +hydrateContext(SupportExecutionContext supportContext) void
        +clearContext() void
    }

    class SupportCustomerUserDetailsResolver {
        <<interface>>
        +loadPrincipalByExternalCustomerId(String verifiedCustomerId) Object
        +findCustomerByPhone(String phoneNumber) Optional~String~
    }

    class SupportExecutionContext {
        -String tenantId
        -String verifiedCustomerId
        -String conversationId
        -ChannelType channel
        -VerificationLevel verificationLevel
        -String idempotencyKey
        -String traceId
    }

    class SupportActionResult~T~ {
        -ExecutionStatus status
        -T data
        -List~MissingFieldPrompt~ missingFields
        -String errorCode
        -String errorMessage
        +success(T data)$ SupportActionResult~T~
        +requiresAdditionalInput(MissingFieldPrompt prompt)$ SupportActionResult~T~
        +failure(String code, String msg)$ SupportActionResult~T~
    }

    StartupActionScanner --> SupportActionDescriptor
    AbstractSupportActionInvoker <|-- ReflectiveSupportActionInvoker
    ReflectiveSupportActionInvoker --> SupportActionDescriptor
    AbstractSupportActionInvoker --> SecurityContextBridge
    SecurityContextBridge <|.. SpringSecurityContextBridgeImpl
    SpringSecurityContextBridgeImpl --> SupportCustomerUserDetailsResolver
    AbstractSupportActionInvoker --> SupportExecutionContext
    AbstractSupportActionInvoker --> SupportActionResult
```

---

## 6. LLD Diagram 3: Voice Session (`voice-streaming-service`), 4-Flow Auth Bridge & LLM Gateway Class Diagram

```mermaid
classDiagram
    direction TB

    class VoiceStreamOrchestrator {
        -SttStreamPort sttPort
        -TtsStreamPort ttsPort
        -DtmfInputCollector dtmfCollector
        -VoiceAuthBridgeRouter authBridgeRouter
        -AiOrchestratorGrpcClient aiGrpcClient
        +onAudioFrame(String callSid, byte[] pcmFrame) void
        +onDtmfDigit(String callSid, char digit) void
        +onBargeInDetected(String callSid) void
        +triggerFillerAudio(String callSid, String fillerPrompt) void
    }

    class VoiceAuthBridgeRouter {
        -Map~VoiceAuthFlowType, VoiceAuthBridgeStrategy~ strategies
        -EncryptedSessionTokenStore sessionStore
        +initiateStepUpVerification(VoiceCallSession session) VerificationPrompt
        +verifyCallerInput(VoiceCallSession session, String spokenOrDtmfCode) VoiceVerificationOutcome
    }

    class VoiceAuthBridgeStrategy {
        <<interface>>
        +getFlowType() VoiceAuthFlowType
        +sendChallenge(VoiceCallSession session) VerificationPrompt
        +verifyChallenge(VoiceCallSession session, String secretInput) VoiceVerificationOutcome
    }

    class FlowAClientNativeOtpBridge {
        -IntegrationExecutionGrpcClient integrationGrpcClient
        +sendChallenge(VoiceCallSession session) VerificationPrompt
        +verifyChallenge(VoiceCallSession session, String secretInput) VoiceVerificationOutcome
    }

    class FlowBPlatformOtpSdkBridge {
        -CoreSupportGrpcClient coreGrpcClient
        +sendChallenge(VoiceCallSession session) VerificationPrompt
        +verifyChallenge(VoiceCallSession session, String secretInput) VoiceVerificationOutcome
    }

    class FlowCServiceTokenOwnershipBridge {
        -CoreSupportGrpcClient coreGrpcClient
        +sendChallenge(VoiceCallSession session) VerificationPrompt
        +verifyChallenge(VoiceCallSession session, String secretInput) VoiceVerificationOutcome
    }

    class FlowDPreAuthenticatedWebRtcBridge {
        -JwtTokenValidator tokenValidator
        +sendChallenge(VoiceCallSession session) VerificationPrompt
        +verifyChallenge(VoiceCallSession session, String secretInput) VoiceVerificationOutcome
    }

    VoiceStreamOrchestrator --> VoiceAuthBridgeRouter
    VoiceAuthBridgeRouter --> VoiceAuthBridgeStrategy
    VoiceAuthBridgeStrategy <|.. FlowAClientNativeOtpBridge
    VoiceAuthBridgeStrategy <|.. FlowBPlatformOtpSdkBridge
    VoiceAuthBridgeStrategy <|.. FlowCServiceTokenOwnershipBridge
    VoiceAuthBridgeStrategy <|.. FlowDPreAuthenticatedWebRtcBridge
```

---

## 7. LLD Diagram 4: State Machines for `ToolExecution` & `Ticket` (State Pattern)

```mermaid
stateDiagram-v2
    [*] --> REQUESTED : AI Selects Registered Tool

    REQUESTED --> REJECTED : Schema Invalid / Prohibited / Ownership Mismatch
    REQUESTED --> AWAITING_VERIFICATION : Session Unverified (Voice/Chat Step-Up Required)
    REQUESTED --> AWAITING_CONFIRMATION : Verified + Risk == MEDIUM
    REQUESTED --> AWAITING_HUMAN_APPROVAL : Verified + Risk == HIGH
    REQUESTED --> APPROVED : Verified + Risk == LOW

    AWAITING_VERIFICATION --> AWAITING_CONFIRMATION : OTP/PIN Verified (Risk == MEDIUM)
    AWAITING_VERIFICATION --> AWAITING_HUMAN_APPROVAL : OTP/PIN Verified (Risk == HIGH)
    AWAITING_VERIFICATION --> APPROVED : OTP/PIN Verified (Risk == LOW)
    AWAITING_VERIFICATION --> REJECTED : Max OTP Retries Exceeded

    AWAITING_CONFIRMATION --> APPROVED : Customer Confirms Within TTL
    AWAITING_CONFIRMATION --> EXPIRED : Confirmation TTL (15m) Elapsed
    AWAITING_CONFIRMATION --> REJECTED : Customer Declines

    AWAITING_HUMAN_APPROVAL --> APPROVED : Supervisor Approves Request
    AWAITING_HUMAN_APPROVAL --> REJECTED : Supervisor Rejects Request

    APPROVED --> EXECUTING : Dispatched to integration-tunnel-service with X-Idempotency-Key
    EXECUTING --> REQUIRES_ADDITIONAL_INPUT : SDK Returns Conditional Missing Field (e.g. Prepaid Refund Type)
    REQUIRES_ADDITIONAL_INPUT --> EXECUTING : Customer Supplies Missing Field
    EXECUTING --> SUCCEEDED : Integration Returns Verified 2xx Success
    EXECUTING --> TIMED_OUT : Exceeds Timeout & Retries Exhausted (Saga Escalates to Ticket in core-platform-service)
    EXECUTING --> FAILED : Integration Returns Error (Saga Escalates to Ticket in core-platform-service)

    SUCCEEDED --> [*]
    REJECTED --> [*]
    EXPIRED --> [*]
    TIMED_OUT --> [*]
    FAILED --> [*]
```

---

## 8. LLD Diagram 5: Cross-Service Tenant Provisioning Saga & `public` / `tenant_<id>` Flyway Architecture

When a new organization subscribes, **`TenantProvisioningSagaOrchestrator`** inside **`core-platform-service`** coordinates creating and migrating the `tenant_<id>` schema across all 3 stateful microservice databases (`core_platform_db`, `ai_knowledge_db`, and `integration_tunnel_db`), with deterministic compensating rollbacks if any step fails.

```mermaid
sequenceDiagram
    autonumber
    participant Billing as BillingModule (core-platform-service)
    participant Saga as TenantProvisioningSagaOrchestrator (core-platform-service)
    participant CoreDB as core_platform_db (public + tenant_<id>)
    participant AISvc as 3. ai-rag-policy-service (gRPC)
    participant AIDB as ai_knowledge_db (public + tenant_<id>)
    participant IntSvc as 4. integration-tunnel-service (gRPC)
    participant IntDB as integration_tunnel_db (public + tenant_<id>)

    Billing->>Saga: startProvisioningSaga(orgRegistrationId, tenantKey="org_acme")
    Saga->>CoreDB: Step 1: INSERT INTO public.organizations (status='PROVISIONING')
    Saga->>CoreDB: Step 2: TenantFlywayMigrationRunner("tenant_org_acme", "classpath:db/migration/tenants")
    Saga->>CoreDB: Step 3: Seed tenant_org_acme (Roles, Departments, SupportTeams, SlaPolicies, OrgAdmin)

    Saga->>AISvc: Step 4 (gRPC): ProvisionTenantAiSchema(tenantKey="org_acme")
    AISvc->>AIDB: TenantFlywayMigrationRunner("tenant_org_acme") -> Creates ai_agents, knowledge_chunks (pgvector)
    AISvc-->>Saga: AI Schema & Default AIAgent v1 Provisioned

    Saga->>IntSvc: Step 5 (gRPC): ProvisionTenantIntegrationSchema(tenantKey="org_acme")
    IntSvc->>IntDB: TenantFlywayMigrationRunner("tenant_org_acme") -> Creates integrations, mappings, connectors
    alt Step 5 Fails
        IntSvc-->>Saga: gRPC Error
        Saga->>AISvc: Compensating gRPC: RollbackTenantAiSchema("tenant_org_acme")
        Saga->>CoreDB: Compensating Action: DROP SCHEMA tenant_org_acme CASCADE & Mark status='PROVISION_FAILED'
    else All Steps Succeed
        IntSvc-->>Saga: Integration Schema Provisioned
        Saga->>CoreDB: Step 6: UPDATE public.organizations SET status='ACTIVE'
        Saga-->>Billing: Publish Kafka TenantActivatedEvent
    end
```

---

## 9. LLD Diagram 6: Database-Per-Service Entity-Relationship Diagram (`public` vs `tenant_<id>`)

```mermaid
erDiagram
    %% =========================================================
    %% DB 1: core_platform_db (2. core-platform-service)
    %% =========================================================
    PUBLIC_ORGANIZATION ||--o{ PUBLIC_SUBSCRIPTION : "public schema"
    PUBLIC_ORGANIZATION ||--|| PUBLIC_CREDIT_WALLET : "public schema"
    PUBLIC_CREDIT_WALLET ||--o{ PUBLIC_CREDIT_LEDGER_ENTRY : "double-entry ledger"
    PUBLIC_ORGANIZATION ||--|| PUBLIC_TENANT_QUOTA : "public schema"
    PUBLIC_ORGANIZATION ||--o{ TENANT_DEPARTMENT : "provisions tenant_<id>"
    TENANT_DEPARTMENT ||--o{ TENANT_SUPPORT_TEAM : "tenant_<id> schema"
    TENANT_CUSTOMER ||--o{ TENANT_CUSTOMER_IDENTITY : "tenant_<id> schema"
    TENANT_CUSTOMER ||--o{ TENANT_CONVERSATION : "tenant_<id> schema"
    TENANT_CONVERSATION ||--o| TENANT_VOICE_CALL_SESSION : "tenant_<id> schema"
    TENANT_CUSTOMER ||--o{ TENANT_TICKET : "tenant_<id> schema"
    TENANT_TICKET ||--o{ TENANT_APPROVAL_REQUEST : "tenant_<id> schema"

    %% =========================================================
    %% DB 2: ai_knowledge_db (3. ai-rag-policy-service)
    %% =========================================================
    PUBLIC_TOOL_DEFINITION ||--o{ TENANT_ORGANIZATION_TOOL : "public -> tenant_<id>"
    TENANT_AI_AGENT ||--o{ TENANT_AI_CONFIG_VERSION : "tenant_<id> schema"
    TENANT_KNOWLEDGE_DOCUMENT ||--o{ TENANT_KNOWLEDGE_CHUNK : "tenant_<id> pgvector"
    TENANT_ORGANIZATION_TOOL ||--o{ TENANT_TOOL_EXECUTION : "tenant_<id> schema"

    %% =========================================================
    %% DB 3: integration_tunnel_db (4. integration-tunnel-service)
    %% =========================================================
    TENANT_INTEGRATION ||--o{ TENANT_INTEGRATION_MAPPING : "tenant_<id> schema"
    TENANT_INTEGRATION ||--o{ TENANT_CONNECTOR : "tenant_<id> schema"

    PUBLIC_ORGANIZATION {
        uuid id PK "schema: public"
        varchar tenant_key UK
        varchar name
        varchar status "PROVISIONING | ACTIVE | SUSPENDED"
        varchar default_timezone
        bigint version
        timestamptz created_at
    }

    PUBLIC_SUBSCRIPTION {
        uuid id PK "schema: public"
        uuid organization_id FK
        varchar plan_code
        bigint included_monthly_credits
        jsonb entitlements
        varchar status
        timestamptz current_period_end
    }

    PUBLIC_CREDIT_WALLET {
        uuid id PK "schema: public"
        uuid organization_id FK
        bigint available_credits
        bigint reserved_credits
        boolean auto_recharge_enabled
        bigint auto_recharge_threshold
        bigint auto_recharge_amount
        bigint version
        timestamptz updated_at
    }

    PUBLIC_CREDIT_LEDGER_ENTRY {
        uuid id PK "schema: public"
        uuid wallet_id FK
        varchar entry_type "PLAN_GRANT | TOP_UP_PURCHASE | AUTO_RECHARGE | USAGE_DEBIT | FAILURE_RESERVATION_RELEASE"
        bigint credit_delta
        bigint balance_after
        varchar usage_category "AI_TURN | TOOL_EXECUTION_SUCCEEDED | VOICE_MINUTE | OTP_SMS | RAG_INDEX"
        varchar idempotency_key UK
        varchar trace_id
        timestamptz created_at
    }

    TENANT_CUSTOMER {
        uuid id PK "schema: tenant_<id>"
        varchar internal_code UK
        varchar full_name
        varchar primary_phone
        varchar primary_email
        jsonb custom_attributes
        bigint version
        timestamptz created_at
    }

    TENANT_TICKET {
        uuid id PK "schema: tenant_<id>"
        varchar ticket_number UK
        uuid customer_id FK
        uuid conversation_id FK
        uuid department_id FK
        uuid support_team_id FK
        uuid assigned_agent_id FK
        varchar priority "LOW | MEDIUM | HIGH | CRITICAL"
        varchar status "NEW | OPEN | IN_PROGRESS | WAITING_FOR_CUSTOMER | RESOLVED | CLOSED"
        bigint version
        timestamptz created_at
    }

    PUBLIC_TOOL_DEFINITION {
        uuid id PK "schema: public (ai_knowledge_db)"
        varchar name UK
        varchar category
        varchar default_risk_level "LOW | MEDIUM | HIGH | PROHIBITED"
        boolean requires_confirmation
        jsonb llm_input_schema
        jsonb context_bound_params
        jsonb ownership_precheck_rule
        int timeout_ms
    }

    TENANT_KNOWLEDGE_CHUNK {
        uuid id PK "schema: tenant_<id> (ai_knowledge_db)"
        uuid document_id FK
        int chunk_index
        text content
        varchar visibility_scope "PUBLIC_CUSTOMER | INTERNAL_AGENT_ONLY"
        vector_1536 embedding "pgvector HNSW index"
        tsvector search_tsv "GIN full-text index"
        timestamptz created_at
    }

    TENANT_TOOL_EXECUTION {
        uuid id PK "schema: tenant_<id> (ai_knowledge_db)"
        uuid conversation_id
        uuid organization_tool_id FK
        varchar idempotency_key UK
        varchar status "REQUESTED | AWAITING_VERIFICATION | AWAITING_CONFIRMATION | APPROVED | EXECUTING | REQUIRES_ADDITIONAL_INPUT | SUCCEEDED | FAILED"
        jsonb sanitized_input
        jsonb verified_output
        int latency_ms
        varchar trace_id
        bigint version
        timestamptz created_at
    }

    TENANT_INTEGRATION_MAPPING {
        uuid id PK "schema: tenant_<id> (integration_tunnel_db)"
        uuid integration_id FK
        varchar tool_name
        varchar execution_mode "EMBEDDED_SDK | REST_OPENAPI | CONNECTOR | MCP | SOAP"
        varchar auth_strategy "SDK_HMAC | USER_JWT | CLIENT_OTP | OAUTH2 | CUSTOM_LOGIN | HMAC_KEY"
        jsonb request_transform_template
        jsonb response_transform_template
        bigint version
    }
```

---

## 10. Standard Code Contracts (Dual-Schema Routing, Envelopes, Two-Tier DTOs & SDK Invoker)

### 10.1 Dual-Schema (`public` Control Plane + `tenant_<id>` Data Plane) Flyway & Connection Provider
Control Plane entities explicitly declare `@Table(name = "organizations", schema = "public")`, while Tenant Data Plane entities have no schema hardcoded and resolve dynamically against `tenant_<id>` via `SchemaPerTenantConnectionProvider`:

```java
package com.supportplatform.core.global.config;

@Component
@Slf4j
@RequiredArgsConstructor
public class TenantFlywayMigrationRunner implements ApplicationRunner {

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        // 1. Migrate Control Plane / Global Catalog tables in 'public' schema
        migrateSchema("public", "classpath:db/migration/public");

        // 2. Migrate all existing 'tenant_%' schemas using tenant-specific scripts
        List<String> tenantSchemas = jdbcTemplate.queryForList(
            "SELECT schema_name FROM information_schema.schemata WHERE schema_name LIKE 'tenant_%'",
            String.class
        );
        for (String tenantSchema : tenantSchemas) {
            migrateSchema(tenantSchema, "classpath:db/migration/tenants");
        }
    }

    public void migrateSchema(String schemaName, String migrationLocation) {
        log.info("Running Flyway migration for schema={}, location={}", schemaName, migrationLocation);
        Flyway.configure()
            .dataSource(dataSource)
            .schemas(schemaName)
            .defaultSchema(schemaName)
            .locations(migrationLocation)
            .baselineOnMigrate(true)
            .table("flyway_schema_history")
            .load()
            .migrate();
    }
}
```

### 10.2 Control Plane Entity (`public` Schema) vs. Tenant Entity (`tenant_<id>` Schema)
```java
// 1. Control Plane Entity: Explicitly pinned to 'public' schema
@Entity
@Table(name = "organizations", schema = "public")
@Getter @Setter
public class OrganizationEntity extends CommonAuditEntity {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_key", nullable = false, unique = true, length = 64)
    private String tenantKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private OrganizationStatus status;
}

// 2. Tenant Data Plane Entity: Resolved dynamically inside 'tenant_<id>' schema
@Entity
@Table(name = "tickets")
@Getter @Setter
public class TicketEntity extends CommonAuditEntity {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "ticket_number", nullable = false, unique = true, length = 32)
    private String ticketNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private CustomerEntity customer;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private TicketStatus status;
}
```
