package com.latenighthack.ktstrings.compiler.windows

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
 * Mapping from a ktstrings logical key (`<namespace>.<id>` or `<namespace>.<id>_<category>`) to the
 * name of the `.resw` `<data>` element, and to the path used to look it up at runtime.
 *
 * ## Why not use the logical key as-is
 *
 * MRT Core treats `.` in a `.resw` name as a property path (`Button1.Content` for `x:Uid`) and the
 * PRI resource map exposes it as `/` (`Button1/Content`); see
 * [Localize strings in your UI and app package manifest](https://learn.microsoft.com/windows/apps/windows-app-sdk/mrtcore/localize-strings)
 * and [Resource Management System](https://learn.microsoft.com/windows/uwp/app-resources/).
 * That would make message `a` and message `a.b` a leaf and a subtree with the same name, so
 * dots are not used in generated names at all.
 *
 * Resource names are also matched case-insensitively by MRT (qualifier and name comparisons are
 * case-insensitive), so the mapping must stay injective after lower-casing. Case-insensitivity is
 * assumed rather than verified here; the mapping is safe whether or not it holds.
 *
 * ## Mapping
 *
 * The result only contains `[a-z0-9_]`, so makepri, MRT and XAML accept it without any path or
 * property interpretation. Each character of the logical key maps as follows:
 *
 * | character | output |
 * | --- | --- |
 * | `a-z`, `0-9` | itself |
 * | `A-Z` | `_` + lowercase letter |
 * | `_` | `__` |
 * | `.` | `_0` |
 *
 * `_` always starts an escape whose second character is `_`, `0` or a lowercase letter, so the
 * mapping is decodable and therefore injective, including case-insensitively. Example:
 * `checkout.itemCount_one` becomes `checkout_0item_count__one`.
 *
 * ## Runtime lookup
 *
 * `.resw` files named `Resources.resw` are mounted under the `Resources` subtree of the main
 * resource map, so C# reads
 * `ResourceManager.MainResourceMap.GetSubtree("Resources").GetValue(name, context)`
 * (equivalently `MainResourceMap.GetValue(lookupPath(key), context)`), with `context.Language`
 * set to the locale chosen by Kotlin. Nothing is looked up with a `/` in `name`.
 *
 * Unverified: makepri has not been run on the output in this repository's JVM tests; Windows CI does that.
 */
object WindowsNames {
    const val SUBTREE = "Resources"

    fun resourceName(key: String): String =
        buildString {
            for (c in key) {
                when (c) {
                    in 'a'..'z', in '0'..'9' -> append(c)
                    in 'A'..'Z' -> append('_').append(c.lowercaseChar())
                    '_' -> append("__")
                    '.' -> append("_0")
                    else -> throw CatalogException("WINDOWS_KEY", "Unsupported character '$c' in resource key '$key'")
                }
            }
        }

    /** Path below the main resource map root; use with `MainResourceMap.GetValue`. */
    fun lookupPath(key: String): String = "$SUBTREE/${resourceName(key)}"
}

class WindowsEmitter : CatalogEmitter {
    override val name = "windows"

    override fun emit(
        catalog: CompiledCatalog,
        options: GenerationOptions,
        outputDirectory: Path,
    ) {
        val source = catalog.source
        val root = outputDirectory.resolve("windows")
        val namespace = source.namespace
        val allNames = linkedMapOf<String, String>()

        fun entries(locale: String): List<Pair<String, String>> {
            val out = mutableListOf<Pair<String, String>>()
            catalog.bodies(locale).toSortedMap().forEach { (id, body) ->
                val message = source.messages.getValue(id)
                when (body) {
                    is Body.Text -> {
                        out += "$namespace.$id" to format(body.tokens, message, locale)
                    }

                    is Body.Plural -> {
                        body.cases.toSortedMap().forEach { (category, tokens) ->
                            out += "$namespace.${id}_$category" to format(tokens, message, locale)
                        }
                    }
                }
            }
            return out
        }

        val files = catalog.locales.associateWith { entries(it) }
        files.values.flatten().forEach { (key, _) ->
            val resource = WindowsNames.resourceName(key)
            val existing = allNames.put(resource, key)
            if (existing != null && existing != key) {
                throw CatalogException("WINDOWS_NAME_COLLISION", "Resource keys '$existing' and '$key' both map to '$resource'")
            }
        }
        // Logical keys that differ only by the plural/text split (id `a` plural `one` vs id `a_one`) cannot be told apart.
        val logical = linkedMapOf<String, String>()
        source.messages.values.forEach { m ->
            val keys = (catalog.locales.flatMap { l -> pluralKeys(catalog.bodies(l)[m.id], namespace, m.id) }).distinct()
            keys.forEach { k ->
                val previous = logical.put(k, m.id)
                if (previous != null && previous != m.id) {
                    throw CatalogException("WINDOWS_KEY_COLLISION", "Messages '$previous' and '${m.id}' both produce key '$k'")
                }
            }
        }

        files.forEach { (locale, list) ->
            val directory = root.resolve("Strings").resolve(locale)
            Files.createDirectories(directory)
            val xml =
                buildString {
                    append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<root>\n")
                    append(RESHEADERS)
                    list.forEach { (key, value) ->
                        append("  <data name=\"${WindowsNames.resourceName(key)}\" xml:space=\"preserve\">\n")
                        append("    <value>${escapeXml(value, key, locale)}</value>\n  </data>\n")
                    }
                    append("</root>\n")
                }
            Files.writeString(directory.resolve("${options.windowsResourceFile}.resw"), xml)
        }

        val messages =
            source.messages.mapValues { (id, m) ->
                val keys =
                    catalog.locales
                        .flatMap { pluralKeys(catalog.bodies(it)[id], namespace, id) }
                        .distinct()
                        .sorted()
                mapOf(
                    "arguments" to m.arguments.map { mapOf("name" to it.name, "type" to it.type.name.lowercase()) },
                    "selector" to (m.body as? Body.Plural)?.selector,
                    "resources" to keys.associateWith { WindowsNames.resourceName(it) },
                )
            }
        Files.createDirectories(root)
        Files.writeString(
            root.resolve("ktstrings-windows.json"),
            json(
                mapOf(
                    "namespace" to namespace,
                    "sourceLocale" to source.sourceLocale,
                    "locales" to catalog.locales,
                    "resourceFile" to options.windowsResourceFile,
                    "messages" to messages,
                ),
            ) + "\n",
        )
        CSharpGenerator.emit(catalog, root)
    }

    private fun pluralKeys(
        body: Body?,
        namespace: String,
        id: String,
    ): List<String> =
        when (body) {
            null -> emptyList()
            is Body.Text -> listOf("$namespace.$id")
            is Body.Plural -> body.cases.keys.map { "$namespace.${id}_$it" }
        }

    private fun format(
        tokens: List<Token>,
        message: Message,
        locale: String,
    ): String =
        tokens.joinToString("") { token ->
            when (token) {
                is Token.Literal -> {
                    token.value.replace("{", "{{").replace("}", "}}")
                }

                is Token.Placeholder -> {
                    val index = message.arguments.indexOfFirst { it.name == token.name }
                    if (index <
                        0
                    ) {
                        throw CatalogException("WINDOWS_ARGUMENT", "Unknown argument '${token.name}' in '${message.id}' ($locale)")
                    }
                    "{$index}"
                }
            }
        }

    /** Escapes element text. Characters XML 1.0 cannot represent are rejected rather than encoded. */
    private fun escapeXml(
        value: String,
        key: String,
        locale: String,
    ): String {
        val out = StringBuilder()
        var i = 0
        while (i < value.length) {
            val cp = value.codePointAt(i)
            val valid =
                cp == 0x9 || cp == 0xA || cp == 0xD || cp in 0x20..0xD7FF || cp in 0xE000..0xFFFD || cp in 0x10000..0x10FFFF
            if (!valid) {
                throw CatalogException(
                    "WINDOWS_INVALID_XML_CHARACTER",
                    "Message '$key' ($locale) contains U+%04X, which XML 1.0 cannot represent".format(cp),
                )
            }
            when (cp) {
                '&'.code -> out.append("&amp;")
                '<'.code -> out.append("&lt;")
                '>'.code -> out.append("&gt;")
                0xD -> out.append("&#13;")
                else -> out.appendCodePoint(cp)
            }
            i += Character.charCount(cp)
        }
        return out.toString()
    }

    private companion object {
        val RESHEADERS =
            """
  <resheader name="resmimetype">
    <value>text/microsoft-resx</value>
  </resheader>
  <resheader name="version">
    <value>2.0</value>
  </resheader>
  <resheader name="reader">
    <value>System.Resources.ResXResourceReader, System.Windows.Forms, Version=4.0.0.0, Culture=neutral, PublicKeyToken=b77a5c561934e089</value>
  </resheader>
  <resheader name="writer">
    <value>System.Resources.ResXResourceWriter, System.Windows.Forms, Version=4.0.0.0, Culture=neutral, PublicKeyToken=b77a5c561934e089</value>
  </resheader>

""".trimStart('\n')
    }
}
