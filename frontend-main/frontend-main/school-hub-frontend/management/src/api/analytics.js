// Management portal data access. Read-only.
async function req(url) {
  let res
  try {
    res = await fetch(url, { headers: { 'X-Actor': 'Management' } })   // for the audit log
  } catch {
    throw new Error("Can't reach the server. Check your connection and try again.")
  }
  if (!res.ok) {
    let msg = ''
    try { msg = (await res.json()).message || '' } catch { /* not JSON */ }
    throw new Error(msg || (res.status >= 500 ? 'Server error, please try again.' : `Request failed (${res.status}).`))
  }
  return res.json()
}

export const getFeeAnalytics = academicYear =>
  req(`/api/analytics/fee${academicYear ? `?academicYear=${encodeURIComponent(academicYear)}` : ''}`)
export const getTransportAnalytics = academicYear =>
  req(`/api/analytics/transport${academicYear ? `?academicYear=${encodeURIComponent(academicYear)}` : ''}`)
export const getEnrollmentAnalytics = academicYear =>
  req(`/api/analytics/enrollment${academicYear ? `?academicYear=${encodeURIComponent(academicYear)}` : ''}`)
export const getExceptions = () => req('/api/analytics/exceptions')
export const getInquiryAnalytics = academicYear =>
  req(`/api/analytics/inquiries${academicYear ? `?academicYear=${encodeURIComponent(academicYear)}` : ''}`)
export const getStaffAnalytics = academicYear =>
  req(`/api/analytics/staff${academicYear ? `?academicYear=${encodeURIComponent(academicYear)}` : ''}`)
export const getStudents    = () => req('/api/students')
export const getTickets     = () => req('/api/tickets')
export const getVehicles    = () => req('/api/vehicles')
export const getAssignments = () => req('/api/transport-assignments')

/** {studentId: student} for showing names/classes next to ids from other services */
export async function getStudentIndex() {
  const list = await getStudents().catch(() => [])
  return Object.fromEntries(list.map(s => [s.studentId, s]))
}

export const FEE_TYPE_LABEL = {
  TUITION: 'Tuition', TRANSPORT: 'Transport', LAB: 'Lab', REGISTRATION: 'Registration', BOOKS: 'Books',
  UNIFORM: 'Uniform', FOOD: 'Food & Meals', ANNUAL_DAY: 'Annual Day', OTHER: 'Other',
}
export const MODE_LABEL = { UPI: 'UPI', CARD: 'Card', BANK_TRANSFER: 'Net banking', CASH: 'Cash', OTHER: 'Other' }
export const EXIT_REASON_LABEL = { TRANSFERRED: 'Transferred to another school', RELOCATED: 'Family relocated', FEE_ISSUES: 'Fee issues', ACADEMIC: 'Academic', OTHER: 'Other' }
export const STAFF_EXIT_REASON_LABEL = { RESIGNED: 'Resigned', RETIRED: 'Retired', CONTRACT_ENDED: 'Contract ended', TERMINATED: 'Terminated', OTHER: 'Other' }
export const DISCOUNT_LABEL = { SIBLING: 'Sibling discount', MERIT: 'Merit scholarship', STAFF_CHILD: 'Staff concession', OTHER: 'Need-based' }
