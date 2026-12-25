package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.system1.InMemoryFileSystem
import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.WasiOutput
import io.github.charlietap.chasm.system1.WasiPipe
import io.github.charlietap.chasm.system1.WasiResult
import io.github.charlietap.chasm.system1.expect
import io.github.charlietap.chasm.system1.start
import io.github.charlietap.chasm.system1.wasi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.js.js

internal actual fun environmentVariable(name: String): String? {
    return if (isBrowser()) servedTestsuite() else processVariable(name)
}

internal actual fun fileBytesOrNull(path: String): ByteArray? {
    val hex = if (isBrowser()) servedHexOrNull(path) else fileHexOrNull(path)
    return hex?.hexToByteArray()
}

internal actual suspend fun programOutcomes(
    program: String,
    manifest: ProgramManifest,
): List<ProgramOutcome> {

    val files = InMemoryFileSystem()
    if (manifest.root != null) {
        copyTree("${program.substringBeforeLast('/')}/${manifest.root}", files)
    }

    val stdout = WasiPipe()
    val stderr = WasiPipe()
    val config = WasiConfig(
        arguments = listOf(program.substringAfterLast('/')) + manifest.args,
        environment = manifest.env,
        preopens = if (manifest.root == null) emptyList() else listOf(PreopenDirectory("root")),
        fileSystem = files,
        stdout = WasiOutput.Pipe(stdout),
        stderr = WasiOutput.Pipe(stderr),
    )

    return coroutineScope {

        val wasi = wasi(config).expect("wasi")
        val instance = instance(checkNotNull(fileBytesOrNull("$program.wasm")), wasi)
        val output = async { stdout.readToEnd() }
        val errors = async { stderr.readToEnd() }
        val result = when (val started = wasi.start(instance)) {
            is WasiResult.Success -> "exit ${started.result}"
            is WasiResult.Error -> started.error.message
        }
        wasi.close()

        listOf(
            ProgramOutcome(
                engine = "WebAssembly",
                result = result,
                stdout = output.await().decodeToString(),
                stderr = errors.await().decodeToString(),
            ),
        )
    }
}

private fun copyTree(
    directory: String,
    files: InMemoryFileSystem,
) {

    val paths = if (isBrowser()) servedPaths(directory) else filePaths(directory)
    files.createDirectory("root")
    for (path in paths.split('\n')) {
        val parent = path.substringBeforeLast('/', "")
        if (parent.isNotEmpty()) {
            files.createDirectory("root/$parent")
        }
        files.writeFile("root/$path", checkNotNull(fileBytesOrNull("$directory/$path")))
    }
}

private fun isBrowser(): Boolean = js("(typeof window !== 'undefined')")

private fun processVariable(name: String): String? = js("(process.env[name] || null)")

private fun filePaths(directory: String): String = js(
    """(function () {
    var fs = process.getBuiltinModule('node:fs');
    return fs.readdirSync(directory, { recursive: true, withFileTypes: true }).filter(function (entry) {
        return entry.isFile();
    }).map(function (entry) {
        return (entry.parentPath + '/' + entry.name).slice(directory.length + 1);
    }).join('\n');
})()""",
)

private fun fileHexOrNull(path: String): String? = js(
    """(function () {
    var fs = process.getBuiltinModule('node:fs');
    return fs.existsSync(path) ? fs.readFileSync(path).toString('hex') : null;
})()""",
)

private fun servedTestsuite(): String = js("window.__karma__.config.testsuite")

private fun servedPaths(directory: String): String = js(
    """(function () {
    return Object.keys(window.__karma__.files).filter(function (path) {
        return path.startsWith(directory + '/');
    }).map(function (path) {
        return path.slice(directory.length + 1);
    }).join('\n');
})()""",
)

private fun servedHexOrNull(path: String): String? = js(
    """(function () {
    if (!(path in window.__karma__.files)) {
        return null;
    }
    var request = new XMLHttpRequest();
    request.open('GET', path, false);
    request.overrideMimeType('text/plain; charset=x-user-defined');
    request.send();
    var text = request.responseText;
    var digits = new Array(text.length);
    for (var index = 0; index < text.length; index++) {
        digits[index] = ((text.charCodeAt(index) & 255) | 256).toString(16).slice(1);
    }
    return digits.join('');
})()""",
)
