# Watch Party Platform — System Requirements, Real-Time Architecture & Chat Flow Specification

**Document Version:** 1.0  
**Target Environment:** Spring Boot 3.x, Redis 7, MongoDB 6, WebSockets  
**Associated PDF Document:** `docs/WatchParty_Platform_Specification_and_Chat_Flow.pdf`  

---

## 1. Executive Summary & Architecture Overview

The Watch Party Platform enables authenticated users to watch synchronized video content (both Video-On-Demand and Live Streams) together in real-time, accompanied by live chat, emoji reactions, and multi-device host controls. The system decouples high-throughput real-time connection routing from core business logic using an event-driven microservices architecture.

### Service Decomposition:
- **Realtime Gateway Service (`:8081`):** Built on Spring WebFlux and Netty. Manages bidirectional WebSocket client sessions, enforces token-bucket rate limiting, validates single-use connection tickets, and fans out Redis Pub/Sub events.
- **Watch Party Core Service (`:8080`):** Built on Spring Boot. Implements authentication, room lifecycle management, invitations, device ownership fencing, failover timers, and post-session database analytics.
- **Redis Store & Broker (`:6379`):** Holds fast ephemeral state (playback state vectors, user device sets, connection tickets) and acts as the low-latency Pub/Sub message broker across distributed gateway instances.
- **MongoDB Store (`:27017`):** Persists users, room metadata, invitations, chat message logs, and room analytics documents.

---

## 2. User Roles & Subscription Entitlements

The platform supports two explicit account entitlement types selected during registration. This is an MVP testing-entitlement flag, not an external payment integration.

| Capability | Subscribed User (Host) | Unsubscribed User (Participant) |
| :--- | :--- | :--- |
| **Create Watch Party Rooms** | Yes (Creator becomes Host) | No (Strictly Blocked with 403 `ERR_SUBSCRIPTION_REQUIRED`) |
| **Join Watch Parties** | Yes (Via Link or Room ID if invited) | Yes (Via Link or Room ID if invited) |
| **Control Playback (Play/Pause)** | Yes (Primary Device Only) | No (Controls Disabled/Hidden) |
| **Universal Sync Button** | Yes | Yes |
| **Chat & Send Reactions** | Yes | Yes |
| **Concurrent Devices / Tabs** | Max 2 (1 Primary, 1 Secondary) | Supported (Configurable limit, max 10) |
| **Switch Primary Device** | Yes (Atomic transfer & epoch increment) | No |

---

## 3. Real-Time Chat Flow & Social Hub Architecture

Chat and emoji reaction interactions are designed for sub-100ms real-time fanout using Redis Pub/Sub channels. Every message is validated against active room membership, persisted to MongoDB for history retrieval, and distributed across all gateway instances.

### Chat Message Lifecycle:
1. **Client Inbound:** User enters a message and transmits a `CHAT_MESSAGE` JSON frame over WebSocket.
2. **Rate Limiting & Authentication:** The Gateway validates the session ticket and token bucket limiter (max 20 msgs/min burst).
3. **Core Persistence:** Gateway dispatches message via REST to Core (`POST /internal/api/v1/rooms/{id}/chat-message`). Core asynchronously persists the document into MongoDB collection `chat_messages`.
4. **Pub/Sub Fanout:** Core publishes message envelope to Redis channel `pubsub:room:{roomId}:chat`.
5. **Broadcast Delivery:** All gateway instances listening to the pattern receive the message and push it to connected client WebSockets in <50ms.
6. **System Notifications:** When users join, depart, disconnect, or switch devices, Core emits automated `System` notification chat frames with distinct visual badges.
7. **Reaction Storm Optimization:** Client batches reaction emoji taps over a **100ms aggregation window** before sending a single `LIVE_REACTION` frame. Core increments per-user reaction counters (`room:{id}:user_reactions`) in Redis.

```json
{
  "type": "CHAT_MESSAGE",
  "roomId": "rm_08eb6784c3d9",
  "payload": {
    "messageId": "msg_f1a2b3c4d5",
    "senderId": "usr_sam_202",
    "senderName": "Viewer Sam",
    "text": "The stream quality is crystal clear!",
    "timestamp": 1797475000150
  }
}
```

---

## 4. Playback Reference Clock Model & Synchronization

Playback synchronization employs an **Epoch-Offset Reference Clock Model**. The backend serves as the single authoritative source of truth, maintaining versioned state vectors in Redis.

- **VOD Synchronization:** Synchronized using relative anchor offsets:
  $$\text{Target} = \text{AnchorOffset} + (\text{CurrentServerTime} - \text{AnchorEpoch}) \times \text{PlaybackRate}\quad (\text{if PLAYING})$$
- **LIVE Stream Mode:** Synchronized using absolute start epoch timestamps. Play and Pause controls are disabled in Live mode; only `🔄 Sync to Live` is permitted.
- **Adaptive Drift Correction Matrix:**
  - **$|\text{Drift}| \le 100\text{ms}$:** `IN_SYNC` (1.0x normal rate, zero playhead jumps).
  - **$100\text{ms} < |\text{Drift}| \le 500\text{ms}$:** `MICRO_ADJUST` (Scales playback rate smoothly to $0.95\times$ or $1.05\times$).
  - **$|\text{Drift}| > 500\text{ms}$:** `HARD_SEEK` (Snaps playhead directly to authoritative target).
- **Late Joiner & Reconnect Alignment:** Clients wait for HTML5 video `loadedmetadata` before applying the target timestamp, ensuring playhead resumes at the exact second without resetting to 0:00.

---

## 5. Device Management, Fencing & Failover Engine

- **Per-Tab Device Isolation:** Each newly opened browser tab automatically generates and maintains a unique device ID in `sessionStorage` (e.g. `dev_tab_a1b2`).
- **Host Dual-Device Limit:** First host tab registers as `PRIMARY`; second host tab registers as `SECONDARY`.
- **Atomic Primary Transfer:** Host triggers `POST /devices/switch-primary`. Authority swaps atomically, `ownershipEpoch` increments (fencing token), and stream pauses for **3 seconds for stabilization**.
- **30-Second Failover Timer:** When Primary Host socket drops unexpectedly, Core pauses playback (`PAUSED_DISCONNECTED`) and schedules a 30s background failover task. If Host reconnects within 30s, state restores to `PAUSED`. If 30s expires, connected Secondary device is auto-promoted; otherwise, room is terminated.
- **Willful Host Leave:** Clicking **'Leave Room'** terminates the room immediately, bypassing the 30s grace window and persisting full analytics to MongoDB.

---

## 6. Database Persistence & Post-Session Analytics Data Model

Upon room termination, Core calculates comprehensive session metrics from MongoDB records and Redis interaction sets, persisting a `RoomAnalyticsDocument` into collection `room_analytics`.

```json
{
  "_id": "rm_08eb6784c3d9",
  "roomId": "rm_08eb6784c3d9",
  "title": "Championship Watch Party",
  "contentId": "sample.mp4",
  "hostUserId": "usr_host_101",
  "totalParticipants": 3,
  "totalChatMessages": 14,
  "totalReactions": 48,
  "durationSeconds": 240,
  "userInteractions": [
    {
      "userId": "usr_sam_202",
      "userName": "Viewer Sam",
      "role": "PARTICIPANT",
      "chatCount": 5,
      "reactionCount": 18,
      "participationTimeSeconds": 235
    }
  ],
  "createdAt": "2026-12-17T10:00:00Z",
  "endedAt": "2026-12-17T10:04:00Z"
}
```

---

## 7. Complete REST & WebSocket API Specification

| Endpoint / Channel | Method / Protocol | Primary Function | Auth & Access Gate |
| :--- | :--- | :--- | :--- |
| `/api/v1/auth/signup` | POST (REST) | Registers testing accounts with entitlement flag | Public / Format Agnostic |
| `/api/v1/auth/login` | POST (REST) | Authenticates username/phone, issues JWT token | Public |
| `/api/v1/rooms` | POST (REST) | Creates watch party room (VOD / LIVE, 100 capacity) | Subscribed Users Only (403 if free) |
| `/api/v1/rooms/{id}/invites` | POST (REST) | Generates universal deep links with invite tokens | Room Host Only |
| `/api/v1/rooms/{id}/join` | POST (REST) | Validates invitation and issues 60s WS handshake ticket | Invited Users / Host (403 for uninvited p3) |
| `/api/v1/rooms/{id}/leave` | POST (REST) | Willful room departure, halts video, triggers analytics | Authenticated Room Members |
| `/api/v1/rooms/{id}/devices/switch-primary` | POST (REST) | Transfers host primary playback authority with 3s pause | Room Host Only |
| `/api/v1/admin/rooms/{id}/telemetry` | GET (REST) | Retrieves active user devices manifest and RPM table | Authenticated Users |
| `/api/v1/admin/rooms/{id}/analytics` | GET (REST) | Fetches persisted post-session interaction analytics | Authenticated Users |
| `/ws/room/{id}?ticket={tkt}` | WebSocket (WSS) | Persistent bidirectional sync, chat, reactions, NTP | Single-use Handshake Ticket |

---

## 8. System Assumptions & Current MVP Limitations

To satisfy the testing/MVP requirements while maintaining production-grade architectural integrity, the following assumptions and scope boundaries apply:

1. **Testing Entitlement Model (Assumption):** Subscription status is implemented as an internal user document entitlement flag (`SUBSCRIBED` vs `UNSUBSCRIBED`) rather than integrating real billing providers (Stripe/PayPal), payment gateways, or subscription expiry jobs.
2. **Format-Agnostic User Identity (Assumption):** Phone numbers and usernames accept arbitrary test strings (e.g. `jamie`, `sam`, `9876543210`) without enforcing strict 10-digit lengths or E.164 country code regexes to allow frictionless local test automation.
3. **Simulated SMS Invitations (Assumption):** Sending room invitations generates universal deep links (`http://localhost:8080/?roomId=rm_...&token=inv_...`) stored in MongoDB for access control without sending physical SMS messages via external telco APIs (Twilio/AWS SNS).
4. **Browser Autoplay Mitigation (Assumption):** In modern desktop browsers, unmuted video autoplay requires user interaction. If a background tab blocks unmuted playback, the client player automatically falls back to `muted = true` and plays immediately, allowing participants to unmute via controls at any time.
5. **Room Moderation (MVP Limitation):** Remote participant kick, ban, and chat muting are intentionally omitted from MVP scope as per product boundary guidelines.
6. **Video Transcoding & DRM (MVP Limitation):** VOD files are streamed directly over HTTP 206 Partial Content range requests from local disk storage. Adaptive bitrate streaming (HLS/DASH manifest transcoding) and DRM encryption are deferred to future production milestones.

---

## 9. Verification & Performance Summary

- **Unit & Component Test Suite:** 77 tests passing with 100% success across `shared-contracts`, `watchparty-core`, and `watchparty-gateway` (`mvn test`).
- **Playwright Browser Automation (`scripts/test_ui_e2e_playwright.py`):** Automates real multi-tab user interactions (host creation, participant invite gate, synchronized playhead, failover countdown, chat/reactions).
- **Backend E2E Runner (`scripts/test_backend_e2e.py`):** Executes 27 assertions across 9 core scenarios with zero test failures.
- **Stress Test Runner (`scripts/stress_test_runner.py`):** Verified 100 concurrent participants in a single room with sub-50ms fanout latency and zero ticket collisions.
