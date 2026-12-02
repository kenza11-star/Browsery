plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "dev.browsery.app"
    // Dependency Compose 1.12.x mensyaratkan compile terhadap API 37. targetSdk tetap 36.
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.browsery.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "0.6.0"

        // Hanya arm64-v8a (sesuai artefak GeckoView yang dipakai).
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    // Penandatanganan rilis: HANYA dari environment (diisi GitHub Secrets saat CI rilis).
    // Tidak ada keystore/kata sandi di repo. Tanpa environment ini, rilis tidak ditandatangani.
    val releaseKeystore: String? = System.getenv("BROWSERY_KEYSTORE_PATH")
    signingConfigs {
        if (!releaseKeystore.isNullOrBlank()) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("BROWSERY_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("BROWSERY_KEY_ALIAS")
                keyPassword = System.getenv("BROWSERY_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            // APK yang diunduh dari CI adalah build debug. Mode debuggable membuat Compose/ART jauh lebih lambat
            // (penyebab utama lag yang dapat dipastikan dari konfigurasi). Dimatikan; tetap ditandatangani kunci debug.
            isDebuggable = false
        }
        release {
            // R8 belum diuji bersama GeckoView; sengaja dimatikan sampai ada uji perangkat.
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        // GeckoView memakai API Java 17.
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        // Diagnostik sementara: tugas di bawah menggagalkan build bila ada error.
        abortOnError = false
        checkReleaseBuilds = false
        xmlReport = true
    }
}

// Diagnostik sementara: kosongkan peringatan Kotlin lama agar kuota anotasi CI memuat temuan lint.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.freeCompilerArgs.add("-nowarn")
}

// Diagnostik sementara: gagalkan lintDebug dengan ringkasan singkat temuan error.
tasks.matching { it.name == "lintDebug" }.configureEach {
    doLast {
        val dir = layout.buildDirectory.get().asFile
        val xml = File(dir, "reports/lint-results-debug.xml")
        if (!xml.exists()) {
            throw GradleException("LINT no xml; reports=" + File(dir, "reports").list()?.joinToString(","))
        }
        val t = xml.readText()
        val issues = Regex("(?s)<issue\\s[^>]*?severity=\"(Error|Fatal)\"[^>]*>.*?</issue>").findAll(t).map { it.value }.toList()
        if (issues.isNotEmpty()) {
            val lines = issues.take(6).map { b ->
                val id = Regex("id=\"([^\"]*)\"").find(b)?.groupValues?.get(1)
                val msg = Regex("message=\"([^\"]*)\"").find(b)?.groupValues?.get(1)?.take(110)
                val loc = Regex("file=\"([^\"]*)\"[^>]*?line=\"(\\d+)\"").find(b)
                id + " " + loc?.groupValues?.get(1)?.substringAfterLast("/") + ":" + loc?.groupValues?.get(2) + " " + msg
            }
            throw GradleException("LINT " + issues.size + "\n" + lines.joinToString("\n"))
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.0")

    // Data lokal (bookmark, riwayat, pintasan, sesi tab, unduhan).
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")

    // Pengaturan.
    implementation("androidx.datastore:datastore-preferences:1.1.7")

    // Pantauan halaman berkala (asisten AI).
    implementation("androidx.work:work-runtime-ktx:2.10.1")

    // Mesin unduhan: HTTP/1.1 dipaksa agar tiap koneksi paralel benar-benar koneksi TCP sendiri.
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Mesin web: GeckoView rilis stabil, arm64-v8a.
    implementation("org.mozilla.geckoview:geckoview-arm64-v8a:159.0.20261102144711")

    // Pindai QR untuk Authenticator: ZXing core (Java murni, di perangkat) + CameraX untuk pratinjau/analisis.
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")

    testImplementation("junit:junit:4.13.2")
}
