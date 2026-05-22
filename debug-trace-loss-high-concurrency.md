# Debug Session: trace-loss-high-concurrency

## Session Info
- **Session ID**: trace-loss-high-concurrency
- **Created**: 2026-05-22
- **Status**: [OPEN]
- **Bug**: SkyWalking high concurrency trace segment loss

## Symptoms
- Agent successfully reported segment, but OAP did not write to storage
- Logs occasionally show "queue full" or "consumer lag"

## Hypotheses (Falsifiable)

### H1: Agent-side buffer overflow
- **Observation Point**: `gRPCReporter` / `Buffer` implementation in agent
- **Falsifiable**: If buffer overflow causes data drop, we should see metrics showing buffer full condition

### H2: gRPC flow control backpressure failure
- **Observation Point**: gRPC stream write behavior under backpressure
- **Falsifiable**: If gRPC doesn't properly handle backpressure, send buffer will grow indefinitely

### H3: OAP-side queue overflow (Kafka/RocketMQ)
- **Observation Point**: `ReceiverGroup` queue capacity
- **Falsifiable**: If queue is full and producer blocks/throws, messages will be lost

### H4: Consumer lag causing offset commit issues
- **Observation Point**: Consumer processing speed vs. produce speed
- **Falsifiable**: If consumer can't keep up, messages may be committed without processing

### H5: JDBC batch insert failure without retry
- **Observation Point**: `JDBCBatchDAO` error handling
- **Falsifiable**: If batch insert fails but no retry mechanism, data is lost

## Analysis Progress

### Step 1: Codebase Architecture Analysis
- [x] Identify key components
- [ ] Analyze data flow paths

### Step 2: Root Cause Analysis
- [ ] H1: Agent buffer analysis
- [ ] H2: gRPC backpressure analysis
- [ ] H3: Queue overflow analysis
- [ ] H4: Consumer lag analysis
- [ ] H5: JDBC error handling analysis

### Step 3: Fix Proposal
- [ ] Pending

## Evidence Log
