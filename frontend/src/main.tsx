import React,{useState} from 'react'
 import {createRoot} from 'react-dom/client'
 import {BrowserRouter,NavLink,Routes,Route,Navigate} from 'react-router-dom'
 import {QueryClient,QueryClientProvider,useQuery,useMutation} from '@tanstack/react-query'
 import {BarChart,Bar,ResponsiveContainer,Tooltip,XAxis} from 'recharts'
 import {useForm} from 'react-hook-form'
 import axios from 'axios'
 import {AuthPanel,type User} from './AuthPanel'
 import {getAccessToken} from './authToken'
 import './style.css'
 import './local.css'
 
 const client=new QueryClient({defaultOptions:{queries:{retry:false,staleTime:3000}}})
 const api=axios.create({baseURL:(import.meta.env.VITE_API_BASE_URL||'http://localhost:8181')+'/api/v1'})
 api.interceptors.request.use(c=>{if(getAccessToken())c.headers.set('Authorization','Bearer '+getAccessToken());return c})
 const money=(v:number)=>new Intl.NumberFormat('en-IN',{style:'currency',currency:'INR'}).format(v)
 function useData<T>(url:string,enabled=true,interval=false){
  return useQuery<T>({queryKey:[url],enabled,queryFn:async()=> (await api.get<T>(url)).data,refetchInterval:interval?3000:false})
 }
 function useAction(){
  return useMutation({mutationFn:(task:()=>Promise<unknown>)=>task(),onSuccess:()=>client.invalidateQueries()})
 }
 async function download(url:string,csv=false){
  const response=await api.get<Blob>(url+(csv?'/export':'/document'),{responseType:'blob'})
  const link=document.createElement('a')
  link.href=URL.createObjectURL(response.data)
  link.download=url.split('/').pop()+(csv?'.csv':'.pdf')
  link.click()
  setTimeout(()=>URL.revokeObjectURL(link.href),5000)
 }
 function Summary({user}:{user:User}){
  const profile=useData<{display_name:string;phone:string}>('/users/'+user.id)
  const notes=useData<{id:string;topic:string}[]>('/users/'+user.id+'/notifications')
  const {register,handleSubmit}=useForm<{displayName:string;phone:string}>()
  const action=useAction()
  return <><h1>{user.email}</h1><form className="card" onSubmit={handleSubmit(v=>action.mutate(()=>api.put('/users/'+user.id,v)))}>
  <label>Display name<input {...register('displayName')} required defaultValue={profile.data?.display_name}/></label>
  <label>Phone<input {...register('phone')} defaultValue={profile.data?.phone}/></label><button>Save profile</button>
  {action.isError?'Could not save':action.isSuccess?'Saved':''}</form><h2>Notifications</h2>{notes.data?.map(n=><p key={n.id}>{n.topic}</p>)}</>
 }
 function Admin(){
  const analytics=useData<{day:string;volume:number}[]>('/admin/analytics')
  const accounts=useData<{id:string;email:string;role:string}[]>('/admin/accounts')
  const overview=useData<Record<string,number>>('/admin/overview',true,true)
  const queue=useData<{status:string;jobs:number;retries:number}[]>('/admin/queue',true,true)
  return <><h1>Operations</h1><div className="tiles">{Object.entries(overview.data??{}).map(([k,v])=><article key={k}>{k}<h2>{k==='volume'?money(v):v}</h2></article>)}</div><h2>Job delivery</h2>
  {queue.data?.map(q=><p key={q.status}>{q.status} / {q.jobs} jobs / {q.retries} retries</p>)}
  <h2>Daily volume in INR</h2><ResponsiveContainer width="100%" height={230}><BarChart data={analytics.data?.slice().reverse()}><XAxis dataKey="day"/><Tooltip/><Bar maxBarSize={72} dataKey="volume" fill="#00776e"/></BarChart></ResponsiveContainer>
  <Management/>
 <h2>Accounts</h2>{accounts.data?.map(a=><div className="row" key={a.id}>{a.email}<b>{a.role}</b></div>)}
  {queue.isError&&<p role="alert">Could not load queue</p>}</>
 }
 function App(){
  const [user,set]=useState<User|null>(null)
  return <main><header><strong>Flow / INR</strong>{user&&<nav><NavLink to="/">Wallet</NavLink><NavLink to="/account">Account</NavLink>{user.role==='ADMIN'&&<NavLink to="/admin">Admin</NavLink>}</nav>}</header>
  <div className={user?'signed':'welcome'}>{!user&&<h1>Your money in motion.</h1>}<AuthPanel onChange={u=>{client.clear();set(u)}}/></div>
  {user&&<Routes><Route path="/" element={<Dashboard user={user}/>}/><Route path="/account" element={<Summary user={user}/>}/>{user.role==='ADMIN'&&<Route path="/admin" element={<Admin/>}/>}<Route path="*" element={<Navigate to="/"/>}/></Routes>}</main>
 }
 if(import.meta.env.VITE_MODE==='full')void import('./FullMode')
 else if(document.getElementById('root')) createRoot(document.getElementById('root')!).render(<LocalApp/>)
 export function LocalApp(){return <BrowserRouter><QueryClientProvider client={client}><App/></QueryClientProvider></BrowserRouter>}
 
 import {amountError,recipientError,validateAmount} from './validation'
 type Payment={id:string;amount:number;status:string;created_at:string}
 function Dashboard({user}:{user:User}){
  const wallet=useQuery({queryKey:['wallet',user.id],queryFn:async()=> (await api.post<{id:string;balance:number}>('/wallets',null,{params:{ownerId:user.id}})).data})
  const id=wallet.data?.id
  const [page,go]=useState(0)
  const [key,renew]=useState(crypto.randomUUID())
  const payments=useData<Payment[]>('/payments?walletId='+id+'&size=10&page='+page,!!id,true)
  const ledger=useData<{amount:number;created_at:string}[]>('/wallets/'+id+'/ledger',!!id,true)
  const saved=useData<{wallet_id:string;nickname:string}[]>('/beneficiaries')
  const action=useAction()
  React.useEffect(()=>{if(payments.data)void wallet.refetch()},[payments.dataUpdatedAt])
  if(wallet.isLoading)return <p>Opening wallet...</p>
  if(!id)return <p role="alert">Could not open your wallet.</p>
  return <><WalletForms id={id} balance={wallet.data!.balance} saved={saved.data ?? []} onSent={()=>go(0)}/>
  <div className="tiles">
  <article><h2>Incoming and outgoing</h2><ResponsiveContainer width="100%" height={220}><BarChart data={ledger.data?.slice(0,20).reverse()}><XAxis hide/><Tooltip/><Bar maxBarSize={72} dataKey="amount" fill="#00776e"/></BarChart></ResponsiveContainer></article></div>
  {action.isError&&<p role="alert">Unable to complete the request. Check the payment status and try again.</p>}{action.isSuccess&&<p role="status">Request received. Check its status below.</p>}
  <button onClick={()=>action.mutate(()=>download('/wallets/'+id,true))}>Export ledger CSV</button>
  <Statement wallet={id}/><h2>Payments</h2>{payments.data?.length===0&&<p>No payments on this page.</p>}
  {payments.data?.map(x=><div className="row" key={x.id}><small>{new Date(x.created_at).toLocaleDateString('en-IN')} / {x.id}</small><b>{money(x.amount)}</b>{x.status}<button onClick={()=>action.mutate(()=>download("/payments/"+x.id))}>Receipt PDF</button>
  {['COMPLETED','PARTIALLY_REFUNDED'].includes(x.status)&&<button disabled={action.isPending} onClick={()=>{
     const reason=prompt('Describe the issue for review (up to 500 characters)')?.trim()
     if(reason)action.mutate(async()=>{
       await api.post('/payments/'+x.id+'/dispute',{reason})
       alert('Dispute submitted for review')
     })
   }}>Dispute</button>}
   {['COMPLETED','PARTIALLY_REFUNDED','PENDING'].includes(x.status)&&<button disabled={action.isPending} onClick={()=>{const op=x.status==='PENDING'?'cancel':'refund';if(op==='cancel'){if(confirm('Cancel pending payment?'))action.mutate(()=>api.post('/payments/'+x.id+'/cancel'));return}
  const part=prompt('Refund INR amount, or leave blank for the remaining amount')
  if(part===null)return
  action.mutate(async()=>{await api.post('/payments/'+x.id+'/refund',null,{params:part?{amount:validateAmount(part)}:{},headers:{'Idempotency-Key':key}});renew(crypto.randomUUID())})}}>{x.status==='PENDING'?'Cancel':'Refund'}</button>}</div>)}
  <button disabled={!page} onClick={()=>go(page-1)}>Previous</button><button disabled={payments.data?.length!==10} onClick={()=>go(page+1)}>Next</button></>
 }
 
 function Management(){
  const refunds=useData<{id:string;amount:number}[]>('/admin/refunds')
  const cases=useData<{id:string;payment_id:string;reason:string}[]>('/admin/disputes')
   const review=useAction()
   function resolve(id:string,approve:boolean){
     const decision=prompt(approve?'Reason for refunding the outstanding balance':'Reason for rejecting this dispute')?.trim()
     if(decision)review.mutate(()=>api.post('/admin/disputes/'+id+'/resolve',{approve,decision}))
   }
   return <><h2>Open disputes</h2>
   {(cases.isError||review.isError)&&<p role="alert">Unable to load or resolve disputes. Refresh and try again.</p>}
   {cases.data?.length===0&&<p>No open disputes.</p>}
   {cases.data?.map(c=><div className="row" key={c.id}>
     <small>{c.payment_id}</small>{c.reason}
     <button disabled={review.isPending} onClick={()=>resolve(c.id,true)}>Approve refund</button>
     <button disabled={review.isPending} onClick={()=>resolve(c.id,false)}>Reject</button>
   </div>)}
   <h2>Refunds</h2>{refunds.data?.map(r=><div className="row" key={r.id}><small>{r.id}</small>{money(r.amount)}</div>)}<Reconciliation/></>
 }
 
 function Reconciliation(){
  const snapshot=useData<{wallets:number;mismatches:number}>('/admin/reconciliation')
  return <article><h2>Ledger checks</h2>{snapshot.data&&<p>{snapshot.data.mismatches} mismatches across {snapshot.data.wallets} wallets</p>}</article>
 }
 function Statement({wallet}:{wallet:string}){
  const [q,set]=useState(''),[from,start]=useState(''),[to,end]=useState(''),[page,go]=useState(0)
  const rows=useData<{operation_id:string;created_at:string;amount:number}[]>('/transactions?'+new URLSearchParams({walletId:wallet,query:q,page:String(page),...(from?{from}:{}),...(to?{to}:{})}))
  return <article><h2>Account statement</h2>
  <input aria-label="Transaction reference" placeholder="Search reference" value={q} onChange={e=>{set(e.target.value);go(0)}}/>
  <label>From<input type="date" value={from} onChange={e=>{start(e.target.value);go(0)}}/></label>
  <label>Through<input type="date" value={to} onChange={e=>{end(e.target.value);go(0)}}/></label>
  {rows.isError&&<p role="alert">Check dates and retry.</p>}{rows.data?.length===0&&<p>No matching entries</p>}
  {rows.data?.map(row=><div className="row" key={row.operation_id}><small>{new Date(row.created_at).toLocaleDateString('en-IN')} / {row.operation_id}</small>{money(row.amount)}</div>)}
  <button disabled={!page} onClick={()=>go(page-1)}>Earlier page</button><button disabled={rows.data?.length!==25} onClick={()=>go(page+1)}>More entries</button></article>
 }
 

function WalletForms({id,balance,saved,onSent}:{
  id:string; balance:number; saved:{wallet_id:string;nickname:string}[]; onSent:()=>void
}) {
  const [deposit,setDeposit]=useState('')
  const [amount,setAmount]=useState('')
  const [target,setTarget]=useState('')
  const [error,setError]=useState('')
  const [notice,setNotice]=useState('')
  const [payment,setPayment]=useState('')
  const [busy,setBusy]=useState(false)
  const lock=React.useRef(false)
  const keys=React.useRef({deposit:crypto.randomUUID(),send:crypto.randomUUID()})
  const status=useQuery({
    queryKey:['payment-status',payment],enabled:!!payment,
    queryFn:async()=> (await api.get<Payment>('/payments/'+payment)).data,
    refetchInterval:q=>q.state.data?.status==='PENDING'?2000:false
  })
  React.useEffect(()=>{
    if(status.data && status.data.status!=='PENDING'){
      void client.invalidateQueries({predicate:query=>{
        const path=String(query.queryKey[0])
        return path==='wallet'||path.startsWith('/wallets/')||path.startsWith('/payments?')||path.startsWith('/transactions?')
      }})
    }
  },[status.data?.id,status.data?.status])
  const pending=!!payment && (status.isLoading || status.data?.status==='PENDING')
  function choose(value:string) {
    setTarget(value)
    setError('')
    keys.current.send=crypto.randomUUID()
  }
  async function submit(kind:'deposit'|'send'|'save') {
    if(lock.current)return
    const destinationWallet=target.trim().toLowerCase()
    const invalid=kind==='deposit'?amountError(deposit):
      recipientError(destinationWallet,id)||(kind==='send'?amountError(amount,balance):'')
    setNotice('')
    setError(invalid)
    if(invalid)return
    if(kind==='send' && (pending || !confirm('Send INR '+amount+' to '+destinationWallet+'?')))return
    lock.current=true
    setBusy(true)
    try {
      if(kind==='save'){
        const nickname=prompt('Beneficiary name')?.trim()
        if(!nickname)return
        if(nickname.length>80){setError('Use at most 80 characters for the name.');return}
        await api.post('/beneficiaries',null,{params:{nickname,walletId:destinationWallet}})
        setNotice('Recipient saved.')
      } else {
        const headers={'Idempotency-Key':keys.current[kind]}
        if(kind==='deposit'){
          await api.post('/wallets/'+id+'/deposits',null,{params:{amount:deposit},headers})
          setDeposit('')
          setNotice('Demo deposit completed.')
        } else {
          const result=await api.post<Payment>('/payments',{sourceWallet:id,destinationWallet,amount},{headers})
          setPayment(result.data.id)
          setAmount('')
          onSent()
        }
        keys.current[kind]=crypto.randomUUID()
      }
      await client.invalidateQueries()
    } catch(failure) {
      const code=axios.isAxiosError(failure)?failure.response?.status:undefined
      setError(code===404 && kind!=='deposit'?'Recipient wallet not found.':
        code===401?'Session expired. Sign in again.':
        code===409?'This request conflicts with an existing record. Check your history.':
        code===400?'Check your wallet details and amount.':
        'Unable to confirm the request. Check your history before retrying.')
    } finally {
      lock.current=false
      setBusy(false)
    }
  }
  return <>
    <section className="hero">AVAILABLE BALANCE<h1>{money(balance)}</h1><small>Wallet / {id}</small>
      <button onClick={async()=>{
        try{await navigator.clipboard.writeText(id);setNotice('Wallet ID copied.')}
        catch{setError('Select and copy the wallet ID above.')}
      }}>Copy Wallet ID</button>
    </section>
    <div className="tiles">
      <article><h2>Demo deposit</h2>
        <form onSubmit={e=>{e.preventDefault();void submit('deposit')}}>
          <label>Deposit in INR<input disabled={busy} inputMode="decimal" value={deposit} onChange={e=>{
            setDeposit(e.target.value);keys.current.deposit=crypto.randomUUID()
          }}/></label>
          <button disabled={busy}>Deposit demo money</button>
        </form>
      </article>
      <article><h2>Send money</h2>
        <form onSubmit={e=>{e.preventDefault();void submit('send')}}>
          <label>Recipient wallet<input name="recipient" disabled={busy} value={target} onChange={e=>choose(e.target.value)}/></label>
          <label>Amount in INR<input name="transfer" disabled={busy} inputMode="decimal" value={amount} onChange={e=>{
            setAmount(e.target.value);keys.current.send=crypto.randomUUID();setError('')
          }}/></label>
          <button disabled={busy||pending}>Send payment</button>
          <button type="button" disabled={busy} onClick={()=>void submit('save')}>Save recipient</button>
        </form>
        {saved.length>0&&<p>Saved recipients {saved.map(b=><button key={b.wallet_id} disabled={busy}
          onClick={()=>choose(b.wallet_id)}>{b.nickname}</button>)}</p>}
      </article>
    </div>
    {error&&<p role="alert">{error}</p>}
    {notice&&<p role="status">{notice}</p>}
    {payment&&<p role="status">Last transfer / {payment} / {status.isError?
      'Status unavailable. Check payment history.':pending?'Payment is being processed.':
      status.data?.status==='COMPLETED'?'Payment completed successfully.':
      status.data?.status==='FAILED'?'Payment failed. Check balance and daily limits.':status.data?.status}</p>}
  </>
}
