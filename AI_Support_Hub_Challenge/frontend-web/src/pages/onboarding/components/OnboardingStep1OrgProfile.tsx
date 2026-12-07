import React from 'react';
import { ArrowRight, Building2, Loader2 } from 'lucide-react';
import type { TenantKeyAvailabilityResponseDto } from '../../../types/api';

interface OnboardingStep1OrgProfileProps {
  organizationName: string;
  tenantKey: string;
  industryType: string;
  defaultTimezone: string;
  adminFullName: string;
  adminEmail: string;
  adminPhone: string;
  adminPassword: string;
  checkingKey: boolean;
  keyAvailability: TenantKeyAvailabilityResponseDto | null;
  submitting: boolean;
  onOrgNameChange: (value: string) => void;
  onTenantKeyChange: (value: string) => void;
  onIndustryTypeChange: (value: string) => void;
  onTimezoneChange: (value: string) => void;
  onAdminFullNameChange: (value: string) => void;
  onAdminEmailChange: (value: string) => void;
  onAdminPhoneChange: (value: string) => void;
  onAdminPasswordChange: (value: string) => void;
  onSubmit: (e: React.FormEvent) => void;
}

export const OnboardingStep1OrgProfile: React.FC<OnboardingStep1OrgProfileProps> = ({
  organizationName,
  tenantKey,
  industryType,
  defaultTimezone,
  adminFullName,
  adminEmail,
  adminPhone,
  adminPassword,
  checkingKey,
  keyAvailability,
  submitting,
  onOrgNameChange,
  onTenantKeyChange,
  onIndustryTypeChange,
  onTimezoneChange,
  onAdminFullNameChange,
  onAdminEmailChange,
  onAdminPhoneChange,
  onAdminPasswordChange,
  onSubmit,
}) => {
  return (
    <form
      onSubmit={onSubmit}
      className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm sm:p-8"
    >
      <div className="flex items-center gap-3 border-b border-stone-200 pb-5">
        <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-stone-100 text-slate-900">
          <Building2 className="h-5 w-5" />
        </div>
        <div>
          <h1 className="font-['Plus_Jakarta_Sans'] text-xl font-bold text-slate-900">
            Step 1: Organization Details &amp; Administrator Account
          </h1>
          <p className="text-xs text-slate-600">
            Set up your dedicated organization workspace and primary administrator login.
          </p>
        </div>
      </div>

      <div className="mt-6 grid grid-cols-1 gap-6 sm:grid-cols-2">
        <div>
          <label className="block text-xs font-bold text-slate-800">Organization Name *</label>
          <input
            type="text"
            required
            placeholder="e.g. Acme Commerce India"
            value={organizationName}
            onChange={(e) => onOrgNameChange(e.target.value)}
            className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
          />
        </div>

        <div>
          <label className="block text-xs font-bold text-slate-800">
            Workspace Identifier (URL Slug) *
          </label>
          <input
            type="text"
            required
            placeholder="e.g. acme_commerce"
            value={tenantKey}
            onChange={(e) => onTenantKeyChange(e.target.value.toLowerCase())}
            className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3.5 py-2.5 font-mono text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
          />
          {checkingKey && (
            <p className="mt-1 text-[11px] text-slate-500">Checking availability...</p>
          )}
          {!checkingKey && keyAvailability && (
            <p
              className={`mt-1 text-[11px] font-medium ${
                keyAvailability.available ? 'text-emerald-700' : 'text-red-700'
              }`}
            >
              {keyAvailability.available ? '✓ ' : '✕ '}
              {keyAvailability.message}
            </p>
          )}
        </div>

        <div>
          <label className="block text-xs font-bold text-slate-800">
            Primary Industry Solution *
          </label>
          <select
            value={industryType}
            onChange={(e) => onIndustryTypeChange(e.target.value)}
            className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
          >
            <option value="ECOMMERCE">E-Commerce &amp; Retail (Orders, Returns, Refunds)</option>
            <option value="HOSPITALITY">Hotels &amp; Hospitality (Bookings, Room Service)</option>
            <option value="HEALTHCARE">Hospitals &amp; Clinics (Appointments, Lab Status)</option>
            <option value="ITSM">Enterprise IT &amp; Helpdesk (Account Unlock, Access)</option>
          </select>
        </div>

        <div>
          <label className="block text-xs font-bold text-slate-800">
            Business Hours Timezone *
          </label>
          <select
            value={defaultTimezone}
            onChange={(e) => onTimezoneChange(e.target.value)}
            className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
          >
            <option value="Asia/Kolkata">India Standard Time (Asia/Kolkata)</option>
            <option value="UTC">UTC (Universal Coordinated Time)</option>
            <option value="America/New_York">Eastern Time (America/New_York)</option>
            <option value="Europe/London">UK Time (Europe/London)</option>
            <option value="Asia/Singapore">Singapore Time (Asia/Singapore)</option>
          </select>
        </div>
      </div>

      <div className="mt-8 border-t border-stone-200 pt-6">
        <h2 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
          Primary Administrator Account
        </h2>
        <p className="mt-0.5 text-xs text-slate-600">
          You will be signed in automatically with this account as soon as your workspace finishes
          initializing.
        </p>

        <div className="mt-4 grid grid-cols-1 gap-5 sm:grid-cols-2">
          <div>
            <label className="block text-xs font-bold text-slate-800">Your Full Name *</label>
            <input
              type="text"
              required
              placeholder="Aarav Mehta"
              value={adminFullName}
              onChange={(e) => onAdminFullNameChange(e.target.value)}
              className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
            />
          </div>

          <div>
            <label className="block text-xs font-bold text-slate-800">Work Email Address *</label>
            <input
              type="email"
              required
              placeholder="aarav@acmecommerce.in"
              value={adminEmail}
              onChange={(e) => onAdminEmailChange(e.target.value)}
              className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
            />
          </div>

          <div>
            <label className="block text-xs font-bold text-slate-800">
              Mobile Number (for Billing &amp; Alerts) *
            </label>
            <input
              type="tel"
              required
              placeholder="+919876543210"
              value={adminPhone}
              onChange={(e) => onAdminPhoneChange(e.target.value)}
              className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
            />
          </div>

          <div>
            <label className="block text-xs font-bold text-slate-800">
              Create Password (minimum 8 characters) *
            </label>
            <input
              type="password"
              required
              minLength={8}
              placeholder="••••••••••••"
              value={adminPassword}
              onChange={(e) => onAdminPasswordChange(e.target.value)}
              className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3.5 py-2.5 text-sm text-slate-900 focus:border-slate-900 focus:outline-none"
            />
          </div>
        </div>
      </div>

      <div className="mt-8 flex items-center justify-end gap-3 border-t border-stone-200 pt-5">
        <button
          type="submit"
          disabled={submitting || (keyAvailability !== null && !keyAvailability.available)}
          className="inline-flex items-center gap-2 rounded-xl bg-slate-900 px-6 py-3 text-xs font-semibold text-white transition hover:bg-slate-800 disabled:opacity-50"
        >
          {submitting ? (
            <>
              <Loader2 className="h-4 w-4 animate-spin" />
              <span>Saving Organization Profile...</span>
            </>
          ) : (
            <>
              <span>Continue to Plan &amp; Support Credits</span>
              <ArrowRight className="h-4 w-4" />
            </>
          )}
        </button>
      </div>
    </form>
  );
};
