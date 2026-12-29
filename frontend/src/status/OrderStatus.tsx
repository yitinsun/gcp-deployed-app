export function statusTone(status: string): 'ok' | 'danger' | 'ink' {
  if (status === 'COMPLETED' || status === 'REFUNDED') {
    return 'ok'
  }
  if (status === 'FAILED' || status === 'CANCELLED') {
    return 'danger'
  }
  return 'ink'
}

export function OrderStatus({ orderId, status }: { orderId: string; status: string }) {
  return (
    <section className="card status-card" aria-live="polite">
      <h2 className={`status-word status-${statusTone(status)}`}>{status}</h2>
      <p className="order-id">{orderId}</p>
    </section>
  )
}
