import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import type { KeyboardEvent } from 'react'
import DOMPurify from 'dompurify'
import { marked } from 'marked'
import './Chat.css'

export type ChatRole = 'user' | 'assistant'

export interface ChatMessage {
  id: string
  role: ChatRole
  content: string
  sources?: string[]
  loading?: boolean
  error?: boolean
}

const apiBase = import.meta.env.VITE_API_BASE_URL ?? ''

function renderMarkdown(raw: string): string {
  const html = marked.parse(raw, { async: false }) as string
  return DOMPurify.sanitize(html)
}

async function postChat(question: string): Promise<{ answer: string; sources: string[] }> {
  const res = await fetch(`${apiBase}/api/chat`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ question }),
  })
  let data: { answer?: string; sources?: string[] } = {}
  try {
    data = (await res.json()) as { answer?: string; sources?: string[] }
  } catch {
    /* ignore */
  }
  if (!res.ok) {
    throw new Error(typeof data.answer === 'string' && data.answer ? data.answer : `请求失败 (${res.status})`)
  }
  return {
    answer: data.answer ?? '',
    sources: Array.isArray(data.sources) ? data.sources : [],
  }
}

function newId(): string {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) {
    return crypto.randomUUID()
  }
  return String(Date.now()) + Math.random().toString(16).slice(2)
}

export function Chat() {
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [input, setInput] = useState('')
  const [sending, setSending] = useState(false)
  const listRef = useRef<HTMLDivElement>(null)

  const scrollToBottom = useCallback(() => {
    const el = listRef.current
    if (el) {
      el.scrollTop = el.scrollHeight
    }
  }, [])

  useEffect(() => {
    scrollToBottom()
  }, [messages, scrollToBottom])

  const send = useCallback(async () => {
    const q = input.trim()
    if (!q || sending) return

    const userMsg: ChatMessage = { id: newId(), role: 'user', content: q }
    const loadingId = newId()
    const loadingMsg: ChatMessage = {
      id: loadingId,
      role: 'assistant',
      content: '正在生成回答…',
      loading: true,
    }

    setMessages((prev) => [...prev, userMsg, loadingMsg])
    setInput('')
    setSending(true)

    try {
      const { answer, sources } = await postChat(q)
      setMessages((prev) =>
        prev.map((m) =>
          m.id === loadingId
            ? { id: loadingId, role: 'assistant', content: answer, sources, loading: false }
            : m,
        ),
      )
    } catch (e) {
      const err = e instanceof Error ? e.message : String(e)
      setMessages((prev) =>
        prev.map((m) =>
          m.id === loadingId
            ? {
                id: loadingId,
                role: 'assistant',
                content: err,
                loading: false,
                error: true,
              }
            : m,
        ),
      )
    } finally {
      setSending(false)
    }
  }, [input, sending])

  const onKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault()
      void send()
    }
  }

  return (
    <div className="chat">
      <div className="chat__messages" ref={listRef}>
        {messages.length === 0 && (
          <div className="chat__empty">在下方输入工艺相关问题，发送后将调用后端检索并生成回答。</div>
        )}
        {messages.map((m) => (
          <MessageBubble key={m.id} message={m} />
        ))}
      </div>
      <div className="chat__composer">
        <textarea
          className="chat__input"
          rows={2}
          placeholder="输入问题，Enter 发送，Shift+Enter 换行"
          value={input}
          disabled={sending}
          onChange={(e) => setInput(e.target.value)}
          onKeyDown={onKeyDown}
        />
        <button type="button" className="chat__send" disabled={sending || !input.trim()} onClick={() => void send()}>
          发送
        </button>
      </div>
    </div>
  )
}

function MessageBubble({ message: m }: { message: ChatMessage }) {
  const html = useMemo(() => {
    if (m.role !== 'assistant' || m.loading) return ''
    return renderMarkdown(m.content)
  }, [m.role, m.content, m.loading])

  if (m.role === 'user') {
    return <div className="chat__bubble chat__bubble--user">{m.content}</div>
  }

  return (
    <div className="chat__bubble chat__bubble--assistant">
      {m.loading ? (
        <div className="chat__bubble--loading">{m.content}</div>
      ) : m.error ? (
        <div className="markdown-body" style={{ color: '#b91c1c' }}>
          {m.content}
        </div>
      ) : (
        <div className="markdown-body" dangerouslySetInnerHTML={{ __html: html }} />
      )}
      {!m.loading && m.sources && m.sources.length > 0 && (
        <details className="chat__refs">
          <summary>引用资料</summary>
          <ol>
            {m.sources.map((s, i) => (
              <li key={i}>{s}</li>
            ))}
          </ol>
        </details>
      )}
    </div>
  )
}
