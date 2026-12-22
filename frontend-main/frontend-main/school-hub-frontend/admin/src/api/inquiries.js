import { friendlyError, safeFetch } from './errors'

async function req(url, opts = {}) {
  const res = await safeFetch(url, { headers: { 'Content-Type': 'application/json', ...opts.headers }, ...opts })
  if (!res.ok) {
    const text = await res.text().catch(() => res.statusText)
    throw new Error(friendlyError(res.status, text))
  }
  const ct = res.headers.get('content-type') || ''
  return ct.includes('application/json') ? res.json() : null
}

export const STATUSES = [
  ['NEW', 'New'], ['CONTACTED', 'Contacted'], ['VISIT_SCHEDULED', 'Visit scheduled'], ['APPLIED', 'Applied'],
  ['ADMITTED', 'Admitted'], ['LOST', 'Lost'],
]
export const OPEN_STATUSES = ['NEW', 'CONTACTED', 'VISIT_SCHEDULED', 'APPLIED']
export const SOURCES = [
  ['WALK_IN', 'Walk-in'], ['PHONE', 'Phone'], ['WEBSITE', 'Website'], ['REFERRAL', 'Referral'], ['SOCIAL', 'Social media'], ['OTHER', 'Other'],
]
export const ACTIVITY_TYPES = [['CALL', '📞 Call'], ['VISIT', '🏫 Visit'], ['EMAIL', '✉️ Email'], ['NOTE', '📝 Note']]
export const LOST_REASONS = ['Chose another school', 'Fees too high', 'Distance / transport', 'No seat in the grade', 'Not interested any more', 'No response']

/** filters: {status, source, grade, assigned, due, q, sort, page, size} */
export function listInquiries(filters = {}) {
  const qs = new URLSearchParams()
  Object.entries(filters).forEach(([k, v]) => { if (v !== undefined && v !== null && v !== '' && v !== false) qs.set(k, v) })
  return req(`/api/inquiries?${qs}`)
}
export const getInquiry       = id => req(`/api/inquiries/${id}`)
export const getInquirySummary = () => req('/api/inquiries/summary')
export const createInquiry    = data => req('/api/inquiries', { method: 'POST', body: JSON.stringify(data) })
export const updateInquiry    = (id, data) => req(`/api/inquiries/${id}`, { method: 'PUT', body: JSON.stringify(data) })
export const changeInquiryStatus = (id, body) => req(`/api/inquiries/${id}/status`, { method: 'POST', body: JSON.stringify(body) })
export const logInquiryActivity  = (id, body) => req(`/api/inquiries/${id}/activities`, { method: 'POST', body: JSON.stringify(body) })
export const assignInquiry    = (id, staffId) => req(`/api/inquiries/${id}/assign`, { method: 'POST', body: JSON.stringify({ staffId }) })
export const convertInquiry   = id => req(`/api/inquiries/${id}/convert`, { method: 'POST' })
export const markInquiryAdmitted = (id, studentId) => req(`/api/inquiries/${id}/admitted`, { method: 'POST', body: JSON.stringify({ studentId }) })
export const deleteInquiry    = id => req(`/api/inquiries/${id}`, { method: 'DELETE' })
