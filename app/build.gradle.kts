import java.net.URI
import java.security.MessageDigest
import java.util.Properties

val nativeBuild = (project.findProperty("bl.nativeBuild") as String?)?.toBoolean() ?: true

val csharpEnabled = (project.findProperty("bl.csharp") as String?)?.toBoolean() ?: true

val benchBuild = (project.findProperty("bl.bench") as String?)?.toBoolean() ?: false
val playBuild = (project.findProperty("bl.play") as String?)?.toBoolean() ?: false
val baseAssets = layout.buildDirectory.dir(if (playBuild) "generated/blAssetsPlay" else "generated/blAssets")
val movableAssets: Provider<Directory> =
    if (playBuild) layout.dir(provider { rootProject.file("play/src/main/assets") }) else baseAssets

val nativeEmbedDir = layout.buildDirectory.dir("generated/nativeEmbed")

val discordSdk = file("libs/discord_partner_sdk.aar")
val discordAppId = (project.findProperty("bl.discordAppId") as String?)?.trim()?.toLongOrNull() ?: 0L

val hasGameFont = file("src/main/res/font/bunny.ttf").isFile
val fontDir = file(if (hasGameFont) "src/main/res/font" else "src/fontFallback/res/font")

val secretsDir = File(System.getenv("BL_SECRETS_DIR") ?: "${System.getProperty("user.home")}/.bunnyloader")
val releaseKeys: Map<String, String>? = run {
    val props = Properties()
    val file = secretsDir.resolve(if (playBuild) "keystore-play.properties" else "keystore.properties")
    if (playBuild && !file.isFile) throw GradleException(
        "upload key missing: run tools/play/init-upload-key.sh")
    if (file.isFile) file.inputStream().use { props.load(it) }
    val keys = mapOf(
        "storeFile" to "BL_RELEASE_STORE_FILE",
        "storePassword" to "BL_RELEASE_STORE_PASSWORD",
        "keyAlias" to "BL_RELEASE_KEY_ALIAS",
        "keyPassword" to "BL_RELEASE_KEY_PASSWORD",
    ).mapValues { (name, env) -> props.getProperty(name) ?: System.getenv(env) }
    val missing = keys.filterValues { it.isNullOrBlank() }.keys
    when {
        missing.size == keys.size -> null
        missing.isNotEmpty() -> throw GradleException(
            "assinatura de release incompleta: falta ${missing.joinToString()} " +
                "(${file.path} ou BL_RELEASE_*)")
        else -> keys.mapValues { it.value!! }
    }
}

val commitCount: Int = runCatching {
    providers.exec {
        commandLine("git", "rev-list", "--count", "HEAD")
        workingDir = rootDir
    }.standardOutput.asText.get().trim().toInt()
}.getOrDefault(1)

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "dev.bunnyloader"
    compileSdk = 34
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = if (benchBuild) "com.bunnyloader.bench" else "com.bunnyloader.potatolabs"
        minSdk = 24
        targetSdk = if (playBuild) 36 else 34
        versionCode = commitCount
        versionName = "0.5.15"

        if (benchBuild) {
            versionCode = (System.currentTimeMillis() / 60_000).toInt()
        }
        manifestPlaceholders["appLabel"] = if (benchBuild) "Bunny Loader Bench" else "@string/app_name"
        manifestPlaceholders["editorPermission"] =
            if (playBuild) "com.bunnyloader.potatolabs.play.permission.EDITOR"
            else "com.bunnyloader.potatolabs.permission.EDITOR"
        buildConfigField("boolean", "BENCH", benchBuild.toString())
        buildConfigField("long", "DISCORD_APP_ID", "${if (discordSdk.isFile) discordAppId else 0L}L")

        ndk {
            abiFilters.clear()
            abiFilters += "arm64-v8a"
        }
        if (nativeBuild) {
            externalNativeBuild {
                cmake {
                    cppFlags += "-std=c++20"
                    arguments += "-DBL_EMBED_DIR=${nativeEmbedDir.get().asFile.invariantSeparatorsPath}"
                }
            }
        }
    }

    if (nativeBuild) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        prefab = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets["main"].java.srcDir("src/main/kotlin")
    if (!hasGameFont) sourceSets["main"].res.srcDir("src/fontFallback/res")

    if ((project.findProperty("bl.uiOnly") as String?)?.toBoolean() != true) {
        sourceSets["main"].assets.srcDir("../local/game-assets")
    }

    sourceSets["main"].assets.srcDir(baseAssets)
    if (playBuild) assetPacks += ":play"
    if (csharpEnabled) sourceSets["main"].jniLibs.srcDir(layout.buildDirectory.dir("generated/monoJniLibs"))

    packaging {
        jniLibs {
            useLegacyPackaging = true
            excludes += "**/libc++_shared.so"

            if ((project.findProperty("bl.uiOnly") as String?)?.toBoolean() == true) {
                excludes += listOf(
                    "**/libil2cpp.so", "**/libunity.so", "**/libmain.so",
                )
            }
        }
    }

    androidResources {
        noCompress += listOf(
            ".unity3d", ".ress", ".resource", ".obb", ".bundle", ".unityexp",
            ".png",
        )
    }

    signingConfigs {
        if (releaseKeys != null) {
            create("release") {
                storeFile = secretsDir.resolve(releaseKeys.getValue("storeFile"))
                storePassword = releaseKeys.getValue("storePassword")
                keyAlias = releaseKeys.getValue("keyAlias")
                keyPassword = releaseKeys.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }

}

val BUNDLED_SAMPLES = listOf("ExampleMod")

val BENCH_TESTS = mapOf("benchcs" to "perf/bench", "hookcs" to "perf/hookcalls", "compilebench" to "perf/compile")

val buildBenchTests by tasks.registering {
    enabled = benchBuild
    dependsOn("buildBunnyLoaderCs")
    doLast {
        for (test in BENCH_TESTS.values) {
            val csproj = rootProject.file("tests/$test/src").listFiles { f -> f.extension == "csproj" }!!.single()
            project.exec { commandLine("dotnet", "build", csproj.absolutePath, "-c", "Release", "-nologo", "-v", "q") }
        }
    }
}

val syncSampleMods by tasks.registering(Sync::class) {
    from(rootProject.file("samples")) {
        include(BUNDLED_SAMPLES.map { "$it/**" })
        exclude("**/bin/**", "**/obj/**")
    }
    if (benchBuild) {
        dependsOn(buildBenchTests)
        for ((name, test) in BENCH_TESTS) {
            from(rootProject.file("tests/$test")) {
                include("manifest.json", "content/**")
                into(name)
            }
        }
    }
    into(movableAssets.map { it.dir("mods") })
}

val syncSprites by tasks.registering(Sync::class) {
    from(rootProject.file("local/sprites"))
    into(movableAssets.map { it.dir("sprites") })
}
val syncFonte by tasks.registering(Sync::class) {
    from(fontDir)
    into(baseAssets.map { it.dir("fonte") })
}
val syncLegal by tasks.registering(Sync::class) {
    from(rootProject.file("LICENSE.md"), rootProject.file("THIRD_PARTY_NOTICES.md"))
    into(baseAssets.map { it.dir("legal") })
}

val androidJar = file("${android.sdkDirectory}/platforms/android-${android.compileSdk}/android.jar")
val d8Jar = android.sdkDirectory.resolve("build-tools").listFiles().orEmpty()
    .filter { it.resolve("lib/d8.jar").isFile }
    .maxByOrNull { dir -> dir.name.split('.').fold(0L) { acc, part -> acc * 1000 + (part.toIntOrNull() ?: 0) } }
    ?.resolve("lib/d8.jar")
    ?: android.sdkDirectory.resolve("build-tools/${android.buildToolsVersion}/lib/d8.jar")
val javaBin = File(System.getProperty("java.home"), "bin")
val cheatBridgeSources = files(
    fileTree("src/cheatbridge/java"),
    "src/main/java/bunny/TranslationCatalog.java",
    "src/main/java/bunny/MenuLocalization.java",
)

val buildCheatBridgeDex by tasks.registering {
    val out = layout.buildDirectory.dir("intermediates/cheatbridge")
    inputs.files(cheatBridgeSources)
    outputs.dir(out)
    doLast {
        val dir = out.get().asFile
        val classes = dir.resolve("classes")
        delete(dir)
        classes.mkdirs()
        project.exec {
            commandLine(
                listOf(
                    javaBin.resolve("javac").path, "-source", "8", "-target", "8", "-nowarn", "-encoding", "UTF-8",
                    "-classpath", androidJar.path, "-d", classes.path,
                ) + cheatBridgeSources.files.map { it.path },
            )
        }
        project.exec {
            commandLine(
                listOf(
                    javaBin.resolve("java").path, "-cp", d8Jar.path, "com.android.tools.r8.D8",
                    "--release", "--min-api", "24", "--lib", androidJar.path, "--output", dir.path,
                ) + fileTree(classes).files.map { it.path },
            )
        }
        dir.resolve("classes.dex").renameTo(dir.resolve("cheatbridge.dex"))
    }
}

val embedNativeFiles by tasks.registering {
    dependsOn(buildCheatBridgeDex)
    val sources = files(fileTree("src/main/embed"), layout.buildDirectory.file("intermediates/cheatbridge/cheatbridge.dex"))
    inputs.files(sources)
    outputs.dir(nativeEmbedDir)
    doLast {
        val dir = nativeEmbedDir.get().asFile.resolve("embed")
        delete(dir)
        dir.mkdirs()
        for (file in sources.files) {
            val symbol = "bl_" + file.name.replace('-', '_').replace('.', '_')
            val bytes = file.readBytes()
            val text = StringBuilder("#pragma once\n#include <cstddef>\nstatic const unsigned char $symbol[] = {\n")
            for (row in bytes.asList().chunked(12)) {
                text.append("    ").append(row.joinToString(" ") { "0x%02x,".format(it) }).append('\n')
            }
            text.append("};\nstatic const size_t ${symbol}_len = ${bytes.size};\n")
            dir.resolve(file.nameWithoutExtension + ".h").writeText(text.toString())
        }
    }
}

tasks.matching { it.name.startsWith("configureCMake") || it.name.startsWith("buildCMake") }
    .configureEach { dependsOn(embedNativeFiles) }

val monoVersion = "10.0.14"
val monoPackSha256 = "4c33596a1d084cae705933632528834cbcd07526a54ae30d5bf96f556c945204"
val monoPack = rootProject.layout.buildDirectory.file("mono/$monoVersion/pack.nupkg")
val monoNativeLibs = listOf(
    "libmonosgen-2.0.so", "libSystem.Native.so", "libSystem.Globalization.Native.so",
    "libmono-component-marshal-ilgen.so",
    "libSystem.Security.Cryptography.Native.Android.so",
    "libSystem.IO.Compression.Native.so",
)
val monoCryptoJar = layout.buildDirectory.file("generated/monoCrypto/libSystem.Security.Cryptography.Native.Android.jar")
val monoManagedLibs = listOf(
    "System.Runtime", "System.Runtime.Extensions", "System.Runtime.InteropServices", "System.Runtime.Loader",
    "System.Runtime.Intrinsics", "System.Collections", "System.Collections.Concurrent", "System.Linq",
    "System.Console", "System.Memory", "System.Threading", "System.Threading.Thread", "System.Private.Uri",
    "System.Text.Encoding.Extensions", "System.Numerics.Vectors", "System.ObjectModel",
    "System.Text.Json", "System.Text.Encodings.Web", "System.IO.Pipelines",
    "System.ComponentModel.TypeConverter",
)
val monoCompilerLibs = listOf(
    "Microsoft.Win32.Primitives", "System.Collections.Immutable", "System.Collections.NonGeneric",
    "System.Collections.Specialized", "System.ComponentModel", "System.ComponentModel.Primitives",
    "System.Diagnostics.DiagnosticSource", "System.Diagnostics.StackTrace", "System.Diagnostics.TraceSource",
    "System.Diagnostics.Tracing", "System.Formats.Asn1", "System.IO.Compression", "System.IO.Compression.Brotli",
    "System.IO.MemoryMappedFiles", "System.Linq.Expressions", "System.Net.Http", "System.Net.NameResolution",
    "System.Net.NetworkInformation", "System.Net.Primitives", "System.Net.Quic", "System.Net.Security",
    "System.Net.Sockets", "System.Private.Xml", "System.Private.Xml.Linq", "System.Reflection.Emit",
    "System.Reflection.Emit.ILGeneration", "System.Reflection.Emit.Lightweight", "System.Reflection.Metadata",
    "System.Reflection.Primitives", "System.Runtime.Numerics", "System.Runtime.Serialization.Primitives",
    "System.Security.Claims", "System.Security.Cryptography", "System.Text.Encoding.CodePages",
    "System.Text.RegularExpressions", "System.Threading.Channels", "System.Threading.Tasks.Parallel",
    "System.Threading.ThreadPool", "System.Xml.ReaderWriter", "System.Xml.XDocument", "System.Xml.XPath.XDocument",
)
val monoShippedLibs = (monoManagedLibs + monoCompilerLibs).distinct()
val compilerAssemblies = listOf("BunnyLoader.Compiler", "Microsoft.CodeAnalysis", "Microsoft.CodeAnalysis.CSharp")

fun sha256(file: File): String =
    MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

val fetchMonoRuntime by tasks.registering {
    inputs.property("sha256", monoPackSha256)
    outputs.file(monoPack)
    doLast {
        val pack = monoPack.get().asFile
        if (pack.isFile && sha256(pack) == monoPackSha256) return@doLast
        pack.parentFile.mkdirs()
        val id = "microsoft.netcore.app.runtime.mono.android-arm64"
        val url = "https://api.nuget.org/v3-flatcontainer/$id/$monoVersion/$id.$monoVersion.nupkg"
        URI(url).toURL().openStream().use { input -> pack.outputStream().use { input.copyTo(it) } }
        val got = sha256(pack)
        if (got != monoPackSha256) {
            pack.delete()
            throw GradleException("runtime Mono $monoVersion: SHA-256 $got, esperado $monoPackSha256")
        }
    }
}

val syncMonoJniLibs by tasks.registering(Sync::class) {
    dependsOn(fetchMonoRuntime)
    inputs.property("libs", monoNativeLibs)
    from(monoPack.map { zipTree(it) }) {
        include(monoNativeLibs.map { "runtimes/android-arm64/native/$it" })
        eachFile { path = name }
    }
    includeEmptyDirs = false
    into(layout.buildDirectory.dir("generated/monoJniLibs/arm64-v8a"))
}

val syncMonoCryptoJar by tasks.registering(Sync::class) {
    dependsOn(fetchMonoRuntime)
    from(monoPack.map { zipTree(it) }) {
        include("runtimes/android-arm64/native/libSystem.Security.Cryptography.Native.Android.jar")
        eachFile { path = name }
    }
    includeEmptyDirs = false
    into(monoCryptoJar.map { it.asFile.parentFile })
}

val buildBunnyLoaderCs by tasks.registering(Exec::class) {
    val source = rootProject.file("csharp/BunnyLoader")
    val out = layout.buildDirectory.dir("csharp/BunnyLoader")
    inputs.files(fileTree(source) { exclude("bin/**", "obj/**") })
    inputs.files(fileTree(rootProject.file("csharp/ProxyGen")) { exclude("bin/**", "obj/**") })
    inputs.files(fileTree(rootProject.file("csharp/BunnyLoader.Compiler")) { exclude("bin/**", "obj/**") })
    inputs.files(rootProject.file("csharp/Directory.Build.props"))
    inputs.files(rootProject.file("local/refs/DummyDll/Assembly-CSharp.dll"))
    outputs.dir(out)
    commandLine(
        "dotnet", "build", File(source, "BunnyLoader.csproj").absolutePath,
        "-c", "Release", "-nologo", "-v", "q", "-o", out.get().asFile.absolutePath,
    )
}

val writeDotnetReferences by tasks.registering {
    val out = layout.buildDirectory.file("generated/dotnetReferences/references.txt")
    val names = listOf("System.Private.CoreLib.dll") + monoShippedLibs.map { "$it.dll" } + "BunnyLoader.dll"
    inputs.property("names", names)
    outputs.file(out)
    doLast {
        out.get().asFile.apply { parentFile.mkdirs() }.writeText(
            "# Gerado pelo app/build.gradle.kts: as referências dos mods C# com fontes.\n" +
                names.joinToString("\n", postfix = "\n"))
    }
}

val writeAotKey by tasks.registering {
    dependsOn(buildBunnyLoaderCs)
    val api = layout.buildDirectory.file("csharp/BunnyLoader/BunnyLoader.dll")
    val out = layout.buildDirectory.file("generated/dotnetAotKey/aot-key.txt")
    inputs.file(api)
    inputs.property("mono", monoVersion)
    outputs.file(out)
    doLast {
        val key = sha256(api.get().asFile).take(16) + "-" + monoVersion
        out.get().asFile.apply { parentFile.mkdirs() }.writeText(key + "\n")
    }
}

val syncDotnetAssets by tasks.registering(Sync::class) {
    dependsOn(fetchMonoRuntime, buildBunnyLoaderCs, writeDotnetReferences, writeAotKey)
    inputs.property("libs", monoShippedLibs)
    from(monoPack.map { zipTree(it) }) {
        include("runtimes/android-arm64/native/System.Private.CoreLib.dll")
        include(monoShippedLibs.map { "runtimes/android-arm64/lib/net10.0/$it.dll" })
        if (benchBuild) include("runtimes/android-arm64/lib/net10.0/*.dll")
        include("THIRD-PARTY-NOTICES.TXT")
        eachFile { path = name }
    }
    from(layout.buildDirectory.dir("csharp/BunnyLoader")) {
        include("BunnyLoader.dll")
        include(compilerAssemblies.map { "$it.dll" })
    }
    from(writeDotnetReferences)
    from(writeAotKey)
    includeEmptyDirs = false
    into(movableAssets.map { it.dir("dotnet") })
}

tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }
    .configureEach {
        dependsOn(syncSampleMods, syncSprites, syncFonte, syncLegal)
        if (csharpEnabled) dependsOn(syncDotnetAssets)
    }
if (csharpEnabled) {
    tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }
        .configureEach { dependsOn(syncMonoJniLibs) }
}
if (playBuild) {
    project(":play").tasks.configureEach {
        dependsOn(syncSampleMods, syncSprites)
        if (csharpEnabled) dependsOn(syncDotnetAssets)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.02"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // Chunks SteamPipe: LZMA (VZ). Zstd (VSZ) é o decodificador puro
    // vendorizado em app/src/main/java/com/qyntrax/unzstd (aircompressor usa
    // sun.misc.Unsafe de desktop e quebra no Android).
    implementation("org.tukaani:xz:1.9")

    val unityClasses = file("libs/unity-classes.jar")
    if (unityClasses.isFile) implementation(files(unityClasses))

    if (discordSdk.isFile) implementation(files(discordSdk))

    if (csharpEnabled) implementation(files(monoCryptoJar).builtBy(syncMonoCryptoJar))

    if (nativeBuild) {
        implementation("com.bytedance.android:shadowhook:1.0.10")
    }

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
