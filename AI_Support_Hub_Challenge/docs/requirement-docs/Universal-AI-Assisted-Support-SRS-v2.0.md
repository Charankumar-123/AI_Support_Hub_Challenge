# AI-Powered Universal Support & Service Orchestration Platform
## Software Requirements Specification (SRS) — Complete Architectural Edition

| Attribute | Details |
| :--- | :--- |
| **Document Version** | 2.0 (Comprehensive Gap-Resolved & SDK/Voice-Enhanced Edition) |
| **Date** | 17 November 2026 |
| **Status** | Approved Product & Technical Requirements Baseline |
| **Product Type** | Multi-Tenant Cloud SaaS + Private / On-Premises Enterprise Deployment |
| **Category** | AI-Powered Customer Support, Voice & Digital Orchestration, and Business Action Execution |
| **Supersedes** | Version 1.0 (`Universal AI-Assisted Support.docx`, 14 November 2026) |

---

## Table of Contents
1. [Executive Summary](#1-executive-summary)
2. [Product Objectives & Success Criteria](#2-product-objectives--success-criteria)
3. [Target Customers & Industry Use Cases](#3-target-customers--industry-use-cases)
4. [User Roles, RBAC & Access Management](#4-user-roles-rbac--access-management)
5. [Core Functional Modules](#5-core-functional-modules)
6. [AI Agent & Orchestration Engine](#6-ai-agent--orchestration-engine)
7. [Standardized Tool Registry & Transformation Engine](#7-standardized-tool-registry--transformation-engine)
8. [Integration Management & Primary Embedded SDK Architecture](#8-integration-management--primary-embedded-sdk-architecture)
9. [Secure Customer-Side Connector Architecture](#9-secure-customer-side-connector-architecture)
10. [Universal Client API Security & On-Behalf-Of (OBO) Architecture](#10-universal-client-api-security--on-behalf-of-obo-architecture)
11. [AI Action Authorization, Risk Management & Concurrency Controls](#11-ai-action-authorization-risk-management--concurrency-controls)
12. [Voice Support Module & Voice Authentication Bridge](#12-voice-support-module--voice-authentication-bridge)
13. [Knowledge Base & Retrieval-Augmented Generation (RAG)](#13-knowledge-base--retrieval-augmented-generation-rag)
14. [Human Agent Workspace & Real-Time Collaboration](#14-human-agent-workspace--real-time-collaboration)
15. [Deterministic Workflow, Inbound Webhooks & Automation Engine](#15-deterministic-workflow-inbound-webhooks--automation-engine)
16. [Subscription, Metering & Billing Management](#16-subscription-metering--billing-management)
17. [Deployment Models (SaaS & Private / Air-Gapped)](#17-deployment-models-saas--private--air-gapped)
18. [Administration, Observability & Monitoring](#18-administration-observability--monitoring)
19. [Security, Privacy, AI Safety & Compliance Requirements](#19-security-privacy-ai-safety--compliance-requirements)
20. [Non-Functional Requirements & Engineering Standards](#20-non-functional-requirements--engineering-standards)
21. [High-Level System Architecture & Topology Classification](#21-high-level-system-architecture--topology-classification)
22. [Complete Logical Data Model (ERD Specification)](#22-complete-logical-data-model-erd-specification)
23. [End-to-End Operational Scenarios](#23-end-to-end-operational-scenarios)
24. [MVP Scope & Phased Development Roadmap](#24-mvp-scope--phased-development-roadmap)
25. [Out of Scope for Initial MVP](#25-out-of-scope-for-initial-mvp)
26. [Key Product Risks & Engineering Mitigations](#26-key-product-risks--engineering-mitigations)
27. [Core Architectural Decisions & Resolved Design Questions](#27-core-architectural-decisions--resolved-design-questions)
28. [First Technical Milestone (End-to-End Proof of Concept)](#28-first-technical-milestone-end-to-end-proof-of-concept)
29. [Final Product Definition](#29-final-product-definition)

---

## 1. Executive Summary

### 1.1 Project Overview
The **AI-Powered Universal Support & Service Orchestration Platform** is a domain-independent, multi-tenant customer support and service orchestration platform designed to help organizations manage customer queries, support requests, operational tasks, and business workflows through a unified omnichannel interface.

The platform combines:
- AI-powered conversational support across web, mobile, and messaging channels.
- First-class real-time Voice support with step-up caller authentication.
- Intelligent ticket and SLA management.
- Automated, policy-governed business task execution.
- Organization-isolated Knowledge-Base management and Retrieval-Augmented Generation (RAG).
- Low-friction integration with existing business applications via an **Embedded Support SDK (Service-Layer Override)**, **Customer-Side Outbound Connector**, and **REST/OpenAPI/MCP/SOAP Adapters**.
- Seamless human-agent support, live takeover, and approval escalation.
- Multi-tenant Cloud SaaS deployment and Private / On-Premises deployment from a single unified codebase.

**Core Objective:** The objective is not simply to build another ticketing application or standalone AI chatbot. The objective is to create an **intelligent support and execution layer** that connects to an organization's existing software, understands customer requests across voice and chat, verifies customer identity, identifies the appropriate business capability, executes approved operations in the customer's existing application, and communicates the verified outcome.

### 1.2 Problem Statement
Organizations across different industries rely on heterogeneous software systems to manage core operations:

| Industry | Existing Business Systems |
| :--- | :--- |
| **Hospitality** | Hotel Property Management Systems (PMS), room booking, housekeeping, POS |
| **E-Commerce** | Order Management Systems (OMS), inventory, warehouse, logistics/delivery, payments |
| **Healthcare** | Hospital Information Management Systems (HIMS/HIS), EHR/EMR, lab & appointment systems |
| **Banking & Fintech** | Core banking, customer management, card/account & transaction systems |
| **Education** | Student Information Systems (SIS), LMS, admission and fee systems |
| **Retail & Enterprise IT** | POS, ERP, CRM, ITSM, identity & access management |

Existing support mechanisms suffer from fundamental limitations:
1. Customer support depends heavily on manual human agent intervention.
2. Customers wait in long queues for routine queries and simple actions (e.g., checking status, cancelling an order, rescheduling an appointment).
3. Support agents manually toggle ("swivel-chair") across multiple disconnected internal applications.
4. Repetitive operational tasks consume high agent headcount and time.
5. Existing chat/ticket tools do not understand or execute the organization's actual business workflows.
6. Voice support (IVR/call centers) and digital support (chat/email/tickets) operate in disconnected silos.
7. Integrating AI safely with existing applications fails because every client has different API security models, private networks, and data schemas.

### 1.3 Product Vision
Provide a universal, intelligent support layer that organizations integrate with their existing software **without replacing their core business applications or rewriting their existing security rules**.

Organizations can:
- Use the platform as their complete end-to-end support solution.
- Expose approved service-layer operations in minutes using a lightweight **Embedded SDK** or connect existing REST/OpenAPI/private APIs via a **Customer-Side Connector**.
- Automate routine customer queries and transactional support operations safely.
- Deliver a unified support experience across Voice, Web Chat, Mobile, and Email.
- Deploy in the public cloud (Multi-Tenant SaaS) or entirely within their own private infrastructure.

---

## 2. Product Objectives & Success Criteria

### 2.1 Primary Objectives
1. Build a **domain-independent** support and service orchestration platform.
2. Dramatically reduce human involvement in repetitive informational and transactional support requests.
3. Enable AI agents to execute **approved business operations** deterministically and safely.
4. Provide a unified architecture across real-time Voice and digital channels.
5. Standardize business capabilities via a **Platform Tool Registry** decoupled from client-specific execution protocols.
6. Minimize client integration effort through a **Code-First Embedded SDK** (direct service-layer invocation with auto-schema discovery) alongside no-code **OpenAPI/REST** and **Outbound Connector** options.
7. Solve heterogeneous client authentication and **Voice caller identity verification** in a standard, repeatable way across all clients.
8. Enforce strict multi-tenant data isolation, zero-trust authorization, and immutable auditability.
9. Allow organizations to configure custom workflows, risk policies, SLAs, and approval gates.
10. Guarantee smooth human-in-the-loop takeover whenever AI cannot safely or confidently resolve a request.

### 2.2 Success Criteria
- A customer organization can onboard without replacing its existing business software or rewriting its frontend API security.
- Developers can expose an existing business service method to the AI in $< 15$ lines of code using the **Embedded SDK**, or map existing REST/OpenAPI endpoints via configuration.
- The AI accurately selects registered business capabilities and never invents endpoints, SQL queries, or unauthorized parameters.
- Voice callers and chat users are cryptographically or deterministically verified before any customer-specific read/write operation is executed.
- The platform never reports an action as completed unless the underlying integration returns a verified success state.
- Private deployments operate autonomously without requiring continuous connectivity to the public SaaS control plane.

---

## 3. Target Customers & Industry Use Cases

The platform core is **100% domain-agnostic**. Industry behavior is achieved through configurable capability packs, knowledge bases, and workflows.

### 3.1 Hospitality
- **Customer Requests:** Request room service, report an AC/maintenance issue, request extra towels, check booking details, request late checkout, report housekeeping issues.
- **Approved AI Actions:** Retrieve booking/room details (`get_booking`), create room-service order (`create_room_service_request`), dispatch housekeeping task (`create_housekeeping_request`), log maintenance ticket (`create_maintenance_request`), escalate unresolved guest complaints.

### 3.2 E-Commerce
- **Customer Requests:** "Where is my order?", "Cancel my order", "Change my delivery address", "Request a return/replacement", "Report a missing item", "Check my refund status".
- **Approved AI Actions:** Retrieve order and shipment tracking (`get_order`, `get_order_status`), initiate eligible order cancellation (`cancel_order`), update unshipped delivery address (`update_delivery_address`), create return RMA (`create_return`), check payment/refund status (`check_refund_status`).

### 3.3 Healthcare
- **Customer Requests:** Check appointment details, reschedule an appointment, ask about hospital departments/doctors, report patient portal issues, check if a lab report is ready for download.
- **Approved AI Actions:** Retrieve appointment (`get_appointment`), reschedule via authorized HIS workflow (`reschedule_appointment`), check report availability status (`check_report_status`), create technical support ticket, route clinical inquiries to hospital staff.
- **Mandatory Healthcare Guardrail:** Patient Health Information (PHI) and clinical operations require strict step-up verification and audit logging. **The AI must never independently make clinical decisions, interpret lab values as a medical diagnosis, provide medical advice, or execute clinical actions outside explicitly authorized administrative workflows.**

### 3.4 Internal IT Support (ITSM)
- **Customer Requests:** "I cannot log in", "My account is locked", "I need access to the Finance module", "My VPN/application is failing".
- **Approved AI Actions:** Check account status (`get_account_status`), trigger approved self-service password reset/unlock workflow (`initiate_password_reset`), create access approval request (`request_module_access`), route complex incidents to L2/L3 IT queues.

---

## 4. User Roles, RBAC & Access Management

Access control is enforced via zero-trust Role-Based Access Control (`@PreAuthorize` / fine-grained permission authorities) combined with Tenant, Department, Team, and Resource ownership scoping.

### 4.1 Platform-Level Roles (SaaS Control Plane)

| Role | Scope | Core Responsibilities |
| :--- | :--- | :--- |
| **Platform Super Admin** | Global Platform | Full governance of platform configuration, global tool catalog, security policies, and admin accounts. |
| **Platform Operations Admin** | Global Platform | Monitor infrastructure health, connector clusters, LLM gateway latency, queues, and system alerts. |
| **Subscription Admin** | Global Platform | Manage subscription plans, pricing tiers, billing cycles, invoices, quotas, and enterprise licenses. |
| **Platform Support Agent** | Global Platform | Provide technical onboarding and troubleshooting support to subscribed tenant organizations (via audited, time-bound tenant support access). |

### 4.2 Organization-Level Roles (Tenant Data Plane)

| Role | Scope | Core Responsibilities |
| :--- | :--- | :--- |
| **Organization Admin** | Tenant-Wide | Manage organization profile, departments, users, roles, channels, billing, and global tenant settings. |
| **AI Configuration Admin** | Tenant-Wide | Configure AI personas, prompts, confidence thresholds, guardrails, model routing, and tool enablement. |
| **Integration Admin** | Tenant-Wide | Configure Embedded SDK keys, OpenAPI/REST mappings, Customer-Side Connectors, auth strategies, and test integrations. |
| **Knowledge Manager** | Tenant / Dept | Upload, version, chunk, review, and publish knowledge documents and FAQs. |
| **Support Manager** | Tenant / Dept | Configure support teams, queues, SLA policies, business hours, workflows, and routing rules. |
| **Supervisor** | Dept / Team | Monitor live team queues, SLA breaches, voice call escalations, and approve/reject `HIGH`-risk AI action requests. |
| **Support Agent** | Assigned Queues | Handle assigned tickets and live chat/voice takeovers, view AI summaries, and resolve customer issues. |
| **End Customer** | Self-Service Only | Interact via Voice, Chat, or Email; view own tickets/conversations; confirm `MEDIUM`-risk actions on own resources. |

---

## 5. Core Functional Modules

### 5.1 Organization and Tenant Management
- **Capabilities:** Organization self-registration and enterprise provisioning, unique `tenant_id` assignment, organization profile & branding, custom business hours & timezone configuration, channel management, user/role management, department & queue hierarchy, subscription & quota management, and tenant lifecycle states (`PROVISIONING`, `ACTIVE`, `SUSPENDED`, `GRACE_PERIOD`, `DEACTIVATED`).
- **Strict Tenant Isolation:** Every organization has isolated customer records, identity mappings, tickets, conversations, voice recordings, knowledge documents & vector embeddings, AI configurations, tool permissions, integration credentials, and audit logs.
- **Configurable Database Isolation Tiers:**
  - **Standard SaaS Tier (Shared-Schema Discriminator):** Shared PostgreSQL database with mandatory non-null `tenant_id` column, composite B-Tree indexes prefixed with `tenant_id`, and automatic Hibernate tenant filters.
  - **Enterprise / Regulated Tier (Schema-Per-Tenant):** Isolated `tenant_<identifier>` PostgreSQL schema per organization (with `public` schema 100% empty of business data) managed via programmatic `TenantFlywayMigrationRunner`, or dedicated database instances.

### 5.2 Customer and Contact Management
- **Omnichannel Profile Unification:** Maintain customer profiles (`Customer`) independently of channel, storing verified phone numbers, email addresses, preferred language, timezone, and custom organization attributes (JSONB).
- **External Identity Mapping (`CustomerIdentity`):** Map internal platform customer IDs (e.g., `CUS-10001`) to one or more external system identifiers (e.g., `OMS_CUSTOMER_ID: CUSTOMER-8821`, `HIS_PATIENT_MRN: PAT-44910`, `AUTH_SUB: usr_99x`) with verification status (`UNVERIFIED`, `SESSION_VERIFIED`, `OTP_VERIFIED`, `PIN_VERIFIED`) and verification timestamp.

### 5.3 Ticket Management & SLA Engine
- **Creation Sources:** Manual agent creation, AI automated creation, Voice call interaction, Web/Mobile chat, Email ingestion, and Inbound External Webhooks.
- **Configurable Lifecycle State Machine:** Default lifecycle:
  `NEW` $\rightarrow$ `OPEN` $\rightarrow$ `IN_PROGRESS` $\rightarrow$ `WAITING_FOR_CUSTOMER` $\rightarrow$ `WAITING_FOR_APPROVAL` $\rightarrow$ `WAITING_FOR_EXTERNAL_SYSTEM` $\rightarrow$ `RESOLVED` $\rightarrow$ `CLOSED` (with configurable reopen transitions).
- **Routing & Queue Assignment:** Assign tickets to specific Departments, `SupportTeam` queues, or individual `SupportAgent` users via configurable strategies (**Round-Robin**, **Least-Active-Load**, **Skill/Language Match**, and **Priority Tiering**).
- **Rich Collaboration:** Public customer replies, private internal agent notes (`is_internal = true`), secure file/image attachments (`TicketAttachment` served via pre-signed URLs after antivirus scan), ticket merging (`DUPLICATE_OF`), and parent-child/related ticket linking (`TicketLink`).
- **SLA & Business Hours Engine:**
  - Configurable `SlaPolicy` per priority and category (`First Response Time`, `Resolution Time`).
  - Timezone-aware `BusinessHoursCalendar` and holiday schedules per organization/department.
  - Automatic SLA clock pausing when status is `WAITING_FOR_CUSTOMER`.
  - Automated escalation triggers at configurable thresholds (e.g., 80% warning notification, 100% breach escalation to Supervisor).

### 5.4 Conversation Management
- **Unified Interaction Model:** Every customer touchpoint (Web Chat, Mobile In-App Chat, Voice Call, Email, WhatsApp/Messaging, Embedded Widget) is tracked as a `Conversation` containing ordered `ConversationMessage` records, channel metadata, sentiment/intent tags, AI action references, and rolling AI summaries.
- **Ticket Decoupling:** Informational conversations resolved immediately by AI (e.g., *"What are your checkout timings?"*) complete as `RESOLVED_BY_AI` without cluttering the ticket queue, unless the tenant workflow mandates ticket logging for all interactions.

---

## 6. AI Agent & Orchestration Engine

### 6.1 Core AI Capabilities
- Natural-Language Understanding (NLU), intent detection, and structured entity extraction.
- Multi-turn context management and dynamic slot-filling (asking clarifying questions when required tool parameters are missing).
- Tenant-isolated RAG knowledge retrieval with source citations.
- Constrained tool/function selection strictly from the organization's active, context-permitted tool subset.
- Multi-step workflow initiation, conversation summarization, sentiment/frustration detection, and seamless human escalation.
- Multi-provider LLM Gateway (`ModelProviderStrategy`) supporting OpenAI, Anthropic, Google Gemini, Azure OpenAI, and local OpenAI-compatible endpoints (`vLLM` / `Ollama`) with automatic circuit-breaker failover and token metering.

### 6.2 Deterministic AI Processing Flow
```mermaid
sequenceDiagram
    autonumber
    actor Customer
    participant GW as Channel / Voice Gateway
    participant Orch as AI Orchestrator
    participant Policy as Policy & Ownership Engine
    participant Exec as Tool / SDK Executor
    participant App as Client Application (SDK / API)

    Customer->>GW: "I want to cancel order ORD-123"
    GW->>Orch: Normalized Message + Verified Session Context
    Orch->>Orch: Load Conversation, Tenant AI Config & Allowed Tools
    Orch->>Orch: Detect Intent = CANCEL_ORDER, Extract orderId = "ORD-123"
    Orch->>Policy: Request Tool Execution: cancel_order(orderId="ORD-123")
    Policy->>Policy: 1. Validate JSON Schema & Context-Bound Customer Identity
    Policy->>Policy: 2. Check Customer Verification Level (Step-Up OTP if Voice/Unverified)
    Policy->>Policy: 3. Evaluate Risk Policy (MEDIUM -> Requires Confirmation)
    Policy-->>Orch: Status = AWAITING_CONFIRMATION (Prompt Customer)
    Orch-->>Customer: "Please confirm: would you like to cancel order ORD-123? And may I know the reason?"
    Customer->>GW: "Yes, cancel it because I ordered by mistake."
    GW->>Orch: Confirmation + reason = "Ordered by mistake"
    Orch->>Policy: Confirmed Execution (PendingExecutionId, reason)
    Policy->>Exec: Dispatch Approved Action + SupportExecutionContext + X-Idempotency-Key
    Exec->>App: Invoke @SupportAction("cancel_order") or Mapped REST Endpoint
    App-->>Exec: Verified Result: { status: "SUCCESS", refundAmount: 45.00 }
    Exec-->>Policy: Record ToolExecution = SUCCEEDED & AuditLog
    Policy-->>Orch: Verified Execution Output
    Orch-->>Customer: "Your order ORD-123 has been cancelled. A refund of $45.00 has been initiated."
```

### 6.3 Strict Prohibition of Arbitrary AI Execution
The AI model is treated as an **untrusted reasoning component** and must **never**:
- Generate or execute arbitrary SQL queries or shell commands.
- Invent URLs, API endpoints, or call unregistered tools.
- Supply or override security context fields (`tenantId`, `verifiedCustomerId`, `roles`).
- Bypass risk policies, confirmation gates, or ownership checks.
- Report that a mutation succeeded before `ToolExecution` reaches `SUCCEEDED`.

### 6.4 Versioned AI Configuration
Each organization can configure and version (`AIConfigVersion` with instant one-click rollback):
- Agent name, persona, tone, and supported languages.
- Organization business context and system instructions.
- Enabled tools (`OrganizationTool`), RAG knowledge scopes, and confidence thresholds.
- Escalation triggers, maximum clarification turns, and response boundary rules.

---

## 7. Standardized Tool Registry & Transformation Engine

### 7.1 Separation of Business Capability vs. Execution Implementation
The platform enforces a strict architectural boundary between:
1. **`ToolDefinition` (What the AI wants to accomplish):** Canonical or custom capability definition owned by the Tool Registry (e.g., `cancel_order`, `reschedule_appointment`, `create_housekeeping_request`).
2. **`IntegrationMapping` / `@SupportAction` (How the client's system executes it):** The organization-specific binding to an Embedded SDK handler, REST endpoint, SOAP operation, MCP tool, or Connector command.

### 7.2 Standard Industry Capability Catalog (Pre-Built Templates)
- **E-Commerce:** `get_customer`, `get_order`, `get_order_status`, `cancel_order`, `create_return`, `update_delivery_address`, `check_payment_status`, `check_refund_status`.
- **Healthcare:** `get_patient`, `get_appointment`, `reschedule_appointment`, `cancel_appointment`, `check_report_status`.
- **Hospitality:** `get_booking`, `get_room_details`, `create_room_service_request`, `create_housekeeping_request`, `create_maintenance_request`.
- **Generic Support & IT:** `create_ticket`, `update_ticket`, `get_ticket_status`, `assign_ticket`, `escalate_ticket`, `get_account_status`, `initiate_password_reset`.
- **Custom Organization Capabilities:** Organizations can also define custom `ToolDefinition` schemas governed by the same risk and approval engine.

### 7.3 Complete Tool Definition & Parameter Binding Structure
Parameters are explicitly split into **`LLM_EXTRACTED`** (extracted from conversation) and **`SESSION_CONTEXT`** (injected deterministically by the Policy Engine from verified session state—never controllable by the LLM):

```json
{
  "toolId": "tool_ecom_cancel_order_v1",
  "name": "cancel_order",
  "version": "1.0.0",
  "category": "ECOMMERCE",
  "description": "Cancel an existing customer order if eligible for cancellation",
  "riskLevel": "MEDIUM",
  "requiresCustomerConfirmation": true,
  "confirmationTtlSeconds": 900,
  "requiresVerifiedIdentity": "OTP_OR_AUTHENTICATED_SESSION",
  "idempotent": true,
  "timeoutMs": 5000,
  "retryPolicy": {
    "maxAttempts": 2,
    "backoffMs": 500,
    "retryableStatuses": ["TIMEOUT", "HTTP_502", "HTTP_503", "HTTP_504"]
  },
  "contextBoundParameters": {
    "verifiedCustomerId": "$session.externalCustomerId",
    "tenantId": "$session.tenantId",
    "channel": "$session.channel"
  },
  "llmInputSchema": {
    "type": "object",
    "properties": {
      "orderId": { "type": "string", "description": "Unique order identifier, e.g., ORD-123" },
      "reason": { "type": "string", "description": "Customer's stated reason for cancellation" },
      "refundDestination": {
        "type": "string",
        "enum": ["ORIGINAL_PAYMENT_METHOD", "STORE_WALLET"],
        "description": "Optional refund destination if required for prepaid orders"
      }
    },
    "required": ["orderId", "reason"]
  },
  "ownershipPreCheck": {
    "enabled": true,
    "preCheckTool": "get_order",
    "assertionExpression": "preCheckResult.customerId == $session.externalCustomerId"
  }
}
```

### 7.4 Request / Response Payload Transformation Engine (For Non-SDK REST/SOAP APIs)
When connecting to existing REST/SOAP APIs whose payloads differ from the canonical tool schema, `IntegrationMapping` supports:
- **Request Mapping:** Path/query/header templating, JSON template projection (JSONata / JMESPath / Mustache), and enum translation tables (e.g., mapping `"Changed mind"` $\rightarrow$ `"CODE_04"`).
- **Response Projection & PII Scrubbing:** Extracting only the fields declared in `outputSchema` and masking sensitive attributes (PAN, SSN, raw tokens, internal stack traces) *before* passing the result back to the AI Orchestrator.

---

## 8. Integration Management & Primary Embedded SDK Architecture

### 8.1 Integration Philosophy
To maximize adoption and eliminate client security friction, the platform provides a tiered integration model led by the **Embedded Support SDK (Service-Layer Override)** for engineering teams that control their application codebase, complemented by **No-Code OpenAPI/REST**, **Customer-Side Connector**, and **MCP/SOAP Adapters** for legacy or third-party systems.

```mermaid
flowchart TD
    ToolDef["Standardized ToolDefinition (cancel_order)"]
    ExecEngine["Platform Tool Execution Engine"]
    ToolDef --> ExecEngine

    ExecEngine --> SDKExec["1. Primary: Embedded Support SDK Executor (Direct Service-Layer Override)"]
    ExecEngine --> ConnExec["2. Customer-Side Connector Executor (Private / On-Prem Networks)"]
    ExecEngine --> RestExec["3. Direct REST / OpenAPI Executor"]
    ExecEngine --> McpExec["4. MCP / SOAP / Approved DB Stored-Proc Executor"]
```

### 8.2 Method A (Primary Recommended Path): Embedded Support SDK with Service-Layer Override
Instead of relying on the client's frontend REST controllers (and fighting their frontend JWT filters, CSRF tokens, or session cookies), the platform provides drop-in **Embedded Support SDKs** (`ai-support-spring-boot-starter` for Java, plus Node.js/TypeScript, Python, and .NET SDKs).

#### How the Embedded SDK Works:
1. **Dedicated Platform-Secured Endpoint or Outbound Tunnel:**
   - The SDK automatically registers a dedicated internal route (`/internal/ai-support/v1/execute`) or opens an outbound WebSocket/gRPC tunnel (`support.sdk.transport: WEBHOOK | OUTBOUND_TUNNEL`) to the platform.
   - The SDK authenticates requests coming from the AI Platform using **HMAC-SHA256 request signatures (`X-Support-Signature`, `X-Support-Timestamp`, `X-Idempotency-Key`) or mutual TLS (mTLS)**—completely independent of the client's frontend security filter chain.
2. **Service-Layer Override (`@SupportAction`):**
   - The client developer implements thin handler methods annotated with `@SupportAction` (or overrides generated capability interfaces) and calls their internal **Service Layer** (`orderService.cancelOrder(...)`) directly.
3. **Automatic Schema Discovery at Startup (Zero Manual Schema Typing):**
   - At application boot, the SDK inspects all `@SupportAction` methods and DTOs via reflection/type introspection, computes a **Schema Hash**, and automatically publishes/updates the exact input and output JSON schemas in the Platform Tool Registry.

```java
// Client Application Code using ai-support-spring-boot-starter
@SupportController
@RequiredArgsConstructor
public class EcommerceSupportActions {

    private final OrderService orderService;

    @SupportAction(
        name = "cancel_order",
        description = "Cancel an existing customer order",
        riskLevel = RiskLevel.MEDIUM,
        requiresConfirmation = true
    )
    public SupportActionResult<CancelOrderDto> cancelOrder(
            SupportExecutionContext context, // Cryptographically verified customerId, channel, traceId
            @SupportParam(required = true, description = "Order reference ID") String orderId,
            @SupportParam(required = true, description = "Cancellation reason") String reason,
            @SupportParam(required = false, description = "Refund destination for prepaid orders") String refundDestination
    ) {
        // 1. Dynamic conditional input check (if order is prepaid and refundDestination was not provided yet)
        if (orderService.isPrepaid(orderId) && refundDestination == null) {
            return SupportActionResult.requiresAdditionalInput(
                MissingFieldPrompt.enumField(
                    "refundDestination",
                    List.of("ORIGINAL_PAYMENT_METHOD", "STORE_WALLET"),
                    "Since this is a prepaid order, please ask the customer whether they prefer the refund to their original payment method or store wallet."
                )
            );
        }

        // 2. Call internal service layer directly using verified customer ID from context
        CancelOrderDto summary = orderService.cancelOrderForCustomer(
            context.getVerifiedCustomerId(),
            orderId,
            reason,
            refundDestination
        );
        return SupportActionResult.success(summary);
    }
}
```

#### Mandatory Built-In Safeguards in the Embedded SDK (Handling All 7 Edge Cases):
1. **`SecurityContextBridge` (ThreadLocal / Spring Security Hydration):**
   - Many existing service-layer methods internally call `SecurityContextHolder.getContext().getAuthentication()` or rely on JPA `@LastModifiedBy` auditing.
   - Before invoking the `@SupportAction` method, the SDK's `SecurityContextBridge` automatically resolves the client's `UserDetails`/`Principal` for `context.getVerifiedCustomerId()`, populates `SecurityContextHolder`, and clears it in a `finally` block.
2. **Guaranteed `SupportExecutionContext`:**
   - Every SDK method receives a tamper-proof `SupportExecutionContext` containing `verifiedCustomerId`, `tenantId`, `conversationId`, `channel` (`VOICE`, `WEB_CHAT`, etc.), `verificationLevel` (`OTP_VERIFIED`, `SESSION_VERIFIED`), `idempotencyKey`, and W3C `traceId`.
3. **Dynamic Slot-Filling via `REQUIRES_ADDITIONAL_INPUT`:**
   - When a service method discovers at runtime that an additional field is required based on database state (e.g., prepaid vs. COD order), returning `SupportActionResult.requiresAdditionalInput(...)` instructs the AI Orchestrator to ask the customer for that specific field and re-invoke the SDK method.
4. **Dual Transport Mode (`WEBHOOK` vs. `OUTBOUND_TUNNEL`):**
   - Public cloud client apps can use `mode: WEBHOOK`.
   - Internal/private apps behind NAT, corporate firewalls, or strict WAFs set `mode: OUTBOUND_TUNNEL`—the SDK establishes an outbound persistent mTLS connection to the platform, requiring **zero inbound firewall ports**.
5. **Built-In Idempotency & Bulkhead Thread Isolation:**
   - The SDK automatically deduplicates retries using `X-Idempotency-Key` and executes support actions on a dedicated, bounded thread pool so AI traffic spikes never starve the client's primary web server threads.
6. **Startup Schema Versioning & Drift Detection:**
   - If a developer modifies a `@SupportAction` method signature in a new release, the SDK registers a new schema version on startup and alerts the Integration Admin if breaking required parameters were added.

### 8.3 Method B: OpenAPI & Direct REST Integration
- Organizations upload an OpenAPI 3.x / Swagger spec or configure REST endpoints directly.
- The platform parses paths, HTTP methods, and schemas; suggests mappings to standard Tool Registry capabilities; and allows admins to configure request/response transformations and auth strategies.
- **Safety Gate:** Discovered endpoints remain in `DRAFT / UNAPPROVED` status until explicitly reviewed, tested with non-destructive probes, and published by an Integration Admin.

### 8.4 Method C: Standalone Customer-Side Connector
- For legacy, closed-source, or third-party on-premises applications where the client cannot embed an SDK inside the application source code (see Section 9).

### 8.5 Method D: MCP, SOAP & Approved Read-Only / Stored-Procedure Database Adapters
- **MCP Adapter:** Connects to existing Model Context Protocol servers as an optional adapter and maps discovered MCP tools into the platform's Policy Engine.
- **SOAP Adapter:** Translates canonical JSON tool calls into WSDL/SOAP XML envelopes.
- **Database Adapter:** Strictly limited to read-only `SELECT` views or explicitly allowlisted stored procedures (PostgreSQL, MySQL, SQL Server, Oracle) with query timeouts and row caps. Unrestricted `INSERT/UPDATE/DELETE` or AI-generated SQL is strictly prohibited.

---

## 9. Secure Customer-Side Connector Architecture

### 9.1 Purpose & Deployment Targets
For organizations running private applications where embedding the code-level SDK is not possible, the platform provides a standalone, lightweight **Support Connector** binary packaged as:
- Docker container (`docker-compose` ready).
- Kubernetes Helm chart (with HA replica support).
- Linux `systemd` service / Windows Service binary.

### 9.2 Connector Communication & Multi-Pod Routing Architecture
```mermaid
flowchart LR
    subgraph SaaS["SaaS Platform Cluster"]
        Orch["AI Orchestrator & Policy Engine"]
        Signer["Command Signer (Ed25519 / RS256)"]
        Bus["Redis Pub/Sub / Kafka Command Bus"]
        GW1["Connector Gateway Pod 1"]
        GW2["Connector Gateway Pod 2"]
    end

    subgraph CustNet["Customer Private Network (No Inbound Ports)"]
        Conn["Support Connector Agent"]
        Vault["Local Secret Store (Env / HashiCorp Vault / AWS SM)"]
        InternalAPI["Internal REST / SOAP / Legacy App"]
    end

    Orch --> Signer
    Signer --> Bus
    Bus --> GW1 & GW2
    Conn == "Outbound mTLS / HTTP2 (gRPC / WebSocket)" ==> GW1
    Conn --> Vault
    Conn --> InternalAPI
```

### 9.3 Security & Operational Guarantees
1. **Outbound-Only mTLS Tunnel:** The Connector initiates an outbound TLS 1.3 / mTLS connection (supporting corporate HTTP `CONNECT` proxies) to the Platform Connector Gateway. No inbound firewall ports are opened in the customer network.
2. **Cryptographically Signed Commands:** Every execution request is signed by the Platform Policy Engine (`signature`, `command_id`, `tenant_id`, `tool_name`, `expires_at` $\le 30\text{s}$, `idempotency_key`). The Connector verifies the signature and checks its local **Action Allowlist** before executing.
3. **Local-Only Credential Resolution:** Actual API keys, database passwords, or internal OAuth secrets never leave the customer environment. The SaaS platform stores only a logical secret reference (e.g., `vault://secret/data/erp#api_key` or `env://HIS_AUTH_TOKEN`), which the Connector resolves locally at execution time.
4. **No Remote Shell:** The Connector only executes pre-registered declarative adapters—never arbitrary shell commands or dynamic scripts.

---

## 10. Universal Client API Security & On-Behalf-Of (OBO) Architecture

When invoking a client application on behalf of an end user, the platform supports **6 Standardized Authentication & Identity Propagation Modes** so every client architecture is supported cleanly:

| Mode | Integration Type | How Authentication & Customer Authorization Work |
| :--- | :--- | :--- |
| **Mode 1: Embedded SDK (`SupportExecutionContext` + `SecurityContextBridge`)** | Embedded SDK (`WEBHOOK` or `OUTBOUND_TUNNEL`) | Platform verifies the user (via Web Session or Voice OTP) and sends an HMAC/mTLS-signed `SupportExecutionContext(verifiedCustomerId)`. The SDK hydrates the client's internal `SecurityContext` and invokes the service layer directly. |
| **Mode 2: End-User JWT Pass-Through** | Direct REST / OpenAPI (Web & Mobile Apps) | Host web/mobile app passes the logged-in user's active JWT to the support widget. Platform caches it in encrypted Redis session state (hidden from LLM) and forwards `Authorization: Bearer <user_jwt>` directly to the client's API. |
| **Mode 3: Client-Native OTP Handshake Bridge** | Voice & Unauthenticated Chat $\rightarrow$ Client REST API | Platform triggers the client's existing `POST /send-otp` and `POST /verify-otp` APIs during the conversation/call, captures the real **End-User JWT** returned by the client's backend, and uses it for subsequent workflow API calls. |
| **Mode 4: OAuth 2.0 (`client_credentials` or RFC 8693 Token Exchange)** | Enterprise API Gateways (Kong, Apigee, Keycloak, Auth0) | Platform fetches/caches OAuth2 tokens or exchanges a signed customer identity assertion for a short-lived user-scoped token via RFC 8693 (`act_as`). |
| **Mode 5: Declarative Custom Login Handshake** | Legacy ERPs / Custom REST APIs | Platform executes a configured pre-auth login request (`POST /api/login`), extracts the session token/cookie via JSONPath (`$.data.token`), caches it until TTL, and auto-refreshes on `401 Unauthorized`. |
| **Mode 6: Service Credential + Policy Engine Ownership Guard** | API Key / HMAC / Basic Auth / Connector | Platform authenticates with a shared Service Credential, injects `verifiedCustomerId` from `SESSION_CONTEXT`, and runs a mandatory **Pre-Execution Ownership Check** (`get_order(id)` $\rightarrow$ assert `order.customerId == session.verifiedCustomerId`) before calling any mutation endpoint. |

---

## 11. AI Action Authorization, Risk Management & Concurrency Controls

### 11.1 Configurable Risk Classification Matrix

| Risk Level | Example Operations | Mandatory Execution Policy |
| :--- | :--- | :--- |
| **LOW** | `get_order_status`, `get_booking`, `check_report_status` | Automatic execution once caller/session identity meets the tool's read verification policy. |
| **MEDIUM** | `cancel_order`, `update_delivery_address`, `reschedule_appointment` | Requires verified customer identity + explicit **Customer Confirmation** (bound to a pending `ToolExecution` ID with a 15-minute TTL). |
| **HIGH** | High-value payment refund, waive fees, sensitive account/clinical change | Requires verified customer identity + Customer Confirmation + **Human Supervisor/Agent Approval** (`ApprovalRequest`). |
| **PROHIBITED** | Unregistered operations, cross-customer data access, raw SQL | Always denied at the Policy Engine boundary and logged as a security event. |

### 11.2 Tool Execution State Machine
Every tool invocation with external side effects is persisted as a `ToolExecution` state machine:
`REQUESTED` $\rightarrow$ `AWAITING_VERIFICATION` $\rightarrow$ `AWAITING_CONFIRMATION` $\rightarrow$ `AWAITING_HUMAN_APPROVAL` $\rightarrow$ `APPROVED` $\rightarrow$ `EXECUTING` $\rightarrow$ `REQUIRES_ADDITIONAL_INPUT` / `SUCCEEDED` / `FAILED` / `TIMED_OUT` / `REJECTED` / `EXPIRED`.

### 11.3 Concurrency & Race-Condition Controls
1. **AI vs. Human Takeover Lock:** Conversations are protected by a distributed lock (`Redis Redlock` keyed by `conv_lock:<tenant_id>:<conversation_id>`). When a Human Agent clicks **Take Over Conversation**, the active AI generation/tool turn is immediately signalled via `CancellationToken` so AI and Human never send conflicting responses or duplicate tool calls.
2. **Deterministic Confirmation Binding:** When a `MEDIUM`-risk action enters `AWAITING_CONFIRMATION`, it generates a `pending_execution_id` with a strict expiry (`confirmationTtlSeconds`). If the customer asks unrelated questions before confirming, the orchestrator explicitly verifies which pending action is being confirmed.

---

## 12. Voice Support Module & Voice Authentication Bridge

### 12.1 Real-Time Streaming Voice Architecture
Voice is a first-class channel sharing the same AI Orchestrator, Tool Registry, Policy Engine, and Ticketing core as digital channels, engineered specifically for low-latency telephony (SIP / PSTN via Twilio, Vonage, Plivo, or Exotel) and In-App WebRTC (LiveKit / WebRTC).

```mermaid
flowchart LR
    Caller["Caller (PSTN / SIP / WebRTC)"] <-->|Full-Duplex Audio + DTMF| VoiceGW["Voice Streaming Gateway (VAD & Barge-In)"]
    VoiceGW -->|Streaming Audio| STT["Streaming Speech-to-Text (Deepgram / Whisper)"]
    VoiceGW -->|Keypad Tones| DTMF["DTMF Collector (OTP / PIN / Order ID)"]
    STT & DTMF --> VoiceState["Voice Session State Machine & Auth Bridge"]
    VoiceState <--> Orch["AI Orchestrator & Policy Engine"]
    Orch <--> SDK["Client Embedded SDK / Workflow API"]
    Orch -->|Response Stream + Filler Prompts| TTS["Low-Latency Streaming TTS"]
    TTS --> VoiceGW
    VoiceGW -->|Warm SIP / WebRTC Transfer + Summary| Agent["Human Agent Softphone"]
```

### 12.2 Voice-Specific Functional & UX Requirements
- **Full-Duplex Streaming & Barge-In (Interruption Handling):** Voice Activity Detection (VAD) immediately stops TTS playback when the caller interrupts or corrects the AI mid-sentence.
- **Latency Masking (Filler Audio During Tool Execution):** Before dispatching an external SDK/API tool call that may take 1–4 seconds, the Voice Gateway immediately emits a natural acknowledgment (*"One moment while I check your order details..."*) so the caller never experiences dead air.
- **Dual-Channel Input (Speech + DTMF Keypad):** Callers can either speak alphanumeric/numeric inputs or enter them via phone keypad (`DTMF`) for OTPs, Support PINs, phone numbers, and booking/order IDs.
- **Warm Call Transfer to Human Agents:** When escalating a voice call, the platform performs a warm SIP/WebRTC transfer to an available human agent queue while displaying the live transcript, customer profile, verified status, and AI summary on the agent's screen before they answer.
- **Consent & Recording Compliance:** Configurable automated call-recording disclosure/consent prompt at call start, with PII/PCI audio/transcript redaction.

### 12.3 Standard Voice Caller Verification & Client API Token Bridging
Because a regular phone caller has no browser session or `Bearer <user_jwt>`, the Voice Module implements **Lazy Step-Up Authentication** (never prompting for OTP on general FAQs; stepping up only when a protected tool is requested) using **4 Standard Voice Auth Flows**:

1. **Flow A — Client-Native OTP Bridge (For Clients with Existing Mobile OTP Login APIs):**
   - Platform identifies caller's phone number (via ANI or voice prompt) and calls the client's existing `POST /auth/send-otp`.
   - Caller speaks the OTP or enters it via **DTMF keypad (`1234#`)**.
   - Platform calls the client's `POST /auth/verify-otp`, receives the **client's native End-User JWT**, binds it to the encrypted `VoiceCallSession` in Redis, and passes it to all client workflow APIs for the remainder of the call.
2. **Flow B — Platform Voice OTP/PIN + Embedded SDK (`SupportExecutionContext`):**
   - Platform sends an SMS/WhatsApp OTP (or validates the caller's 4-digit Support TPIN) to verify the caller's identity (`CUSTOMER-8821`).
   - Platform invokes the client's **Embedded SDK (`@SupportAction`)** passing `SupportExecutionContext(verifiedCustomerId = "CUSTOMER-8821", channel = VOICE, verificationLevel = OTP_VERIFIED)`. The SDK's `SecurityContextBridge` hydrates the user context and invokes the service layer directly.
3. **Flow C — Platform Voice Verification + Service Token + Ownership Guard:**
   - For legacy REST/SOAP APIs using shared system credentials, the platform verifies the caller via OTP/PIN/KBA, then executes the mandatory `get_order` ownership pre-check (`order.customerId == verifiedCustomerId`) before calling the mutation endpoint.
4. **Flow D — In-App WebRTC Voice Call (Pre-Authenticated from Second Zero):**
   - When a logged-in customer taps **"Call Support"** inside the client's mobile app or web portal, the client app passes the user's active session token into the WebRTC handshake—requiring **zero phone OTP**.

> [!IMPORTANT]
> **Zero LLM Exposure of OTPs and Tokens:** Spoken or DTMF-entered OTPs/PINs are intercepted directly by the deterministic `VoiceSessionStateMachine` and never injected into the LLM prompt context or plain-text conversation logs.

---

## 13. Knowledge Base & Retrieval-Augmented Generation (RAG)

### 13.1 Knowledge Sources & Ingestion Pipeline
- **Supported Sources:** PDF (including OCR for scanned PDFs), DOCX, Markdown/Text, structured FAQ pairs, approved website URL crawls, and internal SOP articles.
- **Security Scanning & Sanitization:** Every uploaded document undergoes MIME/magic-byte verification, antivirus scanning (ClamAV Decorator), and prompt-injection pattern scanning before text extraction.
- **Chunking & Hybrid Indexing:** Documents are split into semantic chunks with configurable token overlap, embedded via the configured embedding model, and stored in **PostgreSQL `pgvector` (`KnowledgeChunk`)** alongside `pg_trgm` / full-text search indexes for **Hybrid Search (Dense Vector + Keyword BM25/Trigram + Reranking)**.

### 13.2 Access Scoping & Zero-Downtime Versioning
- **Visibility Scopes:** Each document is tagged with access scope: `PUBLIC_CUSTOMER` (usable by customer-facing AI) vs. `INTERNAL_AGENT_ONLY` (usable only by the Agent Copilot inside the Human Agent Workspace) and optional `department_id`.
- **Atomic Document Versioning:** Uploading v2 of a document generates new chunks in the background and atomically swaps the active version pointer so live RAG queries never read partially indexed documents.
- **Strict Separation of Knowledge vs. Action:** Retrieving a policy document stating *"Orders can be cancelled within 24 hours"* never grants permission to cancel; actual execution always flows through the Tool Registry and Policy Engine.

---

## 14. Human Agent Workspace & Real-Time Collaboration

### 14.1 Agent Workspace Capabilities
- **Unified Omnichannel Inbox:** Real-time WebSocket/STOMP workspace displaying Assigned Tickets, Unassigned Team Queues, Live Escalated Chats/Calls, and Pending `HIGH`-Risk Action Approvals (`ApprovalRequest`).
- **360° Customer & AI Context Panel:** Displays verified customer identity, external system IDs, past ticket history, full conversation transcript, **AI-Generated Executive Summary**, **Extracted Intent & Entities**, **Executed Tool History** (with inputs/outputs), and **AI Copilot Suggested Replies**.
- **Optimistic Concurrency on Queue Pickup:** Claiming an unassigned ticket uses `@Version` optimistic locking so two agents clicking "Assign to Me" simultaneously never overwrite each other.

### 14.2 AI-to-Human Handover Triggers & Payload
AI automatically escalates to a human queue when:
1. Customer explicitly asks for a human agent.
2. Intent confidence falls below the organization's configured threshold.
3. Clarification loop exceeds maximum configured turns (default: 2 retries).
4. Sentiment analysis detects high customer distress/anger.
5. An external tool or SDK call fails after bounded retries (`FAILED` / `TIMED_OUT`).
6. A requested action is classified as `HIGH` risk requiring human approval.

---

## 15. Deterministic Workflow, Inbound Webhooks & Automation Engine

### 15.1 Deterministic DAG Workflow Engine
- Workflows are defined as versioned, deterministic state machines (JSON/YAML DAGs) independent of LLM reasoning.
- **Supported Nodes:** `TRIGGER` (Intent, Ticket Event, Inbound Webhook, Schedule) $\rightarrow$ `TOOL_INVOCATION` $\rightarrow$ `CONDITIONAL_BRANCH` $\rightarrow$ `WAIT_FOR_CUSTOMER_INPUT` $\rightarrow$ `WAIT_FOR_HUMAN_APPROVAL` $\rightarrow$ `WAIT_FOR_EXTERNAL_WEBHOOK` $\rightarrow$ `TICKET_MUTATION` $\rightarrow$ `SEND_NOTIFICATION`.
- **Durable State Persistence:** Long-running workflows waiting for human approval or external async fulfillment persist their state in `WorkflowExecution` and resume deterministically upon event arrival.

### 15.2 Inbound Webhook Receiver (Async External System Callbacks)
Many business operations do not complete synchronously (e.g., warehouse return inspection, courier delivery exception, hospital lab report generation).
- The platform provides a tenant-scoped **Inbound Webhook Gateway (`POST /api/v1/webhooks/inbound/{tenantId}/{integrationId}`)**.
- Verifies cryptographic webhook signatures (`HMAC-SHA256`), deduplicates event IDs, maps external status updates to waiting `Ticket` (`WAITING_FOR_EXTERNAL_SYSTEM` $\rightarrow$ `OPEN`/`RESOLVED`) or `WorkflowExecution` instances, and proactively notifies the customer via their preferred channel.

---

## 16. Subscription, Credit Wallet, Metering & Billing Management

### 16.1 Hybrid Subscription + Usage-Based Credit Wallet Model
- **Commercial Structure:** Organizations subscribe to a **Base Subscription Tier** (Trial / Starter / Growth / Enterprise — billed Monthly or Annually) that unlocks platform features, channels, human agent seats, and includes a monthly/annual grant of **Universal Platform Credits**.
- **Top-Up & Auto-Recharge Credit Wallet (`CreditWallet`):**
  - Organizations can purchase **On-Demand Credit Top-Up Packs** at any time or configure **Automated Wallet Recharge** (`auto_recharge_enabled`, `auto_recharge_threshold`, `auto_recharge_amount`) via saved payment methods.
  - Included plan credits and top-up credits are tracked in a double-entry immutable ledger (`CreditLedgerEntry`: `PLAN_GRANT`, `TOP_UP_PURCHASE`, `AUTO_RECHARGE`, `USAGE_DEBIT`, `FAILURE_RESERVATION_RELEASE`, `EXPIRATION`) keyed by `idempotency_key`.
- **Configurable Credit Rate Card (`CreditRateCard`):**
  - Normalizes heterogeneous resource consumption into Universal Platform Credits without code changes:
    - **AI Conversational / RAG Turn (Platform-Managed LLM):** Configurable credits per turn / token tier.
    - **AI Conversational / RAG Turn (Client BYOK LLM):** Discounted orchestration-only credit rate.
    - **Verified Tool / SDK Action Execution:** Charged **strictly when `ToolExecution` reaches verified `SUCCEEDED` status** (zero credit deduction if a tool call is `REJECTED`, `FAILED`, or `TIMED_OUT`).
    - **Real-Time Voice Support Minutes:** Per-minute credit rate covering SIP/WebRTC media, streaming STT, and streaming TTS.
    - **Step-Up Voice/SMS OTP & Notifications:** Per-delivery credit rate.
    - **Knowledge Base Document Indexing:** Credits per indexed page/chunk batch.
- **Zero-Latency Credit Reservation & Mid-Conversation Protection:**
  - Active credit balances are cached in Redis for $< 2\text{ms}$ pre-authorization (`reserveCredits`) and settled asynchronously via Kafka `UsageMeteredEvent` consumers in `core-platform-service`.
  - If a tenant's credit balance reaches `0` during an active customer chat or live voice call, the current conversation/call completes gracefully (or routes to a human agent queue) rather than dropping the customer mid-interaction. Low-balance alerts are emitted at `20%`, `10%`, and `0%` thresholds.

### 16.2 Idempotent Automated Tenant Provisioning
Upon payment verification (or enterprise admin creation), the **Provisioning Saga / Runner** idempotently provisions:
1. Tenant record & cryptographic `tenant_id`.
2. Database isolation boundary (dedicated `tenant_<id>` schema via `TenantFlywayMigrationRunner` for Enterprise tier, or partitioned tenant records for Standard tier).
3. Tenant `CreditWallet` initialized with the subscription tier's initial `PLAN_GRANT` ledger entry and `TenantQuota` limits.
4. Default Roles, Permissions, Support Departments, and SLA Policies.
5. Initial Organization Admin user & onboarding credentials.
6. Default `AIAgent` configuration and standard `ToolDefinition` catalog visibility.
7. Subscription `entitlements` claim array for API Gateway route gating.

---

## 17. Deployment Models (SaaS & Private / Air-Gapped)

### 17.1 Multi-Tenant Cloud SaaS Deployment
- Hosted and managed by the platform provider with centralized updates, multi-tenant data isolation, managed LLM/Voice gateways, and optional Customer-Side Connectors / Embedded SDK tunnels into client environments.

### 17.2 Private / On-Premises Enterprise Deployment
- Deployed entirely inside the customer's VPC or on-premises data center via Kubernetes (Helm) or Docker Compose from the **exact same core codebase**.
- **Autonomous Operation:** Does not depend on the public SaaS control plane for runtime operation.
- **Offline Cryptographic Licensing:** Enforces seat counts, enabled module entitlements, and expiry dates via an Ed25519/RSA-signed license file verified locally, with configurable grace periods.
- **Local AI & Voice Support:** Supports local OpenAI-compatible LLM servers (`vLLM`, `Ollama`, `TGI`), local Whisper STT, and local Piper/Coqui TTS for air-gapped environments where data cannot leave the premises.

---

## 18. Administration, Observability & Monitoring

### 18.1 Distributed Tracing & Unified Structured Logging
- **W3C Trace Context:** Every incoming chat message, voice turn, API request, SDK webhook, and Connector command generates/propagates a global `traceId` and local `spanId` (`traceparent`, `X-Correlation-ID`).
- **Unified SLF4J MDC Log Pattern:**
  `[ISO-8601 UTC] [TENANT-ID/APP] [TRACE-ID] [SPAN-ID] [USER-ID] [SERVICE-NAME] [LOG-LEVEL] [LOGGER-NAME] - Message`
- **Telemetry Stack:** OpenTelemetry Collector exporting traces to Grafana Tempo / Jaeger, metrics to Prometheus / Grafana, and scrubbed logs to Loki / Elasticsearch.

### 18.2 Operational & Business Dashboards
- **Technical Health:** API p95/p99 latency, LLM token latency & failover rate, Embedded SDK / Connector heartbeat connectivity, tool execution success/timeout rates, dead-letter queue depth.
- **Support KPIs:** AI Autonomous Resolution Rate, First Response Time, Ticket Resolution Time, SLA Breach Rate, Voice Call Containment Rate, and Top Escalation Reasons.

---

## 19. Security, Privacy, AI Safety & Compliance Requirements

### 19.1 Zero-Trust Identity & API Security
- **Cryptographic Identity Extraction:** `user_id`, `tenant_id`, and `entitlements` are extracted **exclusively** from cryptographically verified JWT access tokens (RS256/EdDSA via JWKS) or verified `SecurityContext`.
- **Gateway Header Stripping:** Client-supplied `X-Tenant-ID`, `X-User-ID`, and `X-Verified-Customer-ID` headers are stripped at the API Gateway ingress.
- **BOLA / IDOR Scoping:** Every database query is scoped by `tenant_id` and authorized resource ownership (`WHERE tenant_id = :sessionTenantId AND customer_id = :verifiedCustomerId`).
- **Two-Tier DTO Data Minimization:**
  - Collection/list endpoints (`GET /api/v1/tickets`, `GET /api/v1/customers`) return lightweight `*SummaryResponseDto` payloads with zero sensitive PII or nested entity graphs.
  - Detail endpoints (`GET /api/v1/tickets/{id}`) return `*DetailResponseDto` with sensitive fields masked by default unless explicit role permission is verified.

### 19.2 AI Security & Prompt-Injection Defenses
1. **Strict Separation of Instructions and Data:** Tool outputs, RAG document chunks, and customer messages are wrapped in untrusted data delimiters and can never override system policies or unlock tools.
2. **Context-Bound Identity Parameters:** Identity fields (`customerId`, `patientId`, `tenantId`) are injected by the deterministic Policy Engine from `SESSION_CONTEXT` and never accepted from LLM tool arguments.
3. **Outbound PII Redaction Gate:** Configurable PII/PHI tokenizer scrubs credit card numbers, national IDs, and regulated identifiers before sending prompts to external cloud LLM APIs.

### 19.3 Immutable Audit Trail & Regulatory Compliance (GDPR / DPDP / Healthcare)
- **Audit Logging (`AuditLog`):** Captures actor, `tenantId`, `traceId`, UTC timestamp, operation, target resource, before/after metadata diff, and outcome for all logins, config updates, tool executions, approvals, and sensitive record views. In regulated tiers (Healthcare/Banking), sensitive record access is additionally streamed to an immutable Kafka audit topic.
- **Right to Erasure & Retention Engine:** Supports automated per-tenant retention schedules and GDPR / India DPDP Act **Right-to-Erasure workflows** that redact customer PII across profiles, conversation transcripts, voice recordings, and vector chunks while preserving anonymized cryptographic audit integrity.

---

## 20. Non-Functional Requirements & Engineering Standards

### 20.1 Performance & Availability Targets

| Operation | Engineering Target (p95) |
| :--- | :--- |
| **Platform Core REST API Response** | $< 500\text{ ms}$ (excluding external client APIs/LLMs) |
| **Internal Policy Evaluation & Tool Dispatch** | $< 200\text{ ms}$ |
| **Conversation History & Context Retrieval** | $< 1,000\text{ ms}$ |
| **Connected SDK / Outbound Connector Dispatch Overhead** | $< 500\text{ ms}$ |
| **Voice Turn-Around (End of Speech to First TTS Audio Byte)** | $< 1,500\text{ ms}$ (with immediate filler audio if tool call $> 1\text{ s}$) |
| **Chat AI Initial Streaming Token** | $1.5\text{--}3.5\text{ seconds}$ |
| **SaaS Core Platform Availability** | $99.9\%$ uptime SLA |

### 20.2 Mandatory Codebase & Architecture Standards
1. **Unified API Envelope:** All REST endpoints return `ResponseEntity<APIResponse<T>>` (`{ status, message, httpStatus, data, success }`) and paginated collections use `PagedResponse<T>` with mandatory `Pageable` (`size <= 100`, no unbounded `findAll()`).
2. **Universal UTC Timestamps:** All database timestamps use `TIMESTAMPTZ` and serialize as ISO-8601 UTC strings ending in `'Z'` (`yyyy-MM-dd'T'HH:mm:ss'Z'`). Clients send `.toUtc()` and render `.toLocal()`.
3. **JPA & Database Discipline:** All entity relationships default to `FetchType.LAZY`, use `@EntityGraph` / `JOIN FETCH` to prevent N+1 queries, configure `hibernate.default_batch_fetch_size: 30`, and manage schema changes strictly via Flyway (`hibernate.ddl-auto: validate` or `none`).
4. **Resilience & Async Offloading:** Wrap all external client SDK/API, LLM, telephony, and payment calls in Resilience4j `@CircuitBreaker` and bounded `@Retry`. Offload notifications, email dispatch, and document chunking/embedding to background queues (RabbitMQ / Kafka / `@Async`).
5. **Frontend & Mobile Performance (React.js & Flutter):** Enforce route-scoped Just-In-Time (JIT) data fetching (no root layout API storming), on-demand drawer/modal detail hydration by ID (`GET /{id}`), client-side TTL caching for reference catalogs, 300ms input debouncing, and explicit Flutter controller/stream disposal (`dispose()`).

---

## 21. High-Level System Architecture & Topology Classification

### 21.1 Topology & Tenancy Profile
- **Topology:** **5 Core Domain-Aligned Microservices + `discovery-service` (Spring Cloud Netflix Eureka / K8s DNS)**, paired with the **Embedded Client SDK (`ai-support-spring-boot-starter`)** and **Standalone Customer-Side Connector (`ai-support-connector`)**:
  - **0. `discovery-service`:** Spring Cloud Eureka Registry (registers HTTP & gRPC ports for all microservices; Kubernetes DNS supported via profile).
  - **1. `api-gateway-service`:** Edge Gateway (TLS 1.3, Zero-Trust JWT validation, strips `X-Tenant-ID`/`X-User-ID` headers, subscription `entitlements` route guard, Redis rate limiting, W3C `traceId` generation).
  - **2. `core-platform-service`:** Merged Control Plane + Support Core (IAM, Organizations, Subscriptions/Billing/Quotas, `TenantProvisioningSagaOrchestrator`, Customers, `CustomerIdentity`, Conversations, Tickets, SLAs, Agent Workspace, WebSocket/STOMP Broker, Notifications, Audit Logs).
  - **3. `ai-rag-policy-service`:** AI Intelligence & Governance Service (AI Orchestrator, Multi-LLM Gateway, Knowledge Base & `pgvector` Hybrid RAG, Tool Registry, Deterministic Policy & Risk Engine, `ToolExecutionSagaOrchestrator`, Deterministic DAG Workflow Engine).
  - **4. `integration-tunnel-service`:** Isolated DMZ Execution & Tunnel Service (Tool Execution Dispatcher, 6 Outbound Auth Modes, JSONata Payload Transformer, Embedded SDK & Customer Connector Outbound mTLS Tunnel Hub, Inbound Webhook Receiver).
  - **5. `voice-streaming-service`:** Real-Time Voice Media Service (SIP/WebRTC Full-Duplex Streaming, VAD Barge-In, STT/TTS, DTMF Collector, 4-Flow Voice Auth & Token Bridge, Warm Call Transfer).
- **Tenancy & Database-Per-Service Schema Layout (`public` Control Plane + `tenant_<id>` Data Plane):**
  - Each stateful microservice owns its PostgreSQL database exclusively (**Database-Per-Service**—no cross-service DB queries).
  - **`public` schema:** Reserved strictly for global Control Plane / Platform Catalog tables (`organizations`, `subscriptions`, `tenant_quotas`, `invoices`, `usage_records`, `platform_users`, `global_tool_definitions`) and PostgreSQL extensions (`uuid-ossp`, `pgcrypto`, `pg_trgm`, `vector`). Explicitly mapped via `@Table(schema = "public")` and migrated via `classpath:db/migration/public`. **Zero tenant business records ever reside in `public`.**
  - **`tenant_<id>` schemas:** Every provisioned tenant receives an isolated `tenant_<id>` schema in `core_platform_db`, `ai_knowledge_db`, and `integration_tunnel_db`, migrated programmatically via `TenantFlywayMigrationRunner` (`classpath:db/migration/tenants`).
- **Centralized Saga Orchestration (In-Service Orchestrators, No Separate Saga Server):**
  - Cross-service workflows are coordinated by deterministic state-machine Saga Orchestrators hosted inside the owning root service: `TenantProvisioningSagaOrchestrator` inside `core-platform-service` and `ToolExecutionSagaOrchestrator` inside `ai-rag-policy-service`.

```mermaid
flowchart TB
    subgraph Clients["End-User & Agent Touchpoints"]
        Widget["Web & Mobile Support Widget (Chat + In-App WebRTC Voice)"]
        Phone["PSTN / SIP Telephony Callers"]
        Workspace["React Agent, Org Admin & Platform Admin Portals"]
    end

    subgraph Cluster["Universal AI Support Platform (5 Core Microservices + Eureka Discovery)"]
        Eureka["0. discovery-service (Spring Cloud Eureka - HTTP & gRPC Registry)"]
        GW["1. api-gateway-service (JWT Auth, Header Stripping, Entitlement Guard, Rate Limit, W3C TraceId)"]
        CoreSvc["2. core-platform-service (Merged Control Plane + Support Core: IAM, Tenants, Billing, Provisioning Saga, Customers, Conversations, Tickets, SLAs, Workspace)"]
        AISvc["3. ai-rag-policy-service (AI Orchestrator, Multi-LLM Router, pgvector RAG, Tool Registry, Policy Engine, Execution Saga, Workflows)"]
        IntSvc["4. integration-tunnel-service (DMZ Tool Executor, 6 Outbound Auth Modes, SDK & Connector mTLS Hub, Inbound Webhooks)"]
        VoiceSvc["5. voice-streaming-service (SIP/WebRTC Media, VAD Barge-In, STT/TTS, DTMF, 4-Flow Voice Auth Bridge)"]
    end

    subgraph DataLayer["Database-Per-Service (`public` Control Plane + `tenant_<id>` Schemas) & Brokers"]
        CoreDB[("core_platform_db (PostgreSQL: public Control Plane + tenant_<id> Support Tables)")]
        AIDB[("ai_knowledge_db (PostgreSQL + pgvector: public Tool Catalog + tenant_<id> RAG & Executions)")]
        IntDB[("integration_tunnel_db (PostgreSQL: tenant_<id> Integrations, Mappings & Connectors)")]
        Redis[("Redis Cluster (Encrypted Voice/Session Tokens, Redlock, Cache, Tunnel Pub/Sub)")]
        Brokers[["Apache Kafka (Domain Events, CQRS, Compliance Audit) & RabbitMQ (Async Tasks & DLQ)"]]
        ObjStore[("S3-Compatible Encrypted Object Store (Docs, Attachments, Call Audio)")]
    end

    subgraph ClientAppEnv["Client Organization Environment"]
        SDK["Client App + Embedded Support SDK (@SupportAction -> Service Layer)"]
        Connector["Standalone Outbound Support Connector"]
        RestAPI["Client Existing REST / OpenAPI / SOAP / MCP Systems"]
    end

    Widget & Workspace --> GW
    Phone --> VoiceSvc
    GW & CoreSvc & AISvc & IntSvc & VoiceSvc -.->|Register & Discover| Eureka
    GW --> CoreSvc & AISvc & IntSvc
    VoiceSvc <==>|gRPC (interservice/)| CoreSvc & AISvc
    CoreSvc <==>|gRPC + Kafka Events| AISvc
    AISvc <==>|gRPC + Kafka Events| IntSvc
    IntSvc <-->|HMAC Webhook or Outbound Tunnel| SDK
    IntSvc <-->|Outbound mTLS Tunnel| Connector
    IntSvc -->|Pluggable Auth Adapter| RestAPI
    Connector --> RestAPI
    CoreSvc --> CoreDB & Redis & Brokers & ObjStore
    AISvc --> AIDB & Redis & Brokers & ObjStore
    IntSvc --> IntDB & Redis & Brokers
    VoiceSvc --> Redis & ObjStore
```

---

## 22. Complete Logical Data Model (ERD Specification)

All tenant-owned tables include `tenant_id`, `created_at` (`TIMESTAMPTZ`), `updated_at` (`TIMESTAMPTZ`), `created_by`, `updated_by`, and `@Version` optimistic locking where concurrent mutations occur.

### 22.1 Control Plane, Credit Wallet & Tenancy Entities
| # | Entity | Purpose & Key Attributes |
| :--- | :--- | :--- |
| 1 | `Organization` | Tenant registry (`id`, `tenant_key`, `name`, `isolation_mode` [`SHARED_SCHEMA`, `SCHEMA_PER_TENANT`], `status`, `default_timezone`, `default_language`). |
| 2 | `Subscription` | Base tier plan, billing cycle, renewal timestamp, included monthly credits, payment provider reference, `entitlements` JSON array, status. |
| 3 | `CreditWallet` & `CreditRateCard` | Tenant credit balance (`available_credits`, `reserved_credits`, `auto_recharge_enabled`, `auto_recharge_threshold`, `auto_recharge_amount`, `@Version`) and configurable unit credit rates per usage type. |
| 4 | `CreditLedgerEntry` & `UsageRecord` | Immutable double-entry credit ledger (`PLAN_GRANT`, `TOP_UP_PURCHASE`, `AUTO_RECHARGE`, `USAGE_DEBIT` [on `SUCCEEDED` for tools], `FAILURE_RESERVATION_RELEASE`) + granular usage telemetry (`idempotency_key`, `trace_id`). |
| 5 | `TenantQuota`, `Invoice` & `PaymentTransaction` | Structural seat/storage caps, subscription & top-up invoices, tax details, and webhook-verified payment transactions. |

### 22.2 Identity, Access & Organization Hierarchy Entities
| # | Entity | Purpose & Key Attributes |
| :--- | :--- | :--- |
| 6 | `User` | Platform and organization staff accounts (`email`, `password_hash`, `mfa_enabled`, `status`, `last_login_at`). |
| 7 | `Role` & `Permission` | RBAC role definitions and granular permission authorities (`TOOL_APPROVE`, `INTEGRATION_MANAGE`, etc.). |
| 8 | `Department` | Organizational business units (e.g., Billing, Technical Support, Housekeeping, Cardiology). |
| 9 | `SupportTeam` & `TeamMember` | Agent queues assigned to departments, routing strategy (`ROUND_ROBIN`, `LEAST_LOADED`), and agent presence/capacity. |

### 22.3 Customer, Conversation, Voice & Ticketing Entities
| # | Entity | Purpose & Key Attributes |
| :--- | :--- | :--- |
| 10 | `Customer` | Unified customer profile (`internal_code`, `full_name`, `primary_phone`, `primary_email`, `custom_attributes`). |
| 11 | `CustomerIdentity` | Mapping to external application IDs (`integration_id`, `external_customer_id`, `verification_level`, `verified_at`). |
| 12 | `Channel` | Configured tenant channels (`WEB_WIDGET`, `MOBILE_SDK`, `VOICE_SIP`, `VOICE_WEBRTC`, `EMAIL`, `WHATSAPP`). |
| 13 | `Conversation` | Customer interaction session (`customer_id`, `channel_id`, `status`, `assigned_agent_id`, `ai_handled`, `summary`). |
| 14 | `ConversationMessage` | Individual messages/turns (`sender_type` [`CUSTOMER`, `AI`, `AGENT`, `SYSTEM`], `content`, `intent`, `confidence`, `tool_execution_id`). |
| 15 | `VoiceCallSession` | Telephony/WebRTC metadata (`call_sid`, `caller_ani`, `verification_state`, `recording_object_key`, `consent_given`, `stt_tts_metrics`). |
| 16 | `Ticket` | Support case (`ticket_number`, `customer_id`, `conversation_id`, `department_id`, `team_id`, `assigned_agent_id`, `category`, `priority`, `status`, `external_reference_id`, `resolution_summary`). |
| 17 | `TicketComment` | Public customer replies and private internal agent notes (`is_internal`). |
| 18 | `Attachment` | Secure file metadata (`owner_type` [`TICKET`, `CONVERSATION`], `file_name`, `mime_type`, `byte_size`, `object_key`, `av_scan_status`). |
| 19 | `TicketHistory` & `TicketLink` | Immutable field transition log and ticket relationship links (`DUPLICATE_OF`, `BLOCKS`, `RELATED_TO`). |
| 20 | `SlaPolicy`, `BusinessHoursCalendar` & `TicketSlaInstance` | SLA targets, tenant business hours/holidays, active ticket breach timers, and pause timestamps. |

### 22.4 AI, Knowledge Base, Tool Registry & Execution Entities
| # | Entity | Purpose & Key Attributes |
| :--- | :--- | :--- |
| 21 | `AIAgent` & `AIConfigVersion` | Tenant AI configuration and immutable version snapshots (persona, prompt rules, model routing, confidence thresholds). |
| 22 | `KnowledgeDocument` & `DocumentVersion` | Uploaded documents, visibility scope (`PUBLIC_CUSTOMER`, `INTERNAL_AGENT_ONLY`), processing status, version pointer. |
| 23 | `KnowledgeChunk` | Text chunk content, token count, metadata JSON, `pgvector` `embedding`, and full-text `tsvector`. |
| 24 | `ToolDefinition` & `ToolDefinitionVersion` | Standardized or custom capability definition, input/output JSON schemas, context-bound params, risk classification, ownership pre-check rule. |
| 25 | `OrganizationTool` | Tenant-specific tool enablement, custom risk overrides, and channel restrictions. |
| 26 | `Integration` | External system connection (`type` [`EMBEDDED_SDK`, `REST_OPENAPI`, `CONNECTOR`, `MCP`, `SOAP`, `DB_READONLY`], `auth_strategy`, `health_status`). |
| 27 | `IntegrationMapping` | Versioned binding between a `ToolDefinition` and the client's endpoint/SDK action, including request/response transformation templates. |
| 28 | `Connector` & `ConnectorCredential` | Registered customer-side connector or SDK tunnel instances, mTLS fingerprint, heartbeat status, and logical secret references. |
| 29 | `ToolExecution` | Full execution state machine (`status`, `idempotency_key`, `sanitized_input`, `verified_output`, `latency_ms`, `error_code`, `trace_id`). |
| 30 | `ApprovalRequest` | Human-in-the-loop approval record for `HIGH`-risk actions (`tool_execution_id`, `requested_by_ai`, `reviewer_id`, `decision`, `reason`). |
| 31 | `Workflow` & `WorkflowExecution` | Deterministic DAG workflow definitions and durable runtime state instances. |
| 32 | `InboundWebhookEvent` | Received external webhook payloads, signature verification status, and correlation to tickets/workflows. |
| 33 | `NotificationTemplate` & `NotificationLog` | Multi-channel notification templates and delivery logs. |
| 34 | `AuditLog` | Tamper-evident security and operational audit records. |

---

## 23. End-to-End Operational Scenarios

### Scenario 1: AI Resolves an Informational Query via RAG (No Ticket Needed)
1. Customer asks in Web Chat: *"What are your hotel checkout timings and late checkout fees?"*
2. Platform identifies organization, loads tenant `AIAgent`, and executes a hybrid `pgvector` + keyword search across `PUBLIC_CUSTOMER` `KnowledgeChunk` records.
3. AI synthesizes a grounded answer with policy details. Conversation closes as `RESOLVED_BY_AI` with zero human intervention.

### Scenario 2: Web/Mobile Customer Cancels an Order via the Embedded Support SDK
1. Logged-in customer opens the support widget inside the e-commerce app and says: *"Cancel my order ORD-123."*
2. Host app passed a signed customer session assertion (`verifiedCustomerId = CUSTOMER-8821`) when initializing the widget.
3. AI identifies `cancel_order` (`MEDIUM` risk) and extracts `orderId = "ORD-123"`.
4. Policy Engine transitions `ToolExecution` to `AWAITING_CONFIRMATION`. AI asks customer to confirm and provide a cancellation reason (and if the SDK indicates the order is prepaid via `REQUIRES_ADDITIONAL_INPUT`, asks whether they want refund to wallet or original payment source).
5. Upon confirmation, Platform dispatches a signed request (`SupportExecutionContext(verifiedCustomerId="CUSTOMER-8821")` + `X-Idempotency-Key`) to the client's **Embedded SDK (`@SupportAction("cancel_order")`)**.
6. The SDK hydrates the client's `SecurityContext`, calls `orderService.cancelOrderForCustomer(...)` directly in the service layer, and returns `{ status: "SUCCESS", refundId: "REF-991" }`.
7. Platform logs the verified result in `ToolExecution` and `AuditLog`, and AI informs the customer.

### Scenario 3: PSTN Voice Caller Reschedules a Hospital Appointment (Voice Step-Up Auth)
1. Patient dials the hospital support phone number (`+91-9876543210`) and says: *"I need to reschedule my cardiology appointment tomorrow to Friday afternoon."*
2. Streaming STT transcribes the request; AI identifies `reschedule_appointment` (`MEDIUM` risk).
3. Because the caller is on a phone line (`UNVERIFIED` session), the **Voice Auth Bridge** triggers lazy step-up verification: *"I've sent a 4-digit verification code to your registered mobile number. Please say the code or type it on your keypad."*
4. Patient types `7391#` via **DTMF keypad**.
5. Platform verifies the OTP (via Flow A Client OTP API or Flow B Platform OTP + SDK Context), binds `verifiedCustomerId = PAT-44910` to `VoiceCallSession`, and plays filler audio (*"Thank you. Let me check available Friday afternoon slots..."*) while invoking `get_appointment` and `reschedule_appointment`.
6. Once verified by the HIS integration, TTS speaks the confirmed Friday appointment time and sends an SMS confirmation.

### Scenario 4: On-Premises Legacy API via Customer-Side Outbound Connector
1. Enterprise organization installs the Docker **Support Connector** inside its private network.
2. Connector establishes an outbound mTLS tunnel to the SaaS platform and loads internal API credentials from local HashiCorp Vault.
3. When AI executes an approved action, the Platform signs the command and routes it through the outbound tunnel; Connector invokes the internal API without exposing any public firewall port.

### Scenario 5: High-Risk Action Escalation & Human Agent Takeover
1. Customer requests a $1,200 exception refund after the return window expired.
2. Policy Engine classifies the request as `HIGH` risk (or eligibility check fails), creates an `ApprovalRequest` and a `Ticket`, generates an executive summary of the conversation and tool outputs, and transfers the live chat/call to a Human Supervisor.

---

## 24. MVP Scope & Phased Development Roadmap

### Phase 1 — Core Multi-Tenant Support Platform & RAG Foundation
- Control Plane & Tenant Data Plane setup (Spring Boot 3.x Modular Monolith, PostgreSQL + `pgvector`, Redis, Flyway migrations).
- IAM, RBAC (`@PreAuthorize`), Organization, Department, Support Team, and Customer + `CustomerIdentity` modules.
- Conversation Management, Web Chat Widget, Ticket Management, and Basic SLA Engine.
- Knowledge Base document ingestion, chunking, `pgvector` RAG retrieval, and AI conversational support.
- React.js Human Agent Workspace (queues, live takeover, AI summaries) and Organization Admin Console.

### Phase 2 — Tool Registry, Policy Engine & Primary Embedded SDK Integration
- Standardized `ToolDefinition` Registry and `OrganizationTool` enablement.
- Deterministic Policy Engine (`LOW`/`MEDIUM`/`HIGH`/`PROHIBITED` risk tiers, customer confirmation state machine, `ApprovalRequest` workflow, Context-Bound parameter injection, Pre-Execution Ownership Check).
- **Java Spring Boot Embedded Support SDK (`ai-support-spring-boot-starter`)** with `@SupportAction`, startup JSON Schema auto-discovery, `SupportExecutionContext`, `SecurityContextBridge`, `REQUIRES_ADDITIONAL_INPUT` dynamic slot filling, `X-Idempotency-Key` filter, and `WEBHOOK` + `OUTBOUND_TUNNEL` modes.
- Direct REST & OpenAPI 3.x importer with request/response transformation and Pluggable Auth Strategies.
- Complete End-to-End Execution Audit Logging (`ToolExecution`, `AuditLog`).

### Phase 3 — Standalone Customer-Side Connector (Private / Legacy Networks)
- Standalone Docker/Linux Connector binary with outbound mTLS tunnel, multi-pod Redis Pub/Sub command routing, signed command verification, local Vault/Env credential resolution, health heartbeats, and REST/SOAP adapters.

### Phase 4 — Real-Time Voice Support & Voice Authentication Bridge
- Telephony (SIP/Twilio) & In-App WebRTC (LiveKit) streaming integration with VAD barge-in and latency-masking filler audio.
- Dual Speech + DTMF keypad capture and the **4-Flow Voice Authentication & Token Bridge** (Client OTP Bridge, Platform OTP + SDK Context, Service Token + Ownership Guard, and Pre-Authenticated WebRTC).
- Warm voice call transfer to human agents and deterministic DAG Workflow + Inbound Webhook Engine.

### Phase 5 — SaaS Commercialization, Hybrid Credit Wallet & Mobile App
- Hybrid Base Subscription tiers + `CreditWallet` (included credits, on-demand top-up packs, automated recharge, and double-entry `CreditLedgerEntry` deducting tool credits strictly on `SUCCEEDED` outcomes), payment gateway integration, and Flutter mobile support app.

### Phase 6 — Enterprise Private Deployment, Air-Gapped LLMs & Compliance Suite
- Helm/Docker Compose private deployment package, offline cryptographic licensing, local LLM/STT/TTS (`vLLM`/`Whisper`) integration, MCP adapter, and automated GDPR/DPDP Right-to-Erasure workflows.

---

## 25. Out of Scope for Initial MVP
The following are explicitly deferred beyond the initial MVP release:
- Pre-built connectors for every third-party CRM/ERP/HIS vendor before validating core SDK + REST/OpenAPI demand.
- Autonomous execution of `HIGH`-risk financial or clinical mutations without human approval.
- Arbitrary AI-generated SQL queries or shell script execution (permanently prohibited).
- Complex visual drag-and-drop BPMN workflow canvas (Phase 1–2 uses declarative JSON/form-based workflow rules).
- Workforce scheduling, shift payroll, and call-center quality management suites.

---

## 26. Key Product Risks & Engineering Mitigations

| # | Risk | Business / Security Impact | Concrete Architectural Mitigation |
| :--- | :--- | :--- | :--- |
| 1 | **Heterogeneous Client API Security** | Onboarding blocked because every client secures APIs differently. | **Embedded Support SDK (`@SupportAction`)** bypasses frontend API auth filters entirely via dedicated HMAC/mTLS endpoints and `SecurityContextBridge`, backed by 5 Pluggable Outbound Auth Adapters for non-SDK REST APIs. |
| 2 | **Voice Caller Spoofing / BOLA (Confused Deputy)** | Caller cancels or views another customer's order over the phone. | **Lazy Step-Up Voice Auth (Speech + DTMF OTP/PIN)** + `SESSION_CONTEXT` parameter injection + mandatory `get_order` **Ownership Pre-Check** before any mutation. |
| 3 | **Service-Layer `SecurityContext` NullPointer in Client App** | Client service methods fail when called outside their normal auth filter. | SDK includes `SecurityContextBridge` to hydrate Spring Security / ThreadLocal principal from `SupportExecutionContext.verifiedCustomerId`. |
| 4 | **Conditional Runtime Parameters Missing** | Service layer needs extra fields depending on DB state (e.g., Prepaid vs COD). | SDK returns structured `REQUIRES_ADDITIONAL_INPUT` status, prompting the AI Orchestrator to dynamically collect the missing field and re-invoke. |
| 5 | **AI Hallucination or Unverified Success Claims** | AI claims an order was cancelled when the API actually failed. | AI cannot generate final confirmation until `ToolExecution` transitions to verified `SUCCEEDED`. |
| 6 | **Double Execution on Network Timeout** | Retrying a timed-out mutation causes duplicate refunds/tasks. | End-to-end `X-Idempotency-Key` enforced in both Platform `ToolExecutor` and Client Embedded SDK / Connector. |
| 7 | **Cross-Tenant Data or Vector Leakage** | Tenant A retrieves Tenant B's knowledge chunks or tickets. | Cryptographic JWT `tenant_id` binding, stripped ingress headers, and Schema-Per-Tenant (`tenant_<id>`) / strict `tenant_id` composite indexing on all tables including `pgvector`. |
| 8 | **High AI & Voice Latency / Cost** | Slow voice responses (>5s dead air) and runaway LLM bills. | Streaming STT/TTS with filler prompts during tool execution, semantic caching, tiered model routing, and strict per-tenant `TenantQuota` caps. |

---

## 27. Core Architectural Decisions & Resolved Design Questions

All 13 architectural open questions from Version 1.0 have been formally resolved:

| # | Design Question | Resolved Architectural Standard |
| :--- | :--- | :--- |
| **D1** | Initial target industry vs. domain independence? | **100% domain-independent platform core**, launching with pre-configured **E-Commerce and Hospitality capability packs** first, followed by ITSM and Healthcare. |
| **D2** | Customer widget + Agent workspace in MVP? | **Both included in Phase 1:** Embeddable Web Chat Widget for customers + React Human Agent & Admin Workspace for staff. |
| **D3** | Voice & Telephony architecture? | Pluggable `VoiceProviderStrategy` supporting **Twilio / SIP** (PSTN) and **LiveKit / WebRTC** (In-App Voice) with full-duplex VAD barge-in and dual Speech/DTMF input. |
| **D4** | Connector & SDK packaging targets? | **Phase 2:** Java Spring Boot Starter SDK (`WEBHOOK` + `OUTBOUND_TUNNEL` modes) + Node/Python SDKs. **Phase 3:** Standalone Docker/Linux Connector binary (Windows Service wrapper in Phase 4). |
| **D5** | AI Model provisioning? | **Multi-Provider AI Gateway:** Platform-managed metered models for SaaS + Bring-Your-Own-Key (BYOK) and local `vLLM`/`Ollama` support for Enterprise/Private deployments. |
| **D6** | Multi-tenant database isolation strategy? | **Database-Per-Service (`core_platform_db`, `ai_knowledge_db`, `integration_tunnel_db`) with `public` Control Plane + `tenant_<id>` Data Plane Schemas:** `public` holds only global Control Plane & catalog tables (`@Table(schema = "public")`, migrated via `classpath:db/migration/public`), while tenant business tables live strictly inside `tenant_<id>` schemas migrated programmatically via `TenantFlywayMigrationRunner` (`classpath:db/migration/tenants`). |
| **D7** | Primary integration strategy priority? | **Dual Track:** **Embedded Support SDK (`@SupportAction` Service-Layer Override)** as the #1 Developer path + **OpenAPI/REST Importer** as the #1 No-Code path, sharing the same `ToolExecutor` interface. |
| **D8** | Mandatory human approval boundaries? | Governed by `RiskLevel`: `LOW` = Auto; `MEDIUM` = Verified Identity + Customer Confirmation; `HIGH` = Verified Identity + Customer Confirmation + Human Supervisor Approval (`ApprovalRequest`). |
| **D9** | Custom organization tools allowed? | **Yes.** Organizations can enable standard catalog capabilities or register custom `@SupportAction` / OpenAPI tools governed by the same Policy Engine. |
| **D10** | Handling customer system unavailability? | Resilience4j `@CircuitBreaker` + bounded `@Retry` on idempotent calls. On persistent failure: mark `ToolExecution = FAILED`, never claim success, auto-create/escalate a high-priority `Ticket` with captured parameters. |
| **D11** | SaaS vs. Private deployment codebase? | **Single Unified Codebase** gated by signed feature `entitlements` and deployment profiles (`saas` vs. `onprem`). |
| **D12** | Commercial pricing & metering model? | **Hybrid Base Subscription Tier + Usage-Based Credit Wallet (`CreditWallet` & `CreditLedgerEntry`):** Base plan unlocks seats/features and grants monthly credits; organizations can purchase top-ups or enable auto-recharge. Tool execution credits are deducted **strictly on verified `SUCCEEDED` outcomes** (failed/timed-out calls release reserved credits without charge). |
| **D13** | How to securely access client APIs on behalf of end users across Voice & Chat without breaking client security rules? | **Solved via Embedded SDK (`SupportExecutionContext` + `SecurityContextBridge`)** for direct service-layer execution, plus **Pluggable Outbound Auth Adapters** and the **4-Flow Voice Authentication & Token Bridge** (Client OTP Bridge, Platform OTP + SDK Context, Service Token + Ownership Pre-Check, and Pre-Authenticated WebRTC). |

---

## 28. First Technical Milestone (End-to-End Proof of Concept)

Before scaling to all channels and industries, Phase 1–2 validation will build a working **End-to-End Proof of Concept** consisting of two applications:

1. **Universal AI Support Platform Core (Spring Boot 3.x + PostgreSQL/`pgvector` + Redis + React):**
   - Multi-tenant auth, Web Chat & Voice simulation, AI Orchestrator, Standardized Tool Registry (`get_order`, `get_order_status`, `cancel_order`), Policy & Risk Engine (OTP verification + customer confirmation + ownership guard), Execution Audit Logger, and Basic Ticket/Agent Workspace.
2. **Sample Client E-Commerce Application (Spring Boot 3.x):**
   - Demonstrates **Path A (Embedded SDK):** Annotated `@SupportAction("cancel_order")` calling `orderService.cancelOrderForCustomer(...)` directly with startup schema auto-registration and `REQUIRES_ADDITIONAL_INPUT` dynamic slot filling.
   - Demonstrates **Path B (Existing Secured REST API / Outbound Tunnel):** Exposing `GET /api/orders/{id}` and `POST /api/orders/{id}/cancel` invoked through the standardized REST/Connector executor **without changing a single line of the AI Orchestrator or Tool Definition**.

---

## 29. Final Product Definition

The **AI-Powered Universal Support & Service Orchestration Platform** is a **multi-tenant, enterprise-grade customer support and business-action orchestration system** that enables organizations to automate Voice and digital customer interactions and safely execute approved operations inside their existing software.

By combining a **Domain-Independent Support Core**, a **Standardized Tool Registry**, a **Deterministic Risk & Policy Engine**, a **Voice Authentication & Token Bridge**, and a **Developer-First Embedded SDK (`@SupportAction`) alongside No-Code REST/Connector Adapters**, the platform delivers on its central promise:

> **"AI-powered voice and digital support that executes real workflows in your existing software — without replacing your applications or compromising your security rules."**

