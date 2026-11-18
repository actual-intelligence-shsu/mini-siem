import '../css/ReportsPage.css'
import { useState, useRef } from 'react'
import DatePicker from 'react-datepicker'
import 'react-datepicker/dist/react-datepicker.css'
import dateIcon from '../assets/date.svg'
import exportIcon from '../assets/exportIcon.svg'
import CoinsIcon from '../assets/CoinsIcon.svg'
import ShieldIcon from '../assets/ShieldIcon.svg'
import BellIcon from '../assets/BellIcon.svg'
import AbCIcon from '../assets/AlertsbyCategoryIcon.svg'
import decoration from '../assets/HeartsStars.svg'
import { PieChart, Pie, Cell, ResponsiveContainer } from 'recharts'
import AlertsText from '../assets/AlertsText.svg'
import PieIcon from '../assets/PieIcon.svg'
import { LineChart, Line, XAxis, YAxis, CartesianGrid, Tooltip, Legend } from 'recharts'
import GraphIcon from '../assets/GraphIcon.svg'

export default function ReportsPage() {

  const [activityData] = useState([
    { day: 'Mon', events: 30000, incidents: 1000, alerts: 11000 },
    { day: 'Tue', events: 35000, incidents: 3000, alerts: 18000 },
    { day: 'Wed', events: 25000, incidents: 0, alerts: 8000 },
    { day: 'Thu', events: 43000, incidents: 5000, alerts: 25000 },
    { day: 'Fri', events: 43000, incidents: 6000, alerts: 19000 },
    { day: 'Sat', events: 18000, incidents: 1000, alerts: 9000 },
    { day: 'Sun', events: 35000, incidents: 4000, alerts: 18000 }
  ])

  const [severityCounts] = useState({
    critical: 138,
    high: 310,
    medium: 758,
    low: 517
  })

  const severityData = [
    { name: 'Critical', value: severityCounts.critical, color: '#E0218A' },
    { name: 'High', value: severityCounts.high, color: '#F7B8DC' },
    { name: 'Medium', value: severityCounts.medium, color: '#7DD3EA' },
    { name: 'Low', value: severityCounts.low, color: '#FFE48B' }
  ]

  const totalSeverity = severityData.reduce(
    (total, item) => total + item.value, 0
  )

  const [totalCounts] = useState({
    events: 0,
    alerts: 0,
    incidents: 0
  })

  const [startDate, setStartDate] = useState<Date | null>(
    new Date(2026, 10, 15)
  )

  const [endDate, setEndDate] = useState<Date | null>(
    new Date(2026, 10, 16)
  )

  const startPickerRef = useRef<DatePicker>(null)

  const [categoryCounts] = useState([
    { category: 'Authentication', events: 0, alerts: 0, incidents: 0 },
    { category: 'Network Activity', events: 0, alerts: 0, incidents: 0 },
    { category: 'Malware', events: 0, alerts: 0, incidents: 0 },
    { category: 'Data Access', events: 0, alerts: 0, incidents: 0 },
    { category: 'Policy Violation', events: 0, alerts: 0, incidents: 0 },
    { category: 'Other', events: 0, alerts: 0, incidents: 0 }
  ])

  return (

    <div className="reports-page">
      <div className="reports-top">

        <div className="reports-heading">
          <h1>Reports</h1>
          <h2>Keeping Up With<br />ㅤㅤㅤㅤㅤㅤㅤthe Ken-cidents!</h2>
        </div>

        <div className="date-range">

          <div className="date-range-label">
            <img src={dateIcon} alt="" className="date-range-icon" />
            <span>Date Range:</span>
          </div>

          <div className="date-range-dates">
            <DatePicker
              ref={startPickerRef}
              selected={startDate}
              onChange={(date) => setStartDate(date)}
              dateFormat="MMM d, yyyy"
              maxDate={endDate ?? undefined}
            />

            <span>–</span>

            <DatePicker
              selected={endDate}
              onChange={(date) => setEndDate(date)}
              dateFormat="MMM d, yyyy"
              minDate={startDate ?? undefined}
            />
          </div>

        </div>

        <button type="button" className="export-csv-button">
          <img src={exportIcon} alt="" className="date-range-icon" />
          <span>Export as CSV</span>
        </button>
      </div>

      <div className="reports-body">
        <div className="report-totals">

          <div className="report-total-card">
            <div className="report-total-heading">
              <img src={CoinsIcon}/>
              <span>Total Events</span>
            </div>
            <div className="report-total-count">{totalCounts.events}</div>
          </div>

          <div className="report-total-card">
            <div className="report-total-heading">
              <img src={ShieldIcon} />
              <span>Total Alerts</span>
            </div>
            <div className="report-total-count">{totalCounts.alerts}</div>
          </div>

          <div className="report-total-card">
            <div className="report-total-heading">
              <img src={BellIcon} />
              <span>Total Incidents</span>
            </div>
            <div className="report-total-count">{totalCounts.incidents}</div>
          </div>
        </div>



        <div className="reports-category-column">
          <div className="report-category-card">

            <div className="report-category-heading">
              <img src={AbCIcon} className="AbCIconStyle" />
              <h3>Alerts by Category</h3>
            </div>

            <div className="report-category-table-frame">
              <table className="report-category-table">
                <thead>
                  <tr>
                    <th>Category</th>
                    <th>Events</th>
                    <th>Alerts</th>
                    <th>Incidents</th>
                  </tr>
                </thead>

                <tbody>
                  {categoryCounts.map((item) => (
                    <tr key={item.category}>
                      <td>{item.category}</td>
                      <td>{item.events}</td>
                      <td>{item.alerts}</td>
                      <td>{item.incidents}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          {/*<div className="reports-decoration">
            <img src={decoration} alt="" />
          </div>*/}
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
                  <img src={AlertsText} alt="" />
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
                        {totalSeverity > 0
                          ? Math.round(item.value / totalSeverity * 100)
                          : 0}% ({item.value})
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
                  data={activityData}
                  margin={{ top: 5, right: 20, left: 0, bottom: 0 }}
                >
                  <CartesianGrid
                    vertical={false}
                    stroke="#E85A9C"
                  />

                  <XAxis
                    dataKey="day"
                    tickLine={false}
                    tick={{ fill: '#000000', fontSize: 18 }}
                  />

                  <YAxis
                    domain={[0, 50000]}
                    interval={0}
                    ticks={[0, 10000, 20000, 30000, 40000, 50000]}
                    tickFormatter={(value: number) =>
                      value === 0 ? '0' : `${value / 1000}K`
                    }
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