# cots-sms

داشبورد رسائل شخصي: تطبيق اندرويد بيلقط SMS وإشعارات التطبيقات، يعرضها في شاشة واحدة على الجهاز، ويبعت نسخة لبوت تليجرام على طول. في نفس الريبو: worker على Cloudflare بيشغّل البوت ويخزّن الرسائل، و GitHub Actions بتطلع الـ APK جاهز للتحميل.

```
android/   تطبيق Kotlin + Compose + Room
worker/    Cloudflare Worker + D1 + Telegram bot
.github/   بناء الـ APK + نشر الـ worker
```

---

## 1. البوت على تليجرام

1. كلّم [@BotFather](https://t.me/BotFather) واعمل بوت جديد، خد التوكن.
2. ابدأ محادثة مع البوت، ابعتله أي رسالة، وبعدين افتح:

```
https://api.telegram.org/bot<TOKEN>/getUpdates
```

هتلاقي `"chat":{"id":123456789}` — ده الـ `OWNER_CHAT_ID`.

> التوكن اللي بيتكتب في الكود أو يتعمله commit بيبقى ملك أي حد بيشوف الريبو. خليه في Secrets بس، ولو اتكتب في مكان عام اعمله revoke من BotFather فورًا.

## 2. نشر الـ worker

```bash
cd worker
npm install

# 1) اعمل الداتابيز
npx wrangler d1 create cots-sms
# حط الـ database_id اللي طلع في wrangler.toml مكان FILL_WITH_YOUR_D1_ID

# 2) حط الأسرار
npx wrangler secret put BOT_TOKEN        # توكن البوت
npx wrangler secret put OWNER_CHAT_ID    # رقم الشات
npx wrangler secret put INGEST_SECRET    # أي سر طويل، ده اللي التطبيق بيبعته
npx wrangler secret put WEBHOOK_SECRET   # أي سر تاني، بيدخل في رابط الويبهوك

# 3) الجدول
npx wrangler d1 execute cots-sms --remote --file=./schema.sql

# 4) النشر
npx wrangler deploy
```

بعد النشر، اربط الويبهوك (بدّل النطاق والسر):

```bash
curl "https://api.telegram.org/bot<TOKEN>/setWebhook?url=https://cots-sms.<ID>.workers.dev/tg?k=<WEBHOOK_SECRET>"
curl "https://api.telegram.org/bot<TOKEN>/getWebhookInfo"
```

### نقاط إدارية على الـ worker

```
GET /          فحص حياة
GET /setup     يربط ويبهوك تليجرام تلقائيًا   (هيدر X-Bench-Secret)
GET /diag      البوت + الويبهوك + صاحب الشات  (هيدر X-Bench-Secret)
POST /ingest   مستقبل الرسائل من التطبيق      (هيدر X-Bench-Secret)
POST /tg       ويبهوك تليجرام                 (?k=WEBHOOK_SECRET)
```

```bash
curl -H "X-Bench-Secret: $INGEST_SECRET" https://cots-sms.ahmedakram19.workers.dev/setup
curl -H "X-Bench-Secret: $INGEST_SECRET" https://cots-sms.ahmedakram19.workers.dev/diag
```

### أوامر البوت

```
/recent [n]      آخر الرسائل
/today           رسائل النهارده
/search كلمة     بحث في النص
/from اسم        كل رسائل شخص
/apps            التطبيقات وعدد رسائلها (أزرار)
/stats           إحصائيات + أعلى ٥ تطبيقات
/mute <pkg>      كتم تطبيق
/unmute <pkg>    رفع الكتم
/muted           اللي مكتوم
```

كل رسالة جديدة بتوصل للشات لوحدها كـ HTML formatted. البوت بيرد على صاحب الشات بس (`OWNER_CHAT_ID`)، أي شات تاني بيتجاهله.

## 3. التطبيق

### من GitHub Actions

كل push على `android/**` بيبني APK. نزّله من:

```
Actions → android → آخر run → Artifacts → cots-sms-debug
```

ولو عملت tag `v1.0.0` بيتنشر في Releases على طول.

### من الجهاز

محتاج JDK 17 و Android SDK (platform 35) و Gradle 8.11+. لو مش عندك wrapper:

```bash
cd android
gradle wrapper --gradle-version 8.11.1   # مرة واحدة بس
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

من غير adb: انسخ الـ APK على الموبايل وثبّته، وفعّل «تثبيت من مصادر غير معروفة» للتطبيق اللي بتفتح بيه الملف.

### أول تشغيل

1. **صلاحية الرسائل** — من البانر أو الإعدادات.
2. **قراءة الإشعارات** — Settings → Notification access → فعّل cots-sms. من غيرها مش هيقدر يقرا واتساب/تليجرام.
3. **الإعدادات → طريقة الإرسال**:
   - `Worker` — حط رابط الـ worker و`INGEST_SECRET` (الوضع الكامل، البوت بيرد على الأوامر).
   - `Telegram مباشر` — حط التوكن والـ chat id (بدون سيرفر، إرسال بس من غير أوامر).
4. **جرّب الإرسال** — لو ظهرت رسالة الاختبار في الشات، الطريق شغال.
5. **استثناء من توفير البطارية** — Xiaomi/Huawei/Samsung بيقتلوا خدمات الخلفية.

## 4. أسرار الريبو لـ Actions

`Settings → Secrets and variables → Actions`:

```
CLOUDFLARE_API_TOKEN    لازم للنشر (Workers + D1 edit)
CLOUDFLARE_ACCOUNT_ID
BOT_TOKEN
OWNER_CHAT_ID
INGEST_SECRET
WEBHOOK_SECRET
```

الـ workflow بتاع الـ worker بيتخطى النشر بهدوء لو `CLOUDFLARE_API_TOKEN` مش موجود.

## حدود معروفة

- **RCS** في Google Messages مش بيرمي `SMS_RECEIVED` — بيتلقط من الإشعار.
- تطبيقات بتخفي نص الإشعار على شاشة القفل (`setPublicVersion`) — الاسم بس بيبان.
- وقت البوت بيحسب بالتوقيت العالمي (UTC) — الرسالة نفسها فيها التاريخ الصح من الجهاز.
- مفيش تخزين سحابي إلا اختياريًا في D1، والمخزن الأساسي على الموبايل.

---

Built by ☠ SYSTEM BREACHED ☠ — ◥꧁ SHΔDØW HΛCKΞR ꧂◤
