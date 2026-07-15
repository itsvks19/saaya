plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.koin.compiler)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.itsvks.saaya"
    ndkVersion = "29.0.14206865"

    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.itsvks.saaya"
        minSdk = 26
        targetSdk = 37

        versionCode = 10
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            //signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }

    sourceSets {
        getByName("main") {
            jniLibs.directories += layout.buildDirectory.file("zig/jniLibs").get().asFile.absolutePath
        }
    }

    packaging {
        jniLibs.useLegacyPackaging = true
    }

    externalNativeBuild {
        cmake {
            path = file("CMakeLists.txt")
            version = "4.3.2"
        }
    }
}

ksp {
    arg("room.schemaLocation", layout.buildDirectory.file("generated/room/schemas").get().asFile.absolutePath)
    arg("room.incremental", "true")
    arg("room.generateKotlin", "true")
}

koinCompiler {
    userLogs = true
    debugLogs = false
    unsafeDslChecks = true
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-Xreturn-value-checker=check",
            "-Xcontext-sensitive-resolution",
            "-opt-in=kotlin.contracts.ExperimentalContracts",
            "-opt-in=kotlin.uuid.ExperimentalUuidApi"
        )
    }

    jvmToolchain(21)
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.bundles.nav3)
    implementation(platform(libs.koin.bom))
    implementation(libs.bundles.koin)

    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment.ktx)

    implementation(libs.bundles.ktor)
    implementation(libs.apache.commons.compress)

    implementation(libs.bundles.room)
    ksp(libs.androidx.room.compiler)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

tasks.register<Exec>("buildZig") {
    description = "Builds the Zig library"
    workingDir = file("src/main/zig")

    environment(
        "ANDROID_NDK_HOME",
        System.getenv("ANDROID_NDK")
    )

    doFirst {
        val version = try {
            providers.exec {
                commandLine("zig", "version")
            }.standardOutput.asText.get().trim()
        } catch (e: Exception) {
            throw GradleException(
                """
                Zig is not installed.

                Install Zig 0.15.2:
                https://ziglang.org/download/

                Ensure `zig` is available on your PATH.
                """.trimIndent(),
                e
            )
        }

        if (version != "0.15.2") {
            throw GradleException("Zig 0.15.2 is required. Found: $version")
        }
    }

    commandLine("zig", "build", "jni")
}

tasks.named("preBuild") {
    dependsOn("buildZig")
}
