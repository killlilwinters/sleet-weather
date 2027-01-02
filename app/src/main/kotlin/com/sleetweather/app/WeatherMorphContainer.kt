package com.sleetweather.app

import com.sleetweather.core.shaders.SkyRoom
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.CompositingStrategy as LayerStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.sleetweather.app.detail.DetailSheetState
import com.sleetweather.app.detail.KeepUp
import com.sleetweather.app.detail.drawnAboveSheet
import com.sleetweather.core.data.SearchResults
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.GeocodingResult
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.CitySkies
import com.sleetweather.core.shaders.HdrLight
import com.sleetweather.core.shaders.KeepCitySky
import com.sleetweather.core.shaders.LocalAccessibilityStyle
import com.sleetweather.core.shaders.LocalHdrLight
import com.sleetweather.core.shaders.PrecipitationWarmUp
import com.sleetweather.core.shaders.SkyHandover
import com.sleetweather.core.shaders.rememberCitySkies
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Card <-> fullscreen flight state.
 *
 * Every animated value is a plain float state that is written synchronously (by the finger while
 * pinching, by [FlightPath]s while settling) and read only from draw / graphicsLayer lambdas, so a
 * moving frame never recomposes or relayouts anything.
 */
@Stable
internal class WeatherTransitionState(
    initialCityId: String = DefaultLocations.MY_LOCATION_ID,
    /** Moves the page while that [isSheet]. All else here is for a flight. */
    val sheet: DetailSheetState
) {
    // Discrete state. Flips at most twice per transition.
    var isShowingLocations by mutableStateOf(false)
        private set
    var activeCityId by mutableStateOf(initialCityId)
        private set
    var isPinching by mutableStateOf(false)
        private set
    private var isUnderWay by mutableStateOf(false)

    /** True from the first pinch/flight frame until everything is in its place, and while a sheet is on its way. */
    val inMotion by derivedStateOf {
        when {
            !isSheet -> isUnderWay
            isShowingLocations -> sheet.hidden < 1f
            else -> sheet.hidden > 0f
        }
    }
    /** True after that, for as long as the city still gives a little and comes back, see [FlightSwell]. */
    var isSwelling by mutableStateOf(false)
        private set
    /** What would cost the motion its frames waits for this. Touches don't: they wait for nothing. */
    val isUnsettled: Boolean get() = inMotion || isSwelling

    val showLocationsLayer by derivedStateOf { isShowingLocations || inMotion }
    val showDetailLayer by derivedStateOf { !isShowingLocations || inMotion }

    /** True while the page lies under the list at no opacity, and nothing of it is on its way. */
    val isPageUnseen by derivedStateOf { isShowingLocations && !isUnsettled && !isSheet }

    /** Between [readySheet] and [openSheet]: its page is made, and nothing of it is on screen. */
    val isSheetWaiting: Boolean get() = isSheet && !showDetailLayer

    /** From the tap until the sheet lies still. What is under it needs no new layout until then. */
    val isSheetComing: Boolean get() = isSheet && (isSheetWaiting || !isShowingLocations && inMotion)

    /** On its way up or down, or under a finger that pulls it. Its sky stands still for that long. */
    val isSheetMoving: Boolean get() = isSheet && inMotion

    /** The sheet lies still over the list. Not while it is waiting: all of the list is on screen then. */
    val isListUnderSheet: Boolean get() = isSheet && !showLocationsLayer

    /** The list can be seen above an open sheet too. */
    val isListUncovered by derivedStateOf { showLocationsLayer || isSheet }

    /** 0 = fullscreen detail, 1 = settled in the city card. */
    var morphT by mutableFloatStateOf(0f)
        private set
    var pinchScale by mutableFloatStateOf(1f)
        private set
    var pinchOffsetX by mutableFloatStateOf(0f)
        private set
    var pinchOffsetY by mutableFloatStateOf(0f)
        private set
    var pinchRotationDeg by mutableFloatStateOf(0f)
        private set

    /** By what share of its size the city is larger than its pose, about its middle. */
    var swell by mutableFloatStateOf(0f)
        private set

    /** Reduce Motion: the list and the city cross-fade where they are, with nothing flying. */
    var reduceMotion = false

    /** True while such a cross-fade is running. */
    var isFading by mutableStateOf(false)
        private set

    /** The page is that of a [CityPreview]: it has no card, and comes up over the list like a sheet. */
    var isSheet by mutableStateOf(false)
        private set

    /** The list lies beside the page and not over it: nothing flies, and a sheet comes up over both. */
    var isBeside = false
        private set

    /** Then the page as it was, for behind a sheet: the sheet needs the pager for its own city. */
    var pagePicture by mutableStateOf<ImageBitmap?>(null)
        private set

    /** By [pagePicture], or by the sky alone where there is none, as after unfolding under a sheet. */
    var isPageCovered by mutableStateOf(false)
        private set
    var pictureAlpha by mutableFloatStateOf(1f)
        private set
    var takePicture: (suspend () -> ImageBitmap)? = null

    suspend fun freezePage() {
        if (!isBeside || isPageCovered) return
        pagePicture = takePicture?.invoke()
        coverPage()
    }

    private fun coverPage() {
        pictureAlpha = 1f
        isPageCovered = true
    }

    private fun uncoverPage() {
        pagePicture = null
        isPageCovered = false
    }

    /** The page is back, or another one is there. */
    suspend fun thawPage() {
        if (!isPageCovered) return
        try {
            animate(1f, 0f, animationSpec = tween(FADE_MS)) { value, _ -> pictureAlpha = value }
        } finally {
            uncoverPage()
        }
    }

    /**
     * The window has another form. Without a flight the list, or the page, is what it shows from this very
     * frame on. An open sheet stays, with the list under it where that is not beside the page.
     */
    fun changeForm(isBeside: Boolean, isList: Boolean) {
        this.isBeside = isBeside
        if (isSheet) {
            // The picture stays too, for when the window is unfolded again
            if (isBeside) coverPage()
            return
        }
        uncoverPage()
        isShowingLocations = isList
        land()
    }

    // Plain layout data: written during layout, read while drawing, never observed.
    private val cardBounds = HashMap<String, Rect>()
    var viewport: Size = Size.Zero
    var fallbackRect: Rect = Rect.Zero

    private var settleJob: Job? = null
    private var settleToken = 0

    // The flight that runs or ran last. Reused, so that no frame allocates
    private val clock = FlightClock()
    private val morphPath = FlightPath()
    private val scalePath = FlightPath()
    private val xPath = FlightPath()
    private val yPath = FlightPath()
    private val turnPath = FlightPath()
    private val swellPath = FlightSwell()

    /**
     * After a pinch: the width as a share of the card's, one curve from the fingers until all is still.
     * The pose then only gives the proportions and the place, and [swell] is what is between the two.
     */
    private val forwardPath = FlightPath()
    private var isComingForward = false
    private var movedAtNanos = FlightClock.NEVER

    /** A city that was on its way home when another was tapped: it goes on by itself, as its card. */
    var leavingId: String? by mutableStateOf(null)
        private set
    var leavingT by mutableFloatStateOf(1f)
        private set
    private val leavingPath = FlightPath()
    private var leavingSwell = 0f
    private val leavingSwellPath = FlightSwell()

    // Where a pinch had left it. Its own t takes that home as well
    private var leavingScale = 1f
    private var leavingX = 0f
    private var leavingY = 0f
    private var leavingTurn = 0f
    val leavingTurnDeg: Float get() = leavingTurn * (1f - leavingT)
    val leavingRect: Rect? get() = leavingId?.let(cardBounds::get)

    /** Which of the two flying cards is the active city's. The other one is that of [leavingId]. */
    var turnOfCard by mutableIntStateOf(0)
        private set

    // Release velocity, per millisecond
    private var lastPinchUptime = 0L
    private var velScale = 0f
    private var velX = 0f
    private var velY = 0f
    private var velTurn = 0f

    val targetRect: Rect get() = cardBounds[activeCityId] ?: fallbackRect

    fun setCardBounds(cityId: String, rect: Rect?) {
        if (rect == null) cardBounds.remove(cityId) else cardBounds[cityId] = rect
    }

    /** Dims the city list: follows both the pinch and the flight, and a city still on its way home. */
    fun listDim(): Float = 1f - minOf(maxOf(morphT, pinchProgress()), leavingT).coerceIn(0f, 1f)

    /** How far the list has come out from behind the cities in flight: 1 is all of it. */
    fun listT(): Float = minOf(morphT, leavingT)

    /**
     * The card of [id] is in the air, and its place in the list empty. A sheet is asked about first, or
     * every card would watch it on its way and be painted anew as it comes to rest.
     */
    fun isAway(id: String): Boolean = !isSheet && isUnsettled && !isFading && (id == activeCityId || id == leavingId)

    /** True while the page flies by itself, and not under a finger or in a cross-fade. */
    val isFlying: Boolean get() = isUnsettled && !isPinching && !isFading

    /** True while the sky of a flying card is painted over the page's. All other skies stand still for that. */
    val paintsSky: Boolean get() = inMotion && !isFading && !isSheet && !isPinching && FlightMotion.cardSkyAlpha(morphT) > 0f

    /**
     * Fades the dock under a pinch. A flight leaves it alone: it is a part of the page there, which the
     * lower edge covers and uncovers, and glass that changes in every frame is painted in every frame.
     */
    fun pinchProgress(): Float = ((1f - pinchScale) / 0.35f).coerceIn(0f, 1f)

    /** Keeps the clouds the same on a city's card and its page, see [SkyHandover]. Null where nothing is drawn. */
    var skies: CitySkies? = null

    suspend fun closeToLocations(cityId: String) {
        if (!inMotion) skies?.takeFromPage(cityId)
        activeCityId = cityId
        settle(toCard = true, isReleased = false)
    }

    suspend fun openFromCard(cityId: String) {
        if (!inMotion || isSheet || cityId != activeCityId) skies?.giveToPage(cityId)
        // Redirecting to another city mid-flight: that card is still sitting in its slot, unless it is
        // the one that was let go before
        if (cityId != activeCityId || isSheet) {
            val isBack = cityId == leavingId
            val t = leavingT
            val speed = leavingPath.speedAt(clock.seconds)
            val lastSwell = leavingSwell
            val leavingSwellSpeed = leavingSwellPath.speedAt(clock.seconds)
            if (isUnsettled && !isFading && !reduceMotion && !isSheet) letGoHome(activeCityId)
            restInCard()
            if (isBack) {
                morphT = t
                morphPath.start(t, 1f, speed, FlightMotion.FLIGHT_S)
                swell = lastSwell
                swellPath.start(lastSwell, leavingSwellSpeed, 0f, FlightMotion.FLIGHT_S)
            }
        }
        isSheet = false
        sheet.drop()
        activeCityId = cityId
        settle(toCard = false, isReleased = false)
    }

    /** The place of the city that flies home by itself. */
    fun poseLeaving(into: FlightGeometry, slot: Rect, fullCornerPx: Float, cardCornerPx: Float) =
        into.set(viewport, leavingScale, leavingX, leavingY, leavingT, slot, fullCornerPx, cardCornerPx, leavingSwell)

    private fun letGoHome(cityId: String) {
        leavingPath.start(morphT, 1f, morphPath.speedAt(clock.seconds), FlightMotion.FLIGHT_S)
        leavingT = morphT
        leavingSwellPath.start(swell, swellSpeed(clock.seconds), 0f, FlightMotion.FLIGHT_S)
        leavingSwell = swell
        leavingScale = pinchScale
        leavingX = pinchOffsetX
        leavingY = pinchOffsetY
        // Over the way that is left, so that it goes on from the turn it has
        leavingTurn = if (morphT < 1f) pinchRotationDeg / (1f - morphT) else 0f
        leavingId = cityId
        turnOfCard = 1 - turnOfCard
    }

    /** As if nothing had moved: the city that is opened next starts from its place in the list. */
    private fun restInCard() {
        clock.start()
        movedAtNanos = FlightClock.NEVER
        morphPath.start(1f, 1f, 0f, 0f)
        scalePath.start(1f, 1f, 0f, 0f)
        xPath.start(0f, 0f, 0f, 0f)
        yPath.start(0f, 0f, 0f, 0f)
        turnPath.start(0f, 0f, 0f, 0f)
        endSwell()
        morphT = 1f
        pinchScale = 1f
        pinchOffsetX = 0f
        pinchOffsetY = 0f
        pinchRotationDeg = 0f
    }

    /** The width of the pose without its swell. */
    private fun poseWidth(): Float = lerpFloat(viewport.width * pinchScale, targetRect.width, morphT)

    private fun swellSpeed(time: Float): Float {
        if (!isComingForward) return swellPath.speedAt(time)
        val pose = poseWidth()
        val poseSpeed = viewport.width * scalePath.speedAt(time) * (1f - morphT) +
            (targetRect.width - viewport.width * pinchScale) * morphPath.speedAt(time)
        return (forwardPath.speedAt(time) * targetRect.width - (1f + swell) * poseSpeed) / pose
    }

    private fun endSwell() {
        isComingForward = false
        swellPath.start(0f, 0f, 0f, 0f)
        swell = 0f
        isSwelling = false
    }

    /** Before its page is made, which looks different for a sheet. [openSheet] then brings it up. */
    fun readySheet(cityId: String) {
        // Under a sheet lies the list, also where a city's own page was open, as after a tap on a widget
        isShowingLocations = true
        land()
        isSheet = true
        activeCityId = cityId
    }

    /** Not after it has been closed again or another city has taken its place. */
    suspend fun openSheet() {
        if (!isSheet) return
        isShowingLocations = false
        // Drawn below the screen first, so that this is not paid on the way up. See WeatherDetailHost
        repeat(2) { withFrameNanos { } }
        if (isSheet && !isShowingLocations) sheet.animateTo(0f)
    }

    /** [onGone] is not called if something else is opened meanwhile. */
    fun closeSheet(onGone: () -> Unit) {
        isShowingLocations = true
        sheet.animateTo(1f) {
            isSheet = false
            if (isBeside) isShowingLocations = false
            morphT = if (isShowingLocations) 1f else 0f
            onGone()
        }
    }

    /** The sheet is no longer one, at once and wherever it is, because another city takes its place. */
    fun dropSheet() {
        if (!isSheet) return
        isSheet = false
        if (isBeside) isShowingLocations = false
        uncoverPage()
        sheet.drop()
        land()
    }

    /** Ends a flight where it was going to. */
    private fun land() {
        settleToken++
        settleJob?.cancel()
        isPinching = false
        isFading = false
        isUnderWay = false
        leavingId = null
        leavingT = 1f
        restInCard()
        if (!isShowingLocations) morphT = 0f
    }

    /** Waits until a city that has just been added has its card. Not for ever: the list may be scrolled. */
    suspend fun awaitCard(cityId: String) {
        repeat(CARD_WAIT_FRAMES) {
            if (cityId in cardBounds) return
            withFrameNanos { }
        }
    }

    /** True while cards are arranged: two fingers then do nothing. */
    var isHeld = false

    fun canBeginPinch(): Boolean = !isShowingLocations && morphT < 0.35f && !isHeld && !isSheet && !isBeside

    fun beginPinch(cityId: String, uptimeMillis: Long) {
        settleToken++
        settleJob?.cancel()
        settleJob = null
        if (!inMotion) activeCityId = cityId
        lastPinchUptime = uptimeMillis
        velScale = 0f
        velX = 0f
        velY = 0f
        velTurn = 0f
        if (!inMotion) skies?.takeFromPage(activeCityId)
        isPinching = true
        isUnderWay = true
        isSwelling = false
        isComingForward = false
    }

    /**
     * Similarity transform of the view about the finger centroid, so the pixels under the fingers
     * stay under the fingers. No coroutine, no allocation.
     */
    fun pinchBy(scaleMul: Float, prevCentroid: Offset, centroid: Offset, dDeg: Float, uptimeMillis: Long) {
        val prevScale = pinchScale
        val nextScale = if (prevScale * scaleMul > 1f && scaleMul > 1f) {
            (prevScale * scaleMul.pow(0.35f)).coerceAtMost(1.12f) // rubber-band past fullscreen
        } else {
            (prevScale * scaleMul).coerceAtLeast(0.2f)
        }
        val f = nextScale / prevScale
        val rad = dDeg * DegToRad
        val cosA = cos(rad) * f
        val sinA = sin(rad) * f
        val homeX = viewport.width * 0.5f
        val homeY = viewport.height * 0.5f
        val relX = homeX + pinchOffsetX - prevCentroid.x
        val relY = homeY + pinchOffsetY - prevCentroid.y
        val nextX = centroid.x + relX * cosA - relY * sinA - homeX
        val nextY = centroid.y + relX * sinA + relY * cosA - homeY

        val dt = (uptimeMillis - lastPinchUptime).coerceIn(1L, 64L).toFloat()
        lastPinchUptime = uptimeMillis
        velScale = lerpFloat(velScale, (nextScale - prevScale) / dt, 0.45f)
        velX = lerpFloat(velX, (nextX - pinchOffsetX) / dt, 0.45f)
        velY = lerpFloat(velY, (nextY - pinchOffsetY) / dt, 0.45f)
        velTurn = lerpFloat(velTurn, dDeg / dt, 0.45f)

        pinchScale = nextScale
        pinchOffsetX = nextX
        pinchOffsetY = nextY
        pinchRotationDeg += dDeg
        // Grabbed while still opening: melt the rest of the card morph into the pinch
        if (morphT > 0f) morphT = if (morphT < 0.01f) 0f else morphT * 0.6f
        if (swell != 0f) swell = if (abs(swell) < 0.0005f) 0f else swell * 0.6f
        // And a city that is still on its way home gets there meanwhile
        if (leavingId != null) {
            leavingT = 1f - (1f - leavingT) * 0.6f
            if (leavingT > 0.99f) {
                leavingId = null
                leavingT = 1f
            }
        }
    }

    suspend fun finishPinch(uptimeMillis: Long) {
        isPinching = false
        if (uptimeMillis - lastPinchUptime > 60L) { // fingers rested before lifting
            velScale = 0f
            velX = 0f
            velY = 0f
            velTurn = 0f
        }
        val toCard = pinchScale + velScale * 110f < 0.8f
        movedAtNanos = lastPinchUptime * 1_000_000L
        settle(toCard = toCard, isReleased = true)
    }

    /**
     * Flies to the card or to the page on one clock. Everything goes on at the speed it has, whether
     * the fingers have just let go or another flight is still under way.
     */
    private suspend fun settle(toCard: Boolean, isReleased: Boolean) {
        if (reduceMotion) {
            fade(toCard)
            return
        }
        isFading = false
        val token = ++settleToken
        settleJob?.cancel()
        val goal = if (toCard) 1f else 0f
        val most = if (isReleased) FlightMotion.AFTER_PINCH_S else FlightMotion.FLIGHT_S
        val time = clock.seconds
        when {
            isReleased -> morphPath.start(morphT, goal, 0f, most)
            inMotion && morphPath.seconds > 0f -> morphPath.start(morphT, goal, morphPath.speedAt(time), most)
            else -> morphPath.start(morphT, goal, FlightMotion.pushFrom(morphT, goal), most)
        }
        val turn = if (isReleased) velTurn * 1000f else turnPath.speedAt(time)
        val upright = (pinchRotationDeg / 360f).roundToInt() * 360f // untwist the short way round
        turnPath.start(pinchRotationDeg, upright, turn, most)
        val scaleSpeed = if (isReleased) velScale * 1000f else scalePath.speedAt(time)
        val xSpeed = if (isReleased) velX * 1000f else xPath.speedAt(time)
        val ySpeed = if (isReleased) velY * 1000f else yPath.speedAt(time)
        if (toCard) {
            // The pinched pose is where the flight comes from; morphT takes it into the slot
            scalePath.coast(pinchScale, scaleSpeed, most)
            xPath.coast(pinchOffsetX, xSpeed, most)
            yPath.coast(pinchOffsetY, ySpeed, most)
        } else {
            if (isReleased) scalePath.carryOn(pinchScale, 1f, scaleSpeed, most) else scalePath.start(pinchScale, 1f, scaleSpeed, most)
            xPath.start(pinchOffsetX, 0f, xSpeed, most)
            yPath.start(pinchOffsetY, 0f, ySpeed, most)
        }
        val way = if (toCard) 1f - morphT else maxOf(morphT, 1f - pinchScale)
        // The speed of the fingers takes the page past the screen by itself
        val isCarried = !toCard && isReleased && scaleSpeed * most > 3f * (1f - pinchScale)
        val cardWidth = targetRect.width
        val width = if (cardWidth < 1f) 1f else poseWidth() * (1f + swell) / cardWidth
        val widthSpeed = if (cardWidth < 1f) 0f else scaleSpeed * viewport.width * (1f - morphT) * (1f + swell) / cardWidth
        swellPath.start(swell, if (isReleased) 0f else swellSpeed(time), if (isCarried) 0f else FlightMotion.swellOf(toCard, way), most)
        isComingForward = toCard && isReleased && FlightMotion.comesForward(width, widthSpeed)
        if (isComingForward) forwardPath.startFor(FlightMotion.FORWARD_S, width, 1f, FlightMotion.backSpeed(width, widthSpeed))
        val still = maxOf(most, if (isComingForward) forwardPath.seconds else swellPath.seconds)
        if (leavingId != null) {
            leavingPath.start(leavingT, 1f, leavingPath.speedAt(time), most)
            leavingSwellPath.start(leavingSwell, leavingSwellPath.speedAt(time), 0f, most)
        }
        clock.start(movedAtNanos)
        isPinching = false
        isShowingLocations = toCard
        isUnderWay = true
        isSwelling = false

        // Child job: a newer gesture cancels this flight without cancelling the caller
        coroutineScope {
            settleJob = launch {
                do {
                    withFrameNanos { frameNanos -> if (token == settleToken) moveOn(frameNanos) }
                    if (token == settleToken && inMotion && clock.seconds >= most) land(goal)
                } while (token == settleToken && clock.seconds < still)
                if (token == settleToken) endSwell()
            }
        }
    }

    /** From here on the city can be used. It only still swells, which is drawn and nothing else. */
    private fun land(goal: Float) {
        morphPath.start(goal, goal, 0f, 0f)
        morphT = goal
        scalePath.start(1f, 1f, 0f, 0f)
        pinchScale = 1f
        xPath.start(0f, 0f, 0f, 0f)
        pinchOffsetX = 0f
        yPath.start(0f, 0f, 0f, 0f)
        pinchOffsetY = 0f
        turnPath.start(0f, 0f, 0f, 0f)
        pinchRotationDeg = 0f
        leavingId = null
        leavingT = 1f
        isSwelling = true
        isUnderWay = false
    }

    private fun moveOn(frameNanos: Long) {
        val time = clock.advance(frameNanos)
        movedAtNanos = frameNanos
        morphT = morphPath.at(time)
        pinchScale = scalePath.at(time).coerceAtLeast(0.1f)
        pinchOffsetX = xPath.at(time)
        pinchOffsetY = yPath.at(time)
        pinchRotationDeg = turnPath.at(time)
        swell = if (isComingForward) forwardPath.at(time) * targetRect.width / poseWidth() - 1f else swellPath.at(time)
        if (leavingId != null) {
            leavingT = leavingPath.at(time)
            leavingSwell = leavingSwellPath.at(time)
        }
    }

    private suspend fun fade(toCard: Boolean) {
        val token = ++settleToken
        settleJob?.cancel()
        isPinching = false
        isShowingLocations = toCard
        isFading = true
        isUnderWay = true
        endSwell()
        pinchScale = 1f
        pinchOffsetX = 0f
        pinchOffsetY = 0f
        pinchRotationDeg = 0f
        leavingId = null
        leavingT = 1f
        val from = morphT
        val goal = if (toCard) 1f else 0f
        coroutineScope {
            settleJob = launch {
                animate(from, goal, animationSpec = tween(FADE_MS)) { value, _ ->
                    if (token == settleToken) morphT = value
                }
                if (token == settleToken) {
                    morphT = goal
                    isUnderWay = false
                    isFading = false
                }
            }
        }
    }

    private companion object {
        const val FADE_MS = 180
        const val CARD_WAIT_FRAMES = 20

    }
}

@Composable
internal fun rememberWeatherTransitionState(
    initialCityId: String = DefaultLocations.MY_LOCATION_ID
): WeatherTransitionState {
    val scope = rememberCoroutineScope()
    return remember { WeatherTransitionState(initialCityId, DetailSheetState(scope)) }
}

/**
 * Hosts the city list and the fullscreen detail view.
 *
 * Both layers stay composed. The detail view and the flying card are recorded into
 * [GraphicsLayer]s, and one overlay draws them with the current flight transform. Transforming at
 * draw time (instead of with `Modifier.graphicsLayer`) matters: a moving layout layer makes Compose
 * re-dispatch `onGloballyPositioned` to every glass card below it on every frame, which re-records
 * them all and also feeds them wrong refraction origins.
 */
@Composable
internal fun WeatherMorphHost(
    transitionState: WeatherTransitionState,
    locations: List<SavedLocation>,
    snapshots: Map<String, WeatherSnapshot>,
    activeLocation: SavedLocation,
    useFahrenheit: Boolean,
    pixelSizePx: Float,
    tintAmount: Float = 0.5f,
    modifier: Modifier = Modifier,
    onSelectLocation: (Int, String) -> Unit,
    onEditLocations: (List<SavedLocation>) -> Unit,
    onSearch: (String) -> Flow<SearchResults>,
    /** A tap on a search result: shows the city without adding it. */
    onLookAt: (GeocodingResult) -> Unit,
    onAddCity: (GeocodingResult) -> Unit,
    /** True while such a city is shown: the search waits behind it with its words and results. */
    isLookingAt: () -> Boolean,
    onClosePreview: () -> Unit,
    onSelectFahrenheit: (Boolean) -> Unit,
    onOpenUnits: () -> Unit,
    onOpenSettings: () -> Unit,
    onReportIssue: () -> Unit,
    onOpenLab: () -> Unit,
    /** Returns when the detail view has nothing left to build, and the list can take its turn. */
    awaitDetailBuilt: suspend () -> Unit,
    /** The weather that the sky of a city's card shows. */
    sceneOf: (SavedLocation, WeatherSnapshot?) -> WeatherSceneState,
    /** True while a sheet lies over the list: its skies then stand still. */
    isListCovered: () -> Boolean,
    /** Shared with the sky of the page. */
    skyHandover: SkyHandover,
    sidebar: Sidebar,
    /** See [WeatherLocationsScreen]. */
    onListBusy: (Boolean) -> Unit,
    detailContent: @Composable (pinchProgress: () -> Float) -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val epochMinute = rememberEpochMinute()
    val window = LocalWindowLayout.current
    val isBeside = window.isWide
    val isListSeen = remember(transitionState, sidebar, isBeside) {
        { if (isBeside) sidebar.isSeen else transitionState.showLocationsLayer }
    }
    // Carries the sky's light while it flies
    val detailLayer = key(LocalHdrLight.current.layerEpoch) { rememberGraphicsLayer() }
    val oneCard = rememberFlyingCard()
    val otherCard = rememberFlyingCard()
    val cards = remember(oneCard, otherCard) { listOf(oneCard, otherCard) }
    val geometry = remember { FlightGeometry() }
    val rehearsal = rememberFlightRehearsal()
    val citySkies = rememberCitySkies(
        // Still behind a sheet that slides over them, so that the list is one picture meanwhile
        isRunning = { (if (isBeside) sidebar.isSeen else transitionState.isShowingLocations) && !transitionState.isSheet && !isListCovered() && !transitionState.paintsSky },
        isMoving = { transitionState.isUnsettled || listState.isScrollInProgress || sidebar.isMoving },
        handover = skyHandover
    )
    val besideSky = sidebar.backdrop.takeIf { isBeside }
    DisposableEffect(besideSky, citySkies) {
        besideSky?.onTick = citySkies::tickAlong
        onDispose { besideSky?.onTick = null }
    }
    SideEffect {
        transitionState.skies = citySkies
        citySkies.pageRoom = if (isBeside) SkyRoom.Whole else window.skyRoom()
        transitionState.takePicture = { detailLayer.toImageBitmap() }
    }
    val hdr = LocalHdrLight.current
    val isStill = LocalAccessibilityStyle.current.reduceMotion
    val skyBrush = remember(citySkies, hdr, isStill, pixelSizePx) { FlightSky(citySkies, hdr, isStill, pixelSizePx) }
    val listSkies = remember(citySkies, sceneOf) { ListSkies(citySkies, sceneOf) }
    val currentActiveId = rememberUpdatedState(activeLocation.id)
    val onCardBoundsChanged = remember(transitionState) {
        { id: String, rect: Rect? -> transitionState.setCardBounds(id, rect) }
    }
    val pinchProgress = remember(transitionState) { { transitionState.pinchProgress() } }

    // Compose the city list and compile its glass shaders while the app is idle, hidden behind the
    // opaque detail view, so the first pinch does not pay for a cold mount.
    // One part per frame, and after the pages of the detail view, which are wanted first.
    var warmParts by remember { mutableIntStateOf(0) }
    var isWarmingUp by remember { mutableStateOf(true) }
    val currentlySeen by rememberUpdatedState(isListSeen)
    LaunchedEffect(isBeside) {
        if (!isWarmingUp) return@LaunchedEffect
        delay(WarmUpDelayMs)
        while (warmParts < CityListPart.CARDS + locations.size) {
            // Opened early, it has everything already and keeps it
            if (!currentlySeen()) awaitDetailBuilt()
            withFrameNanos { }
            if (currentlySeen()) break
            warmParts++
        }
        warmParts = Int.MAX_VALUE
        repeat(WarmUpFrames) { withFrameNanos { } }
        // Beside a page nothing flies. Once it is folded, this goes on from here
        if (isBeside) return@LaunchedEffect
        for (scene in FlightRehearsal.Scenes.indices) {
            // Between two swipes only, and never left standing behind one
            awaitDetailBuilt()
            withFrameNanos { rehearsal.scene = if (transitionState.showLocationsLayer) FlightRehearsal.OVER else scene }
            withFrameNanos { rehearsal.scene = FlightRehearsal.OVER }
        }
        isWarmingUp = false
    }
    val mountLocations by remember(transitionState, isListSeen) {
        derivedStateOf { warmParts > 0 || transitionState.isListUncovered || isListSeen() }
    }
    // Opened before its time, it is all there at once
    val listParts = remember(isListSeen) {
        { if (isListSeen()) Int.MAX_VALUE else warmParts }
    }

    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    transitionState.sheet.KeepUp(onDismiss = onClosePreview)
    KeepActiveCardOnScreen(transitionState, isListSeen, listState, activeLocation.id, locations)

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { px ->
                val width = px.width.toFloat()
                transitionState.viewport = Size(width, px.height.toFloat())
                // Where the first card sits; used until the real card has been laid out
                val (start, end) = window.citySides
                val top = with(density) { 118.dp.toPx() }
                transitionState.fallbackRect =
                    Rect(with(density) { start.toPx() }, top, width - with(density) { end.toPx() }, top + with(density) { CityCardHeight.toPx() })
            }
            // On the untransformed parent, so pinch coordinates never move with the view
            .twoFingerPinchToClose(transitionState, scope) { currentActiveId.value }
    ) {
        // Source of the flying card's text: bottom-most, exact slot size, never drawn in place. Its sky is
        // painted for every frame of the flight, see FlightSky
        // There are two of them, so that a city on its way home keeps its own when another is tapped
        val leaving = transitionState.leavingId?.let { id -> locations.find { it.id == id } }
        cards.forEachIndexed { turn, card ->
            val location = if (turn == transitionState.turnOfCard) activeLocation else leaving
            if (location != null) {
                val scene = remember(listSkies, location, snapshots[location.id]) { sceneOf(location, snapshots[location.id]) }
                SideEffect {
                    card.id = location.id
                    card.scene = scene
                }
                KeepCitySky(citySkies, location.id)
                FlyingCardSource(card.text) {
                    CityCardText(
                        location = location,
                        snapshot = snapshots[location.id],
                        useFahrenheit = useFahrenheit,
                        epochMinute = epochMinute,
                        pixelSizePx = pixelSizePx,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        if (isBeside && transitionState.isPageCovered) {
            // Under a sheet, and over the page until that is there again
            Spacer(
                Modifier.fillMaxSize().placementZIndex { if (transitionState.isSheet) -0.5f else 3.5f }
                    .graphicsLayer { alpha = transitionState.pictureAlpha }
                    .drawBehind {
                        // Only as it was taken, and not in a window of another shape
                        val picture = transitionState.pagePicture?.takeIf { it.width == size.width.roundToInt() && it.height == size.height.roundToInt() }
                        if (picture != null) drawImage(picture) else with(sidebar) { drawSky(size.width) }
                    }
            )
        }
        val ground = rememberSidebarGround(sidebar)
        val besidePage = remember(sidebar, ground) { ListBesidePage(openId = { currentActiveId.value }, ground = ground, onHide = sidebar::toggle) }
        if (mountLocations) {
            SemanticsGate(
                isHidden = { !isListSeen() },
                modifier = Modifier
                    // Beside the page it takes the touches on it, but not above a sheet
                    .placementZIndex { if (isBeside && !transitionState.isSheet) 4f else 0f }
                    .then(if (isBeside) Modifier.slidesWith(sidebar, window.sidebar.dp) else Modifier)
                    .drawnAboveSheet(window, statusBar) { transitionState.isListUnderSheet }
                    // Alpha only: the layer keeps its display lists and glass textures while hidden
                    .graphicsLayer {
                        alpha = if (isBeside || transitionState.isListUncovered || isWarmingUp) 1f else 0f
                        // The search's glass is costly, and nothing in it changes while a sheet lies over it
                        compositingStrategy = if (transitionState.isSheet) {
                            LayerStrategy.Offscreen
                        } else {
                            LayerStrategy.Auto
                        }
                    }
            ) {
                WeatherLocationsScreen(
                    locations = locations,
                    snapshots = snapshots,
                    useFahrenheit = useFahrenheit,
                    epochMinute = epochMinute,
                    listState = listState,
                    pixelSizePx = pixelSizePx,
                    tintAmount = tintAmount,
                    isActive = {
                        if (isBeside) sidebar.isOpen && !sidebar.isCityChanging && (!transitionState.isSheet || transitionState.isShowingLocations)
                        else transitionState.isShowingLocations
                    },
                    isSheetComing = { transitionState.isSheetComing },
                    isAway = { id -> transitionState.isAway(id) || rehearsal.isOn && id == transitionState.activeCityId },
                    keepsSearch = {
                        isLookingAt() || if (isBeside) sidebar.isOpen && !sidebar.isCityChanging else transitionState.isShowingLocations
                    },
                    searchBarMorphProvider = {
                        if (isBeside || transitionState.isFading || transitionState.isSheet) 1f else rehearsal.current?.t ?: transitionState.listT()
                    },
                    skies = listSkies,
                    onCardBoundsChanged = onCardBoundsChanged,
                    onSelectLocation = onSelectLocation,
                    onEditLocations = onEditLocations,
                    onSearch = onSearch,
                    onLookAt = onLookAt,
                    onAddCity = onAddCity,
                    onSelectFahrenheit = onSelectFahrenheit,
                    onOpenUnits = onOpenUnits,
                    onOpenSettings = onOpenSettings,
                    onReportIssue = onReportIssue,
                    onOpenLab = onOpenLab,
                    beside = if (isBeside) besidePage else null,
                    onBusy = onListBusy,
                    parts = listParts
                )
            }
        }

        // Fullscreen detail: laid out at identity forever, drawn only through detailLayer.
        // It drops below the city list for hit-testing the moment the list becomes the destination.
        SemanticsGate(
            isHidden = { !transitionState.showDetailLayer },
            modifier = Modifier
                .placementZIndex { if (transitionState.isShowingLocations) -1f else 1f }
                .recordInto(detailLayer)
        ) {
            CityPreviewSheet(transitionState, pixelSizePx) { detailContent(pinchProgress) }
        }

        // The only node invalidated by a moving frame. No pointer input: touches fall through it.
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .placementZIndex { 3f }
                .graphicsLayer { }
                .drawBehind {
                    val card = cards[transitionState.turnOfCard]
                    val isRehearsal = drawRehearsal(rehearsal, transitionState, geometry, detailLayer, card, skyBrush)
                    drawFlight(transitionState, geometry, detailLayer, card, cards[1 - transitionState.turnOfCard], skyBrush, isRehearsal)
                }
        )
    }
}

/** A card in flight: the picture of its text, and whose sky it has. */
@Stable
private class FlyingCard(val text: GraphicsLayer) {
    var id by mutableStateOf("")
    var scene by mutableStateOf<WeatherSceneState?>(null)
}

/** Paints the sky between a card and its page, see [CitySkies.inFlight]. */
private class FlightSky(private val skies: CitySkies, private val hdr: HdrLight, private val isStill: Boolean, private val pixelSizePx: Float) {
    /** Null for a city that has gone meanwhile. */
    fun DrawScope.of(card: FlyingCard, geometry: FlightGeometry, t: Float, slot: Rect, hasPage: Boolean): GraphicsLayer? {
        val scene = card.scene ?: return null
        return with(skies) {
            inFlight(card.id, scene, FlightMotion.skyShare(t), slot.size, size, Size(geometry.width, geometry.height), pixelSizePx, isStill, hdr, hasPage)
        }
    }
}

@Composable
private fun rememberFlyingCard(): FlyingCard {
    val text = rememberGraphicsLayer()
    return remember(text) { FlyingCard(text) }
}

@Composable
private fun FlyingCardSource(target: GraphicsLayer, content: @Composable () -> Unit) {
    val (start, end) = LocalWindowLayout.current.citySides
    Box(
        modifier = Modifier
            .placementZIndex { -2f }
            .clearAndSetSemantics { }
            .padding(start = start, end = end)
            .fillMaxWidth()
            .height(CityCardHeight)
            .recordInto(target)
    ) { content() }
}

/** So near to the full screen the container is the page. */
private const val PAGE_WITHIN_PX = 2f

/** Below half a pixel the renderer cuts a plain rectangle, with other programs. */
private const val LEAST_CORNER_PX = 0.6f

/** Pose of the flying container, in root pixels. Reused every frame. */
internal class FlightGeometry {
    var centerX = 0f
    var centerY = 0f
    var width = 0f
    var height = 0f
    var cornerPx = 0f

    /** Nothing but the page is to be seen, as far as an eye can tell. */
    fun isPage(full: Size): Boolean = centerX - width * 0.5f < PAGE_WITHIN_PX && centerX + width * 0.5f > full.width - PAGE_WITHIN_PX &&
        centerY - height * 0.5f < PAGE_WITHIN_PX && centerY + height * 0.5f > full.height - PAGE_WITHIN_PX

    fun update(state: WeatherTransitionState, slot: Rect, fullCornerPx: Float, cardCornerPx: Float) =
        set(state.viewport, state.pinchScale, state.pinchOffsetX, state.pinchOffsetY, state.morphT, slot, fullCornerPx, cardCornerPx, state.swell)

    fun set(
        full: Size, s: Float, offsetX: Float, offsetY: Float, t: Float, slot: Rect, fullCornerPx: Float, cardCornerPx: Float, swell: Float
    ) {
        val fullW = full.width
        val fullH = full.height
        centerX = lerpFloat(fullW * 0.5f + offsetX, slot.center.x, t)
        centerY = lerpFloat(fullH * 0.5f + offsetY, slot.center.y, t)
        width = (lerpFloat(fullW * s, slot.width, t) * (1f + swell)).coerceAtLeast(1f)
        height = (lerpFloat(fullH * s, slot.height, t) * (1f + swell)).coerceAtLeast(1f)
        val pinched = fullCornerPx * s * ((1f - s) / 0.10f).coerceIn(0f, 1f)
        cornerPx = FlightMotion.corner(pinched, cardCornerPx, t) * (1f + swell)
    }
}

/**
 * The page, cut to the size of the container, and the card's sky and text on top of it. The page is
 * opaque and there from the first frame: were it faded in, the container would be empty in between, and
 * the cards behind it would show through.
 */
private fun DrawScope.drawFlight(
    state: WeatherTransitionState,
    geometry: FlightGeometry,
    detailLayer: GraphicsLayer,
    card: FlyingCard,
    leavingCard: FlyingCard,
    sky: FlightSky,
    isCardTaken: Boolean
) {
    val slot = state.targetRect
    if (state.isSheet || state.isFading || !state.isUnsettled || slot.width < 1f || size.width < 1f) {
        // All of them stay in the render tree, fully transparent. Whatever is taken out of it is
        // forgotten, and recording a page and its glass anew held up the first frames of every flight
        detailLayer.resetPose()
        detailLayer.alpha = when {
            state.isFading -> (1f - state.morphT).coerceIn(0f, 1f)
            state.showDetailLayer -> 1f
            else -> 0f
        }
        drawLayer(detailLayer)
        if (isCardTaken) return
        drawUnseen(card)
        return
    }

    // The list brightens as the view leaves it
    drawRect(color = Color.Black, alpha = 0.6f * state.listDim())
    state.leavingRect?.let { home ->
        // The page belongs to the next city by now, so the sky of this one's card hides it all the way
        state.poseLeaving(geometry, home, fullCornerPx = 40.dp.toPx(), cardCornerPx = CityCardCorner.toPx())
        drawCard(leavingCard, sky, geometry, state.leavingT, state.leavingTurnDeg, home, skyAlpha = 1f, hasPage = false)
    }
    geometry.update(state, slot, fullCornerPx = 40.dp.toPx(), cardCornerPx = CityCardCorner.toPx())
    if (state.isFlying && state.pinchRotationDeg == 0f && geometry.isPage(size)) {
        // Nothing is left to cut off. Cut to a part of a pixel, the page would need programs of the GPU
        // that nothing else uses
        detailLayer.applyWholePose(geometry, size)
        drawLayer(detailLayer)
        drawUnseen(card)
        return
    }
    drawPose(state.morphT, state.pinchRotationDeg, slot, geometry, detailLayer, card, sky)
}

private fun DrawScope.drawPose(
    t: Float,
    turn: Float,
    slot: Rect,
    geometry: FlightGeometry,
    detailLayer: GraphicsLayer,
    card: FlyingCard,
    sky: FlightSky
) {
    // The page keeps its proportions, pinned to the container's top edge and clipped by its height:
    // text is never squashed while the container changes aspect ratio.
    val skyAlpha = FlightMotion.cardSkyAlpha(t)
    detailLayer.applyPose(geometry, turn, size.width, size.height, geometry.width / size.width, if (skyAlpha < 1f) 1f else 0f)
    drawLayer(detailLayer)
    drawCard(card, sky, geometry, t, turn, slot, skyAlpha)
}

private fun DrawScope.drawCard(card: FlyingCard, sky: FlightSky, geometry: FlightGeometry, t: Float, turn: Float, slot: Rect, skyAlpha: Float, hasPage: Boolean = true) {
    if (skyAlpha > 0f) {
        with(sky) { of(card, geometry, t, slot, hasPage) }?.let { picture ->
            val width = picture.size.width.toFloat()
            picture.applyPose(geometry, turn, width, picture.size.height.toFloat(), geometry.width / width, skyAlpha)
            drawLayer(picture)
        }
    }
    card.text.applyPose(geometry, turn, slot.width, slot.height, geometry.width / slot.width, FlightMotion.cardTextAlpha(t))
    drawLayer(card.text)
    drawCardBorder(geometry, turn, FlightMotion.borderAlpha(t))
}

/** Keeps the picture of [card] in the render tree. */
private fun DrawScope.drawUnseen(card: FlyingCard) {
    card.text.alpha = 0f
    drawLayer(card.text)
}

/**
 * Moments of a flight, drawn once each behind the opaque page while the list is made ready. The GPU's
 * programs for a page with round corners, upright and turned, are compiled then. In the first flight
 * after an installation they were late frames.
 */
@Stable
private class FlightRehearsal(val stage: GraphicsLayer) {
    val precipitation = PrecipitationWarmUp()
    var scene by mutableIntStateOf(OVER)
    val current: Scene? get() = Scenes.getOrNull(scene)
    val isOn: Boolean get() = current != null

    /** [isLow] for a card at the lower end of the list. */
    class Scene(val t: Float, val pinch: Float = 1f, val turn: Float = 0f, val isLow: Boolean = false, val swell: Float = 0f)

    companion object {
        const val OVER = -1
        val Scenes = arrayOf(
            Scene(t = 0.93f), // The card's sky still covers the page
            Scene(t = 0.75f),
            Scene(t = 0.5f),
            Scene(t = 0.33f),
            Scene(t = 0.15f),
            Scene(t = 0.08f),
            Scene(t = 0.02f),
            Scene(t = 0.004f),
            Scene(t = 0.75f, isLow = true),
            Scene(t = 0.33f, isLow = true),
            Scene(t = 0.08f, isLow = true),
            Scene(t = 0.004f, isLow = true),
            Scene(t = 0f, pinch = 0.9f),
            Scene(t = 0.5f, pinch = 0.8f, turn = 4f),
            Scene(t = 0f, swell = FlightMotion.PAGE_SWELL),
            Scene(t = 1f, swell = FlightMotion.CARD_SWELL)
        )
    }
}

@Composable
private fun rememberFlightRehearsal(): FlightRehearsal {
    val stage = rememberGraphicsLayer()
    return remember(stage) { FlightRehearsal(stage) }
}

/** Draws what [rehearsal] is at. True if the card's pictures were used for it. */
private fun DrawScope.drawRehearsal(
    rehearsal: FlightRehearsal,
    state: WeatherTransitionState,
    geometry: FlightGeometry,
    detailLayer: GraphicsLayer,
    flyingCard: FlyingCard,
    sky: FlightSky
): Boolean {
    val scene = rehearsal.current ?: return false
    val card = state.targetRect
    if (state.inMotion || state.isShowingLocations || card.width < 1f || size.width < 1f) return false
    val slot = if (scene.isLow) card.translate(0f, size.height - 2f * card.height - card.top) else card
    geometry.set(size, scene.pinch, 0f, 0f, scene.t, slot, 40.dp.toPx(), CityCardCorner.toPx(), scene.swell)
    // One layer has one pose in a frame, and the page's is that of the page at rest above. So the page
    // is taken along by another one
    rehearsal.stage.record {
        drawLayer(detailLayer)
        rehearsal.precipitation.draw(this)
    }
    drawRect(color = Color.Black, alpha = 0.6f)
    if (scene.swell > 0f) {
        rehearsal.stage.applyWholePose(geometry, size)
        drawLayer(rehearsal.stage)
        return false
    }
    drawPose(scene.t, scene.turn, slot, geometry, rehearsal.stage, flyingCard, sky)
    return true
}

/** The same line as [CityCardBorder] draws around a card at rest. */
private fun DrawScope.drawCardBorder(geometry: FlightGeometry, rotationDeg: Float, alpha: Float) {
    if (alpha <= 0f) return
    val line = ceil(CityCardBorder.toPx())
    withTransform({
        translate(geometry.centerX, geometry.centerY)
        rotate(rotationDeg, Offset.Zero)
    }) {
        drawRoundRect(
            color = CityCardBorderColor,
            topLeft = Offset((line - geometry.width) * 0.5f, (line - geometry.height) * 0.5f),
            size = Size(geometry.width - line, geometry.height - line),
            cornerRadius = CornerRadius((geometry.cornerPx - line * 0.5f).coerceAtLeast(0f)),
            alpha = alpha,
            style = Stroke(line)
        )
    }
}

/** Shows the [scale]d content through the container: its middle, from the top edge down. */
private fun GraphicsLayer.applyPose(
    geometry: FlightGeometry,
    rotationDeg: Float,
    contentWidth: Float,
    contentHeight: Float,
    scale: Float,
    layerAlpha: Float
) {
    val visibleWidth = geometry.width / scale
    val visibleHeight = geometry.height / scale
    val pivot = Offset(contentWidth * 0.5f, visibleHeight * 0.5f)
    pivotOffset = pivot
    scaleX = scale
    scaleY = scale
    rotationZ = rotationDeg
    translationX = geometry.centerX - pivot.x
    translationY = geometry.centerY - pivot.y
    alpha = layerAlpha
    setRoundRectOutline(
        topLeft = Offset((contentWidth - visibleWidth) * 0.5f, 0f),
        size = Size(visibleWidth, visibleHeight.coerceAtMost(contentHeight)),
        cornerRadius = maxOf(geometry.cornerPx, LEAST_CORNER_PX) / scale
    )
    clip = true
}

/**
 * All of the page, uncut, when it fills the screen or is a little larger. Its edges never come into the
 * screen, and it is exactly itself as soon as nobody could tell: a cell of the picture that is a part of
 * a pixel larger than the next one is only right while it moves.
 */
private fun GraphicsLayer.applyWholePose(geometry: FlightGeometry, full: Size) {
    resetPose()
    val scale = geometry.width / full.width
    if ((scale - 1f) * full.maxDimension * 0.5f < 1f) return
    pivotOffset = Offset.Zero
    scaleX = scale
    scaleY = scale
    translationX = (geometry.centerX - geometry.width * 0.5f).coerceIn(full.width * (1f - scale), 0f)
    translationY = (geometry.centerY - geometry.height * 0.5f).coerceIn(full.height * (1f - scale), 0f)
}

private fun GraphicsLayer.resetPose() {
    scaleX = 1f
    scaleY = 1f
    rotationZ = 0f
    translationX = 0f
    translationY = 0f
    alpha = 1f
    clip = false
    compositingStrategy = CompositingStrategy.Auto
}

/**
 * Records this node into [target] without drawing it in place. The content sits in its own render
 * node, so this records a single reference: content updates never re-run it.
 */
private fun Modifier.recordInto(target: GraphicsLayer): Modifier = this
    .graphicsLayer { }
    .drawWithContent { target.record { this@drawWithContent.drawContent() } }
    .graphicsLayer { }

/** zIndex read during placement, so flipping it costs a placement pass and no recomposition. */
private fun Modifier.placementZIndex(zIndex: () -> Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { placeable.place(0, 0, zIndex()) }
}

/** Hides a kept-alive layer from accessibility services. Isolates the state read to this scope. */
@Composable
private fun SemanticsGate(
    isHidden: () -> Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val gate = if (isHidden()) Modifier.clearAndSetSemantics { } else Modifier
    Box(modifier = modifier.fillMaxSize().then(gate)) { content() }
}

/** While the list is hidden, keeps the active city's card scrolled in so the flight has a real slot. */
@Composable
private fun KeepActiveCardOnScreen(
    transitionState: WeatherTransitionState,
    isListSeen: () -> Boolean,
    listState: LazyListState,
    activeId: String,
    locations: List<SavedLocation>
) {
    LaunchedEffect(transitionState, isListSeen, listState, activeId, locations) {
        val index = locations.indexOfFirst { it.id == activeId }
        if (index < 0) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
        snapshotFlow { isListSeen() || transitionState.isSwelling }.collect { isVisible ->
            if (isVisible) return@collect
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == activeId }
            val bottom = info.viewportEndOffset - info.afterContentPadding
            val fits = item != null && item.offset >= 0 && item.offset + item.size <= bottom
            // Item 0 is the "Weather" header; land one item early so the card is not under the clock
            if (!fits) listState.scrollToItem(index)
        }
    }
}

private fun Modifier.twoFingerPinchToClose(
    state: WeatherTransitionState,
    scope: CoroutineScope,
    activeCityId: () -> String
): Modifier = pointerInput(state) {
    val slopPx = 5.dp.toPx()
    awaitEachGesture {
        var idA = PointerId(-1L)
        var idB = PointerId(-1L)
        var hasPair = false
        var isPinch = false
        var isFinished = false
        var prevCentroid = Offset.Zero
        var prevSpan = 1f
        var prevAngle = 0f

        while (true) {
            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
            val uptime = event.changes[0].uptimeMillis
            val a = if (hasPair) event.pressedChange(idA) else event.firstPressedExcept(null)
            val b = if (hasPair) event.pressedChange(idB) else a?.let { event.firstPressedExcept(it.id) }

            if (!isFinished && a != null && b != null) {
                val centroid = (a.position + b.position) * 0.5f
                val dx = b.position.x - a.position.x
                val dy = b.position.y - a.position.y
                val span = hypot(dx, dy).coerceAtLeast(1f)
                val angle = atan2(dy, dx)

                if (!hasPair) {
                    hasPair = true
                    idA = a.id
                    idB = b.id
                    prevCentroid = centroid
                    prevSpan = span
                    prevAngle = angle
                } else if (!isPinch) {
                    val twistPx = abs(shortestAngleDelta(prevAngle, angle)) * span * 0.5f
                    if ((abs(span - prevSpan) > slopPx || twistPx > slopPx) && state.canBeginPinch()) {
                        isPinch = true
                        state.beginPinch(activeCityId(), uptime)
                        // Start from here, so crossing the slop does not make the view jump
                        prevCentroid = centroid
                        prevSpan = span
                        prevAngle = angle
                    }
                } else {
                    state.pinchBy(
                        scaleMul = span / prevSpan,
                        prevCentroid = prevCentroid,
                        centroid = centroid,
                        dDeg = shortestAngleDelta(prevAngle, angle) / DegToRad,
                        uptimeMillis = uptime
                    )
                    prevCentroid = centroid
                    prevSpan = span
                    prevAngle = angle
                }
            } else if (hasPair && !isFinished) {
                isFinished = true // one of the two fingers lifted
                if (isPinch) scope.launch { state.finishPinch(uptime) }
            }

            // Pager, scroll and buttons must not react to a pinch, nor to the last finger leaving it
            if (isPinch) for (i in event.changes.indices) event.changes[i].consume()
            if (!event.hasPressed()) break
        }
    }
}

private fun PointerEvent.pressedChange(id: PointerId): PointerInputChange? {
    for (i in changes.indices) if (changes[i].id == id && changes[i].pressed) return changes[i]
    return null
}

private fun PointerEvent.firstPressedExcept(id: PointerId?): PointerInputChange? {
    for (i in changes.indices) if (changes[i].id != id && changes[i].pressed) return changes[i]
    return null
}

private fun PointerEvent.hasPressed(): Boolean {
    for (i in changes.indices) if (changes[i].pressed) return true
    return false
}

private fun shortestAngleDelta(from: Float, to: Float): Float {
    var diff = to - from
    if (diff > PI.toFloat()) diff -= (2.0 * PI).toFloat()
    if (diff < -PI.toFloat()) diff += (2.0 * PI).toFloat()
    return diff
}

private fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t

internal fun smoothStep(from: Float, to: Float, value: Float): Float {
    val x = ((value - from) / (to - from)).coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private const val DegToRad = (PI / 180.0).toFloat()
private const val WarmUpDelayMs = 900L
private const val WarmUpFrames = 12
