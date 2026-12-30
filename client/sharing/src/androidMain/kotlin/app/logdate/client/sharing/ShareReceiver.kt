package app.logdate.client.sharing

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Parcelable
import android.widget.Toast
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import logdate.client.sharing.generated.resources.Res
import logdate.client.sharing.generated.resources.share_link_copied
import logdate.client.sharing.generated.resources.share_text_copied
import logdate.client.sharing.generated.resources.share_title_share_qr_code
import org.jetbrains.compose.resources.getString

/**
 * Handles LogDate's own share sheet callbacks: copying a link, sharing a QR code, and logging which
 * app the person chose. Content shared into LogDate from other apps goes to MainActivity instead.
 */
class ShareReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (intent.action) {
            CustomIntents.ACTION_COPY_LINK -> {
                finishAfter {
                    copyToClipboard(
                        context = context,
                        text = intent.getStringExtra(CustomIntents.EXTRA_SHARE_TEXT),
                        confirmationMessage = getString(Res.string.share_link_copied),
                    )
                }
            }

            CustomIntents.ACTION_COPY_TEXT -> {
                finishAfter {
                    copyToClipboard(
                        context = context,
                        text = intent.getStringExtra(CustomIntents.EXTRA_SHARE_TEXT),
                        confirmationMessage = getString(Res.string.share_text_copied),
                    )
                }
            }

            CustomIntents.ACTION_SHARE_QR_CODE -> {
                finishAfter { shareQrCode(context, intent) }
            }

            CustomIntents.ACTION_SHARE_TEXT -> {
                finishAfter { shareText(context, intent) }
            }

            CustomIntents.ACTION_SHARE_MEDIA -> {
                finishAfter { shareMedia(context, intent) }
            }

            else -> {
                logChosenComponent(intent)
            }
        }
    }

    /**
     * Runs [block] after [onReceive] returns and finishes the broadcast once it completes, so the
     * confirmation and the share sheet can read their words from LogDate's resources first.
     */
    private fun finishAfter(block: suspend () -> Unit) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Napier.e("Share broadcast action failed", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun logChosenComponent(intent: Intent) {
        val clickedComponent: ComponentName? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_CHOSEN_COMPONENT, ComponentName::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_CHOSEN_COMPONENT)
            }
        clickedComponent?.let { component ->
            Napier.i("User shared via ${component.flattenToShortString()}")
        }
    }

    private fun copyToClipboard(
        context: Context,
        text: String?,
        confirmationMessage: String,
    ) {
        val value = text?.takeIf(String::isNotBlank) ?: return
        val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboardManager.setPrimaryClip(ClipData.newPlainText("LogDate share", value))
        Toast.makeText(context, confirmationMessage, Toast.LENGTH_SHORT).show()
    }

    private fun shareText(
        context: Context,
        intent: Intent,
    ) {
        val text = intent.getStringExtra(CustomIntents.EXTRA_SHARE_TEXT)?.takeIf(String::isNotBlank) ?: return
        context.shareContent(
            ShareContentRequest(
                text = text,
                title = intent.getStringExtra(CustomIntents.EXTRA_SHARE_TITLE),
                chooserTitle = intent.getStringExtra(CustomIntents.EXTRA_CHOOSER_TITLE),
            ),
        )
    }

    private fun shareMedia(
        context: Context,
        intent: Intent,
    ) {
        val uris = intent.parcelableArrayListExtra<Uri>(CustomIntents.EXTRA_SHARE_URIS).orEmpty()
        if (uris.isEmpty()) return
        context.shareContent(
            ShareContentRequest(
                mediaUris = uris,
                title = intent.getStringExtra(CustomIntents.EXTRA_SHARE_TITLE),
                chooserTitle = intent.getStringExtra(CustomIntents.EXTRA_CHOOSER_TITLE),
            ),
        )
    }

    private suspend fun shareQrCode(
        context: Context,
        intent: Intent,
    ) {
        val shareUri = intent.parcelableExtra<Uri>(CustomIntents.EXTRA_SHARE_URI) ?: return
        context.shareContent(
            ShareContentRequest(
                text = intent.getStringExtra(CustomIntents.EXTRA_SHARE_TEXT),
                mediaUris = listOf(shareUri),
                title = intent.getStringExtra(CustomIntents.EXTRA_SHARE_TITLE),
                chooserTitle = getString(Res.string.share_title_share_qr_code),
                copyText = intent.getStringExtra(CustomIntents.EXTRA_SHARE_TEXT),
                actionLabels = shareActionLabels(),
            ),
        )
    }

    private inline fun <reified T : Any> Intent.parcelableExtra(name: String): T? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(name, T::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(name)
        }

    private inline fun <reified T : Parcelable> Intent.parcelableArrayListExtra(name: String): ArrayList<T>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableArrayListExtra(name, T::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableArrayListExtra(name)
        }
}
