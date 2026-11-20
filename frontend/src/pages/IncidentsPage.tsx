import { useCallback, useEffect, useRef, useState } from 'react'
import { searchMaxLength, useDebouncedSearch } from '../hooks/useDebouncedSearch'
import type { FormEvent } from 'react'
import { getCsrf } from '../api/auth'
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
  alerts: { alertId: number; ruleId: string; severity: string; reason: string }[]
  notes: { noteId: number; authorUsername: string; body: string; createdAt: string }[]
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

// Incident details and investigation notes dialog
function IncidentDetails({ incidentId, onClose, onNoteSaved }: {
  incidentId: number
  onClose: () => void
  onNoteSaved: () => void
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  const [detail, setDetail] = useState<IncidentDetail | null>(null)
  const [loadError, setLoadError] = useState('')
  const [retry, setRetry] = useState(0)
  const [newNote, setNewNote] = useState('')
  const [savingNote, setSavingNote] = useState(false)
  const [noteError, setNoteError] = useState('')

  useEffect(() => {
    if (dialog.current && !dialog.current.open) dialog.current.showModal()
  }, [])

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
      onClick={event => {
        const panel = event.currentTarget
        if (event.target !== panel) return

        const { left, right, top, bottom } = panel.getBoundingClientRect()
        if (event.clientX < left || event.clientX > right || event.clientY < top || event.clientY > bottom) {
          panel.close()
        }
      }}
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
      <h1>Incidents</h1>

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
