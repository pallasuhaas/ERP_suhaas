import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import styles from './Inquiries.module.css'
import {
  STATUSES, OPEN_STATUSES, SOURCES, ACTIVITY_TYPES, LOST_REASONS,
  listInquiries, getInquiry, getInquirySummary, createInquiry, updateInquiry, changeInquiryStatus,
  logInquiryActivity, assignInquiry, convertInquiry, deleteInquiry,
} from '../api/inquiries'
import { getStaff } from '../api/staff'
import { getAcademicYears, getCurrentAcademicYear, academicYearOf } from '../api/finance'

const STATUS_LABEL = Object.fromEntries(STATUSES)
const SOURCE_LABEL = Object.fromEntries(SOURCES)
const STATUS_BADGE = { NEW: 'blue', CONTACTED: 'gold', VISIT_SCHEDULED: 'orange', APPLIED: 'orange', ADMITTED: 'green', LOST: 'muted' }
const GRADES = Array.from({ length: 12 }, (_, i) => String(i + 1))
const today = () => new Date().toLocaleDateString('en-CA')
const day = d => d ? new Date(d).toLocaleDateString('en-IN', { day: 'numeric', month: 'short' }) : '—'
const when = t => new Date(t).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })
const blankForm = year => ({ parentName: '', phone: '', email: '', childName: '', childDob: '', gradeSought: '', academicYear: year,
  source: 'WALK_IN', assignedStaffId: '', nextFollowUp: '', message: '' })

/** checks shared by "new" and "edit"; returns a message or null */
export function inquiryFormError(f) {
  if (!f.parentName.trim() || !f.childName.trim()) return "Enter the parent's and the child's name."
  if (!/^\d{10}$/.test(f.phone.replace(/[\s()-]/g, '').replace(/^\+?91(?=\d{10}$)/, ''))) return 'Phone must be 10 digits.'
  if (f.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(f.email.trim())) return 'Email address looks wrong.'
  if (!f.gradeSought) return 'Choose the grade the child is applying for.'
  if (f.childDob && f.childDob >= today()) return 'Date of birth must be in the past.'
  if (f.nextFollowUp && f.nextFollowUp < today()) return "The follow-up date can't be in the past."
  return null
}

function useIsNarrow() {
  const q = '(max-width: 900px)'
  const [narrow, setNarrow] = useState(() => window.matchMedia(q).matches)
  useEffect(() => {
    const m = window.matchMedia(q), on = () => setNarrow(m.matches)
    m.addEventListener('change', on); return () => m.removeEventListener('change', on)
  }, [])
  return narrow
}

function Card({ i, onOpen }) {
  const inq = i.inquiry
  return (
    <button className={styles.card} onClick={() => onOpen(inq.inquiryId)} aria-label={`Open enquiry for ${inq.childName}`}>
      <div className={styles.cardTop}>
        <span className={styles.child}>{inq.childName}</span>
        <span className={`badge ${STATUS_BADGE[inq.status]}`}>{STATUS_LABEL[inq.status]}</span>
      </div>
      <div className={styles.meta}>Grade {inq.gradeSought} · {inq.parentName} · {inq.phone}</div>
      <div className={styles.cardFoot}>
        <span className="badge muted">{SOURCE_LABEL[inq.source]}</span>
        {inq.nextFollowUp && inq.status !== 'ADMITTED' && inq.status !== 'LOST' &&
          <span className={`${styles.due} ${i.overdue ? styles.overdue : ''}`}>{i.overdue ? '⚠ ' : ''}Follow up {day(inq.nextFollowUp)}</span>}
        <span className={styles.meta}>{i.assignedStaffName || 'Unassigned'}</span>
      </div>
    </button>
  )
}

function InquiryForm({ initial, years, staff, onSave, onCancel, saving, error, submitLabel }) {
  const [f, setF] = useState(initial)
  const set = (k, v) => setF(x => ({ ...x, [k]: v }))
  const first = useRef(null)
  useEffect(() => { first.current?.focus() }, [])
  return (
    <form noValidate onSubmit={e => { e.preventDefault(); onSave(f) }} aria-label={submitLabel}>
      {error && <div className={styles.error} role="alert">⚠ {error}</div>}
      <div className={styles.form}>
        <label>Parent's name<input ref={first} className="form-input" value={f.parentName} maxLength={100} onChange={e => set('parentName', e.target.value)} /></label>
        <label>Phone<input className="form-input" inputMode="tel" value={f.phone} onChange={e => set('phone', e.target.value)} placeholder="10 digits" /></label>
        <label className={styles.wide}>Email (optional)<input className="form-input" type="email" value={f.email || ''} onChange={e => set('email', e.target.value)} /></label>
        <label>Child's name<input className="form-input" value={f.childName} maxLength={100} onChange={e => set('childName', e.target.value)} /></label>
        <label>Date of birth<input className="form-input" type="date" max={today()} value={f.childDob || ''} onChange={e => set('childDob', e.target.value)} /></label>
        <label>Grade applying for
          <select className="form-input" value={f.gradeSought} onChange={e => set('gradeSought', e.target.value)}>
            <option value="">Choose…</option>{GRADES.map(g => <option key={g} value={g}>Grade {g}</option>)}
          </select>
        </label>
        <label>Academic year
          <select className="form-input" value={f.academicYear} onChange={e => set('academicYear', e.target.value)}>
            {years.map(y => <option key={y} value={y}>{y}</option>)}
          </select>
        </label>
        <label>How they reached us
          <select className="form-input" value={f.source} onChange={e => set('source', e.target.value)}>
            {SOURCES.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
          </select>
        </label>
        {staff && (
          <label>Assigned to
            <select className="form-input" value={f.assignedStaffId ?? ''} onChange={e => set('assignedStaffId', e.target.value)}>
              <option value="">Nobody yet</option>
              {staff.map(s => <option key={s.staffId} value={s.staffId}>{s.firstName} {s.lastName}</option>)}
            </select>
          </label>
        )}
        {staff && <label>Next follow-up<input className="form-input" type="date" min={today()} value={f.nextFollowUp || ''} onChange={e => set('nextFollowUp', e.target.value)} /></label>}
        <label className={styles.wide}>Notes / message
          <textarea className="form-input" rows={3} maxLength={1000} value={f.message || ''} onChange={e => set('message', e.target.value)} />
        </label>
      </div>
      <div className={`${styles.actions} ${styles.sticky}`} style={{ marginTop: 14, justifyContent: 'flex-end' }}>
        <button type="button" className="btn-secondary" onClick={onCancel}>Cancel</button>
        <button type="submit" className="btn-primary" disabled={saving}>{saving ? 'Saving…' : submitLabel}</button>
      </div>
    </form>
  )
}

function Panel({ title, onClose, children }) {
  useEffect(() => {
    const onKey = e => { if (e.key === 'Escape') onClose() }
    window.addEventListener('keydown', onKey); return () => window.removeEventListener('keydown', onKey)
  }, [onClose])
  return (
    <>
      <div className={styles.backdrop} onClick={onClose} aria-hidden="true" />
      <section className={styles.panel} role="dialog" aria-modal="true" aria-label={title}>
        <div className={styles.panelHead}>
          <div className={styles.panelTitle}>{title}</div>
          <button className={styles.closeBtn} onClick={onClose} aria-label="Close">✕</button>
        </div>
        <div className={styles.panelBody}>{children}</div>
      </section>
    </>
  )
}

function Detail({ id, staff, years, onChanged, onClose, onConvert }) {
  const [v, setV] = useState(null)
  const [error, setError] = useState(null)
  const [ok, setOk] = useState(null)
  const [editing, setEditing] = useState(false)
  const [busy, setBusy] = useState(false)
  const [act, setAct] = useState({ type: 'CALL', note: '', nextFollowUp: '' })
  const [move, setMove] = useState(null)        // {status, nextFollowUp, lostReason, other, note}

  const load = useCallback(() => getInquiry(id).then(setV).catch(e => setError(e.message)), [id])
  useEffect(() => { load() }, [load])

  async function run(fn, success) {
    setBusy(true); setError(null); setOk(null)
    try { const r = await fn(); if (r?.inquiry) setV(r); setOk(success); onChanged() } catch (e) { setError(e.message) } finally { setBusy(false) }
  }
  if (!v) return <Panel title="Enquiry" onClose={onClose}>{error ? <div className={styles.error}>⚠ {error}</div> : 'Loading…'}</Panel>
  const inq = v.inquiry
  const open = OPEN_STATUSES.includes(inq.status)
  const next = { NEW: 'CONTACTED', CONTACTED: 'VISIT_SCHEDULED', VISIT_SCHEDULED: 'APPLIED' }[inq.status]

  function submitMove() {
    const reason = move.status === 'LOST' ? (move.lostReason === 'Other' ? move.other : move.lostReason) : null
    if (move.status === 'LOST' && !reason?.trim()) return setError('Choose or type the reason.')
    if (move.status === 'VISIT_SCHEDULED' && !move.nextFollowUp) return setError('Choose the visit date.')
    run(() => changeInquiryStatus(id, { status: move.status, note: move.note || null, lostReason: reason, nextFollowUp: move.nextFollowUp || null }),
      `Moved to ${STATUS_LABEL[move.status]}.`).then(() => setMove(null))
  }

  return (
    <Panel title={inq.childName} onClose={onClose}>
      {error && <div className={styles.error} role="alert">⚠ {error}</div>}
      {ok && <div className={styles.ok} role="status">✓ {ok}</div>}
      {inq.possibleDuplicateOf && <div className={styles.warn}>Possible duplicate of enquiry #{inq.possibleDuplicateOf}: same phone and child name within 60 days.</div>}

      <div className={styles.section}>
        <div className={styles.actions} style={{ alignItems: 'center', marginBottom: 10 }}>
          <span className={`badge ${STATUS_BADGE[inq.status]}`}>{STATUS_LABEL[inq.status]}</span>
          <span className="badge muted">{SOURCE_LABEL[inq.source]}</span>
          {v.overdue && <span className="badge red">Follow-up overdue</span>}
        </div>
        {editing ? (
          <InquiryForm initial={{ ...inq, email: inq.email || '', childDob: inq.childDob || '', message: inq.message || '' }} years={years}
            submitLabel="Save changes" saving={busy} error={null} onCancel={() => setEditing(false)}
            onSave={f => {
              const err = inquiryFormError({ ...f, nextFollowUp: '' })
              if (err) return setError(err)
              run(() => updateInquiry(id, { ...f, childDob: f.childDob || null }), 'Details saved.').then(() => setEditing(false))
            }} />
        ) : (
          <dl className={styles.facts}>
            <dt>Grade</dt><dd>Grade {inq.gradeSought} · {inq.academicYear}</dd>
            <dt>Parent</dt><dd>{inq.parentName}</dd>
            <dt>Phone</dt><dd><a href={`tel:${inq.phone}`}>{inq.phone}</a></dd>
            {inq.email && <><dt>Email</dt><dd><a href={`mailto:${inq.email}`}>{inq.email}</a></dd></>}
            {inq.childDob && <><dt>Born</dt><dd>{new Date(inq.childDob).toLocaleDateString('en-IN')}</dd></>}
            {inq.message && <><dt>Message</dt><dd style={{ whiteSpace: 'pre-wrap' }}>{inq.message}</dd></>}
            {inq.lostReason && <><dt>Lost</dt><dd>{inq.lostReason}</dd></>}
            {inq.studentId && <><dt>Student</dt><dd>Admitted as student #{inq.studentId}</dd></>}
            <dt>Received</dt><dd>{when(inq.createdAt)}</dd>
          </dl>
        )}
        {!editing && inq.status !== 'ADMITTED' && <button className="btn-ghost" style={{ fontSize: 12, marginTop: 6 }} onClick={() => setEditing(true)}>Edit details</button>}
      </div>

      {open && (
        <div className={styles.section}>
          <div className={styles.sectionTitle}>Assigned to</div>
          <select className="form-input" aria-label="Assigned to" value={inq.assignedStaffId ?? ''} disabled={busy}
            onChange={e => run(() => assignInquiry(id, e.target.value ? Number(e.target.value) : null), 'Assignment saved.')}>
            <option value="">Nobody yet</option>
            {staff.map(s => <option key={s.staffId} value={s.staffId}>{s.firstName} {s.lastName} · {s.designation}</option>)}
          </select>
        </div>
      )}

      <div className={styles.section}>
        <div className={styles.sectionTitle}>Next step</div>
        {inq.status === 'ADMITTED' ? <div className={styles.meta}>Admitted. Nothing more to do here.</div> : move ? (
          <div className={styles.form}>
            <label className={styles.wide}>Move to
              <select className="form-input" value={move.status} onChange={e => setMove(m => ({ ...m, status: e.target.value }))}>
                {STATUSES.filter(([k]) => k !== 'ADMITTED' && k !== inq.status).map(([k, l]) => <option key={k} value={k}>{l}</option>)}
              </select>
            </label>
            {move.status === 'LOST' ? (
              <>
                <label className={styles.wide}>Reason
                  <select className="form-input" value={move.lostReason} onChange={e => setMove(m => ({ ...m, lostReason: e.target.value }))}>
                    <option value="">Choose…</option>{[...LOST_REASONS, 'Other'].map(r => <option key={r}>{r}</option>)}
                  </select>
                </label>
                {move.lostReason === 'Other' && <label className={styles.wide}>Reason in your words<input className="form-input" maxLength={200} value={move.other} onChange={e => setMove(m => ({ ...m, other: e.target.value }))} /></label>}
              </>
            ) : (
              <label className={styles.wide}>{move.status === 'VISIT_SCHEDULED' ? 'Visit date' : 'Next follow-up (optional)'}
                <input className="form-input" type="date" min={today()} value={move.nextFollowUp} onChange={e => setMove(m => ({ ...m, nextFollowUp: e.target.value }))} />
              </label>
            )}
            <label className={styles.wide}>Note (optional)<input className="form-input" maxLength={1000} value={move.note} onChange={e => setMove(m => ({ ...m, note: e.target.value }))} /></label>
            <div className={`${styles.actions} ${styles.wide}`}>
              <button className="btn-primary" disabled={busy} onClick={submitMove}>Save</button>
              <button className="btn-secondary" onClick={() => { setMove(null); setError(null) }}>Cancel</button>
            </div>
          </div>
        ) : (
          <div className={styles.actions}>
            {next && <button className="btn-secondary" disabled={busy} onClick={() => setMove({ status: next, nextFollowUp: '', lostReason: '', other: '', note: '' })}>→ {STATUS_LABEL[next]}</button>}
            {open && <button className="btn-primary" disabled={busy} onClick={() => run(async () => { onConvert(await convertInquiry(id)) }, null)}>🎓 Convert to admission</button>}
            {open && <button className="btn-ghost" disabled={busy} onClick={() => setMove({ status: 'LOST', nextFollowUp: '', lostReason: '', other: '', note: '' })}>Mark lost</button>}
            {open && <button className="btn-ghost" disabled={busy} onClick={() => setMove({ status: inq.status === 'NEW' ? 'CONTACTED' : 'NEW', nextFollowUp: '', lostReason: '', other: '', note: '' })}>Other status…</button>}
            {inq.status === 'LOST' && <button className="btn-secondary" disabled={busy} onClick={() => setMove({ status: 'CONTACTED', nextFollowUp: '', lostReason: '', other: '', note: '' })}>Reopen</button>}
          </div>
        )}
        {open && inq.nextFollowUp && <div className={`${styles.due} ${v.overdue ? styles.overdue : ''}`} style={{ marginTop: 8 }}>Next follow-up: {day(inq.nextFollowUp)}</div>}
      </div>

      <div className={styles.section}>
        <div className={styles.sectionTitle}>Log a call, visit or note</div>
        <div className={styles.form}>
          <label>What happened
            <select className="form-input" value={act.type} onChange={e => setAct(a => ({ ...a, type: e.target.value }))}>
              {ACTIVITY_TYPES.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
            </select>
          </label>
          {open && <label>Next follow-up<input className="form-input" type="date" min={today()} value={act.nextFollowUp} onChange={e => setAct(a => ({ ...a, nextFollowUp: e.target.value }))} /></label>}
          <label className={styles.wide}>Note<textarea className="form-input" rows={2} maxLength={1000} value={act.note} onChange={e => setAct(a => ({ ...a, note: e.target.value }))} /></label>
          <div className={styles.wide}>
            <button className="btn-secondary" disabled={busy} onClick={() => {
              if (act.type === 'NOTE' && !act.note.trim()) return setError('Write the note.')
              run(() => logInquiryActivity(id, { type: act.type, note: act.note || null, nextFollowUp: act.nextFollowUp || null }), 'Logged.')
                .then(() => setAct({ type: 'CALL', note: '', nextFollowUp: '' }))
            }}>Add to timeline</button>
          </div>
        </div>
      </div>

      <div className={styles.section}>
        <div className={styles.sectionTitle}>Timeline</div>
        <ul className={styles.timeline}>
          {v.activities.map(a => (
            <li key={a.activityId}>
              <div><b>{{ CALL: 'Call', VISIT: 'Visit', EMAIL: 'Email', NOTE: 'Note', CREATED: 'Received', STATUS_CHANGE: 'Status', ASSIGNED: 'Assigned' }[a.type]}</b>{a.note ? ` · ${a.note}` : ''}</div>
              <div className={styles.when}>{when(a.at)} · {a.actor}</div>
            </li>
          ))}
        </ul>
      </div>

      <button className="btn-ghost" style={{ color: 'var(--red)', fontSize: 12 }} disabled={busy}
        onClick={() => { if (window.confirm('Delete this enquiry and its timeline? Use "Mark lost" for enquiries that just didn\'t work out.')) run(() => deleteInquiry(id), 'Deleted.').then(onClose) }}>
        Delete enquiry
      </button>
    </Panel>
  )
}

export default function Inquiries({ onNavigate }) {
  const narrow = useIsNarrow()
  const [view, setView] = useState('pipeline')
  const [summary, setSummary] = useState(null)
  const [rows, setRows] = useState(null)
  const [page, setPage] = useState({ number: 0, totalPages: 1, totalElements: 0 })
  const [error, setError] = useState(null)
  const [filters, setFilters] = useState({ q: '', source: '', grade: '', assigned: '', due: false, status: '' })
  const [staff, setStaff] = useState([])
  const [years, setYears] = useState([academicYearOf()])
  const [currentYear, setCurrentYear] = useState(academicYearOf())
  const [openId, setOpenId] = useState(null)
  const [creating, setCreating] = useState(false)
  const [createError, setCreateError] = useState(null)
  const [saving, setSaving] = useState(false)
  const [notice, setNotice] = useState(null)
  const mode = narrow ? 'list' : view
  const set = (k, v) => setFilters(f => ({ ...f, [k]: v }))

  useEffect(() => {
    getStaff('ACTIVE').then(setStaff).catch(() => setStaff([]))
    getCurrentAcademicYear().then(y => setCurrentYear(y.yearLabel)).catch(() => {})
    getAcademicYears().then(ys => ys.length && setYears(ys.map(y => y.yearLabel).sort())).catch(() => {})
  }, [])

  const load = useCallback(async (pageNo = 0) => {
    setError(null)
    const base = { q: filters.q.trim(), source: filters.source, grade: filters.grade, assigned: filters.assigned, due: filters.due }
    try {
      getInquirySummary().then(setSummary).catch(() => {})
      if (mode === 'pipeline') {
        const r = await listInquiries({ ...base, status: OPEN_STATUSES.join(','), sort: 'followUp', size: 200 })
        setRows(r.content); setPage({ number: 0, totalPages: 1, totalElements: r.totalElements })
      } else {
        const r = await listInquiries({ ...base, status: filters.status, sort: filters.due ? 'followUp' : 'created', page: pageNo, size: 20 })
        setRows(r.content); setPage({ number: r.number, totalPages: r.totalPages, totalElements: r.totalElements })
      }
    } catch (e) { setError(e.message); setRows([]) }
  }, [filters, mode])
  useEffect(() => { const t = setTimeout(() => load(0), 250); return () => clearTimeout(t) }, [load])

  const byStatus = useMemo(() => Object.fromEntries(OPEN_STATUSES.map(s => [s, (rows || []).filter(r => r.inquiry.status === s)])), [rows])

  async function create(f) {
    const err = inquiryFormError(f)
    if (err) return setCreateError(err)
    setSaving(true); setCreateError(null)
    try {
      const v = await createInquiry({ ...f, childDob: f.childDob || null, nextFollowUp: f.nextFollowUp || null,
        assignedStaffId: f.assignedStaffId ? Number(f.assignedStaffId) : null })
      setCreating(false); setOpenId(v.inquiry.inquiryId); setNotice(`Enquiry for ${v.inquiry.childName} added.`); load(0)
    } catch (e) { setCreateError(e.message) } finally { setSaving(false) }
  }

  const stat = (label, value, onClick, active, warn) => (
    <button className={`${styles.stat} ${active ? styles.statActive : ''} ${warn && value ? styles.statWarn : ''}`} onClick={onClick} aria-pressed={!!active}>
      <div className={styles.statValue}>{value ?? '…'}</div><div className={styles.statLabel}>{label}</div>
    </button>
  )

  return (
    <div>
      <div className="page-header">
        <div>
          <div className="page-title">Admission Enquiries</div>
          <div className="page-sub">{summary ? `${summary.open} open · ${summary.newThisWeek} new this week · ${summary.admittedThisMonth} admitted this month` : 'Loading…'}</div>
        </div>
        <button className="btn-primary" onClick={() => { setCreating(true); setCreateError(null) }}>+ New Enquiry</button>
      </div>

      {notice && <div className={styles.ok} role="status">✓ {notice} <button className="btn-ghost" style={{ fontSize: 12, padding: 0, marginLeft: 8 }} onClick={() => setNotice(null)}>✕</button></div>}

      <div className={styles.summary}>
        {stat('New', summary?.byStatus?.NEW, () => { setView('list'); setFilters(f => ({ ...f, status: 'NEW', due: false })) }, mode === 'list' && filters.status === 'NEW')}
        {stat('Follow-ups due', summary ? summary.dueToday + summary.overdue : null, () => set('due', !filters.due), filters.due, true)}
        {stat('Overdue', summary?.overdue, () => { setFilters(f => ({ ...f, due: true })) }, false, true)}
        {stat('Unassigned', summary?.unassigned, () => setFilters(f => ({ ...f, assigned: f.assigned === 'none' ? '' : 'none' })), filters.assigned === 'none')}
      </div>

      <div className={styles.toolbar}>
        <input type="search" className="search-input" placeholder="Search parent, child or phone…" value={filters.q} onChange={e => set('q', e.target.value)} aria-label="Search enquiries" />
        <select className="filter-select" value={filters.source} onChange={e => set('source', e.target.value)} aria-label="Source">
          <option value="">All sources</option>{SOURCES.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
        </select>
        <select className="filter-select" value={filters.grade} onChange={e => set('grade', e.target.value)} aria-label="Grade">
          <option value="">All grades</option>{GRADES.map(g => <option key={g} value={g}>Grade {g}</option>)}
        </select>
        <select className="filter-select" value={filters.assigned} onChange={e => set('assigned', e.target.value)} aria-label="Assigned to">
          <option value="">Anyone</option><option value="none">Unassigned</option>
          {staff.map(s => <option key={s.staffId} value={s.staffId}>{s.firstName} {s.lastName}</option>)}
        </select>
        {mode === 'list' && (
          <select className="filter-select" value={filters.status} onChange={e => set('status', e.target.value)} aria-label="Status">
            <option value="">All statuses</option>{STATUSES.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
          </select>
        )}
        <label className={styles.check}><input type="checkbox" checked={filters.due} onChange={e => set('due', e.target.checked)} /> Follow-ups due</label>
        <div className={styles.viewToggle} role="group" aria-label="View">
          <button aria-pressed={view === 'pipeline'} onClick={() => setView('pipeline')}>Pipeline</button>
          <button aria-pressed={view === 'list'} onClick={() => setView('list')}>List</button>
        </div>
      </div>

      {error && <div className={styles.error} role="alert">⚠ {error}</div>}
      {rows == null ? <div className="card" style={{ padding: 24, color: 'var(--ink-muted)' }}>Loading enquiries…</div> : mode === 'pipeline' ? (
        <>
          <div className={styles.pipeline}>
            {OPEN_STATUSES.map(s => (
              <div key={s} className={styles.column} aria-label={`${STATUS_LABEL[s]} column`}>
                <div className={styles.columnHead}><span>{STATUS_LABEL[s]}</span><span className="badge muted">{byStatus[s].length}</span></div>
                {byStatus[s].length === 0 && <div className={styles.columnEmpty}>None</div>}
                {byStatus[s].map(r => <Card key={r.inquiry.inquiryId} i={r} onOpen={setOpenId} />)}
              </div>
            ))}
          </div>
          <div className={styles.closed}>
            <button className="btn-ghost" onClick={() => { setView('list'); set('status', 'ADMITTED') }}>✓ Admitted ({summary?.byStatus?.ADMITTED ?? 0})</button>
            <button className="btn-ghost" onClick={() => { setView('list'); set('status', 'LOST') }}>Lost ({summary?.byStatus?.LOST ?? 0})</button>
          </div>
        </>
      ) : (
        <div className={styles.list}>
          {rows.length === 0 && <div className="card" style={{ padding: 24, textAlign: 'center', color: 'var(--ink-muted)' }}>No enquiries match.</div>}
          {rows.map(r => <Card key={r.inquiry.inquiryId} i={r} onOpen={setOpenId} />)}
          {page.totalPages > 1 && (
            <div className={styles.pager}>
              <button className="btn-secondary" disabled={page.number === 0} onClick={() => load(page.number - 1)}>← Previous</button>
              <span>Page {page.number + 1} of {page.totalPages} · {page.totalElements} enquiries</span>
              <button className="btn-secondary" disabled={page.number + 1 >= page.totalPages} onClick={() => load(page.number + 1)}>Next →</button>
            </div>
          )}
        </div>
      )}

      {creating && (
        <Panel title="New enquiry" onClose={() => setCreating(false)}>
          <InquiryForm initial={blankForm(currentYear)} years={years} staff={staff} submitLabel="Add enquiry" saving={saving} error={createError}
            onCancel={() => setCreating(false)} onSave={create} />
        </Panel>
      )}
      {openId && <Detail id={openId} staff={staff} years={years} onClose={() => setOpenId(null)} onChanged={() => load(page.number)}
        onConvert={prefill => { setOpenId(null); onNavigate('students', { prefill }) }} />}
    </div>
  )
}
