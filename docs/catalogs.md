# Catalog and runtime contract

Place `catalog.json` and optional `locales/<locale>.json` files under the owning project's `localization/` directory. Versioned structural schemas are in `schema/`; the compiler additionally enforces duplicate-property, locale, placeholder, name-collision, and CLDR semantic rules. One Gradle project owns one namespace.

Namespace identifiers are lowercase ASCII identifiers. IDs contain dot-separated ASCII identifier segments; argument names are ASCII identifiers. Generated names are checked for collisions across Kotlin, Swift, TypeScript, Android, and Objective-C. Prototype-sensitive JavaScript names, reserved language/API names, and argument properties conflicting with the shared message boundary are rejected. Collisions report both IDs and the conflicting generated identifier.

Locale input accepts hyphens or underscores and normalizes to BCP 47 language/script/region casing (`en_us` becomes `en-US`). The compiler requires an ICU-supported language and rejects locale extensions/private-use tags for catalog identity. The normalized file-name locale must match its translation document, and duplicate normalized locales are rejected. Runtime requested locales are matched by the rule under [Locale matching](#locale-matching).

Bodies contain either `text`, or one integer-cardinal `plural` selector and complete text `cases`. `{name}` interpolates a declared argument, while `{{` and `}}` escape literal braces. Literal percent signs, quotes, backslashes, newlines, Unicode, and i18next-looking content survive compilation. Translations may reorder, repeat, or omit placeholders, but cannot add arguments, IDs, nested bodies, or change a message's text/plural contract or selector. A supplied plural must include all categories required by the compiler's pinned CLDR data, including uncommon French `many`; English `zero` is rejected because it has incompatible grammatical semantics. Exact-number, ordinal, fractional, nested, and arbitrary ICU expressions are outside V1.

Arguments are non-null strings or signed 32-bit integers. Plural selectors require a nonnegative integer. Declaration order establishes native format positions. A plural selector with a name other than `count` cannot coexist with a distinct `count` argument. The compiler pins ICU4J 78.3 and records its reported CLDR data version in generated metadata.

Generated `Messages` functions return concrete immutable message types. Arguments remain values until presentation, and equality/hash behavior supports state comparison. Native resolvers and the React resolver select one complete message by [Locale matching](#locale-matching) before native/i18next formatting. Locale changes do not require replacing ViewModel message values.

## Locale matching

Every resolver (Kotlin, which Android and Apple use; the Qt C++ and WinUI C# ports; and the generated React package) chooses a message's locale with the same pure string algorithm. None of them uses a platform locale API (`java.util.Locale`, `NSLocale`, `QLocale`, `CultureInfo`, `Intl`) to match.

To match a preference against the locales that translate a message:

1. Trim surrounding ASCII whitespace (U+0009–U+000D and space) and replace every `_` with `-`.
2. Split on `-`. The tag is malformed if any subtag is empty or is not 1–8 ASCII letters or digits, or if the first subtag is not 2–3 or 5–8 ASCII letters. A malformed preference matches nothing.
3. Drop everything from the first single-character subtag onward, which removes extensions and private use (`de-DE-u-co-phonebk` becomes `de-DE`).
4. Compare case-insensitively.
5. Replace a deprecated language subtag (the first subtag only): `iw`→`he`, `in`→`id`, `ji`→`yi`, `jw`→`jv`, `mo`→`ro`. The available locales are rewritten the same way for comparison, so `iw` and `he` match each other in either direction. The result is always the catalog's own tag. If a list of available locales has both spellings, the current one wins.
6. Try the whole tag, then remove the last subtag and try again, until something matches or nothing is left.
7. With several preferences, the first one (in order) that matches anything wins. If none matches, including when the list is empty, the source locale is used.

So `iw` finds a `he` translation, `fr-CA-u-nu-arab` finds `fr-CA` or else `fr`, `fr-!!` selects the source locale and `["fr-!!", "fr"]` selects `fr`. Tags such as `x-private`, `i-klingon`, `fr-` and `fr--CA` are malformed. No other aliases, macrolanguages or likely-subtag rules apply (`no` does not match `nb`, and `zh-TW` does not match `zh-Hant`). The compiler does not accept the deprecated codes as catalog locales.

A host may rewrite a tag before ktstrings sees it. Android's `Configuration` list, for example, reports `iw` as `he` and cuts an ill-formed tag down to its valid prefix; pass the original strings to `resolve(value, preferences)` to apply this rule to them.

[`integration/shared/locale-matching.json`](../integration/shared/locale-matching.json) is the conformance table. It is generated from the Kotlin implementation (`./gradlew :ktstrings-compiler:generateLocaleMatchingTable`), and the Kotlin, C++, C# and React tests all run it.

## Server messages

`ServerLiteral` and `ServerMessage` are transport-neutral boundary types; runtime consumers do not require a JSON library. Adapt transport arguments into `ArgumentValue.StringValue`, `IntValue`, or `NumberValue` (the last retains a numeric wire value for strict range/integrality validation). Unsupported values can become `InvalidValue`. `Messages.decode(value, genericFallback, diagnostics?)` validates namespace, ID, exact argument names, types, integer limits, and selector quantity, then calls the same typed constructors. Unknown/invalid references use present `fallbackText`, including empty strings, otherwise the required generic fallback. Diagnostics include only code and message identity; they never include argument or literal content.

The JVM compiler also exposes `validate`, `coverage`, and `generate` commands. Generation options use `--catalog`, `--output`, `--kotlin-package`, `--android-package`, `--framework-name`, `--framework-bundle-id`, `--react-package`, `--react-version`, and `--platforms` (`kotlin,android,apple,react,qt,windows`). Prefer the published Gradle plugin for automatic build and artifact wiring.
