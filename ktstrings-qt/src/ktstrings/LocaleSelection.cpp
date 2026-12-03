#include "ktstrings/LocaleSelection.h"

#include <QHash>

namespace ktstrings {
namespace LocaleSelection {
namespace {

bool isAsciiLetter(QChar c) {
    return (c >= QLatin1Char('a') && c <= QLatin1Char('z')) || (c >= QLatin1Char('A') && c <= QLatin1Char('Z'));
}

bool isAsciiAlnum(QChar c) { return isAsciiLetter(c) || (c >= QLatin1Char('0') && c <= QLatin1Char('9')); }

// ASCII whitespace only (not QString::trimmed), so every implementation trims the same characters.
bool isAsciiSpace(QChar c) { return c == QLatin1Char(' ') || (c.unicode() >= 0x09 && c.unicode() <= 0x0D); }

QString modernize(const QString& lowercaseTag) {
    static const QHash<QString, QString> deprecated{
        {QStringLiteral("iw"), QStringLiteral("he")}, {QStringLiteral("in"), QStringLiteral("id")},
        {QStringLiteral("ji"), QStringLiteral("yi")}, {QStringLiteral("jw"), QStringLiteral("jv")},
        {QStringLiteral("mo"), QStringLiteral("ro")}};
    const qsizetype dash = lowercaseTag.indexOf(QLatin1Char('-'));
    const QString language = dash < 0 ? lowercaseTag : lowercaseTag.left(dash);
    const auto current = deprecated.constFind(language);
    return current == deprecated.constEnd() ? lowercaseTag : current.value() + lowercaseTag.mid(language.size());
}

// Catalog tags by comparison key. If two spellings share a key, the current language code wins.
QHash<QString, QString> index(const QStringList& available) {
    QHash<QString, QString> result;
    for (const QString& locale : available) {
        const QString lower = locale.toLower();
        const QString key = modernize(lower);
        if (lower == key || result.value(key).toLower() != key) {
            result.insert(key, locale);
        }
    }
    return result;
}

// The comparison key of a preference, or a null QString when it is malformed.
QString normalize(const QString& preference) {
    qsizetype begin = 0;
    qsizetype end = preference.size();
    while (begin < end && isAsciiSpace(preference.at(begin))) ++begin;
    while (end > begin && isAsciiSpace(preference.at(end - 1))) --end;
    QString tag = preference.mid(begin, end - begin);
    tag.replace(QLatin1Char('_'), QLatin1Char('-'));

    const QStringList parts = tag.split(QLatin1Char('-'), Qt::KeepEmptyParts);
    for (qsizetype i = 0; i < parts.size(); ++i) {
        const QString& part = parts.at(i);
        if (part.isEmpty() || part.size() > 8) return QString();
        if (i == 0 && (part.size() < 2 || part.size() == 4)) return QString();
        for (const QChar c : part) {
            if (i == 0 ? !isAsciiLetter(c) : !isAsciiAlnum(c)) return QString();
        }
    }

    // Extension/private-use tags do not identify a separate catalog language.
    qsizetype kept = 0;
    while (kept < parts.size() && parts.at(kept).size() > 1) ++kept;
    return modernize(parts.mid(0, kept).join(QLatin1Char('-')).toLower());
}

QString find(const QString& requested, const QHash<QString, QString>& available) {
    QString candidate = normalize(requested);
    while (!candidate.isEmpty()) {
        const auto found = available.constFind(candidate);
        if (found != available.constEnd()) {
            return found.value();
        }
        const qsizetype dash = candidate.lastIndexOf(QLatin1Char('-'));
        candidate = dash < 0 ? QString() : candidate.left(dash);
    }
    return QString();
}

}  // namespace

QString match(const QString& requested, const QStringList& available) { return find(requested, index(available)); }

QString select(const QString& requested, const QStringList& available, const QString& sourceLocale) {
    const QString found = match(requested, available);
    return found.isNull() ? sourceLocale : found;
}

QString selectFirst(const QStringList& preferences, const QStringList& available, const QString& sourceLocale) {
    const QHash<QString, QString> byKey = index(available);
    for (const QString& preference : preferences) {
        const QString found = find(preference, byKey);
        if (!found.isNull()) {
            return found;
        }
    }
    return sourceLocale;
}

}  // namespace LocaleSelection
}  // namespace ktstrings
