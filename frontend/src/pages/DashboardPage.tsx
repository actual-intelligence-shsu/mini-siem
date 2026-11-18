import '../css/DashboardPage.css'
import { useState } from 'react'
import {
  LineChart, Line, XAxis, YAxis,
  CartesianGrid, Tooltip, ResponsiveContainer
} from 'recharts'

const trendData = [
    { day: 'Mon', alerts: 0, events: 180 },
    { day: 'Tue', alerts: 15, events: 160 },
    { day: 'Wed', alerts: 30, events: 110 },
    { day: 'Thu', alerts: 15, events: 50 },
    { day: 'Fri', alerts: 15, events: 165 },
    { day: 'Sat', alerts: 30, events: 100 },
    { day: 'Sun', alerts: 15, events: 165 }
  ]

  const recentAlerts = [
    {
      id: 1,
      rule: 'DET-00',
      description: 'Description',
      severity: 'Severity'
    },
    {
      id: 2,
      rule: 'DET-00',
      description: 'Description',
      severity: 'Severity'
    },
    {
      id: 3,
      rule: 'DET-00',
      description: 'Description',
      severity: 'Severity'
    },
    {
      id: 4,
      rule: 'DET-00',
      description: 'Description',
      severity: 'Severity'
    },
    {
      id: 5,
      rule: 'DET-00',
      description: 'Description',
      severity: 'Severity'
    }
  ]

export default function DashboardPage() {

  const [incidentCounts, setIncidentCounts] = useState({
    open: 0,
    inProgress: 0,
    closed: 0
  })

  const [alertCounts, setAlertCounts] = useState({  //alert count variables
    critical: 0,
    high: 0,
    medium: 0,
    total: 0
  })

  return (
      <div className="dashboard-panels">
      <section className="alert-cards">
        <div className="alert-card critical-alert">
          <h2>Critical Alerts</h2>
          <p>{alertCounts.critical}</p>
        </div>
        <div className="alert-card high-alert">
          <h2>High Alerts</h2>
          <p>{alertCounts.high}</p>
        </div>
        <div className="alert-card medium-alert">
          <h2>Medium Alerts</h2>
          <p>{alertCounts.medium}</p>
        </div>
        <div className="alert-card total-alerts">
          <h2>Total Alerts</h2>
          <p>{alertCounts.total}</p>
        </div>
      </section>

      <section className="incident-status">
        <h2>Incident Status</h2>

        <div className="incident-stats">
          <div className="incident-row">
            <p>{incidentCounts.open}</p>
            <span>Open</span>
          </div>

          <div className="incident-row">
            <p>{incidentCounts.inProgress}</p>
            <span>In Progress</span>
          </div>

          <div className="incident-row">
            <p>{incidentCounts.closed}</p>
            <span>Closed</span>
          </div>
        </div>
      </section>

      <section className="trends-panel">
        <h2>Event &amp; Alert Trends</h2>

        <div className="trends-inner">

          <div className="trends-legend">
            <span className="legend-alerts">Alerts</span>
            <span className="legend-events">Events</span>
          </div>

          <div className="trends-chart">
            <ResponsiveContainer width="100%" height="100%">
            <LineChart data={trendData}>

                <CartesianGrid
                  stroke="#E0218A"
                  vertical={false}
                />

                  <XAxis
                    dataKey="day"
                    tick={{ fill: '#E0218A', fontFamily: "'Passion One', sans-serif" }}
                  />

                  <YAxis
                    domain={[0, 400]}
                    tick={{ fill: '#E0218A', fontFamily: "'Passion One', sans-serif" }}
                  />

                <Tooltip
                    cursor={false}
                    contentStyle={{
                      backgroundColor: '#FFECF6',
                      border: '2px solid #E0218A',
                      borderRadius: '10px',
                      fontFamily: "'Passion One', sans-serif",
                    }}
                    labelStyle={{
                      color: '#E0218A'
                    }}
                />

                <Line
                  type="linear"
                  dataKey="alerts"
                  name="Alerts"
                  stroke="#67CEF6"
                  strokeWidth={2}
                  dot={{ r: 5 }}
                />

                <Line
                  type="linear"
                  dataKey="events"
                  name="Events"
                  stroke="#F2CA00"
                  strokeWidth={2}
                  dot={{ r: 5 }}
                />

              </LineChart>
            </ResponsiveContainer>
          </div>

        </div>
      </section>

      <section className="recent-alerts">
        <h2>Recent High-Priority Alerts</h2>

        <table>
          <thead>
            <tr>
              <th>Rule</th>
              <th>Description</th>
              <th>Severity</th>
            </tr>
          </thead>

          <tbody>
            {recentAlerts.map((alert) => (
              <tr key={alert.id}>
                <td>{alert.rule}</td>
                <td>{alert.description}</td>
                <td>{alert.severity}</td>
             </tr>
            ))}
          </tbody>
        </table>
      </section>
      </div>
  )
}