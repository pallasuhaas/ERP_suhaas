// Students who leave / come back, and seats per class. Used by the Students page.
import { useEffect, useMemo, useState } from 'react'
import {
  EXIT_REASONS, getLeftStudents, markStudentLeft, readmitStudent,
  getClassCapacities, createClassCapacity, updateClassCapacity, deleteClassCapacity,
} from '../api/students'

const REASON_LABEL = Object.fromEntries(EXIT_REASONS)
const localToday = () => new Date().toLocaleDateString('en-CA') // YYYY-MM-DD in local time
const day = d => d ? new Date(d).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' }) : '—'

function Banner({ kind, children }) {
  if (!children) return null
  const red = kind === 'error'
  return (
    <div role={red ? 'alert' : 'status'} style={{ background: red ? 'var(--red-light)' : 'var(--green-light, #e8f5ec)', color: red ? 'var(--red)' : 'var(--green)',
      border: red ? 'none' : '1px solid var(--green)', padding: '8px 12px', borderRadius: 8, fontSize: 13, marginBottom: 12 }}>
      {red ? '⚠ ' : '✓ '}{children}
    </div>
  )
}

// ── Mark as left ────────────────────────────────────────────────────────────
export function LeaveDialog({ student, onClose, onDone }) {
  const [exitDate, setExitDate] = useState(localToday())
  const [exitReason, setExitReason] = useState('')
  const [error, setError] = useState(null)
  const [saving, setSaving] = useState(false)
  const admitted = String(student.admissionDate || '').slice(0, 10)

  useEffect(() => {
    const onKey = e => { if (e.key === 'Escape') onClose() }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onClose])

  async function submit(e) {
    e.preventDefault()
    if (!exitDate) return setError('Choose the leaving date.')
    if (exitDate > localToday()) return setError('Leaving date cannot be in the future.')
    if (admitted && exitDate < admitted) return setError(`Leaving date cannot be before the admission date (${day(admitted)}).`)
    if (!exitReason) return setError('Choose why the student is leaving.')
    setSaving(true); setError(null)
    try {
      await markStudentLeft(student.studentId, { exitDate, exitReason })
      onDone(`${student.firstName} ${student.lastName} marked as left on ${day(exitDate)}.`)
    } catch (err) {
      setError(err.message)
    } finally {
      setSaving(false)
    }
  }

  return (
    <div onClick={onClose} style={{ position: 'fixed', inset: 0, background: 'rgba(15,17,23,0.45)', display: 'flex', alignItems: 'center', justifyContent: 'center', zIndex: 1000, padding: 16 }}>
      <form role="dialog" aria-modal="true" aria-labelledby="leave-title" onSubmit={submit} onClick={e => e.stopPropagation()} noValidate
        className="card" style={{ width: '100%', maxWidth: 420, padding: 22 }}>
        <div id="leave-title" style={{ fontFamily: 'Fraunces, serif', fontWeight: 700, fontSize: 17, marginBottom: 4 }}>Mark as left</div>
        <div style={{ fontSize: 13, color: 'var(--ink-muted)', marginBottom: 16 }}>
          {student.firstName} {student.lastName} · {student.admissionNumber} · Grade {student.gradeLevel}{student.section ? `-${student.section}` : ''}
        </div>
        <Banner kind="error">{error}</Banner>
        <label style={{ display: 'block', fontSize: 12, fontWeight: 600, marginBottom: 4 }} htmlFor="leave-date">Leaving date</label>
        <input id="leave-date" type="date" className="form-input" value={exitDate} min={admitted || undefined} max={localToday()}
          onChange={e => setExitDate(e.target.value)} style={{ width: '100%', marginBottom: 12 }} />
        <label style={{ display: 'block', fontSize: 12, fontWeight: 600, marginBottom: 4 }} htmlFor="leave-reason">Reason</label>
        <select id="leave-reason" className="form-input" value={exitReason} onChange={e => setExitReason(e.target.value)} style={{ width: '100%', marginBottom: 14 }}>
          <option value="">Select a reason…</option>
          {EXIT_REASONS.map(([k, label]) => <option key={k} value={k}>{label}</option>)}
        </select>
        <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginBottom: 16, lineHeight: 1.5 }}>
          The student moves to the <b>Left / Transferred</b> tab. Their fee, transport and chat records are kept, and they can be re-admitted later.
        </div>
        <div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
          <button type="button" className="btn-secondary" onClick={onClose}>Cancel</button>
          <button type="submit" className="btn-danger" disabled={saving}>{saving ? 'Saving…' : 'Mark as left'}</button>
        </div>
      </form>
    </div>
  )
}

// ── Left / Transferred tab ──────────────────────────────────────────────────
export function LeftStudentsTab({ onChanged }) {
  const [rows, setRows] = useState(null)
  const [error, setError] = useState(null)
  const [message, setMessage] = useState(null)

  const load = () => getLeftStudents().then(setRows).catch(e => { setRows([]); setError(e.message) })
  useEffect(() => { load() }, [])

  async function readmit(s) {
    if (!window.confirm(`Re-admit ${s.firstName} ${s.lastName}? They return to the Student List and their leaving date is cleared.`)) return
    setError(null); setMessage(null)
    try {
      await readmitStudent(s.studentId)
      await load()
      setMessage(`${s.firstName} ${s.lastName} re-admitted. They are back on the Student List.`)
      onChanged?.()
    } catch (e) { setError(e.message) }
  }

  if (rows == null) return <div className="card" style={{ padding: 32, textAlign: 'center', color: 'var(--ink-muted)' }}>Loading…</div>
  return (
    <div>
      <Banner kind="error">{error}</Banner>
      <Banner kind="ok">{message}</Banner>
      {rows.length === 0 ? (
        <div className="card" style={{ padding: 40, textAlign: 'center' }}>
          <div style={{ fontSize: 32, marginBottom: 12 }}>🚪</div>
          <div style={{ fontWeight: 700, marginBottom: 8 }}>No students have left</div>
          <div style={{ color: 'var(--ink-muted)', fontSize: 13 }}>Use "Left" on a student in the Student List to record a transfer or withdrawal.</div>
        </div>
      ) : (
        <div className="table-wrap">
          <table>
            <thead><tr><th>Adm No.</th><th>Name</th><th>Class</th><th>Admitted</th><th>Left on</th><th>Reason</th><th>Actions</th></tr></thead>
            <tbody>
              {rows.map(s => (
                <tr key={s.studentId}>
                  <td style={{ fontFamily: 'monospace', fontSize: 12 }}>{s.admissionNumber}</td>
                  <td style={{ fontWeight: 600 }}>{s.firstName} {s.lastName}</td>
                  <td>Grade {s.gradeLevel}{s.section ? `-${s.section}` : ''}</td>
                  <td style={{ whiteSpace: 'nowrap' }}>{day(s.admissionDate)}</td>
                  <td style={{ whiteSpace: 'nowrap' }}>{day(s.exitDate)}</td>
                  <td>{REASON_LABEL[s.exitReason] || (s.status === 'TRANSFERRED' ? 'Transferred' : '—')}</td>
                  <td><button className="btn-secondary" style={{ fontSize: 12, padding: '4px 10px' }} onClick={() => readmit(s)}>Re-admit</button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginTop: 10 }}>{rows.length} {rows.length === 1 ? 'student' : 'students'} left or transferred</div>
    </div>
  )
}

// ── Class capacity tab ──────────────────────────────────────────────────────
export function ClassCapacityTab({ students }) {
  const [caps, setCaps] = useState(null)
  const [drafts, setDrafts] = useState({})
  const [error, setError] = useState(null)
  const [message, setMessage] = useState(null)
  const [busy, setBusy] = useState(null)
  const [add, setAdd] = useState({ gradeLevel: '', section: '', capacity: '' })

  const load = () => getClassCapacities().then(c => { setCaps(c); setDrafts({}) }).catch(e => { setCaps([]); setError(e.message) })
  useEffect(() => { load() }, [])

  const rows = useMemo(() => {
    const m = new Map()
    const key = (g, s) => `${String(g).trim()}|${String(s || '').trim().toUpperCase()}`
    students.filter(s => s.status === 'ACTIVE' && s.section).forEach(s => {
      const k = key(s.gradeLevel, s.section)
      if (!m.has(k)) m.set(k, { gradeLevel: String(s.gradeLevel).trim(), section: s.section.trim().toUpperCase(), count: 0, cap: null })
      m.get(k).count++
    })
    ;(caps || []).forEach(c => {
      const k = key(c.gradeLevel, c.section)
      if (!m.has(k)) m.set(k, { gradeLevel: c.gradeLevel, section: c.section, count: 0, cap: null })
      m.get(k).cap = c
    })
    return [...m.entries()].map(([k, r]) => ({ k, ...r }))
      .sort((a, b) => Number(a.gradeLevel) - Number(b.gradeLevel) || a.section.localeCompare(b.section))
  }, [students, caps])

  function validCapacity(v) {
    const n = Number(v)
    if (!String(v).trim() || !Number.isInteger(n) || n < 1 || n > 200) return null
    return n
  }

  async function save(r) {
    const n = validCapacity(drafts[r.k] ?? r.cap?.capacity ?? '')
    setError(null); setMessage(null)
    if (n == null) return setError(`Grade ${r.gradeLevel}-${r.section}: capacity must be a whole number from 1 to 200.`)
    setBusy(r.k)
    try {
      const body = { gradeLevel: r.gradeLevel, section: r.section, capacity: n }
      if (r.cap) await updateClassCapacity(r.cap.classCapacityId, body)
      else await createClassCapacity(body)
      await load()   // refresh first so the message never sits next to the old figures
      setMessage(`Grade ${r.gradeLevel}-${r.section}: capacity set to ${n}${r.count > n ? ` (${r.count} students already, so it shows as over capacity)` : ''}.`)
    } catch (e) { setError(e.message) } finally { setBusy(null) }
  }

  async function remove(r) {
    if (!window.confirm(`Remove the capacity for Grade ${r.gradeLevel}-${r.section}? The class stays; it just won't count toward fill %.`)) return
    setError(null); setMessage(null); setBusy(r.k)
    try {
      await deleteClassCapacity(r.cap.classCapacityId)
      await load()
      setMessage(`Capacity removed for Grade ${r.gradeLevel}-${r.section}.`)
    } catch (e) { setError(e.message) } finally { setBusy(null) }
  }

  async function addClass(e) {
    e.preventDefault()
    setError(null); setMessage(null)
    const g = add.gradeLevel.trim(), s = add.section.trim().toUpperCase(), n = validCapacity(add.capacity)
    if (!/^\d{1,2}$/.test(g)) return setError('Grade must be a number (e.g. 8).')
    if (!s) return setError('Enter a section (e.g. A).')
    if (n == null) return setError('Capacity must be a whole number from 1 to 200.')
    try {
      await createClassCapacity({ gradeLevel: g, section: s, capacity: n })
      setAdd({ gradeLevel: '', section: '', capacity: '' })
      await load()
      setMessage(`Grade ${Number(g)}-${s}: capacity set to ${n}.`)
    } catch (err) { setError(err.message) }
  }

  if (caps == null) return <div className="card" style={{ padding: 32, textAlign: 'center', color: 'var(--ink-muted)' }}>Loading…</div>
  const missing = rows.filter(r => !r.cap).length
  return (
    <div>
      <div style={{ fontSize: 13, color: 'var(--ink-muted)', marginBottom: 12 }}>
        Seats available in each class. Management uses these to show how full each class is.
        {missing > 0 && <b style={{ color: 'var(--orange)' }}> {missing} {missing === 1 ? 'class has' : 'classes have'} no capacity yet.</b>}
      </div>
      <Banner kind="error">{error}</Banner>
      <Banner kind="ok">{message}</Banner>
      <div className="table-wrap">
        <table>
          <thead><tr><th>Class</th><th>Students now</th><th>Capacity</th><th>Fill</th><th>Actions</th></tr></thead>
          <tbody>
            {rows.length === 0 && <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 24 }}>No classes yet. Add students, or add a class below.</td></tr>}
            {rows.map(r => {
              const value = drafts[r.k] ?? (r.cap ? String(r.cap.capacity) : '')
              const n = r.cap?.capacity
              const fill = n ? Math.round((r.count / n) * 100) : null
              const dirty = drafts[r.k] != null && drafts[r.k] !== String(r.cap?.capacity ?? '')
              return (
                <tr key={r.k}>
                  <td style={{ fontWeight: 600 }}>Grade {r.gradeLevel}-{r.section}</td>
                  <td>{r.count}</td>
                  <td>
                    <input type="number" min="1" max="200" className="form-input" aria-label={`Capacity for Grade ${r.gradeLevel}-${r.section}`}
                      value={value} placeholder="not set" style={{ width: 90 }}
                      onChange={e => setDrafts(d => ({ ...d, [r.k]: e.target.value }))}
                      onKeyDown={e => { if (e.key === 'Enter') save(r) }} />
                  </td>
                  <td>{fill == null ? '—' : <span className={`badge ${r.count > n ? 'red' : fill === 100 ? 'orange' : fill < 60 ? 'orange' : 'green'}`}>
                    {fill}%{r.count > n ? ' · over' : fill === 100 ? ' · full' : fill < 60 ? ' · under-filled' : ''}</span>}</td>
                  <td>
                    <div style={{ display: 'flex', gap: 6 }}>
                      <button className="btn-primary" disabled={busy === r.k || (!dirty && !!r.cap) || !value}
                        style={{ fontSize: 12, padding: '4px 12px', ...((busy === r.k || (!dirty && !!r.cap) || !value) ? { opacity: 0.4, cursor: 'default' } : {}) }}
                        onClick={() => save(r)}>{r.cap ? 'Save' : 'Set'}</button>
                      {r.cap && <button className="btn-secondary" style={{ fontSize: 12, padding: '4px 10px' }} disabled={busy === r.k} onClick={() => remove(r)}>Remove</button>}
                    </div>
                  </td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>

      <form onSubmit={addClass} className="card" style={{ marginTop: 16, display: 'flex', gap: 10, alignItems: 'flex-end', flexWrap: 'wrap' }}>
        <div style={{ fontWeight: 700, fontSize: 13, width: '100%' }}>Add a class with no students yet</div>
        <label style={{ fontSize: 12 }}>Grade<br /><input className="form-input" value={add.gradeLevel} onChange={e => setAdd(a => ({ ...a, gradeLevel: e.target.value }))} placeholder="e.g. 8" style={{ width: 80 }} /></label>
        <label style={{ fontSize: 12 }}>Section<br /><input className="form-input" value={add.section} onChange={e => setAdd(a => ({ ...a, section: e.target.value }))} placeholder="e.g. C" style={{ width: 80 }} /></label>
        <label style={{ fontSize: 12 }}>Capacity<br /><input type="number" min="1" max="200" className="form-input" value={add.capacity} onChange={e => setAdd(a => ({ ...a, capacity: e.target.value }))} placeholder="e.g. 40" style={{ width: 90 }} /></label>
        <button type="submit" className="btn-secondary">+ Add Class</button>
      </form>
    </div>
  )
}
