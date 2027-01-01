import java.io.ByteArrayOutputStream
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

/* -Pcasaamp.targetSdk=37 tries out what a higher target changes, before it is raised for good. */
private val target = (findProperty("casaamp.targetSdk") as String? ?: libs.versions.android.targetSdk.get()).toInt()

/* From this target on Android keeps an app off the local network until the user allows it. Google asks apps with a lower
   target not to declare the permission. */
private val localNetworkGuarded = target >= 37

private val givenVersion = findProperty("casaamp.versionName") as String?

android {
    namespace = "com.skullpluggery.casaamp"
    compileSdk {
        val (api, minor) = libs.versions.android.compileSdk.get().split(".").map(String::toInt)
        version = release(api) { minorApiLevel = minor }
    }

    defaultConfig {
        applicationId = "com.skullpluggery.casaamp"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = target
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = (findProperty("casaamp.versionCode") as String?)?.toInt() ?: 1
        versionName = givenVersion ?: "0.1.0"
    }

    buildTypes {
        /* Debug and perf builds are their own app, "CasaAmp Dev", so they install beside a release that is signed
           with another key. */
        debug {
            applicationIdSuffix = ".dev"
            buildConfigField("boolean", "APP_LOGS", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("boolean", "APP_LOGS", "false")
        }
        /* The release build for measuring on a real TV: the debug key, the app's logs and the debug switches
           (adb shell only). */
        create("perf") {
            initWith(getByName("release"))
            applicationIdSuffix = ".dev"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            buildConfigField("boolean", "APP_LOGS", "true")
        }
    }

    sourceSets {
        getByName("perf") {
            kotlin.directories += "src/debug/kotlin"
            manifest.srcFile("src/debug/AndroidManifest.xml")
            res.srcDir("src/debug/res")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Compositions in unit tests trace and log.
    testOptions.unitTests.isReturnDefaultValues = true
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":theme"))
    implementation(project(":sendspin-kmp"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.tv.material)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.lifecycle.viewmodel.navigation3)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.androidsvg)
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kermit)
    implementation(libs.ktor.client.websockets)
    implementation(libs.media3.session)
    implementation(libs.media3.common)
    implementation(libs.profileinstaller)
    implementation(libs.androidx.window)
    implementation(libs.zxing.core)
    implementation(libs.car.app)
    implementation(libs.car.app.projected)
    implementation(libs.media.compat)
    debugImplementation(libs.compose.ui.tooling)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.settings.test)
    testImplementation(libs.kxml2)
    androidTestImplementation(libs.kotlin.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    // Robolectric would stand in for the device in a test that runs on one.
    androidTestImplementation(libs.car.app.testing) { exclude(group = "org.robolectric") }
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
}

/* The Licences page is written at build time from NOTICE and from the variant's resolved runtime classpath,
   so it cannot drift from either. Each library's licences are those its Maven POM declares, or the nearest
   parent POM's (where two libraries name different versions of one parent, the newer one's); a library with
   none fails the build. */
abstract class LicencesTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val notice: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val licence: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val apacheLicence: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val otherLicences: RegularFileProperty

    @get:Input
    abstract val libraries: ListProperty<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun write() {
        /* R8 leaves nothing of these in a release: they hold only annotations for compilers. */
        val annotationsOnly = setOf("org.checkerframework:checker-qual")
        val others = otherLicences.get().asFile.readText()
        val uncredited = libraries.get().map { it.lines().first() to it.lines().drop(1) }
            .filter { (_, licences) -> licences.any { "Apache" !in it } }
            .map { (module) -> module.substringBeforeLast(':') }
            .filter { it !in annotationsOnly && "($it)" !in others }
        check(uncredited.isEmpty()) { "Add the notices of $uncredited to licences/other.txt" }
        val raw = outputDir.dir("raw").get().asFile
        raw.mkdirs()
        notice.get().asFile.copyTo(raw.resolve("notice.txt"), overwrite = true)
        raw.resolve("libraries.txt").writeText(libraries.get().joinToString("\n\n", postfix = "\n"))
        licence.get().asFile.copyTo(raw.resolve("gpl.txt"), overwrite = true)
        apacheLicence.get().asFile.copyTo(raw.resolve("apache.txt"), overwrite = true)
        raw.resolve("other_licences.txt").writeText(others)
    }
}

private class Pom(val licences: List<String>, val parent: String?)

/* Concentus's POM names its licence only "LICENSE". The file it links
   (https://raw.githubusercontent.com/lostromb/concentus/master/LICENSE, read 2026-12-21) is the Opus codec's
   BSD 3-Clause licence. Tied to that version: a newer one shows its POM's words until its licence has been read. */
private val licenceOverrides = mapOf(
    "io.github.jaredmdobson:concentus:1.0.2" to listOf("BSD 3-Clause License (the Opus codec's), https://raw.githubusercontent.com/lostromb/concentus/master/LICENSE"),
)

private fun org.w3c.dom.Element.children(tag: String): List<org.w3c.dom.Element> =
    (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<org.w3c.dom.Element>().filter { it.tagName == tag }

private fun org.w3c.dom.Element.text(tag: String): String? = children(tag).firstOrNull()?.textContent?.trim()?.ifEmpty { null }

private fun readPom(file: File): Pom {
    val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    val root = factory.newDocumentBuilder().parse(file).documentElement
    val licences = root.children("licenses").flatMap { it.children("license") }
        .map { licence -> listOfNotNull(licence.text("name"), licence.text("url")).joinToString(", ") }
    val parent = root.children("parent").firstOrNull()?.let { "${it.text("groupId")}:${it.text("artifactId")}:${it.text("version")}" }
    return Pom(licences, parent)
}

private fun Project.poms(coordinates: Collection<String>): Map<String, Pom> {
    if (coordinates.isEmpty()) return emptyMap()
    val configuration = configurations.detachedConfiguration(*coordinates.map { dependencies.create("$it@pom") }.toTypedArray())
    configuration.isTransitive = false
    return configuration.resolvedConfiguration.resolvedArtifacts.associate { artifact ->
        val id = artifact.moduleVersion.id
        "${id.group}:${id.name}:${id.version}" to readPom(artifact.file)
    }
}

private fun Project.licencesOf(modules: List<String>): Map<String, List<String>> {
    val found = modules.mapNotNull { module -> licenceOverrides[module]?.let { module to it } }.toMap().toMutableMap()
    var pending = (modules - found.keys).associateWith { it }
    repeat(5) {
        val poms = poms(pending.values.toSet())
        pending = pending.mapNotNull { (module, pomId) ->
            val pom = poms[pomId] ?: poms.getValue(poms.keys.single { it.substringBeforeLast(':') == pomId.substringBeforeLast(':') })
            when {
                pom.licences.isNotEmpty() -> null.also { found[module] = pom.licences }
                else -> pom.parent?.let { module to it }
            }
        }.toMap()
    }
    val missing = modules - found.keys
    check(missing.isEmpty()) { "No licence found in the POMs of $missing" }
    return found
}

private fun Project.runtimeModules(configuration: Configuration): List<String> =
    configuration.incoming.resolutionResult.allComponents
        .filter { component ->
            component.id is org.gradle.api.artifacts.component.ModuleComponentIdentifier &&
                component.variants.none { it.externalVariant.isPresent } &&
                component.variants.none { variant ->
                    variant.attributes.keySet().any { it.name == "org.gradle.category" && variant.attributes.getAttribute(it).toString() == "platform" }
                }
        }
        .map { (it.id as org.gradle.api.artifacts.component.ModuleComponentIdentifier).run { "$group:$module:$version" } }
        .distinct()
        .sorted()

/* Google Play takes an app with the media templates of the Car App Library only in its internal and closed tests, and a release
   bundle is what goes there. A release APK and a bundle share one manifest in one run, so without -Pcasaamp.carTemplates a
   run that names the bundle has none of them. Names can be shortened: the check below catches a bundle that was not seen here. */
private val carTemplatesAsked = (findProperty("casaamp.carTemplates") as String?)?.toBooleanStrict()
private val namesBundle = gradle.startParameter.taskNames.any { it.substringAfterLast(':').startsWith("bundle") }

/* A Google Play build tells of no releases on GitHub and links to none: they offer an APK. */
private val playStoreAsked = (findProperty("casaamp.playStore") as String?)?.toBooleanStrict()

/* The commit this is built from, and whether files under git differ from it. Without git, or outside a clone, it is empty. */
abstract class GitFact : ValueSource<String, GitFact.Asked> {
    interface Asked : ValueSourceParameters {
        val folder: DirectoryProperty
        val command: ListProperty<String>
    }

    @get:Inject
    abstract val exec: ExecOperations

    override fun obtain(): String = runCatching {
        val said = ByteArrayOutputStream()
        val result = exec.exec {
            workingDir(parameters.folder)
            commandLine(listOf("git") + parameters.command.get())
            standardOutput = said
            errorOutput = ByteArrayOutputStream()
            isIgnoreExitValue = true
        }
        if (result.exitValue == 0) said.toString().trim() else ""
    }.getOrDefault("")
}

private fun git(vararg asked: String): Provider<String> = providers.of(GitFact::class) {
    parameters.folder.set(rootProject.layout.projectDirectory)
    parameters.command.set(asked.toList())
}

private val commit = git("rev-parse", "--short=8", "HEAD")
private val changes = git("status", "--porcelain", "--untracked-files=no")

/* Fails a build whose manifest does not have what `expected` says of the templates: all of it, or nothing. */
abstract class CarTemplatesCheck : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    @get:Input
    abstract val expected: Property<Boolean>

    @TaskAction
    fun check() {
        val text = manifest.get().asFile.readText()
        val marks = listOf("androidx.car.app.MEDIA_TEMPLATES", "androidx.car.app.minCarApiLevel", "androidx.car.app.CarAppService", "CasaCarAppService")
        val wrong = marks.filter { (it in text) != expected.get() }
        check(wrong.isEmpty()) { "The media templates should be ${if (expected.get()) "in" else "out of"} this build, but the manifest says otherwise of $wrong. Pass -Pcasaamp.carTemplates=${expected.get()}." }
        check("com.google.android.gms.car.application" in text) { "Android Auto would not list this app" }
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val isRelease = variant.name == "release"
        val carTemplates = carTemplatesAsked ?: !(isRelease && namesBundle)
        if (carTemplates) {
            variant.sources.manifests.addStaticManifestFile("src/carTemplates/AndroidManifest.xml")
            variant.sources.res?.addStaticSourceDirectory("src/carTemplates/res")
        }
        val playStore = playStoreAsked ?: (isRelease && namesBundle)
        variant.buildConfigFields?.put("PLAY_STORE", com.android.build.api.variant.BuildConfigField("boolean", playStore.toString(), null))
        variant.buildConfigFields?.put("CAR_TEMPLATES", com.android.build.api.variant.BuildConfigField("boolean", carTemplates.toString(), null))
        variant.buildConfigFields?.put("COMMIT", commit.map { com.android.build.api.variant.BuildConfigField("String", "\"$it\"", null) })
        variant.buildConfigFields?.put("DIRTY", changes.map { com.android.build.api.variant.BuildConfigField("boolean", it.isNotEmpty().toString(), null) })
        variant.buildConfigFields?.put("VERSION_GIVEN", com.android.build.api.variant.BuildConfigField("boolean", (givenVersion != null).toString(), null))
        if (localNetworkGuarded) variant.sources.manifests.addStaticManifestFile("src/localNetwork/AndroidManifest.xml")
        fun check(of: String, templates: Boolean) = tasks.register<CarTemplatesCheck>("check$name${of}CarTemplates") {
            manifest.set(variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST))
            expected.set(templates)
        }
        val checks = mapOf("assemble$name" to check("Apk", carTemplates), "bundle$name" to check("Bundle", carTemplatesAsked ?: !isRelease))
        tasks.configureEach { checks[this.name]?.let { dependsOn(it) } }
        val task = tasks.register<LicencesTask>("generate${name}Licences") {
            notice.set(rootProject.layout.projectDirectory.file("NOTICE"))
            licence.set(rootProject.layout.projectDirectory.file("LICENSE"))
            apacheLicence.set(rootProject.layout.projectDirectory.file("vendor/sendspin-kmp/LICENSE"))
            otherLicences.set(rootProject.layout.projectDirectory.file("licences/other.txt"))
            libraries.set(
                provider {
                    val modules = runtimeModules(variant.runtimeConfiguration)
                    val licences = licencesOf(modules)
                    modules.map { module -> "$module\n  ${licences.getValue(module).joinToString("\n  ")}" }
                },
            )
        }
        variant.sources.res?.addGeneratedSourceDirectory(task, LicencesTask::outputDir)
    }
}
