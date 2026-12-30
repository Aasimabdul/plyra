package com.simbuild.plyra

import android.annotation.SuppressLint
import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import androidx.mediarouter.media.MediaRouter
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.GestureDetector
import android.view.ScaleGestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.SeekBar
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.widget.ImageViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.simbuild.plyra.databinding.ActivityMainBinding
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.RendererDiscoverer
import org.videolan.libvlc.RendererItem
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var store: Store
    private lateinit var libVLC: LibVLC
    private lateinit var player: MediaPlayer
    private lateinit var audioManager: AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()

    private var uri: Uri? = null
    private var name = ""
    private var descriptor: ParcelFileDescriptor? = null
    private var time = 0L
    private var length = 0L
    private var voutCount = 0
    private var started = false
    private var seeking = false
    private var locked = false
    private var attached = false
    private var lastLogged = 0L
    private var lastSaved = 0L
    private var savedAudio = TRACK_UNSET
    private var savedSubtitle = TRACK_UNSET
    private var focusRequest: AudioFocusRequest? = null
    private var discoverer: RendererDiscoverer? = null
    private var multicast: WifiManager.MulticastLock? = null
    private var dlna: DlnaController? = null
    private var dlnaName = ""
    private var dlnaServer: LocalMediaServer? = null
    private var dlnaPlaying = false
    private var dlnaStarted = false
    private var dlnaCommandAt = 0L
    private var chromecast: RendererItem? = null
    private var chromecastName = ""
    private var castContext: CastContext? = null
    private var routeCallback: MediaRouter.Callback? = null
    private var castSession: CastSession? = null
    private var castSessionListener: SessionManagerListener<CastSession>? = null
    private var castServer: LocalMediaServer? = null
    private var castRemoteCallback: RemoteMediaClient.Callback? = null
    @Volatile private var castSearch = false
    private var equalizer: MediaPlayer.Equalizer? = null

    private val hideControls = Runnable { if (::player.isInitialized && isPlayingNow()) showControls(false) }
    private val sleepTimer = Runnable {
        pauseNow()
        showHint("Sleep timer: paused")
        Log.i("Plyra", "sleep-timer fired")
    }
    private val dlnaTick = object : Runnable {
        override fun run() {
            val controller = dlna ?: return
            val asked = dlnaCommandAt
            worker.execute {
                val info = runCatching { controller.position() }.getOrNull()
                val state = runCatching { controller.state() }.getOrNull()
                runOnUiThread {
                    if (dlna !== controller || isFinishing || isDestroyed) return@runOnUiThread
                    // A play or pause pressed while this poll was in flight is newer than what the device reported.
                    if (asked != dlnaCommandAt) {
                        handler.postDelayed(this, 1_000)
                        return@runOnUiThread
                    }
                    info?.let { (position, duration) ->
                        time = position
                        if (duration > 0 && duration != length) {
                            length = duration
                            binding.duration.text = formatTime(duration)
                        }
                        if (!seeking) {
                            binding.elapsed.text = formatTime(time)
                            if (length > 0) binding.seekBar.progress = (time * 1000 / length).toInt()
                        }
                    }
                    dlnaPlaying = state == "PLAYING" || state == "TRANSITIONING"
                    showPlaying(dlnaPlaying)
                    if (state == "PLAYING") dlnaStarted = true
                    if (state == "STOPPED" && dlnaStarted) {
                        if (length > 0 && time >= length - 5_000) playNextOrFinish()
                        else {
                            stopDlna(resumeLocal = true)
                            showHint("Stopped on the device")
                        }
                        return@runOnUiThread
                    }
                    handler.postDelayed(this, 1_000)
                }
            }
        }
    }
    private val hideHint = Runnable { binding.hint.visibility = View.GONE }

    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) addExternal(picked, SUBTITLE)
    }
    private val audioPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) addExternal(picked, AUDIO)
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (::player.isInitialized) player.pause()
        }
    }
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (::player.isInitialized && player.isPlaying) player.pause()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        store = Store(this)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        binding.controls.padForSystemBars()
        stylePlayer()
        requestedOrientation = ORIENTATIONS[store.orientation.coerceIn(0, ORIENTATIONS.size - 1)].second
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        volumeControlStream = AudioManager.STREAM_MUSIC

        try {
            libVLC = LibVLC(this, vlcOptions())
            player = MediaPlayer(libVLC)
        } catch (e: Throwable) {
            Log.e("Plyra", "libVLC failed to start", e)
            toast("The playback engine could not start on this device")
            finish()
            return
        }
        VlcDialogs.attach(this, libVLC)
        player.setEventListener { event -> onPlayerEvent(event) }
        bindControls()
        setupGoogleCast()
        bindGestures()
        ContextCompat.registerReceiver(
            this, noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (locked) showHint("Controls are locked") else leave()
            }
        })
        attach()
        val incoming = intent?.data
        if (incoming == null) finish() else open(incoming, savedInstanceState?.getLong("time") ?: -1L)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val incoming = intent.data ?: return
        savePosition()
        open(incoming, -1L)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong("time", time)
    }

    private fun vlcOptions(): ArrayList<String> = arrayListOf(
        "--no-video-title-show",
        "--network-caching=1500",
        "--file-caching=500",
        "--freetype-rel-fontsize=${store.subtitleSize}",
        "--freetype-color=${store.subtitleColor}",
        "--freetype-background-opacity=${if (store.subtitleBackground) 160 else 0}",
        "--sub-margin=${store.subtitleMargin}"
    ).apply {
        if (store.adjustActive) {
            add("--video-filter=adjust")
            add(String.format(Locale.US, "--brightness=%.2f", store.adjBrightness))
            add(String.format(Locale.US, "--contrast=%.2f", store.adjContrast))
            add(String.format(Locale.US, "--saturation=%.2f", store.adjSaturation))
            add(String.format(Locale.US, "--gamma=%.2f", store.adjGamma))
        }
    }

    // ---- Opening media -------------------------------------------------------------------------

    /** [startAt] < 0 means "use the remembered position". */
    private fun open(target: Uri, startAt: Long, display: String? = null) {
        uri = target
        name = display ?: displayName(target)
        binding.fileName.text = name
        val previous = store.entry(target.withoutCredentials().toString())
        savedAudio = previous?.audioTrack ?: TRACK_UNSET
        savedSubtitle = previous?.subtitleTrack ?: TRACK_UNSET
        val start = if (startAt >= 0) startAt else if (store.resume) previous?.position ?: 0L else 0L
        time = start
        length = 0L
        voutCount = 0
        started = false
        binding.audioArt.visibility = View.GONE
        showPlaying(false)
        lastSaved = start

        player.stop()
        closeDescriptor()
        if (dlna != null) {
            binding.buffering.visibility = View.GONE
            dlnaLoad(target, start)
            showControls(true)
            return
        }
        if (castSession?.isConnected == true) {
            binding.buffering.visibility = View.GONE
            castCurrentMedia()
            showControls(true)
            return
        }
        File(cacheDir, "external").deleteRecursively()
        val media = try {
            when (target.scheme) {
                // libVLC cannot read content:// itself, so give it an open file descriptor.
                "content" -> {
                    val opened = contentResolver.openFileDescriptor(target, "r") ?: error("No descriptor")
                    descriptor = opened
                    Media(libVLC, opened.fileDescriptor)
                }
                "file", null -> Media(libVLC, target.path)
                else -> Media(libVLC, target)
            }
        } catch (e: Exception) {
            Log.i("Plyra", "state=error reason=open ${e.javaClass.simpleName}")
            showError("This file cannot be opened. It may have been moved or deleted, or Plyra no longer has permission to read it.")
            return
        }
        media.setHWDecoderEnabled(store.hardwareDecoding && !store.adjustActive, false)
        if (start > 0) media.addOption(String.format(Locale.US, ":start-time=%.3f", start / 1000.0))
        player.media = media
        media.release()
        binding.buffering.visibility = View.VISIBLE
        play()
        showControls(true)
    }

    private fun isPlayingNow() = if (dlna != null) dlnaPlaying else if (castSession?.isConnected == true) castSession?.remoteMediaClient?.isPlaying == true else player.isPlaying

    private fun pauseNow() {
        val controller = dlna
        if (controller != null) {
            dlnaCommandAt = SystemClock.elapsedRealtime()
            dlnaPlaying = false
            showPlaying(false)
            worker.execute { runCatching { controller.pause() } }
        } else if (castSession?.isConnected == true) castSession?.remoteMediaClient?.pause() else player.pause()
    }

    private fun resumeNow() {
        val controller = dlna
        if (controller != null) {
            dlnaCommandAt = SystemClock.elapsedRealtime()
            dlnaPlaying = true
            showPlaying(true)
            worker.execute { runCatching { controller.play() } }
        } else if (castSession?.isConnected == true) castSession?.remoteMediaClient?.play() else play()
    }

    private fun togglePlay() {
        if (isPlayingNow()) pauseNow() else resumeNow()
    }

    private fun play() {
        if (!requestFocus()) {
            showHint("Another app is using audio")
            return
        }
        player.play()
    }

    private fun requestFocus(): Boolean {
        val result = if (Build.VERSION.SDK_INT >= 26) {
            val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
                )
                .setOnAudioFocusChangeListener(focusListener).build().also { focusRequest = it }
            audioManager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        if (Build.VERSION.SDK_INT >= 26) focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        else @Suppress("DEPRECATION") audioManager.abandonAudioFocus(focusListener)
    }

    private fun onPlayerEvent(event: MediaPlayer.Event) {
        when (event.type) {
            MediaPlayer.Event.Playing -> {
                showPlaying(true)
                binding.buffering.visibility = View.GONE
                if (!started) {
                    started = true
                    player.rate = store.speed
                    applyScale()
                    applyEqualizer()
                    handler.postDelayed({ restoreTracks() }, 600)
                    handler.postDelayed({
                        if (!player.isReleased) {
                            binding.audioArt.visibility = if (player.videoTracksCount <= 0 && voutCount == 0) View.VISIBLE else View.GONE
                        }
                    }, 800)
                    logState("playing")
                }
                scheduleHide()
            }
            MediaPlayer.Event.Paused -> {
                showPlaying(false)
                savePosition()
                logState("paused")
                showControls(true)
            }
            MediaPlayer.Event.Buffering ->
                binding.buffering.visibility = if (event.buffering < 100f) View.VISIBLE else View.GONE
            MediaPlayer.Event.Vout -> {
                voutCount = event.voutCount
                if (voutCount > 0) binding.audioArt.visibility = View.GONE
            }
            MediaPlayer.Event.LengthChanged -> {
                length = event.lengthChanged
                binding.duration.text = formatTime(length)
            }
            MediaPlayer.Event.TimeChanged -> {
                time = event.timeChanged
                if (!seeking) {
                    binding.elapsed.text = formatTime(time)
                    if (length > 0) binding.seekBar.progress = (time * 1000 / length).toInt()
                }
                if (abs(time - lastSaved) >= 5_000) savePosition()
                if (abs(time - lastLogged) >= 1_000) logState("playing")
            }
            MediaPlayer.Event.EndReached -> {
                logState("ended")
                if (time <= 0 && length <= 0) {
                    showError("This file could not be played. It may be damaged or use an unsupported format.")
                } else {
                    playNextOrFinish()
                }
            }
            MediaPlayer.Event.EncounteredError -> {
                logState("error")
                showError(
                    "Playback failed. The file may be damaged, the format unsupported, or the server unreachable." +
                        if (store.hardwareDecoding) " You can also try turning hardware decoding off in Settings." else ""
                )
            }
        }
    }

    private fun playNextOrFinish() {
        time = 0
        savePosition()
        val next = when (store.repeat) {
            REPEAT_FILE -> uri
            REPEAT_ALL -> PlayQueue.move(1) ?: PlayQueue.restart()
            else -> PlayQueue.move(1)
        }
        if (next != null) handler.post { open(next, 0) } else handler.post { finish() }
    }

    /** One line per second, without file names or addresses, so playback can be checked from logcat. */
    private fun logState(state: String) {
        lastLogged = time
        Log.i(
            "Plyra",
            "state=$state t=$time len=$length audio=${player.audioTracksCount} spu=${player.spuTracksCount} " +
                "vout=$voutCount video=${player.videoTracksCount}"
        )
    }

    private fun showError(message: String) {
        binding.buffering.visibility = View.GONE
        if (isFinishing) return
        GlassSheet(this, "Cannot play", message, buttons = listOf(SheetButton("Close") { finish() }))
            .show().dialog.setOnCancelListener { finish() }
    }

    private fun savePosition() {
        val current = uri ?: return
        if (!::player.isInitialized) return
        lastSaved = time
        // Positions near the start or end are not worth resuming.
        val position = if (time < 3_000 || (length > 0 && time > length - 5_000)) 0L else time
        store.save(HistoryEntry(current.withoutCredentials().toString(), name, position, length, savedAudio, savedSubtitle))
    }

    private fun restoreTracks() {
        if (!::player.isInitialized || player.isReleased) return
        if (savedAudio != TRACK_UNSET && player.audioTracks?.any { it.id == savedAudio } == true) player.setAudioTrack(savedAudio)
        if (savedSubtitle != TRACK_UNSET && player.spuTracks?.any { it.id == savedSubtitle } == true) player.setSpuTrack(savedSubtitle)
        logState("tracks")
    }

    // ---- Controls ------------------------------------------------------------------------------

    /** Floating translucent panels over the video. */
    private fun stylePlayer() {
        // The video is on black whatever the theme, so system bar icons stay light here.
        WindowCompat.getInsetsController(window, binding.root).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        binding.topBar.glass(30, 0.55f)
        binding.panel.glass(30, 0.6f)
        binding.hint.glass(22, 0.75f)
        binding.unlock.glass(28, 0.6f)
        binding.audioArt.glass(36, 0.6f)
    }

    private fun showPlaying(playing: Boolean) {
        binding.play.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        binding.seekBar.playing = playing
        if (isCasting()) publishCast(playing)
    }

    private fun isCasting() = dlna != null || chromecast != null || castSession?.isConnected == true

    /** Leaving the player while casting keeps the cast going in the background, as in VLC: the notification stays. */
    private fun leave() {
        if (isCasting()) {
            Log.i("Plyra", "cast-background")
            moveTaskToBack(true)
        } else finish()
    }

    /** Shows or refreshes the cast notification (cast icon, title, device, pause and stop). */
    private fun publishCast(playing: Boolean = isPlayingNow()) {
        val device = if (dlna != null) dlnaName else chromecastName
        CastBridge.onCommand = ::castCommand
        CastBridge.update(this, CastBridge.State(name, device, playing, time, length))
    }

    /** Commands from the notification and lock screen. */
    private fun castCommand(command: String) {
        if (isFinishing || isDestroyed) return
        when {
            command == "toggle" -> togglePlay()
            command == "play" -> resumeNow()
            command == "pause" -> pauseNow()
            command.startsWith("seek:") -> command.substring(5).toLongOrNull()?.let { seekTo(it) }
            command == "stop" -> stopCasting()
        }
    }

    private fun stopCasting() {
        if (dlna != null) stopDlna(resumeLocal = false)
        castSession?.takeIf { it.isConnected }?.let {
            it.remoteMediaClient?.stop()
            castContext?.sessionManager?.endCurrentSession(true)
        }
        chromecast?.let {
            chromecast = null
            player.stop()
            player.setRenderer(null)
            updateCastUi()
            CastBridge.end(this)
        }
        if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) showHint("Casting stopped") else finish()
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 33)
    }

    private fun bindControls() {
        binding.back.setOnClickListener { leave() }
        binding.play.setOnClickListener {
            togglePlay()
            scheduleHide()
        }
        binding.cast.setOnClickListener { castMenu() }
        binding.rewind.setOnClickListener { seekBy(-store.seekSeconds * 1000L) }
        binding.forward.setOnClickListener { seekBy(store.seekSeconds * 1000L) }
        binding.previous.setOnClickListener { step(-1) }
        binding.next.setOnClickListener { step(1) }
        binding.tools.setOnClickListener { toolsMenu() }
        binding.aspect.setOnClickListener {
            list("Aspect ratio", SCALES.map { it.second }, store.scale) {
                store.scale = it
                applyScale()
                showHint(SCALES[it].second)
            }
        }
        binding.rotate.setOnClickListener {
            list("Rotation", ORIENTATIONS.map { it.first }, store.orientation) {
                store.orientation = it
                requestedOrientation = ORIENTATIONS[it].second
                Log.i("Plyra", "orientation-set ${ORIENTATIONS[it].first}")
            }
        }
        binding.lock.setOnClickListener {
            locked = true
            showControls(false)
            binding.unlock.visibility = View.VISIBLE
        }
        binding.unlock.setOnClickListener {
            locked = false
            binding.unlock.visibility = View.GONE
            showControls(true)
        }
        binding.more.setOnClickListener { moreMenu() }
        binding.seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(seekBar: SeekBar) {
                seeking = true
                handler.removeCallbacks(hideControls)
            }

            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser && length > 0) binding.elapsed.text = formatTime(length * progress / 1000)
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                if (length > 0) seekTo(length * seekBar.progress / 1000)
                seeking = false
                scheduleHide()
            }
        })
    }

    /** Headset, Bluetooth and keyboard media keys. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!::player.isInitialized || event.repeatCount > 0) return super.onKeyDown(keyCode, event)
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_SPACE ->
                togglePlay()
            KeyEvent.KEYCODE_MEDIA_PLAY -> resumeNow()
            KeyEvent.KEYCODE_MEDIA_PAUSE -> pauseNow()
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> seekBy(store.seekSeconds * 1000L)
            KeyEvent.KEYCODE_MEDIA_REWIND -> seekBy(-store.seekSeconds * 1000L)
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> {
                val controller = dlna
                if (controller?.renderer?.volumeUrl == null) return super.onKeyDown(keyCode, event)
                val delta = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) 5 else -5
                worker.execute {
                    val now = runCatching { controller.volume() }.getOrNull() ?: return@execute
                    val next = (now + delta).coerceIn(0, 100)
                    runCatching { controller.setVolume(next) }
                    runOnUiThread { showHint("Device volume $next") }
                }
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> step(1)
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> step(-1)
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    private fun seekTo(target: Long) {
        val controller = dlna
        val googleCast = castSession?.takeIf { it.isConnected }?.remoteMediaClient
        if (controller == null && googleCast == null && !player.isSeekable) {
            showHint("This stream cannot seek")
            return
        }
        time = target.coerceIn(0, if (length > 0) length else Long.MAX_VALUE)
        if (controller != null) {
            val position = time
            worker.execute { runCatching { controller.seek(position) } }
        } else if (googleCast != null) googleCast.seek(time) else player.time = time
        if (isCasting()) publishCast()
    }

    private fun seekBy(delta: Long) {
        seekTo((if (dlna != null || castSession?.isConnected == true) time else player.time) + delta)
        showHint((if (delta > 0) "+" else "−") + abs(delta / 1000) + " s")
    }

    private fun step(direction: Int) {
        savePosition()
        val target = PlayQueue.move(direction)
        if (target == null) showHint(if (direction > 0) "No next file" else "No previous file") else open(target, -1)
    }

    private fun showHint(text: String) {
        binding.hint.text = text
        binding.hint.visibility = View.VISIBLE
        handler.removeCallbacks(hideHint)
        handler.postDelayed(hideHint, 900)
    }

    private fun showControls(show: Boolean) {
        val visible = show && !locked
        binding.controls.visibility = if (visible) View.VISIBLE else View.GONE
        val insets = WindowInsetsControllerCompat(window, binding.root)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible) insets.show(WindowInsetsCompat.Type.systemBars()) else insets.hide(WindowInsetsCompat.Type.systemBars())
        if (visible) scheduleHide()
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideControls)
        handler.postDelayed(hideControls, 4_000)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindGestures() {
        var mode = 0 // 0 undecided, 1 seek, 2 brightness, 3 volume
        var startVolume = 0
        var startBrightness = 0.5f
        var seekTarget = 0L
        var holdingForSpeed = false
        var longPressFired = false
        var originalRate = 1f
        var zoom = 1f

        val longPress = Runnable {
            if (!locked && !holdingForSpeed && !isCasting() && ::player.isInitialized && player.isPlaying) {
                holdingForSpeed = true
                longPressFired = true
                originalRate = player.rate
                player.rate = 2f
                showHint("2× speed")
            }
        }

        val scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                handler.removeCallbacks(longPress)
                if (locked || isCasting()) return false
                zoom = 1f
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                if (locked || !::player.isInitialized || player.isReleased) return false
                zoom = (zoom * detector.scaleFactor).coerceIn(1f, 3f)
                player.setVideoScale(zoom)
                showHint("Zoom ${(zoom * 100).toInt()}%")
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                showHint("Zoom ${(zoom * 100).toInt()}%")
            }
        })

        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean {
                mode = 0
                startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                startBrightness = window.attributes.screenBrightness.takeIf { it >= 0f } ?: 0.5f
                return true
            }

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (longPressFired) return true
                if (locked) binding.unlock.visibility = if (binding.unlock.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                else showControls(binding.controls.visibility != View.VISIBLE)
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (locked || longPressFired) return true
                val width = binding.gestureArea.width
                when {
                    e.x < width / 3f -> seekBy(-store.seekSeconds * 1000L)
                    e.x > width * 2 / 3f -> seekBy(store.seekSeconds * 1000L)
                    else -> togglePlay()
                }
                return true
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                if (locked || e1 == null || scaleDetector.isInProgress || holdingForSpeed) return true
                val dx = e2.x - e1.x
                val dy = e1.y - e2.y
                val view = binding.gestureArea
                val margin = 32 * resources.displayMetrics.density
                if (e1.x < margin || e1.x > view.width - margin || e1.y < margin || e1.y > view.height - margin) return true
                if (mode == 0) mode = if (abs(dx) > abs(dy)) 1 else if (e1.x < view.width / 2f) 2 else 3
                when (mode) {
                    1 -> if (length > 0) {
                        seekTarget = (time + (dx / view.width * 90_000).toLong()).coerceIn(0, length)
                        showHint(formatTime(seekTarget))
                    }
                    2 -> {
                        val attributes = window.attributes
                        attributes.screenBrightness = (startBrightness + dy / view.height).coerceIn(0.02f, 1f)
                        window.attributes = attributes
                        showHint("Brightness ${(attributes.screenBrightness * 100).toInt()}%")
                    }
                    3 -> {
                        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        val volume = (startVolume + dy / view.height * max).toInt().coerceIn(0, max)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
                        showHint("Volume ${volume * 100 / max}%")
                    }
                }
                return true
            }
        })

        binding.gestureArea.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressFired = false
                    handler.removeCallbacks(longPress)
                    if (!locked && !isCasting()) handler.postDelayed(longPress, 450)
                }
                MotionEvent.ACTION_POINTER_DOWN -> handler.removeCallbacks(longPress)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPress)
                    if (holdingForSpeed) {
                        holdingForSpeed = false
                        player.rate = originalRate
                        showHint("Playback speed restored")
                    }
                }
            }
            scaleDetector.onTouchEvent(event)
            if (!scaleDetector.isInProgress && event.pointerCount == 1) detector.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP && mode == 1 && !longPressFired) {
                seekTo(seekTarget)
                mode = 0
            }
            true
        }
    }

    private fun list(title: String, labels: List<String>, checked: Int, onPick: (Int) -> Unit) {
        handler.removeCallbacks(hideControls)
        glassMenu(title, labels, checked, onPick = onPick)
    }

    private fun audioMenu() {
        val tracks = player.audioTracks?.toList().orEmpty()
        val labels = tracks.map { it.name ?: "Track ${it.id}" } + "Add audio file…" + "Audio delay…"
        list("Audio track", labels, tracks.indexOfFirst { it.id == player.audioTrack }) { index ->
            when (index) {
                tracks.size -> audioPicker.launch(arrayOf("audio/*", "application/octet-stream"))
                tracks.size + 1 -> delayDialog("Audio delay", player.audioDelay) { player.setAudioDelay(it) }
                else -> if (player.setAudioTrack(tracks[index].id)) {
                    savedAudio = tracks[index].id
                    logState("audio-selected id=${tracks[index].id} current=${player.audioTrack}")
                } else toast("Could not switch audio track")
            }
        }
    }

    private fun subtitleMenu() {
        val tracks = player.spuTracks?.toList().orEmpty()
        val labels = listOf("Off") + tracks.map { it.name ?: "Subtitle ${it.id}" } +
            listOf("Load subtitle file…", "Download from OpenSubtitles…", "Search the web…", "Subtitle delay…")
        val checked = if (player.spuTrack == -1) 0 else tracks.indexOfFirst { it.id == player.spuTrack }.let { if (it >= 0) it + 1 else -1 }
        list("Subtitles", labels, checked) { index ->
            when {
                index == 0 -> {
                    if (player.setSpuTrack(-1)) {
                        savedSubtitle = -1
                        showHint("Subtitles off")
                    } else toast("Could not disable subtitles")
                }
                index <= tracks.size -> {
                    val track = tracks[index - 1]
                    if (player.setSpuTrack(track.id)) {
                        savedSubtitle = track.id
                        logState("subtitle-selected id=${track.id} current=${player.spuTrack}")
                    } else toast("Could not switch subtitle")
                }
                index == tracks.size + 1 -> subtitlePicker.launch(arrayOf("application/x-subrip", "text/vtt", "application/octet-stream", "*/*"))
                index == tracks.size + 2 -> downloadSubtitles()
                index == tracks.size + 3 -> startActivity(
                    Intent(this, WebActivity::class.java).putExtra(
                        "start_url",
                        "https://www.opensubtitles.com/en/search-all/q/" + URLEncoder.encode(name.substringBeforeLast('.'), "UTF-8")
                    )
                )
                else -> delayDialog("Subtitle delay", player.spuDelay) { player.setSpuDelay(it) }
            }
        }
    }

    private fun delayDialog(title: String, currentMicros: Long, apply: (Long) -> Unit) {
        var millis = currentMicros / 1000
        lateinit var sheet: GlassSheet
        fun set(value: Long) {
            millis = value
            apply(millis * 1000)
            sheet.setMessage("$millis ms")
        }
        sheet = GlassSheet(
            this, title, "$millis ms",
            buttons = listOf(
                SheetButton("−100 ms", dismiss = false) { set(millis - 100) },
                SheetButton("Reset", dismiss = false) { set(0) },
                SheetButton("+100 ms", dismiss = false) { set(millis + 100) },
                SheetButton("Close")
            )
        ).show()
    }

    private fun speedMenu() {
        val speeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        list("Playback speed", speeds.map { "$it×" }, speeds.indexOf(store.speed)) {
            store.speed = speeds[it]
            player.rate = speeds[it]
        }
    }

    private fun applyScale() {
        val index = store.scale.coerceIn(0, SCALES.size - 1)
        store.scale = index
        val choice = SCALES[index]
        player.videoScale = choice.first
        // A newly selected aspect mode resets any pinch zoom from the previous mode.
        player.setVideoScale(0f)
        Log.i("Plyra", "aspect-set ${choice.second} surface=${binding.videoLayout.width}x${binding.videoLayout.height}")
    }

    private fun applyEqualizer() {
        if (!::player.isInitialized || player.isReleased) return
        if (!store.eqOn) {
            player.setEqualizer(null)
            equalizer = null
            Log.i("Plyra", "equalizer off")
            return
        }
        val bands = MediaPlayer.Equalizer.getBandCount()
        val eq = if (store.eqPreset >= 0) MediaPlayer.Equalizer.createFromPreset(store.eqPreset)
        else MediaPlayer.Equalizer.create().also { created ->
            val values = store.eqValues()
            created.setPreAmp(values.getOrElse(0) { 0f })
            for (band in 0 until bands) created.setAmp(band, values.getOrElse(band + 1) { 0f })
        }
        val ok = player.setEqualizer(eq)
        equalizer = eq // keep a reference: the native equalizer is freed with this object
        Log.i("Plyra", "equalizer preset=${store.eqPreset} ok=$ok bands=$bands")
    }

    /** Audio, subtitles, speed and picture/sound tuning: one tap away, so the control panel stays low. */
    private fun toolsMenu() {
        handler.removeCallbacks(hideControls)
        val labels = listOf("Audio track", "Subtitles", "Playback speed", "Equalizer", "Video adjustments")
        val icons = listOf(R.drawable.ic_audio, R.drawable.ic_subtitle, R.drawable.ic_speed, R.drawable.ic_equalizer, R.drawable.ic_tune)
        glassMenu("Tools", labels, icons = icons) {
            when (it) {
                0 -> audioMenu()
                1 -> subtitleMenu()
                2 -> speedMenu()
                3 -> showEqualizer(store) { applyEqualizer() }
                4 -> showAdjust(store) {
                    stopDlna(resumeLocal = false)
                    Log.i("Plyra", "adjust-applied active=${store.adjustActive}")
                    recreate()
                }
            }
        }
    }

    private fun moreMenu() {
        val repeatNames = listOf("Off", "This file", "Playlist")
        val actions = mutableListOf("Start from the beginning", "Sleep timer…", "Repeat: ${repeatNames[store.repeat.coerceIn(0, 2)]}")
        if (canPip()) actions.add("Picture-in-picture")
        list("More", actions, -2) {
            when (it) {
                0 -> seekTo(0)
                1 -> sleepMenu()
                2 -> {
                    store.repeat = (store.repeat + 1) % 3
                    showHint("Repeat: ${repeatNames[store.repeat]}")
                }
                3 -> enterPip()
            }
        }
    }

    private fun sleepMenu() {
        val minutes = listOf(0, 15, 30, 45, 60, 90)
        list("Sleep timer", minutes.map { if (it == 0) "Off" else "Pause after $it minutes" }, -2) {
            handler.removeCallbacks(sleepTimer)
            if (minutes[it] > 0) handler.postDelayed(sleepTimer, minutes[it] * 60_000L)
            showHint(if (minutes[it] == 0) "Sleep timer off" else "Pausing in ${minutes[it]} min")
            Log.i("Plyra", "sleep-timer set=${minutes[it]}")
        }
    }

    // ---- External tracks -----------------------------------------------------------------------

    /** Copies the picked file to app cache (libVLC cannot read content://), attaches it, then checks it took. */
    private fun addExternal(source: Uri, type: Int) {
        val label = displayName(source).replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(80)
        val target = File(File(cacheDir, "external"), label)
        val resolver = applicationContext.contentResolver
        worker.execute {
            val ok = try {
                target.parentFile?.mkdirs()
                resolver.openInputStream(source)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
                true
            } catch (e: Exception) {
                false
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (ok) attachExternal(target, type) else toast("Could not read that file")
            }
        }
    }

    private fun attachExternal(file: File, type: Int) {
        fun count() = if (type == SUBTITLE) player.spuTracksCount else player.audioTracksCount
        val before = count()
        if (!player.addSlave(type, Uri.fromFile(file), true)) {
            toast("Could not attach this file")
            return
        }
        handler.postDelayed({
            if (player.isReleased) return@postDelayed
            val added = count() > before
            logState(if (added) "external-added type=$type" else "external-missing type=$type")
            toast(
                if (added) (if (type == SUBTITLE) "Subtitle loaded" else "Audio loaded")
                else "No new track appeared. The file may be damaged or unsupported."
            )
        }, 2_000)
    }

    private fun downloadSubtitles() {
        val key = store.openSubtitlesKey
        if (key.isEmpty()) {
            toast("Add your OpenSubtitles API key in Settings first")
            return
        }
        val client = OpenSubtitles(key)
        prompt("Search subtitles", "Movie or episode title", name.substringBeforeLast('.')) { query ->
            showHint("Searching…")
            worker.execute {
                val result = runCatching { client.search(query, store.subtitleLanguage) }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    result.onFailure { toast(it.message ?: "Search failed. Check your connection.") }
                    result.onSuccess { found ->
                        if (found.isEmpty()) toast("No subtitles found")
                        else list("Choose a subtitle (OpenSubtitles.com)", found.map { it.label }, -2) { fetch(client, found[it]) }
                    }
                }
            }
        }
    }

    private fun fetch(client: OpenSubtitles, choice: SubtitleResult) {
        val directory = File(cacheDir, "external")
        worker.execute {
            val result = runCatching { client.download(choice, directory) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { attachExternal(it, SUBTITLE) }
                result.onFailure { toast(it.message ?: "Download failed") }
            }
        }
    }

    /** Initialise the Google Cast SDK. Its devices are listed in Plyra's own cast menu, next to DLNA. */
    private fun setupGoogleCast() {
        val context = runCatching { CastContext.getSharedInstance(this) }.getOrElse { Log.w("Plyra", "google-cast-init-failed", it); return }
        castContext = context
        val listener = object : SessionManagerListener<CastSession> {
            override fun onSessionStarting(session: CastSession) = Unit
            override fun onSessionStarted(session: CastSession, sessionId: String) { castSession = session; chromecastName = session.castDevice?.friendlyName.orEmpty(); updateCastUi(); castCurrentMedia() }
            override fun onSessionStartFailed(session: CastSession, error: Int) { toast("Could not connect to Chromecast") }
            override fun onSessionEnding(session: CastSession) = Unit
            override fun onSessionEnded(session: CastSession, error: Int) { clearGoogleCastSession(session) }
            override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
            override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) { castSession = session; chromecastName = session.castDevice?.friendlyName.orEmpty(); updateCastUi(); if (session.remoteMediaClient?.mediaStatus == null) castCurrentMedia() }
            override fun onSessionResumeFailed(session: CastSession, error: Int) { toast("Could not resume Chromecast session") }
            override fun onSessionSuspended(session: CastSession, reason: Int) = Unit
        }
        castSessionListener = listener
        context.sessionManager.addSessionManagerListener(listener, CastSession::class.java)
        context.sessionManager.currentCastSession?.let { castSession = it; chromecastName = it.castDevice?.friendlyName.orEmpty(); updateCastUi() }
    }

    /** Send actual media to the Cast receiver rather than displaying a web page or bare link. */
    private fun castCurrentMedia() {
        val session = castSession?.takeIf { it.isConnected } ?: return
        val target = uri ?: return
        val title = name
        val startPosition = time
        worker.execute {
            val result = runCatching {
                val contentType = Dlna.mimeFor(applicationContext, target, title)
                val mediaUrl = if (target.scheme == "http" || target.scheme == "https") target.toString() else (castServer ?: LocalMediaServer(applicationContext).also { castServer = it }).publish(target, contentType, title)
                val kind = if (contentType.startsWith("audio/")) MediaMetadata.MEDIA_TYPE_MUSIC_TRACK else MediaMetadata.MEDIA_TYPE_MOVIE
                val metadata = MediaMetadata(kind).apply { putString(MediaMetadata.KEY_TITLE, title) }
                MediaInfo.Builder(mediaUrl).setStreamType(MediaInfo.STREAM_TYPE_BUFFERED).setContentType(contentType).setMetadata(metadata).build()
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || castSession !== session) return@runOnUiThread
                result.onFailure { Log.w("Plyra", "google-cast-media-url-failed", it); toast(it.message ?: "Could not prepare media for Chromecast") }
                result.onSuccess { info ->
                    player.pause()
                    val remote = session.remoteMediaClient
                    if (remote == null) { toast("Chromecast media session is unavailable"); return@onSuccess }
                    castRemoteCallback?.let { remote.unregisterCallback(it) }
                    val callback = object : RemoteMediaClient.Callback() {
                        override fun onStatusUpdated() {
                            val status = remote.mediaStatus ?: return
                            time = remote.approximateStreamPosition.coerceAtLeast(0L)
                            length = status.mediaInfo?.streamDuration?.coerceAtLeast(0L) ?: length
                            if (!seeking) { binding.elapsed.text = formatTime(time); if (length > 0) binding.seekBar.progress = (time * 1000 / length).toInt().coerceIn(0, 1000) }
                            binding.duration.text = formatTime(length)
                            showPlaying(status.playerState == MediaStatus.PLAYER_STATE_PLAYING)
                        }
                    }
                    castRemoteCallback = callback
                    player.stop()
                    closeDescriptor()
                    binding.buffering.visibility = View.GONE
                    remote.registerCallback(callback)
                    remote.load(info, com.google.android.gms.cast.MediaLoadOptions.Builder().setAutoplay(true).setPlayPosition(startPosition).build())
                    updateCastUi()
                    askForNotifications()
                    showHint("Casting to " + (session.castDevice?.friendlyName ?: "Chromecast"))
                }
            }
        }
    }

    private fun clearGoogleCastSession(session: CastSession) {
        session.remoteMediaClient?.let { remote -> castRemoteCallback?.let { remote.unregisterCallback(it) } }
        castRemoteCallback = null
        if (castSession === session) castSession = null
        chromecastName = ""
        castServer?.stop()
        castServer = null
        updateCastUi()
        if (dlna != null) return
        CastBridge.end(this)
        // Carry on here from where the receiver stopped, but never start playing behind the user's back.
        if (!isFinishing && !isDestroyed && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            uri?.let { open(it, time, name) }
        }
    }
    // ---- Casting -------------------------------------------------------------------------------

    /** One list, as in PLAYit: Chromecast devices (Google Cast) and DLNA renderers (Plyra's own search). */
    private fun castMenu() {
        stopDiscovery()
        handler.removeCallbacks(hideControls)
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        multicast = wifi.createMulticastLock("plyra-cast").apply { setReferenceCounted(false); acquire() }
        val sheet = GlassSheet(
            this, "Cast to…", "Looking for devices on this network…",
            items = listOf(
                SheetItem("This device", R.drawable.ic_play, checked = !isCasting()) {
                    if (dlna != null) stopDlna(resumeLocal = true)
                    else if (castSession?.isConnected == true) castContext?.sessionManager?.endCurrentSession(true)
                },
            ),
            buttons = listOf(SheetButton("Cancel"))
        )
        castSearch = true
        var chromecasts = 0
        castContext?.mergedSelector?.let { selector ->
            val router = MediaRouter.getInstance(this)
            val listed = HashSet<String>()
            fun offer(route: MediaRouter.RouteInfo) {
                if (route.isDefault || !route.isEnabled || !route.matchesSelector(selector) || !listed.add(route.id)) return
                chromecasts++
                sheet.add(SheetItem(route.name + " (Chromecast)", R.drawable.ic_cast, checked = route.isSelected) {
                    stopDiscovery()
                    if (dlna != null) stopDlna(resumeLocal = true)
                    route.select()
                })
            }
            val callback = object : MediaRouter.Callback() {
                override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = offer(route)
                override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = offer(route)
            }
            routeCallback = callback
            router.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
            router.routes.forEach { offer(it) }
        }
        val discoveredLocations = java.util.Collections.synchronizedSet(java.util.HashSet<String>())
        Thread({
            Dlna.discover(20_000, { !castSearch }) { renderer ->
                if (discoveredLocations.add(renderer.location)) {
                    runOnUiThread {
                        if (castSearch && !isFinishing && !isDestroyed) {
                            sheet.add(SheetItem(renderer.name + " (DLNA)", R.drawable.ic_cast) {
                                stopDiscovery()
                                runCatching { startDlna(renderer) }
                                    .onFailure { error ->
                                        Log.w("Plyra", "dlna-select-failed ${error.javaClass.simpleName}", error)
                                        toast(error.message ?: "Could not connect to ${renderer.name}")
                                    }
                            })
                        }
                    }
                }
            }
            runOnUiThread {
                if (castSearch && discoveredLocations.isEmpty() && chromecasts == 0 && !isFinishing && !isDestroyed) {
                    sheet.setMessage("No Chromecast or DLNA devices found. Check that both devices are on the same Wi-Fi.")
                }
            }
        }, "plyra-dlna-search").apply { isDaemon = true }.start()
        sheet.show().dialog.setOnDismissListener { handler.post { stopDiscovery() } }
    }

    // ---- DLNA ----------------------------------------------------------------------------------

    private fun startDlna(renderer: DlnaRenderer) {
        val current = uri ?: return
        if (current.scheme !in listOf("content", "file", "http", "https", null)) {
            toast("Only files on this device and http(s) streams can be sent to a DLNA device")
            return
        }
        player.setRenderer(null)
        if (castSession?.isConnected == true) castContext?.sessionManager?.endCurrentSession(true)
        dlna = DlnaController(renderer)
        dlnaName = renderer.name
        dlnaStarted = false
        dlnaPlaying = false
        chromecast?.let { chromecast = null; player.setRenderer(null) }
        updateCastUi()
        askForNotifications()
        showHint("Casting to ${renderer.name}")
        open(current, time, name)
    }

    private fun dlnaLoad(target: Uri, start: Long) {
        val controller = dlna ?: return
        val title = name
        worker.execute {
            val result = runCatching {
                val type = Dlna.mimeFor(applicationContext, target, title)
                val url = if (target.scheme == "http" || target.scheme == "https") target.toString()
                else (dlnaServer ?: LocalMediaServer(applicationContext).also { dlnaServer = it }).publish(target, type, title)
                controller.setUri(url, title, type)
                controller.play()
                if (start > 2_000) {
                    Thread.sleep(1_000)
                    runCatching { controller.seek(start) }
                }
            }
            runOnUiThread {
                if (dlna !== controller || isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess {
                    Log.i("Plyra", "dlna-start ok")
                    dlnaPlaying = true
                    showPlaying(true) // also starts the cast notification
                    handler.removeCallbacks(dlnaTick)
                    handler.postDelayed(dlnaTick, 1_000)
                }
                result.onFailure {
                    Log.i("Plyra", "dlna-error ${it.javaClass.simpleName}")
                    toast(it.message ?: "Could not start playback on the device")
                    stopDlna(resumeLocal = true)
                }
            }
        }
    }

    private fun stopDlna(resumeLocal: Boolean) {
        val controller = dlna ?: return
        dlna = null
        dlnaPlaying = false
        handler.removeCallbacks(dlnaTick)
        val server = dlnaServer
        dlnaServer = null
        worker.execute {
            runCatching { controller.stop() }
            server?.stop()
        }
        updateCastUi()
        if (chromecast == null && castSession == null) CastBridge.end(this)
        Log.i("Plyra", "dlna-stopped")
        if (resumeLocal) uri?.let { open(it, time, name) }
    }

    private fun updateCastUi() {
        val on = isCasting()
        if (castSession?.isConnected == true) chromecastName = castSession?.castDevice?.friendlyName.orEmpty()
        binding.castBanner.visibility = if (on) View.VISIBLE else View.GONE
        binding.castBanner.text = "Casting to ${if (dlna != null) dlnaName else chromecastName}\nThe controls here control that device."
    }

    private fun castTo(item: RendererItem?) {
        val current = uri ?: return
        val position = time
        if (dlna != null) stopDlna(resumeLocal = false)
        player.stop()
        player.setRenderer(item)
        chromecast = item
        chromecastName = item?.let { it.displayName ?: it.name } ?: ""
        updateCastUi()
        if (item != null) {
            askForNotifications()
            publishCast(true)
        } else CastBridge.end(this)
        open(current, position, name)
        showHint(if (item == null) "Playing on this device" else "Casting to $chromecastName")
    }

    private fun stopDiscovery() {
        castSearch = false
        routeCallback?.let { MediaRouter.getInstance(this).removeCallback(it) }
        routeCallback = null
        discoverer?.setEventListener(null)
        discoverer?.stop()
        discoverer = null
        multicast?.release()
        multicast = null
    }

    // ---- Picture-in-picture and lifecycle ------------------------------------------------------

    private fun canPip() = Build.VERSION.SDK_INT >= 26 && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun enterPip() {
        if (Build.VERSION.SDK_INT >= 26) {
            showControls(false)
            if (!enterPictureInPictureMode(PictureInPictureParams.Builder().build())) toast("Picture-in-picture is not available")
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (isInPictureInPictureMode) showControls(false)
        else showControls(true)
        if (::player.isInitialized) player.updateVideoSurfaces()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        binding.root.post { if (::player.isInitialized && !player.isReleased) player.updateVideoSurfaces() }
    }

    private fun attach() {
        if (!attached) {
            player.attachViews(binding.videoLayout, null, true, false)
            attached = true
        }
    }

    override fun onStart() {
        super.onStart()
        if (::player.isInitialized && !attached) {
            attach()
            player.setVideoTrackEnabled(true)
            showControls(true)
            // A paused player has not drawn on the new surface yet; seeking in place asks for a frame.
            handler.postDelayed({ if (!player.isReleased && !player.isPlaying && player.isSeekable) player.time = time }, 300)
        }
    }

    override fun onStop() {
        if (::player.isInitialized) {
            savePosition()
            // While casting the picture is on the other device, so playback goes on in the background.
            if (player.isPlaying && !isCasting()) player.pause()
            // Release the surface while hidden; it is recreated in onStart to avoid a black screen.
            player.setVideoTrackEnabled(false)
            player.detachViews()
            attached = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopDlna(resumeLocal = false)
        castSessionListener?.let { castContext?.sessionManager?.removeSessionManagerListener(it, CastSession::class.java) }
        castSession?.remoteMediaClient?.let { remote -> castRemoteCallback?.let { remote.unregisterCallback(it) } }
        castServer?.stop()
        CastBridge.end(this)
        worker.shutdown()
        if (::player.isInitialized) {
            stopDiscovery()
            unregisterReceiver(noisyReceiver)
            abandonFocus()
            player.setEventListener(null)
            player.stop()
            if (attached) player.detachViews()
            player.release()
            libVLC.release()
        }
        closeDescriptor()
        super.onDestroy()
    }

    private fun closeDescriptor() {
        runCatching { descriptor?.close() }
        descriptor = null
    }

    companion object {
        private const val SUBTITLE = 0 // IMedia.Slave.Type.Subtitle
        private const val AUDIO = 1 // IMedia.Slave.Type.Audio
        private const val REPEAT_FILE = 1
        private const val REPEAT_ALL = 2
        private val ORIENTATIONS = listOf(
            "Automatic (follow system)" to ActivityInfo.SCREEN_ORIENTATION_USER,
            "Landscape" to ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            "Portrait" to ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            "Reverse landscape" to ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
            "Reverse portrait" to ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
        )
        private val SCALES = listOf(
            // BEST_FIT uses the available video surface dimensions and preserves the source aspect ratio.
            MediaPlayer.ScaleType.SURFACE_BEST_FIT to "Auto (best fit)",
            MediaPlayer.ScaleType.SURFACE_FIT_SCREEN to "Crop to screen",
            MediaPlayer.ScaleType.SURFACE_FILL to "Stretch",
            MediaPlayer.ScaleType.SURFACE_16_9 to "16:9",
            MediaPlayer.ScaleType.SURFACE_4_3 to "4:3",
            MediaPlayer.ScaleType.SURFACE_ORIGINAL to "Original size"
        )
    }
}
