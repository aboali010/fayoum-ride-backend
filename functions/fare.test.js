'use strict';

/**
 * Unit tests for the pure fare module. Run with: npm test   (node --test)
 * No Firebase packages required.
 *
 * Reference coordinates are real FayoumCatalog places:
 *   station    29.3084, 30.8418  (Fayoum Train Station)
 *   university 29.3190, 30.8700  (Fayoum University)
 *   rayan      29.1800, 30.3800  (Wadi El Rayan)
 */

const { test } = require('node:test');
const assert = require('node:assert/strict');

const {
  TIERS,
  VEHICLE_KEYS,
  isValidVehicle,
  haversineKm,
  computeFare,
} = require('./fare');

const STATION_TO_UNIVERSITY = {
  fromLat: 29.3084,
  fromLng: 30.8418,
  toLat: 29.3190,
  toLng: 30.8700,
};

test('vehicle tiers match FayoumCatalog exactly', () => {
  assert.deepEqual(VEHICLE_KEYS, ['motorcycle', 'economy', 'comfort', 'taxi']);
  assert.deepEqual(TIERS.motorcycle, { base: 5, perKm: 2.0, perMin: 0.2 });
  assert.deepEqual(TIERS.economy, { base: 8, perKm: 3.5, perMin: 0.3 });
  assert.deepEqual(TIERS.comfort, { base: 12, perKm: 5.5, perMin: 0.5 });
  assert.deepEqual(TIERS.taxi, { base: 10, perKm: 4.0, perMin: 0.35 });
  assert.equal(isValidVehicle('economy'), true);
  assert.equal(isValidVehicle('helicopter'), false);
  assert.equal(isValidVehicle(undefined), false);
});

test('haversineKm: zero for same point, symmetric, known distance', () => {
  assert.equal(haversineKm(29.3084, 30.8418, 29.3084, 30.8418), 0);
  const ab = haversineKm(29.3084, 30.8418, 29.3190, 30.8700);
  const ba = haversineKm(29.3190, 30.8700, 29.3084, 30.8418);
  assert.ok(Math.abs(ab - ba) < 1e-9);
  // Station -> University straight-line distance is about 2.98 km.
  assert.ok(Math.abs(ab - 2.9774) < 0.001, `got ${ab}`);
  // One degree of latitude is about 111.19 km with R = 6371.
  assert.ok(Math.abs(haversineKm(29, 30, 30, 30) - 111.195) < 0.01);
});

test('computeFare: station -> university, every tier', () => {
  // raw 2.977 km * 1.3 = 3.871 km adjusted -> distanceKm 3.9,
  // durationMin = round(3.871 * 3) = 12.
  assert.deepEqual(computeFare({ ...STATION_TO_UNIVERSITY, vehicle: 'motorcycle' }),
    { price: 15, commission: 0.75, distanceKm: 3.9, durationMin: 12 });
  assert.deepEqual(computeFare({ ...STATION_TO_UNIVERSITY, vehicle: 'economy' }),
    { price: 25, commission: 1.25, distanceKm: 3.9, durationMin: 12 });
  assert.deepEqual(computeFare({ ...STATION_TO_UNIVERSITY, vehicle: 'comfort' }),
    { price: 39, commission: 1.95, distanceKm: 3.9, durationMin: 12 });
  assert.deepEqual(computeFare({ ...STATION_TO_UNIVERSITY, vehicle: 'taxi' }),
    { price: 30, commission: 1.5, distanceKm: 3.9, durationMin: 12 });
});

test('computeFare: minimum distance floor (0.5 km adjusted, 2 min)', () => {
  const samePoint = {
    fromLat: 29.3084, fromLng: 30.8418, toLat: 29.3084, toLng: 30.8418,
  };
  // adjustedKm is floored at 0.5, durationMin at 2, so e.g. motorcycle:
  // max(5, round(5 + 2.0*0.5 + 0.2*2)) = max(5, round(6.4)) = 6.
  assert.deepEqual(computeFare({ ...samePoint, vehicle: 'motorcycle' }),
    { price: 6, commission: 0.3, distanceKm: 0.5, durationMin: 2 });
  assert.deepEqual(computeFare({ ...samePoint, vehicle: 'economy' }),
    { price: 10, commission: 0.5, distanceKm: 0.5, durationMin: 2 });
  assert.deepEqual(computeFare({ ...samePoint, vehicle: 'comfort' }),
    { price: 16, commission: 0.8, distanceKm: 0.5, durationMin: 2 });
  assert.deepEqual(computeFare({ ...samePoint, vehicle: 'taxi' }),
    { price: 13, commission: 0.65, distanceKm: 0.5, durationMin: 2 });
});

test('computeFare: long trip station -> Wadi El Rayan', () => {
  const trip = { fromLat: 29.3084, fromLng: 30.8418, toLat: 29.18, toLng: 30.38 };
  assert.deepEqual(computeFare({ ...trip, vehicle: 'motorcycle' }),
    { price: 164, commission: 8.2, distanceKm: 61.1, durationMin: 183 });
  assert.deepEqual(computeFare({ ...trip, vehicle: 'economy' }),
    { price: 277, commission: 13.85, distanceKm: 61.1, durationMin: 183 });
  assert.deepEqual(computeFare({ ...trip, vehicle: 'comfort' }),
    { price: 440, commission: 22, distanceKm: 61.1, durationMin: 183 });
  assert.deepEqual(computeFare({ ...trip, vehicle: 'taxi' }),
    { price: 319, commission: 15.95, distanceKm: 61.1, durationMin: 183 });
});

test('commission is always 5% of price, rounded to 2 decimals', () => {
  for (const vehicle of VEHICLE_KEYS) {
    for (const [toLat, toLng] of [[29.32, 30.85], [29.41, 30.87], [29.47, 30.58]]) {
      const fare = computeFare({
        fromLat: 29.3084, fromLng: 30.8418, toLat, toLng, vehicle,
      });
      assert.equal(fare.commission, Math.round(fare.price * 0.05 * 100) / 100);
      assert.ok(Number.isInteger(fare.price));
      assert.ok(fare.price >= TIERS[vehicle].base);
    }
  }
});

test('computeFare rejects bad input', () => {
  assert.throws(
    () => computeFare({ ...STATION_TO_UNIVERSITY, vehicle: 'helicopter' }),
    RangeError);
  assert.throws(
    () => computeFare({ ...STATION_TO_UNIVERSITY, vehicle: undefined }),
    RangeError);
  assert.throws(
    () => computeFare({ ...STATION_TO_UNIVERSITY, fromLat: NaN, vehicle: 'economy' }),
    TypeError);
  assert.throws(
    () => computeFare({ ...STATION_TO_UNIVERSITY, toLng: '30.87', vehicle: 'economy' }),
    TypeError);
  assert.throws(
    () => computeFare({ ...STATION_TO_UNIVERSITY, toLat: Infinity, vehicle: 'economy' }),
    TypeError);
});
