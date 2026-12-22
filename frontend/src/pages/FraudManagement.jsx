import { useState, useEffect, useCallback } from 'react'
import { useAuth } from '../context/useAuth'
import { fraudService } from '../services/fraudService'
import { Pagination } from '../components/Pagination'
import { formatCurrency, formatDateTime } from '../utils/formatters'
import { ShieldAlert, RefreshCw, AlertCircle, CheckCircle2, XCircle, X } from 'lucide-react'

export function FraudManagement() {
  const { user } = useAuth()
  const canDecide = user?.role === 'ADMIN' || user?.role === 'COMPLIANCE_ANALYST'

  const [cases, setCases] = useState([])
  const [riskLevel, setRiskLevel] = useState('')
  const [reviewStatus, setReviewStatus] = useState('')
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [isLoading, setIsLoading] = useState(true)
  const [error, setError] = useState(null)
  const [successMsg, setSuccessMsg] = useState(null)
  const [selectedCase, setSelectedCase] = useState(null)
  const [decisionReason, setDecisionReason] = useState('')
  const [isSubmitting, setIsSubmitting] = useState(false)

  const loadCases = useCallback(async (targetPage = 0) => {
    setIsLoading(true)
    setError(null)
    try {
      const data = await fraudService.listCases({
        riskLevel: riskLevel || undefined,
        reviewStatus: reviewStatus || undefined,
        page: targetPage,
        size: 20,
      })
      setCases(data?.content || [])
      setPage(data?.number || 0)
      setTotalPages(data?.totalPages || 0)
    } catch (err) {
      setError(err.message || 'Failed to load fraud cases')
    } finally {
      setIsLoading(false)
    }
  }, [riskLevel, reviewStatus])

  useEffect(() => {
    loadCases(0)
  }, [loadCases])

  async function handleDecision(type) {
    if (!selectedCase || !decisionReason.trim()) {
      setError('A review reason is required.')
      return
    }
    setIsSubmitting(true)
    setError(null)
    setSuccessMsg(null)
    try {
      if (type === 'APPROVE') {
        await fraudService.approveCase(selectedCase.id, decisionReason.trim())
        setSuccessMsg(`Fraud case #${selectedCase.id} approved and transfer settled.`)
      } else {
        await fraudService.rejectCase(selectedCase.id, decisionReason.trim())
        setSuccessMsg(`Fraud case #${selectedCase.id} rejected; no funds were moved.`)
      }
      setSelectedCase(null)
      setDecisionReason('')
      await loadCases(page)
    } catch (err) {
      setError(err.message || 'Failed to submit fraud review decision')
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <div>
      <div className="surface-header" style={{ flexWrap: 'wrap', gap: '1rem' }}>
        <div>
          <div style={{ fontFamily: 'var(--font-mono)', fontSize: '0.72rem', color: 'var(--coral)', letterSpacing: '0.08em' }}>
            {canDecide ? 'COMPLIANCE REVIEW QUEUE' : 'READ-ONLY FRAUD REPORTS'}
          </div>
          <h1 style={{ fontSize: '2rem', fontWeight: 800 }}>Fraud Management</h1>
          <p style={{ color: 'var(--muted)', fontSize: '0.88rem' }}>
            Rule-based risk scoring, triggered alerts, and compliance approval decisions
          </p>
        </div>
        <button onClick={() => loadCases(page)} className="btn btn-secondary btn-sm" disabled={isLoading}>
          <RefreshCw size={13} className={isLoading ? 'spin' : ''} />
          <span>Refresh</span>
        </button>
      </div>

      {error && <div className="alert alert-danger"><AlertCircle size={18} /><span>{error}</span></div>}
      {successMsg && <div className="alert alert-success"><CheckCircle2 size={18} /><span>{successMsg}</span></div>}

      <div className="surface" style={{ marginBottom: '1.5rem', display: 'flex', gap: '1rem', flexWrap: 'wrap' }}>
        <select className="form-input" style={{ maxWidth: '200px' }} value={riskLevel} onChange={(e) => setRiskLevel(e.target.value)}>
          <option value="">All Risk Levels</option>
          <option value="HIGH">HIGH</option>
          <option value="MEDIUM">MEDIUM</option>
          <option value="LOW">LOW</option>
        </select>
        <select className="form-input" style={{ maxWidth: '200px' }} value={reviewStatus} onChange={(e) => setReviewStatus(e.target.value)}>
          <option value="">All Review Statuses</option>
          <option value="OPEN">OPEN</option>
          <option value="APPROVED">APPROVED</option>
          <option value="REJECTED">REJECTED</option>
        </select>
      </div>

      <div className="surface" style={{ padding: 0, overflow: 'hidden' }}>
        {isLoading ? (
          <div style={{ padding: '3rem', textAlign: 'center', color: 'var(--muted)' }}>
            <RefreshCw size={22} className="spin" style={{ margin: '0 auto 0.5rem' }} />
            <div>Loading fraud cases...</div>
          </div>
        ) : cases.length === 0 ? (
          <div style={{ padding: '3rem', textAlign: 'center', color: 'var(--muted)' }}>
            <ShieldAlert size={32} style={{ margin: '0 auto 0.5rem', opacity: 0.35 }} />
            <p>No fraud cases match the selected filters.</p>
          </div>
        ) : (
          <div className="table-responsive">
            <table className="editorial-table">
              <thead>
                <tr>
                  <th>Case</th>
                  <th>Transfer</th>
                  <th>Amount</th>
                  <th>Risk Score</th>
                  <th>Level</th>
                  <th>Status</th>
                  <th>Created</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {cases.map((fc) => (
                  <tr key={fc.id}>
                    <td className="font-mono">#{fc.id}</td>
                    <td className="font-mono">TX #{fc.transferId}</td>
                    <td className="font-mono">{formatCurrency(fc.amount, fc.currency)}</td>
                    <td className="font-mono" style={{ fontWeight: 700 }}>{fc.riskScore}</td>
                    <td>
                      <span className={fc.riskLevel === 'HIGH' ? 'flow-badge flow-outgoing' : 'status-pill'}>
                        {fc.riskLevel}
                      </span>
                    </td>
                    <td>
                      <span className={fc.reviewStatus === 'APPROVED' ? 'status-pill settled' : 'status-pill'}>
                        {fc.reviewStatus}
                      </span>
                    </td>
                    <td className="font-mono" style={{ fontSize: '0.8rem', color: 'var(--muted)' }}>{formatDateTime(fc.createdAt)}</td>
                    <td>
                      <button className="btn btn-secondary btn-sm" onClick={() => { setSelectedCase(fc); setDecisionReason('') }}>
                        {fc.reviewStatus === 'OPEN' && canDecide ? 'Review' : 'Details'}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div style={{ padding: '0 1.25rem' }}>
          <Pagination currentPage={page} totalPages={totalPages} onPageChange={(p) => loadCases(p)} isLoading={isLoading} />
        </div>
      </div>

      {selectedCase && (
        <div className="modal-backdrop" onClick={() => setSelectedCase(null)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()} style={{ maxWidth: '580px' }}>
            <div className="modal-header">
              <h3>Fraud Case #{selectedCase.id} — TX #{selectedCase.transferId}</h3>
              <button className="btn btn-ghost btn-sm" onClick={() => setSelectedCase(null)}><X size={18} /></button>
            </div>
            <div style={{ fontSize: '0.88rem', display: 'flex', flexDirection: 'column', gap: '0.6rem', marginBottom: '1.25rem' }}>
              <div><strong>Amount:</strong> <span className="font-mono">{formatCurrency(selectedCase.amount, selectedCase.currency)}</span></div>
              <div><strong>Route:</strong> <span className="font-mono">Wallet #{selectedCase.senderWalletId} → Wallet #{selectedCase.recipientWalletId}</span></div>
              <div><strong>Risk:</strong> <span className="font-mono">{selectedCase.riskLevel} (score {selectedCase.riskScore})</span></div>
              <div><strong>Triggered Rules:</strong> <span className="font-mono">{selectedCase.triggeredRules.join(', ') || 'None'}</span></div>
              <div><strong>Explanation:</strong> <span style={{ color: 'var(--muted)' }}>{selectedCase.explanation}</span></div>
              <div><strong>Status:</strong> <span className="status-pill">{selectedCase.reviewStatus}</span></div>
              {selectedCase.reviewerId && (
                <div><strong>Reviewed By:</strong> <span className="font-mono">User #{selectedCase.reviewerId} ({formatDateTime(selectedCase.reviewedAt)}) — {selectedCase.reviewReason}</span></div>
              )}
            </div>

            {selectedCase.reviewStatus === 'OPEN' && canDecide && (
              <div>
                <div className="form-group">
                  <label className="form-label" htmlFor="fraud-reason">Review Reason</label>
                  <textarea
                    id="fraud-reason"
                    className="form-input"
                    rows={3}
                    placeholder="Document your compliance review decision..."
                    value={decisionReason}
                    onChange={(e) => setDecisionReason(e.target.value)}
                  />
                </div>
                <div style={{ display: 'flex', gap: '0.75rem', justifyContent: 'flex-end' }}>
                  <button className="btn btn-coral" disabled={isSubmitting} onClick={() => handleDecision('REJECT')}>
                    <XCircle size={15} />
                    <span>Reject (Block Transfer)</span>
                  </button>
                  <button className="btn btn-lime" disabled={isSubmitting} onClick={() => handleDecision('APPROVE')}>
                    <CheckCircle2 size={15} />
                    <span>Approve & Settle</span>
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  )
}
