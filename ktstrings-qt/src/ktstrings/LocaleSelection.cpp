#include "ktstrings/LocaleSelection.h"

#include <QHash>

namespace ktstrings {
namespace LocaleSelection {

QString match(const QString& requested, const QStringList& available) {
    QHash<QString, QString> byLowercase;
    for (const QString& locale : available) {
        // Kotlin's associateBy keeps the last entry for duplicate keys.
        byLowercase.insert(locale.toLower(), locale);
    }

    QString candidate = requested;
    candidate.replace(QLatin1Char('_'), QLatin1Char('-'));
    candidate = candidate.trimmed();

    // Extension/private-use tags do not identify a separate catalog language.
    const QStringList parts = candidate.split(QLatin1Char('-'), Qt::KeepEmptyParts);
    for (int i = 0; i < parts.size(); ++i) {
        if (parts.at(i).size() == 1) {
            candidate = parts.mid(0, i).join(QLatin1Char('-'));
            break;
        }
    }

    while (!candidate.isEmpty()) {
        const auto found = byLowercase.constFind(candidate.toLower());
        if (found != byLowercase.constEnd()) {
            return found.value();
        }
        const qsizetype dash = candidate.lastIndexOf(QLatin1Char('-'));
        candidate = dash < 0 ? QString() : candidate.left(dash);
    }
    return QString();
}

QString select(const QString& requested, const QStringList& available, const QString& sourceLocale) {
    const QString found = match(requested, available);
    return found.isNull() ? sourceLocale : found;
}

QString selectFirst(const QStringList& preferences, const QStringList& available, const QString& sourceLocale) {
    for (const QString& preference : preferences) {
        const QString found = match(preference, available);
        if (!found.isNull()) {
            return found;
        }
    }
    return sourceLocale;
}

}  // namespace LocaleSelection
}  // namespace ktstrings
