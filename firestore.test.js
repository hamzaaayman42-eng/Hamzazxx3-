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
const ADMIN_UID = "admin_789";
const ADMIN_EMAIL = "hamzaaayman42@gmail.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTime(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
}

async function seedUser(uid, username, displayName, balance = 0, quizCompleted = false, disabled = false) {
  const now = pastTime(5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(uid).set({
      userId: uid,
      username,
      displayName,
      avatarPreset: 1,
      balance,
      quizCompleted,
      quizScore: quizCompleted ? 7 : 0,
      quizRewardPoints: quizCompleted ? 750 : 0,
      disabled,
      role: "USER",
      darkModeEnabled: false,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("usernames").doc(username).set({
      userId: uid,
      username,
      displayName,
      avatarPreset: 1,
      active: !disabled,
      createdAt: now,
      updatedAt: now,
    });
  });
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users are denied all reads and writes", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("usernames").where("active", "==", true).get());
  await assertFails(db.collection("transactions").where("participantIds", "array-contains", ALICE_UID).get());
  await assertFails(db.collection("quiz_questions").where("active", "==", true).get());
});

test("Atomic registration reserves unique username and prevents duplicates & balance inflation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastTime();

  // Valid atomic registration (balance must be 0, quizCompleted false, role USER)
  const batch = aliceDb.batch();
  batch.set(aliceDb.collection("usernames").doc("ahmed_ali"), {
    userId: ALICE_UID,
    username: "ahmed_ali",
    displayName: "أحمد علي",
    avatarPreset: 2,
    active: true,
    createdAt: now,
    updatedAt: now,
  });
  batch.set(aliceDb.collection("users").doc(ALICE_UID), {
    userId: ALICE_UID,
    username: "ahmed_ali",
    displayName: "أحمد علي",
    avatarPreset: 2,
    balance: 0,
    quizCompleted: false,
    quizScore: 0,
    quizRewardPoints: 0,
    disabled: false,
    role: "USER",
    darkModeEnabled: false,
    createdAt: now,
    updatedAt: now,
  });
  batch.set(aliceDb.collection("user_private").doc(ALICE_UID), {
    userId: ALICE_UID,
    email: "ahmed@example.com",
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(batch.commit());

  // Bob cannot claim the same username
  await assertFails(
    bobDb.collection("usernames").doc("ahmed_ali").set({
      userId: BOB_UID,
      username: "ahmed_ali",
      displayName: "مستخدم آخر",
      avatarPreset: 0,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob cannot inflate initial balance or self-assign ADMIN role
  const badBatch = bobDb.batch();
  badBatch.set(bobDb.collection("usernames").doc("bob_user"), {
    userId: BOB_UID,
    username: "bob_user",
    displayName: "سالم",
    avatarPreset: 0,
    active: true,
    createdAt: now,
    updatedAt: now,
  });
  badBatch.set(bobDb.collection("users").doc(BOB_UID), {
    userId: BOB_UID,
    username: "bob_user",
    displayName: "سالم",
    avatarPreset: 0,
    balance: 50000,
    quizCompleted: false,
    quizScore: 0,
    quizRewardPoints: 0,
    disabled: false,
    role: "ADMIN",
    darkModeEnabled: false,
    createdAt: now,
    updatedAt: now,
  });
  await assertFails(badBatch.commit());

  // Bob cannot read Alice's private email
  await assertFails(bobDb.collection("user_private").doc(ALICE_UID).get());
});

test("One-time quiz reward enforces exact tier math and blocks replay or direct balance edits", async () => {
  await seedUser(ALICE_UID, "alice_q", "علياء", 0, false, false);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = pastTime();

  // Direct balance tampering fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      balance: 1000,
      updatedAt: now,
    })
  );

  // Wrong tier reward (score 3 should be 250, NOT 1000) fails
  const wrongBatch = aliceDb.batch();
  wrongBatch.set(aliceDb.collection("quiz_attempts").doc(ALICE_UID), {
    userId: ALICE_UID,
    score: 3,
    totalQuestions: 10,
    rewardPoints: 1000,
    createdAt: now,
  });
  wrongBatch.update(aliceDb.collection("users").doc(ALICE_UID), {
    quizCompleted: true,
    quizScore: 3,
    quizRewardPoints: 1000,
    balance: 1000,
    updatedAt: now,
  });
  await assertFails(wrongBatch.commit());

  // Valid quiz reward claim (score 7 => 750 points) succeeds
  const validBatch = aliceDb.batch();
  validBatch.set(aliceDb.collection("quiz_attempts").doc(ALICE_UID), {
    userId: ALICE_UID,
    score: 7,
    totalQuestions: 10,
    rewardPoints: 750,
    createdAt: now,
  });
  validBatch.update(aliceDb.collection("users").doc(ALICE_UID), {
    quizCompleted: true,
    quizScore: 7,
    quizRewardPoints: 750,
    balance: 750,
    updatedAt: now,
  });
  validBatch.set(aliceDb.collection("transactions").doc(`quiz_${ALICE_UID}`), {
    senderId: "SYSTEM",
    recipientId: ALICE_UID,
    senderUsername: "system",
    recipientUsername: "alice_q",
    senderName: "مكافأة الاختبار",
    recipientName: "علياء",
    amount: 750,
    type: "QUIZ_REWARD",
    method: "QUIZ",
    status: "COMPLETED",
    participantIds: [ALICE_UID],
    note: "نتيجة الاختبار: 7 من 10",
    createdAt: now,
  });
  await assertSucceeds(validBatch.commit());

  // Replay attempt fails
  await assertFails(
    aliceDb.collection("quiz_attempts").doc(ALICE_UID).set({
      userId: ALICE_UID,
      score: 10,
      totalQuestions: 10,
      rewardPoints: 1000,
      createdAt: now,
    })
  );
});

test("Atomic peer transfer enforces debit==credit, prevents overdraft, self-transfer, and replay", async () => {
  await seedUser(ALICE_UID, "alice_pay", "أحمد", 500, true, false);
  await seedUser(BOB_UID, "bob_pay", "كريم", 200, true, false);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = pastTime();

  // Valid transfer: 150 points from Alice (500->350) to Bob (200->350)
  const txId = "tx_valid_001";
  const txBatch = aliceDb.batch();
  txBatch.update(aliceDb.collection("users").doc(ALICE_UID), {
    balance: 350,
    lastTransferId: txId,
    updatedAt: now,
  });
  txBatch.update(aliceDb.collection("users").doc(BOB_UID), {
    balance: 350,
    lastTransferId: txId,
    updatedAt: now,
  });
  txBatch.set(aliceDb.collection("transactions").doc(txId), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_pay",
    recipientUsername: "bob_pay",
    senderName: "أحمد",
    recipientName: "كريم",
    amount: 150,
    type: "TRANSFER",
    method: "USERNAME",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    note: "هدية",
    createdAt: now,
  });
  await assertSucceeds(txBatch.commit());

  // Overdraft transfer fails (balance is 350, trying to send 400)
  const overdraftId = "tx_overdraft_002";
  const overdraftBatch = aliceDb.batch();
  overdraftBatch.update(aliceDb.collection("users").doc(ALICE_UID), {
    balance: -50,
    lastTransferId: overdraftId,
    updatedAt: now,
  });
  overdraftBatch.update(aliceDb.collection("users").doc(BOB_UID), {
    balance: 750,
    lastTransferId: overdraftId,
    updatedAt: now,
  });
  overdraftBatch.set(aliceDb.collection("transactions").doc(overdraftId), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_pay",
    recipientUsername: "bob_pay",
    senderName: "أحمد",
    recipientName: "كريم",
    amount: 400,
    type: "TRANSFER",
    method: "USERNAME",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    createdAt: now,
  });
  await assertFails(overdraftBatch.commit());

  // Unbalanced transfer (trying to credit Bob 500 while debiting Alice 10) fails
  const cheatId = "tx_cheat_003";
  const cheatBatch = aliceDb.batch();
  cheatBatch.update(aliceDb.collection("users").doc(ALICE_UID), {
    balance: 340,
    lastTransferId: cheatId,
    updatedAt: now,
  });
  cheatBatch.update(aliceDb.collection("users").doc(BOB_UID), {
    balance: 850,
    lastTransferId: cheatId,
    updatedAt: now,
  });
  cheatBatch.set(aliceDb.collection("transactions").doc(cheatId), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_pay",
    recipientUsername: "bob_pay",
    senderName: "أحمد",
    recipientName: "كريم",
    amount: 10,
    type: "TRANSFER",
    method: "USERNAME",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    createdAt: now,
  });
  await assertFails(cheatBatch.commit());

  // Replaying previous transaction ID fails
  await assertFails(
    aliceDb.collection("transactions").doc(txId).update({ amount: 999 })
  );

  // Scoped query works; unfiltered list fails for normal user
  await assertSucceeds(
    aliceDb.collection("transactions").where("participantIds", "array-contains", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("transactions").get());
});

test("Admin role can list users, adjust balances with reason, suspend accounts, and manage questions", async () => {
  await seedUser(ALICE_UID, "alice_adm", "علي", 200, true, false);
  const now = pastTime();

  // Spoofed unverified admin email is rejected
  const spoofDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();
  await assertFails(spoofDb.collection("users").get());

  // Verified admin succeeds
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  await assertSucceeds(adminDb.collection("users").get());

  const adjId = "adm_adj_001";
  const adjBatch = adminDb.batch();
  adjBatch.update(adminDb.collection("users").doc(ALICE_UID), {
    balance: 500,
    lastTransferId: adjId,
    updatedAt: now,
  });
  adjBatch.set(adminDb.collection("transactions").doc(adjId), {
    senderId: ADMIN_UID,
    recipientId: ALICE_UID,
    senderUsername: "admin",
    recipientUsername: "alice_adm",
    senderName: "إدارة التطبيق",
    recipientName: "علي",
    amount: 300,
    type: "ADMIN_ADJUST",
    method: "ADMIN",
    status: "COMPLETED",
    participantIds: [ADMIN_UID, ALICE_UID],
    note: "مكافأة نشاط مميز",
    createdAt: now,
  });
  await assertSucceeds(adjBatch.commit());

  // Admin can add a quiz question
  await assertSucceeds(
    adminDb.collection("quiz_questions").doc("q_test_1").set({
      questionText: "ما هو أكبر كوكب في المجموعة الشمسية؟",
      options: ["المريخ", "المشتري", "الزهرة", "عطارد"],
      correctIndex: 1,
      category: "العلوم",
      difficulty: "MEDIUM",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Regular user cannot add/edit quiz questions
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(
    aliceDb.collection("quiz_questions").doc("q_hack").set({
      questionText: "سؤال مزيف للاختراق؟",
      options: ["أ", "ب", "ج", "د"],
      correctIndex: 0,
      category: "عامة",
      difficulty: "MEDIUM",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Proximity sessions allow owner creation/update and signed-in lookup", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastTime();

  await assertSucceeds(
    aliceDb.collection("proximity_sessions").doc("AB12CD").set({
      code: "AB12CD",
      userId: ALICE_UID,
      username: "alice_pay",
      displayName: "أحمد",
      avatarPreset: 1,
      requestedAmount: 100,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(bobDb.collection("proximity_sessions").doc("AB12CD").get());
  await assertFails(
    bobDb.collection("proximity_sessions").doc("AB12CD").update({
      active: false,
      updatedAt: now,
    })
  );
});

test("Payment secrets are strictly owner-only and card secrets are strictly admin-only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const now = pastTime();

  // Owner can create/read their own Master Payment Password hash
  await assertSucceeds(
    aliceDb.collection("payment_secrets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      passwordSalt: "c2FsdF9hbGljZV8xMjM0NTY=",
      passwordHash: "aGFzaF9hbGljZV9wYmtkZjJfMTIzNDU2Nzg5MDEyMzQ1Ng==",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("payment_secrets").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("payment_secrets").doc(ALICE_UID).get());
  await assertFails(adminDb.collection("payment_secrets").doc(ALICE_UID).get());

  // Card creation & card_secrets are strictly admin-only
  await assertFails(
    aliceDb.collection("virtual_cards").doc("card_1").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_pay",
      ownerName: "علياء",
      maskedNumber: "•••• •••• •••• 4821",
      lastFour: "4821",
      cardTheme: 0,
      balance: 500,
      status: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("virtual_cards").doc("card_1").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_pay",
      ownerName: "علياء",
      maskedNumber: "•••• •••• •••• 4821",
      lastFour: "4821",
      cardTheme: 0,
      balance: 500,
      status: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("card_secrets").doc("card_1").set({
      cardId: "card_1",
      passwordSalt: "Y2FyZF9zYWx0XzEyMzQ1Ng==",
      passwordHash: "Y2FyZF9oYXNoXzEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIz",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Owner can read their card, NEVER another user's card or ANY card secret
  await assertSucceeds(aliceDb.collection("virtual_cards").doc("card_1").get());
  await assertFails(bobDb.collection("virtual_cards").doc("card_1").get());
  await assertFails(aliceDb.collection("card_secrets").doc("card_1").get());
  await assertFails(aliceDb.collection("virtual_cards").doc("card_1").update({ balance: 99999, updatedAt: now }));
  await assertSucceeds(adminDb.collection("card_secrets").doc("card_1").get());
});

test("Unique 4-digit Digital IDs enforce uniqueness, expiry, and owner read-only access", async () => {
  await seedUser(ALICE_UID, "alice_id", "علياء", 1000, true, false);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const now = pastTime();
  const future = new Date(Date.now() + 60 * 60 * 1000);

  // Non-admin cannot issue ID
  await assertFails(
    aliceDb.collection("digital_ids").doc("4821").set({
      idNumber: "4821",
      userId: ALICE_UID,
      username: "alice_id",
      fullName: "علياء أحمد",
      status: "ACTIVE",
      durationValue: 60,
      durationUnit: "MINUTES",
      issuedAt: now,
      expiresAt: future,
      hasPhoto: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Admin issues unique 4-digit ID + photo
  await assertSucceeds(
    adminDb.collection("digital_ids").doc("4821").set({
      idNumber: "4821",
      userId: ALICE_UID,
      username: "alice_id",
      fullName: "علياء أحمد",
      status: "ACTIVE",
      durationValue: 60,
      durationUnit: "MINUTES",
      issuedAt: now,
      expiresAt: future,
      hasPhoto: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("id_photos").doc("4821").set({
      userId: ALICE_UID,
      imageBase64: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAAB",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Owner can view, cannot modify; other users cannot read
  await assertSucceeds(aliceDb.collection("digital_ids").doc("4821").get());
  await assertSucceeds(aliceDb.collection("id_photos").doc("4821").get());
  await assertFails(bobDb.collection("digital_ids").doc("4821").get());
  await assertFails(aliceDb.collection("digital_ids").doc("4821").update({ fullName: "مزيف", updatedAt: now }));

  // Duplicate 4-digit ID create fails
  await assertFails(
    adminDb.collection("digital_ids").doc("4821").set({
      idNumber: "4821",
      userId: BOB_UID,
      username: "bob_id",
      fullName: "مستخدم مكرر",
      status: "ACTIVE",
      durationValue: 1,
      durationUnit: "DAYS",
      issuedAt: now,
      expiresAt: future,
      hasPhoto: false,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Land registration atomically deducts from wallet/card, blocks expired ID, and audit logs are immutable", async () => {
  await seedUser(ALICE_UID, "alice_land", "سارة", 1000, true, false);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const now = pastTime();
  const future = new Date(Date.now() + 24 * 60 * 60 * 1000);
  const pastExpiry = new Date(Date.now() - 1000);

  // Seed active ID (5001) and expired ID (5002) and card
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("digital_ids").doc("5001").set({
      idNumber: "5001",
      userId: ALICE_UID,
      username: "alice_land",
      fullName: "سارة محمود",
      status: "ACTIVE",
      durationValue: 1,
      durationUnit: "DAYS",
      issuedAt: pastTime(10000),
      expiresAt: future,
      hasPhoto: false,
      createdAt: pastTime(10000),
      updatedAt: pastTime(10000),
    });
    await db.collection("digital_ids").doc("5002").set({
      idNumber: "5002",
      userId: ALICE_UID,
      username: "alice_land",
      fullName: "سارة محمود",
      status: "ACTIVE",
      durationValue: 1,
      durationUnit: "MINUTES",
      issuedAt: pastTime(120000),
      expiresAt: pastExpiry,
      hasPhoto: false,
      createdAt: pastTime(120000),
      updatedAt: pastTime(120000),
    });
    await db.collection("virtual_cards").doc("card_land").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_land",
      ownerName: "سارة محمود",
      maskedNumber: "•••• •••• •••• 7788",
      lastFour: "7788",
      cardTheme: 2,
      balance: 600,
      status: "ACTIVE",
      createdAt: pastTime(5000),
      updatedAt: pastTime(5000),
    });
  });

  // Expired ID blocked
  const expBatch = adminDb.batch();
  expBatch.update(adminDb.collection("users").doc(ALICE_UID), { balance: 800, lastTransferId: "land_tx_exp", updatedAt: now });
  expBatch.set(adminDb.collection("land_records").doc("land_exp"), {
    landNumber: "P-99",
    ownerId: ALICE_UID,
    ownerIdNumber: "5002",
    ownerName: "سارة محمود",
    ownerUsername: "alice_land",
    area: "200 m2",
    location: "City A",
    price: 200,
    amountPaid: 200,
    paymentSourceType: "WALLET",
    paymentSourceLabel: "Main Wallet",
    recipientEntity: "Registry",
    status: "ACTIVE",
    registeredBy: ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  });
  await assertFails(expBatch.commit());

  // Valid atomic land purchase from virtual card (600 -> 350)
  const cardLandBatch = adminDb.batch();
  cardLandBatch.update(adminDb.collection("virtual_cards").doc("card_land"), {
    balance: 350,
    lastTxId: "land_tx_01",
    updatedAt: now,
  });
  cardLandBatch.set(adminDb.collection("land_records").doc("land_01"), {
    landNumber: "P-101",
    ownerId: ALICE_UID,
    ownerIdNumber: "5001",
    ownerName: "سارة محمود",
    ownerUsername: "alice_land",
    area: "350 m2",
    location: "East District",
    price: 250,
    amountPaid: 250,
    paymentSourceType: "CARD",
    paymentSourceCardId: "card_land",
    paymentSourceLabel: "Card •••• 7788",
    recipientEntity: "Virtual Land Authority",
    status: "ACTIVE",
    registeredBy: ADMIN_UID,
    createdAt: now,
    updatedAt: now,
  });
  cardLandBatch.set(adminDb.collection("transactions").doc("land_tx_01"), {
    senderId: ADMIN_UID,
    recipientId: ALICE_UID,
    senderUsername: "admin",
    recipientUsername: "alice_land",
    senderName: "Hamza Ayman 42",
    recipientName: "سارة محمود",
    amount: -250,
    type: "LAND_PURCHASE",
    method: "LAND",
    status: "COMPLETED",
    participantIds: [ADMIN_UID, ALICE_UID],
    note: "Land P-101",
    cardLastFour: "7788",
    landId: "land_01",
    createdAt: now,
  });
  cardLandBatch.set(adminDb.collection("admin_audit_logs").doc("log_land_01"), {
    adminId: ADMIN_UID,
    adminName: "Hamza Ayman 42",
    actionType: "REGISTER_LAND",
    targetUserId: ALICE_UID,
    targetIdNumber: "5001",
    targetLabel: "P-101",
    amount: -250,
    reason: "Virtual parcel registration",
    createdAt: now,
  });
  await assertSucceeds(cardLandBatch.commit());

  // Audit log is immutable & hidden from regular users (admin can delete only during reset)
  await assertFails(aliceDb.collection("admin_audit_logs").doc("log_land_01").get());
  await assertFails(aliceDb.collection("admin_audit_logs").doc("log_land_01").delete());
  await assertFails(adminDb.collection("admin_audit_logs").doc("log_land_01").update({ reason: "tampered" }));
});

test("Contactless dual-device handshake atomically transfers card balance and protects privacy", async () => {
  await seedUser(ALICE_UID, "alice_tap", "علياء", 0, true, false);
  await seedUser(BOB_UID, "bob_tap", "طارق", 0, true, false);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext("charlie_999").firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const now = pastTime();
  const future = new Date(Date.now() + 2 * 60 * 60 * 1000);

  // Admin issues active Digital IDs + linked named virtual cards (no per-card password required)
  await assertSucceeds(
    adminDb.collection("digital_ids").doc("3001").set({
      idNumber: "3001",
      userId: ALICE_UID,
      username: "alice_tap",
      fullName: "علياء حسن",
      status: "ACTIVE",
      durationValue: 2,
      durationUnit: "HOURS",
      issuedAt: now,
      expiresAt: future,
      hasPhoto: false,
      renewalHistory: [],
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("digital_ids").doc("3002").set({
      idNumber: "3002",
      userId: BOB_UID,
      username: "bob_tap",
      fullName: "طارق سامي",
      status: "ACTIVE",
      durationValue: 2,
      durationUnit: "HOURS",
      issuedAt: now,
      expiresAt: future,
      hasPhoto: false,
      renewalHistory: [],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Mismatched Digital ID rejected when issuing card
  await assertFails(
    adminDb.collection("virtual_cards").doc("card_bad_id").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_tap",
      ownerName: "علياء حسن",
      cardName: "بطاقة خاطئة",
      linkedIdNumber: "3002", // belongs to Bob, not Alice!
      maskedNumber: "•••• •••• •••• 1111",
      lastFour: "1111",
      cardTheme: 0,
      balance: 200,
      status: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("virtual_cards").doc("card_alice").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_tap",
      ownerName: "علياء حسن",
      cardName: "البطاقة الذهبية",
      linkedIdNumber: "3001",
      maskedNumber: "•••• •••• •••• 2244",
      lastFour: "2244",
      cardTheme: 1,
      balance: 800,
      status: "ACTIVE",
      issuedAt: now,
      expiresAt: future,
      renewalHistory: [],
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("virtual_cards").doc("card_bob").set({
      ownerId: BOB_UID,
      ownerUsername: "bob_tap",
      ownerName: "طارق سامي",
      cardName: "بطاقة المشتريات",
      linkedIdNumber: "3002",
      maskedNumber: "•••• •••• •••• 8899",
      lastFour: "8899",
      cardTheme: 2,
      balance: 150,
      status: "ACTIVE",
      issuedAt: now,
      expiresAt: future,
      renewalHistory: [],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Admin can auto-sync avatar thumbnail to user profile
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).update({
      syncedAvatarBase64: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAAB",
      updatedAt: now,
    })
  );

  // Step 1: Receiver (Bob) creates contactless waiting session (no 4-digit ID allowed)
  const sessId = "cs_test_001";
  await assertSucceeds(
    bobDb.collection("contactless_sessions").doc(sessId).set({
      sessionId: sessId,
      token: "TAP8899K",
      status: "WAITING_SENDER",
      channel: "NFC",
      amount: 250,
      recipientId: BOB_UID,
      recipientUsername: "bob_tap",
      recipientName: "طارق سامي",
      recipientCardId: "card_bob",
      recipientCardName: "بطاقة المشتريات",
      recipientCardLastFour: "8899",
      receiverApproved: false,
      senderApproved: false,
      expiresAt: future,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Step 2: Sender (Alice) joins session
  await assertSucceeds(
    aliceDb.collection("contactless_sessions").doc(sessId).update({
      senderId: ALICE_UID,
      senderUsername: "alice_tap",
      senderName: "علياء حسن",
      senderCardId: "card_alice",
      senderCardName: "البطاقة الذهبية",
      senderCardLastFour: "2244",
      senderAvatarBase64: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAAB",
      channel: "NFC",
      status: "MATCHED",
      updatedAt: now,
    })
  );

  // Third party (Charlie) cannot read the matched session
  await assertFails(charlieDb.collection("contactless_sessions").doc(sessId).get());

  // Step 3: Receiver (Bob) approves
  await assertSucceeds(
    bobDb.collection("contactless_sessions").doc(sessId).update({
      receiverApproved: true,
      status: "RECEIVER_APPROVED",
      updatedAt: now,
    })
  );

  // Step 4: Sender (Alice) executes atomic card-to-card payment (800->550, 150->400)
  const payBatch = aliceDb.batch();
  payBatch.update(aliceDb.collection("virtual_cards").doc("card_alice"), {
    balance: 550,
    lastTxId: sessId,
    updatedAt: now,
  });
  payBatch.update(aliceDb.collection("virtual_cards").doc("card_bob"), {
    balance: 400,
    lastTxId: sessId,
    updatedAt: now,
  });
  payBatch.update(aliceDb.collection("contactless_sessions").doc(sessId), {
    senderApproved: true,
    status: "COMPLETED",
    referenceNumber: "REF-2026-0001",
    updatedAt: now,
  });
  payBatch.set(aliceDb.collection("transactions").doc(sessId), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_tap",
    recipientUsername: "bob_tap",
    senderName: "علياء حسن",
    recipientName: "طارق سامي",
    amount: 250,
    type: "CARD_PAYMENT",
    method: "NFC",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    cardName: "البطاقة الذهبية",
    cardLastFour: "2244",
    referenceNumber: "REF-2026-0001",
    note: "Contactless Virtual EGP",
    createdAt: now,
  });
  await assertSucceeds(payBatch.commit());

  // System settings are admin-writable, authenticated-readable
  await assertSucceeds(
    adminDb.collection("system_settings").doc("bank_policy").set({
      requireReauthForSensitiveOps: true,
      allowBiometricUnlock: true,
      virtualCurrencyNoticeAr: "جميع الأموال والبطاقات افتراضية بالكامل",
      virtualCurrencyNoticeEn: "All balances and cards are strictly virtual",
      contactlessMaxAmount: 50000,
      updatedBy: ADMIN_UID,
      updatedAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("system_settings").doc("bank_policy").get());
  await assertFails(
    aliceDb.collection("system_settings").doc("bank_policy").update({
      contactlessMaxAmount: 99999999,
      updatedBy: ALICE_UID,
      updatedAt: now,
    })
  );

  // In-place card renewal reactivates status and logs renewalHistory
  await assertSucceeds(
    adminDb.collection("virtual_cards").doc("card_alice").update({
      status: "ACTIVE",
      expiresAt: new Date(Date.now() + 30 * 24 * 60 * 60 * 1000),
      expiryDateLabel: "2027/01/24",
      renewalHistory: [{ renewedAtLabel: "2026/12/25", newExpiryLabel: "2027/01/24", adminName: "Hamza Ayman 42" }],
      updatedAt: now,
    })
  );
});

test("v4: P2P land trading locks land against double-selling, omits area, verifies exact-get id_directory, and executes atomic card purchase", async () => {
  await seedUser(ALICE_UID, "alice_seller", "علياء البائعة", 1000, true, false);
  await seedUser(BOB_UID, "bob_buyer", "طارق المشتري", 500, true, false);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const now = pastTime();
  const future = new Date(Date.now() + 24 * 60 * 60 * 1000);

  // Seed Digital IDs, id_directory entries, and cards
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("digital_ids").doc("6101").set({
      idNumber: "6101",
      userId: ALICE_UID,
      username: "alice_seller",
      fullName: "علياء البائعة",
      status: "ACTIVE",
      durationValue: 1,
      durationUnit: "DAYS",
      issuedAt: pastTime(10000),
      expiresAt: future,
      hasPhoto: false,
      createdAt: pastTime(10000),
      updatedAt: pastTime(10000),
    });
    await db.collection("digital_ids").doc("6202").set({
      idNumber: "6202",
      userId: BOB_UID,
      username: "bob_buyer",
      fullName: "طارق المشتري",
      status: "ACTIVE",
      durationValue: 1,
      durationUnit: "DAYS",
      issuedAt: pastTime(10000),
      expiresAt: future,
      hasPhoto: false,
      createdAt: pastTime(10000),
      updatedAt: pastTime(10000),
    });
    await db.collection("virtual_cards").doc("card_seller").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_seller",
      ownerName: "علياء البائعة",
      maskedNumber: "•••• •••• •••• 1111",
      lastFour: "1111",
      cardTheme: 0,
      balance: 200,
      status: "ACTIVE",
      createdAt: pastTime(5000),
      updatedAt: pastTime(5000),
    });
    await db.collection("virtual_cards").doc("card_buyer").set({
      ownerId: BOB_UID,
      ownerUsername: "bob_buyer",
      ownerName: "طارق المشتري",
      maskedNumber: "•••• •••• •••• 2222",
      lastFour: "2222",
      cardTheme: 1,
      balance: 1500,
      status: "ACTIVE",
      createdAt: pastTime(5000),
      updatedAt: pastTime(5000),
    });
  });

  // Admin populates id_directory; signed-in user can exact-get, CANNOT list
  await assertSucceeds(
    adminDb.collection("id_directory").doc("6202").set({
      idNumber: "6202",
      userId: BOB_UID,
      username: "bob_buyer",
      displayName: "طارق المشتري",
      active: true,
      updatedAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("id_directory").doc("6202").get());
  await assertFails(aliceDb.collection("id_directory").get());

  // Admin creates land record WITHOUT area field
  await assertSucceeds(
    adminDb.collection("land_records").doc("land_trade_1").set({
      landNumber: "LP-77",
      parcelName: "أرض النخيل",
      ownerId: ALICE_UID,
      ownerIdNumber: "6101",
      ownerName: "علياء البائعة",
      ownerUsername: "alice_seller",
      location: "القاهرة الجديدة",
      price: 800,
      amountPaid: 0,
      paymentSourceType: "WALLET",
      paymentSourceLabel: "Admin Grant",
      recipientEntity: "Al Wasimi Registry",
      status: "OWNED",
      activeTransferId: "",
      ownershipHistory: [],
      registeredBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Seller (Alice) creates sale request & locks land
  const reqId = "ltr_001";
  const createBatch = aliceDb.batch();
  createBatch.update(aliceDb.collection("land_records").doc("land_trade_1"), {
    status: "PENDING_TRANSFER",
    activeTransferId: reqId,
    updatedAt: now,
  });
  createBatch.set(aliceDb.collection("land_transfer_requests").doc(reqId), {
    requestId: reqId,
    landId: "land_trade_1",
    landNumber: "LP-77",
    parcelName: "أرض النخيل",
    location: "القاهرة الجديدة",
    sellerId: ALICE_UID,
    sellerIdNumber: "6101",
    sellerName: "علياء البائعة",
    sellerUsername: "alice_seller",
    sellerPayoutType: "CARD",
    sellerCardId: "card_seller",
    sellerCardLastFour: "1111",
    buyerId: BOB_UID,
    buyerIdNumber: "6202",
    buyerName: "طارق المشتري",
    buyerUsername: "bob_buyer",
    salePrice: 900,
    status: "PENDING_APPROVAL",
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(createBatch.commit());

  // Double-sell while PENDING_TRANSFER is blocked
  const dupBatch = aliceDb.batch();
  dupBatch.update(aliceDb.collection("land_records").doc("land_trade_1"), {
    status: "PENDING_TRANSFER",
    activeTransferId: "ltr_dup",
    updatedAt: now,
  });
  dupBatch.set(aliceDb.collection("land_transfer_requests").doc("ltr_dup"), {
    requestId: "ltr_dup",
    landId: "land_trade_1",
    landNumber: "LP-77",
    parcelName: "أرض النخيل",
    location: "القاهرة الجديدة",
    sellerId: ALICE_UID,
    sellerIdNumber: "6101",
    sellerName: "علياء البائعة",
    sellerUsername: "alice_seller",
    sellerPayoutType: "WALLET",
    buyerId: BOB_UID,
    buyerIdNumber: "6202",
    buyerName: "طارق المشتري",
    buyerUsername: "bob_buyer",
    salePrice: 950,
    status: "PENDING_APPROVAL",
    createdAt: now,
    updatedAt: now,
  });
  await assertFails(dupBatch.commit());

  // Buyer (Bob) atomically purchases land with card_buyer (1500 -> 600), credits card_seller (200 -> 1100)
  const buyBatch = bobDb.batch();
  buyBatch.update(bobDb.collection("virtual_cards").doc("card_buyer"), {
    balance: 600,
    lastTxId: reqId,
    updatedAt: now,
  });
  buyBatch.update(bobDb.collection("virtual_cards").doc("card_seller"), {
    balance: 1100,
    lastTxId: reqId,
    updatedAt: now,
  });
  buyBatch.update(bobDb.collection("land_records").doc("land_trade_1"), {
    ownerId: BOB_UID,
    ownerIdNumber: "6202",
    ownerName: "طارق المشتري",
    ownerUsername: "bob_buyer",
    price: 900,
    amountPaid: 900,
    paymentSourceType: "CARD",
    paymentSourceCardId: "card_buyer",
    paymentSourceLabel: "Card •••• 2222",
    recipientEntity: "علياء البائعة",
    status: "OWNED",
    activeTransferId: "",
    ownershipHistory: [{ action: "SALE", previousOwnerId: ALICE_UID, ownerName: "علياء البائعة", price: 900 }],
    updatedAt: now,
  });
  buyBatch.update(bobDb.collection("land_transfer_requests").doc(reqId), {
    status: "COMPLETED",
    buyerPaymentType: "CARD",
    buyerCardId: "card_buyer",
    buyerCardLastFour: "2222",
    updatedAt: now,
  });
  buyBatch.set(bobDb.collection("transactions").doc(reqId), {
    senderId: BOB_UID,
    recipientId: ALICE_UID,
    senderUsername: "bob_buyer",
    recipientUsername: "alice_seller",
    senderName: "طارق المشتري",
    recipientName: "علياء البائعة",
    amount: 900,
    type: "LAND_TRANSFER",
    method: "LAND_TRADE",
    status: "COMPLETED",
    participantIds: [BOB_UID, ALICE_UID],
    cardLastFour: "2222",
    landId: "land_trade_1",
    note: "Land LP-77 sale",
    createdAt: now,
  });
  await assertSucceeds(buyBatch.commit());

  // New owner (Bob) can now initiate a resale, then cancel it back to OWNED
  const req2 = "ltr_002";
  const resaleBatch = bobDb.batch();
  resaleBatch.update(bobDb.collection("land_records").doc("land_trade_1"), {
    status: "PENDING_TRANSFER",
    activeTransferId: req2,
    updatedAt: now,
  });
  resaleBatch.set(bobDb.collection("land_transfer_requests").doc(req2), {
    requestId: req2,
    landId: "land_trade_1",
    landNumber: "LP-77",
    parcelName: "أرض النخيل",
    location: "القاهرة الجديدة",
    sellerId: BOB_UID,
    sellerIdNumber: "6202",
    sellerName: "طارق المشتري",
    sellerUsername: "bob_buyer",
    sellerPayoutType: "WALLET",
    buyerId: ALICE_UID,
    buyerIdNumber: "6101",
    buyerName: "علياء البائعة",
    buyerUsername: "alice_seller",
    salePrice: 1200,
    status: "PENDING_APPROVAL",
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(resaleBatch.commit());

  const cancelBatch = bobDb.batch();
  cancelBatch.update(bobDb.collection("land_transfer_requests").doc(req2), {
    status: "CANCELLED",
    updatedAt: now,
  });
  cancelBatch.update(bobDb.collection("land_records").doc("land_trade_1"), {
    status: "OWNED",
    activeTransferId: "",
    updatedAt: now,
  });
  await assertSucceeds(cancelBatch.commit());
});

test("v5: Direct BLE proximity transfers support wallet/card combos atomically without sessions, block replay & cross-user card reads", async () => {
  await seedUser(ALICE_UID, "alice_ble", "علياء بلوتوث", 600, true, false);
  await seedUser(BOB_UID, "bob_ble", "طارق بلوتوث", 200, true, false);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = pastTime();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("virtual_cards").doc("ble_card_alice").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_ble",
      ownerName: "علياء بلوتوث",
      cardName: "بطاقة علياء",
      maskedNumber: "•••• •••• •••• 3333",
      lastFour: "3333",
      cardTheme: 0,
      balance: 1000,
      status: "ACTIVE",
      createdAt: pastTime(5000),
      updatedAt: pastTime(5000),
    });
    await db.collection("virtual_cards").doc("ble_card_bob").set({
      ownerId: BOB_UID,
      ownerUsername: "bob_ble",
      ownerName: "طارق بلوتوث",
      cardName: "بطاقة طارق",
      maskedNumber: "•••• •••• •••• 4444",
      lastFour: "4444",
      cardTheme: 1,
      balance: 300,
      status: "ACTIVE",
      createdAt: pastTime(5000),
      updatedAt: pastTime(5000),
    });
  });

  // Privacy: Alice still CANNOT read Bob's virtual card
  await assertFails(aliceDb.collection("virtual_cards").doc("ble_card_bob").get());

  // 1) Wallet -> Wallet (TRANSFER, method: BLE, no session doc)
  const w2wId = "ble_w2w_001";
  const w2w = aliceDb.batch();
  w2w.update(aliceDb.collection("users").doc(ALICE_UID), {
    balance: 500,
    lastTransferId: w2wId,
    updatedAt: now,
  });
  w2w.update(aliceDb.collection("users").doc(BOB_UID), {
    balance: 300,
    lastTransferId: w2wId,
    updatedAt: now,
  });
  w2w.set(aliceDb.collection("transactions").doc(w2wId), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_ble",
    recipientUsername: "bob_ble",
    senderName: "علياء بلوتوث",
    recipientName: "طارق بلوتوث",
    amount: 100,
    type: "TRANSFER",
    method: "BLE",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    referenceNumber: "BLE-W2W-001",
    note: "BLE proximity wallet transfer",
    createdAt: now,
  });
  await assertSucceeds(w2w.commit());

  // Replay of w2wId is blocked
  const w2wReplay = aliceDb.batch();
  w2wReplay.update(aliceDb.collection("users").doc(ALICE_UID), {
    balance: 400,
    lastTransferId: w2wId,
    updatedAt: now,
  });
  w2wReplay.update(aliceDb.collection("users").doc(BOB_UID), {
    balance: 400,
    lastTransferId: w2wId,
    updatedAt: now,
  });
  w2wReplay.set(aliceDb.collection("transactions").doc(w2wId), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_ble",
    recipientUsername: "bob_ble",
    senderName: "علياء بلوتوث",
    recipientName: "طارق بلوتوث",
    amount: 100,
    type: "TRANSFER",
    method: "BLE",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    referenceNumber: "BLE-W2W-001",
    createdAt: now,
  });
  await assertFails(w2wReplay.commit());

  // 2) Card -> Card (CARD_PAYMENT, method: BLE, no session doc)
  const c2cId = "ble_c2c_001";
  const c2c = aliceDb.batch();
  c2c.update(aliceDb.collection("virtual_cards").doc("ble_card_alice"), {
    balance: 750,
    lastTxId: c2cId,
    updatedAt: now,
  });
  c2c.update(aliceDb.collection("virtual_cards").doc("ble_card_bob"), {
    balance: 550,
    lastTxId: c2cId,
    updatedAt: now,
  });
  c2c.set(aliceDb.collection("transactions").doc(c2cId), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_ble",
    recipientUsername: "bob_ble",
    senderName: "علياء بلوتوث",
    recipientName: "طارق بلوتوث",
    amount: 250,
    type: "CARD_PAYMENT",
    method: "BLE",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    senderCardId: "ble_card_alice",
    recipientCardId: "ble_card_bob",
    cardName: "بطاقة علياء",
    cardLastFour: "3333",
    referenceNumber: "BLE-C2C-001",
    note: "BLE proximity card transfer",
    createdAt: now,
  });
  await assertSucceeds(c2c.commit());

  // Unbalanced Card -> Card attempt fails
  const badC2cId = "ble_c2c_bad";
  const badC2c = aliceDb.batch();
  badC2c.update(aliceDb.collection("virtual_cards").doc("ble_card_alice"), {
    balance: 740,
    lastTxId: badC2cId,
    updatedAt: now,
  });
  badC2c.update(aliceDb.collection("virtual_cards").doc("ble_card_bob"), {
    balance: 950,
    lastTxId: badC2cId,
    updatedAt: now,
  });
  badC2c.set(aliceDb.collection("transactions").doc(badC2cId), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_ble",
    recipientUsername: "bob_ble",
    senderName: "علياء بلوتوث",
    recipientName: "طارق بلوتوث",
    amount: 10,
    type: "CARD_PAYMENT",
    method: "BLE",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    senderCardId: "ble_card_alice",
    recipientCardId: "ble_card_bob",
    referenceNumber: "BLE-BAD-001",
    createdAt: now,
  });
  await assertFails(badC2c.commit());

  // 3) Card -> Wallet (CARD_PAYMENT, method: BLE)
  const c2wId = "ble_c2w_001";
  const c2w = aliceDb.batch();
  c2w.update(aliceDb.collection("virtual_cards").doc("ble_card_alice"), {
    balance: 600,
    lastTxId: c2wId,
    updatedAt: now,
  });
  c2w.update(aliceDb.collection("users").doc(BOB_UID), {
    balance: 450,
    lastTransferId: c2wId,
    updatedAt: now,
  });
  c2w.set(aliceDb.collection("transactions").doc(c2wId), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_ble",
    recipientUsername: "bob_ble",
    senderName: "علياء بلوتوث",
    recipientName: "طارق بلوتوث",
    amount: 150,
    type: "CARD_PAYMENT",
    method: "BLE",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    senderCardId: "ble_card_alice",
    cardName: "بطاقة علياء",
    cardLastFour: "3333",
    referenceNumber: "BLE-C2W-001",
    createdAt: now,
  });
  await assertSucceeds(c2w.commit());

  // 4) Wallet -> Card (CARD_PAYMENT, method: BLE)
  const w2cId = "ble_w2c_001";
  const w2c = aliceDb.batch();
  w2c.update(aliceDb.collection("users").doc(ALICE_UID), {
    balance: 450,
    lastTransferId: w2cId,
    updatedAt: now,
  });
  w2c.update(aliceDb.collection("virtual_cards").doc("ble_card_bob"), {
    balance: 600,
    lastTxId: w2cId,
    updatedAt: now,
  });
  w2c.set(aliceDb.collection("transactions").doc(w2cId), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_ble",
    recipientUsername: "bob_ble",
    senderName: "علياء بلوتوث",
    recipientName: "طارق بلوتوث",
    amount: 50,
    type: "CARD_PAYMENT",
    method: "BLE",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    recipientCardId: "ble_card_bob",
    referenceNumber: "BLE-W2C-001",
    createdAt: now,
  });
  await assertSucceeds(w2c.commit());
});

test("Admin secrets are strictly admin-owner-only and reject regular users", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = pastTime();

  await assertSucceeds(
    adminDb.collection("admin_secrets").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      passwordSalt: "c2FsdF9hZG1pbl8xMjM0NTY=",
      passwordHash: "aGFzaF9hZG1pbl9wYmtkZjJfMTIzNDU2Nzg5MDEyMzQ1Ng==",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(adminDb.collection("admin_secrets").doc(ADMIN_UID).get());
  await assertFails(aliceDb.collection("admin_secrets").doc(ADMIN_UID).get());
  await assertFails(
    aliceDb.collection("admin_secrets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      passwordSalt: "c2FsdF9hbGljZV8xMjM0NTY=",
      passwordHash: "aGFzaF9hbGljZV9wYmtkZjJfMTIzNDU2Nzg5MDEyMzQ1Ng==",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("P2P land rental keeps ownerId anchored to landlord and transfers rent atomically", async () => {
  await seedUser(ALICE_UID, "landlord_u", "المالك", 1000, true, false);
  await seedUser(BOB_UID, "tenant_u", "المستأجر", 800, true, false);
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastTime();
  const future = new Date(Date.now() + 2 * 60 * 60 * 1000);

  await assertSucceeds(
    adminDb.collection("digital_ids").doc("5101").set({
      idNumber: "5101",
      userId: ALICE_UID,
      username: "landlord_u",
      fullName: "المالك الأول",
      status: "ACTIVE",
      durationValue: 30,
      durationUnit: "DAYS",
      issuedAt: now,
      expiresAt: future,
      hasPhoto: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Admin registers a rentable parcel
  await assertSucceeds(
    adminDb.collection("land_records").doc("rent_land_1").set({
      landNumber: "R-100",
      parcelName: "أرض إيجار",
      ownerId: ALICE_UID,
      ownerIdNumber: "5101",
      ownerName: "المالك الأول",
      ownerUsername: "landlord_u",
      location: "القاهرة",
      price: 5000,
      amountPaid: 0,
      paymentSourceType: "WALLET",
      paymentSourceLabel: "Main Wallet",
      recipientEntity: "الهيئة",
      status: "OWNED",
      activeTransferId: "",
      isRentable: true,
      rentalStatus: "AVAILABLE_FOR_RENT",
      rentalRate: 100,
      rentalUnit: "HOURS",
      registeredBy: ADMIN_UID,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Landlord creates rental request & locks parcel
  const reqId = "lrt_test_001";
  const createBatch = aliceDb.batch();
  createBatch.update(aliceDb.collection("land_records").doc("rent_land_1"), {
    status: "PENDING_TRANSFER",
    activeTransferId: reqId,
    updatedAt: now,
  });
  createBatch.set(aliceDb.collection("land_transfer_requests").doc(reqId), {
    requestId: reqId,
    landId: "rent_land_1",
    landNumber: "R-100",
    parcelName: "أرض إيجار",
    location: "القاهرة",
    sellerId: ALICE_UID,
    sellerIdNumber: "5101",
    sellerName: "المالك الأول",
    sellerUsername: "landlord_u",
    sellerPayoutType: "WALLET",
    buyerId: BOB_UID,
    buyerIdNumber: "5102",
    buyerName: "المستأجر الثاني",
    buyerUsername: "tenant_u",
    salePrice: 300,
    requestType: "RENT",
    rentalUnit: "HOURS",
    rentalRate: 100,
    rentalDuration: 3,
    status: "PENDING_APPROVAL",
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(createBatch.commit());

  // Tenant completes atomic rental (ownerId stays ALICE_UID!)
  const acceptBatch = bobDb.batch();
  acceptBatch.update(bobDb.collection("users").doc(BOB_UID), {
    balance: 500,
    lastTransferId: reqId,
    updatedAt: now,
  });
  acceptBatch.update(bobDb.collection("users").doc(ALICE_UID), {
    balance: 1300,
    lastTransferId: reqId,
    updatedAt: now,
  });
  acceptBatch.update(bobDb.collection("land_records").doc("rent_land_1"), {
    status: "OWNED",
    activeTransferId: "",
    isRentable: true,
    rentalStatus: "RENTED",
    rentalRate: 100,
    rentalUnit: "HOURS",
    rentalDuration: 3,
    rentedByUserId: BOB_UID,
    rentedByName: "المستأجر الثاني",
    rentedByUsername: "tenant_u",
    rentalTotalPrice: 300,
    rentalExpiresAt: future,
    ownershipHistory: [{ action: "RENT", ownerId: ALICE_UID, tenantId: BOB_UID, price: 300 }],
    updatedAt: now,
  });
  acceptBatch.update(bobDb.collection("land_transfer_requests").doc(reqId), {
    status: "COMPLETED",
    buyerPaymentType: "WALLET",
    rentalExpiresAt: future,
    updatedAt: now,
  });
  acceptBatch.set(bobDb.collection("transactions").doc(reqId), {
    senderId: BOB_UID,
    recipientId: ALICE_UID,
    senderUsername: "tenant_u",
    recipientUsername: "landlord_u",
    senderName: "المستأجر الثاني",
    recipientName: "المالك الأول",
    amount: 300,
    type: "LAND_TRANSFER",
    method: "LAND_TRADE",
    status: "COMPLETED",
    participantIds: [BOB_UID, ALICE_UID],
    landId: "rent_land_1",
    note: "Rent R-100 (3 hr)",
    createdAt: now,
  });
  await assertSucceeds(acceptBatch.commit());
});

test("Self-service Digital ID renewal enforces active card payment, plan pricing, suspended reactivation, and immutability", async () => {
  await seedUser(ALICE_UID, "alice_renew", "سارة", 5000, true, false);
  await seedUser(BOB_UID, "bob_renew", "أحمد", 5000, true, false);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const now = pastTime();
  const futureShort = new Date(Date.now() + 2 * 60 * 60 * 1000);
  const futureLong = new Date(Date.now() + 30 * 24 * 60 * 60 * 1000);
  const futureYear = new Date(Date.now() + 365 * 24 * 60 * 60 * 1000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("digital_ids").doc("6101").set({
      idNumber: "6101",
      userId: ALICE_UID,
      username: "alice_renew",
      fullName: "سارة خالد",
      status: "ACTIVE",
      durationValue: 1,
      durationUnit: "DAYS",
      issuedAt: pastTime(60000),
      expiresAt: futureShort,
      hasPhoto: false,
      renewalHistory: [],
      createdAt: pastTime(60000),
      updatedAt: pastTime(60000),
    });
    await db.collection("id_directory").doc("6101").set({
      idNumber: "6101",
      userId: ALICE_UID,
      username: "alice_renew",
      displayName: "سارة خالد",
      active: true,
      updatedAt: pastTime(60000),
    });
    await db.collection("digital_ids").doc("6102").set({
      idNumber: "6102",
      userId: BOB_UID,
      username: "bob_renew",
      fullName: "أحمد علي",
      status: "SUSPENDED",
      durationValue: 1,
      durationUnit: "DAYS",
      issuedAt: pastTime(60000),
      expiresAt: futureShort,
      hasPhoto: false,
      renewalHistory: [],
      createdAt: pastTime(60000),
      updatedAt: pastTime(60000),
    });
    await db.collection("id_directory").doc("6102").set({
      idNumber: "6102",
      userId: BOB_UID,
      username: "bob_renew",
      displayName: "أحمد علي",
      active: false,
      updatedAt: pastTime(60000),
    });
    await db.collection("virtual_cards").doc("card_alice_active").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_renew",
      ownerName: "سارة خالد",
      cardName: "البطاقة الأساسية",
      maskedNumber: "•••• •••• •••• 1122",
      lastFour: "1122",
      cardTheme: 0,
      balance: 2000,
      status: "ACTIVE",
      expiresAt: futureYear,
      createdAt: pastTime(60000),
      updatedAt: pastTime(60000),
    });
    await db.collection("virtual_cards").doc("card_alice_frozen").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_renew",
      ownerName: "سارة خالد",
      cardName: "بطاقة مجمّدة",
      maskedNumber: "•••• •••• •••• 3344",
      lastFour: "3344",
      cardTheme: 1,
      balance: 2000,
      status: "FROZEN",
      expiresAt: futureYear,
      createdAt: pastTime(60000),
      updatedAt: pastTime(60000),
    });
    await db.collection("virtual_cards").doc("card_bob_active").set({
      ownerId: BOB_UID,
      ownerUsername: "bob_renew",
      ownerName: "أحمد علي",
      cardName: "بطاقة أحمد",
      maskedNumber: "•••• •••• •••• 5566",
      lastFour: "5566",
      cardTheme: 2,
      balance: 400,
      status: "ACTIVE",
      expiresAt: futureYear,
      createdAt: pastTime(60000),
      updatedAt: pastTime(60000),
    });
  });

  // 1. Valid self-renewal using default starter plan (plan_30d -> 1500 EGP [×3], 30 DAYS)
  const tx1 = "idr_alice_001";
  const b1 = aliceDb.batch();
  b1.update(aliceDb.collection("virtual_cards").doc("card_alice_active"), {
    balance: 500,
    lastTxId: tx1,
    updatedAt: now,
  });
  b1.update(aliceDb.collection("digital_ids").doc("6101"), {
    status: "ACTIVE",
    durationValue: 30,
    durationUnit: "DAYS",
    expiresAt: futureLong,
    lastRenewedAt: now,
    renewalHistory: [{ source: "SELF_RENEWAL", amount: 1500, cardLastFour: "1122" }],
    lastRenewalTxId: tx1,
    lastRenewalCardId: "card_alice_active",
    updatedAt: now,
  });
  b1.update(aliceDb.collection("id_directory").doc("6101"), {
    active: true,
    updatedAt: now,
  });
  b1.set(aliceDb.collection("transactions").doc(tx1), {
    senderId: ALICE_UID,
    recipientId: "SYSTEM",
    senderUsername: "alice_renew",
    recipientUsername: "system",
    senderName: "سارة خالد",
    recipientName: "إدارة الهوية الرقمية",
    amount: 1500,
    type: "ID_RENEWAL",
    method: "ID_RENEWAL",
    status: "COMPLETED",
    participantIds: [ALICE_UID],
    note: "Renew ID 6101",
    cardName: "البطاقة الأساسية",
    cardLastFour: "1122",
    senderCardId: "card_alice_active",
    referenceNumber: "IDR-6101-001",
    renewalPlanId: "plan_30d",
    createdAt: now,
  });
  await assertSucceeds(b1.commit());

  // 2. Denied: tampered fee (paying 50 EGP instead of 150 EGP [×3] for plan_1d)
  const txBadFee = "idr_alice_bad_fee";
  const bBadFee = aliceDb.batch();
  bBadFee.update(aliceDb.collection("virtual_cards").doc("card_alice_active"), {
    balance: 450,
    lastTxId: txBadFee,
    updatedAt: now,
  });
  bBadFee.update(aliceDb.collection("digital_ids").doc("6101"), {
    status: "ACTIVE",
    durationValue: 1,
    durationUnit: "DAYS",
    expiresAt: futureYear,
    lastRenewedAt: now,
    lastRenewalTxId: txBadFee,
    lastRenewalCardId: "card_alice_active",
    updatedAt: now,
  });
  bBadFee.set(aliceDb.collection("transactions").doc(txBadFee), {
    senderId: ALICE_UID,
    recipientId: "SYSTEM",
    senderUsername: "alice_renew",
    recipientUsername: "system",
    senderName: "سارة خالد",
    recipientName: "إدارة الهوية الرقمية",
    amount: 50,
    type: "ID_RENEWAL",
    method: "ID_RENEWAL",
    status: "COMPLETED",
    participantIds: [ALICE_UID],
    senderCardId: "card_alice_active",
    cardLastFour: "1122",
    renewalPlanId: "plan_1d",
    createdAt: now,
  });
  await assertFails(bBadFee.commit());

  // 3. Denied: frozen card cannot pay for renewal
  const txFrozen = "idr_alice_frozen";
  const bFrozen = aliceDb.batch();
  bFrozen.update(aliceDb.collection("virtual_cards").doc("card_alice_frozen"), {
    balance: 1850,
    lastTxId: txFrozen,
    updatedAt: now,
  });
  bFrozen.update(aliceDb.collection("digital_ids").doc("6101"), {
    status: "ACTIVE",
    durationValue: 1,
    durationUnit: "DAYS",
    expiresAt: futureYear,
    lastRenewedAt: now,
    lastRenewalTxId: txFrozen,
    lastRenewalCardId: "card_alice_frozen",
    updatedAt: now,
  });
  bFrozen.set(aliceDb.collection("transactions").doc(txFrozen), {
    senderId: ALICE_UID,
    recipientId: "SYSTEM",
    senderUsername: "alice_renew",
    recipientUsername: "system",
    senderName: "سارة خالد",
    recipientName: "إدارة الهوية الرقمية",
    amount: 150,
    type: "ID_RENEWAL",
    method: "ID_RENEWAL",
    status: "COMPLETED",
    participantIds: [ALICE_UID],
    senderCardId: "card_alice_frozen",
    cardLastFour: "3344",
    renewalPlanId: "plan_1d",
    createdAt: now,
  });
  await assertFails(bFrozen.commit());

  // 4. Denied: tampering with immutable fullName
  const txName = "idr_alice_name";
  const bName = aliceDb.batch();
  bName.update(aliceDb.collection("virtual_cards").doc("card_alice_active"), {
    balance: 350,
    lastTxId: txName,
    updatedAt: now,
  });
  bName.update(aliceDb.collection("digital_ids").doc("6101"), {
    fullName: "اسم مزيف",
    status: "ACTIVE",
    durationValue: 1,
    durationUnit: "DAYS",
    expiresAt: futureYear,
    lastRenewedAt: now,
    lastRenewalTxId: txName,
    lastRenewalCardId: "card_alice_active",
    updatedAt: now,
  });
  bName.set(aliceDb.collection("transactions").doc(txName), {
    senderId: ALICE_UID,
    recipientId: "SYSTEM",
    senderUsername: "alice_renew",
    recipientUsername: "system",
    senderName: "سارة خالد",
    recipientName: "إدارة الهوية الرقمية",
    amount: 150,
    type: "ID_RENEWAL",
    method: "ID_RENEWAL",
    status: "COMPLETED",
    participantIds: [ALICE_UID],
    senderCardId: "card_alice_active",
    cardLastFour: "1122",
    renewalPlanId: "plan_1d",
    createdAt: now,
  });
  await assertFails(bName.commit());

  // 5. Denied: Alice cannot renew Bob's ID
  const txWrongOwner = "idr_wrong_owner";
  const bWrongOwner = aliceDb.batch();
  bWrongOwner.update(aliceDb.collection("virtual_cards").doc("card_alice_active"), {
    balance: 350,
    lastTxId: txWrongOwner,
    updatedAt: now,
  });
  bWrongOwner.update(aliceDb.collection("digital_ids").doc("6102"), {
    status: "ACTIVE",
    durationValue: 1,
    durationUnit: "DAYS",
    expiresAt: futureYear,
    lastRenewedAt: now,
    lastRenewalTxId: txWrongOwner,
    lastRenewalCardId: "card_alice_active",
    updatedAt: now,
  });
  bWrongOwner.set(aliceDb.collection("transactions").doc(txWrongOwner), {
    senderId: ALICE_UID,
    recipientId: "SYSTEM",
    senderUsername: "alice_renew",
    recipientUsername: "system",
    senderName: "سارة خالد",
    recipientName: "إدارة الهوية الرقمية",
    amount: 150,
    type: "ID_RENEWAL",
    method: "ID_RENEWAL",
    status: "COMPLETED",
    participantIds: [ALICE_UID],
    senderCardId: "card_alice_active",
    cardLastFour: "1122",
    renewalPlanId: "plan_1d",
    createdAt: now,
  });
  await assertFails(bWrongOwner.commit());

  // 6. Admin sets custom plans (enables custom_vip 7 DAYS @ 250, disables plan_1d)
  await assertSucceeds(
    adminDb.collection("system_settings").doc("bank_policy").set({
      requireReauthForSensitiveOps: true,
      allowBiometricUnlock: true,
      contactlessMaxAmount: 100000,
      idRenewalPlans: {
        custom_vip: {
          id: "custom_vip",
          labelAr: "باقة أسبوعية",
          labelEn: "Weekly Plan",
          durationValue: 7,
          durationUnit: "DAYS",
          price: 250,
          active: true,
          sortOrder: 0,
        },
        plan_1d: {
          id: "plan_1d",
          labelAr: "يوم واحد",
          labelEn: "1 Day",
          durationValue: 1,
          durationUnit: "DAYS",
          price: 50,
          active: false,
          sortOrder: 1,
        },
      },
      updatedBy: ADMIN_UID,
      updatedAt: now,
    })
  );

  // 7. Denied: disabled plan_1d is rejected server-side after admin disabled it
  const txDisabled = "idr_bob_disabled";
  const bDisabled = bobDb.batch();
  bDisabled.update(bobDb.collection("virtual_cards").doc("card_bob_active"), {
    balance: 350,
    lastTxId: txDisabled,
    updatedAt: now,
  });
  bDisabled.update(bobDb.collection("digital_ids").doc("6102"), {
    status: "ACTIVE",
    durationValue: 1,
    durationUnit: "DAYS",
    expiresAt: futureLong,
    lastRenewedAt: now,
    lastRenewalTxId: txDisabled,
    lastRenewalCardId: "card_bob_active",
    updatedAt: now,
  });
  bDisabled.set(bobDb.collection("transactions").doc(txDisabled), {
    senderId: BOB_UID,
    recipientId: "SYSTEM",
    senderUsername: "bob_renew",
    recipientUsername: "system",
    senderName: "أحمد علي",
    recipientName: "إدارة الهوية الرقمية",
    amount: 50,
    type: "ID_RENEWAL",
    method: "ID_RENEWAL",
    status: "COMPLETED",
    participantIds: [BOB_UID],
    senderCardId: "card_bob_active",
    cardLastFour: "5566",
    renewalPlanId: "plan_1d",
    createdAt: now,
  });
  await assertFails(bDisabled.commit());

  // 8. Valid: Bob self-reactivates his SUSPENDED ID + id_directory using custom_vip (250 EGP, balance 400 -> 150)
  const txReactivate = "idr_bob_reactivate";
  const bReactivate = bobDb.batch();
  bReactivate.update(bobDb.collection("virtual_cards").doc("card_bob_active"), {
    balance: 150,
    lastTxId: txReactivate,
    updatedAt: now,
  });
  bReactivate.update(bobDb.collection("digital_ids").doc("6102"), {
    status: "ACTIVE",
    durationValue: 7,
    durationUnit: "DAYS",
    expiresAt: futureLong,
    lastRenewedAt: now,
    renewalHistory: [{ source: "SELF_RENEWAL", amount: 250, cardLastFour: "5566" }],
    lastRenewalTxId: txReactivate,
    lastRenewalCardId: "card_bob_active",
    updatedAt: now,
  });
  bReactivate.update(bobDb.collection("id_directory").doc("6102"), {
    active: true,
    updatedAt: now,
  });
  bReactivate.set(bobDb.collection("transactions").doc(txReactivate), {
    senderId: BOB_UID,
    recipientId: "SYSTEM",
    senderUsername: "bob_renew",
    recipientUsername: "system",
    senderName: "أحمد علي",
    recipientName: "إدارة الهوية الرقمية",
    amount: 250,
    type: "ID_RENEWAL",
    method: "ID_RENEWAL",
    status: "COMPLETED",
    participantIds: [BOB_UID],
    note: "Reactivate ID 6102",
    cardName: "بطاقة أحمد",
    cardLastFour: "5566",
    senderCardId: "card_bob_active",
    referenceNumber: "IDR-6102-001",
    renewalPlanId: "custom_vip",
    createdAt: now,
  });
  await assertSucceeds(bReactivate.commit());
});

test("v10: owner profile photo upload, atomic username change, admin ID edit/delete, card/land delete, and full reset", async () => {
  await seedUser(ALICE_UID, "alice_v10", "علياء", 1000, true, false);
  await seedUser(BOB_UID, "bob_v10", "أحمد", 500, true, false);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const now = pastTime();
  const future = new Date(Date.now() + 24 * 60 * 60 * 1000);

  // 1. Owner can upload & clear custom profile photo (syncedAvatarBase64)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      syncedAvatarBase64: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAAB",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      syncedAvatarBase64: "",
      updatedAt: now,
    })
  );
  // Bob cannot overwrite Alice's profile photo
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      syncedAvatarBase64: "hacked_base64",
      updatedAt: now,
    })
  );

  // 2. Owner can atomically change username (creates new, deletes old, updates users/{uid})
  const changeBatch = aliceDb.batch();
  changeBatch.set(aliceDb.collection("usernames").doc("alice_new"), {
    userId: ALICE_UID,
    username: "alice_new",
    displayName: "علياء",
    avatarPreset: 0,
    active: true,
    createdAt: now,
    updatedAt: now,
  });
  changeBatch.delete(aliceDb.collection("usernames").doc("alice_v10"));
  changeBatch.update(aliceDb.collection("users").doc(ALICE_UID), {
    username: "alice_new",
    updatedAt: now,
  });
  await assertSucceeds(changeBatch.commit());

  // 3. Denied: changing username without deleting old username or taking Bob's username fails
  const stealBatch = aliceDb.batch();
  stealBatch.set(aliceDb.collection("usernames").doc("bob_v10"), {
    userId: ALICE_UID,
    username: "bob_v10",
    displayName: "علياء",
    avatarPreset: 0,
    active: true,
    createdAt: now,
    updatedAt: now,
  });
  stealBatch.delete(aliceDb.collection("usernames").doc("alice_new"));
  stealBatch.update(aliceDb.collection("users").doc(ALICE_UID), {
    username: "bob_v10",
    updatedAt: now,
  });
  await assertFails(stealBatch.commit());

  // Non-admin cannot delete another user's username
  await assertFails(aliceDb.collection("usernames").doc("bob_v10").delete());

  // 4. Seed Digital ID, photo, directory, card, card_secret, land, transfer request
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("digital_ids").doc("7001").set({
      idNumber: "7001",
      userId: ALICE_UID,
      username: "alice_new",
      fullName: "علياء محمود",
      extraDetails: "قديم",
      status: "ACTIVE",
      durationValue: 30,
      durationUnit: "DAYS",
      issuedAt: pastTime(5000),
      expiresAt: future,
      hasPhoto: true,
      createdAt: pastTime(5000),
      updatedAt: pastTime(5000),
    });
    await db.collection("id_photos").doc("7001").set({
      userId: ALICE_UID,
      imageBase64: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAAB",
      createdAt: pastTime(5000),
      updatedAt: pastTime(5000),
    });
    await db.collection("id_directory").doc("7001").set({
      idNumber: "7001",
      userId: ALICE_UID,
      username: "alice_new",
      displayName: "علياء محمود",
      active: true,
      updatedAt: pastTime(5000),
    });
    await db.collection("virtual_cards").doc("card_v10").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_new",
      ownerName: "علياء محمود",
      cardName: "الذهبية",
      linkedIdNumber: "7001",
      maskedNumber: "•••• •••• •••• 3344",
      lastFour: "3344",
      cardTheme: 0,
      balance: 200,
      status: "ACTIVE",
      createdAt: pastTime(5000),
      updatedAt: pastTime(5000),
    });
    await db.collection("card_secrets").doc("card_v10").set({
      cardId: "card_v10",
      passwordSalt: "c2FsdF92MTBfMTIzNDU2",
      passwordHash: "aGFzaF92MTBfMTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM=",
      createdAt: pastTime(5000),
      updatedAt: pastTime(5000),
    });
    await db.collection("land_records").doc("land_v10").set({
      landNumber: "P-700",
      ownerId: ALICE_UID,
      ownerIdNumber: "7001",
      ownerName: "علياء محمود",
      ownerUsername: "alice_new",
      location: "North Zone",
      price: 100,
      amountPaid: 100,
      paymentSourceType: "WALLET",
      paymentSourceLabel: "Wallet",
      recipientEntity: "Authority",
      status: "OWNED",
      registeredBy: ADMIN_UID,
      createdAt: pastTime(5000),
      updatedAt: pastTime(5000),
    });
    await db.collection("admin_audit_logs").doc("log_v10").set({
      adminId: ADMIN_UID,
      adminName: "Admin",
      actionType: "ISSUE_ID",
      targetLabel: "ID 7001",
      reason: "Issued",
      createdAt: pastTime(5000),
    });
  });

  // 5. Admin edits Digital ID details and removes photo
  const editIdBatch = adminDb.batch();
  editIdBatch.update(adminDb.collection("digital_ids").doc("7001"), {
    fullName: "علياء محمود المعدّلة",
    extraDetails: "تفاصيل محدثة",
    status: "SUSPENDED",
    hasPhoto: false,
    updatedAt: now,
  });
  editIdBatch.set(adminDb.collection("id_directory").doc("7001"), {
    idNumber: "7001",
    userId: ALICE_UID,
    username: "alice_new",
    displayName: "علياء محمود المعدّلة",
    active: false,
    updatedAt: now,
  });
  editIdBatch.delete(adminDb.collection("id_photos").doc("7001"));
  editIdBatch.update(adminDb.collection("users").doc(ALICE_UID), {
    syncedAvatarBase64: "",
    updatedAt: now,
  });
  editIdBatch.set(adminDb.collection("admin_audit_logs").doc("log_edit_id"), {
    adminId: ADMIN_UID,
    adminName: "Admin",
    actionType: "EDIT_ID",
    targetUserId: ALICE_UID,
    targetIdNumber: "7001",
    targetLabel: "ID 7001",
    reason: "Edited details and removed photo",
    createdAt: now,
  });
  await assertSucceeds(editIdBatch.commit());

  // 6. Non-admin cannot delete Digital ID, Card, or Land
  await assertFails(aliceDb.collection("digital_ids").doc("7001").delete());
  await assertFails(aliceDb.collection("virtual_cards").doc("card_v10").delete());
  await assertFails(aliceDb.collection("land_records").doc("land_v10").delete());

  // 7. Admin permanently deletes ID, Card, Secret, Land, Audit Log, and resets user quiz/balance
  await assertSucceeds(adminDb.collection("digital_ids").doc("7001").delete());
  await assertSucceeds(adminDb.collection("id_directory").doc("7001").delete());
  await assertSucceeds(adminDb.collection("virtual_cards").doc("card_v10").delete());
  await assertSucceeds(adminDb.collection("card_secrets").doc("card_v10").delete());
  await assertSucceeds(adminDb.collection("land_records").doc("land_v10").delete());
  await assertSucceeds(adminDb.collection("admin_audit_logs").doc("log_v10").delete());
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).update({
      balance: 0,
      quizCompleted: false,
      quizScore: 0,
      quizRewardPoints: 0,
      syncedAvatarBase64: "",
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("admin_audit_logs").doc("log_reset_v10").set({
      adminId: ADMIN_UID,
      adminName: "Admin",
      actionType: "SYSTEM_RESET",
      targetLabel: "System Reset",
      reason: "Wiped all test records",
      createdAt: now,
    })
  );
});

test("v11: card_directory, DIRECT remote transfers (all 4 combos), fineHourlyPenalty, and Fines lifecycle", async () => {
  await seedUser(ALICE_UID, "alice_v11", "علياء", 1000, true, false);
  await seedUser(BOB_UID, "bob_v11", "أحمد", 800, true, false);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext("charlie_v11").firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const now = pastTime(1000);
  const dueAt = new Date(now.getTime() + 60 * 60 * 1000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("virtual_cards").doc("dir_card_alice").set({
      ownerId: ALICE_UID,
      ownerUsername: "alice_v11",
      ownerName: "علياء",
      cardName: "بطاقة علياء",
      maskedNumber: "•••• •••• •••• 1234",
      lastFour: "1234",
      cardTheme: 0,
      balance: 1000,
      status: "ACTIVE",
      createdAt: pastTime(5000),
      updatedAt: pastTime(5000),
    });
    await db.collection("virtual_cards").doc("dir_card_bob").set({
      ownerId: BOB_UID,
      ownerUsername: "bob_v11",
      ownerName: "أحمد",
      cardName: "بطاقة أحمد",
      maskedNumber: "•••• •••• •••• 5678",
      lastFour: "5678",
      cardTheme: 1,
      balance: 500,
      status: "ACTIVE",
      createdAt: pastTime(5000),
      updatedAt: pastTime(5000),
    });
  });

  // 1. card_directory: Admin can write/sync, signed-in user can list active, non-admin cannot write
  await assertSucceeds(
    adminDb.collection("card_directory").doc("dir_card_bob").set({
      cardId: "dir_card_bob",
      ownerId: BOB_UID,
      ownerUsername: "bob_v11",
      ownerIdNumber: "",
      cardName: "بطاقة أحمد",
      lastFour: "5678",
      cardTheme: 1,
      active: true,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("card_directory").where("ownerId", "==", BOB_UID).where("active", "==", true).get()
  );
  await assertFails(
    aliceDb.collection("card_directory").doc("dir_card_hack").set({
      cardId: "dir_card_hack",
      ownerId: ALICE_UID,
      ownerUsername: "alice_v11",
      ownerIdNumber: "",
      cardName: "Hack",
      lastFour: "9999",
      cardTheme: 0,
      active: true,
      updatedAt: now,
    })
  );
  // Privacy: Alice still cannot read Bob's secret card doc
  await assertFails(aliceDb.collection("virtual_cards").doc("dir_card_bob").get());

  // 2. DIRECT remote transfers: Card -> Card, Card -> Wallet, Wallet -> Card
  const c2c = aliceDb.batch();
  c2c.update(aliceDb.collection("virtual_cards").doc("dir_card_alice"), {
    balance: 800,
    lastTxId: "dir_c2c_01",
    updatedAt: now,
  });
  c2c.update(aliceDb.collection("virtual_cards").doc("dir_card_bob"), {
    balance: 700,
    lastTxId: "dir_c2c_01",
    updatedAt: now,
  });
  c2c.set(aliceDb.collection("transactions").doc("dir_c2c_01"), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_v11",
    recipientUsername: "bob_v11",
    senderName: "علياء",
    recipientName: "أحمد",
    amount: 200,
    type: "CARD_PAYMENT",
    method: "DIRECT",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    senderCardId: "dir_card_alice",
    recipientCardId: "dir_card_bob",
    cardName: "بطاقة أحمد",
    cardLastFour: "5678",
    referenceNumber: "DR-C2C001",
    createdAt: now,
  });
  await assertSucceeds(c2c.commit());

  const c2w = aliceDb.batch();
  c2w.update(aliceDb.collection("virtual_cards").doc("dir_card_alice"), {
    balance: 700,
    lastTxId: "dir_c2w_01",
    updatedAt: now,
  });
  c2w.update(aliceDb.collection("users").doc(BOB_UID), {
    balance: 900,
    lastTransferId: "dir_c2w_01",
    updatedAt: now,
  });
  c2w.set(aliceDb.collection("transactions").doc("dir_c2w_01"), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_v11",
    recipientUsername: "bob_v11",
    senderName: "علياء",
    recipientName: "أحمد",
    amount: 100,
    type: "CARD_PAYMENT",
    method: "DIRECT",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    senderCardId: "dir_card_alice",
    referenceNumber: "DR-C2W001",
    createdAt: now,
  });
  await assertSucceeds(c2w.commit());

  const w2c = aliceDb.batch();
  w2c.update(aliceDb.collection("users").doc(ALICE_UID), {
    balance: 850,
    lastTransferId: "dir_w2c_01",
    updatedAt: now,
  });
  w2c.update(aliceDb.collection("virtual_cards").doc("dir_card_bob"), {
    balance: 850,
    lastTxId: "dir_w2c_01",
    updatedAt: now,
  });
  w2c.set(aliceDb.collection("transactions").doc("dir_w2c_01"), {
    senderId: ALICE_UID,
    recipientId: BOB_UID,
    senderUsername: "alice_v11",
    recipientUsername: "bob_v11",
    senderName: "علياء",
    recipientName: "أحمد",
    amount: 150,
    type: "CARD_PAYMENT",
    method: "DIRECT",
    status: "COMPLETED",
    participantIds: [ALICE_UID, BOB_UID],
    recipientCardId: "dir_card_bob",
    referenceNumber: "DR-W2C001",
    createdAt: now,
  });
  await assertSucceeds(w2c.commit());

  // 3. Admin saves fineHourlyPenalty in system_settings
  await assertSucceeds(
    adminDb.collection("system_settings").doc("bank_policy").set({
      requireReauthForSensitiveOps: true,
      allowBiometricUnlock: true,
      contactlessMaxAmount: 100000,
      fineHourlyPenalty: 100,
      updatedBy: ADMIN_UID,
      updatedAt: now,
    })
  );

  // 4. Fines: Alice submits fine against Bob -> OK; self-fine denied
  await assertSucceeds(
    aliceDb.collection("fines").doc("fine_001").set({
      fineId: "fine_001",
      reporterId: ALICE_UID,
      reporterUsername: "alice_v11",
      reporterName: "علياء",
      defendantId: BOB_UID,
      defendantUsername: "bob_v11",
      defendantName: "أحمد",
      defendantIdNumber: "6101",
      baseAmount: 200,
      description: "مخالفة تأخير في السداد",
      status: "PENDING_REVIEW",
      hourlyPenalty: 100,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("fines").doc("fine_self").set({
      fineId: "fine_self",
      reporterId: ALICE_UID,
      reporterUsername: "alice_v11",
      reporterName: "علياء",
      defendantId: ALICE_UID,
      defendantUsername: "alice_v11",
      defendantName: "علياء",
      baseAmount: 100,
      description: "Self fine",
      status: "PENDING_REVIEW",
      hourlyPenalty: 100,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Third party cannot read Alice/Bob's fine
  await assertFails(charlieDb.collection("fines").doc("fine_001").get());
  // Bob cannot self-approve
  await assertFails(
    bobDb.collection("fines").doc("fine_001").update({
      status: "APPROVED",
      adminId: BOB_UID,
      hourlyPenalty: 100,
      approvedAt: now,
      dueAt,
      updatedAt: now,
    })
  );

  // 5. Admin approves fine_001 with audit log
  const approveBatch = adminDb.batch();
  approveBatch.update(adminDb.collection("fines").doc("fine_001"), {
    status: "APPROVED",
    adminId: ADMIN_UID,
    hourlyPenalty: 100,
    approvedAt: now,
    dueAt,
    updatedAt: now,
  });
  approveBatch.set(adminDb.collection("admin_audit_logs").doc("log_approve_fine"), {
    adminId: ADMIN_UID,
    adminName: "Admin",
    actionType: "APPROVE_FINE",
    targetUserId: BOB_UID,
    targetLabel: "Fine @bob_v11 (200)",
    amount: 200,
    reason: "Approved fine",
    createdAt: now,
  });
  await assertSucceeds(approveBatch.commit());

  // 6. Defendant (Bob) pays fine_001 atomically FROM ACTIVE CARD with 200 base + 100 late penalty = 300
  const payCard = bobDb.batch();
  payCard.update(bobDb.collection("virtual_cards").doc("dir_card_bob"), {
    balance: 550, // 850 - 300
    lastTxId: "fine_001",
    updatedAt: now,
  });
  payCard.update(bobDb.collection("fines").doc("fine_001"), {
    status: "PAID",
    paidAt: now,
    paidAmount: 300,
    paidPenalty: 100,
    paidTxId: "fine_001",
    paidSourceType: "CARD",
    paidCardLastFour: "5678",
    updatedAt: now,
  });
  payCard.set(bobDb.collection("transactions").doc("fine_001"), {
    senderId: BOB_UID,
    recipientId: "SYSTEM",
    senderUsername: "bob_v11",
    recipientUsername: "system",
    senderName: "أحمد",
    recipientName: "Fines Treasury",
    amount: 300,
    type: "FINE_PAYMENT",
    method: "FINE",
    status: "COMPLETED",
    participantIds: [BOB_UID],
    note: "مخالفة (+100 late fee)",
    senderCardId: "dir_card_bob",
    cardLastFour: "5678",
    cardName: "بطاقة أحمد",
    referenceNumber: "FINE_001",
    createdAt: now,
  });
  await assertSucceeds(payCard.commit());

  // Double-payment denied
  await assertFails(
    bobDb.collection("fines").doc("fine_001").update({
      status: "PAID",
      paidAmount: 300,
      updatedAt: now,
    })
  );

  // 7. Submit & approve fine_002, pay FROM WALLET (900 -> 750)
  await assertSucceeds(
    aliceDb.collection("fines").doc("fine_002").set({
      fineId: "fine_002",
      reporterId: ALICE_UID,
      reporterUsername: "alice_v11",
      reporterName: "علياء",
      defendantId: BOB_UID,
      defendantUsername: "bob_v11",
      defendantName: "أحمد",
      baseAmount: 150,
      description: "تأخير تسليم عقد",
      status: "PENDING_REVIEW",
      hourlyPenalty: 100,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("fines").doc("fine_002").update({
      status: "APPROVED",
      adminId: ADMIN_UID,
      hourlyPenalty: 100,
      approvedAt: now,
      dueAt,
      updatedAt: now,
    })
  );
  const payWallet = bobDb.batch();
  payWallet.update(bobDb.collection("users").doc(BOB_UID), {
    balance: 750, // 900 - 150
    lastTransferId: "fine_002",
    updatedAt: now,
  });
  payWallet.update(bobDb.collection("fines").doc("fine_002"), {
    status: "PAID",
    paidAt: now,
    paidAmount: 150,
    paidPenalty: 0,
    paidTxId: "fine_002",
    paidSourceType: "WALLET",
    updatedAt: now,
  });
  payWallet.set(bobDb.collection("transactions").doc("fine_002"), {
    senderId: BOB_UID,
    recipientId: "SYSTEM",
    senderUsername: "bob_v11",
    recipientUsername: "system",
    senderName: "أحمد",
    recipientName: "Fines Treasury",
    amount: 150,
    type: "FINE_PAYMENT",
    method: "FINE",
    status: "COMPLETED",
    participantIds: [BOB_UID],
    note: "تأخير تسليم عقد",
    referenceNumber: "FINE_002",
    createdAt: now,
  });
  await assertSucceeds(payWallet.commit());

  // 8. Admin rejects fine_003 and deletes fine_003
  await assertSucceeds(
    aliceDb.collection("fines").doc("fine_003").set({
      fineId: "fine_003",
      reporterId: ALICE_UID,
      reporterUsername: "alice_v11",
      reporterName: "علياء",
      defendantId: BOB_UID,
      defendantUsername: "bob_v11",
      defendantName: "أحمد",
      baseAmount: 50,
      description: "غرامة مرفوضة",
      status: "PENDING_REVIEW",
      hourlyPenalty: 100,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("fines").doc("fine_003").update({
      status: "REJECTED",
      adminId: ADMIN_UID,
      adminNote: "غير مبررة",
      updatedAt: now,
    })
  );
  await assertSucceeds(adminDb.collection("fines").doc("fine_003").delete());
  await assertSucceeds(adminDb.collection("card_directory").doc("dir_card_bob").delete());
});





