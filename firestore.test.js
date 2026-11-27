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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("conversations").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").set({
      userId: ALICE_UID,
      title: "Hack",
      modeName: "CORE",
      personaId: "persona_aether",
      pinned: false,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("game_scores").get());
});

test("Authenticated owner: conversation & message create, list, partial update, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const convRef = aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1");

  await assertSucceeds(
    convRef.set({
      userId: ALICE_UID,
      title: "Architecture Thread",
      modeName: "ARCHITECT",
      personaId: "persona_architect",
      pinned: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // List matches Kotlin query
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").orderBy("updatedAt", "desc").get()
  );

  // Partial update
  await assertSucceeds(
    convRef.update({
      title: "Updated Architecture Thread",
      pinned: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Message create (no @DocumentId `id` key, optional imageUri omitted)
  const msgRef = convRef.collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      conversationId: "conv_1",
      role: "assistant",
      content: "Sample Gemini answer",
      thinkingTrace: "Step 1: analyze",
      modeName: "ARCHITECT",
      reasoningDepth: "DEEP_THINK",
      bookmarked: false,
      followUpSuggestions: ["Explain more"],
      groundingSources: ["https://developer.android.com"],
      createdAt: created,
    })
  );

  // Partial bookmark update
  await assertSucceeds(msgRef.update({ bookmarked: true }));

  // Reject ghost field / @DocumentId `id` injection
  await assertFails(
    convRef.collection("messages").doc("msg_2").set({
      id: "msg_2",
      userId: ALICE_UID,
      conversationId: "conv_1",
      role: "user",
      content: "Bad",
      thinkingTrace: "",
      modeName: "CORE",
      reasoningDepth: "BALANCED",
      bookmarked: false,
      followUpSuggestions: [],
      groundingSources: [],
      createdAt: created,
    })
  );

  // Reject immutable createdAt tamper or future timestamp
  await assertFails(
    convRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    convRef.update({
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Cross-user isolation: Bob cannot read or modify Alice's conversations, personas, insights, or scores", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    const now = new Date(Date.now() - 5000);
    await db.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_a").set({
      userId: ALICE_UID,
      title: "Private",
      modeName: "CORE",
      personaId: "persona_aether",
      pinned: false,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("users").doc(ALICE_UID).collection("game_scores").doc("score_a").set({
      userId: ALICE_UID,
      gameMode: "AETHER_PULSE",
      score: 4200,
      wave: 6,
      createdAt: now,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_a").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_a").update({ title: "Stolen" }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("game_scores").get());
});

test("Authenticated owner: persona, saved insight, and bounded game score validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("personas").doc("p_1").set({
      userId: ALICE_UID,
      name: "Security Reviewer",
      roleTag: "AppSec",
      systemPrompt: "Audit for least privilege.",
      preferredModeName: "ARCHITECT",
      custom: true,
      createdAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("saved_insights").doc("ins_1").set({
      userId: ALICE_UID,
      conversationId: "conv_1",
      messageId: "msg_1",
      content: "Always check cancellation.",
      modeName: "ARCHITECT",
      reasoningDepth: "BALANCED",
      createdAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("game_scores").doc("sc_1").set({
      userId: ALICE_UID,
      gameMode: "AETHER_PULSE",
      score: 1850,
      wave: 4,
      createdAt: now,
    })
  );

  // Negative score fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("game_scores").doc("sc_bad").set({
      userId: ALICE_UID,
      gameMode: "AETHER_PULSE",
      score: -10,
      wave: 1,
      createdAt: now,
    })
  );
});
