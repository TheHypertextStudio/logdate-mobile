package app.logdate.benchmark.wear

import android.content.Intent
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File

internal object WearBenchmarkConfig {
    const val PACKAGE_NAME = "studio.hypertext.logdate"

    /** Route names the watch's tiles send; see `WearLaunchRequest.parse`. */
    const val MOMENTS_ROUTE = "timeline"
    const val MEMORIES_ROUTE = "memories"

    val momentsScreen: BySelector = By.text("Last 7 days")
    val memoriesScreen: BySelector = By.text("No memories to revisit yet")

    private const val MAIN_ACTIVITY = "app.logdate.wear.presentation.MainActivity"
    private const val ROUTE_EXTRA = "tile_route"
    private const val SCREEN_TIMEOUT_MS = 30_000L
    private const val POLL_MS = 500L
    private const val MAX_SCROLLS = 6
    private const val SCROLL_STEPS = 20
    private const val MAX_REST_CHECKS = 20
    private const val REST_CHECK_MS = 150L
    private const val IMAGE_CPU_COUNT = 4
    private const val ADDITIONAL_OUTPUT_ARGUMENT = "additionalTestOutputDir"

    private val firstRunScreen = By.text("Welcome to LogDate")
    private val notNowButton = By.text("Not now")
    private val addButton = By.desc("Add")
    private val captureSheet = By.text("Write")

    /** Today's day summary, or the buttons under it when the watch opens further down the list. */
    private val todayScreen = listOf(By.text("No moments today"), By.desc("Record"), addButton)

    private val compilerCpuProperties =
        listOf("dalvik.vm.dex2oat-cpu-set", "dalvik.vm.background-dex2oat-cpu-set")

    /**
     * Lets the emulator compile the app when it has fewer than four processors.
     *
     * The Wear OS image tells Android's compiler to use processors 2 and 3. Gradle gives the emulator
     * half of the computer's processors, so on a four-processor GitHub runner those two don't exist
     * and every compile fails.
     */
    fun fitCompilerToEmulator() {
        val processors = Runtime.getRuntime().availableProcessors()
        if (processors >= IMAGE_CPU_COUNT) return
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val available = (0 until processors).joinToString(",")
        compilerCpuProperties.forEach { property ->
            device.executeShellCommand("su 0 setprop $property $available")
            val actual = device.executeShellCommand("getprop $property").trim()
            check(actual == available) { "Could not set $property to $available; it is '$actual'" }
        }
    }

    fun MacrobenchmarkScope.startFromLauncher() {
        startActivityAndWait(
            Intent(Intent.ACTION_MAIN).apply {
                setClassName(PACKAGE_NAME, MAIN_ACTIVITY)
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            },
        )
    }

    /** Opens the app on the screen [route] names, the way a tap on a tile does. */
    fun MacrobenchmarkScope.startFromTile(route: String) {
        startActivityAndWait(
            Intent(Intent.ACTION_MAIN).apply {
                setClassName(PACKAGE_NAME, MAIN_ACTIVITY)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(ROUTE_EXTRA, route)
            },
        )
    }

    /** Waits for Today, leaving the first run with Not now when a new install shows it. */
    fun MacrobenchmarkScope.waitForToday() {
        val deadline = System.currentTimeMillis() + SCREEN_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (todayScreen.any(device::hasObject)) return
            // The title scrolls away with the page, so a repeated tap looks for the button itself.
            if (device.hasObject(notNowButton) || device.hasObject(firstRunScreen)) {
                scrollTo(notNowButton, "Not now").click()
            }
            Thread.sleep(POLL_MS)
        }
        fail("Today did not appear", "today-missing")
    }

    fun MacrobenchmarkScope.waitForScreen(
        screen: BySelector,
        name: String,
    ) {
        if (!device.wait(Until.hasObject(screen), SCREEN_TIMEOUT_MS)) fail("$name did not open", "$name-missing")
    }

    /** Opens the capture sheet from the Add button on Today, then goes back. */
    fun MacrobenchmarkScope.visitCaptureSheet() {
        scrollTo(addButton, "Add").click()
        waitForScreen(captureSheet, "capture-sheet")
        // Android ignores Back while a screen is still opening, so wait until Today is gone.
        if (!device.wait(Until.gone(addButton), SCREEN_TIMEOUT_MS)) fail("Today stayed on screen", "today-stayed")
        device.waitForIdle()
        device.pressBack()
        waitForToday()
    }

    /**
     * Scrolls until [target] is on screen and has stopped moving. A tap on a page that is still
     * gliding only stops the scroll and never reaches the button.
     */
    private fun MacrobenchmarkScope.scrollTo(
        target: BySelector,
        name: String,
    ): UiObject2 {
        repeat(MAX_SCROLLS) {
            findAtRest(target)?.let { return it }
            device.swipe(
                device.displayWidth / 2,
                (device.displayHeight * 0.7f).toInt(),
                device.displayWidth / 2,
                (device.displayHeight * 0.3f).toInt(),
                SCROLL_STEPS,
            )
            device.waitForIdle()
        }
        return findAtRest(target) ?: fail("$name is not on this screen", "button-missing")
    }

    private fun MacrobenchmarkScope.findAtRest(target: BySelector): UiObject2? {
        var previous = device.findObject(target)?.visibleBounds ?: return null
        repeat(MAX_REST_CHECKS) {
            Thread.sleep(REST_CHECK_MS)
            val current = device.findObject(target) ?: return null
            val bounds = current.visibleBounds
            if (bounds == previous) return current
            previous = bounds
        }
        return null
    }

    /**
     * Fails the journey after saving a screenshot and the window hierarchy where the managed device
     * collects test output, so a failure shows what was on screen.
     */
    private fun MacrobenchmarkScope.fail(
        message: String,
        evidence: String,
    ): Nothing {
        val directory = InstrumentationRegistry.getArguments().getString(ADDITIONAL_OUTPUT_ARGUMENT)?.let(::File)
        if (directory != null) {
            directory.mkdirs()
            device.takeScreenshot(File(directory, "$evidence.png"))
            File(directory, "$evidence.xml").outputStream().use { device.dumpWindowHierarchy(it) }
        }
        error("$message; the screen is saved as $evidence")
    }
}
