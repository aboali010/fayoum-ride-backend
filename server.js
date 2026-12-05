const express = require('express');
const cors = require('cors');
const http = require('http');
const jwt = require('jsonwebtoken');
const { DatabaseSync } = require('node:sqlite');
const { Server } = require('socket.io');
const crypto = require('crypto');

const PORT = process.env.PORT || 3000;
const JWT_SECRET = process.env.JWT_SECRET || 'dev-secret';
const ADMIN_KEY = process.env.ADMIN_KEY || 'dev-admin';

// --- إعدادات Akedly ---
const AKEDLY_API_KEY = 'f9329089692f3c5eb4cc2387df75acade405c8455f524380d742018641702c4d';
const AKEDLY_PIPELINE_ID = '6b13093c039a7c29331e0038';
const AKEDLY_BASE_URL = 'https://api.akedly.io/api/v1.2';

const ORS_API_KEY = process.env.ORS_API_KEY || 'YOUR_ORS_API_KEY_HERE';
const ORS_URL = 'https://api.heigit.org/v2/directions/driving-car';

const db = new DatabaseSync('fayoum.db');
db.exec('PRAGMA journal_mode = WAL');

db.exec(`
CREATE TABLE IF NOT EXISTS users(id INTEGER PRIMARY KEY AUTOINCREMENT, phone TEXT UNIQUE, name TEXT, role TEXT CHECK(role IN('rider','driver')), created_at INTEGER);
CREATE TABLE IF NOT EXISTS otps(phone TEXT PRIMARY KEY, code TEXT, expires INTEGER, tries INTEGER DEFAULT 0);
CREATE TABLE IF NOT EXISTS drivers(
  user_id INTEGER PRIMARY KEY, 
  vehicle_model TEXT, 
  vehicle_color TEXT, 
  plate TEXT, 
  vehicle_type TEXT DEFAULT 'private',
  status TEXT DEFAULT 'pending', 
  online INTEGER DEFAULT 0, 
  lat REAL, 
  lng REAL
);
CREATE TABLE IF NOT EXISTS rides(id INTEGER PRIMARY KEY AUTOINCREMENT, rider_id INTEGER, driver_id INTEGER, from_name TEXT, to_name TEXT, from_lat REAL, from_lng REAL, to_lat REAL, to_lng REAL, vehicle TEXT, price REAL, status TEXT, created_at INTEGER, accepted_at INTEGER, finished_at INTEGER);
`);

const app = express();
app.set('trust proxy', 1);
app.use(cors({ origin: '*', methods: ['GET', 'POST'], allowedHeaders: ['Content-Type', 'Authorization', 'x-admin-key'] }));
app.use(express.json());
app.use(express.static('public'));

const server = http.createServer(app);
const io = new Server(server, { cors: { origin: '*' } });
const onlineDrivers = new Map();

const PLACES = [
  { id: 'station', name: 'محطة قطار الفيوم', lat: 29.3084, lng: 30.8418 },
  { id: 'cairo_stand', name: 'موقف القاهرة', lat: 29.31, lng: 30.84 },
  { id: 'hospital', name: 'مستشفى الفيوم العام', lat: 29.3105, lng: 30.844 },
  { id: 'university', name: 'جامعة الفيوم', lat: 29.319, lng: 30.87 },
  { id: 'sinnuris', name: 'سنورس', lat: 29.4134, lng: 30.8664 },
  { id: 'itsa', name: 'إطسا', lat: 29.2333, lng: 30.85 },
  { id: 'tamiya', name: 'طامية', lat: 29.4833, lng: 30.9667 },
  { id: 'tunis', name: 'قرية تونس', lat: 29.4678, lng: 30.5844 },
  { id: 'qarun', name: 'بحيرة قارون', lat: 29.47, lng: 30.6 },
  { id: 'rayan', name: 'وادي الريان', lat: 29.18, lng: 30.38 }
];

const VEHICLES = {
  tuktuk: { label: 'توك توك', base: 8, per_km: 3, per_min: 0.3 },
  economy: { label: 'عربية عادية', base: 12, per_km: 5, per_min: 0.5 },
  comfort: { label: 'عربية مريحة', base: 18, per_km: 8, per_min: 0.8 }
};

function haversineKm(lat1, lon1, lat2, lon2) {
  const R = 6371;
  const dLat = (lat2 - lat1) * Math.PI / 180;
  const dLon = (lon2 - lon1) * Math.PI / 180;
  const a = Math.sin(dLat / 2) ** 2 + Math.cos(lat1 * Math.PI / 180) * Math.cos(lat2 * Math.PI / 180) * Math.sin(dLon / 2) ** 2;
  return 2 * R * Math.asin(Math.sqrt(a));
}

function requireAuth(req, res, next) {
  const h = req.headers.authorization || '';
  const token = h.startsWith('Bearer ') ? h.slice(7) : null;
  if (!token) return res.status(401).json({ error: 'مطلوب تسجيل الدخول' });
  try {
    req.user = jwt.verify(token, JWT_SECRET);
    next();
  } catch {
    return res.status(401).json({ error: 'توكن غير صالح' });
  }
}

function requireAdmin(req, res, next) {
  if (req.headers['x-admin-key'] !== ADMIN_KEY) return res.status(403).json({ error: 'غير مصرح' });
  next();
}

// --- دالة توليد Proof-of-Work ---
function generatePow(challenge, difficulty = 4) {
  let nonce = 0;
  const target = '0'.repeat(difficulty);
  while (true) {
    const hash = crypto.createHash('sha256').update(challenge + nonce.toString()).digest('hex');
    if (hash.startsWith(target)) return { nonce, hash };
    nonce++;
  }
}

// --- 1. طلب كود OTP (عن طريق Akedly / WhatsApp) ---
app.post('/auth/otp', async (req, res) => {
  const { phone } = req.body;
  if (!phone || !/^01\d{9}$/.test(phone)) return res.status(400).json({ error: 'رقم غير صالح' });

  const internationalPhone = '+2' + phone;
  const clientIp = req.headers['x-forwarded-for']?.split(',')[0] || req.ip || '127.0.0.1';

  try {
    // 1. نطلب التحدي (Challenge) الأول
    const challengeRes = await fetch(`${AKEDLY_BASE_URL}/pow/challenge`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ pipelineID: AKEDLY_PIPELINE_ID })
    });
    const challengeData = await challengeRes.json();
    
    if (!challengeData.challenge) {
      console.error('No challenge received:', challengeData);
      return res.status(400).json({ error: 'فشل الحصول على تحدي الأمان' });
    }

    // 2. نولد حل الـ Proof-of-Work
    const powSolution = generatePow(challengeData.challenge);

    // 3. نبعت طلب الإرسال مع الحل
    const akedlyResponse = await fetch(`${AKEDLY_BASE_URL}/transactions/send`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${AKEDLY_API_KEY}`,
        'x-end-user-ip': clientIp
      },
      body: JSON.stringify({
        pipelineID: AKEDLY_PIPELINE_ID,
        phone: internationalPhone,
        pow: {
          challenge: challengeData.challenge,
          nonce: powSolution.nonce,
          hash: powSolution.hash
        }
      })
    });

    const akedlyData = await akedlyResponse.json();

    if (!akedlyResponse.ok) {
      console.error('Akedly Send Error:', JSON.stringify(akedlyData));
      return res.status(400).json({ error: akedlyData.message || 'فشل إرسال الكود على واتساب' });
    }

    const transactionReqID = akedlyData.data?.transactionReqID || akedlyData.transactionReqID;
    if (!transactionReqID) {
      console.error('No transactionReqID in response:', JSON.stringify(akedlyData));
      return res.status(400).json({ error: 'مشكلة في استجابة Akedly' });
    }
    
    const expires = Date.now() + 5 * 60000;
    
    db.prepare(`INSERT INTO otps(phone, code, expires, tries) VALUES(?, ?, ?, 0) ON CONFLICT(phone) DO UPDATE SET code=excluded.code, expires=excluded.expires, tries=0`)
      .run(phone, transactionReqID, expires);

    console.log(`OTP sent via WhatsApp to ${phone} (Transaction: ${transactionReqID})`);
    res.json({ ok: true, message: 'تم إرسال الكود على واتساب' });

  } catch (error) {
    console.error('Akedly Network Error:', error.message);
    res.status(500).json({ error: 'مشكلة في الاتصال بسيرفر الواتساب' });
  }
});

// --- 2. التحقق من كود OTP ---
app.post('/auth/verify', async (req, res) => {
  const { phone, code, name, role } = req.body;
  
  const otpRecord = db.prepare('SELECT * FROM otps WHERE phone = ?').get(phone);
  if (!otpRecord || otpRecord.expires < Date.now()) {
    return res.status(400).json({ error: 'الكود انتهت صلاحيته أو مش موجود' });
  }

  const transactionReqID = otpRecord.code;

  try {
    const akedlyResponse = await fetch(`${AKEDLY_BASE_URL}/transactions/verify`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${AKEDLY_API_KEY}`
      },
      body: JSON.stringify({
        transactionReqID: transactionReqID,
        otp: code
      })
    });

    const akedlyData = await akedlyResponse.json();

    if (!akedlyResponse.ok || !akedlyData.verified) {
      db.prepare('UPDATE otps SET tries = tries + 1 WHERE phone = ?').run(phone);
      return res.status(400).json({ error: 'الكود غلط يا بطل، جرب تاني.' });
    }

    db.prepare('DELETE FROM otps WHERE phone = ?').run(phone);

    let user = db.prepare('SELECT * FROM users WHERE phone = ?').get(phone);
    if (!user) {
      const info = db.prepare('INSERT INTO users(phone, name, role, created_at) VALUES(?, ?, ?, ?)').run(phone, name || 'مستخدم', role || 'rider', Date.now());
      user = { id: info.lastInsertRowid, phone, name, role: role || 'rider' };
      if (role === 'driver') {
        db.prepare('INSERT OR IGNORE INTO drivers(user_id, status) VALUES(?, ?)').run(user.id, 'pending');
      }
    }
    const token = jwt.sign({ id: user.id, role: user.role }, JWT_SECRET, { expiresIn: '30d' });
    res.json({ token, user });

  } catch (error) {
    console.error('Akedly Verify Error:', error.message);
    res.status(500).json({ error: 'مشكلة في التحقق من الكود' });
  }
});

app.post('/drivers/register', requireAuth, (req, res) => {
  if (req.user.role !== 'driver') return res.status(403).json({ error: 'أنت مش سواق' });
  const { vehicle_model, vehicle_color, plate, vehicle_type } = req.body;
  db.prepare('UPDATE drivers SET vehicle_model = ?, vehicle_color = ?, plate = ?, vehicle_type = ?, status = ? WHERE user_id = ?')
    .run(vehicle_model, vehicle_color, plate, vehicle_type || 'private', 'pending', req.user.id);
  res.json({ ok: true, message: 'بياناتك تحت المراجعة' });
});

app.get('/admin/drivers/pending', requireAdmin, (req, res) => {
  const rows = db.prepare(`
    SELECT u.id, u.phone, u.name, d.vehicle_model, d.vehicle_color, d.plate, d.vehicle_type, d.status
    FROM users u JOIN drivers d ON d.user_id = u.id
    WHERE d.status = 'pending'
  `).all();
  res.json(rows);
});

app.post('/admin/drivers/:id/approve', requireAdmin, (req, res) => {
  db.prepare("UPDATE drivers SET status='approved' WHERE user_id=?").run(req.params.id);
  res.json({ ok: true });
});

app.get('/places', (req, res) => res.json(PLACES));

app.post('/rides/quote', requireAuth, async (req, res) => {
  const { fromLat, fromLng, toLat, toLng } = req.body;
  let km = 0, durationMin = 0;
  try {
    const orsResponse = await fetch(`${ORS_URL}?api_key=${ORS_API_KEY}&start=${fromLng},${fromLat}&end=${toLng},${toLat}`);
    const orsData = await orsResponse.json();
    if (orsData.features && orsData.features.length > 0) {
      const summary = orsData.features[0].properties.summary;
      km = summary.distance / 1000;
      durationMin = summary.duration / 60;
    } else { throw new Error('No route'); }
  } catch (e) {
    km = Math.max(0.5, haversineKm(fromLat, fromLng, toLat, toLng));
    durationMin = km * 3; 
  }
  const options = {};
  for (const [key, v] of Object.entries(VEHICLES)) {
    const price = Math.round(v.base + (v.per_km * km) + (v.per_min * durationMin));
    options[key] = { label: v.label, price: Math.max(v.base, price) };
  }
  res.json({ km: Math.round(km * 10) / 10, duration_min: Math.round(durationMin), options });
});

app.post('/rides/request', requireAuth, (req, res) => {
  if (req.user.role !== 'rider') return res.status(403).json({ error: 'أنت مش راكب' });
  const { fromName, fromLat, fromLng, toName, toLat, toLng, vehicle } = req.body;
  
  const km = Math.max(0.5, haversineKm(fromLat, fromLng, toLat, toLng));
  const price = Math.max(VEHICLES[vehicle].base, Math.round(VEHICLES[vehicle].base + VEHICLES[vehicle].per_km * km));

  const info = db.prepare(`INSERT INTO rides(rider_id, from_name, from_lat, from_lng, to_name, to_lat, to_lng, vehicle, price, status, created_at) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, 'searching', ?)`).run(req.user.id, fromName, fromLat, fromLng, toName, toLat, toLng, vehicle, price, Date.now());
  const rideId = info.lastInsertRowid;

  const rideData = { id: rideId, from: fromName, to: toName, vehicle, price };
  onlineDrivers.forEach((driver) => {
    io.to(driver.socketId).emit('ride_request', rideData);
  });
  res.json({ ok: true, rideId });
});

app.post('/rides/:id/accept', requireAuth, (req, res) => {
  if (req.user.role !== 'driver') return res.status(403).json({ error: 'أنت مش سواق' });
  const rideId = req.params.id;
  const ride = db.prepare('SELECT * FROM rides WHERE id = ? AND status = ?').get(rideId, 'searching');
  if (!ride) return res.status(400).json({ error: 'الرحلة دي اتقبلت خلاص' });
  db.prepare('UPDATE rides SET driver_id = ?, status = ?, accepted_at = ? WHERE id = ?').run(req.user.id, 'accepted', Date.now(), rideId);
  res.json({ ok: true, message: 'تم قبول الرحلة' });
});

io.on('connection', socket => {
  socket.on('driver:online', ({ token, lat, lng }) => {
    try {
      const u = jwt.verify(token, JWT_SECRET);
      if (u.role !== 'driver')

@'
const express = require('express');
const cors = require('cors');
const http = require('http');
const jwt = require('jsonwebtoken');
const { DatabaseSync } = require('node:sqlite');
const { Server } = require('socket.io');
const crypto = require('crypto');

const PORT = process.env.PORT || 3000;
const JWT_SECRET = process.env.JWT_SECRET || 'dev-secret';
const ADMIN_KEY = process.env.ADMIN_KEY || 'dev-admin';

// --- إعدادات Akedly ---
const AKEDLY_API_KEY = 'f9329089692f3c5eb4cc2387df75acade405c8455f524380d742018641702c4d';
const AKEDLY_PIPELINE_ID = '6b13093c039a7c29331e0038';
const AKEDLY_BASE_URL = 'https://api.akedly.io/api/v1.2';

const ORS_API_KEY = process.env.ORS_API_KEY || 'YOUR_ORS_API_KEY_HERE';
const ORS_URL = 'https://api.heigit.org/v2/directions/driving-car';

const db = new DatabaseSync('fayoum.db');
db.exec('PRAGMA journal_mode = WAL');

db.exec(`
CREATE TABLE IF NOT EXISTS users(id INTEGER PRIMARY KEY AUTOINCREMENT, phone TEXT UNIQUE, name TEXT, role TEXT CHECK(role IN('rider','driver')), created_at INTEGER);
CREATE TABLE IF NOT EXISTS otps(phone TEXT PRIMARY KEY, code TEXT, expires INTEGER, tries INTEGER DEFAULT 0);
CREATE TABLE IF NOT EXISTS drivers(
  user_id INTEGER PRIMARY KEY, 
  vehicle_model TEXT, 
  vehicle_color TEXT, 
  plate TEXT, 
  vehicle_type TEXT DEFAULT 'private',
  status TEXT DEFAULT 'pending', 
  online INTEGER DEFAULT 0, 
  lat REAL, 
  lng REAL
);
CREATE TABLE IF NOT EXISTS rides(id INTEGER PRIMARY KEY AUTOINCREMENT, rider_id INTEGER, driver_id INTEGER, from_name TEXT, to_name TEXT, from_lat REAL, from_lng REAL, to_lat REAL, to_lng REAL, vehicle TEXT, price REAL, status TEXT, created_at INTEGER, accepted_at INTEGER, finished_at INTEGER);
`);

const app = express();
app.set('trust proxy', 1);
app.use(cors({ origin: '*', methods: ['GET', 'POST'], allowedHeaders: ['Content-Type', 'Authorization', 'x-admin-key'] }));
app.use(express.json());
app.use(express.static('public'));

const server = http.createServer(app);
const io = new Server(server, { cors: { origin: '*' } });
const onlineDrivers = new Map();

const PLACES = [
  { id: 'station', name: 'محطة قطار الفيوم', lat: 29.3084, lng: 30.8418 },
  { id: 'cairo_stand', name: 'موقف القاهرة', lat: 29.31, lng: 30.84 },
  { id: 'hospital', name: 'مستشفى الفيوم العام', lat: 29.3105, lng: 30.844 },
  { id: 'university', name: 'جامعة الفيوم', lat: 29.319, lng: 30.87 },
  { id: 'sinnuris', name: 'سنورس', lat: 29.4134, lng: 30.8664 },
  { id: 'itsa', name: 'إطسا', lat: 29.2333, lng: 30.85 },
  { id: 'tamiya', name: 'طامية', lat: 29.4833, lng: 30.9667 },
  { id: 'tunis', name: 'قرية تونس', lat: 29.4678, lng: 30.5844 },
  { id: 'qarun', name: 'بحيرة قارون', lat: 29.47, lng: 30.6 },
  { id: 'rayan', name: 'وادي الريان', lat: 29.18, lng: 30.38 }
];

const VEHICLES = {
  tuktuk: { label: 'توك توك', base: 8, per_km: 3, per_min: 0.3 },
  economy: { label: 'عربية عادية', base: 12, per_km: 5, per_min: 0.5 },
  comfort: { label: 'عربية مريحة', base: 18, per_km: 8, per_min: 0.8 }
};

function haversineKm(lat1, lon1, lat2, lon2) {
  const R = 6371;
  const dLat = (lat2 - lat1) * Math.PI / 180;
  const dLon = (lon2 - lon1) * Math.PI / 180;
  const a = Math.sin(dLat / 2) ** 2 + Math.cos(lat1 * Math.PI / 180) * Math.cos(lat2 * Math.PI / 180) * Math.sin(dLon / 2) ** 2;
  return 2 * R * Math.asin(Math.sqrt(a));
}

function requireAuth(req, res, next) {
  const h = req.headers.authorization || '';
  const token = h.startsWith('Bearer ') ? h.slice(7) : null;
  if (!token) return res.status(401).json({ error: 'مطلوب تسجيل الدخول' });
  try {
    req.user = jwt.verify(token, JWT_SECRET);
    next();
  } catch {
    return res.status(401).json({ error: 'توكن غير صالح' });
  }
}

function requireAdmin(req, res, next) {
  if (req.headers['x-admin-key'] !== ADMIN_KEY) return res.status(403).json({ error: 'غير مصرح' });
  next();
}

// --- دالة توليد Proof-of-Work ---
function generatePow(challenge, difficulty = 4) {
  let nonce = 0;
  const target = '0'.repeat(difficulty);
  while (true) {
    const hash = crypto.createHash('sha256').update(challenge + nonce.toString()).digest('hex');
    if (hash.startsWith(target)) return { nonce, hash };
    nonce++;
  }
}

// --- 1. طلب كود OTP (عن طريق Akedly / WhatsApp) ---
app.post('/auth/otp', async (req, res) => {
  const { phone } = req.body;
  if (!phone || !/^01\d{9}$/.test(phone)) return res.status(400).json({ error: 'رقم غير صالح' });

  const internationalPhone = '+2' + phone;
  const clientIp = req.headers['x-forwarded-for']?.split(',')[0] || req.ip || '127.0.0.1';

  try {
    // 1. نطلب التحدي (Challenge) الأول
    const challengeRes = await fetch(`${AKEDLY_BASE_URL}/pow/challenge`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ pipelineID: AKEDLY_PIPELINE_ID })
    });
    const challengeData = await challengeRes.json();
    
    if (!challengeData.challenge) {
      console.error('No challenge received:', challengeData);
      return res.status(400).json({ error: 'فشل الحصول على تحدي الأمان' });
    }

    // 2. نولد حل الـ Proof-of-Work
    const powSolution = generatePow(challengeData.challenge);

    // 3. نبعت طلب الإرسال مع الحل
    const akedlyResponse = await fetch(`${AKEDLY_BASE_URL}/transactions/send`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${AKEDLY_API_KEY}`,
        'x-end-user-ip': clientIp
      },
      body: JSON.stringify({
        pipelineID: AKEDLY_PIPELINE_ID,
        phone: internationalPhone,
        pow: {
          challenge: challengeData.challenge,
          nonce: powSolution.nonce,
          hash: powSolution.hash
        }
      })
    });

    const akedlyData = await akedlyResponse.json();

    if (!akedlyResponse.ok) {
      console.error('Akedly Send Error:', JSON.stringify(akedlyData));
      return res.status(400).json({ error: akedlyData.message || 'فشل إرسال الكود على واتساب' });
    }

    const transactionReqID = akedlyData.data?.transactionReqID || akedlyData.transactionReqID;
    if (!transactionReqID) {
      console.error('No transactionReqID in response:', JSON.stringify(akedlyData));
      return res.status(400).json({ error: 'مشكلة في استجابة Akedly' });
    }
    
    const expires = Date.now() + 5 * 60000;
    
    db.prepare(`INSERT INTO otps(phone, code, expires, tries) VALUES(?, ?, ?, 0) ON CONFLICT(phone) DO UPDATE SET code=excluded.code, expires=excluded.expires, tries=0`)
      .run(phone, transactionReqID, expires);

    console.log(`OTP sent via WhatsApp to ${phone} (Transaction: ${transactionReqID})`);
    res.json({ ok: true, message: 'تم إرسال الكود على واتساب' });

  } catch (error) {
    console.error('Akedly Network Error:', error.message);
    res.status(500).json({ error: 'مشكلة في الاتصال بسيرفر الواتساب' });
  }
});

// --- 2. التحقق من كود OTP ---
app.post('/auth/verify', async (req, res) => {
  const { phone, code, name, role } = req.body;
  
  const otpRecord = db.prepare('SELECT * FROM otps WHERE phone = ?').get(phone);
  if (!otpRecord || otpRecord.expires < Date.now()) {
    return res.status(400).json({ error: 'الكود انتهت صلاحيته أو مش موجود' });
  }

  const transactionReqID = otpRecord.code;

  try {
    const akedlyResponse = await fetch(`${AKEDLY_BASE_URL}/transactions/verify`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${AKEDLY_API_KEY}`
      },
      body: JSON.stringify({
        transactionReqID: transactionReqID,
        otp: code
      })
    });

    const akedlyData = await akedlyResponse.json();

    if (!akedlyResponse.ok || !akedlyData.verified) {
      db.prepare('UPDATE otps SET tries = tries + 1 WHERE phone = ?').run(phone);
      return res.status(400).json({ error: 'الكود غلط يا بطل، جرب تاني.' });
    }

    db.prepare('DELETE FROM otps WHERE phone = ?').run(phone);

    let user = db.prepare('SELECT * FROM users WHERE phone = ?').get(phone);
    if (!user) {
      const info = db.prepare('INSERT INTO users(phone, name, role, created_at) VALUES(?, ?, ?, ?)').run(phone, name || 'مستخدم', role || 'rider', Date.now());
      user = { id: info.lastInsertRowid, phone, name, role: role || 'rider' };
      if (role === 'driver') {
        db.prepare('INSERT OR IGNORE INTO drivers(user_id, status) VALUES(?, ?)').run(user.id, 'pending');
      }
    }
    const token = jwt.sign({ id: user.id, role: user.role }, JWT_SECRET, { expiresIn: '30d' });
    res.json({ token, user });

  } catch (error) {
    console.error('Akedly Verify Error:', error.message);
    res.status(500).json({ error: 'مشكلة في التحقق من الكود' });
  }
});

app.post('/drivers/register', requireAuth, (req, res) => {
  if (req.user.role !== 'driver') return res.status(403).json({ error: 'أنت مش سواق' });
  const { vehicle_model, vehicle_color, plate, vehicle_type } = req.body;
  db.prepare('UPDATE drivers SET vehicle_model = ?, vehicle_color = ?, plate = ?, vehicle_type = ?, status = ? WHERE user_id = ?')
    .run(vehicle_model, vehicle_color, plate, vehicle_type || 'private', 'pending', req.user.id);
  res.json({ ok: true, message: 'بياناتك تحت المراجعة' });
});

app.get('/admin/drivers/pending', requireAdmin, (req, res) => {
  const rows = db.prepare(`
    SELECT u.id, u.phone, u.name, d.vehicle_model, d.vehicle_color, d.plate, d.vehicle_type, d.status
    FROM users u JOIN drivers d ON d.user_id = u.id
    WHERE d.status = 'pending'
  `).all();
  res.json(rows);
});

app.post('/admin/drivers/:id/approve', requireAdmin, (req, res) => {
  db.prepare("UPDATE drivers SET status='approved' WHERE user_id=?").run(req.params.id);
  res.json({ ok: true });
});

app.get('/places', (req, res) => res.json(PLACES));

app.post('/rides/quote', requireAuth, async (req, res) => {
  const { fromLat, fromLng, toLat, toLng } = req.body;
  let km = 0, durationMin = 0;
  try {
    const orsResponse = await fetch(`${ORS_URL}?api_key=${ORS_API_KEY}&start=${fromLng},${fromLat}&end=${toLng},${toLat}`);
    const orsData = await orsResponse.json();
    if (orsData.features && orsData.features.length > 0) {
      const summary = orsData.features[0].properties.summary;
      km = summary.distance / 1000;
      durationMin = summary.duration / 60;
    } else { throw new Error('No route'); }
  } catch (e) {
    km = Math.max(0.5, haversineKm(fromLat, fromLng, toLat, toLng));
    durationMin = km * 3; 
  }
  const options = {};
  for (const [key, v] of Object.entries(VEHICLES)) {
    const price = Math.round(v.base + (v.per_km * km) + (v.per_min * durationMin));
    options[key] = { label: v.label, price: Math.max(v.base, price) };
  }
  res.json({ km: Math.round(km * 10) / 10, duration_min: Math.round(durationMin), options });
});

app.post('/rides/request', requireAuth, (req, res) => {
  if (req.user.role !== 'rider') return res.status(403).json({ error: 'أنت مش راكب' });
  const { fromName, fromLat, fromLng, toName, toLat, toLng, vehicle } = req.body;
  
  const km = Math.max(0.5, haversineKm(fromLat, fromLng, toLat, toLng));
  const price = Math.max(VEHICLES[vehicle].base, Math.round(VEHICLES[vehicle].base + VEHICLES[vehicle].per_km * km));

  const info = db.prepare(`INSERT INTO rides(rider_id, from_name, from_lat, from_lng, to_name, to_lat, to_lng, vehicle, price, status, created_at) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, 'searching', ?)`).run(req.user.id, fromName, fromLat, fromLng, toName, toLat, toLng, vehicle, price, Date.now());
  const rideId = info.lastInsertRowid;

  const rideData = { id: rideId, from: fromName, to: toName, vehicle, price };
  onlineDrivers.forEach((driver) => {
    io.to(driver.socketId).emit('ride_request', rideData);
  });
  res.json({ ok: true, rideId });
});

app.post('/rides/:id/accept', requireAuth, (req, res) => {
  if (req.user.role !== 'driver') return res.status(403).json({ error: 'أنت مش سواق' });
  const rideId = req.params.id;
  const ride = db.prepare('SELECT * FROM rides WHERE id = ? AND status = ?').get(rideId, 'searching');
  if (!ride) return res.status(400).json({ error: 'الرحلة دي اتقبلت خلاص' });
  db.prepare('UPDATE rides SET driver_id = ?, status = ?, accepted_at = ? WHERE id = ?').run(req.user.id, 'accepted', Date.now(), rideId);
  res.json({ ok: true, message: 'تم قبول الرحلة' });
});

io.on('connection', socket => {
  socket.on('driver:online', ({ token, lat, lng }) => {
    try {
      const u = jwt.verify(token, JWT_SECRET);
      if (u.role !== 'driver') return;
      const driver = db.prepare("SELECT status FROM drivers WHERE user_id = ?").get(u.id);
      if (!driver || driver.status !== 'approved') {
        socket.emit('error:not_approved', 'لازم يتم الموافقة عليك الأول');
        return;
      }
      onlineDrivers.set(u.id, { socketId: socket.id, lat, lng, userId: u.id });
      db.prepare('UPDATE drivers SET online = 1, lat = ?, lng = ? WHERE user_id = ?').run(lat, lng, u.id);
      io.emit('driver:location_update', { driverId: u.id, lat, lng });
    } catch {}
  });

  socket.on('driver:location', ({ token, lat, lng }) => {
    try {
      const u = jwt.verify(token, JWT_SECRET);
      const d = onlineDrivers.get(u.id);
      if (d) { d.lat = lat; d.lng = lng; }
      db.prepare('UPDATE drivers SET lat = ?, lng = ? WHERE user_id = ?').run(lat, lng, u.id);
      io.emit('driver:location_update', { driverId: u.id, lat, lng });
    } catch {}
  });

  socket.on('disconnect', () => {
    for (const [id, d] of onlineDrivers) {
      if (d.socketId === socket.id) {
        onlineDrivers.delete(id);
        db.prepare('UPDATE drivers SET online = 0 WHERE user_id = ?').run(id);
        break;
      }
    }
  });
});

server.listen(PORT, '0.0.0.0', () => console.log(`Fayoum Ride API on :${PORT}`));
