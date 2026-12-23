import org.gradle.accessors.dm.LibrariesForLibs
import org.gradle.api.plugins.JavaPlugin
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.compile.JavaCompile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget

val libs = the<LibrariesForLibs>()
val conventions = extensions.create<KotlinConventionsExtension>("kotlinConventions")
val annotationsProjectPath = rootProject.findProject(":annotations")?.takeIf { found -> found != project }?.path

conventions.jvmBytecodeVersion.convention(
    libs.versions.java.library.bytecode.version.map(String::toInt),
)
conventions.internalChasmApi.convention(true)

fun JavaCompile.targetBytecodeVersion(version: Provider<Int>) {
    options.release.set(version)
}

fun KotlinJvmTarget.targetBytecodeVersion(version: Provider<Int>) {
    compilerOptions {
        jvmTarget.set(version.map { target -> JvmTarget.fromTarget(target.toString()) })
        freeCompilerArgs.add(version.map { target -> "-Xjdk-release=$target" })
    }
    compilations.configureEach {
        compileJavaTaskProvider?.configure {
            targetBytecodeVersion(version)
        }
    }
}

plugins.withId("org.jetbrains.kotlin.jvm") {
    extensions.configure<KotlinJvmExtension>("kotlin") {
        jvmToolchain {
            languageVersion.set(JavaLanguageVersion.of(libs.versions.java.compiler.version.get().toInt()))
        }
        compilerOptions {
            jvmTarget.set(conventions.jvmBytecodeVersion.map { target -> JvmTarget.fromTarget(target.toString()) })
            freeCompilerArgs.add(conventions.jvmBytecodeVersion.map { target -> "-Xjdk-release=$target" })
        }
    }
    tasks.withType<JavaCompile>().configureEach {
        targetBytecodeVersion(conventions.jvmBytecodeVersion)
    }
    dependencies.add(JavaPlugin.TEST_IMPLEMENTATION_CONFIGURATION_NAME, libs.kotlin.test)
    if (annotationsProjectPath != null) {
        dependencies.add(JavaPlugin.COMPILE_ONLY_CONFIGURATION_NAME, dependencies.project(annotationsProjectPath))
    }
}

plugins.withId("org.jetbrains.kotlin.multiplatform") {
    extensions.configure<KotlinMultiplatformExtension>("kotlin") {
        jvmToolchain {
            languageVersion.set(JavaLanguageVersion.of(libs.versions.java.compiler.version.get().toInt()))
        }
        targets.withType<KotlinJvmTarget>().configureEach {
            targetBytecodeVersion(conventions.jvmBytecodeVersion)
        }
        sourceSets.named(KotlinSourceSet.COMMON_TEST_SOURCE_SET_NAME) {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
        if (annotationsProjectPath != null) {
            sourceSets.named(KotlinSourceSet.COMMON_MAIN_SOURCE_SET_NAME) {
                dependencies {
                    api(project(annotationsProjectPath))
                }
            }
        }
    }
}

tasks.withType<KotlinCompilationTask<*>>().configureEach {
    compilerOptions {
        extraWarnings.set(true)

        freeCompilerArgs.addAll(
            "-opt-in=kotlin.ExperimentalUnsignedTypes",
            "-Xwarning-level=NOTHING_TO_INLINE:disabled",
            "-Xwarning-level=UNUSED_ANONYMOUS_PARAMETER:disabled",
            "-Xwarning-level=REDUNDANT_VISIBILITY_MODIFIER:disabled",
            "-Xexpect-actual-classes",
            "-Xcollection-literals",
        )
        if (annotationsProjectPath != null) {
            freeCompilerArgs.addAll(
                conventions.internalChasmApi.map { allowed ->
                    if (allowed) listOf("-opt-in=io.github.charlietap.chasm.InternalChasmApi") else emptyList()
                },
            )
        }
    }
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-Xno-call-assertions",
            "-Xno-param-assertions",
            "-Xno-receiver-assertions",
        )
    }
}
