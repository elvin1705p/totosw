const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const RECEIVER_UID = "receiver_alice";
const SENDER_UID = "sender_bob";
const INTRUDER_UID = "intruder_eve";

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

test("Unauthenticated user cannot read or write rooms or sessions", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("rooms").doc("123456").get());
  await assertFails(unauthDb.collection("rooms").get());
  await assertFails(
    unauthDb.collection("users").doc(RECEIVER_UID).collection("sessions").get()
  );
});

test("Listing rooms is always forbidden even when authenticated", async () => {
  const aliceDb = testEnv.authenticatedContext(RECEIVER_UID).firestore();
  await assertFails(aliceDb.collection("rooms").get());
});

test("Receiver creates room, appends ICE, Sender joins with answer & ICE, and status locks on complete", async () => {
  const aliceDb = testEnv.authenticatedContext(RECEIVER_UID).firestore();
  const bobDb = testEnv.authenticatedContext(SENDER_UID).firestore();
  const eveDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();

  const created = new Date(Date.now() - 5000);
  const roomRefAlice = aliceDb.collection("rooms").doc("482915");
  const roomRefBob = bobDb.collection("rooms").doc("482915");
  const roomRefEve = eveDb.collection("rooms").doc("482915");

  // Receiver creates room
  await assertSucceeds(
    roomRefAlice.set({
      receiverUid: RECEIVER_UID,
      receiverName: "Pixel 8 Pro",
      offerSdp: "v=0\r\no=- 12345 2 IN IP4 127.0.0.1\r\n",
      receiverIce: [],
      senderIce: [],
      status: "waiting",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Invalid room code format fails
  await assertFails(
    aliceDb.collection("rooms").doc("abc123").set({
      receiverUid: RECEIVER_UID,
      receiverName: "Pixel 8 Pro",
      offerSdp: "v=0\r\no=- 12345 2 IN IP4 127.0.0.1\r\n",
      receiverIce: [],
      senderIce: [],
      status: "waiting",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Receiver appends ICE candidate
  await assertSucceeds(
    roomRefAlice.update({
      receiverIce: ["0\n0\ncandidate:1 1 UDP 2122252543 192.168.1.5 54321 typ host"],
      updatedAt: new Date(Date.now() - 3000),
    })
  );

  // Sender reads and joins room
  await assertSucceeds(roomRefBob.get());
  await assertSucceeds(
    roomRefBob.update({
      senderUid: SENDER_UID,
      senderName: "Galaxy S24",
      answerSdp: "v=0\r\no=- 67890 2 IN IP4 127.0.0.1\r\n",
      status: "paired",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Intruder cannot hijack paired room or append ICE
  await assertFails(
    roomRefEve.update({
      senderUid: INTRUDER_UID,
      senderName: "Evil",
      answerSdp: "v=0\r\no=- 99999 2 IN IP4 127.0.0.1\r\n",
      status: "paired",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    roomRefEve.update({
      senderIce: ["0\n0\ncandidate:evil"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Sender appends ICE candidate
  await assertSucceeds(
    roomRefBob.update({
      senderIce: ["0\n0\ncandidate:2 1 UDP 2122252543 10.0.0.2 12345 typ host"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Transition to transferring then completed
  await assertSucceeds(
    roomRefBob.update({
      status: "transferring",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    roomRefAlice.update({
      status: "completed",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Terminal state locking: cannot update after completed
  await assertFails(
    roomRefAlice.update({
      status: "transferring",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("User transfer session history isolates per user and rejects extra fields", async () => {
  const aliceDb = testEnv.authenticatedContext(RECEIVER_UID).firestore();
  const bobDb = testEnv.authenticatedContext(SENDER_UID).firestore();
  const created = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(RECEIVER_UID)
      .collection("sessions")
      .doc("sess_1")
      .set({
        userId: RECEIVER_UID,
        direction: "received",
        peerName: "Galaxy S24",
        roomCode: "482915",
        fileCount: 3,
        totalBytes: 15400000,
        status: "completed",
        fileNames: ["foto1.jpg", "video.mp4", "doc.pdf"],
        createdAt: created,
        updatedAt: created,
      })
  );

  // Owner can list their own sessions (empty or populated)
  await assertSucceeds(
    aliceDb.collection("users").doc(RECEIVER_UID).collection("sessions").get()
  );

  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(RECEIVER_UID).collection("sessions").get()
  );

  // @DocumentId 'id' or ghost field rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(RECEIVER_UID)
      .collection("sessions")
      .doc("sess_2")
      .set({
        id: "sess_2",
        userId: RECEIVER_UID,
        direction: "sent",
        peerName: "Pixel 8",
        roomCode: "482915",
        fileCount: 1,
        totalBytes: 1024,
        status: "completed",
        fileNames: ["a.txt"],
        createdAt: created,
        updatedAt: created,
      })
  );
});
