package com.sleetweather.app

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sleetweather.app.wear.LabWear
import com.sleetweather.app.wind.LabTree
import com.sleetweather.core.designsystem.PixelTheme
import com.sleetweather.core.designsystem.PixelWeatherPalette
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.FallRate
import com.sleetweather.core.model.PixelScale
import com.sleetweather.core.model.TypographyMode
import com.sleetweather.core.model.WaveForecast
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.model.WindUnit
import com.sleetweather.core.shaders.ClothesTimes
import com.sleetweather.core.shaders.TreeTimes
import com.sleetweather.core.shaders.GlassTouchState
import com.sleetweather.core.shaders.PixelGlassColumn
import com.sleetweather.core.shaders.PixelLiquidGlassControl
import com.sleetweather.core.shaders.PixelLiquidGlassPanel
import com.sleetweather.core.shaders.PixelLiquidGlassSegmentedPill
import com.sleetweather.core.shaders.PixelLiquidGlassSlider
import com.sleetweather.core.shaders.ScreenGravity
import com.sleetweather.core.shaders.trackGlassTouch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalContext
import com.sleetweather.app.wallpaper.WallpaperLab
import com.sleetweather.app.wallpaper.Wallpapers

/**
 * Developer Display Lab drawer (hidden in release builds unless `-PdisplayLab=true`).
 * Intentionally stays in English.
 */
@Composable
internal fun ShaderTuningSheet(
    demoOverride: WeatherCondition?,
    onSelectLive: () -> Unit,
    onSelectCondition: (WeatherCondition) -> Unit,
    labColdC: Float?,
    onLabCold: (Float?) -> Unit,
    onRefresh: () -> Unit,
    prefs: AppPreferences,
    onSelectTypography: (TypographyMode) -> Unit,
    onToggleTempUnit: (Boolean) -> Unit,
    onSelectWindUnit: (WindUnit) -> Unit,
    onTintAmountChange: (Float) -> Unit,
    onPixelSizeChange: (Float) -> Unit,
    fall: LabFall?,
    onFall: (LabFall) -> Unit,
    onCompass: (Boolean) -> Unit,
    gravity: ScreenGravity,
    pose: ScreenGravity.Pose?,
    onPoseChange: (ScreenGravity.Pose?) -> Unit,
    waves: Float?,
    onWaves: (Float?) -> Unit,
    wear: LabWear,
    onWear: (LabWear) -> Unit,
    tree: LabTree?,
    onTree: (LabTree?) -> Unit,
    onStrikeBolt: () -> Unit,
    onFlashCloud: () -> Unit,
    motionReducedBySystem: Boolean,
    onReduceTransparency: (Boolean) -> Unit,
    onReduceMotion: (Boolean) -> Unit,
    onIncreaseContrast: (Boolean) -> Unit,
    onClose: () -> Unit
) {
    val typo = PixelTheme.typography
    // Low, it leaves the sky and the glass free while the weather's sliders are moved
    var isLow by remember { mutableStateOf(false) }
    // Scrolls when the switches do not fit above the dock
    val maxHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } * (if (isLow) 0.40f else 0.74f)

    val parts by rememberLabParts()

    PixelLiquidGlassPanel(
        cornerRadius = 32.dp,
        // Its controls light up themselves
        touchGlow = false,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (parts < LAB_PARTS) maxHeight else 0.dp, max = maxHeight)
            // A touch between the controls must not reach the cards below
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } }
    ) {
        PixelGlassColumn(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "DISPLAY LAB",
                    style = typo.cardHeader,
                    modifier = Modifier.semantics { heading() }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabChip(if (isLow) "Higher" else "Lower", active = false, onClick = { isLow = !isLow })
                    LabChip("Refresh", active = false, onClick = onRefresh)
                    LabChip("Done", active = true, onClick = onClose)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = "Sky Mode (Live or a demo sky)", style = typo.caption)
                // Lazy, so that chips scrolled out of sight cost nothing
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    item(key = "live") {
                        LabChip(label = "Live", active = demoOverride == null, onClick = onSelectLive)
                    }
                    items(WeatherCondition.entries, key = { it.name }) { item ->
                        LabChip(
                            label = item.displayName,
                            active = demoOverride == item,
                            onClick = { onSelectCondition(item) }
                        )
                    }
                }
            }

            LabWearSection(wear, onWear, gravity)
            LabTreeSection(tree, onTree)
            LabFallSection(fall, onFall, prefs.compassEffects, onCompass, gravity, pose, onPoseChange)
            if (parts > 1) LabWaterSection(waves, onWaves, gravity)
            if (parts > 2) LabWallpaperSection()

            if (parts > 3) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = "Lightning (under a thunderstorm sky)", style = typo.caption)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LabChip("Bolt", active = false, onClick = onStrikeBolt)
                    LabChip("Cloud flash", active = false, onClick = onFlashCloud)
                }
            }

            if (parts > 3) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = "Frozen Glass (test the ice of the last city seen)", style = typo.caption)
                LabSwitch(
                    labels = LabColds.map { cold -> cold?.let { "${it.toInt()}°C" } ?: "Weather" },
                    selected = LabColds.indexOf(labColdC),
                    onSelect = { onLabCold(LabColds[it]) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (parts > 4) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = "Typography (hero temp stays pixel display)", style = typo.caption)
                LabSwitch(
                    labels = TypographyMode.entries.map { it.label },
                    selected = prefs.typographyMode.ordinal,
                    onSelect = { onSelectTypography(TypographyMode.entries[it]) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (parts > 4) Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LabSwitch(
                    labels = listOf("°C", "°F"),
                    selected = if (prefs.useFahrenheit) 1 else 0,
                    onSelect = { onToggleTempUnit(it == 1) },
                    modifier = Modifier.width(104.dp)
                )
                LabSwitch(
                    labels = WindUnit.entries.map { it.label },
                    selected = prefs.windUnit.ordinal,
                    onSelect = { onSelectWindUnit(WindUnit.entries[it]) },
                    modifier = Modifier.width(186.dp)
                )
            }

            if (parts > 5) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = "Glass Opacity", style = typo.caption)
                    Text(text = "${(prefs.tintAmount * 100).roundToInt()}", style = typo.caption)
                }
                PixelLiquidGlassSlider(
                    value = prefs.tintAmount,
                    onValueChange = onTintAmountChange,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Glass transparency" }
                )
            }

            if (parts > 5) Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "Pixel Grid Size", style = typo.caption)
                LabSwitch(
                    labels = PixelSizes.map { "${it.toInt()}px" },
                    selected = PixelSizes.indexOf(prefs.pixelSizePx).coerceAtLeast(0),
                    onSelect = { onPixelSizeChange(PixelSizes[it]) },
                    modifier = Modifier.width(156.dp)
                )
            }

            if (parts > 6) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "ACCESSIBILITY",
                    style = typo.cardHeader,
                    modifier = Modifier.semantics { heading() }
                )
                PixelSwitchRow("Reduce Transparency", prefs.reduceTransparency, onReduceTransparency)
                PixelSwitchRow(
                    label = "Reduce Motion",
                    checked = prefs.reduceMotion || motionReducedBySystem,
                    onCheckedChange = onReduceMotion,
                    note = if (motionReducedBySystem) "On: the system has animations removed" else null
                )
                PixelSwitchRow("Increase Contrast", prefs.increaseContrast, onIncreaseContrast)
            }
        }
    }
}

/**
 * How much of the lab is there. It opens with more than the panel has room for, and what lies below that
 * follows once it stands still, a part in each frame: all of it at once was a long stop on the way in.
 */
@Composable
private fun rememberLabParts(): State<Int> = produceState(1) {
    delay(LAB_OPENS_MS)
    while (value < LAB_PARTS) {
        withFrameNanos { }
        value++
    }
}

private const val LAB_PARTS = 7
private const val LAB_OPENS_MS = 250L

private val PixelSizes = listOf(PixelScale.FINEST, PixelScale.DEFAULT, PixelScale.BOLDEST)

/** Null leaves it to the weather. Then a hint of ice, half of it and all of it. */
private val LabColds = listOf(null, -1f, -5f, -12f)

/** The segmented lens with words in it. */
@Composable
private fun LabSwitch(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    PixelLiquidGlassSegmentedPill(
        selectedIndex = selected,
        onSelect = onSelect,
        itemCount = labels.size,
        height = 34.dp,
        modifier = modifier,
        itemLabel = { labels[it] }
    ) { index, isSelected ->
        Text(
            text = labels[index],
            style = PixelTheme.typography.caption.copy(
                color = if (isSelected) Color.White else PixelWeatherPalette.TextMuted,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
            ),
            maxLines = 1
        )
    }
}

@Composable
internal fun LabChip(label: String, active: Boolean, onClick: () -> Unit) {
    val touch = remember { GlassTouchState() }
    PixelLiquidGlassControl(
        touch = touch,
        customTint = if (active) Color(0xD92F86C4) else Color(0x4DB4C8DC),
        modifier = Modifier
            .trackGlassTouch(touch)
            .selectable(
                selected = active,
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Text(
            text = label,
            style = PixelTheme.typography.caption.copy(
                color = Color.White,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
            ),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
        )
    }
}

/** Rain, snow or fog made up in the Display Lab, for the sky and what falls from it. No figure on screen comes from it. */
internal data class LabFall(
    val kind: WeatherCondition = WeatherCondition.HEAVY_RAIN,
    val mmPerHour: Float = 4f,
    val windKmh: Float = 30f,
    /** Where the wind comes from, clockwise from north. */
    val windFromDeg: Float = 0f,
    val tempC: Float = 8f
) {
    fun scene(moonPhase: Float): WeatherSceneState = kind.toSceneState(moonPhase = moonPhase).copy(
        precipIntensity = if (kind.isFog) 0f else FallRate.share(mmPerHour, kind.isSnow),
        windMs = windKmh / KMH,
        gustMs = windKmh * GUSTS / KMH,
        windFromDeg = windFromDeg,
        tempC = tempC,
        humidityPct = HUMIDITY
    )

    fun of(kind: WeatherCondition): LabFall = copy(
        kind = kind,
        // What this kind mostly comes with
        tempC = if (kind.isSnow) SNOW_C else RAIN_C,
        mmPerHour = if (kind.isSnow) mmPerHour.coerceAtMost(FallRate.MOST_SNOW) else mmPerHour
    )

    companion object {
        private const val KMH = 3.6f
        private const val GUSTS = 1.35f
        private const val HUMIDITY = 90
        private const val SNOW_C = -5f
        private const val RAIN_C = 8f

        val KINDS = listOf(WeatherCondition.HEAVY_RAIN to "Rain", WeatherCondition.SNOW to "Snow", WeatherCondition.FOG to "Fog")

        /** The millimeters on a slider: as much room from 0.1 to 1 as from 1 to 10. */
        const val LEAST_MM = 0.1f
        fun mmAt(position: Float, most: Float): Float = LEAST_MM * exp(position * ln(most / LEAST_MM))
        fun positionOf(mm: Float, most: Float): Float = (ln(mm / LEAST_MM) / ln(most / LEAST_MM)).coerceIn(0f, 1f)
    }
}

/** How somebody stands in the wind, for one tap in the lab. */
internal enum class LabStance(val label: String) {
    FACING("Face the wind"),
    SIDE("Side on"),
    AWAY("Back to it"),
    OVERHEAD("Overhead"),
    TABLE("On a table"),
    WALKING("Walk into it");

    fun pose(windFromDeg: Float): ScreenGravity.Pose = when (this) {
        FACING -> ScreenGravity.Pose(0f, 0f, windFromDeg)
        SIDE -> ScreenGravity.Pose(0f, 0f, turned(windFromDeg + 90f))
        AWAY -> ScreenGravity.Pose(0f, 0f, turned(windFromDeg + 180f))
        OVERHEAD -> ScreenGravity.Pose(0f, 78f, windFromDeg)
        TABLE -> ScreenGravity.Pose(0f, -90f, windFromDeg)
        WALKING -> ScreenGravity.Pose(0f, 0f, windFromDeg, walk = 1.4f)
    }

    private fun turned(deg: Float) = deg % 360f
}

/**
 * The part of the lab for the rain, snow and fog around the viewer: what falls, and how the phone is
 * held in it, by hand or by its sensors.
 */
@Composable
internal fun LabFallSection(
    fall: LabFall?,
    onFall: (LabFall) -> Unit,
    isCompassOn: Boolean,
    onCompass: (Boolean) -> Unit,
    gravity: ScreenGravity,
    pose: ScreenGravity.Pose?,
    onPose: (ScreenGravity.Pose?) -> Unit
) {
    val typo = PixelTheme.typography
    val now = fall ?: LabFall()
    val most = if (now.kind.isSnow) FallRate.MOST_SNOW else FallRate.MOST_RAIN
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "RAIN, SNOW AND FOG AROUND YOU", style = typo.cardHeader, modifier = Modifier.semantics { heading() })
        PixelSwitchRow("Compass Effects", isCompassOn, onCompass)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((kind, name) in LabFall.KINDS) LabChip(name, active = fall?.kind == kind, onClick = { onFall(now.of(kind)) })
        }
        LabLine("${shortMm(now.mmPerHour)} mm/h", LabFall.positionOf(now.mmPerHour, most)) { onFall(now.copy(mmPerHour = LabFall.mmAt(it, most))) }
        LabLine("Wind ${now.windKmh.roundToInt()} km/h", now.windKmh / MOST_WIND_KMH) { onFall(now.copy(windKmh = it * MOST_WIND_KMH)) }
        LabLine("From ${now.windFromDeg.roundToInt()}° ${pointOf(now.windFromDeg)}", now.windFromDeg / 360f) { onFall(now.copy(windFromDeg = it * 360f)) }
        LabLine("Air ${now.tempC.roundToInt()} °C", (now.tempC - COLDEST_C) / (WARMEST_C - COLDEST_C)) {
            onFall(now.copy(tempC = COLDEST_C + it * (WARMEST_C - COLDEST_C)))
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            item(key = "phone") { LabChip("My phone", active = pose == null, onClick = { onPose(null) }) }
            items(LabStance.entries, key = { it.name }) { stance ->
                val itsPose = stance.pose(now.windFromDeg)
                LabChip(stance.label, active = pose == itsPose, onClick = { onPose(itsPose) })
            }
        }
        if (pose == null) SensorLine(gravity)
        val held = pose ?: ScreenGravity.Pose(0f, 0f)
        LabLine("Looks to ${held.heading.roundToInt()}° ${pointOf(held.heading)}", held.heading / 360f) { onPose(held.copy(heading = it * 360f)) }
        // To the right the screen faces the ground, to the left the ceiling
        LabLine("Pitch ${held.pitch.roundToInt()}°", held.pitch / 180f + 0.5f) { onPose(held.copy(pitch = ((it - 0.5f) * 180f).roundToInt().toFloat())) }
        LabLine("Lean ${held.lean.roundToInt()}°", held.lean / 180f + 0.5f) { onPose(held.copy(lean = ((it - 0.5f) * 180f).roundToInt().toFloat())) }
        LabLine("Walks ${tenths(held.walk)} m/s", held.walk / FASTEST_WALK) { onPose(held.copy(walk = it * FASTEST_WALK)) }
    }
}

/** The wave card with any height of waves, and the phone moved without anybody touching it. */
@Composable
private fun LabWaterSection(waves: Float?, onWaves: (Float?) -> Unit, gravity: ScreenGravity) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "Waves (in all cities), and a push for the water in the card", style = PixelTheme.typography.caption)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            items(LabSeas, key = { it ?: -1f }) { LabChip(it?.let { m -> "$m m" } ?: "Forecast", active = waves == it, onClick = { onWaves(it) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((name, jolt) in LabJolts) LabChip(name, active = false, onClick = { gravity.jolt(jolt) })
        }
    }
}

/** What to wear: which day the card is for, and how much of a frame it takes on this phone. */
@Composable
private fun LabWearSection(wear: LabWear, onWear: (LabWear) -> Unit, gravity: ScreenGravity) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "WHAT TO WEAR", style = PixelTheme.typography.cardHeader, modifier = Modifier.semantics { heading() })
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            items(LabWear.entries, key = { it.name }) { LabChip(it.label, active = wear == it, onClick = { onWear(it) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((name, jolt) in LabJolts) LabChip(name, active = false, onClick = { gravity.jolt(jolt) })
        }
        ClothesTimesLine()
    }
}

@Composable
private fun ClothesTimesLine() {
    var text by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            text = with(ClothesTimes) {
                "Clothes: move ${tenths(motionMs)} ms (work ${tenths(motionWorkMs)}), paint ${tenths(paintMs)} ms (work ${tenths(paintWorkMs)}), a picture every ${tenths(framesEach)} frames" + if (isAsleep) ", asleep" else ""
            }
            delay(300)
        }
    }
    Text(text = text, style = PixelTheme.typography.caption)
}

/** The large wind card with Moving Tree on: a wind, a day and snow of its own, and how much of a frame the tree takes on this phone. */
@Composable
private fun LabTreeSection(tree: LabTree?, onTree: (LabTree?) -> Unit) {
    val now = tree ?: LabTree()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "WIND TREE (large wind card, Moving Tree on)", style = PixelTheme.typography.cardHeader, modifier = Modifier.semantics { heading() })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LabChip("Forecast", active = tree == null, onClick = { onTree(null) })
            LabChip("Own wind", active = tree != null, onClick = { onTree(now) })
            LabChip("Send a gust", active = false, onClick = { onTree(now.copy(sent = now.sent + 1)) })
        }
        LabLine("Wind ${tenths(now.windMs)} m/s", now.windMs / MOST_WIND_MS) {
            val wind = it * MOST_WIND_MS
            onTree(now.copy(windMs = wind, gustMs = maxOf(now.gustMs, wind)))
        }
        LabLine("Gusts ${tenths(now.gustMs)} m/s", now.gustMs / MOST_GUST_MS) { onTree(now.copy(gustMs = maxOf(it * MOST_GUST_MS, now.windMs))) }
        LabLine("From ${now.fromDeg.roundToInt()}° ${pointOf(now.fromDeg)}", now.fromDeg / 360f) { onTree(now.copy(fromDeg = it * 360f)) }
        LabLine(dayOf(now.dayOfYear), (now.dayOfYear - 1) / 364f) { onTree(now.copy(dayOfYear = 1 + (it * 364f).roundToInt())) }
        LabLine("Snow lies ${(now.lies * 100).roundToInt()}%", now.lies) { onTree(now.copy(lies = (it * 20f).roundToInt() / 20f)) }
        LabLine("Falls ${tenths(now.fallsMm)} mm/h", now.fallsMm / FallRate.MOST_SNOW) { onTree(now.copy(fallsMm = (it * FallRate.MOST_SNOW * 5f).roundToInt() / 5f)) }
        TreeTimesLine()
    }
}

@Composable
private fun TreeTimesLine() {
    var text by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            text = with(TreeTimes) {
                "Tree: move ${tenths(motionMs)} ms, paint ${tenths(paintMs)} ms, a picture every ${tenths(framesEach)} frames, grown in ${firstMs.roundToInt()} ms" + if (isAsleep) ", asleep" else ""
            }
            delay(300)
        }
    }
    Text(text = text, style = PixelTheme.typography.caption)
}

private fun dayOf(dayOfYear: Int): String = LocalDate.ofYearDay(2027, dayOfYear).format(DateTimeFormatter.ofPattern("MMM d", Locale.US))

private const val MOST_WIND_MS = 30f
private const val MOST_GUST_MS = 45f

private val LabSeas = listOf(null, 0.2f, 1f, 2.5f, 5f)

/** In g. A second and a half pass first, to put the drawer away. */
private val LabJolts = listOf(
    "Swerve" to ScreenGravity.Jolt(LAB_WAITS_S + 0.44f) { if (it < LAB_WAITS_S) 0f else if (it < LAB_WAITS_S + 0.22f) -1.2f else 1.2f },
    "Shake" to ScreenGravity.Jolt(LAB_WAITS_S + 1.2f) { if (it < LAB_WAITS_S) 0f else 1.4f * sin((it - LAB_WAITS_S) * 6f * PI.toFloat()) }
)
private const val LAB_WAITS_S = 1.5f

/** Two days of the same sea. */
internal fun labSea(meters: Float): WaveForecast {
    val nowMs = System.currentTimeMillis()
    return WaveForecast(nowMs, (nowMs / 3_600_000L - 24) * 3600L, List(72) { meters })
}

/** What the phone's own sensors say, a few times a second. */
@Composable
private fun SensorLine(gravity: ScreenGravity) {
    var text by remember { mutableStateOf("") }
    LaunchedEffect(gravity) {
        while (true) {
            text = when (val r = gravity.reading()) {
                null -> if (gravity.hasCompass) "Sensors rest: nothing falls, or Gravity Effects are off" else "No compass or no gyroscope"
                else -> {
                    val north = r.heading?.let { "looks to ${it.roundToInt()}° ${pointOf(it)}, north ${(r.northTrust * 100).roundToInt()}% sure, " } ?: ""
                    "Phone: ${north}pitch ${r.pitch.roundToInt()}°, lean ${r.lean.roundToInt()}°, walks ${tenths(r.walk)} m/s"
                }
            }
            delay(200)
        }
    }
    Text(text = text, style = PixelTheme.typography.caption)
}

/** A name with its value, and the slider beside it. */
@Composable
private fun LabLine(name: String, position: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = name, style = PixelTheme.typography.caption, maxLines = 1, modifier = Modifier.width(132.dp))
        PixelLiquidGlassSlider(
            value = position.coerceIn(0f, 1f),
            onValueChange = onChange,
            modifier = Modifier.weight(1f).semantics { contentDescription = name }
        )
    }
}

private fun tenths(value: Float): String = "${(value * 10).roundToInt() / 10f}"
private fun shortMm(mm: Float): String = if (mm < 9.95f) tenths(mm) else "${mm.roundToInt()}"

private fun pointOf(deg: Float): String =
    listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[((deg / 45f).roundToInt() % 8 + 8) % 8]

private const val MOST_WIND_KMH = 100f
private const val COLDEST_C = -20f
private const val WARMEST_C = 25f
private const val FASTEST_WALK = 3f

@Composable
private fun LabWallpaperSection() {
    val context = LocalContext.current
    val lab = remember { WallpaperLab(context) }
    var weather by remember { mutableStateOf(lab.weather) }
    var waves by remember { mutableStateOf(lab.waves) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "Live wallpaper: weather and waves", style = PixelTheme.typography.caption)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            items(listOf<WeatherCondition?>(null) + WeatherCondition.entries, key = { it?.name ?: "live" }) { item ->
                LabChip(item?.displayName ?: "Forecast", active = weather == item, onClick = {
                    weather = item
                    lab.weather = item
                    Wallpapers.tell()
                })
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            items(listOf(-1f, 0.2f, 1f, 2.5f, 5f), key = { it }) { item ->
                LabChip(if (item < 0f) "Forecast" else "$item m", active = waves == item, onClick = {
                    waves = item
                    lab.waves = item
                    Wallpapers.tell()
                })
            }
        }
    }
}
