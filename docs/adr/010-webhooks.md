# ADR 010 · Signed callbacks and per-delivery history

## Context

Receivers may acknowledge late or be unavailable.

## Problem

Remote HTTP must not keep a posting transaction open.

## Decision

Persist logical events and subscription deliveries. Claim, sign and send outside the transaction, then finish conditionally.

## Alternatives considered

Inline synchronous callbacks or volatile fire-and-forget.

## Consequences

Receiver deduplication and secret lifecycle are required. Attempt history enables diagnosis.

## Current implementation status

Implemented. See [implementation and evidence](../WEBHOOKS.md).
