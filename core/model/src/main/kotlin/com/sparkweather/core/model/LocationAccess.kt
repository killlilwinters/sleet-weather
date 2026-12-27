package com.sparkweather.core.model

/** Whether Spark may know where the phone is, and if not, what can be done about it. */
enum class LocationAccess {
    ON,

    /** Nobody has been asked on this phone yet: Android's question is about to come up. */
    UNASKED,

    /** Refused, turned off, or given "only this time" and over. Android asks again when told to. */
    OFF,

    /** Off, and Android no longer asks: only its own settings can turn it on. */
    BLOCKED;

    /** Whether there is a "My Location", if only one that is still being looked for. */
    val hasPlace: Boolean get() = this == ON || this == UNASKED
}

/** What Android says at this moment. [showsRationale] is true after exactly one refusal. */
data class LocationPermission(val isGranted: Boolean, val showsRationale: Boolean)

/** What Android does not tell, and Spark has to remember. */
data class LocationAnswers(
    val wasAsked: Boolean = false,
    /** By the switch in Spark's settings. An app cannot hand a permission back, so this overrules it. */
    val isTurnedOff: Boolean = false,
    /** Android has answered in the user's place. */
    val isBlocked: Boolean = false
) {
    /** Without what [permission] shows to be over. */
    fun upToDate(permission: LocationPermission): LocationAnswers = LocationAnswers(
        wasAsked = wasAsked || isTurnedOff || permission.isGranted || permission.showsRationale,
        // Taken away in Android's settings: giving it back there turns Spark's switch on again
        isTurnedOff = isTurnedOff && permission.isGranted,
        isBlocked = isBlocked && !permission.isGranted && !permission.showsRationale
    )

    /**
     * After a question that took [tookMs], with what Android said [before] and [after] it.
     *
     * | before    | after     | time    |                                                          |
     * |-----------|-----------|---------|----------------------------------------------------------|
     * | any       | granted   | any     | allowed                                                  |
     * | any       | rationale | any     | refused once, or dismissed after that                    |
     * | rationale | nothing   | any     | refused twice: Android asks no more                      |
     * | nothing   | nothing   | at once | nobody saw a question: refused for good, or not allowed  |
     * | nothing   | nothing   | longer  | dismissed without an answer                              |
     */
    fun answered(before: LocationPermission, after: LocationPermission, tookMs: Long): LocationAnswers = LocationAnswers(
        wasAsked = true,
        isBlocked = !after.isGranted && !after.showsRationale && (before.showsRationale || tookMs < SEEN_MS)
    )

    companion object {
        /** After a version of Spark that remembered nothing: where it [wasLocated] somebody has said yes once. */
        fun ofOlderVersion(wasLocated: Boolean) = LocationAnswers(wasAsked = wasLocated)

        /**
         * Nobody waits for a question to appear and dismisses it faster. To refuse without one takes
         * Android 0.2 to 0.4 seconds on a phone of 2018.
         */
        const val SEEN_MS = 800L
    }
}

/** Expects [answers] that are [LocationAnswers.upToDate]. */
fun locationAccess(permission: LocationPermission, answers: LocationAnswers): LocationAccess = when {
    permission.isGranted -> if (answers.isTurnedOff) LocationAccess.OFF else LocationAccess.ON
    answers.isBlocked -> LocationAccess.BLOCKED
    answers.wasAsked -> LocationAccess.OFF
    else -> LocationAccess.UNASKED
}
