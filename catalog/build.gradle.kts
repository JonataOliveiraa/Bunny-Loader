import java.security.MessageDigest
import java.util.Base64
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.isFile }?.inputStream()?.use(::load)
}
// Só o token do Bunny-Loader-CSharp-Mods: o _token.txt antigo também abre o repo do app
// e não deve ir para um APK.
val secretsDir = File(System.getenv("BL_SECRETS_DIR") ?: "${System.getProperty("user.home")}/.bunnyloader")
val embeddedToken = secretsDir.resolve("tokenmodscsharp.txt").takeIf { it.isFile }?.readText()?.trim()
    ?.takeIf { it.isNotEmpty() }
    ?: localProps.getProperty("bl.catalogToken", "").trim()

fun tokenMask(size: Int): ByteArray {
    val out = ByteArray(size)
    var block = "bunny-loader-catalog".toByteArray()
    var i = 0
    while (i < size) {
        block = MessageDigest.getInstance("SHA-256").digest(block)
        for (b in block) if (i < size) out[i++] = b
    }
    return out
}

// O webhook do canal de avisos do Discord: o mesmo arquivo do discord_updates.py.
val embeddedWebhook = secretsDir.resolve("bunnyloaderdiscordwebhook.txt").takeIf { it.isFile }
    ?.readText()?.removePrefix("\uFEFF")?.trim()?.takeIf { it.isNotEmpty() }
    ?: localProps.getProperty("bl.discordWebhook", "").trim()

fun hide(value: String): String {
    val bytes = value.toByteArray()
    val mask = tokenMask(bytes.size)
    return Base64.getEncoder().encodeToString(ByteArray(bytes.size) { (bytes[it].toInt() xor mask[it].toInt()).toByte() })
}

android {
    namespace = "dev.bunnyloader.catalog"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.bunnyloader.catalog"
        minSdk = 24
        targetSdk = 34
        versionCode = 6
        versionName = "1.3.2"
        buildConfigField("String", "EMBEDDED_TOKEN", "\"${hide(embeddedToken)}\"")
        buildConfigField("String", "EMBEDDED_WEBHOOK", "\"${hide(embeddedWebhook)}\"")
        // O Mono do compilador de C# só existe para arm64, como o Bunny Loader.
        ndk {
            abiFilters.clear()
            abiFilters += "arm64-v8a"
        }
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++20"
            }
        }
    }
    ndkVersion = "30.0.16248370"

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/launcherArt"))
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/compiler"))
    sourceSets["main"].jniLibs.srcDir(layout.buildDirectory.dir("generated/compilerJniLibs"))
}

// O compilador dos mods C# com fontes: o Mono, a base do .NET, o Roslyn, o
// BunnyLoader.Compiler, a API (BunnyLoader.dll, só como referência) e o
// references.txt, exatamente os do app, para o .dll daqui ser o mesmo que o
// Bunny Loader compilaria.
evaluationDependsOn(":app")
val app = project(":app")
val syncCompilerAssets by tasks.registering(Sync::class) {
    dependsOn(app.tasks.named("syncDotnetAssets"))
    from(app.layout.buildDirectory.dir("generated/blAssets/dotnet"))
    into(layout.buildDirectory.dir("generated/compiler/dotnet"))
}
val syncCompilerJniLibs by tasks.registering(Sync::class) {
    dependsOn(app.tasks.named("syncMonoJniLibs"))
    from(app.layout.buildDirectory.dir("generated/monoJniLibs"))
    into(layout.buildDirectory.dir("generated/compilerJniLibs"))
}
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }
    .configureEach { dependsOn(syncCompilerAssets) }
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }
    .configureEach { dependsOn(syncCompilerJniLibs) }

// Os ícones e a fonte da página vêm do launcher: copiados a cada build, um lugar só para editar.
val launcherArt = listOf(
    "ic_bunny_menu", "ic_refresh", "ic_trash", "ic_start", "ic_fechar", "ic_lupa", "ic_folder",
    "ic_config", "ic_tab_pacotes", "ic_download", "ic_fav_on", "ic_seta_dir", "ic_seta_esq", "ic_pegar",
    "spr_loading",
)
val syncLauncherArt by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/main/res/drawable-nodpi")) {
        include(launcherArt.map { "$it.png" })
    }
    // A Andy fica fora do Git; sem ela, a Comic Neue do app (ver app/build.gradle.kts).
    val fonts = rootProject.file("app/src/main/res/font").takeIf { it.resolve("bunny.ttf").isFile }
        ?: rootProject.file("app/src/fontFallback/res/font")
    from(fonts) {
        include("bunny.ttf")
    }
    into(layout.buildDirectory.dir("generated/launcherArt/art"))
}
tasks.named("preBuild") { dependsOn(syncLauncherArt) }

dependencies {
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // As classes Java que a criptografia do .NET procura (ver CompilerRuntime.kt).
    implementation(files(app.layout.buildDirectory.file("generated/monoCrypto/libSystem.Security.Cryptography.Native.Android.jar"))
        .builtBy(app.tasks.named("syncMonoCryptoJar")))
    testImplementation("junit:junit:4.13.2")
}
