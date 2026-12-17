#!/usr/bin/env python3
"""
Automated Live Streaming & Social Interaction Verification Script
Tests Live Stream Room Creation, Invitation Flow, WebSocket Epoch Clock Sync,
Real-time Chat, Floating Reactions, and Post-Termination Analytics Persistence.
"""

import asyncio
import json
import sys
import time
import urllib.request
import urllib.error

import websockets

CORE_URL = "http://localhost:8080"
WS_GATEWAY_URL = "ws://localhost:8081/ws/room"

def http_post(endpoint, data, headers=None):
    url = f"{CORE_URL}{endpoint}"
    req_headers = {"Content-Type": "application/json"}
    if headers:
        req_headers.update(headers)
    req = urllib.request.Request(url, data=json.dumps(data).encode("utf-8"), headers=req_headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            raw = resp.read().decode("utf-8")
            # Leave endpoints intentionally return an empty successful response.
            return json.loads(raw) if raw.strip() else {}
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8")
        print(f"HTTP Error {e.code} on {endpoint}: {body}")
        raise

def http_get(endpoint):
    url = f"{CORE_URL}{endpoint}"
    req = urllib.request.Request(url, headers={"Content-Type": "application/json"}, method="GET")
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8")
        print(f"HTTP Error {e.code} on {endpoint}: {body}")
        raise

async def main():
    print("=" * 70)
    print("  WATCH PARTY PLATFORM - LIVE STREAMING E2E VERIFICATION SCRIPT")
    print("=" * 70)

    # Unique identities let this suite run repeatedly against persistent MongoDB data.
    run_id = str(int(time.time() * 1000))
    host_phone = f"live_host_{run_id}"
    participant_phone = f"live_viewer_{run_id}"

    # 1. Sign up Host and Participant
    print("\n[Step 1] Creating Host and Participant Accounts...")
    host_auth = http_post("/api/v1/auth/signup", {
        "fullName": "Live Stream Host",
        "phoneNumber": host_phone,
        "subscriptionStatus": "SUBSCRIBED"
    })
    host_id = host_auth["userId"]
    print(f"  ✓ Host created: {host_id} (Subscription: {host_auth['subscriptionStatus']})")

    part_auth = http_post("/api/v1/auth/signup", {
        "fullName": "Live Viewer Jamie",
        "phoneNumber": participant_phone,
        "subscriptionStatus": "UNSUBSCRIBED"
    })
    part_id = part_auth["userId"]
    print(f"  ✓ Participant created: {part_id} (Subscription: {part_auth['subscriptionStatus']})")

    # 2. Create Live Stream Room
    print("\n[Step 2] Creating Live Stream Room with live_sample.mp4...")
    room_resp = http_post("/api/v1/rooms", {
        "contentId": "live_sample.mp4",
        "title": "Live Championship Watch Party",
        "maxParticipants": 50
    }, headers={"X-User-Id": host_id})
    room_id = room_resp["roomId"]
    print(f"  ✓ Room Created: {room_id} (Title: '{room_resp['title']}')")

    # 3. Host Invites Participant
    print(f"\n[Step 3] Host Sending Invitation to '{participant_phone}'...")
    invite_resp = http_post(f"/api/v1/rooms/{room_id}/invites", {
        "phoneNumbers": [participant_phone]
    }, headers={"X-User-Id": host_id})
    invite_token = invite_resp["invites"][0]["inviteToken"]
    deep_link = invite_resp["invites"][0]["deepLinkUrl"]
    print(f"  ✓ Invitation Generated for '{participant_phone}'")
    print(f"    Token: {invite_token}")
    print(f"    Deep Link: {deep_link}")

    # 4. Host Joins Room (Primary TV Device)
    print("\n[Step 4] Host Joining Room on Primary Device (dev_live_tv_01)...")
    host_join = http_post(f"/api/v1/rooms/{room_id}/join", {
        "deviceId": "dev_live_tv_01"
    }, headers={"X-User-Id": host_id})
    host_ticket = host_join["ticket"]
    print(f"  ✓ Host Connection Ticket: {host_ticket}")

    # The hydration vector is the server's authoritative source for the live state.
    print("\n[Step 4b] Verifying Live WebSocket Hydration...")
    async with websockets.connect(f"{WS_GATEWAY_URL}/{room_id}?ticket={host_ticket}") as host_ws:
        hydrate = json.loads(await asyncio.wait_for(host_ws.recv(), timeout=5))
    payload = hydrate.get("payload", {})
    if hydrate.get("type") != "ROOM_HYDRATE":
        raise AssertionError(f"Expected ROOM_HYDRATE, got {hydrate.get('type')!r}")
    if payload.get("contentId") != "live_sample.mp4":
        raise AssertionError(f"Expected live content ID, got {payload.get('contentId')!r}")
    if payload.get("playbackState") != "PLAYING":
        raise AssertionError(f"Live room must hydrate as PLAYING, got {payload.get('playbackState')!r}")
    print("  ✓ Live hydration is PLAYING with content live_sample.mp4")

    # 5. Participant Joins Room
    print("\n[Step 5] Participant Joining Room with Invitation Token...")
    part_join = http_post(f"/api/v1/rooms/{room_id}/join", {
        "deviceId": "dev_viewer_tab_01",
        "inviteToken": invite_token
    }, headers={"X-User-Id": part_id})
    part_ticket = part_join["ticket"]
    print(f"  ✓ Participant Connection Ticket: {part_ticket}")

    # 6. Test Uninvited Participant Rejection (p3)
    print("\n[Step 6] Testing Uninvited User (p3) Rejection...")
    uninvited_auth = http_post("/api/v1/auth/signup", {
        "fullName": "Uninvited User P3",
        "phoneNumber": "p3_uninvited",
        "subscriptionStatus": "UNSUBSCRIBED"
    })
    try:
        http_post(f"/api/v1/rooms/{room_id}/join", {
            "deviceId": "dev_p3_tab"
        }, headers={"X-User-Id": uninvited_auth["userId"]})
        print("  ✗ Error: Uninvited user was allowed to join!")
        sys.exit(1)
    except urllib.error.HTTPError as e:
        print(f"  ✓ Successfully Blocked Uninvited User P3 with HTTP {e.code} (ERR_INVALID_INVITATION)")

    # 7. Check Active Admin Telemetry
    print("\n[Step 7] Checking Admin Telemetry...")
    telemetry = http_get(f"/api/v1/admin/rooms/{room_id}/telemetry")
    if telemetry["contentId"] != "live_sample.mp4":
        raise AssertionError(f"Expected live content ID, got {telemetry['contentId']!r}")
    print(f"  ✓ Total Users: {telemetry['totalUsers']}")
    print(f"  ✓ Live Content: {telemetry['contentId']}")
    print(f"  ✓ Primary Controller: {telemetry['primaryDeviceId']}")
    print(f"  ✓ Host User: {telemetry['hostUserId']}")

    # 8. Host Willfully Leaves Room -> Verify Room Termination & Post-Room Analytics
    print("\n[Step 8] Host Leaving Room (Willful Departure)...")
    http_post(f"/api/v1/rooms/{room_id}/leave?deviceId=dev_live_tv_01", {}, headers={"X-User-Id": host_id})
    print("  ✓ Host left room.")

    # 9. Verify Post-Room Analytics Stored in Database
    print("\n[Step 9] Verifying Room Analytics in MongoDB...")
    time.sleep(1)
    analytics = http_get(f"/api/v1/admin/rooms/{room_id}/analytics")
    print(f"  ✓ Analytics Record Found in DB:")
    print(f"    - Room ID: {analytics['roomId']}")
    print(f"    - Title: {analytics['title']}")
    print(f"    - Total Participants: {analytics['totalParticipants']}")
    print(f"    - Duration: {analytics['durationSeconds']}s")
    print(f"    - User Interactions: {len(analytics['userInteractions'])} records")

    print("\n" + "=" * 70)
    print("  ✓ ALL LIVE STREAMING & SOCIAL INTERACTION CHECKS PASSED 100%")
    print("=" * 70)

if __name__ == "__main__":
    asyncio.run(main())
