import React, { useEffect, useState } from 'react';
import { AlertTriangle, CheckCircle2, Cpu, Loader2, Sparkles } from 'lucide-react';
import { platformAiApi, type PlatformLlmSettingsDto } from '../../services/apiClient';

interface PlatformAiEngineCardProps {
  canManageEngine: boolean;
}

const SUGGESTED_MODELS: Record<string, string[]> = {
  GEMINI: ['gemini-3.5-flash-lite', 'gemini-3.8-flash', 'gemini-3.8-pro'],
  OPENAI: ['gpt-4o-mini', 'gpt-4.1-mini', 'llama-3.3-70b-versatile', 'llama-3.1-8b-instant'],
  GROK: ['grok-3-mini', 'grok-3'],
  OLLAMA: ['llama3.2:3b', 'llama3.2:1b', 'llama3.1'],
};

export const PlatformAiEngineCard: React.FC<PlatformAiEngineCardProps> = ({ canManageEngine }) => {
  const [settings, setSettings] = useState<PlatformLlmSettingsDto | null>(null);
  const [selectedProvider, setSelectedProvider] = useState<string>('OLLAMA');
  const [modelInput, setModelInput] = useState<string>('');
  const [loading, setLoading] = useState<boolean>(true);
  const [saving, setSaving] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [successMsg, setSuccessMsg] = useState<string | null>(null);

  const loadSettings = async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await platformAiApi.getLlmSettings();
      setSettings(res.data);
      setSelectedProvider(res.data.activeProvider);
      setModelInput(res.data.activeModel);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to reach AI Engine settings.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadSettings();
  }, []);

  const handleSelectProvider = (providerKey: string) => {
    setSelectedProvider(providerKey);
    setSuccessMsg(null);
    setError(null);
    const matched = settings?.availableProviders.find((p) => p.providerKey === providerKey);
    if (matched) {
      setModelInput(
        providerKey === settings?.activeProvider ? settings.activeModel : matched.defaultModel
      );
    }
  };

  const handleSave = async () => {
    setSaving(true);
    setError(null);
    setSuccessMsg(null);
    try {
      const res = await platformAiApi.updateLlmSettings({
        activeProvider: selectedProvider,
        activeModel: modelInput.trim() || undefined,
      });
      setSettings(res.data);
      setSelectedProvider(res.data.activeProvider);
      setModelInput(res.data.activeModel);
      setSuccessMsg(
        `Switched global active AI engine to ${res.data.activeProvider} (${res.data.activeModel}). All voice & chat turns now use this engine immediately.`
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to switch active AI engine.');
    } finally {
      setSaving(false);
    }
  };

  const chosenProviderObj = settings?.availableProviders.find(
    (p) => p.providerKey === selectedProvider
  );

  return (
    <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-stone-200 pb-4">
        <div className="flex items-center gap-2.5">
          <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-slate-900 text-white">
            <Cpu className="h-4 w-4" />
          </div>
          <div>
            <h2 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
              Global Active AI Engine (Single Platform LLM)
            </h2>
            <p className="text-xs text-slate-500">
              API keys stay securely in server environment variables. Switch the active engine for
              all tenants with zero restart.
            </p>
          </div>
        </div>
        {settings && (
          <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-50 px-3 py-1 text-xs font-bold text-emerald-800">
            <Sparkles className="h-3.5 w-3.5 text-emerald-700" />
            Active: {settings.activeProvider} · {settings.activeModel}
          </span>
        )}
      </div>

      {loading && (
        <div className="flex items-center gap-2 py-6 text-xs text-slate-500">
          <Loader2 className="h-4 w-4 animate-spin" />
          <span>Loading configured LLM providers...</span>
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
            {settings.availableProviders.map((prov) => {
              const isSelected = selectedProvider === prov.providerKey;
              return (
                <button
                  key={prov.providerKey}
                  type="button"
                  disabled={!canManageEngine}
                  onClick={() => handleSelectProvider(prov.providerKey)}
                  className={`rounded-xl border p-3.5 text-left transition ${
                    isSelected
                      ? 'border-slate-900 bg-stone-50 ring-1 ring-slate-900'
                      : 'border-stone-200 bg-white hover:border-stone-300'
                  } disabled:cursor-default`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-xs font-bold text-slate-900">{prov.displayName}</span>
                    {prov.active && (
                      <span className="rounded-full bg-slate-900 px-2 py-0.5 text-[10px] font-bold text-white">
                        LIVE
                      </span>
                    )}
                  </div>
                  <p className="mt-1 font-mono text-[11px] text-slate-500">
                    {prov.active ? settings.activeModel : prov.defaultModel}
                  </p>
                  <p
                    className={`mt-2 text-[11px] font-semibold ${
                      prov.configured ? 'text-emerald-700' : 'text-amber-700'
                    }`}
                  >
                    {prov.configured ? '✓ Env Key Configured' : 'Set API Key in Env'}
                  </p>
                </button>
              );
            })}
          </div>

          {canManageEngine && (
            <div className="flex flex-wrap items-end justify-between gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
              <div className="min-w-[240px] flex-1">
                <label className="block text-[11px] font-bold uppercase text-slate-500">
                  Active Model Identifier ({selectedProvider})
                </label>
                <input
                  type="text"
                  value={modelInput}
                  onChange={(e) => setModelInput(e.target.value)}
                  placeholder={chosenProviderObj?.defaultModel || 'Model name'}
                  className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 font-mono text-xs text-slate-900 focus:border-slate-900 focus:outline-none"
                />
                {SUGGESTED_MODELS[selectedProvider] && (
                  <div className="mt-2 flex flex-wrap items-center gap-1.5">
                    <span className="text-[10px] font-semibold uppercase text-slate-400">Quick pick:</span>
                    {SUGGESTED_MODELS[selectedProvider].map((m) => (
                      <button
                        key={m}
                        type="button"
                        onClick={() => setModelInput(m)}
                        className={`rounded-md border px-2 py-0.5 font-mono text-[10px] transition ${
                          modelInput === m
                            ? 'border-slate-900 bg-slate-900 text-white'
                            : 'border-stone-300 bg-white text-slate-700 hover:bg-stone-100'
                        }`}
                      >
                        {m}
                      </button>
                    ))}
                  </div>
                )}
              </div>
              <button
                type="button"
                disabled={saving || !chosenProviderObj?.configured}
                onClick={handleSave}
                className="inline-flex items-center gap-2 rounded-xl bg-slate-900 px-5 py-2.5 text-xs font-semibold text-white transition hover:bg-slate-800 disabled:opacity-50"
              >
                {saving ? (
                  <>
                    <Loader2 className="h-3.5 w-3.5 animate-spin" />
                    <span>Switching Engine...</span>
                  </>
                ) : (
                  <span>Activate {selectedProvider} Globally</span>
                )}
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
