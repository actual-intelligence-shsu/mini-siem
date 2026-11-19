import { useState } from 'react'
import '../css/EventPage.css'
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
        sourceIP: 'sourceIP'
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

  return (
  <section className="event-panel">
    <div className="search-bound">
      <h2>Security Events</h2>          
      <div className="search-filter">
        <h2>Search</h2>
          <div>
            <input className="event-text-input"id="search" placeholder="Search account, hostname, IP...">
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
              <td>Details</td>
            </tr>
          ))}
        </tbody>
      </table>
      </div>
      </div>
    </section>
    )
}