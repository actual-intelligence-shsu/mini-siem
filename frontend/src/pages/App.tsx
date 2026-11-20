import { useEffect, useState } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import { get_user_info, get_user_logout, type User } from '../api/auth'
import MainPageLayout from '../MainPageLayout'
import homeIcon from '../assets/home_icon.svg'
import eventsIcon from '../assets/events_icon.svg'
import alertsIcon from '../assets/alerts_icon.svg'
import incidentsIcon from '../assets/incidents_icon.svg'
import reportsIcon from '../assets/reports_icon.svg'
import administrationIcon from '../assets/administration_icon.svg'
import DashboardPage from './DashboardPage'
import EventsPage from './EventsPage'
import AlertsPage from './AlertsPage'
import IncidentsPage from './IncidentsPage'
import ReportsPage from './ReportsPage'
import AdministrationPage from './AdministrationPage'
import Login from './Login'
import not_found from './404'

// Application routes and navigation metadata
const pages = [
  { path: '/dashboard', title: 'Dashboard', icon: homeIcon, Page: DashboardPage },
  { path: '/events', title: 'Events', icon: eventsIcon, Page: EventsPage },
  { path: '/alerts', title: 'Alerts', icon: alertsIcon, Page: AlertsPage },
  { path: '/incidents', title: 'Incidents', icon: incidentsIcon, Page: IncidentsPage },
  { path: '/reports', title: 'Reports', icon: reportsIcon, Page: ReportsPage },
  { path: '/administration', title: 'Administration', icon: administrationIcon, Page: AdministrationPage, adminOnly: true },
  { path: '/not_found', title:'404 Page Not Found', icon:administrationIcon, Page:not_found}
]

export default function App() {
  const [user, setUser] = useState<User | null>()
  const [sessionError, setSessionError] = useState('')
  const [signingOut, setSigningOut] = useState(false)

  // Restore the current user session
  useEffect(() => {
    const controller = new AbortController()
    void get_user_info(controller.signal).then(currentUser => {
      if (!controller.signal.aborted) setUser(currentUser)
    }).catch((error: unknown) => {
      if (controller.signal.aborted) return
      setSessionError(error instanceof Error ? error.message : 'Could not check your session.')
      setUser(null)
    })
    return () => controller.abort()
  }, [])

  function handleLogin(currentUser: User) {
    setSessionError('')
    setUser(currentUser)
  }

  // Sign out and update the local session
  async function handleLogout() {
    setSigningOut(true)
    setSessionError('')
    try {
      await get_user_logout()
      setUser(null)
    } catch (error) {
      setSessionError(error instanceof Error ? error.message : 'Could not sign out.')
    } finally {
      setSigningOut(false)
    }
  }

  if (user === undefined) return <p role="status">Checking your session…</p>

  const isAdmin = user?.role === 'ADMIN'

  return (
    <Routes>
      <Route path="/" element={user ? <Navigate to="/dashboard" replace /> : (
        <>
          {sessionError && <p role="alert">{sessionError}</p>}
          <Login c_user={handleLogin} />
        </>
      )} />
      {pages.map(({ path, title, icon, Page, adminOnly }) => (
        <Route key={path} path={path} element={user ? (
          <MainPageLayout title={title} icon={icon} isAdmin={isAdmin}
            signingOut={signingOut} onSignOut={handleLogout}>
            {sessionError && <p role="alert">{sessionError}</p>}
            {adminOnly && !isAdmin ? <p role="alert">Administrator access is required.</p> : <Page />}
          </MainPageLayout>
        ) : <Navigate to="/" replace />} />
      ))}
      <Route path="*" element={<Navigate to={user ? '/not_found' : '/'} replace />} />
    </Routes>
  )
}
