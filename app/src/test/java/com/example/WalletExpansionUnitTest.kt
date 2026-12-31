package com.example

import com.example.data.localization.formatNumberWestern
import com.example.data.localization.toWesternDigits
import com.example.data.math.MathOp
import com.example.data.math.MathQuestionGenerator
import com.example.data.model.IdDurationUnit
import com.example.data.model.computeExpiryDate
import com.example.data.model.isValidFourDigitIdFormat
import com.example.data.security.PasswordHasher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class WalletExpansionUnitTest {

    @Test
    fun pbkdf2HashingIsSaltedAndIsolated() {
        val h1 = PasswordHasher.hash("9482")
        val h2 = PasswordHasher.hash("9482")

        assertNotEquals("Salts must be unique per hash", h1.saltBase64, h2.saltBase64)
        assertNotEquals("Hashes must differ across salts", h1.hashBase64, h2.hashBase64)

        assertTrue(PasswordHasher.verify("9482", h1.saltBase64, h1.hashBase64))
        assertTrue(PasswordHasher.verify("9482", h2.saltBase64, h2.hashBase64))
        assertFalse(PasswordHasher.verify("1111", h1.saltBase64, h1.hashBase64))
        assertFalse("Card password cannot verify against another card hash", PasswordHasher.verify("9482", h1.saltBase64, h2.hashBase64))
    }

    @Test
    fun digitalIdExpiryMathSupportsMinutesHoursDays() {
        val base = 1_700_000_000_000L
        assertEquals(base + 30L * 60_000L, computeExpiryDate(base, 30L, IdDurationUnit.MINUTES).time)
        assertEquals(base + 12L * 3_600_000L, computeExpiryDate(base, 12L, IdDurationUnit.HOURS).time)
        assertEquals(base + 7L * 86_400_000L, computeExpiryDate(base, 7L, IdDurationUnit.DAYS).time)

        assertTrue(isValidFourDigitIdFormat("4821"))
        assertFalse(isValidFourDigitIdFormat("0821"))
        assertFalse(isValidFourDigitIdFormat("123"))
        assertFalse(isValidFourDigitIdFormat("12345"))
    }

    @Test
    fun mathGeneratorOnlyUsesAdditionAndSubtraction() {
        val rng = Random(42)
        repeat(100) { idx ->
            val q = MathQuestionGenerator.generateNext(streak = idx / 10, random = rng)
            assertTrue(q.op == MathOp.ADD || q.op == MathOp.SUBTRACT)
            assertFalse(q.expressionText.contains("×"))
            assertFalse(q.expressionText.contains("*"))
            assertTrue(q.correctAnswer >= 0)
            assertEquals(4, q.options.size)
            assertTrue(q.options.contains(q.correctAnswer))
            val expected = if (q.op == MathOp.ADD) q.left + q.right else q.left - q.right
            assertEquals(expected, q.correctAnswer)
        }
    }

    @Test
    fun westernDigitsAlwaysFormattedAs0To9() {
        assertEquals("0123456789", "٠١٢٣٤٥٦٧٨٩".toWesternDigits())
        assertEquals("0123456789", "۰۱۲۳۴۵۶۷۸۹".toWesternDigits())
        assertEquals("12,500", formatNumberWestern(12_500L))
        assertEquals("-350", formatNumberWestern(-350L))
    }

    @Test
    fun virtualEgpFormattingAndCardUsability() {
        assertEquals("2,500 جنيه افتراضي", com.example.data.model.formatVirtualEgp(2500L, isArabic = true))
        assertEquals("2,500 Virtual EGP", com.example.data.model.formatVirtualEgp(2500L, isArabic = false))

        val now = 1_750_000_000_000L
        val activeCard = com.example.data.model.VirtualCard(
            docId = "c1",
            cardName = "Gold Card",
            status = "ACTIVE",
            expiresAt = com.google.firebase.Timestamp(java.util.Date(now + 86_400_000L)),
        )
        assertEquals("Gold Card", activeCard.displayCardName(false))
        assertFalse(activeCard.isExpiredAt(now))

        val expiredCard = activeCard.copy(
            expiresAt = com.google.firebase.Timestamp(java.util.Date(now - 60_000L)),
        )
        assertTrue(expiredCard.isExpiredAt(now))
        assertEquals(
            com.example.data.model.ContactlessStatus.COMPLETED,
            com.example.data.model.ContactlessStatus.fromRaw("COMPLETED"),
        )
    }

    @Test
    fun v4BankPinAndLandTradingModels() {
        assertTrue(com.example.ui.components.isValidBankPin("1234"))
        assertTrue(com.example.ui.components.isValidBankPin("09876543"))
        assertFalse(com.example.ui.components.isValidBankPin("123"))
        assertFalse(com.example.ui.components.isValidBankPin("123456789"))
        assertFalse(com.example.ui.components.isValidBankPin("12a4"))

        assertTrue(com.example.data.model.LandStatus.OWNED.isSellable)
        assertTrue(com.example.data.model.LandStatus.AVAILABLE.isSellable)
        assertTrue(com.example.data.model.LandStatus.ACTIVE.isSellable)
        assertFalse(com.example.data.model.LandStatus.PENDING_TRANSFER.isSellable)
        assertFalse(com.example.data.model.LandStatus.DISPUTED.isSellable)

        assertEquals(
            com.example.data.model.LandTransferStatus.COMPLETED,
            com.example.data.model.LandTransferStatus.fromRaw("COMPLETED"),
        )
        assertEquals(5, com.example.data.model.CardThemePreset.entries.size)
        assertEquals(
            com.example.data.model.CardThemePreset.MATTE_OBSIDIAN,
            com.example.data.model.CardThemePreset.fromIndex(0),
        )
    }
}
