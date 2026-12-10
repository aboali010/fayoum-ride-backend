'use strict';

/**
 * Fayoum Ride — Cloud Functions (2nd gen) backend.
 *
 * Functions:
 *   quoteFare      (callable)  server-side fare quote, auth required
 *   requestRide    (callable)  creates rides/{id} with server-computed
 *                              price/commission (client price is ignored)
 *   onRideCreated  (Firestore) push new searching rides to nearby drivers
 *   onRideUpdated  (Firestore) push ride status changes to rider/driver
 *
 * IMPORTANT — named Firestore database:
 *   This project does NOT use the "(default)" database. The app reads the
 *   database id from app/src/main/res/values/firebase_applet_config.xml and
 *   every function here must use that same named database, both for the
 *   Admin SDK (getFirestore(databaseId)) and for the Firestore triggers
 *   (the `database` trigger option). If the database is ever recreated,
 *   update DATABASE_ID below (or set the FIRESTORE_DATABASE_ID env var),
 *   the Android config XML, and firebase.json together.
 *
 * FCM token shape assumed (written by the app, one doc per user):
 *   fcm_tokens/{uid} = { token: string, platform: string, updatedAt: timestamp }
 *   A missing doc / missing or empty `token` simply means "no push for
 *   that user" and is never an error.
 *
 * No secrets or service-account keys are needed: Cloud Functions runs with
 * Application Default Credentials inside the Firebase project.
 */

const { setGlobalOptions } = require('firebase-functions/v2');
const { onCall, HttpsError } = require('firebase-functions/v2/https');
const {
  onDocumentCreated,
  onDocumentUpdated,
} = require('firebase-functions/v2/firestore');
const logger = require('firebase-functions/logger');
const admin = require('firebase-admin');
const { getFirestore, FieldValue } = require('firebase-admin/firestore');

const { computeFare, haversineKm, isValidVehicle, VEHICLE_KEYS } = require('./fare');

// Region: europe-west1 (Belgium) is the closest low-latency region with
// full 2nd-gen support for Egypt. The Android client MUST call the
// callable functions in this same region
// (FirebaseFunctions.getInstance("europe-west1")) or calls will 404.
// Changing region later means deploying new functions and deleting the old.
setGlobalOptions({ region: 'europe-west1', maxInstances: 10 });

const DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID ||
  'ai-studio-android-fayoumri-63d896de-eaef-4ff9-9fe0-c7f99e0b95f1';

admin.initializeApp();
const db = getFirestore(DATABASE_ID);

// App Check: enforcement is OFF for now so existing app builds keep working.
// After the app ships with App Check (Play Integrity) and the Firebase
// console shows verified requests, flip enforceAppCheck to true here and
// redeploy. Do not flip it before the client sends App Check tokens, or
// every callable request will be rejected. (Firestore triggers are not
// affected by App Check.)
const CALLABLE_OPTIONS = { enforceAppCheck: false };

// Coordinate bounds: same service area the app/rules use.
const LAT_MIN = 28;
const LAT_MAX = 32;
const LNG_MIN = 29;
const LNG_MAX = 33;

// Driver dispatch: matches FayoumCatalog.DRIVER_DISPATCH_RADIUS_KM.
const DISPATCH_RADIUS_KM = 6;
const DRIVER_LOCATION_MAX_AGE_MS = 150 * 1000; // fresh within 150 seconds
const MAX_DRIVERS_QUERIED = 200; // cost bound on the drivers query
const MAX_DRIVERS_NOTIFIED = 100; // nearest drivers only
const FCM_MULTICAST_LIMIT = 500;

// ---------------------------------------------------------------------------
// Validation helpers
// ---------------------------------------------------------------------------

function requireAuth(request) {
  const uid = request.auth && request.auth.uid;
  if (!uid) {
    throw new HttpsError(
      'unauthenticated',
      'Sign-in is required. / يجب تسجيل الدخول أولاً.');
  }
  return uid;
}

/**
 * Accept the canonical flat shape
 *   { fromLat, fromLng, toLat, toLng, vehicle, fromName?, toName?, riderName? }
 * and, for client convenience, nested { from: {lat, lng, name}, to: {...} }
 * plus `vehicleType` as an alias of `vehicle`. Anything else is rejected.
 * Client-supplied price/commission fields are deliberately never read.
 */
function parseTripInput(data) {
  if (!data || typeof data !== 'object') {
    throw new HttpsError('invalid-argument', 'Request data is required.');
  }
  const from = (data.from && typeof data.from === 'object') ? data.from : {};
  const to = (data.to && typeof data.to === 'object') ? data.to : {};

  const trip = {
    fromLat: data.fromLat !== undefined ? data.fromLat : from.lat,
    fromLng: data.fromLng !== undefined ? data.fromLng : from.lng,
    toLat: data.toLat !== undefined ? data.toLat : to.lat,
    toLng: data.toLng !== undefined ? data.toLng : to.lng,
    vehicle: data.vehicle !== undefined ? data.vehicle : data.vehicleType,
    fromName: data.fromName !== undefined ? data.fromName : from.name,
    toName: data.toName !== undefined ? data.toName : to.name,
    riderName: data.riderName,
  };

  for (const field of ['fromLat', 'toLat']) {
    if (typeof trip[field] !== 'number' || !Number.isFinite(trip[field]) ||
        trip[field] < LAT_MIN || trip[field] > LAT_MAX) {
      throw new HttpsError(
        'invalid-argument',
        `${field} must be a number between ${LAT_MIN} and ${LAT_MAX}.`);
    }
  }
  for (const field of ['fromLng', 'toLng']) {
    if (typeof trip[field] !== 'number' || !Number.isFinite(trip[field]) ||
        trip[field] < LNG_MIN || trip[field] > LNG_MAX) {
      throw new HttpsError(
        'invalid-argument',
        `${field} must be a number between ${LNG_MIN} and ${LNG_MAX}.`);
    }
  }
  if (!isValidVehicle(trip.vehicle)) {
    throw new HttpsError(
      'invalid-argument',
      `vehicle must be one of: ${VEHICLE_KEYS.join(', ')}.`);
  }
  return trip;
}

function parseName(value, field, maxLength) {
  if (typeof value !== 'string' || value.trim().length === 0) {
    throw new HttpsError('invalid-argument', `${field} is required.`);
  }
  return value.trim().slice(0, maxLength);
}

// ---------------------------------------------------------------------------
// Callable: quoteFare
// ---------------------------------------------------------------------------

exports.quoteFare = onCall(CALLABLE_OPTIONS, async (request) => {
  requireAuth(request);
  const trip = parseTripInput(request.data);
  const fare = computeFare(trip);
  return {
    price: fare.price,
    commission: fare.commission,
    distanceKm: fare.distanceKm,
    durationMin: fare.durationMin,
    currency: 'EGP',
    source: 'server',
  };
});

// ---------------------------------------------------------------------------
// Callable: requestRide (anti-tamper path)
// ---------------------------------------------------------------------------

exports.requestRide = onCall(CALLABLE_OPTIONS, async (request) => {
  const uid = requireAuth(request);
  const trip = parseTripInput(request.data);
  const fromName = parseName(trip.fromName, 'fromName', 120);
  const toName = parseName(trip.toName, 'toName', 120);

  if (trip.fromLat === trip.toLat && trip.fromLng === trip.toLng) {
    throw new HttpsError(
      'invalid-argument',
      'Pickup and destination must be different. / نقطة الانطلاق والوجهة متطابقتان.');
  }

  // Price and commission are computed here, on the server. Any price the
  // client sent is ignored, so a tampered client cannot set its own fare.
  const fare = computeFare(trip);

  // Rider display name: client value if sane, else the users/{uid} profile,
  // else the auth token name, else the same default the app uses.
  let riderName = (typeof trip.riderName === 'string' && trip.riderName.trim())
    ? trip.riderName.trim().slice(0, 80)
    : '';
  if (!riderName) {
    try {
      const userSnap = await db.collection('users').doc(uid).get();
      const profileName = userSnap.exists ? userSnap.get('name') : null;
      if (typeof profileName === 'string' && profileName.trim()) {
        riderName = profileName.trim().slice(0, 80);
      }
    } catch (err) {
      logger.warn('requestRide: could not read rider profile', { uid, err: String(err) });
    }
  }
  if (!riderName && request.auth.token && typeof request.auth.token.name === 'string') {
    riderName = request.auth.token.name.trim().slice(0, 80);
  }
  if (!riderName) riderName = 'راكب الفيوم';

  // Field shape matches what the app writes today (FirestoreRideRepository).
  const rideRef = db.collection('rides').doc();
  await rideRef.set({
    riderId: uid,
    riderName,
    fromName,
    toName,
    fromLat: trip.fromLat,
    fromLng: trip.fromLng,
    toLat: trip.toLat,
    toLng: trip.toLng,
    vehicle: trip.vehicle,
    price: fare.price,
    commission: fare.commission,
    status: 'searching',
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp(),
  });

  logger.info('requestRide: ride created', {
    rideId: rideRef.id, vehicle: trip.vehicle, price: fare.price,
  });
  return { rideId: rideRef.id, price: fare.price, commission: fare.commission };
});

// ---------------------------------------------------------------------------
// Push notifications (FCM)
// ---------------------------------------------------------------------------

/** Milliseconds since epoch for a Firestore Timestamp / Date / number / string. */
function toMillis(value) {
  if (!value) return null;
  if (typeof value.toMillis === 'function') return value.toMillis();
  if (value instanceof Date) return value.getTime();
  if (typeof value === 'number' && Number.isFinite(value)) {
    // Tolerate seconds-since-epoch as well as milliseconds.
    return value < 1e12 ? value * 1000 : value;
  }
  if (typeof value === 'string') {
    const parsed = Date.parse(value);
    return Number.isNaN(parsed) ? null : parsed;
  }
  return null;
}

/**
 * Send one bilingual notification to a list of user ids via their
 * fcm_tokens/{uid} docs. Missing docs/tokens are skipped silently.
 * Tokens FCM reports as unregistered/invalid are pruned by deleting the
 * token doc. This helper never throws.
 *
 * @returns {Promise<{sent:number, pruned:number, skipped:number}>}
 */
async function notifyUids(uids, { titleAr, titleEn, bodyAr, bodyEn, data }) {
  const result = { sent: 0, pruned: 0, skipped: 0 };
  const uniqueUids = [...new Set((uids || []).filter((u) => typeof u === 'string' && u))];
  if (uniqueUids.length === 0) return result;

  // Resolve tokens; any read failure just skips that user.
  const targets = [];
  await Promise.all(uniqueUids.map(async (uid) => {
    try {
      const snap = await db.collection('fcm_tokens').doc(uid).get();
      const token = snap.exists ? snap.get('token') : null;
      if (typeof token === 'string' && token.trim()) {
        targets.push({ uid, token: token.trim() });
      } else {
        result.skipped += 1;
      }
    } catch (err) {
      result.skipped += 1;
      logger.warn('notifyUids: token lookup failed', { uid, err: String(err) });
    }
  }));
  if (targets.length === 0) return result;

  const stringData = {};
  for (const [key, value] of Object.entries(data || {})) {
    if (value !== undefined && value !== null) stringData[key] = String(value);
  }
  // Localized strings ride along in data so the app can render its own UI;
  // the visible notification is bilingual because token docs carry no locale.
  stringData.titleAr = titleAr;
  stringData.titleEn = titleEn;
  stringData.bodyAr = bodyAr;
  stringData.bodyEn = bodyEn;

  for (let i = 0; i < targets.length; i += FCM_MULTICAST_LIMIT) {
    const chunk = targets.slice(i, i + FCM_MULTICAST_LIMIT);
    let response;
    try {
      response = await admin.messaging().sendEachForMulticast({
        tokens: chunk.map((t) => t.token),
        notification: {
          title: `${titleAr} / ${titleEn}`,
          body: `${bodyAr} / ${bodyEn}`,
        },
        data: stringData,
        android: {
          priority: 'high',
          notification: { channelId: 'rides', sound: 'default' },
        },
        apns: { payload: { aps: { sound: 'default' } } },
      });
    } catch (err) {
      logger.error('notifyUids: FCM send failed', { err: String(err) });
      continue;
    }

    result.sent += response.successCount;
    // Prune dead tokens so they are not retried on every ride.
    const deletions = [];
    response.responses.forEach((res, index) => {
      const code = res.error && res.error.code;
      if (code === 'messaging/registration-token-not-registered' ||
          code === 'messaging/invalid-registration-token') {
        result.pruned += 1;
        deletions.push(
          db.collection('fcm_tokens').doc(chunk[index].uid).delete()
            .catch((err) => logger.warn('notifyUids: token prune failed',
              { uid: chunk[index].uid, err: String(err) })));
      } else if (res.error) {
        logger.warn('notifyUids: FCM delivery error', { code: code || 'unknown' });
      }
    });
    await Promise.all(deletions);
  }
  return result;
}

// ---------------------------------------------------------------------------
// Firestore trigger: new ride -> notify nearby online approved drivers
// ---------------------------------------------------------------------------

exports.onRideCreated = onDocumentCreated(
  { document: 'rides/{rideId}', database: DATABASE_ID },
  async (event) => {
    const snap = event.data;
    if (!snap) return;
    const ride = snap.data() || {};
    const rideId = event.params.rideId;
    if (ride.status !== 'searching') return;

    const { fromLat, fromLng, vehicle, riderId } = ride;
    if (!Number.isFinite(fromLat) || !Number.isFinite(fromLng) ||
        !isValidVehicle(vehicle)) {
      logger.warn('onRideCreated: ride missing coords/vehicle, skipping push', { rideId });
      return;
    }

    // Equality-only filters: no composite index required.
    const driversSnap = await db.collection('drivers')
      .where('status', '==', 'approved')
      .where('online', '==', true)
      .where('vehicleType', '==', vehicle)
      .limit(MAX_DRIVERS_QUERIED)
      .get();

    const now = Date.now();
    const nearby = [];
    driversSnap.forEach((doc) => {
      if (doc.id === riderId) return; // never dispatch a rider to themselves
      const driver = doc.data() || {};
      const lastSeen = toMillis(driver.lastLocationAt);
      if (lastSeen === null || now - lastSeen > DRIVER_LOCATION_MAX_AGE_MS) return;
      if (!Number.isFinite(driver.lat) || !Number.isFinite(driver.lng)) return;
      const distanceKm = haversineKm(driver.lat, driver.lng, fromLat, fromLng);
      if (distanceKm <= DISPATCH_RADIUS_KM) nearby.push({ uid: doc.id, distanceKm });
    });
    nearby.sort((a, b) => a.distanceKm - b.distanceKm);
    const recipientUids = nearby.slice(0, MAX_DRIVERS_NOTIFIED).map((d) => d.uid);

    const fromName = typeof ride.fromName === 'string' ? ride.fromName : '';
    const toName = typeof ride.toName === 'string' ? ride.toName : '';
    const price = Number.isFinite(ride.price) ? ride.price : '';
    const outcome = await notifyUids(recipientUids, {
      titleAr: 'طلب رحلة جديد',
      titleEn: 'New ride request',
      bodyAr: `من ${fromName} إلى ${toName} — ${price} ج.م`,
      bodyEn: `From ${fromName} to ${toName} — ${price} EGP`,
      data: { type: 'new_ride', rideId, status: 'searching', vehicle, price },
    });

    logger.info('onRideCreated: dispatch push done', {
      rideId,
      candidates: driversSnap.size,
      nearby: recipientUids.length,
      ...outcome,
    });
  });

// ---------------------------------------------------------------------------
// Firestore trigger: ride status change -> notify rider (and driver on cancel)
// ---------------------------------------------------------------------------

const RIDER_STATUS_MESSAGES = {
  accepted: {
    titleAr: 'تم قبول رحلتك',
    titleEn: 'Driver accepted your ride',
    body: (ride) => ({
      ar: `السائق ${ride.driverName || ''} في الطريق إليك`.trim(),
      en: `Driver ${ride.driverName || ''} is on the way`.trim(),
    }),
  },
  arrived: {
    titleAr: 'وصل السائق',
    titleEn: 'Your driver has arrived',
    body: () => ({
      ar: 'السائق بانتظارك عند نقطة الانطلاق',
      en: 'Your driver is waiting at the pickup point',
    }),
  },
  started: {
    titleAr: 'بدأت الرحلة',
    titleEn: 'Trip started',
    body: (ride) => ({
      ar: `في الطريق إلى ${ride.toName || 'وجهتك'}`,
      en: `On the way to ${ride.toName || 'your destination'}`,
    }),
  },
  completed: {
    titleAr: 'انتهت الرحلة',
    titleEn: 'Trip completed',
    body: (ride) => ({
      ar: `الأجرة ${Number.isFinite(ride.price) ? ride.price : ''} ج.م — شكراً لاستخدامك مشوار الفيوم`,
      en: `Fare ${Number.isFinite(ride.price) ? ride.price : ''} EGP — thanks for riding with Fayoum Ride`,
    }),
  },
  cancelled: {
    titleAr: 'تم إلغاء الرحلة',
    titleEn: 'Ride cancelled',
    body: () => ({
      ar: 'تم إلغاء هذه الرحلة',
      en: 'This ride has been cancelled',
    }),
  },
};

exports.onRideUpdated = onDocumentUpdated(
  { document: 'rides/{rideId}', database: DATABASE_ID },
  async (event) => {
    const before = event.data && event.data.before ? event.data.before.data() : null;
    const after = event.data && event.data.after ? event.data.after.data() : null;
    if (!before || !after) return;
    if (before.status === after.status) return;

    const rideId = event.params.rideId;
    const status = after.status;
    const message = RIDER_STATUS_MESSAGES[status];
    if (!message) return; // e.g. back to "searching": creation trigger owns dispatch

    const body = message.body(after);
    const data = { type: 'ride_status', rideId, status };

    const jobs = [];
    if (typeof after.riderId === 'string' && after.riderId) {
      jobs.push(notifyUids([after.riderId], {
        titleAr: message.titleAr,
        titleEn: message.titleEn,
        bodyAr: body.ar,
        bodyEn: body.en,
        data,
      }));
    }
    // The driver also needs to know when a ride they hold is cancelled.
    if (status === 'cancelled' &&
        typeof after.driverId === 'string' && after.driverId &&
        after.driverId !== after.riderId) {
      jobs.push(notifyUids([after.driverId], {
        titleAr: message.titleAr,
        titleEn: message.titleEn,
        bodyAr: body.ar,
        bodyEn: body.en,
        data,
      }));
    }

    const outcomes = await Promise.all(jobs);
    logger.info('onRideUpdated: status push done', {
      rideId,
      from: before.status,
      to: status,
      sent: outcomes.reduce((sum, o) => sum + o.sent, 0),
      pruned: outcomes.reduce((sum, o) => sum + o.pruned, 0),
      skipped: outcomes.reduce((sum, o) => sum + o.skipped, 0),
    });
  });
