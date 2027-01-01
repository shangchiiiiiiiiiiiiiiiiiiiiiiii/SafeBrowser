package com.haji.safebrowser

import android.app.*
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.net.http.SslError
import android.os.*
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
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

    private lateinit var lock: TextView
    private lateinit var star: TextView
    private lateinit var prev: TextView
    private lateinit var next: TextView
    private lateinit var progress: ProgressBar
    private val night by lazy { resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES }
    private val blue by lazy { Color.parseColor(if (night) "#8AB4F8" else "#1A56DB") }
    private val gray by lazy { Color.parseColor(if (night) "#2A2D31" else "#F1F3F6") }
    private var desktop = false
    private var upload: ValueCallback<Array<Uri>>? = null

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun icon(label: String, desc: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        contentDescription = desc
        textSize = 24f
        gravity = Gravity.CENTER
        setTextColor(blue)
        val v = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, v, true)
        setBackgroundResource(v.resourceId)
        setOnClickListener { onClick() }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        lock = TextView(this).apply { textSize = 14f }
        address = EditText(this).apply {
            hint = "Search or type URL"
            textSize = 15f
            isSingleLine = true
            background = null
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
            setOnEditorActionListener { _, action, event ->
                if (action == EditorInfo.IME_ACTION_GO || event?.action == KeyEvent.ACTION_DOWN) {
                    open(text.toString()); true
                } else false
            }
        }
        val pill = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(4), 0)
            background = GradientDrawable().apply { setColor(gray); cornerRadius = dp(26).toFloat() }
            addView(lock)
            addView(address, LinearLayout.LayoutParams(0, dp(48), 1f))
            addView(icon("⟳", "Reload") { web.reload() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressTintList = ColorStateList.valueOf(blue)
        }
        web = WebView(this)
        val bar = LinearLayout(this)
        fun add(v: TextView): TextView { bar.addView(v, LinearLayout.LayoutParams(0, dp(56), 1f)); return v }
        prev = add(icon("❮", "Back") { if (web.canGoBack()) web.goBack() })
        next = add(icon("❯", "Forward") { if (web.canGoForward()) web.goForward() })
        add(icon("⌂", "Home") { web.loadUrl(home) })
        star = add(icon("☆", "Add bookmark") { addBookmark() })
        add(icon("⋮", "Menu") { menu() })

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(if (night) Color.parseColor("#121212") else Color.WHITE)
            addView(pill, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(10), dp(8), dp(10), dp(4)) })
            addView(progress, LinearLayout.LayoutParams(-1, dp(3)))
            addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(bar, LinearLayout.LayoutParams(-1, -2))
        })
        setupWeb()
        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) {
                progress.progress = p
                progress.visibility = if (p < 100) View.VISIBLE else View.INVISIBLE
            }
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                upload?.onReceiveValue(null)
                upload = cb
                return try { startActivityForResult(params.createIntent(), 1); true }
                catch (e: ActivityNotFoundException) { upload = null; false }
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        }
        if (state == null || web.restoreState(state) == null) web.loadUrl(home)
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); web.saveState(out) }

    @Deprecated("Simple file picker result")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 1) {
            upload?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data))
            upload = null
        }
    }

    private fun refresh(url: String) {
        lock.text = if (url.startsWith("https://")) "🔒" else ""
        star.text = if (load("bookmarks").any { it.second == url }) "★" else "☆"
        prev.alpha = if (web.canGoBack()) 1f else 0.3f
        next.alpha = if (web.canGoForward()) 1f else 0.3f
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
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            if (Build.VERSION.SDK_INT >= 33) isAlgorithmicDarkeningAllowed = true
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
                refresh(url)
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
                .setMessage("$name\nfrom ${Uri.parse(url).host}" +
                    if (name.endsWith(".apk", true)) "\n\n\u26A0 APK file: it can install an app. Continue only if you trust this site." else "")
                .setPositiveButton("Download") { _, _ ->
                    val req = DownloadManager.Request(Uri.parse(url))
                        .setMimeType(mime)
                        .addRequestHeader("User-Agent", agent)
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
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
        val a = JSONArray(prefs.getString(key, null)?.let { decrypt(it) } ?: "[]")
        return (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getString("t") to o.getString("u") } }
    }

    private fun save(key: String, list: List<Pair<String, String>>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("t", it.first).put("u", it.second)) }
        prefs.edit().putString(key, encrypt(a.toString())).apply()
    }

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("data", null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder("data", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(data: String): String? = try {
        val b = Base64.decode(data, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, b, 0, 12))
        String(c.doFinal(b, 12, b.size - 12))
    } catch (e: Exception) { null }

    private fun addBookmark() {
        val url = web.url ?: return
        save("bookmarks", listOf((web.title ?: url) to url) + load("bookmarks").filter { it.second != url })
        refresh(url)
        toast("Bookmarked")
    }

    private fun menu() {
        AlertDialog.Builder(this).setItems(arrayOf("Bookmarks", "History", "Downloads", "Share page",
            if (desktop) "Mobile site" else "Desktop site", "Clear browsing data", "About")) { _, i ->
            when (i) {
                0 -> showList("bookmarks", "Bookmarks")
                1 -> showList("history", "History")
                2 -> startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
                3 -> startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND)
                    .setType("text/plain").putExtra(Intent.EXTRA_TEXT, web.url), "Share page"))
                4 -> toggleDesktop()
                5 -> clearData()
                else -> AlertDialog.Builder(this).setTitle("SafeBrowser")
                    .setMessage("Version 4.1\n\nPowered by HJCX Technologies")
                    .setPositiveButton("OK", null).show()
            }
        }.show()
    }

    private fun toggleDesktop() {
        desktop = !desktop
        web.settings.userAgentString = if (!desktop) null else
            WebSettings.getDefaultUserAgent(this).replace(Regex("\\(Linux;[^)]*\\)"), "(X11; Linux x86_64)").replace("Mobile ", "")
        web.reload()
    }

    private fun clearData() {
        AlertDialog.Builder(this).setTitle("Clear browsing data?")
            .setMessage("History, cookies, cache and site storage will be deleted. You will be signed out of sites. Bookmarks stay.")
            .setPositiveButton("Clear") { _, _ ->
                save("history", emptyList())
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
                web.clearCache(true)
                web.clearHistory()
                refresh(web.url ?: home)
                toast("Cleared")
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun showList(key: String, title: String) {
        val list = load(key)
        AlertDialog.Builder(this).setTitle(title)
            .setItems(list.map { "${it.first}\n${it.second}" }.toTypedArray()) { _, i -> open(list[i].second) }
            .setNeutralButton("Clear all") { _, _ -> save(key, emptyList()); web.url?.let { refresh(it) } }
            .setNegativeButton("Close", null).show()
    }

    private fun back() { if (web.canGoBack()) web.goBack() else finish() }

    @Deprecated("Used on Android 12 and below")
    override fun onBackPressed() = back()

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onDestroy() { web.destroy(); super.onDestroy() }
}
