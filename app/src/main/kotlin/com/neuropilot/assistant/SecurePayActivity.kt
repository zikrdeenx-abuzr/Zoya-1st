package com.neuropilot.assistant

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.webkit.WebViewAssetLoader
import com.neuropilot.core.PaymentPolicy
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.math.BigDecimal

class SecurePayActivity : ComponentActivity() {
    companion object {
        const val EXTRA_NAME = "securepay.name"
        const val EXTRA_VPA = "securepay.vpa"
        const val EXTRA_AMOUNT = "securepay.amount"
        const val EXTRA_NOTE = "securepay.note"
        const val EXTRA_APP = "securepay.app"

        private val ALLOWED_PATHS = setOf(
            "/assets/securepay/index.html",
            "/assets/securepay/style.css",
            "/assets/securepay/payment.js"
        )
        private const val START_URL = "${SecurePayBridge.TRUSTED_ORIGIN}/assets/securepay/index.html"
    }

    private lateinit var store: SecurePayStore
    private lateinit var bridge: SecurePayBridge
    private lateinit var statusBanner: TextView
    private lateinit var reconcileBtn: Button
    private lateinit var webView: WebView
    private var pageReady = false
    private var bridgeAttached = false

    override fun onCreate(savedInstanceState: Bundle?) {
        AppAppearance.apply(this)
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)

        store = SecurePayStore(this)
        intent?.getStringExtra(EXTRA_APP)?.takeIf { it.isNotBlank() }?.let {
            val normalized = PaymentPolicy.normalizeAppKey(it)
            if (normalized != "chooser") store.setPreferredApp(normalized)
        }
        bridge = SecurePayBridge(this, store) { runOnUiThread { refreshNativeStatus() } }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#080E19"))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(6))
            setBackgroundColor(Color.parseColor("#0D1827"))
        }

        val btnBack = barBtn("← Back", "#1A2C42") { finish() }
        val btnBenef = barBtn("Beneficiaries", "#0E495C") { showBeneficiariesDialog() }
        val btnPrefs = barBtn("UPI App/Limits", "#1E3A5F") { showAppAndLimitsDialog() }
        topBar.addView(btnBack, LinearLayout.LayoutParams(0, dp(38), 0.9f).apply { rightMargin = dp(6) })
        topBar.addView(btnBenef, LinearLayout.LayoutParams(0, dp(38), 1.2f).apply { rightMargin = dp(6) })
        topBar.addView(btnPrefs, LinearLayout.LayoutParams(0, dp(38), 1.2f))
        root.addView(topBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        statusBanner = TextView(this).apply {
            setTextColor(Color.parseColor("#E8F5FF"))
            textSize = 12f
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.parseColor("#112233"))
        }
        root.addView(statusBanner, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        reconcileBtn = barBtn("Reconcile Pending Transfer (Native)", "#7A1E2C") { showReconcileDialog() }.apply {
            visibility = View.GONE
        }
        root.addView(reconcileBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)).apply {
            leftMargin = dp(10)
            rightMargin = dp(10)
            topMargin = dp(6)
            bottomMargin = dp(4)
        })

        webView = WebView(this)
        configureHardenedWebView(webView)
        bridgeAttached = bridge.attach(webView)

        if (bridgeAttached) {
            root.addView(webView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            webView.loadUrl(START_URL)
        } else {
            val fallbackBtn = barBtn("Open Native-Only Payment Review", "#0E495C") { showNativeFallbackForm() }
            root.addView(fallbackBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply {
                setMargins(dp(16), dp(24), dp(16), dp(16))
            })
        }

        setContentView(root)
        refreshNativeStatus()
    }

    @Suppress("SetJavaScriptEnabled")
    private fun configureHardenedWebView(wv: WebView) {
        val assetLoader = WebViewAssetLoader.Builder()
            .setDomain("appassets.androidplatform.net")
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_NO_CACHE
            setSupportMultipleWindows(false)
        }

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val u = request.url
                val okOrigin = u.scheme == "https" && u.host == "appassets.androidplatform.net"
                val okPath = u.path in ALLOWED_PATHS
                if (!okOrigin || !okPath) {
                    return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }
                return assetLoader.shouldInterceptRequest(u)
                    ?: WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

            override fun onPageFinished(view: WebView, url: String?) {
                if (url == START_URL) {
                    pageReady = true
                    prefillFromIntent(intent)
                }
            }
        }
    }

    private fun prefillFromIntent(src: android.content.Intent?) {
        if (!pageReady || src == null) return
        val name = src.getStringExtra(EXTRA_NAME)?.trim().orEmpty()
        val vpa = src.getStringExtra(EXTRA_VPA)?.trim().orEmpty()
        val amt = src.getStringExtra(EXTRA_AMOUNT)?.trim().orEmpty()
        val note = src.getStringExtra(EXTRA_NOTE)?.trim().orEmpty()
        if (name.isEmpty() && vpa.isEmpty() && amt.isEmpty() && note.isEmpty()) return
        prefillWebFields(name, vpa, amt, note)
    }

    private fun prefillWebFields(name: String, vpa: String, amt: String, note: String) {
        if (!pageReady) return
        val js = "(function(){" +
            "var n=document.getElementById('name');if(n)n.value=${JSONObject.quote(name)};" +
            "var v=document.getElementById('vpa');if(v)v.value=${JSONObject.quote(vpa)};" +
            "var a=document.getElementById('amount');if(a)a.value=${JSONObject.quote(amt)};" +
            "var t=document.getElementById('note');if(t)t.value=${JSONObject.quote(note)};" +
            "})();"
        webView.evaluateJavascript(js, null)
    }

    private fun refreshNativeStatus() {
        val appLabel = store.preferredApp().uppercase()
        val bCount = store.getBeneficiaries().count { it.verified }
        val spent = store.dailySpentToday().toPlainString()
        val dCap = store.dailyLimit().toPlainString()
        val locked = store.isUnreconciled()
        if (locked) {
            val p = store.pendingTransaction()
            statusBanner.setBackgroundColor(Color.parseColor("#4A121E"))
            statusBanner.text = "LOCKED (Unreconciled): ₹${p?.amount ?: "?"} → ${p?.vpa ?: "?"} [${p?.status ?: "UNKNOWN"}]. Check UPI app/bank history before reconciling."
            reconcileBtn.visibility = View.VISIBLE
        } else {
            statusBanner.setBackgroundColor(Color.parseColor("#0D2636"))
            statusBanner.text = "UPI App: $appLabel · Verified Beneficiaries: $bCount · Today: ₹$spent / ₹$dCap · PIN/OTP never collected"
            reconcileBtn.visibility = View.GONE
        }
    }

    private fun showBeneficiariesDialog() {
        val list = store.getBeneficiaries()
        val items = mutableListOf("+ Add & Verify New Beneficiary")
        for (b in list) {
            items.add("${b.name} (${b.vpa}) ✓ [Tap to Fill]")
        }
        AlertDialog.Builder(this)
            .setTitle("Verified Beneficiaries (Encrypted)")
            .setItems(items.toTypedArray()) { _, idx ->
                if (idx == 0) {
                    showAddBeneficiaryDialog()
                } else {
                    val chosen = list[idx - 1]
                    AlertDialog.Builder(this)
                        .setTitle(chosen.name)
                        .setMessage("Verified UPI ID: ${chosen.vpa}")
                        .setPositiveButton("Use in Payment Form") { _, _ ->
                            prefillWebFields(chosen.name, chosen.vpa, "", "")
                        }
                        .setNeutralButton("Delete") { _, _ ->
                            store.removeBeneficiary(chosen.vpa)
                            refreshNativeStatus()
                        }
                        .setNegativeButton("Close", null)
                        .show()
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showAddBeneficiaryDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(6))
        }
        val nameEt = EditText(this).apply { hint = "Beneficiary Name (e.g. Brother)" }
        val vpaEt = EditText(this).apply { hint = "Verified UPI ID (e.g. name@bank)" }
        box.addView(nameEt)
        box.addView(vpaEt)

        AlertDialog.Builder(this)
            .setTitle("Add Verified Beneficiary")
            .setMessage("Only add UPI IDs you have personally verified. Encrypted via AndroidKeyStore AES-256.")
            .setView(box)
            .setPositiveButton("Save & Verify") { _, _ ->
                val ok = runCatching {
                    store.saveVerifiedBeneficiary(nameEt.text.toString(), vpaEt.text.toString())
                }.getOrDefault(false)
                if (!ok) {
                    AlertDialog.Builder(this)
                        .setTitle("Invalid Beneficiary")
                        .setMessage("Enter a valid name and UPI ID format (e.g. name@bank).")
                        .setPositiveButton("OK", null)
                        .show()
                }
                refreshNativeStatus()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAppAndLimitsDialog() {
        val apps = arrayOf("Navi (com.naviapp)", "PhonePe (com.phonepe.app)", "Google Pay (GPay)", "Paytm", "BHIM (NPCI)", "System UPI Chooser")
        val keys = arrayOf("navi", "phonepe", "gpay", "paytm", "bhim", "chooser")
        val curIdx = keys.indexOf(store.preferredApp()).coerceAtLeast(0)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(6))
        }
        val txEt = EditText(this).apply {
            hint = "Per-transaction limit (INR)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(store.perTxLimit().toPlainString())
        }
        val dayEt = EditText(this).apply {
            hint = "Daily limit (INR)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(store.dailyLimit().toPlainString())
        }
        box.addView(TextView(this).apply { text = "Per-Transaction Limit (INR):"; setPadding(0, dp(6), 0, 0) })
        box.addView(txEt)
        box.addView(TextView(this).apply { text = "Daily Limit (INR):"; setPadding(0, dp(8), 0, 0) })
        box.addView(dayEt)

        var selectedKey = keys[curIdx]
        AlertDialog.Builder(this)
            .setTitle("Preferred UPI App & Safety Limits")
            .setSingleChoiceItems(apps, curIdx) { _, which -> selectedKey = keys[which] }
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                store.setPreferredApp(selectedKey)
                runCatching { BigDecimal(txEt.text.toString().trim()) }.getOrNull()?.let { store.setPerTxLimit(it) }
                runCatching { BigDecimal(dayEt.text.toString().trim()) }.getOrNull()?.let { store.setDailyLimit(it) }
                refreshNativeStatus()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showReconcileDialog() {
        val p = store.pendingTransaction()
        val details = if (p == null) "Unreconciled payment lock is active." else
            "Ref: ${p.txnRef}\nRecipient: ${p.name} (${p.vpa})\nAmount: ₹${p.amount}\nReported Status: ${p.status}\n\nHave you verified the actual transaction status in your UPI app or bank statement?"
        AlertDialog.Builder(this)
            .setTitle("Native Transaction Reconciliation")
            .setMessage(details)
            .setPositiveButton("Confirmed Paid (Count Limit)") { _, _ ->
                store.reconcileAndClearLockNative("OWNER_CONFIRMED_PAID", true)
                refreshNativeStatus()
            }
            .setNeutralButton("Confirmed Failed / Not Debited") { _, _ ->
                store.reconcileAndClearLockNative("OWNER_CONFIRMED_NOT_DEBITED", false)
                refreshNativeStatus()
            }
            .setNegativeButton("Keep Locked", null)
            .show()
    }

    private fun showNativeFallbackForm() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(6))
        }
        val nEt = EditText(this).apply { hint = "Recipient name" }
        val vEt = EditText(this).apply { hint = "Verified UPI ID" }
        val aEt = EditText(this).apply {
            hint = "Amount (INR)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        val noteEt = EditText(this).apply { hint = "Note (optional)" }
        box.addView(nEt); box.addView(vEt); box.addView(aEt); box.addView(noteEt)
        AlertDialog.Builder(this)
            .setTitle("Native Secure Pay Review")
            .setView(box)
            .setPositiveButton("Review") { _, _ ->
                bridge.startNativeOnlyReview(nEt.text.toString(), vEt.text.toString(), aEt.text.toString(), noteEt.text.toString())
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun barBtn(label: String, hexBg: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor(hexBg))
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener { onClick() }
        }
    }

    private fun dp(v: Int): Int = Math.round(v * resources.displayMetrics.density)
}
