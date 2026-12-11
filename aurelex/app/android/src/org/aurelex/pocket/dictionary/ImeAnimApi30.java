package org.aurelex.pocket.dictionary;

/**
 * Dictionary Client: every API 30+ inset-animation type lives here, so the
 * activity class never names one. Only call these behind SDK_INT >= 30.
 */
final class ImeAnimApi30 {
    private ImeAnimApi30() {}

    static Object create(final AurelexActivity owner) {
        return new android.view.WindowInsetsAnimation.Callback(
                android.view.WindowInsetsAnimation.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            @Override
            public android.view.WindowInsetsAnimation.Bounds onStart(
                    android.view.WindowInsetsAnimation animation,
                    android.view.WindowInsetsAnimation.Bounds bounds) {
                if ((animation.getTypeMask() & android.view.WindowInsets.Type.ime()) != 0) owner.imeAnimStarted();
                return bounds;
            }

            @Override
            public void onEnd(android.view.WindowInsetsAnimation animation) {
                if ((animation.getTypeMask() & android.view.WindowInsets.Type.ime()) != 0) owner.imeAnimEnded();
            }

            @Override
            public android.view.WindowInsets onProgress(
                    android.view.WindowInsets insets,
                    java.util.List<android.view.WindowInsetsAnimation> running) {
                return insets;
            }
        };
    }

    static void attach(android.view.View decor, Object callback) {
        decor.setWindowInsetsAnimationCallback((android.view.WindowInsetsAnimation.Callback) callback);
    }

    static boolean imeVisible(android.view.WindowInsets wi) {
        return wi.isVisible(android.view.WindowInsets.Type.ime());
    }
}
