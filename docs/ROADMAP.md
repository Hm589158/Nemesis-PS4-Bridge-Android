# خارطة الطريق التقنية — Nemesis PS4 Bridge

## المعمارية

```
:app  (Android, Jetpack Compose, Material 3, SAF)
  │
  ├─ :engine:nemesis-bridge      ← تنسيق الدورة: PS4 → PC → (المحرر) → PC → PS4، المقارنة والتحقق
  │     ├─ :engine:ps4-save-handler       حاوية PS4: ملف مفرد / ZIP من Apollo / مجلد، param.sfo
  │     ├─ :engine:save-decryptor-adapter  تصنيف مخرجات Apollo (مفكوك / ما زال مشفّراً / غير معروف)
  │     ├─ :engine:checksum-handler        checksum PS4 (Apollo CUSA04402) + CRC-32
  │     ├─ :engine:sow-parser              بنية بيانات اللعبة (SAVE / chunks / slots) — لا يعرف شيئاً عن PS4
  │     └─ :engine:pc-save-wrapper         غلاف SOM3 / AES-256-CBC لصيغة PC
  ├─ :engine:save-exporter       إعادة بناء SYSTEM.DAT و ZIP يحفظ sce_sys كما هو، وتخطيط مجلد Apollo
  ├─ :engine:backup-manager      نسخ احتياطية غير قابلة للكتابة فوقها + SHA-256 manifest
  └─ :engine:common              أدوات بايتات، Log، أخطاء موحّدة
```

قواعد الفصل:
* وحدات `:engine:*` هي Kotlin/JVM خالصة — لا تعتمد على Android، وتُختبر بـ JUnit على أي جهاز.
* `sow-parser` لا يعتمد على أي وحدة PS4، و `ps4-save-handler` لا يفهم محتوى اللعبة.
* كل عملية كتابة تنتج ملفاً **جديداً**؛ لا توجد دالة في المحرك تكتب فوق المدخلات.

## خط التحويل والتحقق

```
استيراد (SAF) ─► BackupManager.snapshot(original)  [SHA-256]
   ─► PS4SaveHandler.open()          يحدد SYSTEM.DAT و param.sfo وباقي الملفات
   ─► SaveDecryptorAdapter.classify() يرفض الملفات المشفّرة
   ─► ChecksumHandler.verify()        يجب أن يطابق خوارزمية Apollo
   ─► ShadowOfWarParser.parse()       شجرة كاملة حتى آخر بايت + serialize(parse(x)) == x
   ─► NemesisBridge.exportForEditor() SOM3 (id=0) + نص مفكوك، ويتحقق: decrypt(encrypt(x)) == x
         … المستخدم يعدّل في Nemesis Save Editor …
   ─► NemesisBridge.importEdited()    فك، تحليل صارم، مقارنة بنيوية مع الأصل (DiffReport)
   ─► SaveExporter.build()            checksum PS4 جديد، يعيد التحقق من الملف الناتج قبل الكتابة
   ─► تصدير (SAF) إلى ملف جديد فقط
```

إذا فشلت أي خطوة: تتوقف العملية، تُسجَّل في Logs، ولا يُكتب أي ملف.

## المراحل

| المرحلة | المخرجات | معيار الاكتمال |
|---|---|---|
| 1. البحث | `docs/PHASE1_RESEARCH.md` | اكتمل |
| 2. إثبات المفهوم | وحدات المحرك + اختبارات + test vectors من Apollo | **اكتمل** — round-trip بايتاً ببايت على نسخة PC حقيقية وملفات اصطناعية؛ checksum مطابق لـ Apollo |
| 3. التطبيق | 6 شاشات، SAF، نسخ احتياطية، سجل | **اكتمل** — `assembleRelease` و lint ناجحان، كل الشاشات تُرسم في اختبارات Robolectric |
| 4. الاختبار | ملفات سليمة/تالفة/مقتطعة/مشفّرة، عدم فقدان البيانات، checksum | الآلي **اكتمل**؛ الاختبار على ملف وجهاز PS4 حقيقي **مفتوح** (`docs/TESTING.md`) |
| 5. النشر | APK موقّع في GitHub Releases + CI | v1.0.0 |

## ما بعد الإصدار الأول

1. تشغيل أول ملف `SYSTEM.DAT` حقيقي وتأكيد/تصحيح §3.3 من تقرير البحث.
2. التأكد من الصيغة التي يقبلها موقع المحرر وضبط الإعداد الافتراضي.
3. دعم إصدارات مناطق أخرى بعد التحقق من title IDs الخاصة بها.
