const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";
const CHARLIE_UID = "charlie_uid_789";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
}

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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("conversations").where("participantUids", "array-contains", ALICE_UID).get());
  await assertFails(unauthDb.collection("directory").doc("abc123def456").get());
});

test("User vault profile enforces strict PII isolation and valid schema", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate(5000);
  const phoneHash = "a".repeat(64);

  const validProfile = {
    userId: ALICE_UID,
    displayName: "Alice Nova",
    phoneNumber: "+15550101234",
    phoneHash,
    passwordSalt: "randomSaltBase64Value",
    passwordHash: "pbkdf2HashValue1234567890abcdef",
    publicKeyFingerprint: "9F2C-88A1-4B0E",
    publicKeyBase64: "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8A",
    statusText: "Encrypted & online",
    createdAt: now,
    updatedAt: now,
  };

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validProfile));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice K.",
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user PII read/write must fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).set({ ...validProfile, userId: BOB_UID }));

  // Tampered future timestamp must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Future Alice",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Ghost field injection must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );
});

test("Directory blocks list scraping and allows owner-only mutations", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const phoneHash = "b".repeat(64);
  const now = pastDate(3000);

  await assertSucceeds(
    aliceDb.collection("directory").doc(phoneHash).set({
      ownerId: ALICE_UID,
      displayName: "Alice Nova",
      publicKeyBase64: "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8A",
      publicKeyFingerprint: "9F2C-88A1-4B0E",
      maskedPhone: "••• 1234",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Single-doc lookup by known phoneHash succeeds for signed-in peers
  await assertSucceeds(bobDb.collection("directory").doc(phoneHash).get());
  // Listing directory fails to prevent scraping
  await assertFails(bobDb.collection("directory").get());
  // Bob cannot overwrite Alice's directory entry
  await assertFails(
    bobDb.collection("directory").doc(phoneHash).update({
      displayName: "Hijacked",
      updatedAt: pastDate(500),
    })
  );
});

test("User contacts subcollection isolates ownership and enforces schema", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate(3000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("contacts").doc("contact_bob").set({
      userId: ALICE_UID,
      contactName: "Bob Vance",
      phoneNumber: "+15550109999",
      peerUid: BOB_UID,
      peerFingerprint: "7A1E-44D2-119C",
      peerPublicKeyBase64: "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8B",
      verified: true,
      avatarHue: 195,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("contacts").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("contacts").get());
});

test("Conversations, encrypted messages, and voice notes enforce participant isolation & query alignment", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = pastDate(4000);
  const convId = "conv_alice_bob";

  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).set({
      ownerId: ALICE_UID,
      participantUids: [ALICE_UID, BOB_UID],
      title: "Bob Vance",
      peerPhone: "+15550109999",
      lastMessagePreview: "Encrypted chat initialized",
      lastMessageType: "TEXT",
      encryptionAlgo: "AES-256-GCM",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered query succeeds for participant, unfiltered fails
  await assertSucceeds(
    bobDb.collection("conversations").where("participantUids", "array-contains", BOB_UID).get()
  );
  await assertFails(bobDb.collection("conversations").get());
  // Non-participant Charlie cannot read
  await assertFails(charlieDb.collection("conversations").doc(convId).get());

  // Bob sends an encrypted voice note message
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("messages").doc("msg_1").set({
      senderId: BOB_UID,
      senderName: "Bob Vance",
      participantUids: [ALICE_UID, BOB_UID],
      messageType: "VOICE_NOTE",
      cipherTextBase64: "encryptedVoiceCaptionCipherText==",
      ivBase64: "iv12bytesBase64==",
      keyChecksum: "9F2C88A1",
      audioBase64: "encryptedAudioBytesBase64Payload==",
      audioDurationSec: 7,
      waveformBars: [12, 34, 58, 42, 19],
      aiGenerated: false,
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // Alice queries messages with participantUids filter
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("messages")
      .where("participantUids", "array-contains", ALICE_UID)
      .get()
  );
const assert = require("node:assert");

  // Charlie cannot read Alice & Bob's message directly or via unfiltered query
  await assertFails(
    charlieDb.collection("conversations").doc(convId).collection("messages").doc("msg_1").get()
  );
  await assertFails(
    charlieDb.collection("conversations").doc(convId).collection("messages").get()
  );
  // Filtered query for Charlie returns empty (0 documents leaked)
  const charlieMsgs = await assertSucceeds(
    charlieDb.collection("conversations").doc(convId).collection("messages")
      .where("participantUids", "array-contains", CHARLIE_UID)
      .get()
  );
  assert.strictEqual(charlieMsgs.empty, true);
});

test("Call sessions enforce live filter/game updates and terminal ENDED state locking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastDate(5000);
  const convId = "conv_call_1";
  const callId = "call_1";

  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).set({
      ownerId: ALICE_UID,
      participantUids: [ALICE_UID, BOB_UID],
      title: "Bob Vance",
      lastMessagePreview: "Video call",
      lastMessageType: "CALL_LOG",
      encryptionAlgo: "AES-256-GCM",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("calls").doc(callId).set({
      callerId: ALICE_UID,
      callerName: "Alice Nova",
      participantUids: [ALICE_UID, BOB_UID],
      callType: "VIDEO",
      status: "RINGING",
      activeFilter: "NONE",
      activeGame: "TIC_TAC_TOE",
      gameStatePayload: "---------",
      durationSec: 0,
      createdAt: pastDate(3000),
      updatedAt: pastDate(3000),
    })
  );

  // Bob answers call
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("calls").doc(callId).update({
      status: "ACTIVE",
      updatedAt: pastDate(2000),
    })
  );

  // Alice changes filter and updates mini-game board
  await assertSucceeds(
    aliceDb.collection("conversations").doc(convId).collection("calls").doc(callId).update({
      activeFilter: "NEON_CYBER",
      activeGame: "TIC_TAC_TOE",
      gameStatePayload: "X--------",
      durationSec: 12,
      updatedAt: pastDate(1500),
    })
  );

  // Bob ends call
  await assertSucceeds(
    bobDb.collection("conversations").doc(convId).collection("calls").doc(callId).update({
      status: "ENDED",
      durationSec: 42,
      updatedAt: pastDate(1000),
    })
  );

  // Terminal state locking: no updates allowed after ENDED
  await assertFails(
    aliceDb.collection("conversations").doc(convId).collection("calls").doc(callId).update({
      activeFilter: "WARM_GLOW",
      activeGame: "NONE",
      gameStatePayload: "",
      durationSec: 43,
      updatedAt: pastDate(500),
    })
  );
});
