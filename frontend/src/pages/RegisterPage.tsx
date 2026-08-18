import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { z } from 'zod'
import { waiverApi } from '@/api/endpoints'
import { ApiRequestError } from '@/api/client'
import { useAuth } from '@/hooks/useAuth'

const schema = z.object({
  displayName: z.string().min(2, 'Please enter your name').max(100),
  email: z.string().email('Enter a valid email address'),
  password: z.string().min(8, 'Use at least 8 characters'),
  homeCity: z.string().max(120).optional(),
  // Both boxes are unchecked by default and must be ticked explicitly.
  // A pre-ticked consent box is not consent.
  acceptedWaiver: z.literal(true, {
    errorMap: () => ({ message: 'You must accept the liability waiver to continue' }),
  }),
  confirmedAdult: z.literal(true, {
    errorMap: () => ({ message: 'You must confirm you are 18 or older' }),
  }),
})

type FormValues = z.infer<typeof schema>

export function RegisterPage() {
  const navigate = useNavigate()
  const { signUp } = useAuth()
  const [serverError, setServerError] = useState<string | null>(null)
  const [showWaiver, setShowWaiver] = useState(false)

  const { data: waiver, isLoading: waiverLoading } = useQuery({
    queryKey: ['waiver', 'current'],
    queryFn: waiverApi.current,
  })

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema) })

  const onSubmit = async (values: FormValues) => {
    setServerError(null)
    if (!waiver) {
      setServerError('Could not load the waiver. Please refresh and try again.')
      return
    }
    try {
      await signUp({
        email: values.email,
        password: values.password,
        displayName: values.displayName,
        homeCity: values.homeCity || undefined,
        acceptedWaiverVersion: waiver.version,
        confirmedAdult: true,
      })
      navigate('/sports')
    } catch (err) {
      setServerError(
        err instanceof ApiRequestError ? err.message : 'Something went wrong. Please try again.',
      )
    }
  }

  return (
    <div className="mx-auto max-w-md">
      <h1 className="text-2xl font-bold">Create your account</h1>
      <p className="mt-1 text-sm text-slate-600">Find people to play with near you.</p>

      <form onSubmit={handleSubmit(onSubmit)} className="mt-6 space-y-4" noValidate>
        <div>
          <label htmlFor="displayName" className="label">
            Name
          </label>
          <input id="displayName" className="input" autoComplete="name" {...register('displayName')} />
          {errors.displayName && <p className="field-error">{errors.displayName.message}</p>}
        </div>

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
            autoComplete="new-password"
            {...register('password')}
          />
          {errors.password && <p className="field-error">{errors.password.message}</p>}
        </div>

        <div>
          <label htmlFor="homeCity" className="label">
            City <span className="font-normal text-slate-400">(optional)</span>
          </label>
          <input id="homeCity" className="input" autoComplete="address-level2" {...register('homeCity')} />
          <p className="mt-1 text-xs text-slate-500">
            Used only to show nearby games. We never store a history of where you&rsquo;ve been.
          </p>
        </div>

        {/* --- Waiver --------------------------------------------------- */}
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-4">
          <h2 className="text-sm font-semibold text-amber-900">Before you play</h2>

          <label className="mt-3 flex cursor-pointer items-start gap-3">
            <input
              type="checkbox"
              className="mt-0.5 h-5 w-5 shrink-0 rounded border-slate-400 text-brand-600"
              {...register('acceptedWaiver')}
            />
            <span className="text-sm text-slate-800">
              I have read and accept the{' '}
              <button
                type="button"
                onClick={() => setShowWaiver((v) => !v)}
                className="font-semibold text-brand-700 underline"
              >
                liability waiver
              </button>
              {waiver && <span className="text-slate-500"> (v{waiver.version})</span>}. I understand
              ScrimMate does not inspect venues or vet players, and that I play entirely at my own
              risk.
            </span>
          </label>
          {errors.acceptedWaiver && <p className="field-error">{errors.acceptedWaiver.message}</p>}

          <label className="mt-3 flex cursor-pointer items-start gap-3">
            <input
              type="checkbox"
              className="mt-0.5 h-5 w-5 shrink-0 rounded border-slate-400 text-brand-600"
              {...register('confirmedAdult')}
            />
            <span className="text-sm text-slate-800">I confirm I am 18 years or older.</span>
          </label>
          {errors.confirmedAdult && <p className="field-error">{errors.confirmedAdult.message}</p>}

          {showWaiver && (
            <div className="mt-4 max-h-64 overflow-y-auto rounded-lg border border-amber-200 bg-white p-3 text-xs leading-relaxed text-slate-700">
              {waiverLoading ? (
                <p>Loading waiver…</p>
              ) : (
                <pre className="whitespace-pre-wrap font-sans">{waiver?.bodyMarkdown}</pre>
              )}
            </div>
          )}
        </div>

        {serverError && (
          <div role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-700">
            {serverError}
          </div>
        )}

        <button type="submit" className="btn-primary w-full" disabled={isSubmitting}>
          {isSubmitting ? 'Creating account…' : 'Create account'}
        </button>
      </form>

      <p className="mt-4 text-center text-sm text-slate-600">
        Already have an account?{' '}
        <Link to="/login" className="font-semibold text-brand-700 underline">
          Sign in
        </Link>
      </p>
    </div>
  )
}
