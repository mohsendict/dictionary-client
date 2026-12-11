package org.aurelex.pocket.dictionary;

/** Dictionary Client: API 30+ storage calls, kept out of classes Android 9/10 must load. */
final class StorageApi30 {
    private StorageApi30() {}
    static boolean isManager() { return android.os.Environment.isExternalStorageManager(); }
}
