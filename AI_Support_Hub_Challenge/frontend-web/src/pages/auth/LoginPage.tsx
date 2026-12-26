import React, { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { AlertTriangle, ArrowRight, Building2, KeyRound, Loader2, Shield } from 'lucide-react';
import { authApi } from '../../services/apiClient';
import { useAuthSession } from '../../store/authSession';
import { getDashboardPathForSession } from '../../utils/roleRouting';

type LoginMode = 'TENANT' | 'PLATFORM';

export const LoginPage: React.FC = () => {
  const navigate = useNavigate();
  const { saveSession } = useAuthSession();

  const [mode, setMode] = useState<LoginMode>('TENANT');
  const [tenantKey, setTenantKey] = useState<string>('');
  const [email, setEmail] = useState<string>('');
  const [password, setPassword] = useState<string>('');
  const [loading, setLoading] = useState<boolean>(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    setLoading(true);
    try {
      if (mode === 'PLATFORM') {
        const res = await authApi.platformLogin(email, password);
        saveSession(res.data);
        navigate(getDashboardPathForSession(res.data));
      } else {
        const res = await authApi.login(tenantKey, email, password);
        saveSession(res.data);
        navigate(getDashboardPathForSession(res.data));
      }
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Authentication failed.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="mx-auto flex min-h-[82vh] max-w-md flex-col justify-center px-4 py-12">
      <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm sm:p-8">
        <div className="flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-stone-100 text-slate-900">
            {mode === 'PLATFORM' ? <Shield className="h-5 w-5 text-emerald-700" /> : <KeyRound className="h-5 w-5" />}
          </div>
          <div>
            <h1 className="font-['Plus_Jakarta_Sans'] text-lg font-bold text-slate-900">
              {mode === 'PLATFORM' ? 'Platform Control Plane' : 'Organization Workspace'}
            </h1>
            <p className="text-xs text-slate-600">
              {mode === 'PLATFORM'
                ? 'Sign in as Platform Admin, Operations, Billing, or Support Staff'
                : 'Sign in to your organization support workspace & credit wallet'}
            </p>
          </div>
        </div>

        {/* Mode Switcher */}
        <div className="mt-5 grid grid-cols-2 gap-1.5 rounded-xl border border-stone-200 bg-stone-100/70 p-1">
          <button
            type="button"
            onClick={() => {
              setMode('TENANT');
              setErrorMsg(null);
            }}
            className={`inline-flex items-center justify-center gap-1.5 rounded-lg py-2 text-xs font-semibold transition ${
              mode === 'TENANT'
                ? 'bg-white text-slate-900 shadow-sm'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <Building2 className="h-3.5 w-3.5" />
            <span>Organization</span>
          </button>
          <button
            type="button"
            onClick={() => {
              setMode('PLATFORM');
              setErrorMsg(null);
            }}
            className={`inline-flex items-center justify-center gap-1.5 rounded-lg py-2 text-xs font-semibold transition ${
              mode === 'PLATFORM'
                ? 'bg-white text-slate-900 shadow-sm'
                : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            <Shield className="h-3.5 w-3.5" />
            <span>Platform Admin</span>
          </button>
        </div>

        {errorMsg && (
          <div className="mt-4 flex items-start gap-2.5 rounded-xl border border-red-200 bg-red-50 p-3.5 text-xs text-red-900">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-red-700" />
            <span>{errorMsg}</span>
          </div>
        )}

        <form onSubmit={handleSubmit} className="mt-5 space-y-4">
          {mode === 'TENANT' && (
            <div>
              <label className="block text-xs font-bold text-slate-800">Workspace Identifier</label>
              <input
                type="text"
                required
                placeholder="e.g. acme_commerce"
                value={tenantKey}
                onChange={(e) => setTenantKey(e.target.value.toLowerCase())}
                className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3.5 py-2.5 font-mono text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
              />
            </div>
          )}

          <div>
            <label className="block text-xs font-bold text-slate-800">Work Email</label>
            <input
              type="email"
              required
              placeholder={mode === 'PLATFORM' ? 'superadmin@edesk.io' : 'admin@acmecommerce.in'}
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
            />
          </div>

          <div>
            <label className="block text-xs font-bold text-slate-800">Password</label>
            <input
              type="password"
              required
              placeholder="••••••••••••"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
            />
          </div>

          <button
            type="submit"
            disabled={loading}
            className="flex w-full items-center justify-center gap-2 rounded-xl bg-slate-900 px-5 py-3 text-xs font-semibold text-white transition hover:bg-slate-800 disabled:opacity-50"
          >
            {loading ? (
              <>
                <Loader2 className="h-4 w-4 animate-spin" />
                <span>Signing In...</span>
              </>
            ) : (
              <>
                <span>
                  {mode === 'PLATFORM' ? 'Sign In to Platform Console' : 'Sign In to Workspace'}
                </span>
                <ArrowRight className="h-4 w-4" />
              </>
            )}
          </button>
        </form>

        <div className="mt-5 rounded-xl border border-stone-200 bg-[#FAF9F6] px-3.5 py-2.5 text-[11px] text-slate-600">
          Protected by Zero-Trust <span className="font-semibold text-slate-800">HttpOnly</span> cookies
          with 15-minute access tokens and rotating refresh tokens.
        </div>

        {mode === 'TENANT' && (
          <div className="mt-5 border-t border-stone-200 pt-4 text-center text-xs text-slate-600">
            Setting up a new organization?{' '}
            <Link to="/onboarding" className="font-bold text-slate-900 underline underline-offset-4">
              Start Onboarding →
            </Link>
          </div>
        )}
      </div>
    </div>
  );
};
