package com.latenighthack.ktstrings.compiler.plural

import com.ibm.icu.text.PluralRules
import com.ibm.icu.util.ULocale

/**
 * Builds [PluralRuleSet]s from ICU4J's CLDR data.
 *
 * Operands are reduced for int32 counts: `n = i = |count|`, and `v w f t e c` are all 0.
 */
object PluralRuleParser {
    private val order = listOf("zero", "one", "two", "few", "many")

    /** Loads and reduces the cardinal rules ICU4J has for [locale] (a BCP 47 tag). */
    fun forLocale(locale: String): PluralRuleSet =
        fromRules(locale, PluralRules.forLocale(ULocale.forLanguageTag(locale), PluralRules.PluralType.CARDINAL))

    fun fromRules(
        locale: String,
        rules: PluralRules,
    ): PluralRuleSet {
        val cases = mutableListOf<PluralCase>()
        for (keyword in order) {
            if (keyword !in rules.keywords) continue
            val condition = reduce(parse(rules.getRules(keyword) ?: continue))
            if (condition == PluralCondition.Constant(false)) continue
            cases += PluralCase(CldrCategory.fromKeyword(keyword), condition)
            if (condition == PluralCondition.Constant(true)) break
        }
        return PluralRuleSet(locale, cases)
    }

    // Parse tree before folding: operand name is kept.
    private sealed interface Raw {
        data class Rel(
            val operand: Char,
            val modulus: Long?,
            val negated: Boolean,
            val ranges: List<LongRange>,
        ) : Raw

        data class Or(
            val items: List<Raw>,
        ) : Raw

        data class And(
            val items: List<Raw>,
        ) : Raw
    }

    private fun parse(text: String): Raw {
        val tokens = Regex("\\d+|\\.\\.|!=|=|%|,|[a-z]+").findAll(text.substringBefore('@')).map { it.value }.toList()
        var position = 0

        fun peek() = tokens.getOrNull(position)

        fun next() = tokens.getOrNull(position++) ?: throw IllegalArgumentException("Unexpected end of plural rule '$text'")

        fun number() = next().toLongOrNull() ?: throw IllegalArgumentException("Expected number in plural rule '$text'")

        fun relation(): Raw {
            val operand = next()
            require(operand.length == 1 && operand[0] in "nivwftec") { "Unknown operand '$operand' in '$text'" }
            var modulus: Long? = null
            if (peek() == "%") {
                next()
                modulus = number()
            }
            var negated = false
            when (val operator = next()) {
                "=" -> {}

                "!=" -> {
                    negated = true
                }

                "is" -> {
                    if (peek() == "not") {
                        next()
                        negated = true
                    }
                }

                "in", "within" -> {}

                "not" -> {
                    negated = true
                    next()
                }

                else -> {
                    throw IllegalArgumentException("Unknown operator '$operator' in '$text'")
                }
            }
            val ranges = mutableListOf<LongRange>()
            do {
                if (peek() == ",") next()
                val low = number()
                if (peek() == "..") {
                    next()
                    ranges += low..number()
                } else {
                    ranges += low..low
                }
            } while (peek() == ",")
            return Raw.Rel(operand[0], modulus, negated, ranges)
        }

        fun and(): Raw {
            val items = mutableListOf(relation())
            while (peek() == "and") {
                next()
                items += relation()
            }
            return if (items.size == 1) items[0] else Raw.And(items)
        }

        fun or(): Raw {
            val items = mutableListOf(and())
            while (peek() == "or") {
                next()
                items += and()
            }
            return if (items.size == 1) items[0] else Raw.Or(items)
        }
        val result = or()
        require(position == tokens.size) { "Trailing tokens in plural rule '$text'" }
        return result
    }

    private fun reduce(raw: Raw): PluralCondition =
        when (raw) {
            is Raw.Rel -> {
                if (raw.operand == 'n' || raw.operand == 'i') {
                    PluralCondition.Relation(raw.modulus, raw.negated, raw.ranges)
                } else {
                    // v, w, f, t, e, c are all zero.
                    val x = 0L
                    PluralCondition.Constant((raw.ranges.any { x in it }) != raw.negated)
                }
            }

            is Raw.Or -> {
                val items = raw.items.map(::reduce).filter { it != PluralCondition.Constant(false) }
                when {
                    items.any { it == PluralCondition.Constant(true) } -> PluralCondition.Constant(true)
                    items.isEmpty() -> PluralCondition.Constant(false)
                    items.size == 1 -> items[0]
                    else -> PluralCondition.Or(items)
                }
            }

            is Raw.And -> {
                val items = raw.items.map(::reduce).filter { it != PluralCondition.Constant(true) }
                when {
                    items.any { it == PluralCondition.Constant(false) } -> PluralCondition.Constant(false)
                    items.isEmpty() -> PluralCondition.Constant(true)
                    items.size == 1 -> items[0]
                    else -> PluralCondition.And(items)
                }
            }
        }
}
