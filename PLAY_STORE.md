# Releasing Pushr on Google Play

## Before the first upload
1. **Rights and name.** Confirm you may publish this app: `LICENSE` names umercode555. Search Play for "Pushr" to check the name.
2. **Package name.** `com.pushr.app` (in `pushr/app/build.gradle.kts`) can never change after the first upload and must be unused. Use a domain you control if you have one.
3. **Upload key.** Create it once, back it up, never commit it:

       keytool -genkeypair -v -keystore pushr-upload.jks -alias pushr -keyalg RSA -keysize 2048 -validity 10000

4. **Signing in CI.** Add repository secrets `PUSHR_KEYSTORE_BASE64` (base64 of the `.jks`), `PUSHR_STORE_PASSWORD`, `PUSHR_KEY_ALIAS`, `PUSHR_KEY_PASSWORD`. The workflow then uploads a signed `Pushr-AAB` artifact.
   For a local build, create `pushr/keystore.properties` (git-ignored) with `storeFile`, `storePassword`, `keyAlias`, `keyPassword`, then run `gradle bundleRelease` in `pushr/` (JDK 17+, Gradle 8.13, Android SDK 36).
5. **Privacy policy.** Put your email in `docs/privacy.html` (replace `CONTACT_EMAIL`) and host it at a public URL, for example with GitHub Pages.

## Test on a real phone
Install the debug APK from CI and check:
- first run, camera allow and deny
- counting accuracy, with airplane mode on
- leaving the app mid-workout, then returning
- back button on each screen
- reminder on, notification allow and deny, and after a reboot
- CSV export
- status and navigation bars do not cover content

## Play Console
- Create the app, enable Play App Signing, upload the AAB.
- Listing text: `store/listing.md`. Graphics: `store/` (icon 512x512, feature graphic 1024x500, screenshots). Replace the screenshots with real device captures if you can.
- Data safety: no data collected, no data shared.
- Health apps declaration: activity and fitness.
- Content rating questionnaire, target audience (13+ is simplest), ads: none.
- New personal developer accounts must run a closed test with at least 12 testers for 14 days before applying for production access.

## Each later release
Raise `versionCode` and `versionName`.
