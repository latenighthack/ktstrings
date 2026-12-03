#include <QCoreApplication>
#include <QDir>
#include <QLocale>
#include <QQmlComponent>
#include <QQmlEngine>
#include <QSignalSpy>
#include <QTranslator>
#include <QtConcurrent>
#include <QtTest>

#include "ShopCatalog.h"
#include "ShopStrings.h"
#include "ktstrings/QtResolver.h"

using ktstrings::QtResolver;
using ktstrings::shop::ShopStrings;
namespace shop = ktstrings::shop;

static int g_warnings = 0;
static QtMessageHandler g_previous = nullptr;
static void countingHandler(QtMsgType type, const QMessageLogContext& context, const QString& message) {
    if (type == QtWarningMsg) ++g_warnings;
    g_previous(type, context, message);
}

class TstCatalog : public QObject {
    Q_OBJECT
    QString qmDir = QStringLiteral(KTSTRINGS_QM_DIR);

    void requireQm() {
        if (qmDir.isEmpty() || !QFile::exists(qmDir + "/shop_en.qm")) QSKIP("lrelease not found: .qm-based tests skipped");
    }

private slots:
    void initTestCase() { g_previous = qInstallMessageHandler(countingHandler); }
    void cleanupTestCase() { qInstallMessageHandler(g_previous); }

    // ---- translate(nullptr, id) lookup against a real id-based .qm ----------------------------------

    void idBasedLookupNeedsTheTsContext() {
        requireQm();
        QTranslator translator;
        QVERIFY(translator.load(qmDir + "/shop_en.qm"));
        // Verified against a real lrelease -idbased .qm: the .ts context takes part in the lookup, so the
        // resolver must pass "ktstrings"; a null or foreign context finds nothing (null QString).
        QCOMPARE(translator.translate("ktstrings", "shop.plain", nullptr, -1), QString("Hello"));
        QVERIFY(translator.translate(nullptr, "shop.plain", nullptr, -1).isNull());
        QVERIFY(translator.translate("anything else", "shop.plain", nullptr, -1).isNull());
        const QString missing = translator.translate("ktstrings", "shop.nope", nullptr, -1);
        QVERIFY(missing.isNull());
    }

    // ---- QtResolver --------------------------------------------------------------------------------

    void resolvesFromQm() {
        requireQm();
        QtResolver resolver(qmDir);
        QCOMPARE(resolver.resolve("shop.plain", "en", {}), QString("Hello"));
        QCOMPARE(resolver.resolve("shop.plain", "de", {}), QString("Hallo"));
        QCOMPARE(resolver.resolve("shop.welcome", "en", {"Ada", "Shop"}), QString("Hi Ada @ Shop"));
        QCOMPARE(resolver.resolve("shop.welcome", "de", {"Ada", "Shop"}), QString("Willkommen bei Shop, Ada!"));
        QCOMPARE(resolver.resolve("shop.welcome", "en-GB", {"Ada", "Shop"}), QString("Hello Ada at Shop"));
        QCOMPARE(resolver.resolve("shop.cart.items_one", "en", {1}), QString("1 item"));
        QCOMPARE(resolver.resolve("shop.cart.items_other", "de", {1234567}), QString("1.234.567 Artikel"));
        QCOMPARE(resolver.resolve("shop.percent", "en", {5}), QString("5% off, 100% sure"));
        QCOMPARE(resolver.resolve("shop.percent", "de", {5}), QString("5% Rabatt, 100% sicher"));
        QCOMPARE(resolver.resolve("shop.digits", "en", {5}), QString("51st place"));
        QCOMPARE(resolver.resolve("shop.digits", "de", {5}), QString("51. Platz"));
        QCOMPARE(resolver.resolve("shop.twice", "de", {"Ada"}), QString("Ada, Ada"));
        QCOMPARE(resolver.resolve("shop.omitted", "de", {"a", "b"}), QString("nur b"));
        QVariantList eleven;
        for (int i = 1; i <= 11; ++i) eleven << QStringLiteral("a%1").arg(i);
        QCOMPARE(resolver.resolve("shop.eleven", "en", eleven), QString("a1-a2-a3-a4-a5-a6-a7-a8-a9-a10-a11"));
        QCOMPARE(resolver.resolve("shop.eleven", "de", eleven), QString("a11<a1"));
        QCOMPARE(resolver.resolve("shop.inject", "en", {"%2", "B"}), QString("%2|B"));
    }

    void resolvesFromNamespaceContextQm() {
        const QString nsDir = QStringLiteral(KTSTRINGS_QM_NS_DIR);
        if (nsDir.isEmpty() || !QFile::exists(nsDir + "/shop_en.qm")) QSKIP("lrelease not found: .qm-based tests skipped");
        QTranslator translator;  // context is the namespace here, not "ktstrings"
        QVERIFY(translator.load(nsDir + "/shop_en.qm"));
        QVERIFY(translator.translate("ktstrings", "shop.plain", nullptr, -1).isNull());
        QCOMPARE(translator.translate("shop", "shop.plain", nullptr, -1), QString("Hello"));
        QtResolver resolver(nsDir);
        QCOMPARE(resolver.resolve("shop.plain", "de", {}), QString("Hallo"));
        QCOMPARE(resolver.resolve("shop.welcome", "de", {"Ada", "Shop"}), QString("Willkommen bei Shop, Ada!"));
        QCOMPARE(resolver.resolve("shop.cart.items_other", "de", {1234567}), QString("1.234.567 Artikel"));
    }

    void doesNotTouchTheGlobalTranslatorChain() {
        requireQm();
        QtResolver resolver(qmDir);
        resolver.resolve("shop.plain", "de", {});
        QCOMPARE(QCoreApplication::translate("ktstrings", "shop.plain"), QString("shop.plain"));
    }

    void missingKeyWarnsOnceAndReturnsKey() {
        requireQm();
        QtResolver resolver(qmDir);
        g_warnings = 0;
        QTest::ignoreMessage(QtWarningMsg, QRegularExpression("missing message shop\\.nope"));
        QCOMPARE(resolver.resolve("shop.nope", "en", {}), QString("shop.nope"));
        QCOMPARE(g_warnings, 1);
        QCOMPARE(resolver.resolve("shop.nope", "de", {}), QString("shop.nope"));
        QCOMPARE(resolver.resolve("shop.nope", "en", {}), QString("shop.nope"));
        QCOMPARE(g_warnings, 1);
        // A key that exists in another locale only (de has no onlyEnglish) is also a miss.
        QTest::ignoreMessage(QtWarningMsg, QRegularExpression("missing message shop\\.only\\.english"));
        QCOMPARE(resolver.resolve("shop.only.english", "de", {}), QString("shop.only.english"));
    }

    void missingFileWarnsAndReturnsKey() {
        QtResolver resolver(QDir::tempPath() + "/ktstrings-does-not-exist");
        QTest::ignoreMessage(QtWarningMsg, QRegularExpression("cannot load"));
        QTest::ignoreMessage(QtWarningMsg, QRegularExpression("missing message shop\\.plain"));
        QCOMPARE(resolver.resolve("shop.plain", "en", {}), QString("shop.plain"));
        g_warnings = 0;
        QCOMPARE(resolver.resolve("shop.plain", "en", {}), QString("shop.plain"));  // cached failure, same key: silent
        QCOMPARE(g_warnings, 0);
    }

    void threadSafe() {
        requireQm();
        QtResolver resolver(qmDir);
        QList<QFuture<bool>> futures;
        for (int t = 0; t < 4; ++t) {
            futures << QtConcurrent::run([&resolver] {
                for (int i = 0; i < 500; ++i) {
                    if (resolver.resolve("shop.plain", i % 2 ? "en" : "de", {}) != (i % 2 ? "Hello" : "Hallo")) return false;
                }
                return true;
            });
        }
        for (auto& f : futures) QVERIFY(f.result());
    }

    // ---- generated catalog -------------------------------------------------------------------------

    void catalogAvailabilityAndSelection() {
        QCOMPARE(shop::sourceLocale(), QString("en"));
        QCOMPARE(shop::availableLocales("welcome"), (QStringList{"en", "de", "en-GB"}));
        QCOMPARE(shop::availableLocales("plain"), (QStringList{"en", "de"}));
        QCOMPARE(shop::availableLocales("cart.items"), (QStringList{"en", "ar", "de", "en-GB"}));
        QVERIFY(shop::availableLocales("unknown").isEmpty());
        QCOMPARE(shop::selectLocale("plain", {"en-GB"}), QString("en"));  // en-GB lacks `plain`; truncation gives en
        QCOMPARE(shop::selectLocale("welcome", {"en-GB"}), QString("en-GB"));
        QCOMPARE(shop::selectLocale("welcome", {"fr", "de-AT", "en"}), QString("de"));
        QCOMPARE(shop::selectLocale("welcome", {}), QString("en"));
        QCOMPARE(shop::selectLocale("unknown", {"de"}), QString("en"));
        QCOMPARE(shop::pluralCategory("ar", 3), QString("few"));
        QCOMPARE(shop::pluralCategory("en", 1), QString("one"));
        QCOMPARE(shop::pluralCategory("de", 1), QString("one"));
    }

    // ---- generated Strings (C++) ------------------------------------------------------------------

    void typedAccessors() {
        requireQm();
        QtResolver resolver(qmDir);
        ShopStrings strings(&resolver);
        strings.setPreferences({"en"});
        QCOMPARE(strings.welcome("Ada", "Shop"), QString("Hi Ada @ Shop"));
        strings.setPreferences({"de-DE"});
        QCOMPARE(strings.welcome("Ada", "Shop"), QString("Willkommen bei Shop, Ada!"));
        QCOMPARE(strings.cartItems(1234567), QString("1.234.567 Artikel"));
        strings.setPreferences({"fr", "en-GB"});
        QCOMPARE(strings.cartItems(1), QString("1 item (GB)"));
        QCOMPARE(strings.cartItems(2), QString("2 items (GB)"));
        QCOMPARE(strings.plain(), QString("Hello"));  // en-GB does not ship `plain`: en
        strings.setPreferences({"de"});
        QCOMPARE(strings.onlyEnglish(), QString("English only"));
        QCOMPARE(strings.class_("x"), QString("Schlüsselwort x"));
        QCOMPARE(strings.inject("%2", "B"), QString("%2 / B"));
        strings.setPreferences({});
        QCOMPARE(strings.plain(), QString("Hello"));
        QCOMPARE(strings.cartItems(1), QString("1 item"));
    }

    void arabicUsesAllSixCategories() {
        requireQm();
        QtResolver resolver(qmDir);
        ShopStrings strings(&resolver);
        strings.setPreferences({"ar"});
        const QLocale ar("ar");
        const QList<QPair<int, QString>> expected{{0, "zero"}, {1, "one"}, {2, "two"}, {3, "few"}, {11, "many"}, {100, "other"}};
        for (const auto& [count, category] : expected) {
            QCOMPARE(strings.cartItems(count), QStringLiteral("%1 %2").arg(ar.toString(count), category));
        }
    }

    void preferencesDefaultAndSignal() {
        requireQm();
        QtResolver resolver(qmDir);
        ShopStrings strings(&resolver);
        QCOMPARE(strings.preferences(), QLocale().uiLanguages());
        QSignalSpy spy(&strings, &ShopStrings::preferencesChanged);
        strings.setPreferences({"de"});
        QCOMPARE(spy.count(), 1);
        strings.setPreferences({"de"});
        QCOMPARE(spy.count(), 1);
    }

    // ---- QML ---------------------------------------------------------------------------------------

    void qmlSingletonReadsAString() {
        requireQm();
        QtResolver resolver(qmDir);
        ShopStrings::setResolver(&resolver);
        QQmlEngine engine;
        QQmlComponent component(&engine);
        component.setData(R"(
            import QtQml
            import Ktstrings.Shop
            QtObject {
                property string text: { ShopStrings.preferences; return ShopStrings.welcome("Ada", "Shop") }
                property string items: { ShopStrings.preferences; return ShopStrings.cartItems(1234567) }
            }
        )", QUrl());
        QVERIFY2(component.status() == QQmlComponent::Ready, qPrintable(component.errorString()));
        auto* strings = engine.singletonInstance<ShopStrings*>("Ktstrings.Shop", "ShopStrings");
        QVERIFY(strings);
        strings->setPreferences({"en"});
        QScopedPointer<QObject> object(component.create());
        QVERIFY2(object, qPrintable(component.errorString()));
        QCOMPARE(object->property("text").toString(), QString("Hi Ada @ Shop"));
        QCOMPARE(object->property("items").toString(), QString("1,234,567 items"));

        // Bindings that read `preferences` re-evaluate when it changes (QML does not track reads inside an invokable).
        strings->setPreferences({"de"});
        QCOMPARE(object->property("text").toString(), QString("Willkommen bei Shop, Ada!"));
        QCOMPARE(object->property("items").toString(), QString("1.234.567 Artikel"));
        ShopStrings::setResolver(nullptr);
    }
};

QTEST_MAIN(TstCatalog)
#include "tst_catalog.moc"
