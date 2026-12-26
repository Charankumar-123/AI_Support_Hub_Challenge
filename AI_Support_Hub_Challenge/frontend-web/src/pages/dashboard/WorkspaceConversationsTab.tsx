import React, { useEffect, useState } from 'react';
import {
  ConversationTakeoverControls,
  IncomingTakeoverQueuePanel,
} from '../../components/workspace/LiveTakeoverConsole';
import {
  Bot,
  CheckCircle2,
  Clock,
  Loader2,
  Mail,
  MessageSquare,
  Mic,
  PhoneCall,
  RefreshCw,
  ShieldAlert,
  Smartphone,
  Sparkles,
  Ticket,
  Wrench,
} from 'lucide-react';
import { conversationWorkspaceApi } from '../../services/workspaceApi';
import type { ConversationDetailDto, ConversationSummaryDto } from '../../types/workspace';
import { formatCredits, formatUtcToLocal } from '../../utils/dateAndFormat';

const CHANNEL_FILTERS = [
  { id: 'ALL', label: 'All Channels' },
  { id: 'WEB_VOICE_CHAT', label: 'Web Voice' },
  { id: 'TELEPHONE_CALL', label: 'Phone Call' },
  { id: 'WEB_TEXT_CHAT', label: 'Text Chat' },
  { id: 'WHATSAPP', label: 'WhatsApp' },
  { id: 'EMAIL', label: 'Email' },
  { id: 'MOBILE_SDK', label: 'Mobile SDK' },
];

const RESOLUTION_FILTERS = [
  { id: 'ALL', label: 'All Outcomes' },
  { id: 'RESOLVED_BY_AI', label: 'AI Resolved (No Ticket)' },
  { id: 'ACTION_COMPLETED', label: 'Action Executed' },
  { id: 'ESCALATED_TO_HUMAN', label: 'Escalated to Human' },
];

function ChannelIcon({ channelType }: { channelType: string }) {
  switch (channelType) {
    case 'WEB_VOICE_CHAT':
      return <Mic className="h-3.5 w-3.5 text-emerald-700" />;
    case 'TELEPHONE_CALL':
      return <PhoneCall className="h-3.5 w-3.5 text-emerald-700" />;
    case 'WHATSAPP':
      return <Smartphone className="h-3.5 w-3.5 text-slate-700" />;
    case 'EMAIL':
      return <Mail className="h-3.5 w-3.5 text-slate-700" />;
    default:
      return <MessageSquare className="h-3.5 w-3.5 text-slate-700" />;
  }
}

function resolutionBadgeClass(resolutionType: string): string {
  switch (resolutionType) {
    case 'RESOLVED_BY_AI':
      return 'bg-emerald-50 text-emerald-800 border-emerald-200';
    case 'ACTION_COMPLETED':
      return 'bg-blue-50 text-blue-800 border-blue-200';
    case 'ESCALATED_TO_HUMAN':
      return 'bg-amber-50 text-amber-900 border-amber-200';
    default:
      return 'bg-stone-100 text-slate-700 border-stone-200';
  }
}

function resolutionLabel(resolutionType: string): string {
  switch (resolutionType) {
    case 'RESOLVED_BY_AI':
      return 'Resolved by AI';
    case 'ACTION_COMPLETED':
      return 'Action Executed';
    case 'ESCALATED_TO_HUMAN':
      return 'Human Escalation';
    default:
      return resolutionType;
  }
}

export const WorkspaceConversationsTab: React.FC = () => {
  const [channelFilter, setChannelFilter] = useState<string>('ALL');
  const [resolutionFilter, setResolutionFilter] = useState<string>('ALL');
  const [items, setItems] = useState<ConversationSummaryDto[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [detail, setDetail] = useState<ConversationDetailDto | null>(null);
  const [loadingList, setLoadingList] = useState<boolean>(true);
  const [loadingDetail, setLoadingDetail] = useState<boolean>(false);
  const [summarizing, setSummarizing] = useState<boolean>(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const fetchList = async (bypassCache = false) => {
    setLoadingList(true);
    setErrorMsg(null);
    try {
      const res = await conversationWorkspaceApi.listConversations(channelFilter, resolutionFilter, 0, 30, bypassCache);
      const list = res.data.content;
      setItems(list);
      if (list.length > 0 && (!selectedId || !list.some((c: ConversationSummaryDto) => c.id === selectedId))) {
        setSelectedId(list[0].id);
      } else if (list.length === 0) {
        setSelectedId(null);
        setDetail(null);
      }
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to load conversations.');
    } finally {
      setLoadingList(false);
    }
  };

  useEffect(() => {
    fetchList(true);
  }, [channelFilter, resolutionFilter]);

  useEffect(() => {
    if (!selectedId) {
      setDetail(null);
      return;
    }
    let active = true;
    setLoadingDetail(true);
    conversationWorkspaceApi
      .getDetail(selectedId)
      .then((res) => {
        if (active) setDetail(res.data);
      })
      .catch((err) => {
        if (active) setErrorMsg(err instanceof Error ? err.message : 'Failed to load transcript.');
      })
      .finally(() => {
        if (active) setLoadingDetail(false);
      });
    return () => {
      active = false;
    };
  }, [selectedId]);

  useEffect(() => {
    if (!selectedId || !detail) return;
    const ow = detail.conversation.ownershipState;
    if (ow !== 'HUMAN_REQUESTED' && ow !== 'HUMAN_ACTIVE' && detail.conversation.aiHandled) {
      return;
    }
    const timer = window.setInterval(() => {
      conversationWorkspaceApi
        .getDetail(selectedId)
        .then((res) => setDetail(res.data))
        .catch(() => {});
    }, 3500);
    return () => window.clearInterval(timer);
  }, [selectedId, detail?.conversation.ownershipState, detail?.conversation.aiHandled]);

  const reloadDetail = async (convId: string) => {
    const res = await conversationWorkspaceApi.getDetail(convId);
    setDetail(res.data);
    setItems((prev) => prev.map((c) => (c.id === convId ? res.data.conversation : c)));
    await fetchList(true);
  };

  const handleRefreshSummary = async () => {
    if (!selectedId) return;
    setSummarizing(true);
    try {
      const res = await conversationWorkspaceApi.regenerateSummary(selectedId);
      setDetail(res.data);
      setItems((prev) => prev.map((c) => (c.id === selectedId ? res.data.conversation : c)));
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Summary refresh failed.');
    } finally {
      setSummarizing(false);
    }
  };

  return (
    <div className="space-y-5">
      <IncomingTakeoverQueuePanel onSelectConversation={(convId) => setSelectedId(convId)} />

      {/* Filter Header */}
      <div className="rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="font-['Plus_Jakarta_Sans'] text-base font-bold text-slate-900">
              Universal Conversations &amp; AI Transcripts
            </h2>
            <p className="mt-0.5 text-xs text-slate-500">
              Every Voice &amp; Text Q&amp;A is recorded and summarized. Tickets are raised strictly when a workflow action or human escalation occurs.
            </p>
          </div>
          <button
            type="button"
            onClick={() => fetchList(true)}
            className="inline-flex items-center gap-1.5 rounded-xl border border-stone-300 bg-[#FAF9F6] px-3 py-1.5 text-xs font-semibold text-slate-800 hover:bg-stone-100"
          >
            <RefreshCw className="h-3.5 w-3.5" />
            <span>Refresh</span>
          </button>
        </div>

        <div className="mt-4 flex flex-wrap items-center gap-2">
          {CHANNEL_FILTERS.map((f) => (
            <button
              key={f.id}
              type="button"
              onClick={() => setChannelFilter(f.id)}
              className={`rounded-lg px-2.5 py-1 text-xs font-semibold transition ${
                channelFilter === f.id
                  ? 'bg-slate-900 text-white'
                  : 'border border-stone-200 bg-[#FAF9F6] text-slate-700 hover:bg-stone-100'
              }`}
            >
              {f.label}
            </button>
          ))}
          <span className="mx-1 h-4 w-px bg-stone-200" />
          <select
            value={resolutionFilter}
            onChange={(e) => setResolutionFilter(e.target.value)}
            className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-xs font-semibold text-slate-800"
          >
            {RESOLUTION_FILTERS.map((r) => (
              <option key={r.id} value={r.id}>
                {r.label}
              </option>
            ))}
          </select>
        </div>
      </div>

      {errorMsg && (
        <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-xs text-red-900">{errorMsg}</div>
      )}

      {/* Split-Pane Master-Detail */}
      <div className="grid grid-cols-1 gap-5 lg:grid-cols-12">
        {/* Left List */}
        <div className="lg:col-span-5">
          <div className="rounded-2xl border border-stone-200 bg-white shadow-sm">
            <div className="border-b border-stone-200 px-4 py-3 text-[11px] font-bold uppercase tracking-wider text-slate-500">
              {items.length} Recorded Conversations
            </div>
            {loadingList ? (
              <div className="flex items-center justify-center gap-2 py-12 text-xs text-slate-500">
                <Loader2 className="h-4 w-4 animate-spin" />
                <span>Loading conversations...</span>
              </div>
            ) : items.length === 0 ? (
              <div className="px-5 py-12 text-center text-xs text-slate-500">
                No conversations match the current filter. Try sending a message on your Customer Support Page.
              </div>
            ) : (
              <div className="max-h-[620px] divide-y divide-stone-100 overflow-y-auto">
                {items.map((conv) => {
                  const isSelected = conv.id === selectedId;
                  return (
                    <button
                      key={conv.id}
                      type="button"
                      onClick={() => setSelectedId(conv.id)}
                      className={`w-full px-4 py-3.5 text-left transition ${
                        isSelected ? 'bg-[#FAF9F6] ring-1 ring-inset ring-slate-900/10' : 'hover:bg-stone-50'
                      }`}
                    >
                      <div className="flex items-center justify-between gap-2">
                        <div className="flex items-center gap-2">
                          <ChannelIcon channelType={conv.channelType} />
                          <span className="text-xs font-bold text-slate-900">{conv.customerName}</span>
                        </div>
                        <span
                          className={`rounded-full border px-2 py-0.5 text-[10px] font-bold ${resolutionBadgeClass(
                            conv.resolutionType
                          )}`}
                        >
                          {resolutionLabel(conv.resolutionType)}
                        </span>
                      </div>
                      <p className="mt-1.5 line-clamp-2 text-xs leading-relaxed text-slate-600">
                        {conv.summary || 'Conversation transcript recorded.'}
                      </p>
                      <div className="mt-2 flex flex-wrap items-center gap-2 text-[11px] text-slate-500">
                        <span>{conv.messageCount} msgs</span>
                        {conv.toolCallCount > 0 && (
                          <span className="inline-flex items-center gap-1 rounded bg-blue-50 px-1.5 py-0.5 font-semibold text-blue-800">
                            <Wrench className="h-3 w-3" />
                            {conv.toolCallCount} tool{conv.toolCallCount > 1 ? 's' : ''}
                          </span>
                        )}
                        {conv.linkedTicket ? (
                          <span className="inline-flex items-center gap-1 rounded bg-amber-50 px-1.5 py-0.5 font-mono font-bold text-amber-900">
                            <Ticket className="h-3 w-3" />
                            {conv.linkedTicket.ticketNumber}
                          </span>
                        ) : (
                          <span className="text-emerald-700 font-medium">No Ticket</span>
                        )}
                        <span className="ml-auto">{formatUtcToLocal(conv.updatedAtUtc)}</span>
                      </div>
                    </button>
                  );
                })}
              </div>
            )}
          </div>
        </div>

        {/* Right Detail Inspector */}
        <div className="lg:col-span-7">
          {loadingDetail ? (
            <div className="flex items-center justify-center gap-2 rounded-2xl border border-stone-200 bg-white py-20 text-xs text-slate-500 shadow-sm">
              <Loader2 className="h-4 w-4 animate-spin" />
              <span>Loading transcript &amp; tool calls...</span>
            </div>
          ) : !detail ? (
            <div className="rounded-2xl border border-stone-200 bg-white px-6 py-20 text-center text-xs text-slate-500 shadow-sm">
              Select a conversation on the left to inspect its AI Executive Summary, Tool-Call Ledger, and full Q&amp;A transcript.
            </div>
          ) : (
            <div className="space-y-4">
              {/* Phase 2 Live Human Takeover Controls */}
              <div className="rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
                <ConversationTakeoverControls
                  conversationId={detail.conversation.id}
                  channelType={detail.conversation.channelType}
                  onUpdated={() => reloadDetail(detail.conversation.id)}
                />
              </div>

              {/* Executive AI Summary Card */}
              <div className="rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="inline-flex items-center gap-1 text-xs font-bold text-slate-900">
                        <Sparkles className="h-3.5 w-3.5 text-emerald-700" />
                        AI Executive Summary
                      </span>
                      {detail.conversation.detectedIntent && (
                        <span className="rounded-full bg-stone-100 px-2 py-0.5 font-mono text-[10px] font-bold text-slate-700">
                          {detail.conversation.detectedIntent}
                        </span>
                      )}
                      <span className="rounded-full bg-stone-100 px-2 py-0.5 text-[10px] font-semibold text-slate-600">
                        Sentiment: {detail.conversation.sentiment}
                      </span>
                    </div>
                    <p className="mt-2 text-xs leading-relaxed text-slate-700">
                      {detail.conversation.summary || 'No summary generated yet.'}
                    </p>
                  </div>
                  <button
                    type="button"
                    disabled={summarizing}
                    onClick={handleRefreshSummary}
                    className="inline-flex items-center gap-1.5 rounded-lg border border-stone-300 bg-[#FAF9F6] px-3 py-1.5 text-[11px] font-semibold text-slate-800 hover:bg-stone-100 disabled:opacity-60"
                  >
                    {summarizing ? <Loader2 className="h-3 w-3 animate-spin" /> : <Sparkles className="h-3 w-3" />}
                    <span>Refresh Summary</span>
                  </button>
                </div>

                {/* Action-Driven Ticket Banner */}
                <div className="mt-4 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-stone-200 bg-[#FAF9F6] px-3.5 py-2.5 text-xs">
                  {detail.conversation.linkedTicket ? (
                    <div className="flex items-center gap-2 text-slate-800">
                      <ShieldAlert className="h-4 w-4 text-amber-700" />
                      <span>
                        Action Ticket Raised:{' '}
                        <strong className="font-mono text-slate-950">{detail.conversation.linkedTicket.ticketNumber}</strong>{' '}
                        ({detail.conversation.linkedTicket.status} · {detail.conversation.linkedTicket.priority})
                      </span>
                    </div>
                  ) : (
                    <div className="flex items-center gap-2 text-emerald-900">
                      <CheckCircle2 className="h-4 w-4 text-emerald-700" />
                      <span>Pure Q&amp;A resolved directly by AI — no support ticket needed.</span>
                    </div>
                  )}
                  {(detail.conversation.channelType === 'WEB_VOICE_CHAT' ||
                    detail.conversation.channelType === 'TELEPHONE_CALL') && (
                    <span className="inline-flex items-center gap-1 font-mono text-[11px] font-semibold text-slate-700">
                      <Clock className="h-3 w-3" />
                      {detail.conversation.durationSeconds}s · {formatCredits(detail.conversation.creditsBilled)} credits
                    </span>
                  )}
                </div>
              </div>

              {/* Tool Calls Ledger */}
              {detail.toolCalls.length > 0 && (
                <div className="rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
                  <div className="flex items-center gap-2 text-xs font-bold text-slate-900">
                    <Wrench className="h-4 w-4 text-slate-700" />
                    <span>Recorded Client Tool &amp; Workflow Calls ({detail.toolCalls.length})</span>
                  </div>
                  <div className="mt-3 space-y-2.5">
                    {detail.toolCalls.map((tc) => (
                      <div key={tc.id} className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-3 text-xs">
                        <div className="flex flex-wrap items-center justify-between gap-2">
                          <span className="font-mono font-bold text-slate-900">{tc.toolName}</span>
                          <div className="flex items-center gap-1.5">
                            <span className="rounded bg-stone-200 px-1.5 py-0.5 text-[10px] font-bold text-slate-800">
                              {tc.riskLevel}
                            </span>
                            <span className="rounded bg-emerald-100 px-1.5 py-0.5 text-[10px] font-bold text-emerald-900">
                              {tc.status}
                            </span>
                            <span className="text-[10px] text-slate-500">{tc.latencyMs}ms</span>
                          </div>
                        </div>
                        {tc.verifiedOutput && (
                          <p className="mt-1.5 font-mono text-[11px] text-slate-600 break-all">{tc.verifiedOutput}</p>
                        )}
                      </div>
                    ))}
                  </div>
                </div>
              )}

              {/* Full Q&A Transcript */}
              <div className="rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
                <div className="flex items-center gap-2 text-xs font-bold text-slate-900">
                  <Bot className="h-4 w-4 text-emerald-700" />
                  <span>Full Q&amp;A Transcript ({detail.messages.length} turns)</span>
                </div>
                <div className="mt-4 max-h-[380px] space-y-3 overflow-y-auto pr-1">
                  {detail.messages.map((m) => {
                    const isCustomer = m.senderType === 'CUSTOMER';
                    return (
                      <div key={m.id} className={`flex ${isCustomer ? 'justify-end' : 'justify-start'}`}>
                        <div
                          className={`max-w-[85%] rounded-2xl px-4 py-2.5 text-xs leading-relaxed ${
                            isCustomer
                              ? 'bg-slate-900 text-white'
                              : 'border border-stone-200 bg-[#FAF9F6] text-slate-900'
                          }`}
                        >
                          <div className="mb-1 flex items-center justify-between gap-3 text-[10px] opacity-75">
                            <span className="font-bold">{m.senderName || m.senderType}</span>
                            <span>{formatUtcToLocal(m.createdAtUtc)}</span>
                          </div>
                          <p className="whitespace-pre-wrap">{m.content}</p>
                          {!isCustomer && ((m.sources && m.sources.length > 0) || m.confidenceScore != null) && (
                            <div className="mt-2 flex flex-wrap items-center gap-1.5 border-t border-stone-200 pt-1.5 text-[10px]">
                              {m.sources?.map((src, sIdx) => (
                                <span
                                  key={`${src.documentId || src.title}-${sIdx}`}
                                  className="rounded border border-stone-300 bg-white px-1.5 py-0.5 font-semibold text-slate-700"
                                >
                                  Source: {src.title}
                                  {src.versionNumber ? ` v${src.versionNumber}` : ''}
                                </span>
                              ))}
                              {m.confidenceScore != null && (
                                <span className="ml-auto font-mono font-semibold text-slate-500">
                                  Confidence: {Math.round(m.confidenceScore * 100)}%
                                </span>
                              )}
                            </div>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};
