import { useState } from 'react'
import '../css/AlertsPage.css'
const alerts = [
  {
    id: 'ALT-001',
    time: '2026-11-18 10:30',
    severity: 'Critical',
    status: 'Open',
    rule: 'DET-01',
    entity: '192.168.1.10',
    reason: 'Multiple failed login attempts'
  }
  ,
  {
    id: 'ALT-002',
    time: '2026-11-18 11:15',
    severity: 'High',
    status: 'Investigating',
    rule: 'DET-02',
    entity: '192.168.1.25',
    reason: 'Unusual network activity'
  }
]
export default function AlertsPage() {
  const [selectedAlertId, setSelectedAlertId] = useState<string | null>(null)
  
  return (
    <section className="alerts-page">
      <h2>Security Alerts</h2>

      <div className="alert-stats">
        <div className="stat-card critical">
          <h3>Critical Alerts</h3>
          <p>0</p>
        </div>

        <div className="stat-card high">
          <h3>High Alerts</h3>
          <p>0</p>
        </div>

       <div className="stat-card medium">
         <h3>Medium Alerts</h3>
          <p>0</p>
        </div>

       <div className="stat-card total">
          <h3>Total Alerts</h3>
          <p>0</p>
       </div>
    </div>  

    <div className="alert-filters">
      <select aria-label="Filter by Severity" defaultValue="all">
        <option value="all">Any Severity</option>
        <option value="critical">Critical</option>
        <option value="high">High</option>
        <option value="medium">Medium</option>
      </select>

      <select aria-label="Filter by Status" defaultValue="all">
        <option value="all">Any Status</option>
        <option value="open">Open</option>
        <option value="investigating">Investigating</option>
        <option value="dismissed">Dismissed</option>
      </select>

      <select aria-label="Filter by rule" defaultValue="all">
        <option value="all">All Rules</option>
        <option value="DET-01">DET-01</option>
        <option value="DET-02">DET-02</option>
        <option value="DET-03">DET-03</option>
      </select>

      <input
        type="search"
        placeholder="Search alerts, Rules, Accounts..."
        aria-label="Search Alerts" />

      <select aria-label="Filter by Time" defaultValue="all">
        <option value="all">All Time</option>
        <option value="24h">Last 24 Hours</option>
        <option value="7d">Last 7 Days</option>
        <option value="30d">Last 30 Days</option>
      </select>

      <select aria-label="Sort Alerts" defaultValue="newest">
        <option value="newest">Sort by Newest</option>
        <option value="oldest">Sort by Oldest</option>
        <option value="severity">Sort by Severity</option>
      </select>
    </div>

    <div className="alert-list">
      <h2>Alert List</h2>
     <table>
        <thead>
          <tr>
            <th>Alert ID</th>
            <th>Time</th>
            <th>Severity</th>
            <th>Status</th>
            <th>Rule</th>
            <th>Entity</th>
            <th>Reason</th>
            <th>Details</th>
          </tr>
        </thead>
        <tbody>
          {alerts.map((alert) => (
            <tr key={alert.id}>
              <td>{alert.id}</td>
              <td>{alert.time}</td>
              <td>{alert.severity}</td>
              <td>{alert.status}</td>
              <td>{alert.rule}</td>
              <td>{alert.entity}</td>
              <td>{alert.reason}</td>
              <td>
                <button type="button" className="alert-details-button"
                onClick={() => setSelectedAlertId(alert.id)}>
                  Details</button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
      {selectedAlertId !== null && (
      <div className="alert-modal-overlay">
        <div className="alert-modal">
          <h2>Alert Details</h2>
          <p>Selected Alert: {selectedAlertId}</p>

          <button
            type="button"
            onClick={() => setSelectedAlertId(null)} >
            Close
          </button>
        </div>
      </div>
    )}
  </section>
  )
}