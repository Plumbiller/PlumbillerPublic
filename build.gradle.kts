import net.fabricmc.loom.api.LoomGradleExtensionAPI
import org.gradle.api.tasks.Exec

plugins {
    java
    alias(libs.plugins.fabric.loom.remap) apply false
    alias(libs.plugins.fabric.loom) apply false
}

data class TargetConfig(
    val mc: String,
    val meteor: String,
    val compatDirs: List<String>,
    val javaVersion: Int,
    val remap: Boolean,
    val mcCompat: String,
    val fabricLoader: String
)

fun toMinecraftCompat(version: String): String {
    val stable26Plus = Regex("""^(\d{2})\.([1-9]\d*)(?:\.(\d+))?$""")
    stable26Plus.matchEntire(version)?.let {
        val (year, drop, _) = it.destructured
        return "~$year.$drop"
    }
    return version
}

val defaultLoader = libs.versions.fabric.loader.get()

val targets = linkedMapOf(
    "1.21.11" to TargetConfig("1.21.11", "1.21.11-SNAPSHOT", listOf("v1_21_11"), 21, true, "1.21.11", "0.18.2"),
    "26.1.2" to TargetConfig("26.1.2", "26.1.2-SNAPSHOT", listOf("v26_base", "v26_2_pre3", "v26_1_2"), 25, false, toMinecraftCompat("26.1.2"), defaultLoader),
    "26.2" to TargetConfig("26.2", "26.2-SNAPSHOT", listOf("v26_base", "v26_2_pre3", "v26_hud", "v26_2"), 25, false, toMinecraftCompat("26.2"), defaultLoader),
    "26.3" to TargetConfig("26.3", "26.3-SNAPSHOT", listOf("v26_base", "v26_hud", "v26_3"), 25, false, toMinecraftCompat("26.3"), defaultLoader)
)

val mcVer = providers.gradleProperty("mcVer").orNull ?: libs.versions.minecraft.get()
val targetConfig = targets[mcVer] ?: TargetConfig(
    mc = mcVer,
    meteor = "$mcVer-SNAPSHOT",
    compatDirs = if (mcVer.startsWith("1.21.")) listOf("v1_21_11") else listOf("v26_base", "v26_hud", "v26_3"),
    javaVersion = if (mcVer.startsWith("1.21.")) 21 else 25,
    remap = mcVer.startsWith("1.21."),
    mcCompat = toMinecraftCompat(mcVer),
    fabricLoader = if (mcVer.startsWith("1.21.")) "0.18.2" else defaultLoader
)
val meteorVer = providers.gradleProperty("meteorVer").orNull ?: targetConfig.meteor

apply(plugin = if (targetConfig.remap) "net.fabricmc.fabric-loom-remap" else "net.fabricmc.fabric-loom")

val archivesBaseName = providers.gradleProperty("archives_base_name").get()
val rawModVersion = providers.gradleProperty("mod_version").getOrElse("1.0.0")
val mavenGroup = providers.gradleProperty("maven_group").get()

base {
    archivesName = archivesBaseName
    version = rawModVersion.replace("{mc_version}", mcVer)
    group = mavenGroup
}

providers.gradleProperty("targetBuildDir").orNull?.let {
    layout.buildDirectory.set(file(it))
}

repositories {
    maven {
        name = "meteor-maven"
        url = uri("https://maven.meteordev.org/releases")
    }
    maven {
        name = "meteor-maven-snapshots"
        url = uri("https://maven.meteordev.org/snapshots")
    }
    mavenCentral()
}

sourceSets {
    main {
        if ("v26_3" !in targetConfig.compatDirs) java.srcDir("src/compat/tinyfd/java")
        targetConfig.compatDirs.forEach { dir ->
            java.srcDir("src/compat/$dir/java")
            resources.srcDir("src/compat/$dir/resources")
        }
    }
}

dependencies {
    add("minecraft", "com.mojang:minecraft:$mcVer")
    if (targetConfig.remap) {
        val loomExt = project.extensions.getByType(LoomGradleExtensionAPI::class.java)
        add("mappings", loomExt.officialMojangMappings())
        add("modImplementation", "net.fabricmc:fabric-loader:${targetConfig.fabricLoader}")
        add("modCompileOnly", "meteordevelopment:meteor-client:$meteorVer")
    } else {
        add("implementation", "net.fabricmc:fabric-loader:${targetConfig.fabricLoader}")
        add("compileOnly", "meteordevelopment:meteor-client:$meteorVer")
        add("compileOnly", "net.fabricmc.fabric-api:fabric-resource-loader-v1:3.0.4+ba0d6c0d5d")
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(targetConfig.javaVersion))
    }
    sourceCompatibility = JavaVersion.toVersion(targetConfig.javaVersion)
    targetCompatibility = JavaVersion.toVersion(targetConfig.javaVersion)
}

tasks {
    processResources {
        doFirst { delete(destinationDir) }
        val propertyMap = mapOf(
            "version" to project.version,
            "mc_version" to mcVer,
            "mc_compat" to targetConfig.mcCompat,
            "jdk_version" to targetConfig.javaVersion.toString()
        )

        inputs.properties(propertyMap)
        filteringCharset = "UTF-8"

        filesMatching("fabric.mod.json") {
            expand(propertyMap)
        }
    }

    jar {
        inputs.property("archivesName", archivesBaseName)

        from("LICENSE") {
            rename { "${it}_$archivesBaseName" }
        }
    }

    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(targetConfig.javaVersion)
        options.compilerArgs.add("-Xlint:deprecation")
        options.compilerArgs.add("-Xlint:unchecked")
    }
}

val capeArtCheck = tasks.register<JavaExec>("capeArtCheck") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.Plumbiller.publicaddon.ui.CapeArtCheck")
    enableAssertions = true
}

tasks.test {
    onlyIf { sourceSets.test.get().allJava.matching { exclude("**/CapeArtCheck.java") }.files.isNotEmpty() }
    dependsOn(capeArtCheck)
}

val buildTaskProviders = ArrayList<TaskProvider<Exec>>()

targets.forEach { (mc, cfg) ->
    val t = tasks.register<Exec>("build_v$mc") {
        group = "build versions"
        description = "Builds release for Minecraft $mc"

        val versionBuildDir = "build/versions/$mc"
        val computedVersion = rawModVersion.replace("{mc_version}", mc)
        val isWin = System.getProperty("os.name").lowercase().contains("win")
        val gradleCmd = rootProject.file(if (isWin) "gradlew.bat" else "gradlew").absolutePath

        executable = gradleCmd
        val execArgs = mutableListOf(
            "build",
            "-PmcVer=$mc",
            "-PmeteorVer=${cfg.meteor}",
            "-Pmod_version=$computedVersion",
            "-PtargetBuildDir=$versionBuildDir"
        )
        System.getProperty("java.home")?.takeIf { it.isNotBlank() }?.let {
            execArgs.add("-Dorg.gradle.java.home=$it")
        }
        args(execArgs)

        doFirst {
            println("Building $computedVersion for MC $mc...")
        }
    }
    buildTaskProviders.add(t)
}

for (i in 1 until buildTaskProviders.size) {
    buildTaskProviders[i].configure {
        mustRunAfter(buildTaskProviders[i - 1])
    }
}

tasks.register("buildAll") {
    group = "build"
    description = "Builds the mod for all targeted Minecraft versions sequentially"

    dependsOn(buildTaskProviders)

    doLast {
        println("All builds completed. Check 'build/versions/' for artifacts.")
    }
}
