import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  ArrowRightLeft,
  Bot,
  CheckCircle2,
  Clock,
  Headphones,
  Mic,
  MicOff,
  RefreshCw,
  Send,
  UserCheck,
  Volume2,
} from 'lucide-react';
import { agentRoutingApi, conversationTakeoverApi } from '../../services/workspaceApi';
import type {
  AgentRosterItem,
  AgentTransferHistoryItem,
  ConversationOwnershipInfo,
  TakeoverQueueItem,
} from '../../types/workspace';
import { formatUtcToLocal } from '../../utils/dateAndFormat';

interface IncomingQueueBannerProps {
  onSelectConversation: (conversationId: string) => void;
}

export const IncomingTakeoverQueuePanel: React.FC<IncomingQueueBannerProps> = ({
  onSelectConversation,
}) => {
  const [queue, setQueue] = useState<TakeoverQueueItem[]>([]);
  const [filter, setFilter] = useState<'ALL' | 'HUMAN_REQUESTED' | 'HUMAN_ACTIVE'>('ALL');
  const [loading, setLoading] = useState(false);
  const [acceptingId, setAcceptingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const loadQueue = useCallback(async () => {
    setLoading(true);
    try {
      const res = await conversationTakeoverApi.listQueue(filter, 0, 20);
      setQueue(res.data.content || []);
      setError(null);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Unable to load takeover queue.');
    } finally {
      setLoading(false);
    }
  }, [filter]);

  useEffect(() => {
    loadQueue();
    const timer = window.setInterval(loadQueue, 5000);
    return () => window.clearInterval(timer);
  }, [loadQueue]);

  const handleAccept = async (conversationId: string) => {
    setAcceptingId(conversationId);
    setError(null);
    try {
      await conversationTakeoverApi.acceptTakeover(conversationId, 'Accepted from live takeover queue');
      await loadQueue();
      onSelectConversation(conversationId);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Accept failed.');
    } finally {
      setAcceptingId(null);
    }
  };

  return (
    <div className="rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <Headphones className="h-4 w-4 text-emerald-700" />
          <div>
            <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
              Live Human Takeover Queue
            </h3>
            <p className="text-[11px] text-slate-500">
              AI stops responding atomically when an agent accepts a live conversation.
            </p>
          </div>
        </div>
        <div className="flex items-center gap-2">
          {(['ALL', 'HUMAN_REQUESTED', 'HUMAN_ACTIVE'] as const).map((st) => (
            <button
              key={st}
              type="button"
              onClick={() => setFilter(st)}
              className={`rounded-lg px-2.5 py-1 text-[11px] font-bold ${
                filter === st
                  ? 'bg-slate-900 text-white'
                  : 'border border-stone-200 bg-[#FAF9F6] text-slate-700'
              }`}
            >
              {st === 'ALL' ? 'All Active' : st === 'HUMAN_REQUESTED' ? 'Waiting' : 'In Human Care'}
            </button>
          ))}
          <button
            type="button"
            onClick={loadQueue}
            disabled={loading}
            className="rounded-lg border border-stone-200 bg-white p-1.5 text-slate-700 hover:bg-stone-50"
            title="Refresh queue"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
          </button>
        </div>
      </div>

      {error && (
        <p className="mt-3 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-800">
          {error}
        </p>
      )}

      {queue.length === 0 ? (
        <div className="mt-4 rounded-xl border border-dashed border-stone-200 bg-[#FAF9F6] px-4 py-4 text-center text-xs text-slate-500">
          No conversations currently waiting or in human takeover.
        </div>
      ) : (
        <div className="mt-4 grid grid-cols-1 gap-3 md:grid-cols-2">
          {queue.map((q) => (
            <div
              key={q.conversationId}
              className="flex flex-col justify-between rounded-xl border border-stone-200 bg-[#FAF9F6] p-3.5"
            >
              <div>
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span className="text-xs font-bold text-slate-900">{q.customerName}</span>
                    <span className="rounded-full bg-white px-2 py-0.5 font-mono text-[10px] font-semibold text-slate-700">
                      {q.channelType}
                    </span>
                  </div>
                  <span
                    className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                      q.ownershipState === 'HUMAN_REQUESTED'
                        ? 'bg-amber-100 text-amber-900'
                        : 'bg-emerald-100 text-emerald-900'
                    }`}
                  >
                    {q.ownershipState}
                  </span>
                </div>
                {q.escalationReason && (
                  <p className="mt-1 text-[11px] font-medium text-amber-900">{q.escalationReason}</p>
                )}
                {q.aiSummary && (
                  <p className="mt-1 line-clamp-2 text-[11px] text-slate-600">{q.aiSummary}</p>
                )}
                <div className="mt-2 flex flex-wrap items-center gap-3 text-[10px] text-slate-500">
                  {q.linkedTicketNumber && (
                    <span className="font-mono font-bold text-slate-800">
                      {q.linkedTicketNumber} ({q.linkedTicketPriority})
                    </span>
                  )}
                  <span className="inline-flex items-center gap-1">
                    <Clock className="h-3 w-3" />
                    Wait: {Math.floor(q.waitSeconds / 60)}m {q.waitSeconds % 60}s
                  </span>
                  {q.activeAgentName && <span>Owner: {q.activeAgentName}</span>}
                </div>
              </div>

              <div className="mt-3 flex items-center justify-end gap-2">
                <button
                  type="button"
                  onClick={() => onSelectConversation(q.conversationId)}
                  className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
                >
                  Inspect
                </button>
                {q.ownershipState !== 'HUMAN_ACTIVE' && (
                  <button
                    type="button"
                    disabled={acceptingId === q.conversationId}
                    onClick={() => handleAccept(q.conversationId)}
                    className="inline-flex items-center gap-1 rounded-lg bg-emerald-700 px-3 py-1 text-[11px] font-bold text-white hover:bg-emerald-800"
                  >
                    <UserCheck className="h-3.5 w-3.5" />
                    <span>{acceptingId === q.conversationId ? 'Claiming...' : 'Accept Takeover'}</span>
                  </button>
                )}
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};

interface OwnershipControlsProps {
  conversationId: string;
  channelType: string;
  onUpdated: () => Promise<void> | void;
}

export const ConversationTakeoverControls: React.FC<OwnershipControlsProps> = ({
  conversationId,
  channelType,
  onUpdated,
}) => {
  const [ownership, setOwnership] = useState<ConversationOwnershipInfo | null>(null);
  const [roster, setRoster] = useState<AgentRosterItem[]>([]);
  const [transfers, setTransfers] = useState<AgentTransferHistoryItem[]>([]);
  const [replyText, setReplyText] = useState('');
  const [speakVoice, setSpeakVoice] = useState(
    channelType === 'WEB_VOICE_CHAT' || channelType === 'TELEPHONE_CALL'
  );
  const [transferAgentId, setTransferAgentId] = useState('');
  const [busy, setBusy] = useState(false);
  const [dictating, setDictating] = useState(false);
  const [dictationLang, setDictationLang] = useState('en-IN');
  const recognitionRef = useRef<{ stop: () => void } | null>(null);
  const [feedback, setFeedback] = useState<{ ok: boolean; text: string } | null>(null);

  const toggleAgentMic = () => {
    if (dictating) {
      recognitionRef.current?.stop();
      setDictating(false);
      return;
    }
    const SpeechRec =
      (window as unknown as { SpeechRecognition?: new () => any; webkitSpeechRecognition?: new () => any })
        .SpeechRecognition ||
      (window as unknown as { webkitSpeechRecognition?: new () => any }).webkitSpeechRecognition;
    if (!SpeechRec) {
      setFeedback({ ok: false, text: 'Browser SpeechRecognition not supported here; type your reply below.' });
      return;
    }
    const rec = new SpeechRec();
    rec.lang = dictationLang;
    rec.interimResults = false;
    rec.maxAlternatives = 1;
    rec.onresult = (event: { results: ArrayLike<ArrayLike<{ transcript: string }>> }) => {
      const spoken = event.results?.[0]?.[0]?.transcript?.trim();
      if (spoken) {
        setReplyText((prev) => (prev ? `${prev} ${spoken}` : spoken));
      }
    };
    rec.onerror = () => setDictating(false);
    rec.onend = () => setDictating(false);
    recognitionRef.current = rec;
    setDictating(true);
    rec.start();
  };

  const loadTakeoverState = useCallback(async () => {
    try {
      const [ownRes, rosterRes, transferRes] = await Promise.all([
        conversationTakeoverApi.getOwnership(conversationId),
        agentRoutingApi.listRoster(),
        conversationTakeoverApi.listTransfers(conversationId),
      ]);
      setOwnership(ownRes.data);
      setRoster(rosterRes.data || []);
      setTransfers(transferRes.data || []);
    } catch {
      // ignore transient errors
    }
  }, [conversationId]);

  useEffect(() => {
    loadTakeoverState();
  }, [loadTakeoverState]);

  const runAction = async (fn: () => Promise<unknown>, okText: string) => {
    setBusy(true);
    setFeedback(null);
    try {
      await fn();
      await loadTakeoverState();
      await onUpdated();
      setFeedback({ ok: true, text: okText });
    } catch (e) {
      setFeedback({ ok: false, text: e instanceof Error ? e.message : 'Action failed.' });
    } finally {
      setBusy(false);
    }
  };

  const handleReplySubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!replyText.trim()) return;
    await runAction(
      () => conversationTakeoverApi.sendReply(conversationId, replyText.trim(), speakVoice),
      'Agent reply delivered to customer.'
    );
    setReplyText('');
  };

  if (!ownership) {
    return null;
  }

  const isHumanActive = ownership.ownershipState === 'HUMAN_ACTIVE';
  const isCompleted = ownership.ownershipState === 'COMPLETED';
  const stateBadge =
    ownership.ownershipState === 'HUMAN_ACTIVE'
      ? 'bg-emerald-100 text-emerald-900 border-emerald-200'
      : ownership.ownershipState === 'HUMAN_REQUESTED'
      ? 'bg-amber-100 text-amber-900 border-amber-200'
      : ownership.ownershipState === 'COMPLETED'
      ? 'bg-stone-200 text-slate-700 border-stone-300'
      : 'bg-indigo-50 text-indigo-900 border-indigo-200';

  return (
    <div className="space-y-4 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <span className={`rounded-full border px-2.5 py-0.5 text-[11px] font-bold ${stateBadge}`}>
            {ownership.ownershipState}
          </span>
          <span className="text-xs text-slate-600">
            Seq #{ownership.stateSequence}
            {ownership.activeAgentName ? ` · Owner: ${ownership.activeAgentName}` : ' · AI Owning'}
          </span>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {!isCompleted && !isHumanActive && (
            <button
              type="button"
              disabled={busy}
              onClick={() =>
                runAction(
                  () => conversationTakeoverApi.acceptTakeover(conversationId),
                  'Takeover accepted. AI assistant paused.'
                )
              }
              className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-700 px-3 py-1.5 text-xs font-bold text-white hover:bg-emerald-800"
            >
              <UserCheck className="h-3.5 w-3.5" />
              <span>Accept Takeover</span>
            </button>
          )}
          {!isCompleted && ownership.ownershipState === 'AI_ACTIVE' && (
            <button
              type="button"
              disabled={busy}
              onClick={() =>
                runAction(
                  () =>
                    conversationTakeoverApi.requestHuman(
                      conversationId,
                      'Agent flagged conversation for human review'
                    ),
                  'Conversation queued for human takeover.'
                )
              }
              className="rounded-lg border border-amber-300 bg-amber-50 px-3 py-1.5 text-xs font-bold text-amber-900 hover:bg-amber-100"
            >
              Queue for Human
            </button>
          )}
          {!isCompleted && (isHumanActive || ownership.ownershipState === 'HUMAN_REQUESTED') && (
            <button
              type="button"
              disabled={busy}
              onClick={() =>
                runAction(
                  () => conversationTakeoverApi.releaseToAi(conversationId, 'Returned control to AI assistant'),
                  'Control returned to AI assistant.'
                )
              }
              className="inline-flex items-center gap-1.5 rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs font-semibold text-slate-800 hover:bg-stone-50"
            >
              <Bot className="h-3.5 w-3.5" />
              <span>Release to AI</span>
            </button>
          )}
          {!isCompleted && (isHumanActive || ownership.ownershipState === 'HUMAN_REQUESTED') && (
            <button
              type="button"
              disabled={busy}
              onClick={() =>
                runAction(
                  () => conversationTakeoverApi.complete(conversationId, 'Resolved during live support session'),
                  'Conversation resolved and marked COMPLETED.'
                )
              }
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-slate-900 px-3 py-1.5 text-xs font-bold text-white hover:bg-slate-800"
            >
              <CheckCircle2 className="h-3.5 w-3.5" />
              <span>Resolve &amp; Complete</span>
            </button>
          )}
        </div>
      </div>

      {feedback && (
        <div
          className={`flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs ${
            feedback.ok ? 'bg-emerald-50 text-emerald-900' : 'bg-red-50 text-red-900'
          }`}
        >
          <CheckCircle2 className="h-3.5 w-3.5 shrink-0" />
          <span>{feedback.text}</span>
        </div>
      )}

      {(isHumanActive || isCompleted) && (
        <div className="space-y-3 border-t border-stone-200 pt-3">
          {isCompleted && (
            <p className="text-[11px] font-semibold text-slate-600">
              Call ended — send a post-call follow-up below (delivered directly to the customer&apos;s Ticket Portal &amp; alerts):
            </p>
          )}
          <form onSubmit={handleReplySubmit} className="space-y-2">
            <textarea
              rows={2}
              required
              value={replyText}
              onChange={(e) => setReplyText(e.target.value)}
              placeholder={
                isCompleted
                  ? 'Write a post-call follow-up question or update for the customer...'
                  : 'Write a live reply as the assigned human agent...'
              }
              className="w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-xs text-slate-900 focus:border-slate-900 focus:outline-none"
            />
            <div className="flex flex-wrap items-center justify-between gap-2">
              {isHumanActive ? (
                <label className="inline-flex items-center gap-1.5 text-xs font-semibold text-slate-700">
                  <input
                    type="checkbox"
                    checked={speakVoice}
                    onChange={(e) => setSpeakVoice(e.target.checked)}
                    className="accent-slate-900"
                  />
                  <Volume2 className="h-3.5 w-3.5 text-slate-500" />
                  <span>Speak live audio if customer is on voice call</span>
                </label>
              ) : (
                <span className="text-[11px] font-medium text-emerald-800">
                  Routes to linked ticket &amp; sets status to WAITING_FOR_CUSTOMER
                </span>
              )}
              <div className="flex flex-wrap items-center gap-2">
                {isHumanActive && (
                  <>
                    <select
                      aria-label="Agent mic language"
                      value={dictationLang}
                      onChange={(e) => setDictationLang(e.target.value)}
                      className="rounded-lg border border-stone-300 bg-white px-2 py-1 text-[11px] font-semibold text-slate-700"
                    >
                      <option value="en-IN">Mic: English</option>
                      <option value="te-IN">Mic: Telugu</option>
                      <option value="hi-IN">Mic: Hindi</option>
                      <option value="ta-IN">Mic: Tamil</option>
                    </select>
                    <button
                      type="button"
                      onClick={toggleAgentMic}
                      className={`inline-flex items-center gap-1 rounded-lg border px-3 py-1.5 text-xs font-bold ${
                        dictating
                          ? 'border-red-400 bg-red-50 text-red-800'
                          : 'border-stone-300 bg-white text-slate-800 hover:bg-stone-50'
                      }`}
                    >
                      {dictating ? <MicOff className="h-3.5 w-3.5" /> : <Mic className="h-3.5 w-3.5" />}
                      <span>{dictating ? 'Stop Mic' : 'Speak via Mic'}</span>
                    </button>
                  </>
                )}
                <button
                  type="submit"
                  disabled={busy}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3.5 py-1.5 text-xs font-bold text-white hover:bg-slate-800"
                >
                  <Send className="h-3.5 w-3.5" />
                  <span>{isCompleted ? 'Send Post-Call Follow-Up' : 'Send Agent Reply'}</span>
                </button>
              </div>
            </div>
          </form>
        </div>
      )}

      {!isCompleted && (isHumanActive || ownership.ownershipState === 'HUMAN_REQUESTED') && (
        <div className="flex flex-wrap items-center gap-2 rounded-xl border border-stone-200 bg-white p-3">
          <ArrowRightLeft className="h-3.5 w-3.5 text-slate-500" />
          <select
            value={transferAgentId}
            onChange={(e) => setTransferAgentId(e.target.value)}
            className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-xs font-semibold text-slate-900"
          >
            <option value="">
              {isHumanActive ? 'Transfer conversation to another agent...' : 'Supervisor: assign directly to an agent...'}
            </option>
            {roster
              .filter((a) => a.userId !== ownership.activeAgentId)
              .map((a) => (
                <option key={a.userId} value={a.userId}>
                  {a.fullName} ({a.availabilityStatus} · {a.activeConversationCount}/{a.maxConcurrentConversations})
                </option>
              ))}
          </select>
          <button
            type="button"
            disabled={busy || !transferAgentId}
            onClick={() =>
              runAction(
                () =>
                  conversationTakeoverApi.transfer(
                    conversationId,
                    transferAgentId,
                    isHumanActive ? 'Warm specialist transfer' : 'Supervisor assignment from queue'
                  ),
                isHumanActive ? 'Conversation transferred cleanly.' : 'Conversation assigned to specialist.'
              )
            }
            className="rounded-lg border border-stone-300 bg-white px-3 py-1 text-xs font-bold text-slate-900 hover:bg-stone-50 disabled:opacity-50"
          >
            {isHumanActive ? 'Transfer' : 'Assign Agent'}
          </button>
        </div>
      )}

      {transfers.length > 0 && (
        <div className="border-t border-stone-200 pt-3">
          <p className="mb-1.5 text-[10px] font-bold uppercase tracking-wider text-slate-500">
            Ownership &amp; Transfer Timeline
          </p>
          <div className="space-y-1">
            {transfers.map((tr) => (
              <div
                key={tr.id}
                className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-white px-2.5 py-1.5 text-[11px] text-slate-700"
              >
                <span>
                  <strong className="font-mono text-[10px] text-slate-900">{tr.transferType}</strong>{' '}
                  {tr.fromOwnerType}
                  {tr.fromAgentName ? ` (${tr.fromAgentName})` : ''} → {tr.toOwnerType}
                  {tr.toAgentName ? ` (${tr.toAgentName})` : ''}
                  {tr.reason ? ` · ${tr.reason}` : ''}
                </span>
                <span className="font-mono text-[10px] text-slate-400">
                  {formatUtcToLocal(tr.createdAt)}
                </span>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
};
