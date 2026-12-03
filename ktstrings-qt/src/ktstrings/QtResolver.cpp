#include "ktstrings/QtResolver.h"

#include <QDir>
#include <QMutexLocker>
#include <QTranslator>
#include <QtDebug>

namespace ktstrings {

namespace {

bool isDigit(QChar c) {
    return c >= QLatin1Char('0') && c <= QLatin1Char('9');
}

// Integers are plain ASCII digits with no grouping in every locale, as on Android (%d) and React; QString::number
// ignores the locale.
QString formatArgument(const QVariant& value) {
    switch (value.typeId()) {
        case QMetaType::Int:
        case QMetaType::Short:
        case QMetaType::Long:
        case QMetaType::LongLong:
            return QString::number(value.toLongLong());
        case QMetaType::UInt:
        case QMetaType::UShort:
        case QMetaType::ULong:
        case QMetaType::ULongLong:
            return QString::number(value.toULongLong());
        default:
            return value.toString();
    }
}

}  // namespace

QtResolver::QtResolver(QString qmDirectory) : m_directory(std::move(qmDirectory)) {}

QtResolver::~QtResolver() = default;

QTranslator* QtResolver::translatorFor(const QString& ns, const QString& locale) const {
    // Caller holds m_mutex.
    const QString name = ns + QLatin1Char('_') + locale;
    const auto cached = m_translators.constFind(name);
    if (cached != m_translators.constEnd()) {
        return cached.value().get();
    }
    auto translator = std::make_shared<QTranslator>();
    const QString path = QDir(m_directory).filePath(name + QStringLiteral(".qm"));
    if (!translator->load(path)) {
        qWarning().noquote() << "ktstrings: cannot load" << path;
        translator.reset();
    }
    m_translators.insert(name, translator);
    return translator.get();
}

QString QtResolver::resolve(const QString& key, const QString& locale, const QVariantList& arguments) const {
    const qsizetype dot = key.indexOf(QLatin1Char('.'));
    const QString ns = dot < 0 ? key : key.left(dot);

    QString pattern;
    {
        QMutexLocker lock(&m_mutex);
        QTranslator* translator = translatorFor(ns, locale);
        if (translator != nullptr) {
            // id-based .qm files: the id is the "source text", and the .ts context must match: with
            // lrelease -idbased a null/empty context finds nothing (verified on Qt 6.12). The context is either
            // "ktstrings" (default) or the catalog namespace, so try both without configuration.
            const QByteArray id = key.toUtf8();
            pattern = translator->translate("ktstrings", id.constData(), nullptr, -1);
            if (pattern.isNull()) {
                pattern = translator->translate(ns.toUtf8().constData(), id.constData(), nullptr, -1);
            }
        }
        if (pattern.isNull()) {
            if (!m_warned.contains(key)) {
                m_warned.insert(key);
                qWarning().noquote() << "ktstrings: missing message" << key << "for locale" << locale;
            }
            return key;
        }
    }
    return format(pattern, locale, arguments);
}

QString QtResolver::format(const QString& pattern, const QString& /*locale*/, const QVariantList& arguments) {
    QString out;
    out.reserve(pattern.size() + 16);
    const qsizetype size = pattern.size();
    for (qsizetype i = 0; i < size; ++i) {
        const QChar c = pattern.at(i);
        if (c != QLatin1Char('%')) {
            out.append(c);
            continue;
        }
        if (i + 1 < size && pattern.at(i + 1) == QLatin1Char('%')) {
            out.append(QLatin1Char('%'));
            ++i;
            continue;
        }
        if (i + 1 < size && isDigit(pattern.at(i + 1))) {
            int index = pattern.at(i + 1).digitValue();
            qsizetype consumed = 1;
            if (i + 2 < size && isDigit(pattern.at(i + 2))) {
                index = index * 10 + pattern.at(i + 2).digitValue();
                consumed = 2;
            }
            i += consumed;
            // Out-of-range indices render as nothing; the catalog guarantees every %N is in range.
            if (index >= 1 && index <= arguments.size()) {
                out.append(formatArgument(arguments.at(index - 1)));
            }
            continue;
        }
        out.append(c);
    }
    return out;
}

}  // namespace ktstrings
