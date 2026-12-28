# ADR 003 · Idempotent financial operations

## Context

HTTP responses can disappear after commit.

## Problem

A fresh order key could cause a second deduction.

## Decision

Lock the key, compare stored intent and enforce uniqueness. Refund keys include payment scope.

## Alternatives considered

Client-only retry guards or an expiring cache.

## Consequences

Durable replay supports ambiguous retries. Callers must retain keys and avoid cross-intent reuse.

## Current implementation status

Implemented. See [implementation and evidence](../LOW_LEVEL_DESIGN.md).
