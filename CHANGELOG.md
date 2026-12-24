# Changelog

## 24 December 2026

Verified distinct sender and receiver accounts, paired ledger amounts, duplicate payment replay, transaction filtering, a rejected dispute, partial and full refunds, receipt PDF and CSV export. A nonexistent recipient returned the expected HTTP 404 and a readable message.

## Local Windows update, 21 December 2026

 
 WalletController creates a PENDING payment and a payment.request event in one transaction. The worker locks the payment and both wallets in Java UUID order. MoneyPolicy checks scale, available funds and the daily total. Each transfer inserts opposite ledger amounts. A full refund uses a new reverse transfer and requires available recipient funds.
 
 LocalEvents now handles durable delivery using leases. The React client uses the signed-in account, shows queue and business metrics to admins and downloads PDFs. PowerShell 5.1 generated secrets successfully and a simulated rerun preserved the credential file. No live password changes were attempted. 9 selected JUnit tests passed offline. The local runtime has 34 mapped HTTP methods and 19 table definitions.
 
 Both package registries refused TCP connections in this session. No .env or administrator credentials were available. Run setup-local.bat with registry access and the hidden prompt, then verify the live application. Refund approval, comprehensive account administration and failure injection remain open. See [test report](TEST_REPORT.md). Older entries below describe earlier work and the optional service modules.
 
 # Changelog

## Unreleased

- Implemented service APIs, gateway JWT validation, wallet ledger and payment flows, Kafka outbox notifications, local monitoring, and connected React screens. The service modules now compile. Their optional deployment stack has not been run.

## 2026-12-23

- Repaired the Windows launcher, added lifecycle commands and aligned local ports 8181 and 5181.
- Fixed preflight handling and added credential, authorization, queue recovery, browser and HTTP regression checks.
- Corrected Vite package parsing and verified partial refund replay and dispute approval.
- Recorded measured local coverage, load timings, screenshots and limitations.
