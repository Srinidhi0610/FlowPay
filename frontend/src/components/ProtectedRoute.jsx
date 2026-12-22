import { Navigate, useLocation } from 'react-router-dom'
import { useAuth } from '../context/useAuth'
import { Loader2, ShieldAlert } from 'lucide-react'

export function ProtectedRoute({ children, allowedRoles }) {
  const { isAuthenticated, isLoading, user } = useAuth()
  const location = useLocation()

  if (isLoading) {
    return (
      <div
        style={{
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
          minHeight: '70vh',
          gap: '1rem',
          color: 'var(--muted)',
        }}
      >
        <Loader2 size={36} className="spin" color="var(--lime)" />
        <p style={{ fontSize: '0.95rem' }}>Authenticating secure session...</p>
      </div>
    )
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" state={{ from: location }} replace />
  }

  const role = user?.role || 'CUSTOMER'
  if (allowedRoles && !allowedRoles.includes(role)) {
    return (
      <div className="surface" style={{ maxWidth: '520px', margin: '3rem auto', textAlign: 'center', padding: '2.5rem' }}>
        <ShieldAlert size={36} color="var(--coral)" style={{ margin: '0 auto 1rem' }} />
        <h2 style={{ marginBottom: '0.5rem' }}>Access Denied</h2>
        <p style={{ color: 'var(--muted)', fontSize: '0.9rem' }}>
          Your role ({role}) does not have permission to view this page.
        </p>
      </div>
    )
  }

  return children
}
