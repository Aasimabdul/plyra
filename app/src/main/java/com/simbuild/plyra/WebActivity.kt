package com.simbuild.plyra

import android.net.Uri
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.simbuild.plyra.databinding.ActivityWebBinding

class WebActivity : AppCompatActivity() {
    private lateinit var binding: ActivityWebBinding
    private lateinit var store: Store
    private var currentUrl = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        binding = ActivityWebBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.padForSystemBars()
        store = Store(this)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.webView.canGoBack()) binding.webView.goBack() else finish()
            }
        })

        binding.webView.settings.javaScriptEnabled = true
        binding.webView.settings.domStorageEnabled = true
        binding.webView.settings.allowFileAccess = false
        binding.webView.settings.allowContentAccess = false
        binding.webView.settings.javaScriptCanOpenWindowsAutomatically = false
        binding.webView.settings.setSupportMultipleWindows(false)
        binding.webView.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        binding.webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url ?: return false
                if (url.scheme != "http" && url.scheme != "https") return true
                if (isMediaLink(url)) {
                    PlayQueue.play(this@WebActivity, url)
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                currentUrl = url.orEmpty()
                binding.addressBar.setText(currentUrl)
                binding.webProgress.visibility = android.view.View.VISIBLE
                binding.webProgress.progress = 0
                updateBookmarkIcon()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                currentUrl = url.orEmpty()
                binding.addressBar.setText(currentUrl)
                updateBookmarkIcon()
            }
        }
        binding.webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                binding.webProgress.progress = newProgress
                binding.webProgress.visibility = if (newProgress >= 100) android.view.View.GONE else android.view.View.VISIBLE
            }
        }

        binding.goButton.setOnClickListener { navigate() }
        binding.backButton.setOnClickListener { if (binding.webView.canGoBack()) binding.webView.goBack() }
        binding.forwardButton.setOnClickListener { if (binding.webView.canGoForward()) binding.webView.goForward() }
        binding.reloadButton.setOnClickListener {
            if (binding.webView.url.isNullOrBlank()) navigate() else binding.webView.reload()
        }
        binding.bookmarkButton.setOnClickListener { toggleBookmark() }
        binding.bookmarksButton.setOnClickListener { showBookmarks() }
        binding.addressBar.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEARCH) {
                navigate()
                true
            } else false
        }

        val startUrl = intent.getStringExtra("start_url")
        binding.webView.loadUrl(startUrl ?: "https://www.google.com")
    }

    private fun navigate() {
        val input = binding.addressBar.text.toString().trim()
        if (input.isBlank()) return
        val target = when {
            input.startsWith("https://", true) || input.startsWith("http://", true) -> input
            input.contains('.') && !input.contains(' ') -> "https://$input"
            else -> "https://www.google.com/search?q=" + java.net.URLEncoder.encode(input, "UTF-8")
        }
        val scheme = Uri.parse(target).scheme?.lowercase()
        if (scheme != "https" && scheme != "http") {
            Toast.makeText(this, "Only HTTP and HTTPS pages are supported", Toast.LENGTH_SHORT).show()
            return
        }
        binding.webView.loadUrl(target)
    }

    private fun toggleBookmark() {
        val url = binding.webView.url ?: currentUrl
        if (url.isBlank() || (Uri.parse(url).scheme != "http" && Uri.parse(url).scheme != "https")) {
            Toast.makeText(this, "Open a webpage first", Toast.LENGTH_SHORT).show()
            return
        }
        if (store.isBookmarked(url)) {
            store.removeBookmark(url)
            Toast.makeText(this, "Bookmark removed", Toast.LENGTH_SHORT).show()
        } else {
            val title = binding.webView.title?.takeIf { it.isNotBlank() } ?: Uri.parse(url).host.orEmpty()
            store.saveBookmark(url, title)
            Toast.makeText(this, "Bookmark saved", Toast.LENGTH_SHORT).show()
        }
        updateBookmarkIcon()
    }

    private fun updateBookmarkIcon() {
        val url = binding.webView.url ?: currentUrl
        binding.bookmarkButton.text = if (url.isNotBlank() && store.isBookmarked(url)) "★" else "☆"
        binding.bookmarkButton.contentDescription =
            if (url.isNotBlank() && store.isBookmarked(url)) "Remove bookmark" else "Add bookmark"
    }

    private fun showBookmarks() {
        val bookmarks = store.bookmarks()
        if (bookmarks.isEmpty()) {
            Toast.makeText(this, "No bookmarks yet — tap ☆ on a page to save it", Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Bookmarks")
            .setItems(bookmarks.map { it.second }.toTypedArray()) { _, index ->
                binding.webView.loadUrl(bookmarks[index].first)
            }
            .setNeutralButton("Manage") { _, _ -> manageBookmarks() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun manageBookmarks() {
        val bookmarks = store.bookmarks()
        if (bookmarks.isEmpty()) {
            Toast.makeText(this, "No bookmarks to manage", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Remove bookmark")
            .setItems(bookmarks.map { it.second + "\n" + it.first }.toTypedArray()) { _, index ->
                store.removeBookmark(bookmarks[index].first)
                manageBookmarks()
            }
            .setNegativeButton("Done", null)
            .show()
    }

    private fun isMediaLink(url: Uri): Boolean {
        val extension = url.lastPathSegment?.substringAfterLast('.', "")?.lowercase()
        return extension in setOf("mp4", "mkv", "webm", "mov", "avi", "m3u8", "mpd", "mp3", "m4a", "flac", "ogg", "opus", "wav")
    }

    override fun onDestroy() {
        binding.webView.stopLoading()
        binding.webView.loadUrl("about:blank")
        binding.webView.destroy()
        super.onDestroy()
    }
}
