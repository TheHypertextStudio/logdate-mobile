package app.logdate.wear.sync.v2.removal

import java.io.File

internal fun clearWatchFiles(
    filesDir: File,
    cacheDir: File,
    noBackupFilesDir: File? = null,
) {
    listOf("audio_notes", "media", "synced_audio", "user_media", "identity_recovery", "identity_recovery_device")
        .forEach { name ->
            val directory = File(filesDir, name)
            check(!directory.exists() || directory.deleteRecursively()) {
                "Watch media or recovery data could not be erased"
            }
        }
    // Journals set aside because they couldn't be opened hold moments and a copy of their key.
    listOf("journal-set-aside", "journal-set-aside-scratch").forEach { name ->
        val directory = noBackupFilesDir?.let { File(it, name) } ?: return@forEach
        check(!directory.exists() || directory.deleteRecursively()) { "Set-aside journals could not be erased" }
    }
    cacheDir.listFiles()?.forEach { file ->
        check(file.deleteRecursively()) { "Watch cache could not be erased" }
    }
}
