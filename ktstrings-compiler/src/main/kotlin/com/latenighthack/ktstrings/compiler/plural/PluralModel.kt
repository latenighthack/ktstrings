package com.latenighthack.ktstrings.compiler.plural

/** A CLDR cardinal plural category, independent of any target language. */
enum class CldrCategory(
    val keyword: String,
) {
    ZERO("zero"),
    ONE("one"),
    TWO("two"),
    FEW("few"),
    MANY("many"),
    OTHER("other"),
    ;

    companion object {
        fun fromKeyword(keyword: String): CldrCategory =
            entries.firstOrNull { it.keyword == keyword } ?: throw IllegalArgumentException("Unknown plural keyword '$keyword'")
    }
}

/**
 * A boolean condition over one non-negative integer operand (the count; CLDR `n` = `i` = |count|).
 * All other CLDR operands are zero for int32 counts and have been constant-folded away.
 */
sealed interface PluralCondition {
    /** Constant result after folding. */
    data class Constant(
        val value: Boolean,
    ) : PluralCondition

    /** True if any operand is true. At least two operands. */
    data class Or(
        val operands: List<PluralCondition>,
    ) : PluralCondition

    /** True if all operands are true. At least two operands. */
    data class And(
        val operands: List<PluralCondition>,
    ) : PluralCondition

    /**
     * `(n % modulus) in ranges`, or `not in` when [negated]. [modulus] is null for no modulo.
     * Each range is inclusive; a single value is a range with equal ends.
     */
    data class Relation(
        val modulus: Long?,
        val negated: Boolean,
        val ranges: List<LongRange>,
    ) : PluralCondition

    fun evaluate(n: Long): Boolean =
        when (this) {
            is Constant -> {
                value
            }

            is Or -> {
                operands.any { it.evaluate(n) }
            }

            is And -> {
                operands.all { it.evaluate(n) }
            }

            is Relation -> {
                val x = if (modulus == null) n else n % modulus
                ranges.any { x in it } != negated
            }
        }
}

/** One rule: [category] applies when [condition] holds. */
data class PluralCase(
    val category: CldrCategory,
    val condition: PluralCondition,
)

/**
 * The reduced plural rules of one locale: [cases] are tried in order; [CldrCategory.OTHER] is the default.
 * Cases whose condition folded to false are dropped, and nothing follows a case that is always true.
 */
data class PluralRuleSet(
    val locale: String,
    val cases: List<PluralCase>,
) {
    /** The category for a non-negative [count]. */
    fun select(count: Long): CldrCategory = cases.firstOrNull { it.condition.evaluate(count) }?.category ?: CldrCategory.OTHER
}

/** Renders a [PluralRuleSet] into target-language source. */
interface PluralRenderer {
    /**
     * Renders a self-contained function named [name] that maps a non-negative 32-bit integer count to a category,
     * using only integer comparisons and modulo.
     */
    fun renderFunction(
        name: String,
        rules: PluralRuleSet,
    ): String
}
