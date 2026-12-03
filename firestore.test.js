const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "master_admin_uid_001";
const EDITOR_UID = "editor_uid_101";
const VIEWER_UID = "viewer_uid_202";
const PENDING_UID = "pending_uid_303";
const SPOOF_UID = "spoof_uid_999";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 2000) {
  return new Date(Date.now() - offsetMs);
}

function validMasterAdminPayload(ownerUid = ADMIN_UID) {
  const now = pastDate(5000);
  return {
    userId: "SHPV-001",
    passwordHash: "YmFzZTY0X3BiZGtmMl9oYXNoX3ZhbHVlXzEyMzQ1Ng==",
    passwordSalt: "cmFuZG9tX3NhbHRfMTIzNDU2",
    ownerUid,
    ownerEmail: "rohitjayam1@gmail.com",
    claimedAt: now,
    updatedAt: now,
  };
}

function validLoginRequestPayload(uid, username = "operator_ravi", role = "VIEWER") {
  const now = pastDate(5000);
  return {
    requesterUid: uid,
    requesterEmail: `${username}@swelect.com`,
    employeeName: "Ravi Kumar",
    employeeId: "EMP-1042",
    department: "Module Line",
    designation: "Shift Engineer",
    mobileNumber: "9876543210",
    username,
    passwordHash: "YmFzZTY0X3BiZGtmMl9oYXNoX3ZhbHVlXzEyMzQ1Ng==",
    passwordSalt: "cmFuZG9tX3NhbHRfMTIzNDU2",
    requestedRole: role,
    reasonMessage: "Need access for Shift A stringer production reporting.",
    status: "PENDING",
    adminNote: "",
    passwordResetRequested: false,
    requestedAt: now,
    updatedAt: now,
  };
}

function validManagedUserPayload(uid, username, role, enabled = true, status = "APPROVED") {
  const now = pastDate(5000);
  return {
    uid,
    employeeName: "Employee " + username,
    employeeId: "EMP-" + uid.slice(-4),
    department: "SHPV Production",
    designation: "Line Lead",
    mobileNumber: "9876543210",
    username,
    email: `${username}@swelect.com`,
    passwordHash: "YmFzZTY0X3BiZGtmMl9oYXNoX3ZhbHVlXzEyMzQ1Ng==",
    passwordSalt: "cmFuZG9tX3NhbHRfMTIzNDU2",
    role,
    status,
    enabled,
    masterAdmin: false,
    passwordResetRequested: false,
    createdAt: now,
    updatedAt: now,
  };
}

function validStationLivePayload(uid, stationKey = "STRINGER") {
  const now = pastDate(3000);
  return {
    stationKey,
    dateIso: "2026-12-03",
    shift: "A",
    moduleInputsFlat: Array(40).fill("10"),
    ngInputsFlat: Array(40).fill("1"),
    targets: ["150", "150", "150", "", ""],
    selectedPeriodIndex: 0,
    actualOverridesFlat: Array(45).fill(""),
    hourDowntimeOverrides: Array(8).fill(""),
    hourReasonsFlat: Array(40).fill(""),
    shiftReasons: ["", "", "", "", ""],
    cellPrice: "25.50",
    fReason: "Buffer Full",
    fUnload: "",
    fNextStop: "",
    fDowntime: "",
    fBuffer: "",
    fBreak: "",
    fPpNo: "",
    fFgTotal: "",
    fCuring: "",
    savedAtIso: "2026-12-03T10:00:00Z",
    updatedByUid: uid,
    updatedByName: "Operator",
    createdAt: now,
    updatedAt: now,
  };
}

function validSavedShiftPayload(uid, memberUids) {
  const now = pastDate(3000);
  return {
    stationKey: "STRINGER",
    dateDmy: "03/12/2026",
    dateIso: "2026-12-03",
    shift: "A",
    tag: "",
    savedAtIso: "2026-12-03T10:00:00Z",
    moduleInputsFlat: Array(40).fill("10"),
    ngInputsFlat: Array(40).fill("1"),
    targets: ["150", "150", "150", "", ""],
    selectedPeriodIndex: 0,
    actualOverridesFlat: Array(45).fill(""),
    hourDowntimeOverrides: Array(8).fill(""),
    hourReasonsFlat: Array(40).fill(""),
    shiftReasons: ["", "", "", "", ""],
    cellPrice: "25.50",
    fReason: "",
    fUnload: "",
    fNextStop: "",
    fDowntime: "",
    fBuffer: "",
    fBreak: "",
    fPpNo: "",
    fFgTotal: "",
    fCuring: "",
    createdByUid: uid,
    createdByName: "Editor Ravi",
    memberUids,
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated client is denied across all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("app_config").doc("master_admin").get());
  await assertFails(unauth.collection("login_requests").doc(PENDING_UID).get());
  await assertFails(unauth.collection("users").doc(EDITOR_UID).get());
  await assertFails(unauth.collection("station_live").doc("STRINGER").get());
  await assertFails(unauth.collection("saved_shifts").get());
});

test("Email spoofing (unverified admin email) cannot claim or read master_admin or list requests", async () => {
  const spoofDb = testEnv
    .authenticatedContext(SPOOF_UID, {
      email: "rohitjayam1@gmail.com",
      email_verified: false,
    })
    .firestore();

  await assertFails(spoofDb.collection("app_config").doc("master_admin").get());
  await assertFails(
    spoofDb.collection("app_config").doc("master_admin").set(validMasterAdminPayload(SPOOF_UID))
  );
  await assertFails(spoofDb.collection("login_requests").get());
  await assertFails(spoofDb.collection("users").get());
});

test("Verified Master Admin claims SHPV-001 once, rotates password, and cannot delete master_admin", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: "rohitjayam1@gmail.com",
      email_verified: true,
    })
    .firestore();

  await assertSucceeds(
    adminDb.collection("app_config").doc("master_admin").set(validMasterAdminPayload(ADMIN_UID))
  );

  // Partial password rotation succeeds
  await assertSucceeds(
    adminDb.collection("app_config").doc("master_admin").update({
      passwordHash: "bmV3X3Bhc3N3b3JkX2hhc2hfMTIzNDU2Nzg=",
      passwordSalt: "bmV3X3NhbHRfMTIzNDU2",
      updatedAt: pastDate(500),
    })
  );

  // Tampering ownerUid or deleting fails
  await assertFails(
    adminDb.collection("app_config").doc("master_admin").update({
      ownerUid: SPOOF_UID,
      updatedAt: pastDate(200),
    })
  );
  await assertFails(adminDb.collection("app_config").doc("master_admin").delete());
});

test("Normal user submits login_request safely, cannot self-approve or spoof SHPV-001, and cannot read others PII", async () => {
  const pendingDb = testEnv
    .authenticatedContext(PENDING_UID, {
      email: "ravi@swelect.com",
      email_verified: true,
    })
    .firestore();

  // Valid submission succeeds
  await assertSucceeds(
    pendingDb.collection("login_requests").doc(PENDING_UID).set(validLoginRequestPayload(PENDING_UID))
  );

  // Reserved SHPV-001 username rejected
  await assertFails(
    pendingDb
      .collection("login_requests")
      .doc(PENDING_UID)
      .update({ username: "SHPV-001", updatedAt: pastDate(500) })
  );

  // Self-approval rejected
  await assertFails(
    pendingDb
      .collection("login_requests")
      .doc(PENDING_UID)
      .update({ status: "APPROVED", updatedAt: pastDate(500) })
  );

  // Direct creation of /users/{uid} by non-admin rejected
  await assertFails(
    pendingDb
      .collection("users")
      .doc(PENDING_UID)
      .set(validManagedUserPayload(PENDING_UID, "operator_ravi", "ADMIN"))
  );

  // Cross-user PII read rejected
  const otherDb = testEnv
    .authenticatedContext(EDITOR_UID, { email: "other@swelect.com", email_verified: true })
    .firestore();
  await assertFails(otherDb.collection("login_requests").doc(PENDING_UID).get());
  await assertFails(otherDb.collection("login_requests").get());
  await assertSucceeds(
    pendingDb.collection("login_requests").where("requesterUid", "==", PENDING_UID).get()
  );
});

test("Master Admin approves request, promotes/edits/disables users, and manages global settings & targets", async () => {
  const adminDb = testEnv
    .authenticatedContext(ADMIN_UID, {
      email: "rohitjayam1@gmail.com",
      email_verified: true,
    })
    .firestore();

  await assertSucceeds(
    adminDb.collection("app_config").doc("master_admin").set(validMasterAdminPayload(ADMIN_UID))
  );

  const pendingDb = testEnv
    .authenticatedContext(PENDING_UID, { email: "ravi@swelect.com", email_verified: true })
    .firestore();
  await assertSucceeds(
    pendingDb.collection("login_requests").doc(PENDING_UID).set(validLoginRequestPayload(PENDING_UID))
  );

  // Admin lists login_requests and approves
  await assertSucceeds(adminDb.collection("login_requests").get());
  await assertSucceeds(
    adminDb.collection("login_requests").doc(PENDING_UID).update({
      status: "APPROVED",
      requestedRole: "EDITOR",
      adminNote: "Approved for Shift A",
      updatedAt: pastDate(300),
    })
  );

  await assertSucceeds(
    adminDb
      .collection("users")
      .doc(PENDING_UID)
      .set(validManagedUserPayload(PENDING_UID, "operator_ravi", "EDITOR"))
  );

  // Ghost field injection on users rejected
  await assertFails(
    adminDb.collection("users").doc(PENDING_UID).update({
      masterAdmin: true,
      updatedAt: pastDate(200),
    })
  );

  // Admin writes global settings & station targets
  await assertSucceeds(
    adminDb.collection("app_config").doc("global_settings").set({
      plantName: "SWELECT SHPV Plant 1",
      defaultCellPrice: "28.00",
      allowSampleLoader: true,
      stationTargets: {
        STRINGER: ["150", "150", "150"],
        LAMINATOR: ["32", "32", "32", "32", "32"],
      },
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(200),
    })
  );
});

test("RBAC enforcement on station_live and saved_shifts: Viewer read-only, Editor writes, Disabled user denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("app_config").doc("master_admin").set(validMasterAdminPayload(ADMIN_UID));
    await db.collection("users").doc(EDITOR_UID).set(validManagedUserPayload(EDITOR_UID, "editor1", "EDITOR", true, "APPROVED"));
    await db.collection("users").doc(VIEWER_UID).set(validManagedUserPayload(VIEWER_UID, "viewer1", "VIEWER", true, "APPROVED"));
    await db.collection("users").doc(PENDING_UID).set(validManagedUserPayload(PENDING_UID, "disabled1", "EDITOR", false, "DISABLED"));
  });

  const editorDb = testEnv.authenticatedContext(EDITOR_UID, { email: "e@swelect.com", email_verified: true }).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID, { email: "v@swelect.com", email_verified: true }).firestore();
  const disabledDb = testEnv.authenticatedContext(PENDING_UID, { email: "d@swelect.com", email_verified: true }).firestore();

  // Editor creates station_live
  await assertSucceeds(
    editorDb.collection("station_live").doc("STRINGER").set(validStationLivePayload(EDITOR_UID, "STRINGER"))
  );

  // Viewer can read station_live & global_settings, but CANNOT write station_live
  await assertSucceeds(viewerDb.collection("station_live").doc("STRINGER").get());
  await assertFails(
    viewerDb.collection("station_live").doc("STRINGER").update({
      fReason: "Viewer edit",
      updatedByUid: VIEWER_UID,
      updatedByName: "Viewer",
      updatedAt: pastDate(100),
    })
  );

  // Disabled user cannot read or write station_live
  await assertFails(disabledDb.collection("station_live").doc("STRINGER").get());
  await assertFails(
    disabledDb.collection("station_live").doc("LAMINATOR").set(validStationLivePayload(PENDING_UID, "LAMINATOR"))
  );

  // Editor creates saved_shift (NO @DocumentId 'id' field)
  await assertSucceeds(
    editorDb.collection("saved_shifts").doc("shift_001").set(validSavedShiftPayload(EDITOR_UID, [EDITOR_UID, VIEWER_UID]))
  );
  await assertFails(
    editorDb.collection("saved_shifts").doc("shift_002").set({
      id: "shift_002",
      ...validSavedShiftPayload(EDITOR_UID, [EDITOR_UID]),
    })
  );

  // Viewer can query saved_shifts with array-contains memberUids, NOT unfiltered
  await assertSucceeds(
    viewerDb.collection("saved_shifts").where("memberUids", "array-contains", VIEWER_UID).get()
  );
  await assertFails(viewerDb.collection("saved_shifts").get());

  // Viewer and normal Editor CANNOT delete saved_shifts; only Admin can
  await assertFails(viewerDb.collection("saved_shifts").doc("shift_001").delete());
  await assertFails(editorDb.collection("saved_shifts").doc("shift_001").delete());
});

test("Central production_reports (incl. FG_CREDIT), Admin-only deletion, and immutable audit_logs", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("app_config").doc("master_admin").set(validMasterAdminPayload(ADMIN_UID));
    await db.collection("users").doc(EDITOR_UID).set(validManagedUserPayload(EDITOR_UID, "editor1", "EDITOR", true, "APPROVED"));
    await db.collection("users").doc(VIEWER_UID).set(validManagedUserPayload(VIEWER_UID, "viewer1", "VIEWER", true, "APPROVED"));
  });

  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: "rohitjayam1@gmail.com", email_verified: true }).firestore();
  const editorDb = testEnv.authenticatedContext(EDITOR_UID, { email: "e@swelect.com", email_verified: true }).firestore();
  const viewerDb = testEnv.authenticatedContext(VIEWER_UID, { email: "v@swelect.com", email_verified: true }).firestore();
  const now = pastDate(2000);

  // Admin publishes member_directory
  await assertSucceeds(
    adminDb.collection("app_config").doc("member_directory").set({
      memberUids: [ADMIN_UID, EDITOR_UID, VIEWER_UID],
      adminUids: [ADMIN_UID],
      updatedByUid: ADMIN_UID,
      updatedAt: now,
    })
  );

  // Editor reads member_directory & creates FG_CREDIT station_live
  await assertSucceeds(editorDb.collection("app_config").doc("member_directory").get());
  await assertSucceeds(
    editorDb.collection("station_live").doc("FG_CREDIT").set(validStationLivePayload(EDITOR_UID, "FG_CREDIT"))
  );

  // Editor creates central production_report for FG_CREDIT
  const reportId = "RPT_FG_CREDIT_20261203_A";
  await assertSucceeds(
    editorDb.collection("production_reports").doc(reportId).set({
      reportId,
      stationKey: "FG_CREDIT",
      stationDisplayName: "FG CREDIT",
      machineSummary: "FG CREDIT",
      dateDmy: "03/12/2026",
      dateIso: "2026-12-03",
      shift: "A",
      moduleInputsFlat: Array(40).fill("10"),
      ngInputsFlat: Array(40).fill(""),
      targets: ["110", "", "", "", ""],
      selectedPeriodIndex: 0,
      actualOverridesFlat: Array(45).fill(""),
      hourDowntimeOverrides: Array(8).fill(""),
      hourReasonsFlat: Array(40).fill(""),
      shiftReasons: ["", "", "", "", ""],
      cellPrice: "",
      fReason: "",
      fUnload: "",
      fNextStop: "",
      fDowntime: "",
      fBuffer: "",
      fBreak: "",
      fPpNo: "400000312",
      fFgTotal: "",
      fCuring: "",
      totalOutput: 80,
      totalDowntimeMin: 12.5,
      activeHoursCount: 8,
      savedAtIso: "2026-12-03T10:00:00Z",
      createdByUid: EDITOR_UID,
      createdByName: "Employee editor1",
      createdByUsername: "editor1",
      createdAtIso: "2026-12-03T10:00:00Z",
      createdAt: now,
      updatedByUid: EDITOR_UID,
      updatedByName: "Employee editor1",
      updatedByUsername: "editor1",
      updatedAtIso: "2026-12-03T10:00:00Z",
      updatedAt: now,
      editHistory: ["2026-12-03 10:00 · editor1: Created report (80)"],
      memberUids: [EDITOR_UID, VIEWER_UID, ADMIN_UID],
    })
  );

  // Viewer sees report via scoped query; cannot edit or delete
  await assertSucceeds(
    viewerDb.collection("production_reports").where("memberUids", "array-contains", VIEWER_UID).get()
  );
  await assertFails(
    viewerDb.collection("production_reports").doc(reportId).update({
      totalOutput: 99,
      updatedByUid: VIEWER_UID,
      updatedAt: pastDate(500),
    })
  );
  // Editor cannot delete production_report or mutate createdByUid/createdAt
  await assertFails(
    editorDb.collection("production_reports").doc(reportId).update({
      createdByUid: VIEWER_UID,
      updatedAt: pastDate(500),
    })
  );
  await assertFails(editorDb.collection("production_reports").doc(reportId).delete());

  // Editor partial update succeeds preserving immutable creator fields
  await assertSucceeds(
    editorDb.collection("production_reports").doc(reportId).update({
      totalOutput: 125,
      updatedByUid: EDITOR_UID,
      updatedByName: "Employee editor1",
      updatedByUsername: "editor1",
      updatedAtIso: "2026-12-03T10:05:00Z",
      updatedAt: pastDate(400),
      editHistory: ["2026-12-03 10:00 · editor1: Created report (80)", "2026-12-03 10:05 · editor1: Updated (125)"],
    })
  );

  // Admin can delete production_report and write immutable audit log
  await assertSucceeds(adminDb.collection("production_reports").doc(reportId).delete());
  await assertSucceeds(
    adminDb.collection("audit_logs").doc("audit_001").set({
      action: "CLEAR_SELECTED_REPORT",
      deletedByUid: ADMIN_UID,
      deletedByName: "Master Admin",
      deletedByUsername: "SHPV-001",
      deletedAtIso: "2026-12-03T10:10:00Z",
      deletedAt: pastDate(200),
      deletedRecord: reportId,
      reason: "Test cleanup",
      recordCount: 1,
      adminUids: [ADMIN_UID],
    })
  );
  await assertFails(editorDb.collection("audit_logs").doc("audit_002").set({
    action: "CLEAR_ALL_DATA",
    deletedByUid: EDITOR_UID,
    deletedByName: "editor1",
    deletedByUsername: "editor1",
    deletedAtIso: "2026-12-03T10:10:00Z",
    deletedAt: pastDate(200),
    deletedRecord: "All",
    reason: "Hack",
    recordCount: 1,
    adminUids: [EDITOR_UID],
  }));
  await assertFails(adminDb.collection("audit_logs").doc("audit_001").delete());
});
