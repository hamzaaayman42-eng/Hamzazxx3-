package com.example.data.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.proximity.BleSyncState
import com.example.proximity.BleTransferReceipt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

private val Context.bleQueueDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ble_transfer_queue_store"
)

/**
 * Persistent offline queue backed by Jetpack DataStore Preferences.
 * Deduplicates strictly by [BleTransferReceipt.transferId] so queued transfers survive restarts
 * and can never be enqueued or deducted twice.
 */
class OfflineBleTransferQueue(private val context: Context) {
    private val mutex = Mutex()

    fun observeQueue(): Flow<List<BleTransferReceipt>> =
        context.bleQueueDataStore.data.map { prefs ->
            decodeList(prefs[QUEUE_KEY].orEmpty())
        }

    suspend fun getPending(): List<BleTransferReceipt> =
        observeQueue().first().filter { it.syncState == BleSyncState.QUEUED_OFFLINE }

    suspend fun enqueue(receipt: BleTransferReceipt) = mutex.withLock {
        context.bleQueueDataStore.edit { prefs ->
            val current = decodeList(prefs[QUEUE_KEY].orEmpty()).toMutableList()
            val idx = current.indexOfFirst { it.transferId == receipt.transferId }
            if (idx >= 0) {
                current[idx] = receipt
            } else {
                current.add(0, receipt)
            }
            prefs[QUEUE_KEY] = encodeList(current.take(MAX_STORED_ITEMS))
        }
    }

    suspend fun markSynced(transferId: String) = mutex.withLock {
        context.bleQueueDataStore.edit { prefs ->
            val current = decodeList(prefs[QUEUE_KEY].orEmpty()).map {
                if (it.transferId == transferId) {
                    it.copy(syncState = BleSyncState.SYNCED, errorMessage = "")
                } else {
                    it
                }
            }
            prefs[QUEUE_KEY] = encodeList(current)
        }
    }

    suspend fun markFailed(transferId: String, reason: String) = mutex.withLock {
        context.bleQueueDataStore.edit { prefs ->
            val current = decodeList(prefs[QUEUE_KEY].orEmpty()).map {
                if (it.transferId == transferId) {
                    it.copy(syncState = BleSyncState.FAILED, errorMessage = reason.take(160))
                } else {
                    it
                }
            }
            prefs[QUEUE_KEY] = encodeList(current)
        }
    }

    suspend fun remove(transferId: String) = mutex.withLock {
        context.bleQueueDataStore.edit { prefs ->
            val filtered = decodeList(prefs[QUEUE_KEY].orEmpty()).filterNot { it.transferId == transferId }
            prefs[QUEUE_KEY] = encodeList(filtered)
        }
    }

    companion object {
        private val QUEUE_KEY = stringPreferencesKey("queued_ble_transfers_json")
        private const val MAX_STORED_ITEMS = 50

        fun encodeList(items: List<BleTransferReceipt>): String {
            val arr = JSONArray()
            items.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun decodeList(raw: String): List<BleTransferReceipt> {
            if (raw.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                val out = mutableListOf<BleTransferReceipt>()
                val seen = mutableSetOf<String>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val parsed = BleTransferReceipt.fromJson(obj) ?: continue
                    if (seen.add(parsed.transferId)) {
                        out.add(parsed)
                    }
                }
                out
            }.getOrDefault(emptyList())
        }
    }
}
