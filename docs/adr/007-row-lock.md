# ADR 007 · Use FOR NO KEY UPDATE

## Context

The five-client run exposed a foreign-key lock conflict.

## Problem

FOR UPDATE conflicts with KEY SHARE even though wallet identity is unchanged.

## Decision

Use FOR NO KEY UPDATE for balance writers while retaining payment locks.

## Alternatives considered

Retry all deadlocks without removing the conflict or serialize all payments.

## Consequences

References can be checked concurrently. Changing referenced keys would require revisiting this reasoning.

## Current implementation status

Implemented. See [implementation and evidence](../DATABASE_OPTIMIZATION.md).
