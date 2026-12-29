const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_uid_001";
const BOB = "bob_uid_002";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function nowPast() {
  return new Date(Date.now() - 2000);
}

test("Unauthenticated users are denied all access", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE).get());
  await assertFails(db.collection("users").doc(ALICE).collection("savings").get());
  await assertFails(db.collection("users").doc(ALICE).collection("reminders").get());
  await assertFails(db.collection("users").doc(ALICE).collection("notifications").get());
  await assertFails(
    db.collection("users").doc(ALICE).collection("savings").doc("s1").set({
      userId: ALICE,
      amount: 100,
      category: "DAILY_JAR",
      note: "Hack",
      dateKey: "2026-12-29",
      source: "MANUAL",
      createdAt: nowPast(),
      updatedAt: nowPast(),
    })
  );
});

test("User settings: owner create, partial update, immutable checks, cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const ts = nowPast();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).set({
      userId: ALICE,
      displayName: "Arun",
      dailyTarget: 200,
      monthlyGoal: 6000,
      currencySymbol: "₹",
      speechLanguage: "en-IN",
      autoReadAlerts: false,
      captureUpiOnly: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // List on /users is blocked
  await assertFails(aliceDb.collection("users").get());

  // Partial update allowed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).update({
      dailyTarget: 250,
      speechLanguage: "ta-IN",
      autoReadAlerts: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Invalid speechLanguage rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE).update({
      speechLanguage: "fr-FR",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read & write rejected
  await assertFails(bobDb.collection("users").doc(ALICE).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE).update({
      dailyTarget: 999,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Savings entries: owner CRUD, empty list, ghost field rejection, cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const ts = nowPast();

  // Empty subcollection list works without inspecting existing()
  await assertSucceeds(aliceDb.collection("users").doc(ALICE).collection("savings").get());

  // Valid create (no @DocumentId `id` field)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("savings").doc("save_1").set({
      userId: ALICE,
      amount: 150,
      category: "UPI_SAVE",
      note: "Skipped coffee",
      dateKey: "2026-12-29",
      source: "MANUAL",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject ghost `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE).collection("savings").doc("save_2").set({
      id: "save_2",
      userId: ALICE,
      amount: 100,
      category: "DAILY_JAR",
      note: "Bad id",
      dateKey: "2026-12-29",
      source: "MANUAL",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE).collection("savings").doc("save_3").set({
      userId: ALICE,
      amount: 100,
      category: "DAILY_JAR",
      note: "Future ts",
      dateKey: "2026-12-29",
      source: "MANUAL",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Partial update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("savings").doc("save_1").update({
      amount: 200,
      note: "Updated note",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE).collection("savings").doc("save_1").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject negative/zero amount
  await assertFails(
    aliceDb.collection("users").doc(ALICE).collection("savings").doc("save_1").update({
      amount: 0,
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE).collection("savings").get());
  await assertFails(bobDb.collection("users").doc(ALICE).collection("savings").doc("save_1").delete());

  // Owner delete succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE).collection("savings").doc("save_1").delete());
});

test("Reminders: owner CRUD, time bounds, partial toggle", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const ts = nowPast();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("reminders").doc("rem_1").set({
      userId: ALICE,
      title: "Nightly Savings Check",
      message: "Reply with how much you saved today",
      category: "SAVINGS",
      hour: 21,
      minute: 30,
      enabled: true,
      allowQuickReply: true,
      daysMask: 127,
      lastCompletedDate: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Partial toggle & completion update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("reminders").doc("rem_1").update({
      enabled: false,
      lastCompletedDate: "2026-12-29",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Invalid hour rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE).collection("reminders").doc("rem_1").update({
      hour: 25,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Invalid daysMask rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE).collection("reminders").doc("rem_1").update({
      daysMask: 0,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Notification logs: create, note reply update, TTS counter, shadow field denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const ts = nowPast();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("notifications").doc("log_1").set({
      userId: ALICE,
      appName: "GPay",
      packageName: "com.google.android.apps.nbu.paisa.user",
      title: "Received ₹250",
      body: "You received ₹250 from Karthik",
      userNote: "",
      detectedAmount: 250,
      loggedToSavings: false,
      readAloudCount: 0,
      kind: "TRANSACTION",
      receivedAtMillis: Date.now() - 5000,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Partial update: write note, mark logged, bump readAloudCount
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("notifications").doc("log_1").update({
      userNote: "Moved ₹250 into savings jar",
      loggedToSavings: true,
      readAloudCount: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject mutating original notification body on update
  await assertFails(
    aliceDb.collection("users").doc(ALICE).collection("notifications").doc("log_1").update({
      body: "Tampered body",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
