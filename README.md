# Nemesis PS4 Bridge (Android)

تطبيق Android يحوّل حفظ **Middle-earth: Shadow of War** المفكوك من PS4 (عبر Apollo Save Tool) إلى صيغة PC التي
يقبلها Nemesis Save Editor، ثم يعيد الملف المعدّل إلى صيغة PS4 مع إصلاح الـ checksum — محلياً على الهاتف.

*An Android app that bridges decrypted PS4 Shadow of War saves (Apollo Save Tool) to the PC format used by Nemesis
Save Editor and back, fixing the PS4 checksum. Everything runs on the phone; the app has no internet permission.*

> **الحالة:** المحرك متحقق منه مقابل Apollo نفسه وتنفيذ مستقل ونسخة PC حقيقية (انظر [docs/TESTING.md](docs/TESTING.md)).
> **لم يُختبر بعد على ملف `SYSTEM.DAT` حقيقي ولا على جهاز PS4.** التطبيق يرفض أي ملف لا يطابق البنية الموثقة.

<p>
<img src="docs/screenshots/01_home_empty.png" width="180" alt="Home">
<img src="docs/screenshots/04_analyzer.png" width="180" alt="Save Analyzer">
<img src="docs/screenshots/05_bridge.png" width="180" alt="Editor Bridge">
<img src="docs/screenshots/06_export.png" width="180" alt="Restore and Export">
<img src="docs/screenshots/08_home_arabic.png" width="180" alt="Arabic UI">
</p>

<sub>لقطات مولّدة من اختبارات العرض (`ScreenRenderTest`) ببيانات محرك حقيقية على ملف اصطناعي.</sub>

## التنزيل

من صفحة [Releases](../../releases): `NemesisPS4Bridge-<version>.apk` (Android 8.0 فما فوق) مع ملف SHA-256.

## طريقة الاستخدام

1. **PS4 / Apollo:** اختر حفظ Shadow of War ← `Decrypt save file` (يعطي `SYSTEM.DAT`) أو `Export save game to Zip`. انقل الناتج للهاتف.
2. **Import Save:** اختر الملف أو الـ zip أو المجلد. تُنشأ نسخة احتياطية فوراً.
3. **Save Analyzer:** يتحقق من الـ checksum (خوارزمية Apollo)، البنية الكاملة، round-trip، وإصدار اللعبة مقابل PC.
4. **Nemesis Editor Bridge:** أنشئ `00000000_ShadowOfWar.sav` واحفظه، افتح المحرر، عدّل ونزّل الملف.
5. **Restore & Export:** استورد الملف المعدّل ← راجع التغييرات ← `Build and verify` ← احفظ `SYSTEM.DAT` (أو zip كامل).
6. **PS4:** انسخ `SYSTEM.DAT` إلى `/data/apollo/<user>/CUSA04402_<DIR>/` ثم Apollo ← `Import decrypted save file`.

## البنية

| الوحدة | المسؤولية |
|---|---|
| `engine/ps4-save-handler` | حاوية PS4: ملف/zip/مجلد، `param.sfo` (قراءة فقط، يُحفظ بايتاً ببايت) |
| `engine/save-decryptor-adapter` | التعرف على مخرجات Apollo ورفض الملفات المشفّرة |
| `engine/checksum-handler` | checksum PS4 (Apollo CUSA04402) و CRC-32 |
| `engine/sow-parser` | بنية `SAVE` للعبة، التحليل والمقارنة (لا يعرف شيئاً عن PS4) |
| `engine/pc-save-wrapper` | غلاف PC `SOM3` / AES-256-CBC |
| `engine/nemesis-bridge` | تنسيق الدورة والتحقق في كل خطوة |
| `engine/save-exporter` | إعادة بناء `SYSTEM.DAT` و zip والتحقق منها قبل الحفظ |
| `engine/backup-manager` | نسخ احتياطية غير قابلة للكتابة فوقها مع SHA-256 |
| `app` | واجهة Jetpack Compose / Material 3، SAF |

وحدات `engine/*` هي Kotlin/JVM خالصة، تُختبر بدون Android.

## البناء

```bash
./gradlew test :app:assembleRelease     # JDK 17+, Android SDK 36
```

## الوثائق

- [تقرير البحث — المرحلة الأولى](docs/PHASE1_RESEARCH.md)
- [خارطة الطريق](docs/ROADMAP.md)
- [الاختبار](docs/TESTING.md)
- [الإصدار والتوقيع](docs/RELEASING.md)
- [إشعارات الأطراف الثالثة](THIRD_PARTY_NOTICES.md)

غير تابع لـ Warner Bros. أو Monolith أو Sony أو Apollo أو مطوري Nemesis Save Editor. استخدمه على حفظك الشخصي فقط، ولا تستخدم
الحفظ المعدّل في الأنماط الإلكترونية.
