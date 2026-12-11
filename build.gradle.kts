import com.android.build.api.dsl.ApplicationExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.spotless)
}

val ktfmtVersion = libs.versions.ktfmt.get()

spotless {
    kotlin {
        target("**/*.kt")
        targetExclude("**/build/**")
        ktfmt(ktfmtVersion).kotlinlangStyle()
    }
    kotlinGradle {
        target("**/*.gradle.kts")
        targetExclude("**/build/**")
        ktfmt(ktfmtVersion).kotlinlangStyle()
    }
}

// Release signing. The keystore lives outside the repo (~/.android/couch.jks); its password is read
// at build time from the macOS Keychain (service couch-keystore, account couch) or from the
// COUCH_KEYSTORE_PASSWORD environment variable. It is never written to a file or printed.
fun keystorePassword(): String? =
    System.getenv("COUCH_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
        ?: runCatching {
            providers
                .exec {
                    commandLine(
                        "security",
                        "find-generic-password",
                        "-s",
                        "couch-keystore",
                        "-a",
                        "couch",
                        "-w",
                    )
                    isIgnoreExitValue = true
                }
                .standardOutput
                .asText
                .get()
                .trim()
        }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }

subprojects {
    pluginManager.withPlugin("com.android.application") {
        extensions.configure<ApplicationExtension> {
            compileSdk { version = release(37) { minorApiLevel = 2 } }
            defaultConfig {
                minSdk = 26
                targetSdk = 29
                versionCode = 1
                versionName = "0.0.1"
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            lint {
                // The TV runs API 29 and this is a sideloaded launcher, not a Play Store app.
                disable +=
                    setOf(
                        "ExpiredTargetSdkVersion",
                        "OldTargetApi",
                        // couch is a landscape-only TV launcher; BACK is deliberately swallowed;
                        // crash counter must be committed synchronously; plain Android APIs over
                        // KTX;
                        // Scale needs the physical screen width to map the 1920 canvas.
                        "DiscouragedApi",
                        "MissingSuperCall",
                        "ApplySharedPref",
                        "UseKtx",
                        "RestrictedApi",
                    )
                warningsAsErrors = true
                abortOnError = true
            }
            val keystore = file("${System.getProperty("user.home")}/.android/couch.jks")
            val password = keystorePassword()
            signingConfigs {
                if (keystore.exists() && password != null) {
                    create("release") {
                        storeFile = keystore
                        storePassword = password
                        keyAlias = "couch"
                        keyPassword = password
                    }
                }
            }
            buildTypes {
                release {
                    isMinifyEnabled = true
                    isShrinkResources = true
                    isDebuggable = false
                    proguardFiles(
                        getDefaultProguardFile("proguard-android-optimize.txt"),
                        "proguard-rules.pro",
                    )
                    signingConfigs.findByName("release")?.let { signingConfig = it }
                }
            }
        }
    }
}
