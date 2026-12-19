import { useEffect, useState } from 'react'
import styles from './ExecDashboard.module.css'
import { GroupedBars, inr, inrShort, pct } from '../components/charts'
import { getFeeAnalytics, getEnrollmentAnalytics, getExceptions, getStaffAnalytics, getStudents, getVehicles, getAssignments } from '../api/analytics'

const SERIES = [
  { key: 'expected',  label: 'Expected (due)', color: 'var(--reference, #c9c7bd)' },
  { key: 'collected', label: 'Collected',      color: 'var(--series-1, #2a78d6)' },
]

export default function ExecDashboard({ onNavigate }) {
  const [year, setYear] = useState('')
  const [fee, setFee] = useState(null)
  const [feeError, setFeeError] = useState(null)
  const [students, setStudents] = useState(null)
  const [transport, setTransport] = useState(null)
  const [exceptions, setExceptions] = useState(null)
  const [staff, setStaff] = useState(null)

  useEffect(() => {
    getFeeAnalytics(year).then(d => { setFee(d); if (!year) setYear(d.academicYear) }).catch(e => setFeeError(e.message))
  }, [year])
  useEffect(() => {
    // students on roll today (left and archived students excluded) + change since the start of the year
    getEnrollmentAnalytics().then(d => setStudents(d.summary)).catch(() =>
      getStudents().then(list => setStudents({ strength: list.filter(s => s.status === 'ACTIVE').length })).catch(() => setStudents(undefined)))
    getExceptions().then(d => setExceptions(d.summary)).catch(() => setExceptions(undefined))
    getStaffAnalytics().then(d => setStaff(d.summary)).catch(() => setStaff(undefined))
    Promise.all([getVehicles(), getAssignments()]).then(([vehicles, assignments]) => {
      const active = vehicles.filter(v => v.status === 'ACTIVE')
      const capacity = active.reduce((a, v) => a + (v.capacity || 0), 0)
      const today = new Date().toISOString().slice(0, 10)
      const riding = assignments.filter(a => !a.effectiveTo || a.effectiveTo >= today).length
      setTransport({ capacity, riding, pct: capacity ? (riding / capacity) * 100 : null, vehicles: active.length })
    }).catch(() => setTransport(undefined))
  }, [])

  const sm = fee?.summary
  const collectedPct = sm && sm.target ? (sm.collected / sm.target) * 100 : null
  const KPIS = [
    { label: 'Fee Target (AY)', icon: '🎯', color: 'purple', value: sm ? inrShort(sm.target) : null, sub: sm && `${inr(sm.gross)} gross − ${inrShort(sm.discount)} discounts` },
    { label: 'Collected (AY)', icon: '✅', color: 'green', value: sm ? inrShort(sm.collected) : null, sub: sm && `${pct(sm.collectionRatePct)} of fees due so far` },
    { label: 'Outstanding', icon: '⏳', color: 'orange', value: sm ? inrShort(sm.outstanding) : null, sub: sm && `${inrShort(sm.overdueAmount)} overdue · ${sm.overdueInvoices} invoices` },
    { label: 'Transport Utilisation', icon: '🚌', color: 'blue', value: transport?.pct != null ? pct(transport.pct) : transport === undefined ? '—' : null,
      sub: transport && `${transport.riding} riders / ${transport.capacity} seats · ${transport.vehicles} vehicles` },
    { label: 'Total Students', icon: '👥', color: 'teal', value: students != null ? students.strength.toLocaleString('en-IN') : students === undefined ? '—' : null,
      sub: students?.admissions != null ? `on roll · +${students.admissions} admitted, −${students.leavers} left this AY` : 'on roll (excludes left and archived)' },
    { label: 'Teaching Staff', icon: '🧑‍🏫', color: 'purple', value: staff != null ? staff.teaching.toLocaleString('en-IN') : staff === undefined ? '—' : null,
      sub: staff && (staff.studentsPerTeacher != null ? `${staff.studentsPerTeacher} students per teacher · ${staff.headcount} staff in all` : `${staff.headcount} staff in all`) },
  ]
  const r = 30, circ = 2 * Math.PI * r

  return (
    <div>
      <div className="page-header">
        <div>
          <div className="page-title">Executive Dashboard</div>
          <div className="page-sub">Top-level KPIs at a glance{fee ? ` · as of ${new Date(fee.asOf).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })}` : ''}</div>
        </div>
        <select className="filter-select" value={year} onChange={e => setYear(e.target.value)} aria-label="Academic year">
          {(fee?.academicYears || [year]).filter(Boolean).map(y => <option key={y} value={y}>AY {y.replace('-', '–')}</option>)}
        </select>
      </div>

      {feeError && <div className="card" style={{ color: 'var(--red)', marginBottom: 16 }}>⚠ Couldn't load fee figures: {feeError}</div>}

      {exceptions && exceptions.total > 0 && (
        <button className={styles.alertStrip} onClick={() => onNavigate('exceptions')}>
          <span aria-hidden="true">🚩</span>
          <span><b>{exceptions.total} {exceptions.total === 1 ? 'item needs' : 'items need'} attention</b>
            {' · '}{exceptions.high} high priority · {inrShort(exceptions.amountAtRisk)} overdue fees at risk
            {exceptions.checksUnavailable ? ` · ${exceptions.checksUnavailable} checks couldn't run` : ''}</span>
          <span className={styles.quickArrow}>Review →</span>
        </button>
      )}

      <div className={styles.kpiGrid}>
        {KPIS.map(k => (
          <div key={k.label} className={`kpi-card ${styles.kpiCard} ${styles[`kpi_${k.color}`]}`}>
            <div className={styles.kpiTop}>
              <span className={styles.kpiLabel}>{k.label}</span>
              <div className={`${styles.kpiIcon} ${styles[`icon_${k.color}`]}`}>{k.icon}</div>
            </div>
            <div className={styles.kpiValue}>{k.value ?? '…'}</div>
            <div className={styles.kpiApi}>{k.sub || ' '}</div>
          </div>
        ))}
      </div>

      <div className={styles.chartsRow}>
        <div className="card">
          <div className={styles.chartHead}>
            <div>
              <div className={styles.chartTitle}>Monthly Collection Trend</div>
              <div className={styles.chartSub}>Fees falling due each month vs collected · hover a month for outstanding</div>
            </div>
          </div>
          {fee
            ? <GroupedBars series={SERIES} height={190}
                data={fee.monthly.map(m => ({ label: m.label.split(' ')[0], dim: !m.past,
                  values: { expected: m.expected, collected: m.collected }, extra: [['Outstanding', inr(m.outstanding)]] }))} />
            : <div style={{ color: 'var(--ink-muted)', padding: 24 }}>{feeError ? '—' : 'Loading…'}</div>}
        </div>

        <div className={styles.rightCol}>
          <div className="card">
            <div className={styles.chartTitle} style={{ marginBottom: 14 }}>% of Fee Target Collected</div>
            <div className={styles.donutWrap}>
              <svg viewBox="0 0 80 80" className={styles.donut} role="img" aria-label={`${collectedPct?.toFixed(0) ?? '—'}% of fee target collected`}>
                <circle cx="40" cy="40" r={r} fill="none" stroke="var(--surface2)" strokeWidth="10" />
                <circle cx="40" cy="40" r={r} fill="none" stroke="var(--accent)" strokeWidth="10"
                  strokeDasharray={`${((collectedPct || 0) / 100) * circ} ${circ}`} strokeLinecap="round" transform="rotate(-90 40 40)" />
              </svg>
              <div className={styles.donutCenter}>
                <div className={styles.donutValue}>{collectedPct == null ? '—' : `${Math.round(collectedPct)}%`}</div>
                <div className={styles.donutSub}>collected</div>
              </div>
            </div>
            <div className={styles.progressNote}>
              {sm ? `${inr(sm.collected)} of ${inr(sm.target)} · projected ${inrShort(sm.projectedYearEnd)} by year end` : 'Loading…'}
            </div>
          </div>

          <div className="card" style={{ marginTop: 16 }}>
            <div className={styles.chartTitle} style={{ marginBottom: 12 }}>Quick Navigation</div>
            {[
              { label: 'Fee Forecasting',  icon: '📊', page: 'fee' },
              { label: 'Route Performance',icon: '🗺️', page: 'transport' },
              { label: 'Enrollment & Class Strength', icon: '🎓', page: 'enrollment' },
              { label: 'Staff & students per teacher', icon: '🧑‍🏫', page: 'staff' },
              { label: 'Exceptions to review', icon: '🚩', page: 'exceptions' },
              { label: 'Document Library', icon: '📂', page: 'documents' },
            ].map(q => (
              <button key={q.label} className={styles.quickRow} onClick={() => onNavigate(q.page)}>
                <span>{q.icon}</span>
                <span>{q.label}</span>
                <span className={styles.quickArrow}>→</span>
              </button>
            ))}
          </div>
        </div>
      </div>
    </div>
  )
}
