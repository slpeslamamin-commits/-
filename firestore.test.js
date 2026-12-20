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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot access profiles, links, or visitEvents", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("links").get());
  await assertFails(
    db.collection("users").doc(ALICE_UID).collection("links").doc("yt_1").set({
      userId: ALICE_UID,
      platformKey: "youtube",
      title: "YouTube",
      handle: "@alice",
      url: "https://youtube.com/@alice",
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

test("Owner can create and update UserProfile with strict validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@gmail.com",
      displayName: "أحمد علي",
      hubHandle: "ahmed_hub",
      bio: "صانع محتوى رقمي",
      themeMode: "dark",
      totalVisits: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      bio: "جميع روابطي في مكان واحد",
      themeMode: "light",
      totalVisits: 5,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt cannot be altered
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      bio: "bad future",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Listing /users is forbidden
  await assertFails(aliceDb.collection("users").get());
});

test("Owner can CRUD SocialLinks and record visit counts", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("links").doc("link_yt").set({
      userId: ALICE_UID,
      platformKey: "youtube",
      title: "YouTube",
      handle: "@aliceyt",
      url: "https://youtube.com/@aliceyt",
      subtitle: "قناتي الرئيسية",
      colorHex: "#FF0033",
      customPlatform: false,
      active: true,
      featured: true,
      sortOrder: 0,
      visitCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // List works even without extra where() filter because ownership is in path wildcard
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("links").orderBy("sortOrder").get()
  );

  // Edit action succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("links").doc("link_yt").update({
      title: "يوتيوب",
      active: false,
      featured: false,
      sortOrder: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Visit increment action succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("links").doc("link_yt").update({
      visitCount: 1,
      lastVisitedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid URL scheme
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("links").doc("link_bad").set({
      userId: ALICE_UID,
      platformKey: "custom",
      title: "Bad",
      handle: "",
      url: "javascript:alert(1)",
      subtitle: "",
      colorHex: "#123456",
      customPlatform: true,
      active: true,
      featured: false,
      sortOrder: 2,
      visitCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject @DocumentId "id" field inside body
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("links").doc("link_id_bad").set({
      id: "link_id_bad",
      userId: ALICE_UID,
      platformKey: "x",
      title: "X",
      handle: "@x",
      url: "https://x.com/alice",
      subtitle: "",
      colorHex: "#111827",
      customPlatform: false,
      active: true,
      featured: false,
      sortOrder: 3,
      visitCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Delete succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("links").doc("link_yt").delete()
  );
});

test("Cross-user reads, writes, and deletes are rejected", async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).collection("links").doc("bob_link").set({
      userId: BOB_UID,
      platformKey: "instagram",
      title: "Instagram",
      handle: "@bob",
      url: "https://instagram.com/bob",
      subtitle: "",
      colorHex: "#E1306C",
      customPlatform: false,
      active: true,
      featured: false,
      sortOrder: 0,
      visitCount: 10,
      createdAt: now,
      updatedAt: now,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("links").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("links").doc("bob_link").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("links").doc("bob_link").delete()
  );
});

test("VisitEvent can be created and listed by owner, immutable on update", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const visited = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("visitEvents").doc("evt_1").set({
      userId: ALICE_UID,
      linkId: "link_yt",
      platformKey: "youtube",
      platformTitle: "YouTube",
      source: "hub_tap",
      dayKey: "2026-12-19",
      visitedAt: visited,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("visitEvents").get()
  );

  // Updates are disallowed
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("visitEvents").doc("evt_1").update({
      source: "share_copy",
    })
  );
});
