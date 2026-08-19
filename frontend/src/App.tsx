import { Navigate, Route, Routes } from 'react-router-dom'
import type { ReactNode } from 'react'
import { Layout } from '@/components/Layout'
import { HomePage } from '@/pages/HomePage'
import { LoginPage } from '@/pages/LoginPage'
import { RegisterPage } from '@/pages/RegisterPage'
import { SportsPage } from '@/pages/SportsPage'
import { EventsPage } from '@/pages/EventsPage'
import { EventDetailPage } from '@/pages/EventDetailPage'
import { CreateEventPage } from '@/pages/CreateEventPage'
import { GroundsPage } from '@/pages/GroundsPage'
import { SubmitGroundPage } from '@/pages/SubmitGroundPage'
import { MyGamesPage } from '@/pages/MyGamesPage'
import { AdminPage } from '@/pages/AdminPage'
import { VerifyEmailPage } from '@/pages/VerifyEmailPage'
import { ReliabilityPage } from '@/pages/ReliabilityPage'
import { useAuth } from '@/hooks/useAuth'

function RequireAuth({ children, adminOnly = false }: { children: ReactNode; adminOnly?: boolean }) {
  const { user, loading, isAdmin } = useAuth()

  if (loading) return <p className="text-slate-500">Loading…</p>
  if (!user) return <Navigate to="/login" replace />
  if (adminOnly && !isAdmin) return <Navigate to="/" replace />
  return <>{children}</>
}

export function App() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route index element={<HomePage />} />
        <Route path="login" element={<LoginPage />} />
        <Route path="register" element={<RegisterPage />} />
        <Route path="verify" element={<VerifyEmailPage />} />

        <Route path="events" element={<EventsPage />} />
        <Route
          path="events/new"
          element={
            <RequireAuth>
              <CreateEventPage />
            </RequireAuth>
          }
        />
        <Route path="events/:id" element={<EventDetailPage />} />

        <Route path="grounds" element={<GroundsPage />} />
        <Route
          path="grounds/new"
          element={
            <RequireAuth>
              <SubmitGroundPage />
            </RequireAuth>
          }
        />

        <Route path="sports" element={<SportsPage />} />

        <Route
          path="reliability"
          element={
            <RequireAuth>
              <ReliabilityPage />
            </RequireAuth>
          }
        />

        <Route
          path="my-games"
          element={
            <RequireAuth>
              <MyGamesPage />
            </RequireAuth>
          }
        />

        <Route
          path="admin"
          element={
            <RequireAuth adminOnly>
              <AdminPage />
            </RequireAuth>
          }
        />

        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  )
}
