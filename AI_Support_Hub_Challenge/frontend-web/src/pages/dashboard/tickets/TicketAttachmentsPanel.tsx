import React, { useRef, useState } from 'react';
import { Download, FileText, Image, Mic, Paperclip } from 'lucide-react';
import { ticketWorkspaceApi } from '../../../services/workspaceApi';
import type { TicketAttachmentDto } from '../../../types/workspace';
import { formatUtcToLocal } from '../../../utils/dateAndFormat';

interface Props {
  ticketId: string;
  attachments: TicketAttachmentDto[];
  canEdit: boolean;
  onUploaded: () => Promise<void>;
  onError: (msg: string) => void;
}

function MediaIcon({ kind }: { kind: string }) {
  if (kind === 'IMAGE' || kind === 'SCREENSHOT') return <Image className="h-3.5 w-3.5 text-slate-700" />;
  if (kind === 'AUDIO') return <Mic className="h-3.5 w-3.5 text-emerald-700" />;
  return <FileText className="h-3.5 w-3.5 text-slate-700" />;
}

export const TicketAttachmentsPanel: React.FC<Props> = ({
  ticketId,
  attachments,
  canEdit,
  onUploaded,
  onError,
}) => {
  const inputRef = useRef<HTMLInputElement | null>(null);
  const [uploading, setUploading] = useState(false);

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    if (file.size > 2 * 1024 * 1024) {
      onError('Attachment exceeds the 2 MB file size limit.');
      return;
    }

    setUploading(true);
    const reader = new FileReader();
    reader.onload = async () => {
      try {
        const dataUrl = typeof reader.result === 'string' ? reader.result : '';
        await ticketWorkspaceApi.uploadAttachment(ticketId, {
          fileName: file.name,
          contentType: file.type || 'application/octet-stream',
          dataBase64: dataUrl,
        });
        await onUploaded();
      } catch (err) {
        onError(err instanceof Error ? err.message : 'Attachment upload failed.');
      } finally {
        setUploading(false);
      }
    };
    reader.onerror = () => {
      setUploading(false);
      onError('Unable to read selected file.');
    };
    reader.readAsDataURL(file);
  };

  return (
    <div className="space-y-3">
      <div className="flex items-center justify-between">
        <p className="text-[11px] font-bold uppercase tracking-wider text-slate-500">
          Attachments ({attachments.length}) · Images, Docs, Audio &amp; Screenshots
        </p>
        {canEdit && (
          <>
            <input
              ref={inputRef}
              type="file"
              accept="image/*,audio/*,.pdf,.txt,.csv,.doc,.docx"
              onChange={handleFileChange}
              className="hidden"
            />
            <button
              type="button"
              disabled={uploading}
              onClick={() => inputRef.current?.click()}
              className="inline-flex items-center gap-1.5 rounded-lg border border-stone-300 bg-white px-2.5 py-1 text-[11px] font-semibold text-slate-800 hover:bg-stone-50"
            >
              <Paperclip className="h-3.5 w-3.5" />
              <span>{uploading ? 'Uploading...' : 'Attach File'}</span>
            </button>
          </>
        )}
      </div>

      {attachments.length === 0 ? (
        <p className="rounded-xl border border-stone-200 bg-[#FAF9F6] p-3 text-xs text-slate-500">
          No attachments uploaded for this ticket yet.
        </p>
      ) : (
        <div className="space-y-2">
          {attachments.map((att) => (
            <div
              key={att.id}
              className="flex items-center justify-between gap-2 rounded-xl border border-stone-200 bg-[#FAF9F6] px-3 py-2 text-xs"
            >
              <div className="flex min-w-0 items-center gap-2">
                <MediaIcon kind={att.mediaKind} />
                <div className="min-w-0">
                  <p className="truncate font-semibold text-slate-900">{att.fileName}</p>
                  <p className="text-[10px] text-slate-500">
                    {att.mediaKind} · {Math.max(1, Math.round(att.fileSizeBytes / 1024))} KB · By {att.uploadedByName} ·{' '}
                    {formatUtcToLocal(att.createdAtUtc)}
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() =>
                  ticketWorkspaceApi.downloadAttachment(ticketId, att.id, att.fileName).catch((err) =>
                    onError(err instanceof Error ? err.message : 'Download failed.')
                  )
                }
                className="inline-flex shrink-0 items-center gap-1 rounded-lg border border-stone-300 bg-white px-2 py-1 text-[11px] font-semibold text-slate-700 hover:bg-stone-100"
              >
                <Download className="h-3 w-3" />
                <span>Download</span>
              </button>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};
