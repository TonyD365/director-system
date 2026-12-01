// Build script for one Minecraft version. Stonecutter applies it to each version in
// settings.gradle.kts, with that version's versions/<version>/gradle.properties.
plugins {
    // fabric-loom-remap on 1.20.1 and 1.21.1 (obfuscated, Mojang mappings), fabric-loom on 26.x
    id("dev.kikugie.loom-back-compat")
}

val mc = sc.current.version
fun prop(name: String) = property(name).toString()
val javaVersion = prop("java_version").toInt()

version = "${prop("mod_version")}+mc$mc"
group = prop("maven_group")

base {
    archivesName = prop("archives_base_name")
}

repositories {
    mavenCentral()
    maven("https://api.modrinth.com/maven") {
        name = "Modrinth"
        content { includeGroup("maven.modrinth") }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$mc")
    // Mojang mappings on the obfuscated versions; 26.x ships with Mojang's names
    loomx.applyMojangMappings()
    // loom-back-compat turns mod* into the plain configurations on 26.x
    modImplementation("net.fabricmc:fabric-loader:${prop("loader_version")}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${prop("fabric_version")}")
    // -PvenueJar=<remapped venuesound jar>: run with VenueSound (and Simple Voice Chat), to check that speakers are heard
    if (findProperty("venueJar") != null) {
        modLocalRuntime(files(findProperty("venueJar")!!))
        modLocalRuntime("maven.modrinth:simple-voice-chat:fabric-1.20.1-2.6.27")
    }
    // -Psodium=true: run the test client with Sodium and Iris, to check the pictures with them
    if (findProperty("sodium") == "true") {
        modLocalRuntime("maven.modrinth:sodium:mc1.20.1-0.5.13-fabric")
        modLocalRuntime("maven.modrinth:iris:1.7.6+1.20.1")
        "localRuntime"("org.antlr:antlr4-runtime:4.13.1")
        "localRuntime"("io.github.douira:glsl-transformer:2.0.1")
        "localRuntime"("org.anarres:jcpp:1.4.14")
    }

}

tasks.processResources {
    val props = mapOf(
        "version" to project.version.toString(),
        "minecraft" to prop("dep_minecraft"),
        "fabricloader" to prop("dep_fabricloader"),
        "java" to ">=$javaVersion",
    )
    inputs.properties(props)
    filesMatching("fabric.mod.json") {
        expand(props)
    }
}

java {
    withSourcesJar()
    sourceCompatibility = JavaVersion.toVersion(javaVersion)
    targetCompatibility = JavaVersion.toVersion(javaVersion)
    // Each version compiles and runs on the Java it targets: 17 (1.20.1), 21 (1.21.1), 25 (26.x)
    toolchain {
        languageVersion = JavaLanguageVersion.of(javaVersion)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = javaVersion
}

tasks.jar {
    val name = base.archivesName.get()
    inputs.property("archivesName", name)
    from(rootProject.file("LICENSE")) {
        rename { "${it}_$name" }
    }
}

loom {
    runs {
        named("client") {
            // run/<version>
            runDir = rootProject.file("run/$mc").relativeTo(projectDir).path
            vmArg("-Ddirectorsystem.selftest=" + (findProperty("selftest") ?: "false"))
            vmArg("-Ddirectorsystem.httpfps=" + (findProperty("httpfps") ?: "false"))
            vmArg("-Ddirectorsystem.profile=" + (findProperty("profile") ?: "false"))
            vmArg("-Ddirectorsystem.jpeg=" + (findProperty("jpeg") ?: "stb"))
            vmArg("-Ddirectorsystem.bench=" + (findProperty("bench") ?: "false"))
            vmArg("-Ddirectorsystem.httpPort=" + (findProperty("httpPort") ?: "8765"))
            vmArg("-Ddirectorsystem.http=" + (findProperty("selftest") ?: findProperty("httpfps") ?: "false"))
            programArgs("--username", "SelfTest", "--width", "1280", "--height", "720")
        }
        named("server") {
            runDir = rootProject.file("run/$mc-server").relativeTo(projectDir).path
        }
    }
}

// Sodium refuses the dev run's LWJGL snapshot; the Sodium test run uses the game's own 3.3.1
if (findProperty("sodium") == "true") {
    configurations.configureEach {
        resolutionStrategy.eachDependency { if (requested.group == "org.lwjgl") useVersion("3.3.1") }
    }
}
