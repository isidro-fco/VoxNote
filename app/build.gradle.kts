import java.time.Duration

plugins {
    application
    alias(libs.plugins.javafx)
    alias(libs.plugins.spotless)
}

group = "dev.voxnote"
version = "1.2.2"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
        vendor = JvmVendorSpec.ADOPTIUM
    }
}

javafx {
    version = libs.versions.javafx.get()
    modules = listOf("javafx.controls", "javafx.fxml", "javafx.media")
}

application {
    mainModule = "dev.voxnote.app"
    mainClass = "dev.voxnote.VoxNoteApp"
    applicationDefaultJvmArgs =
        listOf("-Xmx512m", "-XX:+UseSerialGC", "--enable-native-access=javafx.graphics,org.xerial.sqlitejdbc")
}

dependencies {
    implementation(libs.bootstrapfx)
    implementation(libs.jackson.databind)
    implementation(libs.sqlite.jdbc)
    implementation(libs.slf4j.api)
    implementation(libs.pdfbox)
    runtimeOnly(libs.logback.classic)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj)
    testImplementation(libs.archunit)
    testImplementation(libs.testfx.junit5)
    testImplementation(libs.jsonschema.validator)
    testRuntimeOnly(libs.junit.launcher)
    testRuntimeOnly(libs.monocle)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-Xlint:all", "-Xlint:-requires-automatic", "-Xlint:-exports", "-Xlint:-missing-explicit-ctor"))
}

tasks.test {
    useJUnitPlatform()
    // UI tests run without a display through Monocle's headless Glass platform.
    systemProperty("glass.platform", "Monocle")
    systemProperty("monocle.platform", "Headless")
    systemProperty("prism.order", "sw")
    systemProperty("prism.text", "t2k")
    systemProperty("testfx.headless", "true")
    jvmArgs(
        "--enable-native-access=ALL-UNNAMED",
        "--add-exports=javafx.graphics/com.sun.glass.ui=ALL-UNNAMED",
        "--add-exports=javafx.graphics/com.sun.glass.ui.delegate=ALL-UNNAMED",
        "--add-opens=javafx.graphics/com.sun.glass.ui=ALL-UNNAMED",
    )
    // Opt-in check with the real engine (RealPipelineIT); it gets a longer timeout.
    val itMedia = providers.systemProperty("voxnote.it.media").orElse("")
    val itModels = providers.systemProperty("voxnote.it.models").orElse("")
    systemProperty("voxnote.it.media", itMedia.get())
    systemProperty("voxnote.it.models", itModels.get())
    systemProperty("voxnote.it.minutes", providers.systemProperty("voxnote.it.minutes").orElse("5").get())
    systemProperty(
        "voxnote.it.download", providers.systemProperty("voxnote.it.download").orElse("false").get())
    systemProperty("voxnote.it.mic", providers.systemProperty("voxnote.it.mic").orElse("false").get())
    // Opt-in download with the real yt-dlp (YtDlpRealIT, uses the network).
    systemProperty("voxnote.it.link", providers.systemProperty("voxnote.it.link").orElse("").get())
    systemProperty("voxnote.ytdlp", providers.systemProperty("voxnote.ytdlp").orElse("").get())
    systemProperty(
        "voxnote.it.translate", providers.systemProperty("voxnote.it.translate").orElse("false").get())
    systemProperty(
        "voxnote.it.context", providers.systemProperty("voxnote.it.context").orElse("").get())
    systemProperty(
        "voxnote.it.fixtures", providers.systemProperty("voxnote.it.fixtures").orElse("false").get())
    val longRun =
        itMedia.get().isNotBlank() ||
            providers.systemProperty("voxnote.it.translate").orElse("false").get() == "true"
    timeout = if (longRun) Duration.ofMinutes(60) else Duration.ofMinutes(5)
    testLogging {
        showStandardStreams =
            itMedia.get().isNotBlank() ||
            providers.systemProperty("voxnote.it.fixtures").isPresent ||
            providers.systemProperty("voxnote.it.download").isPresent ||
            providers.systemProperty("voxnote.it.mic").isPresent ||
            providers.systemProperty("voxnote.it.link").isPresent ||
            providers.systemProperty("voxnote.it.translate").isPresent
    }
    // Contract tests read the schemas from the repository root.
    systemProperty("voxnote.contracts", rootProject.file("contracts").absolutePath)
    inputs.dir(rootProject.file("contracts")).withPropertyName("contracts")
}

spotless {
    java {
        target("src/**/*.java")
        googleJavaFormat()
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
}

tasks.register<JavaExec>("exportLogos") {
    group = "design"
    description = "Writes the cat logo SVGs to docs/design/logo (ROADMAP §10.1)."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "dev.voxnote.tools.ExportLogos"
    args(rootProject.file("docs/design/logo").absolutePath)
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
}

tasks.register<JavaExec>("exportIcons") {
    group = "design"
    description = "Writes the installer icons (cat on a chocolate tile) to packaging/icons."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "dev.voxnote.tools.ExportIcons"
    args(rootProject.file("packaging/icons").absolutePath)
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
    systemProperty("glass.platform", "Monocle")
    systemProperty("monocle.platform", "Headless")
    systemProperty("prism.order", "sw")
}

// The LLM output schemas are the contract (contracts/llm); the app ships them as resources so
// voxnote-llm can turn them into a grammar.
tasks.processResources {
    from(rootProject.file("contracts/llm")) {
        include("*.schema.json")
        into("dev/voxnote/contracts/llm")
    }
}

// ---- Packaging (ROADMAP Fase 7, ADR-018) --------------------------------------------------------
// ./gradlew :app:jpackageImage   -> build/jpackage/image/VoxNote (any OS, for testing)
// ./gradlew :app:jpackageInstaller -> build/jpackage/installer/VoxNote-1.0.0.msi on Windows
// Engines come from -Pvoxnote.asrDir / -Pvoxnote.llmDir (default: the CMake release build trees);
// FFmpeg from -Pvoxnote.ffmpegDir (Windows installer: required; elsewhere the system's ffmpeg).
val isWindows = System.getProperty("os.name").lowercase().contains("win")
val exe = if (isWindows) ".exe" else ""
val packagingDir = layout.buildDirectory.dir("jpackage")
val toolHome = javaToolchains.launcherFor(java.toolchain).map { it.metadata.installationPath }
val appVersion = version.toString()

/** JDK modules for the runtime: jdeps output plus what is loaded reflectively (ADR-018). */
val runtimeModules =
    listOf(
        "java.base", "java.desktop", "java.naming", "java.net.http", "java.scripting", "java.sql",
        "java.logging", "java.management", "java.sql.rowset", "java.xml", "jdk.jfr", "jdk.unsupported",
        "jdk.crypto.ec",
        "jdk.localedata", "jdk.charsets", "jdk.zipfs",
    )

val stageMods by tasks.registering(Sync::class) {
    group = "distribution"
    description = "Copies the app jar and its runtime dependencies to build/jpackage/mods."
    from(tasks.jar)
    from(configurations.runtimeClasspath)
    into(packagingDir.map { it.dir("mods") })
}

val jlinkRuntime by tasks.registering(Exec::class) {
    group = "distribution"
    description = "Builds a trimmed Java runtime with jlink (JavaFX and the app stay on the module path)."
    val out = packagingDir.map { it.dir("runtime") }
    outputs.dir(out)
    inputs.property("modules", runtimeModules)
    executable = toolHome.get().file("bin/jlink$exe").asFile.absolutePath
    args(
        "--add-modules", runtimeModules.joinToString(","),
        "--include-locales=es,en",
        "--strip-debug", "--no-header-files", "--no-man-pages", "--compress=zip-6",
        "--output", out.get().asFile.absolutePath,
    )
    doFirst { out.get().asFile.deleteRecursively() }
}

val asrDir =
    providers.gradleProperty("voxnote.asrDir")
        .orElse(rootProject.file("engines/build/${if (isWindows) "windows" else "linux"}-cpu-release/asr").absolutePath)
val llmDir =
    providers.gradleProperty("voxnote.llmDir")
        .orElse(rootProject.file("engines/build/${if (isWindows) "windows" else "linux"}-llm-cpu-release/llm").absolutePath)
val ffmpegDir = providers.gradleProperty("voxnote.ffmpegDir")
// yt-dlp for links (ADR-020) from -Pvoxnote.ytdlpDir: the standalone binary, LICENSE and
// THIRD_PARTY_LICENSES.txt. Required by both installers.
val ytdlpDir = providers.gradleProperty("voxnote.ytdlpDir")

val stageContent by tasks.registering(Sync::class) {
    group = "distribution"
    description = "Stages engines/, ffmpeg/ and legal/ that ship inside the app folder."
    into(packagingDir.map { it.dir("content") })
    into("engines") {
        from(asrDir) { include("voxnote-asr$exe", "*.dll") }
        from(llmDir) { include("voxnote-llm$exe", "*.dll") }
    }
    if (ffmpegDir.isPresent) {
        into("ffmpeg") { from(ffmpegDir) { include("ffmpeg$exe", "*.dll", "LICENSE*", "*.txt") } }
    }
    if (ytdlpDir.isPresent) {
        into("yt-dlp") {
            from(ytdlpDir) {
                // deno: the JavaScript runtime yt-dlp needs for YouTube (ADR-020), when given.
                include("yt-dlp$exe", "deno$exe")
                filePermissions { unix("rwxr-xr-x") }
            }
            from(ytdlpDir) { include("LICENSE*", "THIRD_PARTY_LICENSES*") }
        }
    }
    // Full license texts of everything shipped (THIRD_PARTY_NOTICES.md lists which applies where).
    into("legal") {
        from(rootProject.file("LICENSE"))
        from(rootProject.file("THIRD_PARTY_NOTICES.md"))
        from(rootProject.file("packaging/licenses")) { into("licenses") }
        from(rootProject.file("engines/third_party/whisper.cpp/LICENSE")) { into("licenses"); rename { "MIT-whisper.cpp.txt" } }
        from(rootProject.file("engines/third_party/llama.cpp/LICENSE")) { into("licenses"); rename { "MIT-llama.cpp.txt" } }
        from(rootProject.file("app/src/main/resources/dev/voxnote/fonts")) { include("OFL-*.txt"); into("licenses") }
    }
    configurations.runtimeClasspath.get().files.forEach { jar ->
        into("legal/java/${jar.name.removeSuffix(".jar")}") {
            from(zipTree(jar)) { include("META-INF/LICENSE*", "META-INF/NOTICE*") }
            includeEmptyDirs = false
        }
    }
    val asr = asrDir.map { File(it, "voxnote-asr$exe") }
    val llm = llmDir.map { File(it, "voxnote-llm$exe") }
    doFirst {
        listOf(asr.get(), llm.get()).forEach {
            check(it.isFile) { "Falta el motor ${it.absolutePath}: compílalo o pasa -Pvoxnote.asrDir / -Pvoxnote.llmDir" }
        }
    }
}

/** Arguments shared by the app image and the installer. */
fun jpackageCommon(type: String, dest: File): List<String> {
    val content = packagingDir.get().dir("content").asFile
    // ffmpeg/ and yt-dlp/ only exist when -Pvoxnote.ffmpegDir / -Pvoxnote.ytdlpDir were given.
    val dirs =
        listOf("engines", "legal") +
            (if (ffmpegDir.isPresent) listOf("ffmpeg") else emptyList()) +
            (if (ytdlpDir.isPresent) listOf("yt-dlp") else emptyList())
    val appContent = dirs.map { File(content, it) }
    val icon = rootProject.file(if (isWindows) "packaging/icons/voxnote.ico" else "packaging/icons/voxnote.png")
    val javaOptions =
        listOf("-Dvoxnote.home=\$APPDIR/..", "-Xmx512m", "-XX:+UseSerialGC", "--enable-native-access=javafx.graphics,javafx.media,org.xerial.sqlitejdbc")
    return listOf(
        "--type", type,
        "--dest", dest.absolutePath,
        "--name", "VoxNote",
        "--app-version", appVersion,
        "--vendor", "VoxNote",
        "--copyright", "Software libre",
        "--description", "Transcribe tus clases y estudia con IA local, sin internet",
        "--icon", icon.absolutePath,
        "--runtime-image", packagingDir.get().dir("runtime").asFile.absolutePath,
        "--module-path", packagingDir.get().dir("mods").asFile.absolutePath,
        "--module", "dev.voxnote.app/dev.voxnote.VoxNoteApp",
        "--app-content", appContent.joinToString(",") { it.absolutePath },
    ) + javaOptions.flatMap { listOf("--java-options", it) }
}

tasks.register<Exec>("jpackageImage") {
    group = "distribution"
    description = "Builds the runnable app folder build/jpackage/image/VoxNote with jpackage."
    dependsOn(stageMods, jlinkRuntime, stageContent)
    val dest = packagingDir.map { it.dir("image") }
    outputs.dir(dest)
    executable = toolHome.get().file("bin/jpackage$exe").asFile.absolutePath
    args(jpackageCommon("app-image", dest.get().asFile))
    doFirst { dest.get().asFile.deleteRecursively() }
}

tasks.register<Exec>("jpackageInstaller") {
    group = "distribution"
    description = "Builds the installer: MSI on Windows (WiX), DEB on Linux."
    dependsOn(stageMods, jlinkRuntime, stageContent)
    val dest = packagingDir.map { it.dir("installer") }
    outputs.dir(dest)
    executable = toolHome.get().file("bin/jpackage$exe").asFile.absolutePath
    val license = rootProject.file("LICENSE").absolutePath
    val windows = isWindows
    val hasFfmpeg = ffmpegDir.isPresent
    val hasYtdlp = ytdlpDir.isPresent
    val ytdlpName = "yt-dlp$exe" // resolved here: the action must not touch script objects
    run {
            val os =
                if (windows) {
                    listOf(
                        "--win-dir-chooser", "--win-menu", "--win-menu-group", "VoxNote",
                        "--win-shortcut", "--win-shortcut-prompt",
                        // Never change it: Windows uses it to upgrade an installed VoxNote in place.
                        "--win-upgrade-uuid", "6f0c8a52-6d1e-4c4b-9a39-3f1c3a7b2e15",
                        "--license-file", license,
                        "--about-url", "https://github.com/isidro-fco/VoxNote",
                    )
                } else {
                    listOf(
                        "--linux-package-name", "voxnote", "--linux-shortcut",
                        "--linux-app-category", "education", "--linux-menu-group", "Education",
                        // JavaFX loads GTK 3 and OpenGL from its own jars, so jpackage cannot see them.
                        "--linux-package-deps", "ffmpeg, libgtk-3-0t64 | libgtk-3-0, libgl1",
                        // Our VoxNote.desktop: adds StartupWMClass so the dock shows the cat icon.
                        "--resource-dir", rootProject.file("packaging/linux").absolutePath,
                        "--linux-rpm-license-type", "MIT",
                    )
                }
            args(jpackageCommon(if (windows) "msi" else "deb", dest.get().asFile) + os)
    }
    doFirst {
        check(!windows || hasFfmpeg) { "El MSI necesita FFmpeg: pasa -Pvoxnote.ffmpegDir=<carpeta con ffmpeg.exe>" }
        check(hasYtdlp) { "El instalador necesita yt-dlp: pasa -Pvoxnote.ytdlpDir=<carpeta con $ytdlpName>" }
        dest.get().asFile.deleteRecursively()
    }
}
