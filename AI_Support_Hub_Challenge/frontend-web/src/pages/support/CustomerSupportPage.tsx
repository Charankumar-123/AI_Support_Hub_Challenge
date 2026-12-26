import React, { useEffect, useState } from 'react';
import { useParams, useSearchParams } from 'react-router-dom';
import {
  AlertTriangle,
  CheckCircle2,
  Loader2,
  Mail,
  MessageSquare,
  Mic,
  PhoneCall,
  Send,
  ShieldCheck,
  Smartphone,
  Ticket,
  User,
} from 'lucide-react';
import { omnichannelApi } from '../../services/workspaceApi';
import type { OmnichannelReplyResponseDto, PublicOrganizationChannelsDto } from '../../types/workspace';
import { CustomerTicketTrackerPanel } from '../../components/support/CustomerTicketTrackerPanel';
import { RealtimeVoiceCallPanel } from './RealtimeVoiceCallPanel';

type ActiveChannelMode =
  | 'WEB_VOICE_CHAT'
  | 'WEB_TEXT_CHAT'
  | 'WHATSAPP'
  | 'EMAIL'
  | 'TELEPHONE_CALL'
  | 'TICKETS';

interface ChatTurn {
  id: string;
  sender: 'CUSTOMER' | 'AI' | 'AGENT' | 'SYSTEM';
  senderName?: string | null;
  channel: string;
  text: string;
  state?: string;
  ticketNumber?: string | null;
}

export const CustomerSupportPage: React.FC = () => {
  const { tenantKey = '' } = useParams();
  const [searchParams] = useSearchParams();
  const [config, setConfig] = useState<PublicOrganizationChannelsDto | null>(null);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);

  // Default to the clean Real-Time Voice Assistant experience (or deep-linked Tickets tab)
  const deepLinkedTicket = searchParams.get('ticket');
  const deepLinkedToken = searchParams.get('track');
  const deepLinkedTab = searchParams.get('tab');
  const [trackedTicketNumber, setTrackedTicketNumber] = useState<string | null>(deepLinkedTicket);
  const [trackedTicketToken, setTrackedTicketToken] = useState<string | null>(deepLinkedToken);
  const [channelMode, setChannelMode] = useState<ActiveChannelMode>(
    deepLinkedTicket || deepLinkedToken || deepLinkedTab === 'tickets' ? 'TICKETS' : 'WEB_VOICE_CHAT'
  );
  const [senderHandle, setSenderHandle] = useState<string>('+919876543210');
  const [senderName, setSenderName] = useState<string>('Guest Customer');
  const [emailSubject, setEmailSubject] = useState<string>('Support Inquiry via Email');
  const [showProfileEdit, setShowProfileEdit] = useState<boolean>(false);

  const [conversationId, setConversationId] = useState<string | undefined>(undefined);
  const [ownershipState, setOwnershipState] = useState<string>('AI_ACTIVE');
  const [activeAgentName, setActiveAgentName] = useState<string | null>(null);
  const [estimatedWaitMinutes, setEstimatedWaitMinutes] = useState<number>(0);
  const [inputText, setInputText] = useState<string>('');
  const [sending, setSending] = useState<boolean>(false);
  const [turns, setTurns] = useState<ChatTurn[]>([]);

  // Step-up OTP verification state
  const [otpPreview, setOtpPreview] = useState<string | null>(null);
  const [otpInput, setOtpInput] = useState<string>('');
  const [verificationLevel, setVerificationLevel] = useState<string>('UNVERIFIED');

  useEffect(() => {
    if (!tenantKey) return;
    setLoading(true);
    omnichannelApi
      .getPublicConfig(tenantKey)
      .then((res) => {
        setConfig(res.data);
        const firstWelcome = res.data.enabledChannels[0]?.welcomeMessage;
        if (firstWelcome) {
          setTurns([{ id: 'welcome', sender: 'AI', channel: 'WEB_TEXT_CHAT', text: firstWelcome }]);
        }
      })
      .catch((err) => setError(err instanceof Error ? err.message : 'Unable to load support channels.'))
      .finally(() => setLoading(false));
  }, [tenantKey]);

  const sendMessage = async (textToSend: string) => {
    if (!textToSend.trim() || !tenantKey || channelMode === 'TICKETS') return;
    setSending(true);
    setError(null);
    setTurns((prev) => [
      ...prev,
      { id: `c_${Date.now()}`, sender: 'CUSTOMER', channel: channelMode, text: textToSend.trim() },
    ]);
    setInputText('');

    try {
      const res = await omnichannelApi.sendChannelMessage(tenantKey, channelMode, {
        conversationId,
        senderHandle,
        senderName,
        message: textToSend.trim(),
        subject: channelMode === 'EMAIL' ? emailSubject.trim() || 'Support Inquiry via Email' : undefined,
      });
      const reply: OmnichannelReplyResponseDto = res.data;
      setConversationId(reply.conversationId);
      setVerificationLevel(reply.verificationLevel);
      if (reply.ticketNumber) {
        setTrackedTicketNumber(reply.ticketNumber);
      }
      if (reply.trackingToken) {
        setTrackedTicketToken(reply.trackingToken);
      }
      if (reply.ownershipState) {
        setOwnershipState(reply.ownershipState);
      }
      if (reply.activeAgentName !== undefined) {
        setActiveAgentName(reply.activeAgentName ?? null);
      }
      if (typeof reply.estimatedWaitMinutes === 'number') {
        setEstimatedWaitMinutes(reply.estimatedWaitMinutes);
      }
      if (reply.replyText && reply.replyText.trim().length > 0) {
        setTurns((prev) => [
          ...prev,
          {
            id: `a_${Date.now()}`,
            sender: 'AI',
            channel: reply.channelType,
            text: reply.replyText,
            state: reply.conversationState,
            ticketNumber: reply.ticketNumber,
          },
        ]);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to process support message.');
    } finally {
      setSending(false);
    }
  };

  useEffect(() => {
    if (!tenantKey || !conversationId || !senderHandle || channelMode === 'WEB_VOICE_CHAT' || channelMode === 'TICKETS') {
      return;
    }
    const timer = window.setInterval(async () => {
      try {
        const res = await omnichannelApi.pollConversationMessages(tenantKey, conversationId, senderHandle);
        const poll = res.data;
        setOwnershipState(poll.ownershipState || 'AI_ACTIVE');
        setActiveAgentName(poll.activeAgentName || null);
        setEstimatedWaitMinutes(poll.estimatedWaitMinutes || 0);
        if (poll.messages && poll.messages.length > 0) {
          setTurns(
            poll.messages.map((m) => ({
              id: m.id,
              sender:
                m.senderType === 'CUSTOMER' || m.senderType === 'AGENT' || m.senderType === 'SYSTEM'
                  ? m.senderType
                  : 'AI',
              senderName: m.senderName,
              channel: channelMode,
              text: m.content,
            }))
          );
        }
      } catch {
        // ignore transient poll failures
      }
    }, 2500);
    return () => window.clearInterval(timer);
  }, [tenantKey, conversationId, senderHandle, channelMode]);

  const handleRequestHumanClick = async () => {
    if (!tenantKey || !conversationId || !senderHandle) return;
    setSending(true);
    try {
      const res = await omnichannelApi.requestHuman(tenantKey, conversationId, senderHandle);
      setOwnershipState(res.data.ownershipState);
      setActiveAgentName(res.data.activeAgentName);
      setEstimatedWaitMinutes(res.data.estimatedWaitMinutes || 0);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Unable to request human specialist.');
    } finally {
      setSending(false);
    }
  };

  const handleRequestOtp = async () => {
    setError(null);
    try {
      const res = await omnichannelApi.requestOtp(tenantKey, channelMode, senderHandle);
      setOtpPreview(res.data.sandboxPreviewOtp ?? null);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'OTP request failed.');
    }
  };

  const handleConfirmOtp = async () => {
    setError(null);
    try {
      const res = await omnichannelApi.confirmOtp(tenantKey, channelMode, senderHandle, otpInput);
      setVerificationLevel(res.data.verificationLevel);
      setOtpPreview(null);
      setOtpInput('');
      setTurns((prev) => [
        ...prev,
        {
          id: `v_${Date.now()}`,
          sender: 'AI',
          channel: channelMode,
          text: 'Identity verified via OTP! You can now proceed with your order cancellation, refund, or account request.',
        },
      ]);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'OTP verification failed.');
    }
  };

  if (loading) {
    return (
      <div className="flex min-h-[75vh] items-center justify-center bg-[#FAF9F6] text-xs text-slate-600">
        <Loader2 className="mr-2 h-4 w-4 animate-spin" />
        Loading Support Center...
      </div>
    );
  }

  if (!config) {
    return (
      <div className="mx-auto max-w-md px-4 py-20 text-center text-xs text-red-700">
        {error || 'Organization support hub not found.'}
      </div>
    );
  }

  const voiceChannelCfg = config.enabledChannels.find((c) => c.channelType === 'WEB_VOICE_CHAT');
  const rawWelcome = voiceChannelCfg?.welcomeMessage || '';
  const voiceWelcome =
    rawWelcome && !rawWelcome.toLowerCase().includes('tap the microphone')
      ? rawWelcome
      : `Hello! Welcome to ${config.organizationName} Support. How can I help you today?`;

  const channelButtons: { id: ActiveChannelMode; label: string; icon: React.ComponentType<{ className?: string }> }[] = [
    { id: 'WEB_VOICE_CHAT', label: 'Voice Assistant', icon: Mic },
    { id: 'WEB_TEXT_CHAT', label: 'Text Chat', icon: MessageSquare },
    { id: 'WHATSAPP', label: 'WhatsApp', icon: Smartphone },
    { id: 'EMAIL', label: 'Email', icon: Mail },
    { id: 'TELEPHONE_CALL', label: 'Phone Simulator', icon: PhoneCall },
    { id: 'TICKETS', label: 'My Tickets & Follow-Up', icon: Ticket },
  ];

  return (
    <div className="mx-auto max-w-3xl px-4 py-8 sm:px-6">
      <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
        {/* Clean Editorial Header */}
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-stone-200 pb-4">
          <div>
            <p className="text-[11px] font-bold uppercase tracking-wider text-emerald-700">
              {config.industryType} AI Customer Support
            </p>
            <h1 className="font-['Plus_Jakarta_Sans'] text-xl font-bold text-slate-900">
              {config.organizationName}
            </h1>
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => setShowProfileEdit((v) => !v)}
              className="inline-flex items-center gap-1.5 rounded-full border border-stone-200 bg-[#FAF9F6] px-3 py-1 text-xs font-semibold text-slate-700 hover:bg-stone-100"
            >
              <User className="h-3.5 w-3.5 text-slate-500" />
              <span>{senderName}</span>
            </button>
            <span
              className={`inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-[11px] font-bold ${
                verificationLevel === 'UNVERIFIED'
                  ? 'bg-stone-100 text-slate-600'
                  : 'bg-emerald-100 text-emerald-900'
              }`}
            >
              <ShieldCheck className="h-3.5 w-3.5" />
              <span>{verificationLevel === 'UNVERIFIED' ? 'Guest' : 'Verified'}</span>
            </span>
          </div>
        </div>

        {/* Optional Collapsible Caller Identity Editor */}
        {showProfileEdit && (
          <div className="mt-4 grid grid-cols-1 gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-3.5 sm:grid-cols-3">
            <input
              value={senderName}
              onChange={(e) => setSenderName(e.target.value)}
              placeholder="Your Name"
              className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
            />
            <input
              value={senderHandle}
              onChange={(e) => setSenderHandle(e.target.value)}
              placeholder="Phone / Email"
              className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 font-mono text-xs"
            />
            {verificationLevel === 'UNVERIFIED' ? (
              <button
                type="button"
                onClick={handleRequestOtp}
                className="rounded-lg border border-slate-900 bg-white px-3 py-1.5 text-xs font-semibold text-slate-900 hover:bg-stone-50"
              >
                Verify Identity via OTP
              </button>
            ) : (
              <span className="inline-flex items-center gap-1 text-xs font-bold text-emerald-800">
                <CheckCircle2 className="h-4 w-4" /> Verified Customer
              </span>
            )}
          </div>
        )}

        {/* Mode Switcher */}
        <div className="mt-4 flex flex-wrap gap-1.5">
          {channelButtons.map((btn) => {
            const Icon = btn.icon;
            const active = channelMode === btn.id;
            return (
              <button
                key={btn.id}
                type="button"
                onClick={() => {
                  setChannelMode(btn.id);
                  if (btn.id === 'EMAIL' && !senderHandle.includes('@')) {
                    setSenderHandle('customer@example.com');
                  }
                }}
                className={`inline-flex items-center gap-1.5 rounded-xl px-3.5 py-2 text-xs font-semibold transition ${
                  active
                    ? 'bg-slate-900 text-white shadow-xs'
                    : 'border border-stone-200 bg-[#FAF9F6] text-slate-700 hover:bg-stone-100'
                }`}
              >
                <Icon className="h-3.5 w-3.5" />
                <span>{btn.label}</span>
              </button>
            );
          })}
        </div>

        {/* Mode 1: Dedicated Hands-Free Real-Time Voice Assistant (kept mounted so tab switches never cut an active call) */}
        <div className={channelMode === 'WEB_VOICE_CHAT' ? 'mt-5' : 'hidden'}>
          <RealtimeVoiceCallPanel
            tenantKey={tenantKey}
            organizationName={config.organizationName}
            welcomeMessage={voiceWelcome}
            senderName={senderName}
            senderHandle={senderHandle}
            verificationLevel={verificationLevel}
            onVerificationChange={setVerificationLevel}
            onTrackTicket={(tktNum, token) => {
              setTrackedTicketNumber(tktNum);
              if (token) setTrackedTicketToken(token);
              setChannelMode('TICKETS');
            }}
          />
        </div>

        {channelMode === 'TICKETS' ? (
          <CustomerTicketTrackerPanel
            tenantKey={tenantKey}
            senderHandle={senderHandle}
            initialTicketNumber={trackedTicketNumber}
            initialTrackToken={trackedTicketToken}
          />
        ) : channelMode !== 'WEB_VOICE_CHAT' ? (
          /* Mode 2: Clean Text / WhatsApp / Email / Phone Simulator Chat */
          <div className="mt-5">
            {channelMode === 'EMAIL' && (
              <div className="mb-3 grid grid-cols-1 gap-2.5 rounded-xl border border-stone-200 bg-[#FAF9F6] p-3 text-xs sm:grid-cols-2">
                <div>
                  <label className="text-[10px] font-bold uppercase tracking-wide text-slate-500">
                    Your Email Address
                  </label>
                  <input
                    type="email"
                    value={senderHandle}
                    onChange={(e) => setSenderHandle(e.target.value)}
                    placeholder="you@gmail.com"
                    className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 font-mono text-xs text-slate-900"
                  />
                </div>
                <div>
                  <label className="text-[10px] font-bold uppercase tracking-wide text-slate-500">
                    Email Subject
                  </label>
                  <input
                    value={emailSubject}
                    onChange={(e) => setEmailSubject(e.target.value)}
                    placeholder="Order issue / Refund inquiry"
                    className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
                  />
                </div>
              </div>
            )}
            {otpPreview && (
              <div className="mb-3 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-xs">
                <span>
                  Sandbox OTP sent to <strong>{senderHandle}</strong>:{' '}
                  <code className="font-mono font-bold">{otpPreview}</code>
                </span>
                <div className="flex items-center gap-2">
                  <input
                    value={otpInput}
                    onChange={(e) => setOtpInput(e.target.value)}
                    placeholder="Enter 6-digit OTP"
                    className="w-32 rounded-lg border border-emerald-300 bg-white px-2.5 py-1 font-mono text-xs"
                  />
                  <button
                    type="button"
                    onClick={handleConfirmOtp}
                    className="rounded-lg bg-emerald-700 px-3 py-1 text-xs font-semibold text-white"
                  >
                    Confirm OTP
                  </button>
                </div>
              </div>
            )}

            {error && (
              <div className="mb-3 flex items-center gap-2 rounded-xl border border-red-200 bg-red-50 px-3.5 py-2.5 text-xs text-red-900">
                <AlertTriangle className="h-4 w-4 text-red-700" />
                <span>{error}</span>
              </div>
            )}

            {conversationId && (
              <div className="mb-3 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-stone-200 bg-[#FAF9F6] px-3.5 py-2 text-xs">
                <div>
                  {ownershipState === 'HUMAN_ACTIVE' ? (
                    <span className="font-bold text-emerald-800">
                      Connected with Human Specialist: {activeAgentName || 'Support Agent'} (AI paused)
                    </span>
                  ) : ownershipState === 'HUMAN_REQUESTED' ? (
                    <span className="font-bold text-amber-900">
                      Waiting for Human Specialist
                      {estimatedWaitMinutes > 0 ? ` · Est. wait ~${estimatedWaitMinutes} min` : ''} (AI paused)
                    </span>
                  ) : (
                    <span className="font-medium text-slate-600">
                      {config.organizationName} AI Assistant is active
                    </span>
                  )}
                </div>
                {ownershipState === 'AI_ACTIVE' && (
                  <button
                    type="button"
                    disabled={sending}
                    onClick={handleRequestHumanClick}
                    className="rounded-lg border border-slate-900 bg-white px-2.5 py-1 text-[11px] font-bold text-slate-900 hover:bg-stone-100"
                  >
                    Speak with Human Agent
                  </button>
                )}
              </div>
            )}

            <div className="h-80 space-y-3 overflow-y-auto rounded-2xl border border-stone-200 bg-[#FAF9F6] p-4">
              {turns.map((t) => (
                <div key={t.id} className={`flex ${t.sender === 'CUSTOMER' ? 'justify-end' : 'justify-start'}`}>
                  <div
                    className={`max-w-[82%] rounded-2xl px-4 py-2.5 text-xs leading-relaxed ${
                      t.sender === 'CUSTOMER'
                        ? 'bg-slate-900 text-white'
                        : t.sender === 'AGENT'
                        ? 'border border-emerald-300 bg-emerald-50 text-emerald-950 shadow-sm'
                        : t.sender === 'SYSTEM'
                        ? 'border border-amber-200 bg-amber-50 text-amber-900'
                        : 'border border-stone-200 bg-white text-slate-900 shadow-sm'
                    }`}
                  >
                    <p className="text-[10px] font-bold opacity-70">
                      {t.sender === 'CUSTOMER'
                        ? `You (${t.channel})`
                        : t.sender === 'AGENT'
                        ? `${t.senderName || 'Human Specialist'} · Live Agent`
                        : t.sender === 'SYSTEM'
                        ? 'Support Queue Notice'
                        : `${config.organizationName} AI`}
                      {t.ticketNumber ? ` · ${t.ticketNumber}` : ''}
                    </p>
                    <p className="mt-1">{t.text}</p>
                  </div>
                </div>
              ))}
            </div>

            <div className="mt-3 flex flex-wrap gap-1.5">
              {[
                'What is your return policy?',
                'Cancel my order #ORD-8492',
                'I need a high-value refund exception for #ORD-8492',
                'Connect me to a human support agent',
              ].map((prompt) => (
                <button
                  key={prompt}
                  type="button"
                  onClick={() => sendMessage(prompt)}
                  className="rounded-full border border-stone-200 bg-[#FAF9F6] px-3 py-1 text-[11px] font-medium text-slate-700 hover:bg-stone-100"
                >
                  {prompt}
                </button>
              ))}
            </div>

            <form
              onSubmit={(e) => {
                e.preventDefault();
                sendMessage(inputText);
              }}
              className="mt-3 flex items-center gap-2"
            >
              <input
                value={inputText}
                onChange={(e) => setInputText(e.target.value)}
                placeholder={`Type your message via ${channelMode.replace(/_/g, ' ')}...`}
                className="h-10 flex-1 rounded-xl border border-stone-300 bg-white px-3.5 text-xs focus:border-slate-900 focus:outline-none"
              />
              <button
                type="submit"
                disabled={sending}
                className="inline-flex h-10 items-center gap-1.5 rounded-xl bg-slate-900 px-4 text-xs font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
              >
                <Send className="h-3.5 w-3.5" />
                <span>Send</span>
              </button>
            </form>
          </div>
        ) : null}
      </div>
    </div>
  );
};
