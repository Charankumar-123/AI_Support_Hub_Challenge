import React, { useEffect, useRef, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { AlertTriangle, Loader2 } from 'lucide-react';
import { onboardingApi } from '../../services/apiClient';
import { useAuthSession } from '../../store/authSession';
import { formatCredits, useDebouncedValue } from '../../utils/dateAndFormat';
import type {
  OnboardingProvisioningStatusResponseDto,
  PricingCatalogResponseDto,
  RazorpayOrderResponseDto,
  TenantKeyAvailabilityResponseDto,
} from '../../types/api';
import { OnboardingProgressStepper } from './components/OnboardingProgressStepper';
import { OnboardingStep1OrgProfile } from './components/OnboardingStep1OrgProfile';
import { OnboardingStep2PlanSelection } from './components/OnboardingStep2PlanSelection';
import { OnboardingStep3Checkout } from './components/OnboardingStep3Checkout';
import { OnboardingStep4Provisioning } from './components/OnboardingStep4Provisioning';

declare global {
  interface Window {
    Razorpay?: new (options: Record<string, unknown>) => {
      open: () => void;
    };
  }
}

export const OnboardingWizardPage: React.FC = () => {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const { saveSession } = useAuthSession();

  const [step, setStep] = useState<1 | 2 | 3 | 4>(1);
  const [catalog, setCatalog] = useState<PricingCatalogResponseDto | null>(null);
  const [loadingCatalog, setLoadingCatalog] = useState<boolean>(true);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState<boolean>(false);

  // Step 1 Form State
  const [organizationName, setOrganizationName] = useState<string>('');
  const [tenantKey, setTenantKey] = useState<string>('');
  const [industryType, setIndustryType] = useState<string>(
    searchParams.get('industry') || 'ECOMMERCE'
  );
  const [defaultTimezone, setDefaultTimezone] = useState<string>('Asia/Kolkata');
  const [adminFullName, setAdminFullName] = useState<string>('');
  const [adminEmail, setAdminEmail] = useState<string>('');
  const [adminPhone, setAdminPhone] = useState<string>('');
  const [adminPassword, setAdminPassword] = useState<string>('');

  // Debounced Workspace Identifier Check (300ms)
  const debouncedTenantKey = useDebouncedValue(tenantKey, 300);
  const [keyAvailability, setKeyAvailability] =
    useState<TenantKeyAvailabilityResponseDto | null>(null);
  const [checkingKey, setCheckingKey] = useState<boolean>(false);

  // Step 2 Plan & Credit Wallet Selection
  const [planCode, setPlanCode] = useState<string>(searchParams.get('plan') || 'GROWTH');
  const [billingCycle, setBillingCycle] = useState<'MONTHLY' | 'ANNUAL'>(
    searchParams.get('cycle') === 'ANNUAL' ? 'ANNUAL' : 'MONTHLY'
  );
  const [creditPackCode, setCreditPackCode] = useState<string>(
    searchParams.get('pack') || 'PACK_25K'
  );
  const [autoRechargeEnabled, setAutoRechargeEnabled] = useState<boolean>(true);

  const [razorpayOrder, setRazorpayOrder] = useState<RazorpayOrderResponseDto | null>(null);
  const [provisioningStatus, setProvisioningStatus] =
    useState<OnboardingProvisioningStatusResponseDto | null>(null);
  const autoLoginTriggeredRef = useRef<boolean>(false);

  useEffect(() => {
    let mounted = true;
    onboardingApi
      .getPricingCatalog()
      .then((res) => {
        if (mounted) {
          setCatalog(res.data);
          setLoadingCatalog(false);
        }
      })
      .catch((err: Error) => {
        if (mounted) {
          setErrorMsg(err.message);
          setLoadingCatalog(false);
        }
      });
    return () => {
      mounted = false;
    };
  }, []);

  useEffect(() => {
    if (!debouncedTenantKey || debouncedTenantKey.trim().length < 3) {
      setKeyAvailability(null);
      return;
    }
    let active = true;
    setCheckingKey(true);
    onboardingApi
      .checkTenantKey(debouncedTenantKey)
      .then((res) => {
        if (active) {
          setKeyAvailability(res.data);
          setCheckingKey(false);
        }
      })
      .catch((err: Error) => {
        if (active) {
          setKeyAvailability({
            requestedKey: debouncedTenantKey,
            normalizedTenantKey: debouncedTenantKey,
            targetTenantSchema: `tenant_${debouncedTenantKey}`,
            available: false,
            message: err.message,
          });
          setCheckingKey(false);
        }
      });
    return () => {
      active = false;
    };
  }, [debouncedTenantKey]);

  const handleOrgNameChange = (value: string) => {
    setOrganizationName(value);
    if (!tenantKey || tenantKey === organizationName.toLowerCase().replace(/[^a-z0-9]+/g, '_')) {
      const slug = value
        .toLowerCase()
        .replace(/[^a-z0-9]+/g, '_')
        .replace(/^_+|_+$/g, '')
        .slice(0, 28);
      if (slug.length >= 3) {
        setTenantKey(slug);
      }
    }
  };

  const handleStep1Submit = (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    if (keyAvailability && !keyAvailability.available) {
      setErrorMsg(keyAvailability.message || 'This workspace identifier is already taken.');
      return;
    }
    setStep(2);
  };

  const handleCreateRazorpayOrder = async () => {
    setErrorMsg(null);
    setSubmitting(true);
    try {
      const idempotencyKey = `checkout_${tenantKey.trim().toLowerCase()}_${planCode}_${billingCycle}_${creditPackCode}_${Date.now()}`;
      const res = await onboardingApi.createCheckoutSession(
        {
          organizationName,
          tenantKey,
          industryType,
          defaultTimezone,
          defaultLanguage: 'en',
          adminFullName,
          adminEmail,
          adminPhone,
          adminPassword,
          planCode,
          billingCycle,
          creditPackCode,
          autoRechargeEnabled,
          autoRechargeThreshold: 2000,
          autoRechargeAmount: 27500,
        },
        idempotencyKey
      );
      setRazorpayOrder(res.data);
      setStep(3);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to create checkout session.');
    } finally {
      setSubmitting(false);
    }
  };

  const handleLaunchRazorpayCheckout = async () => {
    if (!razorpayOrder) return;
    setErrorMsg(null);

    if (razorpayOrder.simulationModeEnabled || !window.Razorpay) {
      setSubmitting(true);
      try {
        const statusRes = await onboardingApi.simulateWebhookCaptureInDevMode(
          razorpayOrder.registrationId
        );
        setProvisioningStatus(statusRes.data);
        setStep(4);
      } catch (err) {
        setErrorMsg(err instanceof Error ? err.message : 'Webhook verification failed.');
      } finally {
        setSubmitting(false);
      }
      return;
    }

    const rzp = new window.Razorpay({
      key: razorpayOrder.razorpayKeyId,
      amount: razorpayOrder.expectedAmountPaise,
      currency: razorpayOrder.currency,
      name: 'E-Desk Customer Support Platform',
      description: `${razorpayOrder.planCode} (${razorpayOrder.billingCycle}) + ${formatCredits(
        razorpayOrder.expectedTotalCredits
      )} Support Credits`,
      order_id: razorpayOrder.razorpayOrderId,
      prefill: {
        name: adminFullName,
        email: razorpayOrder.adminEmail,
        contact: razorpayOrder.adminPhone,
      },
      handler: () => setStep(4),
    });
    rzp.open();
  };

  useEffect(() => {
    if (step !== 4 || !razorpayOrder) return;
    let active = true;

    const pollStatus = async () => {
      try {
        const res = await onboardingApi.getProvisioningStatus(razorpayOrder.registrationId);
        if (!active) return;
        setProvisioningStatus(res.data);

        if (
          res.data.sagaStatus === 'COMPLETED' &&
          res.data.readyForAutoLogin &&
          !autoLoginTriggeredRef.current
        ) {
          autoLoginTriggeredRef.current = true;
          const sessionRes = await onboardingApi.claimSession(razorpayOrder.registrationId);
          saveSession(sessionRes.data);
          window.setTimeout(() => navigate('/dashboard'), 900);
        }
      } catch (err) {
        if (active) {
          setErrorMsg(err instanceof Error ? err.message : 'Failed to check workspace status.');
        }
      }
    };

    pollStatus();
    const interval = window.setInterval(pollStatus, 2000);
    return () => {
      active = false;
      window.clearInterval(interval);
    };
  }, [step, razorpayOrder, navigate, saveSession]);

  const handleRetryProvisioning = async () => {
    if (!razorpayOrder) return;
    setErrorMsg(null);
    setSubmitting(true);
    try {
      const res = await onboardingApi.retryProvisioning(razorpayOrder.registrationId);
      setProvisioningStatus(res.data);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Workspace initialization retry failed.');
    } finally {
      setSubmitting(false);
    }
  };

  if (loadingCatalog) {
    return (
      <div className="flex min-h-[75vh] items-center justify-center bg-[#FAF9F6]">
        <div className="flex items-center gap-3 text-sm text-slate-700">
          <Loader2 className="h-5 w-5 animate-spin text-slate-900" />
          <span>Preparing Organization Onboarding...</span>
        </div>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-5xl px-4 py-10 sm:px-6 lg:px-8">
      <OnboardingProgressStepper step={step} />

      {errorMsg && (
        <div className="mb-6 flex items-start gap-3 rounded-xl border border-red-200 bg-red-50 p-4 text-xs text-red-900">
          <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-red-700" />
          <div>
            <p className="font-bold">Please Check Your Details</p>
            <p className="mt-0.5">{errorMsg}</p>
          </div>
        </div>
      )}

      {step === 1 && (
        <OnboardingStep1OrgProfile
          organizationName={organizationName}
          tenantKey={tenantKey}
          industryType={industryType}
          defaultTimezone={defaultTimezone}
          adminFullName={adminFullName}
          adminEmail={adminEmail}
          adminPhone={adminPhone}
          adminPassword={adminPassword}
          checkingKey={checkingKey}
          keyAvailability={keyAvailability}
          submitting={submitting}
          onOrgNameChange={handleOrgNameChange}
          onTenantKeyChange={setTenantKey}
          onIndustryTypeChange={setIndustryType}
          onTimezoneChange={setDefaultTimezone}
          onAdminFullNameChange={setAdminFullName}
          onAdminEmailChange={setAdminEmail}
          onAdminPhoneChange={setAdminPhone}
          onAdminPasswordChange={setAdminPassword}
          onSubmit={handleStep1Submit}
        />
      )}

      {step === 2 && catalog && (
        <OnboardingStep2PlanSelection
          organizationName={organizationName}
          catalog={catalog}
          planCode={planCode}
          billingCycle={billingCycle}
          creditPackCode={creditPackCode}
          autoRechargeEnabled={autoRechargeEnabled}
          submitting={submitting}
          onSelectPlan={setPlanCode}
          onSelectBillingCycle={setBillingCycle}
          onSelectCreditPack={setCreditPackCode}
          onToggleAutoRecharge={setAutoRechargeEnabled}
          onBack={() => setStep(1)}
          onCreateOrder={handleCreateRazorpayOrder}
        />
      )}

      {step === 3 && razorpayOrder && (
        <OnboardingStep3Checkout
          razorpayOrder={razorpayOrder}
          submitting={submitting}
          onLaunchPayment={handleLaunchRazorpayCheckout}
          onBack={() => setStep(2)}
        />
      )}

      {step === 4 && (
        <OnboardingStep4Provisioning
          organizationName={organizationName}
          razorpayOrder={razorpayOrder}
          provisioningStatus={provisioningStatus}
          submitting={submitting}
          onRetryProvisioning={handleRetryProvisioning}
          onOpenConsole={() => navigate('/dashboard')}
        />
      )}
    </div>
  );
};
