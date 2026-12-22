import { useEffect, useState } from 'react'
import AdminLogin from './components/AdminLogin'
import AdminSidebar from './components/AdminSidebar'
import AdminHeader from './components/AdminHeader'
import ErrorBoundary from './components/ErrorBoundary'
import Dashboard from './pages/Dashboard'
import Students from './pages/Students'
import Inquiries from './pages/Inquiries'
import Staff from './pages/Staff'
import Finance from './pages/Finance'
import Transport from './pages/Transport'
import Communication from './pages/Communication'
import Settings from './pages/Settings'
import styles from './App.module.css'

const PAGES = {
  dashboard:     Dashboard,
  inquiries:     Inquiries,
  students:      Students,
  staff:         Staff,
  finance:       Finance,
  transport:     Transport,
  communication: Communication,
  settings:      Settings,
}

const PAGE_TITLES = {
  dashboard:     'Dashboard',
  inquiries:     'Admission Enquiries',
  students:      'Student Management',
  staff:         'Staff',
  finance:       'Finance',
  transport:     'Transport',
  communication: 'Communication',
  settings:      'Settings',
}

export default function App() {
  const [loggedIn, setLoggedIn] = useState(false)
  const [currentPage, setCurrentPage] = useState('dashboard')
  const [navOpen, setNavOpen] = useState(false)
  // details handed from an enquiry to the Add Student form ("Convert to admission")
  const [admissionPrefill, setAdmissionPrefill] = useState(null)   // the menu drawer on phones and tablets (< 900px)

  useEffect(() => {
    if (!navOpen) return
    const onKey = e => { if (e.key === 'Escape') setNavOpen(false) }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [navOpen])

  function handleNavigate(page, opts) {
    setNavOpen(false)
    if (opts?.prefill) setAdmissionPrefill(opts.prefill)
    if (page === '__logout__') { setLoggedIn(false); setCurrentPage('dashboard'); return }
    setCurrentPage(page)
  }

  if (!loggedIn) return <AdminLogin onLogin={() => setLoggedIn(true)} />

  const PageComponent = PAGES[currentPage] ?? Dashboard

  return (
    <div className={styles.shell}>
      <AdminSidebar currentPage={currentPage} onNavigate={handleNavigate} open={navOpen} onClose={() => setNavOpen(false)} />
      {navOpen && <div className={styles.overlay} onClick={() => setNavOpen(false)} aria-hidden="true" />}
      <div className={styles.body}>
        <AdminHeader title={PAGE_TITLES[currentPage]} onNavigate={handleNavigate} onMenu={() => setNavOpen(true)} />
        <main className={styles.main}>
          <ErrorBoundary key={currentPage}>
            <PageComponent onNavigate={handleNavigate}
              {...(currentPage === 'students' ? { prefill: admissionPrefill, onPrefillUsed: () => setAdmissionPrefill(null) } : {})} />
          </ErrorBoundary>
        </main>
      </div>
    </div>
  )
}
