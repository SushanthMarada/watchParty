# Watch Party Platform - Stress & Load Testing Master Plan

**Document Version:** 1.0  
**Target Concurrency:** 100 Participants / Room (Max Capacity) | 1,000+ Concurrent Platform Sockets  
**System Under Test (SUT):**  
- **Watch Party Core Service:** Spring Boot 3.x (`:8080`) — REST API, Auth, MongoDB & Redis Coordination  
- **Realtime Gateway Service:** Spring WebFlux / Reactive WebSocket (`:8081`) — Netty Server, Redis Pub/Sub Listener  
- **In-Memory Cache & Broker:** Redis 7.x (`:6379`) — Playback Vectors, Device Sets, Ticket Store, Pub/Sub  
- **Persistence Store:** MongoDB 6.x (`:27017`) — Users, Rooms, Memberships, Invitations, Chat, Analytics  

---

## 1. Objectives & Performance SLA Targets

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                              STRESS TESTING SLA BENCHMARKS                             │
├────────────────────────────────────────────────────┬───────────────────────────────────┤
│ Metric                                             │ SLA Target Threshold              │
├────────────────────────────────────────────────────┼───────────────────────────────────┤
│ Max Room Participant Capacity                      │ 100 concurrent active users       │
│ Max Platform Concurrent Sockets                    │ 1,000+ active WebSocket streams   │
│ P95 Real-Time Playback Clock Drift                 │ < 100 ms (In Sync), Max < 500 ms  │
│ P95 Chat Delivery Latency                          │ < 200 ms (Target), Max < 500 ms   │
│ Playback Command Fanout (100 sockets)              │ < 50 ms                           │
│ Reaction Burst Throughput                          │ 1,000 reactions/sec/room          │
│ Handshake & Ticket Validation Latency (P99)        │ < 50 ms                           │
│ Server Error Rate (HTTP / WebSocket 5xx)           │ < 0.05% under peak load           │
│ Gateway Memory per 1,000 Sockets                   │ < 256 MB JVM Heap                 │
│ Core CPU Utilization at Peak                       │ < 60%                             │
└────────────────────────────────────────────────────┴───────────────────────────────────┘
```

---

## 2. Workload Test Profiles & Scenarios

### Profile 1: Single Room Max Capacity (100 Users)
- **Objective:** Verify a single room at full 100-participant capacity under active playback and chat.
- **Load Profile:**
  - 1 Host (Primary TV + Secondary Companion).
  - 99 Invited Participants.
  - Video stream: VOD (`sample.mp4`) / LIVE (`live_sample.mp4`).
  - Host initiates `PLAY`, `PAUSE`, and `SEEK` commands every 30 seconds.
  - 10 chat messages per second across participants.
  - Continuous emoji reaction bursts (50 RPM per user).

### Profile 2: Multi-Room Scaled Concurrency (1,000 Users across 20 Rooms)
- **Objective:** Validate Redis Pub/Sub channel isolation and Gateway reactive thread-pool scalability.
- **Load Profile:**
  - 20 concurrent rooms created simultaneously.
  - 50 participants per room (1,000 total active WebSocket sessions).
  - Independent channel traffic across `pubsub:room:rm_01:sync`, `pubsub:room:rm_02:sync`, etc.

### Profile 3: Flash Crowd / Rapid Join Ramp-Up
- **Objective:** Test ticket issuing, Redis single-use token consumption, and MongoDB connection pool concurrency.
- **Load Profile:**
  - 100 users execute `POST /join` and establish WebSocket handshakes within a **5-second window** (20 joins/sec).
  - Validates zero ticket collisions, zero `401 Unauthorized` false rejects, and fast room hydration.

### Profile 4: Reaction Storm & Pub/Sub Saturation
- **Objective:** Verify client-side 100ms aggregation efficiency and Redis counter atomic increments under heavy burst traffic.
- **Load Profile:**
  - 100 users firing 10 reactions/second each (1,000 reactions/sec aggregate).
  - Validates Redis `HINCRBY` on `room:{id}:user_reactions` and verifies sub-50ms message propagation.

### Profile 5: Host Failover Cascade Under Max Load
- **Objective:** Test 30-second failover timer accuracy and ownership broadcast to 99 participants during a live stream.
- **Load Profile:**
  - 100-user room in active playback.
  - Host Primary drops socket abruptly.
  - Verify all 99 participants receive `HOST_DISCONNECTED` and display 30s grace window.
  - At $t=30s$, verify secondary device is auto-promoted to Primary, broadcasts `HOST_UPDATED`, and all 99 clients resume seamlessly.

### Profile 6: 500ms SLA Boundary & Injected Clock Drift Matrix Verification
- **Objective:** Validate strict enforcement of the **<500ms P95 latency SLA** for chat and verify the Adaptive Drift Matrix when synthetic clock drift crosses boundary thresholds.
- **Load & Boundary Profiles:**
  1. **Chat Delivery Latency SLA Verification:** Measures P50, P90, P95, and P99 latency across concurrent participants under heavy load, asserting $\text{P95} \le 500.0\text{ms}$.
  2. **Injected Simulated Drift Checks:**
     - **$\text{Drift} = +42.0\text{ms}$:** Verified as `IN_SYNC` ($1.00\times$ normal rate, within boundary).
     - **$\text{Drift} = +320.0\text{ms}$:** Verified as `MICRO_ADJUST` ($0.95\times$ deceleration rate, within 100–500ms boundary).
     - **$\text{Drift} = -280.0\text{ms}$:** Verified as `MICRO_ADJUST` ($1.05\times$ acceleration rate, within 100–500ms boundary).
     - **$\text{Drift} = +750.0\text{ms}$:** Verified as `HARD_SEEK` (**500ms Boundary Crossed** $\rightarrow$ triggers hard playhead snap).
     - **$\text{Drift} = +1500.0\text{ms}$:** Verified as `HARD_SEEK` (**Extreme Drift Breach** $\rightarrow$ triggers hard playhead snap).

---

## 3. Stress Test Architecture & Execution Tooling

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                          DISTRIBUTED STRESS TEST TOPOLOGY                              │
├────────────────────────────────────────────────────────────────────────────────────────┤
│                                                                                        │
│   [ Asyncio Load Runner / k6 ] ➔ Simulates 100-1,000 Headless Virtual Browsers         │
│          │                                                                             │
│          ├───────────────────────┬────────────────────────┐                            │
│          │ REST Handshake        │ WebSockets (:8081)     │ REST Telemetry             │
│          ▼                       ▼                        ▼                            │
│   [ WatchParty Core ]   [ Realtime Gateway ]   [ Prometheus / Metrics ]                │
│          │                       │                        ▲                            │
│          ├───────────────────────┼────────────────────────┤                            │
│          ▼                       ▼                        │                            │
│   [ MongoDB 6.x ]         [ Redis 7.x ] ──────────────────┘                            │
│   (Collections)           (State / PubSub)                                             │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

---

## 4. Automated Stress Test Runner (`scripts/stress_test_runner.py`)

A high-concurrency Python AsyncIO stress testing tool is provided in `scripts/stress_test_runner.py`.

### How to Run:
```bash
# Install async WebSocket client library
pip3 install websockets aiohttp

# Run 100-Participant Single Room Stress Test
python3 scripts/stress_test_runner.py --rooms 1 --users-per-room 100 --duration 60

# Run 1,000-User Multi-Room Scale Test (20 Rooms x 50 Users)
python3 scripts/stress_test_runner.py --rooms 20 --users-per-room 50 --duration 120
```

---

## 5. Monitoring & Metric Collection Points

1. **Spring Boot Actuator Prometheus:**
   - Endpoint: `http://localhost:8080/actuator/prometheus` and `http://localhost:8081/actuator/prometheus`.
   - Key Metrics: `jvm_gc_pause_seconds_max`, `jvm_memory_used_bytes`, `http_server_requests_seconds_max`.
2. **Redis Real-Time Telemetry:**
   ```bash
   redis-cli info stats
   redis-cli info memory
   redis-cli info clients
   ```
3. **MongoDB Connection Pool & Profiling:**
   ```javascript
   db.serverStatus().connections;
   db.room_analytics.find().sort({ endedAt: -1 }).limit(5);
   ```

---

## 6. Failure Modes & Bottleneck Mitigation Matrix

| Potential Bottleneck | Indicator | Mitigation Strategy |
| :--- | :--- | :--- |
| **WebSocket Event Loop Starvation** | Fanout latency > 100ms | Configure Netty worker threads: `-Dreactor.netty.ioWorkerCount=16`. |
| **Redis Pub/Sub Slow Consumers** | Pub/Sub buffer growth | Gateway uses reactive non-blocking buffer `onBackpressureDrop`. |
| **MongoDB Connection Exhaustion** | REST connection timeouts | Connection pool size set to `maxSize=200` with 10s timeout. |
| **Client-Side Reaction Overload** | Browser UI frame drop | Client-side 100ms aggregation window compresses $100\times$ emoji taps into single batched frames. |
| **Ticket Expiry Race Condition** | 401 on WebSocket handshake | Single-use tickets expire in 60s, providing ample window for multi-tab handshakes. |
