# Resume points

- Implemented wallet transfers, partial refunds, dispute resolution and paired ledger entries using Spring JDBC and PostgreSQL.
- Ordered wallet locks by UUID to serialize competing debits and checked daily spend under lock.
- Validated the application with 39 passing Java tests and 12 frontend tests, measuring 95.28% line and 81.82% branch coverage in local-backend.
- Measured 141.82 operations/s in a local PostgreSQL benchmark with 500 operations and up to 100 concurrent tasks.
