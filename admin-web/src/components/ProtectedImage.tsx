import { useEffect, useState } from 'react'
import { apiBlob } from '../lib/api'

export function ProtectedImage({
  attachmentId,
  alt,
  className = '',
}: {
  attachmentId: string
  alt: string
  className?: string
}) {
  const [result, setResult] = useState<
    { attachmentId: string; url: string } | { attachmentId: string; error: string } | null
  >(null)

  useEffect(() => {
    let active = true
    let objectUrl: string | null = null
    void apiBlob(`/attachments/${attachmentId}/download`)
      .then((blob) => {
        if (!active) return
        objectUrl = URL.createObjectURL(blob)
        setResult({ attachmentId, url: objectUrl })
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
  if (!current) return <div className="grid min-h-48 place-items-center rounded-lg bg-slate-100 text-sm text-slate-500">Loading private evidence…</div>
  return <img src={current.url} alt={alt} className={`max-h-[70vh] max-w-full rounded-lg object-contain ${className}`} />
}
