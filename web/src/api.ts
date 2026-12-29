export type WriteStats = { committed: number; orders: number; waiting: number }
export type Order = {
  id: string
  product: string
  quantity: number
  status: string
  cents: number
  version: number
}
export type View = {
  stats: {
    processed: number
    duplicates: number
    paused: boolean
    visible: number
    position: string
  }
  rows: { order: Order; ageMs: number }[]
}

export async function api<T>(path: string, payload?: unknown, key?: string): Promise<T> {
  const headers: Record<string, string> = { 'X-OrderFlow-Lab': '1' }
  if (key) headers['Idempotency-Key'] = key
  if (payload) headers['Content-Type'] = 'application/json'
  const response = await fetch('/api/' + path, {
    method: payload ? 'POST' : 'GET',
    body: JSON.stringify(payload),
    headers,
    cache: 'no-store',
    signal: AbortSignal.timeout(4500),
  })
  if (!response.ok)
    throw new Error('Request failed (' + response.status + '). Refresh the view and retry.')
  const raw = await response.text()
  return (raw ? JSON.parse(raw) : undefined) as T
}
