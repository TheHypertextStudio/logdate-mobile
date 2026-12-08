package app.logdate.wear.v2.firstrun

/** Where the first run stands. It opens on [Welcome] and ends when the person leaves [Phone]. */
sealed interface FirstRunState {
    data object Welcome : FirstRunState

    data class Phone(
        val step: PhoneStep,
    ) : FirstRunState

    data object Finished : FirstRunState
}

/** What the phone step shows. Every wait ends by its deadline in a step that says what to do. */
sealed interface PhoneStep {
    /** Looking for the paired phone, for at most [FirstRunViewModel.LOOKUP_DEADLINE]. */
    data object Looking : PhoneStep

    /** The phone has LogDate and is linking this watch, for at most [FirstRunViewModel.LINK_DEADLINE]. */
    data object Linking : PhoneStep

    /** Linked. [returning] when the phone linked this watch to an account the person already has. */
    data class Linked(
        val returning: Boolean,
    ) : PhoneStep

    /** The nearby Android phone doesn't have LogDate. */
    data class GetApp(
        val nodeId: String,
    ) : PhoneStep

    /** The Play listing opened on the phone; the step moves on by itself once LogDate is there. */
    data object Installing : PhoneStep

    /** Opening the Play listing on the phone failed. */
    data class GetAppFailed(
        val nodeId: String,
    ) : PhoneStep

    data object BluetoothOff : PhoneStep

    /** No phone answered before the deadline. */
    data object NotFound : PhoneStep

    /** The phone has LogDate but didn't link this watch before the deadline. */
    data object LinkFailed : PhoneStep

    /** The watch is paired with an iPhone. */
    data object Unsupported : PhoneStep
}
