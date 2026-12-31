# Flow web client

Run [the isolated demo](DEMO_GUIDE.md) to try the [customer journey](GALLERY.md). Use only synthetic accounts. The ordinary local app uses port 5181 and API port 8181. The demo assigns its own ports. Keep VITE_API_BASE_URL pointed at the intended local origin without the API path.

## Navigation and data

- [The shell](../frontend/src/main.tsx) owns navigation, error recovery and theme. [Authentication](../frontend/src/AuthPanel.tsx) holds tokens in memory, refreshes the session and clears the query cache through the shell on sign-out. Reloading requires login.
- [Workspace](../frontend/src/Workspace.tsx) opens the owner's wallet and shares cached requests. The overview shows five matching ledger rows, up to four saved contacts and activity from up to 20 entries. Hiding the balance masks the headline only.
- [Send](../frontend/src/Journey.tsx) validates a distinct recipient UUID and positive decimal amount. Direct transfer posts immediately on confirmation. Tracked payment acceptance starts status lookup. Only a completed status unlocks the success screen. After a lost response, reopen the wallet under the same identity. Use Recover payment or Check payment status. The server retains a single checkout per wallet across reloads, browser restarts and tabs. The UI does not store payment details or keys in browser storage.
- [History](../frontend/src/History.tsx) sends dates and reference filters to the server. Entry direction and sorting apply to the loaded 25-row page. Payment status and counts apply to a separate 10-row page. A full page allows checking the next page because responses have no total count. Export downloads the ledger independently of filters.
- Refund a specified amount or leave it blank for the remaining balance. Payment details and the refund dialog load paginated server receipts and whole-payment totals. A short screen-local list also confirms refunds made during the visit. Beneficiary deletion requires confirmation and only removes the saved shortcut.
- [Operations](../frontend/src/Admin.tsx) is restricted to administrators. Queue metrics are aggregates. [Webhooks](../frontend/src/Webhooks.tsx) supports allowlisted endpoints, one-time secret display, delivery attempts and enabled subscription dead-letter retries. Never capture a secret screen.

## Checks

Run `npm.cmd --prefix frontend ci`, then `npm.cmd --prefix frontend run lint`, `npm.cmd --prefix frontend run coverage` and `npm.cmd --prefix frontend run build`. Open the generated coverage index in frontend/coverage. Use [local verification](CI_CD.md) for the full stack.

[Design](DESIGN_SYSTEM.md) · [Accessibility](ACCESSIBILITY.md) · [Performance](FRONTEND_PERFORMANCE.md)

The [checkout contract](API_GUIDE.md) preserves HTTP 202. A recovered preparation needs an explicit same-key retry. If another tab has claimed the wallet, close the dialog and inspect the recorded intent. A completed transaction remains visible until replaced. Direct transfers, deposits and refund requests do not participate in the tracked checkout slot. Reconcile their history before retrying a lost response.

### Resolving a preparation

On Overview, inspect the recipient and amount before selecting **Recover payment**. A retry uses the current key. **Retire checkout** requires a second confirmation and only appears for PREPARED. After any uncertain retirement response, close and refresh before continuing. Accepted payments remain trackable. See the [API contract](API_GUIDE.md).
