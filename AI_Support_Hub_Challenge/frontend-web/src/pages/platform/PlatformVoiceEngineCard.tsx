import React, { useEffect, useState } from 'react';
import { AlertTriangle, CheckCircle2, Loader2, Mic, RefreshCw, Sparkles } from 'lucide-react';
import { platformVoiceApi, type PlatformVoiceSettingsDto } from '../../services/apiClient';

interface PlatformVoiceEngineCardProps {
  canManageEngine: boolean;
}

const ROUTING_MODES = [
  { key: 'AUTO', label: 'Auto (EN -> Deepgram, Indic -> Primary)' },
  { key: 'AI4BHARAT_LOCAL', label: 'Force Local AI4Bharat (:8095)' },
  { key: 'SARVAM', label: 'Force Sarvam AI (Cloud)' },
  { key: 'BHASHINI', label: 'Force Bhashini / AI4Bharat (Cloud)' },
  { key: 'DEEPGRAM', label: 'Force Deepgram (Cloud)' },
];

const INDIC_PRIMARIES = [
  { key: 'AI4BHARAT_LOCAL', label: 'AI4Bharat Local (:8095)' },
  { key: 'SARVAM', label: 'Sarvam AI (Cloud)' },
  { key: 'BHASHINI', label: 'Bhashini (Cloud)' },
  { key: 'DEEPGRAM', label: 'Deepgram (Fallback)' },
];

export const PlatformVoiceEngineCard: React.FC<PlatformVoiceEngineCardProps> = ({ canManageEngine }) => {
  const [settings, setSettings] = useState<PlatformVoiceSettingsDto | null>(null);
  const [routingMode, setRoutingMode] = useState<string>('AUTO');
  const [indicPrimary, setIndicPrimary] = useState<string>('AI4BHARAT_LOCAL');
  const [loading, setLoading] = useState<boolean>(true);
  const [saving, setSaving] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [successMsg, setSuccessMsg] = useState<string | null>(null);

  const loadSettings = async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await platformVoiceApi.getSpeechSettings();
      setSettings(res.data);
      setRoutingMode(res.data.routingMode);
      setIndicPrimary(res.data.indicPrimary);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to reach Voice Speech Engine settings.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadSettings();
  }, []);

  const handleSave = async () => {
    setSaving(true);
    setError(null);
    setSuccessMsg(null);
    try {
      const res = await platformVoiceApi.updateSpeechSettings({ routingMode, indicPrimary });
      setSettings(res.data);
      setRoutingMode(res.data.routingMode);
      setIndicPrimary(res.data.indicPrimary);
      setSuccessMsg(
        `Switched global voice speech routing to mode=${res.data.routingMode} (Indic primary: ${res.data.indicPrimary}). Active immediately with zero restart.`
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to update voice speech engine.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-stone-200 pb-4">
        <div className="flex items-center gap-2.5">
          <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-emerald-900 text-white">
            <Mic className="h-4 w-4" />
          </div>
          <div>
            <h2 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
              Global Voice Speech Engine (Multilingual STT / TTS)
            </h2>
            <p className="text-xs text-slate-500">
              Switch between Deepgram, Local AI4Bharat (:8095), Sarvam AI, and Bhashini with zero restart.
            </p>
          </div>
        </div>
        <div className="flex items-center gap-2">
          {settings && (
            <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 px-3 py-1 text-xs font-bold text-emerald-800">
              <Sparkles className="h-3.5 w-3.5 text-emerald-700" />
              {settings.routingMode === 'AUTO'
                ? `AUTO · Indic: ${settings.indicPrimary}`
                : `Active: ${settings.routingMode}`}
            </span>
          )}
          <button
            type="button"
            onClick={loadSettings}
            disabled={loading}
            className="inline-flex items-center gap-1 rounded-lg border border-stone-200 px-2.5 py-1 text-[11px] font-semibold text-slate-600 hover:bg-stone-50"
          >
            <RefreshCw className={`h-3 w-3 ${loading ? 'animate-spin' : ''}`} />
            Health
          </button>
        </div>
      </div>

      {loading && (
        <div className="flex items-center gap-2 py-5 text-xs text-slate-500">
          <Loader2 className="h-4 w-4 animate-spin" />
          <span>Checking live speech engine health...</span>
        </div>
      )}

      {error && (
        <div className="mt-4 flex items-center gap-2 rounded-xl border border-red-200 bg-red-50 px-3.5 py-2.5 text-xs text-red-900">
          <AlertTriangle className="h-4 w-4 shrink-0 text-red-700" />
          <span>{error}</span>
        </div>
      )}

      {successMsg && (
        <div className="mt-4 flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-3.5 py-2.5 text-xs text-emerald-900">
          <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-700" />
          <span>{successMsg}</span>
        </div>
      )}

      {!loading && settings && (
        <div className="mt-4 space-y-4">
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {settings.availableProviders.map((provider) => {
              const selected =
                routingMode === provider.providerKey ||
                (routingMode === 'AUTO' && indicPrimary === provider.providerKey);
              const fallbackLiveRole =
                settings.routingMode === 'AUTO'
                  ? provider.providerKey === 'DEEPGRAM' && settings.indicPrimary === 'DEEPGRAM'
                    ? 'LIVE'
                    : provider.providerKey === 'DEEPGRAM'
                    ? 'LIVE · EN'
                    : provider.providerKey === settings.indicPrimary
                    ? 'LIVE · INDIC'
                    : null
                  : settings.routingMode === provider.providerKey
                  ? 'LIVE'
                  : null;
              const liveBadge = provider.activeRole ?? fallbackLiveRole;
              const isLocalSidecar = provider.providerKey === 'AI4BHARAT_LOCAL';
              const statusLabel = provider.configured
                ? isLocalSidecar
                  ? '✓ Sidecar Reachable (:8095)'
                  : '✓ Env Key Configured'
                : isLocalSidecar
                ? 'Sidecar Offline (:8095)'
                : 'Set API Key in Env';
              return (
                <button
                  key={provider.providerKey}
                  type="button"
                  disabled={!canManageEngine}
                  onClick={() => {
                    setRoutingMode(provider.providerKey);
                    if (provider.providerKey !== 'DEEPGRAM') {
                      setIndicPrimary(provider.providerKey);
                    }
                    setSuccessMsg(null);
                  }}
                  className={`rounded-xl border p-3.5 text-left transition ${
                    selected
                      ? 'border-emerald-700 bg-emerald-50/40 ring-1 ring-emerald-700'
                      : 'border-stone-200 bg-white hover:border-stone-300'
                  } ${!canManageEngine ? 'cursor-default opacity-80' : ''}`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-xs font-bold text-slate-900">{provider.displayName}</span>
                    {liveBadge && (
                      <span className="shrink-0 rounded-full bg-slate-900 px-2 py-0.5 text-[10px] font-bold text-white">
                        {liveBadge}
                      </span>
                    )}
                  </div>
                  <p className="mt-1.5 text-[11px] leading-snug text-slate-500">{provider.description}</p>
                  <p
                    className={`mt-2 text-[11px] font-semibold ${
                      provider.configured ? 'text-emerald-700' : 'text-amber-700'
                    }`}
                  >
                    {statusLabel}
                  </p>
                </button>
              );
            })}
          </div>

          <div className="flex flex-wrap items-end gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-3.5">
            <div className="min-w-[220px] flex-1">
              <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-500">
                Routing Mode
              </label>
              <select
                value={routingMode}
                disabled={!canManageEngine}
                onChange={(e) => setRoutingMode(e.target.value)}
                className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs font-semibold text-slate-800"
              >
                {ROUTING_MODES.map((m) => (
                  <option key={m.key} value={m.key}>
                    {m.label}
                  </option>
                ))}
              </select>
            </div>

            {routingMode === 'AUTO' && (
              <div className="min-w-[200px] flex-1">
                <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-500">
                  Indic Primary (Indian Languages)
                </label>
                <select
                  value={indicPrimary}
                  disabled={!canManageEngine}
                  onChange={(e) => setIndicPrimary(e.target.value)}
                  className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs font-semibold text-slate-800"
                >
                  {INDIC_PRIMARIES.map((p) => (
                    <option key={p.key} value={p.key}>
                      {p.label}
                    </option>
                  ))}
                </select>
              </div>
            )}

            {canManageEngine && (
              <button
                type="button"
                onClick={handleSave}
                disabled={saving}
                className="inline-flex items-center gap-1.5 rounded-xl bg-slate-900 px-4 py-2 text-xs font-bold text-white hover:bg-slate-800 disabled:opacity-50"
              >
                {saving && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                <span>Apply Speech Engine</span>
              </button>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
