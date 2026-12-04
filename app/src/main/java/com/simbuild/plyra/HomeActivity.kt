package com.simbuild.plyra

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.simbuild.plyra.databinding.ActivityHomeBinding
import java.util.concurrent.Executors

class HomeActivity : AppCompatActivity() {
    private lateinit var binding: ActivityHomeBinding
    private lateinit var store: Store
    private val adapter = RowAdapter()
    private val worker = Executors.newSingleThreadExecutor()
    private var tab = 0
    private var library: List<MediaItem> = emptyList()
    private var scanned = false
    private var scanning = false
    private var section = 0 // 0 videos, 1 audio, 2 folders
    private var folder: String? = null
    private var sort = 0 // 0 newest, 1 name, 2 longest
    private lateinit var backCallback: OnBackPressedCallback

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Provider does not offer persistable access; it still plays now.
            }
            PlayQueue.play(this, uri)
        }
    }
    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Library.hasAccess(this)) scan() else render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.padForSystemBars()
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        tab = savedInstanceState?.getInt("tab") ?: 0
        tabs().forEachIndexed { index, view -> view.setOnClickListener { select(index) } }
        binding.search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = render()
            override fun afterTextChanged(s: Editable?) = Unit
        })
        backCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                if (folder != null) folder = null else tab = 0
                select(tab)
            }
        }
        onBackPressedDispatcher.addCallback(this, backCallback)
        select(tab)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    override fun onResume() {
        super.onResume()
        if (Library.hasAccess(this) && !scanned) scan() else render()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun tabs(): List<TextView> =
        listOf(binding.tabHome, binding.tabLibrary, binding.tabNetwork, binding.tabSettings)

    private fun select(index: Int) {
        if (index != 1) folder = null
        tab = index
        tabs().forEachIndexed { i, view ->
            val color = getColor(if (i == tab) R.color.cyan else R.color.muted)
            view.setTextColor(color)
            view.compoundDrawables[1]?.mutate()?.setTint(color)
        }
        binding.title.text = listOf("Plyra", "Library", "Network", "Settings")[tab]
        binding.search.visibility = if (tab <= 1) View.VISIBLE else View.GONE
        render()
    }

    private fun scan() {
        if (scanning) return
        scanning = true
        render()
        val app = applicationContext
        worker.execute {
            val found = Library.scan(app)
            runOnUiThread {
                library = found
                scanned = true
                scanning = false
                render()
            }
        }
    }

    private fun render() {
        if (!::binding.isInitialized) return
        backCallback.isEnabled = tab != 0 || folder != null
        val query = binding.search.text.toString().trim()
        adapter.submit(
            when (tab) {
                0 -> homeRows(query)
                1 -> libraryRows(query)
                2 -> networkRows()
                else -> settingsRows()
            }
        )
    }

    private fun openFile() = picker.launch(arrayOf("video/*", "audio/*", "application/octet-stream", "application/x-matroska"))

    private fun openUrl() = prompt("Open network media", "http, https, rtsp, ftp or smb URL") {
        PlayQueue.play(this, Uri.parse(it))
    }

    private fun historyRow(entry: HistoryEntry): Row {
        val progress = if (entry.duration > 0) (entry.position * 1000 / entry.duration).toInt() else -1
        val detail = if (entry.position > 0) "Resume at ${formatTime(entry.position)}" +
            (if (entry.duration > 0) " of ${formatTime(entry.duration)}" else "") else "Played"
        return Row(entry.name, detail, R.drawable.ic_play, progress, onLongClick = {
            AlertDialog.Builder(this).setTitle(entry.name).setMessage("Remove from history? The file is not deleted.")
                .setPositiveButton("Remove") { _, _ -> store.remove(entry.uri); render() }
                .setNegativeButton("Cancel", null).show()
        }) { PlayQueue.play(this, Uri.parse(entry.uri)) }
    }

    private fun mediaRow(item: MediaItem, queue: List<MediaItem>) = Row(
        item.name,
        listOf(item.folder, if (item.duration > 0) formatTime(item.duration) else "").filter { it.isNotEmpty() }.joinToString(" • "),
        if (item.isAudio) R.drawable.ic_audio else R.drawable.ic_video
    ) { PlayQueue.play(this, item.uri, queue.map { it.uri }) }

    private fun homeRows(query: String): List<Row> {
        val rows = mutableListOf<Row>()
        val history = store.history()
        if (query.isNotEmpty()) {
            val recent = history.filter { it.name.contains(query, true) }
            val local = library.filter { it.name.contains(query, true) }
            if (recent.isNotEmpty()) {
                rows += Row("Recently played", header = true)
                rows += recent.map(::historyRow)
            }
            if (local.isNotEmpty()) {
                rows += Row("Library", header = true)
                rows += local.map { mediaRow(it, local) }
            }
            if (rows.isEmpty()) rows += Row("Nothing matches “$query”")
            return rows
        }
        rows += Row("Open a file", "Video or audio from this device", R.drawable.ic_add) { openFile() }
        rows += Row("Open a network URL", "Play a stream or remote file", R.drawable.ic_network) { openUrl() }
        if (history.isEmpty()) {
            rows += Row("Continue watching", header = true)
            rows += Row("Nothing here yet", "Files you play appear here with their progress")
            return rows
        }
        val unfinished = history.filter { it.position > 0 }
        if (unfinished.isNotEmpty()) {
            rows += Row("Continue watching", header = true)
            rows += unfinished.take(5).map(::historyRow)
        }
        val others = history.filter { it !in unfinished.take(5) }
        if (others.isNotEmpty()) {
            rows += Row("Recently played", header = true)
            rows += others.take(10).map(::historyRow)
        }
        return rows
    }

    private fun libraryRows(query: String): List<Row> {
        if (!Library.hasAccess(this)) return listOf(
            Row("Allow media access", "Needed to list videos and music on this device. Nothing is uploaded.", R.drawable.ic_folder) {
                permissionRequest.launch(Library.permissions())
            },
            Row("Open a file instead", "No permission needed", R.drawable.ic_add) { openFile() }
        )
        val rows = mutableListOf<Row>()
        val sections = listOf("Videos", "Music", "Folders")
        val sorts = listOf("Newest first", "Name", "Longest first")
        rows += Row("Show: ${sections[section]}", "Tap to change", R.drawable.ic_library) {
            section = (section + 1) % 3
            folder = null
            render()
        }
        rows += Row("Sort: ${sorts[sort]}", "Tap to change", R.drawable.ic_settings) {
            sort = (sort + 1) % 3
            render()
        }
        rows += Row(if (scanning) "Scanning…" else "Refresh library", "${library.size} files indexed", R.drawable.ic_rotate) { scan() }

        var items = library.filter {
            if (folder != null) it.folder == folder else section == 2 || it.isAudio == (section == 1)
        }.filter { it.name.contains(query, true) || it.folder.contains(query, true) }
        items = when (sort) {
            1 -> items.sortedBy { it.name.lowercase() }
            2 -> items.sortedByDescending { it.duration }
            else -> items.sortedByDescending { it.added }
        }
        if (section == 2 && folder == null) {
            rows += Row("Folders", header = true)
            rows += items.groupBy { it.folder }.toSortedMap(String.CASE_INSENSITIVE_ORDER).map { (name, files) ->
                Row(name, "${files.size} files", R.drawable.ic_folder) { folder = name; render() }
            }
        } else {
            rows += Row(folder ?: sections[section], header = true)
            rows += items.map { mediaRow(it, items) }
        }
        if (items.isEmpty() && !scanning) rows += Row("No matching media", "Add files to the device, then refresh")
        return rows
    }

    private fun networkRows(): List<Row> = listOf(
        Row("Open a network URL", "http, https, rtsp, ftp, smb", R.drawable.ic_play) { openUrl() },
        Row("Browse a server", "FTP, SFTP, SMB or NFS folder", R.drawable.ic_folder) {
            prompt("Server address", "ftp://192.168.1.10/ or smb://nas/share") { NetworkActivity.open(this, it) }
        },
        Row("Discover on this Wi-Fi", "UPnP/DLNA media servers and shares", R.drawable.ic_network) { NetworkActivity.open(this, null) },
        Row("Web", "Browse pages; direct media links open in the player", R.drawable.ic_network) {
            startActivity(Intent(this, WebActivity::class.java))
        },
        Row("About network access", header = true),
        Row("Plain FTP is not encrypted", "Passwords are asked when needed and are not saved by Plyra. Discovery may be blocked on guest Wi-Fi.")
    )

    private fun choose(title: String, labels: List<String>, current: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), current) { dialog, which ->
                onPick(which)
                dialog.dismiss()
                render()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun settingsRows(): List<Row> {
        val seekValues = listOf(5, 10, 15, 30)
        val sizes = listOf(20 to "Small", 16 to "Normal", 12 to "Large", 9 to "Huge")
        val colors = listOf(0xFFFFFF to "White", 0xFFFF00 to "Yellow", 0x39D9FF to "Cyan")
        val margins = listOf(0 to "Bottom", 80 to "Raised", 180 to "High")
        fun onOff(v: Boolean) = if (v) "On" else "Off"
        return listOf(
            Row("Playback", header = true),
            Row("Resume where you stopped", onOff(store.resume)) { store.resume = !store.resume; render() },
            Row("Hardware decoding", onOff(store.hardwareDecoding) + " • software is used automatically as a fallback") {
                store.hardwareDecoding = !store.hardwareDecoding; render()
            },
            Row("Seek step", "${store.seekSeconds} seconds") {
                choose("Seek step", seekValues.map { "$it seconds" }, seekValues.indexOf(store.seekSeconds)) { store.seekSeconds = seekValues[it] }
            },
            Row("Subtitles", header = true),
            Row("Size", sizes.firstOrNull { it.first == store.subtitleSize }?.second.orEmpty()) {
                choose("Subtitle size", sizes.map { it.second }, sizes.indexOfFirst { it.first == store.subtitleSize }) { store.subtitleSize = sizes[it].first }
            },
            Row("Colour", colors.firstOrNull { it.first == store.subtitleColor }?.second.orEmpty()) {
                choose("Subtitle colour", colors.map { it.second }, colors.indexOfFirst { it.first == store.subtitleColor }) { store.subtitleColor = colors[it].first }
            },
            Row("Background box", onOff(store.subtitleBackground)) { store.subtitleBackground = !store.subtitleBackground; render() },
            Row("Position", margins.firstOrNull { it.first == store.subtitleMargin }?.second.orEmpty()) {
                choose("Subtitle position", margins.map { it.second }, margins.indexOfFirst { it.first == store.subtitleMargin }) { store.subtitleMargin = margins[it].first }
            },
            Row("Download language", store.subtitleLanguage) {
                prompt("Subtitle language", "Two-letter code, e.g. en, ta, hi", store.subtitleLanguage) { store.subtitleLanguage = it.lowercase(); render() }
            },
            Row("OpenSubtitles API key", if (store.openSubtitlesKey.isEmpty()) "Not set • needed for in-app download" else "Set") {
                prompt("Your OpenSubtitles API key", "From opensubtitles.com → API consumers") { store.openSubtitlesKey = it; render() }
            },
            Row("Privacy", header = true),
            Row("Clear playback history", "${store.history().size} entries") { store.clearHistory(); render() },
            Row("About", header = true),
            Row("Plyra ${packageManager.getPackageInfo(packageName, 0).versionName}", "Playback by libVLC (VideoLAN). $packageName")
        )
    }
}
