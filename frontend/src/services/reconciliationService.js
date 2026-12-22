import { apiRequest } from './api'

export const reconciliationService = {
  async runManual() {
    return await apiRequest('/admin/reconciliation/run', { method: 'POST' })
  },

  async getLatest() {
    return await apiRequest('/audit/reconciliation/latest', { method: 'GET' })
  },

  async getRuns({ page = 0, size = 20 } = {}) {
    const params = new URLSearchParams({ page: String(page), size: String(size) })
    return await apiRequest(`/audit/reconciliation/runs?${params.toString()}`, { method: 'GET' })
  },

  async getDiscrepancies({ runId, severity, resolutionStatus, page = 0, size = 20 } = {}) {
    const params = new URLSearchParams({ page: String(page), size: String(size) })
    if (runId) params.set('runId', String(runId))
    if (severity) params.set('severity', severity)
    if (resolutionStatus) params.set('resolutionStatus', resolutionStatus)
    return await apiRequest(`/audit/reconciliation/discrepancies?${params.toString()}`, { method: 'GET' })
  },

  async updateDiscrepancy(discrepancyId, { status, note }) {
    return await apiRequest(`/admin/reconciliation/discrepancies/${discrepancyId}`, {
      method: 'PATCH',
      body: JSON.stringify({ status, note }),
    })
  },
}
