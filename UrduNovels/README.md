# Urdu Novels – Android App

Urdu novels (PDF) online parhne wali Android app. Kotlin + Jetpack Compose me bani hai.

## Features
- **2 tabs**: *Books* (saari kitabein) aur *Recent* (jo kitabein parhi hain, aakhri page aur % ke saath)
- **Upar search**: kitab ya musannif ke naam se dhoondein (dono tabs me kaam karti hai)
- **Resume**: kitab wahin se khulti hai jahan aap ne chhori thi
- **Ads**: kitab kholne par interstitial ad, phir parhte hue **har 10 minute** baad ad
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

## 1) Apni novels kaise add karein

Kitabon ki list is repo ki `catalog/books.json` file me hai. App har dafa khulne par ye file
internet se parhti hai – is liye **nayi kitab add karne ke liye app dobara publish karne ki zaroorat nahi**.

1. Apni PDF `catalog/pdfs/` folder me upload karein (GitHub website par *Add file → Upload files*).
   Ek file 100 MB se chhoti honi chahiye.
2. (Ikhtiyari) cover image `catalog/covers/` me daalein (JPG/PNG, lambi tasveer behtar, e.g. 480×700).
   Cover na ho to app khud khoobsurat rangeen cover bana deti hai.
3. `catalog/books.json` me kitab ka entry add karein:

```json
{
  "books": [
    {
      "id": "pehli-novel",
      "title": "میری پہلی ناول",
      "author": "مصنف کا نام",
      "cover": "covers/pehli-novel.jpg",
      "pdf": "pdfs/pehli-novel.pdf",
      "new": true
    },
    {
      "id": "doosri-novel",
      "title": "دوسری ناول",
      "author": "مصنف",
      "pdf": "pdfs/doosri-novel.pdf"
    }
  ]
}
```

- `id` har kitab ka alag aur hamesha ek jaisa rahe (isi se "kahan tak parha" yaad rehta hai).
- `pdf` aur `cover` me poora link (`https://...`) bhi de sakte hain – PDF kisi bhi server par ho sakti hai.
- `"new": true` se cover par "NEW" ka nishan aata hai.
- Kitab badalni ho to **nayi file name** se upload karein (purana naam phone ki cache me reh sakta hai).
- Comma `,` ka khayal rakhein – galat JSON se list load nahi hogi (https://jsonlint.com par check kar lein).

> Ye file `main` branch se parhi jati hai. Repo **public** hona chahiye.
> Link `app/build.gradle.kts` me `catalogUrl` hai – chahein to kisi aur jagah ka link laga dein.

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
