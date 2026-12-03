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

/// The expectations in selection-cases.json are produced by the Kotlin LocaleSelection (see QtFixtures.kt).
class TstSelection : public QObject {
    Q_OBJECT
    QJsonObject cases;

private slots:
    void initTestCase() {
        QFile file(QStringLiteral(KTSTRINGS_FIXTURES "/selection-cases.json"));
        QVERIFY(file.open(QIODevice::ReadOnly));
        cases = QJsonDocument::fromJson(file.readAll()).object();
        QVERIFY(cases["single"].toArray().size() > 50);
        QVERIFY(cases["lists"].toArray().size() > 20);
    }

    void singleMatchesKotlin() {
        for (const QJsonValue& v : cases["single"].toArray()) {
            const QJsonObject c = v.toObject();
            const QString actual =
                LS::select(c["requested"].toString(), strings(c["available"].toArray()), c["source"].toString());
            QVERIFY2(actual == c["expected"].toString(),
                     qPrintable(QStringLiteral("requested '%1' available %2: expected '%3' got '%4'")
                                    .arg(c["requested"].toString(), strings(c["available"].toArray()).join(','),
                                         c["expected"].toString(), actual)));
        }
    }

    void listsMatchKotlinRule() {
        for (const QJsonValue& v : cases["lists"].toArray()) {
            const QJsonObject c = v.toObject();
            const QString actual =
                LS::selectFirst(strings(c["preferences"].toArray()), strings(c["available"].toArray()), c["source"].toString());
            QVERIFY2(actual == c["expected"].toString(),
                     qPrintable(QStringLiteral("preferences %1 available %2: expected '%3' got '%4'")
                                    .arg(strings(c["preferences"].toArray()).join(','),
                                         strings(c["available"].toArray()).join(','), c["expected"].toString(), actual)));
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
