package com.example

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppScreen
import com.example.data.RacePhase
import com.example.ui.GameViewModel
import com.example.ui.components.GlViewport
import com.example.ui.screens.CarsScreen
import com.example.ui.screens.CountdownOverlay
import com.example.ui.screens.FinishResultsOverlay
import com.example.ui.screens.GarageScreen
import com.example.ui.screens.LoadingScreen
import com.example.ui.screens.MainMenuScreen
import com.example.ui.screens.PauseOverlay
import com.example.ui.screens.RaceHudScreen
import com.example.ui.screens.RotateToLandscapeOverlay
import com.example.ui.screens.SettingsAndGraphicsScreen
import com.example.ui.screens.TracksScreen
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    private val viewModel: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Orientation is already locked to sensorLandscape in AndroidManifest.xml
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        hideSystemBars()

        setContent {
            MyApplicationTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                // Handle Android Back cleanly on every screen
                BackHandler(enabled = state.screen != AppScreen.MAIN_MENU && state.screen != AppScreen.LOADING) {
                    when (state.screen) {
                        AppScreen.RACE -> viewModel.togglePause()
                        else -> viewModel.navigateTo(AppScreen.MAIN_MENU)
                    }
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isPortrait = maxWidth < maxHeight

                    // Single persistent OpenGL ES 3.0 viewport underneath all screens for instant transitions
                    GlViewport(
                        renderer = viewModel.renderer,
                        modifier = Modifier.fillMaxSize()
                    )

                    when (state.screen) {
                        AppScreen.LOADING -> {
                            LoadingScreen(
                                progress = state.loadProgress,
                                statusAr = state.loadStatusAr,
                                glError = state.glError
                            )
                        }
                        AppScreen.MAIN_MENU -> {
                            MainMenuScreen(
                                profile = state.profile,
                                reflectionMode = viewModel.renderer.activeReflectionModeLabel,
                                onStartRace = { viewModel.startRace() },
                                onNavigate = { viewModel.navigateTo(it) }
                            )
                        }
                        AppScreen.GARAGE -> {
                            GarageScreen(
                                profile = state.profile,
                                statusBanner = state.statusBanner,
                                onBack = { viewModel.navigateTo(AppScreen.MAIN_MENU) },
                                onRotateCar = { viewModel.rotateGarage(it) },
                                onSelectPaint = { viewModel.selectPaint(it) },
                                onSelectNeon = { viewModel.selectNeon(it) },
                                onStartRace = { viewModel.startRace() }
                            )
                        }
                        AppScreen.CARS -> {
                            CarsScreen(
                                profile = state.profile,
                                statusBanner = state.statusBanner,
                                onBack = { viewModel.navigateTo(AppScreen.MAIN_MENU) },
                                onRotateCar = { viewModel.rotateGarage(it) },
                                onCarAction = { viewModel.buyOrSelectCar(it) }
                            )
                        }
                        AppScreen.TRACKS -> {
                            TracksScreen(
                                profile = state.profile,
                                onBack = { viewModel.navigateTo(AppScreen.MAIN_MENU) },
                                onSelectTrack = { viewModel.selectTrack(it) },
                                onSelectDifficulty = { viewModel.setDifficulty(it) },
                                onSelectTime = { viewModel.setTimeOfDay(it) },
                                onSelectWeather = { viewModel.setWeather(it) },
                                onSelectLaps = { viewModel.setLaps(it) },
                                onStartRace = { viewModel.startRace() }
                            )
                        }
                        AppScreen.SETTINGS, AppScreen.GRAPHICS -> {
                            SettingsAndGraphicsScreen(
                                isGraphicsTab = state.screen == AppScreen.GRAPHICS,
                                profile = state.profile,
                                gpuName = state.gpuName,
                                rtSupported = state.rtHardwareSupported,
                                techniques = viewModel.graphicsTechniqueList(),
                                onBack = { viewModel.navigateTo(AppScreen.MAIN_MENU) },
                                onQualityChange = { viewModel.setQuality(it) },
                                onUpdateSettings = { viewModel.updateSettings(it) }
                            )
                        }
                        AppScreen.RACE -> {
                            RaceHudScreen(
                                hud = state.hud,
                                onControlDown = { pid, ctrl -> viewModel.onTouchControlDown(pid, ctrl) },
                                onControlUp = { pid -> viewModel.onTouchControlUp(pid) },
                                onResetControls = { viewModel.resetAllControls() },
                                onCycleCamera = { viewModel.cycleCamera() },
                                onTogglePause = { viewModel.togglePause() }
                            )

                            when (state.hud.phase) {
                                RacePhase.COUNTDOWN -> CountdownOverlay(count = state.hud.countdownValue)
                                RacePhase.PAUSED -> PauseOverlay(
                                    onResume = { viewModel.togglePause() },
                                    onRestart = { viewModel.restartRace() },
                                    onMainMenu = { viewModel.navigateTo(AppScreen.MAIN_MENU) }
                                )
                                RacePhase.FINISHED -> FinishResultsOverlay(
                                    hud = state.hud,
                                    onRestart = { viewModel.restartRace() },
                                    onGarage = { viewModel.navigateTo(AppScreen.GARAGE) },
                                    onMainMenu = { viewModel.navigateTo(AppScreen.MAIN_MENU) }
                                )
                                RacePhase.RACING -> Unit
                            }
                        }
                    }

                    // Fallback prompt if device/window ever forces portrait orientation
                    if (isPortrait) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            RotateToLandscapeOverlay()
                        }
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        } else {
            // Immediately release all held controls on focus loss (prevents stuck keys!)
            viewModel.resetAllControls()
        }
    }

    override fun onPause() {
        viewModel.resetAllControls()
        super.onPause()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (event != null && event.repeatCount == 0) {
            if (viewModel.handleKeyDown(keyCode)) return true
        } else if (event != null && event.repeatCount > 0) {
            // Swallow key repeats cleanly for driving keys so state never glitches
            if (viewModel.handleKeyDown(keyCode)) return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (viewModel.handleKeyUp(keyCode)) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
