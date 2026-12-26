import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import {
  ArrowRight,
  CheckCircle2,
  Code2,
  Lock,
  PhoneCall,
  Server,
  Terminal,
} from 'lucide-react';

type IndustryKey = 'ECOMMERCE' | 'HOSPITALITY' | 'HEALTHCARE' | 'ITSM';

const SDK_CODE_SAMPLES: Record<
  IndustryKey,
  {
    label: string;
    serviceLayer: string;
    toolName: string;
    riskTier: string;
    code: string;
    outputJson: string;
  }
> = {
  ECOMMERCE: {
    label: 'E-Commerce (Spring Boot SDK)',
    serviceLayer: 'OrderService / PaymentRefundService',
    toolName: 'cancel_order',
    riskTier: 'MEDIUM',
    code: `@SupportController
@RequiredArgsConstructor
public class EcommerceSupportActions {
    private final OrderService orderService;

    @SupportAction(name = "cancel_order", riskLevel = RiskLevel.MEDIUM, requiresConfirmation = true)
    public SupportActionResult<CancelOrderDto> cancelOrder(
            SupportExecutionContext ctx, // Cryptographically verified customerId & tenantId
            @SupportParam(required = true) String orderId,
            @SupportParam(required = true) String reason,
            @SupportParam(required = false) String refundDestination) {

        // Dynamic runtime conditional slot-filling
        if (orderService.isPrepaid(orderId) && refundDestination == null) {
            return SupportActionResult.requiresAdditionalInput(
                MissingFieldPrompt.enumField("refundDestination",
                    List.of("ORIGINAL_PAYMENT_METHOD", "STORE_WALLET"),
                    "Ask customer if they prefer refund to original payment method or wallet.")
            );
        }
        return SupportActionResult.success(
            orderService.cancelOrderForCustomer(ctx.getVerifiedCustomerId(), orderId, reason, refundDestination)
        );
    }
}`,
    outputJson:
      '{ "status": "SUCCEEDED", "orderId": "ORD-8492", "refundAmount": "₹1,450.00", "creditsDebited": 2 }',
  },
  HOSPITALITY: {
    label: 'Hospitality PMS',
    serviceLayer: 'BookingService / HousekeepingService',
    toolName: 'create_room_service_request',
    riskTier: 'MEDIUM',
    code: `@SupportController
@RequiredArgsConstructor
public class HotelSupportActions {
    private final RoomServiceDispatcher roomDispatcher;

    @SupportAction(name = "create_room_service_request", riskLevel = RiskLevel.MEDIUM, requiresConfirmation = true)
    public SupportActionResult<RoomTaskDto> requestRoomService(
            SupportExecutionContext ctx,
            @SupportParam(required = true) String bookingCode,
            @SupportParam(required = true) List<String> requestedItems) {

        return SupportActionResult.success(
            roomDispatcher.dispatchVerifiedGuestOrder(ctx.getVerifiedCustomerId(), bookingCode, requestedItems)
        );
    }
}`,
    outputJson:
      '{ "status": "SUCCEEDED", "room": "Suite-804", "etaMinutes": 15, "creditsDebited": 2 }',
  },
  HEALTHCARE: {
    label: 'Healthcare HIS',
    serviceLayer: 'AppointmentSlotService',
    toolName: 'reschedule_appointment',
    riskTier: 'MEDIUM',
    code: `@SupportController
@RequiredArgsConstructor
public class HospitalSupportActions {
    private final AppointmentService appointmentService;

    @SupportAction(name = "reschedule_appointment", riskLevel = RiskLevel.MEDIUM, requiresConfirmation = true)
    public SupportActionResult<AppointmentSlotDto> rescheduleAppointment(
            SupportExecutionContext ctx, // OTP_VERIFIED patient MRN
            @SupportParam(required = true) String appointmentId,
            @SupportParam(required = true) String preferredSlotIsoUtc) {

        return SupportActionResult.success(
            appointmentService.rescheduleForPatient(ctx.getVerifiedCustomerId(), appointmentId, preferredSlotIsoUtc)
        );
    }
}`,
    outputJson:
      '{ "status": "SUCCEEDED", "department": "Cardiology", "slotUtc": "2026-11-20T10:30:00Z", "creditsDebited": 2 }',
  },
  ITSM: {
    label: 'Enterprise ITSM',
    serviceLayer: 'IdentityDirectoryService',
    toolName: 'initiate_password_reset',
    riskTier: 'MEDIUM',
    code: `@SupportController
@RequiredArgsConstructor
public class ItsmSupportActions {
    private final IdentityDirectoryService directoryService;

    @SupportAction(name = "initiate_password_reset", riskLevel = RiskLevel.MEDIUM, requiresConfirmation = true)
    public SupportActionResult<UnlockAuditDto> unlockAndResetAccount(
            SupportExecutionContext ctx,
            @SupportParam(required = true) String employeeCode) {

        return SupportActionResult.success(
            directoryService.unlockVerifiedEmployee(ctx.getVerifiedCustomerId(), employeeCode)
        );
    }
}`,
    outputJson:
      '{ "status": "SUCCEEDED", "accountStatus": "UNLOCKED", "mfaPushSent": true, "creditsDebited": 2 }',
  },
};

export const DeveloperHubPage: React.FC = () => {
  const [selectedIndustry, setSelectedIndustry] = useState<IndustryKey>('ECOMMERCE');
  const activeSample = SDK_CODE_SAMPLES[selectedIndustry];

  return (
    <div className="min-h-screen bg-[#FAF9F6] text-slate-900">
      {/* Header */}
      <section className="border-b border-stone-200 py-12 lg:py-16">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
          <div className="inline-flex items-center gap-2 rounded-full border border-stone-300 bg-white px-3.5 py-1 text-xs font-semibold text-slate-700">
            <Terminal className="h-3.5 w-3.5 text-blue-700" />
            <span>Developer &amp; Architecture Integration Reference</span>
          </div>
          <h1 className="mt-4 font-['Plus_Jakarta_Sans'] text-3xl font-extrabold tracking-tight text-slate-900 sm:text-4xl">
            Integrate Existing Software Without Rewriting Your API Security.
          </h1>
          <p className="mt-3 max-w-3xl text-base text-slate-600">
            E-Desk separates canonical business capabilities (<code className="font-mono text-slate-900">ToolDefinition</code>)
            from your underlying execution transport. Connect via our drop-in{' '}
            <strong className="text-slate-900">Embedded Support SDK</strong>,{' '}
            <strong className="text-slate-900">Outbound mTLS Private Connector</strong>, or{' '}
            <strong className="text-slate-900">OpenAPI / REST Adapters</strong>.
          </p>
        </div>
      </section>

      {/* 1. Primary Embedded SDK (@SupportAction) */}
      <section className="border-b border-stone-200 py-14">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
          <div className="flex flex-col justify-between gap-4 md:flex-row md:items-end">
            <div>
              <p className="text-xs font-bold uppercase tracking-wider text-blue-700">
                Method A (Recommended for In-House Apps)
              </p>
              <h2 className="mt-1 font-['Plus_Jakarta_Sans'] text-2xl font-bold text-slate-900">
                Embedded Support SDK (<code className="font-mono text-blue-700">@SupportAction</code>)
              </h2>
              <p className="mt-1 max-w-2xl text-xs text-slate-600">
                Invokes your internal service layer directly, hydrates{' '}
                <code className="font-mono">SecurityContextHolder</code> via{' '}
                <code className="font-mono">SecurityContextBridge</code>, and auto-registers input/output
                JSON schemas on startup.
              </p>
            </div>

            <div className="flex flex-wrap gap-2">
              {(Object.keys(SDK_CODE_SAMPLES) as IndustryKey[]).map((k) => (
                <button
                  key={k}
                  type="button"
                  onClick={() => setSelectedIndustry(k)}
                  className={`rounded-lg px-3.5 py-2 text-xs font-semibold transition ${
                    selectedIndustry === k
                      ? 'bg-slate-900 text-white'
                      : 'border border-stone-300 bg-white text-slate-700 hover:bg-stone-100'
                  }`}
                >
                  {SDK_CODE_SAMPLES[k].label}
                </button>
              ))}
            </div>
          </div>

          <div className="mt-6 grid grid-cols-1 gap-6 lg:grid-cols-12">
            {/* Intentional dark code editor block inside light editorial layout */}
            <div className="rounded-2xl bg-slate-900 p-5 text-slate-100 shadow-sm lg:col-span-8">
              <div className="flex items-center justify-between border-b border-slate-800 pb-3">
                <div className="flex items-center gap-2 font-mono text-xs text-slate-300">
                  <Code2 className="h-4 w-4 text-blue-400" />
                  <span>ai-support-spring-boot-starter • {activeSample.serviceLayer}</span>
                </div>
                <span className="rounded bg-slate-800 px-2.5 py-0.5 font-mono text-[11px] text-emerald-400">
                  Tool: {activeSample.toolName} ({activeSample.riskTier})
                </span>
              </div>
              <pre className="mt-4 overflow-x-auto font-mono text-xs leading-relaxed text-slate-100">
                <code>{activeSample.code}</code>
              </pre>
              <div className="mt-4 rounded-xl border border-slate-800 bg-slate-950 p-3 font-mono text-xs text-emerald-400">
                Verified Return Payload: {activeSample.outputJson}
              </div>
            </div>

            <div className="flex flex-col justify-between rounded-2xl border border-stone-200 bg-white p-6 lg:col-span-4">
              <div className="space-y-4">
                <h3 className="font-['Plus_Jakarta_Sans'] text-base font-bold text-slate-900">
                  SDK Architectural Guarantees
                </h3>
                <ul className="space-y-3 text-xs text-slate-700">
                  <li className="flex items-start gap-2.5">
                    <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" />
                    <span>
                      <strong>Zero Frontend Filter Friction:</strong> Authenticates platform requests
                      via <code>HMAC-SHA256</code> or outbound <code>mTLS</code> tunnel—independent
                      of browser CSRF or cookie filters.
                    </span>
                  </li>
                  <li className="flex items-start gap-2.5">
                    <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" />
                    <span>
                      <strong>Context-Bound Customer ID:</strong>{' '}
                      <code>ctx.getVerifiedCustomerId()</code> is injected by the deterministic
                      Policy Engine from verified session state—never from LLM output.
                    </span>
                  </li>
                  <li className="flex items-start gap-2.5">
                    <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" />
                    <span>
                      <strong>End-to-End Idempotency &amp; Bulkhead Pool:</strong> Deduplicates{' '}
                      <code>X-Idempotency-Key</code> retries and isolates execution on a bounded
                      thread pool.
                    </span>
                  </li>
                </ul>
              </div>

              <div className="mt-6 border-t border-stone-200 pt-4">
                <Link
                  to="/onboarding"
                  className="inline-flex w-full items-center justify-center gap-2 rounded-xl bg-slate-900 px-4 py-3 text-xs font-semibold text-white transition hover:bg-slate-800"
                >
                  <span>Provision Workspace &amp; Get SDK Key</span>
                  <ArrowRight className="h-4 w-4" />
                </Link>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* 2. 6 Client Auth Modes & 4-Flow Voice Auth Bridge */}
      <section className="border-b border-stone-200 py-14">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
          <div className="grid grid-cols-1 gap-8 lg:grid-cols-2">
            <div className="rounded-2xl border border-stone-200 bg-white p-6 sm:p-8">
              <div className="flex items-center gap-2.5">
                <Lock className="h-5 w-5 text-blue-700" />
                <h2 className="font-['Plus_Jakarta_Sans'] text-xl font-bold text-slate-900">
                  6 Pluggable Client Authentication Modes
                </h2>
              </div>
              <p className="mt-2 text-xs text-slate-600">
                Connect any greenfield or legacy application on behalf of verified end users:
              </p>
              <div className="mt-5 space-y-3 text-xs">
                {[
                  [
                    'Mode 1: Embedded SDK + SecurityContextBridge',
                    'Signed SupportExecutionContext hydrates Spring Security / ThreadLocal principal directly.',
                  ],
                  [
                    'Mode 2: End-User JWT Pass-Through',
                    'Forwards active logged-in user Bearer JWT from web/mobile host app to your REST APIs.',
                  ],
                  [
                    'Mode 3: Client-Native OTP Handshake Bridge',
                    'Invokes your existing POST /send-otp & /verify-otp endpoints during a call/chat and caches the returned User JWT.',
                  ],
                  [
                    'Mode 4: OAuth 2.0 & RFC 8693 Token Exchange',
                    'Exchanges signed identity assertions for short-lived user-scoped tokens on Kong/Apigee/Keycloak.',
                  ],
                  [
                    'Mode 5: Declarative Custom Login Handshake',
                    'Executes configured pre-auth login endpoint, extracts token via JSONPath, and auto-refreshes on 401.',
                  ],
                  [
                    'Mode 6: Service Credential + Ownership Pre-Check',
                    'Runs mandatory get_order ownership check (order.customerId == session.customerId) before any mutation.',
                  ],
                ].map(([title, desc]) => (
                  <div key={title} className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-3.5">
                    <p className="font-bold text-slate-900">{title}</p>
                    <p className="mt-0.5 text-slate-600">{desc}</p>
                  </div>
                ))}
              </div>
            </div>

            <div className="rounded-2xl border border-stone-200 bg-white p-6 sm:p-8">
              <div className="flex items-center gap-2.5">
                <PhoneCall className="h-5 w-5 text-emerald-700" />
                <h2 className="font-['Plus_Jakarta_Sans'] text-xl font-bold text-slate-900">
                  4-Flow Voice Authentication &amp; Token Bridge
                </h2>
              </div>
              <p className="mt-2 text-xs text-slate-600">
                Lazy step-up authentication for PSTN/SIP and WebRTC callers (Speech + DTMF keypad).
                OTPs are intercepted by the Voice State Machine and never sent to the LLM:
              </p>
              <div className="mt-5 space-y-3 text-xs">
                {[
                  [
                    'Flow A: Client-Native OTP API Bridge',
                    'Triggers your /send-otp API, collects DTMF/spoken code, verifies via /verify-otp, and binds your native JWT to the encrypted voice session.',
                  ],
                  [
                    'Flow B: Platform Voice OTP/PIN + Embedded SDK',
                    'Verifies caller via SMS/WhatsApp OTP or 4-digit Support PIN, then invokes @SupportAction with OTP_VERIFIED context.',
                  ],
                  [
                    'Flow C: Service Token + Mandatory Ownership Pre-Check',
                    'Verifies caller phone identity and enforces pre-execution resource ownership assertions on legacy REST/SOAP endpoints.',
                  ],
                  [
                    'Flow D: Pre-Authenticated In-App WebRTC',
                    'Passes the logged-in mobile/web session assertion directly in the LiveKit WebRTC handshake—zero OTP prompt required.',
                  ],
                ].map(([title, desc]) => (
                  <div key={title} className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-3.5">
                    <p className="font-bold text-slate-900">{title}</p>
                    <p className="mt-0.5 text-slate-600">{desc}</p>
                  </div>
                ))}
              </div>

              <div className="mt-6 rounded-xl border border-stone-200 bg-stone-100 p-4 text-xs">
                <div className="flex items-center gap-2 font-bold text-slate-900">
                  <Server className="h-4 w-4 text-slate-700" />
                  <span>5-Service &amp; 3-Database Isolation Topology</span>
                </div>
                <p className="mt-1 text-slate-600">
                  Onboarding provisions isolated <code className="font-mono">tenant_&lt;key&gt;</code>{' '}
                  schemas across <code>core_platform_db</code>, <code>ai_knowledge_db</code> (pgvector),
                  and <code>integration_tunnel_db</code> via our two-phase gRPC{' '}
                  <code>TenantProvisioningSagaOrchestrator</code>.
                </p>
              </div>
            </div>
          </div>

          {/* Mobile App SDK & Omnichannel Integration Endpoints */}
          <div className="mt-10 rounded-2xl border border-stone-200 bg-white p-6 sm:p-8">
            <div className="flex items-center gap-2.5">
              <Code2 className="h-5 w-5 text-emerald-700" />
              <h2 className="font-['Plus_Jakarta_Sans'] text-xl font-bold text-slate-900">
                Mobile App SDK (Android / iOS / Flutter) &amp; Omnichannel APIs
              </h2>
            </div>
            <p className="mt-2 text-xs text-slate-600">
              Embed support directly inside mobile apps and connect WhatsApp, Email, and PSTN Voice onto one unified customer timeline:
            </p>
            <div className="mt-5 grid grid-cols-1 gap-4 md:grid-cols-2">
              <div className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-4 text-xs">
                <p className="font-bold text-slate-900">Android (Kotlin) / iOS (Swift) / Flutter REST Flow</p>
                <pre className="mt-2 overflow-x-auto rounded-lg bg-slate-900 p-3 font-mono text-[11px] text-stone-100">{`// 1. Initialize unified customer session
POST /api/v1/public/mobile/{tenantKey}/sessions
{
  "customerHandle": "+919876543210",
  "customerName": "Charan",
  "secondaryEmail": "charan@example.com",
  "preferredLanguage": "te-IN"
}

// 2. Send in-app support message (returns ticket + trackingToken)
POST /api/v1/public/mobile/{tenantKey}/messages
{ "senderHandle": "+919876543210", "message": "Where is my order?" }

// 3. Fetch unified cross-channel history (Voice + WhatsApp + Email + Chat)
GET /api/v1/public/mobile/{tenantKey}/history?handle=+919876543210`}</pre>
              </div>
              <div className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-4 text-xs space-y-2">
                <p className="font-bold text-slate-900">Webhook &amp; Track Ticket Security Endpoints</p>
                <ul className="space-y-1.5 font-mono text-[11px] text-slate-700">
                  <li><strong>WhatsApp (Twilio / Meta):</strong> POST /api/v1/public/webhooks/{'{tenantKey}'}/whatsapp</li>
                  <li><strong>Email Inbound (Mailgun/SendGrid):</strong> POST /api/v1/public/webhooks/{'{tenantKey}'}/email</li>
                  <li><strong>PSTN Voice (Twilio):</strong> POST /api/v1/voice/public/twilio/incoming</li>
                  <li><strong>PSTN Voice (Exotel):</strong> POST /api/v1/voice/public/exotel/incoming</li>
                  <li><strong>Track Ticket OTP:</strong> POST /api/v1/public/channels/{'{tenantKey}'}/tickets/track/request-otp</li>
                  <li><strong>Tokenized Ticket Access:</strong> GET /api/v1/public/channels/{'{tenantKey}'}/tickets/{'{ticketNumber}'}?track={'{token}'}</li>
                </ul>
              </div>
            </div>
          </div>
        </div>
      </section>
    </div>
  );
};
