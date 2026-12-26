import type { AuthSessionResponseDto } from '../types/api';

export type WorkspaceRoleMode = 'ADMIN' | 'MANAGER' | 'SUPERVISOR' | 'AGENT';

const ADMIN_ROLES = new Set([
  'ORG_ADMIN',
  'AI_CONFIG_ADMIN',
  'INTEGRATION_ADMIN',
  'KNOWLEDGE_MANAGER',
]);

export function getPrimaryRole(session: AuthSessionResponseDto | null): string {
  if (!session || !session.roles || session.roles.length === 0) return '';
  return session.roles[0].toUpperCase();
}

export function getDashboardPathForSession(session: AuthSessionResponseDto | null): string {
  if (!session) return '/login';
  if (session.userScope === 'PLATFORM') return '/platform';

  const role = getPrimaryRole(session);
  if (ADMIN_ROLES.has(role)) return '/admin/dashboard';
  if (role === 'SUPPORT_MANAGER') return '/manager/dashboard';
  if (role === 'SUPERVISOR') return '/supervisor/dashboard';
  if (role === 'SUPPORT_AGENT') return '/agent/dashboard';
  return '/admin/dashboard';
}

export function getWorkspaceLabelForMode(mode: WorkspaceRoleMode): {
  title: string;
  subtitle: string;
  badge: string;
} {
  switch (mode) {
    case 'MANAGER':
      return {
        title: 'Support Manager Dashboard',
        subtitle: 'Teams, support queues, SLAs, escalations, and operational transcripts',
        badge: 'SUPPORT_MANAGER',
      };
    case 'SUPERVISOR':
      return {
        title: 'Supervisor Dashboard',
        subtitle: 'Live queue oversight, AI high-risk approvals, and escalation management',
        badge: 'SUPERVISOR',
      };
    case 'AGENT':
      return {
        title: 'Support Agent Workspace',
        subtitle: 'Assigned tickets, live customer takeovers, and omnichannel replies',
        badge: 'SUPPORT_AGENT',
      };
    case 'ADMIN':
    default:
      return {
        title: 'Organization Dashboard',
        subtitle: 'Governance, AI configuration, channels, integrations, and staff RBAC',
        badge: 'ORG_ADMIN',
      };
  }
}

export function canAccessWorkspaceMode(
  session: AuthSessionResponseDto | null,
  mode: WorkspaceRoleMode
): boolean {
  if (!session || session.userScope !== 'TENANT') return false;
  const role = getPrimaryRole(session);
  if (role === 'ORG_ADMIN') return true;
  if (mode === 'ADMIN') return ADMIN_ROLES.has(role);
  if (mode === 'MANAGER') return role === 'SUPPORT_MANAGER';
  if (mode === 'SUPERVISOR') return role === 'SUPERVISOR' || role === 'SUPPORT_MANAGER';
  if (mode === 'AGENT') {
    return role === 'SUPPORT_AGENT' || role === 'SUPERVISOR' || role === 'SUPPORT_MANAGER';
  }
  return false;
}
