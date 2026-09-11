plugins {
    alias(libs.plugins.kotlin.jvm)
}

/**
 * 固定测试语料模块（IRM-004）。
 *
 * 只放 fixture 数据与完整性校验，不放业务代码。
 * 目的：让 EPUB 与 NLP 的成功标准有固定对象，而不是靠随手找书验证。
 */
dependencies {
    testImplementation(libs.junit)
    // 解析 MANIFEST.json 与 NLP golden（纯 JVM，无 Android 依赖）
    testImplementation(libs.kotlinx.serialization.json)
}

kotlin {
    jvmToolchain(libs.versions.jvmTarget.get().toInt())
}

/** 把仓库根下的 test-fixtures/ 数据目录暴露给测试，避免硬编码相对路径。 */
tasks.withType<Test>().configureEach {
    systemProperty("irm.fixtures.root", rootProject.file("test-fixtures").absolutePath)
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
