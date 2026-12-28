// Compare the checked-in requests to the generated local API, without sending a Postman request.
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..');
const read = file => JSON.parse(fs.readFileSync(file, 'utf8').replace(/^\uFEFF/,''));
const spec = read(process.argv[2]);
const collection = read(path.join(root, 'postman/collection.json'));
const env = read(path.join(root, 'postman/local.postman_environment.json'));
const names = new Set(env.values.map(v => v.key));
for (const v of env.values) if (/token|password|secret/i.test(v.key)) assert.equal(v.value,'');
const routes = Object.entries(spec.paths).flatMap(([route, methods]) =>
    Object.entries(methods).map(([method, op]) => ({route, method, op})));
const covered = new Set();
const scripts = item => item.event.forEach(e => new Function('pm', e.script.exec.join('\n')));
scripts(collection);
const items = collection.item.flatMap(folder => folder.item);
for (const item of items) {
    scripts(item);
    const req = item.request;
    assert.ok(req.url.startsWith('{{baseUrl}}/api/v1/'));
    for (const [,key] of JSON.stringify(req).matchAll(/\{\{(\w+)\}\}/g)) assert.ok(names.has(key),key);
    const [url,search] = req.url.slice('{{baseUrl}}'.length).split('?');
    const found = routes.find(r => r.method === req.method.toLowerCase() &&
        r.route.replace(/\{\w+\}/g,'#') === url.replace(/\{\{\w+\}\}/g,'#'));
    assert.ok(found,req.url);
    const {op,route} = found;
    covered.add(found);
    assert.ok(op.summary && op.description && op.tags.length,route);
    const pub = ['/api/v1/auth/register','/api/v1/auth/login','/api/v1/auth/refresh'].includes(route);
    assert.equal(!!op.security?.some(s => s.accessToken),!pub,route);
    const headers = new Map(req.header.map(h => [h.key,h.value]));
    assert.equal(headers.has('Authorization'),!pub,route);
    const query = new URLSearchParams(search);
    for (const key of query.keys()) assert.ok(op.parameters.some(p=>p.in==='query'&&p.name===key),key);
    for (const p of op.parameters.filter(p=>p.required)) {
        if (p.in==='header') assert.ok(headers.has(p.name),route);
        if (p.in==='query') assert.ok(query.has(p.name),route);
    }
    if(route.endsWith('/refund') && query.has('amount')) assert.ok(headers.has('Idempotency-Key'));
    assert.ok(op.parameters.some(p=>p.name==='X-Correlation-ID'),route);
    if(op.requestBody) {
        const media=op.requestBody.content['application/json'];
        const schema=spec.components.schemas[media.schema.$ref.split('/').pop()];
        const body=JSON.parse(req.body.raw);
        for (const key of schema.required||[]) assert.ok(key in body,route+' '+key);
        for (const key of Object.keys(body)) assert.ok(key in schema.properties,key);
        assert.ok(media.example,route);
    }
    const success=Object.keys(op.responses).find(code=>code.startsWith('2'));
    assert.ok(item.event.some(e=>e.script.exec.join('').includes('status('+success+')')),route);
    assert.ok(op.responses[success].headers['X-Correlation-ID']);
    const json=op.responses[success].content?.['application/json'];
    if(json) assert.ok(json.example,route);
}
assert.deepEqual(routes.filter(r=>!covered.has(r)).map(r=>r.route),[]);
console.log('PASS',items.length,'request definitions covering',routes.length,'live OpenAPI operations');
