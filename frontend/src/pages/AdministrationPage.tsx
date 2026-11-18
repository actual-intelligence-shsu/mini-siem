import '../css/AdministrationPage.css'
import {useState} from 'react'

type AdminCounts={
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



export default function AdministrationPage() {
  const [counts, setCounts] = useState<AdminCounts | null>(null)
  const stats = [
  { label: 'Total Logs', value: counts?.totalLogs },
  { label: 'Users', value: counts?.users },
  { label: 'Log Sources', value: counts?.logSources },
  { label: 'Active Rules', value: counts?.activeRules },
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
    <section className="admin-stats" aria-label="Administration Summary">
      {stats.map(stat => (
        <div className="admin-stat" key={stat.label}>
          <h3>{stat.label}</h3>
          <p>{stat.value ?? 'Loading...'}</p>
        </div>
      ))}
    </section>
    </div>
    
  )

}