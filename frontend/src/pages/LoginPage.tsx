import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { ApiRequestError } from '@/api/client'
import { useAuth } from '@/hooks/useAuth'
import { GoogleSignInButton } from '@/components/GoogleSignInButton'

const schema = z.object({
  email: z.string().email('Enter a valid email address'),
  password: z.string().min(1, 'Enter your password'),
})

type FormValues = z.infer<typeof schema>

/**
 * Demo credentials are shown directly on the login page, not just in the
 * README. A sign-up wall loses most people who arrive from a portfolio link,
 * and the admin account is the only way to see the moderation queue.
 */
const DEMO_ACCOUNTS = [
  { label: 'Demo player', email: 'demo@scrimmate.app', password: 'demo1234' },
  { label: 'Demo admin', email: 'admin@scrimmate.app', password: 'admin1234' },
]

export function LoginPage() {
  const navigate = useNavigate()
  const { signIn , signInWithGoogle, authConfig } = useAuth()
  const [serverError, setServerError] = useState<string | null>(null)

  const {
    register,
    handleSubmit,
    setValue,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema) })

  const onSubmit = async (values: FormValues) => {
    setServerError(null)
    try {
      await signIn(values.email, values.password)
      navigate('/events')
    } catch (err) {
      setServerError(
        err instanceof ApiRequestError ? err.message : 'Something went wrong. Please try again.',
      )
    }
  }

  const onGoogle = async (idToken: string) => {
    setServerError(null)
    try {
      // The waiver version is passed for the case where this Google identity
      // has no account yet. Signing in with Google is not, by itself, consent
      // to a liability waiver — the server still refuses without it.
      await signInWithGoogle(idToken, authConfig?.currentWaiverVersion)
      navigate('/events')
    } catch (err) {
      setServerError(
        err instanceof ApiRequestError ? err.message : 'Google sign-in failed. Try again.',
      )
    }
  }

  const fillDemo = (email: string, password: string) => {
    setValue('email', email, { shouldValidate: true })
    setValue('password', password, { shouldValidate: true })
  }

  return (
    <div className="mx-auto max-w-md">
      <h1 className="text-2xl font-bold">Sign in</h1>

      {/* Rendered only when the server actually has a client ID configured,
          so a deployment without Google never shows a button that can't work. */}
      {authConfig?.googleEnabled && authConfig.googleClientId && (
        <div className="mt-6 space-y-4">
          <GoogleSignInButton
            clientId={authConfig.googleClientId}
            onCredential={onGoogle}
            text="continue_with"
          />
          <div className="flex items-center gap-3">
            <span className="h-px flex-1 bg-slate-200" />
            <span className="text-xs uppercase tracking-wide text-slate-400">or</span>
            <span className="h-px flex-1 bg-slate-200" />
          </div>
        </div>
      )}

      <form onSubmit={handleSubmit(onSubmit)} className="mt-6 space-y-4" noValidate>
        <div>
          <label htmlFor="email" className="label">
            Email
          </label>
          <input
            id="email"
            type="email"
            inputMode="email"
            className="input"
            autoComplete="email"
            {...register('email')}
          />
          {errors.email && <p className="field-error">{errors.email.message}</p>}
        </div>

        <div>
          <label htmlFor="password" className="label">
            Password
          </label>
          <input
            id="password"
            type="password"
            className="input"
            autoComplete="current-password"
            {...register('password')}
          />
          {errors.password && <p className="field-error">{errors.password.message}</p>}
        </div>

        {serverError && (
          <div role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-700">
            {serverError}
          </div>
        )}

        <button type="submit" className="btn-primary w-full" disabled={isSubmitting}>
          {isSubmitting ? 'Signing in…' : 'Sign in'}
        </button>
      </form>

      <div className="mt-6 rounded-xl border border-slate-200 bg-slate-50 p-4">
        <p className="text-sm font-semibold text-slate-700">Just looking around?</p>
        <p className="mt-1 text-xs text-slate-500">
          Use a demo account — the admin one shows the moderation queue.
        </p>
        <div className="mt-3 flex flex-col gap-2 sm:flex-row">
          {DEMO_ACCOUNTS.map((acct) => (
            <button
              key={acct.email}
              type="button"
              onClick={() => fillDemo(acct.email, acct.password)}
              className="btn-secondary flex-1 !py-2 text-xs"
            >
              {acct.label}
            </button>
          ))}
        </div>
      </div>

      <p className="mt-4 text-center text-sm text-slate-600">
        New here?{' '}
        <Link to="/register" className="font-semibold text-brand-700 underline">
          Create an account
        </Link>
      </p>
    </div>
  )
}
