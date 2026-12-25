plugins {
    java
    id("net.fabricmc.fabric-loom-remap") version "1.18.4"
    id("ploceus") version "1.18.5"
}

fun prop(name: String) = providers.gradleProperty(name).get()

group = "dev.gooseify"
version = prop("mod_version")
base { archivesName = "gooseify" }

java {
    toolchain { languageVersion = JavaLanguageVersion.of(25) }
}

repositories {
    mavenCentral()
    exclusiveContent {
        forRepository { maven("https://api.modrinth.com/maven") }
        filter { includeGroup("maven.modrinth") }
    }
    exclusiveContent {
        forRepository { maven("https://maven.taumc.org/releases") }
        filter { includeGroup("org.embeddedt.celeritas") }
    }
}

configurations.configureEach {
    // Pylon carries LWJGL 3 behind the LWJGL 2 API, with natives for Apple silicon.
    exclude(group = "org.lwjgl.lwjgl")
}

ploceus { setIntermediaryGeneration(2) }

// Development tools: the script-driven test harness. Not part of the released jar.
val dev = sourceSets.create("dev") {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += sourceSets.main.get().output + sourceSets.main.get().runtimeClasspath
}

// For modTestImplementation.
loom.createRemapConfigurations(sourceSets.test.get())

dependencies {
    minecraft("com.mojang:minecraft:${prop("minecraft_version")}")
    mappings(ploceus.featherMappings(prop("feather_build")))
    modImplementation("net.fabricmc:fabric-loader:${prop("loader_version")}")
    ploceus.dependOsl(prop("osl_version"))

    modImplementation("maven.modrinth:pylon:${prop("pylon_version")}")
    // Video settings are Argentum's, on a screen of ours (ui/VideoSettings). The game also starts without it.
    modImplementation("maven.modrinth:argentum:${prop("argentum_version")}")
    // Loom doesn't unpack the libraries inside Argentum's jar, so they're named here. Sarcio carries a whole
    // Netty the same way; it's tested in a real install by the launcher instead.
    implementation("org.embeddedt.celeritas:celeritas-common:${prop("celeritas_version")}")
    runtimeOnly("org.joml:joml:1.10.8")
    // Shader packs are Cera's, on a page of ours (ui/Shaders). Without it, that page isn't there.
    val cera = "maven.modrinth:cera:${prop("cera_version")}"
    modCompileOnly(cera)
    "modTestImplementation"(cera)
    val inCera = zipTree(configurations.detachedConfiguration(create(cera)).elements.map { it.single() }).matching { include("META-INF/jars/*.jar") }
    compileOnly(inCera)
    testImplementation(inCera)

    // The stats engine: packed into the released jar as it is.
    implementation(project(":core"))

    testImplementation(platform("org.junit:junit-bom:5.13.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    // Only reads back what our own video writer has written. It's in no release.
    testImplementation("org.jcodec:jcodec:0.2.5")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

loom {
    mods {
        create("gooseify") { sourceSet(sourceSets.main.get()) }
        create("gooseify-dev") { sourceSet(dev) }
    }
    runs.named("client") {
        setSource(dev)
        if (System.getProperty("os.name").startsWith("Mac")) jvmArguments.add("-XstartOnFirstThread")
        jvmArguments.addAll(
            "-Xmx3G", "-XX:+UseZGC", "-XX:+UseCompactObjectHeaders",
            "--enable-native-access=ALL-UNNAMED", "--sun-misc-unsafe-memory-access=allow",
            "-Djava.awt.headless=true",
        )
        // -Pgooseify.script=… reaches the game as -Dgooseify.script=…
        systemProperties.putAll(providers.gradlePropertiesPrefixedBy("gooseify."))
        programArgs("--width", "1280", "--height", "720")
    }
}

// The harness as a mod of its own, to run scripts in the game as the launcher installs it: ./gradlew remapDevJar
val devJar = tasks.register<Jar>("devJar") {
    from(dev.output)
    archiveClassifier = "harness-dev"
    destinationDirectory = layout.buildDirectory.dir("devlibs")
}
tasks.register<net.fabricmc.loom.task.RemapJarTask>("remapDevJar") {
    inputFile = devJar.flatMap { it.archiveFile }
    archiveClassifier = "harness"
    destinationDirectory = layout.buildDirectory.dir("harness")
    classpath.from(dev.compileClasspath)
    addNestedDependencies = false
}

evaluationDependsOn(":core")
val core = project(":core").extensions.getByType<SourceSetContainer>()["main"].output
tasks.jar {
    from(core)
    // Every copy of the fonts has to come with their licences.
    from(files("../LICENSE", "../assets/fonts/Inter-LICENSE.txt", "../assets/fonts/lucide-LICENSE.txt")) { into("META-INF/licenses") }
}

tasks.withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }
tasks.test {
    useJUnitPlatform()
    testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL  // so GitHub's log says what was wrong
    // VideoSettingsTest compares the versions in them.
    inputs.files("gradle.properties", "../channel/client.json")
}
tasks.processResources {
    val v = project.version
    val discord = prop("discord_app_id")
    inputs.property("version", v)
    inputs.property("discord", discord)
    filesMatching("fabric.mod.json") { expand("version" to v, "discord" to discord) }
}
