import { createContext, useContext, useSyncExternalStore } from 'react'
import type { Session } from './session'

export const AuthContext = createContext<Session | null>(null)

export function useAuth() {
  const session = useContext(AuthContext)
  if (!session) throw new Error('Authentication provider is missing.')
  return { session, state: useSyncExternalStore(session.subscribe, session.getSnapshot) }
}
