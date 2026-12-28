# ADR 011 · Separate local and distributed modes

## Context

Contributors need repeatable checkout without a broker.

## Problem

Local cross-service dependencies complicate setup and rollback.

## Decision

Run the integrated Spring application by default. Keep separate service modules as optional examples.

## Alternatives considered

Require the distributed stack or remove the service modules.

## Consequences

Local results do not validate service authentication parity or distributed recovery.

## Current implementation status

Implemented with optional distributed modules. See [implementation and evidence](../HIGH_LEVEL_DESIGN.md).
