import '../css/DashboardPage.css'
import { useEffect, useState } from 'react'

import {
  LineChart, Line, XAxis, YAxis,
  CartesianGrid, Tooltip, ResponsiveContainer
} from 'recharts'

// Dashboard API response
type DashboardSummary = {
  alertCount: number
  alertsBySeverity: Partial<Record<'CRITICAL' | 'HIGH' | 'MEDIUM', number>>
  incidentsByStatus: Partial<Record<'OPEN' | 'INVESTIGATING' | 'CONTAINED_MONITORED' | 'CLOSED', number>>
  trend: { start: string; alerts: number; events: number }[]
  recentHighAlerts: { alertId: number; ruleId: string; reason: string; severity: string }[]
}

const trendDate = new Intl.DateTimeFormat(undefined, {
  month: 'short',
  day: 'numeric',
  timeZone: 'UTC',
})

export default function DashboardPage() {
  const [summary, setSummary] = useState<DashboardSummary | null>(null)
  const [error, setError] = useState('')
  const [needsSignIn, setNeedsSignIn] = useState(false)

  // Load the seven-day dashboard summary
  useEffect(() => {
    const controller = new AbortController()

    async function loadDashboard() {
      try {
        const response = await fetch('/api/v1/dashboard?period=7d', {
          credentials: 'include',
          signal: controller.signal,
        })

        if (response.status === 401) {
          if (!controller.signal.aborted) setNeedsSignIn(true)
          return
        }
        if (response.status === 403) throw new Error('You do not have access to the Dashboard.')
        if (!response.ok) throw new Error(`Could not load the Dashboard (HTTP ${response.status}).`)

        const data: DashboardSummary = await response.json()
        if (!controller.signal.aborted) setSummary(data)
      } catch (error) {
        if (!controller.signal.aborted) {
          setError(error instanceof Error ? error.message : 'Could not load the Dashboard.')
        }
      }
    }

    void loadDashboard()
    return () => controller.abort()
  }, [])

  if (needsSignIn) {
    return <p role="alert">Sign in to load the Dashboard.</p>
  }
  if (error) return <p role="alert">{error}</p>
  if (!summary) return <p role="status">Loading</p>

  // Prepare alert, incident, and chart values for display
  const { alertsBySeverity, incidentsByStatus, recentHighAlerts, trend } = summary
  const inProgress = (incidentsByStatus.INVESTIGATING ?? 0) + (incidentsByStatus.CONTAINED_MONITORED ?? 0)

  return (
      <div className="dashboard-panels">
      <section className="alert-cards">
        <div className="alert-card critical-alert">
          <h2>Critical Alerts</h2>
          <p>{alertsBySeverity.CRITICAL ?? 0}</p>
        </div>
        <div className="alert-card high-alert">
          <h2>High Alerts</h2>
          <p>{alertsBySeverity.HIGH ?? 0}</p>
        </div>
        <div className="alert-card medium-alert">
          <h2>Medium Alerts</h2>
          <p>{alertsBySeverity.MEDIUM ?? 0}</p>
        </div>
        <div className="alert-card total-alerts">
          <h2>Total Alerts</h2>
          <p>{summary.alertCount}</p>
        </div>
      </section>

      <section className="incident-status">
        <h2>Incident Status</h2>

        <div className="incident-stats">
          <div className="incident-row">
            <p>{incidentsByStatus.OPEN ?? 0}</p>
            <span>Open</span>
          </div>

          <div className="incident-row">
            <p>{inProgress}</p>
            <span>In Progress</span>
          </div>

          <div className="incident-row">
            <p>{incidentsByStatus.CLOSED ?? 0}</p>
            <span>Closed</span>
          </div>
        </div>
      </section>

      <section className="trends-panel">
        <h2>Event &amp; Alert Trends (7 days)</h2>

        <div className="trends-inner">

          <div className="trends-legend">
            <span className="legend-alerts">Alerts</span>
            <span className="legend-events">Events</span>
          </div>

          <div className="trends-chart">
            <ResponsiveContainer width="100%" height="100%">
            <LineChart data={trend}>

                <CartesianGrid
                  stroke="#E0218A"
                  vertical={false}
                />

                  <XAxis
                    dataKey="start"
                    tickFormatter={start => trendDate.format(new Date(start))}
                    tick={{ fill: '#E0218A', fontFamily: "'Passion One', sans-serif" }}
                  />

                  <YAxis
                    allowDecimals={false}
                    tick={{ fill: '#E0218A', fontFamily: "'Passion One', sans-serif" }}
                  />

                <Tooltip
                    cursor={false}
                    labelFormatter={start => trendDate.format(new Date(String(start)))}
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
            {recentHighAlerts.map((alert) => (
              <tr key={alert.alertId}>
                <td>{alert.ruleId}</td>
                <td>{alert.reason}</td>
                <td>{alert.severity}</td>
             </tr>
            ))}
            {recentHighAlerts.length === 0 && (
              <tr><td colSpan={3}>No high-priority alerts in the last seven days.</td></tr>
            )}
          </tbody>
        </table>
      </section>
      </div>
  )
}
