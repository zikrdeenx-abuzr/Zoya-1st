package com.neuropilot.assistant

import android.content.Context
import android.util.Base64
import com.neuropilot.core.MemoryCrypto
import com.neuropilot.core.PaymentPolicy
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SecurePayStore(context: Context) {
    data class Beneficiary(
        val name: String,
        val vpa: String,
        val verified: Boolean,
        val addedAtMs: Long
    )

    data class PendingTxn(
        val id: String,
        val name: String,
        val vpa: String,
        val amount: String,
        val note: String,
        val appKey: String,
        val status: String,
        val txnRef: String,
        val createdAtMs: Long
    )

    private val appCtx = context.applicationContext
    private val prefs = appCtx.getSharedPreferences("neuropilot_secure_pay_v1", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_ALIAS = "neuropilot.securepay.aes256.v1"
        private const val PREF_UNRECONCILED = "unreconciled_lock"
        private const val PREF_PENDING_TXN = "pending_txn_enc"
        private const val PREF_BENEFICIARIES = "beneficiaries_enc"
        private const val PREF_RECENT = "recent_transfers_enc"
        private const val PREF_HISTORY = "txn_history_enc"
        private const val PREF_APP = "preferred_upi_app"
        private const val PREF_PER_TX_LIMIT = "per_tx_limit"
        private const val PREF_DAILY_LIMIT = "daily_limit"
        private const val PREF_DAILY_DATE = "daily_spend_date"
        private const val PREF_DAILY_SPENT = "daily_spend_amount"
    }

    private fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            val key = VaultKey.get(KEY_ALIAS, true)
            val env = MemoryCrypto.encrypt(key, plain.toByteArray(StandardCharsets.UTF_8))
            Base64.encodeToString(env, Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
    }

    private fun decrypt(encoded: String?): String {
        if (encoded.isNullOrBlank()) return ""
        return try {
            val key = VaultKey.get(KEY_ALIAS, false)
            val raw = Base64.decode(encoded, Base64.NO_WRAP)
            String(MemoryCrypto.decrypt(key, raw), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    fun preferredApp(): String = PaymentPolicy.normalizeAppKey(prefs.getString(PREF_APP, "navi"))

    fun setPreferredApp(appKey: String) {
        prefs.edit().putString(PREF_APP, PaymentPolicy.normalizeAppKey(appKey)).commit()
    }

    fun perTxLimit(): BigDecimal {
        val raw = prefs.getString(PREF_PER_TX_LIMIT, null) ?: return PaymentPolicy.DEFAULT_PER_TX_LIMIT
        return runCatching { BigDecimal(raw) }.getOrDefault(PaymentPolicy.DEFAULT_PER_TX_LIMIT)
    }

    fun setPerTxLimit(limit: BigDecimal) {
        val clamped = limit.max(PaymentPolicy.MIN_AMOUNT).min(BigDecimal("100000.00"))
        prefs.edit().putString(PREF_PER_TX_LIMIT, clamped.toPlainString()).commit()
    }

    fun dailyLimit(): BigDecimal {
        val raw = prefs.getString(PREF_DAILY_LIMIT, null) ?: return PaymentPolicy.DEFAULT_DAILY_LIMIT
        return runCatching { BigDecimal(raw) }.getOrDefault(PaymentPolicy.DEFAULT_DAILY_LIMIT)
    }

    fun setDailyLimit(limit: BigDecimal) {
        val clamped = limit.max(PaymentPolicy.MIN_AMOUNT).min(BigDecimal("200000.00"))
        prefs.edit().putString(PREF_DAILY_LIMIT, clamped.toPlainString()).commit()
    }

    private fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun dailySpentToday(): BigDecimal {
        val savedDate = prefs.getString(PREF_DAILY_DATE, "") ?: ""
        if (savedDate != todayKey()) return BigDecimal.ZERO
        val raw = prefs.getString(PREF_DAILY_SPENT, "0.00") ?: "0.00"
        return runCatching { BigDecimal(raw) }.getOrDefault(BigDecimal.ZERO)
    }

    fun recordDailySpend(amount: BigDecimal) {
        val today = todayKey()
        val current = if (prefs.getString(PREF_DAILY_DATE, "") == today) dailySpentToday() else BigDecimal.ZERO
        val updated = current.add(amount)
        prefs.edit()
            .putString(PREF_DAILY_DATE, today)
            .putString(PREF_DAILY_SPENT, updated.toPlainString())
            .commit()
    }

    fun getBeneficiaries(): List<Beneficiary> {
        val raw = decrypt(prefs.getString(PREF_BENEFICIARIES, ""))
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<Beneficiary>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val n = o.optString("name", "").trim()
                val v = o.optString("vpa", "").trim()
                if (n.isNotEmpty() && v.isNotEmpty()) {
                    out.add(Beneficiary(n, v, o.optBoolean("verified", true), o.optLong("addedAtMs", 0L)))
                }
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistBeneficiaries(list: List<Beneficiary>): Boolean {
        val arr = JSONArray()
        for (b in list) {
            arr.put(
                JSONObject()
                    .put("name", b.name)
                    .put("vpa", b.vpa)
                    .put("verified", b.verified)
                    .put("addedAtMs", b.addedAtMs)
            )
        }
        val enc = encrypt(arr.toString())
        if (enc.isEmpty()) return false
        return prefs.edit().putString(PREF_BENEFICIARIES, enc).commit()
    }

    fun saveVerifiedBeneficiary(rawName: String, rawVpa: String): Boolean {
        val valid = PaymentPolicy.validate(rawName, rawVpa, "1.00", "", perTxLimit())
        val existing = getBeneficiaries().filterNot { it.vpa.equals(valid.vpa(), ignoreCase = true) }.toMutableList()
        existing.add(0, Beneficiary(valid.name(), valid.vpa(), true, System.currentTimeMillis()))
        return persistBeneficiaries(existing.take(60))
    }

    fun removeBeneficiary(vpa: String): Boolean {
        val updated = getBeneficiaries().filterNot { it.vpa.equals(vpa, ignoreCase = true) }
        return persistBeneficiaries(updated)
    }

    fun isVerifiedBeneficiary(vpa: String): Boolean {
        return getBeneficiaries().any { it.verified && it.vpa.equals(vpa.trim(), ignoreCase = true) }
    }

    fun findVerifiedByQuery(query: String): Beneficiary? {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return null
        val list = getBeneficiaries().filter { it.verified }
        list.firstOrNull { it.vpa.equals(q, ignoreCase = true) }?.let { return it }
        list.firstOrNull { it.name.equals(q, ignoreCase = true) }?.let { return it }
        return list.firstOrNull {
            it.name.lowercase(Locale.ROOT).contains(q) || q.contains(it.name.lowercase(Locale.ROOT))
        }
    }

    fun recentTransfers(): List<PaymentPolicy.RecentTransfer> {
        val raw = decrypt(prefs.getString(PREF_RECENT, ""))
        if (raw.isBlank()) return emptyList()
        val now = System.currentTimeMillis()
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<PaymentPolicy.RecentTransfer>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val ts = o.optLong("ts", 0L)
                if (now - ts <= PaymentPolicy.DUPLICATE_WINDOW_MS * 2L) {
                    out.add(PaymentPolicy.RecentTransfer(o.optString("vpa", ""), o.optString("amt", ""), ts))
                }
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun recordTransferAttempt(vpa: String, normalizedAmount: String, nowMs: Long) {
        val list = recentTransfers().toMutableList()
        list.add(0, PaymentPolicy.RecentTransfer(vpa, normalizedAmount, nowMs))
        val arr = JSONArray()
        for (item in list.take(20)) {
            arr.put(JSONObject().put("vpa", item.vpa()).put("amt", item.normalizedAmount()).put("ts", item.timestampMs()))
        }
        val enc = encrypt(arr.toString())
        if (enc.isNotEmpty()) prefs.edit().putString(PREF_RECENT, enc).commit()
    }

    fun isUnreconciled(): Boolean = prefs.getBoolean(PREF_UNRECONCILED, false)

    fun pendingTransaction(): PendingTxn? {
        val raw = decrypt(prefs.getString(PREF_PENDING_TXN, ""))
        if (raw.isBlank()) return null
        return try {
            val o = JSONObject(raw)
            PendingTxn(
                id = o.optString("id", ""),
                name = o.optString("name", ""),
                vpa = o.optString("vpa", ""),
                amount = o.optString("amount", ""),
                note = o.optString("note", ""),
                appKey = o.optString("appKey", "chooser"),
                status = o.optString("status", "UNKNOWN"),
                txnRef = o.optString("txnRef", ""),
                createdAtMs = o.optLong("createdAtMs", 0L)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun lockUnreconciled(txn: PendingTxn): Boolean {
        val j = JSONObject()
            .put("id", txn.id)
            .put("name", txn.name)
            .put("vpa", txn.vpa)
            .put("amount", txn.amount)
            .put("note", txn.note)
            .put("appKey", txn.appKey)
            .put("status", txn.status)
            .put("txnRef", txn.txnRef)
            .put("createdAtMs", txn.createdAtMs)
        val enc = encrypt(j.toString())
        if (enc.isEmpty()) return false
        return prefs.edit()
            .putBoolean(PREF_UNRECONCILED, true)
            .putString(PREF_PENDING_TXN, enc)
            .commit()
    }

    fun updatePendingOutcome(status: String, txnRef: String) {
        val cur = pendingTransaction() ?: return
        lockUnreconciled(cur.copy(status = status, txnRef = if (txnRef.isNotBlank()) txnRef else cur.txnRef))
    }

    fun reconcileAndClearLockNative(resolution: String, countTowardDailyLimit: Boolean): Boolean {
        val cur = pendingTransaction()
        if (cur != null) {
            if (countTowardDailyLimit) {
                runCatching { BigDecimal(cur.amount) }.getOrNull()?.let { recordDailySpend(it) }
            }
            appendHistory(cur.copy(status = resolution))
        }
        return prefs.edit()
            .putBoolean(PREF_UNRECONCILED, false)
            .remove(PREF_PENDING_TXN)
            .commit()
    }

    private fun appendHistory(txn: PendingTxn) {
        val raw = decrypt(prefs.getString(PREF_HISTORY, ""))
        val arr = if (raw.isBlank()) JSONArray() else runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        val updated = JSONArray()
        updated.put(
            JSONObject()
                .put("id", txn.id)
                .put("name", txn.name)
                .put("vpa", txn.vpa)
                .put("amount", txn.amount)
                .put("appKey", txn.appKey)
                .put("status", txn.status)
                .put("txnRef", txn.txnRef)
                .put("ts", System.currentTimeMillis())
        )
        for (i in 0 until minOf(25, arr.length())) {
            updated.put(arr.optJSONObject(i))
        }
        val enc = encrypt(updated.toString())
        if (enc.isNotEmpty()) prefs.edit().putString(PREF_HISTORY, enc).commit()
    }
}
