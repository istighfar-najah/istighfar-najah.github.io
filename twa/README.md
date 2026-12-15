# بناء تطبيق أندرويد (APK) للاستغفار نجاة

## قبل أي حاجة: حدود حقيقية
- الـ APK اللي بيتولّد من Bubblewrap (TWA) هو غلاف حوالين نفس الموقع. بيديك أيقونة على الشاشة، ويفتح بدون شريط المتصفح، لكنه **مش** بيخلي الأذان يشتغل والتطبيق مقفول. الصوت في الويب بيتوقف لما الصفحة تتقفل، ومفيش API في المتصفح بيصحّي التطبيق في معاد الصلاة.
- لو عايز الأذان يشتغل والتطبيق مقفول فعلاً، لازم كود أندرويد أصلي: AlarmManager + Foreground Service بيشغّل الصوت. ده مش بيطلع من Bubblewrap؛ يحتاج مشروع أندرويد (Kotlin/Java) أو Capacitor + إضافة محلية.

## خطوات البناء (TWA)
1. جهّز جهاز فيه Node 18+ و JDK 17 و Android SDK (أو استخدم PWABuilder من المتصفح).
2. من الطرفية:
   ```
   npm i -g @bubblewrap/cli
   bubblewrap init --manifest https://istighfar-najah.github.io/manifest.json
   ```
   لما يسألك، استخدم القيم اللي في `twa-manifest.json` المرفق (نفس packageId: `io.github.istighfar_najah.twa`).
3. ابنِ الحزمة:
   ```
   bubblewrap build
   ```
   هيطلع `app-release-signed.apk` و`assetlinks.json`.
4. خد بصمة التوقيع:
   ```
   keytool -list -v -keystore android.keystore -alias istighfar | grep SHA256
   ```
5. حط البصمة في `.well-known/assetlinks.json` (المكان اللي في الريبو) بدل `REPLACE_WITH_YOUR_SHA256_FINGERPRINT`، وارفعه. الملف لازم يبقى على:
   `https://istighfar-najah.github.io/.well-known/assetlinks.json`
6. ثبّت الـ APK على الموبايل. أول تشغيل ممكن يفتح بشريط عنوان لحد ما جوجل تتحقق من الملف (دقايق).

## ملاحظات
- خلّي نسخة من `android.keystore` وكلمة سرها في مكان آمن: من غيرها مش هتقدر تحدّث التطبيق.
- لو رفعته على Google Play، التوقيع بيبقى من Play App Signing، وساعتها البصمة اللي تحطها هي بصمة Play مش بصمة الكيستور المحلي.
