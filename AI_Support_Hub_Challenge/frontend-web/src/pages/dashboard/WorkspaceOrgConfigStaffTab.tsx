import React, { useEffect, useState } from 'react';
import { AlertTriangle, Building2, CheckCircle2, Clock, FileText, Loader2, Shield, UserPlus, Users } from 'lucide-react';
import { supportOrgConfigApi, tenantIamApi } from '../../services/workspaceApi';
import { AgentRosterSettingsPanel } from '../../components/workspace/AgentRosterSettingsPanel';
import { TeamAndAgentManagementPanel } from '../../components/workspace/TeamAndAgentManagementPanel';
import type {
  AuditLogSummaryDto,
  DepartmentDto,
  RetentionPolicyDto,
  SlaPolicyDto,
  SupportTeamDto,
  TenantRbacCatalogDto,
  TenantUserDetailDto,
  TenantUserSummaryDto,
} from '../../types/workspace';

interface Props {
  canViewUsers: boolean;
  canManageUsers: boolean;
  canManageDepts: boolean;
  canManageSla: boolean;
  canViewAudit: boolean;
}

export const WorkspaceOrgConfigStaffTab: React.FC<Props> = ({
  canViewUsers,
  canManageUsers,
  canManageDepts,
  canManageSla,
  canViewAudit,
}) => {
  const [catalog, setCatalog] = useState<TenantRbacCatalogDto | null>(null);
  const [users, setUsers] = useState<TenantUserSummaryDto[]>([]);
  const [selectedUser, setSelectedUser] = useState<TenantUserDetailDto | null>(null);
  const [departments, setDepartments] = useState<DepartmentDto[]>([]);
  const [teams, setTeams] = useState<SupportTeamDto[]>([]);
  const [slas, setSlas] = useState<SlaPolicyDto[]>([]);
  const [retention, setRetention] = useState<RetentionPolicyDto>({
    ticketRetentionDays: 365,
    auditLogRetentionDays: 730,
    attachmentRetentionDays: 180,
    piiMaskingEnabled: true,
  });
  const [auditLogs, setAuditLogs] = useState<AuditLogSummaryDto[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [saving, setSaving] = useState<boolean>(false);
  const [banner, setBanner] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  // Create staff form
  const [showCreateUser, setShowCreateUser] = useState<boolean>(false);
  const [uName, setUName] = useState<string>('');
  const [uEmail, setUEmail] = useState<string>('');
  const [uPassword, setUPassword] = useState<string>('');
  const [uRole, setURole] = useState<string>('SUPPORT_AGENT');
  const [uFuncs, setUFuncs] = useState<Set<string>>(new Set());

  // Edit user access
  const [editRole, setEditRole] = useState<string>('');
  const [editStatus, setEditStatus] = useState<'ACTIVE' | 'SUSPENDED'>('ACTIVE');
  const [editFuncs, setEditFuncs] = useState<Set<string>>(new Set());

  // Quick dept create
  const [deptName, setDeptName] = useState<string>('');

  const loadData = async () => {
    setLoading(true);
    try {
      const jobs: Promise<void>[] = [];
      if (canViewUsers || canManageUsers) {
        jobs.push(
          tenantIamApi.getRbacCatalog().then((r) => {
            setCatalog(r.data);
            const def = r.data.roles.find((role) => role.roleCode === 'SUPPORT_AGENT');
            if (def) setUFuncs(new Set(def.defaultFunctionalities));
          })
        );
        jobs.push(tenantIamApi.listUsers(0, 40).then((r) => setUsers(r.data.content)));
      }
      if (canManageDepts || canViewUsers) {
        jobs.push(supportOrgConfigApi.listDepartments().then((r) => setDepartments(r.data)));
      }
      if (canManageDepts) {
        jobs.push(supportOrgConfigApi.listTeams().then((r) => setTeams(r.data)));
      }
      if (canManageSla) {
        jobs.push(supportOrgConfigApi.listSlaPolicies().then((r) => setSlas(r.data)));
      }
      if (canViewAudit) {
        jobs.push(supportOrgConfigApi.listAuditLogs(0, 20).then((r) => setAuditLogs(r.data.content)));
        jobs.push(supportOrgConfigApi.getRetentionPolicy().then((r) => setRetention(r.data)).catch(() => {}));
      }
      await Promise.all(jobs);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to load organization config.' });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, [canViewUsers, canManageUsers, canManageDepts, canManageSla, canViewAudit]);

  const getRoleDefaults = (roleCode: string) =>
    new Set(catalog?.roles.find((r) => r.roleCode === roleCode)?.defaultFunctionalities ?? []);

  const diffOverrides = (roleCode: string, checked: Set<string>) => {
    const defaults = getRoleDefaults(roleCode);
    return {
      grantedFunctionalities: Array.from(checked).filter((c) => !defaults.has(c)),
      revokedFunctionalities: Array.from(defaults).filter((c) => !checked.has(c)),
    };
  };

  const handleCreateUser = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    setBanner(null);
    try {
      const { grantedFunctionalities, revokedFunctionalities } = diffOverrides(uRole, uFuncs);
      await tenantIamApi.createUser({
        fullName: uName,
        email: uEmail,
        password: uPassword,
        roleCode: uRole,
        departmentIds: departments[0] ? [departments[0].id] : [],
        grantedFunctionalities,
        revokedFunctionalities,
      });
      setShowCreateUser(false);
      setUName('');
      setUEmail('');
      setUPassword('');
      setBanner({ type: 'ok', text: `Created staff user ${uEmail} (${uRole}).` });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to create staff user.' });
    } finally {
      setSaving(false);
    }
  };

  const handleSaveUserAccess = async () => {
    if (!selectedUser) return;
    setSaving(true);
    setBanner(null);
    try {
      const { grantedFunctionalities, revokedFunctionalities } = diffOverrides(editRole, editFuncs);
      const res = await tenantIamApi.updateUserAccess(selectedUser.id, {
        roleCode: editRole,
        status: editStatus,
        departmentIds: selectedUser.departmentIds,
        grantedFunctionalities,
        revokedFunctionalities,
      });
      setSelectedUser(res.data);
      setEditFuncs(new Set(res.data.effectiveFunctionalities));
      setBanner({ type: 'ok', text: `Updated access for ${res.data.email}. Active sessions rotated.` });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to update access.' });
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return (
      <div className="flex items-center gap-2 py-12 text-xs text-slate-600">
        <Loader2 className="h-4 w-4 animate-spin" />
        <span>Loading organization staff, teams &amp; SLAs...</span>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      {banner && (
        <div
          className={`flex items-center gap-2 rounded-xl border px-4 py-3 text-xs ${
            banner.type === 'ok'
              ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
              : 'border-red-200 bg-red-50 text-red-900'
          }`}
        >
          {banner.type === 'ok' ? <CheckCircle2 className="h-4 w-4 text-emerald-700" /> : <AlertTriangle className="h-4 w-4 text-red-700" />}
          <span>{banner.text}</span>
        </div>
      )}

      {/* 0. Phase 3 & 4 Interactive Team, Agent Invitations & Queue Panel */}
      {(canViewUsers || canManageUsers || canManageDepts) && (
        <TeamAndAgentManagementPanel canManageUsers={canManageUsers} canManageTeams={canManageDepts} />
      )}

      {/* 1. Tenant Staff Users & Granular Functionality Matrix */}
      {(canViewUsers || canManageUsers) && catalog && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <Users className="h-4 w-4 text-slate-800" />
              <div>
                <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                  Organization Staff, Roles &amp; Granular Functionalities
                </h3>
                <p className="text-xs text-slate-500">
                  Active Seats: <strong className="text-slate-900">{catalog.activeStaffCount} / {catalog.maxAgentSeats}</strong>
                </p>
              </div>
            </div>
            {canManageUsers && (
              <button
                type="button"
                onClick={() => setShowCreateUser((p) => !p)}
                className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3.5 py-2 text-xs font-semibold text-white"
              >
                <UserPlus className="h-3.5 w-3.5" />
                <span>{showCreateUser ? 'Close Form' : 'Add Staff User'}</span>
              </button>
            )}
          </div>

          {showCreateUser && (
            <form onSubmit={handleCreateUser} className="mt-4 space-y-4 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-4">
                <input required placeholder="Full Name" value={uName} onChange={(e) => setUName(e.target.value)} className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs" />
                <input required type="email" placeholder="Work Email" value={uEmail} onChange={(e) => setUEmail(e.target.value)} className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs" />
                <input required type="password" minLength={8} placeholder="Initial Password" value={uPassword} onChange={(e) => setUPassword(e.target.value)} className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs" />
                <select
                  value={uRole}
                  onChange={(e) => {
                    setURole(e.target.value);
                    setUFuncs(getRoleDefaults(e.target.value));
                  }}
                  className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs font-semibold"
                >
                  {catalog.roles.map((r) => (
                    <option key={r.roleCode} value={r.roleCode}>{r.displayName}</option>
                  ))}
                </select>
              </div>
              <div className="grid grid-cols-1 gap-2 sm:grid-cols-3">
                {catalog.functionalities.map((fn) => {
                  const checked = uFuncs.has(fn.code);
                  return (
                    <label key={fn.code} className="flex items-start gap-2 rounded-lg border border-stone-200 bg-white p-2 text-xs">
                      <input
                        type="checkbox"
                        checked={checked}
                        onChange={(e) => {
                          const next = new Set(uFuncs);
                          if (e.target.checked) next.add(fn.code);
                          else next.delete(fn.code);
                          setUFuncs(next);
                        }}
                        className="mt-0.5 accent-slate-900"
                      />
                      <span>
                        <strong className="block text-slate-900">{fn.displayName}</strong>
                        <span className="text-[10px] text-slate-500">{fn.moduleName}</span>
                      </span>
                    </label>
                  );
                })}
              </div>
              <div className="flex justify-end">
                <button type="submit" disabled={saving} className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-semibold text-white">
                  Create Staff User
                </button>
              </div>
            </form>
          )}

          <div className="mt-4 overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
                  <th className="pb-2 pr-3">Staff Member</th>
                  <th className="pb-2 pr-3">Role</th>
                  <th className="pb-2 pr-3">Effective Access</th>
                  <th className="pb-2 pr-3">Status</th>
                  <th className="pb-2">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {users.map((u) => (
                  <tr key={u.id}>
                    <td className="py-2.5 pr-3">
                      <p className="font-semibold text-slate-900">{u.fullName}</p>
                      <p className="text-[11px] text-slate-500">{u.email}</p>
                    </td>
                    <td className="py-2.5 pr-3 font-mono text-[11px] font-semibold text-slate-800">{u.roleCode}</td>
                    <td className="py-2.5 pr-3 text-slate-700">
                      {u.effectiveFunctionalityCount} functionalities
                      {u.customOverrideCount > 0 && (
                        <span className="ml-1.5 rounded-full bg-amber-100 px-2 py-0.5 text-[10px] font-bold text-amber-900">
                          {u.customOverrideCount} override(s)
                        </span>
                      )}
                    </td>
                    <td className="py-2.5 pr-3">
                      <span className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${u.status === 'ACTIVE' ? 'bg-emerald-100 text-emerald-800' : 'bg-red-100 text-red-800'}`}>
                        {u.status}
                      </span>
                    </td>
                    <td className="py-2.5">
                      <button
                        type="button"
                        onClick={async () => {
                          const detail = await tenantIamApi.getUserDetail(u.id);
                          setSelectedUser(detail.data);
                          setEditRole(detail.data.roleCode);
                          setEditStatus(detail.data.status);
                          setEditFuncs(new Set(detail.data.effectiveFunctionalities));
                        }}
                        className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800"
                      >
                        {canManageUsers ? 'Manage Access' : 'Inspect'}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {selectedUser && catalog && (
        <div className="rounded-2xl border border-slate-900 bg-white p-6 shadow-sm">
          <div className="flex items-center justify-between border-b border-stone-200 pb-3">
            <div className="flex items-center gap-2">
              <Shield className="h-4 w-4 text-emerald-700" />
              <h4 className="text-sm font-bold text-slate-900">Access Matrix: {selectedUser.fullName}</h4>
            </div>
            <button type="button" onClick={() => setSelectedUser(null)} className="text-xs font-semibold text-slate-500">Close</button>
          </div>
          <div className="mt-3 grid grid-cols-1 gap-3 sm:grid-cols-2">
            <select
              disabled={!canManageUsers}
              value={editRole}
              onChange={(e) => {
                setEditRole(e.target.value);
                setEditFuncs(getRoleDefaults(e.target.value));
              }}
              className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs font-semibold"
            >
              {catalog.roles.map((r) => (
                <option key={r.roleCode} value={r.roleCode}>{r.displayName}</option>
              ))}
            </select>
            <select
              disabled={!canManageUsers}
              value={editStatus}
              onChange={(e) => setEditStatus(e.target.value as 'ACTIVE' | 'SUSPENDED')}
              className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs font-semibold"
            >
              <option value="ACTIVE">ACTIVE</option>
              <option value="SUSPENDED">SUSPENDED</option>
            </select>
          </div>
          <div className="mt-3 grid grid-cols-1 gap-2 sm:grid-cols-3">
            {catalog.functionalities.map((fn) => (
              <label key={fn.code} className="flex items-start gap-2 rounded-lg border border-stone-200 bg-[#FAF9F6] p-2 text-xs">
                <input
                  type="checkbox"
                  disabled={!canManageUsers}
                  checked={editFuncs.has(fn.code)}
                  onChange={(e) => {
                    const next = new Set(editFuncs);
                    if (e.target.checked) next.add(fn.code);
                    else next.delete(fn.code);
                    setEditFuncs(next);
                  }}
                  className="mt-0.5 accent-slate-900"
                />
                <span>
                  <strong className="block text-slate-900">{fn.displayName}</strong>
                  <span className="text-[10px] text-slate-500">{fn.moduleName}</span>
                </span>
              </label>
            ))}
          </div>
          {canManageUsers && (
            <div className="mt-4 flex justify-end">
              <button type="button" disabled={saving} onClick={handleSaveUserAccess} className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-semibold text-white">
                Save Role &amp; Functionality Overrides
              </button>
            </div>
          )}
        </div>
      )}

      {/* 2. Agent Routing Roster, Skills & Shift Schedules */}
      <AgentRosterSettingsPanel canConfigure={canManageUsers || canManageDepts} />

      {/* 3. Departments, Teams & SLAs */}
      {(canManageDepts || canManageSla) && (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
          {canManageDepts && (
            <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
              <div className="flex items-center gap-2">
                <Building2 className="h-4 w-4 text-slate-800" />
                <h3 className="text-sm font-bold text-slate-900">Departments &amp; Support Teams</h3>
              </div>
              <form
                onSubmit={async (e) => {
                  e.preventDefault();
                  if (!deptName.trim()) return;
                  await supportOrgConfigApi.createDepartment({
                    code: deptName.trim().toUpperCase().replace(/[^A-Z0-9]+/g, '_'),
                    name: deptName.trim(),
                  });
                  setDeptName('');
                  await loadData();
                }}
                className="mt-3 flex gap-2"
              >
                <input
                  placeholder="New Department Name"
                  value={deptName}
                  onChange={(e) => setDeptName(e.target.value)}
                  className="flex-1 rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
                />
                <button type="submit" className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white">Add</button>
              </form>
              <div className="mt-3 space-y-2">
                {departments.map((d) => (
                  <div key={d.id} className="rounded-lg border border-stone-200 bg-[#FAF9F6] px-3 py-2 text-xs">
                    <p className="font-semibold text-slate-900">{d.name} <span className="font-mono text-[10px] text-slate-500">({d.code})</span></p>
                    <p className="text-[11px] text-slate-500">{d.teamCount} support team(s)</p>
                  </div>
                ))}
                {teams.length > 0 && (
                  <p className="pt-2 text-[11px] font-bold uppercase text-slate-500">
                    Routing Teams: {teams.map((t) => `${t.name} (${t.routingStrategy})`).join(' · ')}
                  </p>
                )}
              </div>
            </div>
          )}

          {canManageSla && (
            <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
              <div className="flex items-center gap-2">
                <Clock className="h-4 w-4 text-slate-800" />
                <h3 className="text-sm font-bold text-slate-900">SLA Response &amp; Resolution Targets</h3>
              </div>
              <div className="mt-3 space-y-2">
                {slas.map((s) => (
                  <div key={s.id} className="flex items-center justify-between rounded-lg border border-stone-200 bg-[#FAF9F6] px-3 py-2 text-xs">
                    <div>
                      <span className="font-bold text-slate-900">{s.priority}</span>
                      <p className="text-[11px] text-slate-500">
                        First Response: {s.firstResponseMinutes}m · Resolution: {s.resolutionMinutes}m
                      </p>
                    </div>
                    <button
                      type="button"
                      onClick={async () => {
                        const frt = window.prompt(`First response minutes for ${s.priority}:`, String(s.firstResponseMinutes));
                        if (frt && !Number.isNaN(Number(frt))) {
                          await supportOrgConfigApi.updateSlaPolicy(s.priority, {
                            firstResponseMinutes: Number(frt),
                            resolutionMinutes: s.resolutionMinutes,
                            pauseOnWaitingCustomer: s.pauseOnWaitingCustomer,
                          });
                          await loadData();
                        }
                      }}
                      className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800"
                    >
                      Edit
                    </button>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      )}

      {/* 3. Data Retention & Immutable Tenant Audit Logs */}
      {canViewAudit && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm space-y-5">
          {canManageSla && (
            <div className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h3 className="text-xs font-bold text-slate-900">Data Retention &amp; PII Masking Policy</h3>
                <button
                  type="button"
                  onClick={async () => {
                    const res = await supportOrgConfigApi.updateRetentionPolicy(retention);
                    setRetention(res.data);
                    setBanner({ type: 'ok', text: 'Data retention policy updated.' });
                  }}
                  className="rounded-lg bg-slate-900 px-3 py-1.5 text-[11px] font-semibold text-white"
                >
                  Save Retention Policy
                </button>
              </div>
              <div className="mt-3 grid grid-cols-2 gap-3 text-xs sm:grid-cols-4">
                <label className="block">
                  <span className="text-[10px] font-bold text-slate-500">Ticket Days</span>
                  <input
                    type="number"
                    min={7}
                    value={retention.ticketRetentionDays}
                    onChange={(e) => setRetention((p) => ({ ...p, ticketRetentionDays: Number(e.target.value) || 365 }))}
                    className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-xs"
                  />
                </label>
                <label className="block">
                  <span className="text-[10px] font-bold text-slate-500">Audit Log Days</span>
                  <input
                    type="number"
                    min={30}
                    value={retention.auditLogRetentionDays}
                    onChange={(e) => setRetention((p) => ({ ...p, auditLogRetentionDays: Number(e.target.value) || 730 }))}
                    className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-xs"
                  />
                </label>
                <label className="block">
                  <span className="text-[10px] font-bold text-slate-500">Attachment Days</span>
                  <input
                    type="number"
                    min={7}
                    value={retention.attachmentRetentionDays}
                    onChange={(e) => setRetention((p) => ({ ...p, attachmentRetentionDays: Number(e.target.value) || 180 }))}
                    className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-xs"
                  />
                </label>
                <label className="flex items-center gap-2 pt-4 text-xs font-semibold text-slate-700">
                  <input
                    type="checkbox"
                    checked={retention.piiMaskingEnabled}
                    onChange={(e) => setRetention((p) => ({ ...p, piiMaskingEnabled: e.target.checked }))}
                  />
                  <span>PII Masking Enabled</span>
                </label>
              </div>
            </div>
          )}

          <div>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <FileText className="h-4 w-4 text-slate-800" />
                <h3 className="text-sm font-bold text-slate-900">Immutable Tenant Audit Trail</h3>
              </div>
              <button
                type="button"
                onClick={async () => {
                  const res = await supportOrgConfigApi.exportAuditLogs();
                  const blob = new Blob([JSON.stringify(res.data, null, 2)], { type: 'application/json' });
                  const url = URL.createObjectURL(blob);
                  const a = document.createElement('a');
                  a.href = url;
                  a.download = 'tenant-audit-logs.json';
                  a.click();
                  URL.revokeObjectURL(url);
                }}
                className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
              >
                Export Audit Logs (JSON)
              </button>
            </div>
            <div className="mt-3 space-y-1.5">
              {auditLogs.map((log) => (
                <div key={log.id} className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-stone-100 bg-[#FAF9F6] px-3 py-2 text-xs">
                  <div>
                    <span className="font-mono text-[11px] font-bold text-slate-900">{log.actionType}</span>
                    <span className="ml-2 text-slate-600">{log.details}</span>
                  </div>
                  <span className="font-mono text-[10px] text-slate-500">{log.actorRole}</span>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
