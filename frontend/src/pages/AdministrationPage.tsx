import '../css/AdministrationPage.css'
import { useEffect, useState, useRef } from 'react'
import type { FormEvent, ReactNode } from 'react'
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
// Administration tool shortcuts
const tools = [
  'Import Logs',
  'Sources',
  'Users',
  'Account Contexts',
  'Detection Rules',
  'Audit Log',
  'Backup/Restore',
] as const
type AdminDialogName = typeof tools[number]
type ImportResult = {
  accepted: number
  rejected: number
  duplicates: number
  alerts: number
  detectionStatus: string
}

// Log source selection and file upload
function ImportLogs({
  sources,
  onImport,
  inDialog = false,
}: {
  sources: LogSource[]
  onImport: (sourceId: string, file: File) => Promise<ImportResult>
  inDialog?: boolean
}) {
  const titleId = inDialog ? 'log-import-dialog-heading' : 'log-import-heading'
  const importBox = useRef<HTMLElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const [file, setFile] = useState<File | null>(null)
  const [message, setMessage] = useState('')
  const [summary, setSummary] = useState<ImportResult | null>(null)
  useEffect(() => {
    if (!summary) return

    function dismissOutside(event: MouseEvent) {
      if (event.target instanceof Node && !importBox.current?.contains(event.target)) {
        setSummary(null)
      }
    }

    document.addEventListener('click', dismissOutside, true)
    return () => document.removeEventListener('click', dismissOutside, true)
  }, [summary])
  const [importing, setImporting] = useState(false)
  const [selectedSourceId, setSelectedSourceId] = useState('')
  const enabledSources = sources.filter(source => source.active)
  const sourceId = enabledSources.some(source => source.id === selectedSourceId) ? selectedSourceId : ''

  function selectFile(selected: File | undefined) {
    if (!selected) return
    setSummary(null)

    if (!selected.name.toLowerCase().endsWith('.jsonl')) {
      setFile(null)
      setMessage('Please choose a .jsonl file.')
      return
    }

    setFile(selected)
    setMessage('')
  }

  async function handleImport() {
    if (!file || !sourceId || importing) return

    setImporting(true)
    setMessage('')
    setSummary(null)

    try {
      setSummary(await onImport(sourceId, file))
      setFile(null)
    } catch (error) {
      setMessage(error instanceof Error ? error.message : 'Import failed.')
    } finally {
      setImporting(false)
    }
  }

  return (
    <section ref={importBox} className="log-import" aria-labelledby={titleId}>
      <header className="log-import-header">
        <h2 id={titleId}>
          <img src={importLogsIcon} alt="" />
          Import Logs
        </h2>
        <select
          aria-label="Log source"
          value={sourceId}
          onChange={event => setSelectedSourceId(event.target.value)}
          disabled={importing || enabledSources.length === 0}
        >
          <option value="">{enabledSources.length ? 'Select source' : 'No enabled sources'}</option>
          {enabledSources.map(source => (
            <option key={source.id} value={source.id}>{source.name}</option>
          ))}
        </select>
      </header>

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
        disabled={!file || !sourceId || importing}
        onClick={handleImport}
      >
        <img src={importLogsIcon} alt="" aria-hidden="true" />
        {importing ? 'Importing…' : 'Import Logs'}
      </button>

      <div className="log-import-status" role="status">
        {message && <p>{message}</p>}
        {summary && (
          <dl className="log-import-summary" aria-label="Import results">
            <div><dt>Accepted</dt><dd>{summary.accepted}</dd></div>
            <div><dt>Rejected</dt><dd>{summary.rejected}</dd></div>
            <div><dt>Duplicates</dt><dd>{summary.duplicates}</dd></div>
            <div><dt>Alerts</dt><dd>{summary.alerts}</dd></div>
            <div><dt>Detection</dt><dd>{summary.detectionStatus.replaceAll('_', ' ').toLowerCase()}</dd></div>
          </dl>
        )}
      </div>
    </section>
  )
}
type TrendDay = {
  day: string
  events: number
  alerts: number
}

// Event and alert activity chart
function EventAlertTrends({ data }: { data: TrendDay[] }) {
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
        Event &amp; Alert Trends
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
              itemSorter={entry => entry.dataKey === 'events' ? 0 : 1}
            />

            <Line
              type="linear"
              dataKey="events"
              name="Events"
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

type AdminUser = {
  id: string
  username: string
  role: 'Administrator' | 'Analyst' | 'Viewer'
  active: boolean
}

// Fit directory preview rows to the available space
function useDirectoryPreview(extraHeight: number) {
  const table = useRef<HTMLTableElement>(null)
  const [extraRows, setExtraRows] = useState(0)

  useEffect(() => {
    const row = table.current?.tBodies[0]?.rows[0]
    if (!row || extraHeight <= 0) return

    const observer = new ResizeObserver(() => {
      const height = row.getBoundingClientRect().height
      const stacked = window.matchMedia('(max-width: 680px)').matches
      setExtraRows(!stacked && height > 0 ? Math.floor(extraHeight / height) : 0)
    })
    observer.observe(row)
    return () => observer.disconnect()
  }, [extraHeight])

  return { table, extraRows: extraHeight > 0 ? extraRows : 0 }
}

function directoryPreview<T extends { active: boolean }>(entries: T[], extraRows: number) {
  const active = entries.filter(entry => entry.active)
  const limit = Math.min(active.length, 3) + extraRows
  if (limit <= active.length) return active.slice(0, limit)
  return [...active, ...entries.filter(entry => !entry.active)].slice(0, limit)
}

// User account directory
function UserAccounts({
  users,
  onAddUser,
  full = false,
  extraHeight = 0,
  onFormHeightChange,
}: {
  users: AdminUser[]
  onAddUser: (fields: FormData) => Promise<void>
  full?: boolean
  extraHeight?: number
  onFormHeightChange?: (height: number) => void
}) {
  const titleId = full ? 'admin-accounts-dialog-title' : 'admin-accounts-title'
  const { table, extraRows } = useDirectoryPreview(extraHeight)
  const visibleUsers = full ? users : directoryPreview(users, extraRows)
  return (
    <section className="admin-accounts" aria-labelledby={titleId}>
      <CreateAdminRecord
        heading={<h2 id={titleId}><img src={userAccountsIcon} alt="" />User Accounts</h2>}
        label="Add User"
        onSave={onAddUser}
        initiallyOpen={full}
        onFormHeightChange={onFormHeightChange}
      >
        <label>Username <input name="username" required /></label>
        <label>
          Role
          <select name="role" defaultValue="ANALYST">
            <option value="ANALYST">Analyst</option>
            <option value="ADMIN">Administrator</option>
          </select>
        </label>
        <label>
          Password
          <input name="password" type="password" autoComplete="new-password" minLength={12} required />
        </label>
      </CreateAdminRecord>

      <div className="admin-directory-scroll" tabIndex={full ? 0 : undefined} role={full ? 'region' : undefined}
        aria-label={full ? 'User accounts table' : undefined}>
      <table ref={table} aria-labelledby={titleId}>
        <thead>
          <tr>
            <th scope="col">Username</th>
            <th scope="col">Role</th>
            <th scope="col">Status</th>
          </tr>
        </thead>
        <tbody>
          {visibleUsers.map(user => (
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

          {visibleUsers.length === 0 && (
            <tr>
              <td colSpan={3}>{full ? 'No user accounts to display.' : 'No active user accounts to display.'}</td>
            </tr>
          )}
        </tbody>
      </table>
      </div>
      {!full && <p className="admin-list-hint">Use <strong>Users</strong> in Admin Tools to see all accounts.</p>}
    </section>
  )
}
// Recent audit activity and full log table
function RecentAdminActivity({ activities, full = false, children, footer, emptyMessage }: {
  activities: AdminActivity[] | null
  full?: boolean
  children?: ReactNode
  footer?: ReactNode
  emptyMessage?: string
}) {
  const titleId = full ? 'admin-audit-dialog-title' : 'admin-activity-title'
  return (
    <section className={full ? 'admin-activity admin-audit-panel' : 'admin-activity'} aria-labelledby={titleId}>
      <h2 id={titleId}>
        <img src={recentAdminActivityIcon} alt="" />
        {full ? 'Audit Log' : 'Recent Administrative Activity'}
      </h2>

      {children}
      {activities && <div className="admin-activity-scroll" tabIndex={full ? 0 : undefined} role={full ? 'region' : undefined}
        aria-label={full ? 'Audit log table' : undefined}>
        <table aria-labelledby={titleId}>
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
                <td colSpan={5}>{emptyMessage ?? 'No administrative activity yet.'}</td>
              </tr>
            )}
          </tbody>
        </table>
      </div>}
      {footer}
    </section>
  )
}
type LogSource = {
  id: string
  name: string
  type: string
  active: boolean
}

// Log source directory
function LogSources({
  sources,
  onAddSource,
  full = false,
  extraHeight = 0,
  onFormHeightChange,
}: {
  sources: LogSource[]
  onAddSource: (fields: FormData) => Promise<void>
  full?: boolean
  extraHeight?: number
  onFormHeightChange?: (height: number) => void
}) {
  const titleId = full ? 'admin-sources-dialog-title' : 'admin-log-sources-title'
  const { table, extraRows } = useDirectoryPreview(extraHeight)
  const visibleSources = full ? sources : directoryPreview(sources, extraRows)
  return (
    <section className="admin-accounts" aria-labelledby={titleId}>
      <CreateAdminRecord
        heading={<h2 id={titleId}><img src={logSourcesIcon} alt="" />Log Sources</h2>}
        label="Add Source"
        onSave={onAddSource}
        initiallyOpen={full}
        onFormHeightChange={onFormHeightChange}
      >
        <label>Source name <input name="name" maxLength={100} required /></label>
        <label>
          Category
          <select name="category" required defaultValue="">
            <option value="" disabled>Choose a category</option>
            {['IAM', 'MFA', 'WINDOWS', 'LINUX', 'FIREWALL', 'WEB_GATEWAY', 'NETWORK', 'DNS'].map(category => (
              <option key={category} value={category}>{category}</option>
            ))}
          </select>
        </label>
        <label className="admin-record-checkbox"><input name="enabled" type="checkbox" defaultChecked /> Enabled</label>
      </CreateAdminRecord>

      <div className="admin-directory-scroll" tabIndex={full ? 0 : undefined} role={full ? 'region' : undefined}
        aria-label={full ? 'Log sources table' : undefined}>
      <table ref={table} aria-labelledby={titleId}>
        <thead>
          <tr>
            <th scope="col">Source Name</th>
            <th scope="col">Type</th>
            <th scope="col">Status</th>
          </tr>
        </thead>
        <tbody>
          {visibleSources.map(source => (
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

          {visibleSources.length === 0 && (
            <tr>
              <td colSpan={3}>{full ? 'No log sources configured.' : 'No active log sources to display.'}</td>
            </tr>
          )}
        </tbody>
      </table>
      </div>
      {!full && <p className="admin-list-hint">Use <strong>Sources</strong> in Admin Tools to see all log sources.</p>}
    </section>
  )
}
type RuleSettingValue = number | number[]

const ruleSettingLabels: Record<string, string> = {
  min_failed_logins: 'Minimum Failed Logins',
  min_denials: 'Minimum Denials',
  min_distinct_ports: 'Minimum Distinct Ports',
  min_distinct_subdomains: 'Minimum Distinct Subdomains',
  window_seconds: 'Window (seconds)',
  approval_lookahead_seconds: 'Approval Lookahead (seconds)',
  approved_outbound_ports: 'Approved Outbound Ports',
  bucket_seconds: 'Bucket Size (seconds)',
  baseline_periods: 'Baseline Periods',
  minimum_current_count: 'Minimum Current Count',
  minimum_ratio: 'Minimum Ratio',
}

type DetectionRule = {
  id: string
  name: string
  severity: 'Low' | 'Medium' | 'High' | 'Critical'
  enabled: boolean
  settings: Record<string, RuleSettingValue>
  settingRevisions: Record<string, number>
}
type DetectionRuleChanges = Partial<Pick<DetectionRule, 'enabled' | 'settings' | 'settingRevisions'>>

function maximumRuleValue(setting: string) {
  if (setting === 'minimum_ratio') return 100
  if (setting === 'bucket_seconds') return 86400
  if (setting === 'baseline_periods') return 24
  return 100000
}

// Numeric controls for detection rule settings
function RuleNumberInput({ id, setting, value, disabled }: {
  id: string
  setting: string
  value: number
  disabled: boolean
}) {
  const inputRef = useRef<HTMLInputElement>(null)
  const maximum = maximumRuleValue(setting)
  const decimal = setting === 'minimum_ratio'

  function step(direction: number) {
    const input = inputRef.current
    if (!input) return
    const current = Number.isFinite(input.valueAsNumber) ? input.valueAsNumber : value
    const next = decimal ? Number((current + direction * 0.1).toPrecision(15)) : current + direction
    input.valueAsNumber = Math.min(maximum, Math.max(1, next))
  }

  return (
    <div className="admin-rule-number">
      <input ref={inputRef} id={id} name="value" type="number" min={1} max={maximum}
        step={decimal ? 'any' : 1} defaultValue={value} disabled={disabled} required />
      <div className="admin-rule-stepper">
        <button type="button" aria-label={`Increase ${ruleSettingLabels[setting] ?? 'setting'}`}
          disabled={disabled} onClick={() => step(1)}>▲</button>
        <button type="button" aria-label={`Decrease ${ruleSettingLabels[setting] ?? 'setting'}`}
          disabled={disabled} onClick={() => step(-1)}>▼</button>
      </div>
    </div>
  )
}

function parseRuleSetting(setting: string, text: string): RuleSettingValue {
  if (setting === 'approved_outbound_ports') {
    const ports = text.trim() ? text.split(',').map(port => port.trim()) : []
    if (ports.length > 65536 || ports.some(port => !/^\d+$/.test(port) || Number(port) > 65535)) {
      throw new Error('Enter comma-separated port numbers from 0 to 65535.')
    }
    return ports.map(Number)
  }

  const value = Number(text)
  const maximum = maximumRuleValue(setting)
  const validNumber = setting === 'minimum_ratio' ? Number.isFinite(value) : Number.isInteger(value)
  if (!validNumber || value < 1 || value > maximum) {
    throw new Error(`Enter ${setting === 'minimum_ratio' ? 'a number' : 'a whole number'} from 1 to ${maximum}.`)
  }
  return value
}

// Detection rule settings and updates
function DetectionRules({
  rules,
  onSave,
  inDialog = false,
}: {
  rules: DetectionRule[]
  onSave: (ruleId: string, changes: DetectionRuleChanges) => void
  inDialog?: boolean
}) {
  const titleId = inDialog ? 'admin-rules-dialog-title' : 'admin-rules-title'
  const [editing, setEditing] = useState(inDialog)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function save(change: () => Promise<void>) {
    if (saving) return
    setSaving(true)
    setError('')
    try {
      await change()
    } catch (error) {
      setError(error instanceof Error ? error.message : 'Could not save the rule.')
    } finally {
      setSaving(false)
    }
  }

  function saveEnabled(rule: DetectionRule, enabled: boolean) {
    void save(async () => {
      const result = await writeWithCsrf<{ enabled: boolean }>(
        `/admin/detections/rules/${encodeURIComponent(rule.id)}/enabled`, { enabled }, 'PUT',
      )
      onSave(rule.id, { enabled: result.enabled })
    })
  }

  function saveSetting(event: FormEvent<HTMLFormElement>, rule: DetectionRule, setting: string) {
    event.preventDefault()
    const text = String(new FormData(event.currentTarget).get('value') ?? '')
    void save(async () => {
      const value = parseRuleSetting(setting, text)
      if (JSON.stringify(value) === JSON.stringify(rule.settings[setting])) return
      const result = await writeWithCsrf<{ revision: number }>(
        `/admin/detections/rules/${encodeURIComponent(rule.id)}/settings/${encodeURIComponent(setting)}`,
        { value },
        'PUT',
      )
      onSave(rule.id, {
        settings: { ...rule.settings, [setting]: value },
        settingRevisions: { ...rule.settingRevisions, [setting]: result.revision },
      })
    })
  }

  return (
    <section
      className="admin-accounts admin-rules"
      aria-labelledby={titleId}
    >
      <header className="admin-accounts-header">
        <h2 id={titleId}>
          <img src={detectionRulesIcon} alt="" />
          Detection Rules
        </h2>

        <button type="button" aria-expanded={editing} disabled={saving || rules.length === 0} onClick={() => {
          setError('')
          setEditing(current => !current)
        }}>
          <img src={addHeartIcon} alt="" />
          <span>{editing ? 'Done Editing' : 'Edit Rules'}</span>
        </button>
      </header>

      {error && <p className="admin-rule-error" role="alert">{error}</p>}
      <div className="admin-rules-scroll" tabIndex={inDialog ? 0 : undefined} role={inDialog ? 'region' : undefined}
        aria-label={inDialog ? 'Detection rules table' : undefined}>
        <table aria-labelledby={titleId}>
          <thead>
            <tr>
              <th scope="col">Rule Name</th>
              <th scope="col">Severity</th>
              <th scope="col">Status</th>
              <th scope="col">Settings</th>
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
                  {editing ? (
                    <label className="admin-rule-switch">
                      <input
                        type="checkbox"
                        role="switch"
                        aria-label={`Enable ${rule.name}`}
                        checked={rule.enabled}
                        disabled={saving}
                        onChange={event => saveEnabled(rule, event.target.checked)}
                      />
                      {rule.enabled ? 'Enabled' : 'Disabled'}
                    </label>
                  ) : (
                    <span className="account-badge" data-active={rule.enabled}>
                      {rule.enabled ? '✓ Enabled' : '⊗ Disabled'}
                    </span>
                  )}
                </td>
                <td>
                  {Object.entries(rule.settings).map(([setting, value]) => {
                    const revision = rule.settingRevisions[setting]
                    const inputValue = Array.isArray(value) ? value.join(', ') : String(value)
                    const label = ruleSettingLabels[setting] ?? setting.replaceAll('_', ' ')
                    const inputId = `${titleId}-${rule.id}-${setting}`
                    return editing ? (
                      <form
                        className="admin-rule-setting"
                        key={`${setting}:${revision}`}
                        onSubmit={event => saveSetting(event, rule, setting)}
                      >
                        <div className="admin-rule-value">
                          <label htmlFor={inputId}>{label} <small>(rev. {revision})</small></label>
                          {Array.isArray(value) ? (
                            <input id={inputId} name="value" defaultValue={inputValue} disabled={saving} />
                          ) : (
                            <RuleNumberInput id={inputId} setting={setting} value={value} disabled={saving} />
                          )}
                        </div>
                        <button type="submit" disabled={saving}>Save</button>
                      </form>
                    ) : (
                      <div key={setting}>{label}: {Array.isArray(value) ? `[${inputValue}]` : inputValue} (rev. {revision})</div>
                    )
                  })}
                  {Object.keys(rule.settings).length === 0 && '—'}
                </td>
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

type AdminOverview = {
  counts: AdminCounts
  users: AdminUser[]
  sources: LogSource[]
  rules: DetectionRule[]
  trend: TrendDay[]
  activity: AdminActivity[]
}

type AuditEntry = {
  auditId: number
  occurredAt: string
  actorNameAtTime: string
  action: string
  targetId: string | null
  targetType: string
  outcome: string
}

function toAdminActivity(entry: AuditEntry): AdminActivity {
  return {
    id: String(entry.auditId),
    dateTime: new Date(entry.occurredAt).toLocaleString(),
    user: entry.actorNameAtTime,
    action: entry.action,
    target: entry.targetId ? `${entry.targetType} ${entry.targetId}` : entry.targetType,
    result: entry.outcome === 'SUCCESS' ? 'Success' : 'Failed',
  }
}

async function loadAdminDirectory<T, K extends string>(key: K, signal: AbortSignal) {
  const items: T[] = []
  const size = 100
  for (let page = 0; ; page++) {
    const result = await requestJson<{ total: number } & Record<K, T[]>>(
      `/admin/${key}?page=${page}&size=${size}`, { signal },
    )
    items.push(...result[key])
    if (result[key].length < size || (page + 1) * size >= result.total) {
      return { items, total: result.total }
    }
  }
}

// Shared administration tool dialog
function AdminToolDialog({ name, onClose, children }: {
  name: AdminDialogName
  onClose: () => void
  children: ReactNode
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  const dialogStyle = name === 'Backup/Restore' ? ' admin-tool-dialog--backup'
    : name === 'Account Contexts' ? ' admin-tool-dialog--contexts'
    : name === 'Audit Log' ? ' admin-tool-dialog--audit' : ''
  useEffect(() => {
    if (dialog.current && !dialog.current.open) dialog.current.showModal()
  }, [])

  return (
    <dialog
      ref={dialog}
      className={`admin-tool-dialog${dialogStyle}`}
      aria-label={name}
      onClose={onClose}
      onClick={event => {
        const panel = event.currentTarget
        if (event.target !== panel) return

        const { left, right, top, bottom } = panel.getBoundingClientRect()
        if (event.clientX < left || event.clientX > right || event.clientY < top || event.clientY > bottom) {
          panel.close()
        }
      }}
    >
      <div className="admin-tool-dialog-actions">
        <button type="button" className="admin-tool-dialog-close" aria-label="Close dialog"
          onClick={() => dialog.current?.close()}>×</button>
      </div>
      {children}
    </dialog>
  )
}

// Paginated audit log search
function FullAuditLog() {
  const [query, setQuery] = useState({ page: 0, text: '', date: '' })
  const { page, text, date } = query
  const [draftText, setDraftText] = useState('')
  const [draftDate, setDraftDate] = useState('')
  const [result, setResult] = useState<{ content: AuditEntry[]; totalPages: number } | null>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    const { page, text, date } = query
    const controller = new AbortController()
    const params = new URLSearchParams({ page: String(page), size: '50' })
    if (text) params.set('q', text)
    if (date) {
      const start = new Date(`${date}T00:00:00`)
      const end = new Date(start)
      end.setHours(23, 59, 59, 999)
      params.set('from', start.toISOString())
      params.set('to', end.toISOString().replace('Z', '999Z'))
    }
    void requestJson<{ content: AuditEntry[]; totalPages: number }>(
      `/admin/audit?${params}`, { signal: controller.signal },
    ).then(data => {
      if (!controller.signal.aborted) setResult(data)
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) {
        setError(error instanceof Error ? error.message : 'Could not load the audit log.')
      }
    })
    return () => controller.abort()
  }, [query])

  function load(next: typeof query) {
    setResult(null)
    setError('')
    setQuery(next)
  }

  const pagination = result && result.totalPages > 1 && (
    <div className="admin-tool-dialog-actions admin-audit-pagination">
      <button type="button" disabled={page === 0} onClick={() => load({ ...query, page: page - 1 })}>Previous</button>
      <span>Page {page + 1} of {result.totalPages}</span>
      <button type="button" disabled={page + 1 >= result.totalPages}
        onClick={() => load({ ...query, page: page + 1 })}>Next</button>
    </div>
  )

  return (
    <RecentAdminActivity
      full
      activities={result ? result.content.map(toAdminActivity) : null}
      emptyMessage={text || date ? 'No audit entries match your search.' : undefined}
      footer={pagination}
    >
      <form className="admin-audit-search" onSubmit={event => {
        event.preventDefault()
        load({ page: 0, text: draftText.trim(), date: draftDate })
      }}>
        <input type="search" aria-label="Search by user, action, or target"
          value={draftText} onChange={event => setDraftText(event.target.value)}
          placeholder="User, action, or target" />
        <input type="date" aria-label="Filter by date" value={draftDate}
          onChange={event => setDraftDate(event.target.value)} />
        <button type="submit">Search</button>
        {(draftText || draftDate || text || date) && (
          <button type="button" onClick={() => {
            setDraftText('')
            setDraftDate('')
            load({ page: 0, text: '', date: '' })
          }}>Clear</button>
        )}
      </form>
      {error && <p className="admin-list-hint" role="alert">{error}</p>}
      {!error && !result && <p className="admin-list-hint" role="status">Loading</p>}
    </RecentAdminActivity>
  )
}

// Load data for the administration overview
async function loadOverview(signal: AbortSignal): Promise<AdminOverview> {
  const [users, sources, rules, audit, events, dashboard] = await Promise.all([
    loadAdminDirectory<{
      userId: number; username: string; role: 'ADMIN' | 'ANALYST'; active: boolean
    }, 'users'>('users', signal),
    loadAdminDirectory<{
      sourceId: number; name: string; category: string; enabled: boolean
    }, 'sources'>('sources', signal),
    requestJson<{
      ruleId: string; name: string; defaultSeverity: Uppercase<DetectionRule['severity']>;
      enabled: boolean; settings: Record<string, RuleSettingValue>; settingRevisions: Record<string, number>
    }[]>('/admin/detections/rules', { signal }),
    requestJson<{ content: AuditEntry[] }>('/admin/audit?page=0&size=5', { signal }),
    requestJson<{ totalElements: number }>('/events?size=1', { signal }),
    requestJson<{ trend: { start: string; events: number; alerts: number }[] }>('/dashboard?period=7d', { signal }),
  ])

  const severityLabels = {
    LOW: 'Low',
    MEDIUM: 'Medium',
    HIGH: 'High',
    CRITICAL: 'Critical',
  } as const

  return {
    counts: {
      totalLogs: events.totalElements,
      users: users.total,
      logSources: sources.total,
      activeRules: rules.filter(rule => rule.enabled).length,
    },
    users: users.items.map(({ userId, username, role, active }) => ({
      id: String(userId),
      username,
      role: role === 'ADMIN' ? 'Administrator' : 'Analyst',
      active,
    })),
    sources: sources.items.map(({ sourceId, name, category, enabled }) => ({
      id: String(sourceId),
      name,
      type: category,
      active: enabled,
    })),
    rules: rules.map(({ ruleId, name, defaultSeverity, enabled, settings, settingRevisions }) => ({
      id: ruleId,
      name,
      severity: severityLabels[defaultSeverity],
      enabled,
      settings,
      settingRevisions,
    })),
    trend: dashboard.trend.map(({ start, events, alerts }) => ({
      day: new Date(start).toLocaleDateString(undefined, { month: 'short', day: 'numeric', timeZone: 'UTC' }),
      events,
      alerts,
    })),
    activity: audit.content.map(toAdminActivity),
  }
}

// Shared form for creating administration records
function CreateAdminRecord({ heading, label, onSave, children, initiallyOpen = false, onFormHeightChange }: {
  heading: ReactNode
  label: string
  onSave: (fields: FormData) => Promise<void>
  children: ReactNode
  initiallyOpen?: boolean
  onFormHeightChange?: (height: number) => void
}) {
  const [open, setOpen] = useState(initiallyOpen)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const form = useRef<HTMLFormElement>(null)

  useEffect(() => {
    const panel = form.current
    if (!panel || !onFormHeightChange) return
    const observer = new ResizeObserver(() => onFormHeightChange(panel.getBoundingClientRect().height))
    observer.observe(panel)
    return () => {
      observer.disconnect()
      onFormHeightChange(0)
    }
  }, [open, onFormHeightChange])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (saving) return
    const fields = new FormData(event.currentTarget)
    setSaving(true)
    setError('')
    try {
      await onSave(fields)
      setOpen(false)
    } catch (error) {
      setError(error instanceof Error ? error.message : 'Could not save.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <>
      <header className="admin-accounts-header">
        {heading}
        <button type="button" aria-expanded={open} disabled={saving} onClick={() => {
          setError('')
          setOpen(current => !current)
        }}>
          <img src={addHeartIcon} alt="" />
          <span>{label}</span>
        </button>
      </header>
      {open && (
        <form ref={form} className="admin-record-form" onSubmit={submit} aria-label={label}>
          <fieldset disabled={saving}>
            {children}
            <div className="admin-record-actions">
              <button type="submit">{saving ? 'Saving…' : label}</button>
              <button type="button" onClick={() => setOpen(false)}>Cancel</button>
            </div>
          </fieldset>
          {error && <p role="alert">{error}</p>}
        </form>
      )}
    </>
  )
}

class AdminRequestError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

async function requestJson<T>(path: string, options?: RequestInit): Promise<T> {
  const response = await fetch(`/api/v1${path}`, { ...options, credentials: 'include' })

  if (response.status === 401) throw new Error('Sign in with a backend admin account to load Administration.')
  if (response.status === 403) throw new Error('Administrator access is required to load this page.')
  if (!response.ok) throw new AdminRequestError(response.status, `Request failed for ${path} (HTTP ${response.status}).`)

  return response.json()
}

// Send authenticated administration writes
async function writeWithCsrf<T>(
  path: string,
  payload: FormData | Record<string, FormDataEntryValue | RuleSettingValue | boolean | null>,
  method: 'POST' | 'PUT' | 'PATCH' = 'POST',
) {
  const csrf = await requestJson<{ headerName: string; token: string }>('/session/csrf')
  const headers = new Headers({ [csrf.headerName]: csrf.token })
  if (!(payload instanceof FormData)) headers.set('Content-Type', 'application/json')
  return requestJson<T>(path, {
    method,
    headers,
    body: payload instanceof FormData ? payload : JSON.stringify(payload),
  })
}

const accountStatuses = ['ACTIVE', 'INACTIVE', 'TERMINATED', 'UNKNOWN'] as const
const contextPageSize = 25

type AccountContext = {
  accountId: number
  accountKey: string
  rowVersion: number
  revisionNo: number
  status: typeof accountStatuses[number]
  department: string | null
  privileged: boolean
  effectiveAt: string
}

type AccountContextList = { accounts: AccountContext[]; total: number }
type AccountContextImportResult = {
  added: number
  updated: number
  unchanged: number
  rejected: number
  rejectedRows: { rowNumber: number; reason: string }[]
}

function initialEffectiveTime(context: AccountContext | 'new') {
  const earliest = context === 'new' ? Date.now() : Math.max(Date.now(), Date.parse(context.effectiveAt) + 60000)
  const date = new Date(earliest)
  return new Date(earliest - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16)
}

// Account context lookup and editing
function AccountContextsPanel({ onSaved }: { onSaved: () => void }) {
  const csvInput = useRef<HTMLInputElement>(null)
  const [page, setPage] = useState(0)
  const [revision, setRevision] = useState(0)
  const [list, setList] = useState<AccountContextList | null>(null)
  const [editing, setEditing] = useState<AccountContext | 'new' | null>(null)
  const [saving, setSaving] = useState(false)
  const [importing, setImporting] = useState(false)
  const [listError, setListError] = useState('')
  const [formError, setFormError] = useState('')
  const [notice, setNotice] = useState('')
  const [importResult, setImportResult] = useState<AccountContextImportResult | null>(null)
  const busy = saving || importing

  useEffect(() => {
    const controller = new AbortController()
    void requestJson<AccountContextList>(`/admin/context?page=${page}&size=${contextPageSize}`, {
      signal: controller.signal,
    }).then(data => {
      if (!controller.signal.aborted) setList(data)
    }).catch((error: unknown) => {
      if (!controller.signal.aborted) {
        setListError(error instanceof Error ? error.message : 'Could not load account contexts.')
      }
    })
    return () => controller.abort()
  }, [page, revision])

  function editContext(context: AccountContext | 'new' | null) {
    setEditing(context)
    setFormError('')
    setNotice('')
  }

  function loadPage(next: number) {
    setList(null)
    setListError('')
    setPage(next)
    setRevision(current => current + 1)
  }

  async function saveContext(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!editing || busy) return

    const fields = new FormData(event.currentTarget)
    const effectiveAt = new Date(String(fields.get('effectiveAt') ?? ''))
    if (!Number.isFinite(effectiveAt.getTime())) {
      setFormError('Enter a valid effective date and time.')
      return
    }
    if (editing !== 'new' && effectiveAt.getTime() <= Date.parse(editing.effectiveAt)) {
      setFormError('The new effective time must be later than the current revision.')
      return
    }
    const details = {
      status: fields.get('status'),
      department: String(fields.get('department') ?? '').trim() || null,
      privileged: fields.has('privileged'),
      effectiveAt: effectiveAt.toISOString(),
    }

    setSaving(true)
    setFormError('')
    try {
      const saved = editing === 'new'
        ? await writeWithCsrf<AccountContext>('/admin/context', {
          ...details, accountKey: String(fields.get('accountKey') ?? '').trim(),
        })
        : await writeWithCsrf<AccountContext>(`/admin/context/${editing.accountId}`, {
          ...details, expectedVersion: editing.rowVersion,
        }, 'PATCH')
      setEditing(null)
      setNotice(`Saved ${saved.accountKey}, revision ${saved.revisionNo}.`)
      loadPage(page)
      onSaved()
    } catch (error) {
      if (error instanceof AdminRequestError && error.status === 409) {
        setFormError(editing === 'new' ? 'That account already exists. Open its row to edit it.'
          : 'The account changed. Cancel and reopen the row to use its latest revision.')
        loadPage(page)
      } else {
        setFormError(error instanceof Error ? error.message : 'Could not save the account context.')
      }
    } finally {
      setSaving(false)
    }
  }

  async function importContexts(file: File) {
    if (busy) return
    setFormError('')
    setNotice('')
    setImportResult(null)
    if (!file.name.toLowerCase().endsWith('.csv') || file.size === 0 || file.size > 2_000_000) {
      setFormError('Choose a nonempty CSV file no larger than 2 MB.')
      return
    }

    const body = new FormData()
    body.append('file', file)
    setImporting(true)
    try {
      setImportResult(await writeWithCsrf<AccountContextImportResult>('/admin/context/import', body))
      loadPage(0)
      onSaved()
    } catch (error) {
      setFormError(error instanceof Error ? error.message : 'Could not import account contexts.')
    } finally {
      setImporting(false)
    }
  }

  const currentContext = editing && editing !== 'new' ? editing : null
  const totalPages = list ? Math.ceil(list.total / contextPageSize) : 0

  return (
    <section className="admin-accounts admin-contexts-panel" aria-labelledby="account-contexts-title">
      <header className="admin-accounts-header">
        <h2 id="account-contexts-title"><img src={userAccountsIcon} alt="" />Account Contexts</h2>
        <button type="button" disabled={busy} onClick={() => editContext('new')}>
          <img src={addHeartIcon} alt="" /> Add Account Context
        </button>
      </header>
      {notice && <p className="admin-list-hint" role="status">{notice}</p>}
      {importResult && (
        <div className="admin-list-hint">
          <p role="status">Added {importResult.added}, updated {importResult.updated}, unchanged {importResult.unchanged}, rejected {importResult.rejected}.</p>
          {importResult.rejectedRows.length > 0 && (
            <details>
              <summary>Rejected rows</summary>
              <ul>
                {importResult.rejectedRows.map(row => <li key={row.rowNumber}>Row {row.rowNumber}: {row.reason}</li>)}
              </ul>
            </details>
          )}
        </div>
      )}
      {editing && (
        <form key={currentContext?.accountId ?? 'new'} className="admin-record-form" onSubmit={saveContext}>
          <fieldset disabled={busy}>
            <label>
              Account
              <input name="accountKey" defaultValue={currentContext?.accountKey} readOnly={!!currentContext}
                maxLength={150} required />
            </label>
            <label>
              Status
              <select name="status" defaultValue={currentContext?.status ?? 'ACTIVE'}>
                {accountStatuses.map(status => <option key={status} value={status}>{status}</option>)}
              </select>
            </label>
            <label>Department <input name="department" defaultValue={currentContext?.department ?? ''} maxLength={100} /></label>
            <label>
              Effective date and time (local)
              <input name="effectiveAt" type="datetime-local" defaultValue={initialEffectiveTime(editing)} required />
            </label>
            <label className="admin-record-checkbox">
              <input name="privileged" type="checkbox" defaultChecked={currentContext?.privileged} /> Privileged account
            </label>
            <div className="admin-record-actions">
              {editing === 'new' && (
                <>
                  <input ref={csvInput} type="file" accept=".csv,text/csv" hidden onChange={event => {
                    const file = event.currentTarget.files?.[0]
                    event.currentTarget.value = ''
                    if (file) void importContexts(file)
                  }} />
                  <button type="button" onClick={() => csvInput.current?.click()}>
                    {importing ? 'Importing CSV…' : 'Import CSV'}
                  </button>
                </>
              )}
              <button type="submit">{saving ? 'Saving…' : 'Save Account Context'}</button>
              <button type="button" onClick={() => editContext(null)}>Cancel</button>
            </div>
          </fieldset>
          {formError && <p role="alert">{formError}</p>}
        </form>
      )}
      {listError && <p className="admin-list-hint" role="alert">{listError}</p>}
      {!list && !listError && <p className="admin-list-hint" role="status">Loading account contexts…</p>}
      {list && (
        <div className="admin-directory-scroll" tabIndex={0} role="region" aria-label="Account contexts table">
          <table aria-labelledby="account-contexts-title">
            <thead>
              <tr>
                <th scope="col">Account</th><th scope="col">Status</th><th scope="col">Department</th>
                <th scope="col">Privileged</th><th scope="col">Effective</th><th scope="col">Revision</th>
                <th scope="col">Actions</th>
              </tr>
            </thead>
            <tbody>
              {list.accounts.map(context => (
                <tr key={context.accountId}>
                  <td>{context.accountKey}</td>
                  <td>{context.status}</td>
                  <td>{context.department || '—'}</td>
                  <td>{context.privileged ? 'Yes' : 'No'}</td>
                  <td>{new Date(context.effectiveAt).toLocaleString()}</td>
                  <td>{context.revisionNo}</td>
                  <td><button className="admin-context-edit" type="button" disabled={busy}
                    aria-label={`Edit ${context.accountKey}`} onClick={() => editContext(context)}>Edit</button></td>
                </tr>
              ))}
              {list.accounts.length === 0 && <tr><td colSpan={7}>No account contexts yet.</td></tr>}
            </tbody>
          </table>
        </div>
      )}
      {totalPages > 1 && (
        <div className="admin-tool-dialog-actions">
          <button type="button" disabled={page === 0 || busy} onClick={() => loadPage(page - 1)}>Previous</button>
          <span>Page {page + 1} of {totalPages}</span>
          <button type="button" disabled={page + 1 >= totalPages || busy} onClick={() => loadPage(page + 1)}>Next</button>
        </div>
      )}
    </section>
  )
}

// Named backups and restore commands
function BackupRestore({ onBackup }: { onBackup: () => void }) {
  const [backups, setBackups] = useState<{ filename: string }[] | null>(null)
  const [selected, setSelected] = useState('')
  const [creating, setCreating] = useState(false)
  const [naming, setNaming] = useState(false)
  const [name, setName] = useState('')
  const [created, setCreated] = useState('')
  const [listError, setListError] = useState('')
  const [backupError, setBackupError] = useState('')
  const [revision, setRevision] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    void requestJson<{ filename: string }[]>('/admin/backup', { signal: controller.signal })
      .then(files => {
        if (controller.signal.aborted) return
        setBackups(files)
        setListError('')
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return
        setListError(error instanceof Error ? error.message : 'Could not load backups.')
      })
    return () => controller.abort()
  }, [revision])

  async function createBackup(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (creating) return
    const label = name.trim()
    if (label && !/^[A-Za-z0-9][A-Za-z0-9_ -]{0,39}$/.test(label)) {
      setBackupError('Use up to 40 letters, numbers, spaces, hyphens, or underscores, starting with a letter or number.')
      return
    }
    setCreating(true)
    setCreated('')
    setBackupError('')
    try {
      const result = await writeWithCsrf<{ fileId: string }>('/admin/backup', { name: label })
      setCreated(result.fileId)
      setNaming(false)
      setName('')
      setRevision(current => current + 1)
      onBackup()
    } catch (error) {
      setBackupError(error instanceof Error ? error.message : 'Could not create a backup.')
    } finally {
      setCreating(false)
    }
  }

  const backup = backups?.find(file => file.filename === selected)

  return (
    <section className="admin-accounts admin-backup-panel" aria-labelledby="admin-backup-title">
      <header className="admin-accounts-header">
        <h2 id="admin-backup-title">Backup/Restore</h2>
        <button type="button" disabled={naming || creating} onClick={() => {
          setBackupError('')
          setNaming(true)
        }}>
          Create Backup
        </button>
      </header>
      <div className="admin-backup-content">
        {created && <p role="status">Backup saved as {created}.</p>}
        {backupError && <p role="alert">{backupError}</p>}
        {naming && (
          <form className="admin-backup-name" onSubmit={createBackup}>
            <label>
              Backup name
              <input value={name} onChange={event => setName(event.target.value)} maxLength={40}
                disabled={creating} placeholder="Optional, for example Before demo" />
            </label>
            <div className="admin-record-actions">
              <button type="submit" disabled={creating}>{creating ? 'Creating Backup…' : 'Save Backup'}</button>
              <button type="button" disabled={creating} onClick={() => {
                setNaming(false)
                setName('')
                setBackupError('')
              }}>Cancel</button>
            </div>
          </form>
        )}
        <label>
          Choose a backup to restore
          <select value={backup?.filename ?? ''} onChange={event => setSelected(event.target.value)}
            disabled={!backups?.length}>
            <option value="">{listError ? 'Backups unavailable' : !backups ? 'Loading backups…'
              : backups.length ? 'Select a backup' : 'No stored backups'}</option>
            {backups?.map(file => <option key={file.filename} value={file.filename}>{file.filename}</option>)}
          </select>
        </label>
        {listError && <p role="alert">{listError}</p>}
        {backup && (
          <div className="admin-restore-command">
            <p>Stop Spring Boot and any other writers. Then run this from the repo root in Git Bash and type <strong>RESTORE</strong> when prompted.</p>
            <code>bash scripts/db-restore.sh backups/{backup.filename}</code>
          </div>
        )}
      </div>
    </section>
  )
}

export default function AdministrationPage() {
  const [overview, setOverview] = useState<AdminOverview | null>(null)
  const [error, setError] = useState('')
  const [revision, setRevision] = useState(0)
  const [toolDialog, setToolDialog] = useState<AdminDialogName | null>(null)
  const [userFormHeight, setUserFormHeight] = useState(0)
  const [sourceFormHeight, setSourceFormHeight] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    void loadOverview(controller.signal)
      .then(data => {
        if (!controller.signal.aborted) {
          setOverview(data)
          setError('')
        }
      })
      .catch((error: unknown) => {
        if (!controller.signal.aborted) {
          setError(error instanceof Error ? error.message : 'Could not load Administration.')
        }
      })
    return () => controller.abort()
  }, [revision])

  if (!overview) return error ? <p role="alert">{error}</p> : <p role="status">Loading</p>

  async function handleImport(sourceId: string, file: File) {
    const body = new FormData()
    body.append('sourceId', sourceId)
    body.append('file', file)
    const result = await writeWithCsrf<ImportResult>('/admin/ingest', body)
    setRevision(current => current + 1)
    return result
  }

  async function handleAddUser(fields: FormData) {
    await writeWithCsrf('/admin/users', {
      username: fields.get('username'),
      role: fields.get('role'),
      password: fields.get('password'),
    })
    setRevision(current => current + 1)
  }

  async function handleAddSource(fields: FormData) {
    await writeWithCsrf('/admin/sources', {
      name: fields.get('name'),
      category: fields.get('category'),
      enabled: fields.has('enabled'),
    })
    setRevision(current => current + 1)
  }

  function handleRuleSave(ruleId: string, changes: DetectionRuleChanges) {
    setOverview(current => {
      if (!current) return current
      const rules = current.rules.map(rule => rule.id === ruleId ? { ...rule, ...changes } : rule)
      return { ...current, rules, counts: { ...current.counts, activeRules: rules.filter(rule => rule.enabled).length } }
    })
    setRevision(current => current + 1)
  }

  const counts = overview.counts
  const stats = [
    { label: 'Total Logs', value: counts.totalLogs, icon: totalLogsIcon },
    { label: 'Users', value: counts.users, icon: usersIcon },
    { label: 'Log Sources', value: counts.logSources, icon: logSourcesIcon },
    { label: 'Active Rules', value: counts.activeRules, icon: activeRulesIcon },
  ]
  return (
    <>
      {error && <p role="alert">{error}</p>}
      <div className="admin-overview">
        <section className="admin-tools">
          <h2>Admin Tools</h2>

          <div className="admin-tools-buttons">
            {tools.map(label => (
              <button key={label} type="button" aria-haspopup="dialog" onClick={() => setToolDialog(label)}>
                {label}
              </button>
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
                <p>{stat.value}</p>
              </div>
            ))}
          </section>
          <div className="admin-data-row">
            <ImportLogs sources={overview.sources} onImport={handleImport} />
            <EventAlertTrends data={overview.trend} />
          </div>
        </div>
        <RecentAdminActivity activities={overview.activity} />
        <div className="admin-management-row">
          <UserAccounts users={overview.users} onAddUser={handleAddUser}
            extraHeight={sourceFormHeight - userFormHeight} onFormHeightChange={setUserFormHeight} />
          <LogSources sources={overview.sources} onAddSource={handleAddSource}
            extraHeight={userFormHeight - sourceFormHeight} onFormHeightChange={setSourceFormHeight} />
          <DetectionRules rules={overview.rules} onSave={handleRuleSave} />
        </div>
      </div>
      {toolDialog && (
        <AdminToolDialog name={toolDialog} onClose={() => setToolDialog(null)}>
          {toolDialog === 'Import Logs' && (
            <ImportLogs sources={overview.sources} onImport={handleImport} inDialog />
          )}
          {toolDialog === 'Users' && (
            <UserAccounts users={overview.users} onAddUser={handleAddUser} full />
          )}
          {toolDialog === 'Sources' && (
            <LogSources sources={overview.sources} onAddSource={handleAddSource} full />
          )}
          {toolDialog === 'Detection Rules' && (
            <DetectionRules rules={overview.rules} onSave={handleRuleSave} inDialog />
          )}
          {toolDialog === 'Audit Log' && <FullAuditLog />}
          {toolDialog === 'Account Contexts' && (
            <AccountContextsPanel onSaved={() => setRevision(current => current + 1)} />
          )}
          {toolDialog === 'Backup/Restore' && (
            <BackupRestore onBackup={() => setRevision(current => current + 1)} />
          )}
        </AdminToolDialog>
      )}
    </>
  )

}
