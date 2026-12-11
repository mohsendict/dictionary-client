package org.aurelex.pocket.dictionary;

import android.app.Application;
import android.content.Context;

/**
 * Dictionary Client: plain Application (no Qt, no native code). Its only job is
 * to install the crash recorder as early as Android allows, before any
 * activity, service or Qt class is touched, so even a crash in a constructor
 * or class initializer is written down for the crash-log screen.
 * Nothing in Qt's Java code depends on Qt's own QtApplication class.
 */
public class DcApplication extends Application {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        try {
            LauncherActivity.installJavaCrashHandler(base);
        } catch (Throwable ignored) {
        }
    }
}
