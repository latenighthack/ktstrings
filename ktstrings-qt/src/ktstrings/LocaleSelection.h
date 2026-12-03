#pragma once

#include <QString>
#include <QStringList>

namespace ktstrings {

/// C++ port of `com.latenighthack.ktstrings.LocaleSelection` (whole-message locale rule).
namespace LocaleSelection {

/// Returns the entry of `available` that matches `requested`, or a null QString when nothing matches. The rule is
/// "Locale matching" in docs/catalogs.md: ASCII whitespace is trimmed, `_` is `-`, a malformed tag matches nothing,
/// everything from the first single-character subtag on is dropped, matching ignores case and rewrites the deprecated
/// language codes iw, in, ji, jw and mo on both sides, and trailing `-subtag`s are stripped one at a time.
QString match(const QString& requested, const QStringList& available);

/// Same as the Kotlin `LocaleSelection.select`: `match`, or `sourceLocale` when nothing matches.
QString select(const QString& requested, const QStringList& available, const QString& sourceLocale);

/// Walks `preferences` in order; the first preference that matches anything wins. Falls back to
/// `sourceLocale` (also for an empty list).
QString selectFirst(const QStringList& preferences, const QStringList& available, const QString& sourceLocale);

}  // namespace LocaleSelection
}  // namespace ktstrings
