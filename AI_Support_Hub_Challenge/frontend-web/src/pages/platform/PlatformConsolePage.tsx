import React, { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { Activity, Building2, CreditCard, Lock, Shield, Users } from 'lucide-react';
import { useAuthSession } from '../../store/authSession';
import { PlatformBillingCatalogTab } from './PlatformBillingCatalogTab';
import { PlatformOverviewTab } from './PlatformOverviewTab';
import { PlatformTenantsTab } from './PlatformTenantsTab';
import { PlatformUsersRbacTab } from './PlatformUsersRbacTab';

type PlatformTabId = 'ops' | 'tenants' | 'billing' | 'iam';

export const PlatformConsolePage: React.FC = () => {
  const { session, hydrated, hasFunctionality, hasAnyFunctionality } = useAuthSession();

  const availableTabs = useMemo(() => {
    const tabs: { id: PlatformTabId; label: string; icon: React.ComponentType<{ className?: string }> }[] = [];
    if (hasAnyFunctionality(['SYSTEM_HEALTH_VIEW', 'PROVISIONING_SAGA_VIEW', 'PROVISIONING_SAGA_RETRY'])) {
      tabs.push({ id: 'ops', label: 'Operations & Health', icon: Activity });
    }
    if (hasAnyFunctionality(['TENANT_REGISTRY_VIEW', 'TENANT_STATUS_MANAGE', 'ONBOARDING_REGISTRATION_VIEW'])) {
      tabs.push({ id: 'tenants', label: 'Tenants & Onboarding', icon: Building2 });
    }
    if (
      hasAnyFunctionality([
        'PLAN_CATALOG_VIEW',
        'PLAN_CATALOG_MANAGE',
        'CREDIT_PACK_MANAGE',
        'CREDIT_RATE_CARD_MANAGE',
        'BILLING_TRANSACTION_VIEW',
      ])
    ) {
      tabs.push({ id: 'billing', label: 'Plans, Credits & Billing', icon: CreditCard });
    }
    if (hasAnyFunctionality(['PLATFORM_USER_VIEW', 'PLATFORM_USER_MANAGE'])) {
      tabs.push({ id: 'iam', label: 'Users, Roles & Access', icon: Users });
    }
    return tabs;
  }, [session, hasAnyFunctionality]);

  const [activeTab, setActiveTab] = useState<PlatformTabId>('ops');
  const effectiveTab = availableTabs.some((t) => t.id === activeTab)
    ? activeTab
    : availableTabs[0]?.id ?? 'ops';

  if (!hydrated) {
    return (
      <div className="mx-auto max-w-5xl px-4 py-20 text-center text-xs text-slate-500">
        Verifying Zero-Trust platform session...
      </div>
    );
  }

  if (!session || session.userScope !== 'PLATFORM') {
    return (
      <div className="mx-auto max-w-lg px-4 py-20">
        <div className="rounded-2xl border border-stone-200 bg-white p-8 text-center shadow-sm">
          <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-xl bg-stone-100 text-slate-900">
            <Lock className="h-5 w-5" />
          </div>
          <h1 className="mt-4 font-['Plus_Jakarta_Sans'] text-lg font-bold text-slate-900">
            Platform Control Plane Access Required
          </h1>
          <p className="mt-2 text-xs text-slate-600">
            Please sign in with a Platform Administrator, Operations, Subscription Admin, or Support account.
          </p>
          <Link
            to="/login"
            className="mt-5 inline-flex items-center justify-center rounded-xl bg-slate-900 px-5 py-2.5 text-xs font-semibold text-white hover:bg-slate-800"
          >
            Go to Platform Sign In
          </Link>
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      {/* Control Plane Header */}
      <div className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
        <div className="flex items-center gap-3.5">
          <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-slate-900 text-white">
            <Shield className="h-5 w-5" />
          </div>
          <div>
            <h1 className="font-['Plus_Jakarta_Sans'] text-xl font-bold text-slate-900">
              E-Desk Platform Control Plane
            </h1>
            <p className="text-xs text-slate-600">
              Signed in as <strong className="text-slate-900">{session.fullName}</strong> ({session.email})
            </p>
          </div>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <span className="rounded-full bg-emerald-100 px-3 py-1 font-mono text-[11px] font-bold text-emerald-900">
            {session.roles[0]}
          </span>
          <span className="rounded-full border border-stone-200 bg-[#FAF9F6] px-3 py-1 text-[11px] font-semibold text-slate-700">
            {session.functionalities.length} Active Functionalities
          </span>
        </div>
      </div>

      {/* Main Content Layout: Functionality-Gated Sidebar + Active Panel */}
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
          {effectiveTab === 'ops' && (
            <PlatformOverviewTab
              canViewHealth={hasFunctionality('SYSTEM_HEALTH_VIEW')}
              canViewSagas={hasFunctionality('PROVISIONING_SAGA_VIEW')}
              canRetrySagas={hasFunctionality('PROVISIONING_SAGA_RETRY')}
              canManageAiEngine={session.roles.includes('PLATFORM_SUPER_ADMIN')}
            />
          )}
          {effectiveTab === 'tenants' && (
            <PlatformTenantsTab
              canViewTenants={hasFunctionality('TENANT_REGISTRY_VIEW')}
              canManageTenantStatus={hasFunctionality('TENANT_STATUS_MANAGE')}
              canViewOnboarding={hasFunctionality('ONBOARDING_REGISTRATION_VIEW')}
            />
          )}
          {effectiveTab === 'billing' && (
            <PlatformBillingCatalogTab
              canViewCatalog={hasFunctionality('PLAN_CATALOG_VIEW')}
              canManagePlans={hasFunctionality('PLAN_CATALOG_MANAGE')}
              canManagePacks={hasFunctionality('CREDIT_PACK_MANAGE')}
              canManageRateCards={hasFunctionality('CREDIT_RATE_CARD_MANAGE')}
              canViewTransactions={hasFunctionality('BILLING_TRANSACTION_VIEW')}
            />
          )}
          {effectiveTab === 'iam' && (
            <PlatformUsersRbacTab canManageUsers={hasFunctionality('PLATFORM_USER_MANAGE')} />
          )}
        </main>
      </div>
    </div>
  );
};
