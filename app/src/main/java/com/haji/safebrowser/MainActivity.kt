package com.haji.safebrowser

import android.app.*
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.os.*
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import android.window.OnBackInvokedDispatcher

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var address: EditText
    private val prefs by lazy { getSharedPreferences("data", MODE_PRIVATE) }
    private val home = "https://www.google.com"

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        address = EditText(this).apply {
            hint = "Search or type URL"
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
            setOnEditorActionListener { _, action, event ->
                if (action == EditorInfo.IME_ACTION_GO || event?.action == KeyEvent.ACTION_DOWN) {
                    open(text.toString()); true
                } else false
            }
        }
        web = WebView(this)
        val bar = LinearLayout(this)
        fun button(label: String, onClick: () -> Unit) = bar.addView(
            Button(this).apply { text = label; setOnClickListener { onClick() } },
            LinearLayout.LayoutParams(0, -2, 1f))
        button("◀") { if (web.canGoBack()) web.goBack() }
        button("▶") { if (web.canGoForward()) web.goForward() }
        button("⟳") { web.reload() }
        button("☆") { addBookmark() }
        button("≡") { menu() }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(address, LinearLayout.LayoutParams(-1, -2))
            addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(bar, LinearLayout.LayoutParams(-1, -2))
        })
        setupWeb()
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        }
        web.loadUrl(home)
    }

    private fun setupWeb() {
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            setGeolocationEnabled(false)
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean =
                when (r.url.scheme) {
                    "https" -> false
                    "http" -> { v.loadUrl(r.url.buildUpon().scheme("https").build().toString()); true }
                    else -> true // block file:, intent:, etc.
                }
            override fun onReceivedSslError(v: WebView, h: SslErrorHandler, e: SslError) {
                h.cancel()
                toast("Blocked: invalid SSL certificate")
            }
            override fun doUpdateVisitedHistory(v: WebView, url: String, reload: Boolean) {
                address.setText(url)
            }
            override fun onPageFinished(v: WebView, url: String) {
                val list = load("history")
                if (list.firstOrNull()?.second != url)
                    save("history", listOf((v.title ?: url) to url) + list.take(199))
            }
        }
        web.setDownloadListener { url, agent, disposition, mime, _ ->
            if (!url.startsWith("https://")) { toast("Only HTTPS downloads are allowed"); return@setDownloadListener }
            val name = URLUtil.guessFileName(url, disposition, mime)
            AlertDialog.Builder(this).setTitle("Download file?")
                .setMessage("$name\nfrom ${Uri.parse(url).host}")
                .setPositiveButton("Download") { _, _ ->
                    val req = DownloadManager.Request(Uri.parse(url))
                        .setMimeType(mime)
                        .addRequestHeader("User-Agent", agent)
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                    CookieManager.getInstance().getCookie(url)?.let { req.addRequestHeader("Cookie", it) }
                    getSystemService(DownloadManager::class.java).enqueue(req)
                }
                .setNegativeButton("Cancel", null).show()
        }
    }

    private fun open(input: String) {
        val t = input.trim()
        if (t.isEmpty()) return
        val url = when {
            t.startsWith("https://") -> t
            t.startsWith("http://") -> "https://" + t.removePrefix("http://")
            '.' in t && ' ' !in t -> "https://$t"
            else -> "https://www.google.com/search?q=" + Uri.encode(t)
        }
        web.loadUrl(url)
        web.requestFocus()
    }

    private fun load(key: String): List<Pair<String, String>> {
        val a = JSONArray(prefs.getString(key, "[]"))
        return (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getString("t") to o.getString("u") } }
    }

    private fun save(key: String, list: List<Pair<String, String>>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("t", it.first).put("u", it.second)) }
        prefs.edit().putString(key, a.toString()).apply()
    }

    private fun addBookmark() {
        val url = web.url ?: return
        save("bookmarks", listOf((web.title ?: url) to url) + load("bookmarks").filter { it.second != url })
        toast("Bookmarked")
    }

    private fun menu() {
        AlertDialog.Builder(this).setItems(arrayOf("Bookmarks", "History", "Downloads")) { _, i ->
            when (i) {
                0 -> showList("bookmarks", "Bookmarks")
                1 -> showList("history", "History")
                else -> startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
            }
        }.show()
    }

    private fun showList(key: String, title: String) {
        val list = load(key)
        AlertDialog.Builder(this).setTitle(title)
            .setItems(list.map { "${it.first}\n${it.second}" }.toTypedArray()) { _, i -> open(list[i].second) }
            .setNeutralButton("Clear all") { _, _ -> save(key, emptyList()) }
            .setNegativeButton("Close", null).show()
    }

    private fun back() { if (web.canGoBack()) web.goBack() else finish() }

    @Deprecated("Used on Android 12 and below")
    override fun onBackPressed() = back()

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onDestroy() { web.destroy(); super.onDestroy() }
}
