import { useEffect, useRef, useState } from 'react'
import '../css/EventPage.css'

type EventRow = {
  eventId: number
  occurredAt: string | null
  sourceName: string
  eventType: string
  outcome: string | null
  accountKey: string | null
  host: string | null
  sourceIp: string | null
}

type EventPage = {
  content: EventRow[]
  page: number
  size: number
  totalElements: number
}

const eventTime = new Intl.DateTimeFormat(undefined, {
  dateStyle: 'short',
  timeStyle: 'medium',
})

async function loadEvents(page: number, signal: AbortSignal): Promise<EventPage> {
  const response = await fetch(`/api/v1/events?page=${page}&size=100`, { credentials: 'include', signal })
  if (response.status === 401) throw new Error('Sign in to view events.')
  if (response.status === 403) throw new Error('You do not have access to events.')
  if (response.status === 429) throw new Error('Too many requests. Wait a moment and try again.')
  if (!response.ok) throw new Error(`Could not load events (HTTP ${response.status}).`)
  return response.json()
}

export default function EventsPage() {
  const tableHeader = useRef<HTMLTableSectionElement>(null)
  const [page, setPage] = useState(0)
  const [result, setResult] = useState<EventPage | null>(null)
  const [error, setError] = useState('')
  const [retry, setRetry] = useState(0)

  useEffect(() => {
    const controller = new AbortController()

    void loadEvents(page, controller.signal).then(next => {
      if (controller.signal.aborted) return

      setResult(previous => {
        if (page === 0 || !previous) return next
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
  }, [page, retry])

  const loading = result?.page !== page && !error
  const hasMore = result && (result.page + 1) * result.size < result.totalElements

  return (
  <section className="event-panel">
    <div className="search-bound">
      <h2>Security Events</h2>          
      <div className="search-filter">
        <h2>Search</h2>
          <div>
            <input className="event-text-input" id="search" placeholder="Search account, hostname, IP..." />
          </div>
        <hr className="event-boarder"></hr>
        
        <div className="drop-menu-row">
          <h2>Time Range</h2>
          <select className="event-dropdown">
            <option value="1">All time</option>
            <option value="2">t2</option>
            <option value="3">t3</option>
            <option value="4">t4</option>
         </select>
         <h2>Source Category</h2>
         <select className="event-dropdown">
           <option value="1">all Sources</option>
           <option value="2">t2</option>
           <option value="3">t3</option>
            <option value="4">t4</option>
          </select>
         <h2>Outcome</h2>
         <select className="event-dropdown">
           <option value="1">all Outcomes</option>
            <option value="2">t2</option>
            <option value="3">t3</option>
            <option value="4">t4</option>
         </select>
         <h2>Event Type</h2>
          <select className="event-dropdown">
           <option value="1">all Types</option>
           <option value="2">t2</option>
            <option value="3">t3</option>
           <option value="4">t4</option>
         </select>
        </div>
        <button type="button" className="event-button">Filter</button>
      </div>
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

        <tbody role="rowgroup" tabIndex={0} onScroll={event => {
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
              <td>—</td>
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
                      setRetry(current => current + 1)
                    }}>Retry</button>
                  </>
                )}
                {!loading && !error && hasMore && (
                  <button type="button" onClick={() => setPage(result.page + 1)}>Load more events</button>
                )}
                {!loading && !error && result?.content.length === 0 && <span>No events found.</span>}
              </td>
            </tr>
          )}
        </tbody>
      </table>
      </div>
      </div>
    </section>
    )
}
