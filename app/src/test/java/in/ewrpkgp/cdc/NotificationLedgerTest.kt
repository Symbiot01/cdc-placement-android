package `in`.ewrpkgp.cdc

import `in`.ewrpkgp.cdc.data.erp.ErpParsers
import `in`.ewrpkgp.cdc.data.model.PlacementNotice
import `in`.ewrpkgp.cdc.data.security.AtomicNoticeLedger
import `in`.ewrpkgp.cdc.data.security.NoticeLedgerLogic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

class NotificationLedgerTest {

    private fun sampleNotice(
        id: String = "",
        company: String = "Google",
        category: String = "Shortlist",
        whenText: String = "14-11-2026 20:30",
        noticeBody: String = "Shortlisted candidates must report at 9:00 AM.",
    ): PlacementNotice = PlacementNotice(
        n = 1,
        id = id,
        type = "PLACEMENT",
        category = category,
        subject = category,
        company = company,
        notice = noticeBody,
        preview = noticeBody,
        by = "CDC",
        whenText = whenText,
        hasAttachment = false,
        attachmentYear = "2026-2027",
    )

    @Test
    fun parseNoticeRow_extractsViewNoticeIdAndYear_andNoticeDedupKeyFallsBackToFingerprint() {
        val rowWithViewNoticeDoubleQuotes = ErpParsers.parseNoticeRow(
            index = 1,
            cells = listOf(
                "9999",
                "PLACEMENT",
                "Interview",
                "Jane Street",
                """<a onclick='ViewNotice("2026-2027", "830")'>Round 1 schedule</a>""",
                "CDC",
                "14-11-2026 20:30",
                "",
            ),
        )
        assertEquals("830", rowWithViewNoticeDoubleQuotes.id)
        assertEquals("2026-2027", rowWithViewNoticeDoubleQuotes.attachmentYear)
        assertEquals("830", ErpParsers.noticeDedupKey(rowWithViewNoticeDoubleQuotes))
        assertEquals(listOf("830"), ErpParsers.noticeDedupKeys(rowWithViewNoticeDoubleQuotes))

        val rowWithViewNoticeSingleQuotes = ErpParsers.parseNoticeRow(
            index = 2,
            cells = listOf(
                "",
                "PLACEMENT",
                "Test",
                "Tower Research",
                """<a onclick="ViewNotice('2025-2026', '412')">Online assessment details</a>""",
                "CDC",
                "14-11-2026 20:30",
                "",
            ),
        )
        assertEquals("412", rowWithViewNoticeSingleQuotes.id)
        assertEquals("2025-2026", rowWithViewNoticeSingleQuotes.attachmentYear)

        // TPNotice in viewHtml still takes precedence over ViewNotice
        val rowWithTpNotice = ErpParsers.parseNoticeRow(
            index = 3,
            cells = listOf(
                "10",
                "PLACEMENT",
                "PPT",
                "Databricks",
                """<a onclick="ViewNotice('2025-2026', '412')">PPT details</a>""",
                "CDC",
                "14-11-2026 20:30",
                """<a onclick="TPNotice('2026-2027', '777')">Download</a>""",
            ),
        )
        assertEquals("777", rowWithTpNotice.id)
        assertEquals("2026-2027", rowWithTpNotice.attachmentYear)

        // Fallback to cell[0] when no JS call is present
        val rowFallbackCell0 = ErpParsers.parseNoticeRow(
            index = 4,
            cells = listOf("501", "PLACEMENT", "General", "CDC", "Plain notice", "CDC", "14-11-2026 20:30", ""),
        )
        assertEquals("501", rowFallbackCell0.id)

        // Blank ID falls back to deterministic SHA-256 fingerprint
        val blankIdA = sampleNotice(id = "   ", company = "Google", category = "Shortlist")
        val blankIdSameNormalized = sampleNotice(id = "", company = "  google ", category = " SHORTLIST ")
        val blankIdDifferent = sampleNotice(id = "", company = "Google", category = "Shortlist", noticeBody = "Different body")

        val keyA = ErpParsers.noticeDedupKey(blankIdA)
        val keySame = ErpParsers.noticeDedupKey(blankIdSameNormalized)
        val keyDiff = ErpParsers.noticeDedupKey(blankIdDifferent)

        assertTrue(keyA.startsWith("fp:"))
        assertEquals(27, keyA.length) // "fp:" + 24 hex chars
        assertEquals(keyA, keySame)
        assertEquals(keyA, ErpParsers.noticeContentFingerprint(blankIdA))
        assertNotEquals(keyA, keyDiff)
    }

    @Test
    fun ledgerPruning_capsAt1000Entries_evictsOldestAndNeverEvictsNewest() {
        val initial = LinkedHashMap<String, Long>()
        // Insert 1,250 entries in shuffled insertion order to prove pruning uses timestamp, not insertion order
        val ids = (1..1250).toList().shuffled(java.util.Random(42))
        for (i in ids) {
            initial["notice_$i"] = 1_000_000L + i * 1_000L
        }

        val pruned = NoticeLedgerLogic.pruneLedger(initial)
        assertEquals(NoticeLedgerLogic.MAX_LEDGER_ENTRIES, pruned.size)

        // Oldest 250 (notice_1..notice_250) must be evicted
        for (i in 1..250) {
            assertFalse("Expected notice_$i to be evicted", "notice_$i" in pruned)
        }
        // Newest 1,000 (notice_251..notice_1250) must ALL be retained
        for (i in 251..1250) {
            assertTrue("Expected notice_$i to be retained", "notice_$i" in pruned)
        }

        // Now claim 15 brand-new notices with higher timestamp -> notice_251..notice_265 evicted, new 15 retained
        val newKeys = (1251..1265).map { "notice_$it" }
        val claimResult = NoticeLedgerLogic.applyClaim(
            currentLedger = pruned,
            readNoticeIds = emptySet(),
            candidateKeys = newKeys,
            nowMs = 5_000_000L,
        )
        assertEquals(newKeys.toSet(), claimResult.newlyClaimed)
        assertEquals(NoticeLedgerLogic.MAX_LEDGER_ENTRIES, claimResult.updatedLedger.size)
        for (i in 251..265) {
            assertFalse("Expected oldest remaining notice_$i to be evicted", "notice_$i" in claimResult.updatedLedger)
        }
        for (i in 266..1265) {
            assertTrue("Expected newer notice_$i to be retained", "notice_$i" in claimResult.updatedLedger)
        }
    }

    @Test
    fun legacyMigration_assignsBaselineTimestamp_andNeverDowngradesExistingTimestamps() {
        val migrated = NoticeLedgerLogic.decodeLedger(
            rawJson = null,
            legacyIds = setOf("legacy_1", "legacy_2", "  "),
        )
        assertEquals(setOf("legacy_1", "legacy_2"), migrated.keys)
        assertEquals(NoticeLedgerLogic.LEGACY_MIGRATION_TIMESTAMP_MS, migrated["legacy_1"])
        assertEquals(NoticeLedgerLogic.LEGACY_MIGRATION_TIMESTAMP_MS, migrated["legacy_2"])

        // Re-claiming legacy_1 does NOT notify, and upgrades its timestamp from 1L to nowMs
        val upgraded = NoticeLedgerLogic.applyClaim(
            currentLedger = migrated,
            readNoticeIds = emptySet(),
            candidateKeys = listOf("legacy_1", "fresh_1"),
            nowMs = 10_000L,
        )
        assertEquals(setOf("fresh_1"), upgraded.newlyClaimed)
        assertEquals(10_000L, upgraded.updatedLedger["legacy_1"])
        assertEquals(10_000L, upgraded.updatedLedger["fresh_1"])

        // Re-claiming with an older clock value NEVER downgrades existing timestamp
        val clockSkewed = NoticeLedgerLogic.applyClaim(
            currentLedger = upgraded.updatedLedger,
            readNoticeIds = emptySet(),
            candidateKeys = listOf("fresh_1"),
            nowMs = 5_000L,
        )
        assertTrue(clockSkewed.newlyClaimed.isEmpty())
        assertEquals(10_000L, clockSkewed.updatedLedger["fresh_1"])
        assertFalse(clockSkewed.mutated)

        // Round-trip JSON encode/decode preserves timestamps
        val encoded = NoticeLedgerLogic.encodeLedger(upgraded.updatedLedger)
        val roundTripped = NoticeLedgerLogic.decodeLedger(rawJson = encoded)
        assertEquals(upgraded.updatedLedger, roundTripped)
    }

    @Test
    fun claimUnnotifiedNoticeKeys_skipsNotifiedAndReadNotices_andIsAtomicUnderConcurrency() = runBlocking {
        val readIds = setOf("read_1", "read_2")
        val ledger = AtomicNoticeLedger(
            readNoticeIdsProvider = { readIds },
            initialLedger = mapOf("already_notified" to 500L),
            initialSeeded = true,
        )

        val candidateBatch = listOf(
            "already_notified",
            "read_1",
            "read_2",
            "brand_new_1",
            "brand_new_2",
            "brand_new_3",
            "brand_new_4",
            "brand_new_5",
            "   ",
        )

        val claimsPerCoroutine = Collections.synchronizedList(mutableListOf<Set<String>>())
        val jobs = (1..32).map { idx ->
            async(Dispatchers.Default) {
                val claimed = ledger.claimUnnotifiedNoticeKeys(
                    keys = candidateBatch,
                    nowMs = 100_000L + idx,
                    markSeeded = true,
                )
                claimsPerCoroutine.add(claimed)
            }
        }
        jobs.awaitAll()

        val allClaimedList = claimsPerCoroutine.flatten()
        val expectedNew = setOf("brand_new_1", "brand_new_2", "brand_new_3", "brand_new_4", "brand_new_5")

        // Every brand-new key is claimed strictly once across all 32 concurrent coroutines
        assertEquals(expectedNew.size, allClaimedList.size)
        assertEquals(expectedNew, allClaimedList.toSet())

        // Already-notified and already-read notices were never claimed
        assertFalse("already_notified" in allClaimedList)
        assertFalse("read_1" in allClaimedList)
        assertFalse("read_2" in allClaimedList)

        // All valid keys (including read ones) are now persisted in the ledger
        assertTrue(ledger.keys().containsAll(expectedNew + readIds + "already_notified"))
    }

    @Test
    fun sanitizeSwitchedFromMap_enforcesValidKeyLengthsAndCvNumbers() {
        val longKey = "a".repeat(101)
        val maxLenKey = "b".repeat(100)
        val sanitized = NoticeLedgerLogic.sanitizeSwitchedFromMap(
            mapOf(
                "197_2" to 1,
                " 198_3 " to 2,
                maxLenKey to 3,
                "invalid_low" to 0,
                "invalid_high" to 4,
                "invalid_neg" to -1,
                "   " to 1,
                longKey to 2,
            ),
        )
        assertEquals(
            mapOf("197_2" to 1, "198_3" to 2, maxLenKey to 3),
            sanitized,
        )
    }
}
