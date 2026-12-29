import io.github.charlietap.chasm.gradle.InterfaceVisibility
import io.github.charlietap.chasm.gradle.StringEncodingStrategy

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.chasm)
    alias(libs.plugins.metro)

    alias(libs.plugins.conventions.linting)
}

kotlin {
    jvmToolchain(libs.versions.java.compiler.version.get().toInt())
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)
}

chasm {
    modules {
        create("TestService") {
            binary = layout.projectDirectory.file("src/main/resources/test.wasm")
            packageName = "com.test.chasm"
            interfaceVisibility = InterfaceVisibility.PUBLIC
            generateTypesafeGlobalProperties = true
            generateTypesafeMemoryProperties = true
            exports {
                function("pal_string_function") {
                    stringReturnType(StringEncodingStrategy.POINTER_AND_LENGTH)
                }
                function("length_prefixed_string_function") {
                    stringReturnType(StringEncodingStrategy.LENGTH_PREFIXED)
                }
                function("null_terminated_string_function") {
                    stringReturnType(StringEncodingStrategy.NULL_TERMINATED)
                }
                function("packed_i64_string_function") {
                    stringReturnType(StringEncodingStrategy.PACKED_POINTER_AND_LENGTH)
                }
            }
        }
    }
}
