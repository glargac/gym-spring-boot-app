import { useState } from 'react'
import { api } from '../api/client'
import type { Explanation } from '../api/types'
import { useFetch } from '../hooks/useFetch'

/**
 * Optional "explain my plan with AI". It has its OWN permission, separate from the one for health documents, and the
 * text below is the user's only chance to see what is sent before saying yes, so it must stay in step with the server
 * (ExplanationInput on the backend is the exact list of what leaves the app).
 */
export function ExplanationCard({ userId }: { userId: number }) {
  const [version, setVersion] = useState(0)
  const consent = useFetch(() => api.aiConsent(userId), [userId, version])
  const [result, setResult] = useState<Explanation | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const granted = consent.data?.granted ?? false

  async function changeConsent(grant: boolean) {
    setMessage(null)
    setBusy(true)
    try {
      await (grant ? api.grantAiConsent(userId) : api.revokeAiConsent(userId))
      if (!grant) setResult(null) // withdrawing also clears what is on screen
      setVersion((v) => v + 1)
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Something went wrong')
    } finally {
      setBusy(false)
    }
  }

  async function explain() {
    setMessage(null)
    setBusy(true)
    try {
      setResult(await api.explainPlan(userId))
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Something went wrong')
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="card">
      <h2>Explain my plan</h2>

      {consent.loading && <p className="muted">Loading…</p>}
      {consent.error && <p className="form-error">{consent.error.message}</p>}

      {consent.data && !granted && (
        <>
          <p className="muted">
            Optional. An AI service can write a short, friendly explanation of your plan. It only <strong>describes</strong> the
            plan: the safety checks have already been done by this app.
          </p>
          <p>
            <strong>What would be sent:</strong> your goal and diet type, the names of your workout and meal plan, the exercises and
            meals in them, your daily calorie target, and the body areas where exercises were adjusted (for example &quot;lower back&quot;).
          </p>
          <p>
            <strong>What is never sent:</strong> your name, email or user id, your documents, your measurements, the wording of your
            health facts, or the names of exercises that were removed.
          </p>
          <p className="muted small">
            Provider: Google Gemini. Once the text reaches the provider, its own terms decide how long it keeps it and what it may
            use it for, so check them if that matters to you. You can withdraw your permission at any time; nothing is stored here.
          </p>
          <div className="actions">
            <button type="button" className="primary" disabled={busy} onClick={() => changeConsent(true)}>
              I agree, allow AI explanations
            </button>
          </div>
        </>
      )}

      {consent.data && granted && (
        <>
          <div className="actions">
            <button type="button" className="primary" disabled={busy} onClick={explain}>
              {busy ? 'Writing…' : result ? 'Write it again' : 'Explain my plan'}
            </button>
            <button type="button" disabled={busy} onClick={() => changeConsent(false)}>
              Withdraw permission
            </button>
          </div>
          <p className="muted small">Up to 5 explanations per hour.</p>
        </>
      )}

      {message && (
        <p className="form-error" role="alert">
          {message}
        </p>
      )}

      {result && (
        <>
          <p className="ai-text">{result.text}</p>
          <div className="ai-source">
            <span className={result.source === 'AI' ? 'chip' : 'chip chip-manual'}>
              {result.source === 'AI' ? `Written by AI (${result.model})` : 'Standard summary'}
            </span>
            {result.note && <span className="muted small">{result.note}</span>}
          </div>
          {result.sources.length > 0 && (
            // "given to", not "based on": the server cannot prove which parts the model used
            <p className="muted small">Guidelines given to the AI: {result.sources.join(', ')}</p>
          )}
          <p className="muted small">{result.disclaimer}</p>
        </>
      )}
    </section>
  )
}
