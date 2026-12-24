# Event catalog

 | Topic | Producer | Consumer | Payload |
 | --- | --- | --- | --- |
 | `wallet.transfer.completed` | Wallet outbox relay | NotificationService | transferId |
| `wallet.deposit.completed` | Wallet outbox relay | NotificationService | depositId |

 Outbox insert and business state update share a PostgreSQL transaction. The scheduled relay sends at least once; consumers deduplicate by event key in PostgreSQL. Retry topic and dead letter handling remain incomplete.
