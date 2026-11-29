import { useState } from 'react'
import { api } from '../api/client'
import type { FactRequest, HealthFact } from '../api/types'
import { useAuth } from '../auth/useAuth'
import { ConfirmDelete } from '../components/ConfirmDelete'
import { FactForm } from '../components/FactForm'
import { CATEGORY_OPTIONS } from '../components/factOptions'
import { HealthTabs } from '../components/HealthTabs'
import { useFetch } from '../hooks/useFetch'

const CATEGORY_LABEL = Object.fromEntries(CATEGORY_OPTIONS.map((o) => [o.value, o.label]))

export function HealthFactsPage() {
  const { session } = useAuth()
  const userId = session!.userId

  const [version, setVersion] = useState(0)
  const { data, error, loading } = useFetch(() => api.healthFacts(userId), [userId, version])
  const [message, setMessage] = useState<string | null>(null)

  const reload = () => setVersion((v) => v + 1)

  // Every action goes to the server, then the list is reloaded: the server is the single source of truth.
  async function act(action: () => Promise<unknown>) {
    setMessage(null)
    try {
      await action()
      reload()
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Something went wrong')
    }
  }

  const facts = data ?? []
  const proposed = facts.filter((f) => f.status === 'PROPOSED')
  const confirmed = facts.filter((f) => f.status === 'CONFIRMED')
  const rejected = facts.filter((f) => f.status === 'REJECTED')

  // "To review" is grouped by the document each fact came from, so "Confirm all" means one document at a time.
  const byDocument = new Map<number, HealthFact[]>()
  for (const fact of proposed) {
    if (fact.documentId === null) continue
    byDocument.set(fact.documentId, [...(byDocument.get(fact.documentId) ?? []), fact])
  }

  return (
    <div className="stack">
      <section className="card">
        <h1>Health data</h1>
        <HealthTabs />
        <p className="muted">
          When you upload a document we suggest facts found in its text. <strong>They are only suggestions:</strong> nothing
          affects your plan until you confirm it. Suggestions can be wrong or incomplete, so check them and correct what is off.
        </p>
      </section>

      {message && (
        <p className="form-error" role="alert">
          {message}
        </p>
      )}
      {loading && <p className="muted">Loading…</p>}
      {error && <p className="form-error">{error.message}</p>}

      {data && (
        <>
          <section className="card">
            <h2>To review ({proposed.length})</h2>
            {proposed.length === 0 && <p className="muted">Nothing waiting. Upload a document to get suggestions.</p>}
            {[...byDocument.entries()].map(([documentId, items]) => (
              <div key={documentId} className="fact-group">
                <div className="card-head">
                  <h3>From {items[0].documentFilename ?? 'a document'}</h3>
                  <button type="button" className="primary" onClick={() => act(() => api.confirmAllFromDocument(userId, documentId))}>
                    Confirm all {items.length}
                  </button>
                </div>
                <ul className="fact-list">
                  {items.map((fact) => (
                    <FactCard key={fact.id} fact={fact} userId={userId} act={act} />
                  ))}
                </ul>
              </div>
            ))}
          </section>

          <section className="card">
            <h2>Confirmed ({confirmed.length})</h2>
            <p className="muted small">These are the facts your plan is allowed to use.</p>
            {confirmed.length === 0 && <p className="muted">No confirmed facts yet.</p>}
            <ul className="fact-list">
              {confirmed.map((fact) => (
                <FactCard key={fact.id} fact={fact} userId={userId} act={act} />
              ))}
            </ul>
          </section>

          {rejected.length > 0 && (
            <section className="card">
              <details>
                <summary>Rejected ({rejected.length})</summary>
                <ul className="fact-list">
                  {rejected.map((fact) => (
                    <FactCard key={fact.id} fact={fact} userId={userId} act={act} />
                  ))}
                </ul>
              </details>
            </section>
          )}

          <section className="card">
            <h2>Add a fact yourself</h2>
            <p className="muted small">Something the extractor missed, or a fact that is not in any document. It starts confirmed.</p>
            <FactForm submitLabel="Add fact" onSubmit={async (request) => { await api.addHealthFact(userId, request); reload() }} />
          </section>

          {facts.length > 0 && (
            <section className="card">
              <h2>Delete my facts</h2>
              <p className="muted small">Removes every fact, including the ones you typed. Deleting a document removes only the facts found in it.</p>
              <ConfirmDelete label="Delete all my facts" onConfirm={() => act(() => api.deleteAllHealthFacts(userId))} />
            </section>
          )}
        </>
      )}
    </div>
  )
}

interface FactCardProps {
  fact: HealthFact
  userId: number
  act: (action: () => Promise<unknown>) => Promise<void>
}

function FactCard({ fact, userId, act }: FactCardProps) {
  const [editing, setEditing] = useState(false)

  async function save(request: FactRequest) {
    await api.editHealthFact(userId, fact.id, request) // errors bubble up to the form, which shows them under the fields
    setEditing(false)
    await act(async () => {})
  }

  return (
    <li className="fact">
      <div className="fact-head">
        <div>
          <div className="fact-chips">
            <span className="chip">{CATEGORY_LABEL[fact.category] ?? fact.category}</span>
            {fact.bodyAreaName && <span className="chip chip-area">{fact.bodyAreaName}</span>}
            {fact.source === 'MANUAL' && <span className="chip chip-manual">added by you</span>}
          </div>
          <strong>{fact.label}</strong>
          {fact.detail && <p className="fact-detail">{fact.detail}</p>}
        </div>
        {!editing && (
          <div className="row-actions">
            {fact.status !== 'CONFIRMED' && (
              <button type="button" className="primary" onClick={() => act(() => api.confirmHealthFact(userId, fact.id))}>
                {fact.status === 'REJECTED' ? 'Restore' : 'Confirm'}
              </button>
            )}
            <button type="button" onClick={() => setEditing(true)}>
              Edit
            </button>
            {fact.status !== 'REJECTED' && (
              <button type="button" onClick={() => act(() => api.rejectHealthFact(userId, fact.id))}>
                {fact.status === 'CONFIRMED' ? 'Withdraw' : 'Reject'}
              </button>
            )}
            <ConfirmDelete onConfirm={() => act(() => api.deleteHealthFact(userId, fact.id))} />
          </div>
        )}
      </div>
      {editing && (
        <FactForm
          initial={{ category: fact.category, bodyArea: fact.bodyArea, label: fact.label, detail: fact.detail }}
          submitLabel="Save changes"
          onSubmit={save}
          onCancel={() => setEditing(false)}
        />
      )}
    </li>
  )
}
