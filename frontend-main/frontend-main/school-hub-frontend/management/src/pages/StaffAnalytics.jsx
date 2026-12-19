import { useEffect, useMemo, useState } from 'react'
import styles from './EnrollmentAnalytics.module.css'
import { GroupedBars, HBars, SegmentBar, pct } from '../components/charts'
import { getStaffAnalytics, STAFF_EXIT_REASON_LABEL } from '../api/analytics'

// categorical slots 1-2 (validated pair), same as the rest of the portal
const TYPE_PARTS = [
  { key: 'teaching',    label: 'Teaching',     color: '#2a78d6' },
  { key: 'nonTeaching', label: 'Non-teaching', color: '#eb6834' },
]
const MOVE_SERIES = [
  { key: 'joined', label: 'Joined', color: '#2a78d6' },
  { key: 'left',   label: 'Left',   color: '#eb6834' },
]
const count = n => (n ?? 0).toLocaleString('en-IN')
const signed = n => `${n > 0 ? '+' : n < 0 ? '−' : ''}${Math.abs(n).toLocaleString('en-IN')}`
const day = d => d ? new Date(d).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '—'
const yearLabel = y => `${y}-${String((y + 1) % 100).padStart(2, '0')}`
const currentStartYear = () => { const t = new Date(); return t.getMonth() >= 3 ? t.getFullYear() : t.getFullYear() - 1 }

function downloadCsv(name, header, rows) {
  const esc = v => `"${String(v ?? '').replace(/"/g, '""')}"`
  const a = document.createElement('a')
  a.href = URL.createObjectURL(new Blob([[header, ...rows].map(r => r.map(esc).join(',')).join('\n')], { type: 'text/csv' }))
  a.download = name; a.click(); URL.revokeObjectURL(a.href)
}

function Kpi({ label, value, sub, color }) {
  return (
    <div className={`kpi-card ${styles.miniKpi} ${color ? styles[`kpi_${color}`] : ''}`}>
      <div className="kpi-label">{label}</div>
      <div className={styles.miniKpiValue}>{value}</div>
      {sub && <div className={styles.kpiSub}>{sub}</div>}
    </div>
  )
}

export default function StaffAnalytics() {
  const thisYear = currentStartYear()
  const [tab, setTab] = useState('overview')
  const [year, setYear] = useState(yearLabel(thisYear))
  const [data, setData] = useState(null)
  const [error, setError] = useState(null)
  const [loading, setLoading] = useState(true)
  const [type, setType] = useState('ALL')
  const [dept, setDept] = useState('ALL')
  const [status, setStatus] = useState('ALL')
  const [search, setSearch] = useState('')

  useEffect(() => {
    setLoading(true); setError(null)
    getStaffAnalytics(year).then(setData).catch(e => setError(e.message)).finally(() => setLoading(false))
  }, [year])

  const sm = data?.summary
  const pastMonths = useMemo(() => (data?.months || []).filter(m => m.past), [data])
  const rows = useMemo(() => {
    const q = search.trim().toLowerCase()
    return (data?.staff || []).filter(s => (type === 'ALL' || s.staffType === type) && (dept === 'ALL' || s.department === dept)
      && (status === 'ALL' || (status === 'JOINED' ? s.joinedThisYear : status === 'LEFT' ? s.leftThisYear : s.status === 'ACTIVE'))
      && (!q || `${s.name} ${s.employeeCode} ${s.designation}`.toLowerCase().includes(q)))
  }, [data, type, dept, status, search])
  const yearOptions = [thisYear - 2, thisYear - 1, thisYear].map(yearLabel)
  const since = data?.yearComplete ? 'in the year' : 'since 1 April'

  const exportStaff = () => downloadCsv(`staff-${data.academicYear}.csv`,
    ['Employee code', 'Name', 'Type', 'Department', 'Designation', 'Gender', 'Joined', 'Left on', 'Reason', 'Status', 'Tenure (years)'],
    rows.map(s => [s.employeeCode, s.name, s.staffType === 'TEACHING' ? 'Teaching' : 'Non-teaching', s.department, s.designation,
      s.gender, s.joiningDate, s.exitDate, STAFF_EXIT_REASON_LABEL[s.exitReason] || '', s.status, s.tenureYears]))

  return (
    <div>
      <div className="page-header">
        <div>
          <div className="page-title">Staff Analytics</div>
          <div className="page-sub">Headcount, students per teacher, joiners and leavers · Read-only{data ? ` · as of ${day(data.asOf)}` : ''}</div>
        </div>
        {data && <button className="btn-secondary" onClick={exportStaff}>⬇ Export Staff List</button>}
      </div>

      <div className={styles.filterRow}>
        <select className="filter-select" value={year} onChange={e => setYear(e.target.value)} aria-label="Academic year">
          {yearOptions.map(y => <option key={y} value={y}>AY {y.replace('-', '–')}</option>)}
        </select>
      </div>

      <div className="tab-bar">
        {[['overview', '📈 Overview'], ['directory', '🗂 Directory & Movement']]
          .map(([id, label]) => <button key={id} className={`tab-btn ${tab === id ? 'active' : ''}`} onClick={() => setTab(id)}>{label}</button>)}
      </div>

      {error && <div className="card" style={{ color: 'var(--red)' }}>⚠ Couldn't load staff analytics: {error}</div>}
      {loading && !data && <div className="card" style={{ color: 'var(--ink-muted)' }}>Loading…</div>}

      {tab === 'overview' && data && (
        <div style={{ opacity: loading ? 0.6 : 1 }}>
          <div className={styles.kpiRow}>
            <Kpi label="Staff Headcount" value={count(sm.headcount)}
              sub={`${count(sm.teaching)} teaching · ${count(sm.nonTeaching)} non-teaching · ${signed(sm.headcount - sm.headcountYearAgo)} vs a year earlier`} />
            <Kpi label="Students per Teacher" value={sm.studentsPerTeacher == null ? '—' : `${sm.studentsPerTeacher} : 1`}
              sub={`${count(sm.studentsOnRoll)} students on roll ÷ ${count(sm.teaching)} teachers`}
              color={sm.studentsPerTeacher == null ? '' : sm.studentsPerTeacher > 30 ? 'red' : sm.studentsPerTeacher > 25 ? 'orange' : 'green'} />
            <Kpi label="Joined" value={count(sm.joined)} sub={since} color={sm.joined ? 'green' : ''} />
            <Kpi label="Left" value={count(sm.left)} sub={`${since} · attrition ${pct(sm.attritionPct)} of ${count(sm.openingHeadcount)}`}
              color={sm.left ? 'orange' : ''} />
          </div>

          <div className={styles.twoCol}>
            <div className="card">
              <div className={styles.cardTitle}>Headcount by Department</div>
              <div className={styles.cardSub}>Staff on the roll today, teaching and non-teaching</div>
              <HBars format={v => `${v}`} rows={data.byDepartment.map(d => ({ label: d.name, value: d.total,
                sub: d.teaching && d.nonTeaching ? `${d.teaching} teaching, ${d.nonTeaching} non-teaching` : d.teaching ? '' : 'non-teaching' }))} />
            </div>
            <div className="card">
              <div className={styles.cardTitle}>Teaching vs Non-teaching</div>
              <div className={styles.cardSub}>Average tenure {sm.avgTenureYears == null ? '—' : `${sm.avgTenureYears} years`} · {count(sm.female)} women, {count(sm.male)} men{sm.otherGender ? `, ${sm.otherGender} other` : ''}</div>
              <SegmentBar empty="No staff on record." parts={TYPE_PARTS.map(p => ({ label: p.label, value: sm[p.key], color: p.color }))} />
              <div style={{ marginTop: 18 }}>
                <div className={styles.cardSub} style={{ marginBottom: 4 }}>By designation</div>
                <HBars format={v => `${v}`} rows={data.byDesignation.slice(0, 8).map(d => ({ label: d.name, value: d.total }))} />
              </div>
            </div>
          </div>

          <div className="card" style={{ marginTop: 16 }}>
            <div className={styles.cardTitle}>Joined vs Left by Month</div>
            <div className={styles.cardSub}>Hover a month for the headcount at month end{pastMonths.some(m => m.partial) ? ' · * = month so far' : ''}</div>
            <GroupedBars integer format={v => v} formatTip={v => `${v}`} series={MOVE_SERIES}
              data={pastMonths.map(m => ({ label: m.label.split(' ')[0] + (m.partial ? '*' : ''), values: { joined: m.joined, left: m.left },
                extra: [['Headcount at month end', count(m.headcountAtEnd)]] }))} />
          </div>
        </div>
      )}

      {tab === 'directory' && data && (
        <div style={{ opacity: loading ? 0.6 : 1 }}>
          <div className={styles.twoCol}>
            <div className="card">
              <div className={styles.cardTitle}>Why Staff Left</div>
              <div className={styles.cardSub}>{since} · reason recorded by the admin</div>
              <HBars format={v => `${v}`} color="#eb6834"
                rows={data.leaversByReason.map(r => ({ label: STAFF_EXIT_REASON_LABEL[r.reason] || r.reason, value: r.count }))} />
            </div>
            <div className="card">
              <div className={styles.cardTitle}>Movement</div>
              <div className={styles.cardSub}>{since}</div>
              <HBars format={v => `${v}`} rows={[
                { label: 'On staff at the start', value: sm.openingHeadcount },
                { label: 'Joined', value: sm.joined },
                { label: 'Left', value: sm.left },
                { label: 'On staff now', value: sm.headcount },
              ]} />
            </div>
          </div>

          <div className="card" style={{ marginTop: 16 }}>
            <div className={styles.sectionRow}>
              <div>
                <div className={styles.cardTitle}>Staff Directory</div>
                <div className={styles.cardSub}>Everyone on staff now, plus anyone who left {since} · maintained in the Admin portal</div>
              </div>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                <input className="search-input" placeholder="Search…" value={search} onChange={e => setSearch(e.target.value)} aria-label="Search staff" style={{ minWidth: 160 }} />
                <select className="filter-select" value={type} onChange={e => setType(e.target.value)} aria-label="Type">
                  <option value="ALL">All types</option><option value="TEACHING">Teaching</option><option value="NON_TEACHING">Non-teaching</option>
                </select>
                <select className="filter-select" value={dept} onChange={e => setDept(e.target.value)} aria-label="Department">
                  <option value="ALL">All departments</option>
                  {[...new Set(data.staff.map(s => s.department))].sort().map(d => <option key={d} value={d}>{d}</option>)}
                </select>
                <select className="filter-select" value={status} onChange={e => setStatus(e.target.value)} aria-label="Status">
                  <option value="ALL">Everyone</option><option value="ACTIVE">On staff</option><option value="JOINED">Joined {since}</option><option value="LEFT">Left {since}</option>
                </select>
                <button className="btn-secondary" onClick={exportStaff}>⬇ Export</button>
              </div>
            </div>
            <div className="table-wrap">
              <table>
                <thead><tr><th>Code</th><th>Name</th><th>Type</th><th>Department</th><th>Designation</th><th>Joined</th><th>Tenure</th><th>Status</th></tr></thead>
                <tbody>
                  {rows.length === 0 && <tr><td colSpan={8}><div className="empty-state"><div className="empty-title">No staff match.</div></div></td></tr>}
                  {rows.map(s => (
                    <tr key={s.staffId}>
                      <td style={{ fontFamily: 'monospace', fontSize: 12 }}>{s.employeeCode}</td>
                      <td style={{ fontWeight: 600, whiteSpace: 'nowrap' }}>{s.name}</td>
                      <td>{s.staffType === 'TEACHING' ? 'Teaching' : 'Non-teaching'}</td>
                      <td>{s.department}</td>
                      <td>{s.designation}</td>
                      <td style={{ whiteSpace: 'nowrap' }}>{day(s.joiningDate)}</td>
                      <td className={styles.num}>{s.tenureYears} y</td>
                      <td>{s.status === 'LEFT'
                        ? <span className="badge muted" title={STAFF_EXIT_REASON_LABEL[s.exitReason]}>Left {day(s.exitDate)}</span>
                        : s.joinedThisYear ? <span className="badge green">New</span> : <span className="badge blue">On staff</span>}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {data && data.notes.length > 0 && <ul className={styles.notes}>{data.notes.map(n => <li key={n}>{n}</li>)}</ul>}
    </div>
  )
}
