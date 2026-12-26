plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.handsfree"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.handsfree"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":designsystem"))
    implementation(project(":core:engine"))
    implementation(project(":core:parse"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.sqlcipher.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

fun registerAdbAccessibilityTask(name: String, action: String, descriptionText: String) {
    tasks.register<Exec>(name) {
        group = "handsfree-dev"
        description = descriptionText
        workingDir = rootProject.projectDir
        commandLine("bash", "scripts/adb-accessibility.sh", action)
    }
}

registerAdbAccessibilityTask(
    name = "enableDevAccessibility",
    action = "enable",
    descriptionText = "Enable Handsfree automation accessibility service on connected device via ADB (debug builds only).",
)
registerAdbAccessibilityTask(
    name = "disableDevAccessibility",
    action = "disable",
    descriptionText = "Disable Handsfree automation accessibility service on connected device via ADB.",
)
registerAdbAccessibilityTask(
    name = "toggleDevAccessibility",
    action = "toggle",
    descriptionText = "Toggle Handsfree automation accessibility service on connected device via ADB (debug builds only).",
)
registerAdbAccessibilityTask(
    name = "devAccessibilityStatus",
    action = "status",
    descriptionText = "Print current Handsfree accessibility service status via ADB.",
)

tasks.register("installDevAndEnableAccessibility") {
    group = "handsfree-dev"
    description = "Install the debug APK via ADB and enable Handsfree automation accessibility service."
    dependsOn("installDebug")
    finalizedBy("enableDevAccessibility")
}
