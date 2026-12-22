// Document library + downloadable reports (student-info-service).
async function failMessage(res) {
  let msg = ''
  try { msg = (await res.json()).message || '' } catch { /* not JSON */ }
  if (msg) return msg
  if (res.status === 413) return 'The file is larger than 20 MB.'
  return res.status >= 500 ? 'Server error, please try again.' : `Request failed (${res.status}).`
}

async function send(url, opts) {
  let res
  try {
    res = await fetch(url, { ...opts, headers: { 'X-Actor': 'Management', ...(opts?.headers || {}) } })   // for the audit log
  } catch {
    throw new Error("Can't reach the server. Check your connection and try again.")
  }
  if (!res.ok) throw new Error(await failMessage(res))
  return res
}

export const DOC_CATEGORIES = [
  ['POLICIES', 'Policies & Circulars'], ['FEE_STRUCTURE', 'Fee Structure'], ['TRANSPORT', 'Transport'],
  ['ACADEMIC', 'Academic'], ['HR_STAFF', 'HR & Staff'],
]
export const ALLOWED_EXT = ['pdf', 'xlsx', 'docx']
export const MAX_BYTES = 20 * 1024 * 1024

export const listDocuments = async () => (await send('/api/documents')).json()

/** name may be blank (the file name is used) */
export async function uploadDocument(file, name, category) {
  const fd = new FormData()
  fd.append('file', file)
  if (name) fd.append('name', name)
  fd.append('category', category)
  fd.append('uploadedBy', 'Management')
  return (await send('/api/documents', { method: 'POST', body: fd })).json()
}

export const deleteDocument = id => send(`/api/documents/${id}`, { method: 'DELETE' })

export const listReports = async () => (await send('/api/reports')).json()

/** Fetches a file and hands it to the browser as a download, named as the server says. */
export async function downloadFile(url, fallbackName) {
  const res = await send(url)
  const cd = res.headers.get('content-disposition') || ''
  const m = /filename\*=UTF-8''([^;]+)|filename="?([^";]+)"?/i.exec(cd)
  const name = m ? decodeURIComponent(m[1] || m[2]) : fallbackName
  const blob = await res.blob()
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = name
  document.body.appendChild(a); a.click(); a.remove()
  setTimeout(() => URL.revokeObjectURL(a.href), 1000)
  return name
}

export const downloadDocument = doc => downloadFile(`/api/documents/${doc.documentId}/download`, doc.originalFileName)
export const downloadReport = (key, format, academicYear) =>
  downloadFile(`/api/reports/${key}?format=${format}${academicYear ? `&academicYear=${encodeURIComponent(academicYear)}` : ''}`, `${key}.${format}`)
