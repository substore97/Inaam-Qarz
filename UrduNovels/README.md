# Urdu Novels – Android App

Urdu novels (PDF) online parhne wali Android app. Kotlin + Jetpack Compose me bani hai.

## Features
- **2 tabs**: *Books* (saari kitabein) aur *Recent* (jo kitabein parhi hain, aakhri page aur % ke saath)
- **Upar search**: kitab ya musannif ke naam se dhoondein (dono tabs me kaam karti hai)
- **Resume**: kitab wahin se khulti hai jahan aap ne chhori thi
- **Ads**: kitab kholne par interstitial ad, phir parhte hue **har 20 minute** baad ad
  (ad se pehle 3 second ka countdown). Home screen par neeche banner ad.
  Agar ad load na ho to kitab phir bhi khul jati hai – app kabhi nahi atakti.
- **Sirf online reading**: download ka koi button nahi. PDF app ki private cache me rehti hai
  (user usay dekh/share nahi kar sakta), is liye doosri baar kitab **foran** khulti hai.
  Reader me screenshot bhi band hai (`AppConfig.BLOCK_SCREENSHOTS`).
- **2 ungliyon se zoom in/out**, double-tap se zoom, zoom me idhar udhar move
- **Kisi bhi page par jayein**: upar "#" button se page number likhein, ya neeche slider khenchein
- **Night reading mode**, screen parhte waqt band nahi hoti
- **English + Urdu**: default English; upar "اردو / English" button se zaban badlein (Urdu me RTL layout)
- Light/Dark theme, Android 6.0 (API 23) se le kar Android 16 tak har phone par chalti hai
- Release APK sirf ~4 MB

## 1) Apni novels kaise add karein (Admin Panel)

Kitabein is repo ki `main` branch ke `catalog/` folder me rehti hain. App har dafa khulne par
list internet se parhti hai – **nayi kitab ke liye app dobara publish nahi karni**.

1. App me upar app ke naam par **5 baar jaldi jaldi tap** karein → Admin Panel khulta hai.
2. Apna username aur password likhein. (5 ghalat koshishon par panel kuch dair ke liye lock ho jata hai.)
3. **Sirf pehli baar** (har phone par ek dafa) GitHub *access key* paste karein:
   GitHub → Settings → Developer settings → Personal access tokens → **Fine-grained tokens** →
   Generate new token → *Only select repositories* → `Inaam-Qarz` →
   Permissions → **Contents: Read and write** → Generate → key copy kar ke app me paste karein.
4. **+ Add book** → PDF chunein (max 95 MB) → pehla page khud cover ban jata hai → naam, musannif likhein → Save.
5. Pencil se naam/PDF badlein, dustbin se kitab delete karein. Readers ko tabdeeli ~5 minute me nazar aati hai.

**Security:** username/password ka sirf hash app me hai (asal lafz nahi). Kitabein badalne wali
access key app (APK) me bilkul nahi hoti – wo sirf aap ke phone me Android Keystore se encrypt ho kar
rehti hai. Is liye APK khol kar bhi koi kuch upload/delete nahi kar sakta.

## 2) AdMob (ads se kamai)

1. https://admob.google.com par account banayein, **Apps → Add app** (Android).
2. Do *Ad units* banayein: **Interstitial** aur **Banner**.
3. `app/build.gradle.kts` ke upar wale hisse me apne IDs lagayein:
   ```kotlin
   val admobAppId = "ca-app-pub-XXXXXXXX~YYYYYYYY"
   val admobInterstitialId = "ca-app-pub-XXXXXXXX/ZZZZZZZZ"
   val admobBannerId = "ca-app-pub-XXXXXXXX/WWWWWWWW"
   ```
   Debug build hamesha Google ke test ads dikhati hai (taake aap ka account ban na ho).
   **Apne asli ads par khud kabhi click na karein.**
4. Ad ka waqfa wagaira `app/src/main/java/com/inaam/novels/AppConfig.kt` me badal sakte hain.
5. Europe/UK ke users ke liye consent (GDPR) form app khud dikhati hai – AdMob me
   *Privacy & messaging → GDPR message* bana lein.

## 3) App build karna

1. **Android Studio** (latest) install karein → *File → Open* → `UrduNovels` folder.
2. Gradle sync hone dein, phone USB se lagayein aur **Run ▶** dabayein.

### Play Store ke liye signed bundle (.aab)
1. Android Studio: *Build → Generate Signed App Bundle / APK → Android App Bundle*.
2. *Create new* keystore banayein. **Ye .jks file aur passwords hamesha sambhal kar rakhein** –
   kho gaye to app update nahi kar sakenge.
3. Ya `UrduNovels/keystore.properties` banayein (ye git me nahi jati):
   ```
   storeFile=../my-release-key.jks
   storePassword=******
   keyAlias=upload
   keyPassword=******
   ```
   phir `./gradlew bundleRelease` → `app/build/outputs/bundle/release/app-release.aab`.
4. Har naye update par `app/build.gradle.kts` me `versionCode` 1 barha dein.
5. Package name `com.inaam.novels` hai – Play Store par pehle se ho to `applicationId` badal dein.

## 4) Play Store checklist
- Store icon: `play-store/icon-512.png`, feature graphic: `play-store/feature-graphic-1024x500.png`
- Phone screenshots (kam az kam 2) apne phone se le lein.
- **Privacy Policy link zaroori hai** (ads ki wajah se) – `PRIVACY_POLICY.md` ko apni
  tafseel ke saath kahin online (e.g. Google Sites / GitHub Pages) laga dein.
- *Data safety* form: "Device or other IDs" → Advertising (AdMob ki wajah se), data encrypted in transit.
- *Contains ads*: **Yes**. Target audience: 13+ / 18+ (bachon wali category na chunein).
- `app-ads.txt` AdMob ki hidayat ke mutabiq apni website par lagayein.
- Sirf wahi novels upload karein jin ke **haqooq (copyright) aap ke paas hain** – warna Play Store app hata deta hai.

## Project structure
```
UrduNovels/app/src/main/java/com/inaam/novels/
  AppConfig.kt            ← ad waqfa, screenshot block, cache size
  NovelsApp.kt            ← zaban (English default), image loader
  MainActivity.kt         ← screens ki navigation
  ads/AdManager.kt        ← interstitial + consent
  ads/BannerAd.kt
  data/CatalogRepository  ← books.json online + offline copy
  data/ProgressStore      ← kahan tak parha
  data/PdfCache           ← private cache, foran dobara kholna
  ui/home/HomeScreen.kt   ← search + Books/Recent tabs
  ui/reader/              ← PDF reader, pinch zoom, go-to-page
res/values/strings.xml     ← English
res/values-ur/strings.xml  ← اردو
```
