# Real-Time Live Watch Party Platform

A production-grade, distributed real-time Watch Party Platform built with **Java 17/21**, **Spring Boot 3.x**, **Lombok**, **Spring WebFlux / Reactor Netty (Realtime Gateway)**, **Spring MVC (Watch Party Core)**, **MongoDB 7**, and **Redis 7**.

---

## 1. Architectural Overview & Service Boundaries

The platform consists of two independently deployable microservices, a shared contracts module, and an interactive web interface:

```
                                  [ Client Layer ]
              (Web Browser / Mobile iOS-Android / Smart TV App)
                                        │
                ┌───────────────────────┴───────────────────────┐
                │ HTTPS (REST API)                              │ WSS (WebSockets)
                ▼                                               ▼
+─────────────────────────────────+             +─────────────────────────────────+
|      Watch Party Core           |             |    Realtime Gateway             |
|   (Spring Boot MVC :8080)       |             |  (Spring WebFlux/Netty :8081)   |
|                                 |             |                                 |
| - User Signup, Login & Me Auth  |             | - Edge WebSocket Termination    |
| - Room Lifecycle & Deep Links   |             | - 60s Single-Use Ticket Auth    |
| - Binary Subscription Gate      |             | - NTP Ping / Pong Latency Check |
| - VOD & LIVE Stream Dispatch    |             | - Multi-device Socket Registry  |
| - Epoch-Offset Sync Engine      |             | - Frame Multiplexing & Routing  |
| - Host 30s Grace Failover Mach. |             | - Token Bucket Rate Limiting    |
| - Durable MongoDB Chat Store    |             |   (1 message per 2 seconds)     |
| - Read-Only Admin Telemetry     |             |                                 |
+─────────────────────────────────+             +─────────────────────────────────+
        │                 │                                     ▲
        │                 │ (State & Pub/Sub)                   │ (Subscribed Events)
        │ (Durable Data)  └─────────────────┬───────────────────┘
        ▼                                   ▼
+───────────────────────+       +─────────────────────────────────────────────────+
|     MongoDB 7         |       |                    Redis 7                      |
| - users               |       | - room:{id}:state (HASH: offset, epoch, host)   |
| - rooms               |       | - room:{id}:devices:{uid} (SET: active devices) |
| - room_participants   |       | - pubsub:room:{id}:sync (Pub/Sub Sync Ticks)    |
| - chat_messages       |       | - pubsub:room:{id}:chat (Pub/Sub Chat/React)    |
| - room_invitations    |       | - ticket:{token} (String Single-Use WS Tickets) |
| - room_analytics      |       +─────────────────────────────────────────────────+
+───────────────────────+
```

---

## 2. Key Architectural Highlights

1. **Multiplexed Single WebSocket per Client (Option B Architecture)**:
   - A single connection per client handles all bidirectional events (`NTP_PING`, `PLAYBACK_COMMAND`, `CHAT_MESSAGE`, `LIVE_REACTION`, and `LEAVE_ROOM`).
2. **Epoch-Offset Synchronization Vector with $\pm 10\text{s}$ Skip**:
   - Clients compute the target playhead locally at 60 FPS: $\text{Target} = \text{anchorOffset} + (T_{\text{now}} - \text{anchorEpoch}) \times \text{playbackRate}$.
   - **3-Tier Adaptive Drift Matrix:**
     - $\le 100\text{ ms}$: `IN_SYNC` ($1.0\times$ rate)
     - $100\text{ ms} - 500\text{ ms}$: `MICRO_ADJUST` ($0.95\times$ or $1.05\times$ speed catch-up)
     - $> 500\text{ ms}$: `HARD_SEEK` (instant playhead snap)
   - Host VOD controls include **`▶ Play`**, **`⏸ Pause`**, **`⏪ -10s`**, **`⏩ +10s`**, and variable playback rates ($0.75\times$ to $2.0\times$).
3. **Host Disconnect & 30-Second Grace Failover State Machine**:
   - Primary host disconnect immediately pauses video (`PAUSED_DISCONNECTED`) and triggers a 30s countdown.
   - If the host's secondary device is present, it is auto-promoted to Primary Host.
   - If the host fails to reconnect within 30 seconds, the room is **terminated (`ROOM_TERMINATED`)** and post-session analytics are persisted. Participants are never promoted to host.
4. **Ownership Epoch Fencing**:
   - Every playback command requires matching the authoritative `ownership_epoch`. Stale host commands are rejected with `StaleFencingTokenException` (`ERR_STALE_OWNERSHIP_EPOCH`).
5. **Token Bucket Rate Limiting**:
   - Enforces **1 message per 2 seconds** per WebSocket session in production (`capacity=1`, `refill-rate=0.5`). Configurable via environment variables — see §5 for local testing overrides.
6. **Binary Subscription Gate**:
   - Categorizes users into `SUBSCRIBED` (full host access) and `UNSUBSCRIBED` (participant access). Non-subscribers are blocked from creating rooms with `ERR_SUBSCRIPTION_REQUIRED`.

---

## 3. Prerequisites

- **Java 17** or **Java 21**
- **Apache Maven 3.9+**
- **MongoDB 7.0+** (port `27017`)
- **Redis 7.0+** (port `6379`)
- **Python 3.9+** (optional, for automated test suites)
  - `pip install websockets aiohttp playwright`

---

## 4. Quick Start & Execution

### Option A: Using the Automated Startup Scripts (Recommended)

Start databases (if using Homebrew) and both microservices in the background:
```bash
./start.sh
```

Stop both microservices and databases:
```bash
./stop.sh
```

Logs are streamed to `logs/core.log` and `logs/gateway.log`.

---

### Option B: Running with Docker & Maven Manually

1. **Start MongoDB and Redis Containers:**
   ```bash
   docker-compose up -d
   ```

2. **Build and Install Shared Contracts:**
   ```bash
   mvn clean install -DskipTests
   ```

3. **Start Watch Party Core Service (`:8080`):**
   ```bash
   cd watchparty-core
   mvn spring-boot:run
   ```

4. **Start Watch Party Realtime Gateway (`:8081`):**
   ```bash
   cd watchparty-gateway
   mvn spring-boot:run
   ```

5. **Open the Web UI:**
   - Open `http://localhost:8080/index.html` in your browser.
   - Or open `ui/index.html` directly.

---

## 5. Rate Limiting Configuration

The Realtime Gateway enforces a **Token Bucket** rate limit per WebSocket session on all inbound frames (chat messages and live reactions). The limit is fully configurable via environment variables without code changes.

### How the Token Bucket Works

| Parameter | Description |
|---|---|
| **`capacity`** | Maximum burst — the number of tokens a session starts with and can accumulate up to. |
| **`refill-rate`** | Tokens added per second. `0.5` means one new token every 2 seconds at steady state. |

A message is allowed when at least 1 token is available; it consumes one token. When the bucket is empty the message is **silently dropped** at the gateway (the Core service and MongoDB are never hit).

### Local Development / Test Mode (lenient)

When running automated test suites or manually exploring the UI, the strict 2-second gap makes rapid testing awkward. Override the limits for the gateway process only:

```bash
# Start the gateway with a relaxed limit: burst of 10, sustained 5 msgs/sec
WATCHPARTY_RATELIMIT_CAPACITY=10 WATCHPARTY_RATELIMIT_REFILL_RATE=5 \
  mvn -pl watchparty-gateway spring-boot:run
```

Or add a local `.env`-style export before running `./start.sh`:

```bash
export WATCHPARTY_RATELIMIT_CAPACITY=10
export WATCHPARTY_RATELIMIT_REFILL_RATE=5
./start.sh
```

| Setting | `capacity` | `refill-rate` | Effective limit |
|---|---|---|---|
| **Local / test** | `10` | `5` | Burst 10, then 1 message per 200 ms |
| **Default (production)** | `1` | `0.5` | Burst 1, then 1 message per 2 seconds |

### Production Values (default, no env vars needed)

The defaults in `watchparty-gateway/src/main/resources/application.yml` already target production:

```yaml
watchparty:
  ratelimit:
    capacity: ${WATCHPARTY_RATELIMIT_CAPACITY:1}      # burst of 1
    refill-rate: ${WATCHPARTY_RATELIMIT_REFILL_RATE:0.5}  # 1 msg / 2 s
```

These defaults apply whenever the env vars are absent, so no extra configuration is needed in a production deployment.

> **Note on the stress test runner:** `scripts/stress_test_runner.py` sends chat messages in coordinated bursts across many simulated sessions. Each session gets its own independent token bucket, so the per-session limit is applied correctly even under high concurrency. Set `WATCHPARTY_RATELIMIT_CAPACITY=10` and `WATCHPARTY_RATELIMIT_REFILL_RATE=5` before running the stress suite to avoid false rate-limit drops in the latency measurements.

---

## 6. REST API & WebSocket Protocol Reference

### 6.1 REST Endpoints (`watchparty-core` :8080)

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/v1/auth/signup` | Register user (`fullName`, `phoneNumberE164`, `subscriptionStatus`) |
| `POST` | `/api/v1/auth/login` | Login with mobile number or username |
| `GET`  | `/api/v1/auth/me` | Fetch authenticated user profile |
| `POST` | `/api/v1/rooms` | Create a new room (Requires `SUBSCRIBED` status) |
| `POST` | `/api/v1/rooms/{id}/invites` | Generate invite deep links for phone numbers |
| `POST` | `/api/v1/rooms/{id}/join` | Join room & issue single-use WebSocket ticket |
| `POST` | `/api/v1/rooms/{id}/leave` | Explicitly leave or terminate room |
| `POST` | `/api/v1/rooms/{id}/devices/switch-primary` | Transfer host authority to secondary device |
| `GET`  | `/api/v1/admin/rooms` | List all active rooms |
| `GET`  | `/api/v1/admin/rooms/{id}/telemetry` | View real-time room telemetry |
| `GET`  | `/api/v1/admin/rooms/{id}/analytics` | Retrieve post-session analytics from MongoDB |

---

### 6.2 Realtime WebSocket Protocol (`watchparty-gateway` :8081)

**Connection URL:** `ws://localhost:8081/ws/room/{roomId}?ticket={ticketId}`

#### Client $\to$ Gateway Inbound Frames
- **`NTP_PING`**: `{ "type": "NTP_PING", "roomId": "...", "payload": { "clientSendEpoch": 1700000000000 } }`
- **`PLAYBACK_COMMAND`**: `{ "type": "PLAYBACK_COMMAND", "roomId": "...", "payload": { "action": "PLAY"|"PAUSE"|"SEEK"|"SEEK_AND_PLAY"|"RATE_CHANGE", "anchorOffset": 15.0, "playbackRate": 1.0, "sequenceNumber": 1, "ownershipEpoch": 1 } }`
- **`CHAT_MESSAGE`**: `{ "type": "CHAT_MESSAGE", "roomId": "...", "payload": { "text": "Hello world!", "senderName": "Jamie" } }`
- **`LIVE_REACTION`**: `{ "type": "LIVE_REACTION", "roomId": "...", "payload": { "reactions": [{ "emoji": "FIRE", "count": 3 }] } }`
- **`LEAVE_ROOM`**: `{ "type": "LEAVE_ROOM", "roomId": "..." }`

#### Gateway $\to$ Client Broadcast Frames
- **`ROOM_HYDRATE`**: Sent on initial connection with authoritative vector and active user count.
- **`SYNC_STATE`**: Broadcast on playback state changes (`PLAY`, `PAUSE`, `SEEK`, `RATE_CHANGE`).
- **`NTP_PONG`**: Returns RTT timing vectors (`clientSendEpoch`, `serverReceiveEpoch`, `serverSendEpoch`).
- **`CHAT_MESSAGE`**: Broadcasts chat messages to all room members.
- **`LIVE_REACTION`**: Broadcasts batched emoji reactions.
- **`HOST_DISCONNECTED`**: Warns of host disconnect with 30s grace countdown.
- **`HOST_UPDATED`**: Signals primary device promotion with 3s stabilization pause.
- **`ROOM_TERMINATED`**: Informs participants that the room has ended.

---

## 7. Testing & Quality Assurance

### 7.1 Unit & Component Test Suite (Maven)
Run all 79 unit and integration tests across all modules:
```bash
mvn clean test
```

### 7.2 End-to-End Backend Verification
Validates room creation, auth, tickets, WebSocket pub/sub, epoch fencing, failover, and analytics:
```bash
python3 scripts/test_backend_e2e.py
```

### 7.3 Live Streaming Tests
Verifies immediate stream synchronization, live playhead calculations, and sync-to-live actions:
```bash
python3 scripts/test_live_streaming.py
```

### 7.4 Playwright Browser UI End-to-End Suite
Runs headless browser simulation testing multi-user interactions, host controls, reaction overlays, and disconnect banners:
```bash
python3 scripts/test_ui_e2e_playwright.py
```

### 7.5 High-Concurrency Stress Test Runner
Simulates 100+ concurrent participants across multiple rooms measuring $<500\text{ms}$ P95 fanout latency:
```bash
python3 scripts/stress_test_runner.py --rooms 1 --users-per-room 100 --duration 30
```

---

## 8. Project Structure

```
watchParty/
├── pom.xml                               # Maven multi-module parent POM
├── docker-compose.yml                    # Redis 7 and MongoDB 7 services
├── start.sh                              # Background startup script
├── stop.sh                               # Graceful shutdown script
├── sample.mp4                            # Video asset (Big Buck Bunny)
├── sample_10min.mp4                      # Extended 10-minute video asset
│
├── shared-contracts/                     # Common DTOs, Enums, Models & Events
│   └── src/main/java/com/watchparty/contracts/
│       ├── dto/                          # Request/Response DTOs
│       ├── enums/                        # PlaybackState, PlaybackAction, ReactionType, etc.
│       ├── errors/                       # WatchPartyException, StaleFencingTokenException
│       ├── events/                       # EventEnvelope, SyncStatePayload, ChatMessagePayload
│       └── models/                       # PlaybackStateVector, ConnectionTicket
│
├── watchparty-core/                      # Domain Engine & REST APIs (Port 8080)
│   └── src/main/java/com/watchparty/core/
│       ├── api/                          # AuthController, RoomController, AdminController
│       ├── domain/                       # PlaybackSyncEngine, HostFailoverStateMachine, HostDeviceManager
│       ├── entity/                       # RoomDocument, UserDocument, ChatMessageDocument, RoomAnalyticsDocument
│       ├── redis/                        # RedisStateRepository, RedisEventPublisher
│       └── service/                      # RoomService, PlaybackService, ChatService, HostFailoverService
│
├── watchparty-gateway/                   # WebFlux Realtime WebSocket Gateway (Port 8081)
│   └── src/main/java/com/watchparty/gateway/
│       ├── auth/                         # Single-use TicketValidator
│       ├── ratelimit/                    # TokenBucketRateLimiter (1 msg / 2s)
│       ├── redis/                        # Reactive RedisPubSubListener
│       ├── registry/                     # RoomSessionRegistry (Multi-device socket map)
│       ├── router/                       # InboundFrameRouter (Multiplexed frame dispatcher)
│       └── ws/                           # WatchPartyWebSocketHandler & Netty Config
│
├── ui/
│   └── index.html                        # Production-ready client web application
├── docs/                                 # Architectural specs, gap analysis & UI test cases
└── scripts/                              # Automated Python verification & stress test runners
```
