import { useEffect, useMemo, useRef, useState } from 'react'
import styles from './Documents.module.css'
import {
  DOC_CATEGORIES, ALLOWED_EXT, MAX_BYTES,
  listDocuments, uploadDocument, deleteDocument, downloadDocument, listReports, downloadReport,
} from '../api/documents'

const CAT_LABEL = Object.fromEntries(DOC_CATEGORIES)
const REPORT_ICON = { Fees: '💰', Transport: '🚌', Students: '🎓', Staff: '🧑‍🏫', Overview: '🚩' }
const size = b => b < 1024 ? `${b} B` : b < 1024 * 1024 ? `${Math.round(b / 1024)} KB` : `${(b / 1024 / 1024).toFixed(1)} MB`
const when = d => new Date(d).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })
const yearLabel = y => `${y}-${String((y + 1) % 100).padStart(2, '0')}`
const currentStartYear = () => { const t = new Date(); return t.getMonth() >= 3 ? t.getFullYear() : t.getFullYear() - 1 }

/** Same rules as the server, checked before uploading. Returns an error message or null. */
export function fileError(file) {
  if (!file) return 'Choose a file to upload.'
  const ext = (file.name.split('.').pop() || '').toLowerCase()
  if (!file.name.includes('.') || !ALLOWED_EXT.includes(ext)) return 'Only PDF, Excel (XLSX) or Word (DOCX) files can be uploaded.'
  if (file.size > MAX_BYTES) return `The file is ${size(file.size)}; the limit is 20 MB.`
  if (file.size === 0) return 'The file is empty.'
  return null
}

function Banner({ kind, children, onClose }) {
  if (!children) return null
  const red = kind === 'error'
  return (
    <div role={red ? 'alert' : 'status'} className={red ? styles.bannerError : styles.bannerOk}>
      <span>{red ? '⚠ ' : '✓ '}{children}</span>
      {onClose && <button className="btn-ghost" style={{ fontSize: 12, padding: 0 }} onClick={onClose} aria-label="Dismiss">✕</button>}
    </div>
  )
}

function UploadForm({ onDone, onCancel }) {
  const [file, setFile] = useState(null)
  const [name, setName] = useState('')
  const [category, setCategory] = useState('POLICIES')
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const [drag, setDrag] = useState(false)
  const [autoName, setAutoName] = useState('')   // the name we filled in from the last file chosen
  const input = useRef(null)

  function choose(f) {
    setError(fileError(f))
    setFile(f)
    // follow the file's name unless the user has typed their own
    if (f && (!name || name === autoName)) {
      const n = f.name.replace(/\.[^.]+$/, '')
      setName(n); setAutoName(n)
    }
  }

  async function submit(e) {
    e.preventDefault()
    const err = fileError(file)
    if (err) return setError(err)
    if (name.trim().length > 150) return setError('Document name is too long (150 characters at most).')
    setBusy(true); setError(null)
    try {
      const doc = await uploadDocument(file, name.trim(), category)
      onDone(doc)
    } catch (ex) { setError(ex.message) } finally { setBusy(false) }
  }

  return (
    <form className={`card ${styles.uploadCard}`} onSubmit={submit} noValidate aria-label="Upload document">
      <div className={styles.uploadHead}>
        <span className={styles.cardTitle}>Upload New Document</span>
        <button type="button" className="btn-ghost" onClick={onCancel}>✕ Cancel</button>
      </div>
      <Banner kind="error">{error}</Banner>
      <div className={styles.uploadGrid}>
        <div className="form-group">
          <label className="form-label" htmlFor="doc-name">Document name</label>
          <input id="doc-name" className="form-input" placeholder="e.g. Fee Structure 2026–27" value={name} onChange={e => setName(e.target.value)} maxLength={150} />
        </div>
        <div className="form-group">
          <label className="form-label" htmlFor="doc-category">Category</label>
          <select id="doc-category" className="form-select" value={category} onChange={e => setCategory(e.target.value)}>
            {DOC_CATEGORIES.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
          </select>
        </div>
      </div>
      <div className={`${styles.dropzone} ${drag ? styles.dropzoneActive : ''}`} role="button" tabIndex={0}
        aria-label="Choose a file: drop it here or press Enter to browse"
        onClick={() => input.current?.click()}
        onKeyDown={e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); input.current?.click() } }}
        onDragOver={e => { e.preventDefault(); setDrag(true) }} onDragLeave={() => setDrag(false)}
        onDrop={e => { e.preventDefault(); setDrag(false); choose(e.dataTransfer.files[0]) }}>
        <div style={{ fontSize: 26 }}>📄</div>
        {file
          ? <div className={styles.dropTitle}>{file.name} <span className={styles.dropSub}>· {size(file.size)}</span></div>
          : <div className={styles.dropTitle}>Drop a file here or click to browse</div>}
        <div className={styles.dropSub}>PDF, Excel (XLSX) or Word (DOCX) · up to 20 MB</div>
        <input ref={input} type="file" accept=".pdf,.xlsx,.docx" hidden data-testid="doc-file" onChange={e => choose(e.target.files[0])} />
      </div>
      <div className={styles.uploadActions}>
        <button type="button" className="btn-secondary" onClick={onCancel}>Cancel</button>
        <button type="submit" className="btn-primary" disabled={busy || !file}>{busy ? 'Uploading…' : 'Upload'}</button>
      </div>
    </form>
  )
}

export default function Documents() {
  const thisYear = currentStartYear()
  const [docs, setDocs] = useState(null)
  const [loadError, setLoadError] = useState(null)
  const [message, setMessage] = useState(null)
  const [error, setError] = useState(null)
  const [showUpload, setShowUpload] = useState(false)
  const [category, setCategory] = useState('ALL')
  const [search, setSearch] = useState('')
  const [format, setFormat] = useState('ALL')
  const [reports, setReports] = useState(null)
  const [reportsError, setReportsError] = useState(null)
  const [year, setYear] = useState(yearLabel(thisYear))
  const [busy, setBusy] = useState({})          // {"fee-summary.pdf": true}
  const [reportError, setReportError] = useState({})

  const load = () => listDocuments().then(d => { setDocs(d); setLoadError(null) }).catch(e => { setDocs([]); setLoadError(e.message) })
  useEffect(() => {
    load()
    listReports().then(setReports).catch(e => { setReports([]); setReportsError(e.message) })
  }, [])

  const rows = useMemo(() => {
    const q = search.trim().toLowerCase()
    return (docs || []).filter(d => (category === 'ALL' || d.category === category) && (format === 'ALL' || d.format === format)
      && (!q || d.documentName.toLowerCase().includes(q) || d.originalFileName.toLowerCase().includes(q)))
  }, [docs, category, format, search])
  const countIn = c => (docs || []).filter(d => c === 'ALL' || d.category === c).length

  async function download(doc) {
    setError(null)
    try { await downloadDocument(doc) } catch (e) { setError(`Couldn't download "${doc.documentName}": ${e.message}`) }
  }

  async function remove(doc) {
    if (!window.confirm(`Delete "${doc.documentName}"? The file is removed for everyone and can't be recovered.`)) return
    setError(null); setMessage(null)
    try { await deleteDocument(doc.documentId); await load(); setMessage(`"${doc.documentName}" deleted.`) }
    catch (e) { setError(e.message) }
  }

  async function report(r, fmt) {
    const k = `${r.key}.${fmt}`
    setBusy(b => ({ ...b, [k]: true })); setReportError(x => ({ ...x, [r.key]: null }))
    try { await downloadReport(r.key, fmt, r.usesAcademicYear ? year : null) }
    catch (e) { setReportError(x => ({ ...x, [r.key]: e.message })) }
    finally { setBusy(b => ({ ...b, [k]: false })) }
  }

  return (
    <div>
      <div className="page-header">
        <div>
          <div className="page-title">Documents & Reports</div>
          <div className="page-sub">Institutional documents · policies · circulars · downloadable reports</div>
        </div>
        <button className="btn-primary" onClick={() => { setShowUpload(s => !s); setMessage(null) }}>⬆ Upload Document</button>
      </div>

      {showUpload && <UploadForm onCancel={() => setShowUpload(false)}
        onDone={async doc => { setShowUpload(false); await load(); setMessage(`"${doc.documentName}" uploaded to ${CAT_LABEL[doc.category]}.`) }} />}

      <Banner kind="ok" onClose={() => setMessage(null)}>{message}</Banner>
      <Banner kind="error" onClose={() => setError(null)}>{error || loadError}</Banner>

      <div className={styles.categoryPills} role="group" aria-label="Category">
        {[['ALL', 'All'], ...DOC_CATEGORIES].map(([k, l]) => (
          <button key={k} className={`${styles.pill} ${category === k ? styles.pillActive : ''}`} aria-pressed={category === k} onClick={() => setCategory(k)}>
            {l} <span className={styles.pillCount}>{countIn(k)}</span>
          </button>
        ))}
      </div>

      <div className="search-bar" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', marginBottom: 12 }}>
        <input className="search-input" placeholder="Search documents…" value={search} onChange={e => setSearch(e.target.value)} aria-label="Search documents" />
        <select className="filter-select" value={format} onChange={e => setFormat(e.target.value)} aria-label="Format">
          <option value="ALL">All formats</option><option value="PDF">PDF</option><option value="XLSX">Excel (XLSX)</option><option value="DOCX">Word (DOCX)</option>
        </select>
      </div>

      <div className="card" style={{ padding: 0, overflow: 'hidden' }}>
        <div className={styles.tableHeader}>
          <span className={styles.tableTitle}>{category === 'ALL' ? 'All Documents' : CAT_LABEL[category]}</span>
          <span className={styles.tableSub}>{docs == null ? 'Loading…' : `${rows.length} of ${docs.length}`}</span>
        </div>
        <div className="table-wrap">
          <table>
            <thead><tr><th>Document</th><th>Category</th><th>Format</th><th>Size</th><th>Uploaded</th><th>Actions</th></tr></thead>
            <tbody>
              {docs != null && rows.length === 0 && (
                <tr><td colSpan={6}>
                  <div className="empty-state">
                    <div className="empty-icon">📂</div>
                    <div className="empty-title">{docs.length ? 'No documents match these filters.' : 'No documents uploaded yet'}</div>
                    {!docs.length && <div className="empty-sub">Use "Upload Document" to add policies, circulars or fee structures.</div>}
                  </div>
                </td></tr>
              )}
              {rows.map(d => (
                <tr key={d.documentId}>
                  <td><div style={{ fontWeight: 600 }}>{d.documentName}</div><div className={styles.tableSub}>{d.originalFileName}</div></td>
                  <td>{CAT_LABEL[d.category]}</td>
                  <td><span className="badge muted">{d.format}</span></td>
                  <td style={{ whiteSpace: 'nowrap' }}>{size(d.sizeBytes)}</td>
                  <td style={{ whiteSpace: 'nowrap' }}>{when(d.uploadedAt)}<div className={styles.tableSub}>{d.uploadedBy}</div></td>
                  <td>
                    <div style={{ display: 'flex', gap: 4 }}>
                      <button className="btn-ghost" style={{ fontSize: 12 }} onClick={() => download(d)} aria-label={`Download ${d.documentName}`}>⬇ Download</button>
                      <button className="btn-ghost" style={{ fontSize: 12, color: 'var(--red)' }} onClick={() => remove(d)} aria-label={`Delete ${d.documentName}`}>Delete</button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div className="card" style={{ marginTop: 20 }}>
        <div className={styles.reportsHead}>
          <div>
            <div className={styles.cardTitle}>Reports</div>
            <div className={styles.cardSub} style={{ marginBottom: 0 }}>Generated from live data when you click. Excel for working with the numbers, PDF for printing and sharing.</div>
          </div>
          <select className="filter-select" value={year} onChange={e => setYear(e.target.value)} aria-label="Report academic year">
            {[thisYear - 2, thisYear - 1, thisYear].map(yearLabel).map(y => <option key={y} value={y}>AY {y.replace('-', '–')}</option>)}
          </select>
        </div>
        <Banner kind="error">{reportsError}</Banner>
        <div className={styles.reportGrid}>
          {(reports || []).map(r => (
            <div key={r.key} className={styles.reportCard} data-report={r.key}>
              <div className={styles.reportIcon}>{REPORT_ICON[r.category] || '📄'}</div>
              <div className={styles.reportLabel}>{r.title}</div>
              <div className={styles.reportFormat}>{r.category}{r.usesAcademicYear ? ` · AY ${year.replace('-', '–')}` : ' · current snapshot'}</div>
              <div className={styles.reportDesc}>{r.description}</div>
              {reportError[r.key] && <div role="alert" className={styles.reportError}>⚠ {reportError[r.key]}</div>}
              <div className={styles.reportButtons}>
                {[['xlsx', 'Excel'], ['pdf', 'PDF']].map(([fmt, label]) => (
                  <button key={fmt} className="btn-secondary" disabled={busy[`${r.key}.${fmt}`]} onClick={() => report(r, fmt)}
                    aria-label={`Download ${r.title} as ${label}`}>
                    {busy[`${r.key}.${fmt}`] ? 'Preparing…' : `⬇ ${label}`}
                  </button>
                ))}
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  )
}
