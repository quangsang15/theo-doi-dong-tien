package vn.sothuchi.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupV2Test {

    private val key1 = "a".repeat(64)
    private val key2 = "b".repeat(64)
    private val key3 = "c".repeat(64)
    private val key4 = "d".repeat(64)

    private fun accountsJson(): String =
        """[{"sourceKey":"VCB","openingBalanceVnd":0},{"sourceKey":"BIDV","openingBalanceVnd":0},{"sourceKey":"ZALOPAY","openingBalanceVnd":0}]"""

    private fun v2Doc(
        persons: String = "[]",
        drafts: String = "[]",
        ledger: String = "[]",
        exportedAt: String = "0",
        version: String = "2",
        format: String = "\"so-thu-chi-backup\"",
        accounts: String = accountsJson(),
    ): String =
        """{"format":$format,"version":$version,"exportedAtEpochMs":$exportedAt,"accounts":$accounts,"persons":$persons,"drafts":$drafts,"ledgerEntries":$ledger}"""

    private fun v1Doc(
        drafts: String = "[]",
        ledger: String = "[]",
        extra: String = "",
    ): String =
        """{"format":"so-thu-chi-backup","version":1,"exportedAtEpochMs":0,"accounts":${accountsJson()},"drafts":$drafts,"ledgerEntries":$ledger$extra}"""

    private fun personJson(
        id: String = "1",
        name: String = "\"Synthetic Person\"",
        extra: String = "",
    ): String = """{"id":$id,"name":$name$extra}"""

    private fun draftJson(
        id: String = "1",
        status: String = "\"DRAFT\"",
        dedupe: String = "\"$key1\"",
        amount: String = "1000",
        direction: String = "\"IN\"",
    ): String =
        """{"id":$id,"source":"VCB","amountVnd":$amount,"direction":$direction,"occurredAtEpochMs":1000,"balanceVnd":null,"dedupeKey":$dedupe,"note":null,"status":$status}"""

    private fun ledgerJson(
        id: String = "10",
        account: String = "\"VCB\"",
        amount: String = "1000",
        direction: String = "\"OUT\"",
        occurred: String = "1000",
        note: String = "null",
        category: String = "null",
        draftId: String = "null",
        kind: String = "\"EXPENSE\"",
        personId: String = "null",
        transferId: String = "null",
        extra: String = "",
    ): String =
        "{\"id\":$id,\"account\":$account,\"amountVnd\":$amount,\"direction\":$direction," +
            "\"occurredAtEpochMs\":$occurred,\"note\":$note,\"category\":$category,\"draftId\":$draftId," +
            "\"kind\":$kind,\"personId\":$personId,\"transferId\":$transferId$extra}"

    private fun legacyLedgerJson(
        id: String = "10",
        direction: String = "\"OUT\"",
        draftId: String = "null",
    ): String =
        """{"id":$id,"account":"VCB","amountVnd":1000,"direction":$direction,"occurredAtEpochMs":1000,"note":null,"category":null,"draftId":$draftId}"""

    private fun success(json: String): ValidatedBackup = when (val result = BackupCodec.decode(json.toByteArray(Charsets.UTF_8))) {
        is BackupDecodeResult.Success -> result.validated
        is BackupDecodeResult.Failure -> throw AssertionError("expected success but got ${result.error}")
    }

    private fun failure(json: String): BackupError = when (val result = BackupCodec.decode(json.toByteArray(Charsets.UTF_8))) {
        is BackupDecodeResult.Failure -> result.error
        is BackupDecodeResult.Success -> throw AssertionError("expected failure but got success")
    }

    private fun assertInvalid(case: String, json: String) {
        assertEquals("case=$case", BackupError.INVALID_STRUCTURE, failure(json))
    }

    private fun fullDocument(): BackupDocument = BackupDocument(
        exportedAtEpochMs = 1_700_000_000_000L,
        data = BackupData(
            accounts = listOf(
                BackupAccount(TransactionSource.VCB, 1_000_000L),
                BackupAccount(TransactionSource.BIDV, 0L),
                BackupAccount(TransactionSource.ZALOPAY, 0L),
            ),
            drafts = listOf(
                BackupDraft(2L, TransactionSource.VCB, 50_000L, Direction.IN, 2_000L, null, key1, "syn note", DraftStatus.CONFIRMED),
            ),
            ledgerEntries = listOf(
                BackupLedgerEntry(1L, TransactionSource.VCB, 5_000_000L, Direction.IN, 1_000L, "lương SYN", BasicCategory.SALARY, null, LedgerKind.INCOME),
                BackupLedgerEntry(2L, TransactionSource.VCB, 50_000L, Direction.IN, 2_000L, "syn note", BasicCategory.FOOD, 2L, LedgerKind.INCOME),
                BackupLedgerEntry(3L, TransactionSource.VCB, 1_000_000L, Direction.OUT, 3_000L, "chuyển", null, null, LedgerKind.TRANSFER, transferId = 3L),
                BackupLedgerEntry(4L, TransactionSource.BIDV, 1_000_000L, Direction.IN, 3_000L, "chuyển", null, null, LedgerKind.TRANSFER, transferId = 3L),
                BackupLedgerEntry(5L, TransactionSource.VCB, 2_000L, Direction.OUT, 3_000L, "chuyển", null, null, LedgerKind.EXPENSE, transferId = 3L),
                BackupLedgerEntry(6L, TransactionSource.VCB, 100_000L, Direction.OUT, 4_000L, null, null, null, LedgerKind.DEBT_LENDING, personId = 1L),
                BackupLedgerEntry(7L, TransactionSource.VCB, 40_000L, Direction.IN, 5_000L, null, null, null, LedgerKind.DEBT_COLLECT, personId = 1L),
                BackupLedgerEntry(8L, TransactionSource.BIDV, 70_000L, Direction.IN, 6_000L, null, null, null, LedgerKind.DEBT_BORROWING, personId = 2L),
                BackupLedgerEntry(9L, TransactionSource.BIDV, 20_000L, Direction.OUT, 7_000L, null, null, null, LedgerKind.DEBT_REPAY, personId = 2L),
            ),
            persons = listOf(
                BackupPerson(1L, "Nguyễn Văn A"),
                BackupPerson(2L, "Trần B"),
            ),
        ),
    )

    @Test
    fun v2EncodeIsDeterministicWithFixedKeyOrderAndRoundTrips() {
        val encoded = BackupCodec.encode(fullDocument())
        assertEquals(encoded.toList(), BackupCodec.encode(fullDocument()).toList())
        val json = String(encoded, Charsets.UTF_8)
        assertTrue(
            json.startsWith(
                """{"format":"so-thu-chi-backup","version":2,"exportedAtEpochMs":1700000000000,"accounts":[""" +
                    """{"sourceKey":"VCB","openingBalanceVnd":1000000},{"sourceKey":"BIDV","openingBalanceVnd":0},""" +
                    """{"sourceKey":"ZALOPAY","openingBalanceVnd":0}],"persons":[{"id":1,"name":"Nguyễn Văn A"},""" +
                    """{"id":2,"name":"Trần B"}],"drafts":[""",
            ),
        )
        assertTrue(json.contains(""""ledgerEntries":[{"id":1,"account":"VCB","amountVnd":5000000,"direction":"IN","""))
        assertTrue(json.contains(""""category":"SALARY","draftId":null,"kind":"INCOME","personId":null,"transferId":null}"""))
        assertTrue(json.contains(""""category":null,"draftId":null,"kind":"TRANSFER","personId":null,"transferId":3}"""))
        assertTrue(json.contains(""""category":null,"draftId":null,"kind":"DEBT_LENDING","personId":1,"transferId":null}"""))

        val validated = success(json)
        assertEquals(BackupCodec.VERSION, validated.sourceVersion)
        assertEquals(fullDocument().data, validated.data)
        assertEquals(2L, validated.sourceVersion)
        val counts = validated.counts
        assertEquals(3, counts.accounts)
        assertEquals(2, counts.persons)
        assertEquals(1, counts.draftsTotal)
        assertEquals(1, counts.draftsConfirmed)
        assertEquals(9, counts.ledgerEntries)

        val reencoded = BackupCodec.encode(validated.document)
        assertEquals(encoded.toList(), reencoded.toList())
        val changedTime = BackupCodec.encode(validated.document.copy(exportedAtEpochMs = 99L))
        val decodedAgain = success(String(changedTime, Charsets.UTF_8))
        assertEquals(validated.data, decodedAgain.data)
        assertEquals(99L, decodedAgain.document.exportedAtEpochMs)
    }

    @Test
    fun v1DocumentIsAcceptedAndUpgradedInMemory() {
        val confirmedDraft = draftJson(id = "1", status = "\"CONFIRMED\"", dedupe = "\"$key1\"")
        val json = v1Doc(
            drafts = "[$confirmedDraft]",
            ledger = "[${legacyLedgerJson(id = "10", direction = "\"IN\"", draftId = "1")},${legacyLedgerJson(id = "11", direction = "\"OUT\"", draftId = "null")}]",
        )
        val validated = success(json)
        assertEquals(1L, validated.sourceVersion)
        assertTrue(validated.data.persons.isEmpty())
        assertEquals(0, validated.counts.persons)
        assertEquals(LedgerKind.INCOME, validated.data.ledgerEntries[0].kind)
        assertNull(validated.data.ledgerEntries[0].personId)
        assertNull(validated.data.ledgerEntries[0].transferId)
        assertEquals(LedgerKind.EXPENSE, validated.data.ledgerEntries[1].kind)

        val reencoded = String(BackupCodec.encode(validated.document), Charsets.UTF_8)
        assertTrue(reencoded.startsWith("""{"format":"so-thu-chi-backup","version":2,"""))
        assertTrue(reencoded.contains(""""persons":[]"""))
        assertTrue(reencoded.contains(""""kind":"INCOME","personId":null,"transferId":null"""))
        val upgradedAgain = success(reencoded)
        assertEquals(2L, upgradedAgain.sourceVersion)
        assertEquals(validated.data, upgradedAgain.data)
    }

    @Test
    fun versionKeySetMismatchAndUnsupportedVersionsAreRejected() {
        assertInvalid("v2 with v1 shape", v1Doc().replace("\"version\":1", "\"version\":2"))
        assertInvalid("v1 with persons key", """{"format":"so-thu-chi-backup","version":1,"exportedAtEpochMs":0,"accounts":${accountsJson()},"persons":[],"drafts":[],"ledgerEntries":[]}""")
        assertInvalid("v1 with kind key", v1Doc(ledger = "[${legacyLedgerJson()}]".replace("}", ",\"kind\":\"EXPENSE\"}")))
        assertInvalid("v2 missing persons", """{"format":"so-thu-chi-backup","version":2,"exportedAtEpochMs":0,"accounts":${accountsJson()},"drafts":[],"ledgerEntries":[]}""")
        assertInvalid("v2 extra top key", v2Doc().dropLast(1) + ",\"extra\":1}")
        assertInvalid("v2 accounts duplicate", v2Doc(accounts = """[{"sourceKey":"VCB","openingBalanceVnd":0},{"sourceKey":"VCB","openingBalanceVnd":0},{"sourceKey":"ZALOPAY","openingBalanceVnd":0}]"""))
        assertEquals(BackupError.UNSUPPORTED_VERSION, failure(v2Doc(version = "3")))
        assertEquals(BackupError.UNSUPPORTED_VERSION, failure(v2Doc(version = "0")))
        assertEquals(BackupError.UNSUPPORTED_VERSION, failure(v2Doc(version = "-1")))
        assertEquals(BackupError.UNSUPPORTED_VERSION, failure(v2Doc(version = "\"2\"")))
        assertEquals(BackupError.UNSUPPORTED_VERSION, failure(v2Doc(format = "\"other\"")))
    }

    @Test
    fun personsValidationRejectsEveryInvalidShape() {
        val invalidPersons = listOf(
            "id=0" to personJson(id = "0"),
            "id=-1" to personJson(id = "-1"),
            "id=string" to personJson(id = "\"1\""),
            "name=numeric" to personJson(name = "123"),
            "name=empty" to personJson(name = "\"\""),
            "name=blank" to personJson(name = "\"   \""),
            "name=untrimmed" to personJson(name = "\" A\""),
            "name=double-space" to personJson(name = "\"A  B\""),
            "name=tab" to personJson(name = "\"A\\tB\""),
            "name=control" to personJson(name = "\"A\\u0001B\""),
            "name=too-long" to personJson(name = "\"" + "a".repeat(81) + "\""),
            "name=extra-key" to personJson(extra = ",\"extra\":1"),
        )
        invalidPersons.forEach { (name, person) ->
            assertInvalid("person $name", v2Doc(persons = "[$person]"))
        }
        assertInvalid("duplicate person id", v2Doc(persons = "[${personJson(id = "1", name = "\"A\"")},${personJson(id = "1", name = "\"B\"")}]"))
        assertInvalid("duplicate person name", v2Doc(persons = "[${personJson(id = "1", name = "\"A\"")},${personJson(id = "2", name = "\"A\"")}]"))
        assertInvalid("persons not array", v2Doc(persons = "{}"))
        assertInvalid("person missing name", v2Doc(persons = "[{\"id\":1}]"))
    }

    @Test
    fun validDebtAndTransferKindsPassStrictShapeRules() {
        val persons = "[${personJson(id = "1", name = "\"Nguyễn Văn A\"")}]"
        val ledger = "[" +
            ledgerJson(id = "1", direction = "\"IN\"", kind = "\"INCOME\"", category = "\"SALARY\"") + "," +
            ledgerJson(id = "2", direction = "\"OUT\"", kind = "\"EXPENSE\"") + "," +
            ledgerJson(id = "10", direction = "\"OUT\"", kind = "\"TRANSFER\"", transferId = "10") + "," +
            ledgerJson(id = "11", account = "\"BIDV\"", direction = "\"IN\"", kind = "\"TRANSFER\"", transferId = "10") + "," +
            ledgerJson(id = "12", amount = "2000", direction = "\"OUT\"", kind = "\"EXPENSE\"", transferId = "10") + "," +
            ledgerJson(id = "20", direction = "\"OUT\"", kind = "\"DEBT_LENDING\"", personId = "1") + "," +
            ledgerJson(id = "21", direction = "\"IN\"", kind = "\"DEBT_COLLECT\"", personId = "1") + "," +
            ledgerJson(id = "22", account = "\"BIDV\"", direction = "\"IN\"", kind = "\"DEBT_BORROWING\"", personId = "1") + "," +
            ledgerJson(id = "23", account = "\"BIDV\"", direction = "\"OUT\"", kind = "\"DEBT_REPAY\"", personId = "1") +
            "]"
        val validated = success(v2Doc(persons = persons, ledger = ledger))
        assertEquals(1, validated.counts.persons)
        assertEquals(9, validated.counts.ledgerEntries)
        assertEquals(LedgerKind.DEBT_LENDING, validated.data.ledgerEntries[5].kind)
        assertEquals(1L, validated.data.ledgerEntries[5].personId)
        assertNull(validated.data.ledgerEntries[0].personId)

        val parsed = success(v2Doc(ledger = "[" + ledgerJson(extra = "") + "]"))
        assertEquals(1, parsed.data.ledgerEntries.size)
    }

    @Test
    fun ledgerKindDirectionAndLinkShapeViolationsAreRejected() {
        val persons = "[${personJson()}]"
        val cases = listOf(
            "unknown kind" to ledgerJson(kind = "\"WEIRD\""),
            "lowercase kind" to ledgerJson(kind = "\"expense\""),
            "numeric kind" to ledgerJson(kind = "1"),
            "missing kind" to ledgerJson().replace(",\"kind\":\"EXPENSE\"", ""),
            "INCOME with OUT" to ledgerJson(direction = "\"OUT\"", kind = "\"INCOME\""),
            "EXPENSE with IN" to ledgerJson(direction = "\"IN\"", kind = "\"EXPENSE\""),
            "DEBT_LENDING IN" to ledgerJson(direction = "\"IN\"", kind = "\"DEBT_LENDING\"", personId = "1"),
            "DEBT_BORROWING OUT" to ledgerJson(direction = "\"OUT\"", kind = "\"DEBT_BORROWING\"", personId = "1"),
            "DEBT_COLLECT OUT" to ledgerJson(direction = "\"OUT\"", kind = "\"DEBT_COLLECT\"", personId = "1"),
            "DEBT_REPAY IN" to ledgerJson(direction = "\"IN\"", kind = "\"DEBT_REPAY\"", personId = "1"),
            "DEBT_LENDING without person" to ledgerJson(direction = "\"OUT\"", kind = "\"DEBT_LENDING\""),
            "DEBT_LENDING zero person" to ledgerJson(direction = "\"OUT\"", kind = "\"DEBT_LENDING\"", personId = "0"),
            "DEBT_LENDING unknown person" to ledgerJson(direction = "\"OUT\"", kind = "\"DEBT_LENDING\"", personId = "99"),
            "DEBT_LENDING with transferId" to ledgerJson(direction = "\"OUT\"", kind = "\"DEBT_LENDING\"", personId = "1", transferId = "10"),
            "DEBT_LENDING with category" to ledgerJson(direction = "\"OUT\"", kind = "\"DEBT_LENDING\"", personId = "1", category = "\"FOOD\""),
            "INCOME with personId" to ledgerJson(direction = "\"IN\"", kind = "\"INCOME\"", personId = "1"),
            "EXPENSE with personId" to ledgerJson(direction = "\"OUT\"", kind = "\"EXPENSE\"", personId = "1"),
            "EXPENSE fee with personId" to ledgerJson(direction = "\"OUT\"", kind = "\"EXPENSE\"", personId = "1", transferId = "10"),
            "EXPENSE fee with category" to ledgerJson(direction = "\"OUT\"", kind = "\"EXPENSE\"", category = "\"FOOD\"", transferId = "10"),
            "EXPENSE fee with draftId" to ledgerJson(direction = "\"OUT\"", kind = "\"EXPENSE\"", draftId = "1", transferId = "10"),
            "TRANSFER without transferId" to ledgerJson(direction = "\"OUT\"", kind = "\"TRANSFER\""),
            "TRANSFER with personId" to ledgerJson(direction = "\"OUT\"", kind = "\"TRANSFER\"", personId = "1", transferId = "10"),
            "TRANSFER with category" to ledgerJson(direction = "\"OUT\"", kind = "\"TRANSFER\"", category = "\"FOOD\"", transferId = "10"),
            "TRANSFER with draftId" to ledgerJson(direction = "\"OUT\"", kind = "\"TRANSFER\"", draftId = "1", transferId = "10"),
            "ledger unknown key" to ledgerJson(extra = ",\"extra\":1"),
            "ledger zero amount" to ledgerJson(amount = "0"),
            "ledger negative amount" to ledgerJson(amount = "-1"),
            "ledger negative time" to ledgerJson(occurred = "-1"),
            "ledger unnormalized note" to ledgerJson(note = "\"a  b\""),
            "ledger zero personId" to ledgerJson(direction = "\"OUT\"", kind = "\"DEBT_LENDING\"", personId = "0"),
            "ledger zero transferId" to ledgerJson(kind = "\"TRANSFER\"", transferId = "0"),
            "ledger duplicate id" to ledgerJson(id = "10"),
        )
        cases.forEach { (name, ledger) ->
            val ledgerArray = if (name == "ledger duplicate id") {
                "[$ledger,$ledger]"
            } else {
                "[$ledger]"
            }
            assertEquals("case=$name", BackupError.INVALID_STRUCTURE, failure(v2Doc(persons = persons, ledger = ledgerArray)))
        }
        assertEquals(
            BackupError.INVALID_JSON,
            failure(v2Doc(persons = persons, ledger = "[${ledgerJson(amount = "1.5")}]")),
        )
    }

    @Test
    fun transferGroupValidationRejectsMalformedGroups() {
        fun anchor(id: String = "10", transferId: String = "10", direction: String = "\"OUT\"", kind: String = "\"TRANSFER\"", account: String = "\"VCB\"", amount: String = "1000", occurred: String = "1000", note: String = "null") =
            ledgerJson(id = id, account = account, amount = amount, direction = direction, kind = kind, occurred = occurred, note = note, category = "null", draftId = "null", personId = "null", transferId = transferId)

        fun leg(id: String = "11", transferId: String = "10", account: String = "\"BIDV\"", amount: String = "1000", occurred: String = "1000", note: String = "null", kind: String = "\"TRANSFER\"", direction: String = "\"IN\"", category: String = "null") =
            ledgerJson(id = id, account = account, amount = amount, direction = direction, kind = kind, occurred = occurred, note = note, category = category, draftId = "null", personId = "null", transferId = transferId)

        fun fee(id: String = "12", transferId: String = "10", account: String = "\"VCB\"", amount: String = "2000", occurred: String = "1000", note: String = "null", category: String = "null", personId: String = "null") =
            ledgerJson(id = id, account = account, amount = amount, direction = "\"OUT\"", kind = "\"EXPENSE\"", occurred = occurred, note = note, category = category, draftId = "null", personId = personId, transferId = transferId)

        val validTwo = "[${anchor()},${leg()}]"
        assertEquals(2, success(v2Doc(ledger = validTwo)).data.ledgerEntries.size)
        val validThree = "[${anchor()},${leg()},${fee()}]"
        assertEquals(3, success(v2Doc(ledger = validThree)).data.ledgerEntries.size)

        val cases = listOf(
            "anchor alone" to "[${anchor()}]",
            "leg without anchor" to "[${leg()}]",
            "orphan fee" to "[${fee()}]",
            "anchor self transferId mismatch" to "[${anchor(transferId = "99")},${leg(transferId = "99")}]",
            "anchor IN" to "[${anchor(direction = "\"IN\"")},${leg()}]",
            "anchor EXPENSE" to "[${anchor(kind = "\"EXPENSE\"")},${leg()}]",
            "two IN legs" to "[${anchor()},${leg()},${leg(id = "13", account = "\"ZALOPAY\"")}]",
            "leg same account" to "[${anchor()},${leg(account = "\"VCB\"")}]",
            "leg different amount" to "[${anchor()},${leg(amount = "999")}]",
            "leg different time" to "[${anchor()},${leg(occurred = "999")}]",
            "leg different note" to "[${anchor(note = "\"x\"")},${leg(note = "null")}]",
            "leg with category" to "[${anchor()},${leg(category = "\"FOOD\"")}]",
            "two fees" to "[${anchor()},${leg()},${fee()},${fee(id = "13", amount = "3000")}]",
            "fee wrong account" to "[${anchor()},${leg()},${fee(account = "\"BIDV\"")}]",
            "fee different time" to "[${anchor()},${leg()},${fee(occurred = "999")}]",
            "fee different note" to "[${anchor(note = "\"x\"")},${leg(note = "\"x\"")},${fee(note = "null")}]",
            "fee with category" to "[${anchor()},${leg()},${fee(category = "\"FOOD\"")}]",
            "fee with personId" to "[${anchor()},${leg()},${fee(personId = "1")}]",
            "extra kind in group" to "[${anchor()},${leg()},${ledgerJson(id = "14", direction = "\"IN\"", kind = "\"INCOME\"", transferId = "10")}]",
        )
        cases.forEach { (name, ledger) ->
            val persons = if (name == "fee with personId") "[${personJson()}]" else "[]"
            assertEquals("case=$name", BackupError.INVALID_STRUCTURE, failure(v2Doc(persons = persons, ledger = ledger)))
        }
    }

    @Test
    fun debtRemainingMustBeNonNegativeOverflowSafeAndDirectionsSeparate() {
        val persons = "[${personJson(id = "1", name = "\"A\"")},${personJson(id = "2", name = "\"B\"")}]"
        fun debt(id: String, kind: String, direction: String, amount: String, personId: String = "1"): String =
            ledgerJson(id = id, amount = amount, direction = direction, kind = kind, personId = personId)

        val valid = v2Doc(
            persons = persons,
            ledger = "[" +
                debt("1", "\"DEBT_LENDING\"", "\"OUT\"", "500") + "," +
                debt("2", "\"DEBT_COLLECT\"", "\"IN\"", "500") + "," +
                debt("3", "\"DEBT_BORROWING\"", "\"IN\"", "100", personId = "2") + "," +
                debt("4", "\"DEBT_REPAY\"", "\"OUT\"", "100", personId = "2") +
                "]",
        )
        assertEquals(4, success(valid).data.ledgerEntries.size)

        val negativeCases = listOf(
            "collect exceeds lending" to "[${debt("1", "\"DEBT_LENDING\"", "\"OUT\"", "500")},${debt("2", "\"DEBT_COLLECT\"", "\"IN\"", "501")}]",
            "collect without lending" to "[${debt("1", "\"DEBT_COLLECT\"", "\"IN\"", "1")}]",
            "repay exceeds borrowing" to "[${debt("1", "\"DEBT_BORROWING\"", "\"IN\"", "100")},${debt("2", "\"DEBT_REPAY\"", "\"OUT\"", "101")}]",
            "repay without borrowing" to "[${debt("1", "\"DEBT_REPAY\"", "\"OUT\"", "1")}]",
            "both directions no netting" to "[${debt("1", "\"DEBT_LENDING\"", "\"OUT\"", "500")},${debt("2", "\"DEBT_BORROWING\"", "\"IN\"", "100")},${debt("3", "\"DEBT_REPAY\"", "\"OUT\"", "101")}]",
            "overflow sum" to "[${debt("1", "\"DEBT_LENDING\"", "\"OUT\"", Long.MAX_VALUE.toString())},${debt("2", "\"DEBT_LENDING\"", "\"OUT\"", "1")}]",
        )
        negativeCases.forEach { (name, ledger) ->
            assertEquals("case=$name", BackupError.INVALID_STRUCTURE, failure(v2Doc(persons = persons, ledger = ledger)))
        }

        val hugeButValid = v2Doc(
            persons = persons,
            ledger = "[${debt("1", "\"DEBT_LENDING\"", "\"OUT\"", Long.MAX_VALUE.toString())}]",
        )
        assertEquals(1, success(hugeButValid).data.ledgerEntries.size)
    }

    @Test
    fun draftCrossReferencesStillApplyInV2() {
        val confirmed = draftJson(id = "1", status = "\"CONFIRMED\"", dedupe = "\"$key1\"")
        assertInvalid(
            "confirmed draft without ledger",
            v2Doc(drafts = "[$confirmed]", ledger = "[]"),
        )
        assertInvalid(
            "ledger links DRAFT draft",
            v2Doc(
                drafts = "[${draftJson(id = "1", status = "\"DRAFT\"", dedupe = "\"$key1\"")}]",
                ledger = "[${ledgerJson(id = "10", direction = "\"IN\"", kind = "\"INCOME\"", draftId = "1")}]",
            ),
        )
        val ok = v2Doc(
            drafts = "[$confirmed]",
            ledger = "[${ledgerJson(id = "10", direction = "\"IN\"", kind = "\"INCOME\"", draftId = "1")}]",
        )
        assertEquals(1, success(ok).data.ledgerEntries.size)
        assertInvalid(
            "debt row with draftId linked to DRAFT draft",
            v2Doc(
                persons = "[${personJson()}]",
                drafts = "[${draftJson(id = "1", status = "\"DRAFT\"", dedupe = "\"$key1\"")}]",
                ledger = "[${ledgerJson(id = "11", direction = "\"OUT\"", kind = "\"DEBT_LENDING\"", personId = "1", draftId = "1")}]",
            ),
        )
    }

    @Test
    fun draftLinkedDebtRowsRoundTripForAllFourKinds() {
        val persons = "[${personJson(id = "1", name = "\"Nguyễn Văn A\"")}]"
        val drafts = "[" +
            draftJson(id = "1", status = "\"CONFIRMED\"", dedupe = "\"$key1\"", amount = "500000", direction = "\"OUT\"") + "," +
            draftJson(id = "2", status = "\"CONFIRMED\"", dedupe = "\"$key2\"", amount = "200000", direction = "\"IN\"") + "," +
            draftJson(id = "3", status = "\"CONFIRMED\"", dedupe = "\"$key3\"", amount = "300000", direction = "\"IN\"") + "," +
            draftJson(id = "4", status = "\"CONFIRMED\"", dedupe = "\"$key4\"", amount = "100000", direction = "\"OUT\"") +
            "]"
        val ledger = "[" +
            ledgerJson(id = "10", amount = "500000", direction = "\"OUT\"", kind = "\"DEBT_LENDING\"", personId = "1", draftId = "1") + "," +
            ledgerJson(id = "11", amount = "200000", direction = "\"IN\"", kind = "\"DEBT_COLLECT\"", personId = "1", draftId = "2") + "," +
            ledgerJson(id = "12", amount = "300000", direction = "\"IN\"", kind = "\"DEBT_BORROWING\"", personId = "1", draftId = "3") + "," +
            ledgerJson(id = "13", amount = "100000", direction = "\"OUT\"", kind = "\"DEBT_REPAY\"", personId = "1", draftId = "4") +
            "]"
        val json = v2Doc(persons = persons, drafts = drafts, ledger = ledger)
        val validated = success(json)
        assertEquals(4, validated.data.drafts.size)
        assertEquals(4, validated.data.ledgerEntries.size)
        assertEquals(listOf(1L, 2L, 3L, 4L), validated.data.ledgerEntries.map { it.draftId })
        assertEquals(4, validated.counts.draftsConfirmed)
        assertEquals(2L, validated.sourceVersion)
        val encoded = String(BackupCodec.encode(validated.document), Charsets.UTF_8)
        assertEquals(validated.data, success(encoded).data)
    }

    @Test
    fun draftLinkedDebtRowsStillEnforceDraftStateShapeAndRemaining() {
        val persons = "[${personJson(id = "1", name = "\"Nguyễn Văn A\"")}]"
        val draftDraft = draftJson(id = "1", status = "\"DRAFT\"", dedupe = "\"$key1\"")
        val draftSkipped = draftJson(id = "1", status = "\"SKIPPED\"", dedupe = "\"$key1\"")
        val draftConfirmed = draftJson(id = "1", status = "\"CONFIRMED\"", dedupe = "\"$key1\"")
        val debtLinked = ledgerJson(
            id = "10",
            direction = "\"OUT\"",
            kind = "\"DEBT_LENDING\"",
            personId = "1",
            draftId = "1",
        )

        assertInvalid("linked to DRAFT draft", v2Doc(persons = persons, drafts = "[$draftDraft]", ledger = "[$debtLinked]"))
        assertInvalid("linked to SKIPPED draft", v2Doc(persons = persons, drafts = "[$draftSkipped]", ledger = "[$debtLinked]"))
        assertInvalid("linked to missing draft", v2Doc(persons = persons, drafts = "[]", ledger = "[$debtLinked]"))
        assertInvalid(
            "confirmed draft with two ledgers",
            v2Doc(
                persons = persons,
                drafts = "[$draftConfirmed]",
                ledger = "[" +
                    ledgerJson(id = "10", direction = "\"IN\"", kind = "\"INCOME\"", draftId = "1") + "," +
                    ledgerJson(id = "11", direction = "\"OUT\"", kind = "\"DEBT_LENDING\"", personId = "1", draftId = "1") +
                    "]",
            ),
        )
        assertInvalid(
            "debt with category and draftId",
            v2Doc(
                persons = persons,
                drafts = "[$draftConfirmed]",
                ledger = "[" +
                    ledgerJson(
                        id = "10",
                        direction = "\"OUT\"",
                        kind = "\"DEBT_LENDING\"",
                        personId = "1",
                        category = "\"FOOD\"",
                        draftId = "1",
                    ) +
                    "]",
            ),
        )
        assertInvalid(
            "transfer with draftId under confirmed draft",
            v2Doc(
                persons = "[]",
                drafts = "[$draftConfirmed]",
                ledger = "[" +
                    ledgerJson(id = "10", direction = "\"OUT\"", kind = "\"TRANSFER\"", transferId = "10", draftId = "1") + "," +
                    ledgerJson(id = "11", account = "\"BIDV\"", direction = "\"IN\"", kind = "\"TRANSFER\"", transferId = "10") +
                    "]",
            ),
        )
        assertInvalid(
            "fee with draftId under confirmed draft",
            v2Doc(
                persons = "[]",
                drafts = "[$draftConfirmed]",
                ledger = "[" +
                    ledgerJson(id = "10", direction = "\"OUT\"", kind = "\"TRANSFER\"", transferId = "10") + "," +
                    ledgerJson(id = "11", account = "\"BIDV\"", direction = "\"IN\"", kind = "\"TRANSFER\"", transferId = "10") + "," +
                    ledgerJson(id = "12", amount = "2000", direction = "\"OUT\"", kind = "\"EXPENSE\"", transferId = "10", draftId = "1") +
                    "]",
            ),
        )
        val confirmed1 = draftJson(id = "1", status = "\"CONFIRMED\"", dedupe = "\"$key1\"", amount = "500")
        val confirmed2 = draftJson(id = "2", status = "\"CONFIRMED\"", dedupe = "\"$key2\"", amount = "501")
        assertInvalid(
            "draft-linked collect exceeds lending",
            v2Doc(
                persons = persons,
                drafts = "[$confirmed1,$confirmed2]",
                ledger = "[" +
                    ledgerJson(id = "10", amount = "500", direction = "\"OUT\"", kind = "\"DEBT_LENDING\"", personId = "1", draftId = "1") + "," +
                    ledgerJson(id = "11", amount = "501", direction = "\"IN\"", kind = "\"DEBT_COLLECT\"", personId = "1", draftId = "2") +
                    "]",
            ),
        )
    }
}
