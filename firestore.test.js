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
const ALLOWED_EMAIL = "aksanmonteiro97@smk.belajar.id";
const ALICE_TOKEN = { email: ALLOWED_EMAIL, email_verified: true };
const BOB_TOKEN = { email: "bob@example.com", email_verified: true };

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

function pastDate(offsetMs = 5000) {
  return new Date(Date.now() - offsetMs);
}

test("Unauthenticated user cannot read or write any Dompet subcollection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate();

  await assertFails(db.collection(`users/${ALICE_UID}/accounts`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/transactions`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/categories`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/recurring`).get());
  await assertFails(db.doc(`users/${ALICE_UID}/settings/preferences`).get());
  await assertFails(
    db.doc(`users/${ALICE_UID}/settings/preferences`).set({
      allowNegative: false,
      initialized: true,
      schemaVersion: 2,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's data", async () => {
  const ts = pastDate(10000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb.doc(`users/${ALICE_UID}/accounts/a-bca`).set({
      type: "bank",
      name: "BCA",
      initialBalance: 1000000,
      adminFee: 15000,
      interestRate: 0,
      interestPeriod: "monthly",
      archived: false,
      lastAdminMonth: "2026-12",
      lastInterestMonth: "2026-12",
      lastInterestDate: "2026-12-30",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID, BOB_TOKEN).firestore();
  await assertFails(bobDb.collection(`users/${ALICE_UID}/accounts`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/accounts/a-bca`).get());
  await assertFails(
    bobDb.doc(`users/${ALICE_UID}/accounts/a-bca`).update({
      name: "Hacked",
      updatedAt: pastDate(),
    })
  );
  await assertFails(bobDb.doc(`users/${ALICE_UID}/accounts/a-bca`).delete());
});

test("Email allowlist blocks non-allowlisted and unverified accounts", async () => {
  const ts = pastDate(5000);
  const outsiderDb = testEnv.authenticatedContext(BOB_UID, BOB_TOKEN).firestore();
  await assertFails(outsiderDb.collection(`users/${BOB_UID}/accounts`).get());
  await assertFails(
    outsiderDb.doc(`users/${BOB_UID}/settings/preferences`).set({
      allowNegative: false,
      initialized: true,
      schemaVersion: 3,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const unverifiedDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALLOWED_EMAIL, email_verified: false })
    .firestore();
  await assertFails(unverifiedDb.collection(`users/${ALICE_UID}/accounts`).get());

  const mixedCaseDb = testEnv
    .authenticatedContext(ALICE_UID, { email: "AksanMonteiro97@SMK.belajar.id", email_verified: true })
    .firestore();
  await assertSucceeds(mixedCaseDb.collection(`users/${ALICE_UID}/accounts`).get());

  const yogiDb = testEnv
    .authenticatedContext("yogi_789", { email: "yogirananto@gmail.com", email_verified: true })
    .firestore();
  await assertSucceeds(yogiDb.collection("users/yogi_789/accounts").get());
  await assertFails(yogiDb.collection(`users/${ALICE_UID}/accounts`).get());
});

test("Owner can manage settings with immutable createdAt", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID, ALICE_TOKEN).firestore();
  const created = pastDate(10000);
  const ref = db.doc(`users/${ALICE_UID}/settings/preferences`);

  await assertSucceeds(
    ref.set({
      allowNegative: false,
      initialized: true,
      schemaVersion: 2,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    ref.update({
      allowNegative: true,
      updatedAt: pastDate(1000),
    })
  );

  await assertSucceeds(
    ref.update({
      showDecimals: true,
      schemaVersion: 3,
      updatedAt: pastDate(750),
    })
  );

  await assertFails(
    ref.update({
      schemaVersion: 4,
      updatedAt: pastDate(600),
    })
  );

  await assertFails(
    ref.update({
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );

  await assertFails(
    ref.update({
      isAdmin: true,
      updatedAt: pastDate(500),
    })
  );
});

test("Owner can create, list, update, and reject invalid accounts", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID, ALICE_TOKEN).firestore();
  const created = pastDate(10000);
  const col = db.collection(`users/${ALICE_UID}/accounts`);

  await assertSucceeds(col.get()); // empty collection list succeeds

  await assertSucceeds(
    col.doc("a-bca").set({
      type: "bank",
      name: "BCA",
      initialBalance: 1000000,
      adminFee: 15000,
      interestRate: 0.5,
      interestPeriod: "monthly",
      archived: false,
      lastAdminMonth: "2026-12",
      lastInterestMonth: "2026-12",
      lastInterestDate: "2026-12-30",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    col.doc("a-bca").update({
      name: "BCA Utama",
      archived: true,
      archivedAt: "2026-12-30T10:00:00Z",
      updatedAt: pastDate(1000),
    })
  );

  // E-wallet with interest (e.g., GoPay Tabungan / OVO Nabung) with daily_monthly_28 & PPh toggle
  await assertSucceeds(
    col.doc("a-ovo-nabung").set({
      type: "ewallet",
      name: "OVO Nabung",
      initialBalance: 500000000,
      adminFee: 0,
      interestRate: 0.013699,
      interestPeriod: "daily_monthly_28",
      accruedInterest: 12545,
      taxWithheld: true,
      archived: false,
      lastAdminMonth: "2026-12",
      lastInterestMonth: "2026-12",
      lastInterestDate: "2026-12-30",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Negative accruedInterest rejected
  await assertFails(
    col.doc("a-neg-accrued").set({
      type: "ewallet",
      name: "BadAccrued",
      initialBalance: 0,
      adminFee: 0,
      interestRate: 0.01,
      interestPeriod: "daily_monthly_28",
      accruedInterest: -1,
      archived: false,
      lastAdminMonth: "2026-12",
      lastInterestMonth: "2026-12",
      lastInterestDate: "2026-12-30",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Ghost field & extra id rejected
  await assertFails(
    col.doc("a-bad").set({
      id: "a-bad",
      type: "cash",
      name: "Cash",
      initialBalance: 0,
      adminFee: 0,
      interestRate: 0,
      interestPeriod: "monthly",
      archived: false,
      lastAdminMonth: "2026-12",
      lastInterestMonth: "2026-12",
      lastInterestDate: "2026-12-30",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Invalid interest rate > 100 rejected
  await assertFails(
    col.doc("a-rate").set({
      type: "bank",
      name: "HighRate",
      initialBalance: 0,
      adminFee: 0,
      interestRate: 150,
      interestPeriod: "monthly",
      archived: false,
      lastAdminMonth: "2026-12",
      lastInterestMonth: "2026-12",
      lastInterestDate: "2026-12-30",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Future timestamp rejected
  await assertFails(
    col.doc("a-future").set({
      type: "cash",
      name: "Future",
      initialBalance: 0,
      adminFee: 0,
      interestRate: 0,
      interestPeriod: "monthly",
      archived: false,
      lastAdminMonth: "2026-12",
      lastInterestMonth: "2026-12",
      lastInterestDate: "2026-12-30",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Categories enforce immutable systemCategory flag", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID, ALICE_TOKEN).firestore();
  const created = pastDate(10000);
  const col = db.collection(`users/${ALICE_UID}/categories`);

  await assertSucceeds(
    col.doc("sys-out-biaya-admin").set({
      name: "Biaya Admin",
      type: "out",
      systemCategory: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertFails(
    col.doc("sys-out-biaya-admin").update({
      systemCategory: false,
      updatedAt: pastDate(1000),
    })
  );

  // Deleting system category must be rejected
  await assertFails(col.doc("sys-out-biaya-admin").delete());
});

test("Transactions enforce strict in/out vs transfer field separation", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID, ALICE_TOKEN).firestore();
  const created = pastDate(10000);
  const col = db.collection(`users/${ALICE_UID}/transactions`);

  // Valid expense
  await assertSucceeds(
    col.doc("tx-out-1").set({
      type: "out",
      amount: 85000,
      date: "2026-12-30",
      note: "Makan siang",
      categoryId: "c-makan",
      accountId: "a-gopay",
      adjustment: false,
      createdAtIso: "2026-12-30T10:00:00Z",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid transfer
  await assertSucceeds(
    col.doc("tx-tr-1").set({
      type: "transfer",
      amount: 100000,
      date: "2026-12-30",
      note: "Top up",
      fromAccountId: "a-bca",
      toAccountId: "a-gopay",
      fee: 2500,
      adjustment: false,
      createdAtIso: "2026-12-30T10:05:00Z",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject transfer to same account
  await assertFails(
    col.doc("tx-tr-same").set({
      type: "transfer",
      amount: 100000,
      date: "2026-12-30",
      note: "Invalid",
      fromAccountId: "a-bca",
      toAccountId: "a-bca",
      fee: 0,
      adjustment: false,
      createdAtIso: "2026-12-30T10:05:00Z",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject orphan transfer fields on expense
  await assertFails(
    col.doc("tx-orphan").set({
      type: "out",
      amount: 50000,
      date: "2026-12-30",
      note: "Orphan",
      categoryId: "c-makan",
      accountId: "a-gopay",
      fromAccountId: "a-bca",
      adjustment: false,
      createdAtIso: "2026-12-30T10:05:00Z",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject zero/negative amount
  await assertFails(
    col.doc("tx-zero").set({
      type: "out",
      amount: 0,
      date: "2026-12-30",
      note: "",
      categoryId: "c-makan",
      accountId: "a-gopay",
      adjustment: false,
      createdAtIso: "2026-12-30T10:05:00Z",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject orphan fee on non-transfer
  await assertFails(
    col.doc("tx-fee-on-out").set({
      type: "out",
      amount: 10000,
      fee: 2500,
      date: "2026-12-30",
      note: "Invalid fee",
      categoryId: "c-makan",
      accountId: "a-gopay",
      adjustment: false,
      createdAtIso: "2026-12-30T10:05:00Z",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject impossible month/day date
  await assertFails(
    col.doc("tx-bad-date").set({
      type: "out",
      amount: 10000,
      date: "2026-13-45",
      note: "Bad date",
      categoryId: "c-makan",
      accountId: "a-gopay",
      adjustment: false,
      createdAtIso: "2026-12-30T10:05:00Z",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject amount exceeding safe ledger cap
  await assertFails(
    col.doc("tx-huge").set({
      type: "in",
      amount: 9000000000000001,
      date: "2026-12-30",
      note: "Too big",
      categoryId: "c-gaji",
      accountId: "a-bca",
      adjustment: false,
      createdAtIso: "2026-12-30T10:05:00Z",
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Recurring rules validate frequency, date, and amount", async () => {
  const db = testEnv.authenticatedContext(ALICE_UID, ALICE_TOKEN).firestore();
  const created = pastDate(10000);
  const col = db.collection(`users/${ALICE_UID}/recurring`);

  await assertSucceeds(
    col.doc("rec-1").set({
      txType: "out",
      amount: 54000,
      categoryId: "c-belanja",
      accountId: "a-bca",
      note: "Langganan streaming",
      frequency: "monthly",
      nextDate: "2026-12-30",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    col.doc("rec-1").update({
      nextDate: "2027-01-30",
      lastProcessed: "2026-12-30",
      updatedAt: pastDate(1000),
    })
  );

  await assertFails(
    col.doc("rec-bad").set({
      txType: "transfer",
      amount: 54000,
      categoryId: "c-belanja",
      accountId: "a-bca",
      note: "Bad type",
      frequency: "monthly",
      nextDate: "2026-12-30",
      active: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid installment rule with tenor
  await assertSucceeds(
    col.doc("rec-cicilan").set({
      txType: "out",
      amount: 500000,
      categoryId: "c-belanja",
      accountId: "a-bca",
      note: "Cicilan laptop",
      frequency: "monthly",
      nextDate: "2027-01-01",
      active: true,
      totalCount: 12,
      completedCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject completedCount > totalCount
  await assertFails(
    col.doc("rec-cicilan-bad").set({
      txType: "out",
      amount: 500000,
      categoryId: "c-belanja",
      accountId: "a-bca",
      note: "Overflow progress",
      frequency: "monthly",
      nextDate: "2027-01-01",
      active: true,
      totalCount: 12,
      completedCount: 13,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject totalCount > 600
  await assertFails(
    col.doc("rec-cicilan-huge").set({
      txType: "out",
      amount: 500000,
      categoryId: "c-belanja",
      accountId: "a-bca",
      note: "Too long",
      frequency: "monthly",
      nextDate: "2027-01-01",
      active: true,
      totalCount: 601,
      completedCount: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
});
