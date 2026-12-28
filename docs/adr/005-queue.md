# ADR 005 · Database-backed payment queue

## Context

The reference setup needs no broker.

## Problem

Multiple workers must recover abandoned jobs safely.

## Decision

Use SKIP LOCKED, claim tokens, leases and conditional completion.

## Alternatives considered

In-memory executors alone or a dedicated broker.

## Consequences

Operational simplicity trades against database polling traffic and lack of strict FIFO.

## Current implementation status

Implemented. See [implementation and evidence](../DISTRIBUTED_SYSTEMS.md).
