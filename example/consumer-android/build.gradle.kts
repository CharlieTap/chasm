import io.github.charlietap.chasm.gradle.InterfaceVisibility
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.chasm)
    alias(libs.plugins.metro)

    alias(libs.plugins.conventions.linting)
}

chasm {
    modules {
        create("FibonacciService") {
            binary = layout.projectDirectory.file("src/main/assets/fibonacci.wasm")
            packageName = "com.test.chasm"
            interfaceVisibility = InterfaceVisibility.PUBLIC
        }
    }
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
}

android {
    compileSdk = libs.versions.compile.sdk.get().toInt()
    namespace = "com.tap.chasm.consumer.fibonacci"

    defaultConfig {
        minSdk = libs.versions.min.sdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(libs.versions.android.library.bytecode.version.get())
        targetCompatibility = JavaVersion.toVersion(libs.versions.android.library.bytecode.version.get())
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(libs.versions.android.library.bytecode.version.get()))
    }
}
