import { useEffect, useState, type FormEvent } from 'react'

import {
  createOrder,
  getOrder,
  isTerminal,
  OrderProblem,
  type OrderItem,
  type OrderResponseBody,
} from './api/orders'
import { OrderStatus } from './status/OrderStatus'
import './styles.css'

interface Line {
  sku: string
  quantity: string
  unitPrice: string
}

const EMPTY_LINE: Line = { sku: '', quantity: '1', unitPrice: '' }

const POLL_MS = 2000

export function App() {
  const [customerId, setCustomerId] = useState('')
  const [currency, setCurrency] = useState('USD')
  const [lines, setLines] = useState<Line[]>([{ ...EMPTY_LINE }])
  const [problem, setProblem] = useState('')
  const [accepted, setAccepted] = useState(false)
  const [order, setOrder] = useState<OrderResponseBody | null>(null)

  useEffect(() => {
    if (!order || isTerminal(order.status)) {
      return
    }
    let stop = false
    let timer = 0
    const orderId = order.orderId

    const run = async () => {
      try {
        const next = await getOrder(orderId)
        if (stop) {
          return
        }
        setOrder(next)
        if (!isTerminal(next.status)) {
          timer = window.setTimeout(() => {
            void run()
          }, POLL_MS)
        }
      } catch (error) {
        if (stop) {
          return
        }
        if (error instanceof OrderProblem) {
          setProblem(error.detail)
          if (error.status === 404) {
            return
          }
        }
        timer = window.setTimeout(() => {
          void run()
        }, POLL_MS)
      }
    }

    void run()
    return () => {
      stop = true
      window.clearTimeout(timer)
    }
  }, [order?.orderId, order?.status])

  function updateLine(index: number, patch: Partial<Line>) {
    setLines((current) => current.map((line, i) => (i === index ? { ...line, ...patch } : line)))
  }

  async function onSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setProblem('')
    const items: OrderItem[] = lines.map((line) => ({
      sku: line.sku.trim(),
      quantity: Number(line.quantity),
      unitPrice: line.unitPrice.trim(),
    }))
    try {
      const created = await createOrder({
        customerId: customerId.trim(),
        currency: currency.trim().toUpperCase(),
        items,
      })
      setAccepted(true)
      setOrder(created)
    } catch (error) {
      if (error instanceof OrderProblem) {
        setProblem(error.detail)
        return
      }
      throw error
    }
  }

  return (
    <main className="page">
      <header>
        <h1>Orders</h1>
        <p className="lede">Place an order. Status updates on its own.</p>
      </header>
      <section className="card">
        <form aria-label="Place an order" onSubmit={(event) => void onSubmit(event)}>
          <label>
            Customer ID
            <input
              value={customerId}
              onChange={(event) => setCustomerId(event.target.value)}
              required
              maxLength={64}
              autoComplete="off"
            />
          </label>
          <label>
            Currency
            <input
              value={currency}
              onChange={(event) => setCurrency(event.target.value.toUpperCase())}
              required
              minLength={3}
              maxLength={3}
              pattern="[A-Z]{3}"
              autoComplete="off"
            />
          </label>
          {lines.map((line, index) => (
            <fieldset className="line" key={index}>
              <label>
                SKU
                <input
                  value={line.sku}
                  onChange={(event) => updateLine(index, { sku: event.target.value })}
                  required
                  maxLength={64}
                  autoComplete="off"
                />
              </label>
              <label>
                Quantity
                <input
                  value={line.quantity}
                  onChange={(event) => updateLine(index, { quantity: event.target.value })}
                  required
                  inputMode="numeric"
                  pattern="[0-9]+"
                  autoComplete="off"
                />
              </label>
              <label>
                Unit price
                <input
                  value={line.unitPrice}
                  onChange={(event) => updateLine(index, { unitPrice: event.target.value })}
                  required
                  inputMode="decimal"
                  autoComplete="off"
                />
              </label>
            </fieldset>
          ))}
          <button
            type="button"
            className="secondary"
            onClick={() => setLines((current) => [...current, { ...EMPTY_LINE }])}
          >
            Add line
          </button>
          <button type="submit">Place order</button>
        </form>
        {problem ? (
          <p className="problem" role="alert">
            {problem}
          </p>
        ) : null}
      </section>
      {accepted && order ? (
        <>
          <p className="accepted">Order accepted</p>
          <OrderStatus orderId={order.orderId} status={order.status} />
        </>
      ) : null}
    </main>
  )
}
