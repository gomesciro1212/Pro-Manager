import java.util.zip.GZIPOutputStream

// Módulo :app do novo Pro Manager — scaffold Android/Compose horizontal.
//
// STAGING (subfrente 3, 17 dez 2026): escrito localmente, NÃO enviado ao
// repo nesta rodada. Ao integrar, este arquivo vai para app/build.gradle.kts
// na branch fundacao/pro-manager depois que a subfrente 1 fechar o catalog.
//
// Contrato com o dono do version catalog (gradle/libs.versions.toml): este
// módulo só consome aliases, nenhuma versão literal aqui. O catalog precisa
// expor exatamente:
//   plugins:
//     libs.plugins.android.application  -> com.android.application
//     libs.plugins.kotlin.android       -> org.jetbrains.kotlin.android
//     libs.plugins.kotlin.compose       -> org.jetbrains.kotlin.plugin.compose
//   libraries:
//     libs.androidx.activity.compose    -> androidx.activity:activity-compose
//     libs.androidx.compose.bom         -> androidx.compose:compose-bom
//     libs.androidx.compose.ui          -> androidx.compose.ui:ui
//     libs.androidx.compose.foundation  -> androidx.compose.foundation:foundation
//     libs.androidx.compose.material3   -> androidx.compose.material3:material3
//     libs.androidx.compose.material.icons.extended
//                                       -> androidx.compose.material:material-icons-extended
//                                          (versão via BOM; onda 0, 18 dez 2026)
// Matriz sugerida e verificável em fonte pública em 17 dez 2026 (a decisão
// final é da subfrente 1; se ela escolher AGP 9.x com Kotlin embutido, o
// alias kotlin.android sai deste plugins{} e o resto não muda):
//   AGP 8.8.0 + Kotlin 2.0.21 + Compose BOM 2025.02.00 +
//   activity-compose 1.10.1, JDK 17, compileSdk 35.
// Sem KSP: nenhum processador de anotação neste scaffold (sem Hilt/Room).

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.kaiser.promanager"
    // compileSdk 35 = Android 15; o aparelho-alvo é o Redmi 12/Android 13
    // (API 33), que é também o minSdk: app pessoal, sem loja nesta entrega,
    // e API 33 libera themed icon monocromático e insets de sistema sem
    // camada de compatibilidade.
    compileSdk = 35

    defaultConfig {
        // Pacote novo, diferente do Pro Manager 27 atual: instala lado a
        // lado. Uma vez instalado o primeiro APK, não trocar mais.
        applicationId = "com.kaiser.promanager"
        minSdk = 33
        targetSdk = 35
        // Primeira entrega completa (18 dez 2026): versão definitiva.
        // versionCode só sobe a partir daqui, nunca reutilizar.
        versionCode = 1
        versionName = "1.0.0"
    }

    // Assinatura de release: keystore única via secrets do CI, nunca no
    // repo. O workflow de release decodifica KEYSTORE_BASE64 para
    // KEYSTORE_PATH e expõe KEYSTORE_PASSWORD/KEY_ALIAS/KEY_PASSWORD no
    // ambiente. Sem essas variáveis (CI comum, build local, debug), nenhum
    // signingConfig é criado e nada quebra: assembleRelease sai sem
    // assinatura e o workflow de release recusa rodar sem os 4 secrets.
    val keystorePath = System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
    val keystorePassword = System.getenv("KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
    val keyAliasEnv = System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() }
    val keyPasswordEnv = System.getenv("KEY_PASSWORD")?.takeIf { it.isNotBlank() }
    val hasReleaseSigning = keystorePath != null && keystorePassword != null &&
        keyAliasEnv != null && keyPasswordEnv != null &&
        file(keystorePath).isFile

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = keystorePassword
                keyAlias = keyAliasEnv
                keyPassword = keyPasswordEnv
                storeType = "PKCS12"
            }
        }
    }

    buildTypes {
        release {
            // R8 + shrink desde o primeiro release (skill build/QA).
            // signingConfig só existe com os secrets do CI (acima); sem
            // eles fica null e o release sai não assinado, sem quebrar
            // debug nem o CI atual.
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    // Sem core-ktx/lifecycle-viewmodel/coroutines de propósito: o scaffold
    // usa APIs de framework (insets, arquivos) e estado Compose simples.
    // Dependência nova só com necessidade provada (skill UI premium).
}

// Pacote de dados: fonte única em dados/pacote-v1.json na raiz do repo;
// comprimido para assets no build como pacote-v1.json.gz (sem duplicar
// 6 MB no repositório e sem carregar o JSON cru no APK; o PackageLoader
// descomprime em fluxo na abertura).
val copyDataPackage by tasks.registering {
    val source = rootProject.file("dados/pacote-v1.json")
    val target = layout.buildDirectory.file(
        "generated/assets/dados/pacote-v1.json.gz",
    )
    inputs.file(source)
    outputs.file(target)
    doLast {
        val outFile = target.get().asFile
        outFile.parentFile.mkdirs()
        source.inputStream().buffered().use { input ->
            GZIPOutputStream(
                outFile.outputStream().buffered(),
            ).use { gzip -> input.copyTo(gzip) }
        }
    }
}
android.sourceSets.getByName("main").assets.srcDir(
    layout.buildDirectory.dir("generated/assets"),
)
tasks.named("preBuild") { dependsOn(copyDataPackage) }
