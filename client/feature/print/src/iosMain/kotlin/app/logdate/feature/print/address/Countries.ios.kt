package app.logdate.feature.print.address

import platform.Foundation.ISOCountryCodes
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleCountryCode
import platform.Foundation.currentLocale

internal actual fun allCountries(): List<Country> =
    NSLocale.ISOCountryCodes
        .filterIsInstance<String>()
        .map { code -> Country(code, NSLocale.currentLocale.displayNameForKey(NSLocaleCountryCode, value = code) ?: code) }
        .sortedBy { it.name }

internal actual fun deviceCountryCode(): String? = NSLocale.currentLocale.objectForKey(NSLocaleCountryCode) as? String
