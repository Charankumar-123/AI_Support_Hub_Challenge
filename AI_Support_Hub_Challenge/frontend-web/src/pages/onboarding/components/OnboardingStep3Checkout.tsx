import React from 'react';
import { ArrowLeft, CreditCard, Loader2, Lock, ShieldCheck } from 'lucide-react';
import type { RazorpayOrderResponseDto } from '../../../types/api';
import { formatCredits, formatPaiseToInr } from '../../../utils/dateAndFormat';

interface OnboardingStep3CheckoutProps {
  razorpayOrder: RazorpayOrderResponseDto;
  submitting: boolean;
  onLaunchPayment: () => void;
  onBack: () => void;
}

export const OnboardingStep3Checkout: React.FC<OnboardingStep3CheckoutProps> = ({
  razorpayOrder,
  submitting,
  onLaunchPayment,
  onBack,
}) => {
  return (
    <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm sm:p-8">
      <div className="flex items-center gap-3 border-b border-stone-200 pb-5">
        <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-blue-50 text-blue-700">
          <CreditCard className="h-5 w-5" />
        </div>
        <div>
          <h1 className="font-['Plus_Jakarta_Sans'] text-xl font-bold text-slate-900">
            Step 3: Complete Payment via Razorpay
          </h1>
          <p className="text-xs text-slate-600">
            Order Reference:{' '}
            <code className="font-mono text-slate-800">{razorpayOrder.razorpayOrderId}</code> •
            Verified automatically via Razorpay server webhook.
          </p>
        </div>
      </div>

      <div className="mt-6 grid grid-cols-1 gap-6 lg:grid-cols-12">
        <div className="space-y-4 rounded-xl border border-stone-200 bg-[#FAF9F6] p-5 lg:col-span-7">
          <h2 className="text-sm font-bold text-slate-900">Order Details</h2>
          <div className="grid grid-cols-2 gap-3 text-xs">
            <div className="rounded-lg border border-stone-200 bg-white p-3.5">
              <span className="text-[11px] font-semibold text-slate-500">ORGANIZATION</span>
              <p className="mt-1 font-bold text-slate-900">{razorpayOrder.organizationName}</p>
              <p className="text-[11px] text-slate-500">{razorpayOrder.adminEmail}</p>
            </div>
            <div className="rounded-lg border border-stone-200 bg-white p-3.5">
              <span className="text-[11px] font-semibold text-slate-500">SELECTED PLAN</span>
              <p className="mt-1 font-bold text-slate-900">
                {razorpayOrder.planCode} ({razorpayOrder.billingCycle})
              </p>
              <p className="text-[11px] text-emerald-700">Verified Server Pricing</p>
            </div>
            <div className="rounded-lg border border-stone-200 bg-white p-3.5">
              <span className="text-[11px] font-semibold text-slate-500">AMOUNT DUE</span>
              <p className="mt-1 text-base font-extrabold text-slate-900 tabular-nums">
                {formatPaiseToInr(razorpayOrder.expectedAmountPaise)}
              </p>
            </div>
            <div className="rounded-lg border border-stone-200 bg-white p-3.5">
              <span className="text-[11px] font-semibold text-slate-500">
                SUPPORT CREDITS INCLUDED
              </span>
              <p className="mt-1 text-base font-extrabold text-emerald-700 tabular-nums">
                {formatCredits(razorpayOrder.expectedTotalCredits)} Credits
              </p>
            </div>
          </div>

          <div className="rounded-xl border border-stone-200 bg-white p-4 text-xs text-slate-600">
            <div className="flex items-center gap-2 font-bold text-slate-900">
              <Lock className="h-4 w-4 text-emerald-700" />
              <span>Protected against Network Interruptions</span>
            </div>
            <p className="mt-1 leading-relaxed">
              As soon as Razorpay confirms your payment, your organization workspace and support
              credits are activated automatically in the background—even if your browser connection
              drops.
            </p>
          </div>
        </div>

        <div className="flex flex-col justify-between rounded-xl border border-stone-200 bg-[#FAF9F6] p-6 lg:col-span-5">
          <div>
            <span className="text-xs font-bold uppercase tracking-wider text-emerald-700">
              Instant Activation
            </span>
            <p className="mt-2 text-sm text-slate-700">
              Complete your payment of{' '}
              <strong className="text-slate-900">
                {formatPaiseToInr(razorpayOrder.expectedAmountPaise)}
              </strong>{' '}
              to initialize your dedicated workspace and sign in as Organization Administrator.
            </p>
          </div>

          <div className="mt-6 space-y-3">
            <button
              type="button"
              onClick={onLaunchPayment}
              disabled={submitting}
              className="flex w-full items-center justify-center gap-2 rounded-xl bg-slate-900 px-5 py-3.5 text-xs font-semibold text-white shadow-sm transition hover:bg-slate-800 disabled:opacity-50"
            >
              {submitting ? (
                <>
                  <Loader2 className="h-4 w-4 animate-spin" />
                  <span>Verifying Payment &amp; Initializing Workspace...</span>
                </>
              ) : (
                <>
                  <ShieldCheck className="h-4 w-4" />
                  <span>
                    Pay {formatPaiseToInr(razorpayOrder.expectedAmountPaise)} with Razorpay
                  </span>
                </>
              )}
            </button>

            <button
              type="button"
              onClick={onBack}
              disabled={submitting}
              className="flex w-full items-center justify-center gap-1.5 rounded-xl border border-stone-300 bg-white py-2.5 text-xs font-semibold text-slate-700 hover:bg-stone-50"
            >
              <ArrowLeft className="h-3.5 w-3.5" />
              Change Plan or Credit Pack
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
