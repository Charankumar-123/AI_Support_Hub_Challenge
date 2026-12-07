import React from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, CheckCircle2, Code2 } from 'lucide-react';
import type { PlanItemDto } from '../../../types/api';
import { formatCredits, formatPaiseToInr } from '../../../utils/dateAndFormat';
import { FALLBACK_PRICING_PLANS, type LandingPlanCardModel } from './landingData';

interface LandingPricingSectionProps {
  livePlans: PlanItemDto[];
  billingCycle: 'MONTHLY' | 'ANNUAL';
  currencyView: 'INR' | 'USD';
  recommendedPlan: string;
  onChangeBillingCycle: (cycle: 'MONTHLY' | 'ANNUAL') => void;
  onChangeCurrencyView: (currency: 'INR' | 'USD') => void;
  onStartOnboarding: (planCode: string, creditPackCode?: string) => void;
  calculatorSlot: React.ReactNode;
}

export const LandingPricingSection: React.FC<LandingPricingSectionProps> = ({
  livePlans,
  billingCycle,
  currencyView,
  recommendedPlan,
  onChangeBillingCycle,
  onChangeCurrencyView,
  onStartOnboarding,
  calculatorSlot,
}) => {
  const plans: LandingPlanCardModel[] =
    livePlans.length > 0
      ? livePlans.map((p) => ({
          code: p.planCode,
          name: p.displayName,
          badge: p.highlightBadge,
          monthlyPaise: p.monthlyPricePaise,
          annualPaise: p.annualPricePaise,
          usd: p.monthlyPriceUsd,
          credits: p.includedMonthlyCredits,
          seats: p.maxAgentSeats,
          highlights: [
            `${formatCredits(p.includedMonthlyCredits)} Support Credits included every month`,
            `Up to ${p.maxAgentSeats} Human Support Agent Seats`,
            p.tagline,
            ...p.entitlements.slice(0, 4).map((e) => e.replace(/_/g, ' ')),
          ],
        }))
      : FALLBACK_PRICING_PLANS;

  return (
    <section id="pricing" className="py-16 lg:py-24">
      <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
        <div className="flex flex-col justify-between gap-6 md:flex-row md:items-end">
          <div>
            <p className="text-xs font-bold uppercase tracking-wider text-emerald-700">
              Simple, Outcome-Aligned Pricing
            </p>
            <h2 className="mt-2 font-['Plus_Jakarta_Sans'] text-2xl font-bold text-slate-900 sm:text-4xl">
              Base Plan + Usage Credits You Control
            </h2>
            <p className="mt-2 max-w-2xl text-sm text-slate-600">
              Every plan includes human agent seats, omnichannel support, and a monthly allowance of
              Support Credits. Add top-up credits anytime—and{' '}
              <strong className="text-slate-900">
                never pay action credits if an operation fails
              </strong>
              .
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-3">
            <div className="inline-flex rounded-lg border border-stone-300 bg-white p-1">
              <button
                type="button"
                onClick={() => onChangeBillingCycle('MONTHLY')}
                className={`rounded-md px-3 py-1.5 text-xs font-semibold transition ${
                  billingCycle === 'MONTHLY'
                    ? 'bg-slate-900 text-white'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                Monthly Billing
              </button>
              <button
                type="button"
                onClick={() => onChangeBillingCycle('ANNUAL')}
                className={`rounded-md px-3 py-1.5 text-xs font-semibold transition ${
                  billingCycle === 'ANNUAL'
                    ? 'bg-slate-900 text-white'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                Annual (Save 17%)
              </button>
            </div>

            <div className="inline-flex rounded-lg border border-stone-300 bg-white p-1">
              <button
                type="button"
                onClick={() => onChangeCurrencyView('INR')}
                className={`rounded-md px-3 py-1.5 text-xs font-semibold transition ${
                  currencyView === 'INR'
                    ? 'bg-stone-200 text-slate-900'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                ₹ INR
              </button>
              <button
                type="button"
                onClick={() => onChangeCurrencyView('USD')}
                className={`rounded-md px-3 py-1.5 text-xs font-semibold transition ${
                  currencyView === 'USD'
                    ? 'bg-stone-200 text-slate-900'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                $ USD
              </button>
            </div>
          </div>
        </div>

        <div className="mt-10 grid grid-cols-1 gap-6 lg:grid-cols-3">
          {plans.map((plan) => {
            const isFeatured = plan.code === 'GROWTH';
            const isRecommended = recommendedPlan === plan.code;
            const priceLabel =
              currencyView === 'INR'
                ? formatPaiseToInr(
                    billingCycle === 'ANNUAL' ? plan.annualPaise : plan.monthlyPaise
                  )
                : `$${billingCycle === 'ANNUAL' ? plan.usd * 10 : plan.usd}`;

            return (
              <div
                key={plan.code}
                className={`flex flex-col justify-between rounded-2xl border bg-white p-6 sm:p-7 ${
                  isFeatured
                    ? 'border-slate-900 shadow-md ring-1 ring-slate-900'
                    : 'border-stone-200 shadow-sm'
                }`}
              >
                <div>
                  <div className="flex items-center justify-between gap-2">
                    <h3 className="font-['Plus_Jakarta_Sans'] text-lg font-bold text-slate-900">
                      {plan.name}
                    </h3>
                    {plan.badge && (
                      <span className="rounded-full bg-stone-100 px-3 py-1 text-[11px] font-semibold text-slate-800">
                        {plan.badge}
                      </span>
                    )}
                  </div>

                  <div className="mt-4 flex items-baseline gap-1.5">
                    <span className="font-['Plus_Jakarta_Sans'] text-3xl font-extrabold text-slate-900 tabular-nums">
                      {priceLabel}
                    </span>
                    <span className="text-xs text-slate-500">
                      / {billingCycle === 'ANNUAL' ? 'year' : 'month'}
                    </span>
                  </div>

                  <div className="mt-4 rounded-xl border border-emerald-200 bg-emerald-50/70 px-3.5 py-2.5">
                    <p className="text-xs font-bold text-emerald-900 tabular-nums">
                      Includes{' '}
                      {formatCredits(
                        billingCycle === 'ANNUAL' ? plan.credits * 12 : plan.credits
                      )}{' '}
                      Support Credits
                    </p>
                    <p className="text-[11px] text-emerald-800">
                      Top up extra credits anytime or enable Auto-Recharge
                    </p>
                  </div>

                  <ul className="mt-6 space-y-2.5 text-xs text-slate-700">
                    {plan.highlights.map((h) => (
                      <li key={h} className="flex items-start gap-2.5">
                        <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" />
                        <span>{h}</span>
                      </li>
                    ))}
                  </ul>
                </div>

                <div className="mt-8">
                  {isRecommended && (
                    <p className="mb-2 text-center text-xs font-semibold text-emerald-700">
                      ★ Best match for your estimated volume below
                    </p>
                  )}
                  <button
                    type="button"
                    onClick={() =>
                      onStartOnboarding(plan.code, plan.code === 'GROWTH' ? 'PACK_25K' : 'NONE')
                    }
                    className={`flex w-full items-center justify-center gap-2 rounded-xl px-4 py-3 text-xs font-semibold transition ${
                      isFeatured
                        ? 'bg-slate-900 text-white hover:bg-slate-800'
                        : 'border border-stone-300 bg-[#FAF9F6] text-slate-900 hover:bg-stone-100'
                    }`}
                  >
                    <span>Choose {plan.name}</span>
                    <ArrowRight className="h-4 w-4" />
                  </button>
                </div>
              </div>
            );
          })}
        </div>

        {calculatorSlot}

        <div className="mt-12 flex flex-col items-start justify-between gap-4 rounded-2xl border border-stone-300 bg-stone-100/90 p-6 sm:flex-row sm:items-center">
          <div className="flex items-start gap-3.5">
            <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-slate-900 text-white">
              <Code2 className="h-5 w-5" />
            </div>
            <div>
              <h3 className="font-['Plus_Jakarta_Sans'] text-base font-bold text-slate-900">
                Evaluating Technical Integration for Your Engineering Team?
              </h3>
              <p className="mt-0.5 text-xs text-slate-600">
                Explore our dedicated Developer Hub for the 15-line{' '}
                <code className="font-mono text-slate-800">@SupportAction</code> SDK, private
                network connector, REST/OpenAPI adapters, and system architecture.
              </p>
            </div>
          </div>
          <Link
            to="/developers"
            className="inline-flex shrink-0 items-center gap-2 rounded-xl border border-slate-900 bg-white px-4 py-2.5 text-xs font-semibold text-slate-900 transition hover:bg-slate-900 hover:text-white"
          >
            <span>Open Developer &amp; Integration Hub</span>
            <ArrowRight className="h-3.5 w-3.5" />
          </Link>
        </div>
      </div>
    </section>
  );
};
