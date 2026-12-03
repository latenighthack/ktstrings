package com.latenighthack.ktstrings.compiler.plural

/** Renders plural rules as private Kotlin functions `(n: Int) -> PluralCategory` using only Int arithmetic. */
object KotlinPluralRenderer : PluralRenderer {
    override fun renderFunction(
        name: String,
        rules: PluralRuleSet,
    ): String =
        buildString {
            appendLine("    private fun $name(n: Int): PluralCategory {")
            for (case in rules.cases) {
                if (case.condition == PluralCondition.Constant(true)) {
                    appendLine("        return PluralCategory.${case.category.name}")
                    appendLine("    }")
                    return@buildString
                }
                appendLine("        if (${expression(case.condition)}) return PluralCategory.${case.category.name}")
            }
            appendLine("        return PluralCategory.OTHER")
            appendLine("    }")
        }

    /** The Kotlin Boolean expression for [condition] over an `Int` named `n`. */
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
        require(value in 0..Int.MAX_VALUE) { "Plural constant $value does not fit in Int" }
        return value.toInt()
    }

    private fun relation(relation: PluralCondition.Relation): String {
        val subject = relation.modulus?.let { "n % ${int(it)}" } ?: "n"
        val parts =
            relation.ranges.map {
                if (it.first == it.last) "$subject == ${int(it.first)}" else "$subject in ${int(it.first)}..${int(it.last)}"
            }
        return when {
            !relation.negated -> parts.joinToString(" || ")
            parts.size == 1 && relation.ranges[0].let { it.first == it.last } -> "$subject != ${int(relation.ranges[0].first)}"
            parts.size == 1 -> "$subject !in ${int(relation.ranges[0].first)}..${int(relation.ranges[0].last)}"
            else -> "!(${parts.joinToString(" || ")})"
        }
    }
}
