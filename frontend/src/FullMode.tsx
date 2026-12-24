import  {useState} from 'react';
import {createRoot} from 'react-dom/client';
import axios from 'axios';
import {QueryClient,QueryClientProvider,useMutation,useQuery} from '@tanstack/react-query';
import {recipientError,validateAmount} from './validation';
import {AuthPanel} from './AuthPanel';
import {getAccessToken} from './authToken';
import './style.css';
const api=axios.create({baseURL:import.meta.env.VITE_API_BASE_URL||'http://localhost:8181'});
api.interceptors.request.use(config=>{const token=getAccessToken();if(token)config.headers.set('Authorization',`Bearer ${token}`);return config;});
function App(){
 const [walletId,setWalletId]=useState(''); const [ownerId,setOwnerId]=useState(''); const [target,setTarget]=useState(''); const [amount,setAmount]=useState(''); const [error,setError]=useState('');
 const wallet=useQuery({queryKey:['wallet',walletId],queryFn:async()=> (await api.get(`/api/v1/wallets/${walletId}`)).data,enabled:!!walletId});
 const create=useMutation({mutationFn:async()=> (await api.post('/api/v1/wallets',null,{params:{ownerId}})).data,onSuccess:(data)=>{setWalletId(data.id);setError('')},onError:()=>setError('Wallet request failed. Check your details and permissions.')});
 const transfer=useMutation({mutationFn:async()=> (await api.post('/api/v1/wallets/transfers',{sourceWallet:walletId,destinationWallet:target.trim(),amount},{headers:{'Idempotency-Key':crypto.randomUUID()}})).data,onSuccess:()=>{wallet.refetch();setError('')},onError:()=>setError('Wallet request failed. Check your details and permissions.')});
 const deposit=useMutation({mutationFn:async()=> (await api.post(`/api/v1/wallets/${walletId}/deposits`,null,{params:{amount},headers:{'Idempotency-Key':crypto.randomUUID()}})).data,onSuccess:()=>{wallet.refetch();setError('')},onError:()=>setError('Wallet request failed. Check your details and permissions.')});
 const submitAmount=(action:()=>void)=>{try{validateAmount(amount);setError('');action()}catch{setError('Enter a positive amount with at most two decimal places.')}};
 return <main className="max-w-4xl mx-auto p-6 space-y-6"><header><h1 className="text-3xl font-bold">Digital Payment System</h1><p>Local simulation â€¢ wallet API</p></header><section className="card space-y-3"><h2 className="text-xl font-semibold">Create wallet</h2><input className="w-full" placeholder="Owner UUID" value={ownerId} onChange={e=>setOwnerId(e.target.value)}/><button disabled={create.isPending} onClick={()=>create.mutate()}>Create wallet</button></section><section className="card space-y-3"><h2 className="text-xl font-semibold">Wallet</h2><input className="w-full" placeholder="Wallet UUID" value={walletId} onChange={e=>setWalletId(e.target.value)}/>{wallet.isLoading?<p>Loading...</p>:wallet.data?<p className="text-2xl font-bold">Balance: {wallet.data.balance}</p>:<p>Enter a wallet ID to view its balance.</p>}<input className="w-full" placeholder="Amount" value={amount} onChange={e=>setAmount(e.target.value)}/><button disabled={!walletId||deposit.isPending} onClick={()=>submitAmount(()=>deposit.mutate())}>Simulate deposit</button></section><section className="card space-y-3"><h2 className="text-xl font-semibold">Send money</h2><input className="w-full" placeholder="Destination wallet UUID" value={target} onChange={e=>setTarget(e.target.value)}/><button disabled={!walletId||!target||transfer.isPending} onClick={()=>submitAmount(()=>{const message=recipientError(target,walletId);if(message)setError(message);else if(confirm('Confirm transfer?'))transfer.mutate()})}>Transfer</button>{transfer.data&&<p>Transfer receipt ID: {transfer.data.id}</p>}</section>{error&&<p role="alert" className="text-red-700">{error}</p>}</main>
}
createRoot(document.getElementById('root')!).render(<QueryClientProvider client={new QueryClient()}><AuthPanel/><App/></QueryClientProvider>);

