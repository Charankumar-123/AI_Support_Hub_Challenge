import React, { useEffect, useState } from 'react';
import { CheckCircle2, Copy, Loader2, X } from 'lucide-react';
import { platformBillingApi, platformOrgApi } from '../../services/apiClient';
import type { AdminPlanDto, OrganizationDetailDto } from '../../types/api';

interface Props {
  open: boolean;
  onClose: () => void;
  onCreated: (created: OrganizationDetailDto) => void;
}

export const RegisterOrganizationModal: React.FC<Props> = ({ open, onClose, onCreated }) => {
  const [plans, setPlans] = useState<AdminPlanDto[]>([]);
  const [organizationName, setOrganizationName] = useState('');
  const [tenantKey, setTenantKey] = useState('');
  const [adminFullName, setAdminFullName] = useState('');
  const [adminEmail, setAdminEmail] = useState('');
  const [adminPhone, setAdminPhone] = useState('');
  const [industryType, setIndustryType] = useState('ECOMMERCE');
  const [planCode, setPlanCode] = useState('GROWTH');
  const [billingCycle, setBillingCycle] = useState<'MONTHLY' | 'ANNUAL'>('MONTHLY');
  const [maxAgentSeats, setMaxAgentSeats] = useState<number>(25);
  const [aiMonthlyLimitCredits, setAiMonthlyLimitCredits] = useState<number>(40000);
  const [submitting, setSubmitting] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [createdResult, setCreatedResult] = useState<OrganizationDetailDto | null>(null);
  const [copiedInvite, setCopiedInvite] = useState(false);

  useEffect(() => {
    if (!open) return;
    platformBillingApi
      .listPlans()
      .then((res) => {
        const list = res.data || [];
        setPlans(list);
        const match = list.find((p) => p.planCode === 'GROWTH') || list[0];
        if (match) {
          setPlanCode(match.planCode);
          setMaxAgentSeats(match.maxAgentSeats);
          setAiMonthlyLimitCredits(match.includedMonthlyCredits);
        }
      })
      .catch(() => {});
  }, [open]);

  if (!open) return null;

  const handlePlanChange = (nextPlanCode: string) => {
    setPlanCode(nextPlanCode);
    const matched = plans.find((p) => p.planCode === nextPlanCode);
    if (matched) {
      setMaxAgentSeats(matched.maxAgentSeats);
      setAiMonthlyLimitCredits(matched.includedMonthlyCredits);
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    setErrorMsg(null);
    try {
      const res = await platformOrgApi.registerOrganization({
        organizationName: organizationName.trim(),
        tenantKey: tenantKey.trim() || undefined,
        adminFullName: adminFullName.trim(),
        adminEmail: adminEmail.trim(),
        adminPhone: adminPhone.trim() || undefined,
        industryType,
        defaultTimezone: 'Asia/Kolkata',
        defaultLanguage: 'en',
        planCode,
        billingCycle,
        maxAgentSeats,
        aiMonthlyLimitCredits,
      });
      setCreatedResult(res.data);
      onCreated(res.data);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Organization registration failed');
    } finally {
      setSubmitting(false);
    }
  };

  const resetAndClose = () => {
    setCreatedResult(null);
    setOrganizationName('');
    setTenantKey('');
    setAdminFullName('');
    setAdminEmail('');
    setAdminPhone('');
    setErrorMsg(null);
    setCopiedInvite(false);
    onClose();
  };

  const fullInviteUrl =
    createdResult?.invitationUrl && typeof window !== 'undefined'
      ? `${window.location.origin}${createdResult.invitationUrl}`
      : '';

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-4 backdrop-blur-xs">
      <div className="max-h-[92vh] w-full max-w-2xl overflow-y-auto rounded-2xl border border-stone-200 bg-white p-6 shadow-2xl">
        <div className="flex items-start justify-between gap-4 border-b border-stone-200 pb-4">
          <div>
            <h2 className="font-['Plus_Jakarta_Sans'] text-lg font-bold text-slate-900">
              Register &amp; Provision Organization
            </h2>
            <p className="mt-1 text-xs text-slate-600">
              Provisions isolated tenant schemas across all 3 databases, assigns plan &amp; AI limits, and
              issues the initial Tenant Admin invitation.
            </p>
          </div>
          <button
            type="button"
            onClick={resetAndClose}
            className="rounded-lg p-1.5 text-slate-500 hover:bg-stone-100 hover:text-slate-900"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {createdResult ? (
          <div className="mt-5 space-y-4">
            <div className="rounded-xl border border-emerald-200 bg-emerald-50 p-4 text-xs text-emerald-950">
              <div className="flex items-center gap-2 font-bold">
                <CheckCircle2 className="h-4 w-4 text-emerald-700" />
                <span>Organization Provisioned &amp; Activated</span>
              </div>
              <p className="mt-1.5">
                <strong>{createdResult.organizationName}</strong> is active with schema{' '}
                <code className="rounded bg-white px-1.5 py-0.5 font-mono text-[11px]">
                  {createdResult.tenantSchema}
                </code>
                .
              </p>
            </div>

            <div className="grid grid-cols-2 gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4 text-xs sm:grid-cols-4">
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">Tenant Key</span>
                <p className="mt-1 font-mono font-semibold text-slate-900">{createdResult.tenantKey}</p>
              </div>
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">Plan Tier</span>
                <p className="mt-1 font-semibold text-slate-900">{createdResult.planCode}</p>
              </div>
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">Max Agents</span>
                <p className="mt-1 font-semibold text-slate-900">{createdResult.maxAgentSeats}</p>
              </div>
              <div>
                <span className="text-[11px] font-bold uppercase text-slate-500">AI Credit Limit</span>
                <p className="mt-1 font-semibold text-slate-900">
                  {createdResult.aiUsageLimitCredits.toLocaleString()}
                </p>
              </div>
            </div>

            {fullInviteUrl && (
              <div className="rounded-xl border border-blue-200 bg-blue-50/70 p-4">
                <p className="text-xs font-bold text-slate-900">Initial Tenant Admin Invitation Link</p>
                <p className="mt-1 text-[11px] text-slate-600">
                  Share this one-time activation link with <strong>{createdResult.adminEmail}</strong> to set
                  their ORG_ADMIN password and enter their isolated workspace.
                </p>
                <div className="mt-2.5 flex items-center gap-2">
                  <input
                    type="text"
                    readOnly
                    value={fullInviteUrl}
                    className="w-full rounded-lg border border-blue-200 bg-white px-3 py-2 font-mono text-[11px] text-slate-800"
                  />
                  <button
                    type="button"
                    onClick={() => {
                      navigator.clipboard.writeText(fullInviteUrl);
                      setCopiedInvite(true);
                    }}
                    className="inline-flex shrink-0 items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-2 text-xs font-semibold text-white hover:bg-slate-800"
                  >
                    <Copy className="h-3.5 w-3.5" />
                    <span>{copiedInvite ? 'Copied' : 'Copy'}</span>
                  </button>
                </div>
              </div>
            )}

            <div className="flex justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={resetAndClose}
                className="rounded-xl bg-slate-900 px-5 py-2.5 text-xs font-semibold text-white hover:bg-slate-800"
              >
                Done
              </button>
            </div>
          </div>
        ) : (
          <form onSubmit={handleSubmit} className="mt-5 space-y-4">
            {errorMsg && (
              <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-xs text-red-900">
                {errorMsg}
              </div>
            )}

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <div>
                <label className="block text-xs font-bold text-slate-800">Organization Name *</label>
                <input
                  type="text"
                  required
                  placeholder="ABC E-commerce"
                  value={organizationName}
                  onChange={(e) => setOrganizationName(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-stone-300 px-3 py-2 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-slate-800">
                  Tenant Key <span className="font-normal text-slate-500">(optional, auto-generated)</span>
                </label>
                <input
                  type="text"
                  placeholder="abc_ecommerce"
                  value={tenantKey}
                  onChange={(e) => setTenantKey(e.target.value.toLowerCase())}
                  className="mt-1 w-full rounded-xl border border-stone-300 px-3 py-2 font-mono text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                />
              </div>

              <div>
                <label className="block text-xs font-bold text-slate-800">Admin Full Name *</label>
                <input
                  type="text"
                  required
                  placeholder="Riya Sharma"
                  value={adminFullName}
                  onChange={(e) => setAdminFullName(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-stone-300 px-3 py-2 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                />
              </div>
              <div>
                <label className="block text-xs font-bold text-slate-800">Admin Work Email *</label>
                <input
                  type="email"
                  required
                  placeholder="admin@abc.com"
                  value={adminEmail}
                  onChange={(e) => setAdminEmail(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-stone-300 px-3 py-2 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                />
              </div>

              <div>
                <label className="block text-xs font-bold text-slate-800">Industry Vertical</label>
                <select
                  value={industryType}
                  onChange={(e) => setIndustryType(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                >
                  <option value="ECOMMERCE">E-Commerce &amp; Retail</option>
                  <option value="HOSPITALITY">Hotels &amp; Hospitality</option>
                  <option value="FINTECH">Fintech &amp; Banking</option>
                  <option value="SAAS">B2B SaaS</option>
                  <option value="HEALTHCARE">Healthcare</option>
                  <option value="LOGISTICS">Logistics &amp; Delivery</option>
                </select>
              </div>
              <div>
                <label className="block text-xs font-bold text-slate-800">Admin Phone</label>
                <input
                  type="text"
                  placeholder="+91 9876543210"
                  value={adminPhone}
                  onChange={(e) => setAdminPhone(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-stone-300 px-3 py-2 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                />
              </div>

              <div>
                <label className="block text-xs font-bold text-slate-800">Subscription Plan *</label>
                <select
                  value={planCode}
                  onChange={(e) => handlePlanChange(e.target.value)}
                  className="mt-1 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                >
                  {plans.length > 0 ? (
                    plans.map((p) => (
                      <option key={p.planCode} value={p.planCode}>
                        {p.displayName} ({p.planCode})
                      </option>
                    ))
                  ) : (
                    <>
                      <option value="STARTER">Starter Tier</option>
                      <option value="GROWTH">Growth Tier</option>
                      <option value="ENTERPRISE">Enterprise Tier</option>
                    </>
                  )}
                </select>
              </div>

              <div>
                <label className="block text-xs font-bold text-slate-800">Billing Cycle</label>
                <select
                  value={billingCycle}
                  onChange={(e) => setBillingCycle(e.target.value as 'MONTHLY' | 'ANNUAL')}
                  className="mt-1 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                >
                  <option value="MONTHLY">MONTHLY</option>
                  <option value="ANNUAL">ANNUAL</option>
                </select>
              </div>

              <div>
                <label className="block text-xs font-bold text-slate-800">Max Agent Seats *</label>
                <input
                  type="number"
                  min={1}
                  max={5000}
                  required
                  value={maxAgentSeats}
                  onChange={(e) => setMaxAgentSeats(Number(e.target.value) || 1)}
                  className="mt-1 w-full rounded-xl border border-stone-300 px-3 py-2 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                />
              </div>

              <div>
                <label className="block text-xs font-bold text-slate-800">AI Usage Monthly Limit (Credits) *</label>
                <input
                  type="number"
                  min={0}
                  required
                  value={aiMonthlyLimitCredits}
                  onChange={(e) => setAiMonthlyLimitCredits(Number(e.target.value) || 0)}
                  className="mt-1 w-full rounded-xl border border-stone-300 px-3 py-2 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                />
              </div>
            </div>

            <div className="flex justify-end gap-2 border-t border-stone-200 pt-4">
              <button
                type="button"
                onClick={resetAndClose}
                className="rounded-xl border border-stone-300 px-4 py-2 text-xs font-semibold text-slate-700 hover:bg-stone-50"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={submitting}
                className="inline-flex items-center gap-2 rounded-xl bg-slate-900 px-5 py-2 text-xs font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
              >
                {submitting && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                <span>{submitting ? 'Provisioning 3 DB Schemas...' : 'Register & Activate Organization'}</span>
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
};
