import { useState, useId, useRef, useEffect, type FormEvent } from 'react'
import { Link, Navigate } from 'react-router'
import { ApiError } from '../../shared/api/client'
import { useAuth } from './auth-context'
import { ModuleIcon } from '../../shared/ui/ModuleIcon'

function message(error: unknown, action: 'login' | 'password' | 'logout') {
  if (error instanceof ApiError) {
    if (error.status === 429) return 'Too many attempts. Wait and try again.'
    if (error.status === 403) return 'The browser security check failed. Reload and try again.'
    if (error.status === 401 && action === 'login') return 'Sign-in failed. Check your username and password.'
    if (error.status === 401 && action === 'password') return 'The current password or session could not be verified.'
  }
  return action === 'logout' ? 'Server sign-out could not be confirmed.' : 'The request could not be completed.'
}

export function SignIn() {
  useEffect(()=>{document.title='Sign in | StockFlow WMS'},[])
  const { session, state } = useAuth()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [passwordVisible, setPasswordVisible] = useState(false)
  const passwordRef = useRef<HTMLInputElement>(null)
  const passwordId = useId()
  if (state.status === 'authenticated') return <Navigate to="/workspace" replace />
  if (state.status === 'checking') return <p role="status">Checking your session…</p>

  async function signIn(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const data = new FormData(form)
    setBusy(true)
    setError('')
    try {
      await session.login(String(data.get('username')), String(data.get('password')))
    } catch (failure) {
      setError(message(failure, 'login'))
    } finally {
      const password = form.elements.namedItem('password')
      if (password instanceof HTMLInputElement) password.value = ''
      setBusy(false)
    }
  }

  async function retryLogout() {
    setBusy(true)
    setError('')
    try {
      await session.logout()
    } catch (failure) {
      setError(message(failure, 'logout'))
    } finally {
      setBusy(false)
    }
  }

  return <>
    <h1>Sign in to StockFlow</h1>
    {state.status === 'expired' && <p role="status">Your session ended. Sign in to continue.</p>}
    {state.status === 'unsupported' && <p role="alert">
      Sign-in requires HTTPS, Web Locks and access to this site’s local storage.
    </p>}
    {state.status === 'logout-unconfirmed' && <div role="status" className="notice">
      Your last session change could not be confirmed. Sign out again or start a new session.
      <button type="button" className="secondary" disabled={busy} onClick={() => void retryLogout()}>Retry sign-out</button>
    </div>}
    <form onSubmit={signIn}>
      <label>Username<input name="username" autoComplete="username" maxLength={80} required /></label>
      <div className="login-password-field">
        <label htmlFor={passwordId}>Password</label>
        <div className="login-password-control">
          <input ref={passwordRef} id={passwordId} name="password" type={passwordVisible ? 'text' : 'password'} autoComplete="current-password" maxLength={256} required />
          <button type="button" className="login-password-toggle" aria-label={passwordVisible ? 'Hide password' : 'Show password'} aria-controls={passwordId}
            onMouseDown={event => event.preventDefault()}
            onClick={() => { setPasswordVisible(visible => !visible); passwordRef.current?.focus({ preventScroll: true }) }}>
            <ModuleIcon name={passwordVisible ? 'eye-off' : 'eye'} />
          </button>
        </div>
      </div>
      {error && <p className="notice" role="alert">{error}</p>}
      <button disabled={busy || state.status === 'unsupported'}>{busy ? 'Working…' : 'Sign in'}</button>
    </form>
  </>
}

export function Account() {
  useEffect(()=>{document.title='Account security | StockFlow WMS'},[])
  const { session, state } = useAuth()
  const [confirmAll, setConfirmAll] = useState(false)
  if (state.status !== 'authenticated') return null
  return <>
    <h1>Account security</h1>
    <dl>
      <dt>Signed in as</dt><dd>{state.user.username}</dd>
      <dt>Roles</dt><dd>{state.user.roles.join(', ') || 'None assigned'}</dd>
      <dt>Warehouse access</dt>
      <dd>{state.user.warehouseScope.globalAccess ? 'All authorized warehouses' :
        `${state.user.warehouseScope.warehouseIds.length} assigned`}</dd>
    </dl>
    <div className="actions">
      <Link to="/account/change-password">Change password</Link>
      <button onClick={() => { void session.logout().catch(() => undefined) }}>Sign out</button>
      {!confirmAll && <button className="secondary" onClick={() => setConfirmAll(true)}>Sign out all sessions</button>}
    </div>
    {confirmAll && <div className="notice">
      <p>Sign out of StockFlow on every device?</p>
      <div className="actions">
        <button onClick={() => { void session.logout(true).catch(() => undefined) }}>Confirm sign-out</button>
        <button className="secondary" onClick={() => setConfirmAll(false)}>Cancel</button>
      </div>
    </div>}
  </>
}

export function ChangePassword() {
  useEffect(()=>{document.title='Change password | StockFlow WMS'},[])
  const { session } = useAuth()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const errorId=useId();const errorRef=useRef<HTMLParagraphElement>(null)
  function showError(value:string){setError(value);requestAnimationFrame(()=>errorRef.current?.focus())}
  async function change(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const data = new FormData(form)
    const next = String(data.get('newPassword'))
    if (!next.trim() || new TextEncoder().encode(next).length > 72 || next !== data.get('confirmPassword')) {
      showError('Enter matching new passwords no longer than 72 UTF-8 bytes.')
      return
    }
    setBusy(true)
    setError('')
    try {
      await session.changePassword(String(data.get('currentPassword')), next)
    } catch (failure) {
      showError(message(failure, 'password'))
    } finally {
      form.reset()
      setBusy(false)
    }
  }

  return <>
    <h1>Change password</h1>
    <p>A password change signs you out on all devices.</p>
    <form onSubmit={change} aria-busy={busy}>
      <label>Current password<input name="currentPassword" type="password" aria-describedby={error?errorId:undefined} autoComplete="current-password" maxLength={256} required /></label>
      <label>New password<input name="newPassword" type="password" aria-describedby={error?errorId:undefined} autoComplete="new-password" minLength={12} maxLength={72} required /></label>
      <label>Confirm new password<input name="confirmPassword" type="password" aria-describedby={error?errorId:undefined} autoComplete="new-password" required /></label>
      {error && <p ref={errorRef} id={errorId} tabIndex={-1} className="notice" role="alert">{error}</p>}
      <button disabled={busy}>{busy ? 'Changing password…' : 'Change password'}</button>
      <Link to="/account">Back to account</Link>
    </form>
  </>
}
