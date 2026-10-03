plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.irm.irm"
    compileSdk = libs.versions.compileSdk.get().toInt()
    // 显式锁 build-tools：否则 AGP 会按自己的默认值去拉，版本不受控。
    buildToolsVersion = libs.versions.buildTools.get()

    defaultConfig {
        applicationId = "com.irm.irm"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isMinifyEnabled = false
        }
        release {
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

    // Room 的已导出 schema 作为 Android migration test 的 fixture 输入。
    sourceSets {
        getByName("androidTest").assets.srcDir("$projectDir/schemas")

        // IRM-005 尖刺：直接把 IRM-004 的固定语料挂成 debug assets，
        // 避免把 epub 二进制再复制一份进仓库造成双份真源。仅 debug，不进 release。
        getByName("debug").assets.srcDir("$rootDir/test-fixtures/epub")
        getByName("debug").assets.srcDir("$rootDir/spikes/readium-word-interaction/corpus/synthetic")
        getByName("debug").assets.srcDir("$rootDir/test-fixtures/reader-word-interaction")
    }

    compileOptions {
        // Readium 3.0.0 的 AAR 元数据强制要求开启，否则 checkDebugAarMetadata 直接失败。
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())
    }

    kotlinOptions {
        jvmTarget = libs.versions.jvmTarget.get()
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
            )
        }
    }

    lint {
        lintConfig = file("../lint.xml")
        // CI 门禁：warnings 不阻断，errors 阻断。
        abortOnError = true
        warningsAsErrors = false
        checkDependencies = false
    }

    // IRM-001/003 真机门禁环境适配：
    // MIUI（小米平板5 / Android 13）下 Compose 插桩测试会卡在 waitForIdle——
    // 系统动画/窗口过渡不结束，ComposeIdlingResource 永远判定 busy。
    // AGP 的 animationsDisabled 会在测试期间把三项动画缩放置 0，从根上消除等待。
    testOptions {
        animationsDisabled = true
    }
}

kotlin {
    jvmToolchain(libs.versions.jvmTarget.get().toInt())
}

dependencies {
    implementation(project(":core:domain"))
    // IRM-009：章节抽取内核（XhtmlChapterExtractor / ChapterAnchor，纯 Kotlin）。
    // app 侧的适配器在 data/chapter，负责从 Readium 取字节后调用内核。
    implementation(project(":core:text-processing"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons.extended)

    // IRM-003：Room 仅位于 app 的 data/local 边界，domain 保持纯 JVM。
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // IRM-005：Readium。版本在 gradle/libs.versions.toml 锁定（升级另派单，见风险登记
    // "Readium 版本升级破坏接口"）。只引入 shared/streamer/navigator 三个必要构件。
    implementation(libs.readium.shared)
    implementation(libs.readium.streamer)
    implementation(libs.readium.navigator)
    // navigator 通过 androidx.webkit.WebViewAssetLoader 在虚拟 https://readium/ 源上提供
    // 资源，不监听真实端口，因此无需声明 INTERNET 权限（保住规格的隐私红线）。
    implementation(libs.androidx.webkit)
    // navigator 以 Fragment 形式提供，Compose 侧需显式依赖 fragment-ktx 而不能只靠传递。
    implementation(libs.androidx.fragment.ktx)
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
}

// 将每次编译出的 Room schema 纳入版本控制；后续 migration 测试以此为基线。
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
}
