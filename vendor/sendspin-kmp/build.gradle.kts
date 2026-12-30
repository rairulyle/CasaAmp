// Modified by CasaAmp: trimmed (see vendored.md).
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidMultiplatformLibrary)
}

group = "io.github.music-assistant"
version = "0.3.0"

kotlin {
    explicitApi()

    // Metadata that a consumer one Kotlin minor behind can read.
    compilerOptions {
        languageVersion.set(KotlinVersion.KOTLIN_2_3)
        apiVersion.set(KotlinVersion.KOTLIN_2_3)
    }

    android {
        namespace = "io.music_assistant.sendspin"
        compileSdk {
            val (api, minor) = libs.versions.android.compileSdk.get().split(".").map(String::toInt)
            version = release(api) { minorApiLevel = minor }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
        optimization {
            // The default already publishes a declared file; the API is incubating, so state it.
            consumerKeepRules.publish = true
            consumerKeepRules.file("consumer-rules.pro")
        }
    }

    sourceSets {
        commonMain.dependencies {
            // Public API types: StateFlow, Flow, CoroutineDispatcher, HttpClient.
            api(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.atomicfu)
            api(libs.ktor.client.core)
            implementation(libs.ktor.client.websockets)
            // Brings kotlinx-serialization-json as an API dependency.
            implementation(libs.ktor.client.json)
            implementation(libs.kermit)
            // Crypto primitives for the Noise (encrypted) protocol.
            implementation(libs.cryptography.core)
        }

        androidMain.dependencies {
            // Noise primitives backend (JCA crypto via the JDK provider).
            implementation(libs.cryptography.provider.jdk)
            // X25519, which the platform JCA registers only from API 33.
            implementation(libs.bouncycastle.provider)
            // Opus decoding for AndroidDecoderFactory.
            implementation(libs.concentus)
        }
    }
}
