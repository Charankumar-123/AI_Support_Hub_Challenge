import React, { useEffect, useState } from 'react';
import { AlertTriangle, CheckCircle2, Inbox, Loader2, Lock, Plus, RefreshCw, Search, Send } from 'lucide-react';
import { agentRoutingApi, ticketWorkspaceApi } from '../../services/workspaceApi';
import type { AssignableAgentDto, TicketCategoryDto, TicketDetailDto, TicketSummaryDto } from '../../types/workspace';
import { formatUtcToLocal } from '../../utils/dateAndFormat';
import { TicketAttachmentsPanel } from './tickets/TicketAttachmentsPanel';
import {
  LIFECYCLE_STAGES,
  priorityBadgeClass,
  statusBadgeClass,
  TicketLifecycleStepper,
} from './tickets/TicketLifecycleBadges';
import { TicketRelationsAndHistoryPanel } from './tickets/TicketRelationsAndHistoryPanel';
import { TicketRoutingPanel } from '../../components/workspace/TicketRoutingPanel';

interface Props {
  canWorkTickets: boolean;
}

type DetailSection = 'conversation' | 'attachments' | 'history';

export const WorkspaceTicketsTab: React.FC<Props> = ({ canWorkTickets }) => {
  const [queue, setQueue] = useState<'ALL' | 'MINE' | 'UNASSIGNED'>('ALL');
  const [statusFilter, setStatusFilter] = useState<string>('ALL');
  const [priorityFilter, setPriorityFilter] = useState<string>('ALL');
  const [categoryFilter, setCategoryFilter] = useState<string>('ALL');
  const [searchDraft, setSearchDraft] = useState<string>('');
  const [searchQuery, setSearchQuery] = useState<string>('');

  const [tickets, setTickets] = useState<TicketSummaryDto[]>([]);
  const [categories, setCategories] = useState<TicketCategoryDto[]>([]);
  const [agents, setAgents] = useState<AssignableAgentDto[]>([]);
  const [selected, setSelected] = useState<TicketDetailDto | null>(null);
  const [detailSection, setDetailSection] = useState<DetailSection>('conversation');

  const [loading, setLoading] = useState<boolean>(true);
  const [busy, setBusy] = useState<boolean>(false);
  const [banner, setBanner] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  // Reply box
  const [replyBody, setReplyBody] = useState<string>('');
  const [isInternal, setIsInternal] = useState<boolean>(false);

  // Create ticket form
  const [showNew, setShowNew] = useState<boolean>(false);
  const [newCustomer, setNewCustomer] = useState<string>('');
  const [newContact, setNewContact] = useState<string>('');
  const [newSubject, setNewSubject] = useState<string>('');
  const [newMessage, setNewMessage] = useState<string>('');
  const [newPriority, setNewPriority] = useState<string>('MEDIUM');
  const [newCategory, setNewCategory] = useState<string>('GENERAL');
  const [newChannel, setNewChannel] = useState<string>('MANUAL');
  const [newAgentId, setNewAgentId] = useState<string>('');

  useEffect(() => {
    const timer = window.setTimeout(() => setSearchQuery(searchDraft), 300);
    return () => window.clearTimeout(timer);
  }, [searchDraft]);

  useEffect(() => {
    ticketWorkspaceApi.listCategories().then((r) => setCategories(r.data)).catch(() => {});
    ticketWorkspaceApi.listAssignableAgents().then((r) => setAgents(r.data)).catch(() => {});
  }, []);

  const loadQueue = async (force = false) => {
    setLoading(true);
    try {
      const res = await ticketWorkspaceApi.listTickets(
        queue, statusFilter, 0, 30, force, priorityFilter, categoryFilter, searchQuery
      );
      setTickets(res.data.content);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to load ticket queue.' });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadQueue();
  }, [queue, statusFilter, priorityFilter, categoryFilter, searchQuery]);

  const openDetail = async (ticketId: string) => {
    setBanner(null);
    try {
      const res = await ticketWorkspaceApi.getDetail(ticketId);
      setSelected(res.data);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to load ticket detail.' });
    }
  };

  const refreshSelected = async () => {
    if (!selected) return;
    await openDetail(selected.id);
    await loadQueue(true);
  };

  const handleClaim = async (t: TicketSummaryDto) => {
    setBusy(true);
    setBanner(null);
    try {
      const res = await agentRoutingApi.claimTicketAtomic(t.id);
      await openDetail(t.id);
      setBanner({ type: 'ok', text: `Claimed ${res.data.ticketNumber} atomically. Status -> ${res.data.status}.` });
      await loadQueue(true);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Claim failed.' });
    } finally {
      setBusy(false);
    }
  };

  const handleAssignAgent = async (agentId: string) => {
    if (!selected || !agentId) return;
    setBusy(true);
    try {
      const res = await ticketWorkspaceApi.assignTicket(selected.id, {
        agentId,
        expectedVersion: selected.version,
      });
      setSelected(res.data);
      setBanner({ type: 'ok', text: `Assigned ${selected.ticketNumber} to ${res.data.assignedAgentName ?? 'agent'}.` });
      await loadQueue(true);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Assignment failed.' });
    } finally {
      setBusy(false);
    }
  };

  const handleFieldUpdate = async (patch: { status?: string; priority?: string; categoryCode?: string }) => {
    if (!selected) return;
    setBusy(true);
    try {
      const res = await ticketWorkspaceApi.updateTicket(selected.id, {
        ...patch,
        expectedVersion: selected.version,
      });
      setSelected(res.data);
      await loadQueue(true);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Ticket update failed.' });
    } finally {
      setBusy(false);
    }
  };

  const sendReply = async (requestCustomerInfo: boolean) => {
    if (!selected || !replyBody.trim()) return;
    setBusy(true);
    try {
      const res = await ticketWorkspaceApi.addComment(selected.id, {
        body: replyBody,
        isInternal,
        requestCustomerInfo: !isInternal && requestCustomerInfo,
      });
      setSelected(res.data);
      setReplyBody('');
      setBanner({
        type: 'ok',
        text:
          !isInternal && requestCustomerInfo
            ? 'Sent follow-up alert to customer & moved ticket to WAITING_FOR_CUSTOMER.'
            : 'Reply saved.',
      });
      await loadQueue(true);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to send reply.' });
    } finally {
      setBusy(false);
    }
  };

  const handleSendReply = async (e: React.FormEvent) => {
    e.preventDefault();
    await sendReply(false);
  };

  const handleCreateTicket = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setBanner(null);
    try {
      const contact = newContact.trim();
      const res = await ticketWorkspaceApi.createTicket({
        customerName: newCustomer,
        customerEmail: contact.includes('@') ? contact : undefined,
        customerPhone: contact && !contact.includes('@') ? contact : undefined,
        subject: newSubject,
        priority: newPriority,
        categoryCode: newCategory,
        channelType: newChannel,
        assignedAgentId: newAgentId || undefined,
        initialMessage: newMessage || undefined,
      });
      setShowNew(false);
      setNewCustomer('');
      setNewContact('');
      setNewSubject('');
      setNewMessage('');
      setNewAgentId('');
      setSelected(res.data);
      setBanner({ type: 'ok', text: `Created ticket ${res.data.ticketNumber}.` });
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
              Omnichannel Tickets &amp; Lifecycle Queue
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

        <div className="mt-3 flex flex-wrap items-center gap-2 border-t border-stone-100 pt-3">
          <div className="relative flex-1 min-w-[180px]">
            <Search className="pointer-events-none absolute left-2.5 top-2 h-3.5 w-3.5 text-slate-400" />
            <input
              value={searchDraft}
              onChange={(e) => setSearchDraft(e.target.value)}
              placeholder="Search TKT-10001 or subject..."
              className="w-full rounded-lg border border-stone-200 bg-[#FAF9F6] py-1.5 pl-8 pr-3 text-xs focus:border-slate-900 focus:outline-none"
            />
          </div>
          <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)} className="rounded-lg border border-stone-200 bg-[#FAF9F6] px-2.5 py-1.5 text-xs font-semibold text-slate-700">
            <option value="ALL">All Statuses</option>
            {LIFECYCLE_STAGES.map((s) => <option key={s} value={s}>{s}</option>)}
          </select>
          <select value={priorityFilter} onChange={(e) => setPriorityFilter(e.target.value)} className="rounded-lg border border-stone-200 bg-[#FAF9F6] px-2.5 py-1.5 text-xs font-semibold text-slate-700">
            <option value="ALL">All Priorities</option>
            {['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'].map((p) => <option key={p} value={p}>{p}</option>)}
          </select>
          <select value={categoryFilter} onChange={(e) => setCategoryFilter(e.target.value)} className="rounded-lg border border-stone-200 bg-[#FAF9F6] px-2.5 py-1.5 text-xs font-semibold text-slate-700">
            <option value="ALL">All Categories</option>
            {categories.map((c) => <option key={c.code} value={c.code}>{c.name}</option>)}
          </select>
        </div>

        {showNew && (
          <form onSubmit={handleCreateTicket} className="mt-4 grid grid-cols-1 gap-2.5 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4 sm:grid-cols-6">
            <input required placeholder="Customer Name" value={newCustomer} onChange={(e) => setNewCustomer(e.target.value)} className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs sm:col-span-2" />
            <input placeholder="Phone or Email (optional)" value={newContact} onChange={(e) => setNewContact(e.target.value)} className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs sm:col-span-2" />
            <select value={newChannel} onChange={(e) => setNewChannel(e.target.value)} className="rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs font-semibold">
              {['MANUAL', 'WEB_VOICE_CHAT', 'WEB_TEXT_CHAT', 'EMAIL', 'WHATSAPP'].map((ch) => <option key={ch} value={ch}>{ch}</option>)}
            </select>
            <select value={newCategory} onChange={(e) => setNewCategory(e.target.value)} className="rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs font-semibold">
              {categories.map((c) => <option key={c.code} value={c.code}>{c.name}</option>)}
            </select>
            <input required placeholder="Ticket Subject / Customer Issue" value={newSubject} onChange={(e) => setNewSubject(e.target.value)} className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs sm:col-span-3" />
            <select value={newPriority} onChange={(e) => setNewPriority(e.target.value)} className="rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs font-semibold">
              {['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'].map((p) => <option key={p} value={p}>{p}</option>)}
            </select>
            <select value={newAgentId} onChange={(e) => setNewAgentId(e.target.value)} className="rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs">
              <option value="">Unassigned (Open Queue)</option>
              {agents.map((a) => <option key={a.id} value={a.id}>{a.fullName} ({a.activeTicketCount})</option>)}
            </select>
            <button type="submit" disabled={busy} className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white">Create</button>
            <textarea rows={2} placeholder="Initial customer description or call notes..." value={newMessage} onChange={(e) => setNewMessage(e.target.value)} className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs sm:col-span-6" />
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
                  <th className="pb-2 pr-3">Ticket &amp; Category</th>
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
                      No matching tickets in this queue.
                    </td>
                  </tr>
                ) : (
                  tickets.map((t) => (
                    <tr key={t.id} className="hover:bg-stone-50/70">
                      <td className="py-3 pr-3">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span className="font-mono text-[11px] font-bold text-slate-900">{t.ticketNumber}</span>
                          <span className="rounded bg-stone-100 px-1.5 py-0.5 text-[10px] font-semibold text-slate-700">{t.categoryName || t.categoryCode}</span>
                          {t.agentUnreadCustomerReply && (
                            <span className="rounded-full bg-amber-500 px-2 py-0.5 text-[10px] font-bold text-white">
                              Customer Replied
                            </span>
                          )}
                        </div>
                        <p className="max-w-xs truncate text-slate-700">{t.subject}</p>
                      </td>
                      <td className="py-3 pr-3">
                        <p className="font-semibold text-slate-900">{t.customerName}</p>
                        <span className="rounded bg-stone-100 px-1.5 py-0.5 font-mono text-[10px] text-slate-600">{t.channelType}</span>
                      </td>
                      <td className="py-3 pr-3">
                        <span className={`mr-1.5 rounded-full border px-2 py-0.5 text-[10px] font-bold ${priorityBadgeClass(t.priority)}`}>{t.priority}</span>
                        <span className={`rounded-full border px-2 py-0.5 text-[10px] font-bold ${statusBadgeClass(t.status)}`}>{t.status}</span>
                      </td>
                      <td className="py-3 pr-3 text-slate-700">{t.assignedAgentName || 'Unassigned'}</td>
                      <td className="py-3">
                        <div className="flex items-center gap-1.5">
                          <button type="button" onClick={() => openDetail(t.id)} className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50">
                            Open
                          </button>
                          {canWorkTickets && !t.assignedAgentId && (
                            <button type="button" disabled={busy} onClick={() => handleClaim(t)} className="rounded-lg bg-slate-900 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-slate-800">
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

      {selected && (
        <div className="rounded-2xl border border-slate-900 bg-white p-6 shadow-sm">
          <div className="flex flex-wrap items-start justify-between gap-3 border-b border-stone-200 pb-4">
            <div>
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-mono text-xs font-bold text-emerald-800">{selected.ticketNumber}</span>
                <span className="rounded-full bg-stone-100 px-2 py-0.5 text-[10px] font-bold text-slate-700">{selected.categoryName}</span>
                <span className="text-[11px] text-slate-500">Created {formatUtcToLocal(selected.createdAtUtc)}</span>
              </div>
              <h4 className="mt-1 font-['Plus_Jakarta_Sans'] text-base font-bold text-slate-900">{selected.subject}</h4>
              <p className="text-xs text-slate-600">
                Customer: <strong>{selected.customerName}</strong> ({selected.customerVerificationStatus}) · Source:{' '}
                <span className="font-mono">{selected.channelType}</span>
              </p>
              <TicketLifecycleStepper currentStatus={selected.status} />
            </div>

            <div className="flex flex-wrap items-center gap-2">
              {canWorkTickets && (
                <>
                  <select value={selected.assignedAgentId || ''} onChange={(e) => handleAssignAgent(e.target.value)} className="rounded-lg border border-stone-300 bg-[#FAF9F6] px-2.5 py-1.5 text-xs font-semibold text-slate-900">
                    <option value="">Assign Agent...</option>
                    {agents.map((a) => <option key={a.id} value={a.id}>{a.fullName} ({a.activeTicketCount})</option>)}
                  </select>
                  <select value={selected.categoryCode} onChange={(e) => handleFieldUpdate({ categoryCode: e.target.value })} className="rounded-lg border border-stone-300 bg-[#FAF9F6] px-2.5 py-1.5 text-xs font-semibold text-slate-900">
                    {categories.map((c) => <option key={c.code} value={c.code}>{c.name}</option>)}
                  </select>
                  <select value={selected.priority} onChange={(e) => handleFieldUpdate({ priority: e.target.value })} className="rounded-lg border border-stone-300 bg-[#FAF9F6] px-2.5 py-1.5 text-xs font-semibold text-slate-900">
                    {['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'].map((p) => <option key={p} value={p}>{p}</option>)}
                  </select>
                  <select value={selected.status === 'NEW' ? 'OPEN' : selected.status} onChange={(e) => handleFieldUpdate({ status: e.target.value })} className="rounded-lg border border-stone-300 bg-slate-900 px-3 py-1.5 text-xs font-bold text-white">
                    {LIFECYCLE_STAGES.map((s) => <option key={s} value={s}>{s}</option>)}
                  </select>
                </>
              )}
              <button type="button" onClick={() => setSelected(null)} className="rounded-lg border border-stone-200 px-3 py-1.5 text-xs font-semibold text-slate-600">
                Close
              </button>
            </div>
          </div>

          <div className="mt-4 flex flex-wrap gap-2 border-b border-stone-100 pb-3">
            {([
              ['conversation', `Conversation & Replies (${selected.conversationMessages.length + selected.comments.length})`],
              ['attachments', `Attachments (${selected.attachments.length})`],
              ['history', `History, Duplicates & Links (${selected.activities.length})`],
            ] as const).map(([id, label]) => (
              <button
                key={id}
                type="button"
                onClick={() => setDetailSection(id)}
                className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                  detailSection === id ? 'bg-slate-900 text-white' : 'border border-stone-200 bg-[#FAF9F6] text-slate-700'
                }`}
              >
                {label}
              </button>
            ))}
          </div>

          {detailSection === 'conversation' && (
            <div className="mt-4 grid grid-cols-1 gap-5 lg:grid-cols-2">
              <div className="space-y-2.5">
                <p className="text-[11px] font-bold uppercase tracking-wider text-slate-500">Omnichannel Conversation History</p>
                <div className="max-h-72 space-y-2 overflow-y-auto rounded-xl border border-stone-200 bg-[#FAF9F6] p-3">
                  {selected.conversationMessages.length === 0 ? (
                    <p className="text-xs text-slate-500">No conversation transcript recorded.</p>
                  ) : (
                    selected.conversationMessages.map((m) => (
                      <div key={m.id} className={`rounded-lg p-2.5 text-xs ${m.senderType === 'CUSTOMER' ? 'border border-stone-200 bg-white text-slate-900' : 'bg-slate-900 text-white'}`}>
                        <p className="text-[10px] font-bold opacity-75">{m.senderName} ({m.senderType}) · {formatUtcToLocal(m.createdAtUtc)}</p>
                        <p className="mt-1">{m.content}</p>
                      </div>
                    ))
                  )}
                </div>
              </div>

              <div className="space-y-2.5">
                <p className="text-[11px] font-bold uppercase tracking-wider text-slate-500">Agent Replies &amp; Internal Notes</p>
                <div className="max-h-48 space-y-2 overflow-y-auto rounded-xl border border-stone-200 bg-[#FAF9F6] p-3">
                  {selected.comments.length === 0 ? (
                    <p className="text-xs text-slate-500">No agent replies yet.</p>
                  ) : (
                    selected.comments.map((c) => (
                      <div key={c.id} className={`rounded-lg border p-2.5 text-xs ${c.isInternal ? 'border-amber-200 bg-amber-50 text-amber-950' : 'border-stone-200 bg-white text-slate-800'}`}>
                        <div className="flex items-center gap-1.5 text-[10px] font-bold">
                          {c.isInternal && <Lock className="h-3 w-3 text-amber-700" />}
                          <span>{c.authorName}</span>
                          <span className="opacity-60">({c.isInternal ? 'Internal Note' : 'Public Reply'}) · {formatUtcToLocal(c.createdAtUtc)}</span>
                        </div>
                        <p className="mt-1">{c.body}</p>
                      </div>
                    ))
                  )}
                </div>
                {canWorkTickets && (
                  <form onSubmit={handleSendReply} className="space-y-2">
                    <textarea rows={2} required value={replyBody} onChange={(e) => setReplyBody(e.target.value)} placeholder={isInternal ? 'Write a private internal note...' : 'Write a reply to the customer...'} className="w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-xs focus:border-slate-900 focus:outline-none" />
                    <div className="flex items-center justify-between">
                      <label className="flex items-center gap-1.5 text-xs font-semibold text-slate-700">
                        <input type="checkbox" checked={isInternal} onChange={(e) => setIsInternal(e.target.checked)} className="accent-slate-900" />
                        <span>Private Internal Note</span>
                      </label>
                      <div className="flex flex-wrap items-center gap-2">
                        {!isInternal && (
                          <button
                            type="button"
                            disabled={busy || !replyBody.trim()}
                            onClick={() => sendReply(true)}
                            className="rounded-lg border border-amber-400 bg-amber-50 px-3 py-1.5 text-xs font-bold text-amber-950 hover:bg-amber-100 disabled:opacity-50"
                          >
                            Send &amp; Request Info (Notify Customer)
                          </button>
                        )}
                        <button type="submit" disabled={busy} className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3.5 py-1.5 text-xs font-semibold text-white hover:bg-slate-800">
                          <Send className="h-3.5 w-3.5" />
                          <span>Send</span>
                        </button>
                      </div>
                    </div>
                  </form>
                )}
              </div>
            </div>
          )}

          {detailSection === 'attachments' && (
            <div className="mt-4">
              <TicketAttachmentsPanel
                ticketId={selected.id}
                attachments={selected.attachments}
                canEdit={canWorkTickets}
                onUploaded={refreshSelected}
                onError={(text) => setBanner({ type: 'err', text })}
              />
            </div>
          )}

          {detailSection === 'history' && (
            <div className="mt-4 space-y-5">
              {((selected.callbacks && selected.callbacks.length > 0) ||
                (selected.notifications && selected.notifications.length > 0) ||
                selected.csatRating != null) && (
                <div className="grid grid-cols-1 gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4 sm:grid-cols-2">
                  {selected.callbacks && selected.callbacks.length > 0 && (
                    <div>
                      <p className="text-[11px] font-bold uppercase text-slate-600">Customer Callback Requests</p>
                      <div className="mt-1.5 space-y-1">
                        {selected.callbacks.map((cb) => (
                          <div key={cb.id} className="rounded-lg border border-stone-200 bg-white px-2.5 py-1.5 text-xs">
                            <strong>{cb.callbackPhone}</strong> · {cb.preferredWindow} ({cb.status})
                            {cb.notes && <p className="text-[11px] text-slate-600">{cb.notes}</p>}
                          </div>
                        ))}
                      </div>
                    </div>
                  )}
                  {(selected.csatRating != null || (selected.notifications && selected.notifications.length > 0)) && (
                    <div className="space-y-2">
                      {selected.csatRating != null && (
                        <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-3 py-2 text-xs text-emerald-950">
                          <strong>Customer CSAT: {selected.csatRating}/5</strong>
                          {selected.csatFeedback && <p className="mt-0.5 text-[11px]">{selected.csatFeedback}</p>}
                        </div>
                      )}
                      {selected.notifications && selected.notifications.length > 0 && (
                        <div>
                          <p className="text-[11px] font-bold uppercase text-slate-600">Outbound Customer Alerts ({selected.notifications.length})</p>
                          <div className="mt-1 space-y-1">
                            {selected.notifications.slice(0, 3).map((n) => (
                              <div key={n.id} className="flex justify-between rounded bg-white px-2.5 py-1 text-[11px] border border-stone-200">
                                <span><strong>{n.channelType}</strong> → {n.recipientHandle}</span>
                                <span className="font-mono text-[10px] text-emerald-800">{n.deliveryStatus}</span>
                              </div>
                            ))}
                          </div>
                        </div>
                      )}
                    </div>
                  )}
                </div>
              )}
              <TicketRoutingPanel
                ticketId={selected.id}
                canEdit={canWorkTickets}
                onAssigned={refreshSelected}
              />
              <TicketRelationsAndHistoryPanel
                ticket={selected}
                canEdit={canWorkTickets}
                onLinkTicket={async (targetTicketNumber, linkType, notes) => {
                  const res = await ticketWorkspaceApi.linkTicket(selected.id, { targetTicketNumber, linkType, notes });
                  setSelected(res.data);
                  setBanner({ type: 'ok', text: `Linked ${targetTicketNumber} (${linkType}).` });
                }}
                onLinkConversation={async (conversationId, linkReason) => {
                  const res = await ticketWorkspaceApi.linkConversation(selected.id, { conversationId, linkReason });
                  setSelected(res.data);
                  setBanner({ type: 'ok', text: `Linked conversation ${conversationId}.` });
                }}
              />
            </div>
          )}
        </div>
      )}
    </div>
  );
};
