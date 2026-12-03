#pragma once

#include <QString>
#include <QStringList>

namespace ktstrings {

/// C++ port of `com.latenighthack.ktstrings.LocaleSelection` (whole-message locale rule).
namespace LocaleSelection {

/// Returns the entry of `available` that matches `requested` (case-insensitively, after the
/// truncation chain), or a null QString when nothing matches. `_` is treated as `-`, the tag is
/// trimmed, everything from the first single-letter subtag on is dropped, then trailing
/// `-subtag`s are stripped one at a time.
QString match(const QString& requested, const QStringList& available);

/// Same as the Kotlin `LocaleSelection.select`: `match`, or `sourceLocale` when nothing matches.
QString select(const QString& requested, const QStringList& available, const QString& sourceLocale);

/// Walks `preferences` in order; the first preference that matches anything wins. Falls back to
/// `sourceLocale` (also for an empty list).
QString selectFirst(const QStringList& preferences, const QStringList& available, const QString& sourceLocale);

}  // namespace LocaleSelection
}  // namespace ktstrings
