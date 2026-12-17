# Watch Party Platform Software Requirements

Status: Implementation source of truth

Scope: Testing / MVP

## 1. Product Scope

The Watch Party Platform lets authenticated users watch the same VOD or live content together in real time. The MVP validates synchronized playback, room and connection lifecycle behavior, chat, reactions, device ownership, and operational visibility.

The platform provides:

- Mobile-number and password authentication.
- `SUBSCRIBED` and `UNSUBSCRIBED` testing entitlements.
- Room creation, invitations, joining, leaving, and participant presence.
- VOD and live playback synchronization.
- Real-time chat and emoji reactions.
- Independent browser-tab sessions.
- Primary and Secondary host-device ownership.
- Reconnection and failover handling.
- Read-only administration and usage telemetry.

Payment processing, billing, subscription expiry or renewal, OTP, SMS delivery, mobile-number verification, external identity providers, password recovery, and full profile management are out of scope.

## 2. Technology and Architecture

- Java 17+ and Spring Boot 3.x.
- REST APIs and WebSockets.
- MongoDB for persistent users, room metadata, memberships, invitations, chat history, and analytics records.
- Redis for authoritative active playback state, device sessions, connection tickets, presence, reconnection windows, atomic ownership coordination, counters, and cross-instance Pub/Sub.
- A web frontend for authentication, dashboard, player, chat, reactions, and device management.
- Containerized local deployment.

Controllers must contain HTTP concerns only. Business capabilities must be exposed as service interfaces and implemented by `*ServiceImpl` classes, following the convention used by the GS services. Repositories own persistence concerns. Event publication must remain behind an abstraction so Redis Pub/Sub can be replaced later.

## 3. Users and Entitlements

### 3.1 Subscription types

```java
public enum SubscriptionType {
    SUBSCRIBED,
    UNSUBSCRIBED
}
```

This value is an MVP entitlement flag selected during registration. It is not proof of payment.

### 3.2 Permissions

| Capability | Subscribed | Unsubscribed |
| --- | --- | --- |
| Register and log in | Yes | Yes |
| Create and host a room | Yes | No |
| Join an authorized room | Yes | Yes |
| Watch synchronized playback | Yes | Yes |
| Chat and react | Yes | Yes |
| Control playback | Host Primary Device only | No |
| Use multiple participant tabs | Yes | Yes |
| Use host devices | Maximum two | Not applicable |
| Switch host ownership | Host only | No |

A guest is a logged-in participant, not an anonymous user. Selecting `SUBSCRIBED` makes a user eligible to create a room; it does not grant host authority in rooms created by someone else.

## 4. Authentication

### 4.1 Registration

Registration requires:

- Mobile number.
- Password.
- Confirm password.
- Subscription type.

The backend must:

1. Reject missing or invalid fields.
2. Require password and confirmation to match.
3. Reject duplicate mobile numbers.
4. Generate a unique user ID.
5. hash passwords with BCrypt or equivalent; never store plaintext.
6. Persist the selected subscription type.

The user document contains `id`, `mobileNumber`, `passwordHash`, `subscriptionType`, and `createdAt`. Display-name data may be added only as optional profile data.

### 4.2 Login, validation, and logout

- Login requires mobile number and password and must not auto-provision unknown accounts.
- Successful login issues an expiring authentication token associated with the user ID.
- Protected REST APIs and WebSocket establishment must validate the token.
- The backend must read the current user record for entitlement checks instead of trusting a stale subscription claim.
- Logout invalidates the current token/session.
- Invalid, expired, or logged-out tokens grant no access.

## 5. Room Management

### 5.1 Creation and invitations

- Only an authenticated `SUBSCRIBED` user can create a room.
- The creator becomes the immutable room Host.
- A room has a unique ID, name, content ID, content type (`VOD` or `LIVE`), host ID, status, timestamps, participants, and playback state.
- The Host can invite registered users by mobile number and share a room ID or invitation link.
- An invitation is an access grant only; no real SMS is sent in this MVP.

### 5.2 Joining and leaving

- Both subscription types may join after authentication and invitation/access validation.
- Joining returns current room metadata, participants, device role, and the latest playback snapshot.
- A late joiner starts at the current authoritative position.
- Intentionally leaving one tab removes only that tab.
- A user remains connected while any of their room tabs remain connected.
- Presence events are emitted for join, leave, disconnect, and reconnect.

## 6. Devices, Tabs, and Connections

- Every browser tab has an independent device/session ID and WebSocket.
- Refresh should preserve the tab ID using tab-scoped storage; a newly opened tab gets a new ID.
- The backend identifies a connection by user ID plus device/session ID.
- Participant tab limits are configurable and unlimited by default for the MVP.

### 6.1 Host devices

- A Host can have at most two connected host devices.
- The first device is Primary; the second is Secondary.
- A third device is rejected unless the Host explicitly chooses an existing device to replace.
- Only the Primary can control playback. Secondary controls are disabled in the UI and rejected by the backend.
- Ownership switching is atomic, increments a fencing/ownership epoch, and notifies both devices.
- A stale device or epoch cannot issue playback commands.

### 6.2 Disconnect lifecycle

Intentional Host departure:

1. Promote the connected Secondary if present.
2. Otherwise terminate the room.

Unexpected Primary disconnect:

1. Pause playback and start a 30-second reconnection window.
2. Restore the same Primary if it reconnects in time.
3. Otherwise promote the connected Secondary.
4. Terminate the room if no Host device remains.

Unexpected participant disconnect:

1. Mark only that device temporarily disconnected for 30 seconds.
2. Restore it on reconnection.
3. Remove the expired device session after the grace period.
4. Mark the user disconnected only when no connected tabs remain.

## 7. Playback

- The backend owns one authoritative, monotonically versioned playback state per room.
- Supported commands are Play, Pause, Seek, and Resume.
- Commands require authentication, active room membership, Host identity, Primary ownership, and the current ownership epoch.
- Duplicate/stale commands and events must not overwrite newer state.
- Playback events include a unique event ID, room ID, timestamp, and state version.

For VOD, state includes relative `playbackOffset`, status, rate, version, and update timestamp. A playing client derives its target from the offset plus elapsed server time.

For live content, state includes an absolute `epochTimestamp`, status, version, and update timestamp. Clients account for estimated network delay and clock offset.

Clients periodically reconcile drift. Normal-operation target drift is below 500 ms.

## 8. Chat and Reactions

- Every authenticated active room member can chat and react.
- The backend validates membership for every event.
- Chat messages are persisted and retrievable subject to retention policy.
- Reconnecting and late-joining users receive available chat history.
- Chat and reaction events fan out across application instances through Redis Pub/Sub.
- Reactions are recorded for analytics.
- Target chat delivery latency is P95 below 500 ms under normal conditions.

## 9. Real-Time Events

Supported events include:

- `ROOM_CREATED`
- `PARTICIPANT_JOINED`
- `PARTICIPANT_LEFT`
- `PARTICIPANT_DISCONNECTED`
- `PARTICIPANT_RECONNECTED`
- `PLAYBACK_UPDATED`
- `CHAT_MESSAGE`
- `REACTION`
- `DEVICE_OWNERSHIP_CHANGED`
- `ROOM_TERMINATED`

Every event has an event ID, room ID, and timestamp. Room events are delivered only to authorized members. Ordering is preserved where needed for playback versions and ownership epochs. Consumers safely ignore duplicate events.

## 10. Administration and Metrics

The read-only admin dashboard shows:

- Active-room count and room metadata.
- Host, content, status, and creation time.
- Participants, subscription type, role, connection state, and device count.
- Host Primary and Secondary designations.

Metrics include participating and concurrent users, active rooms, average/maximum participants, devices per user, chat and reaction activity, playback duration, playback drift, and chat latency. Admin visibility never grants room action or playback authority.

## 11. User Interface

The UI has three explicit experiences:

1. Authentication: register with mobile number, password, confirmation, and account type; log in with mobile number and password; log out.
2. Dashboard: entitlement-aware Create button, Join flow, invitation-link handling, room/content fields, active/invited rooms, and account status.
3. Watch Party: room header, `sample.mp4` VOD player, connection status, synchronized playback, entitlement/ownership-aware controls, participants, chat history/input, reactions, invitations, device list, ownership switching, device replacement, and leave action.

The UI must not present an unsubscribed participant as a Host. Host controls are enabled only on the authenticated Primary Device. Backend enforcement remains authoritative.

## 12. Quality Attributes

- Passwords and tokens are protected; clients cannot self-assert user IDs, membership, or device ownership.
- Room state and ownership changes are atomic and resilient across multiple backend instances.
- Reconnection restores state where possible, termination cleans active Redis state, and stale updates are fenced.
- Frequently accessed ephemeral state lives in Redis; persistent history lives in MongoDB.
- Automated tests cover domain rules, service implementations, controllers, gateway routing, and representative end-to-end scenarios.
