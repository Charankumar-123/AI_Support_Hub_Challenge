import React, { useEffect, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { AlertCircle, ArrowRight, CheckCircle2, KeyRound, Loader2 } from 'lucide-react';
import { authApi } from '../../services/apiClient';
import { useAuthSession } from '../../store/authSession';
import type { InvitationPreviewDto } from '../../types/api';
import { getDashboardPathForSession } from '../../utils/roleRouting';

export const AcceptInvitePage: React.FC = () => {
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token') || '';
  const navigate = useNavigate();
  const { saveSession } = useAuthSession();

  const [preview, setPreview] = useState<InvitationPreviewDto | null>(null);
  const [loading, setLoading] = useState(true);
  const [fullName, setFullName] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  useEffect(() => {
    if (!token) {
      setErrorMsg('Invitation token is missing from the link.');
      setLoading(false);
      return;
    }
    authApi
      .previewInvite(token)
      .then((res) => {
        setPreview(res.data);
        setFullName(res.data.fullName || '');
        if (!res.data.valid) {
          setErrorMsg(`Invitation cannot be accepted (current status: ${res.data.status}).`);
        }
      })
      .catch((err: Error) => setErrorMsg(err.message))
      .finally(() => setLoading(false));
  }, [token]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (password.length < 8) {
      setErrorMsg('Password must be at least 8 characters long.');
      return;
    }
    if (password !== confirmPassword) {
      setErrorMsg('Passwords do not match.');
      return;
    }
    setSubmitting(true);
    setErrorMsg(null);
    try {
      const res = await authApi.acceptInvite({
        token,
        password,
        fullName: fullName.trim() || undefined,
      });
      saveSession(res.data);
      navigate(getDashboardPathForSession(res.data), { replace: true });
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Unable to accept invitation');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="mx-auto max-w-md px-4 py-16">
      <div className="rounded-2xl border border-stone-200 bg-white p-7 shadow-sm">
        <div className="flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-slate-900 text-white">
            <KeyRound className="h-5 w-5" />
          </div>
          <div>
            <h1 className="font-['Plus_Jakarta_Sans'] text-lg font-bold text-slate-900">
              Activate Tenant Admin Account
            </h1>
            <p className="text-xs text-slate-600">
              Complete organization setup and enter your isolated workspace.
            </p>
          </div>
        </div>

        {loading ? (
          <div className="flex items-center justify-center gap-2 py-10 text-xs text-slate-600">
            <Loader2 className="h-4 w-4 animate-spin" />
            <span>Verifying invitation token...</span>
          </div>
        ) : preview ? (
          <div className="mt-5 space-y-4">
            <div className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-4 text-xs">
              <div className="flex items-center justify-between">
                <span className="font-bold text-slate-900">{preview.organizationName}</span>
                <span className="rounded-full bg-emerald-100 px-2.5 py-0.5 font-mono text-[10px] font-bold text-emerald-900">
                  {preview.roleCode}
                </span>
              </div>
              <p className="mt-1 font-mono text-[11px] text-slate-600">
                Workspace: {preview.tenantKey} · Email: {preview.email}
              </p>
            </div>

            {errorMsg && (
              <div className="flex items-start gap-2 rounded-xl border border-red-200 bg-red-50 px-3.5 py-2.5 text-xs text-red-900">
                <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
                <span>{errorMsg}</span>
              </div>
            )}

            {preview.valid && (
              <form onSubmit={handleSubmit} className="space-y-3.5">
                <div>
                  <label className="block text-xs font-bold text-slate-800">Full Name</label>
                  <input
                    type="text"
                    required
                    value={fullName}
                    onChange={(e) => setFullName(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-stone-300 px-3.5 py-2 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                  />
                </div>
                <div>
                  <label className="block text-xs font-bold text-slate-800">Set Password *</label>
                  <input
                    type="password"
                    required
                    minLength={8}
                    placeholder="At least 8 characters"
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-stone-300 px-3.5 py-2 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                  />
                </div>
                <div>
                  <label className="block text-xs font-bold text-slate-800">Confirm Password *</label>
                  <input
                    type="password"
                    required
                    minLength={8}
                    placeholder="Re-enter password"
                    value={confirmPassword}
                    onChange={(e) => setConfirmPassword(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-stone-300 px-3.5 py-2 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
                  />
                </div>
                <button
                  type="submit"
                  disabled={submitting}
                  className="flex w-full items-center justify-center gap-2 rounded-xl bg-slate-900 px-5 py-2.5 text-xs font-semibold text-white hover:bg-slate-800 disabled:opacity-50"
                >
                  {submitting ? (
                    <Loader2 className="h-4 w-4 animate-spin" />
                  ) : (
                    <CheckCircle2 className="h-4 w-4" />
                  )}
                  <span>Activate &amp; Open Organization Dashboard</span>
                  <ArrowRight className="h-3.5 w-3.5" />
                </button>
              </form>
            )}
          </div>
        ) : (
          <div className="mt-5 space-y-4">
            <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-xs text-red-900">
              {errorMsg || 'Invalid invitation link.'}
            </div>
            <Link
              to="/login"
              className="inline-flex w-full items-center justify-center rounded-xl bg-slate-900 px-4 py-2.5 text-xs font-semibold text-white"
            >
              Return to Sign In
            </Link>
          </div>
        )}
      </div>
    </div>
  );
};
