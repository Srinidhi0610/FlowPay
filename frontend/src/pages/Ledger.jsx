import { useState, useEffect, useCallback } from 'react'
import { useAuth } from '../context/useAuth'
import { walletService } from '../services/walletService'
import { auditService } from '../services/auditService'
import { ledgerService } from '../services/ledgerService'
import { Pagination } from '../components/Pagination'
import { formatCurrency, formatDateTime } from '../utils/formatters'
import { BookOpen, RefreshCw, AlertCircle, ShieldCheck, AlertTriangle } from 'lucide-react'

export function Ledger() {
  const { user } = useAuth()
  const role = user?.role || 'CUSTOMER'
  const isOversight = role === 'ADMIN' || role === 'AUDITOR'

  const [wallets, setWallets] = useState([])
  const [selectedWalletId, setSelectedWalletId] = useState('')
  const [balanceSummary, setBalanceSummary] = useState(null)
  const [entries, setEntries] = useState([])
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [entryType, setEntryType] = useState('')
  const [transferType, setTransferType] = useState('')
  const [fromDate, setFromDate] = useState('')
  const [toDate, setToDate] = useState('')
  const [isLoading, setIsLoading] = useState(true)
  const [error, setError] = useState(null)

  const loadWallets = useCallback(async () => {
    try {
      let list = []
      if (isOversight) {
        const res = await auditService.getAllWallets({ page: 0, size: 50 })
        list = res?.content || []
      } else {
        list = (await walletService.getWallets()) || []
      }
      setWallets(list)
      if (list.length > 0 && !selectedWalletId) {
        setSelectedWalletId(String(list[0].id))
      }
    } catch (err) {
      setError(err.message || 'Failed to load wallets')
    }
  }, [isOversight, selectedWalletId])

  const loadLedger = useCallback(async (targetPage = 0) => {
    if (!selectedWalletId) {
      setIsLoading(false)
      return
    }
    setIsLoading(true)
    setError(null)
    try {
      const fromIso = fromDate ? new Date(`${fromDate}T00:00:00Z`).toISOString() : undefined
      const toIso = toDate ? new Date(`${toDate}T23:59:59Z`).toISOString() : undefined
      const [bal, pageData] = await Promise.all([
        ledgerService.getWalletLedgerBalance(selectedWalletId),
        ledgerService.getWalletLedger(selectedWalletId, {
          transferType: transferType || undefined,
          entryType: entryType || undefined,
          from: fromIso,
          to: toIso,
          page: targetPage,
          size: 20,
        }),
      ])
      setBalanceSummary(bal)
      setEntries(pageData?.content || [])
      setPage(pageData?.number || 0)
      setTotalPages(pageData?.totalPages || 0)
    } catch (err) {
      setError(err.message || 'Failed to load ledger entries')
    } finally {
      setIsLoading(false)
    }
  }, [selectedWalletId, transferType, entryType, fromDate, toDate])

  useEffect(() => {
    loadWallets()
  }, [loadWallets])

  useEffect(() => {
    loadLedger(0)
  }, [loadLedger])

  return (
    <div>
      <div className="surface-header" style={{ flexWrap: 'wrap', gap: '1rem' }}>
        <div>
          <div style={{ fontFamily: 'var(--font-mono)', fontSize: '0.72rem', color: 'var(--lime)', letterSpacing: '0.08em' }}>
            IMMUTABLE ACCOUNTING RECORD
          </div>
          <h1 style={{ fontSize: '2rem', fontWeight: 800 }}>Ledger Explorer</h1>
          <p style={{ color: 'var(--muted)', fontSize: '0.88rem' }}>
            Authoritative double-entry debit/credit postings with point-in-time balance snapshots
          </p>
        </div>
        <button onClick={() => loadLedger(page)} className="btn btn-secondary btn-sm" disabled={isLoading}>
          <RefreshCw size={13} className={isLoading ? 'spin' : ''} />
          <span>Refresh</span>
        </button>
      </div>

      {error && (
        <div className="alert alert-danger">
          <AlertCircle size={18} />
          <span>{error}</span>
        </div>
      )}

      {/* Filters */}
      <div className="surface" style={{ marginBottom: '1.5rem' }}>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: '1rem' }}>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label" htmlFor="ledger-wallet">Wallet</label>
            <select
              id="ledger-wallet"
              className="form-input font-mono"
              value={selectedWalletId}
              onChange={(e) => setSelectedWalletId(e.target.value)}
            >
              {wallets.map((w) => (
                <option key={w.id} value={w.id}>
                  Wallet #{w.id} — {w.currency} (User #{w.userId})
                </option>
              ))}
            </select>
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label" htmlFor="ledger-entry-type">Direction</label>
            <select id="ledger-entry-type" className="form-input" value={entryType} onChange={(e) => setEntryType(e.target.value)}>
              <option value="">All Directions</option>
              <option value="CREDIT">CREDIT</option>
              <option value="DEBIT">DEBIT</option>
            </select>
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label" htmlFor="ledger-tx-type">Transfer Type</label>
            <select id="ledger-tx-type" className="form-input" value={transferType} onChange={(e) => setTransferType(e.target.value)}>
              <option value="">All Types</option>
              <option value="P2P">P2P</option>
              <option value="DEPOSIT">DEPOSIT</option>
              <option value="REVERSAL">REVERSAL</option>
              <option value="ADJUSTMENT">ADJUSTMENT</option>
            </select>
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label" htmlFor="ledger-from">From Date</label>
            <input id="ledger-from" type="date" className="form-input font-mono" value={fromDate} onChange={(e) => setFromDate(e.target.value)} />
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label" htmlFor="ledger-to">To Date</label>
            <input id="ledger-to" type="date" className="form-input font-mono" value={toDate} onChange={(e) => setToDate(e.target.value)} />
          </div>
        </div>
      </div>

      {/* Balance Comparison Cards */}
      {balanceSummary && (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '1rem', marginBottom: '1.5rem' }}>
          <div className="surface">
            <div className="surface-subtitle">Stored Wallet Balance</div>
            <div style={{ fontSize: '1.5rem', fontWeight: 800, fontFamily: 'var(--font-mono)', marginTop: '0.35rem' }}>
              {formatCurrency(balanceSummary.walletBalance, balanceSummary.currency)}
            </div>
          </div>
          <div className="surface">
            <div className="surface-subtitle">Ledger-Derived Balance</div>
            <div style={{ fontSize: '1.5rem', fontWeight: 800, fontFamily: 'var(--font-mono)', color: 'var(--lime)', marginTop: '0.35rem' }}>
              {formatCurrency(balanceSummary.ledgerDerivedBalance, balanceSummary.currency)}
            </div>
          </div>
          <div className="surface">
            <div className="surface-subtitle">Reconciliation Status</div>
            <div style={{ marginTop: '0.55rem' }}>
              {balanceSummary.reconciled ? (
                <span className="status-pill settled">
                  <ShieldCheck size={12} style={{ verticalAlign: 'middle', marginRight: '4px' }} />
                  RECONCILED
                </span>
              ) : (
                <span className="flow-badge flow-outgoing">
                  <AlertTriangle size={12} />
                  <span>{balanceSummary.hasLedgerEntries ? 'MISMATCH' : 'UNLEDGERED'}</span>
                </span>
              )}
            </div>
          </div>
        </div>
      )}

      {/* Entries Table */}
      <div className="surface" style={{ padding: 0, overflow: 'hidden' }}>
        {isLoading ? (
          <div style={{ padding: '3rem', textAlign: 'center', color: 'var(--muted)' }}>
            <RefreshCw size={22} className="spin" style={{ margin: '0 auto 0.5rem' }} />
            <div>Loading ledger entries...</div>
          </div>
        ) : entries.length === 0 ? (
          <div style={{ padding: '3rem', textAlign: 'center', color: 'var(--muted)' }}>
            <BookOpen size={32} style={{ margin: '0 auto 0.5rem', opacity: 0.35 }} />
            <p>No ledger entries match the selected filters.</p>
          </div>
        ) : (
          <div className="table-responsive">
            <table className="editorial-table">
              <thead>
                <tr>
                  <th>Entry ID</th>
                  <th>Transfer</th>
                  <th>Type</th>
                  <th>Direction</th>
                  <th>Amount</th>
                  <th>Balance After</th>
                  <th>Timestamp</th>
                </tr>
              </thead>
              <tbody>
                {entries.map((entry) => (
                  <tr key={entry.id}>
                    <td className="font-mono">#{entry.id}</td>
                    <td className="font-mono">TX #{entry.transferId}</td>
                    <td><span className="status-pill">{entry.transferType}</span></td>
                    <td>
                      <span className={entry.entryType === 'CREDIT' ? 'flow-badge flow-incoming' : 'flow-badge flow-outgoing'}>
                        {entry.entryType}
                      </span>
                    </td>
                    <td className={entry.entryType === 'CREDIT' ? 'amount-incoming' : 'amount-outgoing'}>
                      {entry.entryType === 'CREDIT' ? '+' : '-'}
                      {formatCurrency(entry.amount, entry.currency)}
                    </td>
                    <td className="font-mono">
                      {entry.balanceAfter != null ? formatCurrency(entry.balanceAfter, entry.currency) : '—'}
                    </td>
                    <td className="font-mono" style={{ fontSize: '0.8rem', color: 'var(--muted)' }}>
                      {formatDateTime(entry.createdAt)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div style={{ padding: '0 1.25rem' }}>
          <Pagination currentPage={page} totalPages={totalPages} onPageChange={(p) => loadLedger(p)} isLoading={isLoading} />
        </div>
      </div>
    </div>
  )
}
