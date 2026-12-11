package org.aurelex.pocket.dictionary;

/** Dictionary Client: Tesseract OCR, implemented natively in libaurelex (OcrJni.cpp). */
final class OcrEngine {
    private OcrEngine() {}

    /**
     * Recognizes {@code bitmap} (ARGB_8888) with the given languages ("eng+deu").
     * Returns one word per line, "text\tleft\ttop\tright\tbottom" in bitmap
     * pixels, or "ERR:message".
     */
    static String recognize(android.graphics.Bitmap bitmap, String tessdataDir, String langs) {
        try {
            return nativeRecognize(bitmap, tessdataDir, langs);
        } catch (Throwable t) {
            return "ERR:OCR is not available (" + t + ")";
        }
    }

    private static native String nativeRecognize(android.graphics.Bitmap bitmap, String tessdataDir, String langs);
}
