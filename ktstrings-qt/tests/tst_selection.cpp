#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QtTest>

#include "ktstrings/LocaleSelection.h"

namespace LS = ktstrings::LocaleSelection;

static QStringList strings(const QJsonArray& array) {
    QStringList out;
    for (const QJsonValue& v : array) out << v.toString();
    return out;
}

/// locale-matching.json is the conformance table produced by the Kotlin LocaleSelection (LocaleMatchingTable.kt).
class TstSelection : public QObject {
    Q_OBJECT
    QJsonArray cases;

private slots:
    void initTestCase() {
        QFile file(QStringLiteral(KTSTRINGS_FIXTURES "/locale-matching.json"));
        QVERIFY(file.open(QIODevice::ReadOnly));
        cases = QJsonDocument::fromJson(file.readAll()).object()["cases"].toArray();
        QVERIFY(cases.size() > 500);
    }

    void matchesKotlinTable() {
        for (const QJsonValue& v : cases) {
            const QJsonObject c = v.toObject();
            const QStringList preferences = strings(c["preferences"].toArray());
            const QStringList available = strings(c["available"].toArray());
            const QString source = c["source"].toString();
            const QString expected = c["expected"].toString();
            const QString message = QStringLiteral("preferences '%1' available %2: expected '%3'")
                                        .arg(preferences.join(','), available.join(','), expected);
            QVERIFY2(LS::selectFirst(preferences, available, source) == expected, qPrintable(message));
            if (preferences.size() == 1) {
                QVERIFY2(LS::select(preferences.first(), available, source) == expected, qPrintable(message));
            }
        }
    }

    void documentedExamples() {
        const QStringList available{"en", "en-GB", "de"};
        QCOMPARE(LS::selectFirst({}, available, "en"), QString("en"));
        QCOMPARE(LS::selectFirst({"fr", "de-AT"}, available, "en"), QString("de"));  // fr matches nothing, de-AT -> de
        QCOMPARE(LS::selectFirst({"en-GB", "de"}, available, "en"), QString("en-GB"));
        QCOMPARE(LS::selectFirst({"EN_gb"}, available, "xx"), QString("en-GB"));
        QCOMPARE(LS::selectFirst({"fr"}, available, "xx"), QString("xx"));
        QVERIFY(LS::match("fr", available).isNull());
    }
};

QTEST_GUILESS_MAIN(TstSelection)
#include "tst_selection.moc"
