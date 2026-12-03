package com.latenighthack.ktstrings.compiler.plural

/**
 * Renders plural rules as C++ functions `const char* name(int n)` returning the lowercase CLDR keyword,
 * using only `int` arithmetic. Counts are non-negative int32 (negatives are rejected before the call),
 * so `n % m` is never negative and `INT_MIN` cannot occur.
 */
object CppPluralRenderer : PluralRenderer {
    override fun renderFunction(
        name: String,
        rules: PluralRuleSet,
    ): String =
        buildString {
            appendLine("const char* $name([[maybe_unused]] int n) {")
            for (case in rules.cases) {
                if (case.condition == PluralCondition.Constant(true)) {
                    appendLine("    return \"${case.category.keyword}\";")
                    appendLine("}")
                    return@buildString
                }
                appendLine("    if (${expression(case.condition)}) return \"${case.category.keyword}\";")
            }
            appendLine("    return \"other\";")
            appendLine("}")
        }

    /** The C++ boolean expression for [condition] over an `int` named `n`. */
    fun expression(condition: PluralCondition): String =
        when (condition) {
            is PluralCondition.Constant -> condition.value.toString()
            is PluralCondition.Or -> condition.operands.joinToString(" || ") { wrap(it) }
            is PluralCondition.And -> condition.operands.joinToString(" && ") { wrap(it) }
            is PluralCondition.Relation -> relation(condition)
        }

    private fun wrap(condition: PluralCondition): String {
        val text = expression(condition)
        return if (" || " in text || " && " in text) "($text)" else text
    }

    private fun int(value: Long): Int {
        require(value in 0..Int.MAX_VALUE) { "Plural constant $value does not fit in int" }
        return value.toInt()
    }

    private fun relation(relation: PluralCondition.Relation): String {
        val subject = relation.modulus?.let { "n % ${int(it)}" } ?: "n"

        fun part(range: LongRange) =
            if (range.first == range.last) {
                "$subject == ${int(range.first)}"
            } else {
                "$subject >= ${int(range.first)} && $subject <= ${int(range.last)}"
            }

        val parts = relation.ranges.map { part(it) }
        val joined = parts.joinToString(" || ") { if (" && " in it) "($it)" else it }
        return when {
            !relation.negated -> joined
            relation.ranges.size == 1 && relation.ranges[0].let { it.first == it.last } -> "$subject != ${int(relation.ranges[0].first)}"
            else -> "!($joined)"
        }
    }
}
