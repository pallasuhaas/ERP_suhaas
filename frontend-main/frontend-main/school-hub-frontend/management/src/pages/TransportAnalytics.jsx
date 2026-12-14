import { useEffect, useMemo, useState } from 'react'
import styles from './TransportAnalytics.module.css'
import { HBars, MultiLine, DivergingBars, SegmentBar, inr, inrShort, pct } from '../components/charts'
import { getTransportAnalytics } from '../api/analytics'

const VEHICLE_COLORS = ['#2a78d6', '#eb6834', '#1baf7a']                 // categorical slots 1-3 (validated all-pairs)
const SEVERITY = { HIGH: { color: '#d03b3b', badge: 'red' }, MEDIUM: { color: '#ec835a', badge: 'orange' }, LOW: { color: '#fab219', ink: '#0b0b0b', badge: 'muted' } }
const TYPE_LABEL = { BREAKDOWN: 'Breakdown', ACCIDENT: 'Accident', DELAY: 'Delay', STUDENT_BEHAVIOUR: 'Student behaviour', MEDICAL: 'Medical', OTHER: 'Other' }
const CAT_LABEL = { FUEL: 'Fuel', MAINTENANCE: 'Maintenance', REPAIR: 'Repairs', TYRES: 'Tyres', INSURANCE: 'Insurance', OTHER: 'Other' }
const STATE = { ONLINE: { label: 'Online', badge: 'green' }, DELAYED: { label: 'Delayed', badge: 'orange' },
  OFFLINE: { label: 'Offline', badge: 'muted' }, NO_DATA: { label: 'No GPS data', badge: 'muted' } }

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
      {sub && <div className={styles.apiTag}>{sub}</div>}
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

const ago = m => m == null ? '—' : m < 1 ? 'just now' : m < 60 ? `${m} min ago` : m < 1440 ? `${Math.round(m / 60)} h ago` : `${Math.round(m / 1440)} days ago`
const when = d => new Date(d).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })
const hours = h => h == null ? '—' : h < 1 ? `${Math.round(h * 60)} min` : h < 48 ? `${h.toFixed(1)} h` : `${(h / 24).toFixed(1)} days`

export default function TransportAnalytics() {
  const [tab, setTab] = useState('routes')
  const [year, setYear] = useState('')
  const [data, setData] = useState(null)
  const [error, setError] = useState(null)
  const [loading, setLoading] = useState(true)
  const [sev, setSev] = useState('ALL')
  const [incStatus, setIncStatus] = useState('ALL')

  useEffect(() => {
    setLoading(true); setError(null)
    getTransportAnalytics(year).then(d => { setData(d); if (!year) setYear(d.academicYear) })
      .catch(e => setError(e.message)).finally(() => setLoading(false))
  }, [year])

  const sm = data?.summary
  const thisMonth = data?.asOf?.slice(0, 7)
  const costMonths = useMemo(() => (data?.monthlyCost || []).filter(m => m.past), [data])
  // the per-vehicle trend: complete months only, from the first month with any spend
  const trend = useMemo(() => {
    const complete = costMonths.filter(m => m.month !== thisMonth)
    const first = complete.findIndex(m => m.total > 0)
    return first < 0 ? { months: [], start: 0 } : { months: complete.slice(first), start: (data?.monthlyCost || []).indexOf(complete[first]) }
  }, [costMonths, thisMonth, data])
  const incidentRows = useMemo(() => (data?.incidents.rows || [])
    .filter(r => (sev === 'ALL' || r.severity === sev) && (incStatus === 'ALL' || r.status === incStatus)), [data, sev, incStatus])
  const startYear = Number((year || '2026').slice(0, 4))
  const yearOptions = [startYear - 1, startYear, startYear + 1].map(y => `${y}-${String((y + 1) % 100).padStart(2, '0')}`)

  const exportRoutes = () => downloadCsv(`route-performance-${data.academicYear}.csv`,
    ['Route', 'Vehicle', 'Riders', 'Seats', 'Occupancy %', 'Completed trips', 'On time %', 'Avg duration (min)', 'Estimated (min)', 'Missed pickups', 'Running cost', 'Incidents', 'Status'],
    data.routes.map(r => [r.routeName, r.vehicleReg, r.riders, r.capacity, r.occupancyPct, r.completedTrips, r.onTimePct, r.avgDurationMin,
      r.estimatedMin, r.missedPickups, r.opex, r.incidents, r.underperforming ? `Underperforming: ${r.reasons.join('; ')}` : 'OK']))

  return (
    <div>
      <div className="page-header">
        <div>
          <div className="page-title">Transport Analytics</div>
          <div className="page-sub">Fleet insights · Read-only{data ? ` · as of ${new Date(data.asOf).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })}` : ''}</div>
        </div>
        {data && <button className="btn-secondary" onClick={exportRoutes}>⬇ Export Report</button>}
      </div>

      <div className={styles.filterRow}>
        <select className="filter-select" value={year} onChange={e => setYear(e.target.value)} aria-label="Academic year">
          {yearOptions.map(y => <option key={y} value={y}>AY {y.replace('-', '–')}</option>)}
        </select>
      </div>

      <div className="tab-bar">
        {[['routes', '🗺️ Route Performance'], ['fuel', '⛽ Fuel & Expense'], ['incidents', '⚠️ Incident Review'], ['gps', '📍 Live GPS']]
          .map(([id, label]) => <button key={id} className={`tab-btn ${tab === id ? 'active' : ''}`} onClick={() => setTab(id)}>{label}</button>)}
      </div>

      {error && <div className="card" style={{ color: 'var(--red)' }}>⚠ Couldn't load transport analytics: {error}</div>}
      {loading && !data && <div className="card" style={{ color: 'var(--ink-muted)' }}>Loading…</div>}

      {/* ── Route Performance ── */}
      {tab === 'routes' && data && (
        <div style={{ opacity: loading ? 0.6 : 1 }}>
          <div className={styles.kpiRow}>
            <Kpi label="Active Routes" value={sm.activeRoutes} sub={`${sm.riders} riders · ${sm.seats} seats`} />
            <Kpi label="Avg Occupancy %" value={pct(sm.occupancyPct)} sub="riders ÷ seats on routed vehicles" />
            <Kpi label="On-Time Rate (avg)" value={pct(sm.onTimePct)} sub={`${sm.completedTrips} trips · within estimate + 10 min`} color="green" />
            <Kpi label="Underperforming" value={sm.underperformingRoutes} sub="occupancy < 50% or on-time < 80%" color={sm.underperformingRoutes ? 'red' : ''} />
          </div>

          <div className={styles.twoCol}>
            <div className="card">
              <div className={styles.cardTitle}>Per-Route Occupancy %</div>
              <div className={styles.cardSub}>Students riding ÷ seats</div>
              <HBars format={pct} rows={data.routes.filter(r => r.occupancyPct != null)
                .map(r => ({ label: r.routeName, value: r.occupancyPct, sub: `${r.riders}/${r.capacity} seats` }))} />
            </div>
            <div className="card">
              <div className={styles.cardTitle}>On-Time % per Route</div>
              <div className={styles.cardSub}>Completed trips within the estimated time + 10 min</div>
              <HBars format={pct} rows={data.routes.filter(r => r.onTimePct != null)
                .map(r => ({ label: r.routeName, value: r.onTimePct, sub: `avg ${Math.round(r.avgDurationMin)} vs ${r.estimatedMin} min` }))} />
            </div>
          </div>

          <div className="card" style={{ marginTop: 16 }}>
            <div className={styles.sectionRow}>
              <div>
                <div className={styles.cardTitle}>Route Performance Table</div>
                <div className={styles.cardSub}>Underperforming routes are flagged with the reason</div>
              </div>
              <button className="btn-secondary" onClick={exportRoutes}>⬇ Export Route Report</button>
            </div>
            <Table cols={['Route', 'Vehicle', 'Riders / Seats', 'Occupancy', 'On Time', 'Avg vs Est. (min)', 'Missed Pickups', 'Incidents', 'Running Cost', 'Status']}
              rows={data.routes.map(r => (
                <tr key={r.routeId}>
                  <td style={{ fontWeight: 600 }}>{r.routeName}</td>
                  <td style={{ fontFamily: 'monospace', fontSize: 12, whiteSpace: 'nowrap' }}>{r.vehicleReg || '—'}</td>
                  <td>{r.capacity ? `${r.riders} / ${r.capacity}` : r.riders}</td>
                  <td>{pct(r.occupancyPct)}</td><td>{pct(r.onTimePct)}</td>
                  <td>{r.avgDurationMin == null ? '—' : `${Math.round(r.avgDurationMin)} / ${r.estimatedMin ?? '—'}`}</td>
                  <td>{r.missedPickups}</td><td>{r.incidents}</td><td>{inr(r.opex)}</td>
                  <td>{r.underperforming
                    ? <span className="badge red" title={r.reasons.join('\n')}>Underperforming</span>
                    : r.completedTrips || r.riders ? <span className="badge green">OK</span> : <span className="badge muted">No activity</span>}
                    {r.underperforming && <div style={{ fontSize: 11, color: 'var(--ink-muted)', marginTop: 3 }}>{r.reasons.join(' · ')}</div>}
                  </td>
                </tr>))} />
          </div>
        </div>
      )}

      {/* ── Fuel & Expense ── */}
      {tab === 'fuel' && data && (
        <div style={{ opacity: loading ? 0.6 : 1 }}>
          <div className={styles.kpiRow}>
            <Kpi label="Total Transport OpEx" value={inrShort(sm.totalOpex)} sub={`fuel ${inr(sm.fuelCost)} · ${inr(sm.costPerRider)} per rider`} />
            <Kpi label="Avg Fuel Cost / Vehicle" value={inrShort(sm.avgFuelCostPerVehicle)} sub="this academic year so far" />
            <Kpi label="Month-on-Month Change" value={sm.momChangePct == null ? '—' : `${sm.momChangePct > 0 ? '+' : ''}${pct(sm.momChangePct)}`}
              sub={sm.momMonth ? `${sm.momMonth} vs the month before (complete months)` : 'needs two complete months'}
              color={sm.momChangePct > 0 ? 'orange' : sm.momChangePct < 0 ? 'green' : ''} />
            <Kpi label="Highest Cost Route" value={sm.highestCostRoute ? sm.highestCostRoute.replace(/^Demo /, '') : '—'} sub={sm.highestCostRoute ? inr(sm.highestCostRouteAmount) : ''} />
          </div>

          <div className={styles.twoCol}>
            <div className="card">
              <div className={styles.cardTitle}>Monthly Running Cost per Vehicle</div>
              <div className={styles.cardSub}>Fuel, servicing, repairs, tyres, insurance · complete months</div>
              <MultiLine labels={trend.months.map(m => m.label)}
                series={data.costByVehicle.slice(0, 3).map((v, i) => ({ name: v.registrationNumber, color: VEHICLE_COLORS[i],
                  values: v.monthly.slice(trend.start, trend.start + trend.months.length) }))} />
              {data.costByVehicle.length > 3 && <div className={styles.apiTag}>Showing the 3 costliest vehicles; all are in the table below.</div>}
            </div>
            <div className="card">
              <div className={styles.cardTitle}>Month-on-Month Variance</div>
              <div className={styles.cardSub}>
                Total running cost vs the previous complete month
                {costMonths.some(m => m.month === thisMonth) && ` · ${costMonths.find(m => m.month === thisMonth).label.split(' ')[0]} is month-to-date (so far), compared once it ends`}
              </div>
              <DivergingBars rows={costMonths.map(m => ({ label: m.month === thisMonth ? `${m.label} (so far)` : m.label, value: m.changePct,
                tip: [['Change', m.changePct == null ? '—' : `${m.changePct > 0 ? '+' : ''}${m.changePct}%`], ['This month', inr(m.total)], ['Fuel', inr(m.fuel)]] }))} />
            </div>
          </div>

          <div className={styles.twoCol} style={{ marginTop: 16 }}>
            <div className="card">
              <div className={styles.cardTitle}>Cost by Category</div>
              <div className={styles.cardSub}>Where the money goes</div>
              <HBars rows={data.costByCategory.map(c => ({ label: CAT_LABEL[c.category] || c.category, value: c.amount, sub: `${c.entries} ${c.entries === 1 ? 'entry' : 'entries'}` }))} />
            </div>
            <div className="card">
              <div className={styles.sectionRow}>
                <div className={styles.cardTitle}>Cost per Vehicle</div>
                <button className="btn-secondary" onClick={() => downloadCsv(`vehicle-costs-${data.academicYear}.csv`,
                  ['Vehicle', 'Total', 'Fuel', 'Litres', 'Avg ₹/L', ...costMonths.map(m => m.label)],
                  data.costByVehicle.map(v => [v.registrationNumber, v.total, v.fuel, v.litres, v.litres ? (v.fuel / v.litres).toFixed(2) : '', ...v.monthly.slice(0, costMonths.length)]))}>⬇ Export</button>
              </div>
              <Table cols={['Vehicle', 'Total', 'Fuel', 'Litres', 'Avg ₹/L']}
                rows={data.costByVehicle.map(v => (
                  <tr key={v.vehicleId}><td style={{ fontFamily: 'monospace', fontSize: 12 }}>{v.registrationNumber}</td>
                    <td>{inr(v.total)}</td><td>{inr(v.fuel)}</td><td>{v.litres ? v.litres.toLocaleString('en-IN') : '—'}</td>
                    <td>{v.litres ? `₹${(v.fuel / v.litres).toFixed(2)}` : '—'}</td></tr>))} empty="No expenses recorded yet." />
            </div>
          </div>
        </div>
      )}

      {/* ── Incident Review ── */}
      {tab === 'incidents' && data && (() => {
        const inc = data.incidents
        return (
          <div style={{ opacity: loading ? 0.6 : 1 }}>
            <div className={styles.kpiRow}>
              <Kpi label="Incidents (last 30 days)" value={inc.last30Days} sub={`${inc.rows.length} this academic year`} />
              <Kpi label="High Severity" value={inc.high} sub="this academic year" color="red" />
              <Kpi label="Open Now" value={inc.open} sub={`${inc.resolved} resolved`} color={inc.open ? 'orange' : 'green'} />
              <Kpi label="Avg Time to Resolve" value={hours(inc.avgHoursToResolve)} sub="reported → resolved" color="green" />
            </div>

            <div className={styles.twoCol}>
              <div className="card">
                <div className={styles.cardTitle}>Incidents by Severity</div>
                <div className={styles.cardSub}>This academic year</div>
                <SegmentBar parts={['HIGH', 'MEDIUM', 'LOW'].map(k => ({ label: k[0] + k.slice(1).toLowerCase(), value: inc[k.toLowerCase()], color: SEVERITY[k].color, ink: SEVERITY[k].ink }))} />
                <div style={{ marginTop: 16 }}>
                  <div className={styles.cardSub} style={{ marginBottom: 4 }}>By type</div>
                  <HBars format={v => `${v}`} rows={inc.byType.map(t => ({ label: TYPE_LABEL[t.name] || t.name, value: t.count }))} />
                </div>
              </div>
              <div className="card">
                <div className={styles.cardTitle}>Incidents by Route / Bus</div>
                <div className={styles.cardSub}>This academic year</div>
                <HBars format={v => `${v}`} rows={inc.byRoute.map(r => ({ label: r.name, value: r.count }))} />
              </div>
            </div>

            <div className="card" style={{ marginTop: 16 }}>
              <div className={styles.sectionRow}>
                <div>
                  <div className={styles.cardTitle}>All Incidents</div>
                  <div className={styles.cardSub}>Recorded by the transport desk in the Admin portal</div>
                </div>
                <div style={{ display: 'flex', gap: 8 }}>
                  <select className="filter-select" value={sev} onChange={e => setSev(e.target.value)} aria-label="Severity">
                    <option value="ALL">All severities</option><option value="HIGH">High</option><option value="MEDIUM">Medium</option><option value="LOW">Low</option>
                  </select>
                  <select className="filter-select" value={incStatus} onChange={e => setIncStatus(e.target.value)} aria-label="Status">
                    <option value="ALL">All statuses</option><option value="OPEN">Open</option><option value="RESOLVED">Resolved</option>
                  </select>
                  <button className="btn-secondary" onClick={() => downloadCsv(`incidents-${data.academicYear}.csv`,
                    ['ID', 'When', 'Type', 'Severity', 'Route', 'Vehicle', 'Description', 'Status', 'Resolved', 'Hours to resolve'],
                    incidentRows.map(r => [r.incidentId, r.occurredAt, r.type, r.severity, r.routeName, r.vehicleReg, r.description, r.status, r.resolvedAt, r.hoursToResolve]))}>⬇ Full Report</button>
                </div>
              </div>
              <Table empty="No incidents match." cols={['ID', 'When', 'Route / Bus', 'Type', 'Severity', 'Description', 'Status', 'Time to Resolve']}
                rows={incidentRows.map(r => (
                  <tr key={r.incidentId}>
                    <td>#{r.incidentId}</td><td style={{ whiteSpace: 'nowrap' }}>{when(r.occurredAt)}</td>
                    <td>{r.routeName || '—'}<div style={{ fontSize: 11, color: 'var(--ink-muted)', fontFamily: 'monospace' }}>{r.vehicleReg}</div></td>
                    <td>{TYPE_LABEL[r.type] || r.type}</td>
                    <td><span className={`badge ${SEVERITY[r.severity]?.badge || 'muted'}`}>{r.severity}</span></td>
                    <td style={{ maxWidth: 320 }}>{r.description}</td>
                    <td><span className={`badge ${r.status === 'OPEN' ? 'orange' : 'green'}`}>{r.status}</span></td>
                    <td>{hours(r.hoursToResolve)}</td>
                  </tr>))} />
            </div>
          </div>
        )
      })()}

      {/* ── Live GPS ── */}
      {tab === 'gps' && data && (() => {
        const f = data.fleet
        const located = f.vehicles.filter(v => v.latitude != null)
        const lats = located.map(v => v.latitude), lngs = located.map(v => v.longitude)
        const pad = 0.01, minLat = Math.min(...lats) - pad, maxLat = Math.max(...lats) + pad, minLng = Math.min(...lngs) - pad, maxLng = Math.max(...lngs) + pad
        return (
          <div style={{ opacity: loading ? 0.6 : 1 }}>
            <div className={styles.readOnlyBanner}>
              <span className={styles.readOnlyIcon}>👁️</span>
              <div>
                <div className={styles.readOnlyTitle}>View-Only Mode</div>
                <div className={styles.readOnlyDesc}>Last known position of each vehicle from its GPS pings. A vehicle with no ping in 30 minutes is shown as offline.</div>
              </div>
            </div>

            <div className={styles.kpiRow} style={{ marginBottom: 16 }}>
              <Kpi label="Active Vehicles" value={f.activeVehicles} sub={`${f.online} online now`} />
              <Kpi label="Delayed" value={f.delayed} sub="latest ping reports a delay" color={f.delayed ? 'orange' : ''} />
              <Kpi label="Offline / No Signal" value={f.offline + f.noData} sub={`${f.offline} offline · ${f.noData} never pinged`} />
              <Kpi label="Students on Board" value={f.studentsOnBoard} sub="picked up, not yet dropped, on today's running trips" />
            </div>

            <div className="card" style={{ padding: 0, overflow: 'hidden' }}>
              <div className={styles.mapHeader}>
                <span className={styles.mapTitle}>Last Known Positions</span>
                <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>relative positions · no street map</span>
              </div>
              {located.length === 0 ? <div className="empty-state" style={{ padding: 32 }}><div className="empty-title">No GPS pings received yet.</div></div> : (
                <div style={{ position: 'relative', height: 260, margin: 16, background: 'var(--surface)', borderRadius: 12 }} role="img"
                  aria-label={located.map(v => `${v.registrationNumber} ${STATE[v.state].label}`).join(', ')}>
                  {located.map(v => {
                    // keep markers 12-88% inside the box so labels and badges never clip
                    const x = 12 + ((v.longitude - minLng) / (maxLng - minLng)) * 76, y = 12 + (1 - (v.latitude - minLat) / (maxLat - minLat)) * 76
                    return (
                      <div key={v.vehicleId} style={{ position: 'absolute', left: `${x}%`, top: `${y}%`, transform: 'translate(-50%, -50%)', textAlign: 'center' }}
                        title={`${v.registrationNumber} · ${STATE[v.state].label} · ${ago(v.minutesAgo)}`}>
                        <div style={{ fontSize: 22, opacity: v.state === 'OFFLINE' ? 0.4 : 1 }}>🚌</div>
                        <div style={{ fontSize: 11, fontWeight: 600, whiteSpace: 'nowrap' }}>{v.registrationNumber}</div>
                        <span className={`badge ${STATE[v.state].badge}`} style={{ fontSize: 9, padding: '1px 6px' }}>{STATE[v.state].label}</span>
                      </div>
                    )
                  })}
                </div>
              )}
            </div>

            <div className="card" style={{ marginTop: 16 }}>
              <div className={styles.cardTitle} style={{ marginBottom: 12 }}>Fleet Status</div>
              <Table cols={['Vehicle', 'Route', 'Driver', 'Status', 'Last Ping', 'Location']}
                rows={f.vehicles.map(v => (
                  <tr key={v.vehicleId}>
                    <td style={{ fontFamily: 'monospace', fontSize: 12 }}>{v.registrationNumber}<div style={{ fontFamily: 'inherit', fontSize: 11, color: 'var(--ink-muted)' }}>{v.vehicleType}</div></td>
                    <td>{v.routeName || '—'}</td><td>{v.driverName || '—'}</td>
                    <td><span className={`badge ${STATE[v.state].badge}`}>{STATE[v.state].label}</span></td>
                    <td>{ago(v.minutesAgo)}</td>
                    <td>{v.latitude == null ? '—' : <a href={`https://www.google.com/maps?q=${v.latitude},${v.longitude}`} target="_blank" rel="noreferrer">{v.latitude.toFixed(4)}, {v.longitude.toFixed(4)} ↗</a>}</td>
                  </tr>))} />
            </div>
          </div>
        )
      })()}
    </div>
  )
}
