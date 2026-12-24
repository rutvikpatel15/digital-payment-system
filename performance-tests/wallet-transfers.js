import http from 'k6/http';
import { check } from 'k6';

export const options = { stages: [{ duration: '30s', target: 10 }, { duration: '30s', target: 50 }, { duration: '30s', target: 100 }, { duration: '30s', target: 0 }] };
const base = __ENV.API_BASE_URL || 'http://localhost:8083';
export default function () {
  const source = __ENV.SOURCE_WALLET;
  const destination = __ENV.DESTINATION_WALLET;
  if (!source || !destination) throw new Error('Set SOURCE_WALLET and DESTINATION_WALLET to synthetic demo wallets');
  const key = `${__VU}-${__ITER}-${Date.now()}`;
  const response = http.post(`${base}/api/v1/wallets/transfers`, JSON.stringify({ sourceWallet: source, destinationWallet: destination, amount: 0.01 }), { headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key } });
  check(response, { 'transfer succeeds or balance exhausted': r => r.status === 200 || r.status === 400 });
}
