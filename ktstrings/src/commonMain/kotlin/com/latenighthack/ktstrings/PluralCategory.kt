package com.latenighthack.ktstrings

/** A CLDR plural category. [keyword] is the lowercase CLDR keyword used in catalogs and resource keys. */
enum class PluralCategory(
    val keyword: String,
) {
    ZERO("zero"),
    ONE("one"),
    TWO("two"),
    FEW("few"),
    MANY("many"),
    OTHER("other"),
}
