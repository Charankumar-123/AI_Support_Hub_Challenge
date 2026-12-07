import React from 'react';
import { Headphones, MessageSquare, UserCheck } from 'lucide-react';

const HOW_IT_WORKS_STEPS = [
  {
    icon: MessageSquare,
    step: 'Step 1',
    title: 'Omnichannel Voice & Chat Intake',
    desc: 'Customers reach you over regular phone calls, in-app voice, web chat, or messaging. Routine policy and FAQ questions are answered immediately from your approved knowledge documents.',
  },
  {
    icon: UserCheck,
    step: 'Step 2',
    title: 'Customer Identity & Rule Verification',
    desc: 'Before accessing any personal order, booking, or appointment, E-Desk verifies the customer (via logged-in session or phone OTP) and confirms they own the record.',
  },
  {
    icon: Headphones,
    step: 'Step 3',
    title: 'Instant Execution or Warm Human Handover',
    desc: 'Approved actions execute in your software and confirm the real result. If a customer is frustrated or requests an exception, a human agent takes over with an executive summary.',
  },
];

export const LandingGovernanceSection: React.FC = () => {
  return (
    <section id="how-it-works" className="border-b border-stone-200 py-16 lg:py-20">
      <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
        <div className="max-w-3xl">
          <p className="text-xs font-bold uppercase tracking-wider text-blue-700">
            How It Works &amp; Safety Controls
          </p>
          <h2 className="mt-2 font-['Plus_Jakarta_Sans'] text-2xl font-bold text-slate-900 sm:text-3xl">
            Full Automation for Routine Tasks. Complete Control for Exceptions.
          </h2>
          <p className="mt-2 text-sm text-slate-600">
            You decide exactly which actions can run automatically, which require customer
            confirmation, and which require a human manager’s sign-off.
          </p>
        </div>

        <div className="mt-10 grid grid-cols-1 gap-6 md:grid-cols-3">
          {HOW_IT_WORKS_STEPS.map((item) => {
            const Icon = item.icon;
            return (
              <div
                key={item.title}
                className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm"
              >
                <div className="flex items-center justify-between">
                  <span className="rounded-md bg-stone-100 px-2.5 py-1 text-xs font-bold text-slate-700">
                    {item.step}
                  </span>
                  <Icon className="h-5 w-5 text-slate-700" />
                </div>
                <h3 className="mt-4 font-['Plus_Jakarta_Sans'] text-base font-bold text-slate-900">
                  {item.title}
                </h3>
                <p className="mt-2 text-xs leading-relaxed text-slate-600">{item.desc}</p>
              </div>
            );
          })}
        </div>

        <div id="governance" className="mt-12 rounded-2xl border border-stone-200 bg-white p-6 sm:p-8">
          <h3 className="font-['Plus_Jakarta_Sans'] text-lg font-bold text-slate-900">
            Configurable Business Approval Rules
          </h3>
          <p className="mt-1 text-xs text-slate-600">
            Every business capability you enable is assigned a clear safety tier by your operations
            team:
          </p>

          <div className="mt-6 overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
                  <th className="pb-3 pr-4">Safety Tier</th>
                  <th className="pb-3 pr-4">Example Business Requests</th>
                  <th className="pb-3 pr-4">How E-Desk Handles It</th>
                  <th className="pb-3">Customer Experience</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-200 text-slate-700">
                <tr>
                  <td className="py-4 pr-4 font-bold text-emerald-800">Tier 1: Routine Lookups</td>
                  <td className="py-4 pr-4">
                    Check order delivery status, room booking details, or lab report readiness
                  </td>
                  <td className="py-4 pr-4">
                    Verifies customer identity and retrieves live status automatically
                  </td>
                  <td className="py-4 font-medium text-slate-900">Instant answer in &lt; 3 seconds</td>
                </tr>
                <tr>
                  <td className="py-4 pr-4 font-bold text-blue-800">Tier 2: Standard Changes</td>
                  <td className="py-4 pr-4">
                    Cancel eligible order, reschedule appointment, or request room service
                  </td>
                  <td className="py-4 pr-4">
                    Verifies identity + requires explicit customer confirmation before executing
                  </td>
                  <td className="py-4 font-medium text-slate-900">
                    Completed in 10–20 seconds with receipt
                  </td>
                </tr>
                <tr>
                  <td className="py-4 pr-4 font-bold text-amber-800">Tier 3: High-Value Exceptions</td>
                  <td className="py-4 pr-4">
                    Large refund override, fee waiver, or sensitive account modification
                  </td>
                  <td className="py-4 pr-4">
                    Prepares full summary and sends an approval request to a human supervisor
                  </td>
                  <td className="py-4 font-medium text-slate-900">Supervisor approves in 1 click</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </section>
  );
};
