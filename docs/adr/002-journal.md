# ADR 002 · Double-entry posting

## Context

Balances alone cannot explain an adjustment.

## Problem

A compensation must leave an audit trail.

## Decision

Record equal negative and positive ledger entries under one operation ID. Reverse with a new operation.

## Alternatives considered

Overwrite a balance or edit the original transfer.

## Consequences

More rows per write and a reconciliation obligation. The immutable trigger blocks edits but cannot prove conservation by itself.

## Current implementation status

Implemented. See [implementation and evidence](../DATABASE_DESIGN.md).
