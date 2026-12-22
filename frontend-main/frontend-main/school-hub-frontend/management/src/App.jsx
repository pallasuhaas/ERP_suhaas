import { useState } from 'react'
import MgmtLogin from './components/MgmtLogin'
import MgmtSidebar from './components/MgmtSidebar'
import MgmtHeader from './components/MgmtHeader'
import ExecDashboard from './pages/ExecDashboard'
import FeeAnalytics from './pages/FeeAnalytics'
import TransportAnalytics from './pages/TransportAnalytics'
import EnrollmentAnalytics from './pages/EnrollmentAnalytics'
import Exceptions from './pages/Exceptions'
import StaffAnalytics from './pages/StaffAnalytics'
import Documents from './pages/Documents'
import Settings from './pages/Settings'
import styles from './App.module.css'

const PAGES = {
  dashboard:  ExecDashboard,
  fee:        FeeAnalytics,
  transport:  TransportAnalytics,
  enrollment: EnrollmentAnalytics,
  exceptions: Exceptions,
  staff:      StaffAnalytics,
  documents:  Documents,
  settings:   Settings,
}

// Pages that read real data from the backend. The header says "Data not connected yet" on the rest (BUG-024).
const CONNECTED_PAGES = ['dashboard', 'fee', 'transport', 'enrollment', 'staff', 'exceptions', 'documents']

const PAGE_TITLES = {
  dashboard: 'Executive Dashboard',
  fee:       'Fee Analytics',
  transport: 'Transport Analytics',
  enrollment: 'Enrollment Analytics',
  exceptions: 'Exceptions',
  staff:      'Staff Analytics',
  documents: 'Documents & Reports',
  settings:  'Settings',
}

export default function App() {
  const [loggedIn, setLoggedIn] = useState(false)
  const [currentPage, setCurrentPage] = useState('dashboard')

  function handleNavigate(page) {
    if (page === '__logout__') { setLoggedIn(false); setCurrentPage('dashboard'); return }
    setCurrentPage(page)
  }

  if (!loggedIn) return <MgmtLogin onLogin={() => setLoggedIn(true)} />

  const PageComponent = PAGES[currentPage] ?? ExecDashboard

  return (
    <div className={styles.shell}>
      <MgmtSidebar currentPage={currentPage} onNavigate={handleNavigate} />
      <div className={styles.body}>
        <MgmtHeader title={PAGE_TITLES[currentPage]} onNavigate={handleNavigate}
          connected={CONNECTED_PAGES.includes(currentPage)} />
        <main className={styles.main}>
          <PageComponent onNavigate={handleNavigate} />
        </main>
      </div>
    </div>
  )
}
