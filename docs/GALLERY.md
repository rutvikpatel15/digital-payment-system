# Flow screen gallery

These Edge captures use one disposable demo and synthetic funds. Desktop images are 1440 × 940. No signing secrets or passwords were entered in the captured forms.

![Dashboard after a deposit, transfer, tracked payment and partial refund](images/flow-overview.png)

## Open a wallet

[Sign in](images/flow-login.png) · [Register](images/flow-register.png) · [Wallet and reconciliation](images/flow-wallet.png) · [Saved beneficiaries](images/flow-beneficiaries.png)

## Send and track money

[Amount and method](images/flow-send.png) · [Review](images/flow-review.png) · [Completed payment](images/flow-success.png) · [Transaction history](images/flow-history.png) · [Ledger detail](images/flow-details.png) · [Partial refund](images/flow-refund.png)

## Preferences and integrations

[Webhook subscriptions](images/flow-webhooks.png) · [Dark dashboard](images/flow-dark.png) · [Mobile at 390 px](images/flow-mobile.png) · [Tablet at 768 px](images/flow-tablet.png)

## Reproduce

Start [the isolated demo](DEMO_GUIDE.md). Open its printed URL in a fresh profile. Capture the authentication screens before entering any values. Register a synthetic customer. Deposit ₹15,400 and save the printed recipient. Send ₹200 as a direct transfer and ₹540.50 as a tracked payment. Wait for completion before downloading the PDF. Open Transactions and refund ₹40.50. The overview should show ₹14,700 if there were no other movements. Stop with `stop-demo.bat`.

The images above use customer privileges. The [older administration image](screenshots/admin-dashboard.png) and [receipt image](screenshots/payment-receipt.png) predate this design.

## Operations

![Operations with a synthetic administrator, queue counts, refund records and ledger checks](images/flow-operations.png)

Captured in Edge against an isolated PostgreSQL 18 fixture with a synthetic administrator. The chart was empty after both payments were fully refunded. No production administrator or external receiver was involved.
