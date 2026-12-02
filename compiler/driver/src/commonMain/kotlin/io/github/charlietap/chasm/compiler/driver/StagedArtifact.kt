package io.github.charlietap.chasm.compiler.driver

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.shape.StagedResource
import java.io.IOException
import java.io.UncheckedIOException

@InternalChasmApi
class StagedFile(
    val name: String,
    val bytes: ByteArray,
)

@InternalChasmApi
interface ArtifactDestination {

    fun write(
        files: List<StagedFile>,
        resources: List<StagedResource>,
    )

    fun discard()
}

@InternalChasmApi
class StagedArtifact(
    files: List<StagedFile>,
    resources: List<StagedResource>,
) {

    private val stagedFiles = ArrayList(files)

    private val stagedResources = ArrayList(resources)

    val fileNames: List<String> = files.map(StagedFile::name)

    val resourcePaths: List<String> = resources.map(StagedResource::path)

    fun commit(destination: ArtifactDestination): Result<Unit, IOException> {
        try {
            destination.write(stagedFiles, stagedResources)
        } catch (failure: IOException) {
            destination.discard()
            return Err(failure)
        } catch (failure: UncheckedIOException) {
            destination.discard()
            return Err(checkNotNull(failure.cause))
        } catch (failure: Throwable) {
            destination.discard()
            throw failure
        } finally {
            discard()
        }

        return Ok(Unit)
    }

    fun discard() {
        stagedFiles.clear()
        stagedResources.clear()
    }
}
