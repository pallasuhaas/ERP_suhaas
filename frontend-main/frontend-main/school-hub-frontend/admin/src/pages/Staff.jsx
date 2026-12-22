import { useEffect, useMemo, useState } from 'react'
import {
  getStaff, createStaff, updateStaff, deleteStaff, markStaffLeft, rejoinStaff,
  STAFF_TYPES, STAFF_EXIT_REASONS, DEPARTMENTS, DESIGNATIONS,
} from '../api/staff'

const TYPE_LABEL = Object.fromEntries(STAFF_TYPES)
const REASON_LABEL = Object.fromEntries(STAFF_EXIT_REASONS)
const localToday = () => new Date().toLocaleDateString('en-CA') // YYYY-MM-DD in local time
const day = d => d ? new Date(d).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '—'
const blank = () => ({ employeeCode: '', firstName: '', lastName: '', gender: 'Female', phone: '', email: '',
  staffType: 'TEACHING', department: '', designation: '', joiningDate: localToday() })

/** Same checks as the backend, so most mistakes are caught before saving. Returns an error message or null. */
export function staffFormError(f) {
  if (![f.employeeCode, f.firstName, f.lastName, f.department, f.designation].every(v => String(v ?? '').trim()))
    return 'Employee code, first name, last name, department and designation are required.'
  if (!/^\d{10}$/.test(String(f.phone ?? '').replace(/[\s-]/g, ''))) return 'Phone must be 10 digits.'
  if (f.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(f.email.trim())) return 'Email address looks wrong.'
  if (!f.joiningDate) return 'Joining date is required.'
  if (String(f.joiningDate).slice(0, 10) > localToday()) return 'Joining date cannot be in the future.'
  return null
}

function Banner({ kind, children, onClose }) {
  if (!children) return null
  const red = kind === 'error'
  return (
    <div role={red ? 'alert' : 'status'} style={{ background: red ? 'var(--red-light)' : 'var(--green-light, #e8f5ec)', color: red ? 'var(--red)' : 'var(--green)',
      border: red ? 'none' : '1px solid var(--green)', padding: '8px 12px', borderRadius: 8, fontSize: 13, marginBottom: 12, display: 'flex', justifyContent: 'space-between', gap: 8 }}>
      <span>{red ? '⚠ ' : '✓ '}{children}</span>
      {onClose && <button className="btn-ghost" style={{ fontSize: 12, padding: 0 }} onClick={onClose} aria-label="Dismiss">✕</button>}
    </div>
  )
}

function StaffForm({ initial, onSave, onCancel, saving, error, title }) {
  const [f, setF] = useState(initial)
  const set = (k, v) => setF(x => ({ ...x, [k]: v }))
  const field = (label, key, props = {}) => (
    <label style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: 12, fontWeight: 600 }}>
      {label}
      <input className="form-input" value={f[key] ?? ''} onChange={e => set(key, e.target.value)} {...props} />
    </label>
  )
  return (
    <form className="card" style={{ marginBottom: 16 }} noValidate onSubmit={e => { e.preventDefault(); onSave(f) }} aria-label={title}>
      <div style={{ fontFamily: 'Fraunces, serif', fontWeight: 700, fontSize: 16, marginBottom: 12 }}>{title}</div>
      <Banner kind="error">{error}</Banner>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(180px, 1fr))', gap: 12, marginBottom: 14 }}>
        {field('Employee code', 'employeeCode', { placeholder: 'e.g. EMP042' })}
        {field('First name', 'firstName')}
        {field('Last name', 'lastName')}
        <label style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: 12, fontWeight: 600 }}>
          Gender
          <select className="form-input" value={f.gender ?? ''} onChange={e => set('gender', e.target.value)}>
            {['Female', 'Male', 'Other'].map(g => <option key={g}>{g}</option>)}
          </select>
        </label>
        {field('Phone', 'phone', { inputMode: 'numeric', placeholder: '10 digits' })}
        {field('Email (optional)', 'email', { type: 'email' })}
        <label style={{ display: 'flex', flexDirection: 'column', gap: 4, fontSize: 12, fontWeight: 600 }}>
          Staff type
          <select className="form-input" value={f.staffType} onChange={e => set('staffType', e.target.value)}>
            {STAFF_TYPES.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
          </select>
        </label>
        {field('Department', 'department', { list: 'staff-departments' })}
        {field('Designation', 'designation', { list: 'staff-designations' })}
        {field('Joining date', 'joiningDate', { type: 'date', max: localToday() })}
      </div>
      <datalist id="staff-departments">{DEPARTMENTS.map(d => <option key={d} value={d} />)}</datalist>
      <datalist id="staff-designations">{DESIGNATIONS.map(d => <option key={d} value={d} />)}</datalist>
      <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
        <button type="button" className="btn-secondary" onClick={onCancel}>Cancel</button>
        <button type="submit" className="btn-primary" disabled={saving}>{saving ? 'Saving…' : 'Save'}</button>
      </div>
    </form>
  )
}

function LeaveDialog({ member, onClose, onDone }) {
  const [exitDate, setExitDate] = useState(localToday())
  const [exitReason, setExitReason] = useState('')
  const [error, setError] = useState(null)
  const [saving, setSaving] = useState(false)
  const joined = String(member.joiningDate || '').slice(0, 10)

  useEffect(() => {
    const onKey = e => { if (e.key === 'Escape') onClose() }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onClose])

  async function submit(e) {
    e.preventDefault()
    if (!exitDate) return setError('Choose the leaving date.')
    if (exitDate > localToday()) return setError('Leaving date cannot be in the future.')
    if (joined && exitDate < joined) return setError(`Leaving date cannot be before the joining date (${day(joined)}).`)
    if (!exitReason) return setError('Choose why they are leaving.')
    setSaving(true); setError(null)
    try {
      await markStaffLeft(member.staffId, { exitDate, exitReason })
      onDone(`${member.firstName} ${member.lastName} marked as left on ${day(exitDate)}.`)
    } catch (err) { setError(err.message) } finally { setSaving(false) }
  }

  return (
    <div onClick={onClose} style={{ position: 'fixed', inset: 0, background: 'rgba(15,17,23,0.45)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1000, padding: 16 }}>
      <form role="dialog" aria-modal="true" aria-labelledby="staff-leave-title" onSubmit={submit} onClick={e => e.stopPropagation()} noValidate
        className="card" style={{ width: '100%', maxWidth: 420, padding: 22 }}>
        <div id="staff-leave-title" style={{ fontFamily: 'Fraunces, serif', fontWeight: 700, fontSize: 17, marginBottom: 4 }}>Mark as left</div>
        <div style={{ fontSize: 13, color: 'var(--ink-muted)', marginBottom: 16 }}>
          {member.firstName} {member.lastName} · {member.employeeCode} · {member.designation}
        </div>
        <Banner kind="error">{error}</Banner>
        <label style={{ display: 'block', fontSize: 12, fontWeight: 600, marginBottom: 4 }} htmlFor="staff-leave-date">Leaving date</label>
        <input id="staff-leave-date" type="date" className="form-input" value={exitDate} min={joined || undefined} max={localToday()}
          onChange={e => setExitDate(e.target.value)} style={{ width: '100%', marginBottom: 12 }} />
        <label style={{ display: 'block', fontSize: 12, fontWeight: 600, marginBottom: 4 }} htmlFor="staff-leave-reason">Reason</label>
        <select id="staff-leave-reason" className="form-input" value={exitReason} onChange={e => setExitReason(e.target.value)} style={{ width: '100%', marginBottom: 16 }}>
          <option value="">Select a reason…</option>
          {STAFF_EXIT_REASONS.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
        </select>
        <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
          <button type="button" className="btn-secondary" onClick={onClose}>Cancel</button>
          <button type="submit" className="btn-danger" disabled={saving}>{saving ? 'Saving…' : 'Mark as left'}</button>
        </div>
      </form>
    </div>
  )
}

export default function Staff() {
  const [tab, setTab] = useState('active')
  const [staff, setStaff] = useState(null)
  const [loadError, setLoadError] = useState(null)
  const [message, setMessage] = useState(null)
  const [error, setError] = useState(null)
  const [search, setSearch] = useState('')
  const [type, setType] = useState('ALL')
  const [dept, setDept] = useState('ALL')
  const [editing, setEditing] = useState(null)   // null | 'new' | staff object
  const [formError, setFormError] = useState(null)
  const [saving, setSaving] = useState(false)
  const [leaving, setLeaving] = useState(null)

  const load = () => getStaff().then(list => { setStaff(list); setLoadError(null) }).catch(e => { setStaff([]); setLoadError(e.message) })
  useEffect(() => { load() }, [])

  const active = useMemo(() => (staff || []).filter(s => s.status === 'ACTIVE'), [staff])
  const left = useMemo(() => (staff || []).filter(s => s.status === 'LEFT')
    .sort((a, b) => String(b.exitDate).localeCompare(String(a.exitDate))), [staff])
  const departments = useMemo(() => [...new Set((staff || []).map(s => s.department))].sort(), [staff])
  const list = (tab === 'left' ? left : active).filter(s => {
    const q = search.trim().toLowerCase()
    return (!q || `${s.firstName} ${s.lastName} ${s.employeeCode} ${s.designation}`.toLowerCase().includes(q))
      && (type === 'ALL' || s.staffType === type) && (dept === 'ALL' || s.department === dept)
  })
  const teaching = active.filter(s => s.staffType === 'TEACHING').length

  async function save(f) {
    const err = staffFormError(f)
    if (err) return setFormError(err)
    setSaving(true); setFormError(null)
    const body = { ...f, phone: String(f.phone).replace(/[\s-]/g, ''), email: f.email?.trim() || null }
    try {
      if (editing === 'new') await createStaff(body)
      else await updateStaff(editing.staffId, body)
      await load()
      setMessage(`${f.firstName} ${f.lastName} ${editing === 'new' ? 'added' : 'updated'}.`)
      setEditing(null)
    } catch (e) { setFormError(e.message) } finally { setSaving(false) }
  }

  async function rejoin(s) {
    if (!window.confirm(`Mark ${s.firstName} ${s.lastName} as rejoined? Their leaving date is cleared.`)) return
    setError(null); setMessage(null)
    try { await rejoinStaff(s.staffId); await load(); setMessage(`${s.firstName} ${s.lastName} is back on the active list.`) }
    catch (e) { setError(e.message) }
  }

  async function remove(s) {
    if (!window.confirm(`Delete ${s.firstName} ${s.lastName} permanently? Use "Left" instead if they have left the school; deleting removes them from all staff figures.`)) return
    setError(null); setMessage(null)
    try { await deleteStaff(s.staffId); await load(); setMessage(`${s.firstName} ${s.lastName} deleted.`) }
    catch (e) { setError(e.message) }
  }

  return (
    <div>
      <div className="page-header">
        <div>
          <div className="page-title">Staff</div>
          <div className="page-sub">{staff == null ? 'Loading…' : `${active.length} active · ${teaching} teaching · ${active.length - teaching} non-teaching`}</div>
        </div>
        <button className="btn-primary" onClick={() => { setEditing('new'); setFormError(null); setMessage(null) }}>+ Add Staff</button>
      </div>

      <div className="tab-bar">
        {[['active', `Active (${active.length})`], ['left', `🚪 Left (${left.length})`]].map(([id, label]) => (
          <button key={id} className={`tab-btn ${tab === id ? 'active' : ''}`} onClick={() => { setTab(id); setMessage(null); setError(null) }}>{label}</button>
        ))}
      </div>

      <Banner kind="ok" onClose={() => setMessage(null)}>{message}</Banner>
      <Banner kind="error">{error || loadError}</Banner>

      {editing && (
        <StaffForm key={editing === 'new' ? 'new' : editing.staffId} title={editing === 'new' ? 'Add staff member' : `Edit ${editing.firstName} ${editing.lastName}`}
          initial={editing === 'new' ? blank() : { ...editing, email: editing.email || '' }}
          onSave={save} onCancel={() => { setEditing(null); setFormError(null) }} saving={saving} error={formError} />
      )}

      <div className="search-bar" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', marginBottom: 12 }}>
        <input className="search-input" placeholder="Search name, code or designation…" value={search} onChange={e => setSearch(e.target.value)} aria-label="Search staff" />
        <select className="filter-select" value={type} onChange={e => setType(e.target.value)} aria-label="Staff type">
          <option value="ALL">All types</option>
          {STAFF_TYPES.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
        </select>
        <select className="filter-select" value={dept} onChange={e => setDept(e.target.value)} aria-label="Department">
          <option value="ALL">All departments</option>
          {departments.map(d => <option key={d} value={d}>{d}</option>)}
        </select>
      </div>

      {staff == null ? (
        <div className="card" style={{ padding: 32, textAlign: 'center', color: 'var(--ink-muted)' }}>Loading staff…</div>
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Code</th><th>Name</th><th>Type</th><th>Department</th><th>Designation</th><th>Phone</th>
                <th>Joined</th>{tab === 'left' && <><th>Left on</th><th>Reason</th></>}<th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {list.length === 0 && (
                <tr><td colSpan={tab === 'left' ? 10 : 8} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 24 }}>
                  {(tab === 'left' ? left : active).length === 0 ? (tab === 'left' ? 'No staff have left.' : 'No staff yet. Use "+ Add Staff".') : 'No staff match your filters.'}
                </td></tr>
              )}
              {list.map(s => (
                <tr key={s.staffId}>
                  <td style={{ fontFamily: 'monospace', fontSize: 12 }}>{s.employeeCode}</td>
                  <td style={{ fontWeight: 600, whiteSpace: 'nowrap' }}>{s.firstName} {s.lastName}</td>
                  <td><span className={`badge ${s.staffType === 'TEACHING' ? 'blue' : 'muted'}`}>{TYPE_LABEL[s.staffType]}</span></td>
                  <td>{s.department}</td>
                  <td>{s.designation}</td>
                  <td style={{ whiteSpace: 'nowrap' }}>{s.phone}</td>
                  <td style={{ whiteSpace: 'nowrap' }}>{day(s.joiningDate)}</td>
                  {tab === 'left' && <><td style={{ whiteSpace: 'nowrap' }}>{day(s.exitDate)}</td><td>{REASON_LABEL[s.exitReason] || '—'}</td></>}
                  <td>
                    <div style={{ display: 'flex', gap: 4 }}>
                      <button className="btn-ghost" style={{ fontSize: 12 }} onClick={() => { setEditing(s); setFormError(null); setMessage(null); window.scrollTo({ top: 0, behavior: 'smooth' }) }}>Edit</button>
                      {tab === 'active'
                        ? <button className="btn-ghost" style={{ fontSize: 12, color: 'var(--orange)' }} onClick={() => { setMessage(null); setLeaving(s) }}>Left</button>
                        : <button className="btn-ghost" style={{ fontSize: 12 }} onClick={() => rejoin(s)}>Rejoin</button>}
                      <button className="btn-ghost" style={{ fontSize: 12, color: 'var(--red)' }} onClick={() => remove(s)}>Delete</button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {leaving && (
        <LeaveDialog member={leaving} onClose={() => setLeaving(null)}
          onDone={async msg => { setLeaving(null); await load(); setMessage(msg) }} />
      )}
    </div>
  )
}
