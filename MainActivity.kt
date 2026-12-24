package com.buroda.privatebrowser

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.autofill.AutofillManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private var browser: WebView? = null
    private var startY = 0f
    private var gesturePointers = 0
    private var gestureHandled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        showHome()
    }

    private fun immersive() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { startY = ev.y; gesturePointers = 1; gestureHandled = false }
            MotionEvent.ACTION_POINTER_DOWN -> gesturePointers = ev.pointerCount
            MotionEvent.ACTION_POINTER_UP -> gesturePointers = maxOf(gesturePointers, ev.pointerCount)
            MotionEvent.ACTION_UP -> {
                val dy = startY - ev.y
                if (!gestureHandled && gesturePointers >= 2 && startY > resources.displayMetrics.heightPixels * .68f && dy > 130) {
                    gestureHandled = true
                    showHome()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun buildBase(title: String): LinearLayout {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 22, 18, 18)
            setBackgroundColor(Color.rgb(2, 9, 20))
        }
        val heading = TextView(this).apply {
            text = title; textSize = 32f; setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setPadding(0, 12, 0, 12)
        }
        root.addView(heading, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        immersive()
        return root
    }

    private fun label(s: String, size: Float = 16f) = TextView(this).apply {
        text = s; textSize = size; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        setPadding(8, 10, 8, 10)
    }

    private fun button(s: String, color: Int = Color.rgb(0, 130, 205), action: () -> Unit) = Button(this).apply {
        text = s; textSize = 16f; setTextColor(Color.WHITE); setBackgroundColor(color)
        setOnClickListener { action() }
    }

    private fun showHome() {
        destroyBrowser()
        buildBase("BURO DA")
        root.addView(label("P R I V A T E   B R O W S E R", 13f))
        root.addView(label("দুই আঙুল নিচ থেকে ওপরে সোয়াইপ করলে ব্রাউজার থেকে হোমে ফিরবেন", 14f))
        val link = EditText(this).apply {
            hint = "আপনার নিজের লিংক লিখুন (https://)"; textSize = 16f
            setSingleLine(true); setTextColor(Color.BLACK); setHintTextColor(Color.DKGRAY)
            setPadding(14, 14, 14, 14); setBackgroundColor(Color.WHITE)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        root.addView(link, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 18 })
        root.addView(button("লিংক খুলুন  ▶") { openUrl(link.text.toString()) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 10 })
        root.addView(button("🔐  Password Vault") { vaultEntry() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 12 })
        root.addView(label("✓ নিজের লিংক  •  ✓ বিজ্ঞাপন SDK নেই  •  ✓ EXIT-এ সেশন পরিষ্কার", 13f))
        root.addView(label("ওয়েবসাইটের নিজস্ব বিজ্ঞাপন বা বাইরের নেটওয়ার্ক লগ অ্যাপ নিয়ন্ত্রণ করতে পারে না।", 12f))
        root.addView(button("EXIT — ডেটা পরিষ্কার করে বের হন", Color.rgb(180, 0, 25)) { clearAndExit() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 22 })
    }

    private fun openUrl(raw: String) {
        var url = raw.trim()
        if (url.isEmpty()) { toast("আগে একটি লিংক লিখুন"); return }
        if (!url.contains("://")) url = "https://$url"
        val uri = try { URI(url) } catch (_: Exception) { null }
        if (uri == null || (uri.scheme != "https" && uri.scheme != "http") || uri.host.isNullOrBlank()) {
            toast("সঠিক HTTP বা HTTPS লিংক দিন"); return
        }
        destroyBrowser()
        val w = WebView(this)
        browser = w
        w.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = true
            @Suppress("DEPRECATION")
            saveFormData = false
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        w.webChromeClient = WebChromeClient()
        w.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val scheme = request?.url?.scheme ?: return true
                return scheme != "https" && scheme != "http"
            }
        }
        w.setBackgroundColor(Color.BLACK)
        root.removeAllViews()
        root.addView(w, LinearLayout.LayoutParams(-1, 0, 1f))
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        controls.addView(button("হোম") { showHome() }, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(button("রিফ্রেশ") { w.reload() }, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(button("EXIT", Color.RED) { clearAndExit() }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(controls)
        w.loadUrl(url)
        immersive()
    }

    // Vault: PIN-derived AES-256-GCM key; credentials are encrypted in app-private storage.
    private fun vaultEntry() {
        val prefs = getSharedPreferences("vault_secure", MODE_PRIVATE)
        if (!prefs.contains("salt")) {
            val fields = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18, 4, 18, 4) }
            val p1 = pinField("নতুন PIN (কমপক্ষে ৬ সংখ্যা)")
            val p2 = pinField("PIN আবার লিখুন")
            fields.addView(p1); fields.addView(p2)
            AlertDialog.Builder(this).setTitle("Password Vault তৈরি করুন").setMessage("এই PIN ছাড়া সংরক্ষিত পাসওয়ার্ড খোলা যাবে না। ভুলে গেলে পুনরুদ্ধার সম্ভব নয়।")
                .setView(fields).setPositiveButton("তৈরি করুন") { _, _ ->
                    val a = p1.text.toString(); val b = p2.text.toString()
                    if (a.length < 6 || a != b) toast("PIN মিলছে না বা ৬ সংখ্যার কম")
                    else {
                        val salt = randomBytes(16)
                        prefs.edit().putString("salt", b64(salt)).putString("verifier", b64(deriveKey(a, salt))).apply()
                        showVault(a, salt)
                    }
                }.setNegativeButton("বাতিল", null).show()
        } else {
            val input = pinField("আপনার Vault PIN")
            AlertDialog.Builder(this).setTitle("Password Vault খুলুন").setView(input)
                .setPositiveButton("খুলুন") { _, _ ->
                    try {
                        val salt = fromB64(prefs.getString("salt", "")!!)
                        val key = deriveKey(input.text.toString(), salt)
                        val expected = fromB64(prefs.getString("verifier", "")!!)
                        if (MessageDigest.isEqual(expected, key)) showVault(input.text.toString(), salt)
                        else toast("ভুল PIN")
                    } catch (_: Exception) { toast("Vault খোলা যায়নি") }
                }.setNegativeButton("বাতিল", null).show()
        }
    }

    private fun pinField(hintText: String) = EditText(this).apply {
        hint = hintText; inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    }

    private fun showVault(pin: String, salt: ByteArray) {
        val key = deriveKey(pin, salt)
        val entries = readVault(key)
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(12, 8, 12, 8) }
        if (entries.length() == 0) panel.addView(label("এখনো কোনো পাসওয়ার্ড সংরক্ষণ করা হয়নি।"))
        for (i in 0 until entries.length()) {
            val item = entries.getJSONObject(i)
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val info = TextView(this).apply {
                text = item.optString("site") + "\nইউজারনেম: " + item.optString("username")
                setTextColor(Color.WHITE); textSize = 14f
            }
            row.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button("দেখুন") { showCredential(item) })
            row.addView(button("মুছুন", Color.rgb(130, 20, 30)) { deleteCredential(key, i); showVault(pin, salt) })
            panel.addView(row)
        }
        val scroll = ScrollView(this).apply { addView(panel) }
        AlertDialog.Builder(this).setTitle("🔐 Password Vault").setView(scroll)
            .setPositiveButton("+ নতুন পাসওয়ার্ড") { _, _ -> addCredential(key, pin, salt) }
            .setNegativeButton("বন্ধ", null).show()
    }

    private fun addCredential(key: ByteArray, pin: String, salt: ByteArray) {
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(18, 4, 18, 4) }
        val site = EditText(this).apply { hint = "ওয়েবসাইটের নাম বা ঠিকানা" }
        val user = EditText(this).apply { hint = "ইউজারনেম" }
        val pass = EditText(this).apply { hint = "পাসওয়ার্ড"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD }
        listOf(site, user, pass).forEach { it.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS; form.addView(it) }
        AlertDialog.Builder(this).setTitle("নতুন লগইন সংরক্ষণ").setView(form)
            .setPositiveButton("এনক্রিপ্ট করে রাখুন") { _, _ ->
                if (site.text.isBlank() || pass.text.isBlank()) toast("ওয়েবসাইট ও পাসওয়ার্ড লিখুন")
                else {
                    val arr = readVault(key)
                    arr.put(JSONObject().put("site", site.text.toString()).put("username", user.text.toString()).put("password", pass.text.toString()))
                    writeVault(key, arr); toast("এনক্রিপ্ট করে সংরক্ষণ করা হয়েছে")
                    showVault(pin, salt)
                }
            }.setNegativeButton("বাতিল", null).show()
    }

    private fun showCredential(item: JSONObject) {
        val msg = "ওয়েবসাইট: ${item.optString("site")}\nইউজারনেম: ${item.optString("username")}\nপাসওয়ার্ড: ${item.optString("password")}"
        AlertDialog.Builder(this).setTitle("সংরক্ষিত তথ্য").setMessage(msg).setPositiveButton("বন্ধ", null).show()
    }

    private fun deleteCredential(key: ByteArray, index: Int) {
        val old = readVault(key); val updated = JSONArray()
        for (i in 0 until old.length()) if (i != index) updated.put(old.getJSONObject(i))
        writeVault(key, updated)
    }

    private fun vaultFile() = java.io.File(filesDir, "vault.bin")
    private fun readVault(key: ByteArray): JSONArray {
        val file = vaultFile(); if (!file.exists()) return JSONArray()
        return try {
            val bytes = file.readBytes(); val iv = bytes.copyOfRange(0, 12); val cipherText = bytes.copyOfRange(12, bytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            JSONArray(String(cipher.doFinal(cipherText), Charsets.UTF_8))
        } catch (_: Exception) { toast("Vault ডেটা পড়া যায়নি; PIN বা ফাইল পরীক্ষা করুন"); JSONArray() }
    }

    private fun writeVault(key: ByteArray, data: JSONArray) {
        try {
            val iv = randomBytes(12); val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            vaultFile().writeBytes(iv + cipher.doFinal(data.toString().toByteArray(Charsets.UTF_8)))
        } catch (_: Exception) { toast("Vault সংরক্ষণ করা যায়নি") }
    }

    private fun deriveKey(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 210000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }
    private fun randomBytes(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }
    private fun b64(bytes: ByteArray) = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
    private fun fromB64(value: String) = android.util.Base64.decode(value, android.util.Base64.NO_WRAP)

    private fun destroyBrowser() {
        try { browser?.stopLoading(); browser?.clearHistory(); browser?.clearCache(true); browser?.loadUrl("about:blank"); browser?.removeAllViews(); browser?.destroy() } catch (_: Exception) {}
        browser = null
    }

    private fun clearAndExit() {
        destroyBrowser()
        try { WebStorage.getInstance().deleteAllData() } catch (_: Exception) {}
        try { CookieManager.getInstance().removeAllCookies { CookieManager.getInstance().flush(); runOnUiThread { finishAffinity() } } }
        catch (_: Exception) { finishAffinity() }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() { showHome() }
    override fun onDestroy() { if (isFinishing) destroyBrowser(); super.onDestroy() }
}
