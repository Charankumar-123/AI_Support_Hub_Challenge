import React, { useEffect, useState } from 'react';
import { AlertTriangle, Building2, ClipboardList, Loader2 } from 'lucide-react';
import { platformOpsApi } from '../../services/apiClient';
import type { OnboardingRegistrationSummaryDto, TenantSummaryDto } from '../../types/api';
import { formatCredits, formatPaiseToInr } from '../../utils/dateAndFormat';

interface Props {
  canViewTenants: boolean;
  canManageTenantStatus: boolean;
  canViewOnboarding: boolean;
}

export const PlatformTenantsTab: React.FC<Props> = ({
  canViewTenants,
  canManageTenantStatus,
  canViewOnboarding,
}) => {
  const [tenants, setTenants] = useState<TenantSummaryDto[]>([]);
  const [registrations, setRegistrations] = useState<OnboardingRegistrationSummaryDto[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [updatingId, setUpdatingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const loadData = async () => {
    setLoading(true);
    setError(null);
    try {
      const jobs: Promise<void>[] = [];
      if (canViewTenants) {
        jobs.push(platformOpsApi.listTenants(0, 30).then((r) => setTenants(r.data.content)));
      }
      if (canViewOnboarding) {
        jobs.push(
          platformOpsApi.listOnboardingRegistrations(0, 30).then((r) => setRegistrations(r.data.content))
        );
      }
      await Promise.all(jobs);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load tenant registry.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, [canViewTenants, canViewOnboarding]);

  const handleToggleStatus = async (tenant: TenantSummaryDto) => {
    const nextStatus = tenant.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';
    setUpdatingId(tenant.id);
    setError(null);
    try {
      await platformOpsApi.updateTenantStatus(tenant.id, nextStatus);
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update tenant status.');
    } finally {
      setUpdatingId(null);
    }
  };

  if (loading) {
    return (
      <div className="flex items-center gap-2 py-12 text-xs text-slate-600">
        <Loader2 className="h-4 w-4 animate-spin text-slate-900" />
        <span>Loading tenants and onboarding records...</span>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      {error && (
        <div className="flex items-center gap-2 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-xs text-red-900">
          <AlertTriangle className="h-4 w-4 shrink-0 text-red-700" />
          <span>{error}</span>
        </div>
      )}

      {canViewTenants && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="flex items-center gap-2">
            <Building2 className="h-4 w-4 text-slate-800" />
            <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
              Active &amp; Provisioned Organizations
            </h3>
          </div>
          <div className="mt-4 overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
                  <th className="pb-2.5 pr-4">Organization</th>
                  <th className="pb-2.5 pr-4">Schema</th>
                  <th className="pb-2.5 pr-4">Plan</th>
                  <th className="pb-2.5 pr-4">Available Credits</th>
                  <th className="pb-2.5 pr-4">Status</th>
                  {canManageTenantStatus && <th className="pb-2.5">Action</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {tenants.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="py-6 text-center text-slate-500">
                      No provisioned organizations yet.
                    </td>
                  </tr>
                ) : (
                  tenants.map((t) => (
                    <tr key={t.id}>
                      <td className="py-3 pr-4">
                        <p className="font-semibold text-slate-900">{t.name}</p>
                        <p className="text-[11px] text-slate-500">{t.industryType} · {t.defaultTimezone}</p>
                      </td>
                      <td className="py-3 pr-4 font-mono text-[11px] text-slate-700">{t.tenantSchema}</td>
                      <td className="py-3 pr-4 font-semibold text-slate-800">{t.planCode} ({t.billingCycle})</td>
                      <td className="py-3 pr-4 font-semibold tabular-nums text-emerald-800">
                        {formatCredits(t.availableCredits)}
                      </td>
                      <td className="py-3 pr-4">
                        <span
                          className={`rounded-full px-2.5 py-0.5 text-[10px] font-bold ${
                            t.status === 'ACTIVE'
                              ? 'bg-emerald-100 text-emerald-800'
                              : 'bg-red-100 text-red-800'
                          }`}
                        >
                          {t.status}
                        </span>
                      </td>
                      {canManageTenantStatus && (
                        <td className="py-3">
                          <button
                            type="button"
                            disabled={updatingId === t.id}
                            onClick={() => handleToggleStatus(t)}
                            className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50 disabled:opacity-50"
                          >
                            {t.status === 'ACTIVE' ? 'Suspend' : 'Activate'}
                          </button>
                        </td>
                      )}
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
          <div className="flex items-center gap-2">
            <ClipboardList className="h-4 w-4 text-slate-800" />
            <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
              Recent Onboarding Registrations
            </h3>
          </div>
          <div className="mt-4 overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
                  <th className="pb-2.5 pr-4">Organization</th>
                  <th className="pb-2.5 pr-4">Admin Email</th>
                  <th className="pb-2.5 pr-4">Plan &amp; Pack</th>
                  <th className="pb-2.5 pr-4">Amount</th>
                  <th className="pb-2.5">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {registrations.length === 0 ? (
                  <tr>
                    <td colSpan={5} className="py-6 text-center text-slate-500">
                      No onboarding registrations found.
                    </td>
                  </tr>
                ) : (
                  registrations.map((r) => (
                    <tr key={r.id}>
                      <td className="py-3 pr-4">
                        <p className="font-semibold text-slate-900">{r.organizationName}</p>
                        <p className="font-mono text-[11px] text-slate-500">{r.tenantKey}</p>
                      </td>
                      <td className="py-3 pr-4 text-slate-700">{r.adminEmail}</td>
                      <td className="py-3 pr-4 text-slate-700">
                        {r.planCode} ({r.billingCycle}) + {r.creditPackCode}
                      </td>
                      <td className="py-3 pr-4 font-semibold tabular-nums text-slate-900">
                        {formatPaiseToInr(r.expectedAmountPaise)}
                      </td>
                      <td className="py-3">
                        <span className="rounded-full bg-stone-100 px-2.5 py-0.5 text-[10px] font-bold text-slate-800">
                          {r.status}
                        </span>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
};
