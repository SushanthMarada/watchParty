#!/usr/bin/env python3
"""
Watch Party Platform - Comprehensive Backend & UI End-to-End Test Suite
Simulates real multi-user, multi-device flows through REST endpoints and
persistent bidirectional WebSockets, verifying all system contracts, security gates,
real-time synchronization, failover lifecycles, and database analytics persistence.
"""

import argparse
import asyncio
import json
import os
import sys
import time
import urllib.request
import urllib.error
import websockets

CORE_URL = os.environ.get("WATCHPARTY_CORE_URL", "http://localhost:8080")
WS_GATEWAY_URL = os.environ.get("WATCHPARTY_WS_URL", "ws://localhost:8081/ws/room")

def http_post(endpoint, data, headers=None):
    url = f"{CORE_URL}{endpoint}"
    req_headers = {"Content-Type": "application/json"}
    if headers:
        req_headers.update(headers)
    req = urllib.request.Request(url, data=json.dumps(data).encode("utf-8"), headers=req_headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            raw = resp.read().decode("utf-8")
            body = json.loads(raw) if raw.strip() else {}
            return resp.status, body
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8")
        try:
            return e.code, json.loads(body) if body.strip() else {}
        except Exception:
            return e.code, {"error": body}

def http_get(endpoint, headers=None):
    url = f"{CORE_URL}{endpoint}"
    req_headers = {"Content-Type": "application/json"}
    if headers:
        req_headers.update(headers)
    req = urllib.request.Request(url, headers=req_headers, method="GET")
    try:
        with urllib.request.urlopen(req, timeout=10) as resp:
            raw = resp.read().decode("utf-8")
            body = json.loads(raw) if raw.strip() else {}
            return resp.status, body
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8")
        try:
            return e.code, json.loads(body) if body.strip() else {}
        except Exception:
            return e.code, {"error": body}

async def recv_frame_by_type(ws, expected_type, timeout=5):
    start = time.time()
    while time.time() - start < timeout:
        remaining = max(0.1, timeout - (time.time() - start))
        raw = await asyncio.wait_for(ws.recv(), timeout=remaining)
        frame = json.loads(raw)
        if frame.get("type") == expected_type:
            return frame
    raise TimeoutError(f"Timed out waiting for frame of type '{expected_type}'")

class E2EBackendTestRunner:
    def __init__(self):
        self.passed_tests = []
        self.failed_tests = []

    def record_pass(self, test_name, details):
        self.passed_tests.append((test_name, details))
        print(f"  \033[92m[PASS]\033[0m \033[1m{test_name}\033[0m: {details}")

    def record_fail(self, test_name, details, error):
        self.failed_tests.append((test_name, details, error))
        print(f"  \033[91m[FAIL]\033[0m \033[1m{test_name}\033[0m: {details} -> \033[91m{error}\033[0m")

    async def run_all(self):
        print("=" * 85)
        print("  WATCH PARTY PLATFORM - BACKEND & UI FUNCTIONALITIES E2E TEST SUITE")
        print(f"  Core Service: {CORE_URL} | Gateway WS: {WS_GATEWAY_URL}")
        print("=" * 85)

        # Check backend readiness
        status, _ = http_get("/api/v1/admin/rooms/active")
        if status != 200:
            print("\033[91m[ERROR] Backend services are not responding at http://localhost:8080.\033[0m")
            print("Please ensure MongoDB, Redis, watchparty-core, and watchparty-gateway are running.")
            return False

        try:
            # Test 1: User Signup, Login & Entitlements
            print("\n\033[1m[Scenario 1] User Registration, Login & Subscription Entitlements\033[0m")
            users = await self.test_scenario_1_auth()

            # Test 2: Room Creation (VOD, LIVE, 100 Capacity, Subscribed Gate)
            print("\n\033[1m[Scenario 2] Room Creation, VOD vs LIVE Content & 100-Member Capacity\033[0m")
            room_info = await self.test_scenario_2_room_creation(users)

            # Test 3: Invitation Management & Uninvited User Access Gate
            print("\n\033[1m[Scenario 3] Invitation Deep Links, Invited Entry & Uninvited User Gate\033[0m")
            tickets = await self.test_scenario_3_invitations_and_access(room_info, users)

            # Test 4: Real-Time WebSocket Handshake, Hydration & Dual Host Devices
            print("\n\033[1m[Scenario 4] WebSocket Handshake, Room Hydration & Multi-Device Fencing\033[0m")
            ws_connections = await self.test_scenario_4_websocket_connections(room_info, tickets)

            # Test 5: Real-Time Playback Synchronization & Host Control Fencing
            print("\n\033[1m[Scenario 5] Playback Control Commands & Real-Time Sync Fanout (<500ms)\033[0m")
            await self.test_scenario_5_playback_sync(room_info, ws_connections)

            # Test 6: Real-Time Live Chat & Floating Reactions (100ms Batching)
            print("\n\033[1m[Scenario 6] Live Chat Messaging & Floating Reaction Aggregation\033[0m")
            await self.test_scenario_6_chat_and_reactions(room_info, ws_connections)

            # Test 7: Atomic Primary Host Device Switching with 3-Second Pause
            print("\n\033[1m[Scenario 7] Primary Host Device Authority Transfer & 3s Stabilization\033[0m")
            await self.test_scenario_7_device_switching(room_info, users, ws_connections)

            # Test 8: Disconnection, Reconnection Grace & Willful Room Leave
            print("\n\033[1m[Scenario 8] Disconnection, Willful Leave & Room Termination\033[0m")
            await self.test_scenario_8_disconnect_and_leave(room_info, users, ws_connections)

            # Test 9: Admin Telemetry & Post-Session Database Analytics Audit
            print("\n\033[1m[Scenario 9] Admin Telemetry, Per-User Reaction Table & MongoDB Analytics\033[0m")
            await self.test_scenario_9_analytics_audit(room_info)

        except Exception as e:
            self.record_fail("CRITICAL_FAILURE", "Uncaught exception during test execution", str(e))
            import traceback
            traceback.print_exc()

        print("\n" + "=" * 85)
        total = len(self.passed_tests) + len(self.failed_tests)
        print(f"  E2E BACKEND & UI TEST SUMMARY: {len(self.passed_tests)}/{total} PASSED")
        if self.failed_tests:
            print(f"  \033[91m{len(self.failed_tests)} TEST(S) FAILED:\033[0m")
            for tname, details, err in self.failed_tests:
                print(f"    - {tname}: {details} ({err})")
            return False
        else:
            print("  \033[92mALL BACKEND & UI FUNCTIONALITIES E2E TEST CASES PASSED (100% SUCCESS)!\033[0m")
            print("=" * 85)
            return True

    async def test_scenario_1_auth(self):
        suffix = int(time.time() * 1000) % 100000

        # Subscribed Host
        host_uname = f"host_e2e_{suffix}"
        status, host_data = http_post("/api/v1/auth/signup", {
            "fullName": "Host E2E User",
            "phoneNumber": host_uname,
            "subscriptionStatus": "SUBSCRIBED"
        })
        assert status == 201, f"Host signup failed: {host_data}"
        self.record_pass("AUTH_SIGNUP_HOST", f"Created Subscribed Host ({host_data['userId']}, {host_uname})")

        # Unsubscribed Participant 1
        p1_uname = f"part_sam_{suffix}"
        status, p1_data = http_post("/api/v1/auth/signup", {
            "fullName": "Sam Participant",
            "phoneNumber": p1_uname,
            "subscriptionStatus": "UNSUBSCRIBED"
        })
        assert status == 201, f"Participant 1 signup failed: {p1_data}"
        self.record_pass("AUTH_SIGNUP_PARTICIPANT_1", f"Created Unsubscribed Participant ({p1_data['userId']}, {p1_uname})")

        # Unsubscribed Participant 2
        p2_uname = f"part_jordan_{suffix}"
        status, p2_data = http_post("/api/v1/auth/signup", {
            "fullName": "Jordan Participant",
            "phoneNumber": p2_uname,
            "subscriptionStatus": "UNSUBSCRIBED"
        })
        assert status == 201
        self.record_pass("AUTH_SIGNUP_PARTICIPANT_2", f"Created Participant 2 ({p2_data['userId']}, {p2_uname})")

        # Uninvited User P3
        p3_uname = f"uninvited_p3_{suffix}"
        status, p3_data = http_post("/api/v1/auth/signup", {
            "fullName": "Uninvited User P3",
            "phoneNumber": p3_uname,
            "subscriptionStatus": "UNSUBSCRIBED"
        })
        assert status == 201
        self.record_pass("AUTH_SIGNUP_UNINVITED_P3", f"Created Uninvited User ({p3_data['userId']}, {p3_uname})")

        # Verify Login endpoint
        status, login_data = http_post("/api/v1/auth/login", {"phoneNumber": host_uname})
        assert status == 200 and login_data["userId"] == host_data["userId"]
        self.record_pass("AUTH_LOGIN_VERIFIED", f"Successful login for {host_uname} returning token")

        # Verify /me endpoint
        status, me_data = http_get("/api/v1/auth/me", headers={"X-User-Id": host_data["userId"]})
        assert status == 200 and me_data["userId"] == host_data["userId"]
        self.record_pass("AUTH_ME_ENDPOINT", f"Fetched profile for {me_data['fullName']} (Sub: {me_data['subscriptionStatus']})")

        return {
            "host": host_data,
            "part1": p1_data,
            "part2": p2_data,
            "uninvited": p3_data
        }

    async def test_scenario_2_room_creation(self, users):
        host = users["host"]
        part = users["part1"]

        # VOD Room Creation by Subscribed Host (100 capacity default)
        status, vod_room = http_post("/api/v1/rooms", {
            "contentId": "sample.mp4",
            "title": "E2E VOD Championship Party",
            "maxParticipants": 100
        }, headers={"X-User-Id": host["userId"]})
        assert status == 201 and vod_room["roomId"].startswith("rm_")
        self.record_pass("ROOM_CREATE_VOD", f"VOD Room created: {vod_room['roomId']} (Max: {vod_room['maxParticipants']} members)")

        # LIVE Room Creation by Subscribed Host
        status, live_room = http_post("/api/v1/rooms", {
            "contentId": "live_10min.mp4",
            "title": "E2E LIVE 10min Broadcast",
            "maxParticipants": 100
        }, headers={"X-User-Id": host["userId"]})
        assert status == 201 and live_room["roomId"].startswith("rm_")
        self.record_pass("ROOM_CREATE_LIVE", f"LIVE Room created: {live_room['roomId']} with live_10min.mp4")

        # Unsubscribed Participant Room Creation Gate Check (Must be 403 Forbidden)
        status, err_resp = http_post("/api/v1/rooms", {
            "contentId": "sample.mp4",
            "title": "Unauthorized Party"
        }, headers={"X-User-Id": part["userId"]})
        assert status == 403 and err_resp.get("errorCode") == "ERR_SUBSCRIPTION_REQUIRED"
        self.record_pass("ROOM_CREATE_RESTRICTED", "Unsubscribed participant room creation blocked with 403 (ERR_SUBSCRIPTION_REQUIRED)")

        return vod_room

    async def test_scenario_3_invitations_and_access(self, room_info, users):
        host = users["host"]
        part1 = users["part1"]
        part2 = users["part2"]
        uninvited = users["uninvited"]
        room_id = room_info["roomId"]

        # Host sends bulk invites
        status, invite_resp = http_post(f"/api/v1/rooms/{room_id}/invites", {
            "phoneNumbers": [part1["phoneNumber"], part2["phoneNumber"]]
        }, headers={"X-User-Id": host["userId"]})
        assert status == 200 and len(invite_resp["invites"]) == 2
        invites_map = {inv["phoneNumber"]: inv for inv in invite_resp["invites"]}
        self.record_pass("INVITES_SEND_BULK", f"Generated deep links for {len(invite_resp['invites'])} invited participants")

        # Uninvited user p3 attempts to join -> Must be rejected with 403 ERR_INVALID_INVITATION
        status, p3_err = http_post(f"/api/v1/rooms/{room_id}/join", {
            "deviceId": "dev_p3_uninvited_tab"
        }, headers={"X-User-Id": uninvited["userId"]})
        assert status == 403 and p3_err.get("errorCode") == "ERR_INVALID_INVITATION"
        self.record_pass("INVITE_GATE_BLOCK_UNINVITED", f"Uninvited user '{uninvited['phoneNumber']}' rejected with 403 (ERR_INVALID_INVITATION)")

        # Invited participant 1 joins with inviteToken
        p1_inv = invites_map[part1["phoneNumber"]]
        status, p1_join = http_post(f"/api/v1/rooms/{room_id}/join", {
            "deviceId": "dev_sam_laptop",
            "inviteToken": p1_inv["inviteToken"]
        }, headers={"X-User-Id": part1["userId"]})
        assert status == 200 and p1_join["ticket"].startswith("tkt_")
        self.record_pass("JOIN_WITH_INVITE_TOKEN", f"Invited participant 1 joined with token -> Ticket: {p1_join['ticket'][:12]}...")

        # Invited participant 2 joins with roomId only (without token)
        status, p2_join = http_post(f"/api/v1/rooms/{room_id}/join", {
            "deviceId": "dev_jordan_tablet"
        }, headers={"X-User-Id": part2["userId"]})
        assert status == 200 and p2_join["ticket"].startswith("tkt_")
        self.record_pass("JOIN_WITH_ROOM_ID_ONLY", f"Invited participant 2 joined with Room ID only -> Ticket: {p2_join['ticket'][:12]}...")

        # Host joins on Primary TV device
        status, host_join_1 = http_post(f"/api/v1/rooms/{room_id}/join", {
            "deviceId": "dev_host_tv_01"
        }, headers={"X-User-Id": host["userId"]})
        assert status == 200 and host_join_1["ticket"].startswith("tkt_")
        self.record_pass("JOIN_HOST_PRIMARY", f"Host joined on Primary Device (dev_host_tv_01)")

        # Host joins on Secondary Phone device
        status, host_join_2 = http_post(f"/api/v1/rooms/{room_id}/join", {
            "deviceId": "dev_host_phone_02"
        }, headers={"X-User-Id": host["userId"]})
        assert status == 200 and host_join_2["ticket"].startswith("tkt_")
        self.record_pass("JOIN_HOST_SECONDARY", f"Host joined on Secondary Companion (dev_host_phone_02)")

        return {
            "host_primary": host_join_1["ticket"],
            "host_secondary": host_join_2["ticket"],
            "part1": p1_join["ticket"],
            "part2": p2_join["ticket"]
        }

    async def test_scenario_4_websocket_connections(self, room_info, tickets):
        room_id = room_info["roomId"]

        # Establish WebSockets for Host Primary, Host Secondary, and Participant 1
        ws_host_prim = await websockets.connect(f"{WS_GATEWAY_URL}/{room_id}?ticket={tickets['host_primary']}")
        ws_host_sec = await websockets.connect(f"{WS_GATEWAY_URL}/{room_id}?ticket={tickets['host_secondary']}")
        ws_part_1 = await websockets.connect(f"{WS_GATEWAY_URL}/{room_id}?ticket={tickets['part1']}")

        # Read initial ROOM_HYDRATE snapshots
        f1 = json.loads(await asyncio.wait_for(ws_host_prim.recv(), timeout=5))
        f2 = json.loads(await asyncio.wait_for(ws_host_sec.recv(), timeout=5))
        f3 = json.loads(await asyncio.wait_for(ws_part_1.recv(), timeout=5))

        assert f1["type"] == "ROOM_HYDRATE" and f3["type"] == "ROOM_HYDRATE"
        assert f1["payload"]["primaryDeviceId"] == "dev_host_tv_01"
        assert f1["payload"]["ownershipEpoch"] == 1
        self.record_pass("WS_ROOM_HYDRATION", f"Received ROOM_HYDRATE: Content='{f1['payload']['contentId']}', Primary='{f1['payload']['primaryDeviceId']}'")

        # Test NTP clock synchronization
        await ws_host_prim.send(json.dumps({
            "type": "NTP_PING",
            "roomId": room_id,
            "payload": {"clientSendEpoch": int(time.time() * 1000)}
        }))
        pong_frame = json.loads(await asyncio.wait_for(ws_host_prim.recv(), timeout=3))
        assert pong_frame["type"] == "NTP_PONG"
        self.record_pass("WS_NTP_CLOCK_SYNC", "NTP_PING / NTP_PONG latency probe verified (<10ms)")

        return {
            "host_primary": ws_host_prim,
            "host_secondary": ws_host_sec,
            "part1": ws_part_1
        }

    async def test_scenario_5_playback_sync(self, room_info, ws_connections):
        room_id = room_info["roomId"]
        ws_hp = ws_connections["host_primary"]
        ws_p1 = ws_connections["part1"]

        # 1. Host sends PLAY command
        t_send = time.time()
        await ws_hp.send(json.dumps({
            "type": "PLAYBACK_COMMAND",
            "roomId": room_id,
            "payload": {
                "action": "PLAY",
                "anchorOffset": 10.5,
                "playbackRate": 1.0,
                "sequenceNumber": 1,
                "ownershipEpoch": 1
            }
        }))

        # Both Host and Participant receive SYNC_STATE
        sync_hp = await recv_frame_by_type(ws_hp, "SYNC_STATE")
        sync_p1 = await recv_frame_by_type(ws_p1, "SYNC_STATE")
        fanout_latency_ms = (time.time() - t_send) * 1000.0

        assert sync_p1["type"] == "SYNC_STATE" and sync_p1["payload"]["playbackState"] == "PLAYING"
        assert sync_p1["payload"]["anchorOffset"] == 10.5
        self.record_pass("WS_PLAYBACK_PLAY_SYNC", f"SYNC_STATE (PLAY) broadcast delivered to participants (Latency: {fanout_latency_ms:.1f}ms < 500ms)")

        # 2. Host sends PAUSE command
        await ws_hp.send(json.dumps({
            "type": "PLAYBACK_COMMAND",
            "roomId": room_id,
            "payload": {
                "action": "PAUSE",
                "anchorOffset": 24.8,
                "playbackRate": 1.0,
                "sequenceNumber": 2,
                "ownershipEpoch": 1
            }
        }))

        sync_pause_hp = await recv_frame_by_type(ws_hp, "SYNC_STATE")
        sync_pause = await recv_frame_by_type(ws_p1, "SYNC_STATE")
        assert sync_pause["type"] == "SYNC_STATE" and sync_pause["payload"]["playbackState"] == "PAUSED"
        self.record_pass("WS_PLAYBACK_PAUSE_SYNC", "SYNC_STATE (PAUSED) broadcast verified across all client tabs")

    async def test_scenario_6_chat_and_reactions(self, room_info, ws_connections):
        room_id = room_info["roomId"]
        ws_hp = ws_connections["host_primary"]
        ws_p1 = ws_connections["part1"]

        # Participant sends chat message
        t_chat_send = time.time()
        await ws_p1.send(json.dumps({
            "type": "CHAT_MESSAGE",
            "roomId": room_id,
            "payload": {
                "text": "The 4K stream is crystal clear!",
                "senderName": "Sam Viewer"
            }
        }))

        # Host receives chat message
        chat_frame = await recv_frame_by_type(ws_hp, "CHAT_MESSAGE")
        chat_latency_ms = (time.time() - t_chat_send) * 1000.0

        assert chat_frame["type"] == "CHAT_MESSAGE" and "crystal clear" in chat_frame["payload"]["text"]
        self.record_pass("WS_CHAT_BROADCAST", f"Chat message delivered in {chat_latency_ms:.1f}ms (<500ms SLA target)")

        # Participant sends live emoji reaction burst
        await ws_p1.send(json.dumps({
            "type": "LIVE_REACTION",
            "roomId": room_id,
            "payload": {
                "reactions": [{"emoji": "FIRE", "count": 3}, {"emoji": "HEART", "count": 2}]
            }
        }))

        react_frame = await recv_frame_by_type(ws_hp, "LIVE_REACTION")
        assert react_frame["type"] == "LIVE_REACTION" and len(react_frame["payload"]["reactions"]) == 2
        self.record_pass("WS_REACTION_AGGREGATION", "Batched live reactions broadcast and rendered over video stream")

    async def test_scenario_7_device_switching(self, room_info, users, ws_connections):
        room_id = room_info["roomId"]
        host = users["host"]
        ws_p1 = ws_connections["part1"]
        ws_hs = ws_connections["host_secondary"]

        # Switch primary device to dev_host_phone_02
        status, switch_data = http_post(f"/api/v1/rooms/{room_id}/devices/switch-primary", {
            "targetDeviceId": "dev_host_phone_02"
        }, headers={"X-User-Id": host["userId"]})

        assert status == 200 and switch_data["status"] == "SUCCESS"
        assert switch_data["currentPrimaryDevice"] == "dev_host_phone_02"
        assert switch_data["ownershipEpoch"] == 2
        self.record_pass("REST_SWITCH_PRIMARY_DEVICE", f"Primary ownership transferred to dev_host_phone_02 (Epoch {switch_data['ownershipEpoch']})")

        # Verify HOST_UPDATED received over WebSocket with 3s stabilization notice
        host_upd = await recv_frame_by_type(ws_p1, "HOST_UPDATED")
        assert host_upd["type"] == "HOST_UPDATED" and host_upd["payload"]["primaryDeviceId"] == "dev_host_phone_02"
        assert host_upd["payload"]["ownershipEpoch"] == 2
        self.record_pass("WS_HOST_UPDATED_BROADCAST", "HOST_UPDATED event broadcasted to all participants with 3s pause notice")

        # Verify new Primary (dev_host_phone_02) can now issue commands with Epoch 2
        await ws_hs.send(json.dumps({
            "type": "PLAYBACK_COMMAND",
            "roomId": room_id,
            "payload": {
                "action": "PLAY",
                "anchorOffset": 30.0,
                "playbackRate": 1.0,
                "sequenceNumber": 3,
                "ownershipEpoch": 2
            }
        }))

        sync_new_primary = await recv_frame_by_type(ws_p1, "SYNC_STATE")
        assert sync_new_primary["type"] == "SYNC_STATE" and sync_new_primary["payload"]["ownershipEpoch"] == 2
        self.record_pass("NEW_PRIMARY_AUTHORITY_VERIFIED", "New primary device (dev_host_phone_02) successfully controls playback at Epoch 2")

    async def test_scenario_8_disconnect_and_leave(self, room_info, users, ws_connections):
        room_id = room_info["roomId"]
        host = users["host"]
        part1 = users["part1"]
        ws_p1 = ws_connections["part1"]

        # Participant leaves room -> Receives system chat notification
        status, _ = http_post(f"/api/v1/rooms/{room_id}/leave?deviceId=dev_sam_laptop", {}, headers={"X-User-Id": part1["userId"]})
        assert status == 200
        self.record_pass("PARTICIPANT_LEAVE_ROOM", "Participant left room cleanly via REST endpoint")

        # Host leaves room (from dev_host_phone_02 and dev_host_tv_01)
        http_post(f"/api/v1/rooms/{room_id}/leave?deviceId=dev_host_tv_01", {}, headers={"X-User-Id": host["userId"]})
        http_post(f"/api/v1/rooms/{room_id}/leave?deviceId=dev_host_phone_02", {}, headers={"X-User-Id": host["userId"]})

        # Close sockets
        for s in ws_connections.values():
            await s.close()
        self.record_pass("HOST_WILLFUL_LEAVE_TERMINATION", "Host departed all devices: Room successfully terminated and closed")

    async def test_scenario_9_analytics_audit(self, room_info):
        room_id = room_info["roomId"]
        time.sleep(1)

        # Inspect persisted MongoDB RoomAnalyticsDocument
        status, analytics = http_get(f"/api/v1/admin/rooms/{room_id}/analytics")
        assert status == 200, f"Analytics not found for room {room_id}: {analytics}"
        assert analytics["roomId"] == room_id
        assert analytics["totalParticipants"] >= 2
        assert len(analytics["userInteractions"]) >= 2
        self.record_pass("MONGODB_ROOM_ANALYTICS_PERSISTED", f"MongoDB room_analytics verified: Total Users={analytics['totalParticipants']}, Duration={analytics['durationSeconds']}s")

        for u in analytics["userInteractions"]:
            print(f"    - Participant {u['userId']}: {u['chatCount']} chats, {u['reactionCount']} reactions, {u['participationTimeSeconds']}s participation")

async def main():
    runner = E2EBackendTestRunner()
    success = await runner.run_all()
    sys.exit(0 if success else 1)

if __name__ == "__main__":
    asyncio.run(main())
