const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";
const ADMIN_UID = "admin_uid_789";
const ADMIN_EMAIL = "spoustaml@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function allDisabledServices() {
  return {
    nfcScan: false,
    excelImport: false,
    excelExport: false,
    databaseEdit: false,
    manualLookup: false,
    fullHistory: false,
  };
}

function allEnabledServices() {
  return {
    nfcScan: true,
    excelImport: true,
    excelExport: true,
    databaseEdit: true,
    manualLookup: true,
    fullHistory: true,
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: cannot read or write /users or /app_config or /admins", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").where("userId", "==", ALICE_UID).get());
  await assertFails(unauthDb.collection("app_config").doc("service_policy").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice Nováková",
      email: "alice@example.com",
      organization: "BDS",
      phone: "",
      accountStatus: "pending",
      role: "user",
      services: allDisabledServices(),
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Authenticated user: valid registration creation, own query, and contact update succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice Nováková",
      email: "alice@example.com",
      organization: "BDS Provoz",
      phone: "+420 777 123 456",
      accountStatus: "pending",
      role: "user",
      services: allDisabledServices(),
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(aliceDb.collection("users").where("userId", "==", ALICE_UID).get());

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      fullName: "Alice Svobodová",
      organization: "BDS Servis",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Security bounds: user cannot self-approve, escalate role, unlock services, inject ghost fields, or spoof timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 2000);

  // Self-approve on create fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice",
      email: "alice@example.com",
      organization: "",
      phone: "",
      accountStatus: "approved",
      role: "user",
      services: allDisabledServices(),
      createdAt: now,
      updatedAt: now,
    })
  );

  // Role escalation on create fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice",
      email: "alice@example.com",
      organization: "",
      phone: "",
      accountStatus: "pending",
      role: "admin",
      services: allDisabledServices(),
      createdAt: now,
      updatedAt: now,
    })
  );

  // Services unlocked on create fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice",
      email: "alice@example.com",
      organization: "",
      phone: "",
      accountStatus: "pending",
      role: "user",
      services: allEnabledServices(),
      createdAt: now,
      updatedAt: now,
    })
  );

  // Ghost field ("id") fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      id: ALICE_UID,
      userId: ALICE_UID,
      fullName: "Alice",
      email: "alice@example.com",
      organization: "",
      phone: "",
      accountStatus: "pending",
      role: "user",
      services: allDisabledServices(),
      createdAt: now,
      updatedAt: now,
    })
  );

  // Future timestamp fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice",
      email: "alice@example.com",
      organization: "",
      phone: "",
      accountStatus: "pending",
      role: "user",
      services: allDisabledServices(),
      createdAt: new Date(Date.now() + 60000),
      updatedAt: now,
    })
  );

  // Valid create, then test privilege escalation on update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice",
      email: "alice@example.com",
      organization: "",
      phone: "",
      accountStatus: "pending",
      role: "user",
      services: allDisabledServices(),
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      accountStatus: "approved",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      services: allEnabledServices(),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation & email spoofing attack must fail", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const past = new Date(Date.now() - 10000);
    await db.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      fullName: "Bob Dvořák",
      email: "bob@example.com",
      organization: "Externí",
      phone: "",
      accountStatus: "pending",
      role: "user",
      services: allDisabledServices(),
      createdAt: past,
      updatedAt: past,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).update({
      fullName: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Spoofed admin email with email_verified: false must fail
  const spoofedAdminDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();

  await assertFails(spoofedAdminDb.collection("users").get());
  await assertFails(spoofedAdminDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    spoofedAdminDb.collection("app_config").doc("service_policy").set({
      openAccessInitialBuild: false,
      requireRegNfcScan: true,
      requireRegExcelImport: true,
      requireRegExcelExport: true,
      requireRegDatabaseEdit: true,
      requireRegManualLookup: true,
      requireRegFullHistory: true,
      updatedBy: "spoof_uid",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Verified bootstrapped admin: can list users, approve user services, and update global service policy", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const past = new Date(Date.now() - 10000);
    await db.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      fullName: "Bob Dvořák",
      email: "bob@example.com",
      organization: "BDS",
      phone: "",
      accountStatus: "pending",
      role: "user",
      services: allDisabledServices(),
      createdAt: past,
      updatedAt: past,
    });
  });

  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  await assertSucceeds(adminDb.collection("users").get());
  await assertSucceeds(
    adminDb.collection("users").doc(BOB_UID).update({
      accountStatus: "approved",
      services: allEnabledServices(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    adminDb.collection("app_config").doc("service_policy").set({
      openAccessInitialBuild: true,
      requireRegNfcScan: false,
      requireRegExcelImport: false,
      requireRegExcelExport: false,
      requireRegDatabaseEdit: false,
      requireRegManualLookup: false,
      requireRegFullHistory: false,
      updatedBy: ADMIN_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();

  // Signed-in regular user can read service_policy, cannot modify it
  await assertSucceeds(bobDb.collection("app_config").doc("service_policy").get());
  await assertFails(
    bobDb.collection("app_config").doc("service_policy").update({
      openAccessInitialBuild: false,
      updatedBy: BOB_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Admin can delete user registration from database
  await assertSucceeds(adminDb.collection("users").doc(BOB_UID).delete());
});

test("User can withdraw own pending registration, but suspended user cannot delete own suspension", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const past = new Date(Date.now() - 10000);
    await db.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice Nováková",
      email: "alice@example.com",
      organization: "BDS",
      phone: "",
      accountStatus: "pending",
      role: "user",
      services: allDisabledServices(),
      createdAt: past,
      updatedAt: past,
    });
    await db.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      fullName: "Bob Dvořák",
      email: "bob@example.com",
      organization: "BDS",
      phone: "",
      accountStatus: "suspended",
      role: "user",
      services: allDisabledServices(),
      createdAt: past,
      updatedAt: past,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).delete());
  await assertFails(bobDb.collection("users").doc(BOB_UID).delete());
});

test("Shared BDS portal collections: cipy & obyvatele require auth, support merge updates, and protect obyvatele from client writes", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("obyvatele").doc("857-BYT-21").set({
      bytId: "857-BYT-21",
      cp: "857",
      prostor: "Byt 21",
      typProstoru: "byt",
      cisloProstoru: 21,
      uzivatel: "Jan Novák",
      vztah: "družstevník",
      podlazi: 3,
      telefon: "+420777111222",
      dalsiTelefony: [],
      email: "jan@novak.cz",
      pocetOsob: 2,
    });
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("obyvatele").doc("857-BYT-21").get());
  await assertFails(unauthDb.collection("cipy").get());

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  await assertSucceeds(aliceDb.collection("obyvatele").doc("857-BYT-21").get());
  await assertFails(
    aliceDb.collection("obyvatele").doc("857-BYT-21").update({ telefon: "+420000000000" })
  );

  await assertSucceeds(
    aliceDb.collection("cipy").doc("24853086").set(
      {
        kartaCislo: "24853086",
        systemId: 10,
        bytId: "857-BYT-21",
        cp: "857",
        puvodniOznaceni: "BYT 21",
        kategorie: "byt",
        aktivni: true,
        platnostOd: "2026-01-01",
        platnostDo: "",
        poznamka: "",
        revizeNutna: false,
        updatedAt: new Date(Date.now() - 1000),
      },
      { merge: true }
    )
  );

  await assertSucceeds(
    aliceDb
      .collection("cipy")
      .where("bytId", "==", "857-BYT-21")
      .where("aktivni", "==", true)
      .get()
  );

  await assertSucceeds(
    aliceDb.collection("cipy").doc("24853086").update({
      aktivni: false,
      puvodniOznaceni: "deaktivován",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    aliceDb.collection("cipy").doc("24853086").update({
      kategorie: "ostatni",
      bytId: null,
      cp: "UNI",
      aktivni: true,
      puvodniOznaceni: "KOČÁRKÁRNA",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  await assertFails(
    aliceDb.collection("cipy").doc("24853086").update({
      kategorie: "neplatna_kategorie",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Regular user cannot delete cipy doc; admin can
  await assertFails(aliceDb.collection("cipy").doc("24853086").delete());

  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  await assertSucceeds(adminDb.collection("cipy").doc("24853086").delete());
});

test("Shared BDS portal collections: nastaveni read-only and predavaci_protokoly create-only for signed-in users", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("nastaveni").doc("predavaci_formular").set({
      nazev: "Protokol o předání přístupového čipu",
      hlavickaOrganizace: "BD Svornost",
    });
    await db.collection("nastaveni").doc("infocip_verze").set({
      versionCode: 42,
      versionName: "1.0.42",
      apkUrl: "https://github.com/spoustaml/bds-infocip-dist/releases/latest/download/bds-infocip.apk",
    });
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertSucceeds(unauthDb.collection("nastaveni").doc("infocip_verze").get());
  await assertFails(unauthDb.collection("nastaveni").doc("predavaci_formular").get());
  await assertFails(
    unauthDb.collection("nastaveni").doc("infocip_verze").update({ versionCode: 999 })
  );

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();

  await assertSucceeds(aliceDb.collection("nastaveni").doc("predavaci_formular").get());
  await assertSucceeds(aliceDb.collection("nastaveni").doc("infocip_verze").get());
  await assertFails(
    aliceDb.collection("nastaveni").doc("predavaci_formular").update({ nazev: "Hacked" })
  );
  await assertFails(
    aliceDb.collection("nastaveni").doc("infocip_verze").update({ versionCode: 999 })
  );

  await assertSucceeds(
    aliceDb.collection("predavaci_protokoly").doc("prot_1").set({
      nazevProtokolu: "Protokol o předání přístupového čipu",
      bytId: "857-BYT-21",
      cp: "857",
      prostor: "Byt 21",
      uzivatel: "Jan Novák",
      emailPrijemce: "jan@novak.cz",
      predaneCipy: ["24853086"],
      typUkonu: "predani",
      poznamka: "",
      odeslanoZ: "BDS INFO čip",
      datumOdeslani: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    aliceDb.collection("predavaci_protokoly").doc("prot_1").update({ poznamka: "Upraveno" })
  );
  await assertFails(aliceDb.collection("predavaci_protokoly").doc("prot_1").delete());
});
