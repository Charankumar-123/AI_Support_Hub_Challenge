import { useEffect, useState } from 'react';
import type { AuthSessionResponseDto } from '../types/api';

const EVENT_NAME = 'edesk-auth-session-change';

/**
 * Zero-Trust In-Memory Session Store.
 * NEVER persists JWT access/refresh tokens to localStorage or sessionStorage.
 * Authentication state is backed exclusively by HttpOnly cookies verified by the backend
 * via GET /api/v1/auth/me (with silent refresh rotation on 401).
 */
let currentSession: AuthSessionResponseDto | null = null;
let sessionHydrated = false;

export function getAuthSession(): AuthSessionResponseDto | null {
  return currentSession;
}

export function isSessionHydrated(): boolean {
  return sessionHydrated;
}

export function setAuthSession(session: AuthSessionResponseDto | null): void {
  currentSession = session;
  sessionHydrated = true;
  window.dispatchEvent(new Event(EVENT_NAME));
}

export function clearAuthSession(): void {
  currentSession = null;
  sessionHydrated = true;
  window.dispatchEvent(new Event(EVENT_NAME));
}

/**
 * Checks non-sensitive UI hint cookie ('edesk_session_active=1') set alongside HttpOnly auth cookies.
 * Prevents unauthenticated visitors from firing unnecessary /auth/me or /auth/refresh calls.
 */
export function hasSessionHintCookie(): boolean {
  if (typeof document === 'undefined') return false;
  return document.cookie.split(';').some((c) => c.trim() === 'edesk_session_active=1');
}

export function hasFunctionality(
  session: AuthSessionResponseDto | null,
  code: string
): boolean {
  if (!session) return false;
  return session.functionalities?.includes(code) ?? false;
}

export function hasAnyFunctionality(
  session: AuthSessionResponseDto | null,
  codes: string[]
): boolean {
  if (!session) return false;
  return codes.some((c) => session.functionalities?.includes(c));
}

export function useAuthSession() {
  const [session, setSession] = useState<AuthSessionResponseDto | null>(() => currentSession);
  const [hydrated, setHydrated] = useState<boolean>(() => sessionHydrated);

  useEffect(() => {
    const sync = () => {
      setSession(currentSession);
      setHydrated(sessionHydrated);
    };
    window.addEventListener(EVENT_NAME, sync);
    return () => window.removeEventListener(EVENT_NAME, sync);
  }, []);

  return {
    session,
    hydrated,
    saveSession: setAuthSession,
    clearSession: clearAuthSession,
    hasFunctionality: (code: string) => hasFunctionality(session, code),
    hasAnyFunctionality: (codes: string[]) => hasAnyFunctionality(session, codes),
  };
}
