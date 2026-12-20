import java.io.File
import java.net.URI
import java.nio.file.Files
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.HexFormat
import javax.naming.ldap.LdapName
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

// Select a separate public client configuration for local/staging builds without modifying .env.
val clientConfigPath = providers.environmentVariable("NETPLUS_CLIENT_CONFIG").orElse(".env")

// Release is deliberately impossible with the sandbox/staging configuration or debug key.
abstract class VerifyArianaRelease : DefaultTask() {
  @get:Internal abstract val backendProperties: RegularFileProperty

  private fun safeHttps(value: String?): URI? {
    val uri = runCatching { URI(value.orEmpty().trim()).normalize() }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    return uri.takeIf {
      it.scheme == "https" && it.userInfo == null && it.query == null && it.fragment == null &&
        it.port in listOf(-1, 443) && '.' in host && !host.last().isDigit() &&
        host != "localhost" && !host.endsWith(".localhost") && !host.endsWith(".local") &&
        !host.endsWith(".invalid") && !host.endsWith(".test") &&
        host != "djmktxrngzrwygeeeseh.supabase.co" &&
        host.split('.').none { label -> label in setOf("staging", "sandbox", "test", "dev") }
    }
  }

  private fun requiredEvidence(expectedCode: Int, expectedName: String): Properties {
    val evidence = System.getenv("ARIANAGAME_RELEASE_EVIDENCE_FILE")?.let(::File)
    check(evidence?.isAbsolute == true && evidence.isFile && !Files.isSymbolicLink(evidence.toPath())) {
      "Release requires an owner-reviewed evidence file, outside the project."
    }
    val evidencePath = checkNotNull(evidence).canonicalFile.toPath()
    check(!evidencePath.startsWith(backendProperties.get().asFile.parentFile.canonicalFile.toPath())) {
      "Release evidence must be outside the project."
    }
    val values = Properties()
    evidence.inputStream().use(values::load)
    check(values.getProperty("format") == "ArianaGameReleaseEvidenceV2" &&
      values.getProperty("manager_auth_policy") == "dual-static-password-v2" &&
      values.getProperty("package") == "com.aistudio.arianagame.k7m2px" &&
      values.getProperty("production_project") == "wplwkxppjsiddwkjwlot" &&
      values.getProperty("version_code")?.toIntOrNull() == expectedCode &&
      values.getProperty("version_name") == expectedName &&
      values.getProperty("owner_review") == "approved") {
      "Release evidence does not match the reviewed production package and version."
    }
    check(values.getProperty("production_backup_verified") == "true" &&
      values.getProperty("production_backup_manifest_sha256")?.matches(Regex("[0-9a-fA-F]{64}")) == true &&
      values.getProperty("rollback_plan_reviewed") == "true") {
      "Release evidence requires the verified production backup manifest and reviewed rollback plan."
    }
    when (values.getProperty("distribution")) {
      "update" -> {
        val prior = values.getProperty("highest_distributed_version_code")?.toIntOrNull() ?: 0
        check(values.getProperty("prior_distribution_verified") == "true" &&
          values.getProperty("matching_signer_verified") == "true" && prior > 0 && expectedCode > prior) {
          "Update requires the verified highest distributed version code, matching signer, and a strictly higher new code."
        }
      }
      "first_release" -> check(values.getProperty("no_prior_distribution_verified") == "true" &&
        values.getProperty("highest_distributed_version_code").isNullOrBlank()) {
        "First-release route requires explicit verification that no previous package was distributed."
      }
      else -> error("Release evidence must select a verified update or first-release route.")
    }
    return values
  }

  private fun verifyPublicSigningCertificate(keyFile: File, evidence: Properties) {
    val approvedFingerprint = evidence.getProperty("signing_certificate_sha256")?.lowercase()
    check(approvedFingerprint?.matches(Regex("[0-9a-f]{64}")) == true) {
      "Release evidence must record the approved public certificate SHA-256."
    }
    val storePassword = checkNotNull(System.getenv("STORE_PASSWORD")).toCharArray()
    val cert = try {
      // Load only the public certificate for the selected signing entry. Never read or export its key.
      val store = KeyStore.getInstance(keyFile, storePassword)
      check(store.entryInstanceOf("upload", KeyStore.PrivateKeyEntry::class.java))
      store.getCertificate("upload") as X509Certificate
    } catch (_: Exception) {
      error("Cannot verify the signing certificate for the owner's upload entry.")
    } finally {
      storePassword.fill('\u0000')
    }
    val fingerprint = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(cert.encoded))
    val cn = runCatching { LdapName(cert.subjectX500Principal.name).rdns
      .firstOrNull { it.type.equals("CN", ignoreCase = true) }?.value?.toString() }.getOrNull()
    check(!cn.isNullOrBlank() && !cn.contains("android debug", ignoreCase = true) &&
      !cn.contains("local test", ignoreCase = true) &&
      fingerprint != "40d4cda4941e43dedbb8dcfb436b23d358dc5b7a258b3b326564119f09c874a7" &&
      fingerprint == approvedFingerprint) {
      "Release signer must match the approved certificate and must not be a debug or local test signer."
    }
  }

  @TaskAction fun verify() {
    check(System.getenv("NETPLUS_CLIENT_CONFIG").isNullOrBlank()) { "Release must use the reviewed project .env." }
    val config = backendProperties.get().asFile
    check(!config.resolveSibling(".env.release").exists()) {
      "Remove variant configuration overrides before packaging a commercial APK."
    }
    val values = Properties()
    if (config.isFile) config.inputStream().use(values::load)
    check(System.getenv("ARIANAGAME_STAGING_BUILD") != "true") {
      "Turn off the isolated staging application configuration for Release."
    }
    val googleConfig = values.getProperty("GOOGLE_CUSTOMER_SIGN_IN")?.trim().orEmpty()
    check(googleConfig in setOf("", "false", "true")) { "Set Google sign-in explicitly to true or false." }
    val backend = safeHttps(values.getProperty("API_URL"))
    check(backend != null && backend.path in listOf("", "/") &&
      backend.host.lowercase() == "netplus.novatechsoft.com") {
      "Release must use an explicitly approved NetPlus production backend."
    }
    check(values.getProperty("API_PROTOCOL")?.trim() == "jahannet-v1") {
      "Release requires the dedicated Jahan Net API protocol."
    }
    check(googleConfig == "false") { "Phone onboarding requires Google sign-in disabled." }
    val keyFile = System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }?.let(::File)
    check(keyFile?.isAbsolute == true && keyFile.isFile && !keyFile.name.equals("debug.keystore", ignoreCase = true) &&
      !System.getenv("STORE_PASSWORD").isNullOrBlank() && !System.getenv("KEY_PASSWORD").isNullOrBlank()) {
      "Release requires the owner's signing keystore and credentials."
    }
    val versionCode = System.getenv("ARIANAGAME_VERSION_CODE")?.toIntOrNull()
    val versionName = System.getenv("ARIANAGAME_VERSION_NAME")
    check(versionCode != null && versionCode in 2..2_100_000_000 &&
      versionName?.matches(Regex("[0-9]+\\.[0-9]+(\\.[0-9]+)?")) == true) {
      "Set an explicit increasing release version code and version name."
    }
    val evidence = requiredEvidence(checkNotNull(versionCode), checkNotNull(versionName))
    val managerPolicyApproved = if (evidence.getProperty("manager_auth_policy") == "dual-static-password-v2") {
      evidence.getProperty("format") == "ArianaGameReleaseEvidenceV2" &&
        evidence.getProperty("owner_approved_non_mfa_manager_policy") == "true" &&
        evidence.getProperty("independent_owner_identity_verified") == "true" &&
        evidence.getProperty("manager_two_password_login_verified") == "true" &&
        evidence.getProperty("manager_auth_policy_review_sha256")?.matches(Regex("[0-9a-f]{64}")) == true
    } else evidence.getProperty("selfhosted_existing_manager_mfa_verified") == "true"
    if (backend.host.equals("netplus.novatechsoft.com", ignoreCase = true)) {
      check(evidence.getProperty("backend_architecture") == "postgresql-node-hono" &&
        evidence.getProperty("native_api_security_and_finance_verified") == "true" &&
        evidence.getProperty("legacy_supabase_services_stopped") == "true" &&
        evidence.getProperty("production_backend_url") == "https://netplus.novatechsoft.com" &&
        evidence.getProperty("selfhosted_restore_reconciliation_verified") == "true" &&
        managerPolicyApproved &&
        evidence.getProperty("single_financial_write_authority_verified") == "true") {
        "Self-hosted Release requires exact backend, reconciled restore, approved manager authentication policy and single write-authority evidence."
      }
    }
    check(evidence.getProperty("manager_approved_phone_registration_verified") == "true")
    when (evidence.getProperty("customer_data_transition", "existing_accounts")) {
      "existing_accounts" -> check(evidence.getProperty("existing_customer_recovery_verified") == "true")
      "fresh_launch" -> check(
        evidence.getProperty("existing_customer_recovery_verified") == "not_applicable" &&
          evidence.getProperty("customer_recovery_not_applicable_reason") == "fresh_launch_no_prior_real_customers" &&
          evidence.getProperty("prior_data_confirmed_test_only_by_owner") == "true" &&
          evidence.getProperty("prior_database_preserved_offline") == "true" &&
          evidence.getProperty("empty_customer_ledger_at_cutover_verified") == "true" &&
          evidence.getProperty("first_manager_password_change_and_mfa_verified") == "true" &&
          evidence.getProperty("customer_login_after_manager_approval_verified") == "true"
      ) { "Fresh launch requires archived test data, an empty customer baseline, personal manager MFA, and an approved customer login." }
      else -> error("Unrecognized customer data transition.")
    }
    verifyPublicSigningCertificate(checkNotNull(keyFile), evidence)
  }
}

// A private, unsigned APK for exercising the exact Android Production OAuth callback.
// This does not certify Production readiness, modify hosted settings or replace Release.
abstract class VerifyNetPlusPrivatePrelaunch : DefaultTask() {
  @get:Internal abstract val backendProperties: RegularFileProperty

  @TaskAction fun verify() {
    check(System.getenv("NETPLUS_PRIVATE_PRELAUNCH") == "true") {
      "Private prelaunch requires NETPLUS_PRIVATE_PRELAUNCH=true; do not distribute this APK."
    }
    check(System.getenv("ARIANAGAME_STAGING_BUILD") != "true") {
      "Private prelaunch must use the exact commercial Android package and callback."
    }
    val config = backendProperties.get().asFile
    check(!config.resolveSibling(".env.prelaunch").exists()) {
      "Remove prelaunch variant configuration overrides."
    }
    val clientProperties = setOf("API_URL", "API_PROTOCOL", "GOOGLE_CUSTOMER_SIGN_IN", "ASSISTANCE_SUBMIT_URL")
    val values = Properties()
    if (config.isFile) config.inputStream().use(values::load)
    val defaults = Properties()
    val defaultsFile = config.resolveSibling(".env.example")
    if (defaultsFile.isFile) defaultsFile.inputStream().use(defaults::load)
    check((values.stringPropertyNames() + defaults.stringPropertyNames()).all { it in clientProperties }) {
      "Prelaunch configuration may contain only recognized public client properties."
    }
    check(values.getProperty("API_URL")?.trim() in setOf(
      "https://netplus.novatechsoft.com", "https://netplus.novatechsoft.com/"
    )) { "Private prelaunch requires the exact NetPlus Production URL." }
    check(values.getProperty("API_PROTOCOL")?.trim() == "jahannet-v1") {
      "Private prelaunch requires the dedicated Jahan Net API protocol."
    }
    check(values.getProperty("GOOGLE_CUSTOMER_SIGN_IN") == "false") {
      "Private prelaunch requires Google sign-in disabled in the Android client configuration."
    }
    val assistance = (values.getProperty("ASSISTANCE_SUBMIT_URL") ?: defaults.getProperty("ASSISTANCE_SUBMIT_URL"))?.trim().orEmpty()
    check(assistance in setOf("", "\"\"", "YOUR_ASSISTANCE_SUBMIT_URL")) {
      "Private prelaunch permits only Google customer sign-in, not an assistance gateway."
    }
  }
}

val verifyNetPlusPrivatePrelaunch = tasks.register<VerifyNetPlusPrivatePrelaunch>("verifyNetPlusPrivatePrelaunch") {
  backendProperties.set(rootProject.layout.projectDirectory.file(clientConfigPath.get()))
}

val verifyArianaRelease = tasks.register<VerifyArianaRelease>("verifyArianaRelease") {
  backendProperties.set(rootProject.layout.projectDirectory.file(clientConfigPath.get()))
}
val isolatedStagingApp = providers.environmentVariable("ARIANAGAME_STAGING_BUILD").map { it == "true" }.orElse(false)
abstract class VerifyNetPlusStaging : DefaultTask() {
  @get:Internal abstract val backendProperties: RegularFileProperty
  @TaskAction fun verify() {
    val config = Properties()
    val stagingConfigurationFile = backendProperties.get().asFile
    if (stagingConfigurationFile.isFile) stagingConfigurationFile.inputStream().use(config::load)
    val host = runCatching { URI(config.getProperty("API_URL", "")).host }.getOrNull()
    check(host?.lowercase() != "netplus.novatechsoft.com") {
      "Staging must never connect to the Net Plus Production project."
    }
  }
}
val verifyNetPlusStaging = tasks.register<VerifyNetPlusStaging>("verifyNetPlusStaging") {
  backendProperties.set(rootProject.layout.projectDirectory.file(clientConfigPath.get()))
}
tasks.configureEach {
  if (isolatedStagingApp.get() && name == "preDebugBuild") dependsOn(verifyNetPlusStaging)
  if (name in setOf("preReleaseBuild", "assembleRelease", "bundleRelease", "packageRelease", "validateSigningRelease")) {
    dependsOn(verifyArianaRelease)
  }
  if (name in setOf("prePrelaunchBuild", "assemblePrelaunch", "bundlePrelaunch", "packagePrelaunch", "validateSigningPrelaunch")) {
    dependsOn(verifyNetPlusPrivatePrelaunch)
  }
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.arianagame.k7m2px"
    manifestPlaceholders["googleAuthScheme"] = if (isolatedStagingApp.get()) "com.aistudio.arianagame.k7m2px.staging.auth" else "com.aistudio.arianagame.k7m2px.auth"
    minSdk = 24
    targetSdk = 36
    versionCode = providers.environmentVariable("ARIANAGAME_VERSION_CODE").map(String::toInt).orElse(36).get()
    versionName = providers.environmentVariable("ARIANAGAME_VERSION_NAME").orElse("2.5.11").get()

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  sourceSets {
    getByName("debug").kotlin.directories += "src/offline/java"
    getByName("release").kotlin.directories += "src/commercial/java"
    maybeCreate("prelaunch").kotlin.directories += "src/commercial/java"
  }

  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file(providers.environmentVariable("NETPLUS_DEBUG_KEYSTORE_PATH").orElse("${rootDir}/debug.keystore").get())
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
    create("prelaunch") {
      initWith(getByName("release"))
      matchingFallbacks += listOf("release")
      isDebuggable = false
      signingConfig = null
      applicationIdSuffix = null
      versionNameSuffix = "-private-prelaunch"
      manifestPlaceholders["googleAuthScheme"] = "com.aistudio.arianagame.k7m2px.auth"
    }
    debug {
      // Staging should coexist with a customer's installed build rather than overwrite it.
      if (isolatedStagingApp.get()) {
        applicationIdSuffix = ".staging"
        versionNameSuffix = "-staging"
      }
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
  propertiesFileName = clientConfigPath.get()
  defaultPropertiesFileName = ".env.example"
}

// Dependencies configured for Supabase + Room + DataStore + Coil + Navigation Compose
dependencies {
  implementation("com.google.zxing:core:3.5.3")
  implementation("com.google.firebase:firebase-messaging:26.0.1")
  constraints { implementation("com.google.errorprone:error_prone_annotations:2.26.1") }
  implementation("com.google.android.gms:play-services-basement:18.9.0")
  implementation("com.google.firebase:firebase-measurement-connector:20.0.1")
  implementation("androidx.exifinterface:exifinterface:1.3.7")
  implementation("androidx.credentials:credentials:1.5.0")
  implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.ktor.client.okhttp)
  implementation(libs.kotlinx.serialization.json)

  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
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
}

// Copy the already-signed release for handoff; do not rename or re-sign the Android package.
tasks.register<Copy>("prepareNetPlusReleaseApk") {
  group = "distribution"
  description = "Prepare NetPlus-release.apk after the commercial release checks."
  dependsOn("assembleRelease")
  from(layout.buildDirectory.file("outputs/apk/release/app-release.apk"))
  into(layout.buildDirectory.dir("distribution"))
  rename { "NetPlus-release.apk" }
  doLast {
    check(layout.buildDirectory.file("distribution/NetPlus-release.apk").get().asFile.isFile) {
      "NetPlus release APK was not packaged."
    }
  }
}


// Never reuse packaged release resources in ordinary debug or private prelaunch builds.
val useIsolatedFirebase = isolatedStagingApp.get()
val firebaseBuildDir = layout.buildDirectory
val firebaseConfigRoot = layout.projectDirectory.dir("src")
androidComponents.onVariants { variant ->
  val taskName = "process" + variant.name.replaceFirstChar { it.uppercase() } + "GoogleServices"
  tasks.named<com.google.gms.googleservices.GoogleServicesTask>(taskName).configure {
  val target = when {
    name == "processReleaseGoogleServices" -> "release"
    name == "processDebugGoogleServices" && useIsolatedFirebase -> "debug"
    else -> null
  }
  if (target == null) {
    googleServicesJsonFiles.set(emptyList<File>())
    missingGoogleServicesStrategy.set(com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy.IGNORE)
    outputDirectory.set(firebaseBuildDir.dir("generated/noFirebase/$name"))
    gmpAppId.set(firebaseBuildDir.file("noFirebase/$name.txt"))
  } else {
    googleServicesJsonFiles.set(listOf(firebaseConfigRoot.file("$target/google-services.json").asFile))
    val appIdFile = gmpAppId
    val resourcesDir = outputDirectory
    val wantedId = if (target == "release") "1:696740191280:android:a283f483e936ac8ef821f5"
      else "1:696740191280:android:15a40a7dbb9c62e5f821f5"
    doLast {
      val values = resourcesDir.get().file("values/values.xml").asFile.readText()
      check(appIdFile.get().asFile.readText().trim() == wantedId &&
        values.contains(">$wantedId</string>") && values.contains(">jahan-net-865a1</string>") &&
        values.contains(">696740191280</string>")) { "Jahan Net Firebase variant mismatch" }
    }
  }
}
}
