import { friendlyError, safeFetch } from './errors'

async function req(url, opts = {}) {
  const res = await safeFetch(url, {
    headers: { 'Content-Type': 'application/json', ...opts.headers },
    ...opts,
  })
  if (!res.ok) {
    const text = await res.text().catch(() => res.statusText)
    throw new Error(friendlyError(res.status, text))
  }
  const ct = res.headers.get('content-type') || ''
  return ct.includes('application/json') ? res.json() : null
}

export const STAFF_TYPES = [['TEACHING', 'Teaching'], ['NON_TEACHING', 'Non-teaching']]
export const STAFF_EXIT_REASONS = [
  ['RESIGNED', 'Resigned'], ['RETIRED', 'Retired'], ['CONTRACT_ENDED', 'Contract ended'],
  ['TERMINATED', 'Terminated'], ['OTHER', 'Other'],
]
// suggestions only: any department / designation can be typed
export const DEPARTMENTS = ['Pre-Primary', 'Primary', 'Middle School', 'Secondary', 'Science', 'Mathematics', 'Languages',
  'Social Studies', 'Computer Science', 'Physical Education', 'Arts & Music', 'Administration', 'Accounts', 'Transport', 'Support']
export const DESIGNATIONS = ['Principal', 'Vice Principal', 'Head of Department', 'Senior Teacher', 'Teacher', 'Assistant Teacher',
  'Lab Assistant', 'Librarian', 'Counsellor', 'Office Manager', 'Accountant', 'Clerk', 'Receptionist', 'Transport Coordinator', 'Support Staff']

export const getStaff     = status => req(`/api/staff${status ? `?status=${status}` : ''}`)
export const createStaff  = data => req('/api/staff', { method: 'POST', body: JSON.stringify(data) })
export const updateStaff  = (id, data) => req(`/api/staff/${id}`, { method: 'PUT', body: JSON.stringify(data) })
export const deleteStaff  = id => req(`/api/staff/${id}`, { method: 'DELETE' })
/** exit: {exitDate: 'YYYY-MM-DD', exitReason} */
export const markStaffLeft = (id, exit) => req(`/api/staff/${id}/exit`, { method: 'POST', body: JSON.stringify(exit) })
export const rejoinStaff   = id => req(`/api/staff/${id}/rejoin`, { method: 'POST' })
