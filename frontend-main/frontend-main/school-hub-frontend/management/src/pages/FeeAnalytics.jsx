import { useEffect, useMemo, useState } from 'react'
import styles from './FeeAnalytics.module.css'
import { GroupedBars, HBars, SegmentBar, LineChart, inr, inrShort, pct } from '../components/charts'
import { getFeeAnalytics, getStudentIndex, getTickets, FEE_TYPE_LABEL, MODE_LABEL, DISCOUNT_LABEL } from '../api/analytics'

const SERIES = [
  { key: 'expected',  label: 'Expected (due)', color: 'var(--reference, #c9c7bd)' },
  { key: 'collected', label: 'Collected',      color: 'var(--series-1, #2a78d6)' },
]
const TIMING_COLORS = ['#86b6ef', '#3987e5', '#184f95']   // ordinal ramp: early -> on time -> late

function downloadCsv(name, header, rows) {
  const esc = v => `"${String(v ?? '').replace(/"/g, '""')}"`
  const csv = [header, ...rows].map(r => r.map(esc).join(',')).join('\n')
  const a = document.createElement('a')
  a.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv' }))
  a.download = name; a.click(); URL.revokeObjectURL(a.href)
}

function Kpi({ label, value, sub, color }) {
  return (
    <div className={`kpi-card ${styles.miniKpi} ${color ? styles[`kpi_${color}`] : ''}`}>
      <div className="kpi-label">{label}</div>
      <div className={styles.miniKpiValue}>{value}</div>
      {sub && <div className={styles.apiTag}>{sub}</div>}
    </div>
  )
}

function Table({ cols, rows, empty = 'No records.' }) {
  return (
    <div className="table-wrap">
      <table>
        <thead><tr>{cols.map(c => <th key={c}>{c}</th>)}</tr></thead>
        <tbody>
          {rows.length === 0
            ? <tr><td colSpan={cols.length}><div className="empty-state"><div className="empty-title">{empty}</div></div></td></tr>
            : rows}
        </tbody>
      </table>
    </div>
  )
}

const studentName = (idx, id) => idx[id] ? `${idx[id].firstName} ${idx[id].lastName}` : `Student #${id}`
const studentClass = (idx, id) => idx[id] ? `${idx[id].gradeLevel}${idx[id].section ? '-' + idx[id].section : ''}` : '—'
const plural = n => `${n} day${n === 1 ? '' : 's'}`
const daysText = d => {
  const n = Math.abs(Math.round(d))
  return n === 0 ? 'on the due date' : d < 0 ? `${plural(n)} early` : `${plural(n)} late`
}
const TAG_BADGE = { Early: 'green', 'On time': 'blue', Late: 'orange', Overdue: 'red' }

export default function FeeAnalytics() {
  const [tab, setTab] = useState('forecast')
  const [year, setYear] = useState('')
  const [data, setData] = useState(null)
  const [students, setStudents] = useState({})
  const [error, setError] = useState(null)
  const [loading, setLoading] = useState(true)
  const [category, setCategory] = useState('ALL')
  const [discountType, setDiscountType] = useState('ALL')

  useEffect(() => { getStudentIndex().then(setStudents) }, [])
  useEffect(() => {
    setLoading(true); setError(null)
    getFeeAnalytics(year).then(d => { setData(d); if (!year) setYear(d.academicYear) })
      .catch(e => setError(e.message)).finally(() => setLoading(false))
  }, [year])

  const sm = data?.summary
  const forecastRows = useMemo(() => (data?.forecastRows || []).filter(r => category === 'ALL' || r.feeType === category), [data, category])
  const discountRows = useMemo(() => (data?.discounts.rows || []).filter(r => discountType === 'ALL' || r.criteria === discountType), [data, discountType])

  return (
    <div>
      <div className="page-header">
        <div>
          <div className="page-title">Fee Analytics</div>
          <div className="page-sub">
            Revenue insights · Read-only{data ? ` · as of ${new Date(data.asOf).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })}` : ''}
          </div>
        </div>
        {data && (
          <button className="btn-secondary" onClick={() => downloadCsv(`fee-forecast-${data.academicYear}.csv`,
            ['Month', 'Fee category', 'Expected', 'Collected', 'Variance', 'Collected %'],
            data.forecastRows.map(r => [r.label, FEE_TYPE_LABEL[r.feeType] || r.feeType, r.expected, r.collected, r.variance, r.accuracyPct ?? '']))}>
            ⬇ Export Report
          </button>
        )}
      </div>

      {/* one filter row scopes every fee tab */}
      <div className={styles.filterRow}>
        <select className="filter-select" value={year} onChange={e => setYear(e.target.value)} aria-label="Academic year">
          {(data?.academicYears || [year]).filter(Boolean).map(y => <option key={y} value={y}>AY {y.replace('-', '–')}</option>)}
        </select>
      </div>

      <div className="tab-bar">
        {[['forecast', '📊 Fee Forecasting'], ['behaviour', '💳 Payment Behaviour'], ['discounts', '🏷️ Discount Reports'], ['tickets', '🎫 Tickets Report']]
          .map(([id, label]) => <button key={id} className={`tab-btn ${tab === id ? 'active' : ''}`} onClick={() => setTab(id)}>{label}</button>)}
      </div>

      {error && tab !== 'tickets' && <div className="card" style={{ color: 'var(--red)' }}>⚠ Couldn't load fee analytics: {error}</div>}
      {loading && !data && tab !== 'tickets' && <div className="card" style={{ color: 'var(--ink-muted)' }}>Loading…</div>}

      {/* ── Fee Forecasting ── */}
      {tab === 'forecast' && data && (
        <div style={{ opacity: loading ? 0.6 : 1 }}>
          <div className={styles.kpiRow}>
            <Kpi label="Annual Fee Target" value={inrShort(sm.target)} sub={`${inr(sm.gross)} gross − ${inr(sm.discount)} discounts`} />
            <Kpi label="Expected (this month)" value={inrShort(sm.expectedThisMonth)} sub={(() => {
              const next = data.monthly.find(m => !m.past && m.expected > 0)
              return `${inr(sm.collectedThisMonth)} received this month${next ? ` · next due ${next.label}: ${inrShort(next.expected)}` : ''}`
            })()} />
            <Kpi label="Actual Collected" value={inrShort(sm.collected)} sub={`${inr(sm.outstanding)} outstanding`} color="green" />
            <Kpi label="Collection rate (fees due so far)" value={pct(sm.collectionRatePct)}
              sub={`Projected by year end: ${inr(sm.projectedYearEnd)}`} color="blue" />
          </div>

          <div className={styles.twoCol}>
            <div className="card">
              <div className={styles.cardTitle}>Expected vs Collected (Monthly)</div>
              <div className={styles.cardSub}>Fees falling due each month and how much of it is paid · faded months are still ahead</div>
              <GroupedBars series={SERIES} height={210}
                data={data.monthly.map(m => ({ label: m.label.split(' ')[0], dim: !m.past,
                  values: { expected: m.expected, collected: m.collected }, extra: [['Outstanding', inr(m.outstanding)]] }))} />
            </div>
            <div className="card">
              <div className={styles.cardTitle}>Variance by Fee Category</div>
              <div className={styles.cardSub}>Fees due so far vs collected, per category</div>
              <GroupedBars series={SERIES} height={210}
                data={data.categories.map(c => ({ label: FEE_TYPE_LABEL[c.feeType] || c.feeType,
                  values: { expected: c.due, collected: c.collected - Math.max(0, c.collected - c.due) },
                  extra: [['Variance', inr(c.varianceOnDue)], ['Year target', inr(c.target)]] }))} />
            </div>
          </div>

          <div className="card" style={{ marginTop: 16 }}>
            <div className={styles.sectionRow}>
              <div>
                <div className={styles.cardTitle}>Forecast Detail Table</div>
                <div className={styles.cardSub}>Expected = fees due that month · Collected % shown for months that have arrived</div>
              </div>
              <select className="filter-select" value={category} onChange={e => setCategory(e.target.value)} aria-label="Fee category">
                <option value="ALL">All categories</option>
                {data.categories.map(c => <option key={c.feeType} value={c.feeType}>{FEE_TYPE_LABEL[c.feeType] || c.feeType}</option>)}
              </select>
            </div>
            <Table cols={['Month', 'Fee Category', 'Expected (₹)', 'Collected (₹)', 'Variance (₹)', 'Collected %']}
              rows={forecastRows.map(r => (
                <tr key={r.month + r.feeType}>
                  <td>{r.label}</td><td>{FEE_TYPE_LABEL[r.feeType] || r.feeType}</td>
                  <td className="num">{inr(r.expected)}</td><td className="num">{inr(r.collected)}</td>
                  <td className="num" style={{ color: r.variance < 0 && r.accuracyPct != null ? 'var(--red)' : undefined }}>{inr(r.variance)}</td>
                  <td>{r.accuracyPct == null ? <span style={{ color: 'var(--ink-muted)' }}>upcoming</span> : pct(r.accuracyPct)}</td>
                </tr>))} />
          </div>
        </div>
      )}

      {/* ── Payment Behaviour ── */}
      {tab === 'behaviour' && data && (() => {
        const t = data.timing, paid = t.early + t.onTime + t.late
        const share = v => paid ? pct((v / paid) * 100) : '—'
        const repeat = data.defaulters.filter(d => d.repeat)
        return (
          <div style={{ opacity: loading ? 0.6 : 1 }}>
            <div className={styles.kpiRow}>
              <Kpi label="Paying Early" value={share(t.early)} sub={`${t.early} payments, 7+ days before due`} color="green" />
              <Kpi label="Paying On-Time" value={share(t.onTime)} sub={`${t.onTime} payments, within 6 days of due`} color="blue" />
              <Kpi label="Paying Late" value={share(t.late)} sub={`${t.late} payments after the due date`} color="orange" />
              <Kpi label="Repeat Defaulters" value={repeat.length} sub={`${data.defaulters.length} students with overdue fees`} color="red" />
            </div>

            <div className={styles.threeCol}>
              <div className="card">
                <div className={styles.cardTitle}>Payment Timing Split</div>
                <div className={styles.cardSub}>{paid} payments this academic year</div>
                <SegmentBar parts={[{ label: 'Early', value: t.early, color: TIMING_COLORS[0] },
                  { label: 'On time', value: t.onTime, color: TIMING_COLORS[1] }, { label: 'Late', value: t.late, color: TIMING_COLORS[2] }]} />
                {t.paidWithoutRecord > 0 && <div className={styles.apiTag} style={{ marginTop: 8 }}>{t.paidWithoutRecord} invoices marked paid without a payment record are not included.</div>}
              </div>
              <div className="card">
                <div className={styles.cardTitle}>Payment Mode Distribution</div>
                <div className={styles.cardSub}>Number of payments by mode</div>
                <HBars format={v => `${v}`} rows={data.modes.map(m => ({ label: MODE_LABEL[m.mode] || m.mode, value: m.count, sub: inrShort(m.amount) }))} />
              </div>
              <div className="card">
                <div className={styles.cardTitle}>Monthly Late Payment Trend</div>
                <div className={styles.cardSub}>Late payments received per month (months so far)</div>
                <LineChart valueLabel="Late payments"
                  points={data.lateTrend.filter((l, i) => data.monthly[i]?.past).map(l => ({ label: l.label, value: l.count }))} />
              </div>
            </div>

            <div className="card" style={{ marginTop: 16 }}>
              <div className={styles.sectionRow}>
                <div>
                  <div className={styles.cardTitle}>Defaulters</div>
                  <div className={styles.cardSub}>Students with fees past due. "Repeat" = 2+ overdue invoices or 2+ late payments.</div>
                </div>
                <button className="btn-secondary" onClick={() => downloadCsv(`defaulters-${data.academicYear}.csv`,
                  ['Admission No', 'Name', 'Class', 'Overdue since', 'Overdue amount', 'Overdue invoices', 'Late payments', 'Failed attempts', 'Repeat'],
                  data.defaulters.map(d => [students[d.studentId]?.admissionNumber, studentName(students, d.studentId), studentClass(students, d.studentId),
                    d.overdueSince, d.overdueAmount, d.overdueInvoices, d.latePayments, d.failedAttempts, d.repeat ? 'Yes' : 'No']))}>⬇ Export</button>
              </div>
              <Table empty="No overdue fees 🎉" cols={['Admission No.', 'Name', 'Class', 'Overdue Since', 'Overdue Amount (₹)', 'Invoices', 'Failed Attempts', '']}
                rows={data.defaulters.map(d => (
                  <tr key={d.studentId}>
                    <td>{students[d.studentId]?.admissionNumber || `#${d.studentId}`}</td>
                    <td>{studentName(students, d.studentId)}</td><td>{studentClass(students, d.studentId)}</td>
                    <td>{new Date(d.overdueSince).toLocaleDateString('en-IN')}</td>
                    <td className="num">{inr(d.overdueAmount)}</td><td className="num">{d.overdueInvoices}</td><td className="num">{d.failedAttempts}</td>
                    <td>{d.repeat ? <span className="badge red">Repeat</span> : <span className="badge orange">Overdue</span>}</td>
                  </tr>))} />
            </div>

            <div className="card" style={{ marginTop: 16 }}>
              <div className={styles.cardTitle}>Individual Payment Behaviour</div>
              <div className={styles.cardSub}>Average payment day relative to the due date, per student</div>
              <Table cols={['Admission No.', 'Name', 'Class', 'Payments', 'Typically pays', 'Usual Mode', 'Behaviour']}
                rows={data.behaviour.map(b => (
                  <tr key={b.studentId}>
                    <td>{students[b.studentId]?.admissionNumber || `#${b.studentId}`}</td>
                    <td>{studentName(students, b.studentId)}</td><td>{studentClass(students, b.studentId)}</td>
                    <td className="num">{b.payments}</td><td>{daysText(b.avgDaysFromDue)}</td>
                    <td>{MODE_LABEL[b.topMode] || b.topMode}</td>
                    <td><span className={`badge ${TAG_BADGE[b.tag] || 'muted'}`}>{b.tag}</span></td>
                  </tr>))} />
            </div>
          </div>
        )
      })()}

      {/* ── Discount Reports ── */}
      {tab === 'discounts' && data && (() => {
        const d = data.discounts
        return (
          <div style={{ opacity: loading ? 0.6 : 1 }}>
            <div className={styles.kpiRow}>
              <Kpi label="Total Discount Value" value={inrShort(d.total)} sub={inr(d.total)} />
              <Kpi label="Students on Discount" value={d.students} sub={`of ${sm.studentCount} billed students`} />
              <Kpi label="Discount vs Gross Fees" value={pct(d.pctOfGross)} sub={`${inr(sm.gross)} gross fees`} />
              <Kpi label="Highest Discount Category" value={d.topCategory ? (DISCOUNT_LABEL[d.topCategory] || d.topCategory) : '—'}
                sub={d.byCategory[0] ? inr(d.byCategory[0].amount) : ''} />
            </div>

            <div className={styles.twoCol}>
              <div className="card">
                <div className={styles.cardTitle}>By Discount Category</div>
                <div className={styles.cardSub}>Discount value given, with students per category</div>
                <HBars rows={d.byCategory.map(c => ({ label: DISCOUNT_LABEL[c.criteria] || c.criteria, value: c.amount, sub: `${c.students} students` }))} />
              </div>
              <div className="card">
                <div className={styles.cardTitle}>Total Value vs Fee Target</div>
                <div className={styles.cardSub}>Share of gross fees given as discounts</div>
                <div style={{ fontSize: 34, fontWeight: 700, margin: '8px 0 4px' }}>{pct(d.pctOfGross)}</div>
                <div style={{ color: 'var(--ink-muted)', fontSize: 13, marginBottom: 12 }}>{inr(d.total)} of {inr(sm.gross)} gross fees</div>
                <div style={{ height: 10, background: 'var(--surface2)', borderRadius: 5 }}>
                  <div style={{ width: `${Math.min(100, d.pctOfGross)}%`, height: 10, background: 'var(--series-1, #2a78d6)', borderRadius: 5 }} />
                </div>
              </div>
            </div>

            <div className="card" style={{ marginTop: 16 }}>
              <div className={styles.sectionRow}>
                <div>
                  <div className={styles.cardTitle}>Discount Detail</div>
                  <div className={styles.cardSub}>Every discounted invoice</div>
                </div>
                <div style={{ display: 'flex', gap: 8 }}>
                  <select className="filter-select" value={discountType} onChange={e => setDiscountType(e.target.value)} aria-label="Discount type">
                    <option value="ALL">All discount types</option>
                    {d.byCategory.map(c => <option key={c.criteria} value={c.criteria}>{DISCOUNT_LABEL[c.criteria] || c.criteria}</option>)}
                  </select>
                  <button className="btn-secondary" onClick={() => downloadCsv(`discounts-${data.academicYear}.csv`,
                    ['Admission No', 'Name', 'Fee', 'Discount', 'Discount %', 'Amount'],
                    discountRows.map(r => [students[r.studentId]?.admissionNumber, studentName(students, r.studentId), FEE_TYPE_LABEL[r.feeType], r.policyName, r.percentage, r.amount]))}>⬇ Export</button>
                </div>
              </div>
              <Table cols={['Admission No.', 'Name', 'Fee', 'Discount Type', 'Discount %', 'Amount (₹)']}
                rows={discountRows.map(r => (
                  <tr key={r.invoiceId}>
                    <td>{students[r.studentId]?.admissionNumber || `#${r.studentId}`}</td>
                    <td>{studentName(students, r.studentId)}</td><td>{FEE_TYPE_LABEL[r.feeType] || r.feeType}</td>
                    <td>{DISCOUNT_LABEL[r.criteria] || r.criteria}</td><td className="num">{pct(r.percentage)}</td><td className="num">{inr(r.amount)}</td>
                  </tr>))} />
            </div>
          </div>
        )
      })()}

      {tab === 'tickets' && <TicketsReport students={students} />}
    </div>
  )
}

const TICKET_BADGE = { OPEN: 'red', IN_PROGRESS: 'orange', RESOLVED: 'green', CLOSED: 'muted' }
function hoursBetween(a, b) { return (new Date(b) - new Date(a)) / 36e5 }
function durationText(h) { return h < 1 ? `${Math.max(1, Math.round(h * 60))} min` : h < 48 ? `${h.toFixed(1)} h` : `${(h / 24).toFixed(1)} days` }

function TicketsReport({ students }) {
  const [tickets, setTickets] = useState(null)
  const [error, setError] = useState(null)
  const [q, setQ] = useState(''), [status, setStatus] = useState('ALL'), [cat, setCat] = useState('ALL')
  useEffect(() => { getTickets().then(setTickets).catch(e => setError(e.message)) }, [])
  if (error) return <div className="card" style={{ color: 'var(--red)' }}>⚠ Couldn't load tickets: {error}</div>
  if (!tickets) return <div className="card" style={{ color: 'var(--ink-muted)' }}>Loading…</div>

  const count = st => tickets.filter(t => st.includes(t.status)).length
  const done = tickets.filter(t => ['RESOLVED', 'CLOSED'].includes(t.status))
  const avgH = done.length ? done.reduce((a, t) => a + hoursBetween(t.createdAt, t.updatedAt), 0) / done.length : null
  const cats = [...new Set(tickets.map(t => t.category))].sort()
  const weeks = [...Array(8)].map((_, i) => {
    const end = new Date(); end.setHours(23, 59, 59, 999); end.setDate(end.getDate() - 7 * (7 - i))
    const start = new Date(end); start.setDate(start.getDate() - 7)
    return { label: start.toLocaleDateString('en-IN', { day: 'numeric', month: 'short' }), value: tickets.filter(t => new Date(t.createdAt) > start && new Date(t.createdAt) <= end).length }
  })
  const rows = tickets.filter(t => (status === 'ALL' || t.status === status) && (cat === 'ALL' || t.category === cat) &&
    (!q || `${t.subject} ${t.parentName || ''} ${t.ticketId}`.toLowerCase().includes(q.toLowerCase())))

  return (
    <div>
      <div className={styles.kpiRow}>
        <Kpi label="🔴 Open" value={count(['OPEN'])} color="red" />
        <Kpi label="🟠 In Progress" value={count(['IN_PROGRESS'])} color="orange" />
        <Kpi label="🟢 Resolved / Closed" value={done.length} color="green" />
        <Kpi label="⏱ Avg Resolution Time" value={avgH == null ? '—' : durationText(avgH)} sub="created → resolved" />
      </div>
      <div className={styles.twoCol}>
        <div className="card">
          <div className={styles.cardTitle}>Tickets by Category</div>
          <div className={styles.cardSub}>All tickets raised</div>
          <HBars format={v => `${v}`} rows={cats.map(c => ({ label: c, value: tickets.filter(t => t.category === c).length }))
            .sort((a, b) => b.value - a.value)} />
        </div>
        <div className="card">
          <div className={styles.cardTitle}>Ticket Volume Over Time</div>
          <div className={styles.cardSub}>New tickets per week, last 8 weeks</div>
          <LineChart points={weeks} valueLabel="New tickets" shortLabels={false} />
        </div>
      </div>
      <div className="card" style={{ marginTop: 16 }}>
        <div className={styles.filterRow} style={{ marginBottom: 14 }}>
          <input className="search-input" placeholder="Search tickets…" value={q} onChange={e => setQ(e.target.value)} />
          <select className="filter-select" value={status} onChange={e => setStatus(e.target.value)}>
            <option value="ALL">All statuses</option>{['OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'].map(s => <option key={s} value={s}>{s.replace('_', ' ')}</option>)}
          </select>
          <select className="filter-select" value={cat} onChange={e => setCat(e.target.value)}>
            <option value="ALL">All categories</option>{cats.map(c => <option key={c} value={c}>{c}</option>)}
          </select>
        </div>
        <Table empty="No tickets match." cols={['Ticket', 'Category', 'Student', 'Status', 'Opened On', 'Resolution Time']}
          rows={rows.map(t => (
            <tr key={t.ticketId}>
              <td>#{t.ticketId} · {t.subject}</td><td>{t.category}</td>
              <td>{t.studentId ? studentName(students, t.studentId) : t.parentName || '—'}</td>
              <td><span className={`badge ${TICKET_BADGE[t.status] || 'muted'}`}>{t.status.replace('_', ' ')}</span></td>
              <td>{new Date(t.createdAt).toLocaleDateString('en-IN')}</td>
              <td>{['RESOLVED', 'CLOSED'].includes(t.status) ? durationText(hoursBetween(t.createdAt, t.updatedAt)) : '—'}</td>
            </tr>))} />
      </div>
    </div>
  )
}
