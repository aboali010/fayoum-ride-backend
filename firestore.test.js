const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const assert = require("node:assert/strict");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const RIDER_UID = "rider_alice_123";
const DRIVER_UID = "driver_bob_456";
const OTHER_UID = "other_user_789";
const ADMIN_UID = "admin_hassan_001";
const ADMIN_EMAIL = "hassanqatry6@gmail.com";
async function acceptRideWithDriverLock(db, rideId, driverId, driverName, acceptedAt) {
  const batch = db.batch();
  batch.update(db.collection("rides").doc(rideId), {
    driverId,
    driverName,
    status: "accepted",
    acceptedAt,
    updatedAt: acceptedAt,
  });
  batch.set(db.collection("active_rides").doc(driverId), {
    ownerId: driverId,
    rideId,
    role: "driver",
    createdAt: acceptedAt,
  });
  return batch.commit();
}

async function completeRideAndReleaseDriverLock(db, rideId, driverId, finishedAt) {
  const batch = db.batch();
  batch.update(db.collection("rides").doc(rideId), {
    status: "completed",
    finishedAt,
    updatedAt: finishedAt,
  });
  batch.delete(db.collection("active_rides").doc(driverId));
  return batch.commit();
}
async function cancelRideAndReleaseDriverLock(db, rideId, driverId, cancelledAt) {
  const batch = db.batch();
  batch.update(db.collection("rides").doc(rideId), {
    status: "cancelled",
    finishedAt: cancelledAt,
    updatedAt: cancelledAt,
  });
  batch.delete(db.collection("active_rides").doc(driverId));
  return batch.commit();
}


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
  await assertFails(unauthDb.collection("users").doc(RIDER_UID).get());
  await assertFails(unauthDb.collection("drivers").where("status", "==", "approved").where("online", "==", true).get());
  await assertFails(unauthDb.collection("driver_licenses").doc(DRIVER_UID).get());
  await assertFails(unauthDb.collection("rides").where("status", "==", "searching").get());
});

test("User profile isolation and valid create/update", async () => {
  const riderDb = testEnv.authenticatedContext(RIDER_UID).firestore();
  const otherDb = testEnv.authenticatedContext(OTHER_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    riderDb.collection("users").doc(RIDER_UID).set({
      userId: RIDER_UID,
      name: "أحمد راكب",
      phone: "01012345678",
      role: "rider",
      phoneVerified: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // A user cannot create a profile that claims an unverified phone is verified.
  await assertFails(
    otherDb.collection("users").doc(OTHER_UID).set({
      userId: OTHER_UID,
      name: "Other User",
      phone: "",
      role: "rider",
      phoneVerified: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Another user cannot read rider PII (phone)
  await assertFails(otherDb.collection("users").doc(RIDER_UID).get());
  await assertFails(otherDb.collection("users").get());

  // Rider can query own profile
  await assertSucceeds(riderDb.collection("users").where("userId", "==", RIDER_UID).get());

  // Role can be selected, but phone verification is server-owned and immutable.
  await assertSucceeds(
    riderDb.collection("users").doc(RIDER_UID).update({
      role: "driver",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    riderDb.collection("users").doc(RIDER_UID).update({
      phoneVerified: true,
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertFails(
    riderDb.collection("users").doc(RIDER_UID).update({
      userId: OTHER_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Driver registration blocks self-approval and isolates license PII", async () => {
  const driverDb = testEnv.authenticatedContext(DRIVER_UID).firestore();
  const riderDb = testEnv.authenticatedContext(RIDER_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 5000);

  // Driver cannot create directly as approved
  await assertFails(
    driverDb.collection("drivers").doc(DRIVER_UID).set({
      driverId: DRIVER_UID,
      displayName: "كابتن علي",
      vehicleModel: "BYD F3",
      vehicleColor: "أبيض",
      plate: "ف ي م 1234",
      vehicleCondition: "ممتازة",
      vehicleType: "economy",
      status: "approved",
      online: true,
      lat: 29.3084,
      lng: 30.8418,
      lastLocationAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid pending driver + isolated license docs
  await assertSucceeds(
    driverDb.collection("drivers").doc(DRIVER_UID).set({
      driverId: DRIVER_UID,
      displayName: "كابتن علي",
      vehicleModel: "BYD F3",
      vehicleColor: "أبيض",
      plate: "ف ي م 1234",
      vehicleCondition: "ممتازة",
      vehicleType: "economy",
      status: "pending",
      online: false,
      lat: 29.3084,
      lng: 30.8418,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    driverDb.collection("driver_licenses").doc(DRIVER_UID).set({
      driverId: DRIVER_UID,
      phone: "01099887766",
      driverName: "كابتن علي",
      licenseName: "علي محمود حسن",
      driverLicenseNumber: "DL-99881",
      vehicleLicenseNumber: "VL-55441",
      vehicleModel: "BYD F3",
      vehicleColor: "أبيض",
      plate: "ف ي م 1234",
      vehicleCondition: "ممتازة",
      vehicleType: "economy",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Rider cannot read driver_licenses PII
  await assertFails(riderDb.collection("driver_licenses").doc(DRIVER_UID).get());
  await assertFails(riderDb.collection("driver_licenses").get());

  // Unverified email spoofing as admin fails
  const spoofAdminDb = testEnv.authenticatedContext("spoof", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();
  await assertFails(spoofAdminDb.collection("driver_licenses").doc(DRIVER_UID).get());

  // Verified admin can read licenses and approve driver
  await assertSucceeds(adminDb.collection("driver_licenses").doc(DRIVER_UID).get());
  await assertSucceeds(
    adminDb.collection("drivers").doc(DRIVER_UID).update({
      status: "approved",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Approved driver can go online & update GPS location
  await assertSucceeds(
    driverDb.collection("drivers").doc(DRIVER_UID).update({
      online: true,
      lat: 29.315,
      lng: 30.850,
      lastLocationAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Rider can list approved + online drivers only
  await assertSucceeds(
    riderDb.collection("drivers").where("status", "==", "approved").where("online", "==", true).get()
  );
  await assertFails(riderDb.collection("drivers").get());
});

test("Ride lifecycle: rider requests, approved driver accepts & completes, rider rates once", async () => {
  const riderDb = testEnv.authenticatedContext(RIDER_UID).firestore();
  const driverDb = testEnv.authenticatedContext(DRIVER_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("drivers").doc(DRIVER_UID).set({
      driverId: DRIVER_UID,
      displayName: "كابتن علي",
      vehicleModel: "BYD F3",
      vehicleColor: "أبيض",
      plate: "ف ي م 1234",
      vehicleCondition: "ممتازة",
      vehicleType: "economy",
      status: "approved",
      online: true,
      lat: 29.3084,
      lng: 30.8418,
      lastLocationAt: now,
      createdAt: now,
      updatedAt: now,
    });
  });

  // Rider creates searching ride (no driverId, no rating, no id field)
  await assertSucceeds(
    riderDb.collection("rides").doc("ride_001").set({
      riderId: RIDER_UID,
      riderName: "أحمد راكب",
      fromName: "ميدان السواقي",
      toName: "جامعة الفيوم",
      fromLat: 29.3084,
      fromLng: 30.8418,
      toLat: 29.3204,
      toLng: 30.8358,
      vehicle: "economy",
      price: 20.0,
      commission: 1.0,
      status: "searching",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Searching rides are visible only to approved drivers who are online.
  await assertFails(
    riderDb.collection("rides").where("status", "==", "searching").get()
  );
  // Searching query succeeds for driver; unfiltered list fails
  await assertSucceeds(driverDb.collection("rides").where("status", "==", "searching").get());
  await assertFails(driverDb.collection("rides").get());

  // Driver accepts ride
  await assertSucceeds(
    acceptRideWithDriverLock(
      driverDb,
      "ride_001",
      DRIVER_UID,
      "كابتن علي",
      new Date(Date.now() - 1000)
    )
  );
  await assertSucceeds(
    riderDb.collection("rides").doc("ride_002").set({
      riderId: RIDER_UID,
      riderName: "أحمد راكب",
      fromName: "سنورس",
      toName: "جامعة الفيوم",
      fromLat: 29.4134,
      fromLng: 30.8664,
      toLat: 29.319,
      toLng: 30.87,
      vehicle: "economy",
      price: 35.0,
      commission: 1.75,
      status: "searching",
      createdAt: new Date(Date.now() - 900),
      updatedAt: new Date(Date.now() - 900),
    })
  );

  // A driver cannot accept another trip while the first trip is active.
  await assertFails(
    acceptRideWithDriverLock(
      driverDb,
      "ride_002",
      DRIVER_UID,
      "كابتن علي",
      new Date(Date.now() - 800)
    )
  );

  // Driver cannot jump straight from accepted -> completed (must go arrived -> started -> completed)
  await assertFails(
    driverDb.collection("rides").doc("ride_001").update({
      status: "completed",
      finishedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    driverDb.collection("rides").doc("ride_001").update({
      status: "arrived",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    driverDb.collection("rides").doc("ride_001").update({
      status: "started",
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertSucceeds(
    completeRideAndReleaseDriverLock(
      driverDb,
      "ride_001",
      DRIVER_UID,
      new Date(Date.now() - 300)
    )
  );
  // After the first trip is released, a pickup outside the six-kilometre radius is still denied.
  await assertFails(
    acceptRideWithDriverLock(
      driverDb,
      "ride_002",
      DRIVER_UID,
      "كابتن علي",
      new Date(Date.now() - 250)
    )
  );

  // Rider rates completed ride once
  await assertSucceeds(
    riderDb.collection("rides").doc("ride_001").update({
      rating: 5,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Second rating rejected
  await assertFails(
    riderDb.collection("rides").doc("ride_001").update({
      rating: 1,
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Rider can cancel an accepted trip and release the assigned driver's lock", async () => {
  const riderDb = testEnv.authenticatedContext(RIDER_UID).firestore();
  const driverDb = testEnv.authenticatedContext(DRIVER_UID).firestore();
  const now = new Date(Date.now() - 3000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("drivers").doc(DRIVER_UID).set({
      driverId: DRIVER_UID,
      displayName: "كابتن علي",
      vehicleModel: "BYD F3",
      vehicleColor: "أبيض",
      plate: "ف ي م 1234",
      vehicleCondition: "ممتازة",
      vehicleType: "economy",
      status: "approved",
      online: true,
      lat: 29.3084,
      lng: 30.8418,
      lastLocationAt: now,
      createdAt: now,
      updatedAt: now,
    });
  });

  await assertSucceeds(
    riderDb.collection("rides").doc("ride_cancel_001").set({
      riderId: RIDER_UID,
      riderName: "أحمد",
      fromName: "المحطة",
      toName: "الجامعة",
      fromLat: 29.3084,
      fromLng: 30.8418,
      toLat: 29.319,
      toLng: 30.87,
      vehicle: "economy",
      price: 20,
      commission: 1,
      status: "searching",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    acceptRideWithDriverLock(
      driverDb,
      "ride_cancel_001",
      DRIVER_UID,
      "كابتن علي",
      new Date(Date.now() - 2000)
    )
  );
  await assertSucceeds(
    cancelRideAndReleaseDriverLock(
      riderDb,
      "ride_cancel_001",
      DRIVER_UID,
      new Date(Date.now() - 1000)
    )
  );

  const releasedLock = await driverDb.collection("active_rides").doc(DRIVER_UID).get();
  assert.equal(releasedLock.exists, false);
});

test("Support tickets are private to their owner and manageable by admins", async () => {
  const riderDb = testEnv.authenticatedContext(RIDER_UID).firestore();
  const otherDb = testEnv.authenticatedContext(OTHER_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    riderDb.collection("support_tickets").doc("ticket_001").set({
      userId: RIDER_UID,
      userName: "أحمد",
      userRole: "rider",
      subject: "مشكلة في الرحلة",
      message: "السائق لم يصل إلى نقطة الالتقاء المحددة.",
      status: "open",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(otherDb.collection("support_tickets").doc("ticket_001").get());
  await assertFails(otherDb.collection("support_tickets").get());
  await assertSucceeds(adminDb.collection("support_tickets").get());
  await assertSucceeds(
    adminDb.collection("support_tickets").doc("ticket_001").update({
      status: "resolved",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    riderDb.collection("support_tickets").doc("ticket_001").update({
      status: "resolved",
      updatedAt: new Date(Date.now() - 250),
    })
  );
});

test("Vehicle types allow motorcycle and taxi while rejecting deprecated tuktuk", async () => {
  const riderDb = testEnv.authenticatedContext(RIDER_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    riderDb.collection("rides").doc("ride_moto").set({
      riderId: RIDER_UID,
      riderName: "أحمد",
      fromName: "المحطة",
      toName: "الجامعة",
      fromLat: 29.3084,
      fromLng: 30.8418,
      toLat: 29.319,
      toLng: 30.87,
      vehicle: "motorcycle",
      price: 15.0,
      commission: 0.75,
      status: "searching",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    riderDb.collection("rides").doc("ride_taxi").set({
      riderId: RIDER_UID,
      riderName: "أحمد",
      fromName: "المحطة",
      toName: "سنورس",
      fromLat: 29.3084,
      fromLng: 30.8418,
      toLat: 29.4134,
      toLng: 30.8664,
      vehicle: "taxi",
      price: 50.0,
      commission: 2.5,
      status: "searching",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    riderDb.collection("rides").doc("ride_tuktuk_invalid").set({
      riderId: RIDER_UID,
      riderName: "أحمد",
      fromName: "المحطة",
      toName: "الجامعة",
      fromLat: 29.3084,
      fromLng: 30.8418,
      toLat: 29.319,
      toLng: 30.87,
      vehicle: "tuktuk",
      price: 15.0,
      commission: 0.75,
      status: "searching",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Account deletion: owner deletes profile/docs, anonymizes finished rides, others cannot", async () => {
  const riderDb = testEnv.authenticatedContext(RIDER_UID).firestore();
  const otherDb = testEnv.authenticatedContext(OTHER_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(RIDER_UID).set({
      userId: RIDER_UID, name: "أحمد راكب", phone: "01012345678",
      role: "rider", phoneVerified: false, createdAt: now, updatedAt: now,
    });
    await db.collection("support_tickets").doc("ticket_del_1").set({
      userId: RIDER_UID, userName: "أحمد راكب", userRole: "rider",
      subject: "مشكلة", message: "رسالة دعم طويلة بما يكفي",
      status: "open", createdAt: now, updatedAt: now,
    });
    await db.collection("rides").doc("ride_done_1").set({
      riderId: RIDER_UID, riderName: "أحمد راكب",
      driverId: DRIVER_UID, driverName: "كابتن علي",
      fromName: "محطة قطار الفيوم", toName: "جامعة الفيوم",
      fromLat: 29.3084, fromLng: 30.8418, toLat: 29.319, toLng: 30.87,
      vehicle: "economy", price: 20, commission: 1,
      status: "completed", createdAt: now, updatedAt: now,
      acceptedAt: now, finishedAt: now,
    });
    await db.collection("rides").doc("ride_search_1").set({
      riderId: RIDER_UID, riderName: "أحمد راكب",
      fromName: "محطة قطار الفيوم", toName: "جامعة الفيوم",
      fromLat: 29.3084, fromLng: 30.8418, toLat: 29.319, toLng: 30.87,
      vehicle: "economy", price: 20, commission: 1,
      status: "searching", createdAt: now, updatedAt: now,
    });
  });

  // Another user cannot delete or anonymize someone else's data.
  await assertFails(otherDb.collection("users").doc(RIDER_UID).delete());
  await assertFails(otherDb.collection("support_tickets").doc("ticket_del_1").delete());
  await assertFails(
    otherDb.collection("rides").doc("ride_done_1").update({
      riderName: "Deleted user", updatedAt: new Date(),
    })
  );
  // Owner cannot delete a finished ride outright, nor rename to arbitrary text.
  await assertFails(riderDb.collection("rides").doc("ride_done_1").delete());
  await assertFails(
    riderDb.collection("rides").doc("ride_done_1").update({
      riderName: "Someone Else", updatedAt: new Date(),
    })
  );

  // Owner anonymizes the finished ride and deletes own searching ride,
  // support ticket and profile.
  await assertSucceeds(
    riderDb.collection("rides").doc("ride_done_1").update({
      riderName: "Deleted user", updatedAt: new Date(),
    })
  );
  await assertSucceeds(riderDb.collection("rides").doc("ride_search_1").delete());
  await assertSucceeds(riderDb.collection("support_tickets").doc("ticket_del_1").delete());
  await assertSucceeds(riderDb.collection("users").doc(RIDER_UID).delete());
});

test("FCM tokens are owner-only", async () => {
  const riderDb = testEnv.authenticatedContext(RIDER_UID).firestore();
  const otherDb = testEnv.authenticatedContext(OTHER_UID).firestore();
  const now = new Date(Date.now() - 1000);
  await assertSucceeds(
    riderDb.collection("fcm_tokens").doc(RIDER_UID).set({
      token: "fake-token-1234567890", platform: "android", updatedAt: now,
    })
  );
  await assertFails(otherDb.collection("fcm_tokens").doc(RIDER_UID).get());
  await assertFails(
    otherDb.collection("fcm_tokens").doc(RIDER_UID).set({
      token: "attacker-token-123456", platform: "android", updatedAt: now,
    })
  );
  await assertFails(riderDb.collection("fcm_tokens").get());
  await assertSucceeds(riderDb.collection("fcm_tokens").doc(RIDER_UID).delete());
});

test("Driver document metadata is private; driver uploads, admin reviews", async () => {
  const driverDb = testEnv.authenticatedContext(DRIVER_UID).firestore();
  const riderDb = testEnv.authenticatedContext(RIDER_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    driverDb.collection("driver_documents").doc(DRIVER_UID).set({
      driverId: DRIVER_UID,
      driverLicensePath: `driver_documents/${DRIVER_UID}/driver_license`,
      vehicleLicensePath: "",
      nationalIdPath: "",
      status: "pending",
      reviewNote: "",
      createdAt: now,
      updatedAt: now,
    })
  );
  // Driver cannot self-approve documents.
  await assertFails(
    driverDb.collection("driver_documents").doc(DRIVER_UID).update({
      status: "approved", updatedAt: new Date(),
    })
  );
  // Rider cannot read another driver's document metadata.
  await assertFails(riderDb.collection("driver_documents").doc(DRIVER_UID).get());
  // Admin reviews.
  await assertSucceeds(
    adminDb.collection("driver_documents").doc(DRIVER_UID).update({
      status: "approved", reviewNote: "", updatedAt: new Date(),
    })
  );
  // Re-upload resets to pending.
  await assertSucceeds(
    driverDb.collection("driver_documents").doc(DRIVER_UID).update({
      nationalIdPath: `driver_documents/${DRIVER_UID}/national_id`,
      status: "pending",
      updatedAt: new Date(),
    })
  );
});
