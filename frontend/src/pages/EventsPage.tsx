import { useState } from 'react'
import '../css/EventPage.css'
import Tea from '../assets/Tea.svg'

export default function EventsPage() {

  const [eventLogCounts] = useState({
    open: 0,
    investigating: 0,
    closed: 0
  })

  const [searchTerm, setSearchTerm] = useState('')

  const [outcomeFilter, setStatusFilter] = useState<
    'All' | 'Open' | 'Investigating' | 'Closed'
  >('All')

  const [eventLogs] = useState(
    Array.from({ length: 32 }, () => ({
      time: `00:00:00`,
      source: 'Source',
      eventType: 'Event Type',
      outcome: 'Outcome',
      account: 'Account',
      hostname: 'Hostname',
      sourceIP: 'sourceIP',
      description: 'sample_description',
      createdBy: 'Analyst B',
      createdAt: '2001-01-01',
      summary: 'sample_summary',
      id: 'EVT-12345',
    }))
  )

  const filteredeventLogs = eventLogs.filter((eventLog) => {
    const matchesoutcome =
      outcomeFilter === 'All' || eventLog.outcome === outcomeFilter

    const matchesSearch =
      [eventLog.time, eventLog.source, eventLog.account]
        .some((value) =>
          value.toLowerCase().includes(searchTerm.toLowerCase())
        )

    return matchesoutcome && matchesSearch
  })

  const [selectedEvent, setSelectedEvent] =
    useState<(typeof eventLogs)[number] | null>(null)

  return (
    <section className="event-panel">
      <div className="search-bound">
        <h2>Security Events</h2>
        <div className="search-filter">
          <h2>Search</h2>
          <div>
            <input className="event-text-input" id="search" placeholder="Search account, hostname, IP...">
            </input>
          </div>
          <hr className="event-boarder"></hr>

          <div className="drop-menu-row">
            <h2>Time Range</h2>
            <select className="event-dropdown">
              <option value="1">Last 24 hours</option>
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
        <div className="event-table-container">

          <table className="event-table">
            <thead>
              <tr>
                <th>Time</th>
                <th>Source</th>
                <th>Event Type</th>
                <th>Outcome</th>
                <th>Account</th>
                <th>Hostname</th>
                <th>Source IP</th>
                <th>Details</th>
              </tr>
            </thead>

            <tbody>
              {filteredeventLogs.map((eventLog) => (
                <tr key={eventLog.time}>
                  <td>{eventLog.time}</td>
                  <td>{eventLog.source}</td>
                  <td>{eventLog.eventType}</td>
                  <td>{eventLog.outcome}</td>
                  <td>{eventLog.account}</td>
                  <td>{eventLog.hostname}</td>
                  <td>{eventLog.sourceIP}</td>
                  <td>
                    <button type="button" className="event-action-button" onClick={() => setSelectedEvent(eventLog)}>
                      Details
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {/*!!!!!!!!!!!!!EVENT POPOUT!!!!!!!!!!!!!*/}

        {selectedEvent && (
          <div className="event-modal-layer">

            <button
              type="button"
              className="event-modal-overlay"
              aria-label="Close event details"
              onClick={() => setSelectedEvent(null)}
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
                    <h4 id="event-modal-title">Event ID: {selectedEvent.id}</h4>
                  </div>
                  <h3 className="normalized-info-heading">Normalized Information</h3>
                </div>

                <div className="right-header">
                  <img src={Tea} />
                  <button
                    type="button"
                    onClick={() => setSelectedEvent(null)}>
                    X
                  </button>
                </div>
              </div>



              <div className="middle-section">

                <section className="normalized-info-section">
                  <table className="normalized-info-table">
                    <tbody>
                      <tr>
                        <th scope="row">Occurred at</th>
                        <td>{selectedEvent.time}</td>
                      </tr>
                      <tr>
                        <th scope="row">Source</th>
                        <td>{selectedEvent.source}</td>
                      </tr>
                      <tr>
                        <th scope="row">Event type</th>
                        <td>{selectedEvent.eventType}</td>
                      </tr>
                      <tr>
                        <th scope="row">Outcome</th>
                        <td>{selectedEvent.outcome}</td>
                      </tr>
                      <tr>
                        <th scope="row">Account</th>
                        <td>{selectedEvent.account}</td>
                      </tr>
                      <tr>
                        <th scope="row">Hostname</th>
                        <td>{selectedEvent.hostname}</td>
                      </tr>
                      <tr>
                        <th scope="row">Source IP</th>
                        <td>{selectedEvent.sourceIP}</td>
                      </tr>
                    </tbody>
                  </table>
                </section>

                <section className="raw-event-section" aria-labelledby="raw-event-title">
                  <h3 id="raw-event-title" className="raw-event-heading">
                    Raw Event Details
                  </h3>
                  <pre className="raw-event-json">
                    {JSON.stringify({
                      event_type: selectedEvent.eventType,
                      username: selectedEvent.account,
                      source_ip: selectedEvent.sourceIP,
                      result: selectedEvent.outcome,
                    }, null, 2)}
                  </pre>
                </section>

              </div>

            </div>

          </div>


  )
}

      </div >
    </section >
  )
}