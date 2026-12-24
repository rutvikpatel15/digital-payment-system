import {performance} from 'node:perf_hooks';
import {randomUUID} from 'node:crypto';
import assert from 'node:assert/strict';
const base='http://127.0.0.1:5181/api/v1';
async function post(path,body,headers={}){
  const result=await fetch(base+path,{method:'POST',headers:{'content-type':'application/json',...headers},body:JSON.stringify(body)});
  assert.equal(result.status,200);
  return result.status===200 && path!='/auth/logout'?result.json():null;
}
const session=await post('/auth/register',{email:randomUUID()+'@example.test',password:randomUUID()});
const headers={Authorization:'Bearer '+session.accessToken};
try {
  const me=await (await fetch(base+'/auth/me',{headers})).json();
  assert(me.id);
  const wallet=await post('/wallets?ownerId='+me.id,{},headers);
  const path='/wallets/'+wallet.id+'/reconciliation';
  for(const [total,concurrency] of [[10,10],[50,50],[100,100],[500,100]]){
    const times=[];
    let next=0,failed=0;
    const start=performance.now();
    await Promise.all(Array.from({length:concurrency},async()=>{
      while(next++<total){
        const before=performance.now();
        try {
          const res=await fetch(base+path,{headers,signal:AbortSignal.timeout(15000)});
          const data=await res.json();
          if(res.status!==200 || !(data.reconciled===true && data.balance===0))failed++;
        } catch { failed++; }
        times.push(performance.now()-before);
      }
    }));
    const elapsed=performance.now()-start;
    times.sort((a,b)=>a-b);
    const pct=p=>times[Math.ceil(p*total)-1].toFixed(2);
    console.log([total,concurrency,total-failed,failed,(times.reduce((s,v)=>s+v,0)/total).toFixed(2),
      pct(.50),pct(.95),pct(.99),((total-failed)*1000/elapsed).toFixed(2)].join('|'));
    assert.equal(times.length,total);
    assert.equal(failed,0);
  }
} finally {
  await post('/auth/logout',{refreshToken:session.refreshToken},headers);
}
