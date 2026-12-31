package com.example

import com.example.data.storage.OfflineBleTransferQueue
import com.example.proximity.BleIdentityPayload
import com.example.proximity.BleSyncState
import com.example.proximity.BleTransferReceipt
import com.example.proximity.BleTransferSourceType
import com.example.proximity.RssiProximityTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BleProximityUnitTest {

    @Test
    fun rssiTracker_triggersWithinHalfMeterAndRejectsDistantDevices() {
        val tracker = RssiProximityTracker(
            windowSize = 3,
            halfMeterThresholdDbm = -60,
            staleAfterMs = 5_000L,
        )
        val t0 = 1_000_000L

        // Distant phone (-78 dBm) must never trigger ~0.5 m handoff
        assertFalse(tracker.isWithinHalfMeter("AA:BB:CC:11:22:33", -78, t0))
        assertFalse(tracker.isWithinHalfMeter("AA:BB:CC:11:22:33", -75, t0 + 200))

        // Phone within ~0.5 m (-54 dBm average) triggers reliably
        assertFalse(tracker.isWithinHalfMeter("DD:EE:FF:44:55:66", -55, t0, minSamples = 2))
        assertTrue(tracker.isWithinHalfMeter("DD:EE:FF:44:55:66", -53, t0 + 150, minSamples = 2))
        assertTrue(RssiProximityTracker.estimateDistanceCm(-53.0) in 20..80)

        // Single strong spike mixed with distant readings stays smoothed below threshold
        val noisy = RssiProximityTracker(windowSize = 3, halfMeterThresholdDbm = -60)
        noisy.recordSample("NOISY", -72, t0)
        noisy.recordSample("NOISY", -70, t0 + 100)
        assertFalse(noisy.isWithinHalfMeter("NOISY", -58, t0 + 200, minSamples = 3))
    }

    @Test
    fun identityPayload_roundTripsAndRejectsInvalidData() {
        val original = BleIdentityPayload(
            userId = "uid_bob_456",
            username = "bob_wasimi",
            displayName = "طارق سامي",
            avatarPreset = 3,
            active = true,
            cardId = "card_bob_01",
            cardName = "البطاقة البلاتينية",
            cardLastFour = "4821",
            requestedAmount = 750L,
        )
        val decoded = BleIdentityPayload.fromJsonBytes(original.toJsonBytes(), rssiDbm = -54)
        assertNotNull(decoded)
        assertEquals("uid_bob_456", decoded!!.userId)
        assertEquals("bob_wasimi", decoded.username)
        assertEquals("طارق سامي", decoded.displayName)
        assertEquals(true, decoded.prefersCard)
        assertEquals("4821", decoded.cardLastFour)
        assertEquals(750L, decoded.requestedAmount)
        assertEquals(-54, decoded.rssiDbm)

        // Zero requestedAmount remains valid and backward-compatible
        val noAmt = BleIdentityPayload.fromJsonBytes(original.copy(requestedAmount = 0L).toJsonBytes())
        assertNotNull(noAmt)
        assertEquals(0L, noAmt!!.requestedAmount)

        // Inactive user rejected
        val inactive = original.copy(active = false)
        assertNull(BleIdentityPayload.fromJsonBytes(inactive.toJsonBytes()))

        // Corrupt JSON rejected
        assertNull(BleIdentityPayload.fromJsonBytes("{bad json".toByteArray()))
    }

    @Test
    fun transferReceipt_roundTripsAndEnforcesValidation() {
        val receipt = BleTransferReceipt(
            transferId = BleTransferReceipt.generateTransferId(),
            senderId = "uid_alice",
            senderUsername = "alice_pay",
            senderName = "علياء",
            recipientId = "uid_bob",
            recipientUsername = "bob_pay",
            recipientName = "طارق",
            senderSourceType = BleTransferSourceType.CARD,
            recipientSourceType = BleTransferSourceType.WALLET,
            senderCardId = "card_alice_1",
            senderCardName = "بطاقة علياء",
            senderCardLastFour = "3333",
            amount = 250L,
            createdAtMs = 1_760_000_000_000L,
            syncState = BleSyncState.QUEUED_OFFLINE,
        )
        val decoded = BleTransferReceipt.fromJsonBytes(receipt.toJsonBytes())
        assertNotNull(decoded)
        assertEquals(receipt.transferId, decoded!!.transferId)
        assertEquals(receipt.referenceNumber, decoded.referenceNumber)
        assertEquals(BleTransferSourceType.CARD, decoded.senderSourceType)
        assertEquals(BleTransferSourceType.WALLET, decoded.recipientSourceType)
        assertEquals(BleSyncState.QUEUED_OFFLINE, decoded.syncState)
        assertEquals(250L, decoded.amount)

        // Self-transfer rejected
        val selfTx = receipt.copy(recipientId = receipt.senderId)
        assertFalse(selfTx.isValid)
        assertNull(BleTransferReceipt.fromJsonBytes(selfTx.toJsonBytes()))

        // Zero or negative amount rejected
        assertNull(BleTransferReceipt.fromJsonBytes(receipt.copy(amount = 0L).toJsonBytes()))
    }

    @Test
    fun offlineQueueCodec_deduplicatesByTransferId() {
        val r1 = BleTransferReceipt(
            transferId = "ble_dedup_test_0001",
            senderId = "u1",
            senderUsername = "alice_1",
            senderName = "علياء",
            recipientId = "u2",
            recipientUsername = "bob_2",
            recipientName = "طارق",
            senderSourceType = BleTransferSourceType.WALLET,
            recipientSourceType = BleTransferSourceType.WALLET,
            amount = 100L,
            createdAtMs = 1_760_000_000_000L,
            syncState = BleSyncState.QUEUED_OFFLINE,
        )
        val r2 = r1.copy(transferId = "ble_dedup_test_0002", amount = 200L)
        val encoded = OfflineBleTransferQueue.encodeList(listOf(r1, r1.copy(amount = 999L), r2))
        val decoded = OfflineBleTransferQueue.decodeList(encoded)
        assertEquals(2, decoded.size)
        assertEquals(100L, decoded[0].amount)
        assertEquals(200L, decoded[1].amount)
    }
}
