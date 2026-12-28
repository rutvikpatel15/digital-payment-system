# ADR 001 · PostgreSQL as posting authority

## Context

Wallet, transfer and journal records change together.

## Problem

A partial commit would leave contradictory balances.

## Decision

Use PostgreSQL 18 with Flyway, constraints and row locks.

## Alternatives considered

Document store with conditional transactions or separate stores per aggregate.

## Consequences

One rollback boundary simplifies reconciliation. Primary availability and connection budgets constrain throughput.

## Current implementation status

Implemented. See [implementation and evidence](../DATABASE_DESIGN.md).
