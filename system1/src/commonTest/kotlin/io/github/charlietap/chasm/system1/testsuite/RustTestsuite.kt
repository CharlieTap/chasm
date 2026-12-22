package io.github.charlietap.chasm.system1.testsuite

import io.github.charlietap.chasm.system1.fixture.testsuiteProgram
import kotlin.test.Test

class RustTestsuite {

    @Test
    fun `big_random_buf`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/big_random_buf")

    @Test
    fun `clock_time_get`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/clock_time_get")

    @Test
    fun `close_preopen`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/close_preopen")

    @Test
    fun `dangling_fd`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/dangling_fd")

    @Test
    fun `dangling_symlink`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/dangling_symlink")

    @Test
    fun `dir_fd_op_failures`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/dir_fd_op_failures")

    @Test
    fun `directory_seek`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/directory_seek")

    @Test
    fun `fd_advise`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/fd_advise")

    @Test
    fun `fd_fdstat_set_rights`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/fd_fdstat_set_rights")

    @Test
    fun `fd_filestat_set`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/fd_filestat_set")

    @Test
    fun `fd_flags_set`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/fd_flags_set")

    @Test
    fun `fd_readdir`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/fd_readdir")

    @Test
    fun `file_allocate`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/file_allocate")

    @Test
    fun `file_pread_pwrite`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/file_pread_pwrite")

    @Test
    fun `file_seek_tell`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/file_seek_tell")

    @Test
    fun `file_truncation`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/file_truncation")

    @Test
    fun `file_unbuffered_write`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/file_unbuffered_write")

    @Test
    fun `fstflags_validate`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/fstflags_validate")

    @Test
    fun `interesting_paths`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/interesting_paths")

    @Test
    fun `isatty`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/isatty")

    @Test
    fun `nofollow_errors`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/nofollow_errors")

    @Test
    fun `overwrite_preopen`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/overwrite_preopen")

    @Test
    fun `path_exists`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/path_exists")

    @Test
    fun `path_filestat`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/path_filestat")

    @Test
    fun `path_link`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/path_link")

    @Test
    fun `path_open_create_existing`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/path_open_create_existing")

    @Test
    fun `path_open_dirfd_not_dir`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/path_open_dirfd_not_dir")

    @Test
    fun `path_open_missing`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/path_open_missing")

    @Test
    fun `path_open_nonblock`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/path_open_nonblock")

    @Test
    fun `path_open_preopen`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/path_open_preopen")

    @Test
    fun `path_open_read_write`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/path_open_read_write")

    @Test
    fun `path_rename`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/path_rename")

    @Test
    fun `path_rename_dir_trailing_slashes`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/path_rename_dir_trailing_slashes")

    @Test
    fun `path_symlink_trailing_slashes`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/path_symlink_trailing_slashes")

    @Test
    fun `poll_oneoff_stdio`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/poll_oneoff_stdio")

    @Test
    fun `readlink`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/readlink")

    @Test
    fun `remove_directory_trailing_slashes`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/remove_directory_trailing_slashes")

    @Test
    fun `remove_nonempty_directory`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/remove_nonempty_directory")

    @Test
    fun `renumber`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/renumber")

    @Test
    fun `sched_yield`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/sched_yield")

    @Test
    fun `stdio`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/stdio")

    @Test
    fun `symlink_create`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/symlink_create")

    @Test
    fun `symlink_filestat`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/symlink_filestat")

    @Test
    fun `symlink_loop`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/symlink_loop")

    @Test
    fun `truncation_rights`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/truncation_rights")

    @Test
    fun `unlink_file_trailing_slashes`() = testsuiteProgram("tests/rust/testsuite/wasm32-wasip1/unlink_file_trailing_slashes")
}
