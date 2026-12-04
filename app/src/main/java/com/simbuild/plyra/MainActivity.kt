package com.simbuild.plyra

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.widget.ArrayAdapter
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.simbuild.plyra.databinding.ActivityMainBinding
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import java.net.URLEncoder
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var libVLC: LibVLC
    private lateinit var player: MediaPlayer
    private val handler = Handler(Looper.getMainLooper())
    private var seeking = false
    private var currentUri: Uri? = null
    private var lastSavedTime = 0L
    private val prefs by lazy { getSharedPreferences("plyra_prefs", MODE_PRIVATE) }
    private val speedValues = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

    private val videoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            openMedia(uri)
        }
    }
    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) addSubtitle(uri)
    }
    private val audioPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) addExternalAudio(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        libVLC = LibVLC(this, arrayListOf("--no-video-title-show", "--network-caching=1000", "--file-caching=500"))
        player = MediaPlayer(libVLC)
        player.attachViews(binding.videoLayout, null, false, false)

        binding.speedSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("0.5×", "0.75×", "1×", "1.25×", "1.5×", "1.75×", "2×"))
        binding.speedSpinner.setSelection(2)
        binding.speedSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                player.rate = speedValues[position]
            }
        }
        binding.backToHomeButton.setOnClickListener { finish() }
        binding.openButton.setOnClickListener { videoPicker.launch(arrayOf("video/*", "application/octet-stream")) }
        binding.webButton.setOnClickListener { startActivity(Intent(this, WebActivity::class.java)) }
        binding.moreButton.setOnClickListener { showMoreActions() }
        binding.playButton.setOnClickListener {
            if (player.isPlaying) player.pause()
            else if (currentUri != null) player.play()
            else videoPicker.launch(arrayOf("video/*", "application/octet-stream"))
        }
        binding.backButton.setOnClickListener { player.time = (player.time - 10_000).coerceAtLeast(0) }
        binding.forwardButton.setOnClickListener { player.time = (player.time + 10_000).coerceAtMost(player.length.coerceAtLeast(0)) }
        binding.audioButton.setOnClickListener { chooseAudioTrack() }
        binding.subtitleButton.setOnClickListener { chooseSubtitleTrack() }
        binding.addSubtitleButton.setOnClickListener { subtitlePicker.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "*/*")) }
        binding.findSubtitleButton.setOnClickListener { findSubtitles() }
        binding.addAudioButton.setOnClickListener { audioPicker.launch(arrayOf("audio/*", "application/octet-stream")) }
        binding.networkButton.setOnClickListener { promptForStreamUrl() }
        binding.seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(seekBar: SeekBar) { seeking = true }
            override fun onStopTrackingTouch(seekBar: SeekBar) {
                if (player.length > 0) player.time = player.length * seekBar.progress / 1000L
                seeking = false
            }
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) = Unit
        })

        var downX = 0f
        var downY = 0f
        binding.videoLayout.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downX = event.x; downY = event.y; true }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (kotlin.math.abs(dx) > 80 && kotlin.math.abs(dx) > kotlin.math.abs(dy) && player.length > 0) {
                        val delta = if (dx > 0) 10_000 else -10_000
                        player.time = (player.time + delta).coerceIn(0, player.length)
                    } else if (kotlin.math.abs(dy) > 80 && kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                        if (downX > binding.videoLayout.width * 0.5f) {
                            val nextVolume = (player.volume + if (dy < 0) 10 else -10).coerceIn(0, 200)
                            player.volume = nextVolume
                            Toast.makeText(this, "Volume " + nextVolume + "%", Toast.LENGTH_SHORT).show()
                        } else {
                            val attrs = window.attributes
                            val current = if (attrs.screenBrightness < 0f) 0.5f else attrs.screenBrightness
                            attrs.screenBrightness = (current + if (dy < 0) 0.08f else -0.08f).coerceIn(0.05f, 1f)
                            window.attributes = attrs
                            Toast.makeText(this, "Brightness " + (attrs.screenBrightness * 100).toInt() + "%", Toast.LENGTH_SHORT).show()
                        }
                    }
                    true
                }
                else -> true
            }
        }

        val incomingUri = intent?.data
        if (incomingUri != null) {
            openMedia(incomingUri)
            val resumePosition = intent.getLongExtra("resume_position", 0L)
            if (resumePosition > 0L) handler.postDelayed({ if (::player.isInitialized) player.time = resumePosition }, 900)
        }
        updateProgress()
    }

    private fun openMedia(uri: Uri) {
        currentUri = uri
        val displayName = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "Media file"
        prefs.edit().putString("last_uri", uri.toString()).putString("last_name", displayName).apply()
        val media = Media(libVLC, uri)
        media.setHWDecoderEnabled(true, false)
        media.addOption(":no-video-title-show")
        player.media = media
        media.release()
        binding.fileName.text = displayName
        binding.emptyState.visibility = android.view.View.GONE
        player.play()
    }

    private fun showMoreActions() {
        val actions = arrayOf("Add external audio", "Load subtitle file", "Find subtitles online", "Open network media", "Open web browser")
        AlertDialog.Builder(this).setTitle("More playback options").setItems(actions) { _, index ->
            when (index) {
                0 -> audioPicker.launch(arrayOf("audio/*", "application/octet-stream"))
                1 -> subtitlePicker.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "*/*"))
                2 -> findSubtitles()
                3 -> promptForStreamUrl()
                4 -> startActivity(Intent(this, WebActivity::class.java))
            }
        }.setNegativeButton("Close", null).show()
    }

    private fun findSubtitles() {
        val rawName = currentUri?.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
        if (rawName != null) {
            openSubtitleSearch(rawName)
            return
        }
        val input = android.widget.EditText(this)
        input.hint = "Movie or episode title"
        val dialog = AlertDialog.Builder(this).setTitle("Find subtitles").setView(input)
            .setPositiveButton("Search", null).setNegativeButton("Cancel", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val title = input.text.toString().trim()
                if (title.isNotEmpty()) {
                    dialog.dismiss()
                    openSubtitleSearch(title)
                } else input.error = "Enter a title"
            }
        }
        dialog.show()
    }

    private fun openSubtitleSearch(title: String) {
        val url = "https://www.opensubtitles.com/en/search-all/q/" + URLEncoder.encode(title, "UTF-8")
        startActivity(Intent(this, WebActivity::class.java).putExtra("start_url", url))
    }

    private fun promptForStreamUrl() {
        val input = android.widget.EditText(this)
        input.hint = "https://, rtsp://, ftp:// or smb:// URL"
        input.setSingleLine(true)
        AlertDialog.Builder(this).setTitle("Open network media").setView(input)
            .setPositiveButton("Play") { _, _ ->
                val raw = input.text.toString().trim()
                if (raw.isNotEmpty()) openMedia(Uri.parse(raw))
            }.setNegativeButton("Cancel", null).show()
    }

    private fun addExternalAudio(uri: Uri) {
        val added = player.addSlave(1, uri, true)
        Toast.makeText(this, if (added) "External audio added" else "Could not add external audio", Toast.LENGTH_LONG).show()
    }

    private fun addSubtitle(uri: Uri) {
        val added = player.addSlave(0, uri, true)
        Toast.makeText(this, if (added) "Subtitle added" else "Could not add subtitle", Toast.LENGTH_LONG).show()
    }

    private fun chooseAudioTrack() {
        val tracks = player.audioTracks
        if (tracks.isNullOrEmpty()) {
            Toast.makeText(this, "No audio tracks available", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = tracks.map { track -> track.name ?: ("Audio " + track.id) }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Audio track").setItems(labels) { _, index ->
            player.setAudioTrack(tracks[index].id)
        }.setNegativeButton("Cancel", null).show()
    }

    private fun chooseSubtitleTrack() {
        val tracks = player.spuTracks
        val labels = mutableListOf("Off")
        tracks?.forEach { track -> labels.add(track.name ?: ("Subtitle " + track.id)) }
        AlertDialog.Builder(this).setTitle("Subtitle track").setItems(labels.toTypedArray()) { _, index ->
            if (index == 0) player.setSpuTrack(-1)
            else tracks?.getOrNull(index - 1)?.let { track -> player.setSpuTrack(track.id) }
        }.setNeutralButton("Load file") { _, _ ->
            subtitlePicker.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "*/*"))
        }.setNegativeButton("Cancel", null).show()
    }

    private fun updateProgress() {
        handler.post(object : Runnable {
            override fun run() {
                if (::player.isInitialized) {
                    val length = player.length
                    val time = player.time
                    if (!seeking && length > 0) binding.seekBar.progress = ((time.toDouble() / length) * 1000).toInt()
                    binding.timeText.text = formatTime(time) + " / " + formatTime(length)
                    if (currentUri != null && kotlin.math.abs(time - lastSavedTime) >= 5_000L) savePlaybackState(time)
                }
                handler.postDelayed(this, 500)
            }
        })
    }

    private fun savePlaybackState(time: Long = if (::player.isInitialized) player.time else 0L) {
        lastSavedTime = time
        prefs.edit().putString("last_uri", currentUri?.toString())
            .putString("last_name", binding.fileName.text?.toString().orEmpty())
            .putLong("last_time", time.coerceAtLeast(0L)).apply()
    }

    private fun formatTime(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        return if (total >= 3600) String.format(Locale.getDefault(), "%d:%02d:%02d", total / 3600, total % 3600 / 60, total % 60)
        else String.format(Locale.getDefault(), "%02d:%02d", total / 60, total % 60)
    }

    override fun onStop() {
        if (::player.isInitialized && currentUri != null) savePlaybackState()
        if (::player.isInitialized && player.isPlaying) player.pause()
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::player.isInitialized) {
            player.stop()
            player.detachViews()
            player.release()
        }
        if (::libVLC.isInitialized) libVLC.release()
        super.onDestroy()
    }
}
