import { useEffect, useRef, useState } from 'react'
import styles from './Enquire.module.css'

const GRADES = Array.from({ length: 12 }, (_, i) => String(i + 1))
const today = () => new Date().toLocaleDateString('en-CA')

async function post(url, body) {
  let res
  try {
    res = await fetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) })
  } catch {
    throw new Error("We couldn't reach the school's server. Please check your internet connection and try again.")
  }
  let data = {}
  try { data = await res.json() } catch { /* empty */ }
  if (res.status === 429) throw new Error(data.message || 'Too many enquiries from this connection. Please try again later.')
  if (!res.ok) throw new Error(data.message || 'Something went wrong. Please try again.')
  return data
}

/** Same checks as the server; returns a message or null */
export function enquiryError(f) {
  if (!f.parentName.trim()) return 'Please enter your name.'
  if (!f.childName.trim()) return "Please enter your child's name."
  const phone = f.phone.replace(/[\s()-]/g, '').replace(/^\+?91(?=\d{10}$)/, '')
  if (!/^\d{10}$/.test(phone)) return 'Please enter a 10-digit mobile number.'
  if (f.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(f.email.trim())) return 'Please check the email address.'
  if (!f.gradeSought) return 'Please choose the grade you are applying for.'
  if (f.childDob && f.childDob >= today()) return 'The date of birth must be in the past.'
  return null
}

/**
 * Public admission enquiry form (no login): /enquire.
 * Spam protection: a hidden "website" field people never fill, the time the form was opened (sent as startedAt),
 * and a per-connection limit on the server.
 */
export default function Enquire() {
  const [f, setF] = useState({ parentName: '', phone: '', email: '', childName: '', childDob: '', gradeSought: '', academicYear: '', message: '' })
  const [years, setYears] = useState([])
  const [error, setError] = useState(null)
  const [sending, setSending] = useState(false)
  const [done, setDone] = useState(null)
  const startedAt = useRef(Date.now())
  const honeypot = useRef(null)
  const set = (k, v) => setF(x => ({ ...x, [k]: v }))

  useEffect(() => {
    document.title = 'Admission enquiry · SchoolHub'
    fetch('/api/public/academic-years').then(r => r.ok ? r.json() : []).then(ys => {
      setYears(ys)
      const cur = ys.find(y => y.current) || ys[0]
      if (cur) setF(x => ({ ...x, academicYear: x.academicYear || cur.label }))
    }).catch(() => {})
  }, [])

  async function submit(e) {
    e.preventDefault()
    const err = enquiryError(f)
    if (err) { setError(err); return }
    setSending(true); setError(null)
    try {
      const r = await post('/api/public/inquiries', {
        ...f, childDob: f.childDob || null, academicYear: f.academicYear || null,
        website: honeypot.current?.value || '', startedAt: startedAt.current,
      })
      setDone(r.message || "Thank you! We've received your enquiry.")
    } catch (ex) { setError(ex.message) } finally { setSending(false) }
  }

  return (
    <div className={styles.page}>
      <main className={styles.card}>
        <div className={styles.brand}>
          <div className={styles.mark}>🎓</div>
          <div><div className={styles.school}>SchoolHub</div><div className={styles.sub}>Admissions</div></div>
        </div>

        {done ? (
          <div className={styles.thanks} role="status">
            <div className={styles.tick}>✓</div>
            <h1 className={styles.title}>Enquiry sent</h1>
            <p className={styles.lead}>{done}</p>
            <p className={styles.small}>We usually call back within two working days. You don't need to submit the form again.</p>
            <a className={styles.link} href="/">Parent portal login →</a>
          </div>
        ) : (
          <form onSubmit={submit} noValidate>
            <h1 className={styles.title}>Admission enquiry</h1>
            <p className={styles.lead}>Tell us a little about your child and the school office will get in touch.</p>
            {error && <div className={styles.error} role="alert">{error}</div>}

            <fieldset className={styles.group}>
              <legend>Your details</legend>
              <label>Your name<input autoComplete="name" value={f.parentName} maxLength={100} onChange={e => set('parentName', e.target.value)} required /></label>
              <label>Mobile number<input type="tel" inputMode="tel" autoComplete="tel" placeholder="10-digit mobile" value={f.phone} onChange={e => set('phone', e.target.value)} required /></label>
              <label><span>Email <i>(optional)</i></span><input type="email" autoComplete="email" value={f.email} maxLength={120} onChange={e => set('email', e.target.value)} /></label>
            </fieldset>

            <fieldset className={styles.group}>
              <legend>Your child</legend>
              <label>Child's name<input value={f.childName} maxLength={100} onChange={e => set('childName', e.target.value)} required /></label>
              <div className={styles.row}>
                <label><span>Date of birth <i>(optional)</i></span><input type="date" max={today()} value={f.childDob} onChange={e => set('childDob', e.target.value)} /></label>
                <label>Applying for
                  <select value={f.gradeSought} onChange={e => set('gradeSought', e.target.value)} required>
                    <option value="">Choose grade</option>{GRADES.map(g => <option key={g} value={g}>Grade {g}</option>)}
                  </select>
                </label>
              </div>
              {years.length > 1 && (
                <label>Academic year
                  <select value={f.academicYear} onChange={e => set('academicYear', e.target.value)}>
                    {years.map(y => <option key={y.label} value={y.label}>{y.label}{y.current ? ' (this year)' : ''}</option>)}
                  </select>
                </label>
              )}
              <label><span>Anything you'd like us to know <i>(optional)</i></span>
                <textarea rows={3} maxLength={1000} value={f.message} onChange={e => set('message', e.target.value)} />
              </label>
            </fieldset>

            {/* honeypot: hidden from people and screen readers; bots tend to fill every field */}
            <div className={styles.hp} aria-hidden="true">
              <label>Website<input ref={honeypot} name="website" tabIndex={-1} autoComplete="off" /></label>
            </div>

            <button className={styles.submit} type="submit" disabled={sending}>{sending ? 'Sending…' : 'Send enquiry'}</button>
            <p className={styles.small}>We use these details only to contact you about admission.</p>
          </form>
        )}
      </main>
    </div>
  )
}
