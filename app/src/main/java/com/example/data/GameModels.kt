package com.example.data

import com.example.R

enum class AppScreen {
    LOADING,
    MAIN_MENU,
    GARAGE,
    CARS,
    TRACKS,
    SETTINGS,
    GRAPHICS,
    RACE
}

enum class GraphicsQuality(val labelAr: String, val labelEn: String, val instanceScale: Float, val rainCount: Int, val bloomStrength: Float, val motionBlurScale: Float, val allowRayTracing: Boolean, val skidLimit: Int) {
    LOW("منخفض", "LOW", 0.38f, 0, 0.2f, 0.0f, false, 60),
    MEDIUM("متوسط", "MEDIUM", 0.65f, 180, 0.5f, 0.35f, false, 140),
    HIGH("عالي", "HIGH", 0.90f, 360, 0.85f, 0.70f, true, 240),
    ULTRA("فائق", "ULTRA", 1.0f, 620, 1.15f, 1.0f, true, 360)
}

enum class TimeOfDay(val labelAr: String, val labelEn: String) {
    DAY("نهار", "DAY"),
    SUNSET("غروب", "SUNSET"),
    NIGHT("ليل", "NIGHT")
}

enum class WeatherType(val labelAr: String, val labelEn: String) {
    CLEAR("صحو", "CLEAR"),
    RAIN("ممطر", "RAIN")
}

enum class Difficulty(val labelAr: String, val labelEn: String, val aiSpeedMultiplier: Float, val rewardMultiplier: Float) {
    EASY("سهل", "EASY", 0.78f, 1.0f),
    NORMAL("متوسط", "NORMAL", 0.92f, 1.35f),
    PRO("محترف", "PRO", 1.05f, 1.8f)
}

enum class CameraMode(val labelAr: String, val labelEn: String) {
    CHASE("خلف السيارة", "CHASE"),
    CLOSE("قريبة", "CLOSE"),
    COCKPIT("المقصورة", "COCKPIT"),
    SIDE("جانبية", "SIDE"),
    CINEMATIC("سينمائية", "CINEMATIC");

    fun next(): CameraMode = entries[(ordinal + 1) % entries.size]
}

enum class CarBodyStyle {
    SPORT_COUPE,
    WIDEBODY_MUSCLE,
    HYPER_WEDGE,
    PROTOTYPE_GT
}

data class PaintPreset(
    val id: String,
    val nameAr: String,
    val r: Float,
    val g: Float,
    val b: Float,
    val metallic: Float,
    val roughness: Float,
    val clearCoat: Float
) {
    val argb: Long
        get() {
            val ir = (r.coerceIn(0f, 1f) * 255).toInt()
            val ig = (g.coerceIn(0f, 1f) * 255).toInt()
            val ib = (b.coerceIn(0f, 1f) * 255).toInt()
            return (0xFFL shl 24) or (ir.toLong() shl 16) or (ig.toLong() shl 8) or ib.toLong()
        }
}

data class NeonPreset(
    val id: String,
    val nameAr: String,
    val r: Float,
    val g: Float,
    val b: Float,
    val enabled: Boolean = true
) {
    val argb: Long
        get() {
            val ir = (r.coerceIn(0f, 1f) * 255).toInt()
            val ig = (g.coerceIn(0f, 1f) * 255).toInt()
            val ib = (b.coerceIn(0f, 1f) * 255).toInt()
            return (0xFFL shl 24) or (ir.toLong() shl 16) or (ig.toLong() shl 8) or ib.toLong()
        }
}

data class CarSpec(
    val id: String,
    val name: String,
    val subtitleAr: String,
    val bodyStyle: CarBodyStyle,
    val price: Int,
    val maxSpeedKmh: Float,
    val acceleration: Float,
    val handling: Float,
    val driftControl: Float,
    val nitroPower: Float,
    val defaultPaintId: String,
    val wheelRadius: Float = 0.36f,
    val wheelbase: Float = 2.68f,
    val trackWidth: Float = 1.68f,
    val length: Float = 4.55f,
    val width: Float = 1.98f,
    val height: Float = 1.24f,
    val spoilerHeight: Float = 0.28f
)

data class TrackSpec(
    val id: String,
    val name: String,
    val nameAr: String,
    val lengthLabel: String,
    val defaultTime: TimeOfDay,
    val defaultWeather: WeatherType,
    val defaultLaps: Int,
    val roadWidth: Float,
    val difficultyLabel: String,
    val previewResId: Int,
    val tunnelStartFrac: Float,
    val tunnelEndFrac: Float,
    val bridgeStartFrac: Float,
    val bridgeEndFrac: Float,
    val accentR: Float,
    val accentG: Float,
    val accentB: Float
)

data class RaceSettings(
    val quality: GraphicsQuality = GraphicsQuality.HIGH,
    val timeOfDay: TimeOfDay = TimeOfDay.NIGHT,
    val weather: WeatherType = WeatherType.CLEAR,
    val difficulty: Difficulty = Difficulty.NORMAL,
    val rayTracingEnabled: Boolean = true,
    val motionBlurEnabled: Boolean = true,
    val bloomEnabled: Boolean = true,
    val audioEnabled: Boolean = true,
    val steeringSensitivity: Float = 1.0f,
    val laps: Int = 3
)

enum class RacePhase {
    COUNTDOWN,
    RACING,
    PAUSED,
    FINISHED
}

data class CarResultEntry(
    val name: String,
    val isPlayer: Boolean,
    val rank: Int,
    val finishTimeSec: Float,
    val carColorHex: Long
)

data class RaceHudSnapshot(
    val phase: RacePhase = RacePhase.COUNTDOWN,
    val countdownValue: Int = 3,
    val speedKmh: Int = 0,
    val rpmRatio: Float = 0f,
    val gear: Int = 1,
    val nitroRatio: Float = 1f,
    val nitroActive: Boolean = false,
    val isDrifting: Boolean = false,
    val driftComboScore: Int = 0,
    val totalDriftScore: Int = 0,
    val lap: Int = 1,
    val totalLaps: Int = 3,
    val position: Int = 1,
    val totalCars: Int = 4,
    val distanceMeters: Float = 0f,
    val raceTimeSec: Float = 0f,
    val wrongWay: Boolean = false,
    val cameraMode: CameraMode = CameraMode.CHASE,
    val topSpeedKmh: Int = 0,
    val collisionFlash: Float = 0f,
    val pointsEarned: Int = 0,
    val results: List<CarResultEntry> = emptyList(),
    val fps: Int = 60,
    val activeReflectionMode: String = "IBL + SSR",
    val minimapPoints: List<Pair<Float, Float>> = emptyList(),
    val carDots: List<Triple<Float, Float, Boolean>> = emptyList()
)

data class GraphicsTechniqueInfo(
    val id: String,
    val name: String,
    val detailAr: String,
    val isActive: Boolean
)

object GameCatalog {
    val paints = listOf(
        PaintPreset("crimson", "أحمر قرمزي", 0.88f, 0.07f, 0.14f, 0.72f, 0.18f, 1.0f),
        PaintPreset("obsidian", "أسود كربوني", 0.06f, 0.07f, 0.09f, 0.82f, 0.16f, 1.0f),
        PaintPreset("cyan_pulse", "سماوي نيون", 0.04f, 0.68f, 0.86f, 0.76f, 0.18f, 1.0f),
        PaintPreset("pearl_white", "أبيض لؤلؤي", 0.90f, 0.91f, 0.94f, 0.45f, 0.20f, 1.0f),
        PaintPreset("solar_gold", "ذهبي رياضي", 0.92f, 0.62f, 0.08f, 0.85f, 0.16f, 1.0f),
        PaintPreset("stealth_silver", "فضي تيتانيوم", 0.62f, 0.65f, 0.70f, 0.90f, 0.20f, 0.95f),
        PaintPreset("viper_purple", "بنفسجي معدني", 0.42f, 0.10f, 0.76f, 0.80f, 0.17f, 1.0f),
        PaintPreset("matte_graphite", "رمادي مطفي", 0.22f, 0.24f, 0.28f, 0.25f, 0.52f, 0.15f)
    )

    val neons = listOf(
        NeonPreset("red", "أحمر نيون", 1.0f, 0.10f, 0.22f, true),
        NeonPreset("cyan", "سماوي", 0.0f, 0.90f, 1.0f, true),
        NeonPreset("amber", "كهرماني", 1.0f, 0.65f, 0.0f, true),
        NeonPreset("purple", "بنفسجي", 0.68f, 0.15f, 1.0f, true),
        NeonPreset("off", "إيقاف", 0.0f, 0.0f, 0.0f, false)
    )

    val cars = listOf(
        CarSpec(
            id = "negm_gtr",
            name = "NEGM GT-R",
            subtitleAr = "كوبيه رياضية متوازنة",
            bodyStyle = CarBodyStyle.SPORT_COUPE,
            price = 0,
            maxSpeedKmh = 295f,
            acceleration = 0.76f,
            handling = 0.82f,
            driftControl = 0.80f,
            nitroPower = 0.75f,
            defaultPaintId = "crimson",
            spoilerHeight = 0.24f
        ),
        CarSpec(
            id = "viper_x9",
            name = "VIPER X9",
            subtitleAr = "هيكل عريض للانجراف",
            bodyStyle = CarBodyStyle.WIDEBODY_MUSCLE,
            price = 1500,
            maxSpeedKmh = 318f,
            acceleration = 0.84f,
            handling = 0.78f,
            driftControl = 0.94f,
            nitroPower = 0.82f,
            defaultPaintId = "obsidian",
            width = 2.08f,
            height = 1.22f,
            spoilerHeight = 0.34f
        ),
        CarSpec(
            id = "apex_phantom",
            name = "APEX PHANTOM",
            subtitleAr = "هايبركار هجومية منخفضة",
            bodyStyle = CarBodyStyle.HYPER_WEDGE,
            price = 3500,
            maxSpeedKmh = 345f,
            acceleration = 0.91f,
            handling = 0.92f,
            driftControl = 0.86f,
            nitroPower = 0.90f,
            defaultPaintId = "cyan_pulse",
            length = 4.68f,
            width = 2.06f,
            height = 1.12f,
            spoilerHeight = 0.38f
        ),
        CarSpec(
            id = "cyber_v12",
            name = "CYBER V12",
            subtitleAr = "وحش حلبات V12 خارق",
            bodyStyle = CarBodyStyle.PROTOTYPE_GT,
            price = 6000,
            maxSpeedKmh = 372f,
            acceleration = 0.98f,
            handling = 0.96f,
            driftControl = 0.92f,
            nitroPower = 1.0f,
            defaultPaintId = "solar_gold",
            length = 4.78f,
            width = 2.12f,
            height = 1.08f,
            spoilerHeight = 0.46f
        )
    )

    val tracks = listOf(
        TrackSpec(
            id = "metro_night",
            name = "METRO NIGHT",
            nameAr = "مدينة الليل",
            lengthLabel = "3.4 KM",
            defaultTime = TimeOfDay.NIGHT,
            defaultWeather = WeatherType.CLEAR,
            defaultLaps = 3,
            roadWidth = 17.5f,
            difficultyLabel = "NORMAL",
            previewResId = R.drawable.img_hero_negm_1798815593241,
            tunnelStartFrac = 0.42f,
            tunnelEndFrac = 0.56f,
            bridgeStartFrac = 0.16f,
            bridgeEndFrac = 0.30f,
            accentR = 1.0f, accentG = 0.12f, accentB = 0.24f
        ),
        TrackSpec(
            id = "coastal_sunset",
            name = "COASTAL SUNSET",
            nameAr = "جسر الغروب",
            lengthLabel = "3.8 KM",
            defaultTime = TimeOfDay.SUNSET,
            defaultWeather = WeatherType.CLEAR,
            defaultLaps = 3,
            roadWidth = 18.0f,
            difficultyLabel = "EASY",
            previewResId = R.drawable.img_track_sunset_1798815594551,
            tunnelStartFrac = 0.68f,
            tunnelEndFrac = 0.78f,
            bridgeStartFrac = 0.20f,
            bridgeEndFrac = 0.44f,
            accentR = 1.0f, accentG = 0.62f, accentB = 0.12f
        ),
        TrackSpec(
            id = "apex_circuit",
            name = "APEX CIRCUIT",
            nameAr = "حلبة أبيكس",
            lengthLabel = "4.1 KM",
            defaultTime = TimeOfDay.DAY,
            defaultWeather = WeatherType.CLEAR,
            defaultLaps = 3,
            roadWidth = 18.5f,
            difficultyLabel = "PRO",
            previewResId = R.drawable.img_track_circuit_1798815593709,
            tunnelStartFrac = 0.58f,
            tunnelEndFrac = 0.66f,
            bridgeStartFrac = 0.08f,
            bridgeEndFrac = 0.22f,
            accentR = 0.0f, accentG = 0.85f, accentB = 1.0f
        ),
        TrackSpec(
            id = "rainy_express",
            name = "RAINY EXPRESS",
            nameAr = "السريع الممطر",
            lengthLabel = "3.6 KM",
            defaultTime = TimeOfDay.NIGHT,
            defaultWeather = WeatherType.RAIN,
            defaultLaps = 3,
            roadWidth = 17.5f,
            difficultyLabel = "PRO",
            previewResId = R.drawable.img_track_rain_1798815612369,
            tunnelStartFrac = 0.30f,
            tunnelEndFrac = 0.48f,
            bridgeStartFrac = 0.62f,
            bridgeEndFrac = 0.76f,
            accentR = 0.0f, accentG = 0.90f, accentB = 1.0f
        )
    )

    fun carById(id: String): CarSpec = cars.find { it.id == id } ?: cars.first()
    fun trackById(id: String): TrackSpec = tracks.find { it.id == id } ?: tracks.first()
    fun paintById(id: String): PaintPreset = paints.find { it.id == id } ?: paints.first()
    fun neonById(id: String): NeonPreset = neons.find { it.id == id } ?: neons.first()
}
