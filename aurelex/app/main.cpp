#if defined(Q_OS_ANDROID)
#include <QJniObject>
#include <QtCore/qnativeinterface.h>
#endif
#include <QDir>
#include <QFile>
#include <QGuiApplication>
#include <QQmlApplicationEngine>
#include <QQmlContext>
#include <QStandardPaths>
#include <QStringList>
#include <QUrl>
#include <QDebug>
#include <QFontDatabase>
#include <QLocale>
#include <QTranslator>
#include <QtWebView/QtWebView>

#include "EngineController.hpp"

int main(int argc, char *argv[])
{
    // Text input uses the system IME (any keyboard). Full IME composing is
    // bypassed via displayText-driven suggestions (see main.qml) because Qt
    // 6.6's composing/extracted-text path breaks on Android 14+. If the
    // system keyboard ever proves unusable on some device, the embedded Qt
    // VirtualKeyboard is the fallback: re-enable the line below (and restore
    // the VK staging + InputPanel from git history, commit 7b26780).
    // qputenv("QT_IM_MODULE", QByteArray("qtvirtualkeyboard"));
    QtWebView::initialize();
    QGuiApplication app(argc, argv);

    // Localization: install the compiled catalog for the device's PRIMARY UI
    // language (embedded as :/i18n/aurelex_<lang>.qm, see the
    // qt_add_resources("i18n") call in CMakeLists.txt).
    //
    // Only the primary language may decide. On Android QLocale::uiLanguages()
    // returns the primary locale FOLLOWED BY every locale the APK ships
    // resources for (en/ru/ja from resConfigs), each expanded into region/script
    // forms. Iterating that whole list let an English-primary device fall
    // through to the ru/ja catalog, because English is the untranslated base and
    // has no .qm. So try the primary locale in full (ru_RU), then its language
    // code (ru), then stop at English (no translator) — non-fatal.
    QTranslator *translator = new QTranslator(&app);
    QString loadedLocale;
    const QString primaryLocale = QLocale().uiLanguages().value(0);
    if (!primaryLocale.isEmpty()) {
        const QString base = QString(primaryLocale).replace(QLatin1Char('-'), QLatin1Char('_'));
        const QStringList candidates = base.contains(QLatin1Char('_'))
            ? QStringList{ base, base.section(QLatin1Char('_'), 0, 0) }
            : QStringList{ base };
        for (const QString &candidate : candidates) {
            if (translator->load(QStringLiteral(":/i18n/aurelex_") + candidate)
                && app.installTranslator(translator)) {
                loadedLocale = candidate;
                break;
            }
        }
    }
    if (!loadedLocale.isEmpty())
        qInfo().nospace() << "[aurelex] using translation catalog: " << loadedLocale
                          << " for primary ui language " << primaryLocale;
    else
        qInfo().nospace() << "[aurelex] no matching translation catalog for "
                          << primaryLocale << "; using English base strings";

    QString effectiveUiLanguage = QStringLiteral("en");
    if (!loadedLocale.isEmpty()) {
        effectiveUiLanguage = loadedLocale;
        if (effectiveUiLanguage.contains(QLatin1Char('_')))
            effectiveUiLanguage = effectiveUiLanguage.section(QLatin1Char('_'), 0, 0);
    } else if (!primaryLocale.isEmpty()) {
        QString candidate = primaryLocale;
        if (candidate.contains(QLatin1Char('-')))
            candidate = candidate.section(QLatin1Char('-'), 0, 0);
        if (candidate == QStringLiteral("ru") || candidate == QStringLiteral("ja"))
            effectiveUiLanguage = candidate;
    }

    // Register the Material Icons font (bundled via qt_add_resources("fonts") in
    // CMakeLists.txt) so QML can render
    // glyphs with the "Material Icons" family. See qt-material-ui change design D6.
    const int fontId = QFontDatabase::addApplicationFont(
        QStringLiteral(":/fonts/MaterialIcons-Regular.ttf"));
    if (fontId < 0) {
        qWarning() << "[aurelex] failed to register Material Icons font";
    } else {
        qInfo() << "[aurelex] Material Icons font families:"
                << QFontDatabase::applicationFontFamilies(fontId);
    }

    // Material Symbols Outlined (subset): a small secondary icon font holding a
    // few glyphs the classic Material Icons set doesn't have (folder_open,
    // match_word, light_mode_auto, text_decrease and text_increase in the
    // Material Symbols design). Rendered
    // with the "Material Symbols Outlined" family. See the groups-tab-polish and
    // tri-state-theme-control changes.
    const int msFontId = QFontDatabase::addApplicationFont(
        QStringLiteral(":/fonts/MaterialSymbols-Outlined-subset.ttf"));
    if (msFontId < 0) {
        qWarning() << "[aurelex] failed to register Material Symbols font";
    } else {
        qInfo() << "[aurelex] Material Symbols font families:"
                << QFontDatabase::applicationFontFamilies(msFontId);
    }

#if defined(Q_OS_ANDROID)
    // Dictionary Client: run a storage-location move the user requested, before
    // the engine opens any dictionary or index (StorageLocation.java).
    {
        const QJniObject ctx = QNativeInterface::QAndroidApplication::context();
        const QJniObject r = QJniObject::callStaticObjectMethod(
            "org/aurelex/pocket/dictionary/StorageLocation", "applyPendingMove",
            "(Landroid/content/Context;)Ljava/lang/String;", ctx.object());
        if (r.isValid() && !r.toString().isEmpty())
            qInfo() << "[dictclient] storage:" << r.toString();
    }
#endif
    // Dictionary Client 0.0.6: everything the app writes lives in files/data,
    // which StorageLocation can move to another volume or a user-picked folder
    // (it is then a symlink). files/ itself keeps only start-up markers.
    const QString home = QStandardPaths::writableLocation(QStandardPaths::AppLocalDataLocation)
                         + QStringLiteral("/data");
    const QString staged = home + QStringLiteral("/staged");
    QDir().mkpath(home);
    QDir().mkpath(staged);

#if defined(Q_OS_ANDROID)
    // Dictionary Client: install the bundled Hunspell morphology (en, de, it,
    // fr, fa) into the dictionary folder once, so inflected forms resolve out
    // of the box. Stamped, so a set the user removes is not reinstalled.
    {
        QFile stamp(home + QStringLiteral("/morphology-installed-v1"));
        if (!stamp.exists()) {
            const QString dst = staged + QStringLiteral("/morphology");
            QDir().mkpath(dst);
            bool ok = true;
            for (const char *code : {"en_US", "de_DE", "it_IT", "fr_FR", "fa_IR"}) {
                for (const char *ext : {".aff", ".dic"}) {
                    const QString name = QString::fromLatin1(code) + QString::fromLatin1(ext);
                    const QString to = dst + QLatin1Char('/') + name;
                    if (QFile::exists(to)) continue;
                    if (!QFile::copy(QStringLiteral("assets:/morphology/") + name, to)) {
                        qWarning() << "[dictclient] morphology copy failed:" << name;
                        ok = false;
                    } else {
                        QFile::setPermissions(to, QFileDevice::ReadOwner | QFileDevice::WriteOwner);
                    }
                }
            }
            if (ok && stamp.open(QIODevice::WriteOnly)) stamp.close();
        }
    }
#endif

    EngineController engine;
    engine.initialize(home, staged);
    engine.setUiLanguage(effectiveUiLanguage);

    QQmlApplicationEngine qengine;
    qengine.rootContext()->setContextProperty("engine", &engine);
    qengine.load(QUrl(QStringLiteral("qrc:/Aurelex/main.qml")));
    if (qengine.rootObjects().isEmpty())
        return -1;

    return app.exec();
}