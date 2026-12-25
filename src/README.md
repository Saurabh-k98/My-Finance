# My Finance

## Run it
Open this folder in Android Studio, let it sync, and run on a phone (Android 8+).
Turn on the floating button in App settings.
Widget: long-press the home screen > Widgets > My Finance.

## Before uploading to Play
1. Change `applicationId` in `app/build.gradle.kts`. It is permanent after publishing.
2. Build > Generate Signed App Bundle. Back up the keystore and password.
3. Publish PRIVACY.md (filled in) on a public web page and link it in Play Console.
4. Complete Data safety, Financial features and Foreground service (special use) declarations. Explain the floating button.
5. New personal developer accounts must run a closed test before production.
