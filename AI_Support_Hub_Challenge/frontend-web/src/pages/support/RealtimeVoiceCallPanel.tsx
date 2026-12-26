import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Globe,
  Hand,
  Loader2,
  Mic,
  MicOff,
  PhoneCall,
  PhoneOff,
  ShieldCheck,
  Sparkles,
  Ticket,
  Volume2,
} from 'lucide-react';
import { omnichannelApi } from '../../services/workspaceApi';

type VoicePhase = 'IDLE' | 'CONNECTING' | 'LISTENING' | 'THINKING' | 'SPEAKING' | 'ENDED';

const VOICE_LANGUAGES = [
  { code: 'en', label: 'English' },
  { code: 'hi-IN', label: 'हिन्दी (Hindi)' },
  { code: 'ta-IN', label: 'தமிழ் (Tamil)' },
  { code: 'te-IN', label: 'తెలుగు (Telugu)' },
  { code: 'kn-IN', label: 'ಕನ್ನಡ (Kannada)' },
  { code: 'ml-IN', label: 'മലയാളം (Malayalam)' },
  { code: 'mr-IN', label: 'मराठी (Marathi)' },
  { code: 'bn-IN', label: 'বাংলা (Bengali)' },
  { code: 'gu-IN', label: 'ગુજરાતી (Gujarati)' },
];

export interface VoiceTranscriptEntry {
  id: string;
  sender: 'CUSTOMER' | 'AI';
  text: string;
  ticketNumber?: string | null;
  state?: string;
}

interface Props {
  tenantKey: string;
  organizationName: string;
  welcomeMessage: string;
  senderName: string;
  senderHandle: string;
  verificationLevel: string;
  onVerificationChange: (level: string) => void;
  onTrackTicket?: (ticketNumber: string, trackingToken?: string) => void;
}

function formatTimer(seconds: number): string {
  const m = Math.floor(seconds / 60);
  const s = seconds % 60;
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

function downsampleToInt16Base64(input: Float32Array, inputSampleRate: number, targetSampleRate = 16000): string {
  const ratio = inputSampleRate / targetSampleRate;
  const outputLength = Math.floor(input.length / ratio);
  const buffer = new ArrayBuffer(outputLength * 2);
  const view = new DataView(buffer);
  for (let i = 0; i < outputLength; i++) {
    const idx = Math.min(input.length - 1, Math.floor(i * ratio));
    const sample = Math.max(-1, Math.min(1, input[idx]));
    view.setInt16(i * 2, sample < 0 ? sample * 0x8000 : sample * 0x7fff, true);
  }
  const bytes = new Uint8Array(buffer);
  let binary = '';
  const chunkSize = 0x8000;
  for (let i = 0; i < bytes.length; i += chunkSize) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunkSize));
  }
  return btoa(binary);
}

export const RealtimeVoiceCallPanel: React.FC<Props> = ({
  tenantKey,
  organizationName,
  welcomeMessage,
  senderName,
  senderHandle,
  verificationLevel,
  onVerificationChange,
  onTrackTicket,
}) => {
  const [phase, setPhase] = useState<VoicePhase>('IDLE');
  const [muted, setMuted] = useState<boolean>(false);
  const [elapsedSeconds, setElapsedSeconds] = useState<number>(0);
  const [micLevel, setMicLevel] = useState<number>(0);
  const [interimText, setInterimText] = useState<string>('');
  const [selectedLanguage, setSelectedLanguage] = useState<string>('en');
  const [ttsEngine, setTtsEngine] = useState<string>('Deepgram Live STT + Aura-2');
  const [transcript, setTranscript] = useState<VoiceTranscriptEntry[]>([]);
  const [showTranscript, setShowTranscript] = useState<boolean>(true);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [callSummaryNote, setCallSummaryNote] = useState<string | null>(null);
  const [callTicketNumber, setCallTicketNumber] = useState<string | null>(null);
  const [callTrackingToken, setCallTrackingToken] = useState<string | undefined>(undefined);
  const [voiceConversationId, setVoiceConversationId] = useState<string | null>(null);
  const [ownershipState, setOwnershipState] = useState<string>('AI_ACTIVE');
  const [activeAgentName, setActiveAgentName] = useState<string | null>(null);
  const [requestingHuman, setRequestingHuman] = useState<boolean>(false);

  // Step-up OTP (shown inline only when AI requests verification)
  const [needsOtp, setNeedsOtp] = useState<boolean>(false);
  const [otpPreview, setOtpPreview] = useState<string | null>(null);
  const [otpInput, setOtpInput] = useState<string>('');

  const wsRef = useRef<WebSocket | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const audioCtxRef = useRef<AudioContext | null>(null);
  const processorRef = useRef<AudioNode | null>(null);
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const audioQueueRef = useRef<string[]>([]);
  const isPlayingQueueRef = useRef<boolean>(false);
  const turnDoneReceivedRef = useRef<boolean>(false);
  const autoHangupAfterAudioRef = useRef<boolean>(false);
  const activeCallRef = useRef<boolean>(false);
  const mutedRef = useRef<boolean>(false);
  const phaseRef = useRef<VoicePhase>('IDLE');
  const bargeInFramesRef = useRef<number>(0);
  const endCloseTimerRef = useRef<number | null>(null);
  const transcriptEndRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    mutedRef.current = muted;
  }, [muted]);

  useEffect(() => {
    phaseRef.current = phase;
  }, [phase]);

  useEffect(() => {
    transcriptEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [transcript, interimText]);

  useEffect(() => {
    if (phase === 'IDLE' || phase === 'ENDED') return;
    const id = window.setInterval(() => setElapsedSeconds((s) => s + 1), 1000);
    return () => window.clearInterval(id);
  }, [phase]);

  const stopAudioPlayback = useCallback(() => {
    audioQueueRef.current = [];
    isPlayingQueueRef.current = false;
    turnDoneReceivedRef.current = false;
    if (audioRef.current) {
      audioRef.current.pause();
      audioRef.current.currentTime = 0;
      audioRef.current = null;
    }
    if ('speechSynthesis' in window) {
      window.speechSynthesis.cancel();
    }
  }, []);

  const releaseMicrophone = useCallback(() => {
    if (processorRef.current) {
      if ('port' in processorRef.current && processorRef.current.port) {
        (processorRef.current as AudioWorkletNode).port.onmessage = null;
      }
      if ('onaudioprocess' in processorRef.current) {
        (processorRef.current as ScriptProcessorNode).onaudioprocess = null;
      }
      processorRef.current.disconnect();
      processorRef.current = null;
    }
    if (audioCtxRef.current) {
      audioCtxRef.current.close().catch(() => { });
      audioCtxRef.current = null;
    }
    if (streamRef.current) {
      streamRef.current.getTracks().forEach((t) => t.stop());
      streamRef.current = null;
    }
    setMicLevel(0);
  }, []);

  const drainAudioQueue = useCallback(() => {
    if (isPlayingQueueRef.current || !activeCallRef.current) return;
    const nextB64 = audioQueueRef.current.shift();
    if (!nextB64) {
      if (autoHangupAfterAudioRef.current) {
        autoHangupAfterAudioRef.current = false;
        handleEndCallRef.current();
        return;
      }
      if (turnDoneReceivedRef.current) {
        turnDoneReceivedRef.current = false;
        setPhase('LISTENING');
      }
      return;
    }
    isPlayingQueueRef.current = true;
    setPhase('SPEAKING');
    const mimeType = nextB64.startsWith('UklGR') ? 'audio/wav' : 'audio/mpeg';
    const audio = new Audio(`data:${mimeType};base64,${nextB64}`);
    audioRef.current = audio;
    const onDone = () => {
      isPlayingQueueRef.current = false;
      drainAudioQueue();
    };
    audio.onended = onDone;
    audio.onerror = onDone;
    audio.play().catch(onDone);
  }, []);

  const triggerBargeIn = useCallback(() => {
    if (!activeCallRef.current) return;
    stopAudioPlayback();
    setPhase('LISTENING');
    if (wsRef.current && wsRef.current.readyState === WebSocket.OPEN) {
      wsRef.current.send(JSON.stringify({ event: 'barge_in' }));
    }
  }, [stopAudioPlayback]);

  const handleStartCall = async () => {
    setErrorMsg(null);
    setCallSummaryNote(null);
    setCallTicketNumber(null);
    setTranscript([]);
    setInterimText('');
    setElapsedSeconds(0);
    setNeedsOtp(false);
    setPhase('CONNECTING');

    // 1. Open Microphone + Continuous 16kHz PCM16 Streaming Processor
    let stream: MediaStream;
    try {
      stream = await navigator.mediaDevices.getUserMedia({
        audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true, channelCount: 1 },
      });
      streamRef.current = stream;
    } catch {
      setErrorMsg('Microphone access failed. Ensure you are on http://localhost:5173 (or HTTPS) and allow mic access.');
      setPhase('IDLE');
      return;
    }

    activeCallRef.current = true;
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    const wsUrl = `${protocol}//${window.location.host}/ws/voice/browser/${encodeURIComponent(tenantKey)}`;
    const ws = new WebSocket(wsUrl);
    wsRef.current = ws;

    ws.onopen = () => {
      ws.send(
        JSON.stringify({
          event: 'start',
          sessionId: `web_${Date.now()}`,
          senderHandle,
          senderName,
          language: selectedLanguage,
          greetingText:
            welcomeMessage || `Hello! Welcome to ${organizationName} Support. How can I help you today?`,
        })
      );

      // Start streaming live 16kHz PCM16 frames directly to Deepgram Live STT via AudioWorkletNode (with ScriptProcessor fallback)
      const audioCtx = new AudioContext();
      audioCtxRef.current = audioCtx;
      const source = audioCtx.createMediaStreamSource(stream);

      const handleAudioSamples = (samples: Float32Array) => {
        if (!activeCallRef.current || mutedRef.current) {
          setMicLevel(0);
          return;
        }
        let sumSq = 0;
        for (let i = 0; i < samples.length; i++) {
          sumSq += samples[i] * samples[i];
        }
        const rms = Math.sqrt(sumSq / samples.length);
        setMicLevel(Math.min(1, rms * 8));

        // Automatic Voice Barge-In: if user speaks loudly while AI is talking, cut off AI audio immediately
        if (phaseRef.current === 'SPEAKING') {
          if (rms > 0.065) {
            bargeInFramesRef.current += 1;
            if (bargeInFramesRef.current >= 3) {
              bargeInFramesRef.current = 0;
              triggerBargeIn();
            }
          } else {
            bargeInFramesRef.current = 0;
          }
          return;
        }

        // Stream live PCM16 16kHz audio frames continuously while listening
        if (phaseRef.current === 'LISTENING' && ws.readyState === WebSocket.OPEN) {
          const b64 = downsampleToInt16Base64(samples, audioCtx.sampleRate, 16000);
          ws.send(JSON.stringify({ event: 'pcm_chunk', payload: b64 }));
        }
      };

      const attachLegacyProcessor = () => {
        const legacyNode = audioCtx.createScriptProcessor(4096, 1, 1);
        processorRef.current = legacyNode;
        legacyNode.onaudioprocess = (ev) => handleAudioSamples(ev.inputBuffer.getChannelData(0));
        source.connect(legacyNode);
        legacyNode.connect(audioCtx.destination);
      };

      if (audioCtx.audioWorklet) {
        audioCtx.audioWorklet
          .addModule('/pcm16-capture-worklet.js')
          .then(() => {
            if (!activeCallRef.current || audioCtx.state === 'closed') return;
            const workletNode = new AudioWorkletNode(audioCtx, 'pcm16-capture-processor');
            processorRef.current = workletNode;
            workletNode.port.onmessage = (ev) => {
              if (ev.data instanceof Float32Array) {
                handleAudioSamples(ev.data);
              }
            };
            source.connect(workletNode);
            workletNode.connect(audioCtx.destination);
          })
          .catch(() => {
            if (activeCallRef.current && audioCtx.state !== 'closed') {
              attachLegacyProcessor();
            }
          });
      } else {
        attachLegacyProcessor();
      }
    };

    ws.onmessage = (msgEvent) => {
      try {
        const frame = JSON.parse(msgEvent.data);

        if (frame.event === 'interim_transcript') {
          setInterimText(frame.text || '');
          return;
        }
        if (frame.event === 'user_transcript' && frame.text) {
          setInterimText('');
          setTranscript((prev) => [...prev, { id: `u_${Date.now()}`, sender: 'CUSTOMER', text: frame.text }]);
          return;
        }
        if (frame.event === 'thinking') {
          setPhase('THINKING');
          return;
        }
        if (frame.event === 'language_updated' && frame.language) {
          setSelectedLanguage(frame.language);
          return;
        }
        if (frame.event === 'greeting') {
          stopAudioPlayback();
          if (frame.ttsProvider) {
            const labels: Record<string, string> = {
              DEEPGRAM: 'Deepgram Live STT + Aura-2',
              SARVAM: 'Sarvam AI (Indic Speech)',
              BHASHINI: 'Bhashini / AI4Bharat Cloud',
              AI4BHARAT_LOCAL: 'AI4Bharat Local Sidecar',
            };
            setTtsEngine(labels[frame.ttsProvider] || 'Browser Voice');
          }
          setTranscript((prev) => [...prev, { id: `g_${Date.now()}`, sender: 'AI', text: frame.text }]);
          turnDoneReceivedRef.current = true;
          if (!frame.hasAudio && 'speechSynthesis' in window) {
            setPhase('SPEAKING');
            const u = new SpeechSynthesisUtterance(frame.text);
            u.onend = () => setPhase('LISTENING');
            window.speechSynthesis.speak(u);
          }
          return;
        }
        if (frame.event === 'ai_sentence' && frame.text) {
          // Append streamed sentences smoothly into the live AI transcript bubble
          setTranscript((prev) => {
            const last = prev[prev.length - 1];
            if (last && last.sender === 'AI' && last.state === 'STREAMING') {
              return [
                ...prev.slice(0, -1),
                { ...last, text: `${last.text} ${frame.text}`.trim() },
              ];
            }
            return [...prev, { id: `a_${Date.now()}`, sender: 'AI', text: frame.text, state: 'STREAMING' }];
          });
          return;
        }
        if (frame.event === 'audio_chunk' && frame.payload) {
          audioQueueRef.current.push(frame.payload);
          if (frame.isFinalChunk) {
            turnDoneReceivedRef.current = true;
          }
          drainAudioQueue();
          return;
        }
        if (frame.event === 'session_linked') {
          if (frame.conversationId) setVoiceConversationId(frame.conversationId);
          if (frame.ownershipState) setOwnershipState(frame.ownershipState);
          if (frame.ticketNumber) setCallTicketNumber(frame.ticketNumber);
        }

        if (frame.event === 'ownership_changed') {
          if (frame.conversationId) setVoiceConversationId(frame.conversationId);
          if (frame.ownershipState) setOwnershipState(frame.ownershipState);
          setActiveAgentName(frame.activeAgentName || null);
          if (frame.ownershipState === 'HUMAN_ACTIVE' || frame.ownershipState === 'HUMAN_REQUESTED') {
            audioQueueRef.current = [];
            isPlayingQueueRef.current = false;
            setPhase('LISTENING');
          }
          if (frame.systemNoticeText) {
            setTranscript((prev) => [
              ...prev,
              {
                id: `sys_${Date.now()}`,
                sender: 'AI',
                text: `[Notice] ${frame.systemNoticeText}`,
                state: frame.ownershipState || 'HUMAN_REQUESTED',
              },
            ]);
          }
        }

        if (frame.event === 'agent_message' && frame.text) {
          setTranscript((prev) => [
            ...prev,
            {
              id: `agent_${Date.now()}`,
              sender: 'AI',
              text: `${frame.senderName || 'Human Specialist'}: ${frame.text}`,
              state: 'HUMAN_ACTIVE',
            },
          ]);
        }

        if (frame.event === 'ai_turn_done') {
          if (frame.conversationId) {
            setVoiceConversationId(frame.conversationId);
          }
          if (frame.ownershipState) {
            setOwnershipState(frame.ownershipState);
          }
          if (frame.ticketNumber) {
            setCallTicketNumber(frame.ticketNumber);
          }
          if (frame.ttsProvider) {
            const labels: Record<string, string> = {
              DEEPGRAM: 'Deepgram Live STT + Aura-2',
              SARVAM: 'Sarvam AI (Indic Speech)',
              BHASHINI: 'Bhashini / AI4Bharat Cloud',
              AI4BHARAT_LOCAL: 'AI4Bharat Local Sidecar',
            };
            setTtsEngine(labels[frame.ttsProvider] || 'Browser Voice');
          }
          if (frame.verificationLevel) onVerificationChange(frame.verificationLevel);
          if (frame.conversationState === 'AWAITING_VERIFICATION') setNeedsOtp(true);
          setTranscript((prev) => {
            const last = prev[prev.length - 1];
            if (last && last.sender === 'AI' && last.state === 'STREAMING') {
              return [
                ...prev.slice(0, -1),
                { ...last, text: frame.text || last.text, state: frame.conversationState, ticketNumber: frame.ticketNumber },
              ];
            }
            return prev;
          });
          turnDoneReceivedRef.current = true;
          if (!isPlayingQueueRef.current && audioQueueRef.current.length === 0) {
            setPhase('LISTENING');
          }
          return;
        }
        if (frame.event === 'auto_hangup') {
          autoHangupAfterAudioRef.current = true;
          if (!isPlayingQueueRef.current && audioQueueRef.current.length === 0) {
            autoHangupAfterAudioRef.current = false;
            handleEndCallRef.current();
          }
          return;
        }
        if (frame.event === 'call_ended') {
          const secs = frame.connectedSeconds ?? elapsedSeconds;
          const credits =
            typeof frame.creditsCharged === 'number' ? frame.creditsCharged : Number((secs / 60).toFixed(2));
          if (frame.ticketNumber) {
            setCallTicketNumber(frame.ticketNumber);
          }
          if (frame.trackingToken) {
            setCallTrackingToken(frame.trackingToken);
          }
          setCallSummaryNote(
            `Call ended (${formatTimer(secs)}) · ${credits.toFixed(2)} voice credits billed exact pro-rata.`
          );
          if (endCloseTimerRef.current !== null) {
            window.clearTimeout(endCloseTimerRef.current);
            endCloseTimerRef.current = null;
          }
          wsRef.current?.close();
          wsRef.current = null;
        }
      } catch {
        // ignore non-json frames
      }
    };

    ws.onerror = () => {
      setErrorMsg('Unable to connect to Voice Streaming Service (:8084).');
      activeCallRef.current = false;
      releaseMicrophone();
      setPhase('IDLE');
    };

    ws.onclose = () => {
      if (activeCallRef.current) {
        activeCallRef.current = false;
        releaseMicrophone();
        stopAudioPlayback();
        setPhase('ENDED');
      }
    };
  };

  const handleEndCallRef = useRef<() => void>(() => { });

  const handleEndCall = useCallback(() => {
    activeCallRef.current = false;
    autoHangupAfterAudioRef.current = false;
    releaseMicrophone();
    stopAudioPlayback();

    const secs = Math.max(1, elapsedSeconds);
    if (wsRef.current && wsRef.current.readyState === WebSocket.OPEN) {
      wsRef.current.send(JSON.stringify({ event: 'stop' }));
      endCloseTimerRef.current = window.setTimeout(() => {
        wsRef.current?.close();
        wsRef.current = null;
        endCloseTimerRef.current = null;
      }, 2500);
    } else {
      wsRef.current = null;
    }

    setCallSummaryNote(
      `Call ended (${formatTimer(secs)}) · ${(secs / 60).toFixed(2)} voice credits metered exact pro-rata. Saved to Conversations & AI.`
    );
    setPhase('ENDED');
  }, [elapsedSeconds, releaseMicrophone, stopAudioPlayback]);

  useEffect(() => {
    handleEndCallRef.current = handleEndCall;
  }, [handleEndCall]);

  const handleRequestOtp = async () => {
    setErrorMsg(null);
    try {
      const res = await omnichannelApi.requestOtp(tenantKey, 'WEB_VOICE_CHAT', senderHandle);
      setOtpPreview(res.data.sandboxPreviewOtp ?? null);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'OTP request failed.');
    }
  };

  const handleConfirmOtp = async () => {
    setErrorMsg(null);
    try {
      const res = await omnichannelApi.confirmOtp(tenantKey, 'WEB_VOICE_CHAT', senderHandle, otpInput);
      onVerificationChange(res.data.verificationLevel);
      setNeedsOtp(false);
      setOtpPreview(null);
      setOtpInput('');
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Invalid OTP.');
    }
  };

  useEffect(() => {
    return () => {
      activeCallRef.current = false;
      if (endCloseTimerRef.current !== null) {
        window.clearTimeout(endCloseTimerRef.current);
      }
      releaseMicrophone();
      stopAudioPlayback();
      wsRef.current?.close();
    };
  }, [releaseMicrophone, stopAudioPlayback]);

  const isLive = phase !== 'IDLE' && phase !== 'ENDED';

  const statusCopy: Record<VoicePhase, string> = {
    IDLE: `Tap below to start a real-time streaming voice call with ${organizationName}`,
    CONNECTING: `Connecting live audio stream to ${organizationName}...`,
    LISTENING: muted ? 'Microphone muted — unmute to speak' : 'Streaming live — speak naturally, no button needed',
    THINKING: `Streaming response from ${organizationName} Knowledge Base...`,
    SPEAKING: `${organizationName} is speaking — talk anytime to interrupt`,
    ENDED: 'Voice session ended and saved to Conversations & AI',
  };

  return (
    <div className="space-y-5">
      <div className="rounded-2xl border border-stone-200 bg-gradient-to-b from-[#FAF9F6] to-white px-6 py-8 text-center">
        <div className="flex flex-wrap items-center justify-center gap-2 text-[11px] font-semibold text-slate-600">
          <span className="inline-flex items-center gap-1.5 rounded-full border border-stone-200 bg-white px-3 py-1 shadow-xs">
            <Sparkles className="h-3.5 w-3.5 text-emerald-700" />
            <span>{ttsEngine}</span>
          </span>
          {isLive && (
            <span className="inline-flex items-center gap-1.5 rounded-full border border-emerald-200 bg-emerald-50 px-3 py-1 font-mono text-emerald-900">
              <span className="h-2 w-2 animate-pulse rounded-full bg-emerald-600" />
              <span>{formatTimer(elapsedSeconds)}</span>
              <span className="text-emerald-700">· {(elapsedSeconds / 60).toFixed(2)} cr</span>
            </span>
          )}
          <span className="inline-flex items-center gap-1 rounded-full border border-stone-200 bg-white px-3 py-1">
            <ShieldCheck className="h-3.5 w-3.5 text-slate-600" />
            <span>{verificationLevel}</span>
          </span>
          <label className="inline-flex items-center gap-1.5 rounded-full border border-stone-200 bg-white px-2.5 py-1 shadow-xs">
            <Globe className="h-3.5 w-3.5 text-emerald-700" />
            <select
              aria-label="Voice call language"
              value={selectedLanguage}
              onChange={(e) => {
                const nextLang = e.target.value;
                setSelectedLanguage(nextLang);
                if (wsRef.current && wsRef.current.readyState === WebSocket.OPEN) {
                  wsRef.current.send(JSON.stringify({ event: 'set_language', language: nextLang }));
                }
              }}
              className="bg-transparent text-[11px] font-semibold text-slate-700 focus:outline-none"
            >
              {VOICE_LANGUAGES.map((lang) => (
                <option key={lang.code} value={lang.code}>
                  {lang.label}
                </option>
              ))}
            </select>
          </label>
        </div>

        <div className="mt-7 flex flex-col items-center">
          <button
            type="button"
            onClick={() => {
              if (!isLive) handleStartCall();
              else if (phase === 'SPEAKING') triggerBargeIn();
            }}
            style={
              phase === 'LISTENING' && !muted
                ? { transform: `scale(${1 + micLevel * 0.14})` }
                : undefined
            }
            aria-label={isLive ? 'Voice call active' : 'Start voice call'}
            className={`relative flex h-32 w-32 items-center justify-center rounded-full transition-all duration-150 ${phase === 'LISTENING' && !muted
              ? 'bg-emerald-700 text-white shadow-lg shadow-emerald-700/25 ring-8 ring-emerald-100'
              : phase === 'SPEAKING'
                ? 'bg-slate-900 text-white shadow-lg shadow-slate-900/20 ring-8 ring-stone-200'
                : phase === 'THINKING' || phase === 'CONNECTING'
                  ? 'bg-amber-600 text-white ring-8 ring-amber-100'
                  : 'bg-slate-900 text-white hover:scale-105 hover:bg-slate-800 ring-8 ring-stone-100'
              }`}
          >
            {phase === 'CONNECTING' || phase === 'THINKING' ? (
              <Loader2 className="h-10 w-10 animate-spin" />
            ) : phase === 'SPEAKING' ? (
              <Volume2 className="h-10 w-10 animate-pulse" />
            ) : isLive && muted ? (
              <MicOff className="h-10 w-10" />
            ) : isLive ? (
              <Mic className="h-10 w-10" />
            ) : (
              <PhoneCall className="h-10 w-10" />
            )}
          </button>

          <p className="mt-5 font-['Plus_Jakarta_Sans'] text-base font-bold text-slate-900">
            {phase === 'IDLE'
              ? `${organizationName} Voice Assistant`
              : phase === 'LISTENING'
                ? muted
                  ? 'Muted'
                  : 'Listening Live...'
                : phase === 'THINKING'
                  ? 'Thinking...'
                  : phase === 'SPEAKING'
                    ? 'Speaking...'
                    : phase === 'CONNECTING'
                      ? 'Connecting...'
                      : 'Call Completed'}
          </p>
          <p className="mt-1 max-w-md text-xs text-slate-500">{statusCopy[phase]}</p>

          {phase === 'LISTENING' && !muted && (
            <div className="mt-3 h-1.5 w-44 overflow-hidden rounded-full bg-stone-200">
              <div
                className="h-full rounded-full bg-emerald-600 transition-all duration-75"
                style={{ width: `${Math.max(6, Math.round(micLevel * 100))}%` }}
              />
            </div>
          )}

          {interimText && (
            <div className="mt-4 max-w-lg rounded-xl border border-emerald-200 bg-emerald-50/80 px-4 py-2 text-xs font-medium text-emerald-950">
              “{interimText}”
            </div>
          )}

          <div className="mt-6 flex flex-wrap items-center justify-center gap-3">
            {!isLive ? (
              <button
                type="button"
                onClick={handleStartCall}
                className="inline-flex items-center gap-2 rounded-xl bg-slate-900 px-6 py-3 text-xs font-semibold text-white shadow-sm hover:bg-slate-800"
              >
                <PhoneCall className="h-4 w-4" />
                <span>{phase === 'ENDED' ? 'Start New Voice Call' : 'Start Hands-Free Voice Call'}</span>
              </button>
            ) : (
              <>
                <button
                  type="button"
                  onClick={() => setMuted((m) => !m)}
                  className={`inline-flex items-center gap-1.5 rounded-xl border px-4 py-2.5 text-xs font-semibold transition ${muted
                    ? 'border-amber-300 bg-amber-50 text-amber-900'
                    : 'border-stone-300 bg-white text-slate-800 hover:bg-stone-50'
                    }`}
                >
                  {muted ? <MicOff className="h-4 w-4" /> : <Mic className="h-4 w-4" />}
                  <span>{muted ? 'Unmute Mic' : 'Mute Mic'}</span>
                </button>

                {phase === 'SPEAKING' && (
                  <button
                    type="button"
                    onClick={triggerBargeIn}
                    className="inline-flex items-center gap-1.5 rounded-xl border border-stone-300 bg-white px-4 py-2.5 text-xs font-semibold text-slate-800 hover:bg-stone-50"
                  >
                    <Hand className="h-4 w-4" />
                    <span>Interrupt</span>
                  </button>
                )}

                <button
                  type="button"
                  onClick={handleEndCall}
                  className="inline-flex items-center gap-1.5 rounded-xl bg-red-700 px-5 py-2.5 text-xs font-semibold text-white hover:bg-red-800"
                >
                  <PhoneOff className="h-4 w-4" />
                  <span>End Call</span>
                </button>
                {voiceConversationId && ownershipState === 'AI_ACTIVE' && (
                  <button
                    type="button"
                    disabled={requestingHuman}
                    onClick={async () => {
                      setRequestingHuman(true);
                      try {
                        const res = await omnichannelApi.requestHuman(
                          tenantKey,
                          voiceConversationId,
                          senderHandle,
                          'Caller requested human specialist during live voice call'
                        );
                        setOwnershipState(res.data.ownershipState);
                        setActiveAgentName(res.data.activeAgentName);
                      } catch {
                        // ignore
                      } finally {
                        setRequestingHuman(false);
                      }
                    }}
                    className="inline-flex items-center gap-1.5 rounded-xl border border-slate-900 bg-white px-4 py-2.5 text-xs font-bold text-slate-900 hover:bg-stone-100"
                  >
                    <span>{requestingHuman ? 'Connecting...' : 'Speak to Human'}</span>
                  </button>
                )}
              </>
            )}
          </div>
          {ownershipState !== 'AI_ACTIVE' && (
            <p className="mt-2 text-center text-[11px] font-bold text-emerald-800">
              {ownershipState === 'HUMAN_ACTIVE'
                ? `Live Human Specialist Connected: ${activeAgentName || 'Support Agent'} (AI muted)`
                : 'Queued for Human Specialist — AI handoff active'}
            </p>
          )}
        </div>
      </div>

      {(needsOtp || otpPreview) && verificationLevel === 'UNVERIFIED' && (
        <div className="rounded-2xl border border-emerald-200 bg-emerald-50 p-4 text-xs">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2 font-semibold text-emerald-950">
              <ShieldCheck className="h-4 w-4 text-emerald-700" />
              <span>
                {otpPreview
                  ? `Sandbox OTP for ${senderHandle}: `
                  : 'This action requires quick OTP identity verification.'}
                {otpPreview && <code className="font-mono font-bold">{otpPreview}</code>}
              </span>
            </div>
            {!otpPreview ? (
              <button
                type="button"
                onClick={handleRequestOtp}
                className="rounded-lg bg-emerald-700 px-3 py-1.5 font-semibold text-white hover:bg-emerald-800"
              >
                Send Verification OTP
              </button>
            ) : (
              <div className="flex items-center gap-2">
                <input
                  value={otpInput}
                  onChange={(e) => setOtpInput(e.target.value)}
                  placeholder="6-digit OTP"
                  className="w-28 rounded-lg border border-emerald-300 bg-white px-2.5 py-1 font-mono text-xs"
                />
                <button
                  type="button"
                  onClick={handleConfirmOtp}
                  className="rounded-lg bg-emerald-700 px-3 py-1 font-semibold text-white hover:bg-emerald-800"
                >
                  Verify
                </button>
              </div>
            )}
          </div>
        </div>
      )}

      {errorMsg && (
        <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-xs text-red-900">{errorMsg}</div>
      )}

      {callSummaryNote && (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-xs text-emerald-950">
          <div className="flex items-center gap-2">
            <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-700" />
            <span>{callSummaryNote}</span>
          </div>
          {callTicketNumber && (
            <div className="flex flex-wrap items-center gap-2">
              <span className="inline-flex items-center gap-1 rounded-md bg-amber-100 px-2.5 py-1 font-mono text-[11px] font-bold text-amber-950">
                <Ticket className="h-3.5 w-3.5 text-amber-800" />
                <span>Support Ticket: {callTicketNumber}</span>
              </span>
              {onTrackTicket && (
                <button
                  type="button"
                  onClick={() => onTrackTicket(callTicketNumber, callTrackingToken)}
                  className="inline-flex items-center gap-1 rounded-lg bg-slate-900 px-3 py-1 text-[11px] font-bold text-white hover:bg-slate-800"
                >
                  <span>Track Ticket &amp; Reply / Upload Proof →</span>
                </button>
              )}
            </div>
          )}
        </div>
      )}

      {transcript.length > 0 && (
        <div className="rounded-2xl border border-stone-200 bg-white">
          <button
            type="button"
            onClick={() => setShowTranscript((v) => !v)}
            className="flex w-full items-center justify-between px-4 py-3 text-xs font-bold text-slate-800"
          >
            <span>Live Voice Transcript ({transcript.length} turns)</span>
            {showTranscript ? <ChevronUp className="h-4 w-4" /> : <ChevronDown className="h-4 w-4" />}
          </button>
          {showTranscript && (
            <div className="max-h-64 space-y-2.5 overflow-y-auto border-t border-stone-100 bg-[#FAF9F6] p-4">
              {transcript.map((item) => (
                <div key={item.id} className={`flex ${item.sender === 'CUSTOMER' ? 'justify-end' : 'justify-start'}`}>
                  <div
                    className={`max-w-[82%] rounded-2xl px-3.5 py-2 text-xs leading-relaxed ${item.sender === 'CUSTOMER'
                      ? 'bg-slate-900 text-white'
                      : 'border border-stone-200 bg-white text-slate-900'
                      }`}
                  >
                    <div className="flex items-center gap-2 text-[10px] font-bold opacity-70">
                      <span>{item.sender === 'CUSTOMER' ? senderName : `${organizationName} AI`}</span>
                      {item.ticketNumber && (
                        <span className="inline-flex items-center gap-0.5 rounded bg-amber-100 px-1.5 py-0.5 font-mono text-amber-900">
                          <Ticket className="h-2.5 w-2.5" />
                          {item.ticketNumber}
                        </span>
                      )}
                    </div>
                    <p className="mt-1">{item.text}</p>
                  </div>
                </div>
              ))}
              <div ref={transcriptEndRef} />
            </div>
          )}
        </div>
      )}
    </div>
  );
};
