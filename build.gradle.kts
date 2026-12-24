import java.nio.file.Files
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

plugins {
    id("java")
    id("application")
    id("org.openjfx.javafxplugin") version "0.1.0"
}

group = "be.cookies.studio.core"
version = providers.gradleProperty("releaseVersion").getOrElse("1.0.0")

// Mission builds can keep previous binaries, resources and reports intact.
providers.gradleProperty("distributionBuildDirectory").orNull?.let {
    val output = file(it).toPath().toAbsolutePath().normalize()
    require(output.startsWith(projectDir.toPath().resolve("build").toAbsolutePath().normalize())) {
        "Distribution output must remain under the project build directory"
    }
    layout.buildDirectory.set(output.toFile())
}

repositories {
    mavenCentral()
    maven {
        url = uri("https://jitpack.io")
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

javafx {
    version = "25"
    modules = listOf("javafx.controls", "javafx.fxml","javafx.media")
}

application {
    mainClass.set("be.cookies.studio.core.PackagedLauncher")
    applicationDefaultJvmArgs = listOf("--enable-native-access=javafx.graphics,javafx.media,ALL-UNNAMED")
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:6.0.0"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    implementation("com.github.hervegirod:fxsvgimage:1.2")
    implementation("com.google.code.gson:gson:2.14.0")
}

tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }

tasks.test {
    inputs.property("imageSmoke",providers.environmentVariable("COOKIECORE_IMAGE_SMOKE").orElse("false"))
    inputs.property("packFixture",providers.environmentVariable("COOKIECORE_FIXTURE_ZIP").orElse(""))
    systemProperty("cookiecore.runtime.integration", providers.gradleProperty("prismIntegration").orElse("false").get())
    useJUnitPlatform()
    // JavaFX libraries loaded on the test classpath belong to unnamed modules.
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    // CI Windows TEMP may use a junction or an 8.3 alias. Fixtures need a
    // canonical physical root; production path/link checks remain unchanged.
    val fixtureTemp = layout.buildDirectory.dir("test-tmp")
    doFirst {
        val directory = fixtureTemp.get().asFile.toPath()
        Files.createDirectories(directory)
        systemProperty("java.io.tmpdir", directory.toRealPath().toString())
        val profile = directory.resolve("synthetic-profile")
        Files.createDirectories(profile)
        systemProperty("user.home", profile.toString())
        for (name in listOf("LOCALAPPDATA", "APPDATA", "USERPROFILE")) environment(name, profile.toString())
    }

    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showExceptions = true
        showCauses = true
        showStackTraces = true
    }
}
val releaseVersion = project.version.toString()
require(Regex("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})").matches(releaseVersion))
val generatedVersion = layout.buildDirectory.dir("generated/version")
val generateVersion by tasks.registering {
    inputs.property("version", releaseVersion)
    outputs.dir(generatedVersion)
    doLast { generatedVersion.get().file("version.txt").asFile.apply { parentFile.mkdirs(); writeText(releaseVersion) } }
}
sourceSets.main { resources.srcDir(generatedVersion) }
tasks.processResources { dependsOn(generateVersion) }
tasks.jar { archiveFileName.set("cookie-core.jar") }
val packageInput by tasks.registering(Sync::class) {
    dependsOn(tasks.jar)
    into(layout.buildDirectory.dir("package-input"))
    from(tasks.jar)
    from(configurations.runtimeClasspath)
    from("tools/distribution/notices") { into("notices") }
}
// The fourth version component is reserved for Microsoft Store.
require(releaseVersion.split('.').let { parts ->
    parts.size == 3 && parts.all { it.toIntOrNull() in 0..65535 } && parts[0].toInt() > 0
}) { "Store version must be MAJOR.MINOR.PATCH (major 1..65535, minor/patch 0..65535)" }

fun registerStorePackage(taskName: String, mode: String) = tasks.register<Exec>(taskName) {
    group = "distribution"
    description = "Build Windows x64 $mode with bundled Java 25 and JavaFX"
    dependsOn(packageInput)
    doFirst {
        val jdk = javaToolchains.launcherFor(java.toolchain).get().metadata.installationPath.asFile
        commandLine("powershell.exe", "-NoProfile", "-ExecutionPolicy", "RemoteSigned", "-File", "tools/store/Package.ps1",
            "-Version", releaseVersion, "-Jdk", jdk.absolutePath, "-Mode", mode,
            "-IdentityFile", providers.gradleProperty("storeIdentityFile").getOrElse("tools/store/identity.json"))
    }
}
registerStorePackage("packageLegacyStoreAppImage", "AppImage")
registerStorePackage("packageMsix", "Msix")
tasks.register<Exec>("testStorePackaging") {
    group = "verification"
    commandLine("powershell.exe", "-NoProfile", "-ExecutionPolicy", "RemoteSigned", "-File", "tools/store/Test-Packaging.ps1")
}
tasks.check { dependsOn("testStorePackaging") }


// Public trust anchor only; private signing keys must remain outside the repository.
val updatePublicKey = providers.gradleProperty("updatePublicKeyFile")
val requireUpdatePublicKey = providers.gradleProperty("requireUpdatePublicKey").orElse("false")
val validateUpdatePublicKey by tasks.registering {
    // Deliberately runs even when processResources is up-to-date.
    doLast {
        require(requireUpdatePublicKey.get() in listOf("true", "false")) { "requireUpdatePublicKey must be true or false" }
        require(!file("src/main/resources/distribution-key.der").exists()) { "Supply the public trust anchor through updatePublicKeyFile only" }
        require(requireUpdatePublicKey.get() != "true" || updatePublicKey.isPresent) { "A public Ed25519 trust anchor is required for this candidate" }
        if (updatePublicKey.isPresent) {
            val keyFile = file(updatePublicKey.get())
            require(keyFile.isFile && keyFile.length() in 1..1024) { "Public key must be an existing bounded X509 DER file" }
            val bytes = keyFile.readBytes()
            val key = KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(bytes))
            Signature.getInstance("Ed25519").initVerify(key)
            require(bytes.contentEquals(key.encoded)) { "Public key must use canonical X509 DER encoding" }
        }
    }
}
tasks.processResources {
    dependsOn(validateUpdatePublicKey)
    inputs.property("updateTrustAnchor", updatePublicKey.orElse(""))
    // Copy tasks can retain a removed input: never ship a stale trust anchor.
    doFirst { Files.deleteIfExists(destinationDir.toPath().resolve("distribution-key.der")) }
    if (updatePublicKey.isPresent) {
        from(updatePublicKey) { rename { "distribution-key.der" } }
    }
}
fun windowsPackage(name: String, mode: String) = tasks.register<Exec>(name) {
    group = "distribution"
    dependsOn(packageInput)
    doFirst {
        val jdk = javaToolchains.launcherFor(java.toolchain).get().metadata.installationPath.asFile
        commandLine("pwsh.exe", "-NoProfile", "-File", "tools/distribution/Package.ps1",
            "-Version", releaseVersion, "-Jdk", jdk.absolutePath, "-Mode", mode,
            "-BuildDirectory", layout.buildDirectory.get().asFile.absolutePath)
        updatePublicKey.orNull?.let { args("-PublicKey", file(it).absolutePath) }
    }
}
windowsPackage("packageWindowsAppImage", "AppImage")
windowsPackage("packageWindowsExe", "Exe")
