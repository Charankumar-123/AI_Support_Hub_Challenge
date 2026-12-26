import React, { useEffect, useState } from 'react';
import {
  Building2,
  Eye,
  Plus,
  RefreshCw,
  Search,
} from 'lucide-react';
import { OrganizationDetailModal } from '../../components/platform/OrganizationDetailModal';
import { RegisterOrganizationModal } from '../../components/platform/RegisterOrganizationModal';
import { platformOpsApi, platformOrgApi } from '../../services/apiClient';
import type {
  OnboardingRegistrationSummaryDto,
  OrganizationSummaryDto,
} from '../../types/api';
import { formatCredits, formatPaiseToInr, formatUtcToLocal } from '../../utils/dateAndFormat';

interface Props {
  canViewTenants: boolean;
  canManageTenantStatus: boolean;
  canViewOnboarding: boolean;
}

const STATUS_BADGES: Record<string, string> = {
  ACTIVE: 'bg-emerald-100 text-emerald-900',
  SUSPENDED: 'bg-amber-100 text-amber-900',
  DEACTIVATED: 'bg-red-100 text-red-900',
  PROVISIONING: 'bg-blue-100 text-blue-900',
  PROVISION_FAILED: 'bg-red-100 text-red-900',
};

export const PlatformTenantsTab: React.FC<Props> = ({
  canViewTenants,
  canManageTenantStatus,
  canViewOnboarding,
}) => {
  const [organizations, setOrganizations] = useState<OrganizationSummaryDto[]>([]);
  const [registrations, setRegistrations] = useState<OnboardingRegistrationSummaryDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [statusFilter, setStatusFilter] = useState<string>('ALL');
  const [searchQuery, setSearchQuery] = useState<string>('');
  const [debouncedSearch, setDebouncedSearch] = useState<string>('');
  const [actionMessage, setActionMessage] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const [registerModalOpen, setRegisterModalOpen] = useState(false);
  const [selectedOrgId, setSelectedOrgId] = useState<string | null>(null);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedSearch(searchQuery);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [searchQuery]);

  const loadData = async (bypassCache = false) => {
    setLoading(true);
    setErrorMsg(null);
    try {
      const [orgRes, regRes] = await Promise.all([
        canViewTenants
          ? platformOrgApi.listOrganizations(
              { status: statusFilter, search: debouncedSearch, page: 0, size: 50 },
              bypassCache
            )
          : Promise.resolve(null),
        canViewOnboarding
          ? platformOpsApi.listOnboardingRegistrations(0, 20)
          : Promise.resolve(null),
      ]);
      if (orgRes?.data) setOrganizations(orgRes.data.content);
      if (regRes?.data) setRegistrations(regRes.data.content);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to load organizations directory');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, [canViewTenants, canViewOnboarding, statusFilter, debouncedSearch]);

  const handleQuickStatusUpdate = async (
    org: OrganizationSummaryDto,
    nextStatus: 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED'
  ) => {
    setErrorMsg(null);
    setActionMessage(null);
    try {
      const res = await platformOrgApi.updateStatus(org.organizationId, nextStatus);
      setActionMessage(`Organization '${res.data.organizationName}' is now ${res.data.status}.`);
      await loadData(true);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to update organization status');
    }
  };

  return (
    <div className="space-y-6">
      {actionMessage && (
        <div className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-xs font-medium text-emerald-950">
          {actionMessage}
        </div>
      )}
      {errorMsg && (
        <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-xs text-red-900">
          {errorMsg}
        </div>
      )}

      {canViewTenants && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                Organization Lifecycle Directory
              </h2>
              <p className="mt-0.5 text-xs text-slate-600">
                Register tenant companies, inspect isolated schemas, manage subscriptions, agent caps, and AI
                credit quotas.
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                onClick={() => loadData(true)}
                className="inline-flex items-center gap-1.5 rounded-xl border border-stone-300 bg-white px-3 py-2 text-xs font-semibold text-slate-800 hover:bg-stone-50"
              >
                <RefreshCw className="h-3.5 w-3.5" />
                <span>Refresh</span>
              </button>
              {canManageTenantStatus && (
                <button
                  type="button"
                  onClick={() => setRegisterModalOpen(true)}
                  className="inline-flex items-center gap-1.5 rounded-xl bg-slate-900 px-3.5 py-2 text-xs font-semibold text-white hover:bg-slate-800"
                >
                  <Plus className="h-3.5 w-3.5" />
                  <span>Register Organization</span>
                </button>
              )}
            </div>
          </div>

          {/* Search & Status Filters */}
          <div className="mt-4 flex flex-wrap items-center gap-3">
            <div className="relative flex-1 min-w-[220px]">
              <Search className="pointer-events-none absolute left-3 top-2.5 h-3.5 w-3.5 text-slate-400" />
              <input
                type="text"
                placeholder="Search by organization name, tenant key, or admin email..."
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                className="w-full rounded-xl border border-stone-300 bg-[#FAF9F6] py-2 pr-3 pl-8 text-xs text-slate-900 focus:border-slate-900 focus:bg-white focus:outline-none"
              />
            </div>
            <div className="flex flex-wrap items-center gap-1.5">
              {['ALL', 'ACTIVE', 'SUSPENDED', 'DEACTIVATED'].map((st) => (
                <button
                  key={st}
                  type="button"
                  onClick={() => setStatusFilter(st)}
                  className={`rounded-lg px-2.5 py-1.5 text-[11px] font-bold transition ${
                    statusFilter === st
                      ? 'bg-slate-900 text-white'
                      : 'border border-stone-200 bg-white text-slate-600 hover:bg-stone-50'
                  }`}
                >
                  {st}
                </button>
              ))}
            </div>
          </div>

          <div className="mt-4 overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
                  <th className="pb-2.5 pr-3">Organization</th>
                  <th className="pb-2.5 pr-3">Tenant Schema &amp; Admin</th>
                  <th className="pb-2.5 pr-3">Plan &amp; Seats</th>
                  <th className="pb-2.5 pr-3">AI Quota &amp; Credits</th>
                  <th className="pb-2.5 pr-3">Status</th>
                  <th className="pb-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {loading && organizations.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="py-8 text-center text-slate-500">
                      Loading organizations directory...
                    </td>
                  </tr>
                ) : organizations.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="py-8 text-center text-slate-500">
                      No organizations match the selected filter.
                    </td>
                  </tr>
                ) : (
                  organizations.map((org) => (
                    <tr key={org.organizationId} className="hover:bg-stone-50/70">
                      <td className="py-3 pr-3">
                        <div className="flex items-center gap-2">
                          <Building2 className="h-4 w-4 shrink-0 text-slate-500" />
                          <div>
                            <p className="font-semibold text-slate-900">{org.organizationName}</p>
                            <p className="text-[11px] text-slate-500">
                              {org.industryType} · {formatUtcToLocal(org.createdAtUtc)}
                            </p>
                          </div>
                        </div>
                      </td>
                      <td className="py-3 pr-3">
                        <p className="font-mono text-[11px] font-semibold text-slate-800">
                          {org.tenantKey} ({org.tenantSchema})
                        </p>
                        <p className="text-[11px] text-slate-500">{org.adminEmail || '—'}</p>
                      </td>
                      <td className="py-3 pr-3">
                        <span className="font-bold text-slate-900">{org.planCode}</span>{' '}
                        <span className="text-slate-500">({org.billingCycle})</span>
                        <p className="text-[11px] text-slate-500">
                          Max Agents: <strong>{org.maxAgentSeats}</strong>
                        </p>
                      </td>
                      <td className="py-3 pr-3 tabular-nums">
                        <p className="font-bold text-slate-900">
                          {formatCredits(org.availableCredits)} avail
                        </p>
                        <p className="text-[11px] text-slate-500">
                          Limit: {org.aiUsageLimitCredits.toLocaleString()}
                        </p>
                      </td>
                      <td className="py-3 pr-3">
                        <span
                          className={`rounded-full px-2.5 py-0.5 text-[11px] font-bold ${
                            STATUS_BADGES[org.status] || 'bg-stone-100 text-slate-700'
                          }`}
                        >
                          {org.status}
                        </span>
                      </td>
                      <td className="py-3 text-right">
                        <div className="inline-flex flex-wrap items-center justify-end gap-1.5">
                          <button
                            type="button"
                            onClick={() => setSelectedOrgId(org.organizationId)}
                            className="inline-flex items-center gap-1 rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
                          >
                            <Eye className="h-3 w-3" />
                            <span>Manage</span>
                          </button>
                          {canManageTenantStatus && org.status !== 'ACTIVE' && (
                            <button
                              type="button"
                              onClick={() => handleQuickStatusUpdate(org, 'ACTIVE')}
                              className="rounded-lg border border-emerald-300 bg-emerald-50 px-2.5 py-1 text-[11px] font-semibold text-emerald-900 hover:bg-emerald-100"
                            >
                              Activate
                            </button>
                          )}
                          {canManageTenantStatus && org.status === 'ACTIVE' && (
                            <button
                              type="button"
                              onClick={() => handleQuickStatusUpdate(org, 'SUSPENDED')}
                              className="rounded-lg border border-amber-300 bg-amber-50 px-2.5 py-1 text-[11px] font-semibold text-amber-900 hover:bg-amber-100"
                            >
                              Suspend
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
        </div>
      )}

      {canViewOnboarding && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <h2 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
            Self-Service Onboarding Pipeline
          </h2>
          <div className="mt-4 overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
                  <th className="pb-2 pr-3">Organization</th>
                  <th className="pb-2 pr-3">Admin Email</th>
                  <th className="pb-2 pr-3">Plan &amp; Pack</th>
                  <th className="pb-2 pr-3">Amount</th>
                  <th className="pb-2 pr-3">Status</th>
                  <th className="pb-2">Created</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {registrations.map((reg) => (
                  <tr key={reg.id}>
                    <td className="py-2.5 pr-3">
                      <p className="font-semibold text-slate-900">{reg.organizationName}</p>
                      <p className="font-mono text-[11px] text-slate-500">{reg.tenantKey}</p>
                    </td>
                    <td className="py-2.5 pr-3 text-slate-700">{reg.adminEmail}</td>
                    <td className="py-2.5 pr-3">
                      {reg.planCode} / {reg.creditPackCode}
                    </td>
                    <td className="py-2.5 pr-3 font-semibold tabular-nums">
                      {formatPaiseToInr(reg.expectedAmountPaise)}
                    </td>
                    <td className="py-2.5 pr-3">
                      <span className="rounded-full bg-stone-100 px-2 py-0.5 font-mono text-[10px] font-bold text-slate-800">
                        {reg.status}
                      </span>
                    </td>
                    <td className="py-2.5 text-slate-600">{formatUtcToLocal(reg.createdAtUtc)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      <RegisterOrganizationModal
        open={registerModalOpen}
        onClose={() => setRegisterModalOpen(false)}
        onCreated={() => {
          loadData(true);
        }}
      />

      <OrganizationDetailModal
        organizationId={selectedOrgId}
        canManageTenantStatus={canManageTenantStatus}
        onClose={() => setSelectedOrgId(null)}
        onUpdated={() => {
          loadData(true);
        }}
      />
    </div>
  );
};
