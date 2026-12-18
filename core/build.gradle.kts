// Módulo :core do novo Pro Manager — Kotlin puro, sem Android.
//
// Dependências externas: NENHUMA em produção. Só JUnit 4 nos testes.
//
// Contrato com o coordenador (dono do version catalog em
// gradle/libs.versions.toml, fora do escopo desta frente): o catalog
// precisa expor exatamente estes aliases:
//   - libs.plugins.kotlin.jvm  -> org.jetbrains.kotlin.jvm
//   - libs.junit               -> junit:junit:4.13.2 (JUnit 4)
// Sem esses aliases o módulo não configura; é a única pendência externa.

plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation(libs.junit)
}

tasks.test {
    // JUnit 4 (não JUnit Platform/Jupiter).
    useJUnit()
    // Testes de integração simulam o mundo completo (170 clubes,
    // ~5 mil jogadores) e fazem round-trip de save de dezenas de MB
    // na mesma JVM dos demais testes; heap padrão (512 MB) estourou
    // no CI mesmo após remover as cópias do encode/decode.
    maxHeapSize = "1g"
}
