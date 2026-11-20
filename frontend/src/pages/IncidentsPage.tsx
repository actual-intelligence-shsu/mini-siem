import { useCallback, useEffect, useId, useRef, useState } from 'react'
import { searchMaxLength, useDebouncedSearch } from '../hooks/useDebouncedSearch'
import type { FormEvent, MouseEvent } from 'react'
import { getCsrf } from '../api/auth'
import addHeartIcon from '../assets/Add_Heart.svg'
import '../css/IncidentsPage.css'

// Incident status labels and API response types
const incidentStatuses = {
  OPEN: 'Open',
  INVESTIGATING: 'Investigating',
  CONTAINED_MONITORED: 'Contained / Monitored',
  CLOSED: 'Closed',
} as const

type IncidentStatus = keyof typeof incidentStatuses
const incidentSeverities = { LOW: 'Low', MEDIUM: 'Medium', HIGH: 'High', CRITICAL: 'Critical' } as const
type IncidentSeverity = keyof typeof incidentSeverities

type IncidentSummary = {
  incidentId: number
  title: string
  severity: string
  status: IncidentStatus
  ownerUsername: string | null
  updatedAt: string
  alertCount: number
}

type IncidentPage = {
  content: IncidentSummary[]
  totalElements: number
}

type IncidentDetail = {
  incident: IncidentSummary & { createdBy: number; createdAt: string; rowVersion: number; ownerId: number | null }
  description: string | null
  resolutionSummary: string | null
  createdByUsername?: string
  alerts: LinkedAlert[]
  notes: { noteId: number; authorUsername: string; body: string; createdAt: string }[]
}

type IncidentEdit = { description?: string; status?: IncidentStatus; resolutionSummary?: string; ownerId?: number | null }

type LinkedAlert = { alertId: number; ruleId: string; severity: string; reason: string }
type IncidentAssignee = { userId: number; username: string; role: 'ADMIN' | 'ANALYST' }

function linkedAlertLabel(id: number) {
  return `ALT-${String(id).padStart(4, '0')}`
}

// Authenticated incident API requests
async function requestIncidentJson<T>(path: string, errorMessage: string, options?: RequestInit): Promise<T> {
  const response = await fetch(`/api/v1${path}`, { ...options, credentials: 'include' })
  if (response.status === 401) throw new Error('Sign in to access incidents.')
  if (response.status === 403) throw new Error(`${errorMessage}. Check your session and permissions.`)
  if (response.status === 409) throw new Error('This incident changed while you were editing. Reopen its details before saving again.')
  if (response.status === 429) throw new Error('Too many requests. Wait a moment and try again.')
  if (!response.ok) throw new Error(`${errorMessage} (HTTP ${response.status}).`)
  return response.json()
}

// Submit an investigation note with CSRF protection
async function addIncidentNote(incidentId: number, body: string) {
  const csrfHeaders = await getCsrf()
  return requestIncidentJson<IncidentDetail>(`/incidents/${incidentId}/notes`, 'Could not save note', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...csrfHeaders,
    },
    body: JSON.stringify({ body }),
  })
}

type IncidentFilters = { status?: IncidentStatus; severity?: IncidentSeverity; search?: string }

// Fetch a page of filtered incidents
async function listIncidents(
  { page, size, status, severity, search }: IncidentFilters & { page: number; size: number },
  signal: AbortSignal,
): Promise<IncidentPage> {
  const query = new URLSearchParams({ page: String(page), size: String(size) })
  if (status) query.set('status', status)
  if (severity) query.set('severity', severity)
  if (search) query.set('q', search)
  const response = await fetch(`/api/v1/incidents?${query}`, { credentials: 'include', signal })
  if (response.status === 401) throw new Error('Sign in to load incidents.')
  if (response.status === 403) throw new Error('You do not have access to incidents.')
  if (!response.ok) throw new Error(`Could not load incidents (HTTP ${response.status}).`)
  return response.json()
}

// Collect all matching incident pages for the table
async function listAllIncidents(
  filters: IncidentFilters,
  signal: AbortSignal,
): Promise<IncidentSummary[]> {
  const batchSize = 100
  const incidents = new Map<number, IncidentSummary>()

  for (let page = 0; ; page++) {
    const { content, totalElements } = await listIncidents({ ...filters, page, size: batchSize }, signal)
    for (const incident of content) incidents.set(incident.incidentId, incident)
    if (content.length < batchSize || (page + 1) * batchSize >= totalElements) {
      return [...incidents.values()]
    }
  }
}

const countedStatuses = ['OPEN', 'INVESTIGATING', 'CLOSED'] as const
const statuses = Object.keys(incidentStatuses) as IncidentStatus[]
const statusFilters = ['ALL', ...statuses] as const

function incidentLabel(id: number) {
  return `INC-${String(id).padStart(3, '0')}`
}

// Open incident dialogs as native modals and allow backdrop dismissal.
function useIncidentDialog() {
  const dialog = useRef<HTMLDialogElement>(null)

  useEffect(() => {
    if (dialog.current && !dialog.current.open) dialog.current.showModal()
  }, [])

  return dialog
}

function dismissIncidentBackdrop(event: MouseEvent<HTMLDialogElement>) {
  const panel = event.currentTarget
  if (event.target !== panel) return

  const { left, right, top, bottom } = panel.getBoundingClientRect()
  if (event.clientX < left || event.clientX > right || event.clientY < top || event.clientY > bottom) {
    panel.close()
  }
}

// Incident details and investigation notes dialog
function IncidentDetails({ incidentId, onClose, onNoteSaved, onEdited }: {
  incidentId: number
  onClose: () => void
  onNoteSaved: () => void
  onEdited: () => void
}) {
  const dialog = useIncidentDialog()
  const [detail, setDetail] = useState<IncidentDetail | null>(null)
  const [loadError, setLoadError] = useState('')
  const [retry, setRetry] = useState(0)
  const [newNote, setNewNote] = useState('')
  const [savingNote, setSavingNote] = useState(false)
  const [noteError, setNoteError] = useState('')
  const [draft, setDraft] = useState<{ rowVersion: number; fields: IncidentEdit }>()
  const [savingEdits, setSavingEdits] = useState(false)
  const [editError, setEditError] = useState('')
  const [pendingAlerts, setPendingAlerts] = useState<LinkedAlert[]>([])
  const [lookingUp, setLookingUp] = useState(false)
  const { assignees, assigneesError } = useIncidentAssignees(!!draft)
  const writing = useRef(false)

  useEffect(() => {
    const controller = new AbortController()
    void requestIncidentJson<IncidentDetail>(`/incidents/${incidentId}`, 'Could not load incident details', {
      signal: controller.signal,
    }).then(result => {
      if (!controller.signal.aborted) setDetail(result)
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) {
        setLoadError(error instanceof Error ? error.message : 'Could not load incident details.')
      }
    })
    return () => controller.abort()
  }, [incidentId, retry])

  // Save the note and update the open incident
  async function saveNote(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const body = newNote.trim()
    if (!body || writing.current) return

    writing.current = true
    setNoteError('')
    setSavingNote(true)
    try {
      const updated = await addIncidentNote(incidentId, body)
      // Advance the draft version only if our note was the sole intervening write.
      setDraft(current => current && updated.incident.rowVersion === current.rowVersion + 1
        ? { ...current, rowVersion: updated.incident.rowVersion } : current)
      setDetail(updated)
      setNewNote('')
      onNoteSaved()
    } catch (error) {
      setNoteError(error instanceof Error ? error.message : 'Could not save note.')
    } finally {
      writing.current = false
      setSavingNote(false)
    }
  }

  const incident = detail?.incident
  const description = draft?.fields.description ?? detail?.description ?? ''
  const status = draft?.fields.status ?? incident?.status ?? 'OPEN'
  const resolution = draft?.fields.resolutionSummary ?? detail?.resolutionSummary ?? ''
  const ownerId = draft?.fields.ownerId === undefined ? incident?.ownerId ?? null : draft.fields.ownerId
  const descriptionChanged = description.trim() !== (detail?.description ?? '')
  const statusChanged = status !== incident?.status
  const resolutionChanged = status === 'CLOSED' && resolution.trim() !== (detail?.resolutionSummary ?? '')
  const ownerChanged = ownerId !== incident?.ownerId
  const hasEdits = descriptionChanged || statusChanged || resolutionChanged || ownerChanged || pendingAlerts.length > 0

  // Keep edits local until Save and use the backend version to detect conflicts.
  function changeDetails(fields: IncidentEdit) {
    setEditError('')
    setDraft(current => current && { ...current, fields: { ...current.fields, ...fields } })
  }

  function cancelEdits() {
    setDraft(undefined)
    setPendingAlerts([])
    setLookingUp(false)
    setEditError('')
  }

  async function saveDetails() {
    if (!draft || !hasEdits || writing.current || lookingUp) return
    if (pendingAlerts.length > 100) {
      setEditError('Add at most 100 alerts per save.')
      return
    }
    if (status === 'CLOSED' && !resolution.trim()) {
      setEditError('Enter a resolution summary before saving a closed incident.')
      return
    }

    writing.current = true
    setSavingEdits(true)
    setEditError('')
    try {
      const csrfHeaders = await getCsrf()
      const updated = await requestIncidentJson<IncidentDetail>(`/incidents/${incidentId}`, 'Could not save incident', {
        method: 'PATCH',
        headers: { 'Content-Type': 'application/json', ...csrfHeaders },
        body: JSON.stringify({
          rowVersion: draft.rowVersion,
          description: descriptionChanged ? description.trim() : undefined,
          status: statusChanged ? status : undefined,
          ownerId: ownerChanged && ownerId !== null ? ownerId : undefined,
          clearOwner: ownerChanged && ownerId === null ? true : undefined,
          resolutionSummary: resolutionChanged || (statusChanged && status === 'CLOSED') ? resolution.trim() : undefined,
          alertIds: pendingAlerts.length > 0 ? pendingAlerts.map(alert => alert.alertId) : undefined,
        }),
      })
      setDetail(updated)
      cancelEdits()
      onEdited()
    } catch (error) {
      setEditError(error instanceof Error ? error.message : 'Could not save incident.')
    } finally {
      writing.current = false
      setSavingEdits(false)
    }
  }

  return (
    <dialog
      ref={dialog}
      className="incident-modal incident-details-modal"
      aria-labelledby="incident-modal-title"
      onClose={onClose}
      onCancel={event => { if (writing.current) event.preventDefault() }}
      onClick={event => { if (!writing.current) dismissIncidentBackdrop(event) }}
    >
      <div className="incident-modal-header">
        <div className="left-header">
          <h2 id="incident-modal-title">{incident?.title ?? 'Incident Details'}</h2>
          {/* Incident ID and edit actions */}
          <div className="incident-detail-actions">
            <h4>Incident ID: {incidentLabel(incidentId)}</h4>
            {incident && (draft ? (
              <>
                <button className="incident-edit-button" type="button" disabled={!hasEdits || savingEdits || savingNote || lookingUp}
                  onClick={() => void saveDetails()}>{savingEdits ? 'Saving…' : 'Save'}</button>
                <button className="incident-edit-button incident-edit-cancel" type="button" disabled={savingEdits}
                  onClick={cancelEdits}>Cancel</button>
              </>
            ) : (
              <button className="incident-edit-button" type="button" disabled={savingNote}
                onClick={() => setDraft({ rowVersion: incident.rowVersion, fields: {} })}>Edit</button>
            ))}
          </div>
          {draft && assigneesError && <p className="incident-note-error" role="alert">{assigneesError}</p>}
          {draft && editError && <p className="incident-note-error" role="alert">{editError}</p>}
        </div>

        <h3>Just because life is plasticㅤ❤︎<br />ㅤㅤㅤdoesn't mean incidents don't happen!</h3>

        <button type="button" aria-label="Close incident details" disabled={savingEdits || savingNote}
          onClick={() => dialog.current?.close()}>
          X
        </button>
      </div>

      {loadError && (
        <div className="incidents-empty">
          <p role="alert">{loadError}</p>
          <button className="incident-action" type="button" onClick={() => {
            setLoadError('')
            setRetry(current => current + 1)
          }}>Retry</button>
        </div>
      )}
      {!detail && !loadError && <p className="incidents-empty" role="status">Loading incident details…</p>}

      {detail && incident && (
        <>
          <div className="middle-section">
            <div className="middle-left-column">
              {draft ? (
                <label className="description-box incident-description-edit">
                  Description
                  <textarea className="incident-detail-input" value={description} maxLength={4000}
                    placeholder="Insert description..." disabled={savingEdits || savingNote}
                    onChange={event => changeDetails({ description: event.target.value })} />
                </label>
              ) : (
                <div className="description-box">
                  <h3>Description</h3>
                  <p>{detail.description || 'No description provided.'}</p>
                </div>
              )}

              {draft ? (
                <IncidentAlertPicker existing={detail.alerts} pending={pendingAlerts}
                  disabled={savingEdits || savingNote} lookingUp={lookingUp} setLookingUp={setLookingUp}
                  onAdd={alert => setPendingAlerts(current => [...current, alert])}
                  onRemove={id => setPendingAlerts(current => current.filter(alert => alert.alertId !== id))} />
              ) : <div className="linked-alerts-section">
                <h3 className="linked-alerts-heading">Linked Alerts</h3>
                <IncidentAlertList alerts={detail.alerts} />
              </div>}
            </div>

            <div className="middle-right-column">
              <div className="incident-info-row">
                {draft ? (
                  <>
                    <label htmlFor="incident-detail-status">Status</label>
                    <IncidentStatusSelect id="incident-detail-status" value={status} disabled={savingEdits || savingNote}
                      onChange={value => changeDetails({ status: value })} />
                  </>
                ) : <><span>Status</span><span>{incidentStatuses[incident.status]}</span></>}
              </div>
              <div className="incident-info-row">
                {draft ? (
                  <>
                    <label htmlFor="incident-detail-owner">Owner</label>
                    <IncidentAssigneeSelect id="incident-detail-owner" assignees={assignees}
                      error={assigneesError} disabled={savingEdits || savingNote} value={ownerId}
                      currentOwner={incident.ownerId === null ? undefined : { userId: incident.ownerId,
                        username: incident.ownerUsername ?? `User #${incident.ownerId}` }}
                      onChange={value => changeDetails({ ownerId: value })} />
                  </>
                ) : <><span>Owner</span><span>{incident.ownerUsername ?? 'Unassigned'}</span></>}
              </div>
              <div className="incident-info-row">
                <span>Created by</span>
                <span>{detail.createdByUsername ?? `User #${incident.createdBy}`}</span>
              </div>
              <div className="incident-info-row">
                <span>Created at</span>
                <span>{new Date(incident.createdAt).toLocaleString()}</span>
              </div>
              <div className="incident-info-row">
                <span>Last Updated</span>
                <span>{new Date(incident.updatedAt).toLocaleString()}</span>
              </div>
              <div className="incident-info-row">
                <span>Linked Alerts</span>
                <span>{detail.alerts.length}</span>
              </div>
              {draft && status === 'CLOSED' ? (
                <>
                  <label className="resolution-summary-heading" htmlFor="incident-detail-resolution">Resolution Summary</label>
                  <textarea className="incident-detail-input incident-resolution-edit" id="incident-detail-resolution"
                    value={resolution} maxLength={4000} required disabled={savingEdits || savingNote}
                    placeholder="Enter a resolution summary..."
                    onChange={event => changeDetails({ resolutionSummary: event.target.value })} />
                </>
              ) : (
                <>
                  <span className="resolution-summary-heading">Resolution Summary</span>
                  <div className="resolution-summary">
                    {(!draft && detail.resolutionSummary) || 'No resolution summary yet.'}
                  </div>
                </>
              )}
            </div>
          </div>

          <div className="investigation-notes-section">
            <h2 className="investigation-notes-heading">Investigation Notes</h2>
            <div className="investigation-notes-box">
              <div className="investigation-notes-list">
                {detail.notes.length === 0 && <p className="incidents-empty">No investigation notes yet.</p>}
                {detail.notes.map(note => (
                  <div className="investigation-note" key={note.noteId}>
                    <div className="investigation-note-text">
                      <span className="investigation-note-author">{note.authorUsername}:</span>
                      {' '}{note.body}
                    </div>
                    <time className="investigation-note-date" dateTime={note.createdAt}>
                      {new Date(note.createdAt).toLocaleString()}
                    </time>
                  </div>
                ))}
              </div>

              <form className="investigation-note-form" onSubmit={saveNote}>
                <label htmlFor="new-investigation-note">Add Investigation Note</label>
                <input
                  id="new-investigation-note"
                  type="text"
                  placeholder="Enter investigation findings..."
                  value={newNote}
                  maxLength={4000}
                  disabled={savingNote || savingEdits}
                  onChange={event => setNewNote(event.target.value)}
                />
                {noteError && <p className="incident-note-error" role="alert">{noteError}</p>}
                <button type="submit" disabled={savingNote || savingEdits || !newNote.trim()}>
                  {savingNote ? 'Saving…' : 'Add Note'}
                </button>
              </form>
            </div>
          </div>
        </>
      )}
    </dialog>
  )
}

// Keep the status and assignee choices consistent across both dialogs.
function IncidentStatusSelect({ id, value, disabled, onChange }: {
  id?: string
  value: IncidentStatus
  disabled: boolean
  onChange: (status: IncidentStatus) => void
}) {
  return (
    <select className="incident-detail-input" id={id} value={value} disabled={disabled}
      onChange={event => onChange(event.target.value as IncidentStatus)}>
      {statuses.map(status => <option key={status} value={status}>{incidentStatuses[status]}</option>)}
    </select>
  )
}

function IncidentAssigneeSelect({ id, assignees, error, disabled, value, currentOwner, onChange }: {
  id?: string
  assignees: IncidentAssignee[] | null
  error: string
  disabled: boolean
  value?: number | null
  currentOwner?: Pick<IncidentAssignee, 'userId' | 'username'>
  onChange?: (ownerId: number | null) => void
}) {
  const ownerIsListed = assignees?.some(assignee => assignee.userId === currentOwner?.userId)
  const placeholder = value !== undefined ? 'Unassigned' : error ? 'Assignees unavailable'
    : assignees === null ? 'Loading…' : assignees.length === 0 ? 'No eligible assignees' : 'Select Analyst'
  return (
    <select className="incident-detail-input" id={id} name="ownerId"
      value={value === undefined ? undefined : value ?? ''} defaultValue={value === undefined ? '' : undefined}
      disabled={disabled || (!currentOwner && !assignees?.length)}
      onChange={onChange ? event => onChange(Number(event.target.value) || null) : undefined}>
      <option value="">{placeholder}</option>
      {currentOwner && !ownerIsListed && <option value={currentOwner.userId} disabled>{currentOwner.username}</option>}
      {assignees?.map(assignee => (
        <option key={assignee.userId} value={assignee.userId}>
          {assignee.username}{assignee.role === 'ADMIN' ? ' (Admin)' : ''}
        </option>
      ))}
    </select>
  )
}

function useIncidentAssignees(enabled: boolean) {
  const [assignees, setAssignees] = useState<IncidentAssignee[] | null>(null)
  const [assigneesError, setAssigneesError] = useState('')
  // Load eligible incident owners when assignment controls are available.
  useEffect(() => {
    if (!enabled) return
    const controller = new AbortController()
    void requestIncidentJson<IncidentAssignee[]>('/incidents/assignees', 'Could not load assignees', {
      signal: controller.signal,
    }).then(result => {
      if (!controller.signal.aborted) {
        setAssignees(result)
        setAssigneesError('')
      }
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) {
        setAssigneesError(error instanceof Error ? error.message : 'Could not load assignees.')
      }
    })
    return () => controller.abort()
  }, [enabled])

  return { assignees, assigneesError }
}

// Render saved alerts and draft links with the same card layout.
function IncidentAlertList({ alerts, pending = [], disabled = false, onRemove }: {
  alerts: LinkedAlert[]
  pending?: LinkedAlert[]
  disabled?: boolean
  onRemove?: (id: number) => void
}) {
  return (
    <div className="linked-alerts-list">
      {alerts.length === 0 && <p className="incidents-empty">No linked alerts.</p>}
      {alerts.map(alert => (
        <div className="linked-alert-card" key={alert.alertId}>
          <div className="linked-alert-info">
            <div className="linked-alert-name">{linkedAlertLabel(alert.alertId)} · {alert.ruleId}</div>
            <div className="linked-alert-description">{alert.reason}</div>
          </div>
          <div className="linked-alert-actions">
            <span className={`linked-alert-severity ${alert.severity.toLowerCase()}`}>{alert.severity}</span>
            {onRemove && pending.some(item => item.alertId === alert.alertId) && (
              <button className="remove-linked-alert" type="button" disabled={disabled}
                aria-label={`Remove ${linkedAlertLabel(alert.alertId)}`}
                onClick={() => onRemove(alert.alertId)}>
                <span aria-hidden="true">−</span>
              </button>
            )}
          </div>
        </div>
      ))}
    </div>
  )
}

// Reuse the same alert lookup and draft cards for creation and editing.
function IncidentAlertPicker({ existing = [], pending, disabled, lookingUp, setLookingUp, onAdd, onRemove }: {
  existing?: LinkedAlert[]
  pending: LinkedAlert[]
  disabled: boolean
  lookingUp: boolean
  setLookingUp: (value: boolean) => void
  onAdd: (alert: LinkedAlert) => void
  onRemove: (id: number) => void
}) {
  const headingId = useId()
  const inputId = useId()
  const suggestionsId = useId()
  const alerts = [...existing, ...pending]
  const [alertInput, setAlertInput] = useState('')
  const [keyword, setKeyword] = useState('')
  const [suggestions, setSuggestions] = useState<{ keyword: string; alerts: LinkedAlert[]; error?: string }>()
  const [lookupError, setLookupError] = useState('')
  const lookup = useRef<AbortController | null>(null)
  const query = alertInput.trim()
  const idMatch = /^(?:ALT-)?(\d+)$/i.exec(query)
  const alertId = Number(idMatch?.[1])
  const duplicate = alerts.some(alert => alert.alertId === alertId)
  const canAddAlert = Number.isSafeInteger(alertId) && alertId > 0 && !duplicate && !lookingUp
  const matches = suggestions?.keyword === query ? suggestions : undefined

  // Search the alert queue after a typing pause and ignore superseded requests.
  useDebouncedSearch(alertInput, keyword, setKeyword)

  useEffect(() => {
    if (!keyword) return
    const controller = new AbortController()
    const search = /^(?:ALT-)?0*(\d+)$/i.exec(keyword)?.[1] ?? keyword
    const params = new URLSearchParams({ q: search, size: '8' })
    void requestIncidentJson<{ content: LinkedAlert[] }>(`/alerts?${params}`, 'Could not search alerts', {
      signal: controller.signal,
    }).then(result => {
      if (!controller.signal.aborted) setSuggestions({ keyword, alerts: result.content })
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) {
        setSuggestions({ keyword, alerts: [], error: error instanceof Error ? error.message : 'Could not search alerts.' })
      }
    })
    return () => controller.abort()
  }, [keyword])

  useEffect(() => () => lookup.current?.abort(), [])

  function linkAlert(alert: LinkedAlert) {
    onAdd(alert)
    setAlertInput('')
    setLookupError('')
  }

  // Verify a manually entered ID before adding it to the draft.
  async function addAlert(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (disabled || !canAddAlert || lookup.current) return
    const suggestion = matches?.alerts.find(alert => alert.alertId === alertId)
    if (suggestion) {
      linkAlert(suggestion)
      return
    }

    const controller = new AbortController()
    lookup.current = controller
    setLookingUp(true)
    setLookupError('')
    try {
      const result = await requestIncidentJson<{ alert: LinkedAlert }>(
        `/alerts/${alertId}`, `Could not find ${linkedAlertLabel(alertId)}`, { signal: controller.signal },
      )
      if (!controller.signal.aborted) linkAlert(result.alert)
    } catch (error) {
      if (!controller.signal.aborted) {
        setLookupError(error instanceof Error ? error.message : 'Could not load alert.')
      }
    } finally {
      lookup.current = null
      if (!controller.signal.aborted) setLookingUp(false)
    }
  }

  return (
    <section className="linked-alerts-section" aria-labelledby={headingId}>
      <div className="new-incident-alert-header">
        <h3 className="linked-alerts-heading" id={headingId}>Linked Alerts</h3>
        <form onSubmit={addAlert}>
          <label htmlFor={inputId}>Alert ID</label>
          <input id={inputId} placeholder="Insert ID" value={alertInput} maxLength={searchMaxLength}
            disabled={lookingUp || disabled} autoComplete="off" aria-controls={suggestionsId}
            onChange={event => {
              setAlertInput(event.target.value)
              setLookupError('')
            }} />
        </form>
      </div>
      <div className="new-alert-suggestions" id={suggestionsId}>
        {query && !lookingUp && !lookupError && (matches?.error
          ? <p role="status">{matches.error}</p>
          : !matches
            ? <p role="status">Searching alerts…</p>
            : matches.alerts.length === 0
              ? <p role="status">No matching alerts.</p>
              : <ul aria-label="Matching alerts">
                  {matches.alerts.map(alert => {
                    const linked = alerts.some(item => item.alertId === alert.alertId)
                    return (
                      <li key={alert.alertId}>
                        <button type="button" disabled={linked || disabled} onClick={() => linkAlert(alert)}>
                          <strong>{linkedAlertLabel(alert.alertId)} · {alert.ruleId}</strong>
                          <span>{linked ? 'Already linked' : alert.reason}</span>
                        </button>
                      </li>
                    )
                  })}
                </ul>)}
        {lookingUp && <p role="status">Looking up alert…</p>}
        {lookupError && <p role="alert">{lookupError}</p>}
      </div>
      <IncidentAlertList alerts={alerts} pending={pending} disabled={disabled} onRemove={onRemove} />
    </section>
  )
}

// Draft fields, linked alert IDs, and notes for the new incident dialog
function NewIncident({ onClose, onCreated }: { onClose: () => void; onCreated: (id: number) => void }) {
  const dialog = useIncidentDialog()
  const submitting = useRef(false)
  const [creating, setCreating] = useState(false)
  const [createError, setCreateError] = useState('')
  const [status, setStatus] = useState<IncidentStatus>('OPEN')
  const { assignees, assigneesError } = useIncidentAssignees(true)
  const [alerts, setAlerts] = useState<LinkedAlert[]>([])
  const [lookingUp, setLookingUp] = useState(false)
  const [noteInput, setNoteInput] = useState('')
  const [notes, setNotes] = useState<string[]>([])

  function addNote(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const note = noteInput.trim()
    if (!note) return
    setNotes(current => [...current, note])
    setNoteInput('')
  }

  // Save the case, its linked alerts and its initial notes in one request.
  async function createIncident(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (submitting.current || lookingUp) return

    const fields = new FormData(event.currentTarget)
    const title = String(fields.get('title') ?? '').trim()
    const resolution = String(fields.get('resolutionSummary') ?? '').trim()
    if (!title || alerts.length < 1 || alerts.length > 100 || (status === 'CLOSED' && !resolution)) {
      setCreateError(!title ? 'Enter an incident title.'
        : alerts.length < 1 || alerts.length > 100 ? 'Link between 1 and 100 alerts.'
        : 'Enter a resolution summary for the closed incident.')
      return
    }

    submitting.current = true
    setCreating(true)
    setCreateError('')
    const pendingNote = noteInput.trim()
    try {
      const csrfHeaders = await getCsrf()
      const created = await requestIncidentJson<IncidentDetail>('/incidents', 'Could not create incident', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...csrfHeaders },
        body: JSON.stringify({
          title,
          description: fields.get('description'),
          severity: fields.get('severity'),
          ownerId: Number(fields.get('ownerId')) || null,
          status,
          resolutionSummary: status === 'CLOSED' ? resolution : null,
          alertIds: alerts.map(alert => alert.alertId),
          notes: pendingNote ? [...notes, pendingNote] : notes,
        }),
      })
      onCreated(created.incident.incidentId)
    } catch (error) {
      setCreateError(error instanceof Error ? error.message : 'Could not create incident.')
    } finally {
      submitting.current = false
      setCreating(false)
    }
  }

  return (
    <dialog
      ref={dialog}
      className="incident-modal new-incident-modal"
      aria-labelledby="new-incident-heading"
      onClose={onClose}
      aria-busy={creating}
      onCancel={event => { if (submitting.current) event.preventDefault() }}
      onClick={event => { if (!submitting.current) dismissIncidentBackdrop(event) }}
    >
      <header className="incident-modal-header new-incident-header">
        <h2 id="new-incident-heading">New Incident</h2>
        <div className="new-incident-fields">
          <input className="new-incident-title" aria-label="Incident title" placeholder="Insert Title"
            form="create-incident-form" name="title" required maxLength={200} disabled={creating} />
          <span className="new-incident-id">Incident ID: Assigned on creation</span>
        </div>
        <button type="button" aria-label="Close new incident" autoFocus disabled={creating}
          onClick={() => dialog.current?.close()}>×</button>
      </header>

      <div className="new-incident-columns">
        <div>
          <label className="description-box new-incident-description">
            Description
            <textarea placeholder="Insert description..." form="create-incident-form" name="description"
              maxLength={4000} disabled={creating} />
          </label>

          <IncidentAlertPicker pending={alerts} disabled={creating} lookingUp={lookingUp}
            setLookingUp={setLookingUp} onAdd={alert => setAlerts(current => [...current, alert])}
            onRemove={id => setAlerts(current => current.filter(alert => alert.alertId !== id))} />
        </div>

        <section className="investigation-notes-section" aria-labelledby="new-incident-notes">
          <h3 className="investigation-notes-heading" id="new-incident-notes">Investigation Notes</h3>
          <div className="investigation-notes-box">
            <div className="investigation-notes-list">
              {notes.length === 0 && <p className="incidents-empty">No investigation notes yet.</p>}
              {notes.map((note, index) => (
                <div className="investigation-note" key={index}>
                  <span className="investigation-note-text">{note}</span>
                </div>
              ))}
            </div>
            <form className="investigation-note-form" onSubmit={addNote}>
              <label htmlFor="draft-incident-note">Add Investigation Note</label>
              <div className="new-incident-note-entry">
                <input id="draft-incident-note" placeholder="Enter investigation findings..." maxLength={4000}
                  value={noteInput} disabled={creating} onChange={event => setNoteInput(event.target.value)} />
                <button type="submit" disabled={creating || !noteInput.trim()} aria-label="Add draft investigation note">↑</button>
              </div>
            </form>
          </div>
        </section>
      </div>

      {/* Closed incidents require a resolution summary. */}
      {status === 'CLOSED' && (
        <label className="description-box new-incident-description new-incident-resolution">
          Resolution Summary
          <textarea form="create-incident-form" name="resolutionSummary" required maxLength={4000} disabled={creating} />
        </label>
      )}
      {/* Creation controls and incident assignment */}
      <form className="new-incident-footer" id="create-incident-form" onSubmit={createIncident}>
        <button className="new-incident-create" type="submit" disabled={creating || lookingUp}>
          {creating ? 'Creating…' : 'Create'}
        </button>
        <label>Assignee
          <IncidentAssigneeSelect assignees={assignees} error={assigneesError} disabled={creating} />
        </label>
        <label>Status
          <IncidentStatusSelect value={status} disabled={creating} onChange={setStatus} />
        </label>
        <label>Severity
          <select name="severity" defaultValue="MEDIUM" disabled={creating}>
            {Object.entries(incidentSeverities).map(([value, label]) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
        </label>
      </form>
      {createError && <p className="incident-note-error" role="alert">{createError}</p>}
      {assigneesError && <p className="incident-note-error" role="alert">{assigneesError}</p>}
    </dialog>
  )
}

export default function IncidentsPage() {
  const [incidentCounts, setIncidentCounts] = useState<Partial<Record<IncidentStatus, number>>>({})
  const [countsError, setCountsError] = useState('')
  const [searchTerm, setSearchTerm] = useState('')
  const [search, setSearch] = useState('')
  const [statusFilter, setStatusFilter] = useState<IncidentStatus | 'ALL'>('ALL')
  const [severityFilter, setSeverityFilter] = useState<IncidentSeverity | ''>('')
  const [revision, setRevision] = useState(0)
  const [listing, setListing] = useState<IncidentSummary[] | null>(null)
  const [cellPreview, setCellPreview] = useState<{ text: string; left: number; top: number; above: boolean } | null>(null)
  const [listError, setListError] = useState('')
  const [selectedIncidentId, setSelectedIncidentId] = useState<number | null>(null)
  const [creatingIncident, setCreatingIncident] = useState(false)
  const [noteRevision, setNoteRevision] = useState(0)

  const applySearch = useCallback((keyword: string) => {
    setListing(null)
    setListError('')
    setSearch(keyword)
  }, [])
  useDebouncedSearch(searchTerm, search, applySearch)

  // Load incidents for the selected status, severity, and search.
  useEffect(() => {
    const controller = new AbortController()
    const status = statusFilter === 'ALL' ? undefined : statusFilter

    void listAllIncidents({ status, severity: severityFilter || undefined, search }, controller.signal).then(result => {
      if (!controller.signal.aborted) {
        setListing(result)
        setListError('')
      }
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) {
        setListError(error instanceof Error ? error.message : 'Could not load incidents.')
      }
    })
    return () => controller.abort()
  }, [revision, noteRevision, statusFilter, severityFilter, search])

  // Load counts independently of the table filters
  useEffect(() => {
    const controller = new AbortController()
    void Promise.all(countedStatuses.map(async status => {
      const result = await listIncidents({ page: 0, size: 1, status }, controller.signal)
      return [status, result.totalElements] as const
    })).then(totals => {
      if (!controller.signal.aborted) {
        setIncidentCounts(Object.fromEntries(totals))
        setCountsError('')
      }
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) {
        setCountsError(error instanceof Error ? error.message : 'Could not load incident counts.')
      }
    })
    return () => controller.abort()
  }, [revision])

  function refreshIncidents() {
    setListing(null)
    setListError('')
    setRevision(current => current + 1)
  }

  // Preview the full text only when a table cell is truncated.
  function showCellPreview(event: MouseEvent<HTMLTableCellElement>) {
    const cell = event.currentTarget
    if (cell.scrollWidth <= cell.clientWidth) return
    const rect = cell.getBoundingClientRect()
    const above = rect.top > window.innerHeight / 2
    setCellPreview({ text: cell.textContent ?? '', left: rect.left + 8, top: above ? rect.top - 4 : rect.bottom + 4, above })
  }

  function hideCellPreview() {
    setCellPreview(null)
  }

  return (
    <div className="incidents-page">
      <header className="incidents-header">
        <h1>Incidents</h1>
        <button className="new-incident-button" type="button" aria-haspopup="dialog"
          onClick={() => setCreatingIncident(true)}>
          <img src={addHeartIcon} alt="" />
          New Incident
        </button>
      </header>

      <div className="incidents-counters">
        {countedStatuses.map(status => (
          <div className="incident-counter" key={status}>
            <span className="incident-number">{incidentCounts[status] ?? '—'}</span>
            <span className="incident-label">{incidentStatuses[status]}</span>
          </div>
        ))}
      </div>
      {countsError && <p className="incidents-empty" role="alert">{countsError}</p>}
      {/*!!!!!!!!!!!!!SEARCH BAR!!!!!!!!!!!!!*/}
      <div className="incidents-search">
        <input
          type="search"
          placeholder="Search incident ID, title, owner..."
          aria-label="Search incidents"
          maxLength={searchMaxLength}
          value={searchTerm}
          onChange={event => setSearchTerm(event.target.value)}
        />
      </div>
      {/* Status and severity filters */}
      <div className="incidents-status-filters" role="group" aria-label="Incident filters">
        <span className="status-title">Status</span>
        {statusFilters.map(status => (
          <label className="status-option" key={status}>
            <input
              type="radio"
              name="incident-status"
              value={status}
              checked={statusFilter === status}
              onChange={() => {
                setListing(null)
                setListError('')
                setStatusFilter(status)
              }}
            />
            <span>{status === 'ALL' ? 'All' : incidentStatuses[status]}</span>
          </label>
        ))}
        <select className="incident-severity-filter" aria-label="Filter incidents by severity" value={severityFilter}
          onChange={event => {
            setListing(null)
            setListError('')
            setSeverityFilter(event.target.value as IncidentSeverity | '')
          }}>
          <option value="">Any Severity</option>
          {Object.entries(incidentSeverities).map(([value, label]) => (
            <option key={value} value={value}>{label}</option>
          ))}
        </select>
      </div>
 {/*!!!!!!!!!!!!!INCIDENT TABLE!!!!!!!!!!!!!*/}
      <div className="incidents-table-container" role="region" aria-label="Incident results" tabIndex={0}
        onScroll={hideCellPreview}>
        <table className="incidents-table" aria-label="Incidents">
          <thead>
            <tr>
              <th scope="col">Incident ID</th>
              <th scope="col">Title</th>
              <th scope="col">Severity</th>
              <th scope="col">Status</th>
              <th scope="col">Owner</th>
              <th scope="col">Linked Alerts</th>
              <th scope="col">Last Updated</th>
              <th scope="col">Details</th>
            </tr>
          </thead>
          <tbody>
            {listing?.map(incident => (
              <tr key={incident.incidentId}>
                <td>{incidentLabel(incident.incidentId)}</td>
                <td className="incident-table-ellipsis" onMouseEnter={showCellPreview}
                  onMouseLeave={hideCellPreview}>{incident.title}</td>
                <td>{incident.severity}</td>
                <td>{incidentStatuses[incident.status]}</td>
                <td className="incident-table-ellipsis" onMouseEnter={showCellPreview}
                  onMouseLeave={hideCellPreview}>{incident.ownerUsername ?? 'Unassigned'}</td>
                <td>{incident.alertCount}</td>
                <td>{new Date(incident.updatedAt).toLocaleString()}</td>
                <td>
                  <button type="button" className="incident-action-button" onClick={() => setSelectedIncidentId(incident.incidentId)}>
                    View Details
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>

        {listError && (
          <div className="incidents-empty">
            <p role="alert">{listError}</p>
            <button className="incident-action" type="button" onClick={refreshIncidents}>Retry</button>
          </div>
        )}
        {!listError && !listing && <p className="incidents-empty" role="status">Loading incidents…</p>}
        {listing && listing.length === 0 && (
          <p className="incidents-empty">{search ? 'No matching incidents.' : 'No incidents found.'}</p>
        )}
      </div>

      {/* Show truncated text outside the scrolling table. */}
      {cellPreview && (
        <div className="incident-cell-preview" aria-hidden="true" style={{
          left: `clamp(8px, ${cellPreview.left}px, calc(100vw - min(20rem, 100vw - 16px) - 8px))`,
          top: cellPreview.top,
          transform: cellPreview.above ? 'translateY(-100%)' : undefined,
        }}>{cellPreview.text}</div>
      )}
      {creatingIncident && (
        <NewIncident onClose={() => setCreatingIncident(false)} onCreated={id => {
          setCreatingIncident(false)
          refreshIncidents()
          setSelectedIncidentId(id)
        }} />
      )}
      {selectedIncidentId !== null && (
        <IncidentDetails
          key={selectedIncidentId}
          incidentId={selectedIncidentId}
          onClose={() => setSelectedIncidentId(null)}
          onNoteSaved={() => setNoteRevision(current => current + 1)}
          onEdited={refreshIncidents}
        />
      )}
    </div>
  )
}
