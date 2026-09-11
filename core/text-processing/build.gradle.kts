plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

// 纯 Kotlin JVM 模块：与 domain 同受纯度约束，禁止引用 Android/Compose/Room/Readium（ADR-0002）。
dependencies {
    // 注意：本工程未启用 TYPESAFE_PROJECT_ACCESSORS，不能用 projects.core.domain
    api(project(":core:domain"))

    testImplementation(libs.junit)
}

kotlin {
    jvmToolchain(libs.versions.jvmTarget.get().toInt())
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
