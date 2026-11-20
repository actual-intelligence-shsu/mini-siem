import '../css/ReportsPage.css'
import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import DatePicker from 'react-datepicker'
import 'react-datepicker/dist/react-datepicker.css'
import dateIcon from '../assets/date.svg'
import exportIcon from '../assets/exportIcon.svg'
import CoinsIcon from '../assets/CoinsIcon.svg'
import ShieldIcon from '../assets/ShieldIcon.svg'
import BellIcon from '../assets/BellIcon.svg'
import AbCIcon from '../assets/AlertsbyCategoryIcon.svg'
import decoration from '../assets/Hearts.png'
import { PieChart, Pie, Cell, ResponsiveContainer } from 'recharts'
import AlertsText from '../assets/AlertsText.svg'
import PieIcon from '../assets/PieIcon.svg'
import { LineChart, Line, XAxis, YAxis, CartesianGrid, Tooltip, Legend } from 'recharts'
import GraphIcon from '../assets/GraphIcon.svg'

const severities = [
  { key: 'CRITICAL', name: 'Critical', color: '#E0218A' },
  { key: 'HIGH', name: 'High', color: '#F7B8DC' },
  { key: 'MEDIUM', name: 'Medium', color: '#7DD3EA' },
  { key: 'LOW', name: 'Low', color: '#FFE48B' },
] as const

// Reporting API response and request state
type ReportSummary = {
  eventCount: number
  alertCount: number
  incidentCount: number
  alertsBySeverity: Partial<Record<typeof severities[number]['key'], number>>
  eventsByCategory: Record<string, number>
  alertsByCategory: Record<string, number>
  incidentsByCategory: Record<string, number>
  trend: { start: string; events: number; alerts: number; incidents: number }[]
}

type ReportResult = { query: string; summary: ReportSummary; error?: never }
  | { query: string; error: string; summary?: never }

// Date ranges and chart formatting
const dayMs = 24 * 60 * 60 * 1000
const dayLabel = new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric', timeZone: 'UTC' })
const hourLabel = new Intl.DateTimeFormat(undefined, {
  month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit', timeZone: 'UTC',
})
const compactCount = new Intl.NumberFormat(undefined, { notation: 'compact' })

function dateKey(date: Date) {
  return [
    String(date.getFullYear()).padStart(4, '0'),
    String(date.getMonth() + 1).padStart(2, '0'),
    String(date.getDate()).padStart(2, '0'),
  ].join('-')
}

function readDate(value: string | null) {
  if (!value || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return null
  const date = new Date(`${value}T00:00:00`)
  return Number.isNaN(date.getTime()) || dateKey(date) !== value ? null : date
}

function defaultDates() {
  const today = new Date()
  return {
    from: new Date(today.getTime() - 6 * dayMs).toISOString().slice(0, 10),
    to: today.toISOString().slice(0, 10),
  }
}

function reportQuery(start: Date, end: Date) {
  const from = new Date(`${dateKey(start)}T00:00:00Z`)
  const to = new Date(`${dateKey(end)}T00:00:00Z`)
  to.setUTCDate(to.getUTCDate() + 1)
  const length = to.getTime() - from.getTime()
  if (length <= 0 || length > 366 * dayMs) return null
  return new URLSearchParams({ from: from.toISOString(), to: to.toISOString() }).toString()
}

// Shared API request and error handling
async function requestReport(path: string, action: string, signal?: AbortSignal) {
  const response = await fetch(`/api/v1/reports/${path}`, { credentials: 'include', signal })
  if (response.status === 401) throw new Error(`Sign in to ${action} the report.`)
  if (response.status === 403) throw new Error('You do not have access to reports.')
  if (response.status === 429) throw new Error('Too many requests. Wait a moment and try again.')
  if (!response.ok) throw new Error(`Could not ${action} report (HTTP ${response.status}).`)
  return response
}

// Category labels and table rows
function categoryLabel(category: string) {
  if (['IAM', 'MFA', 'DNS'].includes(category)) return category
  return category.toLowerCase().replaceAll('_', ' ').replace(/\b\w/g, letter => letter.toUpperCase())
}

function categoryRows(report: ReportSummary) {
  const breakdowns = [report.eventsByCategory, report.alertsByCategory, report.incidentsByCategory]
  const categories = new Set(breakdowns.flatMap(counts => Object.keys(counts)))
  return [...categories].sort().map(category => ({
    category,
    events: report.eventsByCategory[category] ?? 0,
    alerts: report.alertsByCategory[category] ?? 0,
    incidents: report.incidentsByCategory[category] ?? 0,
  }))
}

export default function ReportsPage() {
  // URL date filters and request state
  const [searchParams, setSearchParams] = useSearchParams()
  const [defaults] = useState(defaultDates)
  const [result, setResult] = useState<ReportResult | null>(null)
  const [retry, setRetry] = useState(0)
  const [exporting, setExporting] = useState(false)
  const [exportError, setExportError] = useState('')

  // Selected range and derived chart data
  const startDate = readDate(searchParams.get('from') ?? defaults.from)
  const endDate = readDate(searchParams.get('to') ?? defaults.to)
  const query = startDate && endDate ? reportQuery(startDate, endDate) : null
  const current = result?.query === query ? result : null
  const report = current?.summary
  const loadError = current?.error
  const loading = query !== null && current === null
  const trend = report?.trend ?? []
  const hourly = trend.length > 1 && Date.parse(trend[1].start) - Date.parse(trend[0].start) < dayMs
  const trendLabel = hourly ? hourLabel : dayLabel
  const categoryCounts = report ? categoryRows(report) : []
  const severityData = severities.map(item => ({ ...item, value: report?.alertsBySeverity[item.key] ?? 0 }))
  const totalSeverity = report?.alertCount ?? 0

  // Reload the report when the range changes or the user retries
  useEffect(() => {
    if (!query) return
    const controller = new AbortController()

    async function loadReport(query: string) {
      try {
        const response = await requestReport(`summary?${query}`, 'load', controller.signal)
        const summary: ReportSummary = await response.json()
        if (!summary.alertsByCategory || !summary.incidentsByCategory) {
          throw new Error('Restart Spring Boot to load the updated reporting API.')
        }
        if (!controller.signal.aborted) setResult({ query, summary })
      } catch (error) {
        if (!controller.signal.aborted) {
          setResult({ query, error: error instanceof Error ? error.message : 'Could not load report.' })
        }
      }
    }

    void loadReport(query)
    return () => controller.abort()
  }, [query, retry])

  // Keep date selections in the URL
  function selectDate(bound: 'from' | 'to', date: Date | null) {
    setExportError('')
    const next = new URLSearchParams(searchParams)
    if (!next.has('from')) next.set('from', defaults.from)
    if (!next.has('to')) next.set('to', defaults.to)
    const value = date ? dateKey(date) : ''
    if (next.get(bound) === value) return
    next.set(bound, value)
    setResult(null)
    setSearchParams(next, { replace: true })
  }

  // Download a summary CSV for the selected range
  async function exportCsv() {
    if (!query || !report || exporting) return
    setExportError('')
    setExporting(true)

    try {
      const response = await requestReport(`export?type=summary&${query}`, 'export')
      const url = URL.createObjectURL(await response.blob())
      const link = document.createElement('a')
      link.href = url
      link.download = 'mini-siem-summary.csv'
      document.body.append(link)
      link.click()
      link.remove()
      window.setTimeout(() => URL.revokeObjectURL(url), 30_000)
    } catch (error) {
      setExportError(error instanceof Error ? error.message : 'Could not export report.')
    } finally {
      setExporting(false)
    }
  }

  return (

    <div className="reports-page">
      <div className="reports-top">

        <div className="reports-heading">
          <h1>Reports</h1>
          <h2>Keeping Up With<br />ㅤㅤㅤㅤㅤㅤㅤthe Ken-cidents!</h2>
        </div>

        <div className="date-range">

          <div className="date-range-label" title="Calendar dates are in UTC">
            <img src={dateIcon} alt="" className="date-range-icon" />
            <span>Date Range:</span>
          </div>

          <div className="date-range-dates">
            <DatePicker
              selected={startDate}
              onChange={(date: Date | null) => selectDate('from', date)}
              ariaLabelledBy="report-start-date-label"
              dateFormat="MMM d, yyyy"
              strictParsing
              maxDate={endDate ?? undefined}
            />
            <span id="report-start-date-label" hidden>Report start date in UTC</span>

            <span>–</span>

            <DatePicker
              selected={endDate}
              onChange={(date: Date | null) => selectDate('to', date)}
              ariaLabelledBy="report-end-date-label"
              dateFormat="MMM d, yyyy"
              strictParsing
              minDate={startDate ?? undefined}
            />
            <span id="report-end-date-label" hidden>Report end date in UTC</span>
          </div>

        </div>

        {/* Export the loaded date range as CSV */}
        <button type="button" className="export-csv-button" onClick={() => void exportCsv()} disabled={!report || exporting}>
          <img src={exportIcon} alt="" className="date-range-icon" />
          <span>{exporting ? 'Exporting…' : 'Export as CSV'}</span>
        </button>
      </div>

      {/* Loading, validation, and request feedback */}
      {loading && <p className="report-feedback" role="status">Loading report…</p>}
      {!query && (
        <p className="report-feedback" role="status">
          {startDate && endDate ? 'Choose a date range of 1 to 366 days.' : 'Select a start and end date.'}
        </p>
      )}
      {loadError && (
        <div className="report-feedback">
          <span role="alert">{loadError}</span>
          <button type="button" onClick={() => {
            setResult(null)
            setRetry(current => current + 1)
          }}>Retry</button>
        </div>
      )}
      {exportError && <p className="report-feedback" role="alert">{exportError}</p>}

      <div className="reports-body" aria-busy={loading}>
        <div className="report-totals">

          <div className="report-total-card">
            <div className="report-total-heading">
              <img src={CoinsIcon}/>
              <span>Total Events</span>
            </div>
            <div className="report-total-count">{report?.eventCount ?? '—'}</div>
          </div>

          <div className="report-total-card">
            <div className="report-total-heading">
              <img src={ShieldIcon} />
              <span>Total Alerts</span>
            </div>
            <div className="report-total-count">{report?.alertCount ?? '—'}</div>
          </div>

          <div className="report-total-card">
            <div className="report-total-heading">
              <img src={BellIcon} />
              <span>Total Incidents</span>
            </div>
            <div className="report-total-count">{report?.incidentCount ?? '—'}</div>
          </div>
        </div>



        <div className="reports-category-column">
          <div className="report-category-card">

            <div className="report-category-heading">
              <img src={AbCIcon} className="AbCIconStyle" />
              <h3>Activity by Category</h3>
            </div>

            <div className="report-category-table-frame">
              <table className="report-category-table">
                {categoryCounts.length > 0 && (
                  <caption>Alerts and incidents can count in more than one evidence category.</caption>
                )}
                <thead>
                  <tr>
                    <th>Category</th>
                    <th>Events</th>
                    <th>Alerts</th>
                    <th>Incidents</th>
                  </tr>
                </thead>

                <tbody>
                  {/* Render category counts from the report summary */}
                  {categoryCounts.map((item) => (
                    <tr key={item.category}>
                      <td>{categoryLabel(item.category)}</td>
                      <td>{item.events}</td>
                      <td>{item.alerts}</td>
                      <td>{item.incidents}</td>
                    </tr>
                  ))}
                  {report && categoryCounts.length === 0 && (
                    <tr><td colSpan={4}>No activity in this date range.</td></tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>

          <div className="reports-decoration">
            <img src={decoration}/>
          </div>
        </div>



        <div className="reports-right-column">
          <div className="report-severity-card">

            <div className="report-severity-heading">
              <img src={PieIcon} alt="" />
              <h3>Alerts by Severity</h3>
            </div>

            <div className="report-severity-content">

              <div className="severity-donut">
                {totalSeverity > 0 && (
                  <ResponsiveContainer width="100%" height="100%">
                    <PieChart>
                      <Pie
                        data={severityData}
                        dataKey="value"
                        cx="50%"
                        cy="50%"
                        innerRadius={80}
                        outerRadius={125}
                        startAngle={0}
                        endAngle={-360}
                        stroke="none"
                      >
                        {severityData.map((item) => (
                          <Cell
                            key={item.name}
                            fill={item.color}
                          />
                        ))}
                      </Pie>
                    </PieChart>
                  </ResponsiveContainer>
                )}

                <div className="severity-donut-label">
                  {/* Show the empty state after a report with zero alerts loads */}
                  {report && totalSeverity === 0 ? <span>No alerts</span> : <img src={AlertsText} alt="" />}
                </div>
              </div>

              <div className="severity-legend">
                {severityData.map((item) => (
                  <div className="severity-legend-row" key={item.name}>

                    <span
                      className="severity-dot"
                      style={{ backgroundColor: item.color }}
                    />

                    <div className="severity-oval">
                      <span>{item.name}</span>
                      <span>
                        {report
                          ? `${totalSeverity > 0 ? Math.round(item.value / totalSeverity * 100) : 0}% (${item.value})`
                          : '—'}
                      </span>
                    </div>

                  </div>
                ))}
              </div>

            </div>
          </div>


          <div className="report-activity-card">

            <div className="report-activity-heading">
              <img src={GraphIcon} className="AbCIconStyle" />
              <h3>Security Activity Trend</h3>
            </div>

            <div className="report-activity-chart">
              <ResponsiveContainer width="100%" height="100%">
                <LineChart
                  data={trend}
                  margin={{ top: 5, right: 20, left: 0, bottom: 0 }}
                >
                  <CartesianGrid
                    vertical={false}
                    stroke="#E85A9C"
                  />

                  <XAxis
                    dataKey="start"
                    minTickGap={20}
                    tickFormatter={(value: string) => trendLabel.format(new Date(value))}
                    tickLine={false}
                    tick={{ fill: '#000000', fontSize: 18 }}
                  />

                  <YAxis
                    allowDecimals={false}
                    domain={[0, (max: number) => Math.max(1, max)]}
                    tickFormatter={(value: number) => compactCount.format(value)}
                    tickLine={false}
                    tick={{ fill: '#000000', fontSize: 20 }}
                    width={45}
                  />


                  <Legend
                    verticalAlign="top"
                    align="right"
                    iconType="circle"
                    iconSize={20}
                    height={45}
                    itemSorter={(item) =>
                      ['Events', 'Incidents', 'Alerts'].indexOf(String(item.value))
                    }
                  />

                  <Tooltip
                    cursor={false}
                    labelFormatter={value => value ? `${trendLabel.format(new Date(String(value)))} UTC` : ''}
                    contentStyle={{
                      backgroundColor: '#FFECF6',
                      border: '2px solid #E0218A',
                      borderRadius: '10px',
                      fontFamily: "'Passion One', sans-serif",
                    }}
                    itemSorter={(item) => -Number(item.value)}
                    labelStyle={{
                      color: '#E0218A'
                    }}
                  />

                  <Line
                    type="linear"
                    dataKey="events"
                    name="Events"
                    stroke="#E0218A"
                    strokeWidth={2.5}
                    dot={{ r: 3 }}
                  />

                  <Line
                    type="linear"
                    dataKey="incidents"
                    name="Incidents"
                    stroke="#00AEEF"
                    strokeWidth={2.5}
                    dot={{ r: 3 }}
                  />

                  <Line
                    type="linear"
                    dataKey="alerts"
                    name="Alerts"
                    stroke="#F2CA00"
                    strokeWidth={2.5}
                    dot={{ r: 3 }}
                  />

                </LineChart>
              </ResponsiveContainer>
            </div>

          </div>

        </div>


      </div>
    </div>
  )

}
