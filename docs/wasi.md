# WASI in Chasm

`system1` gives a WebAssembly module the functions of WASI Preview 1: files,
clocks, arguments, environment, random numbers and standard streams. It works
with modules running in Chasm on Android, iOS, the JVM and native, and with
modules running in the browser's own WebAssembly engine on Kotlin/JS and
Kotlin/Wasm.

```kotlin
dependencies {
    implementation("io.github.charlietap.chasm:system1:3.0.0")
}
```

The examples on this page run a small program that adds a line to a file:
`notes notes.txt "Buy milk"`. Everything the program is given is in a
`WasiConfig`, which is the same on every platform:

```kotlin
fun notesConfig(
    folder: String,
    line: String,
): WasiConfig {
    return WasiConfig(
        arguments = listOf("notes", "notes.txt", line),
        preopens = listOf(PreopenDirectory(folder)),
    )
}
```

A module gets nothing you don't list. By default it has no files, no arguments
and no environment, its input is closed and what it prints is discarded.

## Running a program

On Android, iOS, the JVM and native, hand the imports to Chasm and start the
instance:

```kotlin
suspend fun addNote(
    binary: ByteArray,
    folder: String,
    line: String,
): Int {

    val store = store()
    val module = module(binary).expect("Failed to decode module")

    return wasi(notesConfig(folder, line)).expect("Failed to set up WASI").use { wasi ->
        val instance = instance(store, module, wasi.imports(store, module)).expect("Failed to instantiate module")
        wasi.start(store, instance).expect("Failed to run module")
    }
}
```

`start` calls the module's `_start` function and returns its exit code. It runs
on `Dispatchers.IO` unless you pass another context. Cancelling the coroutine
ends the program at its next WASI call, or at once when the store was created
with `RuntimeConfig(interrupts = true)`.

A module with no `_start` is a library. Instantiate it in the same way and call
its exports with `invoke`. If it exports `_initialize`, call that first.

A `Wasi` belongs to one program. Create another to run the program again, and
close it when you are done with the module.

### Reading what it prints

Give the program a `WasiPipe` and read from it while the program runs. The
output ends when the `Wasi` is closed, so close it before you wait for the last
of the text:

```kotlin
suspend fun output(
    store: Store,
    module: Module,
): String {

    val pipe = WasiPipe()
    val config = WasiConfig(stdout = WasiOutput.Pipe(pipe))

    return wasi(config).expect("Failed to set up WASI").use { wasi ->

        val instance = instance(store, module, wasi.imports(store, module)).expect("Failed to instantiate module")

        coroutineScope {

            val printed = async { readAll(pipe) }
            wasi.start(store, instance).expect("Failed to run module")
            wasi.close()

            printed.await().decodeToString()
        }
    }
}

private suspend fun readAll(pipe: WasiPipe): ByteArray {

    var bytes = ByteArray(0)
    val chunk = ByteArray(8192)
    var count = pipe.read(chunk)
    while (count >= 0) {
        bytes += chunk.copyOf(count)
        count = pipe.read(chunk)
    }

    return bytes
}
```

`WasiInput.Pipe` does the same for input, and `Inherited` uses your app's own
streams.

## Running in a browser

In a browser, hand the same imports to `WebAssembly`. This code works on both
Kotlin/JS and Kotlin/Wasm:

```kotlin
@file:OptIn(ExperimentalWasmJsInterop::class)

suspend fun addNote(
    url: String,
    line: String,
): Int {
    return wasi(notesConfig("notes", line)).expect("Failed to set up WASI").use { wasi ->
        lateinit var instance: JsAny
        instance = instantiate(url, wasi.imports { instance }).await()
        wasi.start(instance).expect("Failed to run module")
    }
}

private fun instantiate(
    url: String,
    imports: JsAny,
): Promise<JsAny> = js(
    "WebAssembly.instantiateStreaming(fetch(url), imports).then(function (result) { return result.instance; })",
)
```

`imports` takes a function that returns the instance, because the instance
doesn't exist until the imports do. Kotlin marks `JsAny` as experimental, which
is why the file opts in.

### Calling a library

You can also call the instance's exports yourself, as often as you like. This
module turns the Markdown in one file into HTML in another. `InMemoryFileSystem`
passes the files in and out:

```kotlin
@file:OptIn(ExperimentalWasmJsInterop::class)

class Markdown(
    private val wasi: Wasi,
    private val instance: JsAny,
    private val files: InMemoryFileSystem,
) : AutoCloseable {

    fun render(source: String): String {

        files.writeFile("work/page.md", source.encodeToByteArray())
        val status = callRender(instance)
        check(status == 0) { "render failed with $status" }
        val page = checkNotNull(files.readFile("work/page.html")) { "render wrote no page" }

        return page.decodeToString()
    }

    override fun close() {
        wasi.close()
    }
}

suspend fun markdown(module: JsAny): Markdown {

    val files = InMemoryFileSystem()
    val config = WasiConfig(
        preopens = listOf(PreopenDirectory("work")),
        fileSystem = files,
    )

    val wasi = wasi(config).expect("Failed to set up WASI")
    lateinit var instance: JsAny
    instance = instantiate(module, wasi.imports { instance }).await()

    return Markdown(wasi, instance, files)
}

private fun instantiate(
    module: JsAny,
    imports: JsAny,
): Promise<JsAny> = js("WebAssembly.instantiate(module, imports)")

private fun callRender(instance: JsAny): Int = js(
    "(function () { try { return instance.exports.render(); } catch (error) { return -1; } })()",
)
```

Catch in JavaScript, as `callRender` does, because Kotlin/Wasm can't catch a
trap. If the module exports `_initialize`, call it in the same way before
anything else.

### Waiting

A program that sleeps, or reads input that hasn't arrived yet, has to wait. In
a browser it can do that under `start`, without blocking the page, in Chrome
137, Firefox 153, Safari 27 and later.

In an older browser, or in an export you call yourself, nothing waits. A read or
a write that can't go ahead returns the WASI error `again` (try again later), and
a sleep returns `notsup` (not supported).

### Kotlin/JS

Compile for `es2020`, which makes calls that pass 64 bit numbers faster:

```kotlin
kotlin {
    js {
        browser()
        compilerOptions {
            target.set("es2020")
        }
    }
}
```

## Folders

A module only sees the folders you list in `preopens`:

```kotlin
PreopenDirectory(
    hostPath = "/data/app",
    guestPath = "/",
    readOnly = false,
)
```

`hostPath` is where the files are. `guestPath` is where the module sees them,
and it defaults to `/`, so the module sees the folder as its whole disk. Give
each folder its own `guestPath` when you list more than one.

What to pass as `hostPath` depends on the platform:

| Platform | `hostPath` | If the folder is missing |
|---|---|---|
| Android, iOS | A full path | Error |
| JVM and native | Any path | Error |
| Browser | A name | Created |

On Android:

```kotlin
val folder = File(context.filesDir, "notes")
folder.mkdirs()
val exitCode = addNote(binary, folder.path, line)
```

On iOS:

```kotlin
val support = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String
val folder = "$support/notes"
NSFileManager.defaultManager.createDirectoryAtPath(folder, true, null, null)
val exitCode = addNote(binary, folder, line)
```

On the JVM:

```kotlin
val folder = File(System.getProperty("user.home"), "notes")
folder.mkdirs()
val exitCode = addNote(binary, folder.path, line)
```

### Folders in a browser

`system1` keeps the folder in IndexedDB, so the files are still there after a
reload. Two things are different from a folder on a disk:

- **One tab at a time.** While one tab has a folder open, opening it in another
  is an error. Closing the `Wasi` lets go of the folder.
- **Changes are saved in the background.** When the program finishes, `start`
  waits for the last save before it returns. If you call exports yourself, call
  `sync` when you need to know the files are stored:

```kotlin
wasi.sync().expect("Failed to save the notes")
```

The whole folder is held in memory while it is open, so keep it to a size that
suits a web page.

## Testing

Pass an `InMemoryFileSystem` and no real folder is touched. It works on every
platform:

```kotlin
@Test
fun a_note_is_added_to_the_file() = runTest {

    val files = InMemoryFileSystem()
    files.writeFile("disk/notes.txt", "first\n".encodeToByteArray())
    val config = WasiConfig(
        arguments = listOf("notes", "notes.txt", "second"),
        preopens = listOf(PreopenDirectory("disk")),
        fileSystem = files,
    )
    val store = store()
    val module = module(notesProgram()).expect("Failed to decode module")

    val exitCode = wasi(config).expect("Failed to set up WASI").use { wasi ->
        val instance = instance(store, module, wasi.imports(store, module)).expect("Failed to instantiate module")
        wasi.start(store, instance).expect("Failed to run module")
    }

    assertEquals(0, exitCode)
    assertEquals("first\nsecond\n", files.readFile("disk/notes.txt")?.decodeToString())
}
```

Paths in an `InMemoryFileSystem` are the ones you use as `hostPath`. Use it from
one thread at a time.

## Errors

`wasi`, `sync` and the browser's `start` return a `WasiResult`. Use `expect` to
unwrap it, or handle each case:

```kotlin
when (val result = wasi(config)) {
    is WasiResult.Success -> run(result.result)
    is WasiResult.Error -> when (result.error) {
        is PreopenError.InUse -> showMessage("Notes is open in another tab")
        else -> showMessage(result.error.message)
    }
}
```

| Returned by | Error | Kinds |
|---|---|---|
| `wasi` | `PreopenError` | `Unavailable`: the folder can't be opened. `InUse`: another tab has it open |
| `sync` | `SyncError` | `OutOfSpace`: the browser has no room left. `Failed`: the save failed for another reason |
| `start` in a browser | `StartError` | `Trapped`: the program trapped. `SyncFailed`: it finished, but its files weren't saved, and `error` says why. `MissingStart`: the module has no `_start` |

With Chasm, `start` returns a `ChasmResult`, like `invoke`.

More kinds may be added, so give a `when` an `else`.

## Limits

- Sockets aren't supported.
- In a browser, a module can have one memory, which must be smaller than 2 GiB
  and not shared.
- In a browser, `WasiOutput.Inherited` prints to the console, and
  `WasiInput.Inherited` is an empty input.
- Node has no storage for folders. Use an `InMemoryFileSystem` there.
