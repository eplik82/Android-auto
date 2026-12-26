package com.eplik82.parkedvideo

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView

/** Telefonis: video, brauseri avaleht, ooteaeg ja päeva/öö režiim. */
class MainActivity : Activity() {
    private lateinit var settings: AppSettings
    private lateinit var videoInput: EditText
    private lateinit var homeUrlInput: EditText
    private lateinit var stationaryInput: EditText
    private lateinit var themeGroup: RadioGroup
    private lateinit var speedSourceGroup: RadioGroup
    private lateinit var status: TextView
    private lateinit var testStatus: TextView
    private lateinit var galleryText: TextView
    private lateinit var galleryClear: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        settings = AppSettings(this)
        setTheme(
            if (settings.isDark(AppSettings.isSystemDark(this))) android.R.style.Theme_Material
            else android.R.style.Theme_Material_Light
        )
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        videoInput = findViewById(R.id.video_input)
        homeUrlInput = findViewById(R.id.home_url_input)
        stationaryInput = findViewById(R.id.stationary_input)
        themeGroup = findViewById(R.id.theme_group)
        speedSourceGroup = findViewById(R.id.speed_source_group)
        status = findViewById(R.id.status_text)
        stationaryInput.hint = getString(
            R.string.setup_stationary_hint,
            SettingsInput.MIN_STATIONARY_SECONDS,
            SettingsInput.MAX_STATIONARY_SECONDS,
        )
        findViewById<Button>(R.id.save_button).setOnClickListener { save() }

        galleryText = findViewById(R.id.gallery_text)
        galleryClear = findViewById(R.id.gallery_clear_button)
        findViewById<Button>(R.id.gallery_pick_button).setOnClickListener { pickVideos() }
        galleryClear.setOnClickListener { setGallery(emptyList()) }
        showGallery()

        testStatus = findViewById(R.id.test_status)
        findViewById<Button>(R.id.test_moving_button).setOnClickListener { setSimulation(SimulatedMotion.MOVING) }
        findViewById<Button>(R.id.test_stationary_button).setOnClickListener { setSimulation(SimulatedMotion.STATIONARY) }
        findViewById<Button>(R.id.test_off_button).setOnClickListener { setSimulation(SimulatedMotion.OFF) }
        showSimulation()
        findViewById<TextView>(R.id.compat_text).text =
            CompatibilityReport.build(this) + "\n\n" + getString(R.string.compat_hint)

        if (savedInstanceState == null) {
            loadFields()
            requestMissingPermissions()
        }
    }

    /** Video võidi vahepeal YouTube'ist jagada (ShareActivity) – näita seda, et „Salvesta“ seda üle ei kirjutaks. */
    override fun onResume() {
        super.onResume()
        val shared = settings.videoId?.let { "https://youtu.be/$it" }.orEmpty()
        if (YouTubeIds.parse(videoInput.text.toString()) != settings.videoId) videoInput.setText(shared)
    }

    /**
     * Auto andmete (ja GPS-i puhul asukoha) load küsitakse telefonis, sest
     * auto ekraanilt küsimine jookseb uuemal Androidil kokku.
     */
    private fun requestMissingPermissions() {
        val wanted = CAR_PERMISSIONS +
            if (settings.speedSource == SpeedSourceType.GPS) SpeedSourceType.GPS.permissions else emptyList()
        val missing = wanted.filterNot(::hasPermission)
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), REQUEST_PERMISSIONS)
    }

    private fun loadFields() {
        videoInput.setText(settings.videoId?.let { "https://youtu.be/$it" }.orEmpty())
        homeUrlInput.setText(settings.homeUrl)
        stationaryInput.setText(settings.stationarySeconds.toString())
        speedSourceGroup.check(
            if (settings.speedSource == SpeedSourceType.GPS) R.id.speed_gps else R.id.speed_car
        )
        themeGroup.check(
            when (settings.themeMode) {
                ThemeMode.AUTO -> R.id.theme_auto
                ThemeMode.DAY -> R.id.theme_day
                ThemeMode.NIGHT -> R.id.theme_night
            }
        )
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_PERMISSIONS) return
        val source = settings.speedSource
        if (!hasPermission(source.permissions.first())) {
            status.setText(
                if (source == SpeedSourceType.GPS) R.string.setup_location_denied else R.string.setup_car_speed_denied
            )
        }
    }

    /** Galeriivalik rakendub kohe, ilma „Salvesta“ vajutamata. */
    private fun pickVideos() {
        try {
            startActivityForResult(GalleryPicker.intent(), REQUEST_GALLERY)
        } catch (e: ActivityNotFoundException) {
            try {
                startActivityForResult(GalleryPicker.intent(documents = true), REQUEST_GALLERY)
            } catch (e: ActivityNotFoundException) {
                galleryText.setText(R.string.gallery_no_picker)
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_GALLERY || resultCode != RESULT_OK) return
        val uris = GalleryPicker.uris(data)
        if (uris.isEmpty()) return
        galleryText.setText(R.string.gallery_reading)
        Thread {
            val videos = GalleryPicker.import(applicationContext, uris)
            runOnUiThread {
                if (videos.isNotEmpty()) setGallery(videos)
                else if (!isDestroyed) galleryText.setText(R.string.gallery_failed)
            }
        }.start()
    }

    private fun setGallery(videos: List<GalleryVideo>) {
        settings.galleryVideos = videos
        GalleryPicker.releaseExcept(applicationContext, videos)
        if (!isDestroyed) showGallery()
    }

    private fun showGallery() {
        val videos = settings.galleryVideos
        galleryClear.isEnabled = videos.isNotEmpty()
        galleryText.text = if (videos.isEmpty()) getString(R.string.gallery_empty)
        else videos.withIndex().joinToString("\n") { (i, v) ->
            "${i + 1}. " + listOf(v.title, v.detail).filter(String::isNotEmpty).joinToString(" – ")
        }
    }

    private fun hasPermission(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Testnupud rakenduvad kohe, ilma „Salvesta“ vajutamata. */
    private fun setSimulation(motion: SimulatedMotion) {
        settings.simulatedMotion = motion
        showSimulation()
        findViewById<TextView>(R.id.compat_text).text =
            CompatibilityReport.build(this) + "\n\n" + getString(R.string.compat_hint)
    }

    private fun showSimulation() {
        testStatus.setText(
            when (settings.simulatedMotion) {
                SimulatedMotion.OFF -> R.string.test_status_off
                SimulatedMotion.MOVING -> R.string.test_status_moving
                SimulatedMotion.STATIONARY -> R.string.test_status_stationary
            }
        )
    }

    private fun save() {
        val errors = mutableListOf<String>()

        val videoText = videoInput.text.toString()
        val videoId = if (videoText.isBlank()) null else YouTubeIds.parse(videoText)
        if (videoText.isNotBlank() && videoId == null) errors += getString(R.string.setup_invalid_video)

        val homeUrl = SettingsInput.normalizeUrl(homeUrlInput.text.toString())
        if (homeUrl == null) errors += getString(R.string.setup_invalid_url)

        val seconds = SettingsInput.parseStationarySeconds(stationaryInput.text.toString())
        if (seconds == null) {
            errors += getString(
                R.string.setup_invalid_stationary,
                SettingsInput.MIN_STATIONARY_SECONDS,
                SettingsInput.MAX_STATIONARY_SECONDS,
            )
        }

        if (errors.isNotEmpty()) {
            status.text = errors.joinToString("\n")
            return
        }

        val newTheme = when (themeGroup.checkedRadioButtonId) {
            R.id.theme_day -> ThemeMode.DAY
            R.id.theme_night -> ThemeMode.NIGHT
            else -> ThemeMode.AUTO
        }
        val themeChanged = newTheme != settings.themeMode

        settings.videoId = videoId
        settings.homeUrl = homeUrl!!
        settings.stationarySeconds = seconds!!
        settings.themeMode = newTheme
        val speedSource = if (speedSourceGroup.checkedRadioButtonId == R.id.speed_gps) SpeedSourceType.GPS
        else SpeedSourceType.CAR
        settings.speedSource = speedSource
        homeUrlInput.setText(homeUrl)
        status.setText(R.string.setup_saved)

        if (!hasPermission(speedSource.permissions.first())) {
            requestPermissions(speedSource.permissions.toTypedArray(), REQUEST_PERMISSIONS)
        }

        if (themeChanged) recreate()
    }

    private companion object {
        const val REQUEST_PERMISSIONS = 1
        const val REQUEST_GALLERY = 2

        /** Kiirus (pargitud oleku jaoks) ning „Auto info“ kütuse/aku ja läbisõidu andmed. */
        val CAR_PERMISSIONS = listOf(
            "com.google.android.gms.permission.CAR_SPEED",
            "com.google.android.gms.permission.CAR_FUEL",
            "com.google.android.gms.permission.CAR_MILEAGE",
        )
    }
}
