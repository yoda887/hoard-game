const { describe, it, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require("@firebase/rules-unit-testing");

const DATABASE_ID = "ai-studio-android-3d-7d870652-9202-4814-9438-c48de004659c";

let testEnv;

function validUserProgress(uid, overrides = {}) {
  const now = new Date();
  return {
    userId: uid,
    unlockedLevel: 6,
    woolCoins: 65,
    goldenHornCount: 2,
    swiftGallopCount: 1,
    firstVictoryDone: true,
    levelStars: [3, 3, 2, 2, 3, 3, 0, 0, 0, 0],
    weeklyStreak: 1,
    lastDailyQuestDate: "2026-12-16",
    completedDaysMask: 4,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validSessionDoc(uid, overrides = {}) {
  return {
    userId: uid,
    sessionNumber: 1,
    levelIndex: 0,
    timeToFirstInputMs: 1200,
    timeToFirstSheepMs: 8500,
    timeToFirstRewardMs: 42000,
    durationMs: 44000,
    idleStalls: 0,
    outcome: "victory",
    createdAt: new Date(),
    ...overrides,
  };
}

describe("Pastukh 3D Firestore Security Rules", () => {
  before(async () => {
    testEnv = await initializeTestEnvironment({
      projectId: "gen-lang-client-0860985958",
      firestore: {
        rules: fs.readFileSync("firestore.rules", "utf8"),
        host: "127.0.0.1",
        port: 8085,
      },
    });
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
  });

  after(async () => {
    await testEnv.cleanup();
  });

  it("denies all unauthenticated reads and writes", async () => {
    const unauthDb = testEnv.unauthenticatedContext().firestore({ databaseId: DATABASE_ID });
    await assertFails(unauthDb.collection("users").doc("alice").get());
    await assertFails(unauthDb.collection("users").doc("alice").set(validUserProgress("alice")));
    await assertFails(unauthDb.collection("users").doc("alice").collection("sessions").doc("s1").set(validSessionDoc("alice")));
  });

  it("allows owner to create, read, and update valid progress while preserving createdAt", async () => {
    const aliceDb = testEnv.authenticatedContext("alice").firestore({ databaseId: DATABASE_ID });
    const docRef = aliceDb.collection("users").doc("alice");
    const createdAt = new Date(Date.now() - 5000);

    await assertSucceeds(docRef.set(validUserProgress("alice", { createdAt })));
    await assertSucceeds(docRef.get());
    await assertSucceeds(
      docRef.update({
        woolCoins: 140,
        unlockedLevel: 2,
        updatedAt: new Date(),
      })
    );
    // Rejects tampering with immutable createdAt
    await assertFails(docRef.update({ createdAt: new Date() }));
    // Rejects unexpected extra fields
    await assertFails(docRef.update({ isAdmin: true }));
  });

  it("blocks cross-user reads, listing users, and cross-user writes", async () => {
    const aliceDb = testEnv.authenticatedContext("alice").firestore({ databaseId: DATABASE_ID });
    const bobDb = testEnv.authenticatedContext("bob").firestore({ databaseId: DATABASE_ID });

    await assertSucceeds(aliceDb.collection("users").doc("alice").set(validUserProgress("alice")));
    await assertFails(bobDb.collection("users").doc("alice").get());
    await assertFails(bobDb.collection("users").get());
    await assertFails(bobDb.collection("users").doc("alice").update({ woolCoins: 999 }));
  });

  it("validates session telemetry schema and isolates per user", async () => {
    const aliceDb = testEnv.authenticatedContext("alice").firestore({ databaseId: DATABASE_ID });
    const bobDb = testEnv.authenticatedContext("bob").firestore({ databaseId: DATABASE_ID });

    const sessionRef = aliceDb.collection("users").doc("alice").collection("sessions").doc("session_1");
    await assertSucceeds(sessionRef.set(validSessionDoc("alice")));
    await assertSucceeds(aliceDb.collection("users").doc("alice").collection("sessions").get());
    await assertFails(bobDb.collection("users").doc("alice").collection("sessions").doc("session_1").get());
    // Reject invalid outcome
    await assertFails(
      aliceDb
        .collection("users")
        .doc("alice")
        .collection("sessions")
        .doc("session_bad")
        .set(validSessionDoc("alice", { outcome: "hacked" }))
    );
  });

  it("enforces read-only liveops_config and owner-scoped valley_league writes", async () => {
    const unauthDb = testEnv.unauthenticatedContext().firestore({ databaseId: DATABASE_ID });
    const aliceDb = testEnv.authenticatedContext("alice").firestore({ databaseId: DATABASE_ID });
    const bobDb = testEnv.authenticatedContext("bob").firestore({ databaseId: DATABASE_ID });

    // liveops_config: authenticated clients may get, never write
    await assertFails(unauthDb.collection("liveops_config").doc("current").get());
    await assertSucceeds(aliceDb.collection("liveops_config").doc("current").get());
    await assertFails(aliceDb.collection("liveops_config").doc("current").set({ activeEventId: "hacked" }));

    // valley_league: owner can write their own score, other users can read but never tamper
    const entry = {
      userId: "alice",
      weekId: "2026-W51",
      displayName: "Алиса",
      score: 420,
      sheepContributed: 36,
      prestigeLevel: 1,
      updatedAt: new Date(),
    };
    const ref = aliceDb.collection("valley_league").doc("2026-W51_alice");
    await assertSucceeds(ref.set(entry));
    await assertSucceeds(bobDb.collection("valley_league").doc("2026-W51_alice").get());
    await assertFails(bobDb.collection("valley_league").doc("2026-W51_alice").update({ score: 999999 }));
    await assertFails(unauthDb.collection("valley_league").doc("2026-W51_alice").get());
  });
});
