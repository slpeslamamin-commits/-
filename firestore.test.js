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

test("Unauthenticated users cannot access profiles, links, or studio collections", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("links").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("competitors").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("contentSuggestions").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("scheduledPosts").get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("automationSettings").doc("config").get());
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

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      bio: "جميع روابطي في مكان واحد",
      themeMode: "light",
      totalVisits: 5,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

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

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("links").orderBy("sortOrder").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("links").doc("link_yt").update({
      visitCount: 1,
      lastVisitedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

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
});

test("Cross-user reads, writes, and deletes are rejected", async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).collection("competitors").doc("comp_bob").set({
      userId: BOB_UID,
      name: "Bob Comp",
      platformKey: "youtube",
      region: "Global",
      niche: "Education",
      handle: "@bobcomp",
      followersEstimate: "100K",
      postingFrequency: "3/week",
      strengths: "Strong hooks",
      contentGaps: "Shorts",
      viralHooks: "Top 3 tips",
      recommendedStrategy: "Post daily shorts",
      createdAt: now,
      updatedAt: now,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("competitors").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("scheduledPosts").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("competitors").doc("comp_bob").delete()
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

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("visitEvents").doc("evt_1").update({
      source: "share_copy",
    })
  );
});

test("Owner can CRUD competitors, suggestions, scheduledPosts, and automationSettings", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("competitors").doc("comp_1").set({
      userId: ALICE_UID,
      name: "Top SLP Creator",
      platformKey: "instagram",
      region: "Middle East",
      niche: "Speech Therapy",
      handle: "@topslp",
      followersEstimate: "250K",
      postingFrequency: "5 reels/week",
      strengths: "Clear demos",
      contentGaps: "Interactive Q&A",
      viralHooks: "Stop doing this",
      recommendedStrategy: "Daily 30s reels",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("contentSuggestions").doc("sug_1").set({
      userId: ALICE_UID,
      mediaType: "short_video",
      title: "3 Exercises for Clear Speech",
      hook: "Try this in 10 seconds!",
      visualPrompt: "Bright studio close-up demonstration",
      caption: "Daily practice makes progress",
      hashtags: "#speech #tips",
      targetPlatform: "tiktok",
      bestTimeLabel: "19:30",
      estimatedReach: "High",
      scheduled: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("scheduledPosts").doc("post_1").set({
      userId: ALICE_UID,
      title: "Speech Tips Reel",
      caption: "New reel live across platforms",
      mediaType: "short_video",
      mediaUri: "",
      sourcePlatform: "tiktok",
      targetPlatforms: ["youtube", "instagram", "facebook", "threads", "x"],
      adaptedNotes: "{}",
      scheduledDateKey: "2026-12-20",
      scheduledTimeLabel: "20:00",
      status: "scheduled",
      publishedPlatforms: [],
      webhookSent: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject invalid webhook scheme
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("automationSettings").doc("config").set({
      userId: ALICE_UID,
      autoCrossPost: true,
      webhookUrl: "ftp://evil.com/hook",
      defaultRegion: "Global",
      defaultNiche: "Education",
      targetPlatforms: ["youtube"],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Accept valid empty or https webhook
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("automationSettings").doc("config").set({
      userId: ALICE_UID,
      autoCrossPost: true,
      webhookUrl: "https://hook.eu1.make.com/example123",
      defaultRegion: "Global",
      defaultNiche: "Education",
      targetPlatforms: ["youtube", "instagram", "tiktok"],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("scheduledPosts").doc("post_1").update({
      status: "published",
      publishedPlatforms: ["youtube", "instagram"],
      webhookSent: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
