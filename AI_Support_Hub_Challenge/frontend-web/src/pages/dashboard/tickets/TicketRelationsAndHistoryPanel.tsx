import React, { useState } from 'react';
import { AlertCircle, GitBranch, History, Link2, MessageSquare } from 'lucide-react';
import type { TicketDetailDto } from '../../../types/workspace';
import { formatUtcToLocal } from '../../../utils/dateAndFormat';

interface Props {
  ticket: TicketDetailDto;
  canEdit: boolean;
  onLinkTicket: (targetTicketNumber: string, linkType: string, notes?: string) => Promise<void>;
  onLinkConversation: (conversationId: string, linkReason: string) => Promise<void>;
}

export const TicketRelationsAndHistoryPanel: React.FC<Props> = ({
  ticket,
  canEdit,
  onLinkTicket,
  onLinkConversation,
}) => {
  const [targetNumber, setTargetNumber] = useState('');
  const [linkType, setLinkType] = useState('RELATED');
  const [convIdInput, setConvIdInput] = useState('');
  const [convReason, setConvReason] = useState('FOLLOW_UP_INTERACTION');
  const [busy, setBusy] = useState(false);

  const alreadyLinkedIds = new Set(ticket.linkedTickets.map((l) => l.ticketId));
  const activeDuplicates = ticket.duplicateCandidates.filter((d) => !alreadyLinkedIds.has(d.ticketId));

  const submitTicketLink = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!targetNumber.trim()) return;
    setBusy(true);
    try {
      await onLinkTicket(targetNumber.trim(), linkType);
      setTargetNumber('');
    } finally {
      setBusy(false);
    }
  };

  const submitConvLink = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!convIdInput.trim()) return;
    setBusy(true);
    try {
      await onLinkConversation(convIdInput.trim(), convReason);
      setConvIdInput('');
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-4">
      {activeDuplicates.length > 0 && (
        <div className="rounded-xl border border-amber-300 bg-amber-50 p-3 text-xs text-amber-950">
          <div className="flex items-center gap-1.5 font-bold">
            <AlertCircle className="h-4 w-4 text-amber-700" />
            <span>Possible Duplicate Tickets Detected for {ticket.customerName}</span>
          </div>
          <div className="mt-2 space-y-1.5">
            {activeDuplicates.map((dup) => (
              <div key={dup.ticketId} className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-white/80 px-2.5 py-1.5">
                <div>
                  <span className="font-mono font-bold">{dup.ticketNumber}</span> · {dup.subject}{' '}
                  <span className="text-[10px] text-amber-800">({dup.status} · {dup.similarityScore}% match)</span>
                </div>
                {canEdit && (
                  <button
                    type="button"
                    disabled={busy}
                    onClick={() => onLinkTicket(dup.ticketNumber, 'DUPLICATE_OF', 'Matched customer duplicate')}
                    className="rounded-md bg-amber-900 px-2 py-0.5 text-[10px] font-semibold text-white hover:bg-amber-800"
                  >
                    Mark Duplicate
                  </button>
                )}
              </div>
            ))}
          </div>
        </div>
      )}

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <div className="space-y-2.5 rounded-xl border border-stone-200 bg-[#FAF9F6] p-3">
          <p className="flex items-center gap-1.5 text-[11px] font-bold uppercase tracking-wider text-slate-600">
            <Link2 className="h-3.5 w-3.5" />
            <span>Linked Tickets ({ticket.linkedTickets.length})</span>
          </p>
          {ticket.linkedTickets.length === 0 ? (
            <p className="text-xs text-slate-500">No linked or duplicate tickets.</p>
          ) : (
            <div className="space-y-1.5">
              {ticket.linkedTickets.map((l) => (
                <div key={l.linkId} className="rounded-lg border border-stone-200 bg-white px-2.5 py-1.5 text-xs">
                  <span className="rounded bg-stone-100 px-1.5 py-0.5 font-mono text-[10px] font-bold text-slate-700">
                    {l.linkType}
                  </span>{' '}
                  <strong className="font-mono">{l.ticketNumber}</strong> · {l.subject} ({l.status})
                </div>
              ))}
            </div>
          )}
          {canEdit && (
            <form onSubmit={submitTicketLink} className="flex flex-wrap gap-1.5 pt-1">
              <input
                value={targetNumber}
                onChange={(e) => setTargetNumber(e.target.value)}
                placeholder="TKT-10001"
                className="w-28 rounded-lg border border-stone-300 bg-white px-2.5 py-1 font-mono text-xs"
              />
              <select
                value={linkType}
                onChange={(e) => setLinkType(e.target.value)}
                className="rounded-lg border border-stone-300 bg-white px-2 py-1 text-xs"
              >
                <option value="RELATED">RELATED</option>
                <option value="DUPLICATE_OF">DUPLICATE_OF</option>
                <option value="FOLLOW_UP_OF">FOLLOW_UP_OF</option>
                <option value="CAUSED_BY">CAUSED_BY</option>
              </select>
              <button type="submit" disabled={busy} className="rounded-lg bg-slate-900 px-2.5 py-1 text-xs font-semibold text-white">
                Link
              </button>
            </form>
          )}
        </div>

        <div className="space-y-2.5 rounded-xl border border-stone-200 bg-[#FAF9F6] p-3">
          <p className="flex items-center gap-1.5 text-[11px] font-bold uppercase tracking-wider text-slate-600">
            <MessageSquare className="h-3.5 w-3.5" />
            <span>Linked Conversations ({ticket.linkedConversations.length})</span>
          </p>
          {ticket.linkedConversations.length === 0 ? (
            <p className="text-xs text-slate-500">Manual ticket — link any conversation UUID anytime.</p>
          ) : (
            <div className="space-y-1.5">
              {ticket.linkedConversations.map((c) => (
                <div key={c.conversationId} className="rounded-lg border border-stone-200 bg-white px-2.5 py-1.5 text-xs">
                  <span className="font-mono text-[10px] font-bold text-emerald-800">{c.channelType}</span>{' '}
                  <span className="text-[10px] text-slate-500">({c.linkReason})</span>
                  <p className="truncate text-slate-700">{c.summary || c.conversationId}</p>
                </div>
              ))}
            </div>
          )}
          {canEdit && (
            <form onSubmit={submitConvLink} className="flex flex-wrap gap-1.5 pt-1">
              <input
                value={convIdInput}
                onChange={(e) => setConvIdInput(e.target.value)}
                placeholder="Conversation UUID"
                className="flex-1 rounded-lg border border-stone-300 bg-white px-2.5 py-1 font-mono text-xs"
              />
              <input
                value={convReason}
                onChange={(e) => setConvReason(e.target.value)}
                placeholder="Reason"
                className="w-32 rounded-lg border border-stone-300 bg-white px-2 py-1 text-xs"
              />
              <button type="submit" disabled={busy} className="rounded-lg bg-slate-900 px-2.5 py-1 text-xs font-semibold text-white">
                Attach
              </button>
            </form>
          )}
        </div>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        <div className="space-y-2">
          <p className="flex items-center gap-1.5 text-[11px] font-bold uppercase tracking-wider text-slate-500">
            <GitBranch className="h-3.5 w-3.5" />
            <span>Status Transition History ({ticket.statusHistory.length})</span>
          </p>
          <div className="max-h-48 space-y-1.5 overflow-y-auto rounded-xl border border-stone-200 bg-[#FAF9F6] p-3">
            {ticket.statusHistory.map((h) => (
              <div key={h.id} className="rounded-lg border border-stone-200 bg-white px-2.5 py-1.5 text-xs">
                <span className="font-bold text-slate-900">
                  {h.fromStatus ? `${h.fromStatus} → ${h.toStatus}` : h.toStatus}
                </span>
                <span className="text-slate-500"> · {h.changedByName} · {formatUtcToLocal(h.createdAtUtc)}</span>
                {h.reason && <p className="text-[11px] text-slate-600">{h.reason}</p>}
              </div>
            ))}
          </div>
        </div>

        <div className="space-y-2">
          <p className="flex items-center gap-1.5 text-[11px] font-bold uppercase tracking-wider text-slate-500">
            <History className="h-3.5 w-3.5" />
            <span>Activity Audit Log ({ticket.activities.length})</span>
          </p>
          <div className="max-h-48 space-y-1.5 overflow-y-auto rounded-xl border border-stone-200 bg-[#FAF9F6] p-3">
            {ticket.activities.map((a) => (
              <div key={a.id} className="rounded-lg border border-stone-200 bg-white px-2.5 py-1.5 text-xs">
                <p className="font-semibold text-slate-900">{a.description}</p>
                <p className="text-[10px] text-slate-500">
                  {a.actorName} ({a.actorRole}) · {formatUtcToLocal(a.createdAtUtc)}
                </p>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};
