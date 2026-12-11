package org.aurelex.pocket.dictionary;

/**
 * Dictionary Client: "DC crash log" launcher entry. Runs in its own process
 * (":diag") so it opens even when the main process dies at start-up, and
 * always shows the last start-up report.
 */
public class CrashLogActivity extends LauncherActivity {
    @Override
    protected boolean forceReport() { return true; }
}
