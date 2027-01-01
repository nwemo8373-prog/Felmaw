package com.example.ui

import android.app.Application
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.SoundEngine
import com.example.data.AppScreen
import com.example.data.CameraMode
import com.example.data.Difficulty
import com.example.data.GameCatalog
import com.example.data.GamePreferences
import com.example.data.GraphicsQuality
import com.example.data.GraphicsTechniqueInfo
import com.example.data.RaceHudSnapshot
import com.example.data.RacePhase
import com.example.data.RaceSettings
import com.example.data.SavedProfile
import com.example.data.TimeOfDay
import com.example.data.WeatherType
import com.example.engine.gl.NegmGlRenderer
import com.example.engine.physics.DriveControl
import com.example.engine.physics.RaceController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UiState(
    val screen: AppScreen = AppScreen.LOADING,
    val loadProgress: Float = 0.05f,
    val loadStatusAr: String = "جاري تجهيز محرك NEGM 3D...",
    val profile: SavedProfile = SavedProfile(),
    val hud: RaceHudSnapshot = RaceHudSnapshot(),
    val glError: String? = null,
    val statusBanner: String? = null,
    val gpuName: String = "OpenGL ES 3.0",
    val rtHardwareSupported: Boolean = true
)

class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = GamePreferences(application)
    val raceController = RaceController()
    val soundEngine = SoundEngine()

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    val renderer: NegmGlRenderer = NegmGlRenderer(
        raceController = raceController,
        onLoadProgress = { p, msg ->
            _uiState.update { st ->
                val nextScreen = if (p >= 1f && st.screen == AppScreen.LOADING) AppScreen.MAIN_MENU else st.screen
                st.copy(
                    loadProgress = p.coerceIn(0f, 1f),
                    loadStatusAr = msg,
                    screen = nextScreen,
                    gpuName = if (p >= 0.25f) getGpuSafe() else st.gpuName,
                    rtHardwareSupported = if (p >= 0.25f) getRtSupportSafe() else st.rtHardwareSupported
                )
            }
            if (p >= 1f) {
                syncRendererState(_uiState.value.profile, AppScreen.MAIN_MENU)
            }
        },
        onHudUpdate = { snap ->
            soundEngine.updateTelemetry(
                rpmRatio = if (snap.phase == RacePhase.RACING || snap.phase == RacePhase.COUNTDOWN) snap.rpmRatio else 0.14f,
                isDrifting = snap.isDrifting && snap.phase == RacePhase.RACING,
                isNitro = snap.nitroActive && snap.phase == RacePhase.RACING
            )
            _uiState.update { it.copy(hud = snap) }
        },
        onGlError = { err ->
            _uiState.update { it.copy(glError = err) }
        }
    )

    private fun getGpuSafe(): String = runCatching { renderer.getHardwareInfo() }.getOrDefault("GLES 3.0 GPU")
    private fun getRtSupportSafe(): Boolean = runCatching { renderer.isRayTracingHardwareReady() }.getOrDefault(true)

    init {
        raceController.collisionCallback = { intensity ->
            soundEngine.triggerCollision(intensity)
        }
        raceController.onRaceFinished = { points, timeSec, _ ->
            viewModelScope.launch {
                val trackId = _uiState.value.profile.selectedTrackId
                prefs.addPoints(points)
                prefs.recordBestTime(trackId, timeSec)
            }
        }
        viewModelScope.launch {
            prefs.profileFlow.collect { saved ->
                _uiState.update { it.copy(profile = saved) }
                soundEngine.setEnabled(saved.settings.audioEnabled)
                syncRendererState(saved, _uiState.value.screen)
            }
        }
        soundEngine.start()
    }

    private fun syncRendererState(profile: SavedProfile, screen: AppScreen) {
        renderer.currentScreen = screen
        renderer.selectedCarId = profile.selectedCarId
        renderer.selectedPaintId = profile.selectedPaintId
        renderer.selectedNeonId = profile.selectedNeonId
        renderer.selectedTrackId = profile.selectedTrackId
        renderer.desiredSettings = profile.settings
    }

    fun navigateTo(screen: AppScreen) {
        raceController.controlState.resetAll()
        if (screen != AppScreen.RACE) {
            soundEngine.updateTelemetry(0.14f, false, false)
        }
        _uiState.update { it.copy(screen = screen, statusBanner = null) }
        renderer.currentScreen = screen
    }

    fun startRace() {
        val profile = _uiState.value.profile
        syncRendererState(profile, AppScreen.RACE)
        renderer.requestStartRace()
        _uiState.update { it.copy(screen = AppScreen.RACE, statusBanner = null) }
    }

    fun restartRace() {
        raceController.controlState.resetAll()
        renderer.requestStartRace()
        raceController.setPaused(false)
    }

    fun togglePause() {
        val isPaused = raceController.phase == RacePhase.PAUSED
        raceController.setPaused(!isPaused)
        _uiState.update { it.copy(hud = raceController.buildHudSnapshot(it.hud.fps, renderer.activeReflectionModeLabel)) }
    }

    fun cycleCamera(): CameraMode {
        val mode = raceController.cycleCamera()
        _uiState.update { it.copy(hud = raceController.buildHudSnapshot(it.hud.fps, renderer.activeReflectionModeLabel)) }
        return mode
    }

    fun selectCar(carId: String) {
        val profile = _uiState.value.profile
        if (!profile.unlockedCars.contains(carId)) {
            _uiState.update { it.copy(statusBanner = "افتح السيارة أولاً بالنقاط") }
            return
        }
        val next = profile.copy(selectedCarId = carId)
        _uiState.update { it.copy(profile = next, statusBanner = null) }
        syncRendererState(next, nextScreen = _uiState.value.screen)
        viewModelScope.launch {
            prefs.saveSelection(next.selectedCarId, next.selectedPaintId, next.selectedNeonId, next.selectedTrackId)
        }
    }

    private fun syncRendererState(profile: SavedProfile, nextScreen: AppScreen, unused: Boolean = false) = syncRendererState(profile, nextScreen)

    fun buyOrSelectCar(carId: String) {
        val profile = _uiState.value.profile
        val car = GameCatalog.carById(carId)
        if (profile.unlockedCars.contains(carId)) {
            selectCar(carId)
            return
        }
        if (profile.points < car.price) {
            _uiState.update { it.copy(statusBanner = "تحتاج ${car.price - profile.points} نقطة إضافية") }
            return
        }
        viewModelScope.launch {
            val ok = prefs.unlockCar(carId, car.price)
            if (ok) {
                _uiState.update { it.copy(statusBanner = "تم فتح ${car.name}!") }
            }
        }
    }

    fun selectPaint(paintId: String) {
        val profile = _uiState.value.profile.copy(selectedPaintId = paintId)
        _uiState.update { it.copy(profile = profile) }
        syncRendererState(profile, _uiState.value.screen)
        viewModelScope.launch {
            prefs.saveSelection(profile.selectedCarId, profile.selectedPaintId, profile.selectedNeonId, profile.selectedTrackId)
        }
    }

    fun selectNeon(neonId: String) {
        val profile = _uiState.value.profile.copy(selectedNeonId = neonId)
        _uiState.update { it.copy(profile = profile) }
        syncRendererState(profile, _uiState.value.screen)
        viewModelScope.launch {
            prefs.saveSelection(profile.selectedCarId, profile.selectedPaintId, profile.selectedNeonId, profile.selectedTrackId)
        }
    }

    fun selectTrack(trackId: String) {
        val spec = GameCatalog.trackById(trackId)
        val cur = _uiState.value.profile
        val updatedSettings = cur.settings.copy(timeOfDay = spec.defaultTime, weather = spec.defaultWeather)
        val profile = cur.copy(selectedTrackId = trackId, settings = updatedSettings)
        _uiState.update { it.copy(profile = profile) }
        syncRendererState(profile, _uiState.value.screen)
        renderer.requestTrackRebuild()
        viewModelScope.launch {
            prefs.saveSelection(profile.selectedCarId, profile.selectedPaintId, profile.selectedNeonId, trackId)
            prefs.saveSettings(updatedSettings)
        }
    }

    fun updateSettings(transform: (RaceSettings) -> RaceSettings) {
        val cur = _uiState.value.profile
        val updated = transform(cur.settings)
        val profile = cur.copy(settings = updated)
        _uiState.update { it.copy(profile = profile) }
        soundEngine.setEnabled(updated.audioEnabled)
        syncRendererState(profile, _uiState.value.screen)
        viewModelScope.launch { prefs.saveSettings(updated) }
    }

    fun setQuality(q: GraphicsQuality) = updateSettings {
        it.copy(
            quality = q,
            rayTracingEnabled = q.allowRayTracing && _uiState.value.rtHardwareSupported,
            motionBlurEnabled = q != GraphicsQuality.LOW,
            bloomEnabled = q != GraphicsQuality.LOW
        )
    }

    fun setTimeOfDay(t: TimeOfDay) = updateSettings { it.copy(timeOfDay = t) }
    fun setWeather(w: WeatherType) = updateSettings { it.copy(weather = w) }
    fun setDifficulty(d: Difficulty) = updateSettings { it.copy(difficulty = d) }
    fun setLaps(laps: Int) = updateSettings { it.copy(laps = laps.coerceIn(1, 5)) }
    fun rotateGarage(deltaRad: Float) {
        renderer.garageYawOffset += deltaRad
    }

    // Touch controls wired directly to thread-safe ControlState
    fun onTouchControlDown(pointerId: Long, control: DriveControl) {
        raceController.controlState.onTouchDown(pointerId, control)
    }

    fun onTouchControlUp(pointerId: Long) {
        raceController.controlState.onTouchUp(pointerId)
    }

    fun resetAllControls() {
        raceController.controlState.resetAll()
    }

    // Full Keyboard support (W/S/A/D, Arrows, Space, Shift, C, R, P/Esc)
    fun handleKeyDown(keyCode: Int): Boolean {
        if (_uiState.value.screen != AppScreen.RACE) return false
        return when (keyCode) {
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP -> {
                raceController.controlState.onKeyDown(keyCode, DriveControl.GAS); true
            }
            KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN -> {
                raceController.controlState.onKeyDown(keyCode, DriveControl.BRAKE); true
            }
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT -> {
                raceController.controlState.onKeyDown(keyCode, DriveControl.STEER_LEFT); true
            }
            KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                raceController.controlState.onKeyDown(keyCode, DriveControl.STEER_RIGHT); true
            }
            KeyEvent.KEYCODE_SPACE -> {
                raceController.controlState.onKeyDown(keyCode, DriveControl.HANDBRAKE); true
            }
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> {
                raceController.controlState.onKeyDown(keyCode, DriveControl.NITRO); true
            }
            KeyEvent.KEYCODE_C -> {
                cycleCamera(); true
            }
            KeyEvent.KEYCODE_R -> {
                restartRace(); true
            }
            KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_ESCAPE -> {
                togglePause(); true
            }
            else -> false
        }
    }

    fun handleKeyUp(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> {
                raceController.controlState.onKeyUp(keyCode); true
            }
            else -> false
        }
    }

    fun graphicsTechniqueList(): List<GraphicsTechniqueInfo> {
        val s = _uiState.value.profile.settings
        val rtOn = s.rayTracingEnabled && s.quality.allowRayTracing && _uiState.value.rtHardwareSupported
        return listOf(
            GraphicsTechniqueInfo("1", "GPU Instancing", "glDrawElementsInstanced للمباني والأشجار والأعمدة", true),
            GraphicsTechniqueInfo("2", "Subdivision Surface", "تنعيم هندسي حقيقي لهيكل السيارة وزجاج المقصورة", true),
            GraphicsTechniqueInfo("3", "Bevel Geometry", "حواف مشطوفة للهيكل والجنوط والأرصفة والحواجز", true),
            GraphicsTechniqueInfo("4", "PBR Materials", "خامات Cook-Torrance (GGX + Fresnel + Smith)", true),
            GraphicsTechniqueInfo("5", "Clear Coat Layer", "طبقة ورنيش لامع مزدوجة لطلاء السيارات", true),
            GraphicsTechniqueInfo("6", "Ray Tracing (Hybrid)", if (rtOn) "انعكاسات Ray-Marched نشطة" else "بديل HDRI IBL تلقائي", rtOn),
            GraphicsTechniqueInfo("7", "Articulated Rig", "هيكل مترابط للعجلات والفرامل والمقود والمصابيح", true),
            GraphicsTechniqueInfo("8", "Suspension System", "نوابض ومخمدات 4 زوايا تستجيب للانعطاف والمطبات", true),
            GraphicsTechniqueInfo("9", "HDRI Environment", "خريطة إضاءة بيئية للنهار والغروب والليل", true),
            GraphicsTechniqueInfo("10", "Emission & Bloom", "إضاءة مصابيح وفرامل ونيون ونوافذ الأبراج", s.bloomEnabled),
            GraphicsTechniqueInfo("11", "Motion Blur", "تمويه سرعة شعاعي فوق 110 كم/س ومع النيترو", s.motionBlurEnabled),
            GraphicsTechniqueInfo("12", "ACES Tone Mapping", "معالجة سينمائية للألوان والتباين (Gamma 2.2)", true)
        )
    }

    override fun onCleared() {
        soundEngine.stop()
        super.onCleared()
    }
}
