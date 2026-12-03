#include <QtTest>

#include <limits>

#include "ktstrings/QtResolver.h"

using ktstrings::QtResolver;

class TstFormatter : public QObject {
    Q_OBJECT
private slots:
    void format_data() {
        QTest::addColumn<QString>("pattern");
        QTest::addColumn<QString>("locale");
        QTest::addColumn<QVariantList>("arguments");
        QTest::addColumn<QString>("expected");

        const QVariantList ab{QStringLiteral("a"), QStringLiteral("b")};
        QTest::newRow("plain") << "Hello" << "en" << QVariantList{} << "Hello";
        QTest::newRow("reorder") << "%2: %1" << "en" << ab << "b: a";
        QTest::newRow("repeat") << "%1 %1 %1" << "en" << ab << "a a a";
        QTest::newRow("omit") << "only %2" << "en" << ab << "only b";
        QTest::newRow("omit-all") << "none" << "en" << ab << "none";
        QTest::newRow("percent-escape") << "100%% sure" << "en" << QVariantList{} << "100% sure";
        QTest::newRow("percent-then-arg") << "%1%%" << "en" << QVariantList{QStringLiteral("9")} << "9%";
        QTest::newRow("double-percent-digit") << "%%1" << "en" << ab << "%1";
        QTest::newRow("padded-before-digit") << "%011st" << "en" << QVariantList{5} << "51st";
        QTest::newRow("padded-alone") << "%01" << "en" << QVariantList{5} << "5";
        QTest::newRow("lone-percent") << "50%" << "en" << ab << "50%";
        QTest::newRow("percent-letter") << "%a %1" << "en" << ab << "%a a";
        QTest::newRow("out-of-range") << "[%3]" << "en" << ab << "[]";
        QTest::newRow("zero-index") << "[%00]" << "en" << ab << "[]";
        QTest::newRow("value-not-rescanned") << "%1 %2" << "en"
            << QVariantList{QStringLiteral("%2"), QStringLiteral("B")} << "%2 B";
        QTest::newRow("value-percents-verbatim") << "%1" << "en" << QVariantList{QStringLiteral("100%% %1")} << "100%% %1";
        QTest::newRow("value-with-digits") << "%1%2" << "en" << QVariantList{QStringLiteral("x"), QStringLiteral("1")} << "x1";
        QTest::newRow("int-de") << "%1 Artikel" << "de" << QVariantList{1234567} << "1234567 Artikel";
        QTest::newRow("int-en") << "%1" << "en" << QVariantList{1234567} << "1234567";
        QTest::newRow("int-en-GB-bcp47") << "%1" << "en-GB" << QVariantList{1234} << "1234";
        QTest::newRow("int-negative-de") << "%1" << "de" << QVariantList{-1234567} << "-1234567";
        QTest::newRow("int-max") << "%1" << "en" << QVariantList{2147483647} << "2147483647";
        QTest::newRow("int-ar-ascii") << "%1" << "ar" << QVariantList{1234567} << "1234567";
        QTest::newRow("int-ar-EG-ascii") << "%1" << "ar-EG" << QVariantList{-1234} << "-1234";
        QTest::newRow("int-fa-ascii") << "%1" << "fa" << QVariantList{1234} << "1234";
        QTest::newRow("int-min") << "%1" << "de" << QVariantList{std::numeric_limits<int>::min()} << "-2147483648";
        QTest::newRow("string-digits-verbatim") << "%1" << "de" << QVariantList{QStringLiteral("1234567")} << "1234567";
        QVariantList many;
        for (int i = 1; i <= 12; ++i) many.append(QStringLiteral("v%1").arg(i));
        QTest::newRow("ten") << "%10" << "en" << many << "v10";
        QTest::newRow("eleven-twelve") << "%12-%11-%1" << "en" << many << "v12-v11-v1";
        QTest::newRow("ten-then-digit") << "%101" << "en" << many << "v101";
        QTest::newRow("unicode") << "Schlüssel %1 ✓" << "de" << QVariantList{QStringLiteral("ä")} << "Schlüssel ä ✓";
    }

    void format() {
        QFETCH(QString, pattern);
        QFETCH(QString, locale);
        QFETCH(QVariantList, arguments);
        QFETCH(QString, expected);
        QCOMPARE(QtResolver::format(pattern, locale, arguments), expected);
    }
};

QTEST_GUILESS_MAIN(TstFormatter)
#include "tst_formatter.moc"
