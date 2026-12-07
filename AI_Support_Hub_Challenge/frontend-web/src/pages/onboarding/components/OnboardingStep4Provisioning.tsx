import React from 'react';
import { CheckCircle2, Loader2, RefreshCw, Server, Sparkles } from 'lucide-react';
import type {
  OnboardingProvisioningStatusResponseDto,
  RazorpayOrderResponseDto,
} from '../../../types/api';
import { formatCredits, formatPaiseToInr } from '../../../utils/dateAndFormat';

interface OnboardingStep4ProvisioningProps {
  organizationName: string;
  razorpayOrder: RazorpayOrderResponseDto | null;
  provisioningStatus: OnboardingProvisioningStatusResponseDto | null;
  submitting: boolean;
  onRetryProvisioning: () => void;
  onOpenConsole: () => void;
}

export const OnboardingStep4Provisioning: React.FC<OnboardingStep4ProvisioningProps> = ({
  organizationName,
  razorpayOrder,
  provisioningStatus,
  submitting,
  onRetryProvisioning,
  onOpenConsole,
}) => {
  const milestones = [
    {
      label: '1. Payment Verified & Support Credit Wallet Credited',
      detail: `Confirmed ${formatPaiseToInr(
        provisioningStatus?.expectedAmountPaise || razorpayOrder?.expectedAmountPaise || 0
      )} payment • Added ${formatCredits(
        provisioningStatus?.grantedTotalCredits || razorpayOrder?.expectedTotalCredits || 0
      )} Support Credits to your wallet.`,
      done: Boolean(provisioningStatus?.paymentAndWalletCommitted),
    },
    {
      label: '2. Dedicated Support Workspace, Team Roles & SLA Policies Created',
      detail:
        'Configured administrator account, support agent roles, departments, and response-time SLAs.',
      done: Boolean(provisioningStatus?.coreSchemaReady),
    },
    {
      label: '3. AI Concierge, Knowledge Base & Industry Actions Enabled',
      detail:
        'Activated your industry workflow templates, safety approval rules, and document search.',
      done: Boolean(provisioningStatus?.aiSchemaReady),
    },
    {
      label: '4. Software Integration & Secure Connection Hub Initialized',
      detail:
        'Generated your workspace integration keys for connecting your existing applications.',
      done: Boolean(provisioningStatus?.integrationSchemaReady),
    },
  ];

  return (
    <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm sm:p-8">
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-stone-200 pb-5">
        <div className="flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-emerald-50 text-emerald-700">
            <Server className="h-5 w-5" />
          </div>
          <div>
            <h1 className="font-['Plus_Jakarta_Sans'] text-xl font-bold text-slate-900">
              Step 4: Setting Up Your Organization Workspace
            </h1>
            <p className="text-xs text-slate-600">
              Initializing dedicated data isolation, support queues, AI knowledge base, and initial
              credit wallet for <strong>{razorpayOrder?.organizationName || organizationName}</strong>
              .
            </p>
          </div>
        </div>

        {provisioningStatus?.sagaStatus === 'COMPLETED' ? (
          <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 px-3 py-1 text-xs font-bold text-emerald-800">
            <CheckCircle2 className="h-4 w-4 text-emerald-700" />
            Workspace Ready
          </span>
        ) : (
          <span className="inline-flex items-center gap-1.5 rounded-full bg-stone-100 px-3 py-1 text-xs font-bold text-slate-700">
            <Loader2 className="h-3.5 w-3.5 animate-spin" />
            Initializing...
          </span>
        )}
      </div>

      <div className="mt-6 space-y-3.5">
        {milestones.map((item) => (
          <div
            key={item.label}
            className={`flex items-start gap-3.5 rounded-xl border p-4 ${
              item.done
                ? 'border-emerald-200 bg-emerald-50/50'
                : 'border-stone-200 bg-[#FAF9F6]'
            }`}
          >
            {item.done ? (
              <CheckCircle2 className="mt-0.5 h-5 w-5 shrink-0 text-emerald-700" />
            ) : (
              <Loader2 className="mt-0.5 h-5 w-5 shrink-0 animate-spin text-slate-700" />
            )}
            <div>
              <p className="text-xs font-bold text-slate-900">{item.label}</p>
              <p className="mt-0.5 text-xs text-slate-600">{item.detail}</p>
            </div>
          </div>
        ))}
      </div>

      {provisioningStatus?.sagaStatus === 'FAILED_RETRYABLE' && (
        <div className="mt-6 rounded-xl border border-amber-300 bg-amber-50 p-5">
          <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
            <div>
              <h3 className="text-sm font-bold text-amber-950">
                Your Payment &amp; Credits Are Safe ✓ — Retrying Workspace Setup
              </h3>
              <p className="mt-1 text-xs text-amber-900">
                A temporary setup step needed a retry ({provisioningStatus.lastError}). Your{' '}
                <strong>{formatCredits(provisioningStatus.grantedTotalCredits)} Credits</strong> are
                safely stored. Click below to finish workspace setup at zero extra charge.
              </p>
            </div>
            <button
              type="button"
              onClick={onRetryProvisioning}
              disabled={submitting}
              className="inline-flex shrink-0 items-center gap-2 rounded-xl bg-slate-900 px-4 py-2.5 text-xs font-semibold text-white hover:bg-slate-800"
            >
              <RefreshCw className="h-4 w-4" />
              <span>Complete Setup Now</span>
            </button>
          </div>
        </div>
      )}

      {provisioningStatus?.sagaStatus === 'COMPLETED' && (
        <div className="mt-6 flex items-center justify-between rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
          <div className="flex items-center gap-3">
            <Sparkles className="h-5 w-5 text-emerald-700" />
            <div className="text-xs">
              <p className="font-bold text-slate-900">
                Signing You In as Organization Administrator...
              </p>
              <p className="text-slate-600">Redirecting to your Organization Admin Console.</p>
            </div>
          </div>
          <button
            type="button"
            onClick={onOpenConsole}
            className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-semibold text-white hover:bg-slate-800"
          >
            Open Console →
          </button>
        </div>
      )}
    </div>
  );
};
