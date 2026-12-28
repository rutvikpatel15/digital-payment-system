# ADR 008 · Bound Java 21 virtual-thread work

## Context

Internal and callback handlers block on JDBC and HTTP.

## Problem

Unbounded dispatch would exhaust connections.

## Decision

Use virtual-thread workers with bounded concurrency and batch limits.

## Alternatives considered

Large platform-thread pools or a fully reactive rewrite.

## Consequences

Blocking code remains readable. Connection limits and interruption-safe cleanup still matter.

## Current implementation status

Implemented. See [implementation and evidence](../CONCURRENCY.md).
