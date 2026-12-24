import { useEffect, useState } from 'react'
import { Download, FileText } from 'lucide-react'
import { apiBlob } from '../lib/api'

export function ProtectedAttachment({
  attachmentId,
  filename,
}: {
  attachmentId: string
  filename: string
}) {
  const [result, setResult] = useState<
    | { attachmentId: string; file: { url: string; type: string } }
    | { attachmentId: string; error: string }
    | null
  >(null)

  useEffect(() => {
    let active = true
    let objectUrl: string | null = null
    void apiBlob(`/attachments/${attachmentId}/download`)
      .then((blob) => {
        if (!active) return
        objectUrl = URL.createObjectURL(blob)
        setResult({ attachmentId, file: { url: objectUrl, type: blob.type } })
      })
      .catch((reason: unknown) => {
        if (active) {
          setResult({
            attachmentId,
            error: reason instanceof Error ? reason.message : 'Attachment unavailable',
          })
        }
      })
    return () => {
      active = false
      if (objectUrl) URL.revokeObjectURL(objectUrl)
    }
  }, [attachmentId])

  const current = result?.attachmentId === attachmentId ? result : null
  if (current && 'error' in current) return <div role="alert" className="rounded-lg bg-rose-50 p-3 text-xs text-rose-700">{current.error}</div>
  if (!current) return <div className="grid min-h-48 place-items-center rounded-lg bg-slate-100 text-sm text-slate-500">Loading private receipt…</div>
  const file = current.file
  return (
    <div>
      {file.type === 'application/pdf' ? (
        <iframe title={filename} src={file.url} className="h-[65vh] w-full rounded-lg border border-slate-200" />
      ) : file.type.startsWith('image/') ? (
        <img src={file.url} alt={filename} className="max-h-[65vh] max-w-full rounded-lg object-contain" />
      ) : (
        <div className="flex items-center gap-3 rounded-xl bg-slate-50 p-5 text-sm">
          <FileText size={20} />
          <a className="inline-flex items-center gap-2 font-semibold text-emerald-800 underline" href={file.url} download={filename}>
            Download attachment <Download size={15} />
          </a>
        </div>
      )}
    </div>
  )
}
