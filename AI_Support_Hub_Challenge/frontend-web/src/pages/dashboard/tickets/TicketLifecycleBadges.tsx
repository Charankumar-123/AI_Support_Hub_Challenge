import React from 'react';

export const LIFECYCLE_STAGES = [
  'OPEN',
  'ASSIGNED',
  'IN_PROGRESS',
  'WAITING_FOR_CUSTOMER',
  'RESOLVED',
  'CLOSED',
] as const;

export function priorityBadgeClass(priority: string): string {
  switch (priority?.toUpperCase()) {
    case 'CRITICAL':
      return 'bg-red-100 text-red-900 border-red-200';
    case 'HIGH':
      return 'bg-amber-100 text-amber-900 border-amber-200';
    case 'MEDIUM':
      return 'bg-stone-100 text-slate-800 border-stone-200';
    default:
      return 'bg-emerald-50 text-emerald-800 border-emerald-200';
  }
}

export function statusBadgeClass(status: string): string {
  switch (status?.toUpperCase()) {
    case 'RESOLVED':
    case 'CLOSED':
      return 'bg-emerald-50 text-emerald-900 border-emerald-200';
    case 'IN_PROGRESS':
    case 'ASSIGNED':
      return 'bg-blue-50 text-blue-900 border-blue-200';
    case 'WAITING_FOR_CUSTOMER':
    case 'WAITING_FOR_APPROVAL':
      return 'bg-amber-50 text-amber-900 border-amber-200';
    default:
      return 'bg-stone-100 text-slate-800 border-stone-200';
  }
}

export const TicketLifecycleStepper: React.FC<{ currentStatus: string }> = ({ currentStatus }) => {
  const normalized = currentStatus === 'NEW' ? 'OPEN' : currentStatus;
  const activeIdx = LIFECYCLE_STAGES.indexOf(normalized as (typeof LIFECYCLE_STAGES)[number]);

  return (
    <div className="mt-3 flex flex-wrap items-center gap-1.5">
      {LIFECYCLE_STAGES.map((stage, idx) => {
        const done = activeIdx >= 0 && idx < activeIdx;
        const active = stage === normalized;
        return (
          <React.Fragment key={stage}>
            <span
              className={`rounded-full border px-2.5 py-0.5 text-[10px] font-bold tracking-wide ${
                active
                  ? 'border-slate-900 bg-slate-900 text-white'
                  : done
                    ? 'border-emerald-200 bg-emerald-50 text-emerald-800'
                    : 'border-stone-200 bg-[#FAF9F6] text-slate-500'
              }`}
            >
              {stage.replace(/_/g, ' ')}
            </span>
            {idx < LIFECYCLE_STAGES.length - 1 && <span className="text-[10px] text-slate-400">→</span>}
          </React.Fragment>
        );
      })}
    </div>
  );
};
