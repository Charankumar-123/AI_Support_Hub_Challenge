import React, { useEffect, useState } from 'react';
import { AlertTriangle, CheckCircle2, CreditCard, Loader2, Plus, Save } from 'lucide-react';
import { platformBillingApi } from '../../services/apiClient';
import type {
  AdminCreditPackDto,
  AdminPlanDto,
  AdminRateCardDto,
  PaymentTransactionSummaryDto,
} from '../../types/api';
import { formatCredits, formatPaiseToInr } from '../../utils/dateAndFormat';

interface Props {
  canViewCatalog: boolean;
  canManagePlans: boolean;
  canManagePacks: boolean;
  canManageRateCards: boolean;
  canViewTransactions: boolean;
}

export const PlatformBillingCatalogTab: React.FC<Props> = ({
  canViewCatalog,
  canManagePlans,
  canManagePacks,
  canManageRateCards,
  canViewTransactions,
}) => {
  const [plans, setPlans] = useState<AdminPlanDto[]>([]);
  const [packs, setPacks] = useState<AdminCreditPackDto[]>([]);
  const [rateCards, setRateCards] = useState<AdminRateCardDto[]>([]);
  const [transactions, setTransactions] = useState<PaymentTransactionSummaryDto[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [saving, setSaving] = useState<boolean>(false);
  const [banner, setBanner] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  // Plan editor state
  const [editingPlan, setEditingPlan] = useState<Omit<AdminPlanDto, 'updatedAtUtc'> | null>(null);
  // Credit pack editor state
  const [editingPack, setEditingPack] = useState<Omit<AdminCreditPackDto, 'updatedAtUtc'> | null>(null);

  const loadData = async () => {
    setLoading(true);
    try {
      const jobs: Promise<void>[] = [];
      if (canViewCatalog || canManagePlans) {
        jobs.push(platformBillingApi.listPlans().then((r) => setPlans(r.data)));
      }
      if (canViewCatalog || canManagePacks) {
        jobs.push(platformBillingApi.listCreditPacks().then((r) => setPacks(r.data)));
      }
      if (canViewCatalog || canManageRateCards) {
        jobs.push(platformBillingApi.listRateCards().then((r) => setRateCards(r.data)));
      }
      if (canViewTransactions) {
        jobs.push(platformBillingApi.listTransactions(0, 20).then((r) => setTransactions(r.data.content)));
      }
      await Promise.all(jobs);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to load billing catalog.' });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, [canViewCatalog, canManagePlans, canManagePacks, canManageRateCards, canViewTransactions]);

  const handleSavePlan = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingPlan) return;
    setSaving(true);
    setBanner(null);
    try {
      await platformBillingApi.upsertPlan(editingPlan);
      setEditingPlan(null);
      setBanner({ type: 'ok', text: `Saved subscription plan ${editingPlan.planCode}. Live catalog updated.` });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to save plan.' });
    } finally {
      setSaving(false);
    }
  };

  const handleSavePack = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingPack) return;
    setSaving(true);
    setBanner(null);
    try {
      await platformBillingApi.upsertCreditPack(editingPack);
      setEditingPack(null);
      setBanner({ type: 'ok', text: `Saved credit pack ${editingPack.packCode}. Live catalog updated.` });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to save credit pack.' });
    } finally {
      setSaving(false);
    }
  };

  const handleUpdateRateCard = async (card: AdminRateCardDto, newCreditsPerUnit: number) => {
    setSaving(true);
    setBanner(null);
    try {
      await platformBillingApi.updateRateCard(card.usageCategory, {
        displayName: card.displayName,
        creditsPerUnit: newCreditsPerUnit,
        unitLabel: card.unitLabel,
        chargePolicy: card.chargePolicy,
        isActive: card.isActive,
      });
      setBanner({ type: 'ok', text: `Updated rate card ${card.usageCategory} to ${newCreditsPerUnit} credits.` });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to update rate card.' });
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return (
      <div className="flex items-center gap-2 py-12 text-xs text-slate-600">
        <Loader2 className="h-4 w-4 animate-spin text-slate-900" />
        <span>Loading dynamic subscription &amp; credit catalog...</span>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      {banner && (
        <div
          className={`flex items-center gap-2 rounded-xl border px-4 py-3 text-xs ${
            banner.type === 'ok'
              ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
              : 'border-red-200 bg-red-50 text-red-900'
          }`}
        >
          {banner.type === 'ok' ? (
            <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-700" />
          ) : (
            <AlertTriangle className="h-4 w-4 shrink-0 text-red-700" />
          )}
          <span>{banner.text}</span>
        </div>
      )}

      {/* 1. Subscription Plans */}
      {(canViewCatalog || canManagePlans) && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="flex items-center justify-between">
            <div>
              <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                Subscription Plans (Live on Landing &amp; Onboarding)
              </h3>
              <p className="text-xs text-slate-500">
                Create, edit, or deactivate plans dynamically without code deployments.
              </p>
            </div>
            {canManagePlans && (
              <button
                type="button"
                onClick={() =>
                  setEditingPlan({
                    planCode: 'CUSTOM_TIER',
                    displayName: 'Custom Plan',
                    tagline: 'Tailored support operations tier.',
                    monthlyPricePaise: 999900,
                    annualPricePaise: 9999000,
                    monthlyPriceUsd: 119,
                    includedMonthlyCredits: 25000,
                    maxAgentSeats: 15,
                    entitlements: ['OMNICHANNEL_CHAT', 'RAG_KNOWLEDGE', 'TICKET_SLA'],
                    highlightBadge: null,
                    sortOrder: plans.length + 1,
                    isActive: true,
                  })
                }
                className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-2 text-xs font-semibold text-white hover:bg-slate-800"
              >
                <Plus className="h-3.5 w-3.5" />
                <span>Add Plan</span>
              </button>
            )}
          </div>

          {editingPlan && (
            <form onSubmit={handleSavePlan} className="mt-4 grid grid-cols-1 gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4 sm:grid-cols-3">
              <div>
                <label className="text-[11px] font-bold text-slate-700">Plan Code</label>
                <input
                  value={editingPlan.planCode}
                  onChange={(e) => setEditingPlan({ ...editingPlan, planCode: e.target.value.toUpperCase() })}
                  className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-1.5 font-mono text-xs"
                  required
                />
              </div>
              <div>
                <label className="text-[11px] font-bold text-slate-700">Display Name</label>
                <input
                  value={editingPlan.displayName}
                  onChange={(e) => setEditingPlan({ ...editingPlan, displayName: e.target.value })}
                  className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
                  required
                />
              </div>
              <div>
                <label className="text-[11px] font-bold text-slate-700">Monthly Price (Paise)</label>
                <input
                  type="number"
                  value={editingPlan.monthlyPricePaise}
                  onChange={(e) => setEditingPlan({ ...editingPlan, monthlyPricePaise: Number(e.target.value) })}
                  className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
                  required
                />
              </div>
              <div>
                <label className="text-[11px] font-bold text-slate-700">Annual Price (Paise)</label>
                <input
                  type="number"
                  value={editingPlan.annualPricePaise}
                  onChange={(e) => setEditingPlan({ ...editingPlan, annualPricePaise: Number(e.target.value) })}
                  className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
                  required
                />
              </div>
              <div>
                <label className="text-[11px] font-bold text-slate-700">Monthly Included Credits</label>
                <input
                  type="number"
                  value={editingPlan.includedMonthlyCredits}
                  onChange={(e) => setEditingPlan({ ...editingPlan, includedMonthlyCredits: Number(e.target.value) })}
                  className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
                  required
                />
              </div>
              <div>
                <label className="text-[11px] font-bold text-slate-700">Max Agent Seats</label>
                <input
                  type="number"
                  value={editingPlan.maxAgentSeats}
                  onChange={(e) => setEditingPlan({ ...editingPlan, maxAgentSeats: Number(e.target.value) })}
                  className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
                  required
                />
              </div>
              <div className="sm:col-span-2">
                <label className="text-[11px] font-bold text-slate-700">Tagline</label>
                <input
                  value={editingPlan.tagline}
                  onChange={(e) => setEditingPlan({ ...editingPlan, tagline: e.target.value })}
                  className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
                  required
                />
              </div>
              <div className="flex items-end gap-2">
                <label className="flex items-center gap-2 text-xs font-semibold text-slate-700">
                  <input
                    type="checkbox"
                    checked={editingPlan.isActive}
                    onChange={(e) => setEditingPlan({ ...editingPlan, isActive: e.target.checked })}
                  />
                  Active
                </label>
                <button
                  type="submit"
                  disabled={saving}
                  className="ml-auto inline-flex items-center gap-1 rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white"
                >
                  <Save className="h-3.5 w-3.5" />
                  Save
                </button>
                <button
                  type="button"
                  onClick={() => setEditingPlan(null)}
                  className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700"
                >
                  Cancel
                </button>
              </div>
            </form>
          )}

          <div className="mt-4 grid grid-cols-1 gap-4 md:grid-cols-3">
            {plans.map((p) => (
              <div key={p.planCode} className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
                <div className="flex items-center justify-between">
                  <span className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">{p.displayName}</span>
                  <span
                    className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                      p.isActive ? 'bg-emerald-100 text-emerald-800' : 'bg-stone-200 text-slate-600'
                    }`}
                  >
                    {p.isActive ? 'ACTIVE' : 'INACTIVE'}
                  </span>
                </div>
                <p className="mt-1 font-mono text-[11px] text-slate-500">{p.planCode}</p>
                <p className="mt-2 text-sm font-bold text-slate-900 tabular-nums">
                  {formatPaiseToInr(p.monthlyPricePaise)} / mo · {formatCredits(p.includedMonthlyCredits)} credits
                </p>
                {canManagePlans && (
                  <button
                    type="button"
                    onClick={() => setEditingPlan({ ...p })}
                    className="mt-3 rounded-lg border border-stone-300 bg-white px-3 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
                  >
                    Edit Plan
                  </button>
                )}
              </div>
            ))}
          </div>
        </div>
      )}

      {/* 2. Credit Top-Up Packs */}
      {(canViewCatalog || canManagePacks) && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="flex items-center justify-between">
            <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
              Credit Top-Up Packs
            </h3>
            {canManagePacks && (
              <button
                type="button"
                onClick={() =>
                  setEditingPack({
                    packCode: 'PACK_50K',
                    displayName: '+55,000 Credits (10% Bonus)',
                    credits: 55000,
                    pricePaise: 1699900,
                    priceUsd: 205,
                    bonusPercentage: 10,
                    sortOrder: packs.length + 1,
                    isActive: true,
                  })
                }
                className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3 py-2 text-xs font-semibold text-white hover:bg-slate-800"
              >
                <Plus className="h-3.5 w-3.5" />
                <span>Add Pack</span>
              </button>
            )}
          </div>

          {editingPack && (
            <form onSubmit={handleSavePack} className="mt-4 grid grid-cols-1 gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4 sm:grid-cols-3">
              <input
                value={editingPack.packCode}
                onChange={(e) => setEditingPack({ ...editingPack, packCode: e.target.value.toUpperCase() })}
                placeholder="PACK_CODE"
                className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 font-mono text-xs"
                required
              />
              <input
                value={editingPack.displayName}
                onChange={(e) => setEditingPack({ ...editingPack, displayName: e.target.value })}
                placeholder="Display Name"
                className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
                required
              />
              <input
                type="number"
                value={editingPack.credits}
                onChange={(e) => setEditingPack({ ...editingPack, credits: Number(e.target.value) })}
                placeholder="Credits"
                className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
                required
              />
              <input
                type="number"
                value={editingPack.pricePaise}
                onChange={(e) => setEditingPack({ ...editingPack, pricePaise: Number(e.target.value) })}
                placeholder="Price Paise"
                className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
                required
              />
              <label className="flex items-center gap-2 text-xs font-semibold text-slate-700">
                <input
                  type="checkbox"
                  checked={editingPack.isActive}
                  onChange={(e) => setEditingPack({ ...editingPack, isActive: e.target.checked })}
                />
                Active
              </label>
              <div className="flex justify-end gap-2">
                <button type="submit" disabled={saving} className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white">
                  Save Pack
                </button>
                <button type="button" onClick={() => setEditingPack(null)} className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs">
                  Cancel
                </button>
              </div>
            </form>
          )}

          <div className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {packs.map((c) => (
              <div key={c.packCode} className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
                <div className="flex items-center justify-between">
                  <span className="font-mono text-xs font-bold text-slate-900">{c.packCode}</span>
                  <span className={`text-[10px] font-bold ${c.isActive ? 'text-emerald-700' : 'text-slate-400'}`}>
                    {c.isActive ? 'ACTIVE' : 'INACTIVE'}
                  </span>
                </div>
                <p className="mt-1 text-xs text-slate-600">{c.displayName}</p>
                <p className="mt-2 text-sm font-bold text-slate-900 tabular-nums">
                  {formatPaiseToInr(c.pricePaise)} · {formatCredits(c.credits)} cr
                </p>
                {canManagePacks && (
                  <button
                    type="button"
                    onClick={() => setEditingPack({ ...c })}
                    className="mt-2.5 rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800"
                  >
                    Edit Pack
                  </button>
                )}
              </div>
            ))}
          </div>
        </div>
      )}

      {/* 3. Credit Rate Cards */}
      {(canViewCatalog || canManageRateCards) && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
            Credit Consumption Rate Cards
          </h3>
          <div className="mt-4 divide-y divide-stone-100">
            {rateCards.map((rc) => (
              <div key={rc.usageCategory} className="flex flex-wrap items-center justify-between gap-3 py-3 text-xs">
                <div>
                  <p className="font-semibold text-slate-900">{rc.displayName}</p>
                  <p className="text-[11px] text-slate-500">{rc.chargePolicy}</p>
                </div>
                <div className="flex items-center gap-2">
                  <span className="rounded-lg bg-stone-100 px-2.5 py-1 font-mono font-bold text-slate-900">
                    {rc.creditsPerUnit} cr / {rc.unitLabel}
                  </span>
                  {canManageRateCards && (
                    <button
                      type="button"
                      disabled={saving}
                      onClick={() => {
                        const next = window.prompt(
                          `Set new credits per unit for ${rc.displayName}:`,
                          String(rc.creditsPerUnit)
                        );
                        if (next !== null && !Number.isNaN(Number(next))) {
                          handleUpdateRateCard(rc, Number(next));
                        }
                      }}
                      className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
                    >
                      Edit Rate
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* 4. Payment Transactions */}
      {canViewTransactions && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="flex items-center gap-2">
            <CreditCard className="h-4 w-4 text-slate-800" />
            <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
              Razorpay Payment Transactions
            </h3>
          </div>
          <div className="mt-4 overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
                  <th className="pb-2 pr-4">Order ID</th>
                  <th className="pb-2 pr-4">Payment ID</th>
                  <th className="pb-2 pr-4">Amount</th>
                  <th className="pb-2 pr-4">Status</th>
                  <th className="pb-2">Verified Via</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {transactions.length === 0 ? (
                  <tr>
                    <td colSpan={5} className="py-6 text-center text-slate-500">
                      No Razorpay transactions yet.
                    </td>
                  </tr>
                ) : (
                  transactions.map((tx) => (
                    <tr key={tx.id}>
                      <td className="py-2.5 pr-4 font-mono text-[11px] text-slate-900">{tx.razorpayOrderId}</td>
                      <td className="py-2.5 pr-4 font-mono text-[11px] text-slate-600">{tx.razorpayPaymentId || '—'}</td>
                      <td className="py-2.5 pr-4 font-semibold tabular-nums text-slate-900">
                        {formatPaiseToInr(tx.capturedAmountPaise ?? tx.expectedAmountPaise)}
                      </td>
                      <td className="py-2.5 pr-4">
                        <span className="rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-bold text-emerald-800">
                          {tx.status}
                        </span>
                      </td>
                      <td className="py-2.5 text-[11px] text-slate-600">{tx.verifiedVia || '—'}</td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
};
