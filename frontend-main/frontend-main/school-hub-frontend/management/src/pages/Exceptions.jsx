import { useCallback, useEffect, useMemo, useState } from 'react'
import styles from './Exceptions.module.css'
import { inr, inrShort } from '../components/charts'
import { getExceptions } from '../api/analytics'

// same severity colours as Transport → Incident Review
export const SEVERITY = {
  HIGH:   { label: 'High',   color: '#d03b3b', badge: 'red' },
  MEDIUM: { label: 'Medium', color: '#ec835a', badge: 'orange' },
  LOW:    { label: 'Low',    color: '#fab219', badge: 'muted' },
}
const CATEGORIES = [
  ['FEES', '💰 Fees'], ['ADMISSIONS', '📥 Admissions'], ['STUDENTS', '🎓 Students'], ['TRANSPORT', '🚌 Transport'], ['COMMUNICATION', '💬 Communication'],
]
const CAT_LABEL = Object.fromEntries(CATEGORIES.map(([k, l]) => [k, l.split(' ').slice(1).join(' ')]))
const PAGE = 50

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

function SevBar({ high, medium, low }) {
  const total = high + medium + low
  if (!total) return <div className={styles.sevBar} aria-hidden="true" />
  return (
    <div className={styles.sevBar} role="img" aria-label={`${high} high, ${medium} medium, ${low} low`}>
      {[['HIGH', high], ['MEDIUM', medium], ['LOW', low]].filter(([, n]) => n > 0)
        .map(([k, n]) => <div key={k} style={{ flex: n, background: SEVERITY[k].color }} title={`${SEVERITY[k].label}: ${n}`} />)}
    </div>
  )
}

const age = d => d == null ? '—' : d === 0 ? 'today' : `${d} ${d === 1 ? 'day' : 'days'}`

export default function Exceptions() {
  const [data, setData] = useState(null)
  const [error, setError] = useState(null)
  const [loading, setLoading] = useState(true)
  const [category, setCategory] = useState('ALL')
  const [severity, setSeverity] = useState('ALL')
  const [check, setCheck] = useState('ALL')
  const [search, setSearch] = useState('')
  const [limit, setLimit] = useState(PAGE)

  const load = useCallback(() => {
    setLoading(true); setError(null)
    getExceptions().then(setData).catch(e => setError(e.message)).finally(() => setLoading(false))
  }, [])
  useEffect(() => { load() }, [load])
  useEffect(() => { setLimit(PAGE) }, [category, severity, check, search])

  const checkByCode = useMemo(() => Object.fromEntries((data?.checks || []).map(c => [c.code, c])), [data])
  const rows = useMemo(() => {
    const q = search.trim().toLowerCase()
    return (data?.items || []).filter(i =>
      (category === 'ALL' || i.category === category) && (severity === 'ALL' || i.severity === severity) && (check === 'ALL' || i.code === check)
      && (!q || [i.title, i.detail, i.studentName, i.admissionNumber, i.className].some(v => v && v.toLowerCase().includes(q))))
  }, [data, category, severity, check, search])
  const byCat = useMemo(() => {
    const m = {}
    for (const [k] of CATEGORIES) m[k] = { total: 0, HIGH: 0, MEDIUM: 0, LOW: 0 }
    for (const i of data?.items || []) { m[i.category].total++; m[i.category][i.severity]++ }
    return m
  }, [data])

  const sm = data?.summary
  const down = (data?.sources || []).filter(s => !s.ok)
  const visibleChecks = (data?.checks || []).filter(c => category === 'ALL' || c.category === category)
  const filtered = category !== 'ALL' || severity !== 'ALL' || check !== 'ALL' || search
  const clear = () => { setCategory('ALL'); setSeverity('ALL'); setCheck('ALL'); setSearch('') }

  const exportItems = () => downloadCsv(`exceptions-${(data.asOf || '').slice(0, 10)}.csv`,
    ['Severity', 'Category', 'Check', 'Item', 'Detail', 'Student', 'Admission No.', 'Class', 'Student status', 'Age (days)', 'Since', 'Amount', 'Record'],
    rows.map(i => [i.severity, CAT_LABEL[i.category], checkByCode[i.code]?.label, i.title, i.detail, i.studentName, i.admissionNumber,
      i.className, i.studentStatus, i.ageDays, i.since, i.amount, `${i.entityType} #${i.entityId}`]))

  return (
    <div>
      <div className="page-header">
        <div>
          <div className="page-title">Exceptions</div>
          <div className="page-sub">Everything that breaks a rule or needs follow-up · Read-only{data ? ` · checked ${new Date(data.asOf).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}` : ''}</div>
        </div>
        <div style={{ display: 'flex', gap: 8 }}>
          <button className="btn-secondary" onClick={load} disabled={loading}>{loading ? 'Checking…' : '↻ Re-check'}</button>
          {data && <button className="btn-secondary" onClick={exportItems}>⬇ Export</button>}
        </div>
      </div>

      {error && <div className="card" style={{ color: 'var(--red)' }}>⚠ Couldn't load exceptions: {error}</div>}
      {loading && !data && <div className="card" style={{ color: 'var(--ink-muted)' }}>Running checks…</div>}

      {data && (
        <div style={{ opacity: loading ? 0.6 : 1 }}>
          {down.length > 0 && (
            <div className={styles.warn} role="alert">
              <span>⚠</span>
              <div><b>Some checks couldn't run.</b> {down.map(s => `${s.label}: ${s.message}`).join(' · ')}. Their checks are marked "not checked" below; everything else is up to date.</div>
            </div>
          )}

          <div className={styles.kpiRow}>
            <Kpi label="Needs Attention" value={sm.total.toLocaleString('en-IN')} sub={`${sm.high} high · ${sm.medium} medium · ${sm.low} low · ${sm.studentsAffected} students`}
              color={sm.total ? 'orange' : 'green'} />
            <Kpi label="High Priority" value={sm.high.toLocaleString('en-IN')} sub="deal with these first" color={sm.high ? 'red' : 'green'} />
            <Kpi label="Overdue Fees at Risk" value={inrShort(sm.amountAtRisk)} sub={`${inr(sm.amountAtRisk)} unpaid on overdue invoices (all years)`} color={sm.amountAtRisk ? 'red' : 'green'} />
            <Kpi label="Checks Passing" value={`${sm.checksPassing} / ${sm.checks}`}
              sub={sm.checksUnavailable ? `${sm.checksUnavailable} not checked (service down)` : 'checks with nothing to report'} color={sm.checksUnavailable ? 'orange' : 'green'} />
          </div>

          <div className={styles.catRow}>
            {CATEGORIES.map(([k, label]) => {
              const c = byCat[k], active = category === k
              const inCat = data.checks.filter(x => x.category === k), notRun = inCat.filter(x => !x.available).length
              const sub = notRun === inCat.length ? 'Not checked (service down)'
                : (c.total ? `${c.HIGH} high · ${c.MEDIUM} medium · ${c.LOW} low` : 'All clear') + (notRun ? ` · ${notRun} not checked` : '')
              return (
                <button key={k} className={`${styles.catCard} ${active ? styles.catActive : ''}`} aria-pressed={active}
                  onClick={() => { setCategory(active ? 'ALL' : k); setCheck('ALL') }}>
                  <div className={styles.catHead}><span>{label}</span><span className={styles.catCount}>{c.total}</span></div>
                  <SevBar high={c.HIGH} medium={c.MEDIUM} low={c.LOW} />
                  <div className={styles.catSub} style={notRun ? { color: 'var(--orange)' } : undefined}>{sub}</div>
                </button>
              )
            })}
          </div>

          <div className="card">
            <div className={styles.sectionRow}>
              <div>
                <div className={styles.cardTitle}>Checks{category !== 'ALL' ? ` · ${CAT_LABEL[category]}` : ''}</div>
                <div className={styles.cardSub}>Each rule that was run. Click a row to list only what it found.</div>
              </div>
            </div>
            <div className="table-wrap">
              <table>
                <thead><tr><th>Check</th><th>Rule</th><th>Found</th><th>Severity</th><th>Amount</th></tr></thead>
                <tbody>
                  {visibleChecks.map(c => (
                    <tr key={c.code} className={`${styles.checkRow} ${check === c.code ? styles.checkSelected : ''}`} tabIndex={0}
                      aria-selected={check === c.code}
                      onClick={() => setCheck(check === c.code ? 'ALL' : c.code)}
                      onKeyDown={e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); setCheck(check === c.code ? 'ALL' : c.code) } }}>
                      <td style={{ fontWeight: 600, whiteSpace: 'nowrap' }}>{c.label}<div className={styles.muted} style={{ fontWeight: 400 }}>{CAT_LABEL[c.category]}</div></td>
                      <td className={styles.muted} style={{ maxWidth: 420 }}>{c.description}</td>
                      <td className={styles.num}>{!c.available ? <span className="badge muted">Not checked</span>
                        : c.count === 0 ? <span className="badge green">✓ None</span> : <b>{c.count}</b>}</td>
                      <td style={{ minWidth: 110 }}>{c.available && c.count > 0 && <SevBar high={c.high} medium={c.medium} low={c.low} />}</td>
                      <td className={styles.num}>{c.amount ? inr(c.amount) : '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          <div className="card" style={{ marginTop: 16 }}>
            <div className={styles.sectionRow}>
              <div>
                <div className={styles.cardTitle}>Items</div>
                <div className={styles.cardSub}>{rows.length} of {data.items.length} · highest severity and oldest first</div>
              </div>
              <div className={styles.filters}>
                <input className="search-input" placeholder="Search student, class, invoice…" value={search} onChange={e => setSearch(e.target.value)}
                  aria-label="Search items" style={{ minWidth: 200 }} />
                <select className="filter-select" value={category} onChange={e => { setCategory(e.target.value); setCheck('ALL') }} aria-label="Category">
                  <option value="ALL">All categories</option>
                  {CATEGORIES.map(([k]) => <option key={k} value={k}>{CAT_LABEL[k]}</option>)}
                </select>
                <select className="filter-select" value={check} onChange={e => setCheck(e.target.value)} aria-label="Check">
                  <option value="ALL">All checks</option>
                  {visibleChecks.filter(c => c.count > 0).map(c => <option key={c.code} value={c.code}>{c.label} ({c.count})</option>)}
                </select>
                <select className="filter-select" value={severity} onChange={e => setSeverity(e.target.value)} aria-label="Severity">
                  <option value="ALL">All severities</option>
                  {Object.entries(SEVERITY).map(([k, s]) => <option key={k} value={k}>{s.label}</option>)}
                </select>
                {filtered && <button className="btn-ghost" onClick={clear}>Clear filters</button>}
                <button className="btn-secondary" onClick={exportItems}>⬇ Export</button>
              </div>
            </div>
            <div className="table-wrap">
              <table>
                <thead><tr><th>Severity</th><th>Item</th><th>Student</th><th>Age</th><th>Amount</th></tr></thead>
                <tbody>
                  {rows.length === 0 && (
                    <tr><td colSpan={5}><div className="empty-state"><div className="empty-title">{data.items.length ? 'Nothing matches these filters.' : 'Nothing needs attention. All checks passed.'}</div></div></td></tr>
                  )}
                  {rows.slice(0, limit).map(i => (
                    <tr key={i.id}>
                      <td><span className={`badge ${SEVERITY[i.severity].badge}`}>{SEVERITY[i.severity].label}</span></td>
                      <td style={{ maxWidth: 460 }}>
                        <div className={styles.itemTitle}>{i.title}</div>
                        <div className={styles.itemDetail}>{checkByCode[i.code]?.label} · {i.detail}</div>
                      </td>
                      <td>{i.studentName ? (
                        <>
                          <div style={{ fontWeight: 600, whiteSpace: 'nowrap' }}>{i.studentName}</div>
                          <div className={styles.muted}>{i.admissionNumber} · {i.className}{i.studentStatus && i.studentStatus !== 'ACTIVE' ? <> · <span className="badge muted">Left</span></> : ''}</div>
                        </>
                      ) : <span className={styles.muted}>—</span>}</td>
                      <td className={styles.num}>{age(i.ageDays)}</td>
                      <td className={styles.num}>{i.amount != null ? inr(i.amount) : '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {rows.length > limit && (
              <div style={{ textAlign: 'center', marginTop: 12 }}>
                <button className="btn-secondary" onClick={() => setLimit(l => l + PAGE)}>Show more ({rows.length - limit} left)</button>
              </div>
            )}
          </div>

          {data.notes?.length > 0 && <ul className={styles.notes}>{data.notes.map(n => <li key={n}>{n}</li>)}</ul>}
        </div>
      )}
    </div>
  )
}
