package app.logdate.feature.print.address

import java.text.Collator
import java.util.Locale

internal actual fun allCountries(): List<Country> {
    val collator = Collator.getInstance()
    return Locale
        .getISOCountries()
        .map { code ->
            Country(
                code,
                Locale
                    .Builder()
                    .setRegion(code)
                    .build()
                    .displayCountry,
            )
        }.sortedWith { a, b -> collator.compare(a.name, b.name) }
}

internal actual fun deviceCountryCode(): String? = Locale.getDefault().country.takeIf { it.length == 2 }
