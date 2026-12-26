plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
  namespace = "com.example.heyfinance"
  compileSdk = 36
  defaultConfig { applicationId = "com.yourname.heyfinance"; minSdk = 26; targetSdk = 36; versionCode = 8; versionName = "1.7" }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  kotlinOptions { jvmTarget = "17" }
}
