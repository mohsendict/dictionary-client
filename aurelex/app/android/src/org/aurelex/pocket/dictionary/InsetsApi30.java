package org.aurelex.pocket.dictionary;

/**
 * Dictionary Client 0.0.11: API 30+ inset queries. getSystemWindowInset*()
 * folds the IME into the bottom value on API 30+ (Motorola, Android 16:
 * raw=737 = keyboard, 102 = nav bar) and getWindowVisibleDisplayFrame() goes
 * stale under enforced edge-to-edge (visBottom=1651 with the keyboard hidden
 * -> dock lifted 635 px). Typed insets give the bars and the IME separately.
 * Only call behind SDK_INT >= 30.
 */
final class InsetsApi30 {
    private InsetsApi30() {}

    /** {left, top, right, bottom} of status/nav/caption bars plus cutout. */
    static int[] bars(android.view.WindowInsets wi) {
        android.graphics.Insets i = wi.getInsets(
                android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
        return new int[] {i.left, i.top, i.right, i.bottom};
    }

    /** Keyboard height from the display bottom, 0 when the IME is not visible. */
    static int imeBottom(android.view.WindowInsets wi) {
        if (!wi.isVisible(android.view.WindowInsets.Type.ime())) return 0;
        return wi.getInsets(android.view.WindowInsets.Type.ime()).bottom;
    }

    /**
     * 0.0.12: {left, top, right, bottom} for a plain native Activity under
     * Android 15+ enforced edge-to-edge: status/nav/caption bars + cutout,
     * with the bottom raised to the keyboard when it is taller (text fields).
     */
    static int[] barsAndIme(android.view.WindowInsets wi) {
        int[] b = bars(wi);
        b[3] = Math.max(b[3], imeBottom(wi));
        return b;
    }
}
