import { useRef, useState, type FormEvent } from 'react'
import { ApiError, api } from '../../api/client'
import type { GuidelineSearchResult } from '../../api/types'
import { ConfirmDelete } from '../../components/ConfirmDelete'
import { ErrorSummary } from '../../components/ErrorSummary'
import { Field } from '../../components/Field'
import { useFetch } from '../../hooks/useFetch'

const MAX_BYTES = 5 * 1024 * 1024 // mirrors the server limit

/**
 * Nutrition guidelines used to ground the AI explanation (RAG). The endpoints only exist when the backend runs with the
 * "postgres" profile, so a 404 on the list is explained instead of shown as a raw error.
 */
export function AdminGuidelinesPage() {
  const [version, setVersion] = useState(0)
  const guidelines = useFetch(() => api.guidelines(), [version])
  const diets = useFetch(() => api.dietTypes(), [])
  const reload = () => setVersion((v) => v + 1)

  const [message, setMessage] = useState<string | null>(null)

  async function handleDelete(id: number) {
    setMessage(null)
    try {
      await api.deleteGuideline(id)
      reload()
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Could not delete')
    }
  }

  if (guidelines.error instanceof ApiError && guidelines.error.status === 404) {
    return (
      <section className="card">
        <h2>Nutrition guidelines</h2>
        <p className="notice">
          Guidelines need vector search. Start the backend with the <code>postgres</code> profile to use this page.
        </p>
      </section>
    )
  }

  const dietOptions = diets.data ?? []

  return (
    <div className="stack">
      <AddGuideline diets={dietOptions} onAdded={reload} />

      <section className="card">
        <h2>Stored guidelines</h2>
        {guidelines.loading && <p className="muted">Loading…</p>}
        {guidelines.error && <p className="form-error">{guidelines.error.message}</p>}
        {message && (
          <p className="form-error" role="alert">
            {message}
          </p>
        )}
        {guidelines.data?.length === 0 && <p className="muted">No guidelines yet.</p>}
        {guidelines.data && guidelines.data.length > 0 && (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Title</th>
                  <th>Diet</th>
                  <th>Chunks</th>
                  <th aria-label="Actions" />
                </tr>
              </thead>
              <tbody>
                {guidelines.data.map((g) => (
                  <tr key={g.id}>
                    <td>{g.title}</td>
                    <td>
                      <span className="chip">{g.dietType ?? 'Every diet'}</span>
                    </td>
                    <td>{g.chunks}</td>
                    <td className="row-actions">
                      <ConfirmDelete onConfirm={() => handleDelete(g.id)} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <SearchGuidelines diets={dietOptions} />
    </div>
  )
}

type Diets = { code: string; name: string }[]

function AddGuideline({ diets, onAdded }: { diets: Diets; onAdded: () => void }) {
  const [title, setTitle] = useState('')
  const [dietType, setDietType] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const fileInput = useRef<HTMLInputElement>(null)
  const [busy, setBusy] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const [errors, setErrors] = useState<Record<string, string>>({})

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (!file) return
    setFormError(null)
    setErrors({})
    if (file.size > MAX_BYTES) {
      setErrors({ file: 'That file is larger than 5 MB.' })
      return
    }
    setBusy(true)
    try {
      await api.addGuideline(title, dietType, file)
      setTitle('')
      setFile(null)
      if (fileInput.current) fileInput.current.value = ''
      onAdded()
    } catch (err) {
      if (err instanceof ApiError && Object.keys(err.fieldErrors).length > 0) setErrors(err.fieldErrors)
      else setFormError(err instanceof Error ? err.message : 'Upload failed')
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="card">
      <h2>Add a guideline</h2>
      <p className="notice">
        The text is sent to Google Gemini to be indexed. Upload general guidance only, never anything about a person.
      </p>
      <form onSubmit={submit} className="upload-form">
        <Field label="Title" error={errors.title}>
          {(props) => <input {...props} value={title} maxLength={160} required onChange={(e) => setTitle(e.target.value)} />}
        </Field>
        <Field label="Diet" error={errors.dietType}>
          {(props) => (
            <select {...props} value={dietType} onChange={(e) => setDietType(e.target.value)}>
              <option value="">Every diet</option>
              {diets.map((d) => (
                <option key={d.code} value={d.code}>
                  {d.name}
                </option>
              ))}
            </select>
          )}
        </Field>
        <Field label="File" error={errors.file} hint="PDF with selectable text, or a UTF-8 .txt file. Maximum 5 MB.">
          {(props) => (
            <input
              {...props}
              ref={fileInput}
              type="file"
              accept=".pdf,.txt,application/pdf,text/plain"
              required
              onChange={(e) => setFile(e.target.files?.[0] ?? null)}
            />
          )}
        </Field>
        <div className="actions">
          <button type="submit" className="primary" disabled={busy || !file || !title.trim()}>
            {busy ? 'Indexing…' : 'Add guideline'}
          </button>
        </div>
      </form>
      <ErrorSummary formError={formError} errors={errors} shownInline={['title', 'dietType', 'file']} />
    </section>
  )
}

function SearchGuidelines({ diets }: { diets: Diets }) {
  const [query, setQuery] = useState('')
  const [dietType, setDietType] = useState('')
  const [result, setResult] = useState<GuidelineSearchResult | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(event: FormEvent) {
    event.preventDefault()
    setMessage(null)
    setResult(null)
    setBusy(true)
    try {
      setResult(await api.searchGuidelines(query, dietType))
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Search failed')
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="card">
      <h2>Test the search</h2>
      <p className="muted small">
        Shows the closest chunks and their scores, including those too weak to be used. The query is sent to Gemini.
      </p>
      <form onSubmit={submit} className="upload-form">
        <Field label="Question">
          {(props) => <input {...props} value={query} maxLength={500} required onChange={(e) => setQuery(e.target.value)} />}
        </Field>
        <Field label="As a user with diet">
          {(props) => (
            <select {...props} value={dietType} onChange={(e) => setDietType(e.target.value)}>
              <option value="">None (only guidance for every diet)</option>
              {diets.map((d) => (
                <option key={d.code} value={d.code}>
                  {d.name}
                </option>
              ))}
            </select>
          )}
        </Field>
        <div className="actions">
          <button type="submit" className="primary" disabled={busy || !query.trim()}>
            {busy ? 'Searching…' : 'Search'}
          </button>
        </div>
      </form>

      {message && (
        <p className="form-error" role="alert">
          {message}
        </p>
      )}
      {result?.matches.length === 0 && <p className="muted">Nothing stored for this diet.</p>}
      {result && result.matches.length > 0 && (
        <ul className="doc-list">
          {result.matches.map((m) => (
            <li key={`${m.documentId}-${m.chunkIndex}`} className="doc">
              <div className="doc-head">
                <strong>
                  {m.title} · chunk {m.chunkIndex + 1}
                </strong>
                <span className={m.similarity >= result.minSimilarity ? 'chip' : 'chip chip-manual'}>
                  {m.similarity.toFixed(3)} {m.similarity >= result.minSimilarity ? 'used' : 'too weak'}
                </span>
              </div>
              {/* rendered as text: React escapes it */}
              <pre className="doc-text">{m.content}</pre>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
