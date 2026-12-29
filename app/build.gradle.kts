// Changed for IDANFLIX between 2026-12-24 and 2026-12-25. See docs/IDANFLIX-CHANGES.md.
import java.util.Properties

plugins {
	alias(libs.plugins.aboutlibraries)
	alias(libs.plugins.android.application)
	alias(libs.plugins.kotlin.compose)
	alias(libs.plugins.kotlin.serialization)
}

// IDANFLIX: where our server is. Kept in local.properties (or the environment), never in the repository.
val localProperties = Properties().apply {
	rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}

fun setting(name: String): String =
	(localProperties.getProperty(name) ?: getProperty(name).orEmpty()).replace("\\", "\\\\").replace("\"", "\\\"")

val idanflixVersion = getProperty("idanflix.version") ?: "0.4.2"
// An id of its own (-Pidanflix.id) makes a development app that lives beside the one from the store.
val idanflixId: String? = getProperty("idanflix.id")

android {
	namespace = "org.jellyfin.androidtv"
	compileSdk = libs.versions.android.compileSdk.get().toInt()

	defaultConfig {
		minSdk = libs.versions.android.minSdk.get().toInt()
		targetSdk = libs.versions.android.targetSdk.get().toInt()

		// Release version
		applicationId = idanflixId ?: "com.goffieflix.tv" // IDANFLIX: permanent; the namespace stays upstream's
		versionName = idanflixVersion
		versionCode = getVersionCode(idanflixVersion)

		// Set package names used in various XML files
		resValue("string", "app_id", applicationId!!)
		resValue("string", "app_search_suggest_authority", "$applicationId.content")
		resValue("string", "app_search_suggest_intent_data", "content://$applicationId.content/intent")
		resValue("string", "app_name", if (idanflixId == null) "IDANFLIX" else "IDANFLIX DEV")

		buildConfigField("String", "IDANFLIX_SERVER", "\"${setting("idanflix.server")}\"")
		// "לדבר" in the search sends the voice to Google: off until the owner decides
		buildConfigField("boolean", "IDANFLIX_VOICE", (setting("idanflix.voice") == "true").toString())
		buildConfigField("String", "IDANFLIX_SERVICE", "\"${setting("idanflix.service")}\"")
	}

	androidResources {
		// IDANFLIX: Hebrew first, English as the fallback
		localeFilters += listOf("en", "iw")
	}

	buildFeatures {
		buildConfig = true
		viewBinding = true
		compose = true
		resValues = true
	}

	compileOptions {
		isCoreLibraryDesugaringEnabled = true
	}

	signingConfigs {
		val keystoreFile = getProperty("keystore.file")
		val keystorePassword = getProperty("keystore.password")
		val signingKeyAlias = getProperty("signing.key.alias")
		val signingKeyPassword = getProperty("signing.key.password")

		if (keystoreFile != null && keystorePassword != null && signingKeyAlias != null && signingKeyPassword != null) {
			create("release") {
				storeFile = file(keystoreFile)
				storePassword = keystorePassword
				keyAlias = signingKeyAlias
				keyPassword = signingKeyPassword
			}
		}
	}

	dependenciesInfo {
		includeInBundle = false
		includeInApk = false
	}

	buildTypes {
		release {
			isMinifyEnabled = true
			isShrinkResources = true
			proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")

			buildConfigField("boolean", "DEVELOPMENT", "false")

			signingConfig = signingConfigs.findByName("release")
		}

		debug {
			buildConfigField("boolean", "DEVELOPMENT", (defaultConfig.versionCode!! < 100).toString())
		}

		// IDANFLIX: as fast as the release, with the test key: it installs over a debug build and keeps the sign-in
		create("trial") {
			initWith(getByName("release"))
			signingConfig = signingConfigs.getByName("debug")
			matchingFallbacks += "release"
		}
	}

	lint {
		lintConfig = file("$rootDir/android-lint.xml")
		abortOnError = false
		checkDependencies = true
	}

	testOptions.unitTests.isIncludeAndroidResources = true // IDANFLIX
	testOptions.unitTests.all {
		it.useJUnitPlatform()
	}
}

base.archivesName.set("idanflix-tv-v$idanflixVersion")

tasks.register("versionTxt") {
	val path = layout.buildDirectory.asFile.get().resolve("version.txt")

	doLast {
		val versionString = "v${android.defaultConfig.versionName}=${android.defaultConfig.versionCode}"
		logger.info("Writing [$versionString] to $path")
		path.writeText("$versionString\n")
	}
}

dependencies {
	// Jellyfin
	implementation(projects.design)
	implementation(projects.playback.core)
	implementation(projects.playback.jellyfin)
	implementation(projects.playback.media3.exoplayer)
	implementation(projects.playback.media3.session)
	implementation(projects.preference)
	implementation(libs.jellyfin.sdk) {
		// Change version if desired
		val sdkVersion = findProperty("sdk.version")?.toString()
		when (sdkVersion) {
			"local" -> version { strictly("latest-SNAPSHOT") }
			"snapshot" -> version { strictly("master-SNAPSHOT") }
			"unstable-snapshot" -> version { strictly("openapi-unstable-SNAPSHOT") }
		}
	}

	// Kotlin
	implementation(libs.kotlinx.coroutines)
	implementation(libs.kotlinx.serialization.json)

	// Android(x)
	implementation(libs.androidx.core)
	implementation(libs.androidx.activity)
	implementation(libs.androidx.activity.compose)
	implementation(libs.androidx.fragment)
	implementation(libs.androidx.fragment.compose)
	implementation(libs.androidx.leanback.core)
	implementation(libs.androidx.leanback.preference)
	implementation(libs.androidx.navigation3.ui)
	implementation(libs.androidx.preference)
	implementation(libs.androidx.appcompat)
	implementation(libs.androidx.tvprovider)
	implementation(libs.androidx.constraintlayout)
	implementation(libs.androidx.recyclerview)
	implementation(libs.androidx.work.runtime)
	implementation(libs.bundles.androidx.lifecycle)
	implementation(libs.androidx.window)
	implementation(libs.androidx.cardview)
	implementation(libs.androidx.startup)
	implementation(libs.bundles.androidx.compose)
	implementation(libs.accompanist.permissions)

	// Dependency Injection
	implementation(libs.bundles.koin)

	// Media players
	implementation(libs.androidx.media3.exoplayer)
	implementation(libs.androidx.media3.datasource.okhttp)
	implementation(libs.androidx.media3.exoplayer.hls)
	implementation(libs.androidx.media3.ui)
	implementation(libs.jellyfin.androidx.media3.ffmpeg.decoder)
	implementation(libs.libass.media3)

	// Markdown
	implementation(libs.bundles.markwon)

	// Image utility
	implementation(libs.bundles.coil)

	// IDANFLIX: the QR code of the sign-in screen
	implementation(libs.zxing.core)

	// Crash Reporting
	implementation(libs.bundles.acra)

	// Licenses
	implementation(libs.aboutlibraries)

	// Logging
	implementation(libs.timber)
	implementation(libs.slf4j.timber)

	// Compatibility (desugaring)
	coreLibraryDesugaring(libs.android.desugar)

	// Testing
	testImplementation(libs.kotest.runner.junit5)
	testImplementation(libs.kotest.assertions)
	testImplementation(libs.mockk)

	// IDANFLIX: screens rendered to pictures on the computer
	testImplementation(libs.junit4)
	testImplementation(libs.junit.vintage)
	testImplementation(libs.robolectric)
}
