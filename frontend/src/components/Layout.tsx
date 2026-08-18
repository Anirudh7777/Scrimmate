import { Link, NavLink, Outlet, useNavigate } from 'react-router-dom'
import { useAuth } from '@/hooks/useAuth'

export function Layout() {
  const { user, isAdmin, signOut } = useAuth()
  const navigate = useNavigate()

  const handleSignOut = async () => {
    await signOut()
    navigate('/')
  }

  const navLinkClass = ({ isActive }: { isActive: boolean }) =>
    `rounded-lg px-3 py-2 text-sm font-medium transition-colors ${
      isActive ? 'bg-brand-50 text-brand-700' : 'text-slate-600 hover:bg-slate-100'
    }`

  return (
    <div className="flex min-h-screen flex-col">
      <header className="sticky top-0 z-10 border-b border-slate-200 bg-white/90 backdrop-blur">
        <div className="mx-auto flex max-w-5xl items-center justify-between gap-2 px-4 py-3">
          <Link to="/" className="flex items-center gap-2 font-bold text-brand-700">
            <span aria-hidden className="text-xl">
              ⚽
            </span>
            <span>ScrimMate</span>
          </Link>

          <nav className="flex items-center gap-1">
            <NavLink to="/sports" className={navLinkClass}>
              Sports
            </NavLink>
            {isAdmin && (
              <NavLink to="/admin" className={navLinkClass}>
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
        </div>
      </header>

      <main className="mx-auto w-full max-w-5xl flex-1 px-4 py-6">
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
