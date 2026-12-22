package app.logdate.feature.print.address

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MailingAddressTest {
    private val home =
        MailingAddress(
            name = "Ana Ruiz",
            line1 = "18 Alder Street",
            city = "Portland",
            region = "OR",
            postalCode = "97205",
            countryCode = "US",
        )

    @Test
    fun aCompleteAddressHasNoProblems() {
        assertEquals(emptyMap(), home.problems())
        assertEquals(emptyMap(), home.copy(postalCode = "97205-1234", region = "or").problems())
    }

    @Test
    fun missingPartsAreNamed() {
        val problems = MailingAddress(countryCode = "US").problems()

        assertEquals(
            setOf(AddressField.Name, AddressField.Line1, AddressField.City, AddressField.Region, AddressField.PostalCode),
            problems.keys,
        )
        assertTrue(problems.values.all { it == AddressProblem.Missing })
    }

    @Test
    fun wrongStatesAndZipCodesAreCaught() {
        assertEquals(mapOf(AddressField.Region to AddressProblem.UnknownState), home.copy(region = "Orgon").problems())
        assertEquals(mapOf(AddressField.PostalCode to AddressProblem.WrongZip), home.copy(postalCode = "9720").problems())
    }

    @Test
    fun otherCountriesDoNotNeedAStateOrAPostalCode() {
        val abroad = MailingAddress(name = "Aoife Byrne", line1 = "4 Quay Road", city = "Galway", countryCode = "IE")

        assertEquals(emptyMap(), abroad.problems())
    }

    @Test
    fun aLineLongerThanTheCardTakesIsCaught() {
        assertEquals(mapOf(AddressField.Line1 to AddressProblem.TooLong), home.copy(line1 = "a".repeat(65)).problems())
    }

    @Test
    fun stateNamesFromContactsBecomeCodes() {
        assertEquals("OR", home.copy(region = " oregon ").tidied().region)
        assertEquals("Connacht", home.copy(countryCode = "IE", region = "Connacht").tidied().region)
    }

    @Test
    fun linesReadLikeAnEnvelope() {
        assertEquals(listOf("18 Alder Street", "Portland, OR 97205"), home.lines())
        assertEquals(listOf("4 Quay Road", "Galway", "Ireland"), MailingAddress(line1 = "4 Quay Road", city = "Galway").lines("Ireland"))
    }

    @Test
    fun aChosenCountryAloneIsStillBlank() {
        assertTrue(MailingAddress(countryCode = "US").isBlank)
    }

    @Test
    fun countriesAreFoundByNameOrCodeWithTheStartOfANameFirst() {
        val countries = listOf(Country("IE", "Ireland"), Country("NL", "Netherlands"), Country("NZ", "New Zealand"), Country("LA", "Laos"))

        assertEquals(listOf("LA", "IE", "NL", "NZ"), matchingCountries("la", countries).map { it.code })
        assertEquals(listOf("IE"), matchingCountries("ire", countries).map { it.code })
        assertEquals(listOf("NL"), matchingCountries("nl", countries).map { it.code })
        assertEquals(countries, matchingCountries(" ", countries))
    }
}
