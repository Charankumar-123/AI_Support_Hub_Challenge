import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertTriangle,
  CheckCircle2,
  Copy,
  ExternalLink,
  KeyRound,
  Loader2,
  Phone,
  Plug,
  Plus,
  Radio,
  Settings2,
  X,
} from 'lucide-react';
import { integrationStudioApi, supportOrgConfigApi } from '../../services/workspaceApi';
import type { ChannelConfigDto, ConnectorSummaryDto, IntegrationSummaryDto } from '../../types/workspace';

interface Props {
  tenantKey: string;
  canViewIntegrations: boolean;
  canManageIntegrations: boolean;
  canManageChannels: boolean;
}

export const WorkspaceIntegrationsChannelsTab: React.FC<Props> = ({
  tenantKey,
  canViewIntegrations,
  canManageIntegrations,
  canManageChannels,
}) => {
  const [integrations, setIntegrations] = useState<IntegrationSummaryDto[]>([]);
  const [connectors, setConnectors] = useState<ConnectorSummaryDto[]>([]);
  const [channels, setChannels] = useState<ChannelConfigDto[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [saving, setSaving] = useState<boolean>(false);
  const [banner, setBanner] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  const [newIntName, setNewIntName] = useState<string>('');
  const [newIntType, setNewIntType] = useState<string>('EMBEDDED_SDK');

  // Inline Channel & Phone Number Editor
  const [editingChannel, setEditingChannel] = useState<ChannelConfigDto | null>(null);
  const [editProvider, setEditProvider] = useState<string>('');
  const [editEndpoint, setEditEndpoint] = useState<string>('');
  const [editExternalAccountId, setEditExternalAccountId] = useState<string>('');
  const [editAllowedDomains, setEditAllowedDomains] = useState<string>('');
  const [editApiCredential, setEditApiCredential] = useState<string>('');
  const [editWelcome, setEditWelcome] = useState<string>('');
  const [editEnabled, setEditEnabled] = useState<boolean>(true);
  const [copiedWebhook, setCopiedWebhook] = useState<boolean>(false);

  const openChannelEditor = (ch: ChannelConfigDto) => {
    setEditingChannel(ch);
    setEditProvider(ch.providerName || 'TWILIO');
    setEditEndpoint(ch.endpointAddress || '');
    setEditExternalAccountId(ch.externalAccountId || '');
    setEditAllowedDomains(ch.allowedDomains || '');
    setEditApiCredential('');
    setEditWelcome(ch.welcomeMessage || '');
    setEditEnabled(ch.isEnabled);
    setBanner(null);
  };

  const handleSaveChannelConfig = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingChannel) return;
    setSaving(true);
    setBanner(null);
    try {
      await supportOrgConfigApi.updateChannel(editingChannel.channelType, {
        displayName: editingChannel.displayName,
        isEnabled: editEnabled,
        providerName: editProvider,
        endpointAddress: editEndpoint.trim() || undefined,
        externalAccountId: editExternalAccountId.trim() || undefined,
        allowedDomains: editAllowedDomains.trim() || undefined,
        apiCredential: editApiCredential.trim() || undefined,
        welcomeMessage: editWelcome.trim() || editingChannel.welcomeMessage,
      });
      setBanner({
        type: 'ok',
        text: `${editingChannel.displayName} saved${editingChannel.channelType === 'TELEPHONE_CALL' || editingChannel.channelType === 'WHATSAPP'
            ? ' & synced to global multi-tenant routing directory.'
            : '.'
          }`,
      });
      setEditingChannel(null);
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to save channel settings.' });
    } finally {
      setSaving(false);
    }
  };

  const handleTestChannel = async (channelType: string) => {
    setSaving(true);
    setBanner(null);
    try {
      const res = await supportOrgConfigApi.testChannel(channelType);
      setBanner({
        type: res.data.status === 'FAILED' ? 'err' : 'ok',
        text: `[${res.data.status}] ${res.data.message}`,
      });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Channel verification failed.' });
    } finally {
      setSaving(false);
    }
  };

  const handleRotateChannelSecret = async (channelType: string) => {
    const newSecret = window.prompt('Enter new API token / SMTP password / webhook secret (min 8 chars) to encrypt at rest:');
    if (!newSecret || newSecret.trim().length < 8) return;
    setSaving(true);
    setBanner(null);
    try {
      const res = await supportOrgConfigApi.rotateChannelSecret(channelType, newSecret.trim());
      setBanner({
        type: 'ok',
        text: `${res.data.displayName} credentials rotated & AES-256-GCM encrypted (${res.data.credentialsHint}).`,
      });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Credential rotation failed.' });
    } finally {
      setSaving(false);
    }
  };

  const loadData = async () => {
    setLoading(true);
    try {
      const jobs: Promise<void>[] = [];
      if (canViewIntegrations || canManageIntegrations) {
        jobs.push(integrationStudioApi.listIntegrations().then((r) => setIntegrations(r.data)));
        jobs.push(integrationStudioApi.listConnectors().then((r) => setConnectors(r.data)));
      }
      if (canManageChannels) {
        jobs.push(supportOrgConfigApi.listChannels().then((r) => setChannels(r.data)));
      }
      await Promise.all(jobs);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to load integrations & channels.' });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, [canViewIntegrations, canManageIntegrations, canManageChannels]);

  const handleCreateIntegration = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    setBanner(null);
    try {
      await integrationStudioApi.createIntegration({
        name: newIntName,
        integrationType: newIntType,
        authStrategy: newIntType === 'EMBEDDED_SDK' ? 'SDK_EXECUTION_CONTEXT' : 'OAUTH2_CLIENT_CREDENTIALS',
        transportMode: newIntType === 'OUTBOUND_CONNECTOR' ? 'OUTBOUND_MTLS_TUNNEL' : 'DIRECT_HTTPS',
      });
      setNewIntName('');
      setBanner({ type: 'ok', text: 'Integration registered with new SDK key.' });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to create integration.' });
    } finally {
      setSaving(false);
    }
  };

  const handleToggleChannel = async (ch: ChannelConfigDto) => {
    setSaving(true);
    try {
      await supportOrgConfigApi.updateChannel(ch.channelType, {
        displayName: ch.displayName,
        isEnabled: !ch.isEnabled,
        providerName: ch.providerName,
        endpointAddress: ch.endpointAddress || undefined,
        welcomeMessage: ch.welcomeMessage,
      });
      setBanner({ type: 'ok', text: `${ch.displayName} ${!ch.isEnabled ? 'enabled' : 'disabled'}.` });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to update channel.' });
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return (
      <div className="flex items-center gap-2 py-12 text-xs text-slate-600">
        <Loader2 className="h-4 w-4 animate-spin" />
        <span>Loading Integrations &amp; Omnichannel Entry Modes...</span>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      {banner && (
        <div
          className={`flex items-center gap-2 rounded-xl border px-4 py-3 text-xs ${banner.type === 'ok'
              ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
              : 'border-red-200 bg-red-50 text-red-900'
            }`}
        >
          {banner.type === 'ok' ? <CheckCircle2 className="h-4 w-4 text-emerald-700" /> : <AlertTriangle className="h-4 w-4 text-red-700" />}
          <span>{banner.text}</span>
        </div>
      )}

      {/* 1. Omnichannel Customer Entry Modes */}
      {canManageChannels && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <Radio className="h-4 w-4 text-emerald-700" />
              <div>
                <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                  Omnichannel Customer Self-Service Entry Modes
                </h3>
                <p className="text-xs text-slate-500">
                  Configure how customers reach E-Desk via Webpage Text/Voice Chat, Telephone Call, WhatsApp, or Email.
                </p>
              </div>
            </div>
            <Link
              to={`/support/${tenantKey}`}
              className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-3.5 py-2 text-xs font-semibold text-white hover:bg-slate-800"
            >
              <span>Open Live Support Page</span>
              <ExternalLink className="h-3.5 w-3.5" />
            </Link>
          </div>

          <div className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {channels.map((ch) => (
              <div key={ch.channelType} className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-bold text-slate-900">{ch.displayName}</span>
                  <span
                    className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${ch.isEnabled ? 'bg-emerald-100 text-emerald-800' : 'bg-stone-200 text-slate-600'
                      }`}
                  >
                    {ch.isEnabled ? 'ACTIVE' : 'OFF'}
                  </span>
                </div>
                <p className="mt-1 font-mono text-[11px] text-slate-500">
                  {ch.channelType} · {ch.providerName}
                </p>
                <p className="mt-1.5 truncate font-mono text-[11px] font-semibold text-slate-700">
                  {ch.endpointAddress || 'Not assigned yet'}
                </p>
                {ch.credentialsHint && (
                  <p className="mt-0.5 font-mono text-[10px] text-emerald-800">
                    Encrypted Key: {ch.credentialsHint}
                  </p>
                )}
                {ch.allowedDomains && (
                  <p className="mt-0.5 truncate text-[10px] text-slate-500">
                    Domains: {ch.allowedDomains}
                  </p>
                )}
                <div className="mt-3 flex flex-wrap items-center gap-1.5">
                  <button
                    type="button"
                    disabled={saving}
                    onClick={() => openChannelEditor(ch)}
                    className="inline-flex items-center gap-1 rounded-lg bg-slate-900 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-slate-800"
                  >
                    <Settings2 className="h-3 w-3" />
                    <span>Configure</span>
                  </button>
                  <button
                    type="button"
                    disabled={saving}
                    onClick={() => handleTestChannel(ch.channelType)}
                    className="rounded-lg border border-stone-300 bg-white px-2 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
                  >
                    Test
                  </button>
                  <button
                    type="button"
                    disabled={saving}
                    onClick={() => handleRotateChannelSecret(ch.channelType)}
                    className="rounded-lg border border-stone-300 bg-white px-2 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
                  >
                    Rotate Key
                  </button>
                  <button
                    type="button"
                    disabled={saving}
                    onClick={() => handleToggleChannel(ch)}
                    className="rounded-lg border border-stone-300 bg-white px-2 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
                  >
                    {ch.isEnabled ? 'Disable' : 'Enable'}
                  </button>
                </div>
              </div>
            ))}
          </div>

          {editingChannel && (
            <form
              onSubmit={handleSaveChannelConfig}
              className="mt-5 rounded-2xl border border-slate-900/15 bg-[#FAF9F6] p-5"
            >
              <div className="flex items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <Phone className="h-4 w-4 text-emerald-700" />
                  <h4 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                    Configure {editingChannel.displayName} ({editingChannel.channelType})
                  </h4>
                </div>
                <button
                  type="button"
                  onClick={() => setEditingChannel(null)}
                  className="rounded-lg p-1 text-slate-500 hover:bg-stone-200 hover:text-slate-900"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>

              <div className="mt-4 grid grid-cols-1 gap-4 sm:grid-cols-2">
                <div>
                  <label className="text-[11px] font-bold uppercase text-slate-500">
                    {editingChannel.channelType === 'TELEPHONE_CALL'
                      ? 'Organization Support Phone Number (E.164)'
                      : editingChannel.channelType === 'WHATSAPP'
                        ? 'WhatsApp Business Number (E.164)'
                        : editingChannel.channelType === 'EMAIL'
                          ? 'Support Email Address'
                          : 'Channel Endpoint / Identifier'}
                  </label>
                  <input
                    value={editEndpoint}
                    onChange={(e) => setEditEndpoint(e.target.value)}
                    placeholder={
                      editingChannel.channelType === 'TELEPHONE_CALL' || editingChannel.channelType === 'WHATSAPP'
                        ? '+14155550101 or +918045670001'
                        : editingChannel.channelType === 'EMAIL'
                          ? 'support@yourcompany.com'
                          : 'Endpoint address'
                    }
                    className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 font-mono text-xs text-slate-900"
                  />
                  {(editingChannel.channelType === 'TELEPHONE_CALL' || editingChannel.channelType === 'WHATSAPP') && (
                    <p className="mt-1 text-[11px] text-slate-500">
                      Must start with country code (e.g. <code className="font-mono">+1...</code> or{' '}
                      <code className="font-mono">+91...</code>). Automatically bound uniquely to <strong>{tenantKey}</strong> for global Twilio/Exotel routing.
                    </p>
                  )}
                </div>

                <div>
                  <label className="text-[11px] font-bold uppercase text-slate-500">Carrier / Provider</label>
                  {editingChannel.channelType === 'TELEPHONE_CALL' ? (
                    <select
                      value={editProvider}
                      onChange={(e) => setEditProvider(e.target.value)}
                      className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-xs font-semibold text-slate-900"
                    >
                      <option value="TWILIO">TWILIO (Media Streams WSS)</option>
                      <option value="EXOTEL">EXOTEL (Voicebot Applet WSS)</option>
                    </select>
                  ) : (
                    <input
                      value={editProvider}
                      onChange={(e) => setEditProvider(e.target.value)}
                      className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-xs text-slate-900"
                    />
                  )}
                </div>
              </div>

              <div className="mt-3 grid grid-cols-1 gap-4 sm:grid-cols-2">
                <div>
                  <label className="text-[11px] font-bold uppercase text-slate-500">
                    {editingChannel.channelType === 'WHATSAPP'
                      ? 'Meta Phone Number ID / Account SID (optional)'
                      : 'Allowed Website Domains (comma-separated, optional)'}
                  </label>
                  <input
                    value={editingChannel.channelType === 'WHATSAPP' ? editExternalAccountId : editAllowedDomains}
                    onChange={(e) =>
                      editingChannel.channelType === 'WHATSAPP'
                        ? setEditExternalAccountId(e.target.value)
                        : setEditAllowedDomains(e.target.value)
                    }
                    placeholder={
                      editingChannel.channelType === 'WHATSAPP'
                        ? 'e.g. 10492837461920'
                        : 'e.g. shop.abc.com, localhost:3000'
                    }
                    className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 font-mono text-xs text-slate-900"
                  />
                </div>
                <div>
                  <label className="text-[11px] font-bold uppercase text-slate-500">
                    Encrypted API Token / Secret {editingChannel.credentialsHint ? `(${editingChannel.credentialsHint})` : ''}
                  </label>
                  <input
                    type="password"
                    value={editApiCredential}
                    onChange={(e) => setEditApiCredential(e.target.value)}
                    placeholder="Leave blank to keep existing encrypted key"
                    className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 font-mono text-xs text-slate-900"
                  />
                </div>
              </div>

              <div className="mt-3">
                <label className="text-[11px] font-bold uppercase text-slate-500">Welcome Greeting</label>
                <input
                  value={editWelcome}
                  onChange={(e) => setEditWelcome(e.target.value)}
                  className="mt-1.5 w-full rounded-xl border border-stone-300 bg-white px-3 py-2 text-xs text-slate-900"
                />
              </div>

              {editingChannel.channelType === 'TELEPHONE_CALL' && (
                <div className="mt-4 rounded-xl border border-emerald-200 bg-emerald-50/70 p-3.5 text-xs">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-bold text-emerald-950">Global Multi-Tenant Twilio Webhook (POST)</span>
                    <button
                      type="button"
                      onClick={() => {
                        navigator.clipboard?.writeText(`${window.location.origin}/api/v1/voice/public/twilio/incoming`);
                        setCopiedWebhook(true);
                        window.setTimeout(() => setCopiedWebhook(false), 2000);
                      }}
                      className="inline-flex items-center gap-1 rounded-lg border border-emerald-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-emerald-900 hover:bg-emerald-50"
                    >
                      <Copy className="h-3 w-3" />
                      <span>{copiedWebhook ? 'Copied!' : 'Copy Path'}</span>
                    </button>
                  </div>
                  <p className="mt-1 font-mono text-[11px] text-emerald-900 break-all">
                    POST /api/v1/voice/public/twilio/incoming · POST /api/v1/voice/public/exotel/incoming
                  </p>
                  <p className="mt-1 text-[11px] text-emerald-800">
                    Point Twilio/Exotel numbers here—calls route automatically via dialed <code className="font-mono">To</code> number. Requires <code className="font-mono">TWILIO_AUTH_TOKEN</code> &amp; <code className="font-mono">PLATFORM_VOICE_PUBLIC_WS_BASE_URL</code>.
                  </p>
                </div>
              )}

              {editingChannel.channelType === 'WHATSAPP' && (
                <div className="mt-4 rounded-xl border border-emerald-200 bg-emerald-50/70 p-3.5 text-xs">
                  <p className="font-bold text-emerald-950">WhatsApp Webhook &amp; Provider Env Configuration</p>
                  <p className="mt-1 font-mono text-[11px] text-emerald-900 break-all">
                    GET/POST /api/v1/public/webhooks/{tenantKey}/whatsapp
                  </p>
                  <p className="mt-1 text-[11px] text-emerald-800">
                    Supports Twilio WhatsApp (<code className="font-mono">TWILIO_ACCOUNT_SID</code>, <code className="font-mono">TWILIO_AUTH_TOKEN</code>, <code className="font-mono">TWILIO_WHATSAPP_NUMBER</code>) or Meta Cloud API (<code className="font-mono">WHATSAPP_PROVIDER=META</code>, <code className="font-mono">WHATSAPP_CLOUD_ACCESS_TOKEN</code>, <code className="font-mono">WHATSAPP_PHONE_NUMBER_ID</code>, <code className="font-mono">WHATSAPP_VERIFY_TOKEN</code>).
                  </p>
                </div>
              )}

              {editingChannel.channelType === 'EMAIL' && (
                <div className="mt-4 rounded-xl border border-emerald-200 bg-emerald-50/70 p-3.5 text-xs">
                  <p className="font-bold text-emerald-950">Inbound Email Webhook &amp; Outbound SMTP Configuration</p>
                  <p className="mt-1 font-mono text-[11px] text-emerald-900 break-all">
                    POST /api/v1/public/webhooks/{tenantKey}/email
                  </p>
                  <p className="mt-1 text-[11px] text-emerald-800">
                    Accepts JSON, SendGrid <code className="font-mono">multipart/form-data</code>, and Mailgun form webhooks (matches <code className="font-mono">[TKT-xxxxx]</code> automatically). For live outbound email replies &amp; OTPs, set <code className="font-mono">EMAIL_PROVIDER=SMTP</code> (Gmail App Password: <code className="font-mono">EMAIL_SMTP_HOST</code>, <code className="font-mono">EMAIL_SMTP_PORT=465</code>, <code className="font-mono">EMAIL_SMTP_USERNAME</code>, <code className="font-mono">EMAIL_SMTP_PASSWORD</code>) or <code className="font-mono">BREVO</code> / <code className="font-mono">RESEND</code> / <code className="font-mono">SENDGRID</code> with <code className="font-mono">EMAIL_API_KEY</code> and <code className="font-mono">EMAIL_FROM_ADDRESS</code>.
                  </p>
                </div>
              )}

              <div className="mt-4 flex items-center justify-between">
                <label className="inline-flex items-center gap-2 text-xs font-semibold text-slate-800">
                  <input
                    type="checkbox"
                    checked={editEnabled}
                    onChange={(e) => setEditEnabled(e.target.checked)}
                  />
                  <span>Channel Active</span>
                </label>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => setEditingChannel(null)}
                    className="rounded-lg border border-stone-300 bg-white px-3.5 py-2 text-xs font-semibold text-slate-700 hover:bg-stone-50"
                  >
                    Cancel
                  </button>
                  <button
                    type="submit"
                    disabled={saving}
                    className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-semibold text-white hover:bg-slate-800 disabled:opacity-60"
                  >
                    {saving ? 'Saving...' : 'Save Configuration'}
                  </button>
                </div>
              </div>
            </form>
          )}
        </div>
      )}

      {/* 2. Embedded SDK & Business Software Integrations */}
      {(canViewIntegrations || canManageIntegrations) && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="flex items-center gap-2">
            <Plug className="h-4 w-4 text-slate-800" />
            <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
              Embedded SDK Keys, REST Integrations &amp; Outbound Connectors
            </h3>
          </div>

          {canManageIntegrations && (
            <form onSubmit={handleCreateIntegration} className="mt-4 flex flex-wrap gap-2 rounded-xl border border-stone-200 bg-[#FAF9F6] p-3.5">
              <input
                required
                placeholder="Integration Name (e.g. Order Management SDK)"
                value={newIntName}
                onChange={(e) => setNewIntName(e.target.value)}
                className="min-w-[220px] flex-1 rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
              />
              <select
                value={newIntType}
                onChange={(e) => setNewIntType(e.target.value)}
                className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs font-semibold"
              >
                <option value="EMBEDDED_SDK">EMBEDDED_SDK</option>
                <option value="REST_OPENAPI">REST_OPENAPI</option>
                <option value="OUTBOUND_CONNECTOR">OUTBOUND_CONNECTOR</option>
                <option value="MCP">MCP</option>
              </select>
              <button
                type="submit"
                disabled={saving}
                className="inline-flex items-center gap-1 rounded-lg bg-slate-900 px-3.5 py-1.5 text-xs font-semibold text-white"
              >
                <Plus className="h-3.5 w-3.5" />
                <span>Add Integration</span>
              </button>
            </form>
          )}

          <div className="mt-4 space-y-2.5">
            {integrations.map((i) => (
              <div key={i.id} className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4 text-xs">
                <div>
                  <p className="font-bold text-slate-900">{i.name}</p>
                  <p className="font-mono text-[11px] text-slate-500">
                    {i.integrationType} · {i.authStrategy} · Key: <strong className="text-slate-800">{i.sdkKeyId}</strong>
                  </p>
                </div>
                <div className="flex items-center gap-2">
                  <span className="rounded-full bg-emerald-100 px-2.5 py-0.5 text-[10px] font-bold text-emerald-800">
                    {i.healthStatus}
                  </span>
                  {canManageIntegrations && (
                    <button
                      type="button"
                      disabled={saving}
                      onClick={async () => {
                        await integrationStudioApi.rotateKey(i.id);
                        setBanner({ type: 'ok', text: `Rotated SDK key for ${i.name}.` });
                        await loadData();
                      }}
                      className="inline-flex items-center gap-1 rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800"
                    >
                      <KeyRound className="h-3 w-3" />
                      <span>Rotate Key</span>
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>

          {connectors.length > 0 && (
            <div className="mt-5 border-t border-stone-200 pt-4">
              <p className="text-[11px] font-bold uppercase text-slate-500">Private Outbound Connectors</p>
              <div className="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-2">
                {connectors.map((c) => (
                  <div key={c.id} className="rounded-lg border border-stone-200 bg-[#FAF9F6] p-3 text-xs">
                    <p className="font-bold text-slate-900">{c.connectorName}</p>
                    <p className="font-mono text-[11px] text-slate-500">
                      {c.transportProtocol} · {c.status} · {c.secretReference}
                    </p>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
