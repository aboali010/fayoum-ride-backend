# Fayoum Ride – Backend

## التشغيل
```
npm install
cp .env.example .env   # غيّر الأسرار
export $(cat .env | xargs) && npm start
```
Node 18+ مطلوب. الكود OTP بيتطبع في الكونسول لحد ما تربط بوابة SMS.

## تدفق الرحلة
1. `POST /auth/otp` ← `POST /auth/verify` (يرجع JWT)
2. راكب: `POST /rides/quote` ← `POST /rides` (يبعث العرض لسواقين متصلين في 6 كم بنفس نوع المركبة)
3. سواق: يستقبل `ride:offer` على Socket.io ← `POST /rides/:id/accept` (أول سواق يقبل يكسب)
4. السواق: `status` = arrived ← started ← completed (العمولة 12% تتحسب هنا)
5. `POST /rides/:id/rate`

## Socket.io
الاتصال بـ `auth: { token }`. أحداث: `ride:offer`، `ride:update`، `driver:location` (السواق يبعت lat/lng كل 3-5 ثواني).

## الإدارة
الهيدر `x-admin-key`: `GET /admin/drivers?status=pending`، `POST /admin/drivers/:userId/approve|suspend`، `GET /admin/stats`.

## التسعير
`السعر = (أساسي + سعر الكم × المسافة × 1.3)` يتقرب لأقرب 5 جنيه مع حد أدنى. ثابت قبل الطلب. القيم في `VEHICLES` داخل server.js.

## لسه ناقص قبل الإطلاق
- تطبيقات الموبايل (Flutter) ولوحة إدارة ويب
- ربط بوابة دفع (Paymob/Fawry) وبوابة SMS
- رفع مستندات السواق وتخزينها
- Google Maps Directions للمسافة والوقت الحقيقيين بدل الخط المستقيم × 1.3
- إشعارات Push (FCM)، وترحيل لـ PostgreSQL عند التوسع
- Rate limiting وHTTPS وتقييد CORS ونسخ احتياطي
- ترخيص جهاز تنظيم النقل البري وتأمين وسياسة خصوصية
