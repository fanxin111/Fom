import { useCallback, useRef, useState } from 'react'
import type { ChangeEvent } from 'react'
import './DocumentUpload.css'

const apiBase = import.meta.env.VITE_API_BASE_URL ?? ''

interface IngestResult {
  filename?: string
  chunkCount?: number
  message?: string
}

export function DocumentUpload() {
  const inputRef = useRef<HTMLInputElement>(null)
  const [uploading, setUploading] = useState(false)
  const [pickedName, setPickedName] = useState('')
  const [feedback, setFeedback] = useState<{ type: 'ok' | 'err'; text: string } | null>(null)

  const uploadFile = useCallback(async (file: File) => {
    setUploading(true)
    setFeedback(null)
    const fd = new FormData()
    fd.append('file', file)
    try {
      const res = await fetch(`${apiBase}/api/documents`, {
        method: 'POST',
        body: fd,
      })
      let data: IngestResult = {}
      try {
        data = (await res.json()) as IngestResult
      } catch {
        /* ignore */
      }
      const msg =
        typeof data.message === 'string' && data.message
          ? data.message
          : res.ok
            ? '上传完成'
            : `请求失败 (${res.status})`
      if (!res.ok) {
        setFeedback({ type: 'err', text: msg })
        return
      }
      const extra =
        typeof data.chunkCount === 'number'
          ? `（${data.filename || file.name}，${data.chunkCount} 块）`
          : `（${data.filename || file.name}）`
      setFeedback({ type: 'ok', text: msg + extra })
    } catch (e) {
      setFeedback({
        type: 'err',
        text: e instanceof Error ? e.message : String(e),
      })
    } finally {
      setUploading(false)
      setPickedName('')
      if (inputRef.current) inputRef.current.value = ''
    }
  }, [])

  const onFileChange = (e: ChangeEvent<HTMLInputElement>) => {
    const f = e.target.files?.[0]
    if (!f) return
    setPickedName(f.name)
    void uploadFile(f)
  }

  return (
    <section className="upload" aria-label="上传工艺文档">
      <h2 className="upload__title">学习新文档</h2>
      <p className="upload__hint">
        支持上传 PDF、Word（.docx）、Excel（.xlsx / .xls）、纯文本（.txt，UTF-8）；系统将解析、分块并写入向量库，完成后即可在下方用自然语言提问。
      </p>
      <div className="upload__row">
        <input
          ref={inputRef}
          type="file"
          accept=".pdf,.docx,.xlsx,.xls,.txt,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document,application/vnd.ms-excel,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet,text/plain"
          onChange={onFileChange}
          disabled={uploading}
        />
        <button
          type="button"
          className="upload__btn"
          disabled={uploading}
          onClick={() => inputRef.current?.click()}
        >
          {uploading ? '正在上传…' : '选择文档'}
        </button>
        {pickedName ? <span className="upload__name">{pickedName}</span> : null}
      </div>
      {feedback ? (
        <div className={`upload__msg upload__msg--${feedback.type}`}>{feedback.text}</div>
      ) : null}
    </section>
  )
}
