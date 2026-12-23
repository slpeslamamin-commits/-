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
const BOB_EMAIL = "bob@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

async function seedProfile(uid, email, createdAtDate, overrides = {}) {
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
      ...overrides,
    });
  });
}

function makeLink(userId, now, overrides = {}) {
  return {
    userId,
    platformKey: "youtube",
    title: "YouTube",
    handle: "@user",
    url: "https://youtube.com/@user",
    subtitle: "",
    colorHex: "#FF0000",
    customPlatform: false,
    active: true,
    featured: false,
    sortOrder: 0,
    visitCount: 0,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function makePublicHub(userId, hubHandle, now, overrides = {}) {
  return {
    userId,
    displayName: "Test User",
    hubHandle,
    bio: "Official links",
    links: [
      {
        id: "yt_1",
        platformKey: "youtube",
        title: "YouTube",
        handle: "@user",
        url: "https://youtube.com/@user",
        subtitle: "",
        colorHex: "#FF0000",
        featured: true,
        sortOrder: 0,
        active: true,
      },
    ],
    updatedAt: now,
    ...overrides,
  };
}

function makeSubRequest(userId, email, now, overrides = {}) {
  return {
    userId,
    email,
    displayName: "Bob",
    requestedPlan: "monthly",
    priceUsd: 15,
    status: "pending",
    note: "Want monthly plan",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function makeAutomationConfig(userId, now, webhookUrl) {
  return {
    userId,
    autoCrossPost: true,
    webhookUrl,
    defaultRegion: "Global",
    defaultNiche: "Tech",
    targetPlatforms: ["youtube", "instagram"],
    createdAt: now,
    updatedAt: now,
  };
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
    ownerDb.collection("users").doc(OWNER_UID).collection("links").doc("yt_1").set(
      makeLink(OWNER_UID, now, { handle: "@eslam", url: "https://youtube.com/@eslam", featured: true })
    )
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
    aliceDb.collection("users").doc(ALICE_UID).collection("links").doc("yt_1").set(
      makeLink(ALICE_UID, now, { handle: "@alice", url: "https://youtube.com/@alice" })
    )
  );

  // Expired user (4 days old, no subscription)
  await seedProfile(BOB_UID, BOB_EMAIL, new Date(Date.now() - 4 * 24 * 60 * 60 * 1000));
  const bobDb = testEnv
    .authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true })
    .firestore();

  await assertFails(
    bobDb.collection("users").doc(BOB_UID).collection("links").doc("yt_bob").set(
      makeLink(BOB_UID, now, { handle: "@bob", url: "https://youtube.com/@bob" })
    )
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
      activatedByEmail: BOB_EMAIL,
      updatedAt: now,
    })
  );
});

test("Expired user can request upgrade via {uid}_pending; duplicate pending blocked; owner approves and restores access", async () => {
  const fourDaysAgo = new Date(Date.now() - 4 * 24 * 60 * 60 * 1000);
  const now = new Date(Date.now() - 1000);
  await seedProfile(BOB_UID, BOB_EMAIL, fourDaysAgo);

  const bobDb = testEnv
    .authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true })
    .firestore();
  const bobUnverifiedDb = testEnv
    .authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: false })
    .firestore();
  const ownerDb = testEnv
    .authenticatedContext(OWNER_UID, { email: OWNER_EMAIL, email_verified: true })
    .firestore();

  const pendingId = `${BOB_UID}_pending`;

  // Unverified email rejected
  await assertFails(
    bobUnverifiedDb.collection("subscriptionRequests").doc(pendingId).set(
      makeSubRequest(BOB_UID, BOB_EMAIL, now)
    )
  );

  // Spoofed email rejected
  await assertFails(
    bobDb.collection("subscriptionRequests").doc(pendingId).set(
      makeSubRequest(BOB_UID, "spoofed@gmail.com", now)
    )
  );

  // Wrong price rejected ($1 for monthly)
  await assertFails(
    bobDb.collection("subscriptionRequests").doc(pendingId).set(
      makeSubRequest(BOB_UID, BOB_EMAIL, now, { priceUsd: 1 })
    )
  );

  // Random doc ID rejected (enforces one deterministic pending doc per user)
  await assertFails(
    bobDb.collection("subscriptionRequests").doc("random_req_123").set(
      makeSubRequest(BOB_UID, BOB_EMAIL, now)
    )
  );

  // Valid request with {uid}_pending succeeds
  await assertSucceeds(
    bobDb.collection("subscriptionRequests").doc(pendingId).set(
      makeSubRequest(BOB_UID, BOB_EMAIL, now)
    )
  );

  // Duplicate update while status is still pending is rejected
  await assertFails(
    bobDb.collection("subscriptionRequests").doc(pendingId).update({
      note: "spam overwrite",
      updatedAt: now,
    })
  );

  // Non-owner cannot list all requests
  await assertFails(bobDb.collection("subscriptionRequests").get());

  // Owner lists all requests, cannot tamper with priceUsd, rejects request
  await assertSucceeds(ownerDb.collection("subscriptionRequests").get());
  await assertFails(
    ownerDb.collection("subscriptionRequests").doc(pendingId).update({
      priceUsd: 5,
      requestedPlan: "weekly",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    ownerDb.collection("subscriptionRequests").doc(pendingId).update({
      status: "rejected",
      updatedAt: now,
    })
  );

  // After rejection, Bob can submit a fresh pending request on {uid}_pending
  await assertSucceeds(
    bobDb.collection("subscriptionRequests").doc(pendingId).set(
      makeSubRequest(BOB_UID, BOB_EMAIL, now, { note: "Retrying after payment" })
    )
  );

  // Owner approves request and grants 30-day subscription
  await assertSucceeds(
    ownerDb.collection("subscriptionRequests").doc(pendingId).update({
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

  // Bob can write links again
  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).collection("links").doc("yt_bob").set(
      makeLink(BOB_UID, now, { handle: "@bob", url: "https://youtube.com/@bob" })
    )
  );
});

test("publicHubs enforces handle ownership, active access, links limit, and blocks publicViews manipulation", async () => {
  const now = new Date(Date.now() - 1000);
  const fourDaysAgo = new Date(Date.now() - 4 * 24 * 60 * 60 * 1000);

  await seedProfile(ALICE_UID, ALICE_EMAIL, now, { hubHandle: "alice_hub" });
  await seedProfile(BOB_UID, BOB_EMAIL, fourDaysAgo, { hubHandle: "bob_hub" });

  const anonDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true })
    .firestore();
  const bobDb = testEnv
    .authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true })
    .firestore();

  // Mismatched hubHandle rejected
  await assertFails(
    aliceDb.collection("publicHubs").doc("some_other_handle").set(
      makePublicHub(ALICE_UID, "some_other_handle", now)
    )
  );

  // Creating hub with initial publicViews rejected
  await assertFails(
    aliceDb.collection("publicHubs").doc("alice_hub").set(
      makePublicHub(ALICE_UID, "alice_hub", now, { publicViews: 999 })
    )
  );

  // Expired user cannot create public hub
  await assertFails(
    bobDb.collection("publicHubs").doc("bob_hub").set(
      makePublicHub(BOB_UID, "bob_hub", now)
    )
  );

  // Oversized links (> 50) rejected
  const tooManyLinks = Array.from({ length: 51 }, (_, i) => ({
    id: `l_${i}`,
    platformKey: "youtube",
    title: "YT",
    handle: "@a",
    url: "https://youtube.com/@a",
    subtitle: "",
    colorHex: "#FF0000",
    featured: false,
    sortOrder: i,
    active: true,
  }));
  await assertFails(
    aliceDb.collection("publicHubs").doc("alice_hub").set(
      makePublicHub(ALICE_UID, "alice_hub", now, { links: tooManyLinks })
    )
  );

  // Valid create matching users/{uid}.hubHandle succeeds
  await assertSucceeds(
    aliceDb.collection("publicHubs").doc("alice_hub").set(
      makePublicHub(ALICE_UID, "alice_hub", now)
    )
  );

  // Public read succeeds even when unauthenticated
  await assertSucceeds(anonDb.collection("publicHubs").doc("alice_hub").get());

  // Seed existing publicViews server-side to verify merge preserves it and mutations are denied
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("publicHubs").doc("alice_hub").update({ publicViews: 42 });
  });

  // Anonymous publicViews increment rejected
  await assertFails(
    anonDb.collection("publicHubs").doc("alice_hub").update({ publicViews: 43 })
  );

  // Non-owner publicViews increment & overwrite rejected
  await assertFails(
    bobDb.collection("publicHubs").doc("alice_hub").update({ publicViews: 43 })
  );
  await assertFails(
    bobDb.collection("publicHubs").doc("alice_hub").update({ displayName: "Hijacked", userId: BOB_UID })
  );

  // Owner cannot inflate publicViews directly
  await assertFails(
    aliceDb.collection("publicHubs").doc("alice_hub").update({ publicViews: 9999 })
  );

  // Owner SetOptions.merge() update omitting publicViews preserves 42 and succeeds
  await assertSucceeds(
    aliceDb.collection("publicHubs").doc("alice_hub").set(
      makePublicHub(ALICE_UID, "alice_hub", now, { displayName: "Alice Updated" }),
      { merge: true }
    )
  );

  // Owner can delete their own old public hub handle
  await assertSucceeds(aliceDb.collection("publicHubs").doc("alice_hub").delete());
});

test("users profile email and totalVisits + links visitCount enforce integrity while allowing +1 and reset to 0", async () => {
  const now = new Date(Date.now() - 1000);
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true })
    .firestore();

  // Create with spoofed email rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "fake@gmail.com",
      displayName: "Alice",
      hubHandle: "alice_hub",
      bio: "bio",
      themeMode: "dark",
      totalVisits: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Create with non-zero totalVisits rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: ALICE_EMAIL,
      displayName: "Alice",
      hubHandle: "alice_hub",
      bio: "bio",
      themeMode: "dark",
      totalVisits: 500,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid create succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: ALICE_EMAIL,
      displayName: "Alice",
      hubHandle: "alice_hub",
      bio: "bio",
      themeMode: "dark",
      totalVisits: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Email change to non-token email rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      email: "other@gmail.com",
      updatedAt: now,
    })
  );

  // Profile update without changing email succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice M.",
      updatedAt: now,
    })
  );

  // Arbitrary totalVisits jump rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      totalVisits: 10,
      updatedAt: now,
    })
  );

  // +1 increment allowed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      totalVisits: 1,
      updatedAt: now,
    })
  );

  // Reset to 0 allowed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      totalVisits: 0,
      updatedAt: now,
    })
  );

  // Link create with non-zero visitCount rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("links").doc("yt_1").set(
      makeLink(ALICE_UID, now, { visitCount: 5 })
    )
  );

  // Valid link create, +1 increment, arbitrary jump rejected, reset to 0 allowed
  const linkRef = aliceDb.collection("users").doc(ALICE_UID).collection("links").doc("yt_1");
  await assertSucceeds(linkRef.set(makeLink(ALICE_UID, now)));
  await assertFails(linkRef.update({ visitCount: 5, updatedAt: now }));
  await assertSucceeds(linkRef.update({ visitCount: 1, lastVisitedAt: now, updatedAt: now }));
  await assertSucceeds(linkRef.update({ visitCount: 0, updatedAt: now }));
});

test("freeEmails enforces owner-only writes, lowercase schema validation, and safe token handling", async () => {
  const now = new Date(Date.now() - 1000);
  const ownerDb = testEnv
    .authenticatedContext(OWNER_UID, { email: OWNER_EMAIL, email_verified: true })
    .firestore();
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true })
    .firestore();
  const noEmailDb = testEnv
    .authenticatedContext("no_email_user", {})
    .firestore();

  // Uppercase key rejected
  await assertFails(
    ownerDb.collection("freeEmails").doc("Alice@gmail.com").set({
      email: "Alice@gmail.com",
      addedByEmail: OWNER_EMAIL,
      note: "VIP",
      createdAt: now,
    })
  );

  // Extra field rejected
  await assertFails(
    ownerDb.collection("freeEmails").doc(ALICE_EMAIL).set({
      email: ALICE_EMAIL,
      addedByEmail: OWNER_EMAIL,
      note: "VIP",
      extra: "bad",
      createdAt: now,
    })
  );

  // Invalid email format rejected
  await assertFails(
    ownerDb.collection("freeEmails").doc("not-an-email").set({
      email: "not-an-email",
      addedByEmail: OWNER_EMAIL,
      note: "VIP",
      createdAt: now,
    })
  );

  // Non-owner cannot write or list freeEmails
  await assertFails(
    aliceDb.collection("freeEmails").doc(ALICE_EMAIL).set({
      email: ALICE_EMAIL,
      addedByEmail: ALICE_EMAIL,
      note: "self-grant",
      createdAt: now,
    })
  );
  await assertFails(aliceDb.collection("freeEmails").get());

  // Owner adds valid lowercase entry
  await assertSucceeds(
    ownerDb.collection("freeEmails").doc(ALICE_EMAIL).set({
      email: ALICE_EMAIL,
      addedByEmail: OWNER_EMAIL,
      note: "VIP creator",
      createdAt: now,
    })
  );

  // Verified user can read own entry, not someone else's
  await assertSucceeds(aliceDb.collection("freeEmails").doc(ALICE_EMAIL).get());
  await assertFails(aliceDb.collection("freeEmails").doc(BOB_EMAIL).get());

  // Token without email claim is denied cleanly without rule evaluation errors
  await assertFails(noEmailDb.collection("freeEmails").doc(ALICE_EMAIL).get());

  // Owner can list and delete
  await assertSucceeds(ownerDb.collection("freeEmails").get());
  await assertSucceeds(ownerDb.collection("freeEmails").doc(ALICE_EMAIL).delete());
});

test("automationSettings webhookUrl enforces HTTPS-only valid domain names (empty allowed)", async () => {
  const now = new Date(Date.now() - 1000);
  await seedProfile(ALICE_UID, ALICE_EMAIL, now);
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true })
    .firestore();
  const cfgRef = aliceDb.collection("users").doc(ALICE_UID).collection("automationSettings").doc("default");

  // Valid URLs and empty string allowed
  await assertSucceeds(cfgRef.set(makeAutomationConfig(ALICE_UID, now, "")));
  await assertSucceeds(cfgRef.set(makeAutomationConfig(ALICE_UID, now, "https://hook.make.com/abc123")));
  await assertSucceeds(cfgRef.set(makeAutomationConfig(ALICE_UID, now, "https://hooks.zapier.com:443/v1/test?k=1")));

  // Unsafe / malformed URLs rejected
  const badUrls = [
    "http://hook.make.com/abc123",
    "ftp://example.com/hook",
    "javascript:alert(1)",
    "https://",
    "https://user:pass@hook.make.com/abc",
    "https://localhost/hook",
    "https://127.0.0.1/hook",
    "https://169.254.169.254/latest/meta-data",
    "https://[::1]/hook",
    "https://hook.make.com/bad path",
  ];
  for (const url of badUrls) {
    await assertFails(cfgRef.set(makeAutomationConfig(ALICE_UID, now, url)));
  }
});

test("Cross-user access and unauthenticated access remain blocked", async () => {
  await seedProfile(ALICE_UID, ALICE_EMAIL, new Date(Date.now() - 1000));
  const anonDb = testEnv.unauthenticatedContext().firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();

  await assertFails(anonDb.collection("users").doc(ALICE_UID).get());
  await assertFails(anonDb.collection("subscriptionRequests").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("subscription").doc("status").get());
});

test("publicHub handle rename flow works and missing-email tokens are safely rejected on users", async () => {
  const now = new Date(Date.now() - 1000);
  await seedProfile(ALICE_UID, ALICE_EMAIL, now, { hubHandle: "old_hub" });
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true })
    .firestore();
  const noEmailDb = testEnv.authenticatedContext("no_email_uid", {}).firestore();

  // Create initial public hub matching old_hub
  await assertSucceeds(
    aliceDb.collection("publicHubs").doc("old_hub").set(makePublicHub(ALICE_UID, "old_hub", now))
  );

  // Rename hubHandle on users/{uid}, create new publicHub, delete old publicHub (exact LinkHubRepository flow)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({ hubHandle: "new_hub", updatedAt: now })
  );
  await assertSucceeds(
    aliceDb.collection("publicHubs").doc("new_hub").set(makePublicHub(ALICE_UID, "new_hub", now))
  );
  await assertSucceeds(aliceDb.collection("publicHubs").doc("old_hub").delete());

  // Missing-email token cannot create user profile
  await assertFails(
    noEmailDb.collection("users").doc("no_email_uid").set({
      userId: "no_email_uid",
      email: "fake@gmail.com",
      displayName: "No Email",
      hubHandle: "no_email",
      bio: "",
      themeMode: "dark",
      totalVisits: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Uppercase owner token email still matches case-insensitively when verified
  const ownerUpperDb = testEnv
    .authenticatedContext(OWNER_UID, { email: "SLPESLAMAMIN@GMAIL.COM", email_verified: true })
    .firestore();
  await assertSucceeds(ownerUpperDb.collection("subscriptionRequests").get());
});

