import React, { useEffect, useState } from 'react';
import { Copy, Loader2, RefreshCw, ShieldCheck, X } from 'lucide-react';
import { platformBillingApi, platformOrgApi } from '../../services/apiClient';
import type { AdminPlanDto, OrganizationDetailDto, OrganizationUsageSummaryDto } from '../../types/api';
import { formatCredits, formatUtcToLocal } from '../../utils/dateAndFormat';

interface Props {
  organizationId: string | null;
  canManageTenantStatus: boolean;
  onClose: () => void;
  onUpdated: (updated: OrganizationDetailDto) => void;
}

export const OrganizationDetailModal: React.FC<Props> = ({
  organizationId,
  canManageTenantStatus,
  onClose,
  onUpdated,
}) => {
  const [detail, setDetail] = useState<OrganizationDetailDto | null>(null);
  const [usage, setUsage] = useState<OrganizationUsageSummaryDto | null>(null);
  const [plans, setPlans] = useState<AdminPlanDto[]>([]);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);

  const [planCode, setPlanCode] = useState('GROWTH');
  const [billingCycle, setBillingCycle] = useState<'MONTHLY' | 'ANNUAL'>('MONTHLY');
  const [maxAgentSeats, setMaxAgentSeats] = useState(25);
  const [aiLimit, setAiLimit] = useState(40000);
  const [convLimit, setConvLimit] = useState(10000);
  const [voiceLimit, setVoiceLimit] = useState(1000);
  const [whatsappLimit, setWhatsappLimit] = useState(10000);
  const [emailLimit, setEmailLimit] = useState(10000);
  const [storageLimitMb, setStorageLimitMb] = useState(10240);
  const [syncWallet, setSyncWallet] = useState(false);
  const [copiedInvite, setCopiedInvite] = useState(false);

  const loadDetail = async (id: string) => {
    setLoading(true);
    setErrorMsg(null);
    try {
      const [orgRes, usageRes, plansRes] = await Promise.all([
        platformOrgApi.getOrganizationDetail(id),
        platformOrgApi.getOrganizationUsage(id).catch(() => null),
        platformBillingApi.listPlans(),
      ]);
      const d = orgRes.data;
      setDetail(d);
      setUsage(usageRes?.data || null);
      setPlans(plansRes.data || []);
      setPlanCode(d.planCode || 'GROWTH');
      setBillingCycle((d.billingCycle as 'MONTHLY' | 'ANNUAL') || 'MONTHLY');
      setMaxAgentSeats(d.maxAgentSeats || 5);
      setAiLimit(d.aiUsageLimitCredits ?? 10000);
      setConvLimit(d.monthlyConversationLimit ?? 1000);
      setVoiceLimit(d.monthlyVoiceMinutesLimit ?? 500);
      setWhatsappLimit(d.monthlyWhatsappLimit ?? 5000);
      setEmailLimit(d.monthlyEmailLimit ?? 5000);
      setStorageLimitMb(d.storageLimitMb ?? 2048);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to load organization details');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (organizationId) {
      setStatusMessage(null);
      setCopiedInvite(false);
      loadDetail(organizationId);
    } else {
      setDetail(null);
    }
  }, [organizationId]);

  if (!organizationId) return null;

  const handleStatusChange = async (nextStatus: 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED') => {
    if (!detail) return;
    setSaving(true);
    setErrorMsg(null);
    setStatusMessage(null);
    try {
      const res = await platformOrgApi.updateStatus(detail.organizationId, nextStatus);
      setDetail(res.data);
      setStatusMessage(`Organization status changed to ${res.data.status}.`);
      onUpdated(res.data);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to update status');
    } finally {
      setSaving(false);
    }
  };

  const handleSaveSubscription = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!detail) return;
    setSaving(true);
    setErrorMsg(null);
    setStatusMessage(null);
    try {
      const res = await platformOrgApi.updateSubscription(detail.organizationId, {
        planCode,
        billingCycle,
        maxAgentSeats,
        aiMonthlyLimitCredits: aiLimit,
        monthlyConversationLimit: convLimit,
        monthlyVoiceMinutesLimit: voiceLimit,
        monthlyWhatsappLimit: whatsappLimit,
        monthlyEmailLimit: emailLimit,
        storageLimitMb,
        syncWalletToLimit: syncWallet,
      });
      setDetail(res.data);
      const usageRes = await platformOrgApi.getOrganizationUsage(detail.organizationId).catch(() => null);
      if (usageRes?.data) setUsage(usageRes.data);
      setStatusMessage('Subscription tier, max agent seats, and SaaS monthly usage limits updated.');
      onUpdated(res.data);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to update subscription');
    } finally {
      setSaving(false);
    }
  };

  const handleResendInvite = async () => {
    if (!detail) return;
    setSaving(true);
    setErrorMsg(null);
    setStatusMessage(null);
    try {
      const res = await platformOrgApi.resendInvitation(detail.organizationId);
      setDetail(res.data);
      setStatusMessage('Fresh Tenant Admin invitation token issued.');
      onUpdated(res.data);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to reissue invitation');
    } finally {
      setSaving(false);
    }
  };

  const inviteUrl =
    detail?.invitationUrl && typeof window !== 'undefined'
      ? `${window.location.origin}${detail.invitationUrl}`
      : '';

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4 backdrop-blur-xs">
      <div className="max-h-[92vh] w-full max-w-3xl overflow-y-auto rounded-2xl border border-stone-200 bg-white p-6 shadow-2xl">
        <div className="flex items-start justify-between gap-4 border-b border-stone-200 pb-4">
          <div>
            <h2 className="font-['Plus_Jakarta_Sans'] text-lg font-bold text-slate-900">
              {detail ? detail.organizationName : 'Organization Details'}
            </h2>
            {detail && (
              <p className="mt-1 font-mono text-[11px] text-slate-500">
                ID: {detail.organizationId} · Schema: {detail.tenantSchema}
              </p>
            )}
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-slate-500 hover:bg-stone-100 hover:text-slate-900"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {loading && !detail ? (
          <div className="flex items-center justify-center gap-2 py-12 text-xs text-slate-600">
            <Loader2 className="h-4 w-4 animate-spin" />
            <span>Loading organization governance profile...</span>
          </div>
        ) : detail ? (
          <div className="mt-5 space-y-5">
            {errorMsg && (
              <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-2.5 text-xs text-red-900">
                {errorMsg}
              </div>
            )}
            {statusMessage && (
              <div className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-2.5 text-xs font-medium text-emerald-900">
                {statusMessage}
              </div>
            )}

            {/* Metadata Grid */}
            <div className="grid grid-cols-2 gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4 text-xs sm:grid-cols-3">
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">Status</span>
                <p className="mt-1 font-bold text-slate-900">{detail.status}</p>
              </div>
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">Tenant Key</span>
                <p className="mt-1 font-mono font-semibold text-slate-900">{detail.tenantKey}</p>
              </div>
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">Admin Email</span>
                <p className="mt-1 truncate font-medium text-slate-900">{detail.adminEmail || '—'}</p>
              </div>
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">Subscription ID</span>
                <p className="mt-1 truncate font-mono text-[11px] text-slate-700">
                  {detail.subscriptionId || '—'}
                </p>
              </div>
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">Staff / Max Agents</span>
                <p className="mt-1 font-semibold text-slate-900">
                  {detail.activeStaffCount} / {detail.maxAgentSeats} active seats
                </p>
              </div>
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">Credits (Avail / Used)</span>
                <p className="mt-1 font-semibold tabular-nums text-slate-900">
                  {formatCredits(detail.availableCredits)} / {formatCredits(detail.consumedCredits)}
                </p>
              </div>
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">Created At</span>
                <p className="mt-1 text-slate-700">{formatUtcToLocal(detail.createdAtUtc)}</p>
              </div>
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">Invitation Status</span>
                <p className="mt-1 font-semibold text-slate-900">
                  {detail.latestInvitationStatus || 'NONE'}
                </p>
              </div>
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">3-DB Schemas</span>
                <p className="mt-1 font-mono text-[11px] text-emerald-800">
                  Core:{detail.coreSchemaReady ? 'OK' : 'NO'} · AI:{detail.aiSchemaReady ? 'OK' : 'NO'} ·
                  Int:{detail.integrationSchemaReady ? 'OK' : 'NO'}
                </p>
              </div>
            </div>

            {inviteUrl && (
              <div className="rounded-xl border border-blue-200 bg-blue-50/70 p-4">
                <p className="text-xs font-bold text-slate-900">Generated Tenant Admin Invitation Link</p>
                <div className="mt-2 flex items-center gap-2">
                  <input
                    type="text"
                    readOnly
                    value={inviteUrl}
                    className="w-full rounded-lg border border-blue-200 bg-white px-3 py-1.5 font-mono text-[11px] text-slate-800"
                  />
                  <button
                    type="button"
                    onClick={() => {
                      navigator.clipboard.writeText(inviteUrl);
                      setCopiedInvite(true);
                    }}
                    className="inline-flex shrink-0 items-center gap-1 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white"
                  >
                    <Copy className="h-3.5 w-3.5" />
                    <span>{copiedInvite ? 'Copied' : 'Copy'}</span>
                  </button>
                </div>
              </div>
            )}

            {/* Lifecycle Status Controls */}
            {canManageTenantStatus && (
              <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-stone-200 p-4">
                <div>
                  <h3 className="text-xs font-bold text-slate-900">Lifecycle Governance</h3>
                  <p className="text-[11px] text-slate-600">
                    Suspend or deactivate revokes tenant refresh tokens and blocks portal access.
                  </p>
                </div>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    disabled={saving || detail.status === 'ACTIVE'}
                    onClick={() => handleStatusChange('ACTIVE')}
                    className="rounded-lg border border-emerald-300 bg-emerald-50 px-3 py-1.5 text-xs font-semibold text-emerald-900 hover:bg-emerald-100 disabled:opacity-40"
                  >
                    Activate
                  </button>
                  <button
                    type="button"
                    disabled={saving || detail.status === 'SUSPENDED'}
                    onClick={() => handleStatusChange('SUSPENDED')}
                    className="rounded-lg border border-amber-300 bg-amber-50 px-3 py-1.5 text-xs font-semibold text-amber-900 hover:bg-amber-100 disabled:opacity-40"
                  >
                    Suspend
                  </button>
                  <button
                    type="button"
                    disabled={saving || detail.status === 'DEACTIVATED'}
                    onClick={() => handleStatusChange('DEACTIVATED')}
                    className="rounded-lg border border-red-300 bg-red-50 px-3 py-1.5 text-xs font-semibold text-red-900 hover:bg-red-100 disabled:opacity-40"
                  >
                    Deactivate
                  </button>
                  <button
                    type="button"
                    disabled={saving || detail.status !== 'ACTIVE'}
                    onClick={handleResendInvite}
                    className="inline-flex items-center gap-1 rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs font-semibold text-slate-800 hover:bg-stone-50 disabled:opacity-40"
                  >
                    <RefreshCw className="h-3 w-3" />
                    <span>Issue New Admin Invite</span>
                  </button>
                </div>
              </div>
            )}

            {/* Phase 8 SaaS Monthly Usage Metering */}
            {usage && (
              <div className="rounded-xl border border-stone-200 bg-white p-4">
                <div className="flex items-center justify-between">
                  <h3 className="text-xs font-bold text-slate-900">
                    Monthly SaaS Usage &amp; Entitlements ({usage.usageMonth})
                  </h3>
                  <span className="text-[11px] text-slate-500">
                    Expires {formatUtcToLocal(usage.currentPeriodEndUtc)}
                  </span>
                </div>
                <div className="mt-3 grid grid-cols-2 gap-2.5 text-[11px] sm:grid-cols-3">
                  <div className="rounded-lg bg-[#FAF9F6] px-3 py-2">
                    <span className="text-slate-500">Conversations</span>
                    <p className="font-bold text-slate-900">
                      {usage.conversationsUsed.toLocaleString()} / {usage.monthlyConversationLimit.toLocaleString()}
                    </p>
                  </div>
                  <div className="rounded-lg bg-[#FAF9F6] px-3 py-2">
                    <span className="text-slate-500">AI Turns / Limit</span>
                    <p className="font-bold text-slate-900">
                      {usage.aiTurnsUsed.toLocaleString()} / {usage.aiMonthlyLimitCredits.toLocaleString()} ({usage.aiTokensUsed.toLocaleString()} tok)
                    </p>
                  </div>
                  <div className="rounded-lg bg-[#FAF9F6] px-3 py-2">
                    <span className="text-slate-500">Voice Minutes</span>
                    <p className="font-bold text-slate-900">
                      {Math.round(usage.voiceSecondsUsed / 60)} / {usage.monthlyVoiceMinutesLimit} mins
                    </p>
                  </div>
                  <div className="rounded-lg bg-[#FAF9F6] px-3 py-2">
                    <span className="text-slate-500">WhatsApp Messages</span>
                    <p className="font-bold text-slate-900">
                      {usage.whatsappMessagesUsed.toLocaleString()} / {usage.monthlyWhatsappLimit.toLocaleString()}
                    </p>
                  </div>
                  <div className="rounded-lg bg-[#FAF9F6] px-3 py-2">
                    <span className="text-slate-500">Email Messages</span>
                    <p className="font-bold text-slate-900">
                      {usage.emailMessagesUsed.toLocaleString()} / {usage.monthlyEmailLimit.toLocaleString()}
                    </p>
                  </div>
                  <div className="rounded-lg bg-[#FAF9F6] px-3 py-2">
                    <span className="text-slate-500">Storage Used</span>
                    <p className="font-bold text-slate-900">
                      {(usage.storageBytesUsed / (1024 * 1024)).toFixed(2)} / {usage.storageLimitMb} MB
                    </p>
                  </div>
                </div>
              </div>
            )}

            {/* Plan, Max Agents & AI Usage Limits Editor */}
            {canManageTenantStatus && (
              <form onSubmit={handleSaveSubscription} className="rounded-xl border border-stone-200 p-4 space-y-3">
                <div className="flex items-center gap-2">
                  <ShieldCheck className="h-4 w-4 text-slate-800" />
                  <h3 className="text-xs font-bold text-slate-900">
                    Subscription Plan, Max Agents &amp; AI Usage Limits
                  </h3>
                </div>
                <div className="grid grid-cols-1 gap-3 sm:grid-cols-4">
                  <div>
                    <label className="block text-[11px] font-bold text-slate-700">Plan Tier</label>
                    <select
                      value={planCode}
                      onChange={(e) => setPlanCode(e.target.value)}
                      className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
                    >
                      {plans.length > 0 ? (
                        plans.map((p) => (
                          <option key={p.planCode} value={p.planCode}>
                            {p.planCode}
                          </option>
                        ))
                      ) : (
                        <>
                          <option value="STARTER">STARTER</option>
                          <option value="GROWTH">GROWTH</option>
                          <option value="ENTERPRISE">ENTERPRISE</option>
                        </>
                      )}
                    </select>
                  </div>
                  <div>
                    <label className="block text-[11px] font-bold text-slate-700">Billing Cycle</label>
                    <select
                      value={billingCycle}
                      onChange={(e) => setBillingCycle(e.target.value as 'MONTHLY' | 'ANNUAL')}
                      className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs text-slate-900"
                    >
                      <option value="MONTHLY">MONTHLY</option>
                      <option value="ANNUAL">ANNUAL</option>
                    </select>
                  </div>
                  <div>
                    <label className="block text-[11px] font-bold text-slate-700">Max Agents</label>
                    <input
                      type="number"
                      min={1}
                      max={5000}
                      value={maxAgentSeats}
                      onChange={(e) => setMaxAgentSeats(Number(e.target.value) || 1)}
                      className="mt-1 w-full rounded-lg border border-stone-300 px-2.5 py-1.5 text-xs text-slate-900"
                    />
                  </div>
                  <div>
                    <label className="block text-[11px] font-bold text-slate-700">AI Usage Limit</label>
                    <input
                      type="number"
                      min={0}
                      value={aiLimit}
                      onChange={(e) => setAiLimit(Number(e.target.value) || 0)}
                      className="mt-1 w-full rounded-lg border border-stone-300 px-2.5 py-1.5 text-xs text-slate-900"
                    />
                  </div>
                  <div>
                    <label className="block text-[11px] font-bold text-slate-700">Conversations / Mo</label>
                    <input
                      type="number"
                      min={1}
                      value={convLimit}
                      onChange={(e) => setConvLimit(Number(e.target.value) || 1)}
                      className="mt-1 w-full rounded-lg border border-stone-300 px-2.5 py-1.5 text-xs text-slate-900"
                    />
                  </div>
                  <div>
                    <label className="block text-[11px] font-bold text-slate-700">Voice Mins / Mo</label>
                    <input
                      type="number"
                      min={0}
                      value={voiceLimit}
                      onChange={(e) => setVoiceLimit(Number(e.target.value) || 0)}
                      className="mt-1 w-full rounded-lg border border-stone-300 px-2.5 py-1.5 text-xs text-slate-900"
                    />
                  </div>
                  <div>
                    <label className="block text-[11px] font-bold text-slate-700">WhatsApp / Mo</label>
                    <input
                      type="number"
                      min={0}
                      value={whatsappLimit}
                      onChange={(e) => setWhatsappLimit(Number(e.target.value) || 0)}
                      className="mt-1 w-full rounded-lg border border-stone-300 px-2.5 py-1.5 text-xs text-slate-900"
                    />
                  </div>
                  <div>
                    <label className="block text-[11px] font-bold text-slate-700">Email / Mo &amp; Storage MB</label>
                    <div className="mt-1 grid grid-cols-2 gap-1.5">
                      <input
                        type="number"
                        min={0}
                        title="Email limit"
                        value={emailLimit}
                        onChange={(e) => setEmailLimit(Number(e.target.value) || 0)}
                        className="w-full rounded-lg border border-stone-300 px-2 py-1.5 text-xs text-slate-900"
                      />
                      <input
                        type="number"
                        min={10}
                        title="Storage MB"
                        value={storageLimitMb}
                        onChange={(e) => setStorageLimitMb(Number(e.target.value) || 10)}
                        className="w-full rounded-lg border border-stone-300 px-2 py-1.5 text-xs text-slate-900"
                      />
                    </div>
                  </div>
                </div>
                <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
                  <label className="inline-flex items-center gap-2 text-xs text-slate-700">
                    <input
                      type="checkbox"
                      checked={syncWallet}
                      onChange={(e) => setSyncWallet(e.target.checked)}
                      className="rounded border-stone-300"
                    />
                    <span>Sync available credit wallet balance to this limit</span>
                  </label>
                  <button
                    type="submit"
                    disabled={saving}
                    className="inline-flex items-center gap-1.5 rounded-xl bg-slate-900 px-4 py-2 text-xs font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
                  >
                    {saving && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                    <span>Update Plan &amp; Limits</span>
                  </button>
                </div>
              </form>
            )}
          </div>
        ) : null}
      </div>
    </div>
  );
};
