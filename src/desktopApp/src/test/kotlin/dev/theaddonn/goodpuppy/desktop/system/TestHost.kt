package dev.theaddonn.goodpuppy.desktop.system

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.assertEquals

/** Records commands instead of running them. */
class FakeCommands(private val succeeds: (List<String>) -> Boolean = { true }) : Commands {
    val ran = mutableListOf<List<String>>()

    override fun start(command: List<String>): Boolean = run(command)

    override fun run(command: List<String>): Boolean {
        ran += command
        return succeeds(command)
    }
}

/** Gives each test a directory of its own that stands in for the home directory. */
@OptIn(ExperimentalPathApi::class)
abstract class TemporaryHome {
    protected val home: Path = Files.createTempDirectory("goodpuppy-test")

    @AfterTest
    fun removeHome() = home.deleteRecursively()

    protected fun host(
        env: Map<String, String> = emptyMap(),
        appPath: String? = null,
        commands: Commands = FakeCommands(),
        clipboard: (String) -> Unit = {},
    ) = Host(env::get, home, appPath, commands, clipboard)

    /** Windows has no such permissions, and its profile folders are private already. */
    private val posix = "posix" in home.fileSystem.supportedFileAttributeViews()

    protected fun assertPermissions(expected: String, path: Path) {
        if (posix) assertEquals(expected, PosixFilePermissions.toString(Files.getPosixFilePermissions(path)))
    }

    protected fun permit(path: Path, permissions: String) {
        if (posix) Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(permissions))
    }
}
