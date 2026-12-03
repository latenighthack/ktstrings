package com.latenighthack.ktstrings

/** A resolved reference a desktop host (Qt or WinUI) can turn into a string by looking up [Resource.key] in [Resource.locale]. */
sealed interface DesktopText {
    data class Literal(
        val text: String,
    ) : DesktopText

    data class Resource(
        /** `<namespace>.<id>`, plus `_<category>` for plural messages. */
        val key: String,
        /** BCP 47 locale chosen by [LocaleSelection]; hosts must look the key up in exactly this locale. */
        val locale: String,
        /** Arguments in declaration order. */
        val arguments: List<ArgumentValue>,
    ) : DesktopText
}

/** Implemented by generated catalog messages when the catalog is generated with the `qt` or `windows` platform. */
interface DesktopEncodable {
    fun toDesktopText(preferences: List<String>): DesktopText
}

/**
 * Resolves this value for a desktop host. [preferences] is the user's ordered locale list.
 *
 * Local messages must come from a catalog generated with the `qt` or `windows` platform.
 */
fun UiText.toDesktopText(preferences: List<String>): DesktopText =
    when (this) {
        is LiteralText -> {
            DesktopText.Literal(text)
        }

        is DesktopEncodable -> {
            toDesktopText(preferences)
        }

        is LocalMessage -> {
            throw IllegalArgumentException(
                "Catalog '$namespace' was generated without the qt or windows platform; it cannot be encoded as DesktopText",
            )
        }
    }
