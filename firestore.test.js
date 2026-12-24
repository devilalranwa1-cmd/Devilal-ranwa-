const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_01";
const BOB_UID = "bob_uid_02";
const EVE_UID = "eve_uid_03";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function past(ms = 5000) {
  return new Date(Date.now() - ms);
}

test("Unauthenticated users are denied across all collections", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("directory").where("discoverable", "==", true).get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("contacts").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("call_logs").get());
  await assertFails(db.collection("calls").where("participantIds", "array-contains", ALICE_UID).get());
});

test("User profile: owner can create & update; PII isolated from others; no ghost fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = past(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      callTonesEnabled: true,
      themeMode: "DARK",
      discoverable: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Partial update preserving createdAt
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice Sharma",
      updatedAt: past(1000),
    })
  );

  // Bob cannot read or mutate Alice's profile
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked", updatedAt: past(500) }));

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Future",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: past(500),
    })
  );
});

test("Directory: opt-in discoverable query succeeds; unfiltered query and PII rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = past(10000);

  await assertSucceeds(
    aliceDb.collection("directory").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      callHandle: "alice",
      discoverable: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject PII field (email) in public directory
  await assertFails(
    bobDb.collection("directory").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      email: "bob@example.com",
      discoverable: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Discoverable query succeeds for Bob
  await assertSucceeds(
    bobDb.collection("directory").where("discoverable", "==", true).get()
  );

  // Unfiltered directory query denied
  await assertFails(bobDb.collection("directory").get());
});

test("Contacts & CallLogs: strict owner subcollection isolation and @DocumentId safety", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = past(8000);

  // Create contact (no `id` field)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("contacts").doc("c1").set({
      name: "Bob Verma",
      phone: "+919876543210",
      linkedUserId: BOB_UID,
      avatarColor: 0x006B5E,
      favorite: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject extra `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("contacts").doc("c2").set({
      id: "c2",
      name: "Bad",
      avatarColor: 0x006B5E,
      favorite: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob cannot list Alice's contacts
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("contacts").get());
  // Alice can list her own empty or populated contacts
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("contacts").get());

  // Call log create succeeds; update forbidden
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("call_logs").doc("l1").set({
      displayName: "Bob Verma",
      peerUserId: BOB_UID,
      avatarColor: 0x006B5E,
      callType: "VIDEO",
      direction: "OUTGOING",
      durationSeconds: 120,
      roomCode: "varta-1234",
      createdAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("call_logs").doc("l1").update({
      durationSeconds: 999,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("call_logs").get());
});

test("Calls signaling: participant isolation, action-based state machine, terminal locking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID).firestore();
  const ts = past(5000);

  // Alice calls Bob
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").set({
      callerId: ALICE_UID,
      calleeId: BOB_UID,
      callerName: "Alice",
      calleeName: "Bob",
      callType: "VIDEO",
      status: "RINGING",
      roomCode: "varta-9901",
      participantIds: [ALICE_UID, BOB_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Participant queries succeed; Eve denied; unfiltered query denied
  await assertSucceeds(bobDb.collection("calls").where("participantIds", "array-contains", BOB_UID).get());
  await assertFails(eveDb.collection("calls").doc("call_1").get());
  await assertFails(aliceDb.collection("calls").get());

  // Caller cannot accept their own call
  await assertFails(
    aliceDb.collection("calls").doc("call_1").update({
      status: "ACCEPTED",
      updatedAt: past(1000),
    })
  );

  // Bob accepts the call
  await assertSucceeds(
    bobDb.collection("calls").doc("call_1").update({
      status: "ACCEPTED",
      updatedAt: past(1000),
    })
  );

  // Switch VOICE/VIDEO during active call allowed
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_1").update({
      callType: "VOICE",
      updatedAt: past(800),
    })
  );

  // End call
  await assertSucceeds(
    bobDb.collection("calls").doc("call_1").update({
      status: "ENDED",
      updatedAt: past(500),
    })
  );

  // Terminal state lock: cannot reopen ENDED call
  await assertFails(
    aliceDb.collection("calls").doc("call_1").update({
      status: "ACCEPTED",
      updatedAt: past(100),
    })
  );
});
