import React, { useCallback, useEffect, useState } from 'react';
import { Clock, Headphones, Save } from 'lucide-react';
import { agentRoutingApi } from '../../services/workspaceApi';
import type { AgentRosterItem, AgentSkillItem } from '../../types/workspace';

interface AgentRosterSettingsPanelProps {
  canConfigure: boolean;
}

const KNOWN_SKILLS = ['GENERAL', 'TECHNICAL', 'BILLING', 'BOOKING', 'DELIVERY', 'ACCOUNT'];

export const AgentRosterSettingsPanel: React.FC<AgentRosterSettingsPanelProps> = ({
  canConfigure,
}) => {
  const [roster, setRoster] = useState<AgentRosterItem[]>([]);
  const [editing, setEditing] = useState<AgentRosterItem | null>(null);
  const [maxTickets, setMaxTickets] = useState(5);
  const [maxConvs, setMaxConvs] = useState(3);
  const [shiftStart, setShiftStart] = useState('00:00');
  const [shiftEnd, setShiftEnd] = useState('23:59');
  const [workingDays, setWorkingDays] = useState('MON,TUE,WED,THU,FRI,SAT,SUN');
  const [selectedSkills, setSelectedSkills] = useState<string[]>(['GENERAL']);
  const [saving, setSaving] = useState(false);
  const [msg, setMsg] = useState<string | null>(null);

  const loadRoster = useCallback(async () => {
    try {
      const res = await agentRoutingApi.listRoster();
      setRoster(res.data || []);
    } catch {
      // ignore if unauthorized
    }
  }, []);

  useEffect(() => {
    loadRoster();
  }, [loadRoster]);

  const startEdit = (agent: AgentRosterItem) => {
    setEditing(agent);
    setMaxTickets(agent.maxConcurrentTickets);
    setMaxConvs(agent.maxConcurrentConversations);
    setShiftStart(agent.shiftStartTime);
    setShiftEnd(agent.shiftEndTime);
    setWorkingDays(agent.workingDays);
    setSelectedSkills(agent.skills.map((s) => s.skillCode));
    setMsg(null);
  };

  const handleSave = async () => {
    if (!editing) return;
    setSaving(true);
    setMsg(null);
    try {
      const skillsPayload: AgentSkillItem[] = (selectedSkills.length ? selectedSkills : ['GENERAL']).map(
        (code, idx) => ({
          skillCode: code,
          proficiencyLevel: idx === 0 ? 5 : 4,
          primarySkill: idx === 0,
        })
      );
      await agentRoutingApi.updateAgentProfile(editing.userId, {
        maxConcurrentTickets: maxTickets,
        maxConcurrentConversations: maxConvs,
        shiftStartTime: shiftStart,
        shiftEndTime: shiftEnd,
        workingDays,
        skills: skillsPayload,
      });
      await loadRoster();
      setMsg(`Updated routing profile for ${editing.fullName}.`);
      setEditing(null);
    } catch (e) {
      setMsg(e instanceof Error ? e.message : 'Failed updating profile.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="rounded-2xl border border-stone-200 bg-white p-6 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <Headphones className="h-4 w-4 text-slate-800" />
          <div>
            <h3 className="font-['Plus_Jakarta_Sans'] text-sm font-bold text-slate-900">
              Agent Skills, Shifts &amp; Routing Capacity
            </h3>
            <p className="text-xs text-slate-500">
              Controls skill-based + least-loaded routing eligibility and max concurrent limits.
            </p>
          </div>
        </div>
        {msg && <span className="text-xs font-semibold text-emerald-800">{msg}</span>}
      </div>

      <div className="mt-4 overflow-x-auto">
        <table className="w-full text-left text-xs">
          <thead>
            <tr className="border-b border-stone-200 text-[11px] font-bold uppercase text-slate-500">
              <th className="pb-2 pr-3">Agent</th>
              <th className="pb-2 pr-3">Status &amp; Presence</th>
              <th className="pb-2 pr-3">Workload</th>
              <th className="pb-2 pr-3">Shift</th>
              <th className="pb-2 pr-3">Skills</th>
              {canConfigure && <th className="pb-2">Action</th>}
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {roster.map((a) => (
              <tr key={a.userId}>
                <td className="py-2.5 pr-3">
                  <p className="font-semibold text-slate-900">{a.fullName}</p>
                  <p className="font-mono text-[10px] text-slate-500">{a.roleCode}</p>
                </td>
                <td className="py-2.5 pr-3">
                  <span
                    className={`rounded-full px-2 py-0.5 text-[10px] font-bold ${
                      a.availabilityStatus === 'AVAILABLE'
                        ? 'bg-emerald-100 text-emerald-900'
                        : a.availabilityStatus === 'BUSY'
                        ? 'bg-amber-100 text-amber-900'
                        : 'bg-stone-200 text-slate-700'
                    }`}
                  >
                    {a.availabilityStatus}
                  </span>
                  <span className="ml-1.5 text-[10px] text-slate-500">
                    {a.online ? 'Online' : 'Offline'}
                  </span>
                </td>
                <td className="py-2.5 pr-3 font-mono text-[11px] text-slate-800">
                  Tickets: {a.activeTicketCount}/{a.maxConcurrentTickets} · Chats:{' '}
                  {a.activeConversationCount}/{a.maxConcurrentConversations}
                </td>
                <td className="py-2.5 pr-3 text-[11px] text-slate-600">
                  <span className="inline-flex items-center gap-1">
                    <Clock className="h-3 w-3 text-slate-400" />
                    {a.shiftStartTime}–{a.shiftEndTime} ({a.withinShift ? 'Active' : 'Off'})
                  </span>
                </td>
                <td className="py-2.5 pr-3">
                  <div className="flex flex-wrap gap-1">
                    {a.skills.map((s) => (
                      <span
                        key={s.skillCode}
                        className="rounded bg-[#FAF9F6] px-1.5 py-0.5 font-mono text-[10px] font-semibold text-slate-700 border border-stone-200"
                      >
                        {s.skillCode}
                      </span>
                    ))}
                  </div>
                </td>
                {canConfigure && (
                  <td className="py-2.5">
                    <button
                      type="button"
                      onClick={() => startEdit(a)}
                      className="rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
                    >
                      Configure
                    </button>
                  </td>
                )}
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {editing && (
        <div className="mt-4 space-y-3 rounded-xl border border-slate-900 bg-[#FAF9F6] p-4">
          <div className="flex items-center justify-between">
            <h4 className="text-xs font-bold text-slate-900">Routing Settings: {editing.fullName}</h4>
            <button
              type="button"
              onClick={() => setEditing(null)}
              className="text-xs font-semibold text-slate-500"
            >
              Cancel
            </button>
          </div>
          <div className="grid grid-cols-2 gap-3 sm:grid-cols-5">
            <label className="text-[11px] font-semibold text-slate-700">
              Max Tickets
              <input
                type="number"
                min={1}
                max={100}
                value={maxTickets}
                onChange={(e) => setMaxTickets(Number(e.target.value))}
                className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-xs"
              />
            </label>
            <label className="text-[11px] font-semibold text-slate-700">
              Max Live Chats
              <input
                type="number"
                min={1}
                max={50}
                value={maxConvs}
                onChange={(e) => setMaxConvs(Number(e.target.value))}
                className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-xs"
              />
            </label>
            <label className="text-[11px] font-semibold text-slate-700">
              Shift Start (UTC)
              <input
                value={shiftStart}
                onChange={(e) => setShiftStart(e.target.value)}
                placeholder="09:00"
                className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-xs"
              />
            </label>
            <label className="text-[11px] font-semibold text-slate-700">
              Shift End (UTC)
              <input
                value={shiftEnd}
                onChange={(e) => setShiftEnd(e.target.value)}
                placeholder="18:00"
                className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-xs"
              />
            </label>
            <label className="text-[11px] font-semibold text-slate-700">
              Working Days
              <input
                value={workingDays}
                onChange={(e) => setWorkingDays(e.target.value)}
                className="mt-1 w-full rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-xs"
              />
            </label>
          </div>
          <div className="flex flex-wrap gap-2">
            {KNOWN_SKILLS.map((sk) => {
              const checked = selectedSkills.includes(sk);
              return (
                <label
                  key={sk}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-stone-200 bg-white px-2.5 py-1 text-xs font-semibold text-slate-800"
                >
                  <input
                    type="checkbox"
                    checked={checked}
                    onChange={(e) =>
                      setSelectedSkills((prev) =>
                        e.target.checked ? [...prev, sk] : prev.filter((item) => item !== sk)
                      )
                    }
                    className="accent-slate-900"
                  />
                  <span>{sk}</span>
                </label>
              );
            })}
          </div>
          <div className="flex justify-end">
            <button
              type="button"
              disabled={saving}
              onClick={handleSave}
              className="inline-flex items-center gap-1.5 rounded-lg bg-slate-900 px-4 py-1.5 text-xs font-bold text-white"
            >
              <Save className="h-3.5 w-3.5" />
              <span>Save Profile</span>
            </button>
          </div>
        </div>
      )}
    </div>
  );
};
