import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
import {setTimeout as delay} from 'node:timers/promises';

const base = 'http://127.0.0.1:5181/api/v1';
async function call(path, session, body, expected=200, key=randomUUID()) {
  const headers = {};
  if(session) headers.Authorization='Bearer '+session.accessToken;
  if(body) Object.assign(headers, {'Content-Type':'application/json','Idempotency-Key':key});
  const response = await fetch(base+path, {
    method:body?'POST':'GET', headers, body:JSON.stringify(body), signal:AbortSignal.timeout(12000)
  });
  console.log(response.status,body?'POST':'GET',path.split('?')[0]);
  assert.equal(response.status,expected);
  if(expected>=400) return;
  if(path.endsWith('/document')){
    const bytes=Buffer.from(await response.arrayBuffer());
    assert.equal(bytes.subarray(0,5).toString(),'%PDF-');
    assert(bytes.includes('%%EOF'));
    return;
  }
  const text=await response.text();
  if(path.endsWith('/export')) return text;
  return text ? JSON.parse(text) : null;
}
async function logout(session){
  const body={refreshToken:session.refreshToken};
  await call('/auth/logout',session,body);
  await call('/auth/refresh',null,body,401);
}
async function customer(){
  const credentials={email:randomUUID()+'@example.test',password:randomUUID()};
  const first=await call('/auth/register',null,credentials);
  await logout(first);
  const login=await call('/auth/login',null,credentials);
  const session=await call('/auth/refresh',null,{refreshToken:login.refreshToken});
  const me=await call('/auth/me',session);
  assert.equal(me.email,credentials.email);
  assert.equal(me.role,'CUSTOMER');
  assert((await call('/auth/sessions',session)).length>0);
  await call('/admin/queue',session,undefined,403);
  return {...session,id:me.id};
}
const user=await customer();
try {
  const other=await customer();
  try {
    const wallet=async actor=>(await call('/wallets?ownerId='+actor.id,actor,{})).id;
    const sourceWallet=await wallet(user), destinationWallet=await wallet(other);
    const source='/wallets/'+sourceWallet;
    await call(source+'/deposits?amount=25',user,{});
    await call('/beneficiaries?walletId='+destinationWallet+'&nickname=QA',user,{});
    assert.equal((await call('/beneficiaries',user)).length,1);
    const key=randomUUID(), request={sourceWallet,destinationWallet,amount:10};
    const accepted=await call('/payments',user,request,202,key);
    assert.equal((await call('/payments',user,request,202,key)).id,accepted.id);
    const path='/payments/'+accepted.id;
    for(let i=0;i<60;i++){
      if((await call(path,user)).status!=='PENDING')break;
      await delay(500);
    }
    assert.equal((await call(path,user)).status,'COMPLETED');
    assert.equal((await call(source,user)).balance,15);
    const receiver='/wallets/'+destinationWallet;
    assert.equal((await call(receiver,other)).balance,10);
    const debits=await call(source+'/ledger',user);
    const credits=await call(receiver+'/ledger',other);
    assert.equal(debits.length,2);
    assert.equal(credits.length,1);
    assert.equal(Number(credits[0].amount),10);
    assert(debits.some(d=>d.operation_id===credits[0].operation_id && Number(d.amount)===-10));
    assert.equal((await call(receiver+'/reconciliation',other)).reconciled,true);
    assert.equal((await call('/transactions?walletId='+destinationWallet,other)).length,1);
    assert.equal((await call(source+'/transfers',user)).length,1);
    if(process.env.ADMIN_PASSWORD){
      const admin=await call('/auth/login',null,{email:'admin@payment.local',password:process.env.ADMIN_PASSWORD});
      try {
        const dispute=await call(path+'/dispute',user,{reason:'Synthetic transfer verification'});
        assert.equal((await call(path+'/dispute',user)).status,'OPEN');
        const closed=await call('/admin/disputes/'+dispute.id+'/resolve',admin,
          {approve:false,decision:'Synthetic verification completed'});
        assert.equal(closed.status,'REJECTED');
      } finally {await logout(admin);}
    }
    await call(path+'/document',user);
    assert((await call(source+'/export',user)).includes('.00'));
    const refundKey=randomUUID();
    const partial=await call(path+'/refund?amount=4',user,{},200,refundKey);
    assert.equal((await call(path+'/refund?amount=4',user,{},200,refundKey)).id,partial.id);
    assert.equal((await call(path,user)).status,'PARTIALLY_REFUNDED');
    await call(path+'/refund',user,{});
    assert.equal((await call(path,user)).status,'REFUNDED');
    assert.equal((await call(source,user)).balance,25);
    assert.equal((await call('/wallets/'+destinationWallet,other)).balance,0);
    assert.equal((await call(source+'/reconciliation',user)).reconciled,true);
    assert.equal((await call('/transactions?walletId='+sourceWallet,user)).length,4);
  } finally { await logout(other); }
} finally {
  await logout(user);
}
console.log('PASS synthetic HTTP journey');
