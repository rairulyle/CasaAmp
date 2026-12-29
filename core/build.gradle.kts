import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.androidMultiplatformLibrary)
}

kotlin {
    android {
        namespace = "com.skullpluggery.casaamp.core"
        compileSdk {
            val (api, minor) = libs.versions.android.compileSdk.get().split(".").map(String::toInt)
            version = release(api) { minorApiLevel = minor }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

    applyDefaultHierarchyTemplate {
        common {
            group("jvmCommon") {
                withJvm()
                withCompilations { it.target.name == "android" }
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            api(libs.ktor.client.core)
            implementation(libs.ktor.client.websockets)
            api(libs.kotlinx.serialization.json)
            api(libs.settings)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.turbine)
            implementation(libs.settings.test)
        }
        /* What the JVM's TLS and OkHttp give both targets. */
        getByName("jvmCommonMain").dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test.junit)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.ktor.server.cio)
            implementation(libs.ktor.server.websockets)
            implementation(libs.slf4j.nop)
            implementation(libs.okhttp.tls)
            implementation(libs.okhttp.mockwebserver)
        }
    }
}

tasks.withType<Test>().configureEach {
    inputs.property("casaampLive", providers.environmentVariable("CASAAMP_LIVE").orElse(""))
    testLogging { exceptionFormat = TestExceptionFormat.FULL }
}

tasks.register<JavaExec>("devServer") {
    group = "application"
    description = "Runs the fake Music Assistant server for on-device checks (see docs/dev-server.md)."
    val testCompilation = kotlin.jvm().compilations.getByName("test")
    classpath = files(testCompilation.output.allOutputs, testCompilation.runtimeDependencyFiles)
    mainClass.set("com.skullpluggery.casaamp.core.dev.DevServerKt")
    /* Its own copy of the classes: a build while the server runs replaces them, and a class first needed after that
       could not be loaded any more. */
    doFirst {
        val (folders, jars) = classpath.files.partition { it.isDirectory }
        val run = temporaryDir.resolve("${System.currentTimeMillis()}")
        val copies = folders.mapIndexed { index, folder -> run.resolve("$index").also { folder.copyRecursively(it) } }
        classpath = files(copies, jars)
    }
}
