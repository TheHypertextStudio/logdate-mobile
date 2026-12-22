package app.logdate.feature.print.address

/** A country a card can go to, named in the device's language. */
data class Country(
    val code: String,
    val name: String,
)

/** Every country the device can name, sorted by name. */
internal expect fun allCountries(): List<Country>

/** The two-letter code of the country the device is set to, or null when it isn't set to one. */
internal expect fun deviceCountryCode(): String?

/** The countries in [countries] that match what someone typed, those starting with it first. */
internal fun matchingCountries(
    typed: String,
    countries: List<Country>,
): List<Country> {
    val query = typed.trim()
    if (query.isEmpty()) return countries
    return countries
        .filter { it.name.contains(query, ignoreCase = true) || it.code.equals(query, ignoreCase = true) }
        .sortedByDescending { it.name.startsWith(query, ignoreCase = true) }
}
