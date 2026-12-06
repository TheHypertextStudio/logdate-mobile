package app.logdate.ui.motion

/**
 * Marks a branch that chooses UI once, from inputs that cannot change while it is on screen, so there is no
 * transition to animate. `checkComposeVisibilityContract` accepts a bare `if`, `when`, or `?.let` that emits UI
 * only under this annotation, and `config/compose/static-branch-budget.txt` caps how many each reason may have.
 *
 * Anything driven by state, data, user input, or loading belongs in [Presence] or [ContentSwap] instead.
 */
@Target(AnnotationTarget.EXPRESSION)
@Retention(AnnotationRetention.SOURCE)
annotation class StaticBranch(
    val reason: StaticBranchReason,
)

enum class StaticBranchReason {
    /** An optional slot or callback parameter whose presence the caller fixes, such as `onDelete != null`. */
    OptionalSlot,

    /** A platform, build, or device capability, such as an OS version or whether a camera exists. */
    Platform,

    /** Preview and inspection mode, which never change at runtime. */
    Inspection,

    /** Navigation graph and route registration, where the navigator owns the transition. */
    Navigation,

    /**
     * Window or panel structure, such as a posture or a pane count. The whole layout re-flows on that change,
     * and the shared workspace composition owns that motion.
     */
    LayoutStructure,
}
