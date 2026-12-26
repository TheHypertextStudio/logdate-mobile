package app.logdate.client.e2e

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlin.time.Duration.Companion.seconds

/**
 * Crashes the debug app a few seconds after it opens on a phone or an emulator.
 *
 * It only exists to check that the merge queue's phone test blocks a change that compiles and passes
 * its unit tests but doesn't work. It must never reach `main`.
 */
class CrashOnPurposeProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        if (Build.FINGERPRINT != "robolectric") {
            Handler(Looper.getMainLooper()).postDelayed(
                { error("Crashed on purpose to check the merge queue") },
                3.seconds.inWholeMilliseconds,
            )
        }
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}
