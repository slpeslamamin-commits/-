const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "owner_eslam";
const OWNER_EMAIL = "slpeslamamin@gmail.com";
const ALICE_UID = "alice_123";
const ALICE_EMAIL = "alice@gmail.com";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

async function seedProfile(uid, email, createdAtDate) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(uid).set({
      userId: uid,
      email,
      displayName: "Test User",
      hubHandle: "test_hub",
      bio: "bio",
      themeMode: "dark",
      totalVisits: 0,
      createdAt: createdAtDate,
      updatedAt: createdAtDate,
    });
  });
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Owner email (slpeslamamin@gmail.com) has full lifetime free access even after 30 days", async () => {
  const oldDate = new Date(Date.now() - 30 * 24 * 60 * 60 * 1000);
  await seedProfile(OWNER_UID, OWNER_EMAIL, oldDate);

  const ownerDb = testEnv
    .authenticatedContext(OWNER_UID, { email: OWNER_EMAIL, email_verified: true })
    .firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    ownerDb.collection("users").doc(OWNER_UID).collection("links").doc("yt_1").set({
      userId: OWNER_UID,
      platformKey: "youtube",
      title: "YouTube",
      handle: "@eslam",
      url: "https://youtube.com/@eslam",
      subtitle: "",
      colorHex: "#FF0000",
      customPlatform: false,
      active: true,
      featured: true,
      sortOrder: 0,
      visitCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Regular user can write during 3-day trial and is blocked after 3 days", async () => {
  const now = new Date(Date.now() - 1000);

  // Fresh user (within 3-day trial)
  await seedProfile(ALICE_UID, ALICE_EMAIL, new Date(Date.now() - 60 * 60 * 1000));
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true })
    .firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("links").doc("yt_1").set({
      userId: ALICE_UID,
      platformKey: "youtube",
      title: "YouTube",
      handle: "@alice",
      url: "https://youtube.com/@alice",
      subtitle: "",
      colorHex: "#FF0000",
      customPlatform: false,
      active: true,
      featured: false,
      sortOrder: 0,
      visitCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Expired user (4 days old, no subscription)
  await seedProfile(BOB_UID, "bob@gmail.com", new Date(Date.now() - 4 * 24 * 60 * 60 * 1000));
  const bobDb = testEnv
    .authenticatedContext(BOB_UID, { email: "bob@gmail.com", email_verified: true })
    .firestore();

  // Blocked from writing links after trial
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).collection("links").doc("yt_bob").set({
      userId: BOB_UID,
      platformKey: "youtube",
      title: "YouTube",
      handle: "@bob",
      url: "https://youtube.com/@bob",
      subtitle: "",
      colorHex: "#FF0000",
      customPlatform: false,
      active: true,
      featured: false,
      sortOrder: 0,
      visitCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cannot delete own profile to reset trial
  await assertFails(bobDb.collection("users").doc(BOB_UID).delete());

  // Cannot forge own subscription status
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).collection("subscription").doc("status").set({
      userId: BOB_UID,
      planTier: "yearly",
      priceUsd: 120,
      activatedAt: now,
      expiresAt: new Date(Date.now() + 365 * 24 * 60 * 60 * 1000),
      activatedByEmail: "bob@gmail.com",
      updatedAt: now,
    })
  );
});

test("Expired user can request upgrade; owner approves and restores full access", async () => {
  const fourDaysAgo = new Date(Date.now() - 4 * 24 * 60 * 60 * 1000);
  const now = new Date(Date.now() - 1000);
  await seedProfile(BOB_UID, "bob@gmail.com", fourDaysAgo);

  const bobDb = testEnv
    .authenticatedContext(BOB_UID, { email: "bob@gmail.com", email_verified: true })
    .firestore();
  const ownerDb = testEnv
    .authenticatedContext(OWNER_UID, { email: OWNER_EMAIL, email_verified: true })
    .firestore();

  // Wrong price rejected ($1 for monthly)
  await assertFails(
    bobDb.collection("subscriptionRequests").doc("req_bad").set({
      userId: BOB_UID,
      email: "bob@gmail.com",
      displayName: "Bob",
      requestedPlan: "monthly",
      priceUsd: 1,
      status: "pending",
      note: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid request ($15 for monthly) succeeds
  await assertSucceeds(
    bobDb.collection("subscriptionRequests").doc("req_1").set({
      userId: BOB_UID,
      email: "bob@gmail.com",
      displayName: "Bob",
      requestedPlan: "monthly",
      priceUsd: 15,
      status: "pending",
      note: "Want monthly plan",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Non-owner cannot list all requests
  await assertFails(bobDb.collection("subscriptionRequests").get());

  // Owner lists all requests, approves req_1, and grants 30-day subscription
  await assertSucceeds(ownerDb.collection("subscriptionRequests").get());
  await assertSucceeds(
    ownerDb.collection("subscriptionRequests").doc("req_1").update({
      status: "approved",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    ownerDb.collection("users").doc(BOB_UID).collection("subscription").doc("status").set({
      userId: BOB_UID,
      planTier: "monthly",
      priceUsd: 15,
      activatedAt: now,
      expiresAt: new Date(Date.now() + 30 * 24 * 60 * 60 * 1000),
      activatedByEmail: OWNER_EMAIL,
      updatedAt: now,
    })
  );

  // Now Bob can write links again!
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("links").doc("yt_bob").set({
      userId: BOB_UID,
      platformKey: "youtube",
      title: "YouTube",
      handle: "@bob",
      url: "https://youtube.com/@bob",
      subtitle: "",
      colorHex: "#FF0000",
      customPlatform: false,
      active: true,
      featured: false,
      sortOrder: 0,
      visitCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Cross-user access and unauthenticated access remain blocked", async () => {
  await seedProfile(ALICE_UID, ALICE_EMAIL, new Date(Date.now() - 1000));
  const anonDb = testEnv.unauthenticatedContext().firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@gmail.com", email_verified: true }).firestore();

  await assertFails(anonDb.collection("users").doc(ALICE_UID).get());
  await assertFails(anonDb.collection("subscriptionRequests").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("subscription").doc("status").get());
});
