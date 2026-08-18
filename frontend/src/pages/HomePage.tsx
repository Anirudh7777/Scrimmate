import { Link } from 'react-router-dom'
import { useAuth } from '@/hooks/useAuth'

export function HomePage() {
  const { user } = useAuth()

  return (
    <div className="mx-auto max-w-2xl py-8 text-center">
      <h1 className="text-3xl font-bold tracking-tight sm:text-4xl">
        Find your next game
      </h1>
      <p className="mx-auto mt-3 max-w-lg text-slate-600">
        Discover pickup games near you, scout new grounds, and play with people at your level —
        badminton, cricket, football, basketball, tennis and pickleball.
      </p>

      <div className="mt-6 flex flex-col justify-center gap-3 sm:flex-row">
        <Link to="/sports" className="btn-primary">
          Browse sports
        </Link>
        {!user && (
          <Link to="/register" className="btn-secondary">
            Create an account
          </Link>
        )}
      </div>

      <div className="mt-12 grid gap-4 text-left sm:grid-cols-3">
        {[
          {
            title: 'Games near you',
            body: 'Events are ranked by real distance from wherever you are right now.',
          },
          {
            title: 'Grounds you can trust',
            body: 'Every venue is submitted by a player and checked by a moderator before it appears.',
          },
          {
            title: 'The right format',
            body: '5-a-side or 11-a-side. Box cricket or T20. Filter for the game you actually want.',
          },
        ].map((f) => (
          <div key={f.title} className="card">
            <h2 className="font-semibold text-slate-900">{f.title}</h2>
            <p className="mt-1 text-sm text-slate-600">{f.body}</p>
          </div>
        ))}
      </div>
    </div>
  )
}
