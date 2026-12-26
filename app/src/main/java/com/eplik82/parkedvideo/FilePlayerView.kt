package com.eplik82.parkedvideo

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** Telefonis oleva videofaili mängija: pilt, kerimisriba ja helifookus (auto raadio vaigistamine). */
@SuppressLint("ViewConstructor")
class FilePlayerView(
    context: Context,
    private val uri: Uri,
    private val startMillis: Int,
    private var paused: Boolean,
    /** Süsteem peatas või jätkas esitust (nt telefonikõne). */
    private val onPausedChanged: (Boolean) -> Unit,
    private val onEnded: () -> Unit,
    private val onError: () -> Unit,
) : FrameLayout(context), TextureView.SurfaceTextureListener {

    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
        .build()
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener(::onFocusChange, main)
        .build()

    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var prepared = false
    private var released = false
    private var pausedByFocus = false
    private var videoWidth = 0
    private var videoHeight = 0

    private val texture = TextureView(context)
    private val time = TextView(context)
    private val seekBar = SeekBar(context)
    private val seekRow = LinearLayout(context)

    private val progressUpdate = object : Runnable {
        override fun run() {
            showProgress(positionMillis)
            main.postDelayed(this, PROGRESS_MILLIS)
        }
    }

    /** Praegune koht, et mängija taastamisel (nt päeva/öö vahetus) samast kohast jätkata. */
    val positionMillis: Int
        get() = player?.takeIf { prepared }?.currentPosition ?: startMillis

    init {
        setBackgroundColor(Color.BLACK)
        texture.surfaceTextureListener = this
        addView(texture, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER))

        time.setTextColor(Color.WHITE)
        time.textSize = 18f
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser && prepared) player?.seekTo(progress.toLong(), MediaPlayer.SEEK_CLOSEST)
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        seekRow.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.argb(140, 0, 0, 0))
            setPadding(48, 0, 24, 0)
            visibility = View.GONE
            addView(time, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            // Kogu riba kõrgus on puudutatav.
            addView(seekBar, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        addView(seekRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val (w, h) = GalleryVideos.fit(videoWidth, videoHeight, measuredWidth, measuredHeight)
        texture.measure(exactly(w), exactly(h))
        seekRow.measure(exactly(measuredWidth), exactly((measuredHeight * 0.14f).toInt()))
    }

    private fun exactly(size: Int) = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)

    fun setControlsVisible(visible: Boolean) {
        main.removeCallbacks(progressUpdate)
        seekRow.visibility = if (visible && prepared) View.VISIBLE else View.GONE
        if (visible && prepared) progressUpdate.run()
    }

    fun pause() {
        paused = true
        pausedByFocus = false
        if (prepared) player?.pause()
    }

    fun resume() {
        paused = false
        pausedByFocus = false
        if (prepared) start()
    }

    fun release() {
        released = true
        prepared = false
        main.removeCallbacksAndMessages(null)
        audio.abandonAudioFocusRequest(focusRequest)
        player?.release()
        player = null
        surface?.release()
        surface = null
    }

    private fun open() {
        val p = MediaPlayer()
        player = p
        p.setAudioAttributes(attributes)
        p.setSurface(surface)
        p.setOnVideoSizeChangedListener { _, width, height ->
            videoWidth = width
            videoHeight = height
            requestLayout()
        }
        p.setOnPreparedListener {
            if (released) return@setOnPreparedListener
            prepared = true
            seekBar.max = p.duration.coerceAtLeast(0)
            // Pausil olles näitab kerimine siiski praegust kaadrit.
            if (startMillis > 0 || paused) p.seekTo(startMillis.toLong(), MediaPlayer.SEEK_CLOSEST)
            if (!paused) start()
        }
        // Teated postitatakse, sest vastuseks võidakse see mängija kohe vabastada.
        p.setOnCompletionListener { main.post(onEnded) }
        p.setOnErrorListener { _, _, _ ->
            prepared = false
            main.post(onError)
            true
        }
        try {
            p.setDataSource(context, uri)
            p.prepareAsync()
        } catch (e: Exception) {
            // Fail on kustutatud, õigus kadunud või vorming tundmatu.
            main.post(onError)
        }
    }

    private fun start() {
        val granted = audio.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        // Android 15+ võib fookusest keelduda, kui rakendus pole telefonis ees (auto ekraan
        // ei pruugi lugeda) – siis mängi ikkagi. Ainult kõne ajal jää pausile.
        if (granted || audio.mode == AudioManager.MODE_NORMAL) {
            player?.start()
        } else {
            paused = true
            onPausedChanged(true)
        }
    }

    private fun onFocusChange(change: Int) {
        if (released || !prepared) return
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (!paused) {
                paused = true
                pausedByFocus = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                player?.pause()
                onPausedChanged(true)
            }
            AudioManager.AUDIOFOCUS_GAIN -> if (pausedByFocus) {
                paused = false
                pausedByFocus = false
                player?.start()
                onPausedChanged(false)
            }
        }
    }

    private fun showProgress(position: Int) {
        seekBar.progress = position
        time.text = GalleryVideos.duration(position.toLong()) + " / " + GalleryVideos.duration(seekBar.max.toLong())
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        if (released) return
        surface = Surface(st)
        val p = player
        if (p == null) open() else p.setSurface(surface)
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        player?.setSurface(null)
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit

    private companion object {
        const val PROGRESS_MILLIS = 500L
    }
}
