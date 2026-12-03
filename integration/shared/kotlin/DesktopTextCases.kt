package com.example.desktopproof

import com.latenighthack.ktstrings.ArgumentValue
import com.latenighthack.ktstrings.DesktopText
import com.latenighthack.ktstrings.LiteralText
import com.latenighthack.ktstrings.UiText
import com.latenighthack.ktstrings.toDesktopText
import java.io.File
import kotlin.system.exitProcess

// Reads integration/shared/cases.json, builds each message with the generated Kotlin API, checks the locale and key
// that Kotlin chooses against the case, and writes the DesktopText values for the Qt and WinUI hosts to resolve.
// usage: <cases.json> <desktop-text.json>

private class Json(
    private val text: String,
) {
    private var index = 0

    fun parse(): Any? = value().also { skip().also { check(index == text.length) { "Trailing JSON at $index" } } }

    private fun skip() {
        while (index < text.length && text[index].isWhitespace()) index++
    }

    private fun value(): Any? {
        skip()
        return when (val c = text[index]) {
            '{' -> {
                index++
                val map = LinkedHashMap<String, Any?>()
                skip()
                if (text[index] == '}') {
                    index++
                    return map
                }
                while (true) {
                    skip()
                    val key = string()
                    skip()
                    check(text[index++] == ':')
                    map[key] = value()
                    skip()
                    when (text[index++]) {
                        ',' -> continue
                        '}' -> return map
                        else -> error("Bad object at $index")
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                map
            }

            '[' -> {
                index++
                val list = ArrayList<Any?>()
                skip()
                if (text[index] == ']') {
                    index++
                    return list
                }
                while (true) {
                    list += value()
                    skip()
                    when (text[index++]) {
                        ',' -> continue
                        ']' -> return list
                        else -> error("Bad array at $index")
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                list
            }

            '"' -> {
                string()
            }

            't' -> {
                index += 4
                true
            }

            'f' -> {
                index += 5
                false
            }

            'n' -> {
                index += 4
                null
            }

            else -> {
                check(c == '-' || c.isDigit()) { "Unexpected '$c' at $index" }
                val start = index
                while (index < text.length && (text[index] == '-' || text[index].isDigit())) index++
                text.substring(start, index).toLong()
            }
        }
    }

    private fun string(): String {
        check(text[index++] == '"')
        val out = StringBuilder()
        while (true) {
            val c = text[index++]
            when (c) {
                '"' -> {
                    return out.toString()
                }

                '\\' -> {
                    when (val e = text[index++]) {
                        'n' -> {
                            out.append('\n')
                        }

                        't' -> {
                            out.append('\t')
                        }

                        'r' -> {
                            out.append('\r')
                        }

                        'b' -> {
                            out.append('\b')
                        }

                        'f' -> {
                            out.append('\u000c')
                        }

                        'u' -> {
                            out.append(text.substring(index, index + 4).toInt(16).toChar())
                            index += 4
                        }

                        else -> {
                            out.append(e)
                        }
                    }
                }

                else -> {
                    out.append(c)
                }
            }
        }
    }
}

private fun quote(value: String): String {
    val out = StringBuilder("\"")
    for (c in value) {
        when {
            c == '"' -> out.append("\\\"")
            c == '\\' -> out.append("\\\\")
            c == '\n' -> out.append("\\n")
            c.code < 0x20 -> out.append("\\u%04x".format(c.code))
            else -> out.append(c)
        }
    }
    return out.append('"').toString()
}

private fun message(
    name: String,
    arguments: List<Any?>,
): UiText =
    when (name) {
        "welcome" -> Messages.welcome(arguments[0] as String)
        "items.count" -> Messages.itemsCount((arguments[0] as Long).toInt())
        "reordered" -> Messages.reordered(arguments[0] as String, (arguments[1] as Long).toInt())
        "literal" -> Messages.literal()
        "\$literalText" -> LiteralText(arguments[0] as String)
        else -> error("Unknown message $name")
    }

fun main(args: Array<String>) {
    val root = Json(File(args[0]).readText()).parse() as Map<*, *>
    val entries = ArrayList<String>()
    var failures = 0
    for (case in root["cases"] as List<*>) {
        case as Map<*, *>
        val id = case["id"] as String
        val arguments = case["arguments"] as List<*>
        val resolved = message(case["message"] as String, arguments).toDesktopText((case["preferences"] as List<*>).map { it as String })
        val line =
            when (resolved) {
                is DesktopText.Literal -> {
                    if (case["kind"] != "literal") {
                        failures++
                        System.err.println("$id: expected a resource, got a literal")
                    }
                    "{\"id\":${quote(id)},\"kind\":\"literal\",\"text\":${quote(resolved.text)}}"
                }

                is DesktopText.Resource -> {
                    if (resolved.key != case["key"] || resolved.locale != case["locale"]) {
                        failures++
                        System.err.println(
                            "$id: Kotlin chose ${resolved.key} in ${resolved.locale}, expected ${case["key"]} in ${case["locale"]}",
                        )
                    }
                    val values =
                        resolved.arguments.joinToString(",") {
                            when (it) {
                                is ArgumentValue.StringValue -> quote(it.value)
                                is ArgumentValue.IntValue -> it.value.toString()
                                else -> error("Unsupported argument $it")
                            }
                        }
                    "{\"id\":${quote(
                        id,
                    )},\"kind\":\"resource\",\"key\":${quote(resolved.key)},\"locale\":${quote(resolved.locale)},\"arguments\":[$values]}"
                }
            }
        entries += line
    }
    File(args[1]).apply { parentFile?.mkdirs() }.writeText("[\n" + entries.joinToString(",\n") + "\n]\n")
    println("Wrote ${entries.size} DesktopText values to ${args[1]}")
    if (failures > 0) exitProcess(1)
}
