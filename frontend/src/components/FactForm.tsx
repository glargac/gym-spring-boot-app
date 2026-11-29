import { useState, type FormEvent } from 'react'
import { ApiError } from '../api/client'
import type { BodyArea, FactCategory, FactRequest } from '../api/types'
import { Field } from './Field'
import { AREA_OPTIONS, CATEGORY_OPTIONS } from './factOptions'

interface FactFormProps {
  initial?: FactRequest
  submitLabel: string
  onSubmit: (request: FactRequest) => Promise<void>
  onCancel?: () => void
}

/** Used both to add a fact by hand and to correct a proposed one. The server re-validates everything. */
export function FactForm({ initial, submitLabel, onSubmit, onCancel }: FactFormProps) {
  const [category, setCategory] = useState<FactCategory>(initial?.category ?? 'INJURY')
  const [bodyArea, setBodyArea] = useState<BodyArea | ''>(initial?.bodyArea ?? '')
  const [label, setLabel] = useState(initial?.label ?? '')
  const [detail, setDetail] = useState(initial?.detail ?? '')
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setErrors({})
    setFormError(null)
    setBusy(true)
    try {
      await onSubmit({ category, bodyArea: bodyArea || null, label: label.trim(), detail: detail.trim() || null })
      if (!initial) {
        setLabel('') // adding: ready for the next one
        setDetail('')
      }
    } catch (err) {
      if (err instanceof ApiError && Object.keys(err.fieldErrors).length > 0) setErrors(err.fieldErrors)
      else setFormError(err instanceof Error ? err.message : 'Something went wrong')
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={handleSubmit} noValidate className="fact-form">
      <div className="grid-2">
        <Field label="Type" error={errors.category}>
          {(p) => (
            <select {...p} value={category} onChange={(e) => setCategory(e.target.value as FactCategory)}>
              {CATEGORY_OPTIONS.map((o) => (
                <option key={o.value} value={o.value}>
                  {o.label}
                </option>
              ))}
            </select>
          )}
        </Field>
        <Field label="Body area" error={errors.bodyArea} hint={category === 'INJURY' ? 'Required for an injury' : 'Optional'}>
          {(p) => (
            <select {...p} value={bodyArea} onChange={(e) => setBodyArea(e.target.value as BodyArea | '')}>
              <option value="">None</option>
              {AREA_OPTIONS.map((o) => (
                <option key={o.value} value={o.value}>
                  {o.label}
                </option>
              ))}
            </select>
          )}
        </Field>
      </div>
      <Field label="Short title" error={errors.label}>
        {(p) => <input {...p} value={label} onChange={(e) => setLabel(e.target.value)} required />}
      </Field>
      <Field label="Details" error={errors.detail} hint="Optional">
        {(p) => <input {...p} value={detail} onChange={(e) => setDetail(e.target.value)} />}
      </Field>
      {formError && (
        <p className="form-error" role="alert">
          {formError}
        </p>
      )}
      <div className="actions">
        <button type="submit" className="primary" disabled={busy || !label.trim()}>
          {busy ? 'Saving…' : submitLabel}
        </button>
        {onCancel && (
          <button type="button" onClick={onCancel} disabled={busy}>
            Cancel
          </button>
        )}
      </div>
    </form>
  )
}
