import React, { useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { ArrowRight, Code2, LayoutDashboard, LogOut, Menu, Shield, X } from 'lucide-react';
import { authApi } from '../services/apiClient';
import { useAuthSession } from '../store/authSession';
import { getDashboardPathForSession } from '../utils/roleRouting';

export const Navbar: React.FC = () => {
  const { session } = useAuthSession();
  const location = useLocation();
  const navigate = useNavigate();
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const isLanding = location.pathname === '/';
  const isDevelopers = location.pathname === '/developers';
  const isPlatformUser = session?.userScope === 'PLATFORM';
  const consolePath = getDashboardPathForSession(session);
  const consoleLabel = isPlatformUser
    ? 'Platform Console'
    : session?.organizationName || 'Workspace';

  const handleLogout = async () => {
    await authApi.logout();
    setMobileMenuOpen(false);
    navigate('/');
  };

  const handleAnchorNav = (hash: string) => {
    setMobileMenuOpen(false);
    if (!isLanding) {
      navigate(`/${hash}`);
    }
  };

  return (
    <header className="sticky top-0 z-40 border-b border-stone-200/90 bg-[#FAF9F6]/95 backdrop-blur-md">
      <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
        <div className="flex h-16 items-center justify-between gap-4">
          {/* Left Zone: Brand Logo */}
          <div className="flex shrink-0 items-center lg:w-56">
            <Link
              to="/"
              onClick={() => setMobileMenuOpen(false)}
              className="group inline-flex items-center gap-2.5"
            >
              <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-slate-900 font-['Plus_Jakarta_Sans'] text-xs font-extrabold tracking-tight text-white shadow-sm transition group-hover:bg-slate-800">
                ED
              </div>
              <div className="flex flex-col">
                <span className="font-['Plus_Jakarta_Sans'] text-base font-bold leading-none tracking-tight text-slate-900">
                  E-Desk
                </span>
                <span className="mt-0.5 text-[11px] font-medium leading-none text-slate-500">
                  Support Operations
                </span>
              </div>
            </Link>
          </div>

          {/* Center Zone: Pill Navigation */}
          <nav
            aria-label="Primary Navigation"
            className="hidden lg:flex lg:flex-1 lg:items-center lg:justify-center"
          >
            <div className="inline-flex items-center gap-1 rounded-xl border border-stone-200/90 bg-white p-1 shadow-sm">
              <a
                href="/#industries"
                onClick={() => handleAnchorNav('#industries')}
                className="inline-flex h-8 items-center rounded-lg px-3.5 text-xs font-semibold text-slate-600 transition hover:bg-stone-100 hover:text-slate-900"
              >
                Industries
              </a>
              <a
                href="/#how-it-works"
                onClick={() => handleAnchorNav('#how-it-works')}
                className="inline-flex h-8 items-center rounded-lg px-3.5 text-xs font-semibold text-slate-600 transition hover:bg-stone-100 hover:text-slate-900"
              >
                How It Works
              </a>
              <a
                href="/#governance"
                onClick={() => handleAnchorNav('#governance')}
                className="inline-flex h-8 items-center rounded-lg px-3.5 text-xs font-semibold text-slate-600 transition hover:bg-stone-100 hover:text-slate-900"
              >
                Safety &amp; Approvals
              </a>
              <a
                href="/#pricing"
                onClick={() => handleAnchorNav('#pricing')}
                className="inline-flex h-8 items-center rounded-lg px-3.5 text-xs font-semibold text-slate-600 transition hover:bg-stone-100 hover:text-slate-900"
              >
                Pricing &amp; Credits
              </a>
              <span className="mx-0.5 h-4 w-px bg-stone-200" aria-hidden="true" />
              <Link
                to="/developers"
                className={`inline-flex h-8 items-center gap-1.5 rounded-lg px-3.5 text-xs font-semibold transition ${
                  isDevelopers
                    ? 'bg-slate-900 text-white'
                    : 'text-slate-700 hover:bg-stone-100 hover:text-slate-900'
                }`}
              >
                <Code2 className="h-3.5 w-3.5" />
                <span>Developers</span>
              </Link>
            </div>
          </nav>

          {/* Right Zone: Actions */}
          <div className="hidden items-center justify-end gap-2.5 lg:flex lg:w-56">
            {session ? (
              <>
                <Link
                  to={consolePath}
                  className="inline-flex h-9 items-center gap-2 rounded-lg border border-stone-300 bg-white px-3.5 text-xs font-semibold text-slate-900 shadow-sm transition hover:bg-stone-50"
                >
                  {isPlatformUser ? (
                    <Shield className="h-3.5 w-3.5 text-emerald-700" />
                  ) : (
                    <LayoutDashboard className="h-3.5 w-3.5 text-blue-700" />
                  )}
                  <span className="max-w-[125px] truncate">{consoleLabel}</span>
                </Link>
                <button
                  type="button"
                  onClick={handleLogout}
                  title="Sign Out"
                  className="inline-flex h-9 items-center gap-1.5 rounded-lg border border-stone-200 bg-white px-3 text-xs font-medium text-slate-600 transition hover:border-stone-300 hover:text-slate-900"
                >
                  <LogOut className="h-3.5 w-3.5" />
                </button>
              </>
            ) : (
              <>
                <Link
                  to="/login"
                  className="inline-flex h-9 items-center rounded-lg px-3.5 text-xs font-semibold text-slate-700 transition hover:bg-stone-200/60 hover:text-slate-900"
                >
                  Sign In
                </Link>
                <Link
                  to="/onboarding"
                  className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-slate-900 px-4 text-xs font-semibold text-white shadow-sm transition hover:bg-slate-800"
                >
                  <span>Get Started</span>
                  <ArrowRight className="h-3.5 w-3.5" />
                </Link>
              </>
            )}
          </div>

          {/* Mobile Hamburger */}
          <div className="flex items-center lg:hidden">
            <button
              type="button"
              onClick={() => setMobileMenuOpen((prev) => !prev)}
              aria-label="Toggle Menu"
              className="inline-flex h-9 w-9 items-center justify-center rounded-lg border border-stone-200 bg-white text-slate-700 hover:bg-stone-100"
            >
              {mobileMenuOpen ? <X className="h-4 w-4" /> : <Menu className="h-4 w-4" />}
            </button>
          </div>
        </div>
      </div>

      {/* Mobile Dropdown Drawer */}
      {mobileMenuOpen && (
        <div className="border-t border-stone-200 bg-white px-4 pt-3 pb-5 shadow-lg lg:hidden">
          <div className="flex flex-col space-y-1">
            <a
              href="/#industries"
              onClick={() => handleAnchorNav('#industries')}
              className="rounded-lg px-3 py-2 text-xs font-semibold text-slate-700 hover:bg-stone-100"
            >
              Industries
            </a>
            <a
              href="/#how-it-works"
              onClick={() => handleAnchorNav('#how-it-works')}
              className="rounded-lg px-3 py-2 text-xs font-semibold text-slate-700 hover:bg-stone-100"
            >
              How It Works
            </a>
            <a
              href="/#governance"
              onClick={() => handleAnchorNav('#governance')}
              className="rounded-lg px-3 py-2 text-xs font-semibold text-slate-700 hover:bg-stone-100"
            >
              Safety &amp; Approvals
            </a>
            <a
              href="/#pricing"
              onClick={() => handleAnchorNav('#pricing')}
              className="rounded-lg px-3 py-2 text-xs font-semibold text-slate-700 hover:bg-stone-100"
            >
              Pricing &amp; Credits
            </a>
            <Link
              to="/developers"
              onClick={() => setMobileMenuOpen(false)}
              className="inline-flex items-center gap-1.5 rounded-lg px-3 py-2 text-xs font-semibold text-blue-700 hover:bg-stone-100"
            >
              <Code2 className="h-3.5 w-3.5" />
              <span>Developers &amp; Integration</span>
            </Link>
          </div>

          <div className="mt-4 flex items-center gap-2 border-t border-stone-200 pt-4">
            {session ? (
              <>
                <Link
                  to={consolePath}
                  onClick={() => setMobileMenuOpen(false)}
                  className="inline-flex flex-1 items-center justify-center gap-2 rounded-lg border border-stone-300 bg-white px-3.5 py-2 text-xs font-semibold text-slate-900"
                >
                  {isPlatformUser ? (
                    <Shield className="h-3.5 w-3.5 text-emerald-700" />
                  ) : (
                    <LayoutDashboard className="h-3.5 w-3.5 text-blue-700" />
                  )}
                  <span>{consoleLabel}</span>
                </Link>
                <button
                  type="button"
                  onClick={handleLogout}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-stone-200 px-3 py-2 text-xs font-medium text-slate-600"
                >
                  <LogOut className="h-3.5 w-3.5" />
                  Sign Out
                </button>
              </>
            ) : (
              <>
                <Link
                  to="/login"
                  onClick={() => setMobileMenuOpen(false)}
                  className="inline-flex flex-1 items-center justify-center rounded-lg border border-stone-300 bg-white py-2 text-xs font-semibold text-slate-700"
                >
                  Sign In
                </Link>
                <Link
                  to="/onboarding"
                  onClick={() => setMobileMenuOpen(false)}
                  className="inline-flex flex-1 items-center justify-center gap-1.5 rounded-lg bg-slate-900 py-2 text-xs font-semibold text-white"
                >
                  <span>Get Started</span>
                  <ArrowRight className="h-3.5 w-3.5" />
                </Link>
              </>
            )}
          </div>
        </div>
      )}
    </header>
  );
};
