import './MainPageLayout.css'
import home_icon from './assets/home_icon.svg'
import events_icon from './assets/events_icon.svg'
import alerts_icon from './assets/alerts_icon.svg'
import incidents_icon from './assets/incidents_icon.svg'
import reports_icon from './assets/reports_icon.svg'
import administration_icon from './assets/administration_icon.svg'
import sign_out_icon from './assets/sign_out_icon.svg'
import { useState, useEffect } from 'react'
import { NavLink } from 'react-router-dom'
import refresh_icon from './assets/refresh_icon.svg'
import type { ReactNode } from 'react'
type MainPageLayoutProps = {
  title: string
  icon: string
  children: ReactNode
  isAdmin: boolean
  signingOut: boolean
  onSignOut: () => Promise<void>
}

function MainPageLayout({ title, icon, children, isAdmin, signingOut, onSignOut }: MainPageLayoutProps) {
  // Refresh timestamp and elapsed time
  const [lastRefreshTime] = useState(
    () => Date.now() //initial timer
  )

  const [now, setNow] = useState(Date.now())

  useEffect(() => {
    const elapsed = Math.max(0, Date.now() - lastRefreshTime)

    const interval = elapsed < 61000 ? 1000 : 60000 //after 1 minute, update every 60 seconds

    const delay = interval - (elapsed % interval)

    const timer = setTimeout(() => {
      setNow(Date.now())
    }, delay)

    return () => clearTimeout(timer)
  }, [now, lastRefreshTime])

  const elapsedSeconds = Math.max(
    0,
    Math.floor((now - lastRefreshTime) / 1000)
  )

  const minutes = Math.floor(elapsedSeconds / 60)

  const lastRefresh = elapsedSeconds < 60
    ? `${elapsedSeconds} seconds ago`
    : `${minutes} ${minutes === 1 ? 'minute' : 'minutes'} ago`
  return (
    <div className="dashboard">
      <header className="topbar">
        <h1>Barbie's DreamSOC</h1>
         <div className="page-title">
            <img src={icon} alt="" />
            <span>{title}</span>
          </div>

          <div className="header-actions">
            <span className="last-refresh">
              Last refresh {lastRefresh}
            </span>

            <button
              className="refresh-button"
              onClick={() => window.location.reload()}

            >
              <span>Refresh</span>
              <img src={refresh_icon} alt="" />
            </button>
          </div>
      </header>

      <div className="dashboard-body">

        {/* Primary navigation and sign-out action */}
        <nav className="sidebar">
          <NavLink to="/dashboard" className="sidebar-button">
            <img src={home_icon} alt="Home" />
          </NavLink>

          <NavLink to="/events" className="sidebar-button">
            <img src={events_icon} alt="Events" />
          </NavLink>

          <NavLink to="/alerts" className="sidebar-button">
            <img src={alerts_icon} alt="Alerts" />
          </NavLink>

          <NavLink to="/incidents" className="sidebar-button">
            <img src={incidents_icon} alt="Incidents" />
          </NavLink>

          <NavLink to="/reports" className="sidebar-button">
            <img src={reports_icon} alt="Reports" />
          </NavLink>

          {isAdmin && (
            <NavLink to="/administration" className="sidebar-button">
              <img src={administration_icon} alt="Administration" />
            </NavLink>
          )}


          <button type="button" className="sidebar-button sign-out-button" disabled={signingOut}
            onClick={() => void onSignOut()}>
            <img src={sign_out_icon} alt="Sign Out" />
          </button>
        </nav>

        <main className="content">
          {children}
        </main>

      </div>

    </div>
  )
}

export default MainPageLayout
