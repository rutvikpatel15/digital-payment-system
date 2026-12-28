# Developer FAQ

**Do I need Docker, Kafka or Redis?** No. The local backend uses JDBC, PostgreSQL and database-backed workers. Distributed deployment is a different workflow.

**Do I need a database password?** The [demo](DEMO_GUIDE.md) generates one. Persistent Windows setup can require an existing PostgreSQL administrator login and role passwords.

**Why did the addresses change?** Disposable runs allocate ports. Use the latest console output. Menu browser shortcuts target persistent ports.

**Where are my credentials?** Only the interactive demo prints its temporary login. Persistent setup stores generated development settings in an ignored root .env. Never send it to another developer.

**Why is the payment pending?** HTTP 202 means a worker still needs to settle the intent. Poll GET /api/v1/payments/{id}. Keep the same key on retry and check the original result before changing the order.

**Why can I no longer cancel?** Settlement may have finished first. Inspect the state and use a refund for captured funds. A partial refund requires an amount and a new key.

**Can I install the SDK from Maven Central?** Install the repository snapshot locally using the [SDK guide](SDK_GUIDE.md).

**Why are some SDK tests skipped?** Standalone builds lack the temporary API and receiver. Use the [isolated runner](TESTING.md) for the complete suite.

**Will smoke tests keep the demo running?** No. Omit -Smoke for an interactive session and run stop-demo.bat afterward.
