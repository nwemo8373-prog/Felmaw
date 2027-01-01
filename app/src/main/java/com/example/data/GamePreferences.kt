package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.negmDataStore: DataStore<Preferences> by preferencesDataStore(name = "negm_racing_prefs")

data class SavedProfile(
    val points: Int = 2000,
    val unlockedCars: Set<String> = setOf("negm_gtr"),
    val selectedCarId: String = "negm_gtr",
    val selectedPaintId: String = "crimson",
    val selectedNeonId: String = "red",
    val selectedTrackId: String = "metro_night",
    val settings: RaceSettings = RaceSettings(),
    val bestTimes: Map<String, Float> = emptyMap()
)

class GamePreferences(private val context: Context) {

    private object Keys {
        val POINTS = intPreferencesKey("points")
        val UNLOCKED_CARS = stringSetPreferencesKey("unlocked_cars")
        val SELECTED_CAR = stringPreferencesKey("selected_car")
        val SELECTED_PAINT = stringPreferencesKey("selected_paint")
        val SELECTED_NEON = stringPreferencesKey("selected_neon")
        val SELECTED_TRACK = stringPreferencesKey("selected_track")
        val QUALITY = stringPreferencesKey("graphics_quality")
        val TIME_OF_DAY = stringPreferencesKey("time_of_day")
        val WEATHER = stringPreferencesKey("weather")
        val DIFFICULTY = stringPreferencesKey("difficulty")
        val RAY_TRACING = booleanPreferencesKey("ray_tracing")
        val MOTION_BLUR = booleanPreferencesKey("motion_blur")
        val BLOOM = booleanPreferencesKey("bloom")
        val AUDIO = booleanPreferencesKey("audio")
        val SENSITIVITY = floatPreferencesKey("steering_sensitivity")
        val LAPS = intPreferencesKey("laps")
        fun bestTime(trackId: String) = floatPreferencesKey("best_time_$trackId")
    }

    val profileFlow: Flow<SavedProfile> = context.negmDataStore.data.map { prefs ->
        val bests = mutableMapOf<String, Float>()
        GameCatalog.tracks.forEach { t ->
            prefs[Keys.bestTime(t.id)]?.let { bests[t.id] = it }
        }
        SavedProfile(
            points = prefs[Keys.POINTS] ?: 2000,
            unlockedCars = prefs[Keys.UNLOCKED_CARS] ?: setOf("negm_gtr"),
            selectedCarId = prefs[Keys.SELECTED_CAR] ?: "negm_gtr",
            selectedPaintId = prefs[Keys.SELECTED_PAINT] ?: "crimson",
            selectedNeonId = prefs[Keys.SELECTED_NEON] ?: "red",
            selectedTrackId = prefs[Keys.SELECTED_TRACK] ?: "metro_night",
            settings = RaceSettings(
                quality = prefs[Keys.QUALITY]?.let { runCatching { GraphicsQuality.valueOf(it) }.getOrNull() } ?: GraphicsQuality.HIGH,
                timeOfDay = prefs[Keys.TIME_OF_DAY]?.let { runCatching { TimeOfDay.valueOf(it) }.getOrNull() } ?: TimeOfDay.NIGHT,
                weather = prefs[Keys.WEATHER]?.let { runCatching { WeatherType.valueOf(it) }.getOrNull() } ?: WeatherType.CLEAR,
                difficulty = prefs[Keys.DIFFICULTY]?.let { runCatching { Difficulty.valueOf(it) }.getOrNull() } ?: Difficulty.NORMAL,
                rayTracingEnabled = prefs[Keys.RAY_TRACING] ?: true,
                motionBlurEnabled = prefs[Keys.MOTION_BLUR] ?: true,
                bloomEnabled = prefs[Keys.BLOOM] ?: true,
                audioEnabled = prefs[Keys.AUDIO] ?: true,
                steeringSensitivity = prefs[Keys.SENSITIVITY] ?: 1.0f,
                laps = prefs[Keys.LAPS] ?: 3
            ),
            bestTimes = bests
        )
    }

    suspend fun saveSelection(carId: String, paintId: String, neonId: String, trackId: String) {
        context.negmDataStore.edit { prefs ->
            prefs[Keys.SELECTED_CAR] = carId
            prefs[Keys.SELECTED_PAINT] = paintId
            prefs[Keys.SELECTED_NEON] = neonId
            prefs[Keys.SELECTED_TRACK] = trackId
        }
    }

    suspend fun saveSettings(settings: RaceSettings) {
        context.negmDataStore.edit { prefs ->
            prefs[Keys.QUALITY] = settings.quality.name
            prefs[Keys.TIME_OF_DAY] = settings.timeOfDay.name
            prefs[Keys.WEATHER] = settings.weather.name
            prefs[Keys.DIFFICULTY] = settings.difficulty.name
            prefs[Keys.RAY_TRACING] = settings.rayTracingEnabled
            prefs[Keys.MOTION_BLUR] = settings.motionBlurEnabled
            prefs[Keys.BLOOM] = settings.bloomEnabled
            prefs[Keys.AUDIO] = settings.audioEnabled
            prefs[Keys.SENSITIVITY] = settings.steeringSensitivity
            prefs[Keys.LAPS] = settings.laps
        }
    }

    suspend fun addPoints(delta: Int) {
        context.negmDataStore.edit { prefs ->
            val current = prefs[Keys.POINTS] ?: 2000
            prefs[Keys.POINTS] = (current + delta).coerceAtLeast(0)
        }
    }

    suspend fun unlockCar(carId: String, cost: Int): Boolean {
        var success = false
        context.negmDataStore.edit { prefs ->
            val current = prefs[Keys.POINTS] ?: 2000
            val unlocked = (prefs[Keys.UNLOCKED_CARS] ?: setOf("negm_gtr")).toMutableSet()
            if (unlocked.contains(carId)) {
                success = true
                return@edit
            }
            if (current >= cost) {
                prefs[Keys.POINTS] = current - cost
                unlocked.add(carId)
                prefs[Keys.UNLOCKED_CARS] = unlocked
                prefs[Keys.SELECTED_CAR] = carId
                success = true
            }
        }
        return success
    }

    suspend fun recordBestTime(trackId: String, timeSec: Float) {
        context.negmDataStore.edit { prefs ->
            val existing = prefs[Keys.bestTime(trackId)]
            if (existing == null || timeSec < existing) {
                prefs[Keys.bestTime(trackId)] = timeSec
            }
        }
    }
}
