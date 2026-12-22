import { useState, useEffect, useCallback } from 'react'
import { auditService } from '../services/auditService'
import { Pagination } from '../components/Pagination'
import { formatDateTime } from '../utils/formatters'
import { FileSearch, RefreshCw, AlertCircle } from 'lucide-react'

const ACTIONS = [
  'USER_REGISTERED',
  'LOGIN_SUCCESS',
  'LOGIN_FAILURE',
  'WALLET_CREATED',
  'DEMO_DEPOSIT',
  'TRANSFER_COMPLETED',
  'TRANSFER_FAILED',
  'TRANSFER_REVERSED',
  'TRANSFER_FLAGGED',
  'FRAUD_CASE_APPROVED',
  'FRAUD_CASE_REJECTED',
  'RECONCILIATION_RUN',
  'DISCREPANCY_UPDATED',
  'ADJUSTMENT_POSTED',
  'ROLE_CHANGED',
]

export function AuditLogs() {
  const [logs, setLogs] = useState([])
  const [action, setAction] = useState('')
  const [correlationId, setCorrelationId] = useState('')
  const [actorUserId, setActorUserId] = useState('')
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [isLoading, setIsLoading] = useState(true)
  const [error, setError] = useState(null)

  const loadLogs = useCallback(async (targetPage = 0) => {
    setIsLoading(true)
    setError(null)
    try {
      const data = await auditService.getLogs({
        action: action || undefined,
        correlationId: correlationId.trim() || undefined,
        actorUserId: actorUserId.trim() || undefined,
        page: targetPage,
        size: 20,
      })
      setLogs(data?.content || [])
      setPage(data?.number || 0)
      setTotalPages(data?.totalPages || 0)
    } catch (err) {
      setError(err.message || 'Failed to load audit logs')
    } finally {
      setIsLoading(false)
    }
  }, [action, correlationId, actorUserId])

  useEffect(() => {
    loadLogs(0)
  }, [loadLogs])

  return (
    <div>
      <div className="surface-header" style={{ flexWrap: 'wrap', gap: '1rem' }}>
        <div>
          <div style={{ fontFamily: 'var(--font-mono)', fontSize: '0.72rem', color: 'var(--lime)', letterSpacing: '0.08em' }}>
            IMMUTABLE SECURITY & FINANCIAL TRAIL
          </div>
          <h1 style={{ fontSize: '2rem', fontWeight: 800 }}>Audit Logs</h1>
          <p style={{ color: 'var(--muted)', fontSize: '0.88rem' }}>
            Read-only append-only event log with request correlation IDs
          </p>
        </div>
        <button onClick={() => loadLogs(page)} className="btn btn-secondary btn-sm" disabled={isLoading}>
          <RefreshCw size={13} className={isLoading ? 'spin' : ''} />
          <span>Refresh</span>
        </button>
      </div>

      {error && <div className="alert alert-danger"><AlertCircle size={18} /><span>{error}</span></div>}

      <div className="surface" style={{ marginBottom: '1.5rem', display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))', gap: '1rem' }}>
        <select className="form-input" value={action} onChange={(e) => setAction(e.target.value)}>
          <option value="">All Actions</option>
          {ACTIONS.map((a) => <option key={a} value={a}>{a}</option>)}
        </select>
        <input
          className="form-input font-mono"
          placeholder="Actor User ID"
          value={actorUserId}
          onChange={(e) => setActorUserId(e.target.value)}
        />
        <input
          className="form-input font-mono"
          placeholder="Correlation ID"
          value={correlationId}
          onChange={(e) => setCorrelationId(e.target.value)}
        />
      </div>

      <div className="surface" style={{ padding: 0, overflow: 'hidden' }}>
        {isLoading ? (
          <div style={{ padding: '3rem', textAlign: 'center', color: 'var(--muted)' }}>
            <RefreshCw size={22} className="spin" style={{ margin: '0 auto 0.5rem' }} />
            <div>Loading audit logs...</div>
          </div>
        ) : logs.length === 0 ? (
          <div style={{ padding: '3rem', textAlign: 'center', color: 'var(--muted)' }}>
            <FileSearch size={32} style={{ margin: '0 auto 0.5rem', opacity: 0.35 }} />
            <p>No audit logs found.</p>
          </div>
        ) : (
          <div className="table-responsive">
            <table className="editorial-table">
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Action</th>
                  <th>Outcome</th>
                  <th>Actor</th>
                  <th>Resource</th>
                  <th>Correlation ID</th>
                  <th>Timestamp</th>
                </tr>
              </thead>
              <tbody>
                {logs.map((log) => (
                  <tr key={log.id} title={log.details || ''}>
                    <td className="font-mono">#{log.id}</td>
                    <td className="font-mono" style={{ fontSize: '0.78rem' }}>{log.action}</td>
                    <td>
                      <span className={log.outcome === 'SUCCESS' ? 'status-pill settled' : 'flow-badge flow-outgoing'}>
                        {log.outcome}
                      </span>
                    </td>
                    <td className="font-mono">{log.actorUserId != null ? `#${log.actorUserId}` : 'SYSTEM'}</td>
                    <td className="font-mono" style={{ fontSize: '0.8rem' }}>{log.resourceType} #{log.resourceId ?? '—'}</td>
                    <td className="font-mono" style={{ fontSize: '0.72rem', color: 'var(--muted)' }}>
                      {log.correlationId ? `${log.correlationId.slice(0, 14)}...` : '—'}
                    </td>
                    <td className="font-mono" style={{ fontSize: '0.8rem', color: 'var(--muted)' }}>{formatDateTime(log.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div style={{ padding: '0 1.25rem' }}>
          <Pagination currentPage={page} totalPages={totalPages} onPageChange={(p) => loadLogs(p)} isLoading={isLoading} />
        </div>
      </div>
    </div>
  )
}
