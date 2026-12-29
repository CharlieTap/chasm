import io.github.charlietap.chasm.gradle.ExportedAllocator
import io.github.charlietap.chasm.gradle.InterfaceVisibility
import io.github.charlietap.chasm.gradle.StringEncodingStrategy
import org.gradle.api.attributes.LibraryElements
import org.gradle.api.attributes.Usage

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.chasm)
    alias(libs.plugins.metro)

    alias(libs.plugins.conventions.linting)
}

val wasmResourcesElements = configurations.consumable("wasmResourcesElements") {
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named("chasm-wasm"))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named("resources"))
    }
}

artifacts.add(
    wasmResourcesElements.name,
    layout.projectDirectory.dir("src/commonMain/resources"),
)

chasm {
    modules {
        create("FactorialService") {
            binary = layout.projectDirectory.file("src/commonMain/resources/factorial.wasm")
            packageName = "com.test.chasm"
            interfaceVisibility = InterfaceVisibility.PUBLIC
            generateTypesafeGlobalProperties = true
        }
        create("StringService") {
            binary = layout.projectDirectory.file("src/commonMain/resources/truncate.wasm")
            packageName = "com.test.chasm"
            interfaceVisibility = InterfaceVisibility.PUBLIC
            allocator = ExportedAllocator("malloc", "free")
            exports {
                function("truncate") {
                    stringParam("input")
                    stringReturnType()
                }
                function("truncate_null_terminated") {
                    stringParam("input", StringEncodingStrategy.NULL_TERMINATED)
                    stringReturnType()
                }
                function("truncate_len_prefixed") {
                    stringParam("input", StringEncodingStrategy.LENGTH_PREFIXED)
                    stringReturnType()
                }
                function("truncate_packed") {
                    stringParam("input", StringEncodingStrategy.PACKED_POINTER_AND_LENGTH)
                    stringReturnType()
                }
            }
        }
        create("InteropService") {
            binary = layout.projectDirectory.file("src/commonMain/resources/interop.wasm")
            packageName = "com.test.chasm"
            interfaceVisibility = InterfaceVisibility.PUBLIC
            generateTypesafeGlobalProperties = true
            exports {
                function("pointer_and_length_string") {
                    stringReturnType(StringEncodingStrategy.POINTER_AND_LENGTH)
                }
                function("length_prefixed_string") {
                    stringReturnType(StringEncodingStrategy.LENGTH_PREFIXED)
                }
                function("null_terminated_string") {
                    stringReturnType(StringEncodingStrategy.NULL_TERMINATED)
                }
                function("packed_i64_string") {
                    stringReturnType(StringEncodingStrategy.PACKED_POINTER_AND_LENGTH)
                }
            }
        }
        create("GameService") {
            binary = layout.projectDirectory.file("src/commonMain/resources/game.wasm")
            packageName = "com.test.chasm"
            interfaceVisibility = InterfaceVisibility.PUBLIC
            generateTypesafeGlobalProperties = true
            generateTypesafeMemoryProperties = true
            allocator = ExportedAllocator("malloc", "free")
            ignoredExports = setOf("seed")
            exports {
                function("new_game") {
                    stringParam("playerName", freeAfterCall = true)
                    longParam("seed")
                }
                function("update") {
                    floatParam("seconds")
                }
                function("player_name") {
                    stringReturnType()
                }
            }
            imports {
                function("log") {
                    stringParam("message")
                }
                function("load_level") {
                    intParam("level")
                    intParam("buffer")
                    intParam("capacity")
                    intReturnType()
                }
                function("play_sound") {
                    intParam("sound")
                    floatParam("volume")
                }
                function("draw_sprite") {
                    intParam("sprite")
                    floatParam("x")
                    floatParam("y")
                }
            }
        }
        create("Mixer") {
            binary = layout.projectDirectory.file("src/commonMain/resources/mixer.wasm")
            packageName = "com.test.chasm"
            interfaceVisibility = InterfaceVisibility.PUBLIC
            imports {
                function("write", module = "audio") {
                    intParam("sample")
                }
                function("write", module = "video") {
                    intParam("frame")
                }
            }
        }
    }
}

kotlin {
    jvmToolchain(libs.versions.java.compiler.version.get().toInt())
    jvm()
    js {
        nodejs()
        browser()
    }
    wasmJs {
        browser()
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.binary)
            }
        }

        jvmMain {
            dependencies {
                implementation(libs.kotlinx.coroutines.core)
            }
        }
    }
}
