import { useState } from 'react'
import { NavLink, Link, useNavigate } from 'react-router-dom'
import { useAuth } from '../context/useAuth'
import {
  Wallet,
  Send,
  History,
  BookOpen,
  ShieldAlert,
  Scale,
  FileSearch,
  Users,
  User,
  LogOut,
  Menu,
  X,
  ArrowUpRight,
} from 'lucide-react'

const ROLE_LINKS = {
  CUSTOMER: [
    { to: '/', label: 'Overview', icon: Wallet, end: true },
    { to: '/send', label: 'Send Money', icon: Send },
    { to: '/transactions', label: 'Transactions', icon: History },
    { to: '/ledger', label: 'Ledger', icon: BookOpen },
    { to: '/profile', label: 'Profile', icon: User },
  ],
  ADMIN: [
    { to: '/', label: 'Overview', icon: Wallet, end: true },
    { to: '/admin/users', label: 'Users', icon: Users },
    { to: '/transactions', label: 'Transactions', icon: History },
    { to: '/ledger', label: 'Ledger', icon: BookOpen },
    { to: '/fraud', label: 'Fraud', icon: ShieldAlert },
    { to: '/reconciliation', label: 'Reconcile', icon: Scale },
    { to: '/audit', label: 'Audit Logs', icon: FileSearch },
  ],
  COMPLIANCE_ANALYST: [
    { to: '/', label: 'Overview', icon: Wallet, end: true },
    { to: '/fraud', label: 'Fraud', icon: ShieldAlert },
    { to: '/transactions', label: 'Transactions', icon: History },
    { to: '/ledger', label: 'Ledger', icon: BookOpen },
    { to: '/reconciliation', label: 'Reports', icon: Scale },
    { to: '/audit', label: 'Audit Logs', icon: FileSearch },
  ],
  AUDITOR: [
    { to: '/', label: 'Overview', icon: Wallet, end: true },
    { to: '/transactions', label: 'Transactions', icon: History },
    { to: '/ledger', label: 'Ledger', icon: BookOpen },
    { to: '/fraud', label: 'Fraud Reports', icon: ShieldAlert },
    { to: '/reconciliation', label: 'Recon Reports', icon: Scale },
    { to: '/audit', label: 'Audit Logs', icon: FileSearch },
  ],
}

export function Navbar() {
  const { user, isAuthenticated, logout } = useAuth()
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false)
  const navigate = useNavigate()

  const role = user?.role || 'CUSTOMER'
  const links = ROLE_LINKS[role] || ROLE_LINKS.CUSTOMER

  function handleLogout() {
    logout()
    navigate('/login')
  }

  const closeMenu = () => setMobileMenuOpen(false)

  return (
    <header className="navbar">
      <div className="navbar-inner">
        <Link to="/" className="brand-container" onClick={closeMenu}>
          <div className="brand-mark" title="FlowPay digital banking ledger">
            <span style={{ position: 'relative', zIndex: 1 }}>
              <ArrowUpRight size={16} color="var(--navy)" strokeWidth={3} />
            </span>
          </div>
          <div className="brand-text">
            <div className="brand-title">
              pocket <span className="slash">//</span> peer
            </div>
            <div className="brand-subtitle">FLOWPAY LEDGER</div>
          </div>
        </Link>

        {isAuthenticated && (
          <button
            className="mobile-nav-toggle"
            onClick={() => setMobileMenuOpen(!mobileMenuOpen)}
            aria-label="Toggle Navigation"
          >
            {mobileMenuOpen ? <X size={22} /> : <Menu size={22} />}
          </button>
        )}

        {isAuthenticated ? (
          <nav className={`nav-links ${mobileMenuOpen ? 'mobile-open' : ''}`}>
            {links.map((item) => {
              const Icon = item.icon
              return (
                <NavLink
                  key={item.to}
                  to={item.to}
                  end={item.end}
                  className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}
                  onClick={closeMenu}
                >
                  <Icon size={15} />
                  <span>{item.label}</span>
                </NavLink>
              )
            })}

            <div className="nav-user-chip" style={{ marginLeft: '0.5rem' }}>
              <div className="user-avatar-mark">
                {user?.name ? user.name.charAt(0).toUpperCase() : 'P'}
              </div>
              <div className="user-meta-text">
                <span className="user-display-name">{user?.name || 'Account'}</span>
                <span className="user-id-indicator">{role}</span>
              </div>
              <button
                onClick={handleLogout}
                className="btn btn-ghost btn-sm"
                title="Sign out"
                style={{ padding: '0.25rem 0.4rem', color: 'var(--muted)' }}
              >
                <LogOut size={15} />
              </button>
            </div>
          </nav>
        ) : (
          <div className="nav-links">
            <Link to="/login" className="btn btn-ghost btn-sm">
              Sign In
            </Link>
            <Link to="/register" className="btn btn-primary btn-sm">
              Create Account
            </Link>
          </div>
        )}
      </div>
    </header>
  )
}
