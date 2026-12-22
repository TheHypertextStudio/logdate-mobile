@file:Suppress("ktlint:standard:function-naming")
@file:OptIn(ExperimentalMaterial3Api::class)

package app.logdate.feature.print.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import app.logdate.feature.print.address.AddressField
import app.logdate.feature.print.address.AddressProblem
import app.logdate.feature.print.address.Country
import app.logdate.feature.print.address.MailingAddress
import app.logdate.feature.print.address.allCountries
import app.logdate.feature.print.address.matchingCountries
import app.logdate.feature.print.address.problems
import app.logdate.ui.common.DropdownMenu
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.theme.Spacing
import logdate.client.feature.print.generated.resources.Res
import logdate.client.feature.print.generated.resources.print_city
import logdate.client.feature.print.generated.resources.print_country
import logdate.client.feature.print.generated.resources.print_name
import logdate.client.feature.print.generated.resources.print_postal_code
import logdate.client.feature.print.generated.resources.print_problem_long
import logdate.client.feature.print.generated.resources.print_problem_missing
import logdate.client.feature.print.generated.resources.print_problem_state
import logdate.client.feature.print.generated.resources.print_problem_zip
import logdate.client.feature.print.generated.resources.print_region
import logdate.client.feature.print.generated.resources.print_state
import logdate.client.feature.print.generated.resources.print_street
import logdate.client.feature.print.generated.resources.print_unit
import logdate.client.feature.print.generated.resources.print_zip
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The fields of one address, in the order an envelope has them. */
@Composable
internal fun AddressForm(
    address: MailingAddress,
    onChange: (MailingAddress) -> Unit,
    showsProblems: Boolean,
    modifier: Modifier = Modifier,
) {
    val problems = if (showsProblems) address.problems() else emptyMap()
    val isHome = address.isUnitedStates
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Field(
            Res.string.print_name,
            address.name,
            problems[AddressField.Name],
            ContentType.PersonFullName,
        ) { onChange(address.copy(name = it)) }
        Field(Res.string.print_street, address.line1, problems[AddressField.Line1], ContentType.AddressStreet) {
            onChange(address.copy(line1 = it))
        }
        Field(Res.string.print_unit, address.line2, problems[AddressField.Line2], ContentType.AddressAuxiliaryDetails) {
            onChange(address.copy(line2 = it, hasNoUnit = false))
        }
        Field(
            Res.string.print_city,
            address.city,
            problems[AddressField.City],
            ContentType.AddressLocality,
        ) { onChange(address.copy(city = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Field(
                if (isHome) Res.string.print_state else Res.string.print_region,
                address.region,
                problems[AddressField.Region],
                ContentType.AddressRegion,
                Modifier.weight(1f),
                KeyboardOptions(
                    capitalization = if (isHome) KeyboardCapitalization.Characters else KeyboardCapitalization.Words,
                    imeAction = ImeAction.Next,
                ),
            ) { onChange(address.copy(region = it)) }
            Field(
                if (isHome) Res.string.print_zip else Res.string.print_postal_code,
                address.postalCode,
                problems[AddressField.PostalCode],
                ContentType.PostalCode,
                Modifier.weight(1f),
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    keyboardType = if (isHome) KeyboardType.Number else KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
            ) { onChange(address.copy(postalCode = it)) }
        }
        CountryField(address.countryCode, problems[AddressField.Country]) { onChange(address.copy(countryCode = it)) }
    }
}

@Composable
private fun Field(
    label: StringResource,
    value: String,
    problem: AddressProblem?,
    content: ContentType,
    modifier: Modifier = Modifier,
    keyboard: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
    onChange: (String) -> Unit,
) {
    FilledTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        supportingText = problem?.let { { Text(it.text()) } },
        isError = problem != null,
        keyboardOptions = keyboard,
        modifier = modifier.fillMaxWidth().semantics { contentType = content },
    )
}

/** A country to type or pick. Going elsewhere puts back the name of the one that is chosen. */
@Composable
private fun CountryField(
    code: String,
    problem: AddressProblem?,
    onChange: (String) -> Unit,
) {
    val countries = remember { allCountries() }
    val chosen = remember(code) { countries.find { it.code == code }?.name ?: code }
    var typed by remember(code) { mutableStateOf<String?>(null) }
    val matches = remember(typed) { matchingCountries(typed.orEmpty(), countries).take(COUNTRIES_SHOWN) }

    fun choose(country: Country) {
        typed = null
        onChange(country.code)
    }
    ExposedDropdownMenuBox(expanded = typed != null, onExpandedChange = { isOpen -> typed = if (isOpen) typed ?: "" else null }) {
        FilledTextField(
            value = typed ?: chosen,
            onValueChange = { typed = it },
            label = { Text(stringResource(Res.string.print_country)) },
            placeholder = { Text(chosen) },
            supportingText = problem?.let { { Text(it.text()) } },
            isError = problem != null,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typed != null) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
        )
        DropdownMenu(
            expanded = typed != null && matches.isNotEmpty(),
            onDismissRequest = { typed = null },
            modifier = Modifier.exposedDropdownSize().heightIn(max = MenuHeight),
            // The field keeps the keyboard while the matches show under it.
            properties = PopupProperties(focusable = false),
        ) {
            matches.forEach { country ->
                DropdownMenuItem(text = { Text(country.name) }, onClick = { choose(country) })
            }
        }
    }
}

@Composable
private fun AddressProblem.text(): String =
    stringResource(
        when (this) {
            AddressProblem.Missing -> Res.string.print_problem_missing
            AddressProblem.TooLong -> Res.string.print_problem_long
            AddressProblem.UnknownState -> Res.string.print_problem_state
            AddressProblem.WrongZip -> Res.string.print_problem_zip
        },
    )

private val MenuHeight = 280.dp
private const val COUNTRIES_SHOWN = 40
