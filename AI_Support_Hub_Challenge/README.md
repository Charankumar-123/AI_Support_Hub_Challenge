# AI-Powered Universal Support & Service Orchestration Platform (`ai-support-hub`)

A domain-independent, multi-tenant **AI Customer Support, Voice & Digital Orchestration, and Business Action Execution Platform**. It connects to an organization's existing software via an **Embedded Support SDK (`@SupportAction`)**, **Outbound Customer-Side Connector**, or **REST/OpenAPI/MCP/SOAP Adapters** to resolve customer queries across Voice and digital channels and safely execute verified business workflows without replacing existing applications or compromising security rules.

---

## Architecture & Specification Documents

| Document | Description |
| :--- | :--- |
| **[Software Requirements Specification (SRS v2.0)](docs/requirement-docs/Universal-AI-Assisted-Support-SRS-v2.0.md)** | Complete product scope, omnichannel & Voice requirements, Tool Registry, Embedded SDK, 4-Flow Voice Auth Bridge, data model (34 entities), and 6-phase roadmap. |
| **[High-Level Design (HLD v2.0)](docs/architecture/Universal-AI-Assisted-Support-HLD.md)** | 5-Microservice + Eureka architecture blueprint, inter-service gRPC (`interservice/`) boundaries, Voice streaming sequence, SDK/Connector security flows, and Database-Per-Service (`public` + `tenant_<id>`) topology. |
| **[Low-Level Design (LLD v2.0)](docs/architecture/Universal-AI-Assisted-Support-LLD.md)** | Multi-service directory layout, SOLID mapping, LLD design patterns (Strategy/Factory, Chain of Responsibility, Centralized Saga Orchestrators, State, Template Method/Bridge, Decorator/AOP), class diagrams, and standard code contracts. |
| **[Engineering Standards (`AGENTS.md`)](AGENTS.md)** | Always-on architectural, zero-trust security, multi-tenancy, API envelope, database, and UI quality constraints enforced across the repository. |

---

## Core Platform Capabilities

- **Omnichannel & Real-Time Voice Support:** Unified customer conversations across Web Chat Widget, Flutter Mobile SDK, Email/Messaging, and full-duplex PSTN/SIP (Twilio) & In-App WebRTC (LiveKit) Voice with VAD barge-in, latency-masking filler audio, and dual Speech + DTMF keypad capture.
- **Standardized Tool Registry & Deterministic Policy Engine:** Strict separation between canonical business capabilities (`ToolDefinition`) and client execution bindings (`IntegrationMapping` / `@SupportAction`). Enforces JSON schema validation, context-bound identity injection (`$session.externalCustomerId`), pre-execution resource ownership checks, and tiered risk gates (`LOW` auto-execute, `MEDIUM` customer confirmation, `HIGH` supervisor `ApprovalRequest`, `PROHIBITED` deny).
- **Developer-First Embedded Support SDK (`ai-support-spring-boot-starter`):** Expose existing service-layer methods via `@SupportAction` in $< 15$ lines of code with startup JSON schema auto-discovery, `SupportExecutionContext`, `SecurityContextBridge` (Spring `SecurityContextHolder` hydration), `REQUIRES_ADDITIONAL_INPUT` dynamic slot filling, `X-Idempotency-Key` deduplication, and `WEBHOOK` or `OUTBOUND_TUNNEL` transport.
- **No-Code REST/OpenAPI & Private Network Connector (`ai-support-connector`):** Connect public APIs using 6 Pluggable Outbound Auth Modes or reach private/legacy networks with zero inbound firewall ports via a standalone outbound mTLS Connector with local HashiCorp Vault / environment secret resolution.
- **4-Flow Voice Authentication & Token Bridge:** Lazy step-up caller authentication supporting Client-Native OTP Bridge (Flow A), Platform OTP/PIN + Embedded SDK Context (Flow B), Service Token + Ownership Pre-Check (Flow C), and Pre-Authenticated In-App WebRTC (Flow D) — without exposing OTPs or tokens to the LLM.
- **Tenant-Isolated Hybrid RAG (`pgvector` + BM25):** Document ingestion with ClamAV antivirus scanning, semantic chunking, `PUBLIC_CUSTOMER` vs. `INTERNAL_AGENT_ONLY` access scoping, and zero-downtime version swaps.
- **Human Agent Workspace & Live Takeover:** Real-time WebSocket/STOMP inbox with `Redis Redlock` AI-to-human takeover protection, 360° customer context, AI executive summaries, executed tool history, SLA timers, and 1-click `HIGH`-risk action approvals.
- **SaaS & Private / Air-Gapped Ready:** Single unified codebase supporting Multi-Tenant Cloud SaaS and self-hosted enterprise deployments (`onprem` profile with Ed25519 offline license verification and local `vLLM` / `Ollama` / `Whisper` / `Piper` support).

---

## System Architecture (5 Core Microservices + Eureka + Client SDK/Connector)

| # | Service / Package | Database & Schema Ownership | Primary Responsibilities |
| :--- | :--- | :--- | :--- |
| **0** | **`discovery-service`** | *Stateless (In-Memory Eureka)* | Dynamic HTTP & gRPC service registry for local/VM/Docker deployments (Kubernetes DNS via `@Profile("k8s")`). |
| **1** | **`api-gateway-service`** | *Redis Cluster* | TLS 1.3 ingress, strips spoofed `X-Tenant-ID`/`X-User-ID` headers, JWT/JWKS validation, subscription `entitlements` route guard, rate limiting, and W3C `traceId` generation. |
| **2** | **`core-platform-service`** | **`core_platform_db` (PostgreSQL)**<br>• `public`: Control Plane & Credit Wallet tables<br>• `tenant_<id>`: Support & Ticket tables | IAM/RBAC (`@PreAuthorize`), Organizations, Hybrid Subscriptions + Usage Credit Wallet (`credit_wallets`, `credit_ledger_entries` with `SUCCEEDED`-only tool credit deduction & auto-recharge), **`TenantProvisioningSagaOrchestrator`**, Customers, `CustomerIdentity`, Conversations (`Redlock`), Tickets, SLAs, Agent Workspace, Notifications, and Audit Logs. |
| **3** | **`ai-rag-policy-service`** | **`ai_knowledge_db` (PostgreSQL + `pgvector`)**<br>• `public`: Global Tool Catalog<br>• `tenant_<id>`: AI, RAG & Execution tables | AI Orchestrator, Multi-LLM Router, Outbound PII Scrubber, Hybrid `pgvector` + BM25 RAG, Tool Registry, Policy Guard Chain, **`ToolExecutionSagaOrchestrator`**, and Deterministic DAG Workflow Engine. |
| **4** | **`integration-tunnel-service`** | **`integration_tunnel_db` (PostgreSQL + Redis)**<br>• `public`: Cluster metadata<br>• `tenant_<id>`: Integrations & Connectors | DMZ Tool Execution Dispatcher (`X-Idempotency-Key`, `@CircuitBreaker`, `@Retry`), 6 Outbound Auth Modes, JSONata Transformer, Outbound mTLS Tunnel Hub (Ed25519 signed commands + Redis Pub/Sub), and Inbound Webhook Receiver. |
| **5** | **`voice-streaming-service`** | **Redis Cluster** *(Encrypted Voice State)* | SIP/Twilio & LiveKit WebRTC media streaming, VAD barge-in, filler audio player, streaming STT/TTS, DTMF collector, **4-Flow Voice Auth Bridge**, and warm call transfer. |
| **SDK** | **`ai-support-spring-boot-starter`** | *Embedded in Client App* | `@SupportAction` service-layer override, startup schema auto-registration, `SecurityContextBridge`, HMAC/mTLS filter, and bulkhead execution pool. |
| **Agent** | **`ai-support-connector`** | *Customer Private Network* | Standalone outbound mTLS connector daemon with signed command verification, action allowlist, and local Vault/Env credential resolution. |

---

## Planned Repository Structure

```text
ai-support-hub/
├── docs/
│   ├── requirement-docs/
│   │   └── Universal-AI-Assisted-Support-SRS-v2.0.md
│   └── architecture/
│       ├── Universal-AI-Assisted-Support-HLD.md
│       └── Universal-AI-Assisted-Support-LLD.md
├── discovery-service/                  # 0. Spring Cloud Netflix Eureka Server
├── api-gateway-service/                # 1. Spring Cloud Gateway (Zero-Trust Auth & Routing)
├── core-platform-service/              # 2. Control Plane (public) + Support Core (tenant_<id>)
├── ai-rag-policy-service/              # 3. AI Orchestrator, pgvector RAG, Policy & Execution Saga
├── integration-tunnel-service/         # 4. DMZ Executor, 6 Auth Modes & Outbound mTLS Tunnel Hub
├── voice-streaming-service/            # 5. Real-Time SIP/WebRTC Voice & 4-Flow Auth Bridge
├── ai-support-spring-boot-starter/     # Primary Embedded Client SDK (@SupportAction)
├── ai-support-connector/               # Standalone Customer-Side Outbound Connector
├── frontend-web/                       # React 18+ Agent Workspace, Org Admin, Super Admin & Chat Widget
├── mobile-app/                         # Flutter 3.x Customer & Agent Mobile App
├── .agents/skills/                     # Workspace engineering skills
└── AGENTS.md                           # Always-on engineering & security standards
```

---

## Technology Stack

- **Backend:** Java 21, Spring Boot 3.x, Spring Cloud (Gateway, Netflix Eureka, LoadBalancer), Spring Security (OAuth2/JWT), gRPC (Protobuf over HTTP/2), Resilience4j, Flyway.
- **Databases & Storage:** PostgreSQL 16 (`pgvector` HNSW + `pg_trgm`), Redis Cluster (Redlock, Encrypted Voice/Session Store, Rate Limits, Pub/Sub), S3-Compatible Encrypted Object Storage + ClamAV Antivirus.
- **Messaging & Streaming:** Apache Kafka (Domain Events, CQRS, Immutable Compliance Audit), RabbitMQ (Async Tasks & Dead-Letter Queues), WebSocket/STOMP, SIP/Twilio & LiveKit WebRTC.
- **Frontend & Mobile:** React 18+ (TypeScript, TanStack Query, Zustand, TailwindCSS), Flutter 3.x (Dart, Riverpod/BLoC).
- **Observability:** OpenTelemetry (W3C `traceId`/`spanId`), SLF4J MDC Structured Logging, Prometheus, Grafana Tempo & Loki.

---

## Quick Start & Verification

### 1. Start Databases (Docker Compose or In-Memory Dev Mode)
```bash
# Optional: Start PostgreSQL 16 (core_platform_db, ai_knowledge_db, integration_tunnel_db) + Redis
docker compose up -d
```
*(By default in local development, each service also supports zero-config H2 PostgreSQL-compatibility mode out of the box.)*

### 2. Build & Run All Backend Unit + Saga Integration Tests
```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
mvn test -o "-Daether.enhancedLocalRepository.trackingFilename=_none_"
```

### 3. Run the Frontend Application (`frontend-web`)
```powershell
cd frontend-web
npm install
npm run dev
```

---

## Phased Development Roadmap

1. **Phase 1 — Core Multi-Tenant Support Platform & RAG Foundation:** `discovery-service`, `api-gateway-service`, `core-platform-service` (`public` + `tenant_<id>` Flyway provisioning), `ai-rag-policy-service` RAG pipeline, React Agent Workspace & Admin Console, and Web Chat Widget.
2. **Phase 2 — Tool Registry, Policy Engine & Embedded SDK:** Standardized Tool Registry, `PolicyGuardHandler` chain, `ToolExecutionSagaOrchestrator`, `integration-tunnel-service`, `ai-support-spring-boot-starter` (`@SupportAction`), and OpenAPI/REST executor (**Milestone 1 End-to-End PoC**).
3. **Phase 3 — Standalone Customer-Side Connector:** Outbound mTLS Connector binary (`ai-support-connector`), Ed25519 command signing, multi-pod Redis Pub/Sub routing, and local Vault credential resolution.
4. **Phase 4 — Real-Time Voice Support & Workflow Engine:** `voice-streaming-service` (SIP/WebRTC, VAD barge-in, filler audio, STT/TTS, DTMF, 4-Flow Voice Auth Bridge) and Deterministic DAG Workflow + Inbound Webhook Engine.
5. **Phase 5 — SaaS Commercialization, Hybrid Credit Wallet & Mobile App:** Hybrid Base Subscription tiers + `CreditWallet` (included credits, top-ups, auto-recharge, double-entry `CreditLedgerEntry` charging tool credits strictly on `SUCCEEDED` outcomes), payment gateway webhooks, and Flutter mobile support app.
6. **Phase 6 — Enterprise Private Deployment & Compliance Suite:** Helm/Docker Compose `onprem` packaging, Ed25519 offline licensing, local `vLLM`/`Whisper`/`Piper` adapters, and automated GDPR/DPDP Right-to-Erasure workflows.

---

## Engineering Standards & Workspace Skills

All development in this repository adheres to [AGENTS.md](AGENTS.md) and the modular engineering skills in `.agents/skills/`:
- `understand-codebase` — Repository analysis, topology/tenancy classification, and data-flow tracing.
- `architecture-security` — Zero-trust JWT identity, BOLA/IDOR ownership guards, threat modeling, and multi-tenant isolation.
- `springboot-distributed-backend` — SOLID layering, `interservice/` gRPC boundaries, Centralized Saga Orchestrators, Resilience4j, and `APIResponse<T>` contracts.
- `database-engineering` — Dual-schema Flyway (`public` + `tenant_<id>`), `pgvector` indexing, `FetchType.LAZY`, and mandatory pagination (`size <= 100`).
- `react-engineering` & `flutter-engineering` — Route-scoped JIT fetching, on-demand hydration, debounced inputs, and clean state management.
- `premium-ui-ux` — Coherent, accessible, production-grade visual design for workspaces and widgets.
- `testing-engineering` & `code-review` — Layered unit/integration/security verification and regression prevention.
- `advanced-engineering` — CI/CD, OpenTelemetry observability, safe migrations, and deployment readiness.
