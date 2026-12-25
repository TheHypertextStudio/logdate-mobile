package app.logdate.client.datastore.featureflags

/**
 * A feature that can be turned on or off at runtime.
 *
 * Every commit lands on `main`, so a feature that is not ready for users has to be invisible to
 * them rather than parked on a branch. A flag is how that is done: the code ships, the flag stays
 * off, and turning it on is a decision rather than a merge.
 *
 * A flag is a temporary thing. Once a feature ships to everyone, its flag and every branch on it
 * should be deleted -- a flag that nobody will ever flip is just a second way to read a constant.
 *
 * @property key The preference key the flag is stored under. Changing it silently resets everyone
 *   who had already set the flag, so treat it as permanent once released.
 * @property defaultEnabled Whether the feature is on for someone who has never set it. Incomplete
 *   work defaults to `false`; a flag that exists only as a kill switch for shipped behavior
 *   defaults to `true`.
 * @property availableForLaunch Whether this release can turn the feature on at all. The store
 *   reports a flag without it as off whatever is saved, so the rest of the app follows the stored
 *   value and a flag becomes available by changing it here. [isAvailable] exposes it for the one
 *   case the stored value cannot decide: a feature whose own Settings page holds its switch.
 */
enum class FeatureFlag(
    val key: String,
    val defaultEnabled: Boolean,
    internal val availableForLaunch: Boolean = true,
) {
    /**
     * The media Library browsing experience.
     *
     * On by default for the first public Android release.
     */
    LIBRARY(key = "library_enabled", defaultEnabled = true),

    /** Opt-in Places and location-history browsing; independent of recording, sync, and Rewind maps. */
    PLACES_BETA(key = "places_beta_enabled", defaultEnabled = false),

    /** Immersive entry overview and block focus, with a legacy presentation rollback. */
    IMMERSIVE_ENTRY_EDITOR(key = "immersive_entry_editor_enabled", defaultEnabled = true),

    /** External identity sign-in; enable only after native journal acceptance. */
    BLUESKY_SIGN_IN(key = "bluesky_sign_in_enabled", defaultEnabled = false),

    /** Optional account authorization; enable only after connection lifecycle acceptance. */
    ATPROTO_CONNECTION(key = "atproto_connection_enabled", defaultEnabled = false),

    /**
     * Stop quiet phone recordings and preserve them as drafts.
     *
     * Off in shared code, because only Android phones record with Quiet Save. The Android phone app
     * turns it on by default through its build default, which a build can set to false to withdraw it.
     * The person's own Quiet Save setting in Voice notes stays separate from this rollout switch.
     */
    QUIET_SAVE(key = "quiet_save_available", defaultEnabled = false),

    /**
     * Automatic event detection and the Events surface.
     *
     * Deferred from the first public Android release, including for previously enabled devices.
     * Once offered, the Events pages stay reachable while detection is off.
     */
    EVENTS(key = "events_enabled", defaultEnabled = false, availableForLaunch = false),

    /**
     * The people directory and its review inbox, built on the device from entries and transcripts.
     *
     * Off by default and offered in Labs on Android. While it is off, Settings shows no People row
     * or category and the People routes close as soon as they open; the directory stays stored. An
     * installation that already stored this flag as on stays on.
     */
    PEOPLE(key = "people_enabled", defaultEnabled = false),

    /** Combine journal membership while retaining notes and media. */
    JOURNAL_MERGE(key = "journal_merge_enabled", defaultEnabled = true),

    /** Shared adaptive Home presentation; retain the preference as a presentation rollback switch. */
    HOME_WORKSPACE_V2(key = "home_workspace_v2_enabled", defaultEnabled = true),

    /** Retained internal encrypted-history sync compatibility preference; not the browsing opt-in. */
    HUMAN_LOCATION_HISTORY(key = "human_location_history_enabled", defaultEnabled = true),

    /**
     * New entry and Record voice tiles in Quick Settings.
     *
     * On by default since the tiles passed on Android 17 managed phones and tablets. While off, the
     * tile services stay disabled in the manifest, so the tiles do not appear in the tile picker.
     */
    QUICK_SETTINGS_TILES(key = "quick_settings_tiles_enabled", defaultEnabled = true),

    /**
     * Recording, export, restore, and sync shown as promoted Live Updates in the status bar and on the
     * lock screen. On by default since they passed on Android 17 managed devices; off keeps the plain
     * ongoing notifications.
     */
    LIVE_UPDATES(key = "live_updates_enabled", defaultEnabled = true),

    /** A floating recorder bubble that keeps a voice entry recording while another app is open; on by default. */
    RECORDING_BUBBLE(key = "recording_bubble_enabled", defaultEnabled = true),

    /**
     * LogDate's AppFunctions for on-device assistants: searching what the person shared while LogDate
     * is unlocked, and opening a new entry for the person to finish. Assistants never write entries.
     */
    APP_FUNCTIONS(key = "app_functions_enabled", defaultEnabled = false),

    /** What connected assistants may see and do in LogDate; unavailable until the full connection is accepted. */
    CONNECTED_ASSISTANTS(key = "connected_assistants_enabled", defaultEnabled = false, availableForLaunch = false),

    /** A capture-only widget for the lock screen and hub that never shows journal content; on by default. */
    LOCK_SCREEN_CAPTURE_WIDGET(key = "lock_screen_capture_widget_enabled", defaultEnabled = true),

    /** Write and Record actions on capture nudges, so an entry can be written from the notification; on by default. */
    NOTIFICATION_QUICK_REPLY(key = "notification_quick_reply_enabled", defaultEnabled = true),

    /** Android Handoff for the editor, so an unfinished entry continues on another Android device. */
    EDITOR_HANDOFF(key = "editor_handoff_enabled", defaultEnabled = false),

    /** Android-to-iOS system transfer; unavailable until signed provider delivery is accepted. */
    IOS_SYSTEM_TRANSFER(key = "ios_system_transfer_enabled", defaultEnabled = false, availableForLaunch = false),

    /**
     * The redesigned watch experience and its phone companion: the watch app, and the phone
     * screens that set up and manage the watch.
     *
     * Off by default while the redesign is built. Once it ships to everyone, delete this flag
     * together with every branch that reads it and the watch screens it replaces.
     */
    WATCH_EXPERIENCE_V2(key = "watch_experience_v2_enabled", defaultEnabled = false),

    /**
     * Activity awareness: the phone and the watch notice when someone is moving, in a vehicle or
     * asleep. Reminders wait while an activity is under way, and the end of one can be the day's
     * reminder.
     *
     * Off by default while it is built. The phone mirrors it to the watch.
     */
    ACTIVITY_AWARENESS(key = "activity_awareness_enabled", defaultEnabled = false),

    /**
     * Sync through the account's sealed personal space, as LogDate schema records, instead of the
     * per-kind sync endpoints.
     *
     * A device only uses the personal space when the server offers it and the account is stored
     * there.
     */
    PERSONAL_SPACE(key = "personal_space_enabled", defaultEnabled = true),

    /**
     * Move an existing journal from the per-kind sync endpoints into the account's sealed personal
     * space, from this device, once it has synced everything; and show the move in Data settings.
     *
     * It takes effect only together with [PERSONAL_SPACE], since a moved journal syncs through its
     * personal space, and only on a server that offers the move.
     */
    PERSONAL_SPACE_MIGRATION(key = "personal_space_migration_enabled", defaultEnabled = true),

    /**
     * Confirming the recovery phrase also registers a key derived from it on the account's identity,
     * so the phrase can move the account to another server. It is offered only when the connected
     * server supports it and this device can confirm with a passkey.
     */
    IDENTITY_RECOVERY_KEY(key = "identity_recovery_key_enabled", defaultEnabled = true),

    /**
     * The adaptive search presentation: results shaped by content type, a preview beside the list on
     * larger windows, and narrowing by year, person, place and type with counts.
     *
     * Off by default while it is built. The flag changes presentation only; search data, narrowing
     * and counts never depend on it. Once it ships to everyone, delete this flag together with the
     * previous search presentation.
     */
    ADAPTIVE_SEARCH(key = "adaptive_search_enabled", defaultEnabled = false),

    /**
     * The LogDate Cloud plan in Account settings: the plan and storage an account has, and buying,
     * changing and cancelling a plan where the server sells one.
     *
     * Off by default until the screen has been tried against a server that sells plans. It only
     * ever offers what the connected server says it can do, so on a server that sells nothing it
     * shows the plan and nothing to buy.
     */
    CLOUD_PLANS(key = "cloud_plans_enabled", defaultEnabled = false),

    /**
     * A page per kind of stored thing (photos, videos, recordings, written entries) that lists them
     * largest first and deletes several at once, opened from the Storage screen behind
     * [CLOUD_PLANS].
     *
     * Off by default until it has been used on a real library. While it is off, the Storage screen
     * opens the Library and search instead.
     */
    STORAGE_CLEANUP(key = "storage_cleanup_enabled", defaultEnabled = false),

    /**
     * A second copy of the journal key in Google Block Store, next to the Auto Backup copy, so the
     * key survives a lost phone even when app data is over Auto Backup's 25 MB quota or the app
     * was reinstalled before a backup ran.
     *
     * Off until a restore onto a Managed Device signed into a Google account has been verified.
     */
    PLATFORM_KEY_BACKUP(key = "platform_key_backup_enabled", defaultEnabled = false),

    /**
     * Making stickers from photos.
     *
     * Off by default until the sticker maker passes acceptance. The flag decides only what is shown:
     * stickers already saved stay on the device and in exports whatever it says.
     */
    STICKERS(key = "stickers_enabled", defaultEnabled = false),

    /**
     * Making carousels and postcards: "Make a carousel" on a day, and a carousel of the year in Rewind.
     *
     * Off by default until the saved images have been posted from a real phone, and offered in Labs on
     * Android. The flag only hides the
     * ways in. Carousels made while it was on stay stored and still open from search.
     */
    CANVAS_EDITOR(key = "canvas_editor_enabled", defaultEnabled = false),

    /**
     * Printing and mailing things made in LogDate, beginning with postcards: "Print postcard" on a photo,
     * "Mail a postcard" on a finished postcard, and Orders in the account menu.
     *
     * Off by default while orders go to a test printer, which prints, mails and charges nothing. The flag
     * only hides the ways in, so test orders are still there when it is turned back on.
     */
    PRINTING(key = "printing_enabled", defaultEnabled = false),
    ;

    /**
     * Whether this release offers the feature at all, whether or not it is turned on.
     *
     * Settings keeps a feature's page reachable on this when the page itself holds the feature's
     * switch, as Events does, so turning the feature off there leaves a way to turn it back on.
     */
    val isAvailable: Boolean
        get() = availableForLaunch

    /** Whether a person can turn this feature on themselves: this release has it, and it starts off. */
    val isOptIn: Boolean
        get() = availableForLaunch && !defaultEnabled
}
