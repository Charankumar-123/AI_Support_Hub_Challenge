import React, { useCallback, useEffect, useState } from 'react';
import {
  AlertCircle,
  Bell,
  Building2,
  CheckCircle2,
  Clock,
  Download,
  History,
  KeyRound,
  Loader2,
  Paperclip,
  PhoneCall,
  RefreshCw,
  RotateCcw,
  Send,
  ShieldCheck,
  Star,
  Ticket,
} from 'lucide-react';
import { customerTicketPortalApi } from '../../services/workspaceApi';
import type {
  CommunicationPreferencesItem,
  PublicTicketDetail,
  PublicTicketSummary,
} from '../../types/workspace';
import { formatUtcToLocal } from '../../utils/dateAndFormat';

interface Props {
  tenantKey: string;
  senderHandle: string;
  initialTicketNumber?: string | null;
  initialTrackToken?: string | null;
}

const TRACKER_STEPS = [
  { key: 'OPEN', label: 'Issue Logged' },
  { key: 'ASSIGNED', label: 'Specialist Assigned' },
  { key: 'IN_PROGRESS', label: 'Investigating' },
  { key: 'WAITING_FOR_CUSTOMER', label: 'Action Needed' },
  { key: 'RESOLVED', label: 'Resolved' },
  { key: 'CLOSED', label: 'Closed' },
];

function stepIndex(status: string): number {
  const normalized = status === 'NEW' ? 'OPEN' : status;
  const idx = TRACKER_STEPS.findIndex((s) => s.key === normalized);
  return idx >= 0 ? idx : 0;
}

function badgeClass(status: string): string {
  switch (status) {
    case 'WAITING_FOR_CUSTOMER':
      return 'border-amber-300 bg-amber-50 text-amber-950';
    case 'RESOLVED':
      return 'border-emerald-300 bg-emerald-50 text-emerald-900';
    case 'CLOSED':
      return 'border-stone-300 bg-stone-100 text-slate-700';
    case 'IN_PROGRESS':
      return 'border-indigo-200 bg-indigo-50 text-indigo-900';
    default:
      return 'border-stone-200 bg-[#FAF9F6] text-slate-800';
  }
}

export const CustomerTicketTrackerPanel: React.FC<Props> = ({
  tenantKey,
  senderHandle,
  initialTicketNumber,
  initialTrackToken,
}) => {
  const [trackToken, setTrackToken] = useState<string>(initialTrackToken || '');
  const [lookupTicket, setLookupTicket] = useState<string>(initialTicketNumber || '');
  const [lookupHandle, setLookupHandle] = useState<string>(senderHandle || '');
  const [otpRequested, setOtpRequested] = useState(false);
  const [otpSandboxPreview, setOtpSandboxPreview] = useState<string | null>(null);
  const [otpCode, setOtpCode] = useState('');

  const [tickets, setTickets] = useState<PublicTicketSummary[]>([]);
  const [selectedNumber, setSelectedNumber] = useState<string | null>(initialTicketNumber || null);
  const [detail, setDetail] = useState<PublicTicketDetail | null>(null);
  const [loadingList, setLoadingList] = useState(false);
  const [loadingDetail, setLoadingDetail] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const [replyText, setReplyText] = useState('');
  const [busy, setBusy] = useState(false);
  const [callbackPhone, setCallbackPhone] = useState(senderHandle);
  const [callbackWindow, setCallbackWindow] = useState('ASAP');
  const [callbackNotes, setCallbackNotes] = useState('');
  const [showCallbackForm, setShowCallbackForm] = useState(false);
  const [showPrefs, setShowPrefs] = useState(false);
  const [csatRating, setCsatRating] = useState(5);
  const [csatFeedback, setCsatFeedback] = useState('');

  useEffect(() => {
    if (initialTrackToken) {
      setTrackToken(initialTrackToken);
    }
  }, [initialTrackToken]);

  useEffect(() => {
    if (initialTicketNumber) {
      setLookupTicket(initialTicketNumber);
      setSelectedNumber(initialTicketNumber);
    }
  }, [initialTicketNumber]);

  const loadList = useCallback(async () => {
    if (!tenantKey || !trackToken) return;
    setLoadingList(true);
    try {
      const res = await customerTicketPortalApi.listMyTickets(tenantKey, trackToken, 0, 20);
      const list = res.data.content || [];
      setTickets(list);
      setError(null);
      setSelectedNumber((prev) => {
        if (initialTicketNumber && list.some((t) => t.ticketNumber === initialTicketNumber)) {
          return initialTicketNumber;
        }
        if (prev && list.some((t) => t.ticketNumber === prev)) {
          return prev;
        }
        return list[0]?.ticketNumber || prev;
      });
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Tracking token expired or invalid. Verify via OTP below.');
    } finally {
      setLoadingList(false);
    }
  }, [tenantKey, trackToken, initialTicketNumber]);

  const loadDetail = useCallback(
    async (ticketNum: string) => {
      if (!tenantKey || !trackToken || !ticketNum) return;
      setLoadingDetail(true);
      try {
        const res = await customerTicketPortalApi.getMyTicket(tenantKey, ticketNum, trackToken);
        setDetail(res.data);
        setError(null);
      } catch (e) {
        setError(e instanceof Error ? e.message : 'Unable to load ticket timeline.');
      } finally {
        setLoadingDetail(false);
      }
    },
    [tenantKey, trackToken]
  );

  useEffect(() => {
    if (trackToken) {
      loadList();
    }
  }, [trackToken, loadList]);

  useEffect(() => {
    if (selectedNumber && trackToken) {
      loadDetail(selectedNumber);
      const timer = window.setInterval(() => loadDetail(selectedNumber), 6000);
      return () => window.clearInterval(timer);
    }
  }, [selectedNumber, trackToken, loadDetail]);

  const handleRequestOtp = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!lookupTicket.trim() || !lookupHandle.trim()) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      const res = await customerTicketPortalApi.requestTrackOtp(
        tenantKey,
        lookupTicket.trim(),
        lookupHandle.trim()
      );
      setOtpRequested(true);
      setOtpSandboxPreview(res.data.sandboxPreviewOtp ?? null);
      setNotice(`6-digit OTP issued for ${res.data.ticketNumber}.`);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Unable to locate ticket for this contact.');
    } finally {
      setBusy(false);
    }
  };

  const handleVerifyOtp = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!otpCode.trim()) return;
    setBusy(true);
    setError(null);
    try {
      const res = await customerTicketPortalApi.verifyTrackOtp(
        tenantKey,
        lookupTicket.trim(),
        lookupHandle.trim(),
        otpCode.trim()
      );
      setTrackToken(res.data.trackingToken);
      setDetail(res.data.ticket);
      setSelectedNumber(res.data.ticket.ticketNumber);
      setOtpRequested(false);
      setOtpCode('');
      setNotice('Identity verified. Expiring secure tracking session unlocked.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Invalid or expired OTP.');
    } finally {
      setBusy(false);
    }
  };

  const handleSendReply = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!detail || !trackToken || !replyText.trim()) return;
    setBusy(true);
    setNotice(null);
    try {
      const res = await customerTicketPortalApi.replyToTicket(
        tenantKey,
        detail.ticketNumber,
        trackToken,
        replyText.trim()
      );
      setDetail(res.data);
      setReplyText('');
      setNotice('Reply sent — specialist notified.');
      await loadList();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Failed to send reply.');
    } finally {
      setBusy(false);
    }
  };

  const handleFileUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file || !detail || !trackToken) return;
    setBusy(true);
    setNotice(null);
    const reader = new FileReader();
    reader.onload = async () => {
      try {
        await customerTicketPortalApi.uploadAttachment(
          tenantKey,
          detail.ticketNumber,
          trackToken,
          {
            fileName: file.name,
            contentType: file.type || 'application/octet-stream',
            dataBase64: String(reader.result || ''),
          }
        );
        await loadDetail(detail.ticketNumber);
        setNotice(`Uploaded ${file.name} to ${detail.ticketNumber}.`);
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Attachment upload failed.');
      } finally {
        setBusy(false);
      }
    };
    reader.readAsDataURL(file);
  };

  const handleCallbackSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!detail || !trackToken) return;
    setBusy(true);
    setNotice(null);
    try {
      const res = await customerTicketPortalApi.requestCallback(
        tenantKey,
        detail.ticketNumber,
        trackToken,
        {
          callbackPhone: callbackPhone.trim() || lookupHandle.trim() || senderHandle.trim(),
          preferredWindow: callbackWindow,
          notes: callbackNotes.trim() || undefined,
        }
      );
      setDetail(res.data);
      setCallbackNotes('');
      setShowCallbackForm(false);
      setNotice('Callback request sent to your support specialist.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Callback request failed.');
    } finally {
      setBusy(false);
    }
  };

  const handleResolutionFeedback = async (confirmedResolved: boolean) => {
    if (!detail || !trackToken) return;
    setBusy(true);
    setNotice(null);
    try {
      const res = await customerTicketPortalApi.submitResolutionFeedback(
        tenantKey,
        detail.ticketNumber,
        trackToken,
        {
          confirmedResolved,
          csatRating: confirmedResolved ? csatRating : undefined,
          feedback: csatFeedback.trim() || undefined,
        }
      );
      setDetail(res.data);
      setCsatFeedback('');
      setNotice(
        confirmedResolved
          ? 'Thank you for your feedback! Ticket closed.'
          : 'Ticket reopened and assigned specialist notified.'
      );
      await loadList();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Unable to submit feedback.');
    } finally {
      setBusy(false);
    }
  };

  const handleToggleConsent = async (patch: Partial<CommunicationPreferencesItem>) => {
    if (!detail || !trackToken) return;
    setBusy(true);
    try {
      const res = await customerTicketPortalApi.updatePreferences(
        tenantKey,
        detail.ticketNumber,
        trackToken,
        patch
      );
      setDetail((prev) => (prev ? { ...prev, preferences: res.data } : prev));
      setNotice('Communication preferences saved.');
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Unable to save preferences.');
    } finally {
      setBusy(false);
    }
  };

  const activeIdx = detail ? stepIndex(detail.status) : 0;

  return (
    <div className="mt-5 space-y-4">
      {/* Secure OTP / Expiring Token Lookup Bar */}
      <div className="rounded-2xl border border-stone-200 bg-[#FAF9F6] p-4 text-xs">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2 font-bold text-slate-900">
            <ShieldCheck className="h-4 w-4 text-emerald-700" />
            <span>
              {trackToken
                ? 'Verified Expiring Ticket Session Active'
                : 'Track Ticket Securely (Ticket Number + OTP Verification)'}
            </span>
          </div>
          {trackToken && (
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => {
                  loadList();
                  if (selectedNumber) loadDetail(selectedNumber);
                }}
                className="inline-flex items-center gap-1 rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
              >
                <RefreshCw className={`h-3 w-3 ${loadingList ? 'animate-spin' : ''}`} />
                <span>Refresh</span>
              </button>
              <button
                type="button"
                onClick={() => {
                  setTrackToken('');
                  setDetail(null);
                  setTickets([]);
                }}
                className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-600"
              >
                Lookup Different Ticket
              </button>
            </div>
          )}
        </div>

        {!trackToken && (
          <div className="mt-3 space-y-3">
            <form onSubmit={handleRequestOtp} className="grid grid-cols-1 gap-2 sm:grid-cols-3">
              <input
                required
                value={lookupTicket}
                onChange={(e) => setLookupTicket(e.target.value)}
                placeholder="Ticket Number (e.g. TKT-10042)"
                className="rounded-lg border border-stone-300 bg-white px-3 py-2 font-mono text-xs"
              />
              <input
                required
                value={lookupHandle}
                onChange={(e) => setLookupHandle(e.target.value)}
                placeholder="Phone or Email (+91... / user@example.com)"
                className="rounded-lg border border-stone-300 bg-white px-3 py-2 font-mono text-xs"
              />
              <button
                type="submit"
                disabled={busy}
                className="inline-flex items-center justify-center gap-1.5 rounded-lg bg-slate-900 px-3 py-2 text-xs font-bold text-white hover:bg-slate-800"
              >
                <KeyRound className="h-3.5 w-3.5" />
                <span>{busy ? 'Sending...' : 'Send Verification OTP'}</span>
              </button>
            </form>

            {otpRequested && (
              <form
                onSubmit={handleVerifyOtp}
                className="flex flex-wrap items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 p-3"
              >
                <span className="text-xs font-semibold text-emerald-950">
                  Enter 6-digit OTP
                  {otpSandboxPreview && (
                    <>
                      {' '}
                      (Sandbox: <code className="font-mono font-bold">{otpSandboxPreview}</code>)
                    </>
                  )}
                </span>
                <input
                  required
                  value={otpCode}
                  onChange={(e) => setOtpCode(e.target.value)}
                  placeholder="6-digit OTP"
                  className="w-32 rounded-lg border border-emerald-300 bg-white px-2.5 py-1.5 font-mono text-xs"
                />
                <button
                  type="submit"
                  disabled={busy}
                  className="rounded-lg bg-emerald-700 px-3.5 py-1.5 text-xs font-bold text-white hover:bg-emerald-800"
                >
                  Verify &amp; Unlock Ticket
                </button>
              </form>
            )}
          </div>
        )}
      </div>

      {error && (
        <div className="flex items-center gap-2 rounded-xl border border-red-200 bg-red-50 px-3.5 py-2.5 text-xs text-red-900">
          <AlertCircle className="h-4 w-4 shrink-0 text-red-700" />
          <span>{error}</span>
        </div>
      )}

      {notice && (
        <div className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-3.5 py-2.5 text-xs text-emerald-900">
          <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-700" />
          <span>{notice}</span>
        </div>
      )}

      {trackToken && (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-12">
          {/* Left Ticket Selector */}
          <div className="space-y-2 md:col-span-4">
            {tickets.map((t) => (
              <button
                key={t.id}
                type="button"
                onClick={() => setSelectedNumber(t.ticketNumber)}
                className={`w-full rounded-xl border p-3 text-left transition ${
                  selectedNumber === t.ticketNumber
                    ? 'border-slate-900 bg-white shadow-sm'
                    : 'border-stone-200 bg-[#FAF9F6] hover:bg-white'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="font-mono text-[11px] font-bold text-emerald-800">{t.ticketNumber}</span>
                  {t.unreadUpdates > 0 && (
                    <span className="rounded-full bg-amber-500 px-2 py-0.5 text-[10px] font-bold text-white">
                      {t.unreadUpdates} new
                    </span>
                  )}
                </div>
                <p className="mt-1 line-clamp-2 text-xs font-semibold text-slate-900">{t.subject}</p>
                <div className="mt-2 flex flex-wrap items-center justify-between gap-1 text-[10px]">
                  <span className={`rounded-full border px-2 py-0.5 font-bold ${badgeClass(t.status)}`}>
                    {t.status === 'WAITING_FOR_CUSTOMER' ? 'ACTION NEEDED' : t.status}
                  </span>
                  <span className="text-slate-500">{t.categoryName}</span>
                </div>
              </button>
            ))}
          </div>

          {/* Right Flipkart-style Ticket Timeline & Resolution Actions */}
          <div className="md:col-span-8">
            {loadingDetail && !detail ? (
              <div className="flex items-center justify-center gap-2 rounded-2xl border border-stone-200 bg-white py-16 text-xs text-slate-500">
                <Loader2 className="h-4 w-4 animate-spin" />
                <span>Loading ticket timeline...</span>
              </div>
            ) : detail ? (
              <div className="space-y-4 rounded-2xl border border-stone-200 bg-white p-4 shadow-sm">
                <div className="flex flex-wrap items-start justify-between gap-2 border-b border-stone-100 pb-3">
                  <div>
                    <div className="flex flex-wrap items-center gap-2">
                      <Ticket className="h-4 w-4 text-emerald-700" />
                      <span className="font-mono text-xs font-bold text-slate-900">{detail.ticketNumber}</span>
                      <span className={`rounded-full border px-2 py-0.5 text-[10px] font-bold ${badgeClass(detail.status)}`}>
                        {detail.status === 'WAITING_FOR_CUSTOMER' ? 'AWAITING YOUR INPUT' : detail.status}
                      </span>
                    </div>
                    <h4 className="mt-1 text-sm font-bold text-slate-900">{detail.subject}</h4>
                    <div className="mt-1 flex flex-wrap items-center gap-2 text-[11px] text-slate-500">
                      <span className="inline-flex items-center gap-1">
                        <Building2 className="h-3 w-3" />
                        Dept: <strong className="text-slate-800">{detail.departmentName || 'Support'}</strong>
                      </span>
                      <span>·</span>
                      <span>
                        Specialist: <strong className="text-slate-800">{detail.assignedAgentName || 'Assigning specialist...'}</strong>
                      </span>
                      {detail.slaDueAtUtc && (
                        <>
                          <span>·</span>
                          <span className="inline-flex items-center gap-1">
                            <Clock className="h-3 w-3" />
                            Target: {formatUtcToLocal(detail.slaDueAtUtc)}
                          </span>
                        </>
                      )}
                    </div>
                  </div>

                  <div className="flex flex-wrap gap-1.5">
                    {detail.status !== 'CLOSED' && (
                      <button
                        type="button"
                        onClick={() => setShowCallbackForm((v) => !v)}
                        className="inline-flex items-center gap-1.5 rounded-lg border border-stone-300 bg-[#FAF9F6] px-2.5 py-1.5 text-[11px] font-bold text-slate-800 hover:bg-stone-100"
                      >
                        <PhoneCall className="h-3.5 w-3.5 text-emerald-700" />
                        <span>Callback</span>
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => setShowPrefs((v) => !v)}
                      className="rounded-lg border border-stone-300 bg-[#FAF9F6] px-2.5 py-1.5 text-[11px] font-semibold text-slate-700 hover:bg-stone-100"
                    >
                      Notification Consent
                    </button>
                  </div>
                </div>

                {/* Communication Consent Preferences Drawer */}
                {showPrefs && detail.preferences && (
                  <div className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-3 text-xs">
                    <p className="font-bold text-slate-900">Your Omnichannel Notification Consent</p>
                    <div className="mt-2 flex flex-wrap gap-3">
                      {([
                        ['emailOptIn', 'Email Updates'],
                        ['whatsappOptIn', 'WhatsApp Updates'],
                        ['smsOptIn', 'SMS Alerts'],
                        ['voiceCallbackOptIn', 'Phone Callbacks'],
                      ] as const).map(([key, label]) => (
                        <label key={key} className="inline-flex items-center gap-1.5 font-semibold text-slate-700">
                          <input
                            type="checkbox"
                            disabled={busy}
                            checked={Boolean(detail.preferences?.[key])}
                            onChange={(e) => handleToggleConsent({ [key]: e.target.checked })}
                            className="accent-slate-900"
                          />
                          <span>{label}</span>
                        </label>
                      ))}
                    </div>
                  </div>
                )}

                {/* Progress Stepper */}
                <div className="grid grid-cols-3 gap-1.5 sm:grid-cols-6">
                  {TRACKER_STEPS.map((st, idx) => {
                    const done = idx <= activeIdx;
                    return (
                      <div
                        key={st.key}
                        className={`rounded-lg border px-2 py-1.5 text-center text-[10px] font-bold ${
                          done
                            ? 'border-emerald-300 bg-emerald-50 text-emerald-900'
                            : 'border-stone-200 bg-[#FAF9F6] text-slate-400'
                        }`}
                      >
                        {st.label}
                      </div>
                    );
                  })}
                </div>

                {detail.status === 'WAITING_FOR_CUSTOMER' && (
                  <div className="rounded-xl border border-amber-300 bg-amber-50 px-3.5 py-2.5 text-xs text-amber-950">
                    <strong>Action Needed:</strong> Our support specialist requested additional details below. Reply or upload proof here so we can resolve your query.
                  </div>
                )}

                {showCallbackForm && (
                  <form onSubmit={handleCallbackSubmit} className="space-y-2.5 rounded-xl border border-stone-300 bg-[#FAF9F6] p-3">
                    <p className="text-xs font-bold text-slate-900">Schedule Phone Callback</p>
                    <div className="grid grid-cols-1 gap-2 sm:grid-cols-2">
                      <input
                        required
                        value={callbackPhone}
                        onChange={(e) => setCallbackPhone(e.target.value)}
                        placeholder="Phone number"
                        className="rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs"
                      />
                      <select
                        value={callbackWindow}
                        onChange={(e) => setCallbackWindow(e.target.value)}
                        className="rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs font-semibold"
                      >
                        <option value="ASAP">ASAP (Next Available)</option>
                        <option value="MORNING_09_12">Morning (9 AM – 12 PM)</option>
                        <option value="AFTERNOON_12_17">Afternoon (12 PM – 5 PM)</option>
                        <option value="EVENING_17_21">Evening (5 PM – 9 PM)</option>
                      </select>
                    </div>
                    <input
                      value={callbackNotes}
                      onChange={(e) => setCallbackNotes(e.target.value)}
                      placeholder="Optional note for caller..."
                      className="w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs"
                    />
                    <div className="flex justify-end gap-2">
                      <button type="button" onClick={() => setShowCallbackForm(false)} className="text-xs font-semibold text-slate-500">
                        Cancel
                      </button>
                      <button type="submit" disabled={busy} className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-bold text-white">
                        Confirm Callback
                      </button>
                    </div>
                  </form>
                )}

                {(detail.status === 'RESOLVED' || detail.status === 'CLOSED') && (
                  <div className="space-y-2.5 rounded-xl border border-emerald-300 bg-emerald-50/70 p-3.5 text-xs">
                    <p className="font-bold text-emerald-950">
                      {detail.status === 'CLOSED'
                        ? `Ticket Closed${detail.csatRating ? ` · Rated ${detail.csatRating}/5` : ''}`
                        : 'Issue marked Resolved — was your issue fixed satisfactorily?'}
                    </p>
                    {detail.status === 'RESOLVED' && (
                      <div className="flex items-center gap-1.5">
                        <span className="text-[11px] font-semibold text-slate-700">Rating:</span>
                        {[1, 2, 3, 4, 5].map((star) => (
                          <button
                            key={star}
                            type="button"
                            onClick={() => setCsatRating(star)}
                            className={`rounded p-1 ${star <= csatRating ? 'text-amber-500' : 'text-stone-300'}`}
                          >
                            <Star className="h-4 w-4 fill-current" />
                          </button>
                        ))}
                      </div>
                    )}
                    <input
                      value={csatFeedback}
                      onChange={(e) => setCsatFeedback(e.target.value)}
                      placeholder={
                        detail.status === 'CLOSED'
                          ? 'Describe why you need to reopen this ticket...'
                          : 'Optional feedback or reason if reopening...'
                      }
                      className="w-full rounded-lg border border-emerald-200 bg-white px-3 py-1.5 text-xs"
                    />
                    <div className="flex flex-wrap gap-2">
                      {detail.status === 'RESOLVED' && (
                        <button
                          type="button"
                          disabled={busy}
                          onClick={() => handleResolutionFeedback(true)}
                          className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-700 px-3 py-1.5 text-xs font-bold text-white hover:bg-emerald-800"
                        >
                          <CheckCircle2 className="h-3.5 w-3.5" />
                          <span>Confirm Resolved &amp; Close</span>
                        </button>
                      )}
                      <button
                        type="button"
                        disabled={busy}
                        onClick={() => handleResolutionFeedback(false)}
                        className="inline-flex items-center gap-1.5 rounded-lg border border-amber-400 bg-white px-3 py-1.5 text-xs font-bold text-amber-900 hover:bg-amber-50"
                      >
                        <RotateCcw className="h-3.5 w-3.5" />
                        <span>{detail.status === 'CLOSED' ? 'Request Reopen' : 'Still Unresolved — Reopen'}</span>
                      </button>
                    </div>
                  </div>
                )}

                {/* Unified Post-Call & Ticket Conversation Timeline */}
                <div className="max-h-64 space-y-2 overflow-y-auto rounded-xl border border-stone-200 bg-[#FAF9F6] p-3">
                  {detail.timeline.length === 0 ? (
                    <p className="text-xs text-slate-500">No messages recorded yet.</p>
                  ) : (
                    detail.timeline.map((m) => (
                      <div key={m.id} className={`flex ${m.senderType === 'CUSTOMER' ? 'justify-end' : 'justify-start'}`}>
                        <div
                          className={`max-w-[85%] rounded-xl px-3 py-2 text-xs ${
                            m.senderType === 'CUSTOMER'
                              ? 'bg-slate-900 text-white'
                              : m.senderType === 'AGENT'
                              ? 'border border-emerald-300 bg-emerald-50 text-emerald-950'
                              : 'border border-stone-200 bg-white text-slate-800'
                          }`}
                        >
                          <p className="text-[10px] font-bold opacity-75">
                            {m.senderName || m.senderType} · {formatUtcToLocal(m.createdAtUtc)}
                          </p>
                          <p className="mt-0.5">{m.content}</p>
                        </div>
                      </div>
                    ))
                  )}
                </div>

                {/* Attachments */}
                {detail.attachments.length > 0 && (
                  <div className="flex flex-wrap gap-2">
                    {detail.attachments.map((att) => (
                      <a
                        key={att.id}
                        href={customerTicketPortalApi.attachmentDownloadUrl(
                          tenantKey,
                          detail.ticketNumber,
                          att.id,
                          trackToken
                        )}
                        className="inline-flex items-center gap-1.5 rounded-lg border border-stone-200 bg-[#FAF9F6] px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-100"
                      >
                        <Download className="h-3 w-3" />
                        <span>{att.fileName}</span>
                      </a>
                    ))}
                  </div>
                )}

                {/* Reply + Proof Upload Box */}
                {detail.status !== 'CLOSED' && (
                  <form onSubmit={handleSendReply} className="space-y-2 border-t border-stone-100 pt-3">
                    <textarea
                      rows={2}
                      required
                      value={replyText}
                      onChange={(e) => setReplyText(e.target.value)}
                      placeholder="Reply with missing details (order ID, UTR, address, or question for specialist)..."
                      className="w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-xs focus:border-slate-900 focus:outline-none"
                    />
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <label className="inline-flex cursor-pointer items-center gap-1.5 rounded-lg border border-stone-300 bg-[#FAF9F6] px-3 py-1.5 text-xs font-semibold text-slate-800 hover:bg-stone-100">
                        <Paperclip className="h-3.5 w-3.5" />
                        <span>Attach Screenshot / Receipt (≤2MB)</span>
                        <input type="file" onChange={handleFileUpload} className="hidden" />
                      </label>
                      <button
                        type="submit"
                        disabled={busy}
                        className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-4 py-1.5 text-xs font-bold text-white hover:bg-slate-800"
                      >
                        <Send className="h-3.5 w-3.5" />
                        <span>Send Follow-Up</span>
                      </button>
                    </div>
                  </form>
                )}

                {/* Previous Updates (Status History) & Cross-Channel History */}
                {((detail.statusHistory && detail.statusHistory.length > 0) ||
                  (detail.crossChannelHistory && detail.crossChannelHistory.length > 0)) && (
                  <div className="grid grid-cols-1 gap-3 border-t border-stone-100 pt-3 text-[11px] sm:grid-cols-2">
                    {detail.statusHistory && detail.statusHistory.length > 0 && (
                      <div>
                        <p className="mb-1 inline-flex items-center gap-1 font-bold uppercase text-slate-600">
                          <History className="h-3 w-3" /> Status Updates ({detail.statusHistory.length})
                        </p>
                        <div className="space-y-1">
                          {detail.statusHistory.map((sh) => (
                            <div key={sh.id} className="rounded bg-[#FAF9F6] px-2.5 py-1 text-slate-700">
                              <strong className="font-mono text-[10px]">{sh.fromStatus || 'NEW'} → {sh.toStatus}</strong>
                              {sh.reason && <span className="ml-1 text-slate-500">({sh.reason})</span>}
                            </div>
                          ))}
                        </div>
                      </div>
                    )}
                    {detail.crossChannelHistory && detail.crossChannelHistory.length > 0 && (
                      <div>
                        <p className="mb-1 inline-flex items-center gap-1 font-bold uppercase text-slate-600">
                          <Bell className="h-3 w-3" /> Unified Channel History ({detail.crossChannelHistory.length})
                        </p>
                        <div className="space-y-1">
                          {detail.crossChannelHistory.slice(0, 4).map((ch) => (
                            <div key={ch.conversationId} className="flex items-center justify-between rounded bg-[#FAF9F6] px-2.5 py-1 text-slate-700">
                              <span className="font-mono text-[10px] font-bold">{ch.channelType}</span>
                              <span>{ch.messageCount} msgs · {formatUtcToLocal(ch.updatedAtUtc)}</span>
                            </div>
                          ))}
                        </div>
                      </div>
                    )}
                  </div>
                )}
              </div>
            ) : null}
          </div>
        </div>
      )}
    </div>
  );
};
