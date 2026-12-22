import { useState, useEffect, useCallback } from 'react'
import { adminService } from '../services/adminService'
import { generateUUID } from '../utils/uuid'
import { Pagination } from '../components/Pagination'
import { formatDateTime } from '../utils/formatters'
import { Users, RefreshCw, AlertCircle, CheckCircle2, SlidersHorizontal } from 'lucide-react'

const ROLES = ['CUSTOMER', 'ADMIN', 'COMPLIANCE_ANALYST', 'AUDITOR']

export function AdminUsers() {
  const [users, setUsers] = useState([])
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [isLoading, setIsLoading] = useState(true)
  const [error, setError] = useState(null)
  const [successMsg, setSuccessMsg] = useState(null)

  const [adjWalletId, setAdjWalletId] = useState('')
  const [adjDirection, setAdjDirection] = useState('CREDIT')
  const [adjAmount, setAdjAmount] = useState('')
  const [adjCurrency, setAdjCurrency] = useState('USD')
  const [adjReason, setAdjReason] = useState('')
  const [isAdjusting, setIsAdjusting] = useState(false)

  const loadUsers = useCallback(async (targetPage = 0) => {
    setIsLoading(true)
    setError(null)
    try {
      const data = await adminService.listUsers({ page: targetPage, size: 20 })
      setUsers(data?.content || [])
      setPage(data?.number || 0)
      setTotalPages(data?.totalPages || 0)
    } catch (err) {
      setError(err.message || 'Failed to load users')
    } finally {
      setIsLoading(false)
    }
  }, [])

  useEffect(() => {
    loadUsers(0)
  }, [loadUsers])

  async function handleRoleChange(userId, newRole) {
    setError(null)
    setSuccessMsg(null)
    try {
      await adminService.updateUserRole(userId, newRole)
      setSuccessMsg(`Updated user #${userId} role to ${newRole}.`)
      await loadUsers(page)
    } catch (err) {
      setError(err.message || 'Failed to update role')
    }
  }

  async function handleAdjustment(e) {
    e.preventDefault()
    setIsAdjusting(true)
    setError(null)
    setSuccessMsg(null)
    try {
      const tx = await adminService.createAdjustment({
        targetWalletId: adjWalletId,
        direction: adjDirection,
        amount: adjAmount,
        currency: adjCurrency,
        reason: adjReason,
        idempotencyKey: generateUUID(),
      })
      setSuccessMsg(`Adjustment TX #${tx.id} posted (${adjDirection} ${adjAmount} ${adjCurrency} on Wallet #${adjWalletId}).`)
      setAdjAmount('')
      setAdjReason('')
    } catch (err) {
      setError(err.message || 'Failed to post adjustment')
    } finally {
      setIsAdjusting(false)
    }
  }

  return (
    <div>
      <div className="surface-header" style={{ flexWrap: 'wrap', gap: '1rem' }}>
        <div>
          <div style={{ fontFamily: 'var(--font-mono)', fontSize: '0.72rem', color: 'var(--lime)', letterSpacing: '0.08em' }}>
            ROLE-BASED ACCESS ADMINISTRATION
          </div>
          <h1 style={{ fontSize: '2rem', fontWeight: 800 }}>Users & Adjustments</h1>
          <p style={{ color: 'var(--muted)', fontSize: '0.88rem' }}>
            Manage platform roles and post controlled double-entry adjustments
          </p>
        </div>
        <button onClick={() => loadUsers(page)} className="btn btn-secondary btn-sm" disabled={isLoading}>
          <RefreshCw size={13} className={isLoading ? 'spin' : ''} />
          <span>Refresh</span>
        </button>
      </div>

      {error && <div className="alert alert-danger"><AlertCircle size={18} /><span>{error}</span></div>}
      {successMsg && <div className="alert alert-success"><CheckCircle2 size={18} /><span>{successMsg}</span></div>}

      <div className="surface" style={{ padding: 0, overflow: 'hidden', marginBottom: '2rem' }}>
        <div style={{ padding: '1.25rem 1.25rem 0.75rem', display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
          <Users size={18} color="var(--lime)" />
          <h2 className="surface-title">Platform Users</h2>
        </div>
        <div className="table-responsive">
          <table className="editorial-table">
            <thead>
              <tr>
                <th>ID</th>
                <th>Name</th>
                <th>Email</th>
                <th>Role</th>
                <th>Joined</th>
              </tr>
            </thead>
            <tbody>
              {users.map((u) => (
                <tr key={u.id}>
                  <td className="font-mono">#{u.id}</td>
                  <td>{u.name}</td>
                  <td className="font-mono" style={{ fontSize: '0.82rem' }}>{u.email}</td>
                  <td>
                    <select
                      className="form-input font-mono"
                      style={{ padding: '0.35rem 0.6rem', width: 'auto', fontSize: '0.78rem' }}
                      value={u.role || 'CUSTOMER'}
                      onChange={(e) => handleRoleChange(u.id, e.target.value)}
                    >
                      {ROLES.map((r) => <option key={r} value={r}>{r}</option>)}
                    </select>
                  </td>
                  <td className="font-mono" style={{ fontSize: '0.8rem', color: 'var(--muted)' }}>{formatDateTime(u.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div style={{ padding: '0 1.25rem' }}>
          <Pagination currentPage={page} totalPages={totalPages} onPageChange={(p) => loadUsers(p)} isLoading={isLoading} />
        </div>
      </div>

      {/* Controlled Double-Entry Adjustment Form */}
      <div className="surface">
        <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', marginBottom: '1rem' }}>
          <SlidersHorizontal size={18} color="var(--lime)" />
          <h2 className="surface-title">Post Administrative Adjustment</h2>
        </div>
        <form onSubmit={handleAdjustment} style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: '1rem', alignItems: 'end' }}>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label" htmlFor="adj-wallet">Target Wallet ID</label>
            <input id="adj-wallet" type="number" min="1" className="form-input font-mono" value={adjWalletId} onChange={(e) => setAdjWalletId(e.target.value)} required />
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label" htmlFor="adj-dir">Direction</label>
            <select id="adj-dir" className="form-input" value={adjDirection} onChange={(e) => setAdjDirection(e.target.value)}>
              <option value="CREDIT">CREDIT</option>
              <option value="DEBIT">DEBIT</option>
            </select>
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label" htmlFor="adj-amt">Amount</label>
            <input id="adj-amt" type="number" step="0.0001" min="0.0001" className="form-input font-mono" value={adjAmount} onChange={(e) => setAdjAmount(e.target.value)} required />
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label" htmlFor="adj-curr">Currency</label>
            <input id="adj-curr" maxLength={3} className="form-input font-mono" value={adjCurrency} onChange={(e) => setAdjCurrency(e.target.value.toUpperCase())} required />
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label" htmlFor="adj-reason">Reason</label>
            <input id="adj-reason" className="form-input" placeholder="e.g. Fee rebate" value={adjReason} onChange={(e) => setAdjReason(e.target.value)} required />
          </div>
          <button type="submit" className="btn btn-lime" disabled={isAdjusting}>
            {isAdjusting ? 'Posting...' : 'Post Adjustment'}
          </button>
        </form>
      </div>
    </div>
  )
}
