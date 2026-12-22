import { apiRequest } from './api'

export const auditService = {
  async getLogs({ actorUserId, action, resourceType, resourceId, correlationId, page = 0, size = 20 } = {}) {
    const params = new URLSearchParams({ page: String(page), size: String(size) })
    if (actorUserId) params.set('actorUserId', String(actorUserId))
    if (action) params.set('action', action)
    if (resourceType) params.set('resourceType', resourceType)
    if (resourceId) params.set('resourceId', resourceId)
    if (correlationId) params.set('correlationId', correlationId)
    return await apiRequest(`/audit/logs?${params.toString()}`, { method: 'GET' })
  },

  async getAllTransfers({ page = 0, size = 20 } = {}) {
    const params = new URLSearchParams({ page: String(page), size: String(size) })
    return await apiRequest(`/audit/transfers?${params.toString()}`, { method: 'GET' })
  },

  async getAllWallets({ page = 0, size = 50 } = {}) {
    const params = new URLSearchParams({ page: String(page), size: String(size) })
    return await apiRequest(`/audit/wallets?${params.toString()}`, { method: 'GET' })
  },
}
