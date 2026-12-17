# Implementation Gap Analysis

Baseline audited: 2026-12-17

The existing Maven reactor builds and all 65 tests pass, but the passing suite verifies the previous prototype contract rather than the current requirements.

## Present or Partially Present

- Spring Boot 3.2.5 / Java 17 multi-module build.
- MongoDB repositories and Redis-backed room state, tickets, counters, and Pub/Sub.
- REST controllers for auth, rooms, internal commands, and admin telemetry.
- WebSocket gateway, room session registry, connection tickets, and inbound frame routing.
- Room creation/join/invite endpoints, playback fencing, chat persistence, reactions, ownership switching, and a local `sample.mp4`.
- A single-page testing UI with title selection, room actions, invites, playback controls, chat, reactions, and telemetry.
- A 30-second Host disconnect path and Secondary promotion support in the backend state machine.
- GS uses the requested controller -> service interface -> `*ServiceImpl` flow in services such as `gs_session_mgr`; Watch Party currently uses concrete service classes directly.

## Critical Gaps

1. Authentication is not secure or requirement-compliant.
   - Registration has no password or confirm-password fields.
   - User records have no password hash.
   - Duplicate registration overwrites the existing account.
   - Login needs only a mobile number and auto-creates unknown users.
   - Tokens are random strings with no server-side validation, expiration, or logout invalidation.
   - Protected controllers trust caller-supplied `X-User-Id` headers and even provide default identities.
   - `/auth/me` fabricates a subscribed demo user when no record exists.

2. Entitlement enforcement is incorrect.
   - The in-memory subscription map defaults unknown users to `SUBSCRIBED`.
   - Room joining calls the subscription gate, so unsubscribed users cannot join.
   - Room creation does not load current entitlement from MongoDB.
   - WebSocket/internal chat, reactions, and playback calls do not consistently validate active membership.

3. Layering does not follow the requested GS flow.
   - `AuthService`, `RoomService`, `PlaybackService`, `ChatService`, `HostFailoverService`, and `AdminTelemetryService` are concrete `@Service` classes.
   - Controllers depend on implementations rather than service interfaces.
   - Implementations need to move to an `impl` package and be named `*ServiceImpl`.

4. Room and device lifecycle is incomplete.
   - Clients choose `PRIMARY` or `SECONDARY`; the backend should assign roles.
   - Initial room state uses a `"default"` Primary before a Host device joins.
   - No explicit third-device replacement flow exists.
   - Leaving one tab marks the whole user `LEFT`.
   - Host intentional leave, participant disconnect grace, reconnection restoration, per-tab status, and presence events are incomplete.
   - Participant documents do not store subscription, active-tab count, leave/activity state, or independent device records.

5. Playback models cover the earlier offset-vector design only.
   - Room/content models have no `VOD`/`LIVE` content type.
   - There is no explicit live epoch model or content-type-specific behavior.
   - Command sequence numbers are not used for duplicate/stale command rejection.
   - Playback membership and current subscription checks are incomplete.

6. Chat, reactions, and real-time event contracts are incomplete.
   - No chat-history retrieval endpoint is present.
   - Late joiners currently see a UI message claiming fresh chat instead of persisted history, conflicting with the current SRS.
   - Reaction persistence/analytics is only a room counter.
   - Event names differ from the SRS and membership authorization is incomplete.

7. Admin and analytics are partial.
   - Room telemetry exists, but there is no complete dashboard view or aggregate metric set.
   - Device connection state, per-user subscription/role, chat metrics, and playback/chat performance metrics are incomplete.

8. The UI is a prototype rather than the required three-stage flow.
   - Signup and login have no password fields, confirmation, logout, or token use.
   - It starts with a fabricated logged-in Host.
   - Account labels incorrectly describe paid/free status.
   - It uses user-editable device IDs and roles instead of secure tab identities and backend-assigned roles.
   - Create/host controls are not entitlement-aware and playback controls are not ownership-aware.
   - Participants/device status and device replacement UI are absent.
   - Embedded and standalone copies are duplicated and can drift.

## Source-of-Truth Decisions

- Room creation is restricted to subscribed users.
- Unsubscribed authenticated users can join authorized rooms, chat, react, and synchronize playback.
- The latest SRS chat requirement wins: retained history is available to late joiners and reconnecting users.
- The latest SRS failover requirement wins: after an unexpected Primary timeout, promote a connected Secondary; terminate only if none exists.
- Invitations are generated access grants; actual SMS delivery remains out of scope.
- The current multi-module repository is retained unless a separate-repository migration is explicitly requested.
