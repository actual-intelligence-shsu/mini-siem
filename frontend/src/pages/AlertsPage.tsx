import { useCallback, useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { searchMaxLength, useDebouncedSearch } from '../hooks/useDebouncedSearch'
import { getCsrf } from '../api/auth'
import '../css/AlertsPage.css'
import Mojo from '../assets/Mojo.svg'

// Alert labels, time ranges, and pagination defaults
const severityLabels = { CRITICAL: 'Critical', HIGH: 'High', MEDIUM: 'Medium', LOW: 'Low' } as const
const statusLabels = {
  NEW: 'New', IN_REVIEW: 'In Review', ESCALATED: 'Escalated', RESOLVED: 'Resolved', DISMISSED: 'Dismissed',
} as const
const timeRanges = { '24h': 24, '7d': 7 * 24, '30d': 30 * 24 } as const
const cardSeverities = ['CRITICAL', 'HIGH', 'MEDIUM'] as const
const pageSize = 50
const alertTime = new Intl.DateTimeFormat(undefined, { dateStyle: 'short', timeStyle: 'short' })

// Alert API response and filter types
type Alert = {
  alertId: number
  ruleId: string
  createdAt: string
  severity: keyof typeof severityLabels
  status: keyof typeof statusLabels
  entityKey: string
  reason: string
  rowVersion: number
}

type AlertQueue = { content: Alert[]; page: number; size: number; totalElements: number }
type AlertEvidence = {
  eventId: number
  category: string
  eventType: string
  outcome: string | null
  occurredAt: string | null
  accountKey: string | null
  host: string | null
  sourceIp: string | null
  destinationIp: string | null
  destinationPort: number | null
  domain: string | null
  rawJson: string
  contextAtImport?: { revisionId: number; status: string; department: string | null; privileged: boolean } | null
}
type AlertIncident = { incidentId: number; title: string; status: string }
type IncidentChoice = AlertIncident & { rowVersion: number }
type AlertDetail = {
  alert: Alert
  windowStart: string | null
  windowEnd: string | null
  dispositionReason: string | null
  evidence: AlertEvidence[]
  incidents: AlertIncident[]
}
type AlertOverview = {
  totalAlerts: number
  bySeverity: Partial<Record<Alert['severity'], number>>
  ruleIds?: string[]
}
type AlertFilters = {
  severity: string
  status: string
  ruleId: string
  q: string
  sort: string
  from: string
  to: string
}

function alertLabel(id: number) {
  return `ALT-${String(id).padStart(3, '0')}`
}

// Authenticated alert API requests
async function requestAlerts<T>(path: string, signal: AbortSignal): Promise<T> {
  return requestAlertApi<T>(`/alerts${path}`, 'load alerts', { signal })
}

async function requestAlertApi<T>(path: string, action: string, options?: RequestInit): Promise<T> {
  const response = await fetch(`/api/v1${path}`, { ...options, credentials: 'include' })
  if (response.status === 401) throw new Error('Sign in to view alerts.')
  if (response.status === 403) throw new Error(`You do not have permission to ${action}.`)
  if (response.status === 409) throw new Error('This record changed. Reload the details and try again.')
  if (response.status === 429) throw new Error('Too many requests. Wait a moment and try again.')
  if (!response.ok) throw new Error(`Could not ${action} (HTTP ${response.status}).`)
  return response.json()
}

async function writeAlertApi<T>(path: string, method: 'PATCH' | 'POST', action: string, body: object): Promise<T> {
  return requestAlertApi<T>(path, action, {
    method,
    headers: { 'Content-Type': 'application/json', ...await getCsrf() },
    body: JSON.stringify(body),
  })
}

function formatAlertTime(value: string | null) {
  return value ? alertTime.format(new Date(value)) : 'Unknown'
}

function incidentOptionLabel(incident: AlertIncident) {
  return `INC-${String(incident.incidentId).padStart(3, '0')} · ${incident.title}`
}

// Show normalized supporting events and the original log for each.
function AlertSupportingEvents({ events }: { events: AlertEvidence[] }) {
  return (
    <section className="alert-supporting-events" aria-labelledby="alert-events-heading">
      <h3 id="alert-events-heading">Supporting Events</h3>
      {events.length === 0 && <p className="alert-modal-empty">No supporting events.</p>}
      {events.length > 0 && (
        <div className="alert-evidence-list" role="region" aria-label="Supporting event records" tabIndex={0}>
          {events.map(event => (
            <details key={event.eventId}>
              <summary>Event #{event.eventId} · {event.category} · {event.eventType} · {formatAlertTime(event.occurredAt)}</summary>
              <dl className="alert-information-list">
                <div><dt>Outcome</dt><dd>{event.outcome ?? 'Unknown'}</dd></div>
                {event.accountKey && <div><dt>Account</dt><dd>{event.accountKey}</dd></div>}
                {event.host && <div><dt>Host</dt><dd>{event.host}</dd></div>}
                {event.sourceIp && <div><dt>Source IP</dt><dd>{event.sourceIp}</dd></div>}
                {event.destinationIp && <div><dt>Destination IP</dt><dd>{event.destinationIp}</dd></div>}
                {event.destinationPort !== null && <div><dt>Destination port</dt><dd>{event.destinationPort}</dd></div>}
                {event.domain && <div><dt>Domain</dt><dd>{event.domain}</dd></div>}
              </dl>
              <details><summary>Original log</summary><pre>{event.rawJson}</pre></details>
            </details>
          ))}
        </div>
      )}
    </section>
  )
}

// Load the selected alert and submit its investigation actions.
function AlertDetailsDialog({ alert, onClose, onStatusChanged }: {
  alert: Alert
  onClose: () => void
  onStatusChanged: () => void
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  const writing = useRef(false)
  const [detail, setDetail] = useState<AlertDetail | null>(null)
  const [loadError, setLoadError] = useState('')
  const [revision, setRevision] = useState(0)
  const [action, setAction] = useState<'status' | 'incident' | null>(null)
  const [actionError, setActionError] = useState('')
  const [feedback, setFeedback] = useState('')
  const [saving, setSaving] = useState(false)
  const [status, setStatus] = useState(alert.status)
  const [reason, setReason] = useState('')
  const [incidentQuery, setIncidentQuery] = useState('')
  const [incidentSearch, setIncidentSearch] = useState('')
  const [incidentId, setIncidentId] = useState('')
  const [incidentResults, setIncidentResults] = useState<{ query: string; choices: IncidentChoice[]; error?: string }>()
  const current = detail?.alert ?? alert
  const choices = incidentResults?.query === incidentQuery.trim() ? incidentResults : undefined
  const selectedIncident = choices?.choices.find(item => item.incidentId === Number(incidentId))
  const linkedIds = new Set(detail?.incidents.map(item => item.incidentId))
  const contexts = detail ? [...new Map(detail.evidence.flatMap(event =>
    event.contextAtImport ? [[event.contextAtImport.revisionId, event.contextAtImport] as const] : [],
  )).values()] : []

  useEffect(() => {
    if (dialog.current && !dialog.current.open) dialog.current.showModal()
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    void requestAlerts<AlertDetail>(`/${alert.alertId}`, controller.signal).then(result => {
      if (!controller.signal.aborted) setDetail(result)
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) setLoadError(error instanceof Error ? error.message : 'Could not load alert details.')
    })
    return () => controller.abort()
  }, [alert.alertId, revision])

  // Search existing incidents using the same keyword filter as the Incidents page.
  useDebouncedSearch(incidentQuery, incidentSearch, setIncidentSearch)
  useEffect(() => {
    if (action !== 'incident') return
    const controller = new AbortController()
    const params = new URLSearchParams({ size: '25', q: incidentSearch })
    void requestAlertApi<{ content: IncidentChoice[] }>(`/incidents?${params}`, 'find incidents', {
      signal: controller.signal,
    }).then(result => {
      if (!controller.signal.aborted) setIncidentResults({ query: incidentSearch, choices: result.content })
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) setIncidentResults({ query: incidentSearch, choices: [],
        error: error instanceof Error ? error.message : 'Could not find incidents.' })
    })
    return () => controller.abort()
  }, [action, incidentSearch])

  function openAction(next: 'status' | 'incident' | null) {
    setAction(next)
    setStatus(current.status)
    setReason(detail?.dispositionReason ?? '')
    setIncidentResults(undefined)
    setIncidentId('')
    setActionError('')
    setFeedback('')
  }

  function reloadDetails() {
    openAction(null)
    setDetail(null)
    setLoadError('')
    setRevision(value => value + 1)
  }

  // Apply either update using the version of the record shown in the dialog.
  async function saveAction(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!detail || !action || writing.current) return
    if (action === 'status' && (status === current.status || (status === 'DISMISSED' && !reason.trim()))) return
    if (action === 'incident' && (!selectedIncident || linkedIds.has(selectedIncident.incidentId))) return

    writing.current = true
    setSaving(true)
    setActionError('')
    try {
      if (action === 'status') {
        const updated = await writeAlertApi<AlertDetail>(`/alerts/${alert.alertId}/status`, 'PATCH', 'change alert status', {
          status, rowVersion: current.rowVersion, dispositionReason: status === 'DISMISSED' ? reason.trim() : undefined,
        })
        setDetail(updated)
        setFeedback(`Status updated to ${statusLabels[updated.alert.status]}.`)
        onStatusChanged()
      } else if (selectedIncident) {
        const { incident } = await writeAlertApi<{ incident: AlertIncident }>(
          `/incidents/${selectedIncident.incidentId}/alerts`, 'POST', 'link alert to incident',
          { rowVersion: selectedIncident.rowVersion, alertIds: [alert.alertId] },
        )
        setDetail({ ...detail, incidents: [...detail.incidents, incident] })
        setFeedback(`Linked to ${incidentOptionLabel(incident)}.`)
      }
      setAction(null)
    } catch (error) {
      setActionError(error instanceof Error ? error.message : 'Could not save the alert action.')
    } finally {
      writing.current = false
      setSaving(false)
    }
  }

  return (
    <dialog
      ref={dialog}
      className="alert-modal"
      aria-labelledby="alert-modal-title"
      onClose={onClose}
      onCancel={event => { if (writing.current) event.preventDefault() }}
    >
      <header className="alert-modal-header">
        <div>
          <h2 id="alert-modal-title">Alert Details</h2>
          <p className="alert-modal-id">Alert ID: {alertLabel(alert.alertId)}</p>
        </div>
        <div className="alert-modal-header-right">
          <img src={Mojo} alt="" />
          <button type="button" className="alert-modal-close" aria-label="Close alert details"
            disabled={saving} onClick={() => dialog.current?.close()}>×</button>
        </div>
      </header>

      <section className="alert-information" aria-labelledby="alert-information-heading">
        <h3 id="alert-information-heading">Alert Information</h3>
        <dl className="alert-information-list">
          <div><dt>Status</dt><dd>{statusLabels[current.status]}</dd></div>
          <div><dt>Entity</dt><dd>{current.entityKey}</dd></div>
          <div><dt>Rule</dt><dd>{current.ruleId}</dd></div>
          <div><dt>Severity</dt><dd>{severityLabels[current.severity]}</dd></div>
          <div><dt>Reason</dt><dd>{current.reason}</dd></div>
          {detail && <>
            <div><dt>Detection Window</dt><dd>{detail.windowStart || detail.windowEnd
              ? `${formatAlertTime(detail.windowStart)} – ${formatAlertTime(detail.windowEnd)}`
              : 'No detection window recorded.'}</dd></div>
            <div><dt>Account Context</dt><dd>{contexts.length === 0 ? 'No account context recorded.'
              : contexts.map(context => (
                <div key={context.revisionId}>
                  {context.status}{context.department ? ` · ${context.department}` : ''}{context.privileged ? ' · Privileged' : ''}
                </div>
              ))}</dd></div>
            {current.status === 'DISMISSED' && detail.dispositionReason && (
              <div><dt>Dismissal Reason</dt><dd>{detail.dispositionReason}</dd></div>
            )}
          </>}
          <div><dt>Detected At</dt><dd>{formatAlertTime(current.createdAt)}</dd></div>
        </dl>
      </section>

      {!detail && !loadError && <p className="alert-modal-empty" role="status">Loading alert details…</p>}
      {loadError && <div className="alert-feedback">
        <span role="alert">{loadError}</span>
        <button className="alert-details-button" type="button" onClick={reloadDetails}>Retry</button>
      </div>}
      {detail && <AlertSupportingEvents events={detail.evidence} />}

      <section className="alert-actions" aria-labelledby="alert-actions-heading">
        <h3 id="alert-actions-heading">Alert Actions</h3>
        <div className="alert-action-grid">
          <div className="alert-action-card">
            <h4><span aria-hidden="true">↻</span> Change Status</h4>
            <p>Update the alert disposition</p>
            <button type="button" disabled={!detail || saving} aria-expanded={action === 'status'}
              onClick={() => openAction(action === 'status' ? null : 'status')}>Change Status</button>
          </div>
          <div className="alert-action-card">
            <h4><span aria-hidden="true">＋</span> Link to Incident</h4>
            <p>Associate with an investigation</p>
            <button type="button" disabled={!detail || saving} aria-expanded={action === 'incident'}
              onClick={() => openAction(action === 'incident' ? null : 'incident')}>Link to Incident</button>
          </div>
        </div>
        {/* Edit the disposition or select an existing incident. */}
        {action && detail && (
          <form className="alert-action-form" onSubmit={saveAction}>
            {action === 'status' ? (
              <>
                <label>New status
                  <select value={status} disabled={saving}
                    onChange={event => setStatus(event.target.value as Alert['status'])}>
                    {Object.entries(statusLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
                  </select>
                </label>
                {status === 'DISMISSED' && (
                  <label>Dismissal reason
                    <textarea value={reason} required maxLength={2000} disabled={saving}
                      onChange={event => setReason(event.target.value)} />
                  </label>
                )}
              </>
            ) : (
              <>
                <label>Search incidents
                  <input type="search" placeholder="Incident ID, title, or owner" maxLength={searchMaxLength}
                    value={incidentQuery} disabled={saving} onChange={event => {
                      setIncidentQuery(event.target.value)
                      setIncidentId('')
                    }} />
                </label>
                <label>Incident
                  <select value={incidentId} disabled={saving || !choices?.choices.length}
                    onChange={event => setIncidentId(event.target.value)}>
                    <option value="">{choices?.error ? 'Search unavailable'
                      : !choices ? 'Searching…' : choices.choices.length ? 'Select an incident' : 'No matching incidents'}</option>
                    {choices?.choices.map(incident => (
                      <option key={incident.incidentId} value={incident.incidentId} disabled={linkedIds.has(incident.incidentId)}>
                        {incidentOptionLabel(incident)}{linkedIds.has(incident.incidentId) ? ' (Already linked)' : ''}
                      </option>
                    ))}
                  </select>
                </label>
                {choices?.error && <p role="alert">{choices.error}</p>}
              </>
            )}
            {actionError && <div className="alert-feedback">
              <span role="alert">{actionError}</span>
              <button type="button" className="alert-details-button" onClick={reloadDetails}>Reload details</button>
            </div>}
            <div className="alert-action-form-buttons">
              <button className="alert-details-button" type="submit" disabled={saving || (action === 'status'
                ? status === current.status || (status === 'DISMISSED' && !reason.trim())
                : !selectedIncident || linkedIds.has(selectedIncident.incidentId))}>
                {saving ? 'Saving…' : action === 'status' ? 'Save Status' : 'Link Alert'}
              </button>
              <button className="alert-details-button" type="button" disabled={saving} onClick={() => openAction(null)}>Cancel</button>
            </div>
          </form>
        )}
        {feedback && <p className="alert-modal-empty" role="status">{feedback}</p>}
        {/* Expand the linked incident list on demand. */}
        {detail && (
          <details className="alert-linked-incidents">
            <summary>Linked Incidents ({detail.incidents.length})</summary>
            {detail.incidents.length === 0 ? <p>No linked incidents.</p> : (
              <ul>{detail.incidents.map(incident => <li key={incident.incidentId}>{incidentOptionLabel(incident)}</li>)}</ul>
            )}
          </details>
        )}
      </section>
    </dialog>
  )
}

export default function AlertsPage() {
  const [selectedAlert, setSelectedAlert] = useState<Alert | null>(null)
  // Queue filters, pagination, and summary state
  const [searchTerm, setSearchTerm] = useState('')
  const [request, setRequest] = useState<{ page: number; filters: AlertFilters }>({
    page: 0,
    filters: { severity: '', status: '', ruleId: '', q: '', sort: 'newest', from: '', to: '' },
  })
  const [queue, setQueue] = useState<AlertQueue | null>(null)
  const [queueError, setQueueError] = useState('')
  const [overview, setOverview] = useState<AlertOverview | null>(null)
  const [overviewError, setOverviewError] = useState('')
  const [overviewRetry, setOverviewRetry] = useState(0)
  const [timeRange, setTimeRange] = useState<keyof typeof timeRanges | ''>('')

  // Load severity totals and available rule filters
  useEffect(() => {
    const controller = new AbortController()
    void requestAlerts<AlertOverview>('/summary', controller.signal).then(result => {
      if (!controller.signal.aborted) setOverview(result)
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) {
        setOverviewError(error instanceof Error ? error.message : 'Could not load alert totals.')
      }
    })
    return () => controller.abort()
  }, [overviewRetry])

  // Load the filtered queue and append additional pages
  useEffect(() => {
    const controller = new AbortController()
    const query = new URLSearchParams({ page: String(request.page), size: String(pageSize) })
    for (const [name, value] of Object.entries(request.filters)) {
      if (value.trim()) query.set(name, value.trim())
    }
    void requestAlerts<AlertQueue>(`?${query}`, controller.signal).then(result => {
      if (controller.signal.aborted) return
      setQueue(previous => {
        if (!previous || request.page === 0) return result
        const alerts = new Map(previous.content.map(alert => [alert.alertId, alert]))
        for (const alert of result.content) alerts.set(alert.alertId, alert)
        return { ...result, content: [...alerts.values()] }
      })
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) {
        setQueueError(error instanceof Error ? error.message : 'Could not load the alert list.')
      }
    })
    return () => controller.abort()
  }, [request])

  // Apply search and filters from page one
  const updateFilters = useCallback((filters: Partial<AlertFilters>) => {
    setQueue(null)
    setQueueError('')
    setRequest(current => ({ page: 0, filters: { ...current.filters, ...filters } }))
  }, [])

  const applySearch = useCallback((keyword: string) => updateFilters({ q: keyword }), [updateFilters])
  useDebouncedSearch(searchTerm, request.filters.q, applySearch)

  // Convert the selected range to API timestamps
  function changeTimeRange(range: keyof typeof timeRanges | '') {
    setTimeRange(range)
    if (!range) {
      updateFilters({ from: '', to: '' })
      return
    }
    const now = Date.now()
    updateFilters({
      from: new Date(now - timeRanges[range] * 60 * 60 * 1000).toISOString(),
      to: new Date(now).toISOString(),
    })
  }

  const { filters } = request
  const loading = queue?.page !== request.page && !queueError
  const hasMore = queue && (queue.page + 1) * queue.size < queue.totalElements

  return (
    <section className="alerts-page">
      <h2>Security Alerts</h2>

      <div className="alert-stats" aria-busy={!overview && !overviewError}>
        {cardSeverities.map(severity => (
          <div className={`stat-card ${severity.toLowerCase()}`} key={severity}>
            <h3>{severityLabels[severity]} Alerts</h3>
            <p>{overview ? overview.bySeverity[severity] ?? 0 : '—'}</p>
          </div>
        ))}
        <div className="stat-card total">
          <h3>Total Alerts</h3>
          <p>{overview?.totalAlerts ?? '—'}</p>
        </div>
      </div>
      {overviewError && (
        <div className="alert-feedback">
          <span role="alert">{overviewError}</span>
          <button type="button" className="alert-details-button" onClick={() => {
            setOverviewError('')
            setOverviewRetry(current => current + 1)
          }}>Retry totals</button>
        </div>
      )}

      <div className="alert-filters">
        <select aria-label="Filter by Severity" value={filters.severity}
          onChange={event => updateFilters({ severity: event.target.value })}>
          <option value="">Any Severity</option>
          {Object.entries(severityLabels).map(([severity, label]) => (
            <option key={severity} value={severity}>{label}</option>
          ))}
        </select>

        <select aria-label="Filter by Status" value={filters.status}
          onChange={event => updateFilters({ status: event.target.value })}>
          <option value="">Any Status</option>
          {Object.entries(statusLabels).map(([status, label]) => (
            <option key={status} value={status}>{label}</option>
          ))}
        </select>

        <select aria-label="Filter by rule" value={filters.ruleId}
          onChange={event => updateFilters({ ruleId: event.target.value })}>
          <option value="">All Rules</option>
          {overview?.ruleIds?.map(rule => <option key={rule} value={rule}>{rule}</option>)}
        </select>

        <input type="search" placeholder="Search alerts, rules, accounts..."
          aria-label="Search Alerts" maxLength={searchMaxLength} value={searchTerm}
          onChange={event => setSearchTerm(event.target.value)} />

        <select aria-label="Filter by Time" value={timeRange}
          onChange={event => changeTimeRange(event.target.value as typeof timeRange)}>
          <option value="">All Time</option>
          <option value="24h">Last 24 Hours</option>
          <option value="7d">Last 7 Days</option>
          <option value="30d">Last 30 Days</option>
        </select>

        <select aria-label="Sort Alerts" value={filters.sort}
          onChange={event => updateFilters({ sort: event.target.value })}>
          <option value="newest">Sort by Newest</option>
          <option value="oldest">Sort by Oldest</option>
          <option value="severity">Sort by Severity</option>
        </select>
      </div>

      <div className="alert-list">
        <h2>Alert List</h2>
        <div className="alert-table-scroll" role="region" aria-label="Alert list" tabIndex={0}>
          <table>
            <thead>
              <tr>
                <th scope="col">Alert ID</th>
                <th scope="col">Time</th>
                <th scope="col">Severity</th>
                <th scope="col">Status</th>
                <th scope="col">Rule</th>
                <th scope="col">Entity</th>
                <th scope="col" className="alert-reason-heading">Reason</th>
                <th scope="col">Details</th>
              </tr>
            </thead>
            <tbody>
              {queue?.content.map(alert => (
                <tr key={alert.alertId}>
                  <td>{alertLabel(alert.alertId)}</td>
                  <td><time dateTime={alert.createdAt}>{alertTime.format(new Date(alert.createdAt))}</time></td>
                  <td>{severityLabels[alert.severity]}</td>
                  <td>{statusLabels[alert.status]}</td>
                  <td>{alert.ruleId}</td>
                  <td>{alert.entityKey}</td>
                  <td>{alert.reason}</td>
                  <td>
                    <button type="button" className="alert-details-button"
                      onClick={() => setSelectedAlert(alert)}>Details</button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="alert-feedback">
          {loading && <p role="status">Loading alerts…</p>}
          {queueError && (
            <>
              <span role="alert">{queueError}</span>
              <button type="button" className="alert-details-button" onClick={() => {
                setQueueError('')
                setRequest(current => ({ ...current }))
              }}>Retry</button>
            </>
          )}
          {!loading && !queueError && queue?.content.length === 0 && <p>No matching alerts.</p>}
          {!loading && !queueError && hasMore && (
            <button type="button" className="alert-details-button" onClick={() => setRequest(current => ({
              ...current, page: queue.page + 1,
            }))}>Load more alerts</button>
          )}
        </div>
      </div>
      {selectedAlert !== null && (
        <AlertDetailsDialog
          key={selectedAlert.alertId}
          alert={selectedAlert}
          onClose={() => setSelectedAlert(null)}
          onStatusChanged={() => updateFilters({})}
        />
      )}
  </section>
  )
}
