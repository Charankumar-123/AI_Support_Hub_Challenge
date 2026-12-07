import React, { useState } from 'react';
import {
  ArrowLeft,
  ArrowRight,
  Building2,
  CheckCircle2,
  Loader2,
  Plus,
  ShieldCheck,
  Sparkles,
  Trash2,
} from 'lucide-react';
import { aiStudioApi, knowledgeBaseApi } from '../../services/workspaceApi';
import type { AiAgentSummaryDto } from '../../types/workspace';
import {
  compileGuidedAiBundle,
  createDefaultGuidedState,
  GENERAL_HIGHLIGHTS,
  HOSPITALITY_AMENITIES,
  type GuidedAiFormState,
} from '../../utils/industryAiTemplates';

interface Props {
  organizationName: string;
  industryType: string;
  primaryAgent?: AiAgentSummaryDto;
  canManageAi: boolean;
  canManageKb: boolean;
  onCompleted: (summaryMessage: string) => Promise<void>;
}

const TONE_OPTIONS = [
  {
    id: 'Warm, Polished Hospitality Concierge',
    label: 'Warm Concierge',
    desc: 'Welcoming, attentive, and natural for guests and callers.',
  },
  {
    id: 'Formal, Executive Support Advisor',
    label: 'Formal Executive',
    desc: 'Structured, concise, and authoritative for enterprise clients.',
  },
  {
    id: 'Friendly, Crisp Everyday Assistant',
    label: 'Friendly & Crisp',
    desc: 'Approachable, direct, and fast-paced for everyday support.',
  },
];

export const GuidedAiSetupWizard: React.FC<Props> = ({
  organizationName,
  industryType,
  primaryAgent,
  canManageAi,
  canManageKb,
  onCompleted,
}) => {
  const [step, setStep] = useState<1 | 2 | 3>(1);
  const [form, setForm] = useState<GuidedAiFormState>(() =>
    createDefaultGuidedState(organizationName, industryType)
  );
  const [applying, setApplying] = useState<boolean>(false);
  const [progressText, setProgressText] = useState<string>('');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const isHospitality = form.industryType === 'HOSPITALITY';
  const amenityChoices = isHospitality ? HOSPITALITY_AMENITIES : GENERAL_HIGHLIGHTS;

  const toggleAmenity = (label: string) => {
    setForm((prev) => ({
      ...prev,
      selectedAmenities: prev.selectedAmenities.includes(label)
        ? prev.selectedAmenities.filter((a) => a !== label)
        : [...prev.selectedAmenities, label],
    }));
  };

  const updateOffering = (idx: number, field: 'name' | 'startingRate' | 'details', value: string) => {
    setForm((prev) => ({
      ...prev,
      offerings: prev.offerings.map((row, i) => (i === idx ? { ...row, [field]: value } : row)),
    }));
  };

  const addOfferingRow = () => {
    setForm((prev) => ({
      ...prev,
      offerings: [...prev.offerings, { name: '', startingRate: '', details: '' }],
    }));
  };

  const removeOfferingRow = (idx: number) => {
    setForm((prev) => ({
      ...prev,
      offerings: prev.offerings.filter((_, i) => i !== idx),
    }));
  };

  const handleActivate = async () => {
    setApplying(true);
    setErrorMsg(null);
    try {
      const bundle = compileGuidedAiBundle(form);

      if (canManageAi && primaryAgent) {
        setProgressText('Publishing tailored System Instructions & Guardrails...');
        await aiStudioApi.publishVersion(primaryAgent.id, {
          agentName: `${form.businessName} AI Assistant`,
          personaTone: bundle.personaTone,
          defaultLanguage: primaryAgent.defaultLanguage || 'en',
          modelProvider: primaryAgent.activeConfig?.modelProvider || 'OLLAMA',
          modelName: primaryAgent.activeConfig?.modelName || 'llama3.2:1b',
          confidenceThreshold: primaryAgent.activeConfig?.confidenceThreshold ?? 0.75,
          maxClarificationTurns: primaryAgent.activeConfig?.maxClarificationTurns ?? 2,
          systemInstructions: bundle.systemInstructions,
        });
      }

      let createdDocs = 0;
      if (canManageKb) {
        for (let i = 0; i < bundle.documents.length; i++) {
          const doc = bundle.documents[i];
          setProgressText(`Indexing Knowledge Base (${i + 1}/${bundle.documents.length}): ${doc.title}...`);
          await knowledgeBaseApi.createDocument(doc);
          createdDocs += 1;
        }
      }

      setProgressText('');
      await onCompleted(
        `AI Assistant configured for ${form.businessName}: published updated guardrails and indexed ${createdDocs} Knowledge Base documents.`
      );
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to apply guided AI setup.');
    } finally {
      setApplying(false);
    }
  };

  const stepMeta = [
    { num: 1 as const, label: 'Brand & Voice' },
    { num: 2 as const, label: isHospitality ? 'Rooms, Rates & Policies' : 'Offerings & Policies' },
    { num: 3 as const, label: 'Safety & Activate' },
  ];

  return (
    <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
      {/* Wizard Header & Stepper */}
      <div className="flex flex-wrap items-center justify-between gap-4 border-b border-stone-200 pb-4">
        <div>
          <div className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 px-2.5 py-0.5 text-[11px] font-bold text-emerald-800">
            <Sparkles className="h-3 w-3" />
            <span>{form.industryType} Guided Setup</span>
          </div>
          <h3 className="mt-1.5 font-['Plus_Jakarta_Sans'] text-base font-bold text-slate-900">
            Train Your AI Assistant in 3 Simple Steps
          </h3>
          <p className="text-xs text-slate-500">
            Enter your business facts in plain English—E-Desk automatically builds your AI guardrails and Knowledge Base.
          </p>
        </div>

        <div className="flex items-center gap-1.5">
          {stepMeta.map((s) => (
            <button
              key={s.num}
              type="button"
              disabled={applying}
              onClick={() => setStep(s.num)}
              className={`inline-flex items-center gap-1.5 rounded-full px-3 py-1 text-[11px] font-semibold transition ${
                step === s.num
                  ? 'bg-slate-900 text-white'
                  : step > s.num
                  ? 'bg-emerald-50 text-emerald-800'
                  : 'bg-stone-100 text-slate-600'
              }`}
            >
              <span>{s.num}.</span>
              <span>{s.label}</span>
            </button>
          ))}
        </div>
      </div>

      {errorMsg && (
        <div className="mt-4 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-xs text-red-900">{errorMsg}</div>
      )}

      {/* STEP 1: Brand & Voice */}
      {step === 1 && (
        <div className="mt-5 space-y-5">
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label className="text-[11px] font-bold uppercase text-slate-500">
                {isHospitality ? 'Hotel / Property Name' : 'Organization Name'}
              </label>
              <input
                value={form.businessName}
                onChange={(e) => setForm({ ...form, businessName: e.target.value })}
                className="mt-1.5 w-full rounded-xl border border-stone-300 bg-[#FAF9F6] px-3 py-2 text-xs text-slate-900"
              />
            </div>
            <div>
              <label className="text-[11px] font-bold uppercase text-slate-500">City &amp; Location</label>
              <input
                value={form.city}
                onChange={(e) => setForm({ ...form, city: e.target.value })}
                placeholder="e.g. Bengaluru, India"
                className="mt-1.5 w-full rounded-xl border border-stone-300 bg-[#FAF9F6] px-3 py-2 text-xs text-slate-900"
              />
            </div>
            <div>
              <label className="text-[11px] font-bold uppercase text-slate-500">Support Phone</label>
              <input
                value={form.supportPhone}
                onChange={(e) => setForm({ ...form, supportPhone: e.target.value })}
                className="mt-1.5 w-full rounded-xl border border-stone-300 bg-[#FAF9F6] px-3 py-2 font-mono text-xs text-slate-900"
              />
            </div>
            <div>
              <label className="text-[11px] font-bold uppercase text-slate-500">Support Email</label>
              <input
                value={form.supportEmail}
                onChange={(e) => setForm({ ...form, supportEmail: e.target.value })}
                className="mt-1.5 w-full rounded-xl border border-stone-300 bg-[#FAF9F6] px-3 py-2 text-xs text-slate-900"
              />
            </div>
          </div>

          <div>
            <label className="text-[11px] font-bold uppercase text-slate-500">Choose Your AI Speaking Tone</label>
            <div className="mt-2 grid grid-cols-1 gap-3 sm:grid-cols-3">
              {TONE_OPTIONS.map((t) => {
                const selected = form.personaTone === t.id;
                return (
                  <button
                    key={t.id}
                    type="button"
                    onClick={() => setForm({ ...form, personaTone: t.id })}
                    className={`rounded-xl border p-3.5 text-left transition ${
                      selected
                        ? 'border-slate-900 bg-slate-900 text-white'
                        : 'border-stone-200 bg-[#FAF9F6] text-slate-800 hover:bg-stone-100'
                    }`}
                  >
                    <p className="text-xs font-bold">{t.label}</p>
                    <p className={`mt-1 text-[11px] ${selected ? 'text-stone-300' : 'text-slate-500'}`}>{t.desc}</p>
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* STEP 2: Business Facts, Rooms/Offerings & Policies */}
      {step === 2 && (
        <div className="mt-5 space-y-5">
          <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
            <div>
              <label className="text-[11px] font-bold uppercase text-slate-500">
                {isHospitality ? 'Total Rooms' : 'Support Hours'}
              </label>
              <input
                value={form.totalRoomsOrUnits}
                onChange={(e) => setForm({ ...form, totalRoomsOrUnits: e.target.value })}
                className="mt-1.5 w-full rounded-xl border border-stone-300 bg-[#FAF9F6] px-3 py-2 text-xs font-semibold text-slate-900"
              />
            </div>
            <div>
              <label className="text-[11px] font-bold uppercase text-slate-500">
                {isHospitality ? 'Check-In Time' : 'Opens At'}
              </label>
              <input
                value={form.checkInOrOpenTime}
                onChange={(e) => setForm({ ...form, checkInOrOpenTime: e.target.value })}
                className="mt-1.5 w-full rounded-xl border border-stone-300 bg-[#FAF9F6] px-3 py-2 text-xs text-slate-900"
              />
            </div>
            <div>
              <label className="text-[11px] font-bold uppercase text-slate-500">
                {isHospitality ? 'Check-Out Time' : 'Closes At'}
              </label>
              <input
                value={form.checkOutOrCloseTime}
                onChange={(e) => setForm({ ...form, checkOutOrCloseTime: e.target.value })}
                className="mt-1.5 w-full rounded-xl border border-stone-300 bg-[#FAF9F6] px-3 py-2 text-xs text-slate-900"
              />
            </div>
            <div>
              <label className="text-[11px] font-bold uppercase text-slate-500">Free Cancel Window (hrs)</label>
              <input
                value={form.freeCancelHours}
                onChange={(e) => setForm({ ...form, freeCancelHours: e.target.value })}
                className="mt-1.5 w-full rounded-xl border border-stone-300 bg-[#FAF9F6] px-3 py-2 text-xs text-slate-900"
              />
            </div>
          </div>

          {/* Room Categories / Offerings Table */}
          <div>
            <div className="flex items-center justify-between">
              <label className="text-[11px] font-bold uppercase text-slate-500">
                {isHospitality ? 'Room Categories & Starting Rates' : 'Products / Services & Starting Rates'}
              </label>
              <button
                type="button"
                onClick={addOfferingRow}
                className="inline-flex items-center gap-1 rounded-lg border border-stone-300 bg-[#FAF9F6] px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-100"
              >
                <Plus className="h-3 w-3" />
                <span>Add Row</span>
              </button>
            </div>
            <div className="mt-2 space-y-2">
              {form.offerings.map((row, idx) => (
                <div key={idx} className="grid grid-cols-1 gap-2 rounded-xl border border-stone-200 bg-[#FAF9F6] p-3 sm:grid-cols-12">
                  <input
                    value={row.name}
                    onChange={(e) => updateOffering(idx, 'name', e.target.value)}
                    placeholder={isHospitality ? 'Deluxe Room' : 'Service Name'}
                    className="rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs font-semibold sm:col-span-3"
                  />
                  <input
                    value={row.startingRate}
                    onChange={(e) => updateOffering(idx, 'startingRate', e.target.value)}
                    placeholder="4,500"
                    className="rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 font-mono text-xs sm:col-span-2"
                  />
                  <input
                    value={row.details}
                    onChange={(e) => updateOffering(idx, 'details', e.target.value)}
                    placeholder="Key features, capacity, inclusions..."
                    className="rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs sm:col-span-6"
                  />
                  <button
                    type="button"
                    onClick={() => removeOfferingRow(idx)}
                    className="inline-flex items-center justify-center rounded-lg border border-stone-200 bg-white p-1.5 text-slate-500 hover:text-red-700 sm:col-span-1"
                    title="Remove row"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                  </button>
                </div>
              ))}
            </div>
          </div>

          {/* Amenities / Highlights Pills */}
          <div>
            <label className="text-[11px] font-bold uppercase text-slate-500">
              {isHospitality ? 'Property Amenities & Guest Services' : 'Key Services & Capabilities'}
            </label>
            <div className="mt-2 flex flex-wrap gap-2">
              {amenityChoices.map((item) => {
                const active = form.selectedAmenities.includes(item);
                return (
                  <button
                    key={item}
                    type="button"
                    onClick={() => toggleAmenity(item)}
                    className={`rounded-full px-3 py-1.5 text-xs font-semibold transition ${
                      active
                        ? 'bg-emerald-700 text-white'
                        : 'border border-stone-300 bg-[#FAF9F6] text-slate-700 hover:bg-stone-100'
                    }`}
                  >
                    {active ? '✓ ' : '+ '}
                    {item}
                  </button>
                );
              })}
            </div>
          </div>

          <div>
            <label className="text-[11px] font-bold uppercase text-slate-500">
              Any Additional Facts or Special Policies (Optional)
            </label>
            <textarea
              rows={2}
              value={form.extraNotes}
              onChange={(e) => setForm({ ...form, extraNotes: e.target.value })}
              placeholder="e.g. Airport transfer is ₹1,200 per way. Pets are not permitted except certified service animals."
              className="mt-1.5 w-full rounded-xl border border-stone-300 bg-[#FAF9F6] p-3 text-xs text-slate-900"
            />
          </div>
        </div>
      )}

      {/* STEP 3: Safety Guardrail Switches & Activate */}
      {step === 3 && (
        <div className="mt-5 space-y-4">
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            {[
              {
                key: 'strictKbGrounding' as const,
                title: 'Strictly Use Verified Business Facts',
                desc: 'AI will never invent room counts, rates, or policies not entered here.',
              },
              {
                key: 'requireOtpForChanges' as const,
                title: 'Require OTP Before Cancellations / Changes',
                desc: 'Protects customer bookings and orders with quick identity verification.',
              },
              {
                key: 'instantHumanHandoff' as const,
                title: 'Instant Human Escalation When Requested',
                desc: 'Automatically raises a support ticket whenever a caller asks for a human.',
              },
              {
                key: 'noCardDataOverVoice' as const,
                title: 'Block Sensitive Card / Password Collection',
                desc: 'Prevents the AI from ever asking for credit card numbers or CVV over voice.',
              },
            ].map((toggle) => (
              <label
                key={toggle.key}
                className="flex cursor-pointer items-start gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4"
              >
                <input
                  type="checkbox"
                  checked={form[toggle.key]}
                  onChange={(e) => setForm({ ...form, [toggle.key]: e.target.checked })}
                  className="mt-0.5 h-4 w-4 accent-slate-900"
                />
                <div>
                  <p className="text-xs font-bold text-slate-900">{toggle.title}</p>
                  <p className="mt-0.5 text-[11px] text-slate-500">{toggle.desc}</p>
                </div>
              </label>
            ))}
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
            <div className="flex items-center gap-2 text-xs text-slate-800">
              <ShieldCheck className="h-4 w-4 text-emerald-700" />
              <span className="font-semibold">Require Supervisor Approval for refund exceptions above:</span>
            </div>
            <div className="flex items-center gap-1.5">
              <span className="text-xs font-bold text-slate-600">{form.currency}</span>
              <input
                value={form.supervisorThreshold}
                onChange={(e) => setForm({ ...form, supervisorThreshold: e.target.value })}
                className="w-28 rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 font-mono text-xs font-semibold"
              />
            </div>
          </div>

          <div className="rounded-xl border border-emerald-200 bg-emerald-50/70 p-4 text-xs text-emerald-950">
            <div className="flex items-center gap-2 font-bold">
              <Building2 className="h-4 w-4 text-emerald-700" />
              <span>Ready to Generate &amp; Activate for {form.businessName}</span>
            </div>
            <p className="mt-1 text-[11px] text-emerald-900">
              Clicking activate will publish a new versioned <strong>System Prompt &amp; Guardrails</strong> and
              automatically index{' '}
              <strong>{isHospitality ? '5 Public Knowledge Base docs + 1 Internal Staff SOP' : '3 Public docs + 1 Internal SOP'}</strong>.
              You can fine-tune everything anytime in Advanced Mode.
            </p>
          </div>
        </div>
      )}

      {/* Footer Navigation */}
      <div className="mt-6 flex flex-wrap items-center justify-between gap-3 border-t border-stone-200 pt-4">
        <div>
          {step > 1 && (
            <button
              type="button"
              disabled={applying}
              onClick={() => setStep((s) => (s === 3 ? 2 : 1))}
              className="inline-flex items-center gap-1.5 rounded-xl border border-stone-300 bg-white px-4 py-2 text-xs font-semibold text-slate-800 hover:bg-stone-50"
            >
              <ArrowLeft className="h-3.5 w-3.5" />
              <span>Back</span>
            </button>
          )}
        </div>

        <div className="flex items-center gap-3">
          {progressText && (
            <span className="inline-flex items-center gap-1.5 text-xs font-medium text-emerald-800">
              <Loader2 className="h-3.5 w-3.5 animate-spin" />
              <span>{progressText}</span>
            </span>
          )}
          {step < 3 ? (
            <button
              type="button"
              onClick={() => setStep((s) => (s === 1 ? 2 : 3))}
              className="inline-flex items-center gap-1.5 rounded-xl bg-slate-900 px-5 py-2.5 text-xs font-semibold text-white hover:bg-slate-800"
            >
              <span>Continue</span>
              <ArrowRight className="h-3.5 w-3.5" />
            </button>
          ) : (
            <button
              type="button"
              disabled={applying || (!canManageAi && !canManageKb)}
              onClick={handleActivate}
              className="inline-flex items-center gap-2 rounded-xl bg-emerald-700 px-5 py-2.5 text-xs font-semibold text-white shadow-sm hover:bg-emerald-800 disabled:opacity-60"
            >
              {applying ? <Loader2 className="h-4 w-4 animate-spin" /> : <CheckCircle2 className="h-4 w-4" />}
              <span>{applying ? 'Building AI Assistant...' : 'Build & Activate My AI Assistant'}</span>
            </button>
          )}
        </div>
      </div>
    </div>
  );
};
