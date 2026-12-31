package com.example.proximity

import android.app.Activity
import android.content.Context
import android.nfc.NfcAdapter
import android.nfc.cardemulation.HostApduService
import android.nfc.tech.IsoDep
import android.os.Bundle
import android.util.Log
import java.nio.charset.StandardCharsets

/**
 * Shared in-process holder for the receiver's active contactless session token
 * served by [ContactlessHceService] when another Android device taps via NFC.
 */
object ContactlessNfcState {
    @Volatile
    var activeSessionToken: String? = null

    val SELECT_APDU_HEADER = byteArrayOf(
        0x00.toByte(), 0xA4.toByte(), 0x04.toByte(), 0x00.toByte(),
    )
    val AID_BYTES = byteArrayOf(
        0xF0.toByte(), 0x45.toByte(), 0x4C.toByte(), 0x41.toByte(),
        0x42.toByte(), 0x54.toByte(), 0x52.toByte(), 0x41.toByte(),
        0x4E.toByte(), 0x53.toByte(),
    ) // "F0" + "ELABTRANS"
    val STATUS_OK = byteArrayOf(0x90.toByte(), 0x00.toByte())
    val STATUS_NOT_FOUND = byteArrayOf(0x6A.toByte(), 0x82.toByte())
    val STATUS_NO_SESSION = byteArrayOf(0x69.toByte(), 0x85.toByte())

    fun buildSelectAidApdu(): ByteArray {
        val result = ByteArray(5 + AID_BYTES.size)
        result[0] = 0x00
        result[1] = 0xA4.toByte()
        result[2] = 0x04
        result[3] = 0x00
        result[4] = AID_BYTES.size.toByte()
        System.arraycopy(AID_BYTES, 0, result, 5, AID_BYTES.size)
        return result
    }
}

/**
 * Host-based Card Emulation (HCE) service allowing a receiver phone to transmit
 * its ephemeral contactless session token to a tapping sender phone over NFC.
 */
class ContactlessHceService : HostApduService() {
    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray {
        if (commandApdu == null || commandApdu.size < 5) {
            return ContactlessNfcState.STATUS_NOT_FOUND
        }
        val matchesHeader =
            commandApdu[0] == ContactlessNfcState.SELECT_APDU_HEADER[0] &&
                commandApdu[1] == ContactlessNfcState.SELECT_APDU_HEADER[1] &&
                commandApdu[2] == ContactlessNfcState.SELECT_APDU_HEADER[2] &&
                commandApdu[3] == ContactlessNfcState.SELECT_APDU_HEADER[3]

        if (!matchesHeader) return ContactlessNfcState.STATUS_NOT_FOUND

        val aidLen = commandApdu[4].toInt() and 0xFF
        if (commandApdu.size < 5 + aidLen) return ContactlessNfcState.STATUS_NOT_FOUND

        val incomingAid = commandApdu.copyOfRange(5, 5 + aidLen)
        if (!incomingAid.contentEquals(ContactlessNfcState.AID_BYTES)) {
            return ContactlessNfcState.STATUS_NOT_FOUND
        }

        val token = ContactlessNfcState.activeSessionToken?.trim()?.uppercase()
        if (token.isNullOrEmpty()) {
            return ContactlessNfcState.STATUS_NO_SESSION
        }

        val payload = token.toByteArray(StandardCharsets.US_ASCII)
        return payload + ContactlessNfcState.STATUS_OK
    }

    override fun onDeactivated(reason: Int) {
        Log.d(TAG, "HCE deactivated reason=$reason")
    }

    companion object {
        private const val TAG = "ContactlessHce"
    }
}

data class NfcCapabilityReport(
    val hasNfcHardware: Boolean,
    val isNfcEnabled: Boolean,
)

class NfcContactlessHelper(context: Context) {
    private val appContext = context.applicationContext
    private val nfcAdapter: NfcAdapter? = NfcAdapter.getDefaultAdapter(appContext)

    fun checkCapability(): NfcCapabilityReport {
        val adapter = nfcAdapter
        return NfcCapabilityReport(
            hasNfcHardware = adapter != null,
            isNfcEnabled = adapter?.isEnabled == true,
        )
    }

    fun startReaderMode(
        activity: Activity,
        onTokenDetected: (String) -> Unit,
    ): Boolean {
        val adapter = nfcAdapter ?: return false
        if (!adapter.isEnabled) return false

        return try {
            val flags = NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or
                NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS

            adapter.enableReaderMode(activity, { tag ->
                val isoDep = IsoDep.get(tag) ?: return@enableReaderMode
                try {
                    isoDep.timeout = 2500
                    isoDep.connect()
                    val response = isoDep.transceive(ContactlessNfcState.buildSelectAidApdu())
                    if (response.size >= 2) {
                        val sw1 = response[response.size - 2]
                        val sw2 = response[response.size - 1]
                        if (sw1 == 0x90.toByte() && sw2 == 0x00.toByte()) {
                            val token = String(
                                response.copyOfRange(0, response.size - 2),
                                StandardCharsets.US_ASCII,
                            ).trim().uppercase()
                            if (token.matches(Regex("^[A-Z0-9]{6,12}$"))) {
                                activity.runOnUiThread { onTokenDetected(token) }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "NFC IsoDep read error", e)
                } finally {
                    try {
                        isoDep.close()
                    } catch (_: Exception) {
                    }
                }
            }, flags, null)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to enable NFC reader mode", e)
            false
        }
    }

    fun stopReaderMode(activity: Activity) {
        try {
            nfcAdapter?.disableReaderMode(activity)
        } catch (_: Exception) {
        }
    }

    fun publishReceiverToken(token: String?) {
        ContactlessNfcState.activeSessionToken = token?.trim()?.uppercase()
    }

    companion object {
        private const val TAG = "NfcContactless"
    }
}
