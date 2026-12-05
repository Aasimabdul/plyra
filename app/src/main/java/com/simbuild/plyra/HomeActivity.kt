package com.simbuild.plyra

import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import com.simbuild.plyra.databinding.ActivityHomeBinding
import java.util.concurrent.Executors

class HomeActivity : AppCompatActivity() {
    private lateinit var binding: ActivityHomeBinding
    private lateinit var store: Store
    private val adapter = RowAdapter()
    private val worker = Executors.newSingleThreadExecutor()
    private var tab = 0
    private var library: List<MediaItem> = emptyList()
    private var stale = true // true until scanned, and again whenever Android's media index changes
    private var scanning = false
    private var folder: String? = null // path of the folder opened in the Folders tab
    private var showRecent = false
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
    private val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            stale = true
        }
    }
    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Library.hasAccess(this)) scan() else render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        store = Store(this)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.padForSystemBars()
        styleHome(binding)
        // Two columns on phones, more on wider screens.
        val columns = maxOf(2, resources.configuration.screenWidthDp / 180)
        binding.list.layoutManager = GridLayoutManager(this, columns).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int) = if (adapter.isTile(position)) 1 else columns
            }
        }
        binding.list.adapter = adapter
        tab = savedInstanceState?.getInt("tab") ?: HOME
        folder = savedInstanceState?.getString("folder")
        showRecent = savedInstanceState?.getBoolean("recent") ?: false
        tabs().forEachIndexed { index, view -> view.setOnClickListener { folder = null; select(index) } }
        binding.openMedia.setOnClickListener { openMedia() }
        binding.viewMode.setOnClickListener { choose("View", VIEWS, store.view) { store.view = it } }
        binding.refresh.setOnClickListener { if (Library.hasAccess(this)) scan() else permissionRequest.launch(Library.permissions()) }
        listOf(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI).forEach {
            contentResolver.registerContentObserver(it, true, mediaObserver)
        }
        binding.search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = render()
            override fun afterTextChanged(s: Editable?) = Unit
        })
        backCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                if (folder != null) {
                    folder = null
                    select(tab)
                } else {
                    select(HOME)
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, backCallback)
        select(tab)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
        outState.putString("folder", folder)
        outState.putBoolean("recent", showRecent)
    }

    override fun onResume() {
        super.onResume()
        if (Library.hasAccess(this) && stale) scan() else render()
    }

    override fun onDestroy() {
        contentResolver.unregisterContentObserver(mediaObserver)
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun tabs(): List<TextView> =
        listOf(binding.tabHome, binding.tabFolders, binding.tabNetwork, binding.tabSettings)

    private fun select(index: Int) {
        tab = index
        highlightTab(tabs(), TAB_ICONS, tab)
        val media = tab <= FOLDERS
        binding.search.visibility = if (media) View.VISIBLE else View.GONE
        binding.refresh.visibility = if (media) View.VISIBLE else View.GONE
        binding.viewMode.visibility = if (tab == HOME) View.VISIBLE else View.GONE
        render()
        binding.list.scrollToPosition(0)
    }

    private fun scan() {
        if (scanning) return
        scanning = true
        stale = false
        Thumbnails.clear()
        render()
        val app = applicationContext
        worker.execute {
            val found = Library.scan(app)
            runOnUiThread {
                library = found
                scanning = false
                render()
            }
        }
    }

    private fun render() {
        if (!::binding.isInitialized) return
        backCallback.isEnabled = tab != HOME || folder != null
        binding.title.text = if (tab == FOLDERS && folder != null) folderName(folder!!) else TITLES[tab]
        val query = binding.search.text.toString().trim()
        adapter.submit(
            when (tab) {
                HOME -> homeRows(query)
                FOLDERS -> folderRows(query)
                NETWORK -> networkRows()
                else -> settingsRows()
            }
        )
    }

    private fun openMedia() {
        glassMenu("Open media", listOf("File from this device", "Network URL"), icons = listOf(R.drawable.ic_folder, R.drawable.ic_network)) {
            if (it == 0) openFile() else openUrl()
        }
    }

    private fun openFile() = picker.launch(arrayOf("video/*", "audio/*", "application/octet-stream", "application/x-matroska"))

    private fun openUrl() = prompt("Open network media", "http, https, rtsp, ftp or smb URL") {
        PlayQueue.play(this, Uri.parse(it))
    }

    private fun historyRow(entry: HistoryEntry, style: Int = STYLE_LIST): Row {
        val progress = if (entry.duration > 0) (entry.position * 1000 / entry.duration).toInt() else -1
        val detail = if (entry.position > 0) "Resume at ${formatTime(entry.position)}" +
            (if (entry.duration > 0) " of ${formatTime(entry.duration)}" else "") else "Played"
        return Row(entry.name, detail, R.drawable.ic_play, progress, style = style, onLongClick = {
            GlassSheet(
                this, entry.name, "Remove from history? The file is not deleted.",
                buttons = listOf(SheetButton("Cancel"), SheetButton("Remove") { store.remove(entry.uri); render() })
            ).show()
        }) { PlayQueue.play(this, Uri.parse(entry.uri)) }
    }

    private fun mediaRow(item: MediaItem, queue: List<MediaItem>) = Row(
        item.name,
        listOf(item.folder, if (item.duration > 0) formatTime(item.duration) else "").filter { it.isNotEmpty() }.joinToString(" • "),
        if (item.isAudio) R.drawable.ic_audio else R.drawable.ic_video
    ) { PlayQueue.play(this, item.uri, queue.map { it.uri }) }

    /** A video on Home, drawn in the chosen view with its preview. */
    private fun homeVideoRow(item: MediaItem, queue: List<MediaItem>) =
        mediaRow(item, queue).copy(style = store.view, thumb = if (item.isAudio) null else item.uri)

    private fun folderName(path: String) = path.substringAfterLast('/').ifEmpty { "Storage" }

    private fun sorted(items: List<MediaItem>) = when (store.sort) {
        1 -> items.sortedBy { it.name.lowercase() }
        2 -> items.sortedByDescending { it.duration }
        else -> items.sortedByDescending { it.added }
    }

    /** Section title that also opens the sort choices. */
    private fun sortHeader(title: String, count: Int) = Row("$title ($count)  •  ${SORTS[store.sort]}  ▾", header = true) {
        choose("Sort by", SORTS, store.sort) { store.sort = it }
    }

    private fun accessRows(): List<Row> = listOf(
        Row("Allow media access", "Needed to list videos and music on this device. Nothing is uploaded.", R.drawable.ic_folder) {
            permissionRequest.launch(Library.permissions())
        },
        Row("Open a file instead", "No permission needed", R.drawable.ic_add) { openFile() }
    )

    private fun emptyRow(title: String, detail: String) =
        if (scanning) Row("Scanning…") else Row(title, detail)

    private fun homeRows(query: String): List<Row> {
        val rows = mutableListOf<Row>()
        val history = store.history()
        if (query.isNotEmpty()) {
            val recent = history.filter { it.name.contains(query, true) }
            val local = sorted(library.filter { it.name.contains(query, true) })
            if (recent.isNotEmpty()) {
                rows += Row("Recently played", header = true)
                rows += recent.map { historyRow(it) }
            }
            if (local.isNotEmpty()) {
                rows += Row("On this device", header = true)
                rows += local.map { homeVideoRow(it, local) }
            }
            if (rows.isEmpty()) rows += Row("Nothing matches “$query”")
            return rows
        }

        // Kept short so the video list starts near the top of the screen.
        val unfinished = history.filter { it.position > 0 }.take(3)
        if (unfinished.isNotEmpty()) {
            rows += Row("Continue watching", header = true)
            rows += unfinished.map { historyRow(it, STYLE_PILL) }
        }
        val others = history.filter { it !in unfinished }.take(10)
        if (others.isNotEmpty()) {
            rows += Row("Recently played (${others.size})  ${if (showRecent) "▴" else "▾"}", header = true) {
                showRecent = !showRecent
                render()
            }
            if (showRecent) rows += others.map { historyRow(it) }
        }

        if (!Library.hasAccess(this)) {
            rows += Row("All videos", header = true)
            return rows + accessRows()
        }
        val videos = sorted(library.filter { !it.isAudio })
        rows += sortHeader("All videos", videos.size)
        rows += videos.map { homeVideoRow(it, videos) }
        if (videos.isEmpty()) rows += emptyRow("No videos found", "Videos on this device appear here. Use + to open a file or URL.")
        return rows
    }

    private fun folderRows(query: String): List<Row> {
        if (!Library.hasAccess(this)) return accessRows()
        val rows = mutableListOf<Row>()
        val open = folder
        if (open != null) {
            val files = sorted(library.filter { it.path == open && it.name.contains(query, true) })
            rows += Row("All folders", "Go back", R.drawable.ic_back) { folder = null; select(FOLDERS) }
            rows += sortHeader("Files", files.size)
            rows += files.map { mediaRow(it, files) }
            if (files.isEmpty()) rows += emptyRow("No matching files", "Refresh if files were added or removed")
            return rows
        }
        // Grouped by full path, so two folders that share a name stay separate.
        val folders = library.groupBy { it.path }
            .filterKeys { folderName(it).contains(query, true) }
            .toList().sortedBy { folderName(it.first).lowercase() }
        val names = folders.groupingBy { folderName(it.first) }.eachCount()
        rows += Row("Folders (${folders.size})", header = true)
        rows += folders.map { (path, files) ->
            val videos = files.count { !it.isAudio }
            val songs = files.size - videos
            val counts = listOfNotNull(
                if (videos > 0) "$videos ${if (videos == 1) "video" else "videos"}" else null,
                if (songs > 0) "$songs ${if (songs == 1) "song" else "songs"}" else null
            ).joinToString(" • ")
            val name = folderName(path)
            val detail = if ((names[name] ?: 0) > 1) "$counts • $path" else counts
            Row(name, detail, R.drawable.ic_folder) { folder = path; select(FOLDERS) }
        }
        if (folders.isEmpty()) rows += emptyRow("No folders found", "Folders that contain videos or music appear here")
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
        glassMenu(title, labels, current) {
            onPick(it)
            render()
        }
    }

    private fun chooseTheme() {
        val current = Themes.current(this).id
        GlassSheet(this, "Theme", items = Themes.all.map { theme ->
            SheetItem(theme.name, checked = theme.id == current, swatch = theme.swatch) {
                if (theme.id != current) {
                    store.theme = theme.id
                    recreate()
                }
            }
        }).show()
    }

    private fun settingsRows(): List<Row> {
        val seekValues = listOf(5, 10, 15, 30)
        val sizes = listOf(20 to "Small", 16 to "Normal", 12 to "Large", 9 to "Huge")
        val colors = listOf(0xFFFFFF to "White", 0xFFFF00 to "Yellow", 0x39D9FF to "Cyan")
        val margins = listOf(0 to "Bottom", 80 to "Raised", 180 to "High")
        fun onOff(v: Boolean) = if (v) "On" else "Off"
        return listOf(
            Row("Appearance", header = true),
            Row("Theme", Themes.current(this).name) { chooseTheme() },
            Row("Liquid Glass", onOff(store.glass) + " • translucent cards, menus and tab bar") {
                store.glass = !store.glass
                recreate()
            },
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

    private companion object {
        const val HOME = 0
        const val FOLDERS = 1
        const val NETWORK = 2
        val TITLES = listOf("Plyra", "Folders", "Network", "Settings")
        val SORTS = listOf("Newest first", "Name", "Longest first")
        val VIEWS = listOf("List", "Stack", "Grid") // order matches the STYLE_ constants
        val TAB_ICONS = listOf(R.drawable.ic_home, R.drawable.ic_folder, R.drawable.ic_network, R.drawable.ic_settings)
    }
}
