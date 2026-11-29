import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { api } from '../api/client'
import type { DocumentStatus, HealthDocumentSummary } from '../api/types'
import { useAuth } from '../auth/useAuth'
import { ConfirmDelete } from '../components/ConfirmDelete'
import { HealthTabs } from '../components/HealthTabs'
import { useFetch } from '../hooks/useFetch'

const MAX_BYTES = 5 * 1024 * 1024 // mirrors the server limit, so the user hears about it before uploading

const STATUS_LABEL: Record<DocumentStatus, string> = {
  PROCESSING: 'Processing…',
  TEXT_EXTRACTED: 'Ready',
  FAILED: 'Failed',
}

function formatSize(bytes: number): string {
  return bytes < 1024 * 1024 ? `${Math.max(1, Math.round(bytes / 1024))} KB` : `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

export function HealthDocumentsPage() {
  const { session } = useAuth()
  const userId = session!.userId
  const navigate = useNavigate()

  const [version, setVersion] = useState(0) // bumping it reloads both the consent and the document list
  const consent = useFetch(() => api.consent(userId), [userId, version])
  const documents = useFetch(() => api.healthDocuments(userId), [userId, version])

  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [file, setFile] = useState<File | null>(null)
  const fileInput = useRef<HTMLInputElement>(null)

  const granted = consent.data?.granted ?? false
  const list = documents.data ?? []

  // The server extracts text in the background, so a freshly uploaded file starts as PROCESSING.
  // Poll only while something is still processing; stop as soon as everything has settled.
  const hasProcessing = list.some((d) => d.status === 'PROCESSING')
  useEffect(() => {
    if (!hasProcessing) return
    const timer = setInterval(() => setVersion((v) => v + 1), 1500)
    return () => clearInterval(timer)
  }, [hasProcessing])

  const reload = () => setVersion((v) => v + 1)

  async function changeConsent(grant: boolean) {
    setMessage(null)
    setBusy(true)
    try {
      await (grant ? api.grantConsent(userId) : api.revokeConsent(userId))
      reload()
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Something went wrong')
    } finally {
      setBusy(false)
    }
  }

  async function handleUpload(event: FormEvent) {
    event.preventDefault()
    if (!file) return
    setMessage(null)
    if (file.size > MAX_BYTES) {
      setMessage('That file is larger than 5 MB.')
      return
    }
    setBusy(true)
    try {
      await api.uploadHealthDocument(userId, file)
      setFile(null)
      if (fileInput.current) fileInput.current.value = '' // a file input cannot be cleared through React state
      reload()
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Upload failed')
    } finally {
      setBusy(false)
    }
  }

  async function removeOne(id: number) {
    setMessage(null)
    try {
      await api.deleteHealthDocument(userId, id)
      reload()
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Could not delete')
    }
  }

  // Re-runs the fact search on a stored document, then shows the result for review.
  async function findFacts(id: number) {
    setMessage(null)
    try {
      await api.refreshFacts(userId, id)
      navigate('/health/facts')
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Could not look for facts')
    }
  }

  async function removeAll() {
    setMessage(null)
    try {
      await api.deleteAllHealthDocuments(userId)
      reload()
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Could not delete')
    }
  }

  return (
    <div className="stack">
      <section className="card">
        <h1>Health data</h1>
        <HealthTabs />
        <p className="muted">
          Upload a medical check-up so your plan can take injuries and health notes into account. This app gives wellness
          suggestions, not medical advice: always ask a doctor about serious findings.
        </p>
        <p className="notice">
          While you are learning, use an <strong>invented</strong> document, not your real one.
        </p>
        <p className="muted small">
          After a document is ready, the facts we find in it wait for your review under &quot;Facts to review&quot;.
          Deleting a document also deletes the facts that were found in it.
        </p>
      </section>

      <section className="card">
        <h2>1. Your permission</h2>
        {consent.loading && <p className="muted">Loading…</p>}
        {consent.error && <p className="form-error">{consent.error.message}</p>}
        {consent.data && (
          <>
            <ul className="plain-list">
              <li>We read the text of the files you upload and keep <strong>only that text</strong>, not the original file.</li>
              <li>Only you can see it. Not even an administrator can open your health documents.</li>
              <li>Right now the text stays in this app&apos;s database. Before any AI feature uses it, we will ask you again.</li>
              <li>You can delete one document, or everything, at any time.</li>
            </ul>
            {granted ? (
              <div className="actions">
                <span className="chip">Permission given</span>
                <button type="button" disabled={busy} onClick={() => changeConsent(false)}>
                  Withdraw permission
                </button>
              </div>
            ) : (
              <div className="actions">
                <button type="button" className="primary" disabled={busy} onClick={() => changeConsent(true)}>
                  I agree to this
                </button>
                {consent.data.revokedAt && <span className="muted small">You withdrew your permission earlier.</span>}
              </div>
            )}
          </>
        )}
      </section>

      <section className="card">
        <h2>2. Upload</h2>
        <form onSubmit={handleUpload} className="upload-form">
          <label htmlFor="health-file" className="muted small">
            PDF with selectable text, or a UTF-8 .txt file. Maximum 5 MB.
          </label>
          <input
            id="health-file"
            ref={fileInput}
            type="file"
            accept=".pdf,.txt,application/pdf,text/plain"
            disabled={!granted || busy}
            onChange={(e) => setFile(e.target.files?.[0] ?? null)}
          />
          <div className="actions">
            <button type="submit" className="primary" disabled={!granted || busy || !file}>
              {busy ? 'Uploading…' : 'Upload'}
            </button>
          </div>
          {!granted && <p className="muted small">Give your permission above to enable uploads.</p>}
        </form>

        {message && (
          <p className="form-error" role="alert">
            {message}
          </p>
        )}
      </section>

      <section className="card">
        <div className="card-head">
          <h2>3. Your documents</h2>
          {list.length > 0 && <ConfirmDelete label="Delete all my documents" onConfirm={removeAll} />}
        </div>
        {documents.error && <p className="form-error">{documents.error.message}</p>}
        {documents.data && list.length === 0 && <p className="muted">Nothing uploaded yet.</p>}
        {list.length > 0 && (
          <ul className="doc-list">
            {list.map((doc) => (
              <DocumentRow key={doc.id} doc={doc} userId={userId} onDelete={() => removeOne(doc.id)} onFindFacts={() => findFacts(doc.id)} />
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}

function DocumentRow({
  doc,
  userId,
  onDelete,
  onFindFacts,
}: {
  doc: HealthDocumentSummary
  userId: number
  onDelete: () => Promise<void>
  onFindFacts: () => Promise<void>
}) {
  const [open, setOpen] = useState(false)
  return (
    <li className="doc">
      <div className="doc-head">
        <div>
          <strong>{doc.filename}</strong>
          <div className="muted small">
            {formatSize(doc.sizeBytes)}
            {doc.uploadedAt ? ` · ${new Date(doc.uploadedAt).toLocaleString()}` : ''}
          </div>
        </div>
        <span className={`status status-${doc.status.toLowerCase()}`}>{STATUS_LABEL[doc.status]}</span>
        <div className="row-actions">
          {doc.status === 'TEXT_EXTRACTED' && (
            <>
              <button type="button" onClick={() => setOpen((o) => !o)}>
                {open ? 'Hide text' : 'View text'}
              </button>
              <button type="button" onClick={onFindFacts}>
                Find facts
              </button>
            </>
          )}
          <ConfirmDelete onConfirm={onDelete} />
        </div>
      </div>
      {doc.status === 'FAILED' && <p className="form-error">{doc.errorMessage ?? 'The document could not be processed.'}</p>}
      {open && <DocumentText userId={userId} id={doc.id} />}
    </li>
  )
}

function DocumentText({ userId, id }: { userId: number; id: number }) {
  const { data, error, loading } = useFetch(() => api.healthDocument(userId, id), [userId, id])
  if (loading) return <p className="muted small">Loading…</p>
  if (error) return <p className="form-error">{error.message}</p>
  // Rendered as text inside <pre>: React escapes it, so a document containing HTML can never inject markup.
  return <pre className="doc-text">{data?.extractedText}</pre>
}
