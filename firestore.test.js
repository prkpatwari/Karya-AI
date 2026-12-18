const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_exec_01";
const BOB_UID = "bob_exec_02";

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

test("Unauthenticated user cannot read or write tasks or meta", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("tasks").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("tasks")
      .doc("task_1")
      .set({
        userId: ALICE_UID,
        title: "Unauthorized Task",
        deadlineLabel: "Today, 5:00 PM",
        deadlineEpochMs: Date.now() + 3600000,
        status: "pending",
        auditSyncStatus: "none",
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("meta")
      .doc("profile")
      .get()
  );
});

test("Owner can list empty subcollection, create pending task, reschedule, complete, and retry audit sync", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const tasksRef = aliceDb.collection("users").doc(ALICE_UID).collection("tasks");
  const created = new Date(Date.now() - 10000);

  // Empty list query succeeds (no existing() inspection in allow list)
  await assertSucceeds(tasksRef.get());

  // Create mirrors Kotlin TaskRepository.createTask payload (no @DocumentId `id` field)
  await assertSucceeds(
    tasksRef.doc("task_audit_1").set({
      userId: ALICE_UID,
      title: "Daily Branch Audit Checklist",
      deadlineLabel: "Today, 5:00 PM",
      deadlineEpochMs: Date.now() + 7200000,
      status: "pending",
      auditSyncStatus: "none",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reschedule pending task
  await assertSucceeds(
    tasksRef.doc("task_audit_1").update({
      deadlineLabel: "Tomorrow, 10:00 AM",
      deadlineEpochMs: Date.now() + 86400000,
      followUpNote: "Moved after regional manager call",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Complete task with local_only audit status
  const completedAt = new Date(Date.now() - 1500);
  await assertSucceeds(
    tasksRef.doc("task_audit_1").update({
      status: "completed",
      completedAt,
      auditSyncStatus: "local_only",
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  // Terminal state blocks editing title once completed
  await assertFails(
    tasksRef.doc("task_audit_1").update({
      title: "Tampered Audit Title",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state allows retrying Google Calendar webhook auditSyncStatus
  await assertSucceeds(
    tasksRef.doc("task_audit_1").update({
      auditSyncStatus: "synced",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Rejects ghost fields, @DocumentId id key, future timestamps, and immutable field mutation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const tasksRef = aliceDb.collection("users").doc(ALICE_UID).collection("tasks");
  const nowPast = new Date(Date.now() - 5000);

  // Ghost field rejected
  await assertFails(
    tasksRef.doc("task_ghost").set({
      userId: ALICE_UID,
      title: "Valid Title",
      deadlineLabel: "Today",
      deadlineEpochMs: Date.now(),
      status: "pending",
      auditSyncStatus: "none",
      isAdmin: true,
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );

  // @DocumentId `id` field rejected
  await assertFails(
    tasksRef.doc("task_with_id").set({
      id: "task_with_id",
      userId: ALICE_UID,
      title: "Task with ID field",
      deadlineLabel: "Today",
      deadlineEpochMs: Date.now(),
      status: "pending",
      auditSyncStatus: "none",
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );

  // Future timestamp rejected
  await assertFails(
    tasksRef.doc("task_future").set({
      userId: ALICE_UID,
      title: "Future Timestamp Task",
      deadlineLabel: "Today",
      deadlineEpochMs: Date.now(),
      status: "pending",
      auditSyncStatus: "none",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Immutable createdAt mutation rejected
  await assertSucceeds(
    tasksRef.doc("task_ok").set({
      userId: ALICE_UID,
      title: "Review staff tracker",
      deadlineLabel: "Tomorrow, 11:00 AM",
      deadlineEpochMs: Date.now() + 3600000,
      status: "pending",
      auditSyncStatus: "none",
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );

  await assertFails(
    tasksRef.doc("task_ok").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice tasks and meta", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("tasks")
      .doc("alice_task")
      .set({
        userId: ALICE_UID,
        title: "Follow up on FD renewal call",
        deadlineLabel: "Today, 6:30 PM",
        deadlineEpochMs: Date.now() + 5000000,
        status: "pending",
        auditSyncStatus: "none",
        createdAt: new Date(Date.now() - 10000),
        updatedAt: new Date(Date.now() - 10000),
      });
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("meta")
      .doc("profile")
      .set({
        userId: ALICE_UID,
        demoSeeded: true,
        preferredLanguage: "BILINGUAL",
        createdAt: new Date(Date.now() - 10000),
        updatedAt: new Date(Date.now() - 10000),
      });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("tasks").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("tasks")
      .doc("alice_task")
      .update({ title: "Hijacked" })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("meta")
      .doc("profile")
      .get()
  );
});

test("Owner can create and update UserMeta preferences", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const metaRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("meta")
    .doc("profile");
  const nowPast = new Date(Date.now() - 5000);

  await assertSucceeds(
    metaRef.set({
      userId: ALICE_UID,
      demoSeeded: true,
      preferredLanguage: "BILINGUAL",
      createdAt: nowPast,
      updatedAt: nowPast,
    })
  );

  await assertSucceeds(
    metaRef.update({
      preferredLanguage: "TE",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    metaRef.update({
      preferredLanguage: "FR",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
