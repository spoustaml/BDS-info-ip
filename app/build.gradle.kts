import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.StringReader
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

val versionPropsFile = rootProject.layout.projectDirectory.file("version.properties")
val versionPropsText = providers.fileContents(versionPropsFile).asText.get()
val versionProps = Properties().apply { load(StringReader(versionPropsText)) }
val verMajor = versionProps.getProperty("VERSION_MAJOR", "1").trim().toInt()
val verMinor = versionProps.getProperty("VERSION_MINOR", "5").trim().toInt()
val verPatch = versionProps.getProperty("VERSION_PATCH", "0").trim().toInt()
val buildNumber = versionProps.getProperty("BUILD_NUMBER", "1").trim().toInt()
val envVersionCode = System.getenv("BUILD_VERSION_CODE")?.trim()?.toIntOrNull()
val envVersionName = System.getenv("BUILD_VERSION_NAME")?.trim()?.takeIf { it.isNotEmpty() }
val appVersionCode = envVersionCode
  ?: (verMajor * 10_000_000 + verMinor * 100_000 + verPatch * 1_000 + buildNumber)
val appVersionName = envVersionName
  ?: if (envVersionCode != null) "1.0.$envVersionCode" else "$verMajor.$verMinor.$verPatch"

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.bdsinfochip.k7m2xp"
    minSdk = 24
    targetSdk = 36
    versionCode = appVersionCode
    versionName = appVersionName
    buildConfigField("int", "BUILD_NUMBER", buildNumber.toString())
    buildConfigField(
      "String",
      "FULL_VERSION_LABEL",
      "\"$appVersionName (sestavení #$buildNumber)\""
    )

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.apache.poi)
  implementation(libs.androidx.biometric)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

abstract class BumpAppVersionTask : DefaultTask() {
  @get:Internal
  abstract val versionFile: RegularFileProperty

  @get:Input
  abstract val bumpMode: Property<String>

  init {
    outputs.upToDateWhen { false }
  }

  @TaskAction
  fun run() {
    val file = versionFile.get().asFile
    val props = Properties()
    if (file.exists()) {
      file.inputStream().use { props.load(it) }
    }
    var major = props.getProperty("VERSION_MAJOR", "1").trim().toInt()
    var minor = props.getProperty("VERSION_MINOR", "5").trim().toInt()
    var patch = props.getProperty("VERSION_PATCH", "0").trim().toInt()
    var build = props.getProperty("BUILD_NUMBER", "1").trim().toInt()

    when (bumpMode.get()) {
      "major" -> {
        major += 1
        minor = 0
        patch = 0
        build = 1
      }
      "minor" -> {
        minor += 1
        patch = 0
        build = 1
      }
      "patch" -> {
        patch += 1
        build = 1
      }
      else -> {
        build += 1
      }
    }

    file.writeText(
      buildString {
        appendLine("VERSION_MAJOR=$major")
        appendLine("VERSION_MINOR=$minor")
        appendLine("VERSION_PATCH=$patch")
        appendLine("BUILD_NUMBER=$build")
      }
    )
  }
}

val incrementBuildNumber by tasks.registering(BumpAppVersionTask::class) {
  group = "versioning"
  description = "Automatically increments BUILD_NUMBER in version.properties after app builds."
  versionFile.set(versionPropsFile)
  bumpMode.set("build")
}

tasks.register<BumpAppVersionTask>("bumpPatchVersion") {
  group = "versioning"
  description = "Increments VERSION_PATCH and resets BUILD_NUMBER to 1."
  versionFile.set(versionPropsFile)
  bumpMode.set("patch")
}

tasks.register<BumpAppVersionTask>("bumpMinorVersion") {
  group = "versioning"
  description = "Increments VERSION_MINOR and resets patch/build."
  versionFile.set(versionPropsFile)
  bumpMode.set("minor")
}

tasks.register<BumpAppVersionTask>("bumpMajorVersion") {
  group = "versioning"
  description = "Increments VERSION_MAJOR and resets minor/patch/build."
  versionFile.set(versionPropsFile)
  bumpMode.set("major")
}

tasks.configureEach {
  if (name == "assembleDebug" || name == "assembleRelease" ||
    name == "bundleDebug" || name == "bundleRelease"
  ) {
    finalizedBy(incrementBuildNumber)
  }
}

