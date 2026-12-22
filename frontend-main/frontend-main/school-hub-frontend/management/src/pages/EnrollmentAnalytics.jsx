import { useEffect, useMemo, useState } from 'react'
import styles from './EnrollmentAnalytics.module.css'
import { GroupedBars, HBars, LineChart, MultiLine, SegmentBar, StackBars, pct } from '../components/charts'
import { getEnrollmentAnalytics, EXIT_REASON_LABEL } from '../api/analytics'
import InquiryFunnel from './InquiryFunnel'

// categorical slots 1-3 (validated all-pairs); "last year" uses the light step of the same blue ramp
const GENDER_SERIES = [
  { key: 'boys',  label: 'Boys',  color: '#2a78d6' },
  { key: 'girls', label: 'Girls', color: '#eb6834' },
  { key: 'other', label: 'Other', color: '#1baf7a' },
]
const MOVE_SERIES = [
  { key: 'admissions', label: 'Admissions', color: '#2a78d6' },
  { key: 'leavers',    label: 'Leavers',    color: '#eb6834' },
]
const FLAG = {
  OVER:        { label: 'Over capacity', badge: 'red' },
  FULL:        { label: 'Full',          badge: 'orange' },
  UNDER:       { label: 'Under-filled',  badge: 'orange' },
  OK:          { label: 'OK',            badge: 'green' },
  NO_CAPACITY: { label: 'No capacity set', badge: 'muted' },
}
const count = n => (n ?? 0).toLocaleString('en-IN')
const signed = n => n == null ? '—' : `${n > 0 ? '+' : n < 0 ? '−' : ''}${Math.abs(n).toLocaleString('en-IN')}`
const day = d => d ? new Date(d).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '—'

function currentAcademicYear() {
  const t = new Date(), start = t.getMonth() >= 3 ? t.getFullYear() : t.getFullYear() - 1
  return start
}
const yearLabel = y => `${y}-${String((y + 1) % 100).padStart(2, '0')}`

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

function Table({ cols, rows, empty = 'No records.' }) {
  return (
    <div className="table-wrap">
      <table>
        <thead><tr>{cols.map(c => <th key={c}>{c}</th>)}</tr></thead>
        <tbody>{rows.length ? rows : <tr><td colSpan={cols.length}><div className="empty-state"><div className="empty-title">{empty}</div></div></td></tr>}</tbody>
      </table>
    </div>
  )
}

export default function EnrollmentAnalytics() {
  const thisYear = currentAcademicYear()
  const [tab, setTab] = useState('overview')
  const [year, setYear] = useState(yearLabel(thisYear))
  const [data, setData] = useState(null)
  const [error, setError] = useState(null)
  const [loading, setLoading] = useState(true)
  const [gradeFilter, setGradeFilter] = useState('ALL')
  const [flagFilter, setFlagFilter] = useState('ALL')

  useEffect(() => {
    setLoading(true); setError(null)
    getEnrollmentAnalytics(year).then(setData).catch(e => setError(e.message)).finally(() => setLoading(false))
  }, [year])

  const sm = data?.summary
  const pastMonths = useMemo(() => (data?.months || []).filter(m => m.past), [data])
  const classRows = useMemo(() => (data?.classes || [])
    .filter(c => (gradeFilter === 'ALL' || c.gradeLevel === gradeFilter) && (flagFilter === 'ALL' || c.flag === flagFilter)), [data, gradeFilter, flagFilter])
  const yearOptions = [thisYear - 2, thisYear - 1, thisYear].map(yearLabel)
  const partial = pastMonths.find(m => m.partial)
  const prevLabel = data ? `AY ${data.previousAcademicYear.replace('-', '–')}` : 'Last year'
  const thisLabel = data ? `AY ${data.academicYear.replace('-', '–')}` : 'This year'
  const topReason = data?.leaversByReason[0]

  const exportClasses = () => downloadCsv(`class-strength-${data.academicYear}.csv`,
    ['Grade', 'Section', 'Boys', 'Girls', 'Other', 'Total', 'Capacity', 'Fill %', 'Status'],
    data.classes.map(c => [c.gradeLevel, c.section, c.boys, c.girls, c.other, c.total, c.capacity ?? '', c.fillPct ?? '', FLAG[c.flag].label]))
  const exportLeavers = () => downloadCsv(`leavers-${data.academicYear}.csv`,
    ['Admission No.', 'Name', 'Grade', 'Section', 'Admitted', 'Left on', 'Reason', 'Status', 'Date estimated'],
    data.leavers.map(l => [l.admissionNumber, l.name, l.gradeLevel, l.section, l.admissionDate, l.exitDate, EXIT_REASON_LABEL[l.exitReason] || l.exitReason, l.status, l.dateEstimated ? 'yes' : '']))
  const exportMonths = () => downloadCsv(`enrollment-by-month-${data.academicYear}.csv`,
    ['Month', 'Admissions', `Admissions ${data.previousAcademicYear}`, 'Leavers', 'Net', 'On roll at month end'],
    pastMonths.map(m => [m.label + (m.partial ? ' (so far)' : ''), m.admissions, m.admissionsPrevYear, m.leavers, m.net, m.strengthAtEnd]))

  return (
    <div>
      <div className="page-header">
        <div>
          <div className="page-title">Enrollment Analytics</div>
          <div className="page-sub">Student strength, admissions and leavers · Read-only{data ? ` · as of ${day(data.asOf)}` : ''}</div>
        </div>
        {data && <button className="btn-secondary" onClick={exportClasses}>⬇ Export Report</button>}
      </div>

      {tab !== 'inquiries' && <div className={styles.filterRow}>
        <select className="filter-select" value={year} onChange={e => setYear(e.target.value)} aria-label="Academic year">
          {yearOptions.map(y => <option key={y} value={y}>AY {y.replace('-', '–')}</option>)}
        </select>
      </div>}

      <div className="tab-bar">
        {[['overview', '📈 Overview'], ['classes', '🏫 Class Strength'], ['leavers', '🚪 Leavers & Retention'], ['inquiries', '📥 Enquiries']]
          .map(([id, label]) => <button key={id} className={`tab-btn ${tab === id ? 'active' : ''}`} onClick={() => setTab(id)}>{label}</button>)}
      </div>

      {tab === 'inquiries' && <InquiryFunnel thisYear={thisYear} />}

      {tab !== 'inquiries' && error && <div className="card" style={{ color: 'var(--red)' }}>⚠ Couldn't load enrollment analytics: {error}</div>}
      {loading && !data && <div className="card" style={{ color: 'var(--ink-muted)' }}>Loading…</div>}

      {/* ── Overview ── */}
      {tab === 'overview' && data && (
        <div style={{ opacity: loading ? 0.6 : 1 }}>
          <div className={styles.kpiRow}>
            <Kpi label="Students on Roll" value={count(sm.strength)}
              sub={`${signed(sm.netGrowth)}${sm.netGrowthPct != null ? ` (${sm.netGrowthPct > 0 ? '+' : ''}${pct(sm.netGrowthPct)})` : ''} vs ${count(sm.strengthYearAgo)} a year earlier`}
              color={sm.netGrowth > 0 ? 'green' : sm.netGrowth < 0 ? 'red' : ''} />
            <Kpi label="New Admissions" value={count(sm.admissions)}
              sub={`${data.yearComplete ? 'in the year' : 'since 1 April'} · ${count(sm.admissionsPrevPeriod)} in the same period last year`} />
            <Kpi label="Leavers" value={count(sm.leavers)} sub={`retention ${pct(sm.retentionPct)} of the ${count(sm.openingStrength)} who started the year`}
              color={sm.leavers ? 'orange' : ''} />
            <Kpi label="Seats Filled" value={pct(sm.fillPct)}
              sub={sm.totalCapacity ? `${count(sm.seatedInCappedClasses)} of ${count(sm.totalCapacity)} seats${sm.classesWithoutCapacity ? ` · ${sm.classesWithoutCapacity} ${sm.classesWithoutCapacity === 1 ? 'class' : 'classes'} without capacity` : ''}` : 'no class capacities set yet'} />
          </div>

          <div className={styles.twoCol}>
            <div className="card">
              <div className={styles.cardTitle}>Admissions by Month</div>
              <div className={styles.cardSub}>This year against the same months last year{partial ? ` · ${partial.label.split(' ')[0]} is so far` : ''}</div>
              <MultiLine integer endLabels={false} format={v => v} formatTip={v => `${v}`} labels={data.months.map(m => m.label)}
                series={[
                  { name: thisLabel, color: '#2a78d6', values: data.months.map(m => m.past ? m.admissions : null) },
                  { name: prevLabel, color: '#86b6ef', values: data.months.map(m => m.admissionsPrevYear) },
                ]} />
            </div>
            <div className="card">
              <div className={styles.cardTitle}>Admissions vs Leavers</div>
              <div className={styles.cardSub}>Students joining and leaving each month · hover for the net change</div>
              <GroupedBars integer format={v => v} formatTip={v => `${v}`} series={MOVE_SERIES}
                data={pastMonths.map(m => ({ label: m.label.split(' ')[0] + (m.partial ? '*' : ''),
                  values: { admissions: m.admissions, leavers: m.leavers },
                  extra: [['Net', signed(m.net)], ['On roll at month end', count(m.strengthAtEnd)], ...(m.partial ? [['', 'month so far']] : [])] }))} />
            </div>
          </div>

          <div className="card" style={{ marginTop: 16 }}>
            <div className={styles.sectionRow}>
              <div>
                <div className={styles.cardTitle}>Students on Roll</div>
                <div className={styles.cardSub}>At the end of each month{partial ? ` (${partial.label.split(' ')[0]}: today)` : ''}</div>
              </div>
              <button className="btn-secondary" onClick={exportMonths}>⬇ Export Monthly</button>
            </div>
            <LineChart points={pastMonths.map(m => ({ label: m.label, value: m.strengthAtEnd }))} valueLabel="On roll" unit=" students" />
          </div>
        </div>
      )}

      {/* ── Class Strength ── */}
      {tab === 'classes' && data && (
        <div style={{ opacity: loading ? 0.6 : 1 }}>
          <div className={styles.kpiRow}>
            <Kpi label="Classes" value={count(data.classes.filter(c => c.total > 0).length)}
              sub={`${data.grades.length} grades · ${data.classes.length - sm.classesWithoutCapacity} with a capacity set`} />
            <Kpi label="Full / Over Capacity" value={count(sm.fullClasses + sm.overClasses)}
              sub={sm.overClasses ? `${sm.overClasses} over capacity` : 'none over capacity'} color={sm.overClasses ? 'red' : sm.fullClasses ? 'orange' : ''} />
            <Kpi label="Under-filled" value={count(sm.underfilledClasses)} sub="below 60% of capacity" color={sm.underfilledClasses ? 'orange' : 'green'} />
            <Kpi label="Boys : Girls" value={`${count(sm.boys)} : ${count(sm.girls)}`}
              sub={sm.strength ? `${pct(sm.girls * 100 / sm.strength)} girls${sm.otherGender ? ` · ${sm.otherGender} other` : ''}` : ''} />
          </div>

          <div className={styles.twoCol}>
            <div className="card">
              <div className={styles.cardTitle}>Strength by Grade</div>
              <div className={styles.cardSub}>Boys and girls on roll; the dark tick marks the grade's capacity</div>
              <StackBars series={GENDER_SERIES.filter(x => x.key !== 'other' || sm.otherGender)}
                rows={data.grades.map(g => ({ label: `Grade ${g.gradeLevel}`, parts: { boys: g.boys, girls: g.girls, other: g.other },
                  capacity: g.capacity, note: g.fillPct != null ? pct(g.fillPct) : '' }))} />
            </div>
            <div className="card">
              <div className={styles.cardTitle}>Gender Split</div>
              <div className={styles.cardSub}>All students on roll</div>
              <SegmentBar empty="No students on roll."
                parts={GENDER_SERIES.filter(x => x.key !== 'other' || sm.otherGender)
                  .map(x => ({ label: x.label, value: { boys: sm.boys, girls: sm.girls, other: sm.otherGender }[x.key], color: x.color }))} />
              <div style={{ marginTop: 18 }}>
                <div className={styles.cardSub} style={{ marginBottom: 4 }}>Seats filled by grade</div>
                <HBars format={pct} rows={data.grades.filter(g => g.fillPct != null)
                  .map(g => ({ label: `Grade ${g.gradeLevel}`, value: g.fillPct, sub: `${g.boys + g.girls + g.other}/${g.capacity}` }))} />
              </div>
            </div>
          </div>

          <div className="card" style={{ marginTop: 16 }}>
            <div className={styles.sectionRow}>
              <div>
                <div className={styles.cardTitle}>Class-wise Strength</div>
                <div className={styles.cardSub}>Capacities are set by the admin in Students → Class Capacity</div>
              </div>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                <select className="filter-select" value={gradeFilter} onChange={e => setGradeFilter(e.target.value)} aria-label="Grade">
                  <option value="ALL">All grades</option>
                  {data.grades.map(g => <option key={g.gradeLevel} value={g.gradeLevel}>Grade {g.gradeLevel}</option>)}
                </select>
                <select className="filter-select" value={flagFilter} onChange={e => setFlagFilter(e.target.value)} aria-label="Status">
                  <option value="ALL">All statuses</option>
                  {Object.entries(FLAG).map(([k, f]) => <option key={k} value={k}>{f.label}</option>)}
                </select>
                <button className="btn-secondary" onClick={exportClasses}>⬇ Export</button>
              </div>
            </div>
            <Table empty="No classes match." cols={['Class', 'Boys', 'Girls', 'Total', 'Capacity', 'Fill', 'Status']}
              rows={classRows.map(c => (
                <tr key={`${c.gradeLevel}-${c.section}`}>
                  <td style={{ fontWeight: 600 }}>Grade {c.gradeLevel} – {c.section}</td>
                  <td className={styles.num}>{c.boys}</td><td className={styles.num}>{c.girls}</td>
                  <td className={styles.num} style={{ fontWeight: 600 }}>{c.total}</td>
                  <td className={styles.num}>{c.capacity ?? '—'}</td><td className={styles.num}>{pct(c.fillPct)}</td>
                  <td><span className={`badge ${FLAG[c.flag].badge}`}>{FLAG[c.flag].label}</span></td>
                </tr>))} />
          </div>
        </div>
      )}

      {/* ── Leavers & Retention ── */}
      {tab === 'leavers' && data && (
        <div style={{ opacity: loading ? 0.6 : 1 }}>
          <div className={styles.kpiRow}>
            <Kpi label="Leavers" value={count(sm.leavers)} sub={data.yearComplete ? 'in the year' : 'since 1 April'} color={sm.leavers ? 'orange' : ''} />
            <Kpi label="Retention" value={pct(sm.retentionPct)} sub={`${count(sm.retained)} of ${count(sm.openingStrength)} students on roll at the start of the year are still here`}
              color={sm.retentionPct == null ? '' : sm.retentionPct >= 95 ? 'green' : sm.retentionPct >= 90 ? 'orange' : 'red'} />
            <Kpi label="Top Reason" value={topReason ? EXIT_REASON_LABEL[topReason.reason] : '—'}
              sub={topReason ? `${topReason.count} of ${sm.leavers} leavers` : 'no leavers yet'} />
            <Kpi label="Net Change" value={signed(sm.admissions - sm.leavers)} sub={`${count(sm.admissions)} admitted − ${count(sm.leavers)} left`}
              color={sm.admissions - sm.leavers > 0 ? 'green' : sm.admissions - sm.leavers < 0 ? 'red' : ''} />
          </div>

          <div className={styles.twoCol}>
            <div className="card">
              <div className={styles.cardTitle}>Why Students Left</div>
              <div className={styles.cardSub}>Reason recorded by the admin when marking a student as left</div>
              <HBars format={v => `${v}`} color="#eb6834"
                rows={data.leaversByReason.map(r => ({ label: EXIT_REASON_LABEL[r.reason] || r.reason, value: r.count, sub: `${Math.round(r.count * 100 / sm.leavers)}%` }))} />
            </div>
            <div className="card">
              <div className={styles.cardTitle}>Leavers by Grade</div>
              <div className={styles.cardSub}>By the class on the student's record</div>
              <HBars format={v => `${v}`} color="#eb6834" rows={data.leaversByGrade.map(g => ({ label: `Grade ${g.gradeLevel}`, value: g.count }))} />
            </div>
          </div>

          <div className="card" style={{ marginTop: 16 }}>
            <div className={styles.sectionRow}>
              <div>
                <div className={styles.cardTitle}>Students Who Left</div>
                <div className={styles.cardSub}>{data.yearComplete ? `During AY ${data.academicYear.replace('-', '–')}` : 'Since 1 April'}, most recent first</div>
              </div>
              <button className="btn-secondary" onClick={exportLeavers}>⬇ Export Leavers</button>
            </div>
            <Table empty="No students have left this year." cols={['Adm No.', 'Name', 'Class', 'Admitted', 'Left on', 'Reason', 'Status']}
              rows={data.leavers.map(l => (
                <tr key={l.studentId}>
                  <td style={{ fontFamily: 'monospace', fontSize: 12 }}>{l.admissionNumber}</td>
                  <td style={{ fontWeight: 600 }}>{l.name}</td>
                  <td>Grade {l.gradeLevel} – {l.section}</td>
                  <td style={{ whiteSpace: 'nowrap' }}>{day(l.admissionDate)}</td>
                  <td style={{ whiteSpace: 'nowrap' }}>{day(l.exitDate)}{l.dateEstimated && <span title="No leaving date was recorded; last update date shown" style={{ color: 'var(--ink-muted)' }}> *</span>}</td>
                  <td>{EXIT_REASON_LABEL[l.exitReason] || l.exitReason}</td>
                  <td><span className="badge muted">{l.status === 'TRANSFERRED' ? 'Transferred' : 'Left'}</span></td>
                </tr>))} />
          </div>
        </div>
      )}

      {tab !== 'inquiries' && data && data.notes.length > 0 && (
        <ul className={styles.notes}>{data.notes.map(n => <li key={n}>{n}</li>)}</ul>
      )}
    </div>
  )
}
