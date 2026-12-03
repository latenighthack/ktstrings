package com.latenighthack.ktstrings.compiler.qt

import com.latenighthack.ktstrings.compiler.Body
import com.latenighthack.ktstrings.compiler.CatalogEmitter
import com.latenighthack.ktstrings.compiler.CatalogException
import com.latenighthack.ktstrings.compiler.CompiledCatalog
import com.latenighthack.ktstrings.compiler.GenerationOptions
import com.latenighthack.ktstrings.compiler.Message
import com.latenighthack.ktstrings.compiler.Token
import com.latenighthack.ktstrings.compiler.react.json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Emits Qt Linguist `.ts` files, one per catalog locale (source locale included), plus a small
 * `ktstrings-qt.json` manifest, under `<output>/qt/`.
 *
 * Layout and conventions:
 * - File `<namespace>_<locale>.ts`, where `<locale>` is the catalog BCP 47 tag (`en-GB`). The `language`
 *   and `sourcelanguage` attributes use Qt form (`en_GB`).
 * - A single context named [CONTEXT] (`ktstrings`) holds every message. Lookup is by id, so the context
 *   does not take part in resolution; it is fixed only so the files stay stable and diffable.
 * - Message ids are `<namespace>.<id>` for text messages and `<namespace>.<id>_<category>` for plurals
 *   (lowercase CLDR keyword). Qt numerus forms are not used; the plural category is chosen in Kotlin.
 * - A locale file contains only the messages and categories that locale ships. Fallback between locales
 *   is decided in Kotlin, never by Qt.
 * - `<source>` carries the id itself, so a file compiled without `-idbased` still resolves by
 *   `translate("ktstrings", id)`. `lrelease -idbased` ignores the source text and stores the id.
 * - Placeholders: the argument at declaration index `i` is written `%{i+1}` (`%1`..`%99`). When a
 *   one-digit placeholder is followed by a literal digit it is written zero-padded (`%01`) so it cannot
 *   merge with that digit. A literal `%` is written `%%`. Note that `QString::arg` does not collapse
 *   `%%`, so resolvers must substitute in a single pass rather than chain `arg()` calls.
 * - `<output>/qt/generated/` holds the C++ catalog and QML singleton ([CppCatalogGenerator]); `<output>/qt/runtime/`
 *   holds the resolver sources (`CMakeLists.txt` and `src/ktstrings/`) copied from the compiler jar.
 * - Text is UTF-8 XML. Characters that XML 1.0 cannot represent (most C0 controls, U+FFFE/U+FFFF, lone
 *   surrogates) are rejected with a [CatalogException]; carriage returns are written as `&#13;`.
 */
class QtEmitter(
    /** The `<context>` name written to every `.ts`: [CONTEXT] (default) or the catalog namespace. */
    private val context: String = CONTEXT,
) : CatalogEmitter {
    override val name = "qt"

    override fun emit(
        catalog: CompiledCatalog,
        options: GenerationOptions,
        outputDirectory: Path,
    ) {
        val source = catalog.source
        val root = outputDirectory.resolve("qt")
        Files.createDirectories(root)
        source.messages.values.forEach {
            if (it.arguments.size > MAX_ARGUMENTS) {
                throw CatalogException("QT_TOO_MANY_ARGUMENTS", "Message '${it.id}' has more than $MAX_ARGUMENTS arguments")
            }
        }

        catalog.locales.forEach { locale ->
            val bodies = catalog.bodies(locale)
            val out = StringBuilder()
            out.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<!DOCTYPE TS>\n")
            out.append("<TS version=\"2.1\" language=\"${qtLanguage(locale)}\" sourcelanguage=\"${qtLanguage(source.sourceLocale)}\">\n")
            out.append("<context>\n<name>$context</name>\n")
            source.messages.forEach { (id, message) ->
                val body = bodies[id] ?: return@forEach
                when (body) {
                    is Body.Text -> {
                        out.append(entry("${source.namespace}.$id", body.tokens, message, locale))
                    }

                    is Body.Plural -> {
                        body.cases.entries
                            .sortedBy { categoryOrder(it.key) }
                            .forEach { (category, tokens) ->
                                out.append(entry("${source.namespace}.${id}_$category", tokens, message, locale))
                            }
                    }
                }
            }
            out.append("</context>\n</TS>\n")
            Files.writeString(root.resolve("${source.namespace}_$locale.ts"), out.toString())
        }

        val manifest =
            mapOf(
                "namespace" to source.namespace,
                "sourceLocale" to source.sourceLocale,
                "context" to context,
                "locales" to catalog.locales,
                "messages" to
                    source.messages.mapValues { (_, m) ->
                        mapOf(
                            "arguments" to m.arguments.map { mapOf("name" to it.name, "type" to it.type.name.lowercase()) },
                            "selector" to (m.body as? Body.Plural)?.selector,
                        )
                    },
            )
        Files.writeString(root.resolve("ktstrings-qt.json"), json(manifest) + "\n")

        CppCatalogGenerator(catalog).generate(root.resolve("generated"))
        copyRuntime(root.resolve("runtime"))
    }

    /** Copies the C++ resolver sources (packaged from `ktstrings-qt/` as jar resources) to [directory]. */
    private fun copyRuntime(directory: Path) {
        val loader = QtEmitter::class.java.classLoader
        val index =
            loader.getResourceAsStream("$RUNTIME_RESOURCE/files.txt")?.bufferedReader()?.readLines()
                ?: throw CatalogException("QT_RUNTIME_MISSING", "The C++ resolver sources are not packaged in this compiler build")
        index.filter { it.isNotBlank() }.forEach { relative ->
            val target = directory.resolve(relative)
            Files.createDirectories(target.parent)
            (loader.getResourceAsStream("$RUNTIME_RESOURCE/$relative") ?: throw CatalogException("QT_RUNTIME_MISSING", relative)).use {
                Files.copy(it, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    private fun entry(
        key: String,
        tokens: List<Token>,
        message: Message,
        locale: String,
    ): String {
        val k = xml(key, key, locale)
        return "<message id=\"$k\"><source>$k</source><translation>${xml(format(tokens, message), key, locale)}</translation></message>\n"
    }

    private fun format(
        tokens: List<Token>,
        message: Message,
    ): String {
        val sb = StringBuilder()
        tokens.forEachIndexed { i, token ->
            when (token) {
                is Token.Literal -> {
                    sb.append(token.value.replace("%", "%%"))
                }

                is Token.Placeholder -> {
                    val index = message.arguments.indexOfFirst { it.name == token.name } + 1
                    require(index > 0) { "Unknown placeholder '${token.name}' in '${message.id}'" }
                    val nextIsDigit = (tokens.getOrNull(i + 1) as? Token.Literal)?.value?.firstOrNull()?.let { it in '0'..'9' } == true
                    sb.append('%').append(if (nextIsDigit && index < 10) "0$index" else "$index")
                }
            }
        }
        return sb.toString()
    }

    private fun xml(
        text: String,
        key: String,
        locale: String,
    ): String {
        val sb = StringBuilder()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            when {
                cp == '&'.code -> {
                    sb.append("&amp;")
                }

                cp == '<'.code -> {
                    sb.append("&lt;")
                }

                cp == '>'.code -> {
                    sb.append("&gt;")
                }

                cp == '"'.code -> {
                    sb.append("&quot;")
                }

                cp == '\''.code -> {
                    sb.append("&apos;")
                }

                cp == '\r'.code -> {
                    sb.append("&#13;")
                }

                cp == 9 || cp == 10 || cp in 0x20..0xD7FF || cp in 0xE000..0xFFFD || cp in 0x10000..0x10FFFF -> {
                    sb.appendCodePoint(cp)
                }

                else -> {
                    throw CatalogException(
                        "QT_INVALID_XML_CHARACTER",
                        "Message '$key' in locale '$locale' contains U+%04X, which XML 1.0 cannot represent".format(cp),
                    )
                }
            }
        }
        return sb.toString()
    }

    private fun qtLanguage(locale: String) = locale.replace('-', '_')

    private fun categoryOrder(category: String) = CATEGORIES.indexOf(category).let { if (it < 0) CATEGORIES.size else it }

    companion object {
        const val CONTEXT = "ktstrings"
        private const val RUNTIME_RESOURCE = "ktstrings-qt"
        private const val MAX_ARGUMENTS = 99
        private val CATEGORIES = listOf("zero", "one", "two", "few", "many", "other")
    }
}
