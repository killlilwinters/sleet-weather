package com.sleetweather.core.model

/** Whether Sleet may know where the phone is, and if not, what can be done about it. */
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

/** What Android does not tell, and Sleet has to remember. */
data class LocationAnswers(
    val wasAsked: Boolean = false,
    /** By the switch in Sleet's settings. An app cannot hand a permission back, so this overrules it. */
    val isTurnedOff: Boolean = false,
    /** Android has answered in the user's place. */
    val isBlocked: Boolean = false
) {
    /** Without what [permission] shows to be over. */
    fun upToDate(permission: LocationPermission): LocationAnswers = LocationAnswers(
        wasAsked = wasAsked || isTurnedOff || permission.isGranted || permission.showsRationale,
        // Taken away in Android's settings: giving it back there turns Sleet's switch on again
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
        /** After a version of Sleet that remembered nothing: where it [wasLocated] somebody has said yes once. */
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

/**
 * Whether to show the one-time background location explanation when the app opens, for users who
 * already placed a "My Location" widget before background location was granted. Never fires on a
 * first start alongside Android's initial location prompt, and never in a build without the permission.
 */
fun shouldPromptBackgroundLocationOnOpen(
    isDeclaredInBuild: Boolean,
    hasMyLocationWidget: Boolean,
    locationAccess: LocationAccess,
    hasBackgroundPermission: Boolean,
    wasAlreadyPrompted: Boolean,
    askedForegroundThisStart: Boolean
): Boolean =
    isDeclaredInBuild &&
        hasMyLocationWidget &&
        locationAccess == LocationAccess.ON &&
        !hasBackgroundPermission &&
        !wasAlreadyPrompted &&
        !askedForegroundThisStart

/**
 * Whether Settings > Location shows the line and button for background widget location. Shown only
 * while a My Location widget is placed, location is on in Sleet, the build declares the permission,
 * and it has not been granted yet.
 */
fun shouldShowBackgroundLocationInSettings(
    isDeclaredInBuild: Boolean,
    hasMyLocationWidget: Boolean,
    locationAccess: LocationAccess,
    hasBackgroundPermission: Boolean
): Boolean =
    isDeclaredInBuild &&
        hasMyLocationWidget &&
        locationAccess == LocationAccess.ON &&
        !hasBackgroundPermission

/**
 * Whether the passive background location watch should be registered with Android's LocationManager.
 * Active only while a My Location widget is placed, location is on in Sleet and on the phone, and
 * both foreground and background permissions are declared and granted.
 */
fun shouldWatchBackgroundLocation(
    isDeclaredInBuild: Boolean,
    hasMyLocationWidget: Boolean,
    isLocationOnInSleet: Boolean,
    hasForegroundPermission: Boolean,
    hasBackgroundPermission: Boolean,
    isPhoneLocating: Boolean
): Boolean =
    isDeclaredInBuild &&
        hasMyLocationWidget &&
        isLocationOnInSleet &&
        hasForegroundPermission &&
        hasBackgroundPermission &&
        isPhoneLocating

/** Whether WidgetSetupScreen should ask for background location when [isMyLocationSelected]. */
fun shouldAskBackgroundInWidgetSetup(
    isDeclaredInBuild: Boolean,
    isMyLocationSelected: Boolean,
    hasBackgroundPermission: Boolean
): Boolean =
    isDeclaredInBuild && isMyLocationSelected && !hasBackgroundPermission
