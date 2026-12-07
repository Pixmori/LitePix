import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val releaseSigningDir = rootProject.file("signing")
val releaseSigningFile = releaseSigningDir.resolve("release.properties")
val releaseSigning = Properties().apply {
  if (releaseSigningFile.isFile) {
    releaseSigningFile.inputStream().use { load(it) }
  }
}

android {
  namespace = "com.pixmori.litepix.app"
  compileSdk = 36
  defaultConfig {
    applicationId = "com.pixmori.litepix.app"
    minSdk = 28
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  val releaseSigningConfig = releaseSigning.getProperty("storePassword")?.let { password ->
    signingConfigs.create("release") {
      storeFile = releaseSigningDir.resolve("release.p12")
      storeType = "PKCS12"
      storePassword = password
      keyAlias = "litepix-release"
      keyPassword = password
    }
  }
  buildTypes {
    release {
      signingConfig = releaseSigningConfig
      isMinifyEnabled = true
      isShrinkResources = true
      optimization {
        keepRules { ignoreFrom("androidx.graphics:graphics-path") }
      }
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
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

androidComponents {
  onVariants(selector().withBuildType("release")) { variant ->
    // R8 must discard the library's callers before its JNI payload is left out.
    variant.packaging.jniLibs.excludes.add("**/libandroidx.graphics.path.so")
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.exifinterface)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.kotlinx.serialization.json)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.extended)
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

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)
}
