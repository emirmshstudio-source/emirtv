import java.security.MessageDigest
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val publicReleaseInfo = Properties().apply {
    rootProject.file("public-release.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
val publicReleaseSigning = Properties().apply {
    rootProject.file("public-release-signing.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
fun releaseSecret(props: Properties, name: String, environment: String): String? =
    System.getenv(environment)?.takeIf { it.isNotBlank() } ?: props.getProperty(name)?.takeIf { it.isNotBlank() }
fun escapeBuildConfig(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"")

val publicKeyFile = releaseSecret(publicReleaseSigning, "storeFile", "EMIRTV_PUBLIC_KEYSTORE_FILE")
val publicKeyPassword = releaseSecret(publicReleaseSigning, "storePassword", "EMIRTV_PUBLIC_KEYSTORE_PASSWORD")
val publicAlias = releaseSecret(publicReleaseSigning, "keyAlias", "EMIRTV_PUBLIC_KEY_ALIAS")
val publicAliasPassword = releaseSecret(publicReleaseSigning, "keyPassword", "EMIRTV_PUBLIC_KEY_PASSWORD")
val hasPublicReleaseSigning = listOf(publicKeyFile, publicKeyPassword, publicAlias, publicAliasPassword).all { it != null }

val publicUpdateUrl = publicReleaseInfo.getProperty("updateUrl", "")

android {
    namespace = "com.example.emirtv"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = publicReleaseInfo.getProperty("applicationId", "com.emirmahir.emirtv").ifBlank { "com.emirmahir.emirtv" }
        minSdk = 28
        targetSdk = 37
        versionCode = providers.gradleProperty("emirtvPublicVersionCode")
            .orElse(publicReleaseInfo.getProperty("versionCode", "1")).get().toInt()
        versionName = providers.gradleProperty("emirtvPublicVersionName")
            .orElse(publicReleaseInfo.getProperty("versionName", "1.0.0")).get()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    if (hasPublicReleaseSigning) signingConfigs.create("publicDistribution") {
        storeFile = rootProject.file(publicKeyFile!!)
        storePassword = publicKeyPassword
        keyAlias = publicAlias
        keyPassword = publicAliasPassword
    }

    flavorDimensions += "edition"
    productFlavors {
        create("publicEdition") {
            dimension = "edition"
            applicationId = publicReleaseInfo.getProperty("applicationId", "com.emirmahir.emirtv").ifBlank { "com.emirmahir.emirtv" }
            versionCode = providers.gradleProperty("emirtvPublicVersionCode")
                .orElse(publicReleaseInfo.getProperty("versionCode", "1")).get().toInt()
            versionName = providers.gradleProperty("emirtvPublicVersionName")
                .orElse(publicReleaseInfo.getProperty("versionName", "1.0.0")).get()
            if (hasPublicReleaseSigning) signingConfig = signingConfigs.getByName("publicDistribution")
            buildConfigField("boolean", "IS_PUBLIC_EDITION", "true")
            buildConfigField("String", "APP_DISPLAY_NAME", "\"EmirTV\"")
            buildConfigField("String", "APP_UPDATE_URL", "\"${escapeBuildConfig(publicUpdateUrl)}\"")
            buildConfigField("String", "DEMO_PLAYLIST_NAME", "\"\"")
            buildConfigField("String", "DEMO_PLAYLIST_URL", "\"\"")
            buildConfigField("String", "DEMO_PLAYLIST_LEGACY_URLS", "\"\"")
            buildConfigField("String", "DEFAULT_EPG_URL", "\"\"")
            buildConfigField("String", "DEFAULT_REPOS_SPEC", "\"\"")
            buildConfigField("String", "DEFAULT_REPO_ALIASES_SPEC", "\"\"")
            buildConfigField("String", "REPO_PLACEHOLDER", "\"https://ornek.com/repo.json\"")
        }
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "tr")
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            isUniversalApk = true
        }
    }
    packaging {
        dex {
            useLegacyPackaging = true
        }
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

val validatePublicReleaseSigning = tasks.register("validatePublicReleaseSigning") {
    doLast { check(hasPublicReleaseSigning) { "Release imzası eksik. public-release-signing.properties veya EMIRTV_PUBLIC_KEYSTORE_* ayarlarını yapılandırın." } }
}
tasks.matching { it.name == "prePublicEditionReleaseBuild" }.configureEach { dependsOn(validatePublicReleaseSigning) }

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-Xskip-metadata-version-check",
            "-Xskip-prerelease-check"
        )
    }
}

// The bundled SDK has no verifiable release tag; pin its actual contents, not an invented version.
val verifyCloudStreamSdk = tasks.register("verifyCloudStreamSdk") {
    val sdkFile = layout.projectDirectory.file("libs/cloudstream-api.jar")
    val expected = "ac5ab006a1309ce8154edf58ec95fffc626e69d58fb43fdf3a547f2349b9429e"
    inputs.file(sdkFile)
    inputs.property("sha256", expected)
    doLast {
        val digest = MessageDigest.getInstance("SHA-256")
        sdkFile.asFile.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        check(digest.digest().joinToString("") { "%02x".format(it) } == expected) {
            "CloudStream SDK changed. Verify its provenance and run compatibility tests before updating the pinned hash."
        }
    }
}
tasks.named("preBuild").configure { dependsOn(verifyCloudStreamSdk) }

// Replace exactly the two JVM-only Android stubs; leave the pinned input SDK untouched.
val androidCloudStreamSdk = tasks.register<Jar>("prepareAndroidCloudStreamSdk") {
    dependsOn(verifyCloudStreamSdk)
    from(zipTree(layout.projectDirectory.file("libs/cloudstream-api.jar")))
    exclude("com/lagradost/cloudstream3/network/WebViewResolver*.class")
    exclude("com/lagradost/api/ContextHelper_jvmKt.class")
    archiveFileName.set("cloudstream-api-android.jar")
    destinationDirectory.set(layout.buildDirectory.dir("cloudstream-sdk"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.kotlinx.coroutines.test)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.tv.foundation)
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls) // HLS/M3U8 desteği için gerekli
    implementation(libs.androidx.media3.exoplayer.dash) // MPEG-DASH/MPD desteği (Aşama D)
    implementation(libs.androidx.media3.datasource.cronet) // Cronet tabanlı HTTP/1.1, HTTP/2 ve HTTP/3 desteği
    implementation(libs.androidx.media3.datasource.okhttp) // Cronet motoru kurulamazsa OkHttpDataSource desteği
    implementation(libs.cronet.embedded) // C++ Chromium ağ motoru
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.common)
    implementation(libs.media3.ffmpeg) // MP2 gibi cihazda çözücüsü bulunmayan ses biçimleri için.
    implementation(libs.okhttp)
    implementation(libs.okhttp.dnsoverhttps)
    implementation(libs.ktor.http) // CloudStream HLS çözümleyicisinin URL bağımlılığı
    implementation(libs.coil.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.juniversalchardet) // Altyazı karakter kodlaması (Universal Encoding Detector)
    implementation(libs.newpipe.extractor)
    implementation(libs.zxing.core)
    coreLibraryDesugaring(libs.desugar.jdk.libs.nio)

    // CloudStream Plugin & Scraper Destek Kütüphaneleri
    implementation(files(androidCloudStreamSdk.flatMap { it.archiveFile }))
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.0")
    implementation("org.jetbrains.kotlin:kotlin-reflect:2.2.10")
    implementation("me.xdrop:fuzzywuzzy:1.4.0")
    implementation("org.jsoup:jsoup:1.17.2")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.16.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("dev.whyoleg.cryptography:cryptography-core:0.6.0")
    implementation("dev.whyoleg.cryptography:cryptography-provider-optimal:0.6.0")
    implementation("org.mozilla:rhino:1.8.1")
    implementation("com.fleeksoft.ksoup:ksoup:0.2.6")
    implementation(libs.coil3)
    implementation(libs.coil3.network.okhttp)
    implementation(files("libs/torrserver-16k.aar"))

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
