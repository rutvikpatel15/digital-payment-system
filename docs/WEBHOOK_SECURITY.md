# Webhook security

## Sender configuration

The default configuration has no signing key or allowed destinations. No HTTP dispatch occurs until a key is configured. Financial transactions still record logical events. Provide the following through the backend process environment.

| Variable | Purpose |
|---|---|
| WEBHOOK_MASTER_KEY | Dedicated, stable, high-entropy key. Use at least 32 random bytes encoded as Base64. The application checks a minimum of 32 UTF-8 bytes. |
| WEBHOOK_DESTINATIONS | Comma-separated exact allowed URLs including paths. No wildcard or prefix matching. |
| WEBHOOK_TEST_LOOPBACK | Default false. Only the isolated test profile without local or prod accepts true. The isolated runner sets this automatically. |

Keep the master key in a secret manager. Do not reuse JWT keys. Do not place it in source control, URLs or command-line arguments. All replicas must share it. The master key derives a distinct Base64url signing secret using HMAC-SHA256 over a versioned context containing the subscription UUID and a randomly generated database key version. Only the version is stored. Rotating the master key changes all derived secrets. Coordinate this as a separate migration with receivers.

Use an authenticated TLS channel for management outside the loopback demo. The returned secret is visible only on creation, replacement and rotation. Store it directly in a protected receiver configuration. Never log authorization headers, signing keys, raw payloads or complete subscription responses. Signature checks operate on the printable secret's UTF-8 bytes without Base64 decoding.

## Destination restrictions

The normal policy permits exact HTTPS URLs with a public numeric IPv4 address, default port or 443 and a simple absolute path containing letters, digits, underscores, slashes and hyphens. The TLS certificate must validate for that IP. Hostnames, IPv6, user information, fragments, query strings, encoded path escapes, redirects and proxies are unsupported. The literal address policy avoids DNS rebinding. Loopback, private, link-local, shared address, multicast and other special ranges are rejected. Registration, replacement and each send enforce the policy. Operators must restrict egress at the network boundary too, particularly when public addresses are routed internally.

The isolated test policy permits only an exact allowlisted HTTP URL on 127.0.0.1 with a nonprivileged port. It disables the external HTTPS mode. Run [the isolated script](WEBHOOKS.md) for demonstrations. All accounts share the operator allowlist. Approve only receivers trusted to handle the simulated data. Ownership checks use the JWT subject on management operations.

## Verification and replay defense

Each attempt includes Webhook-Timestamp in Unix seconds and Webhook-Signature with v1= followed by 64 lowercase hexadecimal characters. The authenticated message is the ASCII decimal timestamp, a single dot and the original JSON bytes concatenated. The sender uses HMAC-SHA256. Never parse and reserialize JSON before checking the MAC.

```java
import com.rutvik.payment.sdk.WebhookVerifier;

class PaymentInbox {
    private final WebhookVerifier verifier =
        new WebhookVerifier(System.getenv("RECEIVER_WEBHOOK_SECRET"));
    private final java.util.Set<java.util.UUID> processed =
        java.util.concurrent.ConcurrentHashMap.newKeySet();

    int accept(byte[] originalBody, String timestamp, String signature) {
        try {
            var event = verifier.verify(originalBody, timestamp, signature);
            if (processed.add(event.id())) {
                System.out.println("Accepted " + event.type() + " " + event.id());
            }
            return 204;
        } catch (SecurityException | IllegalArgumentException invalid) {
            return 401;
        }
    }
}
```

The SDK rejects malformed signatures and clock offsets greater than 300 seconds, verifies with MessageDigest.isEqual and parses the authenticated version 1 event. Keep clocks synchronized. The time window alone does not stop replay within five minutes. The example uses process memory for demonstration. For durable replay protection, insert the signed event ID into an inbox table with a unique key and apply the business effect in the same local transaction. Return 2xx after commit, including for previously committed duplicates. Retain inbox IDs across restarts and the full manual redelivery horizon.

## Rotation

Pause delivery if the receiver needs a maintenance window. Events during a disabled interval are not queued. Call the rotate endpoint, install the returned secret in the receiver and enable delivery. Outstanding attempts can still carry the old signature. New claims use the new key. Investigate and redeliver failed attempts from the [recovery guide](WEBHOOK_RECOVERY.md). If a response carrying a new secret is lost, rotate again. Deleting a subscription removes its attempts and deliveries. Logical event records remain in the outbox.
