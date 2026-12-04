package io.github.charlietap.chasm.corpus

import io.github.charlietap.corpus.lib.CorpusFileReader
import io.github.charlietap.corpus.lib.fixed.FixedDexManifest
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Path
import java.security.MessageDigest

class MaterialisedFixedDexJar(
    val path: Path,
    val className: String,
    val materialised: Boolean,
)

class FixedDexJars(
    private val reader: CorpusFileReader,
    private val directory: File,
    private val json: Json,
) {

    fun jar(
        version: String,
        path: String,
    ): MaterialisedFixedDexJar {

        val manifest = json.decodeFromString(FixedDexManifest.serializer(), reader.readText(MANIFEST))
        val entry = checkNotNull(manifest.jars.firstOrNull { jar -> jar.version == version && jar.path == path }) {
            "the APK holds no fixed jar for $version/$path; build it with -PwasmCorpus.dexInput=fixed"
        }

        val jar = File(directory, "${entry.sha256}/$JAR_NAME")
        val materialised = !jar.exists()
        if (materialised) {
            materialise("$FIXED_ROOT/${entry.sha256}.jar", jar)
        }

        val sha256 = MessageDigest.getInstance("SHA-256").digest(jar.readBytes()).joinToString("") { byte -> "%02x".format(byte) }
        check(sha256 == entry.sha256) {
            "the fixed jar at $jar has SHA-256 $sha256, the manifest names ${entry.sha256}"
        }

        return MaterialisedFixedDexJar(jar.toPath(), entry.className, materialised)
    }

    private fun materialise(
        resource: String,
        jar: File,
    ) {

        val jarDirectory = jar.parentFile
        jarDirectory.mkdirs()

        val staged = File(jarDirectory, "$JAR_NAME.staged")
        staged.delete()
        staged.writeBytes(reader.readBytes(resource))

        check(staged.setReadOnly()) { "the staged fixed jar $staged could not be made read only" }
        check(staged.renameTo(jar)) { "the staged fixed jar $staged could not be renamed to $jar" }
    }

    private companion object {
        const val FIXED_ROOT = "corpus/fixed"
        const val MANIFEST = "$FIXED_ROOT/manifest.json"
        const val JAR_NAME = "module.jar"
    }
}
