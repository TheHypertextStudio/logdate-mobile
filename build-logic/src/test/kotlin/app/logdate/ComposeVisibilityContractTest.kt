package app.logdate

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ComposeVisibilityContractTest {
    private fun rules(source: String) = ComposeVisibilityContract.inspect(source).map { it.rule }

    @Test
    fun bareToggleIsBanned() {
        assertEquals(listOf("branch-visibility"), rules("@Composable fun A(shown: Boolean) { if (shown) { Banner() } }"))
    }

    @Test
    fun nullableLetIsBanned() {
        assertEquals(listOf("branch-visibility"), rules("@Composable fun A(error: String?) { error?.let { ErrorRow(it) } }"))
    }

    @Test
    fun swapsAreBanned() {
        assertEquals(listOf("branch-swap"), rules("@Composable fun A(loading: Boolean) { if (loading) Spinner() else Content() }"))
        assertEquals(
            listOf("branch-swap"),
            rules("@Composable fun A(state: S) { when (state) { is S.A -> First(); is S.B -> Second() } }"),
        )
    }

    @Test
    fun presenceAndSwapsOnTheirOwnStatePass() {
        assertTrue(rules("@Composable fun A(shown: Boolean) { Presence(visible = shown) { Banner() } }").isEmpty())
        assertTrue(rules("@Composable fun A(on: Boolean) { ContentSwap(on) { s -> if (s) On() else Off() } }").isEmpty())
        assertTrue(rules("@Composable fun A(on: Boolean) { AnimatedContent(on) { s -> if (s) On() else Off() } }").isEmpty())
        assertTrue(rules("@Composable fun A(on: Boolean) { ControlSurface(on) { s -> if (s) On() else Off() } }").isEmpty())
        assertTrue(rules("@Composable fun A(on: Boolean) { ScreensAroundSlides(on) { s -> if (s) On() else Off() } }").isEmpty())
    }

    @Test
    fun valuesAndNonUiBranchesPass() {
        assertTrue(rules("@Composable fun A(big: Boolean) { val shape = remember { if (big) Large() else Small() }; Box(shape) }").isEmpty())
        assertTrue(rules("@Composable fun A(big: Boolean) { Icon(if (big) Large() else Small()) }").isEmpty())
        assertTrue(rules("@Composable fun A(on: Boolean) { if (on) LaunchedEffect(Unit) { work() } }").isEmpty())
        assertTrue(rules("@Composable fun A(on: Boolean) { if (on) BackHandler { close() } }").isEmpty())
        assertTrue(rules("@Composable fun A(on: Boolean) { if (on) Napier.d(\"x\") }").isEmpty())
        assertTrue(rules("fun shape(big: Boolean) = when { big -> RoundedCornerShape(24.dp); else -> CircleShape }").isEmpty())
    }

    @Test
    fun windowsKeepPlainBranches() {
        assertTrue(rules("@Composable fun A(open: Boolean) { if (open) AlertDialog(onDismissRequest = {}) }").isEmpty())
        val source =
            """
            @Composable fun ConfirmDelete(onDismiss: () -> Unit) { val title = stringResource(x); AlertDialog(onDismiss) }
            @Composable fun A(open: Boolean) { if (open) { ConfirmDelete {} } }
            """.trimIndent()
        assertTrue(rules(source).isEmpty())
    }

    @Test
    fun staticBranchesAreCountedNotFlagged() {
        val report =
            ComposeVisibilityContract.withParser {
                ComposeVisibilityContract.inspect(
                    it,
                    "@Composable fun A(onDelete: (() -> Unit)?) { @StaticBranch(StaticBranchReason.OptionalSlot) if (onDelete != null) Delete() }",
                )
            }
        assertTrue(report.findings.isEmpty())
        assertEquals(listOf("OptionalSlot"), report.exemptions.map { it.rule })
    }

    @Test
    fun previewsAreIgnored() {
        assertTrue(rules("@Preview @Composable fun APreview(shown: Boolean) { if (shown) Banner() }").isEmpty())
    }

    @Test
    fun spacedRowsAndColumnsAroundPresenceNeedPresenceArrangement() {
        assertEquals(
            listOf("spaced-presence"),
            rules("@Composable fun A(shown: Boolean) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Title(); Presence(shown) { Banner() } } }"),
        )
        assertTrue(
            rules(
                "@Composable fun A(shown: Boolean) { Column(verticalArrangement = PresenceArrangement.spacedBy(8.dp)) { Title(); Presence(shown) { Banner() } } }",
            ).isEmpty(),
        )
        assertTrue(rules("@Composable fun A() { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Title(); Body() } }").isEmpty())
    }

    @Test
    fun earlyReturnsThatSkipUiAreBanned() {
        assertEquals(
            listOf("early-return"),
            rules("@Composable fun AScreen(vm: Vm) { val state by vm.state.collectAsState(); val loaded = state ?: return; Content(loaded) }"),
        )
        assertEquals(
            listOf("early-return"),
            rules("fun EntryProviderScope<NavKey>.a() { taggedEntry<R> { route -> val id = load(); if (id != route.id) return@taggedEntry; Screen(id) } }"),
        )
        assertEquals(
            listOf("early-return"),
            rules("fun EntryProviderScope<NavKey>.a() { entry<R> { route -> if (route.id == null) return@entry; Screen(route.id) } }"),
        )
    }

    @Test
    fun returnsThatLeaveWorkOrDrawNothingAfterPass() {
        assertTrue(rules("@Composable fun A(id: Id?) { LaunchedEffect(id) { if (id == null) return@LaunchedEffect; load(id) }; Content() }").isEmpty())
        assertTrue(rules("fun parse(text: String): Int? { if (text.isEmpty()) return null; return text.toInt() }").isEmpty())
        assertTrue(rules("@Composable fun AScreen(id: Id?) { Content(); if (id == null) return; track(id) }").isEmpty())
        assertTrue(rules("@Composable fun A(on: Boolean): Color { if (on) return Red; return Blue }").isEmpty())
        assertTrue(rules("@Composable fun OptionalRow(label: String?) { if (label == null) return; Text(label) }").isEmpty())
        assertEquals(listOf("early-return"), rules("@Composable fun JournalRoute(id: Id?) { if (id == null) return; Journal(id) }"))
        assertTrue(
            rules("@Composable fun AScreen(slot: (() -> Unit)?) { @StaticBranch(StaticBranchReason.OptionalSlot) if (slot == null) return; Slot(slot) }").isEmpty(),
        )
    }
}
