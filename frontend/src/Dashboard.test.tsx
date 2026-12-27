// @vitest-environment jsdom
import {afterEach, beforeEach, expect, it, vi} from 'vitest'
import {cleanup, fireEvent, render, screen, waitFor} from '@testing-library/react'
import {LocalApp} from './main'
import {setAccessToken} from './authToken'

const api = vi.hoisted(() => ({get:vi.fn(), post:vi.fn(), interceptors:{request:{use:vi.fn()}}}))
vi.mock('axios', () => ({default:{create:()=>api, isAxiosError:()=>false}}))
vi.mock('recharts', () => ({
  ResponsiveContainer:()=>null, BarChart:()=>null, XAxis:()=>null, Bar:()=>null, Tooltip:()=>null
}))
const email='customer@example.test'
const source='11111111-1111-4111-8111-111111111111'
const target='22222222-2222-4222-8222-222222222222'
const change=(label:string,value:string)=>fireEvent.change(screen.getByLabelText(label),{target:{value}})
const click=(name:string)=>fireEvent.click(screen.getByRole('button',{name}))

beforeEach(()=>{
  api.post.mockImplementation(async (url:string)=>({data:url.startsWith('/api/v1/auth/')
    ? {accessToken:'fixture',refreshToken:'session'} : url==='/wallets'?{id:source,balance:125}:{id:'transfer1'}}))
  api.get.mockImplementation(async (url:string)=>({data:url.endsWith('/me')
    ? {id:'owner',email,role:'CUSTOMER'} : url==='/payments/transfer1'?{status:'COMPLETED'}:[]}))
  render(<LocalApp/>)
  change('Email',email)
  change('Password','fixture-only-123')
})
afterEach(()=>{cleanup();setAccessToken(null);vi.restoreAllMocks();vi.resetAllMocks()})

it('registers, shows available funds and empty history',async()=>{
  click('Register')
  expect(await screen.findByText(/125\.00/)).toBeTruthy()
  expect(await screen.findByText('No matching entries')).toBeTruthy()
  expect(await screen.findByText('No payments on this page.')).toBeTruthy()
  expect(api.post).toHaveBeenCalledWith('/api/v1/auth/register',expect.objectContaining({email}))
})

it('shows loading and wallet failure after login',async()=>{
  let reject!: (reason:Error)=>void
  api.post.mockResolvedValueOnce({data:{accessToken:'fixture'}})
    .mockImplementationOnce(()=>new Promise((_,fail)=>{reject=fail}))
  click('Log in')
  expect(await screen.findByText('Opening wallet...')).toBeTruthy()
  reject(new Error('offline'))
  expect((await screen.findByRole('alert')).textContent).toContain('Could not open')
})

it('blocks overspending then sends a keyed decimal payment',async()=>{
  vi.spyOn(window,'confirm').mockReturnValue(true)
  click('Log in')
  await screen.findByText('Send payment')
  change('Recipient wallet',target)
  change('Amount in INR','126')
  click('Send payment')
  expect((await screen.findByRole('alert')).textContent).toContain('Insufficient')
  expect(window.confirm).not.toHaveBeenCalled()
  change('Amount in INR','12.50')
  click('Send payment')
  expect(await screen.findByText(/Payment completed successfully/)).toBeTruthy()
  expect(api.post).toHaveBeenCalledWith('/payments',{sourceWallet:source,destinationWallet:target,amount:'12.50'},
    {headers:{'Idempotency-Key':expect.any(String)}})
})

it('submits a partial refund from payment history',async()=>{
  vi.spyOn(window,'prompt').mockReturnValue('2.30')
  api.get.mockResolvedValueOnce({data:{id:'owner',email,role:'CUSTOMER'}})
    .mockImplementation(async (url:string)=>({data:url.startsWith('/payments?')
      ? [{id:'sale',amount:10,status:'COMPLETED',created_at:'2026-01-01'}]:[]}))
  click('Log in')
  await screen.findByText('Refund')
  click('Refund')
  await waitFor(()=>expect(api.post).toHaveBeenCalledWith('/payments/sale/refund',null,
    {params:{amount:'2.30'},headers:{'Idempotency-Key':expect.any(String)}}))
  expect(await screen.findByText(/Request received/)).toBeTruthy()
})

it('reports failed login without opening a wallet',async()=>{
  api.post.mockRejectedValueOnce(new Error('offline'))
  click('Log in')
  expect((await screen.findByRole('alert')).textContent).toContain('Sign-in failed')
  expect(api.get).not.toHaveBeenCalled()
})
