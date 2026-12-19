package vn.sothuchi.domain.parse

import vn.sothuchi.domain.Direction
import vn.sothuchi.domain.Money
import vn.sothuchi.domain.NotificationContent
import vn.sothuchi.domain.TextNormalizer

/**
 * Shared amount/balance/direction extraction used by the per-source parsers.
 * Fail-closed: anything ambiguous or missing returns null.
 */
internal object TransactionTextHelper {

    private const val PRECEDING_KEYWORD_WINDOW = 60
    private const val FOLLOWING_KEYWORD_WINDOW = 40

    private val BALANCE_REGEX = Regex(
        """(?:so\s*du|(?<![a-z])sd(?![a-z]))""" +
            """(?:\s+(?:moi|hien\s+tai|kha\s+dung|sau\s+giao\s+dich|tk|tai\s+khoan|the)){0,3}""" +
            """\s*(?:la|[:=])?\s*([+-]?\d(?:[\d.,]*\d)?)""" +
            """(?:\s*(?:vnd|vnđ|dong|₫|d)(?![a-z]))?""",
    )
    private val BALANCE_FLUCTUATION_PREFIX = Regex("""bien\s+dong\s*$""")
    private val AMOUNT_REGEX = Regex(
        """(?<![\d.,])([+-])?\s*(\d(?:[\d.,]*\d)?)(?:\s*(vnd|vnđ|dong|₫|d)(?![a-z]))?""",
    )

    private data class KeywordRule(
        val direction: Direction,
        val regex: Regex,
        val rawForms: List<String>,
    )

    private data class KeywordHit(
        val direction: Direction,
        val start: Int,
        val end: Int,
    )

    private data class AmountToken(
        val value: Long,
        val start: Int,
        val end: Int,
        val sign: Char?,
    )

    private data class BalanceResult(val range: IntRange, val value: Long)

    private data class ResolvedAmount(val value: Long, val direction: Direction)

    private val KEYWORD_RULES: List<KeywordRule> = listOf(
        // IN (money coming in)
        KeywordRule(
            Direction.IN,
            Regex(
                "(?:da\\s+)?nhan\\s+(?:" +
                    "duoc\\s+chuyen(?:\\s+tien|\\s+khoan)?" +
                    "|chuyen(?:\\s+tien|\\s+khoan)?" +
                    "|tien\\s+chuyen\\s+khoan" +
                    "|tien" +
                    ")",
            ),
            listOf(
                "nhận được chuyển",
                "nhận chuyển",
                "nhận tiền chuyển khoản",
                "nhận tiền",
                "nhan duoc chuyen",
                "nhan chuyen",
                "nhan tien chuyen khoan",
                "nhan tien",
            ),
        ),
        KeywordRule(Direction.IN, Regex("ghi\\s+co"), listOf("ghi có", "ghi co")),
        KeywordRule(Direction.IN, Regex("hoan\\s+tien"), listOf("hoàn tiền", "hoan tien")),
        KeywordRule(Direction.IN, Regex("hoan\\s+lai"), listOf("hoàn lại", "hoan lai")),
        KeywordRule(Direction.IN, Regex("nap\\s+tien"), listOf("nạp tiền", "nap tien")),
        KeywordRule(Direction.IN, Regex("nhan\\s+tien"), listOf("nhận tiền", "nhan tien")),
        KeywordRule(Direction.IN, Regex("nhan\\s+duoc"), listOf("nhận được", "nhan duoc")),
        KeywordRule(Direction.IN, Regex("da\\s+nhan"), listOf("đã nhận", "da nhan")),
        KeywordRule(Direction.IN, Regex("(?<![a-z])nhan(?![a-z])"), listOf("nhận", "nhan")),
        KeywordRule(Direction.IN, Regex("(?<![a-z])tang(?![a-z])"), listOf("tăng", "tang")),
        KeywordRule(Direction.IN, Regex("(?<![a-z])thu(?![a-z])"), listOf("thu")),
        KeywordRule(Direction.IN, Regex("(?<![a-z])nap(?![a-z])"), listOf("nạp", "nap")),
        KeywordRule(Direction.IN, Regex("(?<!thanh\\s)(?<![a-z])cong(?![a-z])"), listOf("cộng", "cong")),
        KeywordRule(Direction.IN, Regex("(?<![a-z])credit(?![a-z])"), listOf("credit")),
        // OUT (money going out)
        KeywordRule(Direction.OUT, Regex("ghi\\s+no"), listOf("ghi nợ", "ghi no")),
        KeywordRule(Direction.OUT, Regex("thanh\\s+toan"), listOf("thanh toán", "thanh toan")),
        KeywordRule(Direction.OUT, Regex("chuyen\\s+tien"), listOf("chuyển tiền", "chuyen tien")),
        KeywordRule(Direction.OUT, Regex("chuyen\\s+khoan"), listOf("chuyển khoản", "chuyen khoan")),
        KeywordRule(Direction.OUT, Regex("chuyen\\s+di"), listOf("chuyển đi", "chuyen di")),
        KeywordRule(Direction.OUT, Regex("da\\s+chuyen"), listOf("đã chuyển", "da chuyen")),
        KeywordRule(Direction.OUT, Regex("(?<![a-z])chuyen(?![a-z])"), listOf("chuyển", "chuyen")),
        KeywordRule(Direction.OUT, Regex("(?<![a-z])giam(?![a-z])"), listOf("giảm", "giam")),
        KeywordRule(Direction.OUT, Regex("(?<![a-z])tru(?![a-z])"), listOf("trừ", "tru")),
        KeywordRule(Direction.OUT, Regex("(?<![a-z])chi(?![a-z])"), listOf("chi")),
        KeywordRule(Direction.OUT, Regex("(?<![a-z])rut(?![a-z])"), listOf("rút", "rut")),
        KeywordRule(Direction.OUT, Regex("(?<![a-z])mua(?![a-z])"), listOf("mua")),
        KeywordRule(Direction.OUT, Regex("(?<![a-z])debit(?![a-z])"), listOf("debit")),
    )

    fun parse(content: NotificationContent): ParsedTransaction? {
        val raw = content.combinedText()
        if (raw.isBlank()) return null
        val rawLower = raw.lowercase()
        val normalized = TextNormalizer.normalize(raw)

        val balance = findBalance(normalized)
        val searchText = if (balance == null) {
            normalized
        } else {
            StringBuilder(normalized).apply {
                for (index in balance.range) setCharAt(index, ' ')
            }.toString()
        }

        val hits = findKeywordHits(searchText, rawLower)
        val tokens = findAmountTokens(searchText)
        val resolved = resolve(tokens, hits) ?: return null

        return ParsedTransaction(
            amountVnd = resolved.value,
            direction = resolved.direction,
            balanceVnd = balance?.value,
        )
    }

    private fun findBalance(normalized: String): BalanceResult? {
        for (match in BALANCE_REGEX.findAll(normalized)) {
            val before = normalized.substring(0, match.range.first)
            if (BALANCE_FLUCTUATION_PREFIX.containsMatchIn(before)) continue
            val value = Money.parseVnd(match.groupValues[1]) ?: continue
            return BalanceResult(match.range, value)
        }
        return null
    }

    private fun findKeywordHits(searchText: String, rawLower: String): List<KeywordHit> {
        val hits = ArrayList<KeywordHit>()
        for (rule in KEYWORD_RULES) {
            if (rule.rawForms.none { rawLower.contains(it) }) continue
            for (match in rule.regex.findAll(searchText)) {
                hits.add(KeywordHit(rule.direction, match.range.first, match.range.last + 1))
            }
        }
        hits.sortWith(compareBy<KeywordHit> { it.start }.thenByDescending { it.end - it.start })
        val resolved = ArrayList<KeywordHit>()
        for (hit in hits) {
            if (resolved.any { hit.start < it.end && it.start < hit.end }) continue
            resolved.add(hit)
        }
        return resolved
    }

    private fun findAmountTokens(searchText: String): List<AmountToken> {
        val tokens = ArrayList<AmountToken>()
        for (match in AMOUNT_REGEX.findAll(searchText)) {
            val sign = match.groupValues[1].firstOrNull()
            val hasCurrency = match.groupValues[3].isNotEmpty()
            if (!hasCurrency && sign == null) continue
            val value = Money.parseVnd(match.groupValues[2]) ?: continue
            val absValue = if (value < 0) -value else value
            if (absValue <= 0) continue
            tokens.add(AmountToken(absValue, match.range.first, match.range.last + 1, sign))
        }
        return tokens
    }

    private fun resolve(tokens: List<AmountToken>, hits: List<KeywordHit>): ResolvedAmount? {
        if (tokens.isEmpty()) return null
        val directed = tokens.mapNotNull { token ->
            val direction = directionFor(token, hits) ?: return@mapNotNull null
            token to direction
        }
        if (directed.isEmpty()) return null
        val signed = directed.filter { it.first.sign != null }
        val pool = if (signed.isNotEmpty()) signed else directed
        val distinct = pool.map { (token, direction) -> token.value to direction }.distinct()
        if (distinct.size != 1) return null
        val (value, direction) = distinct.first()
        return ResolvedAmount(value, direction)
    }

    private fun directionFor(token: AmountToken, hits: List<KeywordHit>): Direction? {
        when (token.sign) {
            '+' -> return Direction.IN
            '-' -> return Direction.OUT
            else -> Unit
        }
        val preceding = hits.filter { it.end <= token.start }.maxByOrNull { it.end }
        val following = hits.filter { it.start >= token.end }.minByOrNull { it.start }
        val precedingDistance = preceding?.let { token.start - it.end }
        val followingDistance = following?.let { it.start - token.end }
        val precedingValid = precedingDistance != null && precedingDistance <= PRECEDING_KEYWORD_WINDOW
        val followingValid = followingDistance != null && followingDistance <= FOLLOWING_KEYWORD_WINDOW
        if (!precedingValid && !followingValid) return null
        if (precedingValid && followingValid) {
            val pre = preceding!!
            val post = following!!
            if (pre.direction == post.direction) return pre.direction
            return when {
                precedingDistance!! < followingDistance!! -> pre.direction
                followingDistance < precedingDistance -> post.direction
                else -> null
            }
        }
        return if (precedingValid) preceding!!.direction else following!!.direction
    }
}
