import React, { useEffect, useState } from 'react';
import { AlertTriangle, CheckCircle2, Loader2, ShieldAlert, XCircle } from 'lucide-react';
import { supervisorApprovalApi } from '../../services/workspaceApi';
import type { ApprovalRequestDto } from '../../types/workspace';

export const WorkspaceApprovalsTab: React.FC = () => {
  const [approvals, setApprovals] = useState<ApprovalRequestDto[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [banner, setBanner] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  const loadData = async (force = false) => {
    setLoading(true);
    try {
      const res = await supervisorApprovalApi.listApprovals('ALL', 0, 30, force);
      setApprovals(res.data.content);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to load approval queue.' });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  const handleDecision = async (item: ApprovalRequestDto, decision: 'APPROVED' | 'REJECTED') => {
    const reason = window.prompt(
      `Enter mandatory audit reason for ${decision} (${item.toolName}):`,
      decision === 'APPROVED' ? 'Verified customer eligibility & policy compliance' : 'Outside refund/exception policy'
    );
    if (!reason || !reason.trim()) return;
    setBusyId(item.id);
    setBanner(null);
    try {
      await supervisorApprovalApi.decide(item.id, {
        decision,
        decisionReason: reason.trim(),
        expectedVersion: item.version,
      });
      setBanner({ type: 'ok', text: `Action ${item.toolName} marked as ${decision} and recorded in audit log.` });
      await loadData(true);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Decision failed.' });
    } finally {
      setBusyId(null);
    }
  };

  if (loading) {
    return (
      <div className="flex items-center gap-2 py-12 text-xs text-slate-600">
        <Loader2 className="h-4 w-4 animate-spin" />
        <span>Loading supervisor approval queue...</span>
      </div>
    );
  }

  return (
    <div className="space-y-5">
      {banner && (
        <div
          className={`flex items-center gap-2 rounded-xl border px-4 py-3 text-xs ${
            banner.type === 'ok'
              ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
              : 'border-red-200 bg-red-50 text-red-900'
          }`}
        >
          {banner.type === 'ok' ? <CheckCircle2 className="h-4 w-4 text-emerald-700" /> : <AlertTriangle className="h-4 w-4 text-red-700" />}
          <span>{banner.text}</span>
        </div>
      )}

      <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
        <div className="flex items-center gap-2">
          <ShieldAlert className="h-4 w-4 text-amber-700" />
          <div>
            <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
              Supervisor High-Risk AI Action Approval Queue
            </h3>
            <p className="text-xs text-slate-500">
              Review customer-confirmed HIGH-risk requests (refunds, fee waivers, exceptions) before execution.
            </p>
          </div>
        </div>

        <div className="mt-5 space-y-3">
          {approvals.length === 0 ? (
            <p className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-6 text-center text-xs text-slate-500">
              No high-risk approval requests yet. Trigger one by requesting a refund via your Hosted Support Page!
            </p>
          ) : (
            approvals.map((a) => (
              <div key={a.id} className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <div className="flex items-center gap-2">
                      <span className="font-mono text-xs font-bold text-slate-900">{a.toolName}</span>
                      <span className="rounded-full bg-red-100 px-2 py-0.5 text-[10px] font-bold text-red-800">
                        {a.riskLevel}
                      </span>
                      <span
                        className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                          a.status === 'PENDING'
                            ? 'bg-amber-100 text-amber-900'
                            : a.status === 'APPROVED'
                            ? 'bg-emerald-100 text-emerald-800'
                            : 'bg-stone-200 text-slate-700'
                        }`}
                      >
                        {a.status}
                      </span>
                    </div>
                    <p className="mt-1.5 text-xs text-slate-800">{a.actionSummary}</p>
                    <p className="mt-1 text-[11px] text-slate-500">Customer: {a.customerName}</p>
                    {a.decisionReason && (
                      <p className="mt-1.5 text-[11px] font-medium text-slate-700">
                        Decision by {a.decidedByName}: “{a.decisionReason}”
                      </p>
                    )}
                  </div>

                  {a.status === 'PENDING' && (
                    <div className="flex items-center gap-2">
                      <button
                        type="button"
                        disabled={busyId === a.id}
                        onClick={() => handleDecision(a, 'APPROVED')}
                        className="inline-flex items-center gap-1 rounded-lg bg-emerald-700 px-3 py-1.5 text-xs font-semibold text-white hover:bg-emerald-800"
                      >
                        <CheckCircle2 className="h-3.5 w-3.5" />
                        <span>Approve</span>
                      </button>
                      <button
                        type="button"
                        disabled={busyId === a.id}
                        onClick={() => handleDecision(a, 'REJECTED')}
                        className="inline-flex items-center gap-1 rounded-lg border border-red-300 bg-white px-3 py-1.5 text-xs font-semibold text-red-700 hover:bg-red-50"
                      >
                        <XCircle className="h-3.5 w-3.5" />
                        <span>Reject</span>
                      </button>
                    </div>
                  )}
                </div>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
};
