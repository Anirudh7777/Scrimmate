import { useState } from 'react'
import { useMutation } from '@tanstack/react-query'
import { authApi } from '@/api/endpoints'
import { ApiRequestError } from '@/api/client'
import { useAuth } from '@/hooks/useAuth'

/**
 * Nags an unverified user, without blocking them.
 *
 * They can browse everything; the wall only appears at the point of joining or
 * hosting. So this is a reminder, not a gate, and it says plainly what is and
 * isn't restricted rather than leaving someone to discover the limit by
 * bouncing off a Join button.
 */
export function VerificationBanner() {
  const { user, authConfig } = useAuth()
  const [message, setMessage] = useState<string | null>(null)

  const resend = useMutation({
    mutationFn: authApi.resendVerification,
    onSuccess: (res) => setMessage(res.message),
    onError: (e) =>
      setMessage(e instanceof ApiRequestError ? e.message : 'Could not send a new link'),
  })

  if (!user || user.emailVerified) {
    return null
  }

  return (
    <div
      role="status"
      className="mb-4 rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900"
    >
      <p className="font-semibold">Confirm your email to join games</p>
      <p className="mt-1">
        You can browse everything — but joining or hosting needs a confirmed address. We sent a
        link to <strong>{user.email}</strong>.
      </p>

      {authConfig?.devMailMode && (
        <p className="mt-2 rounded-lg bg-amber-100 px-3 py-2 text-xs">
          <strong>Running locally:</strong> no mail server is configured, so the link was printed
          in the API logs instead of being emailed. Look for the boxed{' '}
          <code className="rounded bg-amber-200 px-1">EMAIL (not sent)</code> block in the
          terminal running Docker.
        </p>
      )}

      <div className="mt-3 flex flex-wrap items-center gap-3">
        <button
          onClick={() => resend.mutate()}
          disabled={resend.isPending}
          className="rounded-lg border border-amber-300 bg-white px-3 py-1.5 text-xs font-medium hover:bg-amber-100"
        >
          {resend.isPending ? 'Sending…' : 'Send a new link'}
        </button>
        {message && <span className="text-xs">{message}</span>}
      </div>
    </div>
  )
}
