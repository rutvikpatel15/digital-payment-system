# ADR 006 · Order wallet locks

## Context

Opposite transfers touch the same pair.

## Problem

Locking the sender first in each request creates an avoidable cycle.

## Decision

Acquire both rows by Java UUID ordering, then read daily spend.

## Alternatives considered

Global serialization or optimistic retries.

## Consequences

Unrelated wallets can progress independently. Every writer must follow the same order.

## Current implementation status

Implemented. See [implementation and evidence](../CONCURRENCY.md).
