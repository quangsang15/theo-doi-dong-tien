package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    private val key1 = "a".repeat(64)
    private val key2 = "b".repeat(64)
    private val key3 = "c".repeat(64)
    private val key4 = "d".repeat(64)

    private val unicodeNote = "Ăn trưa \"SYN\" \\ ghi chú"

    private fun validDocument(exportedAt: Long = 1_700_000_000_000L) = BackupDocument(
        exportedAtEpochMs = exportedAt,
        data = BackupData(
            accounts = listOf(
                BackupAccount(TransactionSource.VCB, 1_500_000L),
                BackupAccount(TransactionSource.BIDV, 0L),
                BackupAccount(TransactionSource.ZALOPAY, 250_000L),
            ),
            drafts = listOf(
                BackupDraft(1L, TransactionSource.VCB, 120_000L, Direction.OUT, 1_000L, 1_000_000L, key1, null, DraftStatus.DRAFT),
                BackupDraft(2L, TransactionSource.VCB, 50_000L, Direction.IN, 2_000L, null, key2, unicodeNote, DraftStatus.CONFIRMED),
                BackupDraft(3L, TransactionSource.BIDV, 30_000L, Direction.OUT, 3_000L, -5_000L, key3, "syn note", DraftStatus.SKIPPED),
                BackupDraft(4L, TransactionSource.ZALOPAY, 20_000L, Direction.OUT, 3_000L, null, key4, null, DraftStatus.CONFIRMED),
            ),
            ledgerEntries = listOf(
                BackupLedgerEntry(10L, TransactionSource.VCB, 50_000L, Direction.IN, 2_000L, unicodeNote, BasicCategory.FOOD, 2L),
                BackupLedgerEntry(11L, TransactionSource.VCB, 25_000L, Direction.OUT, 4_000L, null, null, null),
                BackupLedgerEntry(12L, TransactionSource.ZALOPAY, 20_000L, Direction.OUT, 3_000L, "syn note", BasicCategory.TRANSPORT, 4L),
            ),
        ),
    )

    private fun validJson(): String =
        String(BackupCodec.encode(validDocument()), Charsets.UTF_8)

    private fun decode(bytes: ByteArray): BackupDecodeResult = BackupCodec.decode(bytes)

    private fun decodeJson(json: String): BackupDecodeResult =
        decode(json.toByteArray(Charsets.UTF_8))

    private fun success(json: String): ValidatedBackup = when (val result = decodeJson(json)) {
        is BackupDecodeResult.Success -> result.validated
        is BackupDecodeResult.Failure -> throw AssertionError("expected success but got ${result.error}")
    }

    private fun failure(json: String): BackupError = when (val result = decodeJson(json)) {
        is BackupDecodeResult.Failure -> result.error
        is BackupDecodeResult.Success -> throw AssertionError("expected failure but got success")
    }

    private fun ledgerOnlyDoc(
        ledger: String,
        drafts: String = "[]",
    ): String = rawDoc(drafts = drafts, ledger = ledger)

    private fun rawDoc(
        accounts: String = """[{"sourceKey":"VCB","openingBalanceVnd":0},{"sourceKey":"BIDV","openingBalanceVnd":0},{"sourceKey":"ZALOPAY","openingBalanceVnd":0}]""",
        drafts: String = "[]",
        ledger: String = "[]",
        exportedAt: String = "0",
        format: String = "\"so-thu-chi-backup\"",
        version: String = "1",
    ): String = """{"format":$format,"version":$version,"exportedAtEpochMs":$exportedAt,"accounts":$accounts,"drafts":$drafts,"ledgerEntries":$ledger}"""

    private fun draftJson(
        id: String = "1",
        source: String = "\"VCB\"",
        amount: String = "1000",
        direction: String = "\"OUT\"",
        occurred: String = "1000",
        balance: String = "null",
        dedupe: String = "\"$key1\"",
        note: String = "null",
        status: String = "\"DRAFT\"",
        extra: String = "",
    ): String =
        "{\"id\":$id,\"source\":$source,\"amountVnd\":$amount,\"direction\":$direction," +
            "\"occurredAtEpochMs\":$occurred,\"balanceVnd\":$balance,\"dedupeKey\":$dedupe," +
            "\"note\":$note,\"status\":$status$extra}"

    private fun ledgerJson(
        id: String = "10",
        account: String = "\"VCB\"",
        amount: String = "1000",
        direction: String = "\"OUT\"",
        occurred: String = "1000",
        note: String = "null",
        category: String = "null",
        draftId: String = "null",
        extra: String = "",
    ): String =
        "{\"id\":$id,\"account\":$account,\"amountVnd\":$amount,\"direction\":$direction," +
            "\"occurredAtEpochMs\":$occurred,\"note\":$note,\"category\":$category,\"draftId\":$draftId$extra}"

    @Test
    fun encodeIsDeterministicWithFixedKeyOrder() {
        val first = BackupCodec.encode(validDocument())
        val second = BackupCodec.encode(validDocument())
        assertEquals(first.toList(), second.toList())
        val json = String(first, Charsets.UTF_8)
        assertTrue(
            json.startsWith(
                """{"format":"so-thu-chi-backup","version":2,"exportedAtEpochMs":1700000000000,"accounts":[""" +
                    """{"sourceKey":"VCB","openingBalanceVnd":1500000},{"sourceKey":"BIDV","openingBalanceVnd":0},""" +
                    """{"sourceKey":"ZALOPAY","openingBalanceVnd":250000}],"persons":[],"drafts":[{"id":1,"source":"VCB",""" +
                    """"amountVnd":120000,"direction":"OUT","occurredAtEpochMs":1000,"balanceVnd":1000000,""" +
                    """"dedupeKey":"$key1","note":null,"status":"DRAFT"}""",
            ),
        )
        assertTrue(
            json.endsWith(
                """"ledgerEntries":[{"id":10,"account":"VCB","amountVnd":50000,"direction":"IN",""" +
                    """"occurredAtEpochMs":2000,"note":"Ăn trưa \"SYN\" \\ ghi chú","category":"FOOD","draftId":2,""" +
                    """"kind":"INCOME","personId":null,"transferId":null},""" +
                    """{"id":11,"account":"VCB","amountVnd":25000,"direction":"OUT","occurredAtEpochMs":4000,""" +
                    """"note":null,"category":null,"draftId":null,"kind":"EXPENSE","personId":null,"transferId":null},""" +
                    """{"id":12,"account":"ZALOPAY","amountVnd":20000,"direction":"OUT","occurredAtEpochMs":3000,""" +
                    """"note":"syn note","category":"TRANSPORT","draftId":4,"kind":"EXPENSE","personId":null,""" +
                    """"transferId":null}]}""",
            ),
        )
    }

    @Test
    fun roundTripPreservesAllDataAndIgnoresExportedAtForEquality() {
        val encoded = validJson()
        val validated = success(encoded)
        assertEquals(validDocument().data, validated.data)
        assertEquals(1_700_000_000_000L, validated.document.exportedAtEpochMs)
        assertEquals(encoded, String(BackupCodec.encode(validated.document), Charsets.UTF_8))

        val reencodedOtherTime = String(
            BackupCodec.encode(validated.document.copy(exportedAtEpochMs = 42L)),
            Charsets.UTF_8,
        )
        val decodedAgain = success(reencodedOtherTime)
        assertEquals(validated.data, decodedAgain.data)
        assertEquals(42L, decodedAgain.document.exportedAtEpochMs)
        assertNotEquals(encoded, reencodedOtherTime)
    }

    @Test
    fun previewCountsReflectAllStatusesAndLedgerRows() {
        val counts = success(validJson()).counts
        assertEquals(3, counts.accounts)
        assertEquals(4, counts.draftsTotal)
        assertEquals(1, counts.draftsDraft)
        assertEquals(2, counts.draftsConfirmed)
        assertEquals(1, counts.draftsSkipped)
        assertEquals(3, counts.ledgerEntries)
    }

    @Test
    fun acceptsMinimalValidDocumentAndUncategorizedLegacyEntry() {
        val json = rawDoc(
            drafts = "[${draftJson(status = "\"CONFIRMED\"").replace("\"$key1\"", "\"$key2\"")}]",
            ledger = "[${ledgerJson(draftId = "1")}]",
        )
        val validated = success(json)
        assertEquals(1, validated.counts.draftsConfirmed)
        assertEquals(1, validated.counts.ledgerEntries)
        assertEquals(null, validated.data.ledgerEntries.single().category)
        assertEquals(0, validated.counts.draftsDraft)
        assertEquals(0, validated.counts.draftsSkipped)
    }

    @Test
    fun acceptsAllSixCategoriesAndNullCategory() {
        for (category in BasicCategory.entries) {
            val json = ledgerOnlyDoc(ledger = "[${ledgerJson(category = "\"${category.storageKey}\"")}]")
            assertEquals(category, success(json).data.ledgerEntries.single().category)
        }
        val nullCategory = ledgerOnlyDoc(ledger = "[${ledgerJson(category = "null")}]")
        assertEquals(null, success(nullCategory).data.ledgerEntries.single().category)
    }

    @Test
    fun rejectsTooLargeInvalidUtf8AndMalformedJson() {
        assertEquals(
            BackupError.TOO_LARGE,
            decode(ByteArray(BackupCodec.MAX_BACKUP_BYTES + 1)).let { (it as BackupDecodeResult.Failure).error },
        )
        assertEquals(
            BackupError.INVALID_UTF8,
            decode(byteArrayOf(0x7B, 0xC3.toByte(), 0x28, 0x7D)).let { (it as BackupDecodeResult.Failure).error },
        )
        val malformed = listOf(
            "", "   ", "{", "{\"a\":}", "{\"a\":1,}", "{a:1}", "[1,]", "{\"a\":1}{\"b\":2}",
            "{\"a\":01}", "{\"a\":+1}", "{\"a\":1.5}", "{\"a\":1e3}", "{\"a\":-}", "{\"a\":9223372036854775808}",
            "{\"a\":\"\\q\"}", "{\"a\":\"\\u12G4\"}", "{\"a\":\"\\uD800\"}", "{\"a\":\"\\uD800\u0041\"}",
            "{\"a\":\"\\uDC00\"}", "{\"a\":\"line\nbreak\"}", "{\"a\":\"unterminated}",
            "{\"a\":1,\"a\":2}",
        )
        for (json in malformed) {
            assertEquals("json=$json", BackupError.INVALID_JSON, failure(json))
        }
    }

    @Test
    fun rejectsExcessiveDepthAndRecordCount() {
        val deep = "[".repeat(BackupCodec.MAX_DEPTH + 5) + "]".repeat(BackupCodec.MAX_DEPTH + 5)
        assertEquals(BackupError.INVALID_JSON, failure(deep))

        val tooManyDrafts = buildString {
            append("""{"format":"so-thu-chi-backup","version":1,"exportedAtEpochMs":0,"accounts":[],"drafts":[""")
            repeat(BackupCodec.MAX_RECORD_COUNT + 1) { index ->
                if (index > 0) append(',')
                append("{}")
            }
            append("""],"ledgerEntries":[]}""")
        }
        assertEquals(BackupError.INVALID_JSON, failure(tooManyDrafts))
    }

    @Test
    fun rejectsUnsupportedFormatOrVersion() {
        assertEquals(BackupError.UNSUPPORTED_VERSION, failure(validJson().replace("so-thu-chi-backup", "other-format")))
        assertEquals(BackupError.UNSUPPORTED_VERSION, failure(validJson().replace("\"version\":2", "\"version\":3")))
        assertEquals(BackupError.UNSUPPORTED_VERSION, failure(validJson().replace("\"version\":2", "\"version\":0")))
        assertEquals(BackupError.UNSUPPORTED_VERSION, failure(rawDoc(format = "1")))
        assertEquals(BackupError.UNSUPPORTED_VERSION, failure(rawDoc(version = "\"1\"")))
    }

    @Test
    fun rejectsMissingUnknownAndWrongTypedTopLevelFields() {
        val valid = validJson()
        assertEquals(BackupError.INVALID_STRUCTURE, failure(valid.dropLast(1) + ",\"extra\":1}"))
        assertEquals(BackupError.INVALID_STRUCTURE, failure(valid.replace("\"exportedAtEpochMs\":1700000000000,", "")))
        assertEquals(BackupError.INVALID_STRUCTURE, failure(rawDoc(exportedAt = "\"0\"")))
        assertEquals(BackupError.INVALID_STRUCTURE, failure(rawDoc(exportedAt = "-1")))
        assertEquals(BackupError.INVALID_STRUCTURE, failure("[]"))
        assertEquals(BackupError.INVALID_STRUCTURE, failure("\"syn\""))
        assertEquals(BackupError.INVALID_STRUCTURE, failure("null"))
        assertEquals(BackupError.INVALID_STRUCTURE, failure(rawDoc(accounts = "{}")))
    }

    @Test
    fun rejectsInvalidAccounts() {
        val invalidAccounts = listOf(
            """[{"sourceKey":"VCB","openingBalanceVnd":0},{"sourceKey":"BIDV","openingBalanceVnd":0}]""",
            """[]""",
            """[{"sourceKey":"VCB","openingBalanceVnd":0},{"sourceKey":"VCB","openingBalanceVnd":0},{"sourceKey":"BIDV","openingBalanceVnd":0}]""",
            """[{"sourceKey":"VCB","openingBalanceVnd":0},{"sourceKey":"BIDV","openingBalanceVnd":0},{"sourceKey":"SYN_BANK","openingBalanceVnd":0}]""",
            """[{"sourceKey":"VCB","openingBalanceVnd":-1},{"sourceKey":"BIDV","openingBalanceVnd":0},{"sourceKey":"ZALOPAY","openingBalanceVnd":0}]""",
            """[{"sourceKey":"VCB","openingBalanceVnd":"0"},{"sourceKey":"BIDV","openingBalanceVnd":0},{"sourceKey":"ZALOPAY","openingBalanceVnd":0}]""",
            """[{"sourceKey":"VCB","openingBalanceVnd":0,"extra":1},{"sourceKey":"BIDV","openingBalanceVnd":0},{"sourceKey":"ZALOPAY","openingBalanceVnd":0}]""",
            """[{"sourceKey":"VCB"},{"sourceKey":"BIDV","openingBalanceVnd":0},{"sourceKey":"ZALOPAY","openingBalanceVnd":0}]""",
        )
        invalidAccounts.forEachIndexed { index, accounts ->
            assertEquals("case=$index", BackupError.INVALID_STRUCTURE, failure(rawDoc(accounts = accounts)))
        }
    }

    @Test
    fun rejectsInvalidDrafts() {
        val cases = listOf(
            draftJson(id = "0"),
            draftJson(id = "-1"),
            draftJson(amount = "0"),
            draftJson(amount = "-10"),
            draftJson(source = "\"SYN_BANK\""),
            draftJson(direction = "\"SIDEWAYS\""),
            draftJson(occurred = "-1"),
            draftJson(balance = "\"1000\""),
            draftJson(balance = "true"),
            draftJson(dedupe = "\"abc\""),
            draftJson(dedupe = "\"${"A".repeat(64)}\""),
            draftJson(dedupe = "\"${"a".repeat(63)}g\""),
            draftJson(note = "\" x\""),
            draftJson(note = "\"a  b\""),
            draftJson(note = "\"a\\nb\""),
            draftJson(note = "\"${"x".repeat(121)}\""),
            draftJson(note = "123"),
            draftJson(status = "\"WEIRD\""),
            draftJson(status = "\"draft\""),
            draftJson(extra = ",\"extra\":1"),
        )
        cases.forEachIndexed { index, draft ->
            val json = rawDoc(drafts = "[$draft]")
            assertEquals("case=$index", BackupError.INVALID_STRUCTURE, failure(json))
        }

        val duplicateId = rawDoc(drafts = "[${draftJson(id = "1")},${draftJson(id = "1", dedupe = "\"$key2\"")}]")
        assertEquals(BackupError.INVALID_STRUCTURE, failure(duplicateId))

        val duplicateDedupe = rawDoc(drafts = "[${draftJson(id = "1")},${draftJson(id = "2")}]")
        assertEquals(BackupError.INVALID_STRUCTURE, failure(duplicateDedupe))

        val floatAmount = rawDoc(drafts = "[${draftJson(amount = "1.5")}]")
        assertEquals(BackupError.INVALID_JSON, failure(floatAmount))
    }

    @Test
    fun rejectsInvalidLedgerEntriesAndCrossTableViolations() {
        val ledgerCases = listOf(
            ledgerJson(id = "0"),
            ledgerJson(amount = "0"),
            ledgerJson(amount = "-5"),
            ledgerJson(account = "\"SYN_BANK\""),
            ledgerJson(direction = "\"SIDEWAYS\""),
            ledgerJson(occurred = "-1"),
            ledgerJson(note = "\"a  b\""),
            ledgerJson(note = "\"${"x".repeat(121)}\""),
            ledgerJson(category = "\"UNKNOWN\""),
            ledgerJson(category = "\"food\""),
            ledgerJson(category = "123"),
            ledgerJson(draftId = "\"1\""),
            ledgerJson(draftId = "0"),
            ledgerJson(extra = ",\"extra\":1"),
        )
        ledgerCases.forEachIndexed { index, ledger ->
            assertEquals(
                "case=$index",
                BackupError.INVALID_STRUCTURE,
                failure(ledgerOnlyDoc(ledger = "[$ledger]")),
            )
        }

        val duplicateLedgerId = ledgerOnlyDoc(
            ledger = "[${ledgerJson(id = "10")},${ledgerJson(id = "10", draftId = "null")}]",
        )
        assertEquals(BackupError.INVALID_STRUCTURE, failure(duplicateLedgerId))

        // draftId points to a missing draft
        val orphan = rawDoc(
            drafts = "[${draftJson(id = "1", status = "\"CONFIRMED\"")}]",
            ledger = "[${ledgerJson(draftId = "99")}]",
        )
        assertEquals(BackupError.INVALID_STRUCTURE, failure(orphan))

        // draftId points to a DRAFT draft
        val pointsToDraft = rawDoc(
            drafts = "[${draftJson(id = "1", status = "\"DRAFT\"")}]",
            ledger = "[${ledgerJson(draftId = "1")}]",
        )
        assertEquals(BackupError.INVALID_STRUCTURE, failure(pointsToDraft))

        // draftId points to a SKIPPED draft
        val pointsToSkipped = rawDoc(
            drafts = "[${draftJson(id = "1", status = "\"SKIPPED\"")}]",
            ledger = "[${ledgerJson(draftId = "1")}]",
        )
        assertEquals(BackupError.INVALID_STRUCTURE, failure(pointsToSkipped))

        // CONFIRMED draft without ledger
        val missingLedger = rawDoc(drafts = "[${draftJson(id = "1", status = "\"CONFIRMED\"")}]")
        assertEquals(BackupError.INVALID_STRUCTURE, failure(missingLedger))

        // CONFIRMED draft with two ledger rows
        val twoLedgers = rawDoc(
            drafts = "[${draftJson(id = "1", status = "\"CONFIRMED\"")}]",
            ledger = "[${ledgerJson(id = "10", draftId = "1")},${ledgerJson(id = "11", draftId = "1")}]",
        )
        assertEquals(BackupError.INVALID_STRUCTURE, failure(twoLedgers))

        // extra ledger draftId pointing to another CONFIRMED draft missing its own ledger is caught too
        val twoConfirmedOneMissing = rawDoc(
            drafts = "[" +
                draftJson(id = "1", status = "\"CONFIRMED\"", dedupe = "\"$key1\"") + "," +
                draftJson(id = "2", status = "\"CONFIRMED\"", dedupe = "\"$key2\"") +
                "]",
            ledger = "[${ledgerJson(id = "10", draftId = "1")}]",
        )
        assertEquals(BackupError.INVALID_STRUCTURE, failure(twoConfirmedOneMissing))
    }

    @Test
    fun jsonWriterEscapesControlsQuotesBackslashAndRoundTripsUnicode() {
        val original = "tab\tnewline\ncr\r\u0001quote\"slash\\emoji😀Ăn"
        val sb = StringBuilder()
        JsonWriter.appendQuoted(sb, original)
        val quoted = sb.toString()
        assertTrue(quoted.contains("\\t"))
        assertTrue(quoted.contains("\\n"))
        assertTrue(quoted.contains("\\r"))
        assertTrue(quoted.contains("\\u0001"))
        assertTrue(quoted.contains("\\\""))
        assertTrue(quoted.contains("\\\\"))
        assertTrue(quoted.contains("😀"))
        val parsed = JsonParser(quoted).parse()
        assertEquals(JsonValue.Str(original), parsed)
    }

    @Test
    fun jsonWriterReplacesLoneSurrogateWithReplacementCharForValidUtf8() {
        val sb = StringBuilder()
        JsonWriter.appendQuoted(sb, "a\uD800b")
        val parsed = JsonParser(sb.toString()).parse() as JsonValue.Str
        assertEquals("a\uFFFDb", parsed.value)
    }
}
