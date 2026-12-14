import { useCallback, useEffect, useMemo, useState } from 'react'
import { getExpenses, createExpense, deleteExpense, getIncidents, createIncident, resolveIncident, reopenIncident, deleteIncident } from '../api/transport'

const inr = n => `₹${Math.round(n || 0).toLocaleString('en-IN')}`
const localToday = () => new Date().toLocaleDateString('en-CA')
const localNow = () => { const d = new Date(); d.setSeconds(0, 0); return new Date(d - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16) }

const CATEGORIES = { FUEL: '⛽ Fuel', MAINTENANCE: '🔧 Maintenance', REPAIR: '🛠 Repair', TYRES: '🛞 Tyres', INSURANCE: '📄 Insurance', OTHER: 'Other' }
const TYPES = { BREAKDOWN: 'Breakdown', ACCIDENT: 'Accident', DELAY: 'Delay', STUDENT_BEHAVIOUR: 'Student behaviour', MEDICAL: 'Medical', OTHER: 'Other' }
const SEVERITY_BADGE = { HIGH: 'red', MEDIUM: 'orange', LOW: 'muted' }

function ErrorLine({ msg }) {
  return msg ? <div style={{ color: 'var(--red)', fontSize: 13, marginBottom: 10 }}>⚠ {msg}</div> : null
}

// ── Expenses ──────────────────────────────────────────────────────────────────
export function ExpensesTab({ vehicles }) {
  const blank = { vehicleId: '', expenseDate: localToday(), category: 'FUEL', amount: '', litres: '', odometerKm: '', vendor: '', notes: '' }
  const [list, setList] = useState([])
  const [loading, setLoading] = useState(true)
  const [form, setForm] = useState(blank)
  const [err, setErr] = useState(null)
  const [saving, setSaving] = useState(false)
  const [filterVehicle, setFilterVehicle] = useState('')
  const [filterCat, setFilterCat] = useState('')
  const load = useCallback(() => {
    setLoading(true)
    getExpenses().then(d => setList(Array.isArray(d) ? d : [])).catch(e => setErr(e.message)).finally(() => setLoading(false))
  }, [])
  useEffect(load, [load])

  const set = k => e => setForm(f => ({ ...f, [k]: e.target.value }))
  async function handleAdd(e) {
    e.preventDefault(); setErr(null)
    if (!form.vehicleId) return setErr('Choose a vehicle.')
    if (!(Number(form.amount) > 0)) return setErr('Amount must be more than 0.')
    if (!form.expenseDate || form.expenseDate > localToday()) return setErr('Date cannot be in the future.')
    if (form.category === 'FUEL' && form.litres && !(Number(form.litres) > 0)) return setErr('Litres must be more than 0.')
    setSaving(true)
    try {
      const fuel = form.category === 'FUEL'
      await createExpense(form.vehicleId, {
        expenseDate: form.expenseDate, category: form.category, amount: Number(form.amount),
        litres: fuel && form.litres ? Number(form.litres) : null,
        odometerKm: fuel && form.odometerKm ? Number(form.odometerKm) : null,
        vendor: form.vendor.trim() || null, notes: form.notes.trim() || null,
      })
      setForm(f => ({ ...blank, vehicleId: f.vehicleId, category: f.category }))
      load()
    } catch (e2) { setErr(e2.message) } finally { setSaving(false) }
  }
  async function handleDelete(id) {
    if (!confirm('Delete this expense?')) return
    try { await deleteExpense(id); load() } catch (e) { alert('Failed: ' + e.message) }
  }

  const month = localToday().slice(0, 7)
  const shown = list.filter(x => (!filterVehicle || String(x.vehicle?.vehicleId) === filterVehicle) && (!filterCat || x.category === filterCat))
  const monthTotal = list.filter(x => x.expenseDate?.startsWith(month)).reduce((a, x) => a + x.amount, 0)
  const monthFuel = list.filter(x => x.expenseDate?.startsWith(month) && x.category === 'FUEL').reduce((a, x) => a + x.amount, 0)

  return (
    <div>
      <div className="card" style={{ marginBottom: 16 }}>
        <div className="section-head">Record an Expense</div>
        <ErrorLine msg={err} />
        <form onSubmit={handleAdd}>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(170px, 1fr))', gap: 12 }}>
            <div className="form-group"><label className="form-label">Vehicle</label>
              <select className="form-select" value={form.vehicleId} onChange={set('vehicleId')} aria-label="Expense vehicle">
                <option value="">— Select —</option>
                {vehicles.map(v => <option key={v.vehicleId} value={v.vehicleId}>{v.registrationNumber}</option>)}
              </select></div>
            <div className="form-group"><label className="form-label">Category</label>
              <select className="form-select" value={form.category} onChange={set('category')} aria-label="Expense category">
                {Object.entries(CATEGORIES).map(([k, l]) => <option key={k} value={k}>{l}</option>)}
              </select></div>
            <div className="form-group"><label className="form-label">Date</label>
              <input className="form-input" type="date" max={localToday()} value={form.expenseDate} onChange={set('expenseDate')} /></div>
            <div className="form-group"><label className="form-label">Amount (₹)</label>
              <input className="form-input" type="number" min="1" step="0.01" placeholder="e.g. 5400" value={form.amount} onChange={set('amount')} /></div>
            {form.category === 'FUEL' && <>
              <div className="form-group"><label className="form-label">Litres</label>
                <input className="form-input" type="number" min="0.1" step="0.1" placeholder="e.g. 55" value={form.litres} onChange={set('litres')} /></div>
              <div className="form-group"><label className="form-label">Odometer (km)</label>
                <input className="form-input" type="number" min="0" placeholder="e.g. 18450" value={form.odometerKm} onChange={set('odometerKm')} /></div>
            </>}
            <div className="form-group"><label className="form-label">Vendor (optional)</label>
              <input className="form-input" placeholder="e.g. Indian Oil, Hebbal" value={form.vendor} onChange={set('vendor')} /></div>
            <div className="form-group"><label className="form-label">Notes (optional)</label>
              <input className="form-input" placeholder="e.g. Brake pads" value={form.notes} onChange={set('notes')} /></div>
          </div>
          <button type="submit" className="btn-primary" disabled={saving}>{saving ? 'Saving…' : '+ Add Expense'}</button>
        </form>
      </div>

      <div className="card">
        <div style={{ display: 'flex', gap: 10, alignItems: 'center', flexWrap: 'wrap', marginBottom: 12 }}>
          <div className="section-head" style={{ margin: 0, marginRight: 'auto' }}>
            Expenses <span style={{ fontWeight: 400, fontSize: 13, color: 'var(--ink-muted)' }}>· this month {inr(monthTotal)} (fuel {inr(monthFuel)})</span>
          </div>
          <select className="form-select" style={{ width: 'auto' }} value={filterVehicle} onChange={e => setFilterVehicle(e.target.value)} aria-label="Filter by vehicle">
            <option value="">All vehicles</option>{vehicles.map(v => <option key={v.vehicleId} value={v.vehicleId}>{v.registrationNumber}</option>)}
          </select>
          <select className="form-select" style={{ width: 'auto' }} value={filterCat} onChange={e => setFilterCat(e.target.value)} aria-label="Filter by category">
            <option value="">All categories</option>{Object.entries(CATEGORIES).map(([k, l]) => <option key={k} value={k}>{l}</option>)}
          </select>
        </div>
        <div className="table-wrap">
          <table>
            <thead><tr><th>Date</th><th>Vehicle</th><th>Category</th><th>Amount</th><th>Litres</th><th>₹ / L</th><th>Odometer</th><th>Vendor / Notes</th><th></th></tr></thead>
            <tbody>
              {loading ? <tr><td colSpan={9} style={{ color: 'var(--ink-muted)' }}>Loading…</td></tr>
                : shown.length === 0 ? <tr><td colSpan={9} style={{ color: 'var(--ink-muted)', textAlign: 'center', padding: 24 }}>No expenses recorded.</td></tr>
                : shown.slice(0, 200).map(x => (
                  <tr key={x.expenseId}>
                    <td>{new Date(x.expenseDate).toLocaleDateString('en-IN')}</td>
                    <td style={{ fontFamily: 'monospace', fontSize: 12 }}>{x.vehicle?.registrationNumber}</td>
                    <td>{CATEGORIES[x.category] || x.category}</td>
                    <td style={{ fontWeight: 600 }}>{inr(x.amount)}</td>
                    <td>{x.litres ?? '—'}</td>
                    <td>{x.litres ? `₹${(x.amount / x.litres).toFixed(2)}` : '—'}</td>
                    <td>{x.odometerKm != null ? `${x.odometerKm.toLocaleString('en-IN')} km` : '—'}</td>
                    <td style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{[x.vendor, x.notes].filter(Boolean).join(' · ') || '—'}</td>
                    <td><button className="btn-ghost" style={{ fontSize: 12, color: 'var(--red)' }} onClick={() => handleDelete(x.expenseId)}>Delete</button></td>
                  </tr>))}
            </tbody>
          </table>
        </div>
        {shown.length > 200 && <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 8 }}>Showing the latest 200 of {shown.length}. Use the filters to narrow down.</div>}
      </div>
    </div>
  )
}

// ── Incidents ─────────────────────────────────────────────────────────────────
export function IncidentsTab({ vehicles, routes }) {
  const blank = { vehicleId: '', routeId: '', occurredAt: localNow(), type: 'DELAY', severity: 'LOW', description: '', reportedBy: '' }
  const [list, setList] = useState([])
  const [loading, setLoading] = useState(true)
  const [form, setForm] = useState(blank)
  const [err, setErr] = useState(null)
  const [saving, setSaving] = useState(false)
  const [statusFilter, setStatusFilter] = useState('OPEN')
  const [resolving, setResolving] = useState(null)   // incidentId being resolved
  const [notes, setNotes] = useState('')
  const load = useCallback(() => {
    setLoading(true)
    getIncidents().then(d => setList(Array.isArray(d) ? d : [])).catch(e => setErr(e.message)).finally(() => setLoading(false))
  }, [])
  useEffect(load, [load])
  const set = k => e => setForm(f => ({ ...f, [k]: e.target.value }))

  // picking a route pre-selects its vehicle
  function pickRoute(e) {
    const routeId = e.target.value
    const linked = routes.find(r => String(r.routeId) === routeId)?.vehicle?.vehicleId
    setForm(f => ({ ...f, routeId, vehicleId: linked ? String(linked) : f.vehicleId }))
  }

  async function handleAdd(e) {
    e.preventDefault(); setErr(null)
    if (!form.vehicleId && !form.routeId) return setErr('Choose the vehicle or the route where it happened.')
    if (!form.description.trim()) return setErr('Describe what happened.')
    if (!form.occurredAt || form.occurredAt > localNow()) return setErr('Time cannot be in the future.')
    setSaving(true)
    try {
      await createIncident(form.vehicleId || null, form.routeId || null, {
        occurredAt: `${form.occurredAt}:00`, type: form.type, severity: form.severity,
        description: form.description.trim(), reportedBy: form.reportedBy.trim() || null,
      })
      setForm(blank); setStatusFilter('OPEN'); load()
    } catch (e2) { setErr(e2.message) } finally { setSaving(false) }
  }
  async function act(fn) {
    try { await fn(); setResolving(null); setNotes(''); load() } catch (e) { alert('Failed: ' + e.message) }
  }

  const shown = useMemo(() => list.filter(i => statusFilter === 'ALL' || i.status === statusFilter), [list, statusFilter])
  const openCount = list.filter(i => i.status === 'OPEN').length

  return (
    <div>
      <div className="card" style={{ marginBottom: 16 }}>
        <div className="section-head">Report an Incident</div>
        <ErrorLine msg={err} />
        <form onSubmit={handleAdd}>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(180px, 1fr))', gap: 12 }}>
            <div className="form-group"><label className="form-label">Route</label>
              <select className="form-select" value={form.routeId} onChange={pickRoute} aria-label="Incident route">
                <option value="">— None —</option>{routes.map(r => <option key={r.routeId} value={r.routeId}>{r.routeName}</option>)}
              </select></div>
            <div className="form-group"><label className="form-label">Vehicle</label>
              <select className="form-select" value={form.vehicleId} onChange={set('vehicleId')} aria-label="Incident vehicle">
                <option value="">— None —</option>{vehicles.map(v => <option key={v.vehicleId} value={v.vehicleId}>{v.registrationNumber}</option>)}
              </select></div>
            <div className="form-group"><label className="form-label">When</label>
              <input className="form-input" type="datetime-local" max={localNow()} value={form.occurredAt} onChange={set('occurredAt')} /></div>
            <div className="form-group"><label className="form-label">Type</label>
              <select className="form-select" value={form.type} onChange={set('type')} aria-label="Incident type">
                {Object.entries(TYPES).map(([k, l]) => <option key={k} value={k}>{l}</option>)}
              </select></div>
            <div className="form-group"><label className="form-label">Severity</label>
              <select className="form-select" value={form.severity} onChange={set('severity')} aria-label="Incident severity">
                <option value="LOW">Low</option><option value="MEDIUM">Medium</option><option value="HIGH">High</option>
              </select></div>
            <div className="form-group"><label className="form-label">Reported by (optional)</label>
              <input className="form-input" placeholder="e.g. Driver" value={form.reportedBy} onChange={set('reportedBy')} /></div>
          </div>
          <div className="form-group"><label className="form-label">What happened</label>
            <textarea className="form-input" rows={2} placeholder="e.g. Flat tyre on Whitefield main road; spare van sent" value={form.description} onChange={set('description')} /></div>
          <button type="submit" className="btn-primary" disabled={saving}>{saving ? 'Saving…' : '+ Report Incident'}</button>
        </form>
      </div>

      <div className="card">
        <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap', marginBottom: 12 }}>
          <div className="section-head" style={{ margin: 0, marginRight: 'auto' }}>Incidents <span style={{ fontWeight: 400, fontSize: 13, color: 'var(--ink-muted)' }}>· {openCount} open</span></div>
          {[['OPEN', 'Open'], ['RESOLVED', 'Resolved'], ['ALL', 'All']].map(([k, l]) => (
            <button key={k} className={statusFilter === k ? 'btn-primary' : 'btn-ghost'} style={{ fontSize: 12, padding: '4px 10px' }} onClick={() => setStatusFilter(k)}>{l}</button>
          ))}
        </div>
        {loading ? <p style={{ color: 'var(--ink-muted)' }}>Loading…</p>
          : shown.length === 0 ? <p style={{ color: 'var(--ink-muted)', textAlign: 'center', padding: 20 }}>No {statusFilter === 'ALL' ? '' : statusFilter.toLowerCase() + ' '}incidents.</p>
          : shown.map(i => (
            <div key={i.incidentId} data-incident={i.incidentId} style={{ borderTop: '1px solid var(--border)', padding: '12px 0' }}>
              <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                <span className={`badge ${SEVERITY_BADGE[i.severity]}`}>{i.severity}</span>
                <span style={{ fontWeight: 600 }}>{TYPES[i.type] || i.type}</span>
                <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
                  {new Date(i.occurredAt).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}
                  {i.route ? ` · ${i.route.routeName}` : ''}{i.vehicle ? ` · ${i.vehicle.registrationNumber}` : ''}
                </span>
                <span className={`badge ${i.status === 'OPEN' ? 'orange' : 'green'}`} style={{ marginLeft: 'auto' }}>{i.status}</span>
              </div>
              <div style={{ fontSize: 13, marginTop: 6 }}>{i.description}</div>
              {i.status === 'RESOLVED' && (
                <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 4 }}>
                  Resolved {new Date(i.resolvedAt).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}
                  {i.resolutionNotes ? ` · ${i.resolutionNotes}` : ''}
                </div>
              )}
              <div style={{ display: 'flex', gap: 6, marginTop: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                {i.status === 'OPEN' && resolving !== i.incidentId && <button className="btn-secondary" style={{ fontSize: 12, padding: '4px 10px' }} onClick={() => { setResolving(i.incidentId); setNotes('') }}>✓ Resolve</button>}
                {resolving === i.incidentId && <>
                  <input className="form-input" style={{ fontSize: 12, padding: '5px 8px', maxWidth: 320 }} placeholder="What was done? (optional)" value={notes} onChange={e => setNotes(e.target.value)} autoFocus />
                  <button className="btn-primary" style={{ fontSize: 12, padding: '4px 10px' }} onClick={() => act(() => resolveIncident(i.incidentId, notes.trim() || null))}>Save</button>
                  <button className="btn-ghost" style={{ fontSize: 12 }} onClick={() => setResolving(null)}>Cancel</button>
                </>}
                {i.status === 'RESOLVED' && <button className="btn-ghost" style={{ fontSize: 12 }} onClick={() => act(() => reopenIncident(i.incidentId))}>Reopen</button>}
                <button className="btn-ghost" style={{ fontSize: 12, color: 'var(--red)' }} onClick={() => confirm('Delete this incident?') && act(() => deleteIncident(i.incidentId))}>Delete</button>
              </div>
            </div>))}
      </div>
    </div>
  )
}
