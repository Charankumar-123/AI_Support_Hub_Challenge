import React, { useCallback, useEffect, useState } from 'react';
import { BellRing, Clock, Radio, ShieldCheck } from 'lucide-react';
import { agentRoutingApi, conversationTakeoverApi } from '../../services/workspaceApi';
import type { AgentRosterItem, TakeoverQueueItem } from '../../types/workspace';

interface AgentPresenceBarProps {
  onOpenTakeoverQueue: () => void;
}

const STATUS_BADGE_MAP: Record<string, string> = {
  AVAILABLE: 'border-emerald-300 bg-emerald-50 text-emerald-900',
  BUSY: 'border-amber-300 bg-amber-50 text-amber-900',
  AWAY: 'border-stone-300 bg-stone-100 text-slate-800',
  OFFLINE: 'border-red-200 bg-red-50 text-red-800',
};

export const AgentPresenceBar: React.FC<AgentPresenceBarProps> = ({ onOpenTakeoverQueue }) => {
  const [me, setMe] = useState<AgentRosterItem | null>(null);
  const [waitingQueue, setWaitingQueue] = useState<TakeoverQueueItem[]>([]);
  const [updating, setUpdating] = useState(false);
  const [err, setErr] = useState<string | null>(null);

  const refreshState = useCallback(async () => {
    try {
      const [meRes, queueRes] = await Promise.all([
        agentRoutingApi.getMyState(),
        conversationTakeoverApi.listQueue('HUMAN_REQUESTED', 0, 10),
      ]);
      setMe(meRes.data);
      setWaitingQueue(queueRes.data.content || []);
      setErr(null);
    } catch {
      // Non-staff or transient network pause
    }
  }, []);

  useEffect(() => {
    refreshState();
    const queueTimer = window.setInterval(refreshState, 8000);
    const heartbeatTimer = window.setInterval(() => {
      agentRoutingApi.sendHeartbeat(true, 'workspace-console').catch(() => {});
    }, 30000);
    return () => {
      window.clearInterval(queueTimer);
      window.clearInterval(heartbeatTimer);
    };
  }, [refreshState]);

  const handleStatusChange = async (nextStatus: string) => {
    setUpdating(true);
    setErr(null);
    try {
      const res = await agentRoutingApi.updateMyAvailability(nextStatus);
      setMe(res.data);
    } catch (e) {
      setErr(e instanceof Error ? e.message : 'Unable to update availability.');
    } finally {
      setUpdating(false);
    }
  };

  if (!me) {
    return null;
  }

  return (
    <div className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-stone-200 bg-white px-4 py-3 shadow-sm">
      <div className="flex flex-wrap items-center gap-3">
        <div className="flex items-center gap-2 text-xs">
          <Radio className={`h-3.5 w-3.5 ${me.online ? 'text-emerald-600' : 'text-slate-400'}`} />
          <span className="font-semibold text-slate-700">Agent Status:</span>
          <select
            aria-label="My agent availability status"
            disabled={updating}
            value={me.availabilityStatus}
            onChange={(e) => handleStatusChange(e.target.value)}
            className={`rounded-lg border px-2.5 py-1 text-xs font-bold focus:outline-none ${
              STATUS_BADGE_MAP[me.availabilityStatus] || STATUS_BADGE_MAP.AVAILABLE
            }`}
          >
            <option value="AVAILABLE">AVAILABLE</option>
            <option value="BUSY">BUSY</option>
            <option value="AWAY">AWAY</option>
            <option value="OFFLINE">OFFLINE</option>
          </select>
        </div>

        <span className="hidden h-4 w-px bg-stone-200 sm:inline-block" />

        <div className="flex items-center gap-3 text-[11px] text-slate-600">
          <span>
            Tickets: <strong className="text-slate-900">{me.activeTicketCount}/{me.maxConcurrentTickets}</strong>
          </span>
          <span>
            Live Takeovers:{' '}
            <strong className="text-slate-900">
              {me.activeConversationCount}/{me.maxConcurrentConversations}
            </strong>
          </span>
          <span className="inline-flex items-center gap-1">
            <Clock className="h-3 w-3 text-slate-400" />
            <span>
              {me.withinShift ? 'In Shift' : 'Off Shift'} ({me.shiftStartTime}–{me.shiftEndTime})
            </span>
          </span>
          {me.eligibleForAutoRoute && (
            <span className="inline-flex items-center gap-1 rounded-full bg-emerald-50 px-2 py-0.5 text-[10px] font-bold text-emerald-800">
              <ShieldCheck className="h-3 w-3" />
              Auto-Route Ready
            </span>
          )}
        </div>
      </div>

      <div className="flex items-center gap-2">
        {err && <span className="text-[11px] font-semibold text-red-700">{err}</span>}
        {waitingQueue.length > 0 ? (
          <button
            type="button"
            onClick={onOpenTakeoverQueue}
            className="inline-flex items-center gap-2 rounded-xl border border-amber-300 bg-amber-50 px-3 py-1.5 text-xs font-bold text-amber-950 hover:bg-amber-100"
          >
            <BellRing className="h-3.5 w-3.5 text-amber-700" />
            <span>
              {waitingQueue.length} customer{waitingQueue.length > 1 ? 's' : ''} requesting human specialist
            </span>
          </button>
        ) : (
          <button
            type="button"
            onClick={onOpenTakeoverQueue}
            className="rounded-xl border border-stone-200 bg-[#FAF9F6] px-3 py-1.5 text-[11px] font-semibold text-slate-700 hover:bg-stone-100"
          >
            Live Queue Clear
          </button>
        )}
      </div>
    </div>
  );
};
