import React from 'react';
import { ArrowRight, PhoneCall, Wallet } from 'lucide-react';

interface LandingHeroSectionProps {
  onStartOnboarding: (planCode: string, creditPackCode?: string) => void;
}

export const LandingHeroSection: React.FC<LandingHeroSectionProps> = ({ onStartOnboarding }) => {
  return (
    <section className="border-b border-stone-200 pt-12 pb-20 lg:pt-16 lg:pb-24">
      <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
        <div className="grid grid-cols-1 gap-12 lg:grid-cols-12 lg:items-center">
          <div className="lg:col-span-7">
            <div className="inline-flex items-center gap-2 rounded-full border border-stone-300 bg-white px-3.5 py-1.5 text-xs font-semibold text-slate-700 shadow-sm">
              <span className="h-2 w-2 rounded-full bg-emerald-600" />
              <span>Unified Phone Voice &amp; Digital Customer Operations</span>
            </div>

            <h1 className="mt-6 font-['Plus_Jakarta_Sans'] text-4xl font-extrabold tracking-tight text-slate-900 sm:text-5xl lg:leading-[1.12]">
              Customer Support That Completes Real Work—On the Phone and in Chat.
            </h1>

            <p className="mt-5 max-w-2xl text-base leading-relaxed text-slate-600 sm:text-lg">
              Standard chatbots only quote help articles or create another ticket for your staff to
              handle later. <strong className="font-semibold text-slate-900">E-Desk</strong>{' '}
              connects to your existing business software to verify customers, complete routine
              requests like order cancellations or appointment changes immediately, and hand over
              complex cases to your team with full context.
            </p>

            <div className="mt-8 flex flex-wrap items-center gap-4">
              <button
                type="button"
                onClick={() => onStartOnboarding('GROWTH', 'PACK_25K')}
                className="inline-flex items-center gap-2 rounded-xl bg-slate-900 px-6 py-3.5 text-sm font-semibold text-white shadow-sm transition hover:bg-slate-800"
              >
                <span>Start Organization Onboarding</span>
                <ArrowRight className="h-4 w-4" />
              </button>
              <a
                href="#pricing"
                className="inline-flex items-center gap-2 rounded-xl border border-stone-300 bg-white px-5 py-3.5 text-sm font-semibold text-slate-800 transition hover:bg-stone-50"
              >
                <Wallet className="h-4 w-4 text-blue-700" />
                <span>Estimate Your Monthly Cost</span>
              </a>
            </div>

            <div className="mt-10 grid grid-cols-3 gap-6 border-t border-stone-200 pt-8">
              <div>
                <p className="font-['Plus_Jakarta_Sans'] text-2xl font-bold text-slate-900 tabular-nums">
                  70%+
                </p>
                <p className="mt-1 text-xs leading-snug text-slate-600">
                  Routine phone &amp; chat requests resolved without waiting for an agent
                </p>
              </div>
              <div>
                <p className="font-['Plus_Jakarta_Sans'] text-2xl font-bold text-emerald-700 tabular-nums">
                  1 Credit = 1 Min
                </p>
                <p className="mt-1 text-xs leading-snug text-slate-600">
                  Exact pro-rata voice billing; Text Chat, WhatsApp, Email &amp; Tool Actions are free
                </p>
              </div>
              <div>
                <p className="font-['Plus_Jakarta_Sans'] text-2xl font-bold text-slate-900 tabular-nums">
                  No Rip &amp; Replace
                </p>
                <p className="mt-1 text-xs leading-snug text-slate-600">
                  Works directly with your current OMS, PMS, HIS, CRM, or custom software
                </p>
              </div>
            </div>
          </div>

          <div className="lg:col-span-5">
            <div className="rounded-2xl border border-stone-200/90 bg-white p-6 shadow-sm">
              <div className="flex items-center justify-between border-b border-stone-100 pb-4">
                <div className="flex items-center gap-2.5">
                  <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-emerald-50 text-emerald-700">
                    <PhoneCall className="h-4 w-4" />
                  </div>
                  <div>
                    <p className="text-xs font-bold text-slate-900">
                      Live Customer Resolution Example
                    </p>
                    <p className="text-[11px] text-slate-500">
                      Inbound Phone Call or Website Chat • Resolved in 14 Seconds
                    </p>
                  </div>
                </div>
                <span className="rounded-full bg-emerald-50 px-2.5 py-1 text-[11px] font-semibold text-emerald-800">
                  Resolved Automatically
                </span>
              </div>

              <div className="mt-5 space-y-3.5 text-xs">
                <div className="rounded-xl bg-stone-100/90 p-3.5 text-slate-800">
                  <p className="text-[11px] font-semibold text-slate-500">CUSTOMER REQUEST</p>
                  <p className="mt-1 text-sm font-medium text-slate-900">
                    “I need to cancel order #ORD-8492—I accidentally selected the wrong delivery
                    address.”
                  </p>
                </div>

                <div className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-3.5">
                  <div className="flex items-center justify-between">
                    <span className="text-[11px] font-semibold text-slate-600">
                      1. CALLER IDENTITY &amp; POLICY CHECK
                    </span>
                    <span className="text-[11px] font-semibold text-emerald-700">
                      ✓ Verified Customer
                    </span>
                  </div>
                  <p className="mt-1 text-slate-600">
                    Customer verified via 4-digit SMS code • Confirmed order belongs to this
                    customer and has not yet shipped.
                  </p>
                </div>

                <div className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-3.5">
                  <div className="flex items-center justify-between">
                    <span className="text-[11px] font-semibold text-slate-600">
                      2. CUSTOMER CONFIRMATION
                    </span>
                    <span className="text-[11px] font-semibold text-blue-700">
                      ✓ Confirmed by Caller
                    </span>
                  </div>
                  <p className="mt-1 text-slate-600">
                    Asked customer whether they prefer refund to original card or store wallet →
                    Customer selected Original Card.
                  </p>
                </div>

                <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 p-3.5">
                  <div className="flex items-center justify-between">
                    <span className="text-[11px] font-bold text-emerald-900">
                      3. ACTION COMPLETED IN YOUR SYSTEM
                    </span>
                    <span className="text-[11px] font-semibold text-emerald-800">
                      2 Credits Used
                    </span>
                  </div>
                  <p className="mt-1 font-medium text-emerald-950">
                    “Your order #ORD-8492 is cancelled and your ₹1,450 refund has been initiated.
                    You’ll receive an SMS receipt shortly.”
                  </p>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
};
