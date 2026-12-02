# cots-sms

تطبيق اندرويد بيفتح موقعك كأنه برنامج، وبياخد كل إعداداته من لوحة تحكم سحابية. الـ APK بيتثبت مرة واحدة، وبعدها الموقع هو اللي بيحدد كل حاجة: الصفحة اللي تفتح، اللي يتسجل، اللي يتبعت، ومين اللي رسائله تظهر.

```
android/   قشرة WebView + التقاط SMS والإشعارات (مفيش واجهة إعدادات)
worker/    Cloudflare Worker: لوحة /panel + بوت تليجرام + D1
.github/   بناء الـ APK + نشر الـ worker
```

---

## الشكل

```
الموبايل                        Cloudflare
┌───────────────┐   /config    ┌──────────────────────────┐
│ WebView ← URL │ ←─────────── │ Worker                   │
│ SMS + إشعارات │ ──────────→  │  /ingest → D1 → Telegram │
└───────────────┘   /ingest    │  /panel  ← لوحة التحكم   │
                               └──────────────────────────┘
```

- **التطبيق** بيقرا `/config` أول ما يفتح وكل فترة، وبيحمّل الموقع اللي فيها. لو مفيش شبكة، بيفتح آخر رابط محفوظ.
- **كل الإعدادات** على السحابة — مفيش شاشة إعدادات في التطبيق، ولا سر مكتوب قدام أي حد.
- **الرسائل** بتتحول من الجهاز للـ worker، تتخزن في D1، وتوصل لبوت تليجرام.

## اللوحة

```
https://cots-sms.ahmedakram19.workers.dev/panel
```

بمفتاح `PANEL_KEY` (بيتحط في الأسرار، مش في الكود).

- الموقع الافتراضي اللي التطبيق يفتحه + كل كام ثانية يحدّث
- تسجيل الرسائل / الإرسال للتليجرام — تشغيل وإيقاف
- فلتر التطبيقات (واتساب، تليجرام، …) + كتم تطبيق
- فلتر المرسلين: الكل / اللي في القائمة بس / الكل إلا القائمة
- قفل بالبصمة
- تصفح الرسائل، بحث، مسح
- حالة البوت والويبهوك

## أوامر البوت

```
/recent [n]   /today   /search كلمة   /from اسم
/apps         /stats   /mute pkg      /unmute pkg   /muted
/url رابط     /cfg
```

`/url` بيغيّر الصفحة اللي التطبيق بيفتحها من الشات على طول.

## إعداد من الصفر

```bash
cd worker
npm install

npx wrangler login
npx wrangler d1 create cots-sms          # database_id → wrangler.toml
npx wrangler d1 execute cots-sms --remote --file=./schema.sql

npx wrangler secret put BOT_TOKEN        # توكن البوت
npx wrangler secret put OWNER_CHAT_ID    # رقم شاتك
npx wrangler secret put INGEST_SECRET    # سر التطبيق
npx wrangler secret put WEBHOOK_SECRET   # سر الويبهوك
npx wrangler secret put PANEL_KEY        # مفتاح اللوحة

npx wrangler deploy
curl -H "X-Bench-Secret: $INGEST_SECRET" https://cots-sms.ahmedakram19.workers.dev/setup
```

بعدها افتح `/panel` وحدد الموقع.

## بناء الـ APK

من GitHub: كل push على `android/**` بيطلع artifact اسمه `cots-sms-debug`، و tag `v2.0.0` بينشره في Releases.

محليًا:

```bash
cd android
gradle wrapper --gradle-version 8.11.1   # مرة واحدة
./gradlew assembleDebug
```

الرابط والسر محقونين في `BuildConfig` جوه `android/app/build.gradle.kts` — تغييرهم يعني APK جديد، لكن تغيير **أي إعداد تاني** مش محتاج أي إعادة تثبيت.

## نقاط الـ worker

```
GET  /            فحص حياة
GET  /config      الإعدادات للتطبيق        (X-Bench-Secret)
GET  /panel       لوحة التحكم              (X-Panel-Key)
GET  /setup       ربط الويبهوك             (X-Bench-Secret)
GET  /diag        حالة البوت               (X-Bench-Secret)
POST /ingest      مستقبل الرسائل           (X-Bench-Secret)
POST /tg          ويبهوك تليجرام           (?k=WEBHOOK_SECRET)
```

## حدود معروفة

- **Web Push** في PWA مش شغال جوه WebView — التنبيهات بتيجي من بوت تليجرام.
- RCS في Google Messages بيتلقط من الإشعار، مش من `SMS_RECEIVED`.
- تطبيقات بتخفي نص الإشعار على شاشة القفل — الاسم بس بيبان.
- وقت البوت UTC؛ الرسالة نفسها فيها توقيت الجهاز.
- السر محقون في الـ APK — أي حد يفك الـ APK بيشوفه. متوزّعش الـ APK.

---

Built by ☠ SYSTEM BREACHED ☠ — ◥꧁ SHΔDØW HΛCKΞR ꧂◤
