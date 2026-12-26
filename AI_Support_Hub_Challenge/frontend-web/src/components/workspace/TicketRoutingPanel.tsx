import React, { useCallback, useEffect, useState } from 'react';
import { GitBranch, Loader2, ShieldAlert } from 'lucide-react';
import { agentRoutingApi } from '../../services/workspaceApi';
import type { AgentRosterItem, TicketAssignmentHistoryItem } from '../../types/workspace';
import { formatUtcToLocal } from '../../utils/dateAndFormat';

interface TicketRoutingPanelProps {
  ticketId: string;
  canEdit: boolean;
  onAssigned: () => Promise<void>;
}

const ROUTING_METHODS = [
  { value: 'AUTO', label: 'Auto (Skill + Least Loaded)' },
  { value: 'SKILL_BASED', label: 'Skill-Based Match' },
  { value: 'LEAST_LOADED', label: 'Least Loaded' },
  { value: 'PRIORITY_BASED', label: 'Priority-Based Routing' },
  { value: 'ROUND_ROBIN', label: 'Round Robin' },
  { value: 'MANUAL', label: 'Manual Selection' },
  { value: 'REASSIGNMENT', label: 'Reassignment' },
  { value: 'ESCALATION', label: 'Escalation' },
];

export const TicketRoutingPanel: React.FC<TicketRoutingPanelProps> = ({
  ticketId,
  canEdit,
  onAssigned,
}) => {
  const [roster, setRoster] = useState<AgentRosterItem[]>([]);
  const [history, setHistory] = useState<TicketAssignmentHistoryItem[]>([]);
  const [method, setMethod] = useState('AUTO');
  const [targetAgentId, setTargetAgentId] = useState('');
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [banner, setBanner] = useState<{ ok: boolean; text: string } | null>(null);

  const loadData = useCallback(async () => {
    try {
      const [rosterRes, histRes] = await Promise.all([
        agentRoutingApi.listRoster(),
        agentRoutingApi.listTicketAssignments(ticketId),
      ]);
      setRoster(rosterRes.data || []);
      setHistory(histRes.data || []);
    } catch {
      // ignore transient
    }
  }, [ticketId]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const needsExplicitAgent = method === 'MANUAL';

  const handleRunRouting = async () => {
    setBusy(true);
    setBanner(null);
    try {
      const res = await agentRoutingApi.routeTicket(ticketId, {
        method,
        targetAgentId: targetAgentId || undefined,
        reason: reason.trim() || undefined,
      });
      await loadData();
      await onAssigned();
      setBanner({
        ok: !res.data.queuedWaitingForAgent,
        text: res.data.queuedWaitingForAgent
          ? res.data.routingReason
          : `Assigned to ${res.data.assignedAgentName} (${res.data.assignmentMethod}, score ${res.data.routingScore})`,
      });
      setReason('');
    } catch (e) {
      setBanner({ ok: false, text: e instanceof Error ? e.message : 'Routing failed.' });
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-4 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <GitBranch className="h-4 w-4 text-slate-800" />
          <h5 className="text-xs font-bold uppercase tracking-wider text-slate-700">
            Intelligent Agent Assignment Engine
          </h5>
        </div>
      </div>

      {canEdit && (
        <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-4">
          <select
            value={method}
            onChange={(e) => setMethod(e.target.value)}
            className="rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs font-semibold text-slate-900"
          >
            {ROUTING_METHODS.map((m) => (
              <option key={m.value} value={m.value}>
                {m.label}
              </option>
            ))}
          </select>

          <select
            value={targetAgentId}
            onChange={(e) => setTargetAgentId(e.target.value)}
            className="rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
          >
            <option value="">
              {needsExplicitAgent ? 'Select Target Agent...' : 'Auto-pick Eligible Agent'}
            </option>
            {roster.map((a) => (
              <option key={a.userId} value={a.userId}>
                {a.fullName} [{a.availabilityStatus}] ({a.activeTicketCount}/{a.maxConcurrentTickets})
              </option>
            ))}
          </select>

          <input
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            placeholder="Routing / escalation note (optional)"
            className="rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
          />

          <button
            type="button"
            disabled={busy || (needsExplicitAgent && !targetAgentId)}
            onClick={handleRunRouting}
            className="inline-flex items-center justify-center gap-1.5 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-bold text-white hover:bg-slate-800 disabled:opacity-50"
          >
            {busy && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
            <span>Route Ticket</span>
          </button>
        </div>
      )}

      {banner && (
        <div
          className={`flex items-center gap-1.5 rounded-lg px-3 py-2 text-xs ${
            banner.ok ? 'bg-emerald-50 text-emerald-900' : 'bg-amber-50 text-amber-900'
          }`}
        >
          <ShieldAlert className="h-3.5 w-3.5 shrink-0" />
          <span>{banner.text}</span>
        </div>
      )}

      <div>
        <p className="mb-1.5 text-[10px] font-bold uppercase tracking-wider text-slate-500">
          Assignment Audit History ({history.length})
        </p>
        {history.length === 0 ? (
          <p className="text-xs text-slate-500">No routing runs recorded on this ticket yet.</p>
        ) : (
          <div className="space-y-1.5">
            {history.map((h) => (
              <div
                key={h.id}
                className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-stone-200 bg-white px-3 py-2 text-xs"
              >
                <div>
                  <span className="font-mono text-[10px] font-bold text-slate-900">
                    {h.assignmentMethod}
                  </span>{' '}
                  → <strong>{h.assignedAgentName || 'Unassigned'}</strong>
                  {h.routingScore != null && (
                    <span className="ml-1.5 rounded bg-stone-100 px-1.5 py-0.5 font-mono text-[10px] text-slate-700">
                      score {h.routingScore}
                    </span>
                  )}
                  {h.routingReason && <p className="text-[11px] text-slate-600">{h.routingReason}</p>}
                </div>
                <div className="text-right font-mono text-[10px] text-slate-500">
                  <div>{formatUtcToLocal(h.assignedAt)}</div>
                  <div>wait: {h.queueWaitSeconds}s</div>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
};
