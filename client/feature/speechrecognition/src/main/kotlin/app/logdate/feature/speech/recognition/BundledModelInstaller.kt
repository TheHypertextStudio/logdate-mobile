package app.logdate.feature.speech.recognition

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlin.uuid.Uuid

/**
 * Unpacks a model zip bundled with the app into its own directory.
 *
 * Sherpa-ONNX aborts the whole process when it loads a truncated model, so a model directory must
 * never be visible half written. Each install unpacks into a sibling staging directory, marks it
 * complete, and only then renames it into place. Installs are serialized across every model
 * manager in the process, and a directory without the completion marker (left by an older app
 * version or an interrupted install) is treated as missing and unpacked again.
 */
internal object BundledModelInstaller {
    private const val COMPLETE_MARKER = ".installed"
    private const val BUFFER_SIZE = 65536
    private val lock = Mutex()

    fun isInstalled(targetDir: File): Boolean = targetDir.resolve(COMPLETE_MARKER).isFile

    /**
     * Makes sure [targetDir] holds the complete contents of the zip that [open] returns, unpacking
     * it if needed. Returns once the directory is complete; throws if unpacking fails, leaving any
     * previous directory untouched.
     */
    suspend fun ensureInstalled(
        targetDir: File,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        open: () -> InputStream,
    ) {
        if (isInstalled(targetDir)) return
        lock.withLock {
            if (isInstalled(targetDir)) return
            withContext(dispatcher) { install(targetDir, open) }
        }
    }

    private fun install(
        targetDir: File,
        open: () -> InputStream,
    ) {
        val parent = checkNotNull(targetDir.absoluteFile.parentFile)
        parent
            .listFiles { file ->
                file.name.startsWith(".${targetDir.name}.staging-")
            }?.forEach { it.deleteRecursively() }
        val staging = File(parent, ".${targetDir.name}.staging-${Uuid.random()}")
        try {
            check(staging.mkdirs()) { "Could not create ${staging.name}" }
            open().use { unzip(it, staging) }
            check(staging.resolve(COMPLETE_MARKER).createNewFile()) { "Could not mark ${targetDir.name} complete" }
            if (targetDir.exists()) targetDir.deleteRecursively()
            check(staging.renameTo(targetDir)) { "Could not move ${targetDir.name} into place" }
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    private fun unzip(
        input: InputStream,
        targetDir: File,
    ) {
        val root = targetDir.canonicalFile
        ZipInputStream(input).use { zip ->
            var topLevelPrefix: String? = null
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (topLevelPrefix == null) {
                    val slash = name.indexOf('/')
                    if (slash > 0) topLevelPrefix = name.substring(0, slash + 1)
                }
                val relativePath = topLevelPrefix?.takeIf { name.startsWith(it) }?.let { name.removePrefix(it) } ?: name
                if (relativePath.isNotEmpty()) {
                    val file = File(targetDir, relativePath)
                    if (!file.canonicalFile.toPath().startsWith(root.toPath())) {
                        throw SecurityException("Zip entry outside target dir: $name")
                    }
                    if (entry.isDirectory) {
                        file.mkdirs()
                    } else {
                        file.parentFile?.mkdirs()
                        FileOutputStream(file).use { output -> zip.copyTo(output, BUFFER_SIZE) }
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
    }
}
