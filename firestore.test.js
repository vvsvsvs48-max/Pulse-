const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_athlete_01";
const BOB_UID = "bob_athlete_02";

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

test("Unauthenticated users are denied across profiles, workouts, and devices", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("workouts").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Rogue",
      restingHr: 60,
      maxHr: 190,
      preferredUnit: "km",
      stravaConnected: false,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("UserProfile: owner create, partial update, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Runner",
      restingHr: 58,
      maxHr: 188,
      preferredUnit: "km",
      stravaConnected: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update of Strava connection & HR zones
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      stravaConnected: true,
      stravaAthleteName: "Alice R",
      stravaAthleteId: 987654,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field / role escalation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject cross-user read or write
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("WorkoutRecord: Kotlin create, Strava sync update, and security bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const workoutPayload = {
    userId: ALICE_UID,
    title: "Morning Tempo Run",
    activityType: "RUN",
    durationSeconds: 1840,
    distanceMeters: 5120.5,
    calories: 412,
    avgHeartRate: 154,
    maxHeartRate: 176,
    minHeartRate: 112,
    elevationGainMeters: 42.0,
    deviceName: "Boult Drift Pro",
    deviceBrand: "GOBOULT",
    hrSamples: [118, 145, 162, 174],
    routePoints: [
      { lat: 12.9716, lng: 77.5946, ele: 920.0, sec: 0 },
      { lat: 12.9728, lng: 77.5959, ele: 922.5, sec: 60 },
    ],
    syncedPlatforms: [],
    startedAtMillis: Date.now() - 1900000,
    createdAt: created,
    updatedAt: created,
  };

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("workouts").doc("w_001").set(workoutPayload)
  );

  // List query matching Kotlin FitnessRepository.observeWorkouts
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("workouts").orderBy("startedAtMillis", "desc").get()
  );

  // Partial update after Strava upload
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("workouts").doc("w_001").update({
      syncedPlatforms: ["STRAVA"],
      stravaActivityId: 123456789,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("workouts").doc("w_001").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject extra @DocumentId 'id' field in payload
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("workouts").doc("w_002").set({
      ...workoutPayload,
      id: "w_002",
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("workouts").doc("w_003").set({
      ...workoutPayload,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user read/write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("workouts").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("workouts").doc("w_001").delete());
});

test("PairedWearable: GoBoult and boAt device CRUD & cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 4000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc("AA_BB_CC_11_22_33").set({
      userId: ALICE_UID,
      name: "boAt Storm Call",
      macAddress: "AA:BB:CC:11:22:33",
      brand: "BOAT",
      batteryLevel: 84,
      lastBpm: 72,
      autoConnect: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("devices").doc("AA_BB_CC_11_22_33").update({
      name: "boAt Storm Call",
      brand: "BOAT",
      batteryLevel: 80,
      lastBpm: 142,
      autoConnect: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("devices").get());
});
