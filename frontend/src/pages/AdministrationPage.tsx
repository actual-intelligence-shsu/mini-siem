import '../css/AdministrationPage.css'
import { useState, useRef } from 'react'
import totalLogsIcon from '../assets/Total_Logs.svg'
import usersIcon from '../assets/Users_Icon.svg'
import logSourcesIcon from '../assets/Log_Sources.svg'
import activeRulesIcon from '../assets/Active_Rules.svg'
import detectionRulesIcon from '../assets/Detection_Rules.svg'
import importLogsIcon from '../assets/Import_Logs.svg'
import uploadCloudIcon from '../assets/cloud_upload.svg'
import recentAdminActivityIcon from '../assets/Recent_Admin_Activity.svg'
import addHeartIcon from '../assets/Add_Heart.svg'
import userAccountsIcon from '../assets/User_Accounts.svg'
import {
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
type AdminCounts = {
  totalLogs: number
  users: number
  logSources: number
  activeRules: number
}
const tools = [
  'Import Logs',
  'Sources',
  'Users',
  'Account Contexts',
  'Detection Rules',
  'Audit Log',
  'Backup/Restore',
]
function ImportLogs({ onImport }: { onImport?: (file: File) => Promise<void> }) {
  const inputRef = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File | null>(null)
  const [message, setMessage] = useState('')
  const [importing, setImporting] = useState(false)

  function selectFile(selected: File | undefined) {
    if (!selected) return

    if (!selected.name.toLowerCase().endsWith('.jsonl')) {
      setFile(null)
      setMessage('Please choose a .jsonl file.')
      return
    }

    setFile(selected)
    setMessage('')
  }

  async function handleImport() {
    if (!file || !onImport || importing) return

    setImporting(true)
    setMessage('')

    try {
      await onImport(file)
      setMessage(`Imported ${file.name}.`)
      setFile(null)
    } catch {
      setMessage('Import failed. You can try again.')
    } finally {
      setImporting(false)
    }
  }

  return (
    <section className="log-import" aria-labelledby="log-import-heading">
      <h2 id="log-import-heading">
        <img src={importLogsIcon} alt="" />
        Import Logs
      </h2>

      <div
        className="log-import-dropzone"
        onDragOver={event => event.preventDefault()}
        onDrop={event => {
          event.preventDefault()
          if (!importing) selectFile(event.dataTransfer.files[0])
        }}
      >
        <img className="log-import-icon" src={uploadCloudIcon} alt="" />

        <span>{file ? file.name : 'Drag & drop a .jsonl file here'}</span>
        {!file && <span>or</span>}

        <input
          ref={inputRef}
          type="file"
          accept=".jsonl"
          hidden
          onChange={event => {
            selectFile(event.currentTarget.files?.[0])
            event.currentTarget.value = ''
          }}
        />

        <button
          className="log-import-choose"
          type="button"
          disabled={importing}
          onClick={() => inputRef.current?.click()}
        >
          {file ? 'Change File' : 'Choose File'}
        </button>
      </div>

      <button
        className="log-import-submit"
        type="button"
        disabled={!file || !onImport || importing}
        onClick={handleImport}
      >
        <img src={importLogsIcon} alt="" aria-hidden="true" />
        {importing ? 'Importing…' : 'Import Logs'}
      </button>

      <p className="log-import-status" role="status">{message}</p>
    </section>
  )
}
type TrendDay = {
  day: string
  imports: number
  alerts: number
}

const sampleTrends: TrendDay[] = [
  { day: 'Mon', imports: 65, alerts: 240 },
  { day: 'Tue', imports: 125, alerts: 175 },
  { day: 'Wed', imports: 50, alerts: 175 },
  { day: 'Thu', imports: 80, alerts: 250 },
  { day: 'Fri', imports: 125, alerts: 175 },
  { day: 'Sat', imports: 65, alerts: 210 },
  { day: 'Sun', imports: 85, alerts: 155 },
]

function ImportAlertTrends({ data }: { data: TrendDay[] }) {
  const axisLabel = {
    fill: '#c42771',
    fontFamily: '"Passion One", sans-serif',
    fontSize: 15,
  }

  return (
    <section className="admin-trends" aria-labelledby="admin-trends-title">
      <h2 id="admin-trends-title">
        <svg
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth="2"
          strokeLinecap="round"
          strokeLinejoin="round"
          aria-hidden="true"
        >
          <path d="M3 3v18h18M6 16l4-8 5 4 5-9" />
        </svg>
        Import &amp; Alert Trends
      </h2>

      <div className="admin-trends-plot">
        <ResponsiveContainer width="100%" height="100%">
          <LineChart data={data} margin={{ top: 4, right: 12, bottom: 0, left: 0 }}>
            <CartesianGrid vertical={false} stroke="#e82e86" />

            <XAxis
              dataKey="day"
              tick={axisLabel}
              tickLine={false}
              axisLine={false}
              padding={{ left: 12, right: 12 }}
            />
            <YAxis
              tick={axisLabel}
              tickLine={false}
              axisLine={false}
              width={38}
              domain={[0, 'auto']}
              tickCount={4}
              allowDecimals={false}
            />

            <Tooltip />
            <Legend
              verticalAlign="top"
              align="right"
              iconType="square"
              iconSize={10}
              height={28}
              itemSorter={entry => entry.dataKey === 'imports' ? 0 : 1}
            />

            <Line
              type="linear"
              dataKey="imports"
              name="Imports"
              stroke="#00a8df"
              strokeWidth={2.5}
              dot={{ r: 3, fill: '#00a8df' }}
            />
            <Line
              type="linear"
              dataKey="alerts"
              name="Alerts"
              stroke="#fccd39"
              strokeWidth={2.5}
              dot={{ r: 3, fill: '#fccd39' }}
            />
          </LineChart>
        </ResponsiveContainer>
      </div>
    </section>
  )
}

type AdminActivity = {
  id: string
  dateTime: string
  user: string
  action: string
  target: string
  result: 'Success' | 'Failed'
}

const sampleActivities: AdminActivity[] = [
  {
    id: '1',
    dateTime: 'Nov 15, 2026, 12:00 PM',
    user: 'Barbie',
    action: 'Imported Logs',
    target: 'ad_log.jsonl',
    result: 'Success',
  },
  {
    id: '2',
    dateTime: 'Nov 15, 2026, 11:45 AM',
    user: 'Ken',
    action: 'Updated Detection Rule',
    target: 'Suspicious Login',
    result: 'Success',
  },
  {
    id: '3',
    dateTime: 'Nov 15, 2026, 11:30 AM',
    user: 'Barbie',
    action: 'Created User',
    target: 'Bibble',
    result: 'Success',
  },
]
type AdminUser = {
  id: string
  username: string
  role: 'Administrator' | 'Analyst' | 'Viewer'
  active: boolean
}

const sampleUsers: AdminUser[] = [
  { id: '1', username: 'Barbie', role: 'Administrator', active: true },
  { id: '2', username: 'Ken', role: 'Analyst', active: true },
  { id: '3', username: 'Bibble', role: 'Viewer', active: false },
]

function UserAccounts({
  users,
  onAddUser,
}: {
  users: AdminUser[]
  onAddUser?: () => void
}) {
  return (
    <section className="admin-accounts" aria-labelledby="admin-accounts-title">
      <header className="admin-accounts-header">
        <h2 id="admin-accounts-title">
          <img src={userAccountsIcon} alt="" />
          User Accounts
        </h2>

        <button type="button" onClick={onAddUser} disabled={!onAddUser}>
          <img src={addHeartIcon} alt="" />
          Add User
        </button>
      </header>

      <table aria-labelledby="admin-accounts-title">
        <thead>
          <tr>
            <th scope="col">Username</th>
            <th scope="col">Role</th>
            <th scope="col">Status</th>
          </tr>
        </thead>
        <tbody>
          {users.map(user => (
            <tr key={user.id}>
              <td>{user.username}</td>
              <td>
                <span className="account-badge" data-role={user.role}>
                  {user.role}
                </span>
              </td>
              <td>
                <span className="account-badge" data-active={user.active}>
                  {user.active ? '✓ Active' : '⊗ Inactive'}
                </span>
              </td>
            </tr>
          ))}

          {users.length === 0 && (
            <tr>
              <td colSpan={3}>No user accounts to display.</td>
            </tr>
          )}
        </tbody>
      </table>
    </section>
  )
}
function RecentAdminActivity({ activities }: { activities: AdminActivity[] }) {
  return (
    <section className="admin-activity" aria-labelledby="admin-activity-title">
      <h2 id="admin-activity-title">
        <img src={recentAdminActivityIcon} alt="" />
        Recent Administrative Activity
      </h2>

      <div className="admin-activity-scroll">
        <table aria-labelledby="admin-activity-title">
          <thead>
            <tr>
              <th scope="col">Date &amp; Time</th>
              <th scope="col">User</th>
              <th scope="col">Action</th>
              <th scope="col">Target</th>
              <th scope="col">Result</th>
            </tr>
          </thead>

          <tbody>
            {activities.map(activity => (
              <tr key={activity.id}>
                <td>{activity.dateTime}</td>
                <td>{activity.user}</td>
                <td>{activity.action}</td>
                <td>{activity.target}</td>
                <td>
                  <span className="admin-activity-result" data-result={activity.result}>
                    {activity.result === 'Success' ? '✓' : '×'} {activity.result}
                  </span>
                </td>
              </tr>
            ))}

            {activities.length === 0 && (
              <tr>
                <td colSpan={5}>No administrative activity yet.</td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </section>
  )
}
type LogSource = {
  id: string
  name: string
  type: string
  active: boolean
}

const sampleLogSources: LogSource[] = [
  { id: '1', name: 'Windows', type: 'Authentication', active: true },
  { id: '2', name: 'Firewall', type: 'Network Security', active: true },
  { id: '3', name: 'Okta (idP)', type: 'Identity Provider', active: false },
]

function LogSources({
  sources,
  onAddSource,
}: {
  sources: LogSource[]
  onAddSource?: () => void
}) {
  return (
    <section className="admin-accounts" aria-labelledby="admin-log-sources-title">
      <header className="admin-accounts-header">
        <h2 id="admin-log-sources-title">
          <img src={logSourcesIcon} alt="" />
          Log Sources
        </h2>

        <button type="button" onClick={onAddSource} disabled={!onAddSource}>
          <img src={addHeartIcon} alt="" aria-hidden="true" />
          <span>Add Source</span>
        </button>
      </header>

      <table aria-labelledby="admin-log-sources-title">
        <thead>
          <tr>
            <th scope="col">Source Name</th>
            <th scope="col">Type</th>
            <th scope="col">Status</th>
          </tr>
        </thead>
        <tbody>
          {sources.map(source => (
            <tr key={source.id}>
              <td>{source.name}</td>
              <td>{source.type}</td>
              <td>
                <span className="account-badge" data-active={source.active}>
                  {source.active ? '✓ Active' : '⊗ Inactive'}
                </span>
              </td>
            </tr>
          ))}

          {sources.length === 0 && (
            <tr>
              <td colSpan={3}>No log sources configured.</td>
            </tr>
          )}
        </tbody>
      </table>
    </section>
  )
}
type DetectionRule = {
  id: string
  name: string
  severity: 'Low' | 'Medium' | 'High' | 'Critical'
  enabled: boolean
  lastUpdated: string
}

const sampleRules: DetectionRule[] = [
  {
    id: '1',
    name: 'Multiple Failed Logins',
    severity: 'High',
    enabled: true,
    lastUpdated: 'Nov 15, 2026, 12:00 PM',
  },
  {
    id: '2',
    name: 'Suspicious Login Location',
    severity: 'Medium',
    enabled: true,
    lastUpdated: 'Nov 15, 2026, 12:00 PM',
  },
  {
    id: '3',
    name: 'Malware Signature Match',
    severity: 'Critical',
    enabled: true,
    lastUpdated: 'Nov 15, 2026, 12:00 PM',
  },
]

function DetectionRules({
  rules,
  onCreateRule,
}: {
  rules: DetectionRule[]
  onCreateRule?: () => void
}) {
  return (
    <section
      className="admin-accounts admin-rules"
      aria-labelledby="admin-rules-title"
    >
      <header className="admin-accounts-header">
        <h2 id="admin-rules-title">
          <img src={detectionRulesIcon} alt="" />
          Detection Rules
        </h2>

        <button type="button" onClick={onCreateRule} disabled={!onCreateRule}>
          <img src={addHeartIcon} alt="" aria-hidden="true" />
          <span>Create Rule</span>
        </button>
      </header>

      <div className="admin-rules-scroll">
        <table aria-labelledby="admin-rules-title">
          <thead>
            <tr>
              <th scope="col">Rule Name</th>
              <th scope="col">Severity</th>
              <th scope="col">Status</th>
              <th scope="col">Last Updated</th>
            </tr>
          </thead>
          <tbody>
            {rules.map(rule => (
              <tr key={rule.id}>
                <td>{rule.name}</td>
                <td>
                  <span className="account-badge" data-severity={rule.severity}>
                    {rule.severity}
                  </span>
                </td>
                <td>
                  <span className="account-badge" data-active={rule.enabled}>
                    {rule.enabled ? '✓ Enabled' : '⊗ Disabled'}
                  </span>
                </td>
                <td>{rule.lastUpdated}</td>
              </tr>
            ))}

            {rules.length === 0 && (
              <tr>
                <td colSpan={4}>No detection rules configured.</td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </section>
  )
}

export default function AdministrationPage() {
  const [counts] = useState<AdminCounts | null>(null)
  const stats = [
    { label: 'Total Logs', value: counts?.totalLogs, icon: totalLogsIcon },
    { label: 'Users', value: counts?.users, icon: usersIcon },
    { label: 'Log Sources', value: counts?.logSources, icon: logSourcesIcon },
    { label: 'Active Rules', value: counts?.activeRules, icon: activeRulesIcon },
  ]
  return (
    <div className="admin-overview">
      <section className="admin-tools">
        <h2>Admin Tools</h2>

        <div className="admin-tools-buttons">
          {tools.map(tool => (
            <button key={tool} type="button">{tool}</button>
          ))}
        </div>
      </section>
      <div className="admin-workspace">
        <section className="admin-stats" aria-label="Administration Summary">
          {stats.map(stat => (
            <div className="admin-stat" key={stat.label}>
              <h3>
                <img src={stat.icon} alt="" />
                {stat.label}
              </h3>
              <p>{stat.value ?? 'Loading'}</p>
            </div>
          ))}
        </section>
        <div className="admin-data-row">
          <ImportLogs />
          <ImportAlertTrends data={sampleTrends} />
        </div>
      </div>
      <RecentAdminActivity activities={sampleActivities} />
      <div className="admin-management-row">
        <UserAccounts users={sampleUsers}
        onAddUser={() => window.alert('Add User clicked')} />
        <LogSources sources={sampleLogSources} />
        <DetectionRules rules={sampleRules} />
      </div>
    </div>
  )

}