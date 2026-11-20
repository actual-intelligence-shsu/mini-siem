import { Fragment, useCallback, useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { searchMaxLength, useDebouncedSearch } from '../hooks/useDebouncedSearch'
import '../css/EventPage.css'
import Tea from '../assets/Tea.svg'

// Event API response and filter option types
type EventSummary = {
  eventId: number
  batchId: number
  sourceId: number
  sourceName: string
  occurredAt: string | null
  timeQuality: string | null
  receivedAt: string | null
  category: string
  eventType: string
  outcome: string | null
  accountKey: string | null
  host: string | null
  sourceIp: string | null
  destinationIp: string | null
  destinationPort: number | null
  domain: string | null
  alertCount: number
}

type EventPage = {
  content: EventSummary[]
  page: number
  size: number
  totalElements: number
}

type EventDetail = {
  event: EventSummary
  baseDomain: string | null
  fingerprint: string | null
  rawJson: string | null
  contextAtImport: {
    revisionId: number
    status: string
    department: string
    privileged: boolean
    effectiveAt: string
  } | null
  alerts: {
    alertId: number
    ruleId: string
    severity: string
    status: string
    reason: string
  }[]
}

type EventFilterOptions = {
  categories: string[]
  outcomes: string[]
  eventTypes: string[]
}

const eventFilterFields = [
  { name: 'category', label: 'Source Category', options: 'categories', empty: 'All sources' },
  { name: 'outcome', label: 'Outcome', options: 'outcomes', empty: 'All outcomes' },
  { name: 'eventType', label: 'Event Type', options: 'eventTypes', empty: 'All types' },
] as const

const eventTime = new Intl.DateTimeFormat(undefined, {
  dateStyle: 'short',
  timeStyle: 'medium',
})

// Authenticated event API requests
async function requestEvents<T>(path: string, label: string, signal: AbortSignal): Promise<T> {
  const response = await fetch(`/api/v1/events${path}`, { credentials: 'include', signal })
  if (response.status === 401) throw new Error('Sign in to view events.')
  if (response.status === 403) throw new Error('You do not have access to events.')
  if (response.status === 429) throw new Error('Too many requests. Wait a moment and try again.')
  if (!response.ok) throw new Error(`Could not load ${label} (HTTP ${response.status}).`)
  return response.json()
}

// Convert form fields to API query parameters
function eventFilters(form: HTMLFormElement) {
  const fields = new FormData(form)
  const filters = new URLSearchParams()

  for (const { name } of eventFilterFields) {
    const value = String(fields.get(name) ?? '').trim()
    if (value) filters.set(name, value)
  }

  const days = Number(fields.get('days'))
  if (days > 0) {
    const end = Date.now()
    filters.set('from', new Date(end - days * 24 * 60 * 60 * 1000).toISOString())
    filters.set('to', new Date(end).toISOString())
  }
  return filters.toString()
}

export default function EventsPage() {
  const tableHeader = useRef<HTMLTableSectionElement>(null)
  const tableBody = useRef<HTMLTableSectionElement>(null)
  const [request, setRequest] = useState({ page: 0, filters: '', search: '' })
  const [searchTerm, setSearchTerm] = useState('')
  const [result, setResult] = useState<EventPage | null>(null)
  const [error, setError] = useState('')
  const [options, setOptions] = useState<EventFilterOptions | null>(null)
  const [optionsError, setOptionsError] = useState('')
  const [optionsRetry, setOptionsRetry] = useState(0)
  const [selectedEventId, setSelectedEventId] = useState<number | null>(null)
  const [eventDetail, setEventDetail] = useState<EventDetail | null>(null)
  const [detailError, setDetailError] = useState('')
  const [detailRetry, setDetailRetry] = useState(0)

  // Load available filter options
  useEffect(() => {
    const controller = new AbortController()
    void requestEvents<EventFilterOptions>('/filter-options', 'event filter options', controller.signal).then(next => {
      if (!controller.signal.aborted) setOptions(next)
    }).catch((failure: unknown) => {
      if (!controller.signal.aborted) {
        setOptionsError(failure instanceof Error ? failure.message : 'Could not load event filter options.')
      }
    })
    return () => controller.abort()
  }, [optionsRetry])

  // Load complete event details only when a row is opened
  useEffect(() => {
    if (selectedEventId === null) {
      setEventDetail(null)
      setDetailError('')
      return
    }

    const controller = new AbortController()
    setEventDetail(null)
    setDetailError('')

    void requestEvents<EventDetail>(`/${selectedEventId}`, 'event details', controller.signal).then(next => {
      if (!controller.signal.aborted) setEventDetail(next)
    }).catch((failure: unknown) => {
      if (!controller.signal.aborted) {
        setDetailError(failure instanceof Error ? failure.message : 'Could not load event details.')
      }
    })
    return () => controller.abort()
  }, [selectedEventId, detailRetry])

  // Load event rows and append additional pages
  useEffect(() => {
    const controller = new AbortController()
    const query = new URLSearchParams(request.filters)
    query.set('page', String(request.page))
    query.set('size', '100')
    if (request.search) query.set('q', request.search)

    void requestEvents<EventPage>(`?${query}`, 'events', controller.signal).then(next => {
      if (controller.signal.aborted) return

      setResult(previous => {
        if (request.page === 0 || !previous) return next
        const rows = new Map(previous.content.map(row => [row.eventId, row]))
        for (const row of next.content) rows.set(row.eventId, row)
        return { ...next, content: [...rows.values()] }
      })
    }).catch((failure: unknown) => {
      if (!controller.signal.aborted) {
        setError(failure instanceof Error ? failure.message : 'Could not load events.')
      }
    })
    return () => controller.abort()
  }, [request])

  // Apply search and filters from page one
  const applySearch = useCallback((search: string, filters?: string) => {
    setResult(null)
    setError('')
    setRequest(current => ({ page: 0, filters: filters ?? current.filters, search }))
    if (tableBody.current) tableBody.current.scrollTop = 0
  }, [])

  useDebouncedSearch(searchTerm, request.search, applySearch)

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    applySearch(searchTerm.trim(), eventFilters(event.currentTarget))
  }

  function applySelectedFilters(form: HTMLFormElement | null) {
    if (form) applySearch(searchTerm.trim(), eventFilters(form))
  }

  const loading = result?.page !== request.page && !error
  const hasMore = result && (result.page + 1) * result.size < result.totalElements
  const detailLoading = selectedEventId !== null && eventDetail === null && !detailError
  const detailRows: [string, string][] = eventDetail
    ? [
      ['Occurred at', eventDetail.event.occurredAt
        ? eventTime.format(new Date(eventDetail.event.occurredAt))
        : 'Unknown'],
      ['Received at', eventDetail.event.receivedAt
        ? eventTime.format(new Date(eventDetail.event.receivedAt))
        : 'Unknown'],
      ['Source', eventDetail.event.sourceName],
      ['Category', eventDetail.event.category],
      ['Event type', eventDetail.event.eventType],
      ['Outcome', eventDetail.event.outcome ?? 'Unknown'],
      ['Account', eventDetail.event.accountKey ?? '—'],
      ['Hostname', eventDetail.event.host ?? '—'],
      ['Source IP', eventDetail.event.sourceIp ?? '—'],
      ['Destination IP', eventDetail.event.destinationIp ?? '—'],
      ['Destination port', eventDetail.event.destinationPort?.toString() ?? '—'],
      ['Domain', eventDetail.event.domain ?? '—'],
      ['Base domain', eventDetail.baseDomain ?? '—'],
      ['Time quality', eventDetail.event.timeQuality ?? '—'],
      ['Linked alerts', String(eventDetail.event.alertCount)],
    ]
    : []

  return (
  <section className="event-panel">
    <div className="search-bound">
      <h2>Security Events</h2>          
      <form className="search-filter" onSubmit={applyFilters}>
        <h2 id="event-search-label">Search</h2>
          <div>
            <input className="event-text-input" name="q" type="search" maxLength={searchMaxLength}
              value={searchTerm} onChange={event => setSearchTerm(event.target.value)}
              aria-labelledby="event-search-label" placeholder="Search account, hostname, IP..." />
          </div>
        <hr className="event-boarder"></hr>
        
        <div className="drop-menu-row">
          <h2 id="event-time-range-label">Time Range</h2>
          <select className="event-dropdown" name="days" aria-labelledby="event-time-range-label"
            onChange={event => applySelectedFilters(event.currentTarget.form)}>
            <option value="">All time</option>
            <option value="1">Last 24 hours</option>
            <option value="7">Last 7 days</option>
            <option value="30">Last 30 days</option>
          </select>
          {eventFilterFields.map(field => (
            <Fragment key={field.name}>
              <h2 id={`event-filter-${field.name}`}>{field.label}</h2>
              <select className="event-dropdown" name={field.name}
                aria-labelledby={`event-filter-${field.name}`} disabled={!options}
                onChange={event => applySelectedFilters(event.currentTarget.form)}>
                <option value="">{field.empty}</option>
                {options?.[field.options].map(value => <option key={value} value={value}>{value.replaceAll('_', ' ')}</option>)}
              </select>
            </Fragment>
          ))}
          {optionsError && (
            <div className="event-filter-error">
              <p role="alert">{optionsError}</p>
              <button type="button" onClick={() => {
                setOptionsError('')
                setOptionsRetry(current => current + 1)
              }}>Retry filter options</button>
            </div>
          )}
        </div>
        <button type="submit" className="event-button">Filter</button>
      </form>
    </div>

    <div className="table-bound">
      <h2>Event Log</h2>
    <div className="event-table-container" role="region" aria-label="Event log">

      <table className="event-table" role="table">
        <thead ref={tableHeader} role="rowgroup">
          <tr role="row">
            <th scope="col">Time</th>
            <th scope="col">Source</th>
            <th scope="col">Event Type</th>
            <th scope="col">Outcome</th>
            <th scope="col">Account</th>
            <th scope="col">Hostname</th>
            <th scope="col">Source IP</th>
            <th scope="col">Details</th>
          </tr>
        </thead>

        <tbody ref={tableBody} role="rowgroup" tabIndex={0} onScroll={event => {
          const left = event.currentTarget.scrollLeft
          if (tableHeader.current && tableHeader.current.scrollLeft !== left) {
            tableHeader.current.scrollLeft = left
          }
        }}>
          {result?.content.map(event => (
            <tr role="row" key={event.eventId}>
              <td>{event.occurredAt
                ? <time dateTime={event.occurredAt}>{eventTime.format(new Date(event.occurredAt))}</time>
                : 'Unknown'}</td>
              <td>{event.sourceName}</td>
              <td>{event.eventType}</td>
              <td>{event.outcome ?? '—'}</td>
              <td>{event.accountKey ?? '—'}</td>
              <td>{event.host ?? '—'}</td>
              <td>{event.sourceIp ?? '—'}</td>
              <td>
                <button type="button" className="event-action-button"
                  aria-label={`Details for event ${event.eventId}`}
                  onClick={() => setSelectedEventId(event.eventId)}>
                  Details
                </button>
              </td>
            </tr>
          ))}
          {(loading || error || hasMore || result?.content.length === 0) && (
            <tr role="row" className="event-table-footer">
              <td colSpan={8}>
                {loading && <span role="status">Loading events…</span>}
                {error && (
                  <>
                    <span role="alert">{error}</span>
                    <button type="button" onClick={() => {
                      setError('')
                      setRequest(current => ({ ...current }))
                    }}>Retry</button>
                  </>
                )}
                {!loading && !error && hasMore && (
                  <button type="button" onClick={() => setRequest(current => ({
                    ...current, page: result.page + 1,
                  }))}>Load more events</button>
                )}
                {!loading && !error && result?.content.length === 0 && <span>No events found.</span>}
              </td>
            </tr>
          )}
        </tbody>
      </table>
      </div>

      {selectedEventId !== null && (
        <div className="event-modal-layer">
          <button
            type="button"
            className="event-modal-overlay"
            aria-label="Close event details"
            onClick={() => setSelectedEventId(null)}
          />

          <div
            className="event-modal"
            role="dialog"
            aria-modal="true"
            aria-labelledby="event-modal-title"
          >
            <div className="event-modal-header">
              <div className="left-header">
                <div className="top-left-header">
                  <h2 id="event-modal-title">Event Details</h2>
                  <h4>Event ID: {selectedEventId}</h4>
                </div>
                <h3 className="normalized-info-heading">Normalized Information</h3>
              </div>

              <div className="right-header">
                <img src={Tea} alt="" />
                <button
                  type="button"
                  aria-label="Close event details"
                  onClick={() => setSelectedEventId(null)}
                >
                  X
                </button>
              </div>
            </div>

            <div className="middle-section">
              {detailLoading && <p role="status">Loading event details…</p>}
              {detailError && (
                <p role="alert">
                  {detailError}{' '}
                  <button type="button" onClick={() => setDetailRetry(current => current + 1)}>
                    Retry
                  </button>
                </p>
              )}
              {eventDetail && (
                <>
                  <section className="normalized-info-section">
                    <table className="normalized-info-table">
                      <tbody>
                        {detailRows.map(([label, value]) => (
                          <tr key={label}>
                            <th scope="row">{label}</th>
                            <td>{value}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </section>

                  <section className="raw-event-section" aria-labelledby="raw-event-title">
                    <h3 id="raw-event-title" className="raw-event-heading">
                      Raw Event Details
                    </h3>
                    <pre className="raw-event-json">
                      {eventDetail.rawJson ?? 'No raw event data available.'}
                    </pre>
                  </section>
                </>
              )}
            </div>
          </div>
        </div>
      )}
      </div>
    </section>
    )
}
