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
import androidx.appcompat.app.AppCompatActivity
import com.simbuild.plyra.databinding.ActivityWebBinding

class WebActivity : AppCompatActivity() {
    private lateinit var binding: ActivityWebBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        Themes.apply(this)
        super.onCreate(savedInstanceState)
        binding = ActivityWebBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.padForSystemBars()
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
                if (url.scheme != "http" && url.scheme != "https") return true // never launch other apps from a page
                if (isMediaLink(url)) {
                    PlayQueue.play(this@WebActivity, url)
                    return true
                }
                return false
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                binding.addressBar.setText(url.orEmpty())
            }
        }
        binding.webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                binding.webProgress.progress = newProgress
                binding.webProgress.visibility = if (newProgress >= 100) android.view.View.GONE else android.view.View.VISIBLE
            }
        }
        binding.goButton.setOnClickListener { navigate() }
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
            input.contains('.') && !input.contains(' ') -> "https://" + input
            else -> "https://www.google.com/search?q=" + java.net.URLEncoder.encode(input, "UTF-8")
        }
        if (!target.startsWith("https://") && !target.startsWith("http://")) {
            Toast.makeText(this, "Only HTTP and HTTPS pages are supported", Toast.LENGTH_SHORT).show()
            return
        }
        binding.webView.loadUrl(target)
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
