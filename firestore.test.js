const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";
const EVE_UID = "eve_uid_3";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function buildRoomPayload(hostUid, roomCode, publicRoom) {
  const ts = new Date(Date.now() - 1000);
  return {
    hostUid,
    roomCode,
    mode: publicRoom ? "QUICK_MATCH" : "CREATE_ROOM",
    phase: "WAITING_LOBBY",
    publicRoom,
    seed: 424242,
    difficulty: "NORMAL",
    memberUids: [hostUid],
    playerCount: 1,
    maxPlayers: 4,
    createdAt: ts,
    updatedAt: ts,
  };
}

function buildPlayerPayload(uid, roomId, hostRole) {
  return {
    playerUid: uid,
    roomId,
    name: "Operator",
    hostRole,
    x: 0.0,
    z: 0.0,
    yaw: 0.0,
    crouching: false,
    flashlightOn: true,
    uvMode: false,
    alive: true,
    hiding: false,
    sprinting: false,
    sanity: 100,
    updatedAt: new Date(Date.now() - 1000),
  };
}

test("Unauthenticated user: denied on users and rooms", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb
      .collection("rooms")
      .where("publicRoom", "==", true)
      .where("phase", "==", "WAITING_LOBBY")
      .get()
  );
  await assertFails(
    unauthDb.collection("rooms").doc("room_1234").set(buildRoomPayload(ALICE_UID, "1234", true))
  );
});

test("UserProfile: owner read/write succeeds; cross-user and ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Kaan",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "KaanPro",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijack",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost field / role escalation denied
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      isAdmin: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Rooms: quick match list aligns with rules; private rooms cannot be listed by strangers", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Public quick-match room
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_7711").set(buildRoomPayload(ALICE_UID, "7711", true))
  );
  // Private room
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_4821").set(buildRoomPayload(ALICE_UID, "4821", false))
  );

  // Bob queries open public quick-match rooms (allowed)
  await assertSucceeds(
    bobDb
      .collection("rooms")
      .where("publicRoom", "==", true)
      .where("phase", "==", "WAITING_LOBBY")
      .get()
  );

  // Bob cannot run unfiltered list on rooms (would expose private rooms)
  await assertFails(bobDb.collection("rooms").get());

  // Bob CAN get private room directly if he knows exact code document ID while WAITING_LOBBY
  await assertSucceeds(bobDb.collection("rooms").doc("room_4821").get());
});

test("Room lifecycle: join, subcollection sync, host start, terminal GAME_OVER lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_4821").set(buildRoomPayload(ALICE_UID, "4821", false))
  );
  await assertSucceeds(
    aliceDb
      .collection("rooms")
      .doc("room_4821")
      .collection("players")
      .doc(ALICE_UID)
      .set(buildPlayerPayload(ALICE_UID, "room_4821", true))
  );

  // Non-member Eve cannot read players or write actions
  await assertFails(
    eveDb.collection("rooms").doc("room_4821").collection("players").get()
  );
  await assertFails(
    eveDb.collection("rooms").doc("room_4821").collection("actions").doc("a1").set({
      senderUid: EVE_UID,
      senderName: "Eve",
      kind: "DOOR_TOGGLE",
      value: "d1",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Bob joins room cleanly
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_4821").update({
      memberUids: [ALICE_UID, BOB_UID],
      playerCount: 2,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Bob syncs his own player state including STUN endpoint, cannot spoof Alice's player doc
  await assertSucceeds(
    bobDb
      .collection("rooms")
      .doc("room_4821")
      .collection("players")
      .doc(BOB_UID)
      .set(buildPlayerPayload(BOB_UID, "room_4821", false))
  );
  await assertSucceeds(
    bobDb
      .collection("rooms")
      .doc("room_4821")
      .collection("players")
      .doc(BOB_UID)
      .update({
        stunIp: "203.0.113.10",
        stunPort: 51234,
        lanIp: "192.168.1.42",
        lanPort: 51234,
        updatedAt: new Date(Date.now() - 450),
      })
  );
  await assertFails(
    bobDb
      .collection("rooms")
      .doc("room_4821")
      .collection("players")
      .doc(BOB_UID)
      .update({
        stunPort: 99999,
        updatedAt: new Date(Date.now() - 440),
      })
  );
  await assertFails(
    bobDb
      .collection("rooms")
      .doc("room_4821")
      .collection("players")
      .doc(ALICE_UID)
      .update({ x: 99.0, updatedAt: new Date(Date.now() - 400) })
  );

  // Host starts match & writes world sync; non-host Bob cannot write world sync
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_4821").update({
      phase: "PLAYING",
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertSucceeds(
    aliceDb
      .collection("rooms")
      .doc("room_4821")
      .collection("sync")
      .doc("world")
      .set({
        hostUid: ALICE_UID,
        fusesInstalled: 1,
        serverBooted: false,
        airlockOpen: false,
        openDoors: ["d1"],
        unlockedDoors: ["d1"],
        monsters: [{ name: "YANKI-01", x: 1.5, z: 2.5, yaw: 0.0, state: "PATROL" }],
        updatedAt: new Date(Date.now() - 300),
      })
  );
  await assertFails(
    bobDb
      .collection("rooms")
      .doc("room_4821")
      .collection("sync")
      .doc("world")
      .update({ fusesInstalled: 3, updatedAt: new Date(Date.now() - 250) })
  );

  // Actions are append-only (no update)
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_4821").collection("actions").doc("act_1").set({
      senderUid: BOB_UID,
      senderName: "Bob",
      kind: "COLLECT_FUSE",
      value: "fuse_0",
      createdAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    bobDb.collection("rooms").doc("room_4821").collection("actions").doc("act_1").update({
      value: "tampered",
    })
  );

  // Host ends match -> GAME_OVER locks room updates
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_4821").update({
      phase: "GAME_OVER",
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    aliceDb.collection("rooms").doc("room_4821").update({
      phase: "PLAYING",
      updatedAt: new Date(Date.now() - 50),
    })
  );
});

test("ElevatorHub & 15-player room: owner-only hub occupant, distributed elevator control, and 15-player boarding", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);

  // Unauthenticated denied
  await assertFails(unauthDb.collection("hubs").doc("hub_01").get());

  // Hub creation & occupant presence
  await assertSucceeds(
    aliceDb.collection("hubs").doc("hub_01").set({
      hubCode: "HUB-01",
      publicHub: true,
      maxOccupants: 24,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("hubs").doc("hub_01").collection("occupants").doc(ALICE_UID).set({
      playerUid: ALICE_UID,
      hubId: "hub_01",
      name: "Alice",
      x: 0.0,
      z: -4.0,
      yaw: 0.0,
      elevatorId: "elev_4",
      stunIp: "203.0.113.10",
      stunPort: 50001,
      lanIp: "192.168.1.10",
      lanPort: 50001,
      heartbeatMs: Date.now(),
      updatedAt: ts,
    })
  );

  // Bob cannot spoof Alice's occupant doc
  await assertFails(
    bobDb.collection("hubs").doc("hub_01").collection("occupants").doc(ALICE_UID).update({
      elevatorId: "elev_1",
      updatedAt: ts,
    })
  );

  // Distributed elevator controller: Alice controls elev_4 (15-player), Bob controls elev_2 (4-player)
  await assertSucceeds(
    aliceDb.collection("hubs").doc("hub_01").collection("elevators").doc("elev_4").set({
      elevId: "elev_4",
      hubId: "hub_01",
      capacity: 15,
      controllerUid: ALICE_UID,
      phase: "COUNTDOWN",
      countdownEndsAtMs: Date.now() + 10000,
      targetRoomCode: "",
      targetHostUid: "",
      targetSeed: 0,
      riderUids: [ALICE_UID],
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("hubs").doc("hub_01").collection("elevators").doc("elev_2").set({
      elevId: "elev_2",
      hubId: "hub_01",
      capacity: 4,
      controllerUid: BOB_UID,
      phase: "COUNTDOWN",
      countdownEndsAtMs: Date.now() + 10000,
      targetRoomCode: "",
      targetHostUid: "",
      targetSeed: 0,
      riderUids: [BOB_UID],
      updatedAt: ts,
    })
  );

  // Invalid elevator capacity denied
  await assertFails(
    bobDb.collection("hubs").doc("hub_01").collection("elevators").doc("elev_1").set({
      elevId: "elev_1",
      hubId: "hub_01",
      capacity: 99,
      controllerUid: BOB_UID,
      phase: "IDLE",
      countdownEndsAtMs: 0,
      targetRoomCode: "",
      targetHostUid: "",
      targetSeed: 0,
      riderUids: [],
      updatedAt: ts,
    })
  );

  // 15-player ELEVATOR_BOARD room creation in PLAYING phase & immediate join
  await assertSucceeds(
    aliceDb.collection("rooms").doc("room_9015").set({
      hostUid: ALICE_UID,
      roomCode: "9015",
      mode: "ELEVATOR_BOARD",
      phase: "PLAYING",
      publicRoom: false,
      seed: 551199,
      difficulty: "NORMAL",
      memberUids: [ALICE_UID],
      playerCount: 1,
      maxPlayers: 15,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("rooms").doc("room_9015").update({
      memberUids: [ALICE_UID, BOB_UID],
      playerCount: 2,
      updatedAt: new Date(Date.now() - 400),
    })
  );
});
