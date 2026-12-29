import { useEffect, useRef, useState } from 'react'
import { api, type View, type WriteStats } from './api'

function Cup({ product }: { product: string }) {
  const cold = ['Matcha', 'Cold brew'].includes(product)
  const color: Record<string, string> = {
    'Flat white': '#e8ae73',
    Espresso: '#874724',
    Matcha: '#87ae56',
    'Cold brew': '#c47a42',
  }
  return (
    <svg
      aria-hidden="true"
      width="48"
      height="48"
      viewBox="0 0 64 64"
      fill="none"
      stroke="#203736"
      strokeWidth="2"
      strokeLinejoin="round"
    >
      <ellipse cx="32" cy="54" rx="23" ry="4" fill="#152822" opacity=".10" stroke="none" />
      {cold ? (
        <>
          <path d="M37 24l4-16h10" strokeWidth="4" />
          <path d="M15 17h34l-5 36H20z" fill="#fffdf7" />
          <path d="M18 25h28l-4 26H22z" fill={color[product]} stroke="none" />
          <path d="M13 16h38v5H13z" fill="#fff" />
          <path d="M24 28l4 15m5-13 3 6" stroke="white" opacity=".55" strokeWidth="4" />
        </>
      ) : (
        <>
          <path d="M22 18c-6-5 6-7 0-12m10 12c-6-5 6-7 0-12" strokeLinecap="round" opacity=".6" />
          <path d="M45 28q23-6 7 11l-9 2" strokeWidth="4" />
          <path d="M11 26h36v8q0 17-18 17T11 34z" fill="#fffdf7" />
          <ellipse cx="29" cy="26" rx="18" ry="5" fill={color[product]} />
          <ellipse cx="29" cy="26" rx="8" ry="2" stroke="#fff4e0" opacity=".8" />
          <path d="M9 51h42" strokeLinecap="round" />
        </>
      )}
    </svg>
  )
}

const euro = (cents: number) => '€' + (cents / 100).toFixed(2)
const drinks = ['Flat white', 'Espresso', 'Matcha', 'Cold brew']

export default function App() {
  const [menu, setMenu] = useState<Record<string, number>>({})
  const [product, select] = useState(drinks[0])
  const [qty, quantity] = useState(1)
  const [view, setView] = useState<View>()
  const [writes, setWrites] = useState<WriteStats>()
  const [message, say] = useState(
    'Pause the projector, place two orders, then resume to watch the view catch up.',
  )
  const [busy, lock] = useState(false)
  const [failed, setFailed] = useState(false)
  const key = useRef<string | null>(null)
  const [refresh, update] = useState(0)

  useEffect(() => {
    let active = true
    let timer: number
    async function poll() {
      const [a, b, c] = await Promise.allSettled([
        api<WriteStats>('commands/stats'),
        api<View>('view'),
        api<Record<string, number>>('commands/menu'),
      ])
      if (!active) return
      setWrites(a.status === 'fulfilled' ? a.value : undefined)
      setView(b.status === 'fulfilled' ? b.value : undefined)
      if (c.status === 'fulfilled') setMenu(c.value)
      timer = window.setTimeout(poll, 900)
    }
    poll()
    return () => {
      active = false
      clearTimeout(timer)
    }
  }, [refresh])

  async function act(task: () => Promise<string>) {
    lock(true)
    try {
      say(await task())
      setFailed(false)
    } catch (e) {
      say(e instanceof Error ? e.message : 'Request failed')
      setFailed(true)
    } finally {
      lock(false)
      update((v) => v + 1)
    }
  }

  function place() {
    act(async () => {
      key.current ??= crypto.randomUUID()
      const order = await api<{ id: string }>(
        'commands/orders',
        { product, quantity: qty },
        key.current,
      )
      key.current = null
      return (
        'Order ' +
        order.id.slice(0, 8) +
        ' accepted. ' +
        (paused ? 'Resume to update the read model.' : 'Watch the read model below.')
      )
    })
  }
  function lab(action: string, info: string) {
    act(async () => {
      await api('lab/' + action, {})
      return info
    })
  }
  function cancel(id: string) {
    act(async () => {
      await api('commands/orders/' + id + '/cancel', {})
      return 'Cancellation accepted for ' + id.slice(0, 8) + '.'
    })
  }
  const stats = view?.stats
  const paused = stats?.paused
  const gap = writes && stats ? Math.max(0, writes.committed - stats.processed) : undefined
  const health =
    !writes || !stats ? 'Connecting' : paused ? 'Paused' : gap ? 'Catching up' : 'In sync'
  const total = menu[product] * qty
  return (
    <main>
      <header>
        <div className="brand">
          <i aria-hidden="true">≋</i>OrderFlow
        </div>
        <span className="tag">CQRS &nbsp; / &nbsp; REDIS STREAMS</span>
        <span className={'health ' + (health === 'In sync' ? 'ok' : '')}>{health}</span>
      </header>
      <div className="heading">
        <div>
          <small>01 &nbsp; / &nbsp; STREAM LAB</small>
          <h1>Order pipeline</h1>
        </div>
        <button
          className="primary"
          disabled={busy || !stats}
          onClick={() =>
            paused
              ? lab('resume', 'Projector resumed. Watch the event gap close.')
              : lab('pause', 'Projector paused. New commands still reach the write database.')
          }
        >
          {paused ? '▶  Resume projector' : 'Ⅱ  Pause projector'}
        </button>
      </div>
      <section className="pipeline" aria-label="Pipeline metrics">
        {[
          ['Committed', writes?.committed, 'Write DB · events'],
          ['In outbox', writes?.waiting, 'Awaiting Redis'],
          ['Event gap', gap, 'Committed − processed'],
          ['Processed', stats?.processed, 'Read DB · unique events'],
        ].map(([label, count, sub], i) => (
          <div key={label} className={i === 2 && gap ? 'lag' : ''}>
            {label}
            <strong>{count ?? '—'}</strong>
            <span>{sub}</span>
          </div>
        ))}
      </section>
      <aside role="status" className={failed ? 'error' : ''}>
        {!writes || !view
          ? 'Waiting for ' +
            (!writes ? 'command' : 'query') +
            ' service. Unavailable readings are shown as dashes.'
          : message}
      </aside>
      <div className="columns">
        <section className="card">
          <small>02 &nbsp; / &nbsp; COMMAND</small>
          <h2>New order</h2>
          <div className="drinks">
            {drinks.map((p) => (
              <button
                key={p}
                aria-pressed={p === product}
                onClick={() => {
                  select(p)
                  key.current = null
                }}
                disabled={busy}
              >
                <Cup product={p} />
                {p}
                <span>{menu[p] ? euro(menu[p]) : '—'}</span>
              </button>
            ))}
          </div>
          <div className="line">
            <b>Quantity</b>
            <div className="step">
              <button
                aria-label="Decrease"
                disabled={busy || qty === 1}
                onClick={() => {
                  quantity(qty - 1)
                  key.current = null
                }}
              >
                −
              </button>
              {qty}
              <button
                aria-label="Increase"
                disabled={busy || qty === 20}
                onClick={() => {
                  quantity(qty + 1)
                  key.current = null
                }}
              >
                +
              </button>
            </div>
          </div>
          <button className="primary place" disabled={busy || !writes || !total} onClick={place}>
            Place order <span>{total ? euro(total) : '—'} →</span>
          </button>
        </section>
        <section className="card read">
          <small>03 &nbsp; / &nbsp; QUERY</small>
          <div className="line">
            <h2>Read model</h2>
            <b>{stats?.visible ?? '—'} orders</b>
          </div>
          <div className="table">
            <table>
              <thead>
                <tr>
                  <th>Order</th>
                  <th>Total</th>
                  <th>State</th>
                  <th title="Time between command and projection">Age at apply</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {view?.rows.map(({ order: o, ageMs }) => (
                  <tr key={o.id}>
                    <td>
                      <b>
                        {o.quantity} × {o.product}
                      </b>
                      <code>
                        {o.id.slice(0, 8)} · v{o.version}
                      </code>
                    </td>
                    <td>{euro(o.cents)}</td>
                    <td>
                      <span className={o.status === 'PLACED' ? 'placed' : 'cancelled'}>
                        {o.status === 'PLACED' ? 'Placed' : 'Cancelled'}
                      </span>
                    </td>
                    <td>{ageMs} ms</td>
                    <td>
                      {o.status === 'PLACED' && (
                        <button disabled={busy || !writes} onClick={() => cancel(o.id)}>
                          Cancel
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            {!view?.rows.length && (
              <div className="empty">
                <Cup product="Espresso" />
                <b>{view ? 'No projected orders yet' : 'Waiting for the read service'}</b>
                {view &&
                  (paused
                    ? 'Resume to process queued events.'
                    : 'Place a drink order to see its journey.')}
              </div>
            )}
          </div>
          <div className="meta">
            <span>Latest 50 · Cursor {stats?.position ?? '—'}</span>
            <b>Duplicates skipped &nbsp; {stats?.duplicates ?? '—'}</b>
          </div>
        </section>
      </div>
      <footer>
        <b>Recovery experiments</b>
        <button
          disabled={busy || !stats?.visible}
          onClick={() =>
            lab(
              'duplicate',
              'A copy of the latest event was sent. Check the duplicate counter after processing.',
            )
          }
        >
          Send duplicate
        </button>
        <button
          disabled={busy || !stats?.processed}
          onClick={() => {
            if (
              confirm(
                'Clear the read model and pause? Resume to rebuild from Redis. The write database stays intact.',
              )
            )
              lab(
                'rebuild',
                'Read model cleared. Resume to replay the retained stream from the beginning.',
              )
          }}
        >
          Rebuild view
        </button>
      </footer>
    </main>
  )
}
