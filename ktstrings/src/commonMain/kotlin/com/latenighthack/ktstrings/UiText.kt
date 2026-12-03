package com.latenighthack.ktstrings

/** Presentation values retain arguments until the current locale is resolved. */
sealed interface UiText

data class LiteralText(
    val text: String,
) : UiText

abstract class LocalMessage(
    val namespace: String,
    val id: String,
) : UiText {
    abstract val arguments: Map<String, ArgumentValue>
}

sealed interface ArgumentValue {
    data class StringValue(
        val value: String,
    ) : ArgumentValue

    data class IntValue(
        val value: Int,
    ) : ArgumentValue

    /** Transport adapters may retain a JSON/protobuf numeric value for strict validation. */
    data class NumberValue(
        val value: Double,
    ) : ArgumentValue

    data object InvalidValue : ArgumentValue
}

sealed interface ServerText

data class ServerLiteral(
    val text: String,
) : ServerText

class ServerMessage(
    val namespace: String,
    val id: String,
    arguments: Map<String, ArgumentValue>,
    val fallbackText: String? = null,
) : ServerText {
    val arguments: Map<String, ArgumentValue> = arguments.toMap()
}

enum class DecodeError {
    UNKNOWN_NAMESPACE,
    UNKNOWN_ID,
    ARGUMENT_NAMES,
    ARGUMENT_TYPE,
    INTEGER_RANGE,
    PLURAL_QUANTITY,
}

data class DecodeDiagnostic(
    val code: DecodeError,
    val namespace: String,
    val id: String,
)

fun interface DiagnosticSink {
    fun report(diagnostic: DecodeDiagnostic)
}

class DecodeFailure(
    val code: DecodeError,
) : IllegalArgumentException(code.name)

abstract class ServerDecoder(
    private val namespace: String,
) {
    protected abstract fun decodeKnown(reference: ServerMessage): LocalMessage

    fun decode(
        value: ServerText,
        genericFallback: UiText,
        diagnostics: DiagnosticSink? = null,
    ): UiText {
        if (value is ServerLiteral) return LiteralText(value.text)

        value as ServerMessage

        return try {
            if (value.namespace != namespace) throw DecodeFailure(DecodeError.UNKNOWN_NAMESPACE)

            decodeKnown(value)
        } catch (failure: DecodeFailure) {
            diagnostics?.report(DecodeDiagnostic(failure.code, value.namespace, value.id))
            value.fallbackText?.let(::LiteralText) ?: genericFallback
        }
    }
}

object DecoderValidation {
    fun names(
        reference: ServerMessage,
        expected: Set<String>,
    ) {
        if (reference.arguments.keys != expected) throw DecodeFailure(DecodeError.ARGUMENT_NAMES)
    }

    fun string(
        reference: ServerMessage,
        name: String,
    ): String = (reference.arguments[name] as? ArgumentValue.StringValue)?.value ?: throw DecodeFailure(DecodeError.ARGUMENT_TYPE)

    fun integer(
        reference: ServerMessage,
        name: String,
        plural: Boolean = false,
    ): Int {
        val value =
            when (val argument = reference.arguments[name]) {
                is ArgumentValue.IntValue -> {
                    argument.value
                }

                is ArgumentValue.NumberValue -> {
                    val number = argument.value
                    if (!number.isFinite() || number < Int.MIN_VALUE.toDouble() || number > Int.MAX_VALUE.toDouble() ||
                        number % 1.0 != 0.0
                    ) {
                        throw DecodeFailure(DecodeError.INTEGER_RANGE)
                    }

                    number.toInt()
                }

                else -> {
                    throw DecodeFailure(DecodeError.ARGUMENT_TYPE)
                }
            }
        if (plural && value < 0) throw DecodeFailure(DecodeError.PLURAL_QUANTITY)

        return value
    }
}

/**
 * Availability selection is whole-message; platform engines use this selected language.
 *
 * This is a pure string algorithm ("Locale matching" in docs/catalogs.md) that the C++, C# and JavaScript resolvers
 * repeat exactly, so no platform locale API may be used here. A preference is trimmed of ASCII whitespace, `_` becomes
 * `-`, a malformed tag matches nothing, everything from the first single-character subtag is dropped, and the rest is
 * compared case-insensitively with deprecated language codes rewritten, removing trailing subtags until it matches.
 * The result is always the catalog's own tag.
 */
object LocaleSelection {
    fun select(
        requestedLocale: String,
        availableLocales: List<String>,
        sourceLocale: String,
    ): String = match(requestedLocale, index(availableLocales)) ?: sourceLocale

    /**
     * Picks the first preference (in order) that matches an available locale after truncation;
     * falls back to [sourceLocale] when none do. A single preference equals [select] for that locale.
     */
    fun select(
        preferences: List<String>,
        availableLocales: List<String>,
        sourceLocale: String,
    ): String {
        val available = index(availableLocales)

        return preferences.firstNotNullOfOrNull { match(it, available) } ?: sourceLocale
    }

    private val deprecatedLanguages = mapOf("iw" to "he", "in" to "id", "ji" to "yi", "jw" to "jv", "mo" to "ro")

    /** Catalog tags by comparison key. If two spellings share a key, the current language code wins. */
    private fun index(availableLocales: List<String>): Map<String, String> {
        val result = HashMap<String, String>()
        for (locale in availableLocales) {
            val lower = locale.lowercase()
            val key = modernize(lower)
            if (lower == key || result[key]?.lowercase() != key) result[key] = locale
        }

        return result
    }

    private fun modernize(lowercaseTag: String): String {
        val language = lowercaseTag.substringBefore('-')
        val current = deprecatedLanguages[language] ?: return lowercaseTag

        return current + lowercaseTag.substring(language.length)
    }

    private fun match(
        preference: String,
        available: Map<String, String>,
    ): String? {
        var candidate = normalize(preference) ?: return null
        while (candidate.isNotEmpty()) {
            available[candidate]?.let { return it }
            candidate = candidate.substringBeforeLast('-', "")
        }

        return null
    }

    /** The comparison key of a preference, or null when it is malformed. */
    private fun normalize(preference: String): String? {
        val parts = preference.trim { it == ' ' || it in '\t'..'\r' }.replace('_', '-').split('-')
        val language = parts.first()
        if (language.length !in 2..8 || language.length == 4 || !language.all(::isAsciiLetter)) return null
        if (!parts.all { part -> part.length in 1..8 && part.all { isAsciiLetter(it) || it in '0'..'9' } }) return null
        // Extension/private-use tags do not identify a separate catalog language.
        val extension = parts.indexOfFirst { it.length == 1 }
        val kept = if (extension < 0) parts else parts.subList(0, extension)

        return modernize(kept.joinToString("-").lowercase())
    }

    private fun isAsciiLetter(character: Char): Boolean = character in 'a'..'z' || character in 'A'..'Z'
}
