import React, { useEffect, useState } from 'react';
import { AlertTriangle, CheckCircle2, Loader2, Shield, UserPlus, Users } from 'lucide-react';
import { platformIamApi } from '../../services/apiClient';
import type {
  PlatformRbacCatalogResponseDto,
  PlatformUserDetailDto,
  PlatformUserSummaryDto,
} from '../../types/api';

interface Props {
  canManageUsers: boolean;
}

export const PlatformUsersRbacTab: React.FC<Props> = ({ canManageUsers }) => {
  const [catalog, setCatalog] = useState<PlatformRbacCatalogResponseDto | null>(null);
  const [users, setUsers] = useState<PlatformUserSummaryDto[]>([]);
  const [selectedUser, setSelectedUser] = useState<PlatformUserDetailDto | null>(null);
  const [loading, setLoading] = useState<boolean>(true);
  const [saving, setSaving] = useState<boolean>(false);
  const [banner, setBanner] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  // Create form state
  const [showCreate, setShowCreate] = useState<boolean>(false);
  const [newFullName, setNewFullName] = useState<string>('');
  const [newEmail, setNewEmail] = useState<string>('');
  const [newPassword, setNewPassword] = useState<string>('');
  const [newRoleCode, setNewRoleCode] = useState<string>('PLATFORM_OPERATIONS_ADMIN');
  const [newCheckedFuncs, setNewCheckedFuncs] = useState<Set<string>>(new Set());

  // Edit access state
  const [editRoleCode, setEditRoleCode] = useState<string>('');
  const [editStatus, setEditStatus] = useState<'ACTIVE' | 'SUSPENDED'>('ACTIVE');
  const [editCheckedFuncs, setEditCheckedFuncs] = useState<Set<string>>(new Set());

  const loadData = async () => {
    setLoading(true);
    try {
      const [catRes, usrRes] = await Promise.all([
        platformIamApi.getRbacCatalog(),
        platformIamApi.listUsers(0, 50),
      ]);
      setCatalog(catRes.data);
      setUsers(usrRes.data.content);
      const defaultRole = catRes.data.roles.find((r) => r.roleCode === 'PLATFORM_OPERATIONS_ADMIN');
      if (defaultRole) {
        setNewCheckedFuncs(new Set(defaultRole.defaultFunctionalities));
      }
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to load RBAC catalog.' });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  const getRoleDefaults = (roleCode: string): Set<string> => {
    const role = catalog?.roles.find((r) => r.roleCode === roleCode);
    return new Set(role?.defaultFunctionalities ?? []);
  };

  const computeGrantsAndRevokes = (roleCode: string, checked: Set<string>) => {
    const defaults = getRoleDefaults(roleCode);
    const grantedFunctionalities = Array.from(checked).filter((c) => !defaults.has(c));
    const revokedFunctionalities = Array.from(defaults).filter((c) => !checked.has(c));
    return { grantedFunctionalities, revokedFunctionalities };
  };

  const handleOpenUserDetail = async (userId: string) => {
    setBanner(null);
    try {
      const res = await platformIamApi.getUserDetail(userId);
      setSelectedUser(res.data);
      setEditRoleCode(res.data.roleCode);
      setEditStatus(res.data.status);
      setEditCheckedFuncs(new Set(res.data.effectiveFunctionalities));
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to load user detail.' });
    }
  };

  const handleCreateUser = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    setBanner(null);
    try {
      const { grantedFunctionalities, revokedFunctionalities } = computeGrantsAndRevokes(
        newRoleCode,
        newCheckedFuncs
      );
      await platformIamApi.createUser({
        fullName: newFullName,
        email: newEmail,
        password: newPassword,
        roleCode: newRoleCode,
        grantedFunctionalities,
        revokedFunctionalities,
      });
      setShowCreate(false);
      setNewFullName('');
      setNewEmail('');
      setNewPassword('');
      setBanner({ type: 'ok', text: `Created platform user ${newEmail} with custom functionality matrix.` });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to create user.' });
    } finally {
      setSaving(false);
    }
  };

  const handleSaveUserAccess = async () => {
    if (!selectedUser) return;
    setSaving(true);
    setBanner(null);
    try {
      const { grantedFunctionalities, revokedFunctionalities } = computeGrantsAndRevokes(
        editRoleCode,
        editCheckedFuncs
      );
      const res = await platformIamApi.updateUserAccess(selectedUser.id, {
        roleCode: editRoleCode,
        status: editStatus,
        grantedFunctionalities,
        revokedFunctionalities,
      });
      setSelectedUser(res.data);
      setEditCheckedFuncs(new Set(res.data.effectiveFunctionalities));
      setBanner({
        type: 'ok',
        text: `Updated access for ${res.data.email}. Refresh tokens revoked so new permissions apply immediately.`,
      });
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
        <Loader2 className="h-4 w-4 animate-spin text-slate-900" />
        <span>Loading platform users and functionality matrix...</span>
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
          {banner.type === 'ok' ? (
            <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-700" />
          ) : (
            <AlertTriangle className="h-4 w-4 shrink-0 text-red-700" />
          )}
          <span>{banner.text}</span>
        </div>
      )}

      {/* Header + Create Button */}
      <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <Users className="h-4 w-4 text-slate-800" />
            <div>
              <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                Platform Users, Roles &amp; Granular Functionalities
              </h3>
              <p className="text-xs text-slate-500">
                Assign a base role and grant or revoke individual cross-role functionalities per user.
              </p>
            </div>
          </div>
          {canManageUsers && (
            <button
              type="button"
              onClick={() => setShowCreate((prev) => !prev)}
              className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3.5 py-2 text-xs font-semibold text-white hover:bg-slate-800"
            >
              <UserPlus className="h-3.5 w-3.5" />
              <span>{showCreate ? 'Close Form' : 'Create Platform User'}</span>
            </button>
          )}
        </div>

        {/* Create User Form with Interactive Functionality Matrix */}
        {showCreate && catalog && (
          <form onSubmit={handleCreateUser} className="mt-5 space-y-4 rounded-xl border border-stone-200 bg-[#FAF9F6] p-5">
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
              <div>
                <label className="text-[11px] font-bold text-slate-700">Full Name</label>
                <input
                  required
                  value={newFullName}
                  onChange={(e) => setNewFullName(e.target.value)}
                  placeholder="Priya Nair"
                  className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs"
                />
              </div>
              <div>
                <label className="text-[11px] font-bold text-slate-700">Work Email</label>
                <input
                  type="email"
                  required
                  value={newEmail}
                  onChange={(e) => setNewEmail(e.target.value)}
                  placeholder="ops@edesk.io"
                  className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs"
                />
              </div>
              <div>
                <label className="text-[11px] font-bold text-slate-700">Initial Password</label>
                <input
                  type="password"
                  required
                  minLength={8}
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  placeholder="Min 8 characters"
                  className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs"
                />
              </div>
              <div>
                <label className="text-[11px] font-bold text-slate-700">Base Platform Role</label>
                <select
                  value={newRoleCode}
                  onChange={(e) => {
                    const nextRole = e.target.value;
                    setNewRoleCode(nextRole);
                    setNewCheckedFuncs(getRoleDefaults(nextRole));
                  }}
                  className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs font-semibold"
                >
                  {catalog.roles.map((r) => (
                    <option key={r.roleCode} value={r.roleCode}>
                      {r.displayName}
                    </option>
                  ))}
                </select>
              </div>
            </div>

            <div>
              <p className="text-xs font-bold text-slate-800">
                Allowed Functionalities ({newCheckedFuncs.size} selected — check/uncheck to Grant or Revoke beyond role defaults)
              </p>
              <div className="mt-2.5 grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3">
                {catalog.functionalities.map((fn) => {
                  const isChecked = newCheckedFuncs.has(fn.code);
                  const isDefault = getRoleDefaults(newRoleCode).has(fn.code);
                  return (
                    <label
                      key={fn.code}
                      className={`flex cursor-pointer items-start gap-2 rounded-lg border p-2.5 text-xs ${
                        isChecked ? 'border-slate-900 bg-white' : 'border-stone-200 bg-stone-50/70'
                      }`}
                    >
                      <input
                        type="checkbox"
                        checked={isChecked}
                        onChange={(e) => {
                          const next = new Set(newCheckedFuncs);
                          if (e.target.checked) next.add(fn.code);
                          else next.delete(fn.code);
                          setNewCheckedFuncs(next);
                        }}
                        className="mt-0.5 accent-slate-900"
                      />
                      <div>
                        <p className="font-semibold text-slate-900">{fn.displayName}</p>
                        <p className="text-[10px] text-slate-500">
                          {fn.moduleName}
                          {isChecked && !isDefault && ' · +GRANT override'}
                          {!isChecked && isDefault && ' · -REVOKE override'}
                        </p>
                      </div>
                    </label>
                  );
                })}
              </div>
            </div>

            <div className="flex justify-end gap-2">
              <button
                type="submit"
                disabled={saving}
                className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
              >
                {saving ? 'Creating...' : 'Create User & Save Access'}
              </button>
            </div>
          </form>
        )}

        {/* Users Table */}
        <div className="mt-5 overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead>
              <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
                <th className="pb-2.5 pr-4">User</th>
                <th className="pb-2.5 pr-4">Base Role</th>
                <th className="pb-2.5 pr-4">Effective Access</th>
                <th className="pb-2.5 pr-4">Status</th>
                <th className="pb-2.5">Action</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-stone-100">
              {users.map((u) => (
                <tr key={u.id}>
                  <td className="py-3 pr-4">
                    <p className="font-semibold text-slate-900">{u.fullName}</p>
                    <p className="text-[11px] text-slate-500">{u.email}</p>
                  </td>
                  <td className="py-3 pr-4 font-mono text-[11px] font-semibold text-slate-800">{u.roleCode}</td>
                  <td className="py-3 pr-4 text-slate-700">
                    {u.effectiveFunctionalityCount} functionalities
                    {u.customOverrideCount > 0 && (
                      <span className="ml-1.5 rounded-full bg-amber-100 px-2 py-0.5 text-[10px] font-bold text-amber-900">
                        {u.customOverrideCount} override(s)
                      </span>
                    )}
                  </td>
                  <td className="py-3 pr-4">
                    <span
                      className={`rounded-full px-2.5 py-0.5 text-[10px] font-bold ${
                        u.status === 'ACTIVE' ? 'bg-emerald-100 text-emerald-800' : 'bg-red-100 text-red-800'
                      }`}
                    >
                      {u.status}
                    </span>
                  </td>
                  <td className="py-3">
                    <button
                      type="button"
                      onClick={() => handleOpenUserDetail(u.id)}
                      className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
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

      {/* Selected User Role & Functionality Override Drawer/Card */}
      {selectedUser && catalog && (
        <div className="rounded-2xl border border-slate-900 bg-white p-6 shadow-sm">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-stone-200 pb-4">
            <div className="flex items-center gap-2">
              <Shield className="h-4 w-4 text-emerald-700" />
              <div>
                <h4 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                  Access Matrix: {selectedUser.fullName} ({selectedUser.email})
                </h4>
                <p className="text-[11px] text-slate-500">
                  Changes immediately revoke existing refresh tokens so updated permissions apply cleanly.
                </p>
              </div>
            </div>
            <button
              type="button"
              onClick={() => setSelectedUser(null)}
              className="rounded-lg border border-stone-200 px-2.5 py-1 text-xs font-semibold text-slate-600"
            >
              Close
            </button>
          </div>

          <div className="mt-4 grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label className="text-[11px] font-bold text-slate-700">Base Role</label>
              <select
                disabled={!canManageUsers}
                value={editRoleCode}
                onChange={(e) => {
                  const nextRole = e.target.value;
                  setEditRoleCode(nextRole);
                  setEditCheckedFuncs(getRoleDefaults(nextRole));
                }}
                className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs font-semibold"
              >
                {catalog.roles.map((r) => (
                  <option key={r.roleCode} value={r.roleCode}>
                    {r.displayName}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="text-[11px] font-bold text-slate-700">Account Status</label>
              <select
                disabled={!canManageUsers}
                value={editStatus}
                onChange={(e) => setEditStatus(e.target.value as 'ACTIVE' | 'SUSPENDED')}
                className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs font-semibold"
              >
                <option value="ACTIVE">ACTIVE</option>
                <option value="SUSPENDED">SUSPENDED</option>
              </select>
            </div>
          </div>

          <div className="mt-4 grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3">
            {catalog.functionalities.map((fn) => {
              const isChecked = editCheckedFuncs.has(fn.code);
              const isDefault = getRoleDefaults(editRoleCode).has(fn.code);
              return (
                <label
                  key={fn.code}
                  className={`flex cursor-pointer items-start gap-2 rounded-lg border p-2.5 text-xs ${
                    isChecked ? 'border-emerald-700 bg-emerald-50/40' : 'border-stone-200 bg-stone-50'
                  }`}
                >
                  <input
                    type="checkbox"
                    disabled={!canManageUsers}
                    checked={isChecked}
                    onChange={(e) => {
                      const next = new Set(editCheckedFuncs);
                      if (e.target.checked) next.add(fn.code);
                      else next.delete(fn.code);
                      setEditCheckedFuncs(next);
                    }}
                    className="mt-0.5 accent-slate-900"
                  />
                  <div>
                    <p className="font-semibold text-slate-900">{fn.displayName}</p>
                    <p className="text-[10px] text-slate-500">
                      {fn.moduleName}
                      {isChecked && !isDefault && ' · +GRANT override'}
                      {!isChecked && isDefault && ' · -REVOKE override'}
                    </p>
                  </div>
                </label>
              );
            })}
          </div>

          {canManageUsers && (
            <div className="mt-5 flex justify-end">
              <button
                type="button"
                disabled={saving}
                onClick={handleSaveUserAccess}
                className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
              >
                {saving ? 'Saving...' : 'Save Role & Functionality Overrides'}
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
