package io.github.charlietap.corpus.plugin.task

import io.github.charlietap.corpus.lib.DexInputKind
import io.github.charlietap.corpus.lib.fixed.FixedDexCompileResult
import io.github.charlietap.corpus.lib.fixed.FixedDexManifest
import io.github.charlietap.corpus.lib.fixed.FixedDexManifestEntry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject

@DisableCachingByDefault(because = "Compiles every selected fixture with the project's own DEX compiler")
abstract class BuildFixedDexJarsTask
    @Inject
    constructor(
        private val execOperations: ExecOperations,
    ) : DefaultTask() {

        @get:InputDirectory
        @get:PathSensitive(PathSensitivity.RELATIVE)
        abstract val corpusResources: DirectoryProperty

        @get:Input
        abstract val dexInput: Property<DexInputKind>

        @get:Classpath
        abstract val compilerClasspath: ConfigurableFileCollection

        @get:Input
        @get:Optional
        abstract val compilerMainClass: Property<String>

        @get:OutputDirectory
        abstract val outputDirectory: DirectoryProperty

        @TaskAction
        fun build() {

            val output = outputDirectory.get().asFile
            output.deleteRecursively()
            output.mkdirs()

            if (dexInput.get() != DexInputKind.FIXED) {
                return
            }

            val resources = corpusResources.get().asFile.resolve(CORPUS_ROOT)
            temporaryDir.listFiles().orEmpty().forEach(File::delete)
            val fixtures = Json.parseToJsonElement(resources.resolve(FIXTURES_INDEX).readText()).jsonArray.mapIndexed { index, element ->
                val fixture = element.jsonObject
                StagedFixture(
                    name = fixture.getValue("name").jsonPrimitive.content,
                    version = fixture.getValue("version").jsonPrimitive.content,
                    path = fixture.getValue("path").jsonPrimitive.content,
                    jar = temporaryDir.resolve("$index.jar"),
                )
            }

            val compiled = compile(resources, fixtures)

            val fixedRoot = output.resolve(FIXED_ROOT)
            fixedRoot.mkdirs()
            val jars = fixtures.mapNotNull { fixture -> publish(fixture, compiled[fixture.jar.path], fixedRoot) }
            fixedRoot.resolve(MANIFEST).writeText(Json { prettyPrint = true }.encodeToString(FixedDexManifest.serializer(), FixedDexManifest(jars)))

            logger.lifecycle("Built ${jars.size} of ${fixtures.size} fixed DEX jars")
        }

        private fun compile(
            resources: File,
            fixtures: List<StagedFixture>,
        ): Map<String, FixedDexCompileResult> {

            val mainClassName = compilerMainClass.orNull ?: throw GradleException(
                "dexInput=fixed needs corpus.fixedDexCompilerMainClass, the JVM program that compiles the fixtures to DEX jars",
            )
            val arguments = fixtures.flatMap { fixture -> listOf(resources.resolve("${fixture.version}/${fixture.path}").path, fixture.jar.path) }
            val stdout = ByteArrayOutputStream()

            execOperations.javaexec {
                classpath = compilerClasspath
                mainClass.set(mainClassName)
                args(arguments)
                standardOutput = stdout
                maxHeapSize = COMPILER_HEAP_SIZE
            }

            return stdout.toString().lines()
                .filter(String::isNotBlank)
                .map { line -> Json.decodeFromString(FixedDexCompileResult.serializer(), line) }
                .associateBy(FixedDexCompileResult::jar)
        }

        private fun publish(
            fixture: StagedFixture,
            result: FixedDexCompileResult?,
            fixedRoot: File,
        ): FixedDexManifestEntry? {

            return when (result) {
                is FixedDexCompileResult.Compiled -> {

                    val sha256 = MessageDigest.getInstance("SHA-256").digest(fixture.jar.readBytes()).joinToString("") { byte -> "%02x".format(byte) }
                    fixture.jar.copyTo(fixedRoot.resolve("$sha256.jar"), overwrite = true)

                    FixedDexManifestEntry(
                        fixture = fixture.name,
                        version = fixture.version,
                        path = fixture.path,
                        compileConfig = result.compileConfig,
                        className = result.className,
                        sha256 = sha256,
                    )
                }
                is FixedDexCompileResult.Failed -> {
                    logger.warn("${fixture.name} has no fixed DEX jar: ${result.reason}")
                    null
                }
                null -> {
                    logger.warn("${fixture.name} has no fixed DEX jar: the compiler reported nothing")
                    null
                }
            }
        }

        private class StagedFixture(
            val name: String,
            val version: String,
            val path: String,
            val jar: File,
        )

        private companion object {
            const val CORPUS_ROOT = "corpus"
            const val FIXTURES_INDEX = "fixtures.json"
            const val FIXED_ROOT = "corpus/fixed"
            const val MANIFEST = "manifest.json"
            const val COMPILER_HEAP_SIZE = "4g"
        }
    }
