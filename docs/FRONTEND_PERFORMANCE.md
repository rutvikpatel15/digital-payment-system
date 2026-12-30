# Frontend performance

The previous entry imported the dashboard and Recharts at startup. [The shell](../frontend/src/main.tsx) now defers the authenticated [workspace](../frontend/src/Workspace.tsx). The chart loads when ledger data exists. Operations and webhook management have separate imports. No chunk warning thresholds changed.

## Local measurements

Both Vite builds used the same npm ci installation with the Phase 13 lockfile. The comparison used the frontend sources at e15bc99 from Git via a temporary read-only Vite loader and the current working tree. Sizes are bytes from the emitted JS files, with gzip measured independently per file.

| Resource | Minified | Gzip |
| --- | ---: | ---: |
| Previous single entry | 925,536 | 283,174 |
| New entry | 460,946 | 147,282 |
| Workspace | 20,393 | 6,602 |
| Activity chart | 5,211 | 2,227 |
| Shared chart library | 418,455 | 121,492 |
| Operations | 2,952 | 1,247 |
| Webhooks | 3,809 | 1,573 |
| All new JS | 911,766 | 280,423 |

Initial JS decreased 50.2% uncompressed and 48.0% gzipped. Opening a populated overview adds 444,059 uncompressed bytes across the workspace and chart modules. A chart-heavy session still approaches the old total. Compare initial network traffic separately from total output.

## Repeat the check

Run `npm.cmd --prefix frontend run build`. Serve frontend/dist on loopback. Use a fresh browser context for each visit. Inspect the resource list at login, then check the bars with a funded synthetic wallet in [the demo](DEMO_GUIDE.md). Run `npm.cmd --prefix frontend run coverage` for the regression suite.

The paired local Vite builds took 13.40 and 7.42 seconds respectively. The read-only baseline loader adds overhead. Build times exclude TypeScript and vary with system load. Five fresh Edge contexts per build fetched just the entry JS before login. Time from navigation start until browser automation observed the Log in button was 324, 262, 225, 200 and 246 ms before and 221, 200, 187, 195 and 181 ms after. Medians were 246 and 195 ms. This is a loopback observation including automation overhead. It does not measure customer network performance or Core Web Vitals.

The isolated demo rendered the funded chart in a fresh Edge session. Pending and empty states remain available without a chart. The workspace error boundary offers reload after a chunk failure. Future work can isolate chart import failures to the activity panel and measure slower devices.
