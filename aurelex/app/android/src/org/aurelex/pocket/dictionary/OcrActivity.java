package org.aurelex.pocket.dictionary;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Dictionary Client: OCR. Takes a picture (CameraX) or a photo from the
 * gallery, recognizes it with Tesseract (native, in libaurelex) and shows the
 * words as tappable boxes; tapping one looks it up in the dictionaries.
 *
 * Language packs (tessdata_fast) are downloaded on first use with Android's own
 * HTTPS stack, or can be copied by hand into the data folder's tessdata/.
 */
public class OcrActivity extends ComponentActivity {
    static final String EXTRA_CAMERA = "camera";
    static final String EXTRA_TESSDATA = "tessdata";
    private static final String TAG = "DictClientOcr";
    private static final int REQ_CAMERA = 7101;
    private static final int REQ_PICK = 7102;
    private static final String[] LANGS = { "eng", "deu", "ita", "fra", "fas" };
    private static final String[] LANG_LABELS = { "EN", "DE", "IT", "FR", "FA" };
    private static final String PACK_URL = "https://github.com/tesseract-ocr/tessdata_fast/raw/main/";

    private final ExecutorService mWorker = Executors.newSingleThreadExecutor();
    private final Handler mUi = new Handler(Looper.getMainLooper());
    private File mTessdata;
    private FrameLayout mRoot;
    // 0.0.12: system-bar/cutout insets {l,t,r,b}; non-zero only on Android 15+
    // (enforced edge-to-edge). Chrome is padded by them, the preview stays
    // full-bleed behind the bars.
    private final int[] mIns = new int[4];
    private View mTopBar, mBottomBar;
    private TextView mStatus;
    private ProgressBar mBusy;
    private ImageCapture mCapture;
    private final boolean[] mSelected = new boolean[LANGS.length];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String dir = getIntent().getStringExtra(EXTRA_TESSDATA);
        if (dir == null || dir.isEmpty()) dir = new File(StorageLocation.dataDir(this), "tessdata").getAbsolutePath();
        mTessdata = new File(dir);
        mTessdata.mkdirs();

        final SharedPreferences p = getSharedPreferences("ocr", MODE_PRIVATE);
        final String sel = p.getString("langs", "eng");
        for (int i = 0; i < LANGS.length; i++) mSelected[i] = ("+" + sel + "+").contains("+" + LANGS[i] + "+");

        mRoot = new FrameLayout(this);
        mRoot.setBackgroundColor(Color.BLACK);
        setContentView(mRoot);
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            mRoot.setOnApplyWindowInsetsListener((v, wi) -> {
                final int[] b = InsetsApi30.bars(wi);
                System.arraycopy(b, 0, mIns, 0, 4);
                applyInsets();
                return wi;
            });
        }
        buildChrome();

        if (getIntent().getBooleanExtra(EXTRA_CAMERA, true)) startCamera();
        else pickPhoto();
    }

    private void applyInsets() {
        if (mTopBar != null) {
            mTopBar.setPadding(dp(8) + mIns[0], dp(8) + mIns[1], dp(8) + mIns[2], dp(8));
        }
        if (mStatus != null) {
            final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) mStatus.getLayoutParams();
            if (lp != null) {
                lp.topMargin = dp(56) + mIns[1];
                lp.leftMargin = mIns[0];
                lp.rightMargin = mIns[2];
                mStatus.setLayoutParams(lp);
            }
        }
        if (mBottomBar != null) {
            mBottomBar.setPadding(dp(16) + mIns[0], dp(16), dp(16) + mIns[2], dp(24) + mIns[3]);
        }
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    /** Language chips on top, status line, busy spinner. */
    private void buildChrome() {
        final LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setPadding(dp(8), dp(8), dp(8), dp(8));
        top.setBackgroundColor(0x99000000);
        for (int i = 0; i < LANGS.length; i++) {
            final int k = i;
            final Button b = new Button(this);
            b.setText(LANG_LABELS[i]);
            b.setAllCaps(false);
            styleChip(b, mSelected[i]);
            b.setOnClickListener(v -> {
                mSelected[k] = !mSelected[k];
                boolean any = false;
                for (boolean x : mSelected) any |= x;
                if (!any) mSelected[k] = true;
                styleChip(b, mSelected[k]);
                getSharedPreferences("ocr", MODE_PRIVATE).edit().putString("langs", langString()).apply();
            });
            final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            top.addView(b, lp);
        }
        mRoot.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        mStatus = new TextView(this);
        mStatus.setTextColor(Color.WHITE);
        mStatus.setTextSize(14);
        mStatus.setGravity(Gravity.CENTER);
        mStatus.setBackgroundColor(0x99000000);
        mStatus.setPadding(dp(12), dp(8), dp(12), dp(8));
        final FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        sp.topMargin = dp(56);
        mRoot.addView(mStatus, sp);
        mStatus.setVisibility(View.GONE);

        mBusy = new ProgressBar(this);
        mRoot.addView(mBusy, new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER));
        mBusy.setVisibility(View.GONE);
        mTopBar = top;
        applyInsets();
    }

    private void styleChip(Button b, boolean on) {
        b.setBackgroundColor(on ? 0xFF6EBEF0 : 0xFF2B2D31);
        b.setTextColor(on ? 0xFF0E1B26 : Color.WHITE);
    }

    private String langString() {
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < LANGS.length; i++)
            if (mSelected[i]) sb.append(sb.length() > 0 ? "+" : "").append(LANGS[i]);
        return sb.length() > 0 ? sb.toString() : "eng";
    }

    private void status(String s) {
        mUi.post(() -> {
            mStatus.setText(s);
            mStatus.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE);
        });
    }

    private void busy(boolean on) { mUi.post(() -> mBusy.setVisibility(on ? View.VISIBLE : View.GONE)); }

    // ------------------------------------------------------------- camera

    private void startCamera() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { Manifest.permission.CAMERA }, REQ_CAMERA);
            return;
        }
        final PreviewView pv = new PreviewView(this);
        mRoot.addView(pv, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        final LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER);
        bottom.setPadding(dp(16), dp(16), dp(16), dp(24));
        final Button gallery = new Button(this);
        gallery.setText("Photo");
        gallery.setAllCaps(false);
        gallery.setOnClickListener(v -> pickPhoto());
        final Button shoot = new Button(this);
        shoot.setText("Capture");
        shoot.setAllCaps(false);
        shoot.setBackgroundColor(0xFF6EBEF0);
        shoot.setTextColor(0xFF0E1B26);
        shoot.setOnClickListener(v -> capture());
        bottom.addView(gallery, new LinearLayout.LayoutParams(dp(110), dp(52)));
        final View gap = new View(this);
        bottom.addView(gap, new LinearLayout.LayoutParams(dp(24), 1));
        bottom.addView(shoot, new LinearLayout.LayoutParams(dp(140), dp(52)));
        mRoot.addView(bottom, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        mBottomBar = bottom;
        applyInsets();
        mRoot.requestApplyInsets();

        final com.google.common.util.concurrent.ListenableFuture<ProcessCameraProvider> f =
                ProcessCameraProvider.getInstance(this);
        f.addListener(() -> {
            try {
                final ProcessCameraProvider provider = f.get();
                final Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(pv.getSurfaceProvider());
                mCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build();
                provider.unbindAll();
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, mCapture);
                status("Point at the text and tap Capture");
            } catch (Exception e) {
                status("Camera unavailable: " + e.getMessage());
            }
        }, getMainExecutor());
    }

    private void capture() {
        if (mCapture == null) return;
        busy(true);
        mCapture.takePicture(mWorker, new ImageCapture.OnImageCapturedCallback() {
            @Override
            public void onCaptureSuccess(ImageProxy image) {
                Bitmap bmp = null;
                try {
                    final java.nio.ByteBuffer buf = image.getPlanes()[0].getBuffer();
                    final byte[] bytes = new byte[buf.remaining()];
                    buf.get(bytes);
                    bmp = decodeScaled(bytes, 2200);
                    final int rot = image.getImageInfo().getRotationDegrees();
                    if (bmp != null && rot != 0) {
                        final Matrix m = new Matrix();
                        m.postRotate(rot);
                        bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                    }
                } catch (Exception e) {
                    status("Capture failed: " + e.getMessage());
                } finally {
                    image.close();
                }
                if (bmp != null) recognize(bmp);
                else busy(false);
            }

            @Override
            public void onError(ImageCaptureException e) {
                busy(false);
                status("Capture failed: " + e.getMessage());
            }
        });
    }

    // ------------------------------------------------------------- gallery

    private void pickPhoto() {
        try {
            final Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(i, "Choose a photo"), REQ_PICK);
        } catch (Exception e) {
            status("No photo picker available");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            if (mCapture == null) finish();
            return;
        }
        final Uri uri = data.getData();
        busy(true);
        mWorker.execute(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                final java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                final byte[] b = new byte[65536];
                int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                final Bitmap bmp = decodeScaled(bo.toByteArray(), 2200);
                if (bmp == null) { busy(false); status("Cannot read that image"); return; }
                recognize(rotateByExif(bmp, bo.toByteArray()));
            } catch (Exception e) {
                busy(false);
                status("Cannot read that image: " + e.getMessage());
            }
        });
    }

    private static Bitmap rotateByExif(Bitmap bmp, byte[] bytes) {
        try {
            final android.media.ExifInterface ex = new android.media.ExifInterface(new java.io.ByteArrayInputStream(bytes));
            final int o = ex.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
            final int deg = o == 6 ? 90 : o == 3 ? 180 : o == 8 ? 270 : 0;
            if (deg == 0) return bmp;
            final Matrix m = new Matrix();
            m.postRotate(deg);
            return Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
        } catch (Exception e) {
            return bmp;
        }
    }

    private static Bitmap decodeScaled(byte[] bytes, int maxSide) {
        final BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / sample > maxSide) sample *= 2;
        final BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        o2.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o2);
    }

    // ------------------------------------------------------------- OCR

    private void recognize(final Bitmap bmp) {
        mWorker.execute(() -> {
            final String langs = langString();
            if (!ensurePacks(langs)) { busy(false); return; }
            status("Reading text…");
            final String res = OcrEngine.recognize(bmp, mTessdata.getAbsolutePath(), langs);
            busy(false);
            final List<Word> words = parse(res);
            if (words.isEmpty()) {
                status(res != null && res.startsWith("ERR:") ? res.substring(4) : "No text found. Try again closer and steadier.");
                return;
            }
            status("Tap a word to look it up");
            mUi.post(() -> showWords(bmp, words));
        });
    }

    /** Downloads missing tessdata_fast packs; false when a pack is still missing. */
    private boolean ensurePacks(String langs) {
        for (String l : langs.split("\\+")) {
            final File f = new File(mTessdata, l + ".traineddata");
            if (f.exists() && f.length() > 1000) continue;
            status("Downloading " + l + " language pack…");
            final File tmp = new File(mTessdata, l + ".traineddata.part");
            try {
                HttpURLConnection c = null;
                String url = PACK_URL + l + ".traineddata";
                for (int hop = 0; hop < 5; hop++) {
                    c = (HttpURLConnection) new URL(url).openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(30000);
                    final int code = c.getResponseCode();
                    if (code >= 300 && code < 400) {
                        url = c.getHeaderField("Location");
                        c.disconnect();
                        continue;
                    }
                    if (code != 200) throw new java.io.IOException("HTTP " + code);
                    break;
                }
                try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                    final byte[] b = new byte[65536];
                    int n;
                    long got = 0;
                    final long total = c.getContentLengthLong();
                    while ((n = in.read(b)) > 0) {
                        out.write(b, 0, n);
                        got += n;
                        if (total > 0) status("Downloading " + l + " language pack… " + (got * 100 / total) + "%");
                    }
                }
                if (!tmp.renameTo(f)) throw new java.io.IOException("cannot save " + f);
            } catch (Exception e) {
                tmp.delete();
                status("Could not download the " + l + " language pack (" + e.getMessage() + "). "
                        + "Connect to the internet, or copy " + l + ".traineddata into " + mTessdata.getAbsolutePath());
                return false;
            }
        }
        return true;
    }

    private static final class Word {
        String text;
        RectF box;
    }

    /** Native result: one word per line, "text\tleft\ttop\tright\tbottom". */
    private static List<Word> parse(String res) {
        final List<Word> out = new ArrayList<>();
        if (res == null || res.startsWith("ERR:")) return out;
        for (String line : res.split("\n")) {
            final String[] p = line.split("\t");
            if (p.length < 5) continue;
            try {
                final Word w = new Word();
                w.text = p[0].trim();
                w.box = new RectF(Float.parseFloat(p[1]), Float.parseFloat(p[2]),
                        Float.parseFloat(p[3]), Float.parseFloat(p[4]));
                if (!w.text.isEmpty()) out.add(w);
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    private void showWords(Bitmap bmp, List<Word> words) {
        if (mCapture != null) {
            try {
                ProcessCameraProvider.getInstance(this).get().unbindAll();
            } catch (Exception ignored) {
            }
            mCapture = null;
        }
        // Keep the chrome (chips, status) on top of the new page view.
        final WordView wv = new WordView(this, bmp, words);
        mRoot.removeAllViews();
        mBottomBar = null;
        mRoot.addView(wv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        buildChrome();
        status("Tap a word to look it up");
    }

    private void lookUp(String word) {
        final String w = word.replaceAll("^[\\p{Punct}«»“”„‚‘’…—–]+|[\\p{Punct}«»“”„‚‘’…—–]+$", "");
        if (w.isEmpty()) return;
        getSharedPreferences("intent", Context.MODE_PRIVATE).edit().clear().putString("lookupText", w).commit();
        final Intent i = new Intent(this, AurelexActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception ignored) {
        }
        finish();
    }

    /** The photo with tappable word boxes. */
    private final class WordView extends View {
        private final Bitmap bmp;
        private final List<Word> words;
        private final Matrix m = new Matrix();
        private final Paint box = new Paint();
        private final Paint fill = new Paint();

        WordView(Context c, Bitmap b, List<Word> w) {
            super(c);
            bmp = b;
            words = w;
            box.setStyle(Paint.Style.STROKE);
            box.setStrokeWidth(dp(1));
            box.setColor(0xCC6EBEF0);
            fill.setColor(0x336EBEF0);
        }

        @Override
        protected void onDraw(Canvas c) {
            final float s = Math.min(getWidth() / (float) bmp.getWidth(), getHeight() / (float) bmp.getHeight());
            m.reset();
            m.postScale(s, s);
            m.postTranslate((getWidth() - bmp.getWidth() * s) / 2f, (getHeight() - bmp.getHeight() * s) / 2f);
            c.drawBitmap(bmp, m, null);
            final RectF r = new RectF();
            for (Word w : words) {
                m.mapRect(r, w.box);
                c.drawRect(r, fill);
                c.drawRect(r, box);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() != MotionEvent.ACTION_UP) return true;
            final RectF r = new RectF();
            Word best = null;
            float bestD = Float.MAX_VALUE;
            for (Word w : words) {
                m.mapRect(r, w.box);
                final float pad = dp(6);
                if (e.getX() >= r.left - pad && e.getX() <= r.right + pad
                        && e.getY() >= r.top - pad && e.getY() <= r.bottom + pad) {
                    final float d = Math.abs(e.getX() - r.centerX()) + Math.abs(e.getY() - r.centerY());
                    if (d < bestD) { bestD = d; best = w; }
                }
            }
            if (best != null) lookUp(best.text);
            return true;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_CAMERA) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startCamera();
            else {
                Toast.makeText(this, "Camera permission is needed to read text. Choose a photo instead.",
                        Toast.LENGTH_LONG).show();
                pickPhoto();
            }
        }
    }

    @Override
    protected void onDestroy() {
        mWorker.shutdownNow();
        super.onDestroy();
    }
}
