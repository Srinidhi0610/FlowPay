import { apiRequest } from './api'

export const ledgerService = {
  async getWalletLedger(walletId, { transferType, entryType, from, to, page = 0, size = 20 } = {}) {
    const params = new URLSearchParams({ page: String(page), size: String(size) })
    if (transferType) params.set('transferType', transferType)
    if (entryType) params.set('entryType', entryType)
    if (from) params.set('from', from)
    if (to) params.set('to', to)
    return await apiRequest(`/wallets/${walletId}/ledger?${params.toString()}`, { method: 'GET' })
  },

  async getWalletLedgerBalance(walletId) {
    return await apiRequest(`/wallets/${walletId}/ledger/balance`, { method: 'GET' })
  },

  async getTransferLedger(transferId) {
    return await apiRequest(`/transfers/${transferId}/ledger`, { method: 'GET' })
  },
}
