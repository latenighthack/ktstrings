#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QtTest>

#include "PluralfixCatalog.h"

/// Compares the generated C++ plural rules against the ICU4J table that the Kotlin test also uses.
class TstPlural : public QObject {
    Q_OBJECT
private slots:
    void matchesIcuTable() {
        QFile file(QStringLiteral(KTSTRINGS_FIXTURES "/plural-table.json"));
        QVERIFY(file.open(QIODevice::ReadOnly));
        const QJsonObject table = QJsonDocument::fromJson(file.readAll()).object();
        const QJsonArray counts = table["counts"].toArray();
        const QJsonObject categories = table["categories"].toObject();
        QVERIFY(counts.size() > 1000);
        QVERIFY(categories.size() >= 17);
        int checked = 0;
        for (auto it = categories.begin(); it != categories.end(); ++it) {
            const QJsonArray expected = it.value().toArray();
            QCOMPARE(expected.size(), counts.size());
            for (int i = 0; i < counts.size(); ++i) {
                const int count = counts.at(i).toInt();
                const QString actual = ktstrings::pluralfix::pluralCategory(it.key(), count);
                if (actual != expected.at(i).toString()) {
                    QFAIL(qPrintable(QStringLiteral("%1 count %2: ICU4J '%3', C++ '%4'")
                                         .arg(it.key(), QString::number(count), expected.at(i).toString(), actual)));
                }
                ++checked;
            }
        }
        qInfo() << "compared" << checked << "locale/count pairs for" << categories.size() << "locales";
    }

    void includesIntMax() {
        QCOMPARE(ktstrings::pluralfix::pluralCategory("en", std::numeric_limits<int>::max()), QString("other"));
    }

    void unknownLocaleWarnsAndIsOther() {
        QTest::ignoreMessage(QtWarningMsg, QRegularExpression("unknown plural locale"));
        QCOMPARE(ktstrings::pluralfix::pluralCategory("xx", 1), QString("other"));
    }

#ifdef QT_NO_DEBUG
    void negativeIsOtherInRelease() {
        QCOMPARE(ktstrings::pluralfix::pluralCategory("en", -1), QString("other"));
    }
#endif
};

QTEST_GUILESS_MAIN(TstPlural)
#include "tst_plural.moc"
