import React, { useCallback, useEffect, useState } from 'react';
import {
  CheckCircle2,
  Copy,
  Layers,
  Loader2,
  MailCheck,
  Plus,
  RefreshCw,
  Shield,
  UserCheck,
  UserPlus,
  UserX,
  Users,
} from 'lucide-react';
import { supportOrgConfigApi, tenantAgentApi, tenantTeamApi } from '../../services/workspaceApi';
import type {
  DepartmentDto,
  SeatQuotaSummaryDto,
  TenantAgentSummaryDto,
  TenantQueueSnapshotDto,
  TenantTeamDetailDto,
} from '../../types/workspace';

interface Props {
  canManageUsers: boolean;
  canManageTeams: boolean;
}

export const TeamAndAgentManagementPanel: React.FC<Props> = ({
  canManageUsers,
  canManageTeams,
}) => {
  const [quota, setQuota] = useState<SeatQuotaSummaryDto | null>(null);
  const [agents, setAgents] = useState<TenantAgentSummaryDto[]>([]);
  const [teams, setTeams] = useState<TenantTeamDetailDto[]>([]);
  const [departments, setDepartments] = useState<DepartmentDto[]>([]);
  const [queues, setQueues] = useState<TenantQueueSnapshotDto | null>(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [roleFilter, setRoleFilter] = useState('ALL');
  const [banner, setBanner] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  // Invite Member modal state
  const [inviteOpen, setInviteOpen] = useState(false);
  const [invName, setInvName] = useState('');
  const [invEmail, setInvEmail] = useState('');
  const [invRole, setInvRole] = useState<'SUPPORT_AGENT' | 'SUPERVISOR' | 'SUPPORT_MANAGER'>('SUPPORT_AGENT');
  const [invTeamId, setInvTeamId] = useState('');
  const [invEmpCode, setInvEmpCode] = useState('');
  const [invLanguages, setInvLanguages] = useState('en');
  const [generatedInviteUrl, setGeneratedInviteUrl] = useState<string | null>(null);
  const [copiedInvite, setCopiedInvite] = useState(false);

  // Create Team form
  const [showCreateTeam, setShowCreateTeam] = useState(false);
  const [teamName, setTeamName] = useState('');
  const [teamDeptId, setTeamDeptId] = useState('');
  const [teamSupervisorId, setTeamSupervisorId] = useState('');
  const [teamStrategy, setTeamStrategy] = useState('LEAST_LOADED');
  const [teamCategories, setTeamCategories] = useState('');

  // Assign Member to Team selector per team card
  const [addMemberMap, setAddMemberMap] = useState<Record<string, string>>({});

  const loadAll = useCallback(async () => {
    setLoading(true);
    try {
      const [qRes, aRes, tRes, dRes, qSnapRes] = await Promise.all([
        tenantAgentApi.getQuota().catch(() => null),
        tenantAgentApi.listAgents({ role: roleFilter, size: 100 }).catch(() => null),
        tenantTeamApi.listTeams().catch(() => null),
        supportOrgConfigApi.listDepartments().catch(() => null),
        tenantTeamApi.getQueues().catch(() => null),
      ]);
      if (qRes?.data) setQuota(qRes.data);
      if (aRes?.data) setAgents(aRes.data.content);
      if (tRes?.data) setTeams(tRes.data);
      if (dRes?.data) {
        setDepartments(dRes.data);
        if (!teamDeptId && dRes.data[0]) setTeamDeptId(dRes.data[0].id);
      }
      if (qSnapRes?.data) setQueues(qSnapRes.data);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed loading team directory' });
    } finally {
      setLoading(false);
    }
  }, [roleFilter]);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  const handleInviteSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    setBanner(null);
    setGeneratedInviteUrl(null);
    try {
      const res = await tenantAgentApi.inviteAgent({
        fullName: invName.trim(),
        email: invEmail.trim(),
        roleCode: invRole,
        teamId: invTeamId || undefined,
        employeeCode: invEmpCode.trim() || undefined,
        supportedLanguages: invLanguages.trim() || 'en',
      });
      const fullUrl = res.data.invitationUrl ? `${window.location.origin}${res.data.invitationUrl}` : null;
      setGeneratedInviteUrl(fullUrl);
      setBanner({
        type: 'ok',
        text: `Invited ${res.data.fullName} (${res.data.employeeCode || 'EMP'}) as ${res.data.roleCode}. Used seats: ${res.data.usedAgentSeats}/${res.data.maxAgentSeats}.`,
      });
      setInvName('');
      setInvEmail('');
      setInvEmpCode('');
      await loadAll();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Agent invitation failed' });
    } finally {
      setSaving(false);
    }
  };

  const handleSoftDeactivate = async (agent: TenantAgentSummaryDto) => {
    setSaving(true);
    setBanner(null);
    try {
      await tenantAgentApi.softDeactivate(agent.userId);
      setBanner({
        type: 'ok',
        text: `${agent.fullName} soft-deactivated. Historical tickets & audit logs remain intact.`,
      });
      await loadAll();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Deactivation failed' });
    } finally {
      setSaving(false);
    }
  };

  const handleReactivate = async (agent: TenantAgentSummaryDto) => {
    setSaving(true);
    setBanner(null);
    try {
      await tenantAgentApi.updateStatus(agent.userId, 'ACTIVE');
      setBanner({ type: 'ok', text: `${agent.fullName} reactivated.` });
      await loadAll();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Reactivation failed' });
    } finally {
      setSaving(false);
    }
  };

  const handleResendInvite = async (agent: TenantAgentSummaryDto) => {
    setSaving(true);
    setBanner(null);
    try {
      const res = await tenantAgentApi.resendInvite(agent.userId);
      const url = res.data.invitationUrl ? `${window.location.origin}${res.data.invitationUrl}` : null;
      if (url) {
        setGeneratedInviteUrl(url);
        setInviteOpen(true);
      }
      setBanner({ type: 'ok', text: `Fresh invitation generated for ${agent.email}.` });
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed resending invitation' });
    } finally {
      setSaving(false);
    }
  };

  const handleCreateTeam = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!teamDeptId) return;
    setSaving(true);
    setBanner(null);
    try {
      await tenantTeamApi.createTeam({
        departmentId: teamDeptId,
        name: teamName.trim(),
        routingStrategy: teamStrategy,
        supervisorId: teamSupervisorId || undefined,
        categoryCodes: teamCategories.trim() || undefined,
      });
      setTeamName('');
      setTeamCategories('');
      setShowCreateTeam(false);
      setBanner({ type: 'ok', text: `Created team '${teamName.trim()}' cleanly.` });
      await loadAll();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed creating team' });
    } finally {
      setSaving(false);
    }
  };

  const supervisors = agents.filter(
    (a) => a.status === 'ACTIVE' && ['SUPERVISOR', 'SUPPORT_MANAGER', 'ORG_ADMIN'].includes(a.roleCode)
  );

  return (
    <div className="space-y-6">
      {banner && (
        <div
          className={`flex items-center gap-2 rounded-xl border px-4 py-3 text-xs ${
            banner.type === 'ok'
              ? 'border-emerald-200 bg-emerald-50 text-emerald-950'
              : 'border-red-200 bg-red-50 text-red-900'
          }`}
        >
          <CheckCircle2 className="h-4 w-4 shrink-0" />
          <span>{banner.text}</span>
        </div>
      )}

      {/* Phase 3: Agent Quota & Member Directory */}
      <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <div className="flex items-center gap-2">
              <Users className="h-4 w-4 text-slate-800" />
              <h2 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                Organization Team Directory &amp; Invitations
              </h2>
            </div>
            {quota && (
              <p className="mt-1 text-xs text-slate-600">
                Seats Used: <strong>{quota.usedSeats}/{quota.maxAgentSeats}</strong> ({quota.availableSeats}{' '}
                available on <strong>{quota.planCode}</strong> · {quota.activeAgents} active,{' '}
                {quota.pendingInvitations} pending invite)
              </p>
            )}
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={loadAll}
              className="inline-flex items-center gap-1 rounded-xl border border-stone-300 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-stone-50"
            >
              <RefreshCw className="h-3.5 w-3.5" />
              <span>Refresh</span>
            </button>
            {canManageUsers && (
              <button
                type="button"
                onClick={() => {
                  setInviteOpen((v) => !v);
                  setGeneratedInviteUrl(null);
                }}
                className="inline-flex items-center gap-1.5 rounded-xl bg-slate-900 px-3.5 py-2 text-xs font-semibold text-white hover:bg-slate-800"
              >
                <UserPlus className="h-3.5 w-3.5" />
                <span>Invite Agent / Supervisor</span>
              </button>
            )}
          </div>
        </div>

        {/* Invite Form */}
        {inviteOpen && canManageUsers && (
          <form onSubmit={handleInviteSubmit} className="mt-4 space-y-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
              <input
                type="text"
                required
                placeholder="Full Name (e.g. Rahul Verma)"
                value={invName}
                onChange={(e) => setInvName(e.target.value)}
                className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs"
              />
              <input
                type="email"
                required
                placeholder="Work Email (e.g. rahul@abc.com)"
                value={invEmail}
                onChange={(e) => setInvEmail(e.target.value)}
                className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs"
              />
              <select
                value={invRole}
                onChange={(e) => setInvRole(e.target.value as 'SUPPORT_AGENT' | 'SUPERVISOR' | 'SUPPORT_MANAGER')}
                className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs font-semibold"
              >
                <option value="SUPPORT_AGENT">SUPPORT_AGENT</option>
                <option value="SUPERVISOR">SUPERVISOR</option>
                <option value="SUPPORT_MANAGER">SUPPORT_MANAGER</option>
              </select>
              <select
                value={invTeamId}
                onChange={(e) => setInvTeamId(e.target.value)}
                className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs"
              >
                <option value="">Assign Support Team (optional)</option>
                {teams.map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.name}
                  </option>
                ))}
              </select>
              <input
                type="text"
                placeholder="Employee Code (optional, auto)"
                value={invEmpCode}
                onChange={(e) => setInvEmpCode(e.target.value.toUpperCase())}
                className="rounded-lg border border-stone-300 bg-white px-3 py-2 font-mono text-xs"
              />
              <input
                type="text"
                placeholder="Languages (e.g. en,hi,ta)"
                value={invLanguages}
                onChange={(e) => setInvLanguages(e.target.value)}
                className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs"
              />
            </div>

            {generatedInviteUrl && (
              <div className="rounded-lg border border-blue-200 bg-blue-50 p-3">
                <p className="text-[11px] font-bold text-slate-900">Member Activation Link (72h Expiry)</p>
                <div className="mt-1.5 flex items-center gap-2">
                  <input
                    type="text"
                    readOnly
                    value={generatedInviteUrl}
                    className="w-full rounded border border-blue-200 bg-white px-2.5 py-1 font-mono text-[11px]"
                  />
                  <button
                    type="button"
                    onClick={() => {
                      navigator.clipboard.writeText(generatedInviteUrl);
                      setCopiedInvite(true);
                    }}
                    className="inline-flex shrink-0 items-center gap-1 rounded bg-slate-900 px-2.5 py-1 text-[11px] font-semibold text-white"
                  >
                    <Copy className="h-3 w-3" />
                    <span>{copiedInvite ? 'Copied' : 'Copy'}</span>
                  </button>
                </div>
              </div>
            )}

            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setInviteOpen(false)}
                className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700"
              >
                Close
              </button>
              <button
                type="submit"
                disabled={saving}
                className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-4 py-1.5 text-xs font-semibold text-white disabled:opacity-50"
              >
                {saving && <Loader2 className="h-3 w-3 animate-spin" />}
                <span>Send Member Invitation</span>
              </button>
            </div>
          </form>
        )}

        {/* Role filter tabs: Agents / Supervisors / Managers */}
        <div className="mt-4 flex flex-wrap items-center gap-1.5">
          {[
            { id: 'ALL', label: 'All Members' },
            { id: 'SUPPORT_AGENT', label: 'Agents' },
            { id: 'SUPERVISOR', label: 'Supervisors' },
            { id: 'SUPPORT_MANAGER', label: 'Managers' },
            { id: 'ORG_ADMIN', label: 'Admins' },
          ].map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => setRoleFilter(tab.id)}
              className={`rounded-lg px-2.5 py-1 text-[11px] font-bold transition ${
                roleFilter === tab.id
                  ? 'bg-slate-900 text-white'
                  : 'border border-stone-200 bg-white text-slate-600 hover:bg-stone-50'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>

        {/* Directory Table */}
        <div className="mt-4 overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead>
              <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
                <th className="pb-2 pr-3">Employee</th>
                <th className="pb-2 pr-3">Role &amp; Team</th>
                <th className="pb-2 pr-3">Availability &amp; Load</th>
                <th className="pb-2 pr-3">Status</th>
                {canManageUsers && <th className="pb-2 text-right">Actions</th>}
              </tr>
            </thead>
            <tbody className="divide-y divide-stone-100">
              {loading && agents.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-6 text-center text-slate-500">
                    Loading support agents &amp; supervisors...
                  </td>
                </tr>
              ) : agents.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-6 text-center text-slate-500">
                    No members match this role filter.
                  </td>
                </tr>
              ) : (
                agents.map((a) => (
                  <tr key={a.userId}>
                    <td className="py-2.5 pr-3">
                      <p className="font-semibold text-slate-900">
                        {a.fullName}{' '}
                        {a.employeeCode && (
                          <span className="ml-1 font-mono text-[10px] text-slate-500">({a.employeeCode})</span>
                        )}
                      </p>
                      <p className="text-[11px] text-slate-500">{a.email}</p>
                    </td>
                    <td className="py-2.5 pr-3">
                      <span className="font-mono text-[10px] font-bold text-slate-800">{a.roleCode}</span>
                      <p className="text-[11px] text-slate-500">{a.teamName || 'Unassigned team'}</p>
                    </td>
                    <td className="py-2.5 pr-3">
                      <span
                        className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                          a.availabilityStatus === 'AVAILABLE'
                            ? 'bg-emerald-100 text-emerald-900'
                            : a.availabilityStatus === 'BUSY'
                              ? 'bg-amber-100 text-amber-900'
                              : 'bg-stone-200 text-slate-700'
                        }`}
                      >
                        {a.availabilityStatus}
                      </span>
                      <span className="ml-1.5 text-[11px] text-slate-600">
                        {a.activeTicketCount}/{a.maxConcurrentTickets} tkt · lang:{a.supportedLanguages}
                      </span>
                    </td>
                    <td className="py-2.5 pr-3">
                      <span
                        className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                          a.status === 'ACTIVE'
                            ? 'bg-emerald-100 text-emerald-900'
                            : a.status === 'PENDING_INVITE'
                              ? 'bg-blue-100 text-blue-900'
                              : 'bg-red-100 text-red-900'
                        }`}
                      >
                        {a.status}
                      </span>
                    </td>
                    {canManageUsers && (
                      <td className="py-2.5 text-right">
                        <div className="inline-flex flex-wrap justify-end gap-1.5">
                          {a.status === 'PENDING_INVITE' && (
                            <button
                              type="button"
                              onClick={() => handleResendInvite(a)}
                              className="inline-flex items-center gap-1 rounded border border-blue-200 bg-blue-50 px-2 py-1 text-[10px] font-semibold text-blue-900"
                            >
                              <MailCheck className="h-3 w-3" />
                              <span>Resend Invite</span>
                            </button>
                          )}
                          {a.status !== 'DEACTIVATED' ? (
                            <button
                              type="button"
                              onClick={() => handleSoftDeactivate(a)}
                              className="inline-flex items-center gap-1 rounded border border-red-200 bg-red-50 px-2 py-1 text-[10px] font-semibold text-red-900"
                            >
                              <UserX className="h-3 w-3" />
                              <span>Deactivate</span>
                            </button>
                          ) : (
                            <button
                              type="button"
                              onClick={() => handleReactivate(a)}
                              className="inline-flex items-center gap-1 rounded border border-emerald-200 bg-emerald-50 px-2 py-1 text-[10px] font-semibold text-emerald-900"
                            >
                              <UserCheck className="h-3 w-3" />
                              <span>Reactivate</span>
                            </button>
                          )}
                        </div>
                      </td>
                    )}
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* Phase 4 & 5: Teams, Supervisors, Memberships & Queues */}
      <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <Layers className="h-4 w-4 text-slate-800" />
            <div>
              <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                Support Teams, Supervisors &amp; Queue Routing
              </h3>
              <p className="text-xs text-slate-500">
                Map categories (e.g. ORDER, PAYMENT, RETURNS, TECHNICAL) to specialized teams and routing strategies.
              </p>
            </div>
          </div>
          {canManageTeams && (
            <button
              type="button"
              onClick={() => setShowCreateTeam((v) => !v)}
              className="inline-flex items-center gap-1.5 rounded-xl bg-slate-900 px-3.5 py-2 text-xs font-semibold text-white hover:bg-slate-800"
            >
              <Plus className="h-3.5 w-3.5" />
              <span>Create Support Team</span>
            </button>
          )}
        </div>

        {queues && (
          <div className="mt-3 flex flex-wrap gap-3 text-xs">
            <span className="rounded-lg border border-stone-200 bg-[#FAF9F6] px-3 py-1.5 font-semibold text-slate-800">
              Open Queue Tickets: <strong>{queues.totalOpenTickets}</strong>
            </span>
            <span className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-1.5 font-semibold text-amber-950">
              Unassigned Waiting: <strong>{queues.unassignedCount}</strong>
            </span>
          </div>
        )}

        {showCreateTeam && canManageTeams && (
          <form onSubmit={handleCreateTeam} className="mt-4 space-y-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
              <input
                type="text"
                required
                placeholder="Team Name (e.g. Payment Support)"
                value={teamName}
                onChange={(e) => setTeamName(e.target.value)}
                className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs"
              />
              <select
                value={teamDeptId}
                onChange={(e) => setTeamDeptId(e.target.value)}
                className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs"
              >
                {departments.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.name} ({d.code})
                  </option>
                ))}
              </select>
              <select
                value={teamStrategy}
                onChange={(e) => setTeamStrategy(e.target.value)}
                className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs font-semibold"
              >
                <option value="LEAST_LOADED">LEAST_LOADED</option>
                <option value="ROUND_ROBIN">ROUND_ROBIN</option>
                <option value="SKILL_BASED">SKILL_BASED</option>
                <option value="PRIORITY_BASED">PRIORITY_BASED</option>
                <option value="MANUAL">MANUAL</option>
              </select>
              <select
                value={teamSupervisorId}
                onChange={(e) => setTeamSupervisorId(e.target.value)}
                className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs"
              >
                <option value="">Assign Supervisor (optional)</option>
                {supervisors.map((s) => (
                  <option key={s.userId} value={s.userId}>
                    {s.fullName} ({s.roleCode})
                  </option>
                ))}
              </select>
              <input
                type="text"
                placeholder="Category Codes (e.g. BILLING,PAYMENT,REFUND)"
                value={teamCategories}
                onChange={(e) => setTeamCategories(e.target.value.toUpperCase())}
                className="sm:col-span-2 rounded-lg border border-stone-300 bg-white px-3 py-2 font-mono text-xs"
              />
            </div>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setShowCreateTeam(false)}
                className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={saving}
                className="rounded-lg bg-slate-900 px-4 py-1.5 text-xs font-semibold text-white"
              >
                Create Team
              </button>
            </div>
          </form>
        )}

        <div className="mt-4 grid grid-cols-1 gap-4 md:grid-cols-2">
          {teams.map((team) => {
            const nonMembers = agents.filter(
              (a) => a.status !== 'DEACTIVATED' && !team.members.some((m) => m.agentId === a.userId)
            );
            return (
              <div key={team.id} className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <h4 className="font-semibold text-slate-900">{team.name}</h4>
                    <p className="text-[11px] text-slate-500">
                      {team.departmentName} · Strategy: <strong>{team.routingStrategy}</strong>
                      {team.categoryCodes ? ` · Categories: ${team.categoryCodes}` : ''}
                    </p>
                    <p className="mt-0.5 flex items-center gap-1 text-[11px] text-slate-600">
                      <Shield className="h-3 w-3 text-slate-500" />
                      <span>Supervisor: {team.supervisorName || 'Not assigned'}</span>
                    </p>
                  </div>
                  <span className="rounded-full bg-white px-2.5 py-0.5 text-[10px] font-bold text-slate-800 border border-stone-200">
                    {team.availableMemberCount}/{team.memberCount} avail · {team.openQueueTickets} open
                  </span>
                </div>

                <div className="mt-3 space-y-1">
                  {team.members.map((m) => (
                    <div
                      key={m.agentId}
                      className="flex items-center justify-between rounded-lg bg-white px-2.5 py-1.5 text-[11px] border border-stone-200/80"
                    >
                      <span>
                        <strong>{m.fullName}</strong> ({m.roleCode}) · {m.availabilityStatus}
                      </span>
                      {canManageTeams && (
                        <button
                          type="button"
                          onClick={async () => {
                            await tenantTeamApi.removeMember(team.id, m.agentId);
                            await loadAll();
                          }}
                          className="text-[10px] font-semibold text-red-700 hover:underline"
                        >
                          Remove
                        </button>
                      )}
                    </div>
                  ))}
                  {team.members.length === 0 && (
                    <p className="text-[11px] italic text-slate-400">No agents assigned to this team yet.</p>
                  )}
                </div>

                {canManageTeams && nonMembers.length > 0 && (
                  <div className="mt-3 flex gap-1.5">
                    <select
                      value={addMemberMap[team.id] || ''}
                      onChange={(e) => setAddMemberMap((p) => ({ ...p, [team.id]: e.target.value }))}
                      className="flex-1 rounded-lg border border-stone-300 bg-white px-2 py-1 text-[11px]"
                    >
                      <option value="">Add member to team...</option>
                      {nonMembers.map((nm) => (
                        <option key={nm.userId} value={nm.userId}>
                          {nm.fullName} ({nm.roleCode})
                        </option>
                      ))}
                    </select>
                    <button
                      type="button"
                      disabled={!addMemberMap[team.id]}
                      onClick={async () => {
                        const agentId = addMemberMap[team.id];
                        if (!agentId) return;
                        await tenantTeamApi.addMember(team.id, agentId);
                        setAddMemberMap((p) => ({ ...p, [team.id]: '' }));
                        await loadAll();
                      }}
                      className="rounded-lg bg-slate-900 px-3 py-1 text-[11px] font-semibold text-white disabled:opacity-40"
                    >
                      Add
                    </button>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
};
