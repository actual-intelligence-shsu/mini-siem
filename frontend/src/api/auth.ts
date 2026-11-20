export type User = {
  userId: number
  username: string
  role: 'ADMIN' | 'ANALYST'
}

// CSRF headers for requests that change session state
export async function getCsrf() {
  const response = await fetch('/api/v1/session/csrf', { credentials: 'include' })
  if (!response.ok) throw new Error(`Could not get a session token (HTTP ${response.status}).`)
  const { headerName, token }: { headerName: string; token: string } = await response.json()
  return { [headerName]: token }
}

// Sign in with credentials
export async function get_user_login(username: string, password: string): Promise<User> {
  const csrf = await getCsrf()
  const response = await fetch('/api/v1/session/login', {
    method: 'POST',
    credentials: 'include',
    headers: { 'Content-Type': 'application/json', ...csrf },
    body: JSON.stringify({ username, password }),
  })

  if (response.status === 401) throw new Error('Check your username and password.')
  if (!response.ok) throw new Error(`Sign-in failed (HTTP ${response.status}).`)
  return response.json()
}

// End the current session
export async function get_user_logout() {
  const csrf = await getCsrf()
  const response = await fetch('/api/v1/session/logout', {
    method: 'POST',
    credentials: 'include',
    headers: csrf,
  })
  if (response.status !== 401 && !response.ok) {
    throw new Error(`Sign-out failed (HTTP ${response.status}).`)
  }
}

// Look up the current session
export async function get_user_info(signal?: AbortSignal): Promise<User | null> {
  const response = await fetch('/api/v1/session/me', { credentials: 'include', signal })
  if (response.status === 401) return null
  if (!response.ok) throw new Error(`Could not check your session (HTTP ${response.status}).`)
  return response.json()
}
