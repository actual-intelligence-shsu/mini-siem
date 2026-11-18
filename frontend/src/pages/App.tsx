import {useEffect, useState} from 'react'
import MainPageLayout from '../MainPageLayout'
import homeIcon from '../assets/home_icon.svg'
import eventsIcon from '../assets/events_icon.svg'
import alerts_Icon from '../assets/alerts_icon.svg'
import incidentsIcon from '../assets/incidents_icon.svg'
import reportsIcon from '../assets/reports_icon.svg'
import administrationIcon from '../assets/administration_icon.svg'
import DashboardPage from './DashboardPage'
import EventsPage from './EventsPage'
import AlertsPage from './AlertsPage'
import IncidentsPage from './IncidentsPage'
import ReportsPage from './ReportsPage'
import AdministrationPage from './AdministrationPage'

const pages = [
  {hash: '#dashboard', title: 'Dashboard', icon: homeIcon, Page: DashboardPage},
  {hash: '#events', title: 'Events', icon: eventsIcon, Page: EventsPage},
  {hash: '#alerts', title: 'Alerts', icon: alerts_Icon, Page: AlertsPage},
  {hash: '#incidents', title: 'Incidents', icon: incidentsIcon, Page: IncidentsPage},
  {hash: '#reports', title: 'Reports', icon: reportsIcon, Page: ReportsPage},
  {hash: '#administration', title: 'Administration', icon: administrationIcon, Page: AdministrationPage}
]

export default function App() {
 const [hash, setHash] = useState(() => window.location.hash)
 useEffect(() => {
  function handleNavigation() {
    setHash(window.location.hash)
  }

  window.addEventListener('hashchange', handleNavigation)
  return () => {
    window.removeEventListener('hashchange', handleNavigation)
  }
  }, [])

  const {title, icon, Page} = pages.find(page => page.hash === hash) ?? pages[0]
  return (
        <MainPageLayout title={title} icon={icon}>
      <Page />
    </MainPageLayout>
  )
}


