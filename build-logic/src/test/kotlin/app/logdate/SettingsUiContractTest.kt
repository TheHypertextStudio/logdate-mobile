package app.logdate

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingsUiContractTest {
    @Test
    fun `direct rows preserve section spacing`() {
        val source =
            "fun Example() { SettingsSection { SimpleSettingsItem(onClick = open); SettingsNavigationItem(); SettingsDestructiveItem() } }"
        assertTrue(SettingsUiContract.inspect(source).isEmpty())
    }

    @Test
    fun `layout wrappers around multiple rows lose section spacing`() {
        val source = "fun Example() { SettingsSection { Column { ExportDataItem(); ImportBackupItem() } } }"
        assertEquals(listOf(1), SettingsUiContract.inspect(source))
    }

    @Test
    fun `wrapped destructive row counts as a shared row`() {
        val source = "fun Example() { SettingsSection { Column { SimpleSettingsItem(); SettingsDestructiveItem() } } }"
        assertEquals(listOf(1), SettingsUiContract.inspect(source))
    }

    @Test
    fun `aliases and conditional rows cannot bypass the rule`() {
        val source =
            """
            import androidx.compose.foundation.layout.Column as Stack
            import app.logdate.ui.common.SimpleSettingsItem as Item
            fun Example() { SettingsSection { Stack { Item(); if (enabled) Item() } } }
            """.trimIndent()
        assertEquals(listOf(3), SettingsUiContract.inspect(source))
    }

    @Test
    fun `forms and text mentioning components are allowed`() {
        val source =
            """
            fun Example() {
                SettingsSection { Column { Text("SimpleSettingsItem()"); Slider() } }
                // SettingsSection { Column { SimpleSettingsItem(); SimpleSettingsItem() } }
            }
            """.trimIndent()
        assertTrue(SettingsUiContract.inspect(source).isEmpty())
    }

    @Test
    fun `named content uses the same grouping contract`() {
        val source = "fun Example() { SettingsSection(content = { Row { ToggleSettingsItem(); LinkedToggleSettingsItem() } }) }"
        assertEquals(listOf(1), SettingsUiContract.inspect(source))
    }

    @Test
    fun `one row inside a form is allowed`() {
        val source = "fun Example() { SettingsSection { Column { SimpleSettingsItem(onClick = open); Text() } } }"
        assertTrue(SettingsUiContract.inspect(source).isEmpty())
    }

    @Test
    fun `settings implementations cannot bypass the shared row base`() {
        val source =
            """
            package app.logdate.feature.core.settings.ui
            import androidx.compose.material3.ListItem as RawRow
            fun Example() { RawRow(headlineContent = { Text("Title") }) }
            """.trimIndent()
        assertEquals(listOf(3), SettingsUiContract.inspect(source))
    }

    @Test
    fun `ordinary content lists outside settings remain allowed`() {
        val source = "package app.logdate.feature.timeline; fun Entries() { ListItem() }"
        assertTrue(SettingsUiContract.inspect(source).isEmpty())
    }

    @Test
    fun `supporting typography cannot override the shared role`() {
        val source =
            """
            package app.logdate.feature.core.settings.ui
            fun Example() { SettingsRow(supportingContent = { Text("Description", style = MaterialTheme.typography.bodySmall) }) }
            """.trimIndent()
        assertEquals(listOf(2), SettingsUiContract.inspect(source))
    }

    @Test
    fun `settings scaffolds outside a settings package use shared rows`() {
        val source =
            """
            package app.logdate.feature.events.ui.calendarsync
            fun Calendars() { SettingsScaffold { ListItem() } }
            """.trimIndent()
        assertEquals(listOf(2), SettingsUiContract.inspect(source))
    }

    @Test
    fun `a settings grid outside a settings package uses shared rows too`() {
        val source =
            """
            package app.logdate.feature.library.ui
            fun Cleanup() { SettingsGridScaffold { item { Switch() } } }
            """.trimIndent()
        assertEquals(listOf(2), SettingsUiContract.inspect(source))
    }

    @Test
    fun `boolean and choice controls use the shared functional wrappers`() {
        val source =
            """
            package app.logdate.feature.core.settings.ui
            fun Example() { Row { Text("Title"); Switch(); RadioButton() } }
            """.trimIndent()
        assertEquals(listOf(2), SettingsUiContract.inspect(source))
    }

    @Test
    fun `local cards cannot group multiple shared preference rows`() {
        val source =
            """
            import androidx.compose.material3.Card as Panel
            fun Example() { Panel { Column { SettingsChoiceItem(); SettingsChoiceItem() } } }
            """.trimIndent()
        assertEquals(listOf(2), SettingsUiContract.inspect(source))
    }

    @Test
    fun `summary cards and proper settings sections remain allowed`() {
        val source =
            """
            fun Example() {
                MaterialCard { Text("Summary"); Button() }
                MaterialCard { SimpleSettingsItem(onClick = open); Text("Summary") }
                MaterialCard { SettingsSection { SettingsChoiceItem(); SettingsChoiceItem() } }
                SettingsSection { SettingsChoiceItem(); SettingsChoiceItem() }
            }
            """.trimIndent()
        assertTrue(SettingsUiContract.inspect(source).isEmpty())
    }

    @Test
    fun `standalone conditional buttons cannot replace a settings row`() {
        val source =
            """
            import androidx.compose.material3.OutlinedButton as ExportButton
            fun Example() {
                SettingsSection { if (canExport) ExportButton(onClick = openExport) { Text("Export") } }
            }
            """.trimIndent()
        assertEquals(listOf(3), SettingsUiContract.inspect(source))
    }

    @Test
    fun `named section content rejects standalone action controls`() {
        val source = "fun Example() { SettingsSection(content = { Button(onClick = openExport) { Text(\"Export\") } }) }"
        assertEquals(listOf(1), SettingsUiContract.inspect(source))
    }

    @Test
    fun `compound row actions and specialized forms retain their buttons`() {
        val source =
            """
            fun Example() {
                SettingsSection {
                    SettingsRow(trailingContent = { Button(onClick = removePasskey) { Text("Remove") } })
                    Column { OutlinedTextField(value, update); Button(onClick = submit) { Text("Save") } }
                }
            }
            """.trimIndent()
        assertTrue(SettingsUiContract.inspect(source).isEmpty())
        val directForm =
            """
            import androidx.compose.material3.OutlinedTextField as Input
            fun Form() { SettingsSection { Input(value, update); Button(onClick = save) {}; TextButton(onClick = clear) {} } }
            """.trimIndent()
        assertTrue(SettingsUiContract.inspect(directForm).isEmpty())
        val sharedFieldForm =
            """
            fun Form() { SettingsSection { FilledTextField(value, update); Button(onClick = save) {}; TextButton(onClick = clear) {} } }
            """.trimIndent()
        assertTrue(SettingsUiContract.inspect(sharedFieldForm).isEmpty())
    }

    @Test
    fun `archive option sheets retain the contract outside settings packages`() {
        listOf("ExportOptionsBottomSheet.kt" to "export", "RestoreBottomSheet.kt" to "restore").forEach { (fileName, feature) ->
            val source =
                """
                package app.logdate.feature.core.$feature
                import androidx.compose.material3.Switch as OptionSwitch
                fun Options() { ListItem(trailingContent = { OptionSwitch() }) }
                """.trimIndent()
            assertEquals(listOf(3), SettingsUiContract.inspect(source, fileName))
        }
    }

    @Test
    fun `archive sheet contract does not ban unrelated compound content`() {
        val source = "fun OtherContent() { ListItem(trailingContent = { Switch() }) }"
        assertTrue(SettingsUiContract.inspect(source, "OtherContent.kt").isEmpty())
    }

    @Test
    fun `raw dp literals in spacing calls are rejected in settings`() {
        val bad =
            """
            package app.logdate.feature.core.settings.ui
            fun Example() {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Spacer(Modifier.height(12.dp))
                }
            }
            """.trimIndent()
        assertEquals(listOf(4, 5, 7), SettingsUiContract.inspect(bad))
        val good =
            """
            package app.logdate.feature.core.settings.ui
            fun Example() {
                Column(
                    modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Spacer(Modifier.height(Spacing.md))
                }
            }
            """.trimIndent()
        assertTrue(SettingsUiContract.inspect(good).isEmpty())
    }

    @Test
    fun `small typography overrides and bold weights are rejected outside SettingsSubsection`() {
        val bad =
            """
            package app.logdate.feature.core.settings.ui
            fun Example() {
                Text("a", style = MaterialTheme.typography.bodySmall)
                Text("b", style = MaterialTheme.typography.labelSmall)
                Text("c", style = MaterialTheme.typography.titleSmall)
                Text("d", fontSize = 14.sp)
                Text("e", fontWeight = FontWeight.Bold)
            }
            """.trimIndent()
        assertEquals(listOf(3, 4, 5, 6, 7), SettingsUiContract.inspect(bad))
        val good =
            """
            package app.logdate.feature.core.settings.ui
            fun SettingsSubsection() {
                Text("Heading", style = MaterialTheme.typography.titleSmall)
            }
            fun Example() {
                Text("Body", style = MaterialTheme.typography.bodyMedium)
            }
            """.trimIndent()
        assertTrue(SettingsUiContract.inspect(good).isEmpty())
    }

    @Test
    fun `non rounded Material icons are rejected in settings`() {
        val bad =
            """
            package app.logdate.feature.core.settings.ui
            fun Example() {
                Icon(Icons.Outlined.Lock, null)
                Icon(Icons.Filled.Settings, null)
                Icon(Icons.Default.Info, null)
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, null)
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
            }
            """.trimIndent()
        assertEquals(listOf(3, 4, 5, 6, 7), SettingsUiContract.inspect(bad))
        val good =
            """
            package app.logdate.feature.core.settings.ui
            fun Example() {
                Icon(Icons.Rounded.Lock, null)
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, null)
            }
            """.trimIndent()
        assertTrue(SettingsUiContract.inspect(good).isEmpty())
    }

    @Test
    fun `raw Material cards are rejected in settings`() {
        val bad =
            """
            package app.logdate.feature.core.settings.ui
            import androidx.compose.material3.OutlinedCard as RawOutlined
            fun Example() {
                Card { Text("a") }
                RawOutlined { Text("b") }
                ElevatedCard { Text("c") }
            }
            """.trimIndent()
        assertEquals(listOf(4, 5, 6), SettingsUiContract.inspect(bad))
        val good =
            """
            package app.logdate.feature.core.settings.ui
            fun Example() {
                MaterialCard { Text("a") }
                SettingsSummaryCard { Text("b") }
                SettingsHeroCard(title = "c")
            }
            """.trimIndent()
        assertTrue(SettingsUiContract.inspect(good).isEmpty())
    }

    @Test
    fun `passive SimpleSettingsItem and SettingsRow are rejected in settings`() {
        val bad =
            """
            package app.logdate.feature.core.settings.ui
            fun Example() {
                SimpleSettingsItem(title = "Info", description = "Detail", action = {})
                SimpleSettingsItem(title = "NullClick", description = null, onClick = null, action = {})
                SettingsRow(headlineContent = { Text("Passive") })
            }
            """.trimIndent()
        assertEquals(listOf(3, 4, 5), SettingsUiContract.inspect(bad))
        val good =
            """
            package app.logdate.feature.core.settings.ui
            fun Example() {
                SimpleSettingsItem(title = "Open", description = "Go", onClick = open, action = {})
                SimpleSettingsItem(title = "Act", description = "Run") { Icon(Icons.Rounded.Refresh, null) }
                SettingsRow(
                    headlineContent = { Text("Tap") },
                    modifier = Modifier.clickableButton(onClick = open),
                )
                SettingsRow(
                    headlineContent = { Text("Time") },
                    trailingContent = { TextButton(onClick = pick) { Text("8:00") } },
                )
            }
            """.trimIndent()
        assertTrue(SettingsUiContract.inspect(good).isEmpty())
    }

    @Test
    fun `raw Scaffold and TopAppBar are rejected in settings`() {
        val bad =
            """
            package app.logdate.feature.core.settings.ui
            fun Example() {
                Scaffold(topBar = { TopAppBar(title = { Text("Title") }) }) {}
                LargeTopAppBar(title = { Text("Large") })
                LargeFlexibleTopAppBar(title = { Text("Flex") })
            }
            """.trimIndent()
        assertEquals(listOf(3, 4, 5), SettingsUiContract.inspect(bad))
        val good =
            """
            package app.logdate.feature.core.settings.ui
            fun Example() {
                SettingsScaffold(title = "Title", onBack = back) {}
                StepScaffold(title = "Wizard") {}
            }
            """.trimIndent()
        assertTrue(SettingsUiContract.inspect(good).isEmpty())
    }

    @Test
    fun `WatchSetupContent hardware wizard is allowlisted from v2 rules`() {
        val source =
            """
            package app.logdate.feature.core.settings.ui.watch.v2
            fun WatchSetupContent() {
                Scaffold(topBar = { TopAppBar(title = { Text("Pair", style = MaterialTheme.typography.titleSmall) }) }) {
                    Column(modifier = Modifier.padding(16.dp)) {}
                }
            }
            """.trimIndent()
        assertTrue(SettingsUiContract.inspect(source, "WatchSetupContent.kt").isEmpty())
    }
}
