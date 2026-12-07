import React from 'react';
import { CheckCircle2 } from 'lucide-react';

interface OnboardingProgressStepperProps {
  step: 1 | 2 | 3 | 4;
}

const STEPS = [
  { num: 1, title: '1. Organization Profile', sub: 'Company & Admin Account' },
  { num: 2, title: '2. Plan & Support Credits', sub: 'Base Tier & Initial Wallet' },
  { num: 3, title: '3. Razorpay Payment', sub: 'Verified Secure Checkout' },
  { num: 4, title: '4. Workspace Setup', sub: 'Automated Setup & Sign-In' },
] as const;

export const OnboardingProgressStepper: React.FC<OnboardingProgressStepperProps> = ({ step }) => {
  return (
    <div className="mb-8 rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
      <div className="grid grid-cols-1 gap-3 sm:grid-cols-4">
        {STEPS.map((item) => {
          const isCurrent = step === item.num;
          const isDone = step > item.num;
          return (
            <div
              key={item.num}
              className={`rounded-xl border px-3.5 py-2.5 transition ${
                isCurrent
                  ? 'border-slate-900 bg-slate-900 text-white'
                  : isDone
                  ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
                  : 'border-stone-200 bg-[#FAF9F6] text-slate-500'
              }`}
            >
              <div className="flex items-center justify-between text-xs font-bold">
                <span>{item.title}</span>
                {isDone && <CheckCircle2 className="h-4 w-4 text-emerald-700" />}
              </div>
              <p className="mt-0.5 text-[11px] opacity-80">{item.sub}</p>
            </div>
          );
        })}
      </div>
    </div>
  );
};
