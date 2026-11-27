# الإصدار والتوقيع

## إصدار جديد

1. ارفع `versionCode` و `versionName` في `app/build.gradle.kts` وحدّث `docs/RELEASE_NOTES.md`.
2. أنشئ وسماً: `git tag v1.1.1 && git push origin v1.1.1`،
   أو شغّل سير العمل يدوياً (Actions → Android CI → Run workflow) مع `release_tag`.
3. سير العمل `.github/workflows/android.yml` يشغّل كل الاختبارات و lint، يبني APK، وينشره في GitHub Releases
   (ملف APK فقط؛ GitHub يعرض بصمة SHA-256 لكل ملف مرفق).

## التوقيع

* **افتراضياً** يُوقَّع الإصدار بمفتاح اختبار عام موجود في `app/signing/ci-debug.jks` (كلمة المرور في
  `app/build.gradle.kts`). هذا يجعل كل البنيات قابلة للتحديث فوق بعضها، لكنه **ليس سرياً**: أي شخص يستطيع
  توقيع APK بنفس المفتاح. مناسب للاختبار والتوزيع المحدود.
* **للتوزيع العام** أنشئ مفتاحاً خاصاً وأضفه كأسرار في المستودع (Settings → Secrets and variables → Actions):

```bash
keytool -genkeypair -keystore release.jks -alias nemesis -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 release.jks   # → RELEASE_KEYSTORE_B64
```

| Secret | القيمة |
|---|---|
| `RELEASE_KEYSTORE_B64` | ملف المفتاح بترميز base64 |
| `RELEASE_STORE_PASSWORD` | كلمة مرور الملف |
| `RELEASE_KEY_ALIAS` | `nemesis` |
| `RELEASE_KEY_PASSWORD` | كلمة مرور المفتاح |

محلياً يمكن وضع نفس القيم (مع `RELEASE_STORE_FILE`) في `signing.properties` في جذر المشروع (مُستثنى من git).
ملاحظة: تغيير المفتاح يتطلب إزالة النسخة المثبتة الموقّعة بالمفتاح العام قبل تثبيت الجديدة.
