import { apiRequest } from './api'

export const fraudService = {
  async listCases({ riskLevel, reviewStatus, page = 0, size = 20 } = {}) {
    const params = new URLSearchParams({ page: String(page), size: String(size) })
    if (riskLevel) params.set('riskLevel', riskLevel)
    if (reviewStatus) params.set('reviewStatus', reviewStatus)
    return await apiRequest(`/compliance/fraud-cases?${params.toString()}`, { method: 'GET' })
  },

  async getCase(caseId) {
    return await apiRequest(`/compliance/fraud-cases/${caseId}`, { method: 'GET' })
  },

  async approveCase(caseId, reason) {
    return await apiRequest(`/compliance/fraud-cases/${caseId}/approve`, {
      method: 'POST',
      body: JSON.stringify({ reason }),
    })
  },

  async rejectCase(caseId, reason) {
    return await apiRequest(`/compliance/fraud-cases/${caseId}/reject`, {
      method: 'POST',
      body: JSON.stringify({ reason }),
    })
  },
}
