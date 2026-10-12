// Authentication stays in an HttpOnly session cookie; only the CSRF token reaches JS.
export async function adminRequest(path, options = {}) {
  const headers = new Headers(options.headers)
  if (options.method && options.method !== 'GET') {
    const tokenResponse = await fetch('/api/admin/csrf', {
      cache: 'no-store',
      signal: AbortSignal.timeout(30000),
    })
    if (!tokenResponse.ok) {
      const error = new Error('csrf')
      error.status = tokenResponse.status
      throw error
    }
    const csrf = await readJson(tokenResponse)
    if (!csrf.headerName || !csrf.token) throw new Error('invalidResponse')
    headers.set(csrf.headerName, csrf.token)
  }
  const response = await fetch(`/api/admin/${path}`, {
    ...options,
    headers,
    cache: 'no-store',
    signal: options.signal ?? AbortSignal.timeout(30000),
  })
  if (!response.ok) {
    const error = new Error('adminRequest')
    error.status = response.status
    if ([400, 409].includes(response.status))
      error.details = await response.json().catch(() => ({}))
    throw error
  }
  return response.status === 204 ? null : readJson(response)
}

async function readJson(response) {
  if (!response.headers.get('Content-Type')?.includes('application/json'))
    throw new Error('invalidResponse')
  try {
    return await response.json()
  } catch {
    throw new Error('invalidResponse')
  }
}

export function adminErrorKey(error) {
  if (error.status === 401) return 'admin.expired'
  if (error.status === 403) return 'admin.forbidden'
  if (error.status === 400) return 'admin.validation'
  if (error.status === 429) return 'admin.tooMany'
  if (error.message === 'invalidResponse' || (error.message === 'csrf' && error.status === 404))
    return 'admin.apiUnavailable'
  if (error.status === 404) return 'admin.notFound'
  if (!error.status || [502, 503, 504].includes(error.status)) return 'admin.unavailable'
  return 'admin.error'
}

export async function adminSession() {
  try {
    return await adminRequest('session')
  } catch (error) {
    if (error.status === 401) return null
    throw error
  }
}
