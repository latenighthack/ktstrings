package com.latenighthack.ktstrings.compiler.plural

/**
 * Renders plural rules as private static C# methods `string name(int n)` returning the CLDR keyword,
 * using only `int` comparisons and modulo. Members are indented for a class body (4 spaces).
 */
object CSharpPluralRenderer : PluralRenderer {
    override fun renderFunction(
        name: String,
        rules: PluralRuleSet,
    ): String =
        buildString {
            appendLine("    private static string $name(int n)")
            appendLine("    {")
            for (case in rules.cases) {
                if (case.condition == PluralCondition.Constant(true)) {
                    appendLine("        return \"${case.category.keyword}\";")
                    appendLine("    }")
                    return@buildString
                }
                appendLine("        if (${expression(case.condition)}) return \"${case.category.keyword}\";")
            }
            appendLine("        return \"other\";")
            appendLine("    }")
        }

    /** The C# Boolean expression for [condition] over an `int` named `n`. */
    fun expression(condition: PluralCondition): String =
        when (condition) {
            is PluralCondition.Constant -> condition.value.toString().lowercase()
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
        val parts =
            relation.ranges.map {
                if (it.first == it.last) "$subject == ${int(it.first)}" else "$subject >= ${int(it.first)} && $subject <= ${int(it.last)}"
            }
        val positive = if (parts.size == 1) parts[0] else parts.joinToString(" || ") { if (" && " in it) "($it)" else it }
        return when {
            !relation.negated -> positive
            parts.size == 1 && relation.ranges[0].let { it.first == it.last } -> "$subject != ${int(relation.ranges[0].first)}"
            else -> "!($positive)"
        }
    }
}
