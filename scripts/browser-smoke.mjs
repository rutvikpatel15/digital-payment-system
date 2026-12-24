import { spawn } from 'node:child_process';
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { resolve } from 'node:path';
import { setTimeout as wait } from 'node:timers/promises';
import assert from 'node:assert/strict';

const site = 'http://localhost:5181';
const profile = resolve('.runtime', 'browser-' + process.pid);
mkdirSync(profile, { recursive: true });
mkdirSync('docs/screenshots', { recursive: true });
const browser = spawn(process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe',
  ['--headless=new', '--disable-gpu', ...(process.env.LOCAL_CHROME_SINGLE==='1'?['--in-process-gpu','--single-process']:[]), '--no-first-run', '--no-default-browser-check',
   '--disable-background-networking', '--user-data-dir=' + profile, '--remote-debugging-port=0', 'about:blank'],
  { windowsHide: true, stdio: 'ignore' });
let ws;
try {
  let port;
  for (let n=0; n<60 && !port; n++) {
    await wait(250);
    try { port = readFileSync(profile + '/DevToolsActivePort','utf8').split(/\s/)[0]; } catch {}
  }
  assert(port,'Chrome did not start');
  await wait(1000);
  const pages = await (await fetch('http://127.0.0.1:' + port + '/json/list')).json();
  ws = new WebSocket(pages.find(p=>p.type==='page' && p.url==='about:blank').webSocketDebuggerUrl);
  await new Promise((resolve,reject)=>{ ws.onopen=resolve; ws.onerror=reject; });
  let seq = 0;
  const pending = new Map();
  const errors = [];
  ws.onmessage = ({data}) => {
    const {id,result,method,params,error} = JSON.parse(data);
    if (id && pending.has(id)) {
      pending.get(id)(error ? Promise.reject(Error(error.message)) : result);
      pending.delete(id);
    }
    if (method==='Runtime.exceptionThrown' || (method==='Runtime.consoleAPICalled' && params.type==='error')) errors.push(method);
    if (method==='Network.responseReceived' && params.response.status>=400)
      errors.push(params.response.status+' '+new URL(params.response.url).pathname);
  };
  function send(method,params={}) {
    return new Promise(resolve=>{
      const timer=setTimeout(()=>resolve(Promise.reject(Error('CDP timeout '+method))),12000);
      pending.set(++seq,value=>{clearTimeout(timer);resolve(value)});
      ws.send(JSON.stringify({id:seq,method,params}));
    });
  }
  const evaluate = async expression => (await send('Runtime.evaluate',{expression,returnByValue:true})).result.value;
  for(const channel of ['Page','Network','Runtime']) await send(channel+'.enable');
  await send('Page.navigate',{url:site});
  for(let n=0;n<60;n++){
    await wait(250);
    if(await evaluate("!!document.querySelector('input[type=email]')"))break;
  }
  const capture = async (name,width,height)=>{
    await send('Emulation.setDeviceMetricsOverride',{width,height,mobile:false,deviceScaleFactor:1});
    await wait(850);
    const size = await evaluate('[document.body.innerText.length,document.documentElement.scrollWidth]');
    console.log(name,size);
    assert(size[0]>20,'Empty application');
    // Keep account identities out of public screenshots, including admin lists.
    await evaluate(`(() => {
      const elements = document.querySelectorAll('.signed .card p, .row, h1');
      for (const element of elements) {
        if (element.textContent.includes('@')) {
          element.setAttribute('data-private-capture', element.style.visibility);
          element.style.visibility = 'hidden';
        }
      }
    })()`);
    const {data} = await send('Page.captureScreenshot',{format:'png'});
    await evaluate(`(() => {
      for (const element of document.querySelectorAll('[data-private-capture]')) {
        element.style.visibility = element.getAttribute('data-private-capture');
        element.removeAttribute('data-private-capture');
      }
    })()`);
    writeFileSync('docs/screenshots/'+name+'.png',Buffer.from(data,'base64'));
    if(size[1]>width) errors.push(name+' horizontal overflow '+size[1]);
  };
  await capture('login',1366,850);
  const login = {email:'customer1@payment.local',password:process.env.DEMO_PASSWORD};
  assert(login.password,'Load the local demo environment first');
  for(const [type,value] of Object.entries(login)) {
    await evaluate("document.querySelector('input[type="+type+"]').focus()");
    await send('Input.insertText',{text:value});
  }
  await evaluate("Array.from(document.querySelectorAll('button')).find(b=>b.textContent==='Log in').click()");
  for(let n=0;n<30;n++){
    await wait(250);
    if(await evaluate("document.body.innerText.includes('Log out')"))break;
  }
  console.log('browser errors',errors);
  assert(await evaluate("document.body.innerText.includes('Log out')"),'Login failed');
  await wait(1200);
  await capture('dashboard',1440,960);
  await capture('tablet',820,1050);
  await capture('mobile-view',390,844);
  await evaluate("document.querySelector('a[href=\"/account\"]').click()");
  await capture('account',1280,850);
  await evaluate("Array.from(document.querySelectorAll('button')).find(b=>b.textContent==='Log out').click()");
  await wait(750);
  assert(await evaluate("!!document.querySelector('input[type=email]')"));
  async function fill(selector,value) {
    const ok = await evaluate("(()=>{const field=document.querySelector("+JSON.stringify(selector)+");if(!field)return false; Object.getOwnPropertyDescriptor(Object.getPrototypeOf(field),'value').set.call(field,"+JSON.stringify(value)+");field.dispatchEvent(new Event(field.tagName==='SELECT'?'change':'input',{bubbles:true}));return true})()");
    assert(ok, 'Missing field '+selector);
  }
  async function click(label,index=0){
    const ok=await evaluate("(()=>{const b=Array.from(document.querySelectorAll('button')).filter(b=>b.textContent.trim()==="+JSON.stringify(label)+")["+index+"];if(!b||b.disabled)return false;b.click();return true})()");
    assert(ok,'Unavailable control '+label);
  }
  async function until(condition){
    for(let n=0;n<80;n++){
      if(await evaluate(condition))return;
      await wait(250);
    }
    throw Error('Browser condition timed out: '+condition);
  }
  async function signIn(email,password,mode) {
    await fill('input[type=email]',email);
    await fill('input[type=password]',password);
    await click(mode);
    await until("document.body.innerText.includes('Log out')");
    await wait(750);
  }
  await signIn('admin@payment.local',process.env.ADMIN_PASSWORD,'Log in');
  await evaluate("document.querySelector('a[href=\"/admin\"]').click()");
  await until("document.body.innerText.includes('Operations') && !!document.querySelector('.recharts-surface')");
  await wait(750);
  assert(!await evaluate("!!document.querySelector('[role=alert]')"));
  await capture('admin-dashboard',1440,960);
  await click('Log out');
  await until("!!document.querySelector('input[type=email]')");
  await send('Page.navigate',{url:site});
  await wait(1300);
  await until("!!document.querySelector('input[type=email]')");
  await signIn(crypto.randomUUID()+'@example.test',crypto.randomUUID(),'Register');
  ws.addEventListener('message',({data})=>{
    const message=JSON.parse(data);
    if(message.method==='Page.javascriptDialogOpening'){
      void send('Page.handleJavaScriptDialog',{accept:true,promptText:message.params.message.includes('Refund INR')?'':'QA'});
    }
  });
  async function walletId() {
    await until("document.body.innerText.includes('Wallet / ')");
    return evaluate("document.querySelector('.hero small').textContent.split(' / ')[1]");
  }
  const recipient=await walletId();
  await click('Log out');
  await until("!!document.querySelector('input[type=email]')");
  await signIn(crypto.randomUUID()+'@example.test',crypto.randomUUID(),'Register');
  assert.notEqual(await walletId(),recipient);
  await fill('input[inputmode=decimal]','25');
  await click('Deposit demo money');
  await until("document.querySelector('.hero h1').textContent.includes('25.00')");
  await fill('input[name=recipient]','invalid');
  await click('Send payment');
  await until("document.body.innerText.includes('Please enter a valid recipient wallet ID.')");
  await fill('input[name=transfer]','10');
  await fill('input[name=recipient]',recipient);
  await click('Save recipient');
  await until("document.body.innerText.includes('QA')");
  await capture('send-payment',1440,960);
  await click('Send payment');
  await until("document.body.innerText.includes('COMPLETED')");
  await until("document.querySelector('.hero h1').textContent.includes('15.00')");
  await capture('wallet',1440,960);
  await evaluate("Array.from(document.querySelectorAll('h2')).find(x=>x.textContent==='Payments').scrollIntoView()");
  await capture('transaction-history',1440,960);
  await click('Refund');
  await until("document.body.innerText.includes('REFUNDED')");
  await until("document.querySelector('.hero h1').textContent.includes('25.00')");
  await click('Log out');
  await until("!!document.querySelector('input[type=email]')");
  console.log('PASS admin dashboard and synthetic browser journey');
  assert.deepEqual(errors,[]);
} finally {
  if(ws?.readyState===1){ws.send(JSON.stringify({id:99999,method:'Browser.close'}));ws.close();}
  else browser.kill();
}
