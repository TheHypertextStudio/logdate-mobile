package app.logdate.feature.print.address

import kotlinx.serialization.Serializable

/** Where a card goes, as the person typed it or as it came from a contact. */
@Serializable
data class MailingAddress(
    val name: String = "",
    val line1: String = "",
    val line2: String = "",
    val city: String = "",
    val region: String = "",
    val postalCode: String = "",
    val countryCode: String = "",
    /** Whether the person said there is no apartment or unit, after the printer asked for one. */
    val hasNoUnit: Boolean = false,
) {
    /** Whether nothing has been filled in. The country starts out chosen, so it doesn't count. */
    val isBlank: Boolean
        get() = listOf(name, line1, line2, city, region, postalCode).all { it.isBlank() }

    val isUnitedStates: Boolean get() = countryCode == UNITED_STATES

    /** The name a sentence uses for this person: "Ana" for "Ana Ruiz". */
    val shortName: String get() = name.trim().substringBefore(' ')

    /** The lines under the name, in the order an envelope has them. [country] is left out at home. */
    fun lines(country: String? = null): List<String> =
        listOf(line1, line2, listOf(city, "$region $postalCode".trim()).filter { it.isNotBlank() }.joinToString(", "), country.orEmpty())
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    companion object {
        const val UNITED_STATES = "US"
    }
}

enum class AddressField { Name, Line1, Line2, City, Region, PostalCode, Country }

enum class AddressProblem { Missing, TooLong, UnknownState, WrongZip }

/** Removes stray spaces and turns "California" into "CA", so a contact's address is accepted as it is. */
fun MailingAddress.tidied(): MailingAddress {
    val tidyRegion = region.trim()
    return MailingAddress(
        name = name.trim(),
        line1 = line1.trim(),
        line2 = line2.trim(),
        city = city.trim(),
        region = if (isUnitedStates) UsStates.codeFor(tidyRegion) ?: tidyRegion else tidyRegion,
        postalCode = postalCode.trim(),
        countryCode = countryCode.trim().uppercase(),
        hasNoUnit = hasNoUnit,
    )
}

/**
 * What still has to change before a printer would take this address, by field. Empty when it is ready.
 *
 * This checks the shape of an address, not that the address exists. Only the printer can say that.
 */
fun MailingAddress.problems(): Map<AddressField, AddressProblem> =
    buildMap {
        fun check(
            field: AddressField,
            value: String,
            maxLength: Int,
            isRequired: Boolean,
        ) {
            if (isRequired && value.isBlank()) {
                put(field, AddressProblem.Missing)
            } else if (value.trim().length > maxLength) {
                put(field, AddressProblem.TooLong)
            }
        }
        check(AddressField.Name, name, NAME_MAX, isRequired = true)
        check(AddressField.Line1, line1, LINE_MAX, isRequired = true)
        check(AddressField.Line2, line2, LINE_MAX, isRequired = false)
        check(AddressField.City, city, LINE_MAX, isRequired = true)
        check(AddressField.Region, region, LINE_MAX, isRequired = isUnitedStates)
        check(AddressField.PostalCode, postalCode, NAME_MAX, isRequired = isUnitedStates)
        check(AddressField.Country, countryCode, NAME_MAX, isRequired = true)
        if (isUnitedStates) {
            if (region.isNotBlank() && UsStates.codeFor(region.trim()) == null) put(AddressField.Region, AddressProblem.UnknownState)
            if (postalCode.isNotBlank() && !Zip.matches(postalCode.trim())) put(AddressField.PostalCode, AddressProblem.WrongZip)
        }
    }

private val Zip = Regex("""\d{5}(-\d{4})?""")
private const val NAME_MAX = 40
private const val LINE_MAX = 64
