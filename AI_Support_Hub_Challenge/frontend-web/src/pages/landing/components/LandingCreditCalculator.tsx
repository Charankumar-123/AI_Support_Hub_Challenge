import React from 'react';
import { ArrowRight } from 'lucide-react';
import { formatCredits } from '../../../utils/dateAndFormat';

interface LandingCreditCalculatorProps {
  monthlyQuestions: number;
  monthlyCompletedActions: number;
  monthlyPhoneMinutes: number;
  estimatedCredits: number;
  recommendedPlan: string;
  onChangeQuestions: (v: number) => void;
  onChangeActions: (v: number) => void;
  onChangePhoneMinutes: (v: number) => void;
  onStartOnboarding: (planCode: string, creditPackCode?: string) => void;
}

export const LandingCreditCalculator: React.FC<LandingCreditCalculatorProps> = ({
  monthlyQuestions,
  monthlyCompletedActions,
  monthlyPhoneMinutes,
  estimatedCredits,
  recommendedPlan,
  onChangeQuestions,
  onChangeActions,
  onChangePhoneMinutes,
  onStartOnboarding,
}) => {
  return (
    <div className="mt-12 rounded-2xl border border-stone-200 bg-white p-6 shadow-sm sm:p-8">
      <div className="grid grid-cols-1 gap-8 lg:grid-cols-12 lg:items-center">
        <div className="space-y-5 lg:col-span-7">
          <div>
            <h3 className="font-['Plus_Jakarta_Sans'] text-lg font-bold text-slate-900">
              Estimate Your Monthly Support Credits
            </h3>
            <p className="mt-1 text-xs text-slate-600">
              Move the sliders to match your monthly customer support volume. If an automated action
              cannot be completed due to a system outage, you pay{' '}
              <strong className="text-emerald-700">0 credits</strong>.
            </p>
          </div>

          <div className="space-y-4">
            <div>
              <div className="flex justify-between text-xs">
                <span className="font-semibold text-slate-800">
                  1. Customer Questions Answered via Chat &amp; Knowledge Base (1 Credit each)
                </span>
                <span className="font-bold text-slate-900 tabular-nums">
                  {formatCredits(monthlyQuestions)} answers = {formatCredits(monthlyQuestions)}{' '}
                  credits
                </span>
              </div>
              <input
                type="range"
                min={1000}
                max={50000}
                step={1000}
                value={monthlyQuestions}
                onChange={(e) => onChangeQuestions(Number(e.target.value))}
                className="mt-2 w-full accent-slate-900"
              />
            </div>

            <div>
              <div className="flex justify-between text-xs">
                <span className="font-semibold text-slate-800">
                  2. Completed Business Actions — Cancellations, Bookings, Reschedules (2 Credits on
                  success)
                </span>
                <span className="font-bold text-emerald-700 tabular-nums">
                  {formatCredits(monthlyCompletedActions)} actions ={' '}
                  {formatCredits(monthlyCompletedActions * 2)} credits
                </span>
              </div>
              <input
                type="range"
                min={500}
                max={25000}
                step={500}
                value={monthlyCompletedActions}
                onChange={(e) => onChangeActions(Number(e.target.value))}
                className="mt-2 w-full accent-emerald-700"
              />
            </div>

            <div>
              <div className="flex justify-between text-xs">
                <span className="font-semibold text-slate-800">
                  3. Automated Phone &amp; Voice Support Minutes (5 Credits / minute)
                </span>
                <span className="font-bold text-blue-700 tabular-nums">
                  {formatCredits(monthlyPhoneMinutes)} mins ={' '}
                  {formatCredits(monthlyPhoneMinutes * 5)} credits
                </span>
              </div>
              <input
                type="range"
                min={0}
                max={15000}
                step={250}
                value={monthlyPhoneMinutes}
                onChange={(e) => onChangePhoneMinutes(Number(e.target.value))}
                className="mt-2 w-full accent-blue-700"
              />
            </div>
          </div>
        </div>

        <div className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-6 lg:col-span-5">
          <p className="text-xs font-bold uppercase tracking-wider text-slate-500">
            Estimated Monthly Credit Usage
          </p>
          <p className="mt-2 font-['Plus_Jakarta_Sans'] text-3xl font-extrabold text-slate-900 tabular-nums">
            {formatCredits(estimatedCredits)}{' '}
            <span className="text-sm font-medium text-slate-500">Credits / month</span>
          </p>
          <p className="mt-2 text-xs text-slate-700">
            Recommended Plan:{' '}
            <strong className="font-bold text-slate-900">{recommendedPlan} PLAN</strong>
          </p>

          <div className="mt-4 space-y-2 border-t border-stone-200 pt-4 text-xs text-slate-600">
            <div className="flex justify-between">
              <span>Uncompleted / Failed Action Attempt:</span>
              <span className="font-semibold text-emerald-700">0 Credits (Free)</span>
            </div>
            <div className="flex justify-between">
              <span>SMS / Phone Verification Code:</span>
              <span className="font-semibold text-slate-900">1 Credit / verification</span>
            </div>
            <div className="flex justify-between">
              <span>Human Agent Takeover &amp; Ticketing:</span>
              <span className="font-semibold text-slate-900">Included in Seat Plan</span>
            </div>
          </div>

          <button
            type="button"
            onClick={() => onStartOnboarding(recommendedPlan, 'PACK_25K')}
            className="mt-6 flex w-full items-center justify-center gap-2 rounded-xl bg-slate-900 px-4 py-3 text-xs font-semibold text-white transition hover:bg-slate-800"
          >
            <span>Start with {recommendedPlan} Plan</span>
            <ArrowRight className="h-4 w-4" />
          </button>
        </div>
      </div>
    </div>
  );
};
