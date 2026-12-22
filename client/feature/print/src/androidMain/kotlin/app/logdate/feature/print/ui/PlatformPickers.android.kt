@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.print.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import app.logdate.feature.print.address.Country
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.address.allCountries
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

@Composable
internal actual fun rememberFileSaver(onChosen: (write: suspend (ByteArray) -> Boolean) -> Unit): ((fileName: String) -> Unit)? {
    val callback by rememberUpdatedState(onChosen)
    val resolver = LocalContext.current.applicationContext.contentResolver
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(PDF)) { uri ->
            if (uri != null) callback { bytes -> resolver.write(uri, bytes) }
        }
    return remember(launcher) {
        { fileName ->
            try {
                launcher.launch(fileName)
            } catch (e: ActivityNotFoundException) {
                Napier.e("This device has no screen for saving files", e)
                callback { false }
            }
        }
    }
}

private suspend fun ContentResolver.write(
    uri: Uri,
    bytes: ByteArray,
): Boolean =
    withContext(Dispatchers.IO) {
        try {
            openOutputStream(uri, "wt")?.use { it.write(bytes) } != null
        } catch (e: IOException) {
            Napier.e("Could not write the print file", e)
            false
        } catch (e: SecurityException) {
            Napier.e("The chosen place no longer accepts files", e)
            false
        }
    }

@Composable
internal actual fun rememberAddressPicker(onPicked: (MailingAddress?) -> Unit): (() -> Unit)? {
    val callback by rememberUpdatedState(onPicked)
    val resolver = LocalContext.current.applicationContext.contentResolver
    val scope = rememberCoroutineScope()
    val launcher =
        rememberLauncherForActivityResult(PickPostalAddress) { uri ->
            if (uri != null) scope.launch { callback(resolver.readAddress(uri)) }
        }
    return remember(launcher) {
        {
            try {
                launcher.launch(Unit)
            } catch (e: ActivityNotFoundException) {
                Napier.e("This device has no contacts app", e)
                callback(null)
            }
        }
    }
}

/** Shows only contacts' postal addresses, and gives LogDate permission to read the one picked. */
private object PickPostalAddress : ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(
        context: Context,
        input: Unit,
    ): Intent = Intent(Intent.ACTION_PICK).setDataAndType(StructuredPostal.CONTENT_URI, StructuredPostal.CONTENT_TYPE)

    override fun parseResult(
        resultCode: Int,
        intent: Intent?,
    ): Uri? = intent?.data?.takeIf { resultCode == Activity.RESULT_OK }
}

private suspend fun ContentResolver.readAddress(uri: Uri): MailingAddress? =
    withContext(Dispatchers.IO) {
        try {
            query(uri, AddressColumns, null, null, null)?.use { row ->
                if (!row.moveToFirst()) return@use null
                val parts = AddressColumns.indices.map { row.getString(it).orEmpty().trim() }
                val (name, street, box, city, region) = parts
                val streetLines = street.ifEmpty { box }.lines().filter { it.isNotBlank() }
                MailingAddress(
                    name = name,
                    line1 = streetLines.firstOrNull().orEmpty(),
                    line2 = streetLines.drop(1).joinToString(", "),
                    city = city,
                    region = region,
                    postalCode = parts[5],
                    countryCode = countryCode(parts[6], allCountries()),
                )
            }
        } catch (e: SecurityException) {
            Napier.e("The picked address can't be read", e)
            null
        }
    }

/** Contacts keep the country as whatever was typed. Blank when it isn't one the device knows. */
private fun countryCode(
    typed: String,
    countries: List<Country>,
): String =
    countries
        .firstOrNull {
            it.code.equals(typed, ignoreCase = true) || it.name.equals(typed, ignoreCase = true) ||
                (it.code == "US" && typed.uppercase() in UsNames)
        }?.code
        .orEmpty()

private val UsNames = setOf("USA", "U.S.", "U.S.A.")
private val AddressColumns =
    arrayOf(
        StructuredPostal.DISPLAY_NAME,
        StructuredPostal.STREET,
        StructuredPostal.POBOX,
        StructuredPostal.CITY,
        StructuredPostal.REGION,
        StructuredPostal.POSTCODE,
        StructuredPostal.COUNTRY,
    )
private const val PDF = "application/pdf"
