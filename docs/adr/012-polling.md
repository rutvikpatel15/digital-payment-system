# ADR 012 · Retain the default poll delay

## Context

Settlement and acceptance have different latency budgets.

## Problem

Faster polling improved completion but increased process CPU and acceptance P95 at ten clients.

## Decision

Keep 1,500 ms as the internal default and 200 ms as an experiment.

## Alternatives considered

Always poll at 200 ms or introduce broker wakeups.

## Consequences

Default settlement waits longer. Revisit with sustained mixed traffic and idle CPU measurements.

## Current implementation status

Implemented. See [implementation and evidence](../PERFORMANCE_TUNING.md).
