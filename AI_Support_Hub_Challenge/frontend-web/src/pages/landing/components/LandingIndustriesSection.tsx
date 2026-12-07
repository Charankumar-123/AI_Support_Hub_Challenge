import React from 'react';
import { ArrowRight, Building2, CheckCircle2 } from 'lucide-react';
import { INDUSTRY_SOLUTIONS, type IndustryKey } from './landingData';

interface LandingIndustriesSectionProps {
  selectedIndustry: IndustryKey;
  onSelectIndustry: (industry: IndustryKey) => void;
  onStartOnboarding: (planCode: string, creditPackCode?: string) => void;
}

export const LandingIndustriesSection: React.FC<LandingIndustriesSectionProps> = ({
  selectedIndustry,
  onSelectIndustry,
  onStartOnboarding,
}) => {
  const activeIndustry = INDUSTRY_SOLUTIONS[selectedIndustry];

  return (
    <section id="industries" className="border-b border-stone-200 py-16 lg:py-20">
      <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
        <div className="flex flex-col justify-between gap-6 md:flex-row md:items-end">
          <div>
            <p className="text-xs font-bold uppercase tracking-wider text-blue-700">
              Tailored to Your Operations
            </p>
            <h2 className="mt-2 font-['Plus_Jakarta_Sans'] text-2xl font-bold text-slate-900 sm:text-3xl">
              One Platform Across Every Service Industry
            </h2>
            <p className="mt-2 max-w-2xl text-sm text-slate-600">
              Whether you run an online store, a hotel group, a multi-specialty hospital, or an
              enterprise helpdesk, E-Desk adapts to your exact policies and existing software.
            </p>
          </div>

          <div className="flex flex-wrap gap-2">
            {(Object.keys(INDUSTRY_SOLUTIONS) as IndustryKey[]).map((key) => (
              <button
                key={key}
                type="button"
                onClick={() => onSelectIndustry(key)}
                className={`rounded-lg px-4 py-2 text-xs font-semibold transition ${
                  selectedIndustry === key
                    ? 'bg-slate-900 text-white shadow-sm'
                    : 'border border-stone-300 bg-white text-slate-700 hover:bg-stone-50'
                }`}
              >
                {INDUSTRY_SOLUTIONS[key].name}
              </button>
            ))}
          </div>
        </div>

        <div className="mt-8 grid grid-cols-1 gap-8 lg:grid-cols-12">
          <div className="rounded-2xl border border-stone-200 bg-white p-6 sm:p-8 lg:col-span-7">
            <div className="flex items-center justify-between border-b border-stone-100 pb-4">
              <div>
                <h3 className="font-['Plus_Jakarta_Sans'] text-xl font-bold text-slate-900">
                  {activeIndustry.name}
                </h3>
                <p className="mt-1 text-xs text-slate-600">{activeIndustry.subtitle}</p>
              </div>
              <Building2 className="h-6 w-6 text-slate-400" />
            </div>

            <div className="mt-6 space-y-4">
              <div className="rounded-xl bg-stone-100/80 p-4">
                <p className="text-[11px] font-bold uppercase tracking-wider text-slate-500">
                  What the Customer Asks (Phone or Chat)
                </p>
                <p className="mt-1.5 text-sm font-medium text-slate-900">
                  {activeIndustry.customerQuestion}
                </p>
              </div>

              <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                <div className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
                  <p className="text-[11px] font-bold uppercase tracking-wider text-slate-500">
                    Identity Verification
                  </p>
                  <p className="mt-1.5 text-xs leading-relaxed text-slate-700">
                    {activeIndustry.verificationStep}
                  </p>
                </div>

                <div className="rounded-xl border border-emerald-200 bg-emerald-50/60 p-4">
                  <p className="text-[11px] font-bold uppercase tracking-wider text-emerald-800">
                    Verified Resolution
                  </p>
                  <p className="mt-1.5 text-xs leading-relaxed text-emerald-950">
                    {activeIndustry.completedAction}
                  </p>
                </div>
              </div>

              <div className="rounded-xl border border-amber-200/80 bg-amber-50/60 p-4 text-xs text-amber-950">
                <strong className="font-semibold">Human-in-the-Loop Escalation Boundary:</strong>{' '}
                {activeIndustry.humanEscalationRule}
              </div>
            </div>
          </div>

          <div className="flex flex-col justify-between rounded-2xl border border-stone-200 bg-white p-6 sm:p-8 lg:col-span-5">
            <div>
              <h4 className="text-sm font-bold uppercase tracking-wider text-slate-500">
                Ready-to-Activate Workflows
              </h4>
              <ul className="mt-4 space-y-3 text-sm text-slate-700">
                {activeIndustry.automatedWorkflows.map((item) => (
                  <li key={item} className="flex items-start gap-2.5">
                    <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0 text-emerald-700" />
                    <span>{item}</span>
                  </li>
                ))}
              </ul>
            </div>

            <div className="mt-8 border-t border-stone-100 pt-6">
              <p className="text-xs font-semibold text-emerald-800">Typical Operational Impact:</p>
              <p className="mt-1 text-sm font-bold text-slate-900">
                {activeIndustry.businessImpact}
              </p>
              <button
                type="button"
                onClick={() => onStartOnboarding('GROWTH', 'PACK_25K')}
                className="mt-4 inline-flex w-full items-center justify-center gap-2 rounded-xl bg-slate-900 px-4 py-3 text-xs font-semibold text-white transition hover:bg-slate-800"
              >
                <span>Onboard Your {activeIndustry.name} Workspace</span>
                <ArrowRight className="h-4 w-4" />
              </button>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
};
