package app.logdate.benchmark.phone

import android.content.Intent
import android.net.Uri
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File

internal object PhoneBenchmarkConfig {
    const val PACKAGE_NAME = "studio.hypertext.logdate"
    private const val MAIN_ACTIVITY = "app.logdate.client.MainActivity"
    private const val ONBOARDING_FIXTURE_EXTRA = "app.logdate.client.testing.onboarding.FIXTURE"
    private const val DEFAULT_WAIT_TIMEOUT_MS = 5_000L
    private const val SEARCH_BUTTON_ACCESSIBILITY = "logdate_home_search"
    private const val SEARCH_FIELD_ACCESSIBILITY = "search_screen_input"
    private const val NEW_ENTRY_ACCESSIBILITY = "logdate_home_new_entry"
    private const val EDITOR_TEXT_INPUT_ACCESSIBILITY = "editor_text_input"
    private const val EDITOR_SAVE_ACCESSIBILITY = "editor_save_button"
    private const val ONBOARDING_START_ACCESSIBILITY = "onboarding_start_get_started"
    private const val SEARCH_RESULT_TIMEOUT_MS = 5_000L
    private const val AMBIENT_PROMPT_TARGET_EXTRA = "ambient_prompt_target"
    private const val AMBIENT_PROMPT_NEW_ENTRY = "new_entry"
    private const val HOME_SEARCH_HINT = "Search your memories"
    private const val HOME_AFTER_BACK_TIMEOUT_MS = 30_000L
    private const val DIALOG_POLL_MS = 1_000L
    private const val KEYBOARD_REQUEST_WAIT_MS = 8_000L
    private const val KEYBOARD_DRAW_WAIT_MS = 30_000L
    private const val KEYBOARD_POLL_MS = 250L
    private const val KEYBOARD_HIDE_WAIT_MS = 10_000L
    private const val KEYBOARD_CLOSE_ATTEMPTS = 2
    private const val EDITOR_WRITE_TOOL = "Write"
    private const val EDITOR_READY_TIMEOUT_MS = 45_000L
    private const val EDITOR_STABLE_MS = 1_500L
    private const val APP_NAME = "LogDate"
    private const val SYSTEM_DIALOG_TIMEOUT_MS = 5_000L
    private const val ADDITIONAL_OUTPUT_ARGUMENT = "additionalTestOutputDir"
    private const val PROCESS_TERMINATION_TIMEOUT_MS = 2_000L
    private const val STOP_ATTEMPTS = 5
    private const val STOPPED_SETTLE_MS = 1_500L
    private const val EDITOR_ENTRY_TILE_X_DIVISOR = 4
    private const val EDITOR_ENTRY_TILE_Y_PERCENT = 40

    fun MacrobenchmarkScope.startFromLauncher(fixture: String? = null) {
        startActivityAndWait(
            Intent(Intent.ACTION_MAIN).apply {
                setClassName(PACKAGE_NAME, MAIN_ACTIVITY)
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                if (fixture != null) {
                    putExtra(ONBOARDING_FIXTURE_EXTRA, fixture)
                }
            },
        )
    }

    fun MacrobenchmarkScope.startFromDeepLink(fixture: String? = null) {
        startActivityAndWait(
            Intent(Intent.ACTION_VIEW, Uri.parse("logdate://rewind")).apply {
                setPackage(PACKAGE_NAME)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
                if (fixture != null) {
                    putExtra(ONBOARDING_FIXTURE_EXTRA, fixture)
                }
            },
        )
    }

    /** Opens the editor on a fresh entry the way a capture notification does, with Home beneath it. */
    fun MacrobenchmarkScope.startEditorFromNotification(fixture: String) {
        startActivityAndWait(
            Intent(Intent.ACTION_MAIN).apply {
                setClassName(PACKAGE_NAME, MAIN_ACTIVITY)
                addCategory(Intent.CATEGORY_LAUNCHER)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(AMBIENT_PROMPT_TARGET_EXTRA, AMBIENT_PROMPT_NEW_ENTRY)
                putExtra(ONBOARDING_FIXTURE_EXTRA, fixture)
            },
        )
        device.waitForIdle()
        dismissEmulatorSystemDialog(device)
        check(!device.hasObject(By.text(HOME_SEARCH_HINT))) {
            val evidence = saveScreenEvidence(device, "home-instead-of-editor")
            "The notification intent opened Home instead of the editor; screen saved as $evidence"
        }
        settleEditorOnEntry()
    }

    /**
     * Waits until the new entry is ready and the keyboard is down. The entry is untouched, so one
     * Back leaves it from writing or from the entry alike; the back arrow leaves too, so this never
     * taps it.
     */
    private fun MacrobenchmarkScope.settleEditorOnEntry() {
        check(waitPastSystemDialogs(By.desc(EDITOR_WRITE_TOOL).enabled(true), EDITOR_READY_TIMEOUT_MS)) {
            val evidence = saveScreenEvidence(device, "editor-not-ready")
            "The editor's capture tools never became ready; screen saved as $evidence"
        }
        closeKeyboard()
        check(!device.wait(Until.hasObject(By.text(HOME_SEARCH_HINT)), EDITOR_STABLE_MS)) {
            val evidence = saveScreenEvidence(device, "editor-left-while-settling")
            "Back meant for the keyboard left the editor; screen saved as $evidence"
        }
        check(waitPastSystemDialogs(By.desc(EDITOR_WRITE_TOOL), DEFAULT_WAIT_TIMEOUT_MS)) {
            "The editor never settled on the entry; screen saved as ${saveScreenEvidence(device, "editor-not-on-entry")}"
        }
    }

    /** Waits for Home's search bar after a launch, answering emulator dialogs that cover it. */
    fun MacrobenchmarkScope.waitForHome() {
        check(waitPastSystemDialogs(By.text(HOME_SEARCH_HINT), HOME_AFTER_BACK_TIMEOUT_MS)) {
            "Home did not appear; screen saved as ${saveScreenEvidence(device, "home-missing")}"
        }
    }

    /** Waits for [target], answering emulator dialogs that cover it. Returns false when it never appears. */
    private fun MacrobenchmarkScope.waitPastSystemDialogs(
        target: BySelector,
        timeoutMs: Long,
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (device.wait(Until.hasObject(target), DIALOG_POLL_MS)) return true
            dismissEmulatorSystemDialog(device)
        }
        return false
    }

    /** Opens unified search from Home's search bar and returns to Home. */
    fun MacrobenchmarkScope.visitSearchFromHomeBar() {
        device.findObject(By.text(HOME_SEARCH_HINT))?.click() ?: error("Home's search bar is missing")
        check(device.wait(Until.gone(By.text(HOME_SEARCH_HINT)), DEFAULT_WAIT_TIMEOUT_MS)) {
            "Search did not open; screen saved as ${saveScreenEvidence(device, "search-missing")}"
        }
        device.waitForIdle()
        while (!device.hasObject(By.text(HOME_SEARCH_HINT))) {
            device.pressBack()
            if (device.wait(Until.hasObject(By.text(HOME_SEARCH_HINT)), DEFAULT_WAIT_TIMEOUT_MS)) break
            check(device.currentPackageName == PACKAGE_NAME) { "Back from search left the app" }
        }
    }

    /**
     * Presses Back once and waits for Home's search bar. [startEditorFromNotification] has already
     * closed the keyboard, and Back leaves an untouched entry in one press.
     */
    fun MacrobenchmarkScope.leaveEditorForHome() {
        dismissEmulatorSystemDialog(device)
        device.pressBack()
        check(waitPastSystemDialogs(By.text(HOME_SEARCH_HINT), HOME_AFTER_BACK_TIMEOUT_MS)) {
            val evidence = saveScreenEvidence(device, "home-missing-after-back")
            "Home did not appear within ${HOME_AFTER_BACK_TIMEOUT_MS}ms of Back from the editor; screen saved as $evidence"
        }
    }

    /**
     * Closes the soft keyboard the editor may focus on open. Android can report the keyboard as
     * open seconds before a slow emulator draws it, and Back pressed in between leaves the editor
     * instead, so this waits until the keyboard is on screen.
     */
    private fun MacrobenchmarkScope.closeKeyboard() {
        if (!waitUntil(KEYBOARD_REQUEST_WAIT_MS) { isKeyboardRequested() }) return
        val keyboard = By.pkg(keyboardPackage())
        check(waitPastSystemDialogs(keyboard, KEYBOARD_DRAW_WAIT_MS)) {
            "The keyboard never appeared; screen saved as ${saveScreenEvidence(device, "keyboard-missing")}"
        }
        repeat(KEYBOARD_CLOSE_ATTEMPTS) {
            dismissEmulatorSystemDialog(device)
            device.pressBack()
            if (waitUntil(KEYBOARD_HIDE_WAIT_MS) { !isKeyboardRequested() && !device.hasObject(keyboard) }) return
        }
        error("The keyboard stayed open; screen saved as ${saveScreenEvidence(device, "keyboard-open")}")
    }

    private inline fun waitUntil(
        timeoutMs: Long,
        condition: () -> Boolean,
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) return false
            Thread.sleep(KEYBOARD_POLL_MS)
        }
        return true
    }

    private fun MacrobenchmarkScope.isKeyboardRequested(): Boolean =
        device.executeShellCommand("dumpsys input_method").lineSequence().any { "mInputShown=true" in it }

    private fun MacrobenchmarkScope.keyboardPackage(): String =
        device.executeShellCommand("settings get secure default_input_method").trim().substringBefore('/')

    /**
     * Answers "Wait" on a hosted emulator's own "System UI isn't responding"-style dialog, which
     * otherwise takes the Back presses meant for LogDate. A dialog about LogDate itself stays up, so
     * an app hang still fails the benchmark with the dialog on screen.
     */
    fun dismissEmulatorSystemDialog(device: UiDevice) {
        val title = device.findObject(By.pkg("android").res("android:id/alertTitle")) ?: return
        val text = title.text.orEmpty()
        if (text.contains(APP_NAME)) return
        val action =
            device.findObject(By.pkg("android").res("android:id/aerr_wait"))
                ?: device.findObject(By.pkg("android").res("android:id/aerr_close"))
                ?: return
        action.click()
        device.wait(Until.gone(By.pkg("android").res("android:id/alertTitle")), SYSTEM_DIALOG_TIMEOUT_MS)
    }

    /**
     * Saves a screenshot and the window hierarchy where the managed device collects additional test
     * output, and returns their base name, so a failed journey shows what was on screen.
     */
    fun saveScreenEvidence(
        device: UiDevice,
        name: String,
    ): String {
        val directory =
            InstrumentationRegistry.getArguments().getString(ADDITIONAL_OUTPUT_ARGUMENT)?.let(::File)
                ?: return "nowhere (no $ADDITIONAL_OUTPUT_ARGUMENT)"
        directory.mkdirs()
        val base = "$name-${System.currentTimeMillis()}"
        device.takeScreenshot(File(directory, "$base.png"))
        File(directory, "$base.xml").outputStream().use { device.dumpWindowHierarchy(it) }
        return base
    }

    fun MacrobenchmarkScope.openSearchFromHome() {
        val searchButton =
            device.wait(
                Until.findObject(By.descContains(SEARCH_BUTTON_ACCESSIBILITY)),
                DEFAULT_WAIT_TIMEOUT_MS,
            )
        check(searchButton != null) {
            "Home search action did not appear"
        }
        searchButton.click()
        check(
            device.wait(
                Until.hasObject(By.descContains(SEARCH_FIELD_ACCESSIBILITY)),
                DEFAULT_WAIT_TIMEOUT_MS,
            ),
        ) {
            "Search screen did not render"
        }
    }

    fun MacrobenchmarkScope.typeSearchQuery(query: String) {
        val searchField =
            device.wait(
                Until.findObject(By.descContains(SEARCH_FIELD_ACCESSIBILITY)),
                DEFAULT_WAIT_TIMEOUT_MS,
            )
        check(searchField != null) {
            "Search field did not appear"
        }
        searchField.click()
        searchField.setText(query)
        device.wait(
            Until.hasObject(By.textContains(query)),
            SEARCH_RESULT_TIMEOUT_MS,
        )
        device.waitForIdle()
    }

    fun MacrobenchmarkScope.openNewEntryFromHome() {
        val newEntryFab =
            device.wait(
                Until.findObject(By.descContains(NEW_ENTRY_ACCESSIBILITY)),
                DEFAULT_WAIT_TIMEOUT_MS,
            )
        check(newEntryFab != null) {
            "Home new-entry action did not appear"
        }
        newEntryFab.click()
        device.waitForIdle()
        if (!isEditorTextInputAvailable(DEFAULT_WAIT_TIMEOUT_MS)) {
            device.click(
                device.displayWidth / EDITOR_ENTRY_TILE_X_DIVISOR,
                (device.displayHeight * EDITOR_ENTRY_TILE_Y_PERCENT) / 100,
            )
            device.waitForIdle()
        }

        check(isEditorTextInputAvailable(DEFAULT_WAIT_TIMEOUT_MS)) { "Editor did not open" }
    }

    fun MacrobenchmarkScope.enterTextAndSaveDraft(text: String) {
        val editorField =
            device.wait(
                Until.findObject(By.descContains(EDITOR_TEXT_INPUT_ACCESSIBILITY)),
                DEFAULT_WAIT_TIMEOUT_MS,
            )
        check(editorField != null) {
            "Editor text input did not appear"
        }
        editorField.click()
        editorField.setText(text)
        device.waitForIdle()

        val saveButton =
            device.wait(
                Until.findObject(By.descContains(EDITOR_SAVE_ACCESSIBILITY)),
                DEFAULT_WAIT_TIMEOUT_MS,
            )
        check(saveButton != null) {
            "Editor save button did not appear"
        }
        saveButton.click()
        device.waitForIdle()
    }

    fun MacrobenchmarkScope.stopAppProcess() {
        stopAppProcess(device)
    }

    fun MacrobenchmarkScope.waitForFreshOnboardingStart() {
        check(
            device.wait(
                Until.findObject(By.descContains(ONBOARDING_START_ACCESSIBILITY)),
                DEFAULT_WAIT_TIMEOUT_MS,
            ) != null,
        ) {
            "Fresh onboarding did not reach the landing screen"
        }
    }

    /**
     * Force-stops the app until its process stays gone. Something on a hosted emulator can start
     * the process again within a second of a stop, and a cold start then refuses to measure.
     */
    fun MacrobenchmarkScope.stopAppUntilItStaysStopped() {
        repeat(STOP_ATTEMPTS) {
            device.executeShellCommand("am force-stop $PACKAGE_NAME")
            Thread.sleep(STOPPED_SETTLE_MS)
            if (device.executeShellCommand("pidof $PACKAGE_NAME").isBlank()) return
        }
        error("$PACKAGE_NAME kept restarting after force-stop")
    }

    fun stopAppProcess(device: UiDevice) {
        device.executeShellCommand("am force-stop $PACKAGE_NAME")
        check(
            device.wait(
                Until.gone(By.pkg(PACKAGE_NAME)),
                PROCESS_TERMINATION_TIMEOUT_MS,
            ),
        ) {
            "Package $PACKAGE_NAME was still running after force-stop"
        }
    }

    fun freshOnboardingFixtureJson(): String = fixtureJson(isOnboarded = false)

    fun onboardedHomeFixtureJson(): String = fixtureJson(isOnboarded = true)

    private fun fixtureJson(isOnboarded: Boolean): String =
        """
        {
          "isOnboarded": $isOnboarded,
          "entryMode": "FRESH",
          "hasPersonalIntro": false,
          "hasBirthday": false,
          "hasCloudAccount": false,
          "notificationsHandledOnThisDevice": false,
          "recommendationsEnabled": true,
          "locationTrackingEnabled": false,
          "sleepBasedDayBoundariesEnabled": false
        }
        """.trimIndent()

    private fun MacrobenchmarkScope.isEditorTextInputAvailable(timeoutMs: Long): Boolean =
        device.wait(
            Until.findObject(By.descContains(EDITOR_TEXT_INPUT_ACCESSIBILITY)),
            timeoutMs,
        ) != null
}
