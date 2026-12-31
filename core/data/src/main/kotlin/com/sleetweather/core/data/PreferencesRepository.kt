package com.sleetweather.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.CardLayout
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.DistanceUnit
import com.sleetweather.core.model.HdrIntensity
import com.sleetweather.core.model.LocationAnswers
import com.sleetweather.core.model.PixelScale
import com.sleetweather.core.model.PostcardShape
import com.sleetweather.core.model.PostcardStyle
import com.sleetweather.core.model.PrecipUnit
import com.sleetweather.core.model.PressureUnit
import com.sleetweather.core.model.TypographyMode
import com.sleetweather.core.model.WaveForm
import com.sleetweather.core.model.WearForm
import com.sleetweather.core.model.WindForm
import com.sleetweather.core.model.WindUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.weatherPrefsStore: DataStore<Preferences> by preferencesDataStore(
    name = "pixel_weather_prefs"
)

class PreferencesRepository(private val context: Context) {
    private val keyTypography = stringPreferencesKey("typography_mode")
    private val keyTintAmount = floatPreferencesKey("tint_amount")
    private val keyPixelSize = floatPreferencesKey("pixel_size_px")
    private val keyUseFahrenheit = booleanPreferencesKey("use_fahrenheit")
    private val keySystemTemperature = booleanPreferencesKey("system_temperature")
    private val keyWindUnit = stringPreferencesKey("wind_unit")
    private val keyPrecipUnit = stringPreferencesKey("precip_unit")
    private val keyPressureUnit = stringPreferencesKey("pressure_unit")
    private val keyDistanceUnit = stringPreferencesKey("distance_unit")
    private val keySelectedLoc = stringPreferencesKey("selected_location_id")
    private val keyReduceTransparency = booleanPreferencesKey("reduce_transparency")
    private val keyReduceMotion = booleanPreferencesKey("reduce_motion")
    private val keyIncreaseContrast = booleanPreferencesKey("increase_contrast")
    private val keyHdrEnabled = booleanPreferencesKey("hdr_enabled")
    private val keyHdrIntensity = floatPreferencesKey("hdr_intensity")
    private val keyVibrations = booleanPreferencesKey("vibrations")
    private val keyFrozenGlass = booleanPreferencesKey("frozen_glass")
    private val keyGravityEffects = booleanPreferencesKey("gravity_effects")
    private val keyCityLandmarks = booleanPreferencesKey("city_landmarks")
    private val keyCards = stringPreferencesKey("cards")
    private val keyWaveCard = booleanPreferencesKey("wave_card_everywhere")
    private val keyWaveForm = stringPreferencesKey("wave_form")
    private val keyWearForm = stringPreferencesKey("wear_form")
    private val keyWindForm = stringPreferencesKey("wind_form")
    private val keyPostcardStyle = stringPreferencesKey("postcard_style")
    private val keyPostcardShape = stringPreferencesKey("postcard_shape")
    private val keyCompassEffects = booleanPreferencesKey("compass_effects")
    private val keyLocationAsked = longPreferencesKey("location_asked")
    private val keyLocationTurnedOff = booleanPreferencesKey("location_turned_off")
    private val keyLocationBlocked = booleanPreferencesKey("location_blocked")
    private val keyBackgroundLocationPrompted = longPreferencesKey("background_location_prompted")

    val preferences: Flow<AppPreferences> = context.applicationContext.weatherPrefsStore.data.map { p ->
        val typo = p[keyTypography]
            ?.let { runCatching { TypographyMode.valueOf(it) }.getOrNull() }
            ?: TypographyMode.CRISP_PIXEL_SANS
        val wind = p[keyWindUnit]
            ?.let { runCatching { WindUnit.valueOf(it) }.getOrNull() }
            ?: WindUnit.MS

        val usesSystemTemperature = p[keySystemTemperature] ?: false

        AppPreferences(
            typographyMode = typo,
            tintAmount = (p[keyTintAmount] ?: 0f).coerceIn(0f, 1f),
            pixelSizePx = PixelScale.clean(p[keyPixelSize] ?: PixelScale.DEFAULT),
            useFahrenheit = if (usesSystemTemperature) systemUsesFahrenheit() else p[keyUseFahrenheit] ?: false,
            usesSystemTemperature = usesSystemTemperature,
            windUnit = wind,
            precipUnit = PrecipUnit.entries.firstOrNull { it.name == p[keyPrecipUnit] } ?: PrecipUnit.MM,
            pressureUnit = PressureUnit.entries.firstOrNull { it.name == p[keyPressureUnit] } ?: PressureUnit.HPA,
            distanceUnit = DistanceUnit.entries.firstOrNull { it.name == p[keyDistanceUnit] } ?: DistanceUnit.KM,
            selectedLocationId = p[keySelectedLoc] ?: DefaultLocations.MY_LOCATION_ID,
            reduceTransparency = p[keyReduceTransparency] ?: false,
            reduceMotion = p[keyReduceMotion] ?: false,
            increaseContrast = p[keyIncreaseContrast] ?: false,
            hdrEnabled = p[keyHdrEnabled] ?: false,
            hdrIntensity = HdrIntensity.clean(p[keyHdrIntensity] ?: HdrIntensity.DEFAULT),
            vibrations = p[keyVibrations] ?: true,
            frozenGlass = p[keyFrozenGlass] ?: true,
            gravityEffects = p[keyGravityEffects] ?: true,
            cityLandmarks = p[keyCityLandmarks] ?: false,
            cardLayout = CardLayout.of(p[keyCards], keepsWaves = p[keyWaveCard] ?: true),
            waveForm = WaveForm.of(p[keyWaveForm]),
            wearForm = WearForm.of(p[keyWearForm]),
            windForm = WindForm.of(p[keyWindForm]),
            compassEffects = p[keyCompassEffects] ?: false,
            postcardStyle = PostcardStyle.of(p[keyPostcardStyle]),
            postcardShape = PostcardShape.of(p[keyPostcardShape])
        )
    }

    suspend fun setTypographyMode(mode: TypographyMode) {
        context.applicationContext.weatherPrefsStore.edit { it[keyTypography] = mode.name }
    }

    suspend fun setTintAmount(value: Float) {
        context.applicationContext.weatherPrefsStore.edit { it[keyTintAmount] = value.coerceIn(0f, 1f) }
    }

    suspend fun setPixelSizePx(px: Float) {
        context.applicationContext.weatherPrefsStore.edit { it[keyPixelSize] = PixelScale.clean(px) }
    }

    suspend fun setUseFahrenheit(useFahrenheit: Boolean) {
        context.applicationContext.weatherPrefsStore.edit {
            it[keyUseFahrenheit] = useFahrenheit
            it[keySystemTemperature] = false
        }
    }

    suspend fun useSystemTemperature() {
        context.applicationContext.weatherPrefsStore.edit { it[keySystemTemperature] = true }
    }

    /** Every unit back to what is customary in the phone's region. */
    suspend fun restoreDefaultUnits() {
        val units = RegionalUnits.current()
        context.applicationContext.weatherPrefsStore.edit {
            it[keySystemTemperature] = true
            it[keyWindUnit] = units.wind.name
            it[keyPrecipUnit] = units.precip.name
            it[keyPressureUnit] = units.pressure.name
            it[keyDistanceUnit] = units.distance.name
        }
    }

    suspend fun setWindUnit(unit: WindUnit) {
        context.applicationContext.weatherPrefsStore.edit { it[keyWindUnit] = unit.name }
    }

    suspend fun setPrecipUnit(unit: PrecipUnit) {
        context.applicationContext.weatherPrefsStore.edit { it[keyPrecipUnit] = unit.name }
    }

    suspend fun setPressureUnit(unit: PressureUnit) {
        context.applicationContext.weatherPrefsStore.edit { it[keyPressureUnit] = unit.name }
    }

    suspend fun setDistanceUnit(unit: DistanceUnit) {
        context.applicationContext.weatherPrefsStore.edit { it[keyDistanceUnit] = unit.name }
    }

    suspend fun setReduceTransparency(enabled: Boolean) {
        context.applicationContext.weatherPrefsStore.edit { it[keyReduceTransparency] = enabled }
    }

    suspend fun setReduceMotion(enabled: Boolean) {
        context.applicationContext.weatherPrefsStore.edit { it[keyReduceMotion] = enabled }
    }

    suspend fun setIncreaseContrast(enabled: Boolean) {
        context.applicationContext.weatherPrefsStore.edit { it[keyIncreaseContrast] = enabled }
    }

    suspend fun setHdrEnabled(enabled: Boolean) {
        context.applicationContext.weatherPrefsStore.edit { it[keyHdrEnabled] = enabled }
    }

    suspend fun setHdrIntensity(value: Float) {
        context.applicationContext.weatherPrefsStore.edit { it[keyHdrIntensity] = HdrIntensity.clean(value) }
    }

    suspend fun setVibrations(enabled: Boolean) {
        context.applicationContext.weatherPrefsStore.edit { it[keyVibrations] = enabled }
    }

    suspend fun setFrozenGlass(enabled: Boolean) {
        context.applicationContext.weatherPrefsStore.edit { it[keyFrozenGlass] = enabled }
    }

    suspend fun setGravityEffects(enabled: Boolean) {
        context.applicationContext.weatherPrefsStore.edit { it[keyGravityEffects] = enabled }
    }

    suspend fun setCityLandmarks(enabled: Boolean) {
        context.applicationContext.weatherPrefsStore.edit { it[keyCityLandmarks] = enabled }
    }

    /** The standard layout is not stored, so whoever never changed theirs gets a better one of a later version. */
    suspend fun setCardLayout(layout: CardLayout) {
        context.applicationContext.weatherPrefsStore.edit {
            if (layout.hasStandardCards) it.remove(keyCards) else it[keyCards] = layout.text()
            it[keyWaveCard] = layout.keepsWaves
        }
    }

    suspend fun setWaveForm(form: WaveForm) {
        context.applicationContext.weatherPrefsStore.edit { it[keyWaveForm] = form.id }
    }

    suspend fun setWearForm(form: WearForm) {
        context.applicationContext.weatherPrefsStore.edit { it[keyWearForm] = form.id }
    }

    suspend fun setWindForm(form: WindForm) {
        context.applicationContext.weatherPrefsStore.edit { it[keyWindForm] = form.id }
    }

    suspend fun setPostcard(style: PostcardStyle, shape: PostcardShape) {
        context.applicationContext.weatherPrefsStore.edit {
            it[keyPostcardStyle] = style.id
            it[keyPostcardShape] = shape.id
        }
    }

    suspend fun setCompassEffects(enabled: Boolean) {
        context.applicationContext.weatherPrefsStore.edit { it[keyCompassEffects] = enabled }
    }

    /**
     * Null if none were ever stored, as after an older version. Kept with the time of installation: a
     * backup restored on a new phone has been asked nothing there.
     */
    suspend fun locationAnswers(): LocationAnswers? {
        val p = context.applicationContext.weatherPrefsStore.data.first()
        if (keyLocationBlocked !in p) return null
        val wasAsked = p[keyLocationAsked] == installedAtMs()
        return LocationAnswers(
            wasAsked = wasAsked,
            isTurnedOff = p[keyLocationTurnedOff] ?: false,
            isBlocked = wasAsked && p[keyLocationBlocked] ?: false
        )
    }

    suspend fun setLocationAnswers(answers: LocationAnswers) {
        context.applicationContext.weatherPrefsStore.edit {
            if (answers.wasAsked) it[keyLocationAsked] = installedAtMs() else it.remove(keyLocationAsked)
            it[keyLocationTurnedOff] = answers.isTurnedOff
            it[keyLocationBlocked] = answers.isBlocked
        }
    }

    /** True once the background widget location explanation has been shown on this installation. */
    suspend fun wasBackgroundLocationPrompted(): Boolean {
        val p = context.applicationContext.weatherPrefsStore.data.first()
        return p[keyBackgroundLocationPrompted] == installedAtMs()
    }

    suspend fun markBackgroundLocationPrompted() {
        context.applicationContext.weatherPrefsStore.edit {
            it[keyBackgroundLocationPrompted] = installedAtMs()
        }
    }

    private fun installedAtMs(): Long = context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime

    suspend fun setSelectedLocationId(id: String) {
        context.applicationContext.weatherPrefsStore.edit { it[keySelectedLoc] = id }
    }
}
