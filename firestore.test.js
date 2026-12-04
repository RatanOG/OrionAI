const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_orion_123";
const BOB_UID = "bob_orion_456";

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

const pastDate = (msAgo = 5000) => new Date(Date.now() - msAgo);
const futureDate = () => new Date(Date.now() + 60000);

test("Unauthenticated users cannot read or write any Orion AI collections", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(
    db.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertFails(
    db.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertFails(
    db.collection("users").doc(ALICE_UID).collection("videoJobs").get()
  );
});

test("UserProfile: owner create/update works, cross-user & ghost fields denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Aarav",
      themeMode: "DARK",
      language: "AUTO",
      defaultModelId: "orion_core",
      memoryEnabled: true,
      personalInstructions: "Be concise and technical.",
      voiceLocale: "en-IN",
      voiceSpeed: 1.0,
      voicePitch: 1.0,
      videoBackendUrl: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      themeMode: "LIGHT",
      language: "HINGLISH",
      videoBackendUrl: "https://orion-veo.example.run.app",
      updatedAt: pastDate(1000),
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Future",
      updatedAt: futureDate(),
    })
  );
});

test("Conversations & Messages: Kotlin-aligned CRUD, partial updates, and isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(10000);

  const convRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("conversations")
    .doc("conv_01");

  await assertSucceeds(
    convRef.set({
      userId: ALICE_UID,
      title: "Quantum Computing Explained",
      lastPreview: "Explain qubits in Hinglish",
      modeId: "DEEP_THINK",
      modelId: "orion_core",
      assistantId: "",
      pinned: false,
      archived: false,
      messageCount: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    convRef.update({
      title: "Quantum Qubits Notes",
      pinned: true,
      messageCount: 2,
      updatedAt: pastDate(1000),
    })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("conv_bad")
      .set({
        id: "conv_bad",
        userId: ALICE_UID,
        title: "Bad",
        modeId: "CHAT",
        modelId: "orion_core",
        pinned: false,
        archived: false,
        messageCount: 0,
        createdAt: created,
        updatedAt: created,
      })
  );

  const msgRef = convRef.collection("messages").doc("msg_01");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      conversationId: "conv_01",
      role: "user",
      content: "Explain qubits in Hinglish",
      modeId: "DEEP_THINK",
      modelLabel: "ORION Core",
      attachmentName: "",
      attachmentType: "",
      edited: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    msgRef.update({
      content: "Explain qubits in simple Hinglish",
      edited: true,
      updatedAt: pastDate(500),
    })
  );

  await assertFails(
    msgRef.update({
      role: "assistant",
      updatedAt: pastDate(200),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertSucceeds(convRef.collection("messages").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
});

test("Memories, Custom Assistants, and Saved Prompts enforce schema and ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(8000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_1")
      .set({
        userId: ALICE_UID,
        fact: "Prefers Kotlin and Jetpack Compose examples.",
        category: "PREFERENCE",
        active: true,
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("assistants")
      .doc("asst_1")
      .set({
        userId: ALICE_UID,
        name: "Code Architect",
        tagline: "Clean Android & backend guidance",
        systemPrompt: "Act as a principal engineer.",
        preferredModelId: "orion_core",
        iconKey: "code",
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("savedPrompts")
      .doc("prompt_1")
      .set({
        userId: ALICE_UID,
        title: "Bug Triage",
        promptText: "Analyze this stack trace and propose a minimal fix.",
        category: "Coding",
        createdAt: created,
        updatedAt: created,
      })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("assistants").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("savedPrompts").get()
  );
});

test("VideoJobs & VideoScenes support timeline editing (trim, split, reorder, overlays, music) and reject invalid states", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastDate(8000);

  const jobRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("videoJobs")
    .doc("job_01");

  await assertSucceeds(
    jobRef.set({
      userId: ALICE_UID,
      title: "Mars Horizon",
      prompt: "Create a cinematic multi-scene story about Mars exploration",
      mode: "TEXT_TO_VIDEO",
      aspectRatio: "16:9",
      resolution: "720p",
      durationMinutes: 1,
      voiceLanguage: "EN",
      musicMood: "CINEMATIC",
      musicVolume: 0.35,
      subtitlesEnabled: true,
      fastPreset: true,
      status: "PLANNING",
      progressPercent: 5,
      sceneCount: 0,
      completedScenes: 0,
      scriptSummary: "",
      providerName: "ORION Studio Pipeline",
      outputVideoPath: "",
      errorMessage: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  const sceneRef = jobRef.collection("scenes").doc("scene_001");
  await assertSucceeds(
    sceneRef.set({
      userId: ALICE_UID,
      jobId: "job_01",
      sceneNumber: 1,
      title: "Liftoff",
      visualPrompt: "Futuristic rocket lifting off at dusk",
      narrationText: "Our journey to the red horizon begins.",
      subtitleText: "Our journey to the red horizon begins.",
      overlayText: "CHAPTER 01",
      overlayPosition: "TOP",
      transitionType: "CROSSFADE",
      durationSeconds: 8,
      trimStartSec: 0,
      trimEndSec: 8,
      status: "READY",
      localFramePath: "/data/user/0/frame_1.jpg",
      errorMessage: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Timeline edit: trim, reorder, transition, overlay update
  await assertSucceeds(
    sceneRef.update({
      sceneNumber: 2,
      trimStartSec: 1,
      trimEndSec: 6,
      transitionType: "SLIDE_LEFT",
      overlayText: "MARS ORBIT",
      overlayPosition: "CENTER",
      updatedAt: pastDate(1000),
    })
  );

  // Invalid trimEndSec <= trimStartSec must fail
  await assertFails(
    sceneRef.update({
      trimStartSec: 5,
      trimEndSec: 5,
      updatedAt: pastDate(500),
    })
  );

  // Job music & resolution update + completion
  await assertSucceeds(
    jobRef.update({
      musicMood: "ELECTRONIC",
      musicVolume: 0.5,
      resolution: "1080p",
      status: "COMPLETED",
      progressPercent: 100,
      sceneCount: 2,
      completedScenes: 2,
      updatedAt: pastDate(500),
    })
  );

  // Cross-user access denied
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("videoJobs")
      .doc("job_01")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("videoJobs")
      .doc("job_01")
      .collection("scenes")
      .get()
  );
});
