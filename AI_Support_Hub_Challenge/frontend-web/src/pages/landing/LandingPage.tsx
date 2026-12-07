import React, { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { onboardingApi } from '../../services/apiClient';
import type { PlanItemDto } from '../../types/api';
import { LandingCreditCalculator } from './components/LandingCreditCalculator';
import { LandingGovernanceSection } from './components/LandingGovernanceSection';
import { LandingHeroSection } from './components/LandingHeroSection';
import { LandingIndustriesSection } from './components/LandingIndustriesSection';
import { LandingPricingSection } from './components/LandingPricingSection';
import type { IndustryKey } from './components/landingData';

export const LandingPage: React.FC = () => {
  const navigate = useNavigate();
  const [selectedIndustry, setSelectedIndustry] = useState<IndustryKey>('ECOMMERCE');
  const [currencyView, setCurrencyView] = useState<'INR' | 'USD'>('INR');
  const [billingCycle, setBillingCycle] = useState<'MONTHLY' | 'ANNUAL'>('MONTHLY');
  const [monthlyQuestions, setMonthlyQuestions] = useState<number>(8000);
  const [monthlyCompletedActions, setMonthlyCompletedActions] = useState<number>(3500);
  const [monthlyPhoneMinutes, setMonthlyPhoneMinutes] = useState<number>(1800);
  const [livePlans, setLivePlans] = useState<PlanItemDto[]>([]);

  const estimatedCredits =
    monthlyQuestions * 1 + monthlyCompletedActions * 2 + monthlyPhoneMinutes * 5;
  const recommendedPlan =
    estimatedCredits <= 12000 ? 'STARTER' : estimatedCredits <= 55000 ? 'GROWTH' : 'ENTERPRISE';

  const startOnboarding = (planCode: string, creditPackCode = 'NONE') => {
    navigate(
      `/onboarding?plan=${planCode}&cycle=${billingCycle}&pack=${creditPackCode}&industry=${selectedIndustry}`
    );
  };

  useEffect(() => {
    let active = true;
    onboardingApi
      .getPricingCatalog()
      .then((res) => {
        if (active && res.data?.plans?.length) {
          setLivePlans(res.data.plans);
        }
      })
      .catch(() => {
        // Keep fallback plans if backend is not yet started
      });
    return () => {
      active = false;
    };
  }, []);

  return (
    <div className="min-h-screen bg-[#FAF9F6] text-slate-900">
      <LandingHeroSection onStartOnboarding={startOnboarding} />
      <LandingIndustriesSection
        selectedIndustry={selectedIndustry}
        onSelectIndustry={setSelectedIndustry}
        onStartOnboarding={startOnboarding}
      />
      <LandingGovernanceSection />
      <LandingPricingSection
        livePlans={livePlans}
        billingCycle={billingCycle}
        currencyView={currencyView}
        recommendedPlan={recommendedPlan}
        onChangeBillingCycle={setBillingCycle}
        onChangeCurrencyView={setCurrencyView}
        onStartOnboarding={startOnboarding}
        calculatorSlot={
          <LandingCreditCalculator
            monthlyQuestions={monthlyQuestions}
            monthlyCompletedActions={monthlyCompletedActions}
            monthlyPhoneMinutes={monthlyPhoneMinutes}
            estimatedCredits={estimatedCredits}
            recommendedPlan={recommendedPlan}
            onChangeQuestions={setMonthlyQuestions}
            onChangeActions={setMonthlyCompletedActions}
            onChangePhoneMinutes={setMonthlyPhoneMinutes}
            onStartOnboarding={startOnboarding}
          />
        }
      />
    </div>
  );
};
