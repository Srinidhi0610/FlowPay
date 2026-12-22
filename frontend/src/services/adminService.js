import { apiRequest } from './api'

export const adminService = {
  async listUsers({ page = 0, size = 20 } = {}) {
    const params = new URLSearchParams({ page: String(page), size: String(size) })
    return await apiRequest(`/admin/users?${params.toString()}`, { method: 'GET' })
  },

  async updateUserRole(userId, role) {
    return await apiRequest(`/admin/users/${userId}/role`, {
      method: 'PATCH',
      body: JSON.stringify({ role }),
    })
  },

  async createAdjustment({ targetWalletId, direction, amount, currency, reason, idempotencyKey }) {
    return await apiRequest('/admin/adjustments', {
      method: 'POST',
      body: JSON.stringify({
        targetWalletId: Number(targetWalletId),
        direction,
        amount: String(amount),
        currency: currency.trim().toUpperCase(),
        reason,
        idempotencyKey,
      }),
    })
  },
}
