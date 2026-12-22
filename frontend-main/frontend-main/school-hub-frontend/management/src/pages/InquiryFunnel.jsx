import { useEffect, useState } from 'react'
import styles from './EnrollmentAnalytics.module.css'
import { GroupedBars, HBars, pct } from '../components/charts'
import { getInquiryAnalytics } from '../api/analytics'

const SOURCE = { WEBSITE: 'Website', WALK_IN: 'Walk-in', PHONE: 'Phone', REFERRAL: 'Referral', SOCIAL: 'Social media', OTHER: 'Other' }
const SERIES = [
  { key: 'received', label: 'Enquiries', color: '#2a78d6' },
  { key: 'admitted', label: 'Admitted', color: '#1baf7a' },
]
const yearLabel = y => `${y}-${String((y + 1) % 100).padStart(2, '0')}`

function Kpi({ label, value, sub, color }) {
  return (
    <div className={`kpi-card ${styles.miniKpi} ${color ? styles[`kpi_${color}`] : ''}`}>
      <div className="kpi-label">{label}</div>
      <div className={styles.miniKpiValue}>{value}</div>
      {sub && <div className={styles.kpiSub}>{sub}</div>}
    </div>
  )
}

/** Enrollment Analytics → Enquiries: funnel and conversion for the year the children are applying for. */
export default function InquiryFunnel({ thisYear }) {
  const [year, setYear] = useState(yearLabel(thisYear))
  const [data, setData] = useState(null)
  const [error, setError] = useState(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    setLoading(true); setError(null)
    getInquiryAnalytics(year).then(setData).catch(e => setError(e.message)).finally(() => setLoading(false))
  }, [year])

  const s = data?.summary
  return (
    <div>
      <div className={styles.filterRow}>
        <select className="filter-select" value={year} onChange={e => setYear(e.target.value)} aria-label="Enquiries for academic year">
          {[thisYear - 1, thisYear, thisYear + 1].map(yearLabel).map(y => <option key={y} value={y}>Applying for AY {y.replace('-', '–')}</option>)}
        </select>
      </div>
      {error && <div className="card" style={{ color: 'var(--red)' }}>⚠ Couldn't load enquiry figures: {error}</div>}
      {loading && !data && <div className="card" style={{ color: 'var(--ink-muted)' }}>Loading…</div>}
      {data && (
        <div style={{ opacity: loading ? 0.6 : 1 }}>
          <div className={styles.kpiRow}>
            <Kpi label="Enquiries" value={s.received.toLocaleString('en-IN')} sub={`${s.open} still open · ${s.lost} lost`} />
            <Kpi label="Admitted" value={s.admitted.toLocaleString('en-IN')} sub={`conversion ${pct(s.conversionPct)}`} color={s.admitted ? 'green' : ''} />
            <Kpi label="Days to Admit" value={s.avgDaysToAdmit == null ? '—' : s.avgDaysToAdmit} sub="average, enquiry to admission" />
            <Kpi label="Follow-ups Overdue" value={s.overdueFollowUps} sub={`${s.dueToday} due today · ${s.unassigned} unassigned`}
              color={s.overdueFollowUps ? 'red' : 'green'} />
          </div>

          <div className={styles.twoCol}>
            <div className="card">
              <div className={styles.cardTitle}>Funnel</div>
              <div className={styles.cardSub}>How far enquiries got (the furthest step each one reached)</div>
              <HBars format={v => `${v}`} rows={data.funnel.map(f => ({ label: f.label, value: f.count, sub: f.pctOfReceived == null ? '' : pct(f.pctOfReceived) }))} />
            </div>
            <div className="card">
              <div className={styles.cardTitle}>Conversion by Source</div>
              <div className={styles.cardSub}>Admitted ÷ enquiries from each channel</div>
              <div className="table-wrap">
                <table>
                  <thead><tr><th>Source</th><th>Enquiries</th><th>Admitted</th><th>Lost</th><th>Conversion</th></tr></thead>
                  <tbody>
                    {data.bySource.length === 0 && <tr><td colSpan={5}><div className="empty-state"><div className="empty-title">No enquiries for this year yet.</div></div></td></tr>}
                    {data.bySource.map(r => (
                      <tr key={r.source}><td style={{ fontWeight: 600 }}>{SOURCE[r.source] || r.source}</td><td>{r.received}</td><td>{r.admitted}</td><td>{r.lost}</td><td>{pct(r.conversionPct)}</td></tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          </div>

          <div className={styles.twoCol} style={{ marginTop: 16 }}>
            <div className="card">
              <div className={styles.cardTitle}>Enquiries and Admissions by Month</div>
              <div className={styles.cardSub}>When enquiries arrived and when they turned into admissions</div>
              <GroupedBars integer format={v => v} formatTip={v => `${v}`} series={SERIES}
                data={data.months.map(m => ({ label: m.label.split(' ')[0], values: { received: m.received, admitted: m.admitted }, extra: [['Month', m.label]] }))} />
            </div>
            <div className="card">
              <div className={styles.cardTitle}>Why Enquiries Were Lost</div>
              <div className={styles.cardSub}>Reason recorded by the admissions office</div>
              <HBars format={v => `${v}`} color="#eb6834" rows={data.lostReasons.map(r => ({ label: r.name, value: r.count }))} />
            </div>
          </div>
          <ul className={styles.notes}>{data.notes.map(n => <li key={n}>{n}</li>)}</ul>
        </div>
      )}
    </div>
  )
}
