import { useCallback, useEffect, useRef, useState } from 'react'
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
  incident: IncidentSummary & { createdBy: number; createdAt: string }
  description: string | null
  resolutionSummary: string | null
  createdByUsername?: string
  alerts: LinkedAlert[]
  notes: { noteId: number; authorUsername: string; body: string; createdAt: string }[]
}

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

// Fetch a page of filtered incidents
async function listIncidents(
  { page, size, status, search }: { page: number; size: number; status?: IncidentStatus; search?: string },
  signal: AbortSignal,
): Promise<IncidentPage> {
  const query = new URLSearchParams({ page: String(page), size: String(size) })
  if (status) query.set('status', status)
  if (search) query.set('q', search)
  const response = await fetch(`/api/v1/incidents?${query}`, { credentials: 'include', signal })
  if (response.status === 401) throw new Error('Sign in to load incidents.')
  if (response.status === 403) throw new Error('You do not have access to incidents.')
  if (!response.ok) throw new Error(`Could not load incidents (HTTP ${response.status}).`)
  return response.json()
}

// Collect all matching incident pages for the table
async function listAllIncidents(
  { status, search }: { status?: IncidentStatus; search: string },
  signal: AbortSignal,
): Promise<IncidentSummary[]> {
  const batchSize = 100
  const incidents = new Map<number, IncidentSummary>()

  for (let page = 0; ; page++) {
    const { content, totalElements } = await listIncidents({ page, size: batchSize, status, search }, signal)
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
function IncidentDetails({ incidentId, onClose, onNoteSaved }: {
  incidentId: number
  onClose: () => void
  onNoteSaved: () => void
}) {
  const dialog = useIncidentDialog()
  const [detail, setDetail] = useState<IncidentDetail | null>(null)
  const [loadError, setLoadError] = useState('')
  const [retry, setRetry] = useState(0)
  const [newNote, setNewNote] = useState('')
  const [savingNote, setSavingNote] = useState(false)
  const [noteError, setNoteError] = useState('')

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
    if (!body || savingNote) return

    setNoteError('')
    setSavingNote(true)
    try {
      const updated = await addIncidentNote(incidentId, body)
      setDetail(updated)
      setNewNote('')
      onNoteSaved()
    } catch (error) {
      setNoteError(error instanceof Error ? error.message : 'Could not save note.')
    } finally {
      setSavingNote(false)
    }
  }

  const incident = detail?.incident

  return (
    <dialog
      ref={dialog}
      className="incident-modal"
      aria-labelledby="incident-modal-title"
      onClose={onClose}
      onClick={dismissIncidentBackdrop}
    >
      <div className="incident-modal-header">
        <div className="left-header">
          <h2 id="incident-modal-title">Incident Details</h2>
          <h4>Incident ID: {incidentLabel(incidentId)}</h4>
        </div>

        <h3>Just because life is plasticㅤ❤︎<br />ㅤㅤㅤdoesn't mean incidents don't happen!</h3>

        <button type="button" aria-label="Close incident details" onClick={() => dialog.current?.close()}>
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
              <div className="description-box">
                <h1>Description</h1>
                <h2>{detail.description || 'No description provided.'}</h2>
              </div>

              <div className="linked-alerts-section">
                <h3 className="linked-alerts-heading">Linked Alerts</h3>
                <div className="linked-alerts-list">
                  {detail.alerts.length === 0 && <p className="incidents-empty">No linked alerts.</p>}
                  {detail.alerts.map(alert => (
                    <div className="linked-alert-card" key={alert.alertId}>
                      <div className="linked-alert-info">
                        <div className="linked-alert-name">
                          ALT-{String(alert.alertId).padStart(4, '0')} • {alert.ruleId}
                        </div>
                        <div className="linked-alert-description">{alert.reason}</div>
                      </div>
                      <span className={`linked-alert-severity ${alert.severity.toLowerCase()}`}>
                        {alert.severity}
                      </span>
                    </div>
                  ))}
                </div>
              </div>
            </div>

            <div className="middle-right-column">
              <div className="incident-info-row">
                <span>Status</span>
                <span>{incidentStatuses[incident.status]}</span>
              </div>
              <div className="incident-info-row">
                <span>Owner</span>
                <span>{incident.ownerUsername ?? 'Unassigned'}</span>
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
              <span className="resolution-summary-heading">Resolution Summary</span>
              <div className="resolution-summary">{detail.resolutionSummary || 'No resolution summary yet.'}</div>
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
                  disabled={savingNote}
                  onChange={event => setNewNote(event.target.value)}
                />
                {noteError && <p className="incident-note-error" role="alert">{noteError}</p>}
                <button type="submit" disabled={savingNote || !newNote.trim()}>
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

// Draft fields, linked alert IDs, and notes for the new incident dialog
function NewIncident({ onClose, onCreated }: { onClose: () => void; onCreated: (id: number) => void }) {
  const dialog = useIncidentDialog()
  const submitting = useRef(false)
  const [creating, setCreating] = useState(false)
  const [createError, setCreateError] = useState('')
  const [status, setStatus] = useState<IncidentStatus>('OPEN')
  const [assignees, setAssignees] = useState<IncidentAssignee[] | null>(null)
  const [assigneesError, setAssigneesError] = useState('')
  const [alertInput, setAlertInput] = useState('')
  const [alerts, setAlerts] = useState<LinkedAlert[]>([])
  const [keyword, setKeyword] = useState('')
  const [suggestions, setSuggestions] = useState<{ keyword: string; alerts: LinkedAlert[]; error?: string }>()
  const [lookupError, setLookupError] = useState('')
  const [lookingUp, setLookingUp] = useState(false)
  const lookup = useRef<AbortController | null>(null)
  const [noteInput, setNoteInput] = useState('')
  const [notes, setNotes] = useState<string[]>([])
  const query = alertInput.trim()
  const idMatch = /^(?:ALT-)?(\d+)$/i.exec(query)
  const alertId = Number(idMatch?.[1])
  const duplicate = alerts.some(alert => alert.alertId === alertId)
  const canAddAlert = Number.isSafeInteger(alertId) && alertId > 0 && !duplicate && !lookingUp
  const matches = suggestions?.keyword === query ? suggestions : undefined

  // Load eligible incident owners when the draft opens.
  useEffect(() => {
    const controller = new AbortController()
    void requestIncidentJson<IncidentAssignee[]>('/incidents/assignees', 'Could not load assignees', {
      signal: controller.signal,
    }).then(result => {
      if (!controller.signal.aborted) setAssignees(result)
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) {
        setAssigneesError(error instanceof Error ? error.message : 'Could not load assignees.')
      }
    })
    return () => controller.abort()
  }, [])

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
    setAlerts(current => current.some(item => item.alertId === alert.alertId) ? current : [...current, alert])
    setAlertInput('')
    setLookupError('')
  }

  // Verify a manually entered ID before adding it to the draft.
  async function addAlert(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!canAddAlert || lookup.current) return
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

          <section className="linked-alerts-section" aria-labelledby="new-linked-alerts">
            <div className="new-incident-alert-header">
              <h3 className="linked-alerts-heading" id="new-linked-alerts">Linked Alerts</h3>
              <form onSubmit={addAlert}>
                <label htmlFor="new-alert-id">Alert ID</label>
                <input id="new-alert-id" placeholder="Insert ID" value={alertInput} maxLength={searchMaxLength}
                  disabled={lookingUp || creating} autoComplete="off" aria-controls="new-alert-suggestions"
                  onChange={event => {
                    setAlertInput(event.target.value)
                    setLookupError('')
                  }} />
              </form>
            </div>
            <div className="new-alert-suggestions" id="new-alert-suggestions">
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
                              <button type="button" disabled={linked || creating} onClick={() => linkAlert(alert)}>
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
                    <button className="remove-linked-alert" type="button" disabled={creating}
                      aria-label={`Remove ${linkedAlertLabel(alert.alertId)}`}
                      onClick={() => setAlerts(current => current.filter(item => item.alertId !== alert.alertId))}>
                      <span aria-hidden="true">−</span>
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </section>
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
          <select name="ownerId" defaultValue="" disabled={creating || !assignees?.length}>
            <option value="">
              {assigneesError ? 'Assignees unavailable' : assignees === null ? 'Loading…'
                : assignees.length === 0 ? 'No eligible assignees' : 'Select Analyst'}
            </option>
            {assignees?.map(assignee => (
              <option key={assignee.userId} value={assignee.userId}>
                {assignee.username}{assignee.role === 'ADMIN' ? ' (Admin)' : ''}
              </option>
            ))}
          </select>
        </label>
        <label>Status
          <select value={status} disabled={creating} onChange={event => setStatus(event.target.value as IncidentStatus)}>
            {statuses.map(status => <option key={status} value={status}>{incidentStatuses[status]}</option>)}
          </select>
        </label>
        <label>Severity
          <select name="severity" defaultValue="MEDIUM" disabled={creating}>
            <option value="LOW">Low</option>
            <option value="MEDIUM">Medium</option>
            <option value="HIGH">High</option>
            <option value="CRITICAL">Critical</option>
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
  const [revision, setRevision] = useState(0)
  const [listing, setListing] = useState<IncidentSummary[] | null>(null)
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

  // Load incidents for the selected status and search
  useEffect(() => {
    const controller = new AbortController()
    const status = statusFilter === 'ALL' ? undefined : statusFilter

    void listAllIncidents({ status, search }, controller.signal).then(result => {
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
  }, [revision, noteRevision, statusFilter, search])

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
      {/*!!!!!!!!!!!!!STATUS FILTER!!!!!!!!!!!!!*/}
      <div className="incidents-status-filters" role="group" aria-label="Filter incidents by status">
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
      </div>
 {/*!!!!!!!!!!!!!INCIDENT TABLE!!!!!!!!!!!!!*/}
      <div className="incidents-table-container" role="region" aria-label="Incident results" tabIndex={0}>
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
                <td>{incident.title}</td>
                <td>{incident.severity}</td>
                <td>{incidentStatuses[incident.status]}</td>
                <td>{incident.ownerUsername ?? 'Unassigned'}</td>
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
        />
      )}
    </div>
  )
}
