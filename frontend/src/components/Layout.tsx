import { useState } from 'react'
import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from '@/hooks/useAuth'
import { VerificationBanner } from './VerificationBanner'

const NAV = [
  { to: '/events', label: 'Games' },
  { to: '/grounds', label: 'Grounds' },
  { to: '/sports', label: 'Sports' },
]

export function Layout() {
  const { user, isAdmin, signOut } = useAuth()
  const navigate = useNavigate()
  const [menuOpen, setMenuOpen] = useState(false)

  const handleSignOut = async () => {
    await signOut()
    setMenuOpen(false)
    navigate('/')
  }

  const linkClass = ({ isActive }: { isActive: boolean }) =>
    `rounded-lg px-3 py-2 text-sm font-medium transition-colors ${
      isActive ? 'bg-brand-50 text-brand-700' : 'text-slate-600 hover:bg-slate-100'
    }`

  return (
    <div className="flex min-h-screen flex-col">
      <header className="sticky top-0 z-[400] border-b border-slate-200 bg-white/95 backdrop-blur">
        <div className="mx-auto flex max-w-5xl items-center justify-between gap-2 px-4 py-3">
          <Link to="/" className="flex items-center gap-2 font-bold text-brand-700">
            <span aria-hidden className="text-xl">
              ⚽
            </span>
            <span>ScrimMate</span>
          </Link>

          {/* Desktop nav */}
          <nav className="hidden items-center gap-1 sm:flex">
            {NAV.map((item) => (
              <NavLink key={item.to} to={item.to} className={linkClass}>
                {item.label}
              </NavLink>
            ))}
            {user && (
              <NavLink to="/my-games" className={linkClass}>
                My games
              </NavLink>
            )}
            {user && (
              <NavLink to="/reliability" className={linkClass}>
                My record
              </NavLink>
            )}
            {isAdmin && (
              <NavLink to="/admin" className={linkClass}>
                Admin
              </NavLink>
            )}
            {user ? (
              <button onClick={handleSignOut} className="btn-secondary ml-1 !px-3 !py-1.5">
                Sign out
              </button>
            ) : (
              <Link to="/login" className="btn-primary ml-1 !px-3 !py-1.5">
                Sign in
              </Link>
            )}
          </nav>

          {/* Mobile toggle */}
          <button
            onClick={() => setMenuOpen((v) => !v)}
            aria-expanded={menuOpen}
            aria-label="Toggle navigation"
            className="rounded-lg border border-slate-300 px-3 py-1.5 text-sm sm:hidden"
          >
            {menuOpen ? 'Close' : 'Menu'}
          </button>
        </div>

        {menuOpen && (
          <nav className="border-t border-slate-200 bg-white px-4 py-2 sm:hidden">
            <div className="flex flex-col gap-1">
              {NAV.map((item) => (
                <NavLink
                  key={item.to}
                  to={item.to}
                  onClick={() => setMenuOpen(false)}
                  className={linkClass}
                >
                  {item.label}
                </NavLink>
              ))}
              {user && (
                <NavLink to="/my-games" onClick={() => setMenuOpen(false)} className={linkClass}>
                  My games
                </NavLink>
              )}
              {user && (
                <NavLink to="/reliability" onClick={() => setMenuOpen(false)} className={linkClass}>
                  My record
                </NavLink>
              )}
              {isAdmin && (
                <NavLink to="/admin" onClick={() => setMenuOpen(false)} className={linkClass}>
                  Admin
                </NavLink>
              )}
              {user ? (
                <button onClick={handleSignOut} className="btn-secondary mt-2">
                  Sign out
                </button>
              ) : (
                <Link to="/login" onClick={() => setMenuOpen(false)} className="btn-primary mt-2">
                  Sign in
                </Link>
              )}
            </div>
          </nav>
        )}
      </header>

      <main className="mx-auto w-full max-w-5xl flex-1 px-4 py-6">
        <VerificationBanner />
        <Outlet />
      </main>

      <footer className="border-t border-slate-200 bg-white">
        <div className="mx-auto max-w-5xl px-4 py-6 text-sm text-slate-500">
          <p className="font-medium text-slate-700">Play at your own risk.</p>
          <p className="mt-1 max-w-2xl">
            ScrimMate does not own, inspect or operate any venue, and does not vet other players.
            Assess a ground and your own fitness before playing.
          </p>
        </div>
      </footer>
    </div>
  )
}
