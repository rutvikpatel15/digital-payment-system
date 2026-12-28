# A customer checkout in the Windows demo

These 1440 × 900 Edge screenshots show an isolated session using synthetic data. Each run generates different IDs.

## Sign in or register

![Shared form with login and registration actions](images/account.png)

## Check the wallet

![Customer wallet after the demo funding and refund sequence](images/wallet.png)

## Prepare a payment

![Send money form with the demo recipient and INR 10 entered](images/send.png)

## Inspect the statement

![Account statement after a simulated payment](images/history.png)

## Find refund actions

![Payments list with the completed payment and refund action](images/refund.png)

## Reproduce

Run [the disposable demo](DEMO_GUIDE.md). Open the printed frontend in a fresh browser profile. Capture the empty form before entering temporary credentials. After login scroll to the wallet, enter the printed recipient and 10, confirm Send payment and wait for completion. Scroll to Account statement and Payments. Keep credentials outside the frame. Stop the demo with `stop-demo.bat`.

Earlier repository images show [the PDF receipt](screenshots/payment-receipt.png), [administration](screenshots/admin-dashboard.png), [mobile](screenshots/mobile-view.png) and [tablet](screenshots/tablet.png). These are historical references. The current capture used a customer account. For reconciliation use the authorized administrator Ledger checks panel in a dedicated development environment. Manage webhook subscriptions through [the API](WEBHOOKS.md).
