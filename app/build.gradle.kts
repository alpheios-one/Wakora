import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

// Release signing: the Gradle property "wakora.signing" (set in the Gradle user home, never in the
// repository) names a properties file with storeFile, storePassword, keyAlias and keyPassword.
val releaseSigning: Properties? =
  (findProperty("wakora.signing") as String?)
    ?.let { file(it) }
    ?.takeIf { it.isFile }
    ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

android {
  namespace = "app.wakora"
  compileSdk {
    version = release(37) { minorApiLevel = 2 }
  }
  defaultConfig {
    applicationId = "app.wakora"
    minSdk = 26
    targetSdk = 37
    // The release workflow passes the number of commits on main, so every upload counts up.
    versionCode = (findProperty("wakora.versionCode") as String?)?.toInt() ?: 2
    versionName = "0.4.19"
  }
  // Only used to strip the native libraries of dependencies and to pack their symbol table for
  // Google Play (native-debug-symbols.zip next to the bundle); the app has no native code itself.
  ndkVersion = "30.0.16248370"

  signingConfigs {
    if (releaseSigning != null) {
      create("upload") {
        storeFile = file(releaseSigning.getProperty("storeFile"))
        storePassword = releaseSigning.getProperty("storePassword")
        keyAlias = releaseSigning.getProperty("keyAlias")
        keyPassword = releaseSigning.getProperty("keyPassword")
      }
    }
  }

  buildTypes {
    // A separate app id, so the debug build installs next to the Play version on the same phone.
    debug {
      applicationIdSuffix = ".debug"
    }
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.findByName("upload")
      ndk { debugSymbolLevel = "SYMBOL_TABLE" }
    }
    // The release build signed with the debug key: installs over the development app on a test
    // phone, so its alarms and settings stay, while the code is shrunk exactly as in a release.
    create("releaseCheck") {
      initWith(getByName("release"))
      signingConfig = signingConfigs.getByName("debug")
      matchingFallbacks += "release"
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
  }
  // The version history is kept outside the app module, next to the release notes made from it.
  sourceSets.getByName("main").assets.srcDir("../distribution/changelog")
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(21)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Storage, background work, serialization
  implementation(libs.androidx.datastore)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.play.services.cast.framework)
  implementation(libs.androidx.mediarouter)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)
}
