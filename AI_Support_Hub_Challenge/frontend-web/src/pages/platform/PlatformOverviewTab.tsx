import React, { useEffect, useState } from 'react';
import { Activity, AlertTriangle, CheckCircle2, Loader2, RefreshCw, Server } from 'lucide-react';
import { platformOpsApi } from '../../services/apiClient';
import type { PlatformOverviewDto, SagaSummaryDto } from '../../types/api';
import { PlatformAiEngineCard } from './PlatformAiEngineCard';
import { PlatformVoiceEngineCard } from './PlatformVoiceEngineCard';

interface Props {
  canViewHealth: boolean;
  canViewSagas: boolean;
  canRetrySagas: boolean;
  canManageAiEngine?: boolean;
}

export const PlatformOverviewTab: React.FC<Props> = ({
  canViewHealth,
  canViewSagas,
  canRetrySagas,
  canManageAiEngine = false,
}) => {
  const [overview, setOverview] = useState<PlatformOverviewDto | null>(null);
  const [sagas, setSagas] = useState<SagaSummaryDto[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [retryingId, setRetryingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [streamStatus, setStreamStatus] = useState<'connecting' | 'live' | 'reconnecting'>('connecting');

  const loadData = async (forceRefresh = false) => {
    setLoading(true);
    setError(null);
    try {
      const promises: Promise<void>[] = [];
      if (canViewHealth) {
        promises.push(
          platformOpsApi.getOverview(forceRefresh).then((res) => {
            setOverview(res.data);
          })
        );
      }
      if (canViewSagas) {
        promises.push(
          platformOpsApi.listSagas(0, 20, forceRefresh).then((res) => {
            setSagas(res.data.content);
          })
        );
      }
      await Promise.all(promises);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load platform operations.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, [canViewHealth, canViewSagas]);

  useEffect(() => {
    if (!canViewHealth) {
      return;
    }
    setStreamStatus('connecting');
    const es = new EventSource(platformOpsApi.getHealthStreamUrl(), { withCredentials: true });

    es.onopen = () => {
      setStreamStatus('live');
    };

    es.addEventListener('health-update', (evt) => {
      try {
        const parsed = JSON.parse((evt as MessageEvent).data) as {
          services?: PlatformOverviewDto['discoveredServices'];
          checkedAtUtc?: string;
        };
        setStreamStatus('live');
        if (Array.isArray(parsed.services)) {
          setOverview((prev) =>
            prev
              ? {
                  ...prev,
                  discoveredServices: parsed.services!,
                  checkedAtUtc: parsed.checkedAtUtc || prev.checkedAtUtc,
                }
              : prev
          );
        }
      } catch {
        // Ignore malformed SSE frames
      }
    });

    es.addEventListener('heartbeat', (evt) => {
      try {
        const parsed = JSON.parse((evt as MessageEvent).data) as { checkedAtUtc?: string };
        setStreamStatus('live');
        if (parsed.checkedAtUtc) {
          setOverview((prev) => (prev ? { ...prev, checkedAtUtc: parsed.checkedAtUtc! } : prev));
        }
      } catch {
        // Ignore malformed heartbeat
      }
    });

    es.onerror = () => {
      setStreamStatus('reconnecting');
    };

    return () => {
      es.close();
    };
  }, [canViewHealth]);

  const handleRetry = async (registrationId: string) => {
    setRetryingId(registrationId);
    setError(null);
    try {
      await platformOpsApi.retrySaga(registrationId);
      await loadData();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Saga retry failed.');
    } finally {
      setRetryingId(null);
    }
  };

  if (loading) {
    return (
      <div className="flex items-center gap-2 py-12 text-xs text-slate-600">
        <Loader2 className="h-4 w-4 animate-spin text-slate-900" />
        <span>Loading live operations telemetry...</span>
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

      {canViewHealth && <PlatformAiEngineCard canManageEngine={canManageAiEngine} />}
      {canViewHealth && <PlatformVoiceEngineCard canManageEngine={canManageAiEngine} />}

      {overview && (
        <>
          <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
            {[
              { label: 'Active Tenants', value: overview.activeTenants, sub: `${overview.totalTenants} total` },
              { label: 'Suspended Tenants', value: overview.suspendedTenants, sub: 'Restricted access' },
              { label: 'Onboarding Requests', value: overview.totalRegistrations, sub: `${overview.pendingOrFailedSagas} non-complete sagas` },
              { label: 'Platform Staff Users', value: overview.totalPlatformUsers, sub: 'Control plane IAM' },
            ].map((kpi) => (
              <div key={kpi.label} className="rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
                <p className="text-[11px] font-bold uppercase tracking-wider text-slate-500">{kpi.label}</p>
                <p className="mt-2 font-['Plus_Jakarta_Sans'] text-2xl font-extrabold text-slate-900 tabular-nums">
                  {kpi.value}
                </p>
                <p className="mt-1 text-xs text-slate-500">{kpi.sub}</p>
              </div>
            ))}
          </div>

          <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2.5">
                <Server className="h-4 w-4 text-emerald-700" />
                <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                  Eureka Service Discovery Health
                </h3>
                <span
                  className={`inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-[10px] font-bold ${
                    streamStatus === 'live'
                      ? 'bg-emerald-50 text-emerald-800'
                      : 'bg-amber-50 text-amber-800'
                  }`}
                >
                  <span
                    className={`h-1.5 w-1.5 rounded-full ${
                      streamStatus === 'live' ? 'animate-pulse bg-emerald-600' : 'bg-amber-500'
                    }`}
                  />
                  {streamStatus === 'live'
                    ? 'Live Stream'
                    : streamStatus === 'connecting'
                    ? 'Connecting...'
                    : 'Reconnecting...'}
                </span>
              </div>
              <button
                type="button"
                onClick={() => loadData(true)}
                className="inline-flex items-center gap-1.5 rounded-lg border border-stone-200 bg-[#FAF9F6] px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-stone-100"
              >
                <RefreshCw className="h-3.5 w-3.5" />
                <span>Refresh</span>
              </button>
            </div>
            {streamStatus === 'reconnecting' && (
              <div className="mt-3 flex items-center gap-2 rounded-xl border border-red-200 bg-red-50 px-3.5 py-2.5 text-xs text-red-900">
                <AlertTriangle className="h-4 w-4 shrink-0 text-red-700" />
                <span>
                  Control plane stream disconnected — API Gateway or Core Platform Service may be down. Showing last known state while auto-reconnecting...
                </span>
              </div>
            )}
            <div className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
              {overview.discoveredServices.length === 0 ? (
                <p className="text-xs text-slate-500">No Eureka instances currently reported.</p>
              ) : (
                overview.discoveredServices.map((svc) => {
                  const isStale = streamStatus === 'reconnecting';
                  const isUp = svc.status?.toUpperCase() === 'UP' && svc.instanceCount > 0;
                  return (
                    <div
                      key={svc.serviceId}
                      className={`rounded-xl border p-3.5 transition ${
                        isStale
                          ? 'border-amber-200 bg-amber-50/40 opacity-75'
                          : isUp
                          ? 'border-stone-200 bg-[#FAF9F6]'
                          : 'border-red-200 bg-red-50/50'
                      }`}
                    >
                      <div className="flex items-center justify-between">
                        <span className="font-mono text-xs font-bold text-slate-900">{svc.serviceId}</span>
                        <span
                          className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10px] font-bold ${
                            isStale
                              ? 'bg-amber-100 text-amber-900'
                              : isUp
                              ? 'bg-emerald-100 text-emerald-800'
                              : 'bg-red-100 text-red-800'
                          }`}
                        >
                          {isStale ? (
                            <AlertTriangle className="h-3 w-3" />
                          ) : isUp ? (
                            <CheckCircle2 className="h-3 w-3" />
                          ) : (
                            <AlertTriangle className="h-3 w-3" />
                          )}
                          {isStale ? 'STALE' : `${isUp ? 'UP' : 'DOWN'} (${svc.instanceCount})`}
                        </span>
                      </div>
                      <p className="mt-1.5 truncate font-mono text-[11px] text-slate-500">
                        {svc.endpoints.join(', ') || 'No live instances'}
                      </p>
                    </div>
                  );
                })
              )}
            </div>
          </div>
        </>
      )}

      {canViewSagas && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="flex items-center gap-2">
            <Activity className="h-4 w-4 text-slate-800" />
            <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
              Tenant Provisioning Saga Logs
            </h3>
          </div>
          <div className="mt-4 overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
                  <th className="pb-2.5 pr-4">Tenant Schema</th>
                  <th className="pb-2.5 pr-4">Saga Status</th>
                  <th className="pb-2.5 pr-4">DB Readiness</th>
                  <th className="pb-2.5 pr-4">Retries</th>
                  <th className="pb-2.5">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {sagas.length === 0 ? (
                  <tr>
                    <td colSpan={5} className="py-6 text-center text-slate-500">
                      No provisioning sagas recorded yet.
                    </td>
                  </tr>
                ) : (
                  sagas.map((saga) => (
                    <tr key={saga.id}>
                      <td className="py-3 pr-4 font-mono font-semibold text-slate-900">{saga.tenantSchema}</td>
                      <td className="py-3 pr-4">
                        <span
                          className={`rounded-full px-2.5 py-0.5 text-[10px] font-bold ${
                            saga.sagaStatus === 'COMPLETED'
                              ? 'bg-emerald-100 text-emerald-800'
                              : 'bg-amber-100 text-amber-900'
                          }`}
                        >
                          {saga.sagaStatus}
                        </span>
                      </td>
                      <td className="py-3 pr-4 text-[11px] text-slate-600">
                        Core: {saga.coreSchemaReady ? 'OK' : 'Pending'} · AI: {saga.aiSchemaReady ? 'OK' : 'Pending'} ·
                        Int: {saga.integrationSchemaReady ? 'OK' : 'Pending'}
                      </td>
                      <td className="py-3 pr-4 tabular-nums text-slate-700">{saga.retryCount}</td>
                      <td className="py-3">
                        {canRetrySagas && saga.sagaStatus !== 'COMPLETED' && saga.paymentAndWalletCommitted ? (
                          <button
                            type="button"
                            disabled={retryingId === saga.registrationId}
                            onClick={() => handleRetry(saga.registrationId)}
                            className="inline-flex items-center gap-1 rounded-lg bg-slate-900 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
                          >
                            <RefreshCw className="h-3 w-3" />
                            <span>{retryingId === saga.registrationId ? 'Retrying...' : 'Retry Saga'}</span>
                          </button>
                        ) : (
                          <span className="text-[11px] text-slate-400">—</span>
                        )}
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
