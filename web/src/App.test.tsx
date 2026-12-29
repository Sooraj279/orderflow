// @vitest-environment jsdom
import { it, expect, vi } from 'vitest'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import App from './App'

it('places a priced order and renders the stale view during a pause', async () => {
  let paused = false
  const post = vi.fn()
  vi.stubGlobal('fetch', async (path: string, options: RequestInit) => {
    if (path.endsWith('/pause')) paused = true
    if (path.endsWith('/orders')) post(options)
    const result = path.endsWith('/menu')
      ? { 'Flat white': 420, Espresso: 280 }
      : path.endsWith('/stats')
        ? { orders: post.mock.calls.length, committed: post.mock.calls.length, waiting: 0 }
        : path.endsWith('/view')
          ? {
              stats: { position: '0-0', paused, processed: 0, visible: 0, duplicates: 0 },
              rows: [],
            }
          : { id: '123456789' }
    return new Response(JSON.stringify(result))
  })
  const component = render(<App />)
  await screen.findByText('In sync')
  fireEvent.click(screen.getByText(/Pause projector/))
  await screen.findByText(/Resume projector/)
  fireEvent.click(screen.getByRole('button', { name: 'Increase' }))
  fireEvent.click(screen.getByRole('button', { name: /Place order.*8.40/ }))
  await waitFor(() => expect(post).toHaveBeenCalledOnce())
  expect(JSON.parse(post.mock.calls[0][0].body)).toEqual({ product: 'Flat white', quantity: 2 })
  expect(post.mock.calls[0][0].headers['Idempotency-Key']).toBeTruthy()
  await screen.findByText(/12345678 accepted/)
  expect(screen.getByText('No projected orders yet')).toBeTruthy()
  component.unmount()
  vi.unstubAllGlobals()
})
