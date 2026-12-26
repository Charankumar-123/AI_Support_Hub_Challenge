import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertTriangle,
  BookOpen,
  Bot,
  CheckCircle2,
  Circle,
  ExternalLink,
  History,
  Loader2,
  Plus,
  RefreshCw,
  RotateCcw,
  SlidersHorizontal,
  Sparkles,
  Upload,
  Wrench,
} from 'lucide-react';
import { aiStudioApi, knowledgeBaseApi } from '../../services/workspaceApi';
import type {
  AiAgentSummaryDto,
  KnowledgeChunkDto,
  KnowledgeDocumentDto,
  KnowledgeDocumentVersionDto,
  OrganizationToolDto,
} from '../../types/workspace';
import { GuidedAiSetupWizard } from './GuidedAiSetupWizard';

interface Props {
  organizationName: string;
  industryType: string;
  tenantKey: string;
  canViewAi: boolean;
  canManageAi: boolean;
  canManageTools: boolean;
  canViewKb: boolean;
  canManageKb: boolean;
}

export const WorkspaceAiKnowledgeTab: React.FC<Props> = ({
  organizationName,
  industryType,
  tenantKey,
  canViewAi,
  canManageAi,
  canManageTools,
  canViewKb,
  canManageKb,
}) => {
  const [studioMode, setStudioMode] = useState<'guided' | 'advanced'>('advanced');
  const [modeInitialized, setModeInitialized] = useState<boolean>(false);
  const [agents, setAgents] = useState<AiAgentSummaryDto[]>([]);
  const [tools, setTools] = useState<OrganizationToolDto[]>([]);
  const [docs, setDocs] = useState<KnowledgeDocumentDto[]>([]);
  const [chunks, setChunks] = useState<{ docTitle: string; items: KnowledgeChunkDto[] } | null>(null);
  const [docVersions, setDocVersions] = useState<{ doc: KnowledgeDocumentDto; items: KnowledgeDocumentVersionDto[] } | null>(null);
  const [updatingDocId, setUpdatingDocId] = useState<string | null>(null);
  const [newVersionContent, setNewVersionContent] = useState<string>('');
  const [faqMode, setFaqMode] = useState<boolean>(false);
  const [faqQuestion, setFaqQuestion] = useState<string>('');
  const [faqAnswer, setFaqAnswer] = useState<string>('');
  const [loading, setLoading] = useState<boolean>(true);
  const [saving, setSaving] = useState<boolean>(false);
  const [banner, setBanner] = useState<{ type: 'ok' | 'err'; text: string } | null>(null);

  // New KB Doc form
  const [docTitle, setDocTitle] = useState<string>('');
  const [docSourceType, setDocSourceType] = useState<string>('POLICY_DOC');
  const [docScope, setDocScope] = useState<string>('PUBLIC_CUSTOMER');
  const [docContent, setDocContent] = useState<string>('');

  // AI Agent prompt & LLM provider draft
  const [instructionsDraft, setInstructionsDraft] = useState<string>('');
  const [providerDraft, setProviderDraft] = useState<string>('OLLAMA');
  const [modelNameDraft, setModelNameDraft] = useState<string>('llama3.1');

  // Register Custom Tool form
  const [showAddTool, setShowAddTool] = useState<boolean>(false);
  const [newToolName, setNewToolName] = useState<string>('');
  const [newToolCategory, setNewToolCategory] = useState<string>('WORKFLOW');
  const [newToolRisk, setNewToolRisk] = useState<string>('MEDIUM');
  const [newToolConfirm, setNewToolConfirm] = useState<boolean>(true);

  const loadData = async () => {
    setLoading(true);
    try {
      const jobs: Promise<void>[] = [];
      if (canViewAi || canManageAi) {
        jobs.push(
          aiStudioApi.listAgents().then((r) => {
            setAgents(r.data);
            if (r.data[0]?.activeConfig) {
              setInstructionsDraft(r.data[0].activeConfig.systemInstructions);
              setProviderDraft(r.data[0].activeConfig.modelProvider || 'OLLAMA');
              setModelNameDraft(r.data[0].activeConfig.modelName || 'llama3.1');
            }
          })
        );
      }
      if (canViewAi || canManageTools) {
        jobs.push(aiStudioApi.listTools().then((r) => setTools(r.data)));
      }
      if (canViewKb || canManageKb) {
        jobs.push(
          knowledgeBaseApi.listDocuments().then((r) => {
            setDocs(r.data);
            if (!modeInitialized) {
              const publishedCount = r.data.filter((d) => d.status === 'PUBLISHED').length;
              if (publishedCount === 0 && (canManageAi || canManageKb)) {
                setStudioMode('guided');
              }
              setModeInitialized(true);
            }
          })
        );
      }
      await Promise.all(jobs);
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to load AI & Knowledge Studio.' });
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, [canViewAi, canManageAi, canManageTools, canViewKb, canManageKb]);

  const handlePublishAiVersion = async (agent: AiAgentSummaryDto) => {
    if (!agent.activeConfig) return;
    setSaving(true);
    setBanner(null);
    try {
      await aiStudioApi.publishVersion(agent.id, {
        agentName: agent.name,
        personaTone: agent.personaTone,
        defaultLanguage: agent.defaultLanguage,
        modelProvider: providerDraft,
        modelName: modelNameDraft,
        confidenceThreshold: agent.activeConfig.confidenceThreshold,
        maxClarificationTurns: agent.activeConfig.maxClarificationTurns,
        systemInstructions: instructionsDraft,
      });
      setBanner({ type: 'ok', text: `Published new AI config version v${agent.activeVersionNumber + 1}.` });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to publish AI config.' });
    } finally {
      setSaving(false);
    }
  };

  const handleRollback = async (agentId: string, versionNumber: number) => {
    setSaving(true);
    try {
      await aiStudioApi.rollbackVersion(agentId, versionNumber);
      setBanner({ type: 'ok', text: `Rolled back active AI configuration to v${versionNumber}.` });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Rollback failed.' });
    } finally {
      setSaving(false);
    }
  };

  const handleCreateTool = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newToolName.trim()) return;
    setSaving(true);
    setBanner(null);
    try {
      await aiStudioApi.createTool({
        toolName: newToolName.trim(),
        category: newToolCategory,
        riskLevel: newToolRisk,
        requiresConfirmation: newToolConfirm,
      });
      setNewToolName('');
      setShowAddTool(false);
      setBanner({ type: 'ok', text: 'Custom organization tool registered.' });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to register tool.' });
    } finally {
      setSaving(false);
    }
  };

  const handleToggleTool = async (tool: OrganizationToolDto) => {
    setSaving(true);
    try {
      await aiStudioApi.updateToolPolicy(tool.id, {
        riskLevel: tool.riskLevel,
        requiresConfirmation: tool.requiresConfirmation,
        isEnabled: !tool.isEnabled,
      });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to update tool.' });
    } finally {
      setSaving(false);
    }
  };

  const handleCreateDoc = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    setBanner(null);
    try {
      const effectiveType = faqMode ? 'FAQ' : docSourceType;
      const effectiveContent = faqMode
        ? `Q: ${faqQuestion.trim()}\nA: ${faqAnswer.trim()}`
        : docContent;
      const effectiveTitle = faqMode && !docTitle.trim()
        ? faqQuestion.trim().slice(0, 80)
        : docTitle.trim();
      await knowledgeBaseApi.createDocument({
        title: effectiveTitle,
        sourceType: effectiveType,
        visibilityScope: docScope,
        content: effectiveContent,
      });
      setDocTitle('');
      setDocContent('');
      setFaqQuestion('');
      setFaqAnswer('');
      setBanner({ type: 'ok', text: 'Knowledge document chunked, embedded & published (v1).' });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to publish document.' });
    } finally {
      setSaving(false);
    }
  };

  const handleUploadKnowledgeFile = async (
    e: React.ChangeEvent<HTMLInputElement>,
    targetDocId?: string
  ) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setSaving(true);
    setBanner(null);
    try {
      if (targetDocId) {
        const res = await knowledgeBaseApi.uploadNewVersion(targetDocId, file);
        setBanner({
          type: 'ok',
          text: `Uploaded "${file.name}" as v${res.data.activeVersion} (${res.data.chunkCount} chunks indexed).`,
        });
        setUpdatingDocId(null);
      } else {
        const res = await knowledgeBaseApi.uploadDocument(
          file,
          docTitle.trim() || undefined,
          docSourceType,
          docScope
        );
        setDocTitle('');
        setBanner({
          type: 'ok',
          text: `Parsed "${file.name}" → "${res.data.title}" (${res.data.chunkCount} chunks indexed, v${res.data.activeVersion}).`,
        });
      }
      await loadData();
    } catch (err) {
      setBanner({
        type: 'err',
        text: err instanceof Error ? err.message : 'Could not parse or index the uploaded file.',
      });
    } finally {
      setSaving(false);
      e.target.value = '';
    }
  };

  const handlePublishTextVersion = async (doc: KnowledgeDocumentDto) => {
    if (!newVersionContent.trim()) return;
    setSaving(true);
    setBanner(null);
    try {
      const res = await knowledgeBaseApi.publishVersion(doc.id, {
        title: doc.title,
        sourceType: doc.sourceType,
        visibilityScope: doc.visibilityScope,
        content: newVersionContent.trim(),
      });
      setUpdatingDocId(null);
      setNewVersionContent('');
      setBanner({
        type: 'ok',
        text: `Published v${res.data.activeVersion} for "${doc.title}" (${res.data.chunkCount} chunks indexed).`,
      });
      await loadData();
    } catch (err) {
      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Failed to publish new version.' });
    } finally {
      setSaving(false);
    }
  };

  if (loading) {
    return (
      <div className="flex items-center gap-2 py-12 text-xs text-slate-600">
        <Loader2 className="h-4 w-4 animate-spin" />
        <span>Loading AI Studio &amp; Knowledge Base...</span>
      </div>
    );
  }

  const primaryAgent = agents[0];
  const publishedDocsCount = docs.filter((d) => d.status === 'PUBLISHED').length;
  const enabledToolsCount = tools.filter((t) => t.isEnabled).length;
  const hasCustomPrompt = Boolean(primaryAgent && primaryAgent.activeVersionNumber > 1);
  const readinessChecks = [
    { label: 'Brand Voice & Guardrails Published', done: hasCustomPrompt },
    { label: `Knowledge Base Indexed (${publishedDocsCount} published)`, done: publishedDocsCount > 0 },
    { label: `Tool Risk Policies Active (${enabledToolsCount} enabled)`, done: enabledToolsCount > 0 },
  ];
  const readyScore = readinessChecks.filter((c) => c.done).length;

  return (
    <div className="space-y-6">
      {/* AI Readiness Banner + Guided vs Advanced Mode Switcher */}
      <div className="rounded-2xl border border-stone-200 bg-white p-5 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <span className="rounded-full bg-emerald-50 px-2.5 py-0.5 text-[11px] font-bold text-emerald-800">
                AI Readiness: {readyScore} / {readinessChecks.length}
              </span>
              <span className="rounded-full bg-stone-100 px-2.5 py-0.5 font-mono text-[11px] font-semibold text-slate-600">
                {industryType}
              </span>
            </div>
            <div className="mt-2.5 flex flex-wrap gap-3 text-xs">
              {readinessChecks.map((item) => (
                <span key={item.label} className="inline-flex items-center gap-1.5 text-slate-700">
                  {item.done ? (
                    <CheckCircle2 className="h-3.5 w-3.5 text-emerald-700" />
                  ) : (
                    <Circle className="h-3.5 w-3.5 text-stone-400" />
                  )}
                  <span className={item.done ? 'font-semibold text-slate-900' : 'text-slate-500'}>{item.label}</span>
                </span>
              ))}
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {(canManageAi || canManageKb) && (
              <div className="inline-flex rounded-xl border border-stone-200 bg-[#FAF9F6] p-1">
                <button
                  type="button"
                  onClick={() => setStudioMode('guided')}
                  className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                    studioMode === 'guided' ? 'bg-slate-900 text-white' : 'text-slate-700 hover:text-slate-900'
                  }`}
                >
                  <Sparkles className="h-3.5 w-3.5" />
                  <span>Guided Setup</span>
                </button>
                <button
                  type="button"
                  onClick={() => setStudioMode('advanced')}
                  className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-semibold transition ${
                    studioMode === 'advanced' ? 'bg-slate-900 text-white' : 'text-slate-700 hover:text-slate-900'
                  }`}
                >
                  <SlidersHorizontal className="h-3.5 w-3.5" />
                  <span>Advanced Studio</span>
                </button>
              </div>
            )}
            <Link
              to={`/support/${tenantKey}`}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1.5 rounded-xl border border-stone-300 bg-white px-3.5 py-2 text-xs font-semibold text-slate-900 hover:bg-stone-50"
            >
              <span>Test AI Live</span>
              <ExternalLink className="h-3.5 w-3.5" />
            </Link>
          </div>
        </div>
      </div>

      {banner && (
        <div
          className={`flex items-center gap-2 rounded-xl border px-4 py-3 text-xs ${
            banner.type === 'ok'
              ? 'border-emerald-200 bg-emerald-50 text-emerald-900'
              : 'border-red-200 bg-red-50 text-red-900'
          }`}
        >
          {banner.type === 'ok' ? <CheckCircle2 className="h-4 w-4 text-emerald-700" /> : <AlertTriangle className="h-4 w-4 text-red-700" />}
          <span>{banner.text}</span>
        </div>
      )}

      {studioMode === 'guided' && (canManageAi || canManageKb) && (
        <GuidedAiSetupWizard
          organizationName={organizationName}
          industryType={industryType}
          primaryAgent={primaryAgent}
          canManageAi={canManageAi}
          canManageKb={canManageKb}
          onCompleted={async (summaryMessage) => {
            setBanner({ type: 'ok', text: summaryMessage });
            setStudioMode('advanced');
            await loadData();
          }}
        />
      )}

      {/* 1. AI Agent Versioned Config (Advanced Mode) */}
      {studioMode === 'advanced' && primaryAgent && (canViewAi || canManageAi) && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <Bot className="h-4 w-4 text-emerald-700" />
              <div>
                <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                  {primaryAgent.name} (Active: v{primaryAgent.activeVersionNumber})
                </h3>
                <p className="text-xs text-slate-500">
                  Tone: {primaryAgent.personaTone} · AI Engine: Managed centrally by E-Desk Platform
                </p>
              </div>
            </div>
          </div>

          <div className="mt-4">
            <label className="text-[11px] font-bold uppercase text-slate-500">System Instructions &amp; Guardrails</label>
            <textarea
              rows={3}
              disabled={!canManageAi}
              value={instructionsDraft}
              onChange={(e) => setInstructionsDraft(e.target.value)}
              className="mt-1.5 w-full rounded-xl border border-stone-300 bg-[#FAF9F6] p-3 text-xs text-slate-900"
            />
            {canManageAi && (
              <div className="mt-3 flex justify-end">
                <button
                  type="button"
                  disabled={saving}
                  onClick={() => handlePublishAiVersion(primaryAgent)}
                  className="rounded-lg bg-slate-900 px-4 py-2 text-xs font-semibold text-white hover:bg-slate-800"
                >
                  Publish New Version (v{primaryAgent.activeVersionNumber + 1})
                </button>
              </div>
            )}
          </div>

          {primaryAgent.versions.length > 1 && (
            <div className="mt-4 border-t border-stone-200 pt-3">
              <p className="text-[11px] font-bold uppercase text-slate-500">Version History (1-Click Rollback)</p>
              <div className="mt-2 flex flex-wrap gap-2">
                {primaryAgent.versions.map((v) => (
                  <button
                    key={v.id}
                    type="button"
                    disabled={!canManageAi || v.versionNumber === primaryAgent.activeVersionNumber}
                    onClick={() => handleRollback(primaryAgent.id, v.versionNumber)}
                    className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1 text-[11px] font-semibold ${
                      v.versionNumber === primaryAgent.activeVersionNumber
                        ? 'bg-emerald-100 text-emerald-900'
                        : 'border border-stone-300 bg-white text-slate-700 hover:bg-stone-50'
                    }`}
                  >
                    <RotateCcw className="h-3 w-3" />
                    <span>v{v.versionNumber}</span>
                  </button>
                ))}
              </div>
            </div>
          )}
        </div>
      )}

      {/* 2. Tool Risk Policies */}
      {studioMode === 'advanced' && (canViewAi || canManageTools) && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <Wrench className="h-4 w-4 text-slate-800" />
              <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                Organization Tool Enablement &amp; Risk Policies
              </h3>
            </div>
            {canManageTools && (
              <button
                type="button"
                onClick={() => setShowAddTool((v) => !v)}
                className="inline-flex items-center gap-1 rounded-lg border border-stone-300 bg-[#FAF9F6] px-3 py-1.5 text-xs font-semibold text-slate-800 hover:bg-stone-100"
              >
                <Plus className="h-3.5 w-3.5" />
                <span>Register Custom Tool</span>
              </button>
            )}
          </div>
          {showAddTool && canManageTools && (
            <form onSubmit={handleCreateTool} className="mt-4 grid grid-cols-1 gap-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4 sm:grid-cols-4">
              <input
                required
                value={newToolName}
                onChange={(e) => setNewToolName(e.target.value)}
                placeholder="e.g. reschedule_delivery"
                className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 font-mono text-xs"
              />
              <input
                value={newToolCategory}
                onChange={(e) => setNewToolCategory(e.target.value)}
                placeholder="Category (e.g. ORDERS)"
                className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs"
              />
              <select
                value={newToolRisk}
                onChange={(e) => setNewToolRisk(e.target.value)}
                className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs font-semibold"
              >
                <option value="LOW">LOW Risk (Auto-Execute)</option>
                <option value="MEDIUM">MEDIUM Risk (OTP + Confirm)</option>
                <option value="HIGH">HIGH Risk (Supervisor Approval)</option>
              </select>
              <div className="flex items-center justify-between gap-2">
                <label className="inline-flex items-center gap-1.5 text-[11px] font-medium text-slate-700">
                  <input
                    type="checkbox"
                    checked={newToolConfirm}
                    onChange={(e) => setNewToolConfirm(e.target.checked)}
                  />
                  Confirm
                </label>
                <button
                  type="submit"
                  disabled={saving}
                  className="rounded-lg bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white hover:bg-slate-800"
                >
                  Add Tool
                </button>
              </div>
            </form>
          )}
          <div className="mt-4 grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {tools.map((t) => (
              <div key={t.id} className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
                <div className="flex items-center justify-between">
                  <span className="font-mono text-xs font-bold text-slate-900">{t.toolName}</span>
                  <span className="rounded-full bg-stone-200 px-2 py-0.5 text-[10px] font-bold text-slate-800">
                    {t.riskLevel}
                  </span>
                </div>
                <p className="mt-1 text-[11px] text-slate-500">
                  {t.category} · {t.requiresConfirmation ? 'Requires Confirmation' : 'Auto-Execute'}
                </p>
                {canManageTools && (
                  <button
                    type="button"
                    disabled={saving}
                    onClick={() => handleToggleTool(t)}
                    className={`mt-3 rounded-lg px-2.5 py-1 text-[11px] font-semibold ${
                      t.isEnabled
                        ? 'bg-emerald-100 text-emerald-900 hover:bg-emerald-200'
                        : 'border border-stone-300 bg-white text-slate-600'
                    }`}
                  >
                    {t.isEnabled ? 'Enabled (Click to Disable)' : 'Disabled (Click to Enable)'}
                  </button>
                )}
              </div>
            ))}
          </div>
        </div>
      )}

      {/* 3. Knowledge Base (RAG) */}
      {studioMode === 'advanced' && (canViewKb || canManageKb) && (
        <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2">
              <BookOpen className="h-4 w-4 text-slate-800" />
              <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
                Tenant Knowledge Base (PDF, DOCX, TXT, FAQs, Product Manuals &amp; Versioning)
              </h3>
            </div>
            {canManageKb && (
              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  disabled={saving}
                  onClick={() => setFaqMode((v) => !v)}
                  className={`rounded-lg border px-3 py-1.5 text-xs font-semibold ${
                    faqMode
                      ? 'border-slate-900 bg-slate-900 text-white'
                      : 'border-stone-300 bg-white text-slate-800 hover:bg-stone-50'
                  }`}
                >
                  {faqMode ? 'Document Editor' : '+ Quick FAQ Entry'}
                </button>
                <label className="inline-flex cursor-pointer items-center gap-1.5 rounded-lg border border-slate-900 bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white hover:bg-slate-800">
                  <Upload className="h-3.5 w-3.5" />
                  <span>Upload PDF / DOCX / TXT</span>
                  <input
                    type="file"
                    accept=".pdf,.docx,.txt,.md,.markdown,.csv"
                    onChange={(e) => handleUploadKnowledgeFile(e)}
                    disabled={saving}
                    className="hidden"
                  />
                </label>
                <button
                  type="button"
                  disabled={saving}
                  onClick={async () => {
                    setSaving(true);
                    setBanner(null);
                    try {
                      const res = await knowledgeBaseApi.reindexAll();
                      setBanner({
                        type: 'ok',
                        text: `Re-indexed ${res.data.rechunkedDocuments} documents (${res.data.indexedChunks} semantic vectors).`,
                      });
                    } catch (err) {
                      setBanner({ type: 'err', text: err instanceof Error ? err.message : 'Reindex failed.' });
                    } finally {
                      setSaving(false);
                    }
                  }}
                  className="inline-flex items-center gap-1 rounded-lg border border-stone-300 bg-white px-2.5 py-1.5 text-xs font-semibold text-slate-700 hover:bg-stone-50"
                >
                  <RefreshCw className="h-3.5 w-3.5" />
                  <span>Reindex Embeddings</span>
                </button>
              </div>
            )}
          </div>

          {canManageKb && (
            <form onSubmit={handleCreateDoc} className="mt-4 space-y-3 rounded-xl border border-stone-200 bg-[#FAF9F6] p-4">
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-4">
                <input
                  required={!faqMode}
                  placeholder={faqMode ? 'FAQ Title (optional — auto-filled from question)' : 'Document Title (e.g. Return & Refund Policy)'}
                  value={docTitle}
                  onChange={(e) => setDocTitle(e.target.value)}
                  className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs sm:col-span-2"
                />
                {!faqMode ? (
                  <select
                    value={docSourceType}
                    onChange={(e) => setDocSourceType(e.target.value)}
                    className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs font-semibold"
                  >
                    <option value="POLICY_DOC">POLICY_DOC (Official Policy)</option>
                    <option value="PRODUCT_MANUAL">PRODUCT_MANUAL (Product Manual)</option>
                    <option value="FAQ">FAQ (Questions &amp; Answers)</option>
                    <option value="SOP">SOP (Standard Procedure)</option>
                    <option value="MARKDOWN">MARKDOWN (Guide / Docs)</option>
                    <option value="TXT">TXT (Plain Documentation)</option>
                    <option value="URL">URL (Web Reference)</option>
                  </select>
                ) : (
                  <div className="flex items-center rounded-lg border border-stone-300 bg-white px-3 py-1.5 font-mono text-xs font-bold text-slate-700">
                    FAQ Pair Entry
                  </div>
                )}
                <select
                  value={docScope}
                  onChange={(e) => setDocScope(e.target.value)}
                  className="rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-xs font-semibold"
                >
                  <option value="PUBLIC_CUSTOMER">PUBLIC_CUSTOMER (Customer AI)</option>
                  <option value="INTERNAL_AGENT_ONLY">INTERNAL_AGENT_ONLY (Agent Copilot)</option>
                </select>
              </div>
              {faqMode ? (
                <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                  <input
                    required
                    placeholder="Customer Question (e.g. Can I return a product after 7 days?)"
                    value={faqQuestion}
                    onChange={(e) => setFaqQuestion(e.target.value)}
                    className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs"
                  />
                  <input
                    required
                    placeholder="Official Answer (grounded answer used by AI)"
                    value={faqAnswer}
                    onChange={(e) => setFaqAnswer(e.target.value)}
                    className="rounded-lg border border-stone-300 bg-white px-3 py-2 text-xs"
                  />
                </div>
              ) : (
                <textarea
                  required
                  rows={3}
                  placeholder="Paste policy, product manual, or FAQ text — or click 'Upload PDF / DOCX / TXT' above to ingest a document directly..."
                  value={docContent}
                  onChange={(e) => setDocContent(e.target.value)}
                  className="w-full rounded-lg border border-stone-300 bg-white p-3 text-xs"
                />
              )}
              <div className="flex justify-end">
                <button
                  type="submit"
                  disabled={saving}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-4 py-1.5 text-xs font-semibold text-white"
                >
                  <Plus className="h-3.5 w-3.5" />
                  <span>Index &amp; Publish Document</span>
                </button>
              </div>
            </form>
          )}

          <div className="mt-4 space-y-2">
            {docs.map((d) => (
              <div key={d.id} className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-stone-200 bg-[#FAF9F6] px-4 py-3 text-xs">
                <div>
                  <div className="flex flex-wrap items-center gap-2">
                    <p className="font-semibold text-slate-900">{d.title}</p>
                    <span className="rounded-full bg-stone-200 px-2 py-0.5 font-mono text-[10px] font-bold text-slate-800">
                      {d.sourceType}
                    </span>
                    <span
                      className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                        d.status === 'PUBLISHED'
                          ? 'bg-emerald-100 text-emerald-900'
                          : 'bg-amber-100 text-amber-900'
                      }`}
                    >
                      {d.status}
                    </span>
                  </div>
                  <p className="mt-0.5 text-[11px] text-slate-500">
                    {d.visibilityScope} · <strong className="text-slate-700">v{d.activeVersion}</strong> · {d.chunkCount} chunk(s)
                    {d.originalFilename ? ` · File: ${d.originalFilename}` : ''}
                  </p>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  {canManageKb && (
                    <>
                      <button
                        type="button"
                        disabled={saving}
                        onClick={() => {
                          setUpdatingDocId(updatingDocId === d.id ? null : d.id);
                          setNewVersionContent('');
                        }}
                        className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-700 hover:bg-stone-50"
                      >
                        {updatingDocId === d.id ? 'Cancel Update' : '+ New Version'}
                      </button>
                      <button
                        type="button"
                        disabled={saving}
                        onClick={async () => {
                          setSaving(true);
                          try {
                            await knowledgeBaseApi.updateStatus(
                              d.id,
                              d.status === 'PUBLISHED' ? 'ARCHIVED' : 'PUBLISHED'
                            );
                            await loadData();
                          } finally {
                            setSaving(false);
                          }
                        }}
                        className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-700 hover:bg-stone-50"
                      >
                        {d.status === 'PUBLISHED' ? 'Archive' : 'Publish'}
                      </button>
                    </>
                  )}
                  <button
                    type="button"
                    onClick={async () => {
                      const res = await knowledgeBaseApi.listVersions(d.id);
                      setDocVersions({ doc: d, items: res.data });
                    }}
                    className="inline-flex items-center gap-1 rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800"
                  >
                    <History className="h-3 w-3" />
                    <span>Versions</span>
                  </button>
                  <button
                    type="button"
                    onClick={async () => {
                      const res = await knowledgeBaseApi.listChunks(d.id);
                      setChunks({ docTitle: d.title, items: res.data });
                    }}
                    className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800"
                  >
                    Inspect Chunks
                  </button>
                </div>
                {updatingDocId === d.id && (
                  <div className="mt-2 w-full space-y-2 border-t border-stone-200 pt-3">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="text-[11px] font-bold text-slate-700">
                        Publish Version v{(d.activeVersion || 1) + 1} for {d.title}
                      </span>
                      <label className="inline-flex cursor-pointer items-center gap-1 rounded-lg border border-slate-900 bg-slate-900 px-2.5 py-1 text-[11px] font-semibold text-white">
                        <Upload className="h-3 w-3" />
                        <span>Upload Replacement PDF / DOCX / TXT</span>
                        <input
                          type="file"
                          accept=".pdf,.docx,.txt,.md,.markdown,.csv"
                          onChange={(e) => handleUploadKnowledgeFile(e, d.id)}
                          disabled={saving}
                          className="hidden"
                        />
                      </label>
                    </div>
                    <textarea
                      rows={2}
                      placeholder="Or paste updated document text here to publish a new version..."
                      value={newVersionContent}
                      onChange={(e) => setNewVersionContent(e.target.value)}
                      className="w-full rounded-lg border border-stone-300 bg-white p-2 text-xs"
                    />
                    <div className="flex justify-end">
                      <button
                        type="button"
                        disabled={saving || !newVersionContent.trim()}
                        onClick={() => handlePublishTextVersion(d)}
                        className="rounded-lg bg-slate-900 px-3 py-1 text-[11px] font-semibold text-white disabled:opacity-50"
                      >
                        Publish v{(d.activeVersion || 1) + 1}
                      </button>
                    </div>
                  </div>
                )}
              </div>
            ))}
          </div>

          {docVersions && (
            <div className="mt-4 rounded-xl border border-slate-900 bg-white p-4">
              <div className="flex items-center justify-between">
                <p className="text-xs font-bold text-slate-900">
                  Version History: {docVersions.doc.title} (Active: v{docVersions.doc.activeVersion})
                </p>
                <button type="button" onClick={() => setDocVersions(null)} className="text-xs font-semibold text-slate-500">
                  Close
                </button>
              </div>
              <div className="mt-3 space-y-2">
                {docVersions.items.map((v) => {
                  const isActive = v.versionNumber === docVersions.doc.activeVersion;
                  return (
                    <div key={v.id} className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-[#FAF9F6] p-2.5 text-xs">
                      <div>
                        <span className="font-mono font-bold text-slate-900">v{v.versionNumber}</span>{' '}
                        <span className="text-slate-700">· {v.title}</span>
                        {v.originalFilename && <span className="text-slate-500"> ({v.originalFilename})</span>}
                        <p className="text-[10px] text-slate-500">
                          {v.chunkCount} chunks · Hash {v.contentHash?.slice(0, 10)} · By {v.createdByName || 'Admin'}
                        </p>
                      </div>
                      {isActive ? (
                        <span className="rounded-full bg-emerald-100 px-2.5 py-0.5 text-[10px] font-bold text-emerald-900">
                          ACTIVE
                        </span>
                      ) : (
                        canManageKb && (
                          <button
                            type="button"
                            disabled={saving}
                            onClick={async () => {
                              setSaving(true);
                              try {
                                await knowledgeBaseApi.rollbackVersion(docVersions.doc.id, v.versionNumber);
                                setDocVersions(null);
                                setBanner({ type: 'ok', text: `Rolled back "${docVersions.doc.title}" to v${v.versionNumber}.` });
                                await loadData();
                              } finally {
                                setSaving(false);
                              }
                            }}
                            className="inline-flex items-center gap-1 rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-100"
                          >
                            <RotateCcw className="h-3 w-3" />
                            <span>Rollback to v{v.versionNumber}</span>
                          </button>
                        )
                      )}
                    </div>
                  );
                })}
              </div>
            </div>
          )}

          {chunks && (
            <div className="mt-4 rounded-xl border border-slate-900 bg-white p-4">
              <div className="flex items-center justify-between">
                <p className="text-xs font-bold text-slate-900">Indexed Chunks: {chunks.docTitle}</p>
                <button type="button" onClick={() => setChunks(null)} className="text-xs font-semibold text-slate-500">
                  Close
                </button>
              </div>
              <div className="mt-3 space-y-2">
                {chunks.items.map((c) => (
                  <div key={c.id} className="rounded-lg bg-[#FAF9F6] p-2.5 text-xs text-slate-700">
                    <span className="font-mono text-[10px] font-bold text-emerald-800">
                      Chunk #{c.chunkIndex} ({c.tokenCount} tokens)
                    </span>
                    <p className="mt-1">{c.content}</p>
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
