#pragma once

#include <QHash>
#include <QMutex>
#include <QSet>
#include <QString>
#include <QVariantList>

#include <memory>

class QTranslator;

namespace ktstrings {

/// Resolves ktstrings messages from `.qm` files compiled with `lrelease -idbased`.
///
/// * One `QTranslator` per (namespace, locale), loaded lazily from
///   `<qmDirectory>/<namespace>_<locale>.qm`. Translators are never installed into
///   `QCoreApplication`; lookups go straight to the translator for the requested locale, so Qt's
///   translator chain never decides fallback (Kotlin already chose the locale).
/// * The namespace is the text of the key before the first '.' (namespaces contain no dots).
/// * A missing key or file is a programming error: it is logged once per key and the key is
///   returned.
/// * Thread safe; repeated calls from the GUI thread hit a cache.
class QtResolver {
public:
    explicit QtResolver(QString qmDirectory);
    ~QtResolver();
    QtResolver(const QtResolver&) = delete;
    QtResolver& operator=(const QtResolver&) = delete;

    /// `key` is `<namespace>.<id>` (plus `_<category>` for plurals); `locale` is BCP 47 (`en-GB`)
    /// and is used verbatim in the `.qm` file name. `arguments` are positional (`%1`...): ints are
    /// plain ASCII digits with no grouping in every locale (as on Android and React), everything else is
    /// `QVariant::toString()`.
    QString resolve(const QString& key, const QString& locale, const QVariantList& arguments) const;

    /// Single-pass `%N` substitution. `%%` -> `%`; `%N` / `%NN` (1-2 digits, `%0N` allowed) ->
    /// argument N (1-based) or nothing when out of range; a lone `%` is kept. Substituted values
    /// are never re-scanned. `locale` does not affect the output. Public so formatting can be tested without `.qm` files.
    static QString format(const QString& pattern, const QString& locale, const QVariantList& arguments);

    QString qmDirectory() const { return m_directory; }

private:
    QTranslator* translatorFor(const QString& ns, const QString& locale) const;

    QString m_directory;
    mutable QMutex m_mutex;
    mutable QHash<QString, std::shared_ptr<QTranslator>> m_translators;  // null value: load failed
    mutable QSet<QString> m_warned;
};

}  // namespace ktstrings
