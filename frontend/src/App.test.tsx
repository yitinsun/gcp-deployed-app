import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'

import { App } from './App'

const ORDER_ID = '11111111-1111-1111-1111-111111111111'

function order(status: string) {
  return {
    orderId: ORDER_ID,
    status,
    customerId: 'cust-1',
    currency: 'USD',
    totalAmount: '10.50',
    items: [{ sku: 'SKU-1', quantity: 1, unitPrice: '10.50' }],
  }
}

function jsonResponse(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': status === 202 || status === 200 ? 'application/json' : 'application/problem+json' },
  })
}

async function fill(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByLabelText('Customer ID'), 'cust-1')
  await user.clear(screen.getByLabelText('Currency'))
  await user.type(screen.getByLabelText('Currency'), 'USD')
  await user.type(screen.getByLabelText('SKU'), 'SKU-1')
  await user.clear(screen.getByLabelText('Quantity'))
  await user.type(screen.getByLabelText('Quantity'), '1')
  await user.type(screen.getByLabelText('Unit price'), '10.50')
}

beforeEach(() => {
  sessionStorage.clear()
})

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
  sessionStorage.clear()
})

it('shows Order accepted and the order id after 202', async () => {
  const user = userEvent.setup()
  const fetchMock = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
    const method = init?.method ?? 'GET'
    if (method === 'POST') {
      return jsonResponse(202, order('PENDING'))
    }
    return jsonResponse(200, order('PENDING'))
  })
  vi.stubGlobal('fetch', fetchMock)

  render(<App />)
  await fill(user)
  await user.click(screen.getByRole('button', { name: 'Place order' }))

  expect(await screen.findByText('Order accepted')).toBeInTheDocument()
  expect(screen.getByText(ORDER_ID)).toBeInTheDocument()
  const posts = fetchMock.mock.calls.filter((call) => call[1]?.method === 'POST')
  expect(posts).toHaveLength(1)
  expect(String(posts[0][0])).toContain('/api/v1/orders')
  const key = new Headers(posts[0][1]?.headers).get('Idempotency-Key')
  expect(key).toMatch(/^[A-Za-z0-9+=,.@_-]{1,128}$/)
})

it('places an order when crypto.randomUUID is unavailable', async () => {
  const original = crypto.randomUUID
  Object.defineProperty(crypto, 'randomUUID', { configurable: true, value: undefined })
  const user = userEvent.setup()
  const fetchMock = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
    const method = init?.method ?? 'GET'
    if (method === 'POST') {
      return jsonResponse(202, order('PENDING'))
    }
    return jsonResponse(200, order('PENDING'))
  })
  vi.stubGlobal('fetch', fetchMock)

  try {
    render(<App />)
    await fill(user)
    await user.click(screen.getByRole('button', { name: 'Place order' }))

    expect(await screen.findByText('Order accepted')).toBeInTheDocument()
    const posts = fetchMock.mock.calls.filter((call) => call[1]?.method === 'POST')
    expect(posts).toHaveLength(1)
    const key = new Headers(posts[0][1]?.headers).get('Idempotency-Key')
    expect(key).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/)
  } finally {
    Object.defineProperty(crypto, 'randomUUID', { configurable: true, value: original })
  }
})

it('reuses the Idempotency-Key when clicked again before the response', async () => {
  const waiters: Array<(response: Response) => void> = []
  const keys: string[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn((_input: RequestInfo | URL, init?: RequestInit) => {
      const method = init?.method ?? 'GET'
      if (method === 'POST') {
        keys.push(new Headers(init?.headers).get('Idempotency-Key') ?? '')
        return new Promise<Response>((resolve) => {
          waiters.push(resolve)
        })
      }
      return Promise.resolve(jsonResponse(200, order('PENDING')))
    }),
  )

  const user = userEvent.setup()
  render(<App />)
  await fill(user)
  const button = screen.getByRole('button', { name: 'Place order' })
  fireEvent.click(button)
  fireEvent.click(button)

  expect(keys).toHaveLength(2)
  expect(keys[0]).toBe(keys[1])
  expect(keys[0]).toMatch(/^[A-Za-z0-9+=,.@_-]{1,128}$/)
  for (const resolve of waiters) {
    resolve(jsonResponse(202, order('PENDING')))
  }
  expect(await screen.findByText('Order accepted')).toBeInTheDocument()
})

it('shows the 409 detail and does not poll', async () => {
  const user = userEvent.setup()
  const fetchMock = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
    const method = init?.method ?? 'GET'
    if (method === 'POST') {
      return jsonResponse(409, {
        title: 'Conflict',
        status: 409,
        detail: 'Idempotency key was reused',
      })
    }
    return jsonResponse(200, order('PENDING'))
  })
  vi.stubGlobal('fetch', fetchMock)

  render(<App />)
  await fill(user)
  await user.click(screen.getByRole('button', { name: 'Place order' }))

  expect(await screen.findByText('Idempotency key was reused')).toBeInTheDocument()
  expect(screen.queryByText('Order accepted')).not.toBeInTheDocument()
  const gets = fetchMock.mock.calls.filter((call) => (call[1]?.method ?? 'GET') === 'GET')
  expect(gets).toHaveLength(0)
})

it('stops polling when the order is COMPLETED and leaves the status word', async () => {
  let gets = 0
  vi.stubGlobal(
    'fetch',
    vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
      const method = init?.method ?? 'GET'
      if (method === 'POST') {
        return jsonResponse(202, order('PENDING'))
      }
      gets += 1
      return jsonResponse(200, order('COMPLETED'))
    }),
  )

  const user = userEvent.setup()
  render(<App />)
  await fill(user)
  await user.click(screen.getByRole('button', { name: 'Place order' }))

  expect(await screen.findByText('Order accepted')).toBeInTheDocument()
  expect(await screen.findByText('COMPLETED')).toBeInTheDocument()
  const afterStop = gets
  await new Promise((resolve) => setTimeout(resolve, 2500))
  expect(gets).toBe(afterStop)
  expect(screen.getByText('COMPLETED')).toBeInTheDocument()
})
