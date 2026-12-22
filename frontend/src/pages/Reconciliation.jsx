import { useState, useEffect, useCallback } from 'react'
import { useAuth } from '../context/useAuth'
import { reconciliationService } from '../services/reconciliationService'
import { Pagination } from '../components/Pagination'
import { formatDateTime } from '../utils/formatters'
import { Scale, RefreshCw, AlertCircle, CheckCircle2, Play, X } from 'lucide-react'

export function Reconciliation() {
  const { user } = useAuth()
  const isAdmin = user?.role === 'ADMIN'

  const [latest, setLatest] = useState(null)
  const [runs, setRuns] = useState([])
  const [discrepancies, setDiscrepancies] = useState([])
  const [severityFilter, setSeverityFilter] = useState('')
  const [statusFilter, setStatusFilter] = useState('')
  const [page, setPage] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [isLoading, setIsLoading] = useState(true)
  const [isRunning, setIsRunning] = useState(false)
  const [error, setError] = useState(null)
  const [successMsg, setSuccessMsg] = useState(null)
  const [selectedDisc, setSelectedDisc] = useState(null)
  const [resolutionStatus, setResolutionStatus] = useState('RESOLVED')
  const [resolutionNote, setResolutionNote] = useState('')

  const loadData = useCallback(async (discPage = 0) => {
    setIsLoading(true)
    setError(null)
    try {
      const [latestRes, runsRes, discRes] = await Promise.all([
        reconciliationService.getLatest().catch(() => null),
        reconciliationService.getRuns({ page: 0, size: 10 }),
        reconciliationService.getDiscrepancies({
          severity: severityFilter || undefined,
          resolutionStatus: statusFilter || undefined,
          page: discPage,
          size: 15,
        }),
      ])
      setLatest(latestRes)
      setRuns(runsRes?.content || [])
      setDiscrepancies(discRes?.content || [])
      setPage(discRes?.number || 0)
      setTotalPages(discRes?.totalPages || 0)
    } catch (err) {
      setError(err.message || 'Failed to load reconciliation data')
    } finally {
      setIsLoading(false)
    }
  }, [severityFilter, statusFilter])

  useEffect(() => {
    loadData(0)
  }, [loadData])

  async function handleRunManual() {
    setIsRunning(true)
    setError(null)
    setSuccessMsg(null)
    try {
      const result = await reconciliationService.runManual()
      setSuccessMsg(`Reconciliation run #${result.id} completed: ${result.totalRecordsChecked} checks, ${result.discrepancyCount} discrepancies.`)
      await loadData(0)
    } catch (err) {
      setError(err.message || 'Failed to trigger reconciliation')
    } finally {
      setIsRunning(false)
    }
  }

  async function handleUpdateDiscrepancy() {
    if (!selectedDisc || !resolutionNote.trim()) {
      setError('Resolution note is required.')
      return
    }
    try {
      await reconciliationService.updateDiscrepancy(selectedDisc.id, {
        status: resolutionStatus,
        note: resolutionNote.trim(),
      })
      setSuccessMsg(`Discrepancy #${selectedDisc.id} updated to ${resolutionStatus}.`)
      setSelectedDisc(null)
      setResolutionNote('')
      await loadData(page)
    } catch (err) {
      setError(err.message || 'Failed to update discrepancy')
    }
  }

  return (
    <div>
      <div className="surface-header" style={{ flexWrap: 'wrap', gap: '1rem' }}>
        <div>
          <div style={{ fontFamily: 'var(--font-mono)', fontSize: '0.72rem', color: 'var(--lime)', letterSpacing: '0.08em' }}>
            {isAdmin ? 'FINANCIAL INTEGRITY CONSOLE' : 'READ-ONLY RECONCILIATION REPORTS'}
          </div>
          <h1 style={{ fontSize: '2rem', fontWeight: 800 }}>Reconciliation</h1>
          <p style={{ color: 'var(--muted)', fontSize: '0.88rem' }}>
            Automated verification of stored wallet balances vs. immutable double-entry ledger
          </p>
        </div>
        <div style={{ display: 'flex', gap: '0.5rem' }}>
          {isAdmin && (
            <button onClick={handleRunManual} className="btn btn-lime btn-sm" disabled={isRunning}>
              <Play size={13} />
              <span>{isRunning ? 'Running...' : 'Run Reconciliation'}</span>
            </button>
          )}
          <button onClick={() => loadData(page)} className="btn btn-secondary btn-sm" disabled={isLoading}>
            <RefreshCw size={13} className={isLoading ? 'spin' : ''} />
            <span>Refresh</span>
          </button>
        </div>
      </div>

      {error && <div className="alert alert-danger"><AlertCircle size={18} /><span>{error}</span></div>}
      {successMsg && <div className="alert alert-success"><CheckCircle2 size={18} /><span>{successMsg}</span></div>}

      {/* Latest Run KPIs */}
      {latest && (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))', gap: '1rem', marginBottom: '1.5rem' }}>
          <div className="surface">
            <div className="surface-subtitle">Latest Run Status</div>
            <div style={{ fontSize: '1.25rem', fontWeight: 800, color: 'var(--lime)', marginTop: '0.35rem' }}>
              {latest.executionStatus} (#{latest.id})
            </div>
          </div>
          <div className="surface">
            <div className="surface-subtitle">Records Checked</div>
            <div style={{ fontSize: '1.5rem', fontWeight: 800, fontFamily: 'var(--font-mono)', marginTop: '0.25rem' }}>
              {latest.totalRecordsChecked}
            </div>
          </div>
          <div className="surface">
            <div className="surface-subtitle">Discrepancies</div>
            <div style={{ fontSize: '1.5rem', fontWeight: 800, fontFamily: 'var(--font-mono)', color: latest.discrepancyCount === 0 ? 'var(--lime)' : 'var(--coral)', marginTop: '0.25rem' }}>
              {latest.discrepancyCount}
            </div>
          </div>
          <div className="surface">
            <div className="surface-subtitle">Global Debits / Credits</div>
            <div className="font-mono" style={{ fontSize: '0.9rem', marginTop: '0.45rem' }}>
              {latest.totalDebits} / {latest.totalCredits}
            </div>
          </div>
        </div>
      )}

      {/* Historical Runs */}
      <div className="surface" style={{ marginBottom: '1.5rem', padding: 0, overflow: 'hidden' }}>
        <div style={{ padding: '1.25rem 1.25rem 0.75rem' }}>
          <h2 className="surface-title">Run History</h2>
        </div>
        {runs.length === 0 ? (
          <div style={{ padding: '2rem', textAlign: 'center', color: 'var(--muted)' }}>
            <Scale size={28} style={{ margin: '0 auto 0.5rem', opacity: 0.35 }} />
            <p>No reconciliation runs executed yet.</p>
          </div>
        ) : (
          <div className="table-responsive">
            <table className="editorial-table">
              <thead>
                <tr>
                  <th>Run ID</th>
                  <th>Type</th>
                  <th>Status</th>
                  <th>Checks</th>
                  <th>Discrepancies</th>
                  <th>Started</th>
                </tr>
              </thead>
              <tbody>
                {runs.map((r) => (
                  <tr key={r.id}>
                    <td className="font-mono">#{r.id}</td>
                    <td><span className="status-pill">{r.reconciliationType}</span></td>
                    <td><span className={r.executionStatus === 'COMPLETED' ? 'status-pill settled' : 'status-pill'}>{r.executionStatus}</span></td>
                    <td className="font-mono">{r.totalRecordsChecked}</td>
                    <td className="font-mono" style={{ color: r.discrepancyCount === 0 ? 'var(--lime)' : 'var(--coral)' }}>{r.discrepancyCount}</td>
                    <td className="font-mono" style={{ fontSize: '0.8rem', color: 'var(--muted)' }}>{formatDateTime(r.startedAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Discrepancies */}
      <div className="surface" style={{ padding: 0, overflow: 'hidden' }}>
        <div style={{ padding: '1.25rem', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '0.75rem' }}>
          <h2 className="surface-title">Discrepancies</h2>
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            <select className="form-input" style={{ padding: '0.4rem 0.7rem', width: 'auto' }} value={severityFilter} onChange={(e) => setSeverityFilter(e.target.value)}>
              <option value="">All Severities</option>
              <option value="CRITICAL">CRITICAL</option>
              <option value="HIGH">HIGH</option>
              <option value="MEDIUM">MEDIUM</option>
              <option value="LOW">LOW</option>
            </select>
            <select className="form-input" style={{ padding: '0.4rem 0.7rem', width: 'auto' }} value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
              <option value="">All Statuses</option>
              <option value="OPEN">OPEN</option>
              <option value="INVESTIGATING">INVESTIGATING</option>
              <option value="RESOLVED">RESOLVED</option>
            </select>
          </div>
        </div>
        <div className="table-responsive">
          <table className="editorial-table">
            <thead>
              <tr>
                <th>ID</th>
                <th>Type</th>
                <th>Severity</th>
                <th>Resource</th>
                <th>Difference</th>
                <th>Status</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {discrepancies.length === 0 ? (
                <tr><td colSpan={7} style={{ textAlign: 'center', color: 'var(--muted)', padding: '2rem' }}>No discrepancies found.</td></tr>
              ) : discrepancies.map((d) => (
                <tr key={d.id}>
                  <td className="font-mono">#{d.id}</td>
                  <td className="font-mono" style={{ fontSize: '0.8rem' }}>{d.discrepancyType}</td>
                  <td><span className={d.severity === 'CRITICAL' || d.severity === 'HIGH' ? 'flow-badge flow-outgoing' : 'status-pill'}>{d.severity}</span></td>
                  <td className="font-mono">{d.resourceType} #{d.resourceId ?? 'SYS'}</td>
                  <td className="font-mono">{d.differenceAmount ?? '—'}</td>
                  <td><span className={d.resolutionStatus === 'RESOLVED' ? 'status-pill settled' : 'status-pill'}>{d.resolutionStatus}</span></td>
                  <td>
                    <button className="btn btn-secondary btn-sm" onClick={() => { setSelectedDisc(d); setResolutionStatus('RESOLVED'); setResolutionNote(d.resolutionNote || '') }}>
                      {isAdmin ? 'Manage' : 'View'}
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div style={{ padding: '0 1.25rem' }}>
          <Pagination currentPage={page} totalPages={totalPages} onPageChange={(p) => loadData(p)} isLoading={isLoading} />
        </div>
      </div>

      {selectedDisc && (
        <div className="modal-backdrop" onClick={() => setSelectedDisc(null)}>
          <div className="modal-card" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h3>Discrepancy #{selectedDisc.id}</h3>
              <button className="btn btn-ghost btn-sm" onClick={() => setSelectedDisc(null)}><X size={18} /></button>
            </div>
            <p style={{ fontSize: '0.88rem', color: 'var(--muted)', marginBottom: '1rem' }}>{selectedDisc.description}</p>
            <div className="font-mono" style={{ fontSize: '0.82rem', marginBottom: '1rem' }}>
              Expected: {selectedDisc.expectedAmount ?? '—'} | Actual: {selectedDisc.actualAmount ?? '—'} | Diff: {selectedDisc.differenceAmount ?? '—'}
            </div>
            {isAdmin && (
              <div>
                <div className="form-group">
                  <label className="form-label" htmlFor="disc-status">Status</label>
                  <select id="disc-status" className="form-input" value={resolutionStatus} onChange={(e) => setResolutionStatus(e.target.value)}>
                    <option value="INVESTIGATING">INVESTIGATING</option>
                    <option value="RESOLVED">RESOLVED</option>
                  </select>
                </div>
                <div className="form-group">
                  <label className="form-label" htmlFor="disc-note">Resolution Note</label>
                  <textarea id="disc-note" className="form-input" rows={3} value={resolutionNote} onChange={(e) => setResolutionNote(e.target.value)} />
                </div>
                <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
                  <button className="btn btn-secondary" onClick={() => setSelectedDisc(null)}>Cancel</button>
                  <button className="btn btn-lime" onClick={handleUpdateDiscrepancy}>Save Resolution</button>
                </div>
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  )
}
