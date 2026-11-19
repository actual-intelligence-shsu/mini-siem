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
      amtLinkedAlerts: '0',
      lastUpdated: 'Last Updated',
      description: 'sample_description',
      createdBy: 'Analyst B',
      createdAt: '2001-01-01',
      summary: 'sample_summary',
    }))
  )

  const [linkedAlerts] = useState([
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
  ])

  const [selectedIncident, setSelectedIncident] =
    useState<(typeof incidents)[number] | null>(null)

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
              <th>Details</th>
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
                <td>{incident.amtLinkedAlerts}</td>
                <td>{incident.lastUpdated}</td>
                <td>
                  <button
                    className="incident-action-button"
                    onClick={() => setSelectedIncident(incident)}>
                    View Details
                  </button>
                </td>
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

      {/*!!!!!!!!!!!!!INCIDENT POPOUT!!!!!!!!!!!!!*/}

      {selectedIncident && (
        <div className="incident-modal-layer">

          <button
            type="button"
            className="incident-modal-overlay"
            aria-label="Close incident details"
            onClick={() => setSelectedIncident(null)}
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
                onClick={() => setSelectedIncident(null)}>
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
                    {linkedAlerts.map((alert) => (

                      <div className="linked-alert-card" key={alert.id}>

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


            {/*!!!!!!!!!!!!!INVESTIGATION NOTES!!!!!!!!!!!!!*/}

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
      )}


    </div>
  )
}