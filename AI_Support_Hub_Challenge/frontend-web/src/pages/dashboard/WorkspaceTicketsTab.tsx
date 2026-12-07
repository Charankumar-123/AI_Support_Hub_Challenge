import React, { useEffect, useState } from 'react';
import { AlertTriangle, CheckCircle2, Inbox, Loader2, Lock, Plus, RefreshCw, Send } from 'lucide-react';
import { ticketWorkspaceApi } from '../../services/workspaceApi';
import type { TicketDetailDto, TicketSummaryDto } from '../../types/workspace';

interface Props {
  canWorkTickets: boolean;
}

export const WorkspaceTicketsTab: React.FC<Props> = ({ canWorkTickets }) => {
  const [queue, setQueue] = useState<'ALL' | 'MINE' | 'UNASSIGNED'>('ALL');
  const [tickets, setTickets] = useState<TicketSummaryDto[]>([]);
  const [selected, setSelected] = useState<TicketDetailDto | null>(null);
  const [loading, setLoading] = useState<boolean>(true);
  const [busy, setBusy] = useState<boolean>(false);
  const [banner, setBanner] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  // Reply box
  const [replyBody, setReplyBody] = useState<string>('');
  const [isInternal, setIsInternal] = useState<boolean>(false);

  // Quick manual ticket modal
  const [showNew, setShowNew] = useState<boolean>(false);
  const [newCustomer, setNewCustomer] = useState<string>('');
  const [newSubject, setNewSubject] = useState<string>('');
  const [newPriority, setNewPriority] = useState<string>('MEDIUM');

  const loadQueue = async (force = false) => {
    setLoading(true);
    try {
      const res = await ticketWorkspaceApi.listTickets(queue, 'ALL', 0, 30, force);
      setTickets(res.data.content);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to load ticket queue.' });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadQueue();
  }, [queue]);

  const openDetail = async (ticketId: string) => {
    setBanner(null);
    try {
      const res = await ticketWorkspaceApi.getDetail(ticketId);
      setSelected(res.data);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to load ticket detail.' });
    }
  };

  const handleClaim = async (t: TicketSummaryDto) => {
    setBusy(true);
    setBanner(null);
    try {
      const res = await ticketWorkspaceApi.claimTicket(t.id, t.version);
      setSelected(res.data);
      setBanner({ type: 'ok', text: `Claimed ${t.ticketNumber}. Assigned to you.` });
      await loadQueue(true);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Claim failed.' });
    } finally {
      setBusy(false);
    }
  };

  const handleStatusChange = async (nextStatus: string) => {
    if (!selected) return;
    setBusy(true);
    try {
      const res = await ticketWorkspaceApi.updateTicket(selected.id, {
        status: nextStatus,
        expectedVersion: selected.version,
      });
      setSelected(res.data);
      await loadQueue(true);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Status update failed.' });
    } finally {
      setBusy(false);
    }
  };

  const handleSendReply = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selected || !replyBody.trim()) return;
    setBusy(true);
    try {
      const res = await ticketWorkspaceApi.addComment(selected.id, {
        body: replyBody,
        isInternal,
      });
      setSelected(res.data);
      setReplyBody('');
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to send reply.' });
    } finally {
      setBusy(false);
    }
  };

  const handleCreateTicket = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    try {
      const res = await ticketWorkspaceApi.createTicket({
        customerName: newCustomer,
        subject: newSubject,
        priority: newPriority,
        channelType: 'WEB_TEXT_CHAT',
      });
      setShowNew(false);
      setNewCustomer('');
      setNewSubject('');
      setSelected(res.data);
      await loadQueue(true);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to create ticket.' });
    } finally {
      setBusy(false);
    }
  };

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

      <div className="rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <Inbox className="h-4 w-4 text-slate-800" />
            <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
              Omnichannel Tickets &amp; Agent Inbox
            </h3>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            {(['ALL', 'MINE', 'UNASSIGNED'] as const).map((q) => (
              <button
                key={q}
                type="button"
                onClick={() => setQueue(q)}
                className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                  queue === q ? 'bg-slate-900 text-white' : 'border border-stone-200 bg-[#FAF9F6] text-slate-700'
                }`}
              >
                {q === 'ALL' ? 'All Queues' : q === 'MINE' ? 'Assigned to Me' : 'Unassigned'}
              </button>
            ))}
            <button
              type="button"
              onClick={() => loadQueue(true)}
              className="rounded-lg border border-stone-200 bg-white p-1.5 text-slate-600 hover:bg-stone-50"
            >
              <RefreshCw className="h-3.5 w-3.5" />
            </button>
            {canWorkTickets && (
              <button
                type="button"
                onClick={() => setShowNew((prev) => !prev)}
                className="inline-flex items-center gap-1 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white"
              >
                <Plus className="h-3.5 w-3.5" />
                <span>New Ticket</span>
              </button>
            )}
          </div>
        </div>

        {showNew && (
          <form onSubmit={handleCreateTicket} className="mt-4 grid grid-cols-1 gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4 sm:grid-cols-4">
            <input
              required
              placeholder="Customer Name"
              value={newCustomer}
              onChange={(e) => setNewCustomer(e.target.value)}
              className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
            />
            <input
              required
              placeholder="Ticket Subject"
              value={newSubject}
              onChange={(e) => setNewSubject(e.target.value)}
              className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs sm:col-span-2"
            />
            <div className="flex gap-2">
              <select
                value={newPriority}
                onChange={(e) => setNewPriority(e.target.value)}
                className="rounded-lg border border-stone-300 bg-white px-2 py-1.5 text-xs font-semibold"
              >
                <option value="LOW">LOW</option>
                <option value="MEDIUM">MEDIUM</option>
                <option value="HIGH">HIGH</option>
                <option value="CRITICAL">CRITICAL</option>
              </select>
              <button type="submit" disabled={busy} className="flex-1 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white">
                Create
              </button>
            </div>
          </form>
        )}

        {loading ? (
          <div className="flex items-center gap-2 py-10 text-xs text-slate-500">
            <Loader2 className="h-4 w-4 animate-spin" />
            <span>Loading tickets...</span>
          </div>
        ) : (
          <div className="mt-4 overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
                  <th className="pb-2 pr-3">Ticket</th>
                  <th className="pb-2 pr-3">Customer &amp; Channel</th>
                  <th className="pb-2 pr-3">Priority / Status</th>
                  <th className="pb-2 pr-3">Assignee</th>
                  <th className="pb-2">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {tickets.length === 0 ? (
                  <tr>
                    <td colSpan={5} className="py-8 text-center text-slate-500">
                      No tickets in this queue yet. Try sending a message from your Hosted Support Page!
                    </td>
                  </tr>
                ) : (
                  tickets.map((t) => (
                    <tr key={t.id} className="hover:bg-stone-50/70">
                      <td className="py-3 pr-3">
                        <p className="font-mono text-[11px] font-bold text-slate-900">{t.ticketNumber}</p>
                        <p className="max-w-xs truncate text-slate-700">{t.subject}</p>
                      </td>
                      <td className="py-3 pr-3">
                        <p className="font-semibold text-slate-900">{t.customerName}</p>
                        <span className="rounded bg-stone-100 px-1.5 py-0.5 font-mono text-[10px] text-slate-600">
                          {t.channelType}
                        </span>
                      </td>
                      <td className="py-3 pr-3">
                        <span className="mr-1.5 rounded-full bg-amber-100 px-2 py-0.5 text-[10px] font-bold text-amber-900">
                          {t.priority}
                        </span>
                        <span className="rounded-full bg-stone-100 px-2 py-0.5 text-[10px] font-bold text-slate-800">
                          {t.status}
                        </span>
                      </td>
                      <td className="py-3 pr-3 text-slate-700">{t.assignedAgentName || 'Unassigned'}</td>
                      <td className="py-3">
                        <div className="flex items-center gap-1.5">
                          <button
                            type="button"
                            onClick={() => openDetail(t.id)}
                            className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
                          >
                            Open
                          </button>
                          {canWorkTickets && !t.assignedAgentId && (
                            <button
                              type="button"
                              disabled={busy}
                              onClick={() => handleClaim(t)}
                              className="rounded-lg bg-slate-900 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-slate-800"
                            >
                              Claim
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Ticket Detail & Omnichannel Conversation Drawer */}
      {selected && (
        <div className="rounded-2xl border border-slate-900 bg-white p-6 shadow-sm">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-stone-200 pb-4">
            <div>
              <span className="font-mono text-xs font-bold text-emerald-800">{selected.ticketNumber}</span>
              <h4 className="font-['Plus_Jakarta_Sans'] text-base font-bold text-slate-900">{selected.subject}</h4>
              <p className="text-xs text-slate-600">
                Customer: <strong>{selected.customerName}</strong> ({selected.customerVerificationStatus}) · Channel:{' '}
                <span className="font-mono">{selected.channelType}</span>
              </p>
            </div>
            <div className="flex items-center gap-2">
              {canWorkTickets && (
                <select
                  value={selected.status}
                  onChange={(e) => handleStatusChange(e.target.value)}
                  className="rounded-lg border border-stone-300 bg-[#FAF9F6] px-3 py-1.5 text-xs font-bold text-slate-900"
                >
                  {['NEW', 'OPEN', 'IN_PROGRESS', 'WAITING_FOR_CUSTOMER', 'WAITING_FOR_APPROVAL', 'RESOLVED', 'CLOSED'].map((s) => (
                    <option key={s} value={s}>{s}</option>
                  ))}
                </select>
              )}
              <button
                type="button"
                onClick={() => setSelected(null)}
                className="rounded-lg border border-stone-200 px-3 py-1.5 text-xs font-semibold text-slate-600"
              >
                Close
              </button>
            </div>
          </div>

          <div className="mt-4 grid grid-cols-1 gap-5 lg:grid-cols-2">
            <div className="space-y-2.5">
              <p className="text-[11px] font-bold uppercase tracking-wider text-slate-500">
                Omnichannel Conversation Transcript
              </p>
              <div className="max-h-72 space-y-2 overflow-y-auto rounded-xl border border-stone-200 bg-[#FAF9F6] p-3">
                {selected.conversationMessages.length === 0 ? (
                  <p className="text-xs text-slate-500">No conversation transcript recorded.</p>
                ) : (
                  selected.conversationMessages.map((m) => (
                    <div
                      key={m.id}
                      className={`rounded-lg p-2.5 text-xs ${
                        m.senderType === 'CUSTOMER'
                          ? 'bg-white border border-stone-200 text-slate-900'
                          : 'bg-slate-900 text-white'
                      }`}
                    >
                      <p className="text-[10px] font-bold opacity-75">
                        {m.senderName} ({m.senderType})
                      </p>
                      <p className="mt-1">{m.content}</p>
                    </div>
                  ))
                )}
              </div>
            </div>

            <div className="space-y-2.5">
              <p className="text-[11px] font-bold uppercase tracking-wider text-slate-500">
                Agent Replies &amp; Internal Notes
              </p>
              <div className="max-h-48 space-y-2 overflow-y-auto rounded-xl border border-stone-200 bg-[#FAF9F6] p-3">
                {selected.comments.length === 0 ? (
                  <p className="text-xs text-slate-500">No agent replies yet.</p>
                ) : (
                  selected.comments.map((c) => (
                    <div
                      key={c.id}
                      className={`rounded-lg border p-2.5 text-xs ${
                        c.isInternal ? 'border-amber-200 bg-amber-50 text-amber-950' : 'border-stone-200 bg-white text-slate-800'
                      }`}
                    >
                      <div className="flex items-center gap-1.5 text-[10px] font-bold">
                        {c.isInternal && <Lock className="h-3 w-3 text-amber-700" />}
                        <span>{c.authorName}</span>
                        <span className="opacity-60">({c.isInternal ? 'Internal Note' : 'Public Reply'})</span>
                      </div>
                      <p className="mt-1">{c.body}</p>
                    </div>
                  ))
                )}
              </div>

              {canWorkTickets && (
                <form onSubmit={handleSendReply} className="space-y-2">
                  <textarea
                    rows={2}
                    required
                    value={replyBody}
                    onChange={(e) => setReplyBody(e.target.value)}
                    placeholder={isInternal ? 'Write a private internal note...' : 'Write a reply to the customer...'}
                    className="w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-xs focus:border-slate-900 focus:outline-none"
                  />
                  <div className="flex items-center justify-between">
                    <label className="flex items-center gap-1.5 text-xs font-semibold text-slate-700">
                      <input
                        type="checkbox"
                        checked={isInternal}
                        onChange={(e) => setIsInternal(e.target.checked)}
                        className="accent-slate-900"
                      />
                      <span>Private Internal Note</span>
                    </label>
                    <button
                      type="submit"
                      disabled={busy}
                      className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-slate-800"
                    >
                      <Send className="h-3.5 w-3.5" />
                      <span>Send</span>
                    </button>
                  </div>
                </form>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
