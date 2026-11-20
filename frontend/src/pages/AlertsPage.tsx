import { useCallback, useEffect, useRef, useState } from 'react'
import { searchMaxLength, useDebouncedSearch } from '../hooks/useDebouncedSearch'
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
  const response = await fetch(`/api/v1/alerts${path}`, { credentials: 'include', signal })
  if (response.status === 401) throw new Error('Sign in to view alerts.')
  if (response.status === 403) throw new Error('You do not have access to alerts.')
  if (response.status === 429) throw new Error('Too many requests. Wait a moment and try again.')
  if (!response.ok) throw new Error(`Could not load alerts (HTTP ${response.status}).`)
  return response.json()
}

function AlertDetailsDialog({ alert, onClose }: {
  alert: Alert
  onClose: () => void
}) {
  const dialog = useRef<HTMLDialogElement>(null)

  useEffect(() => {
    if (dialog.current && !dialog.current.open) dialog.current.showModal()
  }, [])

  return (
    <dialog
      ref={dialog}
      className="alert-modal"
      aria-labelledby="alert-modal-title"
      onClose={onClose}
    >
      <header className="alert-modal-header">
        <div>
          <h2 id="alert-modal-title">Alert Details</h2>
          <p className="alert-modal-id">Alert ID: {alertLabel(alert.alertId)}</p>
        </div>
        <div className="alert-modal-header-right">
          <img src={Mojo}></img>
          <button type="button" className="alert-modal-close" aria-label="Close alert details"
            onClick={() => dialog.current?.close()}>×</button>
        </div>
      </header>

      <section className="alert-information" aria-labelledby="alert-information-heading">
        <h3 id="alert-information-heading">Alert Information</h3>
        <dl className="alert-information-list">
          <div><dt>Status</dt><dd>{statusLabels[alert.status]}</dd></div>
          <div><dt>Account</dt><dd>{alert.entityKey}</dd></div>
          <div><dt>Rule</dt><dd>{alert.ruleId}</dd></div>
          <div><dt>Severity</dt><dd>{severityLabels[alert.severity]}</dd></div>
          <div><dt>Detection Window</dt><dd>Not available from the alert list.</dd></div>
          <div><dt>Account Context</dt><dd>Not available from the alert list.</dd></div>
          <div><dt>Detected At</dt><dd>{alertTime.format(new Date(alert.createdAt))}</dd></div>
        </dl>
      </section>

      <section className="alert-supporting-events" aria-labelledby="alert-events-heading">
        <h3 id="alert-events-heading">Supporting Events</h3>
        <p className="alert-modal-empty">
          No supporting events.
        </p>
      </section>

      <section className="alert-actions" aria-labelledby="alert-actions-heading">
        <h3 id="alert-actions-heading">Alert Actions</h3>
        <div className="alert-action-grid">
          <div className="alert-action-card">
            <h4><span aria-hidden="true">↻</span> Change Status</h4>
            <p>Update the alert disposition</p>
            <button type="button" disabled>Change Status</button>
          </div>
          <div className="alert-action-card">
            <h4><span aria-hidden="true">＋</span> Link to Incident</h4>
            <p>Associate with an investigation</p>
            <button type="button" disabled>Link to Incident</button>
          </div>
        </div>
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
        />
      )}
  </section>
  )
}
