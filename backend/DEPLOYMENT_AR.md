# نشر خادم Mobility DZ — دليل مبسط

هذه الخطوات مطلوبة لتفعيل تسجيل SMS الحقيقي. ملف APK الحالي يعمل بوضع تجريبي، ولا يرسل رسائل SMS قبل إكمال النشر وإضافة أسرار Twilio.

## 1) إنشاء حسابات الخدمة
1. أنشئ حساباً في Render واربطه بحساب GitHub الذي يحتوي مستودع `MobilityDZ_Android_Project.zip`.
2. أنشئ حساب Twilio وفعّل خدمة Verify، ثم تحقق من دعم إرسال SMS إلى الجزائر واختبر Mobilis وDjezzy وOoredoo قبل الإطلاق.
3. لا ترسل مفاتيح Twilio أو مفاتيح JWT في محادثة أو داخل ملفات Android.

## 2) نشر الخادم وقاعدة البيانات
1. في Render اختر **New → Blueprint**.
2. اختر مستودع GitHub الخاص بالمشروع واترك Render يقرأ ملف `render.yaml` من جذر المستودع.
3. راجع إنشاء خدمتين: `mobility-dz-api` و`mobility-dz-db` ثم ابدأ النشر.
4. انتظر اكتمال النشر. ستحصل على عنوان HTTPS للخادم مثل `https://mobility-dz-api.onrender.com`.
5. افتح إعدادات خدمة API وأضف المتغيرات السرية الناقصة كما هو موضح أدناه، ثم أعد النشر.

## 3) إنشاء مفاتيح JWT
أنشئ زوج RSA 2048 على جهاز آمن أو بيئة موثوقة. لا تضع المفتاح الخاص في GitHub أو APK.

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt-private.pem
openssl pkey -in jwt-private.pem -pubout -out jwt-public.pem
base64 -w0 jwt-private.pem
base64 -w0 jwt-public.pem
```

ضع ناتج المفتاح الخاص في `JWT_PRIVATE_KEY_BASE64` وناتج المفتاح العام في `JWT_PUBLIC_KEY_BASE64` داخل Environment في Render.

## 4) متغيرات Render

| المتغير | القيمة |
|---|---|
| `JWT_ISSUER` | عنوان HTTPS للخادم مع `/` في النهاية، مثال `https://mobility-dz-api.onrender.com/` |
| `JWT_AUDIENCE` | `mobility-dz-api` |
| `JWT_PUBLIC_KEY_BASE64` | المفتاح العام المشفر Base64 |
| `JWT_PRIVATE_KEY_BASE64` | المفتاح الخاص المشفر Base64 — سري |
| `TWILIO_ACCOUNT_SID` | من لوحة Twilio |
| `TWILIO_AUTH_TOKEN` | من لوحة Twilio — سري |
| `TWILIO_VERIFY_SERVICE_SID` | معرّف خدمة Verify |
| `DATABASE_URL` | يربطه Blueprint بقاعدة البيانات تلقائياً |

لا تضع أي قيمة حقيقية في ملف `.env.example` أو GitHub. تأكد من تطابق `JWT_ISSUER` تماماً مع قيمة `iss` التي سيصدرها الخادم.

## 5) اختبار الخادم
افتح `https://YOUR-SERVICE.onrender.com/health`. النتيجة المطلوبة بعد إعداد قاعدة البيانات: `status: ok` و`database: connected`. يجب أن تكون `smsProviderConfigured: true` بعد إدخال بيانات Twilio.

## 6) ربط APK بعنوان الخادم
في إعدادات مستودع GitHub افتح **Settings → Secrets and variables → Actions → Variables**، ثم أضف متغيراً باسم `MOBILITY_API_BASE_URL` وقيمته عنوان HTTPS للخادم دون مسار إضافي، مثال `https://mobility-dz-api.onrender.com`.

بعد ذلك افتح **Actions → Build Android APK and check API → Run workflow**. سيبني سير العمل APK باستخدام عنوان API الذي أدخلته.

## حدود النسخة الحالية
- الخادم يدعم OTP وملف العميل وطلبات الرحلات الأساسية وسجل الرحلات.
- Android يعرض تسجيل OTP ويخزن رمز الدخول مشفراً، لكن إنشاء الرحلة من الواجهة لا يزال محلياً في هذه النسخة.
- لا يوجد بعد توزيع آلي للسائقين أو حسابات سائق موثقة أو خرائط ومسارات GPS مباشرة أو دفع إلكتروني أو محادثة أو لوحة إدارة.
- لا تعتبر الخدمة جاهزة للإطلاق التجاري قبل اختبارات أمنية وتشغيلية وقانونية وتجارب SMS حقيقية.
