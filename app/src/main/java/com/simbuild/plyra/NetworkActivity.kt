package com.simbuild.plyra

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.simbuild.plyra.databinding.ActivityHomeBinding
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.MediaBrowser

/** Browses network folders and LAN servers with libVLC's own access modules. */
class NetworkActivity : AppCompatActivity() {
    private lateinit var binding: ActivityHomeBinding
    private lateinit var libVLC: LibVLC
    private lateinit var browser: MediaBrowser
    private val adapter = RowAdapter()
    private val handler = Handler(Looper.getMainLooper())
    private val entries = mutableListOf<Pair<String, IMedia>>()
    private val stack = mutableListOf<Uri?>()
    private var multicast: WifiManager.MulticastLock? = null
    private var loading = false
    private val timeout = Runnable {
        loading = false
        render()
    }

    private val listener = object : MediaBrowser.EventListener {
        override fun onMediaAdded(index: Int, media: IMedia) {
            val uri = media.uri
            val name = media.getMeta(0) ?: uri.lastPathSegment ?: uri.host ?: "Item"
            entries.add(name to media)
            Log.i("Plyra", "browse item directory=${media.type == IMedia.Type.Directory}")
            render()
        }

        override fun onMediaRemoved(index: Int, media: IMedia) {
            entries.removeAll { it.second.uri == media.uri }
            render()
        }

        override fun onBrowseEnd() {
            handler.removeCallbacks(timeout)
            loading = false
            Log.i("Plyra", "browse end count=${entries.size}")
            render()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.padForSystemBars()
        styleHome(binding)
        binding.search.visibility = View.GONE
        binding.tabBar.visibility = View.GONE
        binding.viewMode.visibility = View.GONE
        binding.refresh.visibility = View.GONE
        binding.openMedia.visibility = View.GONE
        binding.list.setPadding(binding.list.paddingLeft, 0, binding.list.paddingRight, 0)
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter

        libVLC = LibVLC(this, arrayListOf("--network-caching=1500"))
        VlcDialogs.attach(this, libVLC)
        browser = MediaBrowser(libVLC, listener)
        val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        multicast = wifi.createMulticastLock("plyra-discovery").apply { setReferenceCounted(false); acquire() }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                stack.removeLastOrNull()
                if (stack.isEmpty()) finish() else load(stack.last())
            }
        })
        val start = intent.getStringExtra("url")?.let { Uri.parse(it) }
        stack.add(start)
        load(start)
    }

    private fun load(uri: Uri?) {
        entries.clear()
        loading = true
        binding.title.text = uri?.let { it.lastPathSegment ?: it.host } ?: "On this network"
        handler.removeCallbacks(timeout)
        handler.postDelayed(timeout, 20_000)
        render()
        // Flag 1 lets libVLC ask for a login when the server requires one.
        if (uri == null) browser.discoverNetworkShares() else browser.browse(uri, 1)
    }

    private fun render() {
        val rows = mutableListOf<Row>()
        if (loading) rows += Row("Searching…", "This can take a few seconds")
        rows += entries.sortedWith(compareBy({ it.second.type != IMedia.Type.Directory }, { it.first.lowercase() }))
            .map { (name, media) ->
                val directory = media.type == IMedia.Type.Directory
                Row(name, if (directory) "Folder" else "", if (directory) R.drawable.ic_folder else R.drawable.ic_video) {
                    if (directory) {
                        stack.add(media.uri)
                        load(media.uri)
                    } else PlayQueue.play(this, media.uri)
                }
            }
        if (!loading && entries.isEmpty()) {
            rows += Row("Nothing found", "Check the address, that the server is on, and that both devices share a network. Tap to retry.", R.drawable.ic_rotate) {
                load(stack.lastOrNull())
            }
        }
        adapter.submit(rows)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        multicast?.release()
        if (::browser.isInitialized) browser.release()
        if (::libVLC.isInitialized) libVLC.release()
        super.onDestroy()
    }

    companion object {
        fun open(context: Context, url: String?) =
            context.startActivity(Intent(context, NetworkActivity::class.java).putExtra("url", url))
    }
}
