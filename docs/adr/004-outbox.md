# ADR 004 · Commit intent and work together

## Context

Payment acceptance initiates asynchronous work.

## Problem

A crash between writing payment and publishing work would strand the order.

## Decision

Insert payment.request alongside PENDING. Create webhook events through database triggers.

## Alternatives considered

Publish before commit or emit only from an in-memory listener.

## Consequences

A failed transaction leaks no committed event. Durable work requires polling and duplicate handling.

## Current implementation status

Implemented. See [implementation and evidence](../PAYMENT_FLOWS.md).
