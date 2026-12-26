import React, { Suspense, lazy, useEffect } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { Loader2 } from 'lucide-react';
import { Navbar } from './components/Navbar';
import { authApi } from './services/apiClient';
import { clearAuthSession, hasSessionHintCookie, setAuthSession, useAuthSession } from './store/authSession';
import { getDashboardPathForSession } from './utils/roleRouting';

// Route-Scoped Just-In-Time (JIT) Lazy Loading
const LandingPage = lazy(() =>
  import('./pages/landing/LandingPage').then((m) => ({ default: m.LandingPage }))
);
const DeveloperHubPage = lazy(() =>
  import('./pages/developers/DeveloperHubPage').then((m) => ({ default: m.DeveloperHubPage }))
);
const OnboardingWizardPage = lazy(() =>
  import('./pages/onboarding/OnboardingWizardPage').then((m) => ({
    default: m.OnboardingWizardPage,
  }))
);
const LoginPage = lazy(() =>
  import('./pages/auth/LoginPage').then((m) => ({ default: m.LoginPage }))
);
const AcceptInvitePage = lazy(() =>
  import('./pages/auth/AcceptInvitePage').then((m) => ({ default: m.AcceptInvitePage }))
);
const OrgAdminDashboardPage = lazy(() =>
  import('./pages/dashboard/OrgAdminDashboardPage').then((m) => ({
    default: m.OrgAdminDashboardPage,
  }))
);
const PlatformConsolePage = lazy(() =>
  import('./pages/platform/PlatformConsolePage').then((m) => ({
    default: m.PlatformConsolePage,
  }))
);
const CustomerSupportPage = lazy(() =>
  import('./pages/support/CustomerSupportPage').then((m) => ({
    default: m.CustomerSupportPage,
  }))
);

let bootHydrationStarted = false;

const RoleDashboardRedirect: React.FC = () => {
  const { session, hydrated } = useAuthSession();
  if (!hydrated) {
    return (
      <div className="flex min-h-[70vh] items-center justify-center">
        <Loader2 className="h-6 w-6 animate-spin text-slate-900" />
      </div>
    );
  }
  return <Navigate to={getDashboardPathForSession(session)} replace />;
};

export const App: React.FC = () => {
  // Zero-Trust Session Hydration: only call /auth/me when the non-sensitive session hint cookie is present
  useEffect(() => {
    if (bootHydrationStarted) return;
    bootHydrationStarted = true;
    if (!hasSessionHintCookie()) {
      clearAuthSession();
      return;
    }
    authApi
      .me()
      .then((res) => {
        if (res.data) {
          setAuthSession(res.data);
        }
      })
      .catch(() => {
        clearAuthSession();
      });
  }, []);

  return (
    <BrowserRouter>
      <div className="min-h-screen bg-[#FAF9F6] text-slate-900">
        <Navbar />
        <Suspense
          fallback={
            <div className="flex min-h-[70vh] items-center justify-center">
              <Loader2 className="h-6 w-6 animate-spin text-slate-900" />
            </div>
          }
        >
          <Routes>
            <Route path="/" element={<LandingPage />} />
            <Route path="/developers" element={<DeveloperHubPage />} />
            <Route path="/onboarding" element={<OnboardingWizardPage />} />
            <Route path="/login" element={<LoginPage />} />
            <Route path="/accept-invite" element={<AcceptInvitePage />} />
            <Route path="/dashboard" element={<RoleDashboardRedirect />} />
            <Route path="/admin/dashboard" element={<OrgAdminDashboardPage workspaceMode="ADMIN" />} />
            <Route path="/manager/dashboard" element={<OrgAdminDashboardPage workspaceMode="MANAGER" />} />
            <Route path="/supervisor/dashboard" element={<OrgAdminDashboardPage workspaceMode="SUPERVISOR" />} />
            <Route path="/agent/dashboard" element={<OrgAdminDashboardPage workspaceMode="AGENT" />} />
            <Route path="/platform" element={<PlatformConsolePage />} />
            <Route path="/support/:tenantKey" element={<CustomerSupportPage />} />
          </Routes>
        </Suspense>
      </div>
    </BrowserRouter>
  );
};
