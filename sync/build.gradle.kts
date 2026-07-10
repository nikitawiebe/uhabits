plugins {
    alias(libs.plugins.agp.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ktlint.plugin)
}

kotlin {
    jvmToolchain(17)
}

android {
    namespace = "dev.nikitaw.loop.sync"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        minSdk = 28
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        targetCompatibility = JavaVersion.VERSION_17
        sourceCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":uhabits-core"))
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.work.runtime)

    testImplementation(libs.junit.junit)
    testImplementation(libs.robolectric)
}

tasks.withType<Test>().configureEach {
    val robolectricHome = layout.buildDirectory.dir("robolectric-home")
    doFirst { robolectricHome.get().asFile.mkdirs() }
    systemProperty("user.home", robolectricHome.get().asFile.absolutePath)
}
