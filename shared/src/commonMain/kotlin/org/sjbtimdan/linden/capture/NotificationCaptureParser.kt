package org.sjbtimdan.linden.capture

import org.sjbtimdan.linden.model.AppLanguage
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.EntryType
import org.sjbtimdan.linden.ui.entry.parseAmount

/** Outcome of parsing a notification: a capture, or the reason it was skipped. */
internal sealed interface ParseResult {
    data class Parsed(val capture: ParsedCapture) : ParseResult
    data class Skipped(val reason: String) : ParseResult
}

/**
 * Parses a payment notification into a [ParsedCapture], or null when the text
 * is not a payment. Deliberately conservative — everything accepted here is
 * still confirmed by the user before an entry is written:
 *
 * - a currency marker (code like CHF/EUR, or a symbol) must sit next to a
 *   parseable amount; OTP codes and most non-payment noise carry no currency;
 * - OTP and declined/failed wording drops the notification outright;
 * - only the first currency-marked amount is used;
 * - the amount is returned positive and the direction (sign or credited
 *   wording) is carried by [ParsedCapture.type], defaulting to an expense.
 *
 * [searchText] is the text [captureSearchText] extracts; a caller that
 * retained it on the capture passes it in rather than recomputing it.
 */
internal fun parseCaptureText(searchText: String, notification: CaptureNotification): ParsedCapture? =
    (parseCapture(searchText, notification) as? ParseResult.Parsed)?.capture

/** [parseCaptureText], but reports why a non-payment was skipped so the caller can log it. */
internal fun parseCapture(searchText: String, notification: CaptureNotification): ParseResult {
    if (searchText.isEmpty()) return ParseResult.Skipped("empty text")
    val body = notification.bigText?.takeIf { it.isNotBlank() }
        ?: notification.text?.takeIf { it.isNotBlank() }
    val lower = searchText.lowercase()
    if (OTP_KEYWORDS.containsAnyWord(lower)) return ParseResult.Skipped("otp")
    if (DECLINED_KEYWORDS.containsAnyWord(lower)) return ParseResult.Skipped("declined")

    val match = amountMatches(searchText).firstOrNull() ?: return ParseResult.Skipped("no amount")
    val description = (body ?: notification.title.orEmpty())
        .replace('\n', ' ')
        .trim()
        .take(DESCRIPTION_MAX_LENGTH)
    return ParseResult.Parsed(
        ParsedCapture(
            amountMinor = match.amountMinor,
            currency = match.currency,
            description = description,
            type = direction(match.sign, lower),
        ),
    )
}

/**
 * The text an amount is parsed from: title, short text, expanded text and
 * subtext joined on one line. Both the short and expanded text are searched, so
 * an amount in either field is found.
 */
internal fun captureSearchText(notification: CaptureNotification): String =
    listOfNotNull(notification.title, notification.text, notification.bigText, notification.subText)
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .replace('\n', ' ')
        .trim()

private const val DESCRIPTION_MAX_LENGTH = 140

/** Every amount directly adjacent to a currency marker, in text order. */
internal fun amountMatches(text: String): List<AmountMatch> = markerMatches(text).mapNotNull { marker ->
    val decimalDigits = marker.currency?.decimalDigits ?: 2
    val amount = amountAfter(text, marker.start + marker.length, decimalDigits)
        ?: amountBefore(text, marker.start, decimalDigits)
        ?: return@mapNotNull null
    AmountMatch(amount.amountMinor, marker.currency, amount.sign)
}

/** The amount match at [index], or null when the text has fewer matches. */
internal fun amountAt(text: String, index: Int): AmountMatch? = amountMatches(text).getOrNull(index)

/** The index of the first amount match equal to [amountMinor], or null when none is. */
internal fun amountIndexFor(text: String, amountMinor: Long): Int? =
    amountMatches(text).indexOfFirst { it.amountMinor == amountMinor }.takeIf { it >= 0 }

private data class MarkerMatch(val start: Int, val length: Int, val currency: Currency?)

/**
 * Every currency marker in the text, in order of appearance. Overlapping
 * matches are resolved longest-first, so "CN¥24.50" reads as CNY rather than
 * matching the "¥" inside it.
 */
private fun markerMatches(text: String): List<MarkerMatch> {
    val candidates = mutableListOf<MarkerMatch>()
    for (currency in Currency.entries) {
        val code = currency.name
        var index = text.indexOf(code, ignoreCase = true)
        while (index >= 0) {
            if (isCodeBoundary(text, index, code.length)) {
                candidates += MarkerMatch(index, code.length, currency)
            }
            index = text.indexOf(code, index + 1, ignoreCase = true)
        }
    }
    for ((symbol, currency) in CURRENCY_SYMBOLS) {
        var index = text.indexOf(symbol)
        while (index >= 0) {
            if (isSymbolBoundary(text, index, symbol)) {
                candidates += MarkerMatch(index, symbol.length, currency)
            }
            index = text.indexOf(symbol, index + 1)
        }
    }
    val accepted = mutableListOf<MarkerMatch>()
    for (candidate in candidates.sortedWith(compareBy({ it.start }, { -it.length }))) {
        val overlaps = accepted.any {
            candidate.start < it.start + it.length &&
                it.start < candidate.start + candidate.length
        }
        if (!overlaps) accepted += candidate
    }
    return accepted
}

private fun isCodeBoundary(text: String, index: Int, length: Int): Boolean =
    text.getOrNull(index - 1)?.isLetter() != true && text.getOrNull(index + length)?.isLetter() != true

private fun isSymbolBoundary(text: String, index: Int, symbol: String): Boolean {
    if (symbol.first().isLetter() && text.getOrNull(index - 1)?.isLetter() == true) return false
    if (symbol.last().isLetter() && text.getOrNull(index + symbol.length)?.isLetter() == true) return false
    return true
}

private data class TokenAmount(val amountMinor: Long, val sign: Char?)

internal data class AmountMatch(val amountMinor: Long, val currency: Currency?, val sign: Char?)

/**
 * The number right after a marker, allowing a small gap and a sign. The token
 * charset excludes the regular space so a following number or word cannot be
 * swallowed; NBSP/NNBSP grouping (used by French-style formatting) is kept.
 * Digits are any Unicode decimal digit (`\p{Nd}`) and the Arabic decimal/grouping
 * separators are accepted, matching [parseAmount].
 */
private val AMOUNT_AFTER = Regex(
    "^[\\s\\u00A0\\u202F]{0,3}([+\\-\\u2212]?\\s?\\p{Nd}[\\p{Nd}.,'\\u066B\\u066C\\u00A0\\u202F]*)",
)

/** Mirror of [AMOUNT_AFTER] for amounts that precede the marker ("24,50 €"). */
private val AMOUNT_BEFORE = Regex(
    "([+\\-\\u2212]?\\s?\\p{Nd}[\\p{Nd}.,'\\u066B\\u066C\\u00A0\\u202F]*)[\\s\\u00A0\\u202F]{0,3}$",
)

private const val TOKEN_TRAILING = " .,'\u066B\u066C\u00A0\u202F"

private fun amountAfter(text: String, from: Int, decimalDigits: Int): TokenAmount? {
    val window = text.substring(from)
    val raw = AMOUNT_AFTER.find(window)?.groupValues?.get(1) ?: return null
    return parseToken(raw, decimalDigits)
}

private fun amountBefore(text: String, markerStart: Int, decimalDigits: Int): TokenAmount? {
    val window = text.substring(0, markerStart)
    val raw = AMOUNT_BEFORE.find(window)?.groupValues?.get(1) ?: return null
    return parseToken(raw, decimalDigits)
}

private fun parseToken(raw: String, decimalDigits: Int): TokenAmount? {
    val token = raw.trimEnd { it in TOKEN_TRAILING }
    if (token.isEmpty()) return null
    val sign = token.first().takeIf { it == '+' || it == '-' || it == '\u2212' }
    val value = parseAmount(token, decimalDigits) ?: return null
    if (value == 0L) return null
    return TokenAmount(if (value < 0) -value else value, sign)
}

private fun direction(sign: Char?, lowerText: String): EntryType = when {
    sign == '-' || sign == '\u2212' -> EntryType.Expense
    sign == '+' -> EntryType.Income
    INCOME_KEYWORDS.containsAnyWord(lowerText) -> EntryType.Income
    else -> EntryType.Expense
}

/**
 * Unambiguous symbols, longest first so the overlap filter can prefer them.
 * "$" and "¥" are recognized but ambiguous (USD/HKD/SGD, JPY/CNY): they yield
 * a null currency, and the mapped account's currency applies at review time.
 */
private val CURRENCY_SYMBOLS: List<Pair<String, Currency?>> = listOf(
    "CN¥" to Currency.CNY,
    "HK$" to Currency.HKD,
    "S$" to Currency.SGD,
    "€" to Currency.EUR,
    "£" to Currency.GBP,
    "₹" to Currency.INR,
    "Rp" to Currency.IDR,
    "$" to null,
    "¥" to null,
)

/**
 * Keyword sets keyed by the app language they cover. The key records coverage
 * only: a notification's language is the bank app's, not the user's Linden
 * language, so every set is searched, never filtered. Every concrete
 * [AppLanguage] must appear in all three tables, which the parser test
 * enforces. These are substring matches, never tokenized words.
 */
private fun Map<AppLanguage, List<String>>.containsAnyWord(text: String): Boolean =
    values.any { words -> words.any { text.contains(it) } }

/** One-time-password wording: never captured, in every app language. */
internal val OTP_KEYWORDS: Map<AppLanguage, List<String>> = mapOf(
    AppLanguage.ENGLISH to listOf(
        "otp",
        "one-time",
        "one time",
        "2fa",
        "two-factor",
        "verification",
        "verify",
        "security code",
        "access code",
        "code is",
        "code:",
        "passcode",
    ),
    AppLanguage.GERMAN to listOf("authentifizierung", "bestätigungscode", "sicherheitscode", "verifizierung"),
    AppLanguage.FRENCH to listOf("vérification", "code secret", "code de sécurité"),
    AppLanguage.SPANISH to listOf(
        "código de verificación",
        "codigo de verificacion",
        "código de seguridad",
        "codigo de seguridad",
        "código otp",
        "codigo otp",
        "verificación",
        "verificacion",
        "clave dinámica",
        "clave dinamica",
        "clave de seguridad",
        "contraseña de un solo uso",
        "contrasena de un solo uso",
    ),
    AppLanguage.ITALIAN to listOf("codice di verifica", "codice otp", "codice di sicurezza"),
    AppLanguage.INDONESIAN to listOf("kode verifikasi", "kode otp", "kode keamanan"),
    AppLanguage.CHINESE_SIMPLIFIED to listOf("验证码", "动态密码", "认证码"),
    AppLanguage.CHINESE_TRADITIONAL_HK to listOf("驗證碼", "動態密碼", "認證碼"),
    AppLanguage.HINDI to listOf("सत्यापन", "सुरक्षा कोड", "ओटीपी"),
)

/** Declined/voided wording: a failed charge must never become an entry. */
internal val DECLINED_KEYWORDS: Map<AppLanguage, List<String>> = mapOf(
    AppLanguage.ENGLISH to listOf(
        "declined",
        "rejected",
        "not approved",
        "unsuccessful",
        "failed",
        "failure",
        "cancelled",
        "canceled",
        "voided",
    ),
    AppLanguage.GERMAN to listOf("abgelehnt", "fehlgeschlagen", "nicht genehmigt", "storniert"),
    AppLanguage.FRENCH to listOf("refusé", "refusée", "rejeté", "échoué", "annulé"),
    AppLanguage.SPANISH to listOf(
        "rechazado",
        "rechazada",
        "denegado",
        "denegada",
        "no aprobado",
        "no aprobada",
        "fallido",
        "fallida",
        "cancelado",
        "cancelada",
        "anulado",
        "anulada",
    ),
    AppLanguage.ITALIAN to listOf("rifiutato", "negato", "non riuscito", "annullato"),
    AppLanguage.INDONESIAN to listOf("ditolak", "gagal", "dibatalkan"),
    AppLanguage.CHINESE_SIMPLIFIED to listOf("失败", "已拒绝", "已取消"),
    AppLanguage.CHINESE_TRADITIONAL_HK to listOf("失敗", "已拒絕", "已取消"),
    AppLanguage.HINDI to listOf("अस्वीकृत", "विफल", "रद्द"),
)

/** Credited wording flips the default direction to income. */
internal val INCOME_KEYWORDS: Map<AppLanguage, List<String>> = mapOf(
    AppLanguage.ENGLISH to listOf("received", "credited", "refund", "refunded", "incoming", "deposit"),
    AppLanguage.GERMAN to listOf("gutschrift", "erstattung", "rückerstattung", "erhalten", "eingegangen"),
    AppLanguage.FRENCH to listOf("crédité", "reçu", "remboursement", "encaissé"),
    AppLanguage.SPANISH to listOf(
        "recibido",
        "recibida",
        "acreditado",
        "acreditada",
        "abonado",
        "abonada",
        "reembolso",
        "devolución",
        "devolucion",
        "depósito",
        "deposito",
        "ingreso",
    ),
    AppLanguage.ITALIAN to listOf("accreditato", "ricevuto", "rimborso"),
    AppLanguage.INDONESIAN to listOf("diterima", "dana masuk", "pengembalian"),
    AppLanguage.CHINESE_SIMPLIFIED to listOf("已到账", "退款", "收入", "收到"),
    AppLanguage.CHINESE_TRADITIONAL_HK to listOf("已到賬", "退款", "收入", "收到"),
    AppLanguage.HINDI to listOf("प्राप्त", "जमा", "वापसी"),
)
