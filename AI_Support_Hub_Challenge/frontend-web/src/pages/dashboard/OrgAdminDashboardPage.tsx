import React, { useEffect, useMemo, useState } from 'react';
import { Link, Navigate } from 'react-router-dom';
import { AgentPresenceBar } from '../../components/workspace/AgentPresenceBar';
import {
  Bot,
  CheckCircle2,
  ExternalLink,
  Inbox,
  LayoutDashboard,
  Loader2,
  Lock,
  MessageSquareText,
  Plug,
  ShieldAlert,
  Users,
  Wallet,
} from 'lucide-react';
import { workspaceApi } from '../../services/apiClient';
import { useAuthSession } from '../../store/authSession';
import type { WorkspaceOverviewResponseDto } from '../../types/api';
import { formatCredits, formatUtcToLocal } from '../../utils/dateAndFormat';
import {
  canAccessWorkspaceMode,
  getDashboardPathForSession,
  getWorkspaceLabelForMode,
  type WorkspaceRoleMode,
} from '../../utils/roleRouting';
import { WorkspaceAiKnowledgeTab } from './WorkspaceAiKnowledgeTab';
import { WorkspaceApprovalsTab } from './WorkspaceApprovalsTab';
import { WorkspaceConversationsTab } from './WorkspaceConversationsTab';
import { WorkspaceIntegrationsChannelsTab } from './WorkspaceIntegrationsChannelsTab';
import { WorkspaceOrgConfigStaffTab } from './WorkspaceOrgConfigStaffTab';
import { WorkspaceTicketsTab } from './WorkspaceTicketsTab';

type WorkspaceTabId = 'overview' | 'conversations' | 'tickets' | 'approvals' | 'ai_kb' | 'integrations' | 'org_staff';

interface OrgWorkspaceProps {
  workspaceMode?: WorkspaceRoleMode;
}

export const OrgAdminDashboardPage: React.FC<OrgWorkspaceProps> = ({ workspaceMode = 'ADMIN' }) => {
  const { session, hydrated, hasFunctionality, hasAnyFunctionality } = useAuthSession();
  const [overview, setOverview] = useState<WorkspaceOverviewResponseDto | null>(null);
  const [loading, setLoading] = useState<boolean>(true);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const sessionUserId = session?.userId;
  const sessionScope = session?.userScope;
  const hasRoleAccess = canAccessWorkspaceMode(session, workspaceMode);
  const roleMeta = getWorkspaceLabelForMode(workspaceMode);

  useEffect(() => {
    if (!sessionUserId || sessionScope !== 'TENANT') return;
    let mounted = true;
    workspaceApi
      .getOverview()
      .then((res) => {
        if (mounted) {
          setOverview(res.data);
          setLoading(false);
        }
      })
      .catch((err: Error) => {
        if (mounted) {
          setErrorMsg(err.message);
          setLoading(false);
        }
      });
    return () => {
      mounted = false;
    };
  }, [sessionUserId, sessionScope]);

  const availableTabs = useMemo(() => {
    const tabs: { id: WorkspaceTabId; label: string; icon: React.ComponentType<{ className?: string }> }[] = [];
    if (hasAnyFunctionality(['ORG_OVERVIEW_VIEW', 'BILLING_WALLET_VIEW'])) {
      tabs.push({ id: 'overview', label: 'Overview', icon: LayoutDashboard });
    }
    if (hasAnyFunctionality(['TENANT_USER_VIEW', 'TENANT_USER_MANAGE', 'DEPT_TEAM_MANAGE', 'SLA_POLICY_MANAGE', 'AUDIT_LOG_VIEW'])) {
      tabs.push({ id: 'org_staff', label: 'Team Management & Settings', icon: Users });
    }
    if (hasAnyFunctionality(['TICKET_QUEUE_VIEW', 'TICKET_WORK_ASSIGNED'])) {
      tabs.push({ id: 'tickets', label: 'Ticket Management', icon: Inbox });
    }
    if (hasAnyFunctionality(['ORG_OVERVIEW_VIEW', 'TICKET_QUEUE_VIEW', 'TICKET_WORK_ASSIGNED'])) {
      tabs.push({ id: 'conversations', label: 'Conversations', icon: MessageSquareText });
    }
    if (hasFunctionality('APPROVAL_QUEUE_MANAGE')) {
      tabs.push({ id: 'approvals', label: 'Supervisor Approvals', icon: ShieldAlert });
    }
    if (hasAnyFunctionality(['AI_CONFIG_VIEW', 'AI_CONFIG_MANAGE', 'TOOL_POLICY_MANAGE', 'KB_DOCUMENT_VIEW', 'KB_DOCUMENT_MANAGE'])) {
      tabs.push({ id: 'ai_kb', label: 'Knowledge Base & AI', icon: Bot });
    }
    if (hasAnyFunctionality(['INTEGRATION_VIEW', 'INTEGRATION_MANAGE', 'ORG_SETTINGS_MANAGE'])) {
      tabs.push({ id: 'integrations', label: 'Channels & Integrations', icon: Plug });
    }
    return tabs;
  }, [session, hasFunctionality, hasAnyFunctionality]);

  const defaultTabForMode: WorkspaceTabId =
    workspaceMode === 'AGENT'
      ? 'conversations'
      : workspaceMode === 'SUPERVISOR'
        ? 'approvals'
        : workspaceMode === 'MANAGER'
          ? 'tickets'
          : 'overview';
  const [activeTab, setActiveTab] = useState<WorkspaceTabId>(defaultTabForMode);
  useEffect(() => {
    setActiveTab(defaultTabForMode);
  }, [workspaceMode]);
  const effectiveTab = availableTabs.some((t) => t.id === activeTab)
    ? activeTab
    : availableTabs[0]?.id ?? 'overview';

  if (!hydrated) {
    return (
      <div className="flex min-h-[75vh] items-center justify-center bg-[#FAF9F6]">
        <div className="flex items-center gap-3 text-sm text-slate-700">
          <Loader2 className="h-5 w-5 animate-spin text-slate-900" />
          <span>Verifying Zero-Trust session...</span>
        </div>
      </div>
    );
  }

  if (!session) return <Navigate to="/login" replace />;
  if (session.userScope === 'PLATFORM') return <Navigate to="/platform" replace />;
  if (!hasRoleAccess) {
    const allowedPath = getDashboardPathForSession(session);
    return (
      <div className="mx-auto max-w-lg px-4 py-16">
        <div className="rounded-2xl border border-amber-200 bg-white p-8 text-center shadow-sm">
          <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-xl bg-amber-100 text-amber-900">
            <Lock className="h-5 w-5" />
          </div>
          <h1 className="mt-4 font-['Plus_Jakarta_Sans'] text-lg font-bold text-slate-900">
            Insufficient Role Privileges
          </h1>
          <p className="mt-2 text-xs text-slate-600">
            Your role (<strong>{session.roles[0]}</strong>) is not authorized for the{' '}
            <strong>{roleMeta.title}</strong>.
          </p>
          <Link
            to={allowedPath}
            className="mt-5 inline-flex items-center justify-center rounded-xl bg-slate-900 px-5 py-2.5 text-xs font-semibold text-white hover:bg-slate-800"
          >
            Go to Your Assigned Dashboard
          </Link>
        </div>
      </div>
    );
  }

  if (loading) {
    return (
      <div className="flex min-h-[75vh] items-center justify-center bg-[#FAF9F6]">
        <div className="flex items-center gap-3 text-sm text-slate-700">
          <Loader2 className="h-5 w-5 animate-spin text-slate-900" />
          <span>Loading {session.organizationName} Workspace...</span>
        </div>
      </div>
    );
  }

  if (errorMsg || !overview) {
    return (
      <div className="mx-auto max-w-2xl px-4 py-16">
        <div className="rounded-2xl border border-red-200 bg-red-50 p-6 text-sm text-red-900">
          Failed to load workspace overview: {errorMsg || 'Unknown error'}
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      {/* Workspace Header */}
      <div className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
        <div>
          <div className="flex flex-wrap items-center gap-2">
            <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 px-2.5 py-0.5 text-[11px] font-bold text-emerald-800">
              <CheckCircle2 className="h-3.5 w-3.5" />
              {overview.organizationStatus}
            </span>
            <span className="rounded-full bg-stone-100 px-2.5 py-0.5 font-mono text-[11px] font-semibold text-slate-700">
              {session.roles[0]}
            </span>
            <span className="rounded-full border border-stone-200 bg-[#FAF9F6] px-2.5 py-0.5 text-[11px] font-semibold text-slate-600">
              {session.functionalities.length} Active Functionalities
            </span>
          </div>
          <h1 className="mt-2 font-['Plus_Jakarta_Sans'] text-xl font-extrabold text-slate-900 sm:text-2xl">
            {overview.organizationName} · {roleMeta.title}
          </h1>
          <p className="mt-0.5 text-xs text-slate-600">
            {roleMeta.subtitle} · Signed in as <strong className="text-slate-900">{session.fullName}</strong> ({session.email}) · Plan:{' '}
            <strong>{overview.planCode}</strong> ({overview.billingCycle})
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <Link
            to={`/support/${overview.tenantKey}`}
            className="inline-flex items-center gap-1.5 rounded-xl border border-stone-300 bg-[#FAF9F6] px-3.5 py-2 text-xs font-semibold text-slate-900 hover:bg-stone-100"
          >
            <span>Customer Support Page</span>
            <ExternalLink className="h-3.5 w-3.5" />
          </Link>
        </div>
      </div>

      <AgentPresenceBar onOpenTakeoverQueue={() => setActiveTab('conversations')} />

      {/* Functionality-Gated Sidebar + Active Panel */}
      <div className="mt-6 grid grid-cols-1 gap-6 lg:grid-cols-12">
        <aside className="lg:col-span-3">
          <nav className="space-y-1.5 rounded-2xl border border-stone-200 bg-white p-3 shadow-sm">
            {availableTabs.map((tab) => {
              const Icon = tab.icon;
              const isActive = effectiveTab === tab.id;
              return (
                <button
                  key={tab.id}
                  type="button"
                  onClick={() => setActiveTab(tab.id)}
                  className={`flex w-full items-center gap-2.5 rounded-xl px-3.5 py-2.5 text-left text-xs font-semibold transition ${
                    isActive
                      ? 'bg-slate-900 text-white'
                      : 'text-slate-700 hover:bg-stone-100 hover:text-slate-900'
                  }`}
                >
                  <Icon className="h-4 w-4 shrink-0" />
                  <span>{tab.label}</span>
                </button>
              );
            })}
          </nav>
        </aside>

        <main className="lg:col-span-9">
          {effectiveTab === 'overview' && (
            <div className="space-y-6">
              <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
                {hasFunctionality('BILLING_WALLET_VIEW') && (
                  <div className="rounded-2xl border border-emerald-200 bg-emerald-50/60 p-5">
                    <div className="flex items-center justify-between">
                      <span className="text-[11px] font-bold uppercase text-emerald-900">Voice Minute Credits</span>
                      <Wallet className="h-4 w-4 text-emerald-700" />
                    </div>
                    <p className="mt-2 font-['Plus_Jakarta_Sans'] text-2xl font-extrabold text-emerald-950 tabular-nums">
                      {formatCredits(overview.availableCredits)}
                    </p>
                    <p className="mt-1 text-xs text-emerald-800">
                      1 Credit = 1 Voice Min (Pro-Rata) · Text &amp; Tools Free
                    </p>
                  </div>
                )}
                <div className="rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
                  <span className="text-[11px] font-bold uppercase text-slate-500">Subscription Tier</span>
                  <p className="mt-2 font-['Plus_Jakarta_Sans'] text-2xl font-extrabold text-slate-900">
                    {overview.planCode}
                  </p>
                  <p className="mt-1 text-xs text-slate-600">
                    Up to {overview.maxAgentSeats} agent seats · Renews {formatUtcToLocal(overview.currentPeriodEndUtc)}
                  </p>
                </div>
                <div className="rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
                  <span className="text-[11px] font-bold uppercase text-slate-500">Data Isolation Status</span>
                  <p className="mt-2 font-mono text-sm font-bold text-slate-900">{overview.tenantSchema}</p>
                  <p className="mt-1 text-xs text-slate-600">
                    {overview.provisionedDepartmentsCount} Departments · {overview.provisionedSlaPoliciesCount} SLAs
                  </p>
                </div>
              </div>

              {hasFunctionality('BILLING_WALLET_VIEW') && (
                <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
                  <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                    Recent Credit Wallet Ledger
                  </h3>
                  <div className="mt-4 overflow-x-auto">
                    <table className="w-full text-left text-xs">
                      <thead>
                        <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
                          <th className="pb-2 pr-3">Entry Type</th>
                          <th className="pb-2 pr-3">Description</th>
                          <th className="pb-2 pr-3">Credits</th>
                          <th className="pb-2">Balance After</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-stone-100">
                        {overview.recentLedgerEntries.map((entry) => (
                          <tr key={entry.id}>
                            <td className="py-2.5 pr-3 font-mono text-[11px] font-bold text-emerald-800">
                              {entry.entryType}
                            </td>
                            <td className="py-2.5 pr-3 text-slate-700">{entry.description}</td>
                            <td
                              className={`py-2.5 pr-3 font-bold tabular-nums ${
                                entry.creditDelta < 0 ? 'text-amber-800' : 'text-emerald-700'
                              }`}
                            >
                              {entry.creditDelta >= 0 ? `+${formatCredits(entry.creditDelta)}` : formatCredits(entry.creditDelta)}
                            </td>
                            <td className="py-2.5 font-semibold tabular-nums text-slate-900">
                              {formatCredits(entry.balanceAfter)}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              )}
            </div>
          )}

          {effectiveTab === 'conversations' && <WorkspaceConversationsTab />}

          {effectiveTab === 'tickets' && (
            <WorkspaceTicketsTab canWorkTickets={hasFunctionality('TICKET_WORK_ASSIGNED')} />
          )}

          {effectiveTab === 'approvals' && <WorkspaceApprovalsTab />}

          {effectiveTab === 'ai_kb' && (
            <WorkspaceAiKnowledgeTab
              organizationName={overview.organizationName}
              industryType={overview.industryType}
              tenantKey={overview.tenantKey}
              canViewAi={hasFunctionality('AI_CONFIG_VIEW')}
              canManageAi={hasFunctionality('AI_CONFIG_MANAGE')}
              canManageTools={hasFunctionality('TOOL_POLICY_MANAGE')}
              canViewKb={hasFunctionality('KB_DOCUMENT_VIEW')}
              canManageKb={hasFunctionality('KB_DOCUMENT_MANAGE')}
            />
          )}

          {effectiveTab === 'integrations' && (
            <WorkspaceIntegrationsChannelsTab
              tenantKey={overview.tenantKey}
              canViewIntegrations={hasFunctionality('INTEGRATION_VIEW')}
              canManageIntegrations={hasFunctionality('INTEGRATION_MANAGE')}
              canManageChannels={hasFunctionality('ORG_SETTINGS_MANAGE')}
            />
          )}

          {effectiveTab === 'org_staff' && (
            <WorkspaceOrgConfigStaffTab
              canViewUsers={hasFunctionality('TENANT_USER_VIEW')}
              canManageUsers={hasFunctionality('TENANT_USER_MANAGE')}
              canManageDepts={hasFunctionality('DEPT_TEAM_MANAGE')}
              canManageSla={hasFunctionality('SLA_POLICY_MANAGE')}
              canViewAudit={hasFunctionality('AUDIT_LOG_VIEW')}
            />
          )}
        </main>
      </div>
    </div>
  );
};
