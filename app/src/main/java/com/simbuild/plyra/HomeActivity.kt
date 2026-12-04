package com.simbuild.plyra

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.simbuild.plyra.databinding.ActivityHomeBinding
import java.util.Locale

class HomeActivity : AppCompatActivity() {
    private lateinit var binding: ActivityHomeBinding
    private val prefs by lazy { getSharedPreferences("plyra_prefs", MODE_PRIVATE) }
    private var lastUri: Uri? = null
    private var lastName: String = ""
    private var lastPosition: Long = 0L

    private val videoPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
            launchPlayer(uri, 0L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        loadLastPlayed()

        binding.videosButton.setOnClickListener { pickVideo() }
        binding.foldersButton.setOnClickListener { pickVideo() }
        binding.continueCard.setOnClickListener { resumeLast() }
        binding.resumeButton.setOnClickListener { resumeLast() }
        binding.continueSeeAll.setOnClickListener { pickVideo() }
        binding.librarySeeAll.setOnClickListener { pickVideo() }
        binding.navLibrary.setOnClickListener { pickVideo() }
        binding.navNetwork.setOnClickListener { promptForNetworkUrl() }
        binding.networkButton.setOnClickListener { promptForNetworkUrl() }
        binding.castButton.setOnClickListener {
            Toast.makeText(this, "DLNA / Chromecast casting is not connected yet.", Toast.LENGTH_LONG).show()
        }
        binding.navSettings.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Plyra settings")
                .setMessage("Playback engine: libVLC\nApp ID: com.simbuild.plyra\nTheme: Dark navy + cyan")
                .setPositiveButton("OK", null)
                .show()
        }
        binding.navHome.setOnClickListener { binding.searchInput.setText("") }
        binding.searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString()?.trim()?.lowercase(Locale.getDefault()).orEmpty()
                val hasLast = lastUri != null && lastName.contains(query, ignoreCase = true)
                binding.continueCard.visibility = if (query.isEmpty() || hasLast) View.VISIBLE else View.GONE
                binding.recentEmpty.visibility = if (query.isEmpty() || hasLast) View.VISIBLE else View.GONE
                if (query.isNotEmpty() && !hasLast) binding.recentEmpty.text = "No recent video matches “$query”"
                else binding.recentEmpty.text = if (lastUri == null) "Your recent videos will appear here" else lastName
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    override fun onResume() {
        super.onResume()
        loadLastPlayed()
    }

    private fun loadLastPlayed() {
        val raw = prefs.getString("last_uri", null)
        lastUri = raw?.let { Uri.parse(it) }
        lastName = prefs.getString("last_name", "") ?: ""
        lastPosition = prefs.getLong("last_time", 0L)
        binding.continueTitle.text = if (lastName.isBlank()) "Nothing playing yet" else lastName
        binding.continueMeta.text = if (lastUri == null) "Open a video to start watching" else "Last played • local media"
        binding.continueProgress.text = if (lastUri == null) "Ready when you are" else "Resume at " + formatTime(lastPosition)
        binding.resumeProgressBar.progress = if (lastPosition > 0L) 420 else 0
        binding.recentEmpty.text = if (lastUri == null) "Your recent videos will appear here" else lastName
        binding.recentEmpty.setOnClickListener { resumeLast() }
    }

    private fun pickVideo() {
        videoPicker.launch(arrayOf("video/*", "application/octet-stream"))
    }

    private fun resumeLast() {
        val uri = lastUri
        if (uri == null) {
            pickVideo()
            return
        }
        launchPlayer(uri, lastPosition)
    }

    private fun launchPlayer(uri: Uri, position: Long) {
        startActivity(Intent(this, MainActivity::class.java)
            .setData(uri)
            .putExtra("resume_position", position)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    private fun promptForNetworkUrl() {
        val input = EditText(this)
        input.hint = "https://, rtsp://, ftp:// or smb:// URL"
        input.setSingleLine(true)
        AlertDialog.Builder(this).setTitle("Open network media").setView(input)
            .setPositiveButton("Play") { _, _ ->
                val raw = input.text.toString().trim()
                if (raw.isNotEmpty()) launchPlayer(Uri.parse(raw), 0L)
            }.setNegativeButton("Cancel", null).show()
    }

    private fun formatTime(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0)
        return if (total >= 3600) String.format(Locale.getDefault(), "%d:%02d:%02d", total / 3600, total % 3600 / 60, total % 60)
        else String.format(Locale.getDefault(), "%02d:%02d", total / 60, total % 60)
    }
}
