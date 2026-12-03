// Resolves the shared integration cases (integration/shared/cases.json) through
//   1. the generated typed C++ accessors (C++ plural rules and locale selection over the .qm files),
//   2. the QML singleton's invokables,
//   3. QtResolver with the DesktopText values that Kotlin produced (build/desktop-text.json).
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QMetaObject>
#include <QQmlComponent>
#include <QQmlEngine>
#include <QtTest>

#include "AppleproofStrings.h"
#include "ktstrings/QtResolver.h"

using ktstrings::QtResolver;
using ktstrings::appleproof::AppleproofStrings;

static QJsonArray readArray(const char* path) {
    QFile file(QString::fromUtf8(path));
    if (!file.open(QIODevice::ReadOnly)) qFatal("cannot open %s", path);
    return QJsonDocument::fromJson(file.readAll()).array();
}

static QVariant toVariant(const QJsonValue& value) {
    return value.isString() ? QVariant(value.toString()) : QVariant(value.toInt());
}

class TstSharedCases : public QObject {
    Q_OBJECT
    QJsonArray cases;
    QHash<QString, QJsonObject> desktopText;
    QString qmDir = QStringLiteral(KTSTRINGS_QM_DIR);

    static QStringList preferences(const QJsonObject& c) {
        QStringList result;
        for (const auto& value : c["preferences"].toArray()) result << value.toString();
        return result;
    }

    static void check(const QString& id, const QString& actual, const QJsonObject& c) {
        if (c.contains("expectedSuffix")) {
            QVERIFY2(actual.endsWith(c["expectedSuffix"].toString()), qPrintable(QStringLiteral("%1: '%2'").arg(id, actual)));
        } else {
            QVERIFY2(actual == c["expected"].toString(), qPrintable(QStringLiteral("%1: expected '%2', got '%3'").arg(id, c["expected"].toString(), actual)));
        }
    }

private slots:
    void initTestCase() {
        // The cases file is {"cases": [...]}.
        QFile file(QStringLiteral(KTSTRINGS_CASES));
        QVERIFY(file.open(QIODevice::ReadOnly));
        cases = QJsonDocument::fromJson(file.readAll()).object()["cases"].toArray();
        QVERIFY(cases.size() > 20);
        for (const auto& value : readArray(KTSTRINGS_DESKTOP_TEXT)) desktopText.insert(value.toObject()["id"].toString(), value.toObject());
        QCOMPARE(desktopText.size(), cases.size());
        QVERIFY(QFile::exists(qmDir + "/appleproof_en.qm"));
    }

    void kotlinChoseTheExpectedKeyAndLocale() {
        for (const auto& value : cases) {
            const QJsonObject c = value.toObject();
            const QJsonObject text = desktopText.value(c["id"].toString());
            if (c["kind"].toString() == "literal") {
                QCOMPARE(text["kind"].toString(), QString("literal"));
                continue;
            }
            QCOMPARE(text["key"].toString(), c["key"].toString());
            QCOMPARE(text["locale"].toString(), c["locale"].toString());
        }
    }

    void resolverWithKotlinDesktopText() {
        QtResolver resolver(qmDir);
        for (const auto& value : cases) {
            const QJsonObject c = value.toObject();
            const QJsonObject text = desktopText.value(c["id"].toString());
            QString actual;
            if (text["kind"].toString() == "literal") {
                actual = text["text"].toString();
            } else {
                QVariantList arguments;
                for (const auto& argument : text["arguments"].toArray()) arguments << toVariant(argument);
                actual = resolver.resolve(text["key"].toString(), text["locale"].toString(), arguments);
            }
            check(c["id"].toString(), actual, c);
        }
    }

    void typedCppAccessors() {
        QtResolver resolver(qmDir);
        AppleproofStrings strings(&resolver);
        for (const auto& value : cases) {
            const QJsonObject c = value.toObject();
            const QString message = c["message"].toString();
            if (message.startsWith('$')) continue;
            const QJsonArray a = c["arguments"].toArray();
            strings.setPreferences(preferences(c));
            QString actual;
            if (message == "welcome") actual = strings.welcome(a[0].toString());
            else if (message == "items.count") actual = strings.itemsCount(a[0].toInt());
            else if (message == "reordered") actual = strings.reordered(a[0].toString(), a[1].toInt());
            else if (message == "literal") actual = strings.literal();
            else QFAIL(qPrintable("unknown message " + message));
            check(c["id"].toString(), actual, c);
        }
    }

    void qmlSingletonInvokables() {
        QtResolver resolver(qmDir);
        AppleproofStrings::setResolver(&resolver);
        QQmlEngine engine;
        QQmlComponent component(&engine);
        component.setData(R"(
            import QtQml
            import Ktstrings.Appleproof
            QtObject {
                property string text: { AppleproofStrings.preferences; return AppleproofStrings.welcome("Ada") }
                property string items: { AppleproofStrings.preferences; return AppleproofStrings.itemsCount(1234567) }
            }
        )", QUrl());
        QVERIFY2(component.status() == QQmlComponent::Ready, qPrintable(component.errorString()));
        auto* strings = engine.singletonInstance<AppleproofStrings*>("Ktstrings.Appleproof", "AppleproofStrings");
        QVERIFY(strings);
        strings->setPreferences({"en"});
        QScopedPointer<QObject> object(component.create());
        QVERIFY2(object, qPrintable(component.errorString()));
        QCOMPARE(object->property("text").toString(), QString("Welcome, Ada"));
        QCOMPARE(object->property("items").toString(), QString("1,234,567 items"));
        // Bindings that read `preferences` re-evaluate when it changes.
        strings->setPreferences({"fr"});
        QCOMPARE(object->property("text").toString(), QString("Bienvenue, Ada"));
        QCOMPARE(object->property("items").toString(), QLocale("fr").toString(1234567) + " éléments");

        // Every shared case through the invokables a QML file would call.
        for (const auto& value : cases) {
            const QJsonObject c = value.toObject();
            const QString message = c["message"].toString();
            if (message.startsWith('$')) continue;
            const QJsonArray a = c["arguments"].toArray();
            strings->setPreferences(preferences(c));
            QString actual;
            bool ok = false;
            if (message == "welcome") ok = QMetaObject::invokeMethod(strings, "welcome", Q_RETURN_ARG(QString, actual), Q_ARG(QString, a[0].toString()));
            else if (message == "items.count") ok = QMetaObject::invokeMethod(strings, "itemsCount", Q_RETURN_ARG(QString, actual), Q_ARG(int, a[0].toInt()));
            else if (message == "reordered") ok = QMetaObject::invokeMethod(strings, "reordered", Q_RETURN_ARG(QString, actual), Q_ARG(QString, a[0].toString()), Q_ARG(int, a[1].toInt()));
            else if (message == "literal") ok = QMetaObject::invokeMethod(strings, "literal", Q_RETURN_ARG(QString, actual));
            QVERIFY2(ok, qPrintable(c["id"].toString()));
            check(c["id"].toString(), actual, c);
        }
        object.reset();
        AppleproofStrings::setResolver(nullptr);
    }
};

QTEST_MAIN(TstSharedCases)
#include "tst_shared_cases.moc"
