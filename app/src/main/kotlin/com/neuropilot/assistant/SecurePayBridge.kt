package com.neuropilot.assistant

import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.neuropilot.core.PaymentPolicy
import org.json.JSONObject
import java.util.UUID

class SecurePayBridge(
    private val activity: ComponentActivity,
    private val store: SecurePayStore,
    private val onNativeStateChanged: () -> Unit
) {
    companion object {
        const val TRUSTED_ORIGIN = "https://appassets.androidplatform.net"
    }

    private var busy = false
    private var reply: JavaScriptReplyProxy? = null

    private val launcher = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        busy = false
        val responseStr = res.data?.getStringExtra("response")
            ?: res.data?.getStringExtra("Status")
            ?: ""
        val classified = PaymentPolicy.classifyUpiResult(res.resultCode, responseStr)
        store.updatePendingOutcome(classified.status().name, classified.txnRef())
        AbuzarBus.log("sys", "Secure Pay outcome [${classified.status().name}]: ${classified.message()}")
        reply?.postMessage("unknown")
        reply = null
        onNativeStateChanged()
    }

    fun attach(webView: WebView): Boolean {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return false
        WebViewCompat.addWebMessageListener(webView, "NeuroPay", setOf(TRUSTED_ORIGIN)) { _, message, sourceOrigin, isMainFrame, proxy ->
            if (!isMainFrame || sourceOrigin.toString().trimEnd('/') != TRUSTED_ORIGIN) return@addWebMessageListener
            activity.runOnUiThread {
                handlePreparedPayload(message.data ?: "", proxy)
            }
        }
        return true
    }

    private fun isDeviceUnlockedForeground(): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return km == null || !km.isKeyguardLocked
    }

    private fun handlePreparedPayload(raw: String, proxy: JavaScriptReplyProxy) {
        if (busy || !isDeviceUnlockedForeground()) {
            proxy.postMessage("rejected")
            return
        }
        val req = runCatching { parsePrepareRequest(raw) }.getOrNull()
        if (req == null) {
            proxy.postMessage("rejected")
            return
        }
        val safety = PaymentPolicy.evaluateSafety(
            req,
            store.isVerifiedBeneficiary(req.vpa()),
            store.isUnreconciled(),
            store.dailySpentToday(),
            store.dailyLimit(),
            store.perTxLimit(),
            store.recentTransfers(),
            System.currentTimeMillis()
        )
        if (!safety.allowed()) {
            AlertDialog.Builder(activity)
                .setTitle("Payment blocked by safety policy")
                .setMessage(safety.reason())
                .setPositiveButton("OK", null)
                .show()
            proxy.postMessage("rejected")
            onNativeStateChanged()
            return
        }

        busy = true
        val appKey = store.preferredApp()
        val appDisplay = if (appKey == "chooser") "System UPI Chooser" else appKey.uppercase()

        AlertDialog.Builder(activity)
            .setTitle("Confirm UPI handoff")
            .setMessage(
                "Recipient: ${req.name()}\n" +
                    "Verified UPI ID: ${req.vpa()}\n" +
                    "Amount: ₹${req.normalizedAmount()}\n" +
                    "UPI App: $appDisplay\n" +
                    (if (req.note().isNotEmpty()) "Note: ${req.note()}\n" else "") +
                    "\nBiometric confirmation is required. Verify details again inside your UPI app before authorizing with your PIN."
            )
            .setNegativeButton("Cancel") { _, _ ->
                busy = false
                proxy.postMessage("cancelled")
            }
            .setPositiveButton("Biometric Confirm") { _, _ ->
                authenticateAndLaunch(req, appKey, proxy)
            }
            .setOnCancelListener {
                busy = false
                proxy.postMessage("cancelled")
            }
            .show()
    }

    fun startNativeOnlyReview(name: String, vpa: String, amount: String, note: String) {
        if (busy || !isDeviceUnlockedForeground()) return
        val req = runCatching {
            PaymentPolicy.validate(name, vpa, amount, note, store.perTxLimit())
        }.getOrElse { err ->
            AlertDialog.Builder(activity)
                .setTitle("Invalid payment details")
                .setMessage(err.message ?: "Validation failed.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val safety = PaymentPolicy.evaluateSafety(
            req,
            store.isVerifiedBeneficiary(req.vpa()),
            store.isUnreconciled(),
            store.dailySpentToday(),
            store.dailyLimit(),
            store.perTxLimit(),
            store.recentTransfers(),
            System.currentTimeMillis()
        )
        if (!safety.allowed()) {
            AlertDialog.Builder(activity)
                .setTitle("Payment blocked")
                .setMessage(safety.reason())
                .setPositiveButton("OK", null)
                .show()
            return
        }
        busy = true
        val appKey = store.preferredApp()
        AlertDialog.Builder(activity)
            .setTitle("Native UPI Confirmation")
            .setMessage("Recipient: ${req.name()}\nUPI ID: ${req.vpa()}\nAmount: ₹${req.normalizedAmount()}\nApp: ${appKey.uppercase()}")
            .setNegativeButton("Cancel") { _, _ -> busy = false }
            .setPositiveButton("Biometric Confirm") { _, _ -> authenticateAndLaunch(req, appKey, null) }
            .setOnCancelListener { busy = false }
            .show()
    }

    @Suppress("DEPRECATION")
    private fun authenticateAndLaunch(req: PaymentPolicy.Request, appKey: String, proxy: JavaScriptReplyProxy?) {
        val bm = activity.getSystemService(BiometricManager::class.java)
        val canAuth = if (Build.VERSION.SDK_INT >= 30) {
            bm?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else {
            bm?.canAuthenticate()
        }
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            busy = false
            AlertDialog.Builder(activity)
                .setTitle("Device security required")
                .setMessage("Please enable screen lock or biometric authentication in Android Settings before launching UPI handoff.")
                .setPositiveButton("OK", null)
                .show()
            proxy?.postMessage("rejected")
            return
        }

        val builder = BiometricPrompt.Builder(activity)
            .setTitle("Authorize UPI Handoff")
            .setSubtitle("₹${req.normalizedAmount()} to ${req.name()} (${req.vpa()})")
            .setDescription("Confirms launching your UPI app. Final authorization happens inside your UPI app.")
        if (Build.VERSION.SDK_INT >= 30) {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else {
            builder.setDeviceCredentialAllowed(true)
        }

        val cancelSignal = CancellationSignal()
        builder.build().authenticate(
            cancelSignal,
            activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    launchOfficialUpiIntent(req, appKey, proxy)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    busy = false
                    proxy?.postMessage("cancelled")
                }

                override fun onAuthenticationFailed() {}
            }
        )
    }

    private fun launchOfficialUpiIntent(req: PaymentPolicy.Request, appKey: String, proxy: JavaScriptReplyProxy?) {
        val txnId = "NP" + UUID.randomUUID().toString().replace("-", "").take(14).uppercase()
        val uriBuilder = Uri.Builder()
            .scheme("upi")
            .authority("pay")
            .appendQueryParameter("pa", req.vpa())
            .appendQueryParameter("pn", req.name())
            .appendQueryParameter("am", req.normalizedAmount())
            .appendQueryParameter("cu", "INR")
            .appendQueryParameter("tr", txnId)
        if (req.note().isNotEmpty()) {
            uriBuilder.appendQueryParameter("tn", req.note())
        }
        val upiUri = uriBuilder.build()

        val targetPkg = PaymentPolicy.packageForApp(appKey)
        val launchIntent = buildCompatibleUpiIntent(upiUri, targetPkg)
        if (launchIntent == null) {
            busy = false
            AlertDialog.Builder(activity)
                .setTitle("No compatible UPI app found")
                .setMessage("No installed UPI app officially supports this UPI intent. Install Navi, PhonePe, Google Pay, Paytm or BHIM.")
                .setPositiveButton("OK", null)
                .show()
            proxy?.postMessage("rejected")
            return
        }

        val now = System.currentTimeMillis()
        val pending = SecurePayStore.PendingTxn(
            id = txnId,
            name = req.name(),
            vpa = req.vpa(),
            amount = req.normalizedAmount(),
            note = req.note(),
            appKey = appKey,
            status = "LAUNCHED_UNVERIFIED",
            txnRef = txnId,
            createdAtMs = now
        )
        if (!store.lockUnreconciled(pending)) {
            busy = false
            proxy?.postMessage("rejected")
            return
        }
        store.recordTransferAttempt(req.vpa(), req.normalizedAmount(), now)

        try {
            reply = proxy
            launcher.launch(launchIntent)
            proxy?.postMessage("launched")
            onNativeStateChanged()
        } catch (_: ActivityNotFoundException) {
            busy = false
            reply = null
            store.reconcileAndClearLockNative("APP_NOT_FOUND_NOT_LAUNCHED", false)
            proxy?.postMessage("rejected")
            onNativeStateChanged()
        } catch (_: Exception) {
            busy = false
            reply = null
            proxy?.postMessage("unknown")
            onNativeStateChanged()
        }
    }

    @Suppress("DEPRECATION")
    private fun buildCompatibleUpiIntent(uri: Uri, preferredPkg: String): Intent? {
        val pm: PackageManager = activity.packageManager
        if (preferredPkg.isNotEmpty()) {
            val direct = Intent(Intent.ACTION_VIEW, uri).setPackage(preferredPkg)
            val resolved = pm.resolveActivity(direct, PackageManager.MATCH_DEFAULT_ONLY)
            if (resolved != null) return direct
        }
        val generic = Intent(Intent.ACTION_VIEW, uri)
        val handlers = pm.queryIntentActivities(generic, PackageManager.MATCH_DEFAULT_ONLY)
        if (handlers.isEmpty()) return null
        return Intent.createChooser(generic, "Select UPI app")
    }

    private fun parsePrepareRequest(raw: String): PaymentPolicy.Request {
        require(raw.length <= 2048)
        val j = JSONObject(raw)
        require(j.getString("type") == "prepare")
        return PaymentPolicy.validate(
            j.getString("name"),
            j.getString("vpa"),
            j.getString("amount"),
            j.optString("note", ""),
            store.perTxLimit()
        )
    }
}
