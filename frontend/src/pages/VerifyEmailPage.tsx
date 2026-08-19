import { useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { authApi } from '@/api/endpoints'
import { ApiRequestError } from '@/api/client'
import { useAuth } from '@/hooks/useAuth'

type State = 'working' | 'done' | 'failed'

export function VerifyEmailPage() {
  const [params] = useSearchParams()
  const token = params.get('token')
  const { refreshUser, user } = useAuth()

  const [state, setState] = useState<State>('working')
  const [message, setMessage] = useState('')

  // React 18 StrictMode mounts effects twice in development. Without this
  // guard the token — which is single-use by design — gets spent by the first
  // call and the second reports "already used", showing a failure on a
  // verification that actually succeeded.
  const attempted = useRef(false)

  useEffect(() => {
    if (!token) {
      setState('failed')
      setMessage('That link is missing its verification token.')
      return
    }
    if (attempted.current) return
    attempted.current = true

    authApi
      .verifyEmail(token)
      .then(async (res) => {
        setState('done')
        setMessage(res.message)
        // Pull the updated user so the nag banner disappears immediately.
        await refreshUser().catch(() => {})
      })
      .catch((e) => {
        setState('failed')
        setMessage(
          e instanceof ApiRequestError ? e.message : 'We could not confirm that link.',
        )
      })
  }, [token, refreshUser])

  return (
    <div className="mx-auto max-w-md text-center">
      <div className="card">
        {state === 'working' && (
          <>
            <p className="text-4xl" aria-hidden>
              ⏳
            </p>
            <h1 className="mt-3 text-xl font-bold">Confirming your email…</h1>
          </>
        )}

        {state === 'done' && (
          <>
            <p className="text-4xl" aria-hidden>
              ✅
            </p>
            <h1 className="mt-3 text-xl font-bold">You&rsquo;re all set</h1>
            <p className="mt-2 text-sm text-slate-600">{message}</p>
            <Link to="/events" className="btn-primary mt-5 inline-flex">
              Find a game
            </Link>
          </>
        )}

        {state === 'failed' && (
          <>
            <p className="text-4xl" aria-hidden>
              ⚠️
            </p>
            <h1 className="mt-3 text-xl font-bold">That didn&rsquo;t work</h1>
            <p className="mt-2 text-sm text-slate-600">{message}</p>
            <p className="mt-3 text-xs text-slate-500">
              Links expire after 48 hours and can only be used once.
              {user
                ? ' You can request a fresh one from the banner on any page.'
                : ' Sign in and we&rsquo;ll offer you a new one.'}
            </p>
            <Link to={user ? '/events' : '/login'} className="btn-secondary mt-5 inline-flex">
              {user ? 'Back to games' : 'Sign in'}
            </Link>
          </>
        )}
      </div>
    </div>
  )
}
