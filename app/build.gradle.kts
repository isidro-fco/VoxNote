import java.time.Duration

plugins {
    application
    alias(libs.plugins.javafx)
    alias(libs.plugins.spotless)
}

group = "dev.voxnote"
version = "0.1.0-SNAPSHOT"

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
    systemProperty(
        "voxnote.it.fixtures", providers.systemProperty("voxnote.it.fixtures").orElse("false").get())
    timeout = if (itMedia.get().isBlank()) Duration.ofMinutes(5) else Duration.ofMinutes(40)
    testLogging {
        showStandardStreams =
            itMedia.get().isNotBlank() ||
            providers.systemProperty("voxnote.it.fixtures").isPresent ||
            providers.systemProperty("voxnote.it.download").isPresent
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

// The LLM output schemas are the contract (contracts/llm); the app ships them as resources so
// voxnote-llm can turn them into a grammar.
tasks.processResources {
    from(rootProject.file("contracts/llm")) {
        include("*.schema.json")
        into("dev/voxnote/contracts/llm")
    }
}
