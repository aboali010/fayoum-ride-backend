'use strict';

/**
 * Pure fare logic for Fayoum Ride.
 *
 * This mirrors `FayoumCatalog` in the Android app exactly
 * (app/src/main/java/com/example/data/FayoumCatalog.kt):
 *   - haversine distance, Earth radius 6371 km
 *   - adjustedKm = max(0.5, rawKm * 1.3)          (road factor)
 *   - durationMin = max(2, round(adjustedKm * 3))
 *   - price = max(round(base), round(base + perKm * adjustedKm + perMin * durationMin))
 *   - commission = round(price * 0.05 * 100) / 100
 *   - distanceKm reported rounded to 1 decimal place, like the app quote
 *
 * No Firebase imports here, so this module can be unit-tested with plain
 * `node --test` and no installed dependencies.
 */

const ROAD_FACTOR = 1.3;
const MIN_ADJUSTED_KM = 0.5;
const COMMISSION_RATE = 0.05;
const EARTH_RADIUS_KM = 6371.0;

const TIERS = Object.freeze({
  motorcycle: Object.freeze({ base: 5, perKm: 2.0, perMin: 0.2 }),
  economy: Object.freeze({ base: 8, perKm: 3.5, perMin: 0.3 }),
  comfort: Object.freeze({ base: 12, perKm: 5.5, perMin: 0.5 }),
  taxi: Object.freeze({ base: 10, perKm: 4.0, perMin: 0.35 }),
});

const VEHICLE_KEYS = Object.freeze(Object.keys(TIERS));

function isValidVehicle(vehicle) {
  return typeof vehicle === 'string' &&
    Object.prototype.hasOwnProperty.call(TIERS, vehicle);
}

function toRadians(degrees) {
  return (degrees * Math.PI) / 180;
}

/**
 * Great-circle distance in km. Same formula as FayoumCatalog.haversineKm.
 */
function haversineKm(lat1, lon1, lat2, lon2) {
  const dLat = toRadians(lat2 - lat1);
  const dLon = toRadians(lon2 - lon1);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRadians(lat1)) *
      Math.cos(toRadians(lat2)) *
      Math.sin(dLon / 2) ** 2;
  return 2.0 * EARTH_RADIUS_KM * Math.asin(Math.sqrt(a));
}

/**
 * Compute the fare for a trip.
 *
 * @param {{fromLat:number, fromLng:number, toLat:number, toLng:number,
 *          vehicle:string}} input
 * @returns {{price:number, commission:number, distanceKm:number,
 *            durationMin:number}}
 *   price is whole EGP, commission is EGP rounded to 2 decimals,
 *   distanceKm is the road-adjusted distance rounded to 1 decimal.
 * @throws {TypeError} on non-finite coordinates
 * @throws {RangeError} on an unknown vehicle tier
 */
function computeFare({ fromLat, fromLng, toLat, toLng, vehicle }) {
  for (const [name, value] of Object.entries({ fromLat, fromLng, toLat, toLng })) {
    if (typeof value !== 'number' || !Number.isFinite(value)) {
      throw new TypeError(`${name} must be a finite number`);
    }
  }
  if (!isValidVehicle(vehicle)) {
    throw new RangeError(`unknown vehicle tier: ${String(vehicle)}`);
  }

  const tier = TIERS[vehicle];
  const rawKm = haversineKm(fromLat, fromLng, toLat, toLng);
  const adjustedKm = Math.max(MIN_ADJUSTED_KM, rawKm * ROAD_FACTOR);
  const distanceKm = Math.round(adjustedKm * 10) / 10;
  const durationMin = Math.max(2, Math.round(adjustedKm * 3));
  const rawPrice = tier.base + tier.perKm * adjustedKm + tier.perMin * durationMin;
  const price = Math.max(Math.round(tier.base), Math.round(rawPrice));
  const commission = Math.round(price * COMMISSION_RATE * 100) / 100;

  return { price, commission, distanceKm, durationMin };
}

module.exports = {
  COMMISSION_RATE,
  ROAD_FACTOR,
  MIN_ADJUSTED_KM,
  TIERS,
  VEHICLE_KEYS,
  isValidVehicle,
  haversineKm,
  computeFare,
};
