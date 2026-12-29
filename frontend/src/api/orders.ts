export type OrderStatusName =
  | 'PENDING'
  | 'RESERVED'
  | 'PAID'
  | 'FULFILLING'
  | 'COMPLETED'
  | 'REFUNDING'
  | 'REFUNDED'
  | 'FAILED'
  | 'CANCELLED'

export interface OrderItem {
  sku: string
  quantity: number
  unitPrice: string
}

export interface OrderRequestBody {
  customerId: string
  currency: string
  items: OrderItem[]
}

export interface OrderResponseBody {
  orderId: string
  status: OrderStatusName
  customerId: string
  currency: string
  totalAmount: string
  items: OrderItem[]
}

const STORAGE_KEY = 'order-idempotency-key'

const TERMINAL: ReadonlySet<string> = new Set(['COMPLETED', 'REFUNDED', 'FAILED', 'CANCELLED'])

export function isTerminal(status: string): boolean {
  return TERMINAL.has(status)
}

export function apiBase(): string {
  const env = (globalThis as { process?: { env?: { ORDER_API_BASE?: string } } }).process?.env
    ?.ORDER_API_BASE
  if (!env) {
    return ''
  }
  return env.replace(/\/$/, '')
}

function newIdempotencyKey(): string {
  if (typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  const bytes = new Uint8Array(16)
  crypto.getRandomValues(bytes)
  bytes[6] = (bytes[6] & 0x0f) | 0x40
  bytes[8] = (bytes[8] & 0x3f) | 0x80
  const hex = Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('')
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`
}

export function idempotencyKey(): string {
  const existing = sessionStorage.getItem(STORAGE_KEY)
  if (existing) {
    return existing
  }
  const created = newIdempotencyKey()
  sessionStorage.setItem(STORAGE_KEY, created)
  return created
}

export function clearIdempotencyKey(): void {
  sessionStorage.removeItem(STORAGE_KEY)
}

export class OrderProblem extends Error {
  readonly status: number
  readonly detail: string

  constructor(status: number, detail: string) {
    super(detail)
    this.name = 'OrderProblem'
    this.status = status
    this.detail = detail
  }
}

function url(path: string): string {
  return `${apiBase()}${path}`
}

async function readDetail(response: Response): Promise<string> {
  try {
    const body = (await response.json()) as { detail?: unknown }
    return typeof body.detail === 'string' ? body.detail : ''
  } catch {
    return ''
  }
}

export async function createOrder(body: OrderRequestBody): Promise<OrderResponseBody> {
  const key = idempotencyKey()
  const response = await fetch(url('/api/v1/orders'), {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Idempotency-Key': key,
    },
    body: JSON.stringify(body),
  })
  if (response.status === 202) {
    clearIdempotencyKey()
    return (await response.json()) as OrderResponseBody
  }
  throw new OrderProblem(response.status, await readDetail(response))
}

export async function getOrder(orderId: string): Promise<OrderResponseBody> {
  const response = await fetch(url(`/api/v1/orders/${orderId}`))
  if (response.status === 200) {
    return (await response.json()) as OrderResponseBody
  }
  throw new OrderProblem(response.status, await readDetail(response))
}
