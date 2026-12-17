const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write any finance collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("transactions").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Hacker",
      currencyCode: "USD",
      monthlyIncome: 5000,
      monthlySavingsTarget: 1000,
      riskTolerance: "BALANCED",
      onboardingCompleted: true,
      notificationsEnabled: true,
      dailyReminderHour: 9,
      nemoPersonality: "CHEERFUL",
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Owner can create and partially update UserProfile; cross-user and tampered payloads fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      currencyCode: "USD",
      monthlyIncome: 6500,
      monthlySavingsTarget: 1500,
      riskTolerance: "BALANCED",
      financialGoalSummary: "Build emergency fund",
      onboardingCompleted: true,
      notificationsEnabled: true,
      dailyReminderHour: 9,
      nemoPersonality: "CHEERFUL",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update succeeds while preserving createdAt & userId
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      monthlySavingsTarget: 1800,
      nemoPersonality: "COACH",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob cannot read or write Alice's profile
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Bob",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Alice cannot mutate createdAt or inject ghost field or future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      monthlyIncome: 7000,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Transactions subcollection enforces owner isolation, positive amount, and no @DocumentId id field", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_1").set({
      userId: ALICE_UID,
      title: "Trader Joes",
      amount: 64.5,
      type: "EXPENSE",
      category: "Food",
      note: "Weekly groceries",
      dateEpochMillis: Date.now() - 10000,
      source: "STATEMENT",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Query list on user-scoped subcollection succeeds for owner, fails for Bob
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("transactions").get()
  );

  // Partial update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_1").update({
      category: "Groceries",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject @DocumentId `id` field in payload and non-positive amount
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_2").set({
      id: "tx_2",
      userId: ALICE_UID,
      title: "Bad ID",
      amount: 10,
      type: "EXPENSE",
      category: "Other",
      dateEpochMillis: Date.now(),
      source: "MANUAL",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_3").set({
      userId: ALICE_UID,
      title: "Zero",
      amount: 0,
      type: "EXPENSE",
      category: "Other",
      dateEpochMillis: Date.now(),
      source: "MANUAL",
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Budgets, SavingsGoals, ChatMessages, and Insights enforce schema and ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Budget
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("budgets").doc("b_food").set({
      userId: ALICE_UID,
      category: "Food",
      monthlyLimit: 500,
      alertThresholdPercent: 80,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("budgets").get());

  // Goal
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("goals").doc("g_trip").set({
      userId: ALICE_UID,
      name: "Japan Trip",
      targetAmount: 4000,
      savedAmount: 1200,
      targetDateLabel: "Oct 2027",
      iconKey: "flight",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("goals").doc("g_trip").update({
      savedAmount: 1500,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("goals").get());

  // Chat message (immutable after create)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chatMessages").doc("msg_1").set({
      userId: ALICE_UID,
      role: "USER",
      text: "How am I doing on dining this month?",
      createdAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("chatMessages").doc("msg_1").update({
      text: "Tampered",
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("chatMessages").get());

  // Insight / Reminder
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("insights").doc("ins_1").set({
      userId: ALICE_UID,
      title: "Rent Reminder",
      message: "Rent is due in 3 days.",
      kind: "REMINDER",
      priority: "HIGH",
      acknowledged: false,
      dueDateLabel: "Dec 20",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("insights").doc("ins_1").update({
      acknowledged: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("insights").get());
});
