import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it } from 'vitest'

import { App } from './App'

const base = (globalThis as { process?: { env?: { ORDER_API_BASE?: string } } }).process?.env
  ?.ORDER_API_BASE

afterEach(() => {
  cleanup()
  sessionStorage.clear()
})

describe.skipIf(!base)('local backend', () => {
  async function place(sku: string) {
    const user = userEvent.setup()
    render(<App />)
    await user.type(screen.getByLabelText('Customer ID'), `cust-${sku}-${Date.now()}`)
    await user.clear(screen.getByLabelText('Currency'))
    await user.type(screen.getByLabelText('Currency'), 'USD')
    await user.type(screen.getByLabelText('SKU'), sku)
    await user.clear(screen.getByLabelText('Quantity'))
    await user.type(screen.getByLabelText('Quantity'), '1')
    await user.type(screen.getByLabelText('Unit price'), '10.50')
    await user.click(screen.getByRole('button', { name: 'Place order' }))
  }

  it('accepts SKU-1 and reaches COMPLETED', async () => {
    await place('SKU-1')
    expect(await screen.findByText('Order accepted', {}, { timeout: 10_000 })).toBeInTheDocument()
    expect(await screen.findByText('COMPLETED', {}, { timeout: 10_000 })).toBeInTheDocument()
  }, 20_000)

  it('stops on FAILED when the sku is missing', async () => {
    await place('SKU-MISSING')
    expect(await screen.findByText('Order accepted', {}, { timeout: 10_000 })).toBeInTheDocument()
    expect(await screen.findByText('FAILED', {}, { timeout: 10_000 })).toBeInTheDocument()
  }, 20_000)
})
