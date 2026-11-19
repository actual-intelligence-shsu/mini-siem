import { useState } from 'react'
import '../css/IncidentsPage.css'

export default function IncidentsPage() {

    const [incidentCounts] = useState({
      open: 0,
      investigating: 0,
      closed: 0
    })

    const [searchTerm, setSearchTerm] = useState('')

    const [statusFilter, setStatusFilter] = useState<
      'All' | 'Open' | 'Investigating' | 'Closed'
    >('All')

    const [incidents] = useState(
      Array.from({ length: 16 }, () => ({
        id: `INC-000`,
        title: 'Title',
        severity: 'Critical',
        status: 'Open',
        owner: 'Owner',
        linkedAlerts: 'Linked Alerts',
        lastUpdated: 'Last Updated'
      }))
    )

    const filteredIncidents = incidents.filter((incident) => {
      const matchesStatus =
        statusFilter === 'All' || incident.status === statusFilter

      const matchesSearch =
        [incident.id, incident.title, incident.owner]
          .some((value) =>
            value.toLowerCase().includes(searchTerm.toLowerCase())
          )

      return matchesStatus && matchesSearch
    })

  return (
    <div className="incidents-page">

      <h1>Incidents</h1>

      <div className="incidents-counters">

        <div className="incident-counter">
          <span className="incident-number">
            {incidentCounts.open}
          </span>
          <span className="incident-label">Open</span>
        </div>

        <div className="incident-counter">
          <span className="incident-number">
            {incidentCounts.investigating}
          </span>
          <span className="incident-label">Investigating</span>
        </div>

        <div className="incident-counter">
          <span className="incident-number">
            {incidentCounts.closed}
          </span>
          <span className="incident-label">Closed</span>
        </div>

      </div>

      {/*!!!!!!!!!!!!!SEARCH BAR!!!!!!!!!!!!!*/}

      <div className="incidents-search">
        <input
          type="text"
          placeholder="Search incident ID, title, owner..."
          aria-label="Search incidents"
          value={searchTerm}
          onChange={(e) => setSearchTerm(e.target.value)}
        />
      </div>

      {/*!!!!!!!!!!!!!STATUS FILTER!!!!!!!!!!!!!*/}

      <div className="incidents-status-filters" role="group" aria-label="Filter incidents by status">

        <span className="status-title">Status:</span>

        {(['All', 'Open', 'Investigating', 'Closed'] as const).map((status) => (
          <label className="status-option" key={status}>
            <input
              type="radio"
              name="incident-status"
              value={status}
              checked={statusFilter === status}
              onChange={() => setStatusFilter(status)}
            />
            <span>{status}</span>
          </label>
        ))}

      </div>

      {/*!!!!!!!!!!!!!INCIDENT TABLE!!!!!!!!!!!!!*/}

      <div className="incidents-table-container">

        <table className="incidents-table">
          <thead>
            <tr>
              <th>Incident ID</th>
              <th>Title</th>
              <th>Severity</th>
              <th>Status</th>
              <th>Owner</th>
              <th>Linked Alerts</th>
              <th>Last Updated</th>
              <th>Actions</th>
            </tr>
          </thead>

          <tbody>
            {filteredIncidents.map((incident) => (
              <tr key={incident.id}>
                <td>{incident.id}</td>
                <td>{incident.title}</td>
                <td>{incident.severity}</td>
                <td>{incident.status}</td>
                <td>{incident.owner}</td>
                <td>{incident.linkedAlerts}</td>
                <td>{incident.lastUpdated}</td>
                <td>Actions</td>
              </tr>
            ))}
          </tbody>
        </table>

        {filteredIncidents.length === 0 && (
          <p className="incidents-empty">
            No incidents found.
          </p>
        )}

      </div>


    </div>
  )
}