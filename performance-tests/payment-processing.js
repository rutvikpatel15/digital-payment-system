import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = { stages: [{ duration: '30s', target: 10 }, { duration: '30s', target: 50 }, { duration: '30s', target: 100 }, { duration: '30s', target: 0 }] };
const base = __ENV.API_BASE_URL || 'http://localhost:8181';
export default function () {
  if (!__ENV.SOURCE_WALLET || !__ENV.DESTINATION_WALLET) throw new Error('Set synthetic SOURCE_WALLET and DESTINATION_WALLET');
  if (!__ENV.ACCESS_TOKEN) throw new Error('Provide a synthetic customer ACCESS_TOKEN in the local environment');
  const authorization = 'Bearer ' + __ENV.ACCESS_TOKEN;
  const response = http.post(`${base}/api/v1/payments`, JSON.stringify({ sourceWallet: __ENV.SOURCE_WALLET, destinationWallet: __ENV.DESTINATION_WALLET, amount: 0.01 }), { headers: { Authorization: authorization, 'Content-Type': 'application/json', 'Idempotency-Key': `${__VU}-${__ITER}-${Date.now()}` } });
  if (!check(response, { 'payment accepted': result => result.status === 202 })) return;
  const id = response.json('id');
  let status;
  for (let attempt = 0; attempt < 60; attempt++) {
    sleep(1);
    const poll = http.get(base + '/api/v1/payments/' + id, { headers: { Authorization: authorization } });
    if (poll.status !== 200) break;
    status = poll.json('status');
    if (status !== 'PENDING') break;
  }
  check(status, { 'payment settled': value => value === 'COMPLETED' });
}
