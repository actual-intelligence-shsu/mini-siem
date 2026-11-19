import { useEffect, useState } from 'react'
import '../css/IncidentsPage.css'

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

const pageSize = 25
const countedStatuses = ['OPEN', 'INVESTIGATING', 'CLOSED'] as const
const statuses = Object.keys(incidentStatuses) as IncidentStatus[]
const statusFilters = ['ALL', ...statuses] as const

function incidentLabel(id: number) {
  return `INC-${String(id).padStart(3, '0')}`
}

function IncidentDetailsPreview({ open, onClose }: { open: boolean; onClose: () => void }) {
  const selectedIncident = {
    id: 'INC-000',
    description: 'sample_description',
    status: 'Open',
    owner: 'Owner',
    createdBy: 'Analyst B',
    createdAt: '2001-01-01',
    lastUpdated: 'Last Updated',
    amtLinkedAlerts: '0',
    summary: 'sample_summary',
  }
  const linkedAlerts = [
    {
      id: 'ALT-0003',
      rule: 'DET-03',
      description: 'Inactive Account Login',
      severity: 'Critical'
    },
    {
      id: 'ALT-0002',
      rule: 'DET-02',
      description: 'Suspicious MFA Activity',
      severity: 'High'
    },
    {
      id: 'ALT-0001',
      rule: 'DET-01',
      description: 'Failed Login Burst',
      severity: 'Medium'
    },
    {
      id: 'ALT-0001',
      rule: 'DET-01',
      description: 'Failed Login Burst',
      severity: 'Medium'
    }
  ]

  const [investigationNotes, setInvestigationNotes] = useState([
    {
      id: 1,
      incidentId: 'INC-001',
      author: 'Analyst A',
      text: 'Reviewing authentication events and checking whether the account activity was authorized.',
      createdAt: '2001-01-01 01:01:01 UTC'
    }
  ])

  const [newNote, setNewNote] = useState('')

  if (!open) return null

  return (
    <div className="incident-modal-layer">

      <button
        type="button"
        className="incident-modal-overlay"
        aria-label="Close incident details"
        onClick={onClose}
      />

      <div
        className="incident-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="incident-modal-title"
      >

        <div className="incident-modal-header">

          <div className="left-header">
            <h2 id="incident-modal-title">Incident Details</h2>
            <h4 id="incident-modal-title">Incident ID: {selectedIncident.id}</h4>
          </div>

          <h3 id="incident-modal-title">Just because life is plasticㅤ❤︎<br />ㅤㅤㅤdoesn't mean incidents don't happen!</h3>

          <button
            type="button"
            onClick={onClose}>
            X
          </button>
        </div>



        <div className="middle-section">

          <div className="middle-left-column">

            <div className="description-box">
              <h1>Description</h1>
              <h2>{selectedIncident.description}</h2>
            </div>

            <div className="linked-alerts-section">

              <h3 className="linked-alerts-heading">Linked Alerts</h3>

              <div className="linked-alerts-list">
                {linkedAlerts.map((alert, index) => (

                  <div className="linked-alert-card" key={`${alert.id}-${index}`}>

                    <div className="linked-alert-info">
                      <div className="linked-alert-name">
                        {alert.id} • {alert.rule}
                      </div>

                      <div className="linked-alert-description">
                        {alert.description}
                      </div>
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
              <span>{selectedIncident.status}</span>
            </div>

            <div className="incident-info-row">
              <span>Owner</span>
              <span>{selectedIncident.owner}</span>
            </div>

            <div className="incident-info-row">
              <span>Created by</span>
              <span>{selectedIncident.createdBy}</span>
            </div>

            <div className="incident-info-row">
              <span>Created at</span>
              <span>{selectedIncident.createdAt}</span>
            </div>

            <div className="incident-info-row">
              <span>Last Updated</span>
              <span>{selectedIncident.lastUpdated}</span>
            </div>

            <div className="incident-info-row">
              <span>Linked Alerts</span>
              <span>{selectedIncident.amtLinkedAlerts.length}</span>
            </div>

            <span className="resolution-summary-heading">Resolution Summary</span>

            <div className='resolution-summary'>
              {selectedIncident.summary}
            </div>

          </div>

        </div>

        <div className="investigation-notes-section">

          <h2 className="investigation-notes-heading">
            Investigation Notes
          </h2>

          <div className="investigation-notes-box">

            <div className="investigation-notes-list">
              {investigationNotes
                .filter((note) => note.incidentId === selectedIncident.id)
                .map((note) => (
                  <div className="investigation-note" key={note.id}>

                    <div className="investigation-note-text">
                      <span className="investigation-note-author">
                        {note.author}:
                      </span>
                      {' '}{note.text}
                    </div>

                    <span className="investigation-note-date">
                      {note.createdAt}
                    </span>

                  </div>
                ))}
            </div>

            <form
              className="investigation-note-form"
              onSubmit={(e) => {
                e.preventDefault()

                if (!newNote.trim()) return

                setInvestigationNotes((previousNotes) => [
                  ...previousNotes,
                  {
                    id: Date.now(),
                    incidentId: selectedIncident.id,
                    author: 'Analyst A',
                    text: newNote.trim(),
                    createdAt: new Date().toISOString()
                      .replace('T', ' ').slice(0, 19) + ' UTC'
                  }
                ])

                setNewNote('')
              }}
            >
              <label htmlFor="new-investigation-note">
                Add Investigation Note
              </label>

              <input
                id="new-investigation-note"
                type="text"
                placeholder="Enter investigation findings..."
                value={newNote}
                onChange={(e) => setNewNote(e.target.value)}
              />

              <button type="submit">Add Note</button>
            </form>

          </div>

        </div>
      </div>
    </div>
  )
}

export default function IncidentsPage() {
  const [incidentCounts, setIncidentCounts] = useState<Partial<Record<IncidentStatus, number>>>({})
  const [countsError, setCountsError] = useState('')
  const [searchTerm, setSearchTerm] = useState('')
  const [search, setSearch] = useState('')
  const [statusFilter, setStatusFilter] = useState<IncidentStatus | 'ALL'>('ALL')
  const [page, setPage] = useState(0)
  const [revision, setRevision] = useState(0)
  const [listing, setListing] = useState<IncidentPage | null>(null)
  const [listError, setListError] = useState('')
  const [showDetailsPreview, setShowDetailsPreview] = useState(false)

  useEffect(() => {
    const next = searchTerm.trim()
    if (next === search) return

    const timeout = window.setTimeout(() => {
      setListing(null)
      setListError('')
      setPage(0)
      setSearch(next)
    }, 250)
    return () => window.clearTimeout(timeout)
  }, [searchTerm, search])

  useEffect(() => {
    const controller = new AbortController()
    const status = statusFilter === 'ALL' ? undefined : statusFilter

    void listIncidents({ page, size: pageSize, status, search }, controller.signal).then(result => {
      if (controller.signal.aborted) return
      const lastPage = Math.max(0, Math.ceil(result.totalElements / pageSize) - 1)
      if (page > lastPage) {
        setPage(lastPage)
        return
      }
      setListing(result)
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) {
        setListError(error instanceof Error ? error.message : 'Could not load incidents.')
      }
    })
    return () => controller.abort()
  }, [page, revision, statusFilter, search])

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

  function changePage(next: number) {
    setListing(null)
    setListError('')
    setPage(next)
  }

  function refreshIncidents() {
    setListing(null)
    setListError('')
    setRevision(current => current + 1)
  }

  const pageCount = listing ? Math.ceil(listing.totalElements / pageSize) : 0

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

      <div className="incidents-search">
        <input
          type="text"
          placeholder="Search incident ID, title, owner..."
          aria-label="Search incidents"
          value={searchTerm}
          onChange={event => setSearchTerm(event.target.value)}
        />
      </div>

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
                changePage(0)
                setStatusFilter(status)
              }}
            />
            <span>{status === 'ALL' ? 'All' : incidentStatuses[status]}</span>
          </label>
        ))}
      </div>

      <div className="incidents-table-container">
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
            {listing?.content.map(incident => (
              <tr key={incident.incidentId}>
                <td>{incidentLabel(incident.incidentId)}</td>
                <td>{incident.title}</td>
                <td>{incident.severity}</td>
                <td>{incidentStatuses[incident.status]}</td>
                <td>{incident.ownerUsername ?? 'Unassigned'}</td>
                <td>{incident.alertCount}</td>
                <td>{new Date(incident.updatedAt).toLocaleString()}</td>
                <td>
                  <button type="button" className="incident-action-button" onClick={() => setShowDetailsPreview(true)}>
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
        {listing && listing.content.length === 0 && (
          <p className="incidents-empty">{search ? 'No matching incidents.' : 'No incidents found.'}</p>
        )}
      </div>

      {pageCount > 1 && (
        <nav className="incidents-pagination" aria-label="Incident pages">
          <button className="incident-action" type="button" disabled={page === 0}
            onClick={() => changePage(page - 1)}>Previous</button>
          <span>Page {page + 1} of {pageCount}</span>
          <button className="incident-action" type="button" disabled={page + 1 >= pageCount}
            onClick={() => changePage(page + 1)}>Next</button>
        </nav>
      )}
      <IncidentDetailsPreview open={showDetailsPreview} onClose={() => setShowDetailsPreview(false)} />
    </div>
  )
}
