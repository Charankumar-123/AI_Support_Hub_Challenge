import React from 'react';
import { ArrowLeft, ArrowRight, CheckCircle2, Loader2, Wallet } from 'lucide-react';
import type { PricingCatalogResponseDto } from '../../../types/api';
import { formatCredits, formatPaiseToInr } from '../../../utils/dateAndFormat';

interface OnboardingStep2PlanSelectionProps {
  organizationName: string;
  catalog: PricingCatalogResponseDto;
  planCode: string;
  billingCycle: 'MONTHLY' | 'ANNUAL';
  creditPackCode: string;
  autoRechargeEnabled: boolean;
  submitting: boolean;
  onSelectPlan: (code: string) => void;
  onSelectBillingCycle: (cycle: 'MONTHLY' | 'ANNUAL') => void;
  onSelectCreditPack: (code: string) => void;
  onToggleAutoRecharge: (enabled: boolean) => void;
  onBack: () => void;
  onCreateOrder: () => void;
}

export const OnboardingStep2PlanSelection: React.FC<OnboardingStep2PlanSelectionProps> = ({
  organizationName,
  catalog,
  planCode,
  billingCycle,
  creditPackCode,
  autoRechargeEnabled,
  submitting,
  onSelectPlan,
  onSelectBillingCycle,
  onSelectCreditPack,
  onToggleAutoRecharge,
  onBack,
  onCreateOrder,
}) => {
  const selectedPlanObj = catalog.plans.find((p) => p.planCode === planCode);
  const selectedPackObj = catalog.creditTopUpPacks.find((c) => c.packCode === creditPackCode);

  const previewBasePaise = selectedPlanObj
    ? billingCycle === 'ANNUAL'
      ? selectedPlanObj.annualPricePaise
      : selectedPlanObj.monthlyPricePaise
    : 0;
  const previewPackPaise = selectedPackObj ? selectedPackObj.pricePaise : 0;
  const previewTotalPaise = previewBasePaise + previewPackPaise;
  const previewPlanCredits = selectedPlanObj
    ? billingCycle === 'ANNUAL'
      ? selectedPlanObj.includedMonthlyCredits * 12
      : selectedPlanObj.includedMonthlyCredits
    : 0;
  const previewTotalCredits = previewPlanCredits + (selectedPackObj?.credits || 0);

  return (
    <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm sm:p-8">
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-stone-200 pb-5">
        <div className="flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-emerald-50 text-emerald-700">
            <Wallet className="h-5 w-5" />
          </div>
          <div>
            <h1 className="font-['Plus_Jakarta_Sans'] text-xl font-bold text-slate-900">
              Step 2: Choose Your Plan &amp; Initial Support Credits
            </h1>
            <p className="text-xs text-slate-600">
              Workspace: <strong className="text-slate-900">{organizationName}</strong> • Action
              credits are deducted only when customer actions complete successfully.
            </p>
          </div>
        </div>

        <div className="inline-flex rounded-lg border border-stone-300 bg-[#FAF9F6] p-1">
          <button
            type="button"
            onClick={() => onSelectBillingCycle('MONTHLY')}
            className={`rounded-md px-3 py-1.5 text-xs font-semibold transition ${
              billingCycle === 'MONTHLY'
                ? 'bg-slate-900 text-white'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            Monthly
          </button>
          <button
            type="button"
            onClick={() => onSelectBillingCycle('ANNUAL')}
            className={`rounded-md px-3 py-1.5 text-xs font-semibold transition ${
              billingCycle === 'ANNUAL'
                ? 'bg-slate-900 text-white'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            Annual (2 Months Free)
          </button>
        </div>
      </div>

      <div className="mt-6">
        <label className="block text-xs font-bold uppercase tracking-wider text-slate-500">
          1. Select Base Subscription Plan
        </label>
        <div className="mt-3 grid grid-cols-1 gap-4 md:grid-cols-3">
          {catalog.plans.map((p) => {
            const selected = planCode === p.planCode;
            const pricePaise =
              billingCycle === 'ANNUAL' ? p.annualPricePaise : p.monthlyPricePaise;
            const planCredits =
              billingCycle === 'ANNUAL'
                ? p.includedMonthlyCredits * 12
                : p.includedMonthlyCredits;
            return (
              <button
                key={p.planCode}
                type="button"
                onClick={() => onSelectPlan(p.planCode)}
                className={`flex flex-col justify-between rounded-xl border p-4 text-left transition ${
                  selected
                    ? 'border-slate-900 bg-stone-50 ring-1 ring-slate-900'
                    : 'border-stone-200 bg-white hover:border-stone-300'
                }`}
              >
                <div>
                  <div className="flex items-center justify-between">
                    <span className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                      {p.displayName}
                    </span>
                    {selected && <CheckCircle2 className="h-4 w-4 text-slate-900" />}
                  </div>
                  <p className="mt-2 font-['Plus_Jakarta_Sans'] text-xl font-extrabold text-slate-900 tabular-nums">
                    {formatPaiseToInr(pricePaise)}
                    <span className="text-xs font-normal text-slate-500">
                      /{billingCycle === 'ANNUAL' ? 'yr' : 'mo'}
                    </span>
                  </p>
                  <p className="mt-1 text-xs font-bold text-emerald-700 tabular-nums">
                    Includes {formatCredits(planCredits)} Support Credits
                  </p>
                  <p className="mt-2 text-xs text-slate-600">{p.tagline}</p>
                </div>
                <p className="mt-3 border-t border-stone-200 pt-2 text-[11px] font-medium text-slate-500">
                  Up to {p.maxAgentSeats} Human Support Agent Seats
                </p>
              </button>
            );
          })}
        </div>
      </div>

      <div className="mt-8">
        <label className="block text-xs font-bold uppercase tracking-wider text-slate-500">
          2. Add Optional Extra Support Credits (With Volume Bonus)
        </label>
        <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
          {catalog.creditTopUpPacks.map((pack) => {
            const selected = creditPackCode === pack.packCode;
            return (
              <button
                key={pack.packCode}
                type="button"
                onClick={() => onSelectCreditPack(pack.packCode)}
                className={`rounded-xl border p-3.5 text-left transition ${
                  selected
                    ? 'border-emerald-700 bg-emerald-50/50 ring-1 ring-emerald-700'
                    : 'border-stone-200 bg-white hover:border-stone-300'
                }`}
              >
                <div className="flex items-center justify-between">
                  <span className="text-xs font-bold text-slate-900 tabular-nums">
                    {pack.packCode === 'NONE'
                      ? 'Plan Credits Only'
                      : `+${formatCredits(pack.credits)} Credits`}
                  </span>
                  {pack.bonusPercentage > 0 && (
                    <span className="rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-bold text-emerald-800">
                      +{pack.bonusPercentage}% Bonus
                    </span>
                  )}
                </div>
                <p className="mt-1.5 text-sm font-bold text-slate-900 tabular-nums">
                  {pack.pricePaise === 0 ? '₹0' : formatPaiseToInr(pack.pricePaise)}
                </p>
                <p className="mt-0.5 text-[11px] text-slate-600">{pack.displayName}</p>
              </button>
            );
          })}
        </div>
      </div>

      <div className="mt-8 grid grid-cols-1 gap-6 border-t border-stone-200 pt-6 lg:grid-cols-12">
        <div className="space-y-3 lg:col-span-7">
          <label className="flex cursor-pointer items-start gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
            <input
              type="checkbox"
              checked={autoRechargeEnabled}
              onChange={(e) => onToggleAutoRecharge(e.target.checked)}
              className="mt-1 h-4 w-4 rounded accent-slate-900"
            />
            <div className="text-xs">
              <p className="font-bold text-slate-900">
                Enable Automatic Credit Top-Up Protection (Recommended)
              </p>
              <p className="mt-1 text-slate-600">
                Automatically recharge your credit balance when remaining credits drop below{' '}
                <strong>2,000 credits</strong> so customer phone calls and chats never pause.
              </p>
            </div>
          </label>
        </div>

        <div className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-5 lg:col-span-5">
          <p className="text-xs font-bold uppercase tracking-wider text-slate-500">
            Billing &amp; Credit Summary
          </p>
          <div className="mt-3 space-y-2 text-xs">
            <div className="flex justify-between text-slate-700">
              <span>
                {selectedPlanObj?.displayName} ({billingCycle})
              </span>
              <span className="font-semibold tabular-nums">
                {formatPaiseToInr(previewBasePaise)}
              </span>
            </div>
            <div className="flex justify-between text-slate-700">
              <span>Extra Credit Pack ({creditPackCode})</span>
              <span className="font-semibold tabular-nums">
                {formatPaiseToInr(previewPackPaise)}
              </span>
            </div>
            <div className="flex justify-between border-t border-stone-200 pt-2.5 text-sm font-bold text-slate-900">
              <span>Total Payable</span>
              <span className="text-lg text-slate-900 tabular-nums">
                {formatPaiseToInr(previewTotalPaise)}
              </span>
            </div>
            <div className="flex justify-between rounded-lg bg-emerald-50 px-3 py-2 text-xs font-bold text-emerald-900 tabular-nums">
              <span>Total Support Credits Granted:</span>
              <span>{formatCredits(previewTotalCredits)} Credits</span>
            </div>
          </div>

          <div className="mt-5 flex items-center justify-between gap-3">
            <button
              type="button"
              onClick={onBack}
              className="inline-flex items-center gap-1.5 rounded-xl border border-stone-300 bg-white px-3.5 py-2.5 text-xs font-semibold text-slate-700 hover:bg-stone-50"
            >
              <ArrowLeft className="h-3.5 w-3.5" />
              Back
            </button>
            <button
              type="button"
              onClick={onCreateOrder}
              disabled={submitting}
              className="inline-flex flex-1 items-center justify-center gap-2 rounded-xl bg-slate-900 px-5 py-2.5 text-xs font-semibold text-white transition hover:bg-slate-800 disabled:opacity-50"
            >
              {submitting ? (
                <>
                  <Loader2 className="h-4 w-4 animate-spin" />
                  <span>Preparing Checkout...</span>
                </>
              ) : (
                <>
                  <span>Continue to Razorpay Payment</span>
                  <ArrowRight className="h-4 w-4" />
                </>
              )}
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
