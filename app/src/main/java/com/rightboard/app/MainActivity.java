package com.rightboard.app;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.view.WindowManager;
import android.webkit.PermissionRequest;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebViewClient;
import java.util.ArrayList;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.io.File;
import java.io.FileInputStream;
import java.util.Locale;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.OutputStream;

public class MainActivity extends Activity {
    private static final String HOME = "https://appassets.local/index.html";
    private ValueCallback<Uri[]> fileCallback;
    private PermissionRequest pending;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        WebView web = new WebView(this);
        board = web;
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.addJavascriptInterface(new Saver(), "Android");
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        // The page is served from inside the app, so camera and microphone get a secure origin.
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri url = r.getUrl();
                if (!"appassets.local".equals(url.getHost())) return null;
                String path = url.getPath().substring(1);
                String type = path.endsWith(".html") ? "text/html"
                        : path.endsWith("js") ? "text/javascript"
                        : path.endsWith(".wasm") ? "application/wasm"
                        : "application/octet-stream";
                try {
                    return new WebResourceResponse(type, type.startsWith("text/") ? "utf-8" : null, getAssets().open(path));
                } catch (Exception e) {
                    return null;
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> askPermission(request));
            }

            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                try {
                    Intent pick = p.createIntent();
                    if (p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    startActivityForResult(pick, 1);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });
        root = new FrameLayout(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        web.loadUrl(HOME);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == 2 && pickedFrom != null) {
            final Uri from = pickedFrom;
            pickedFrom = null;
            if (result != RESULT_OK || data == null || data.getData() == null) {
                toast("Kept in Downloads/Right IAS Academy");
                return;
            }
            final Uri to = data.getData();
            new Thread(() -> {
                try (java.io.InputStream in = getContentResolver().openInputStream(from);
                     OutputStream copy = getContentResolver().openOutputStream(to)) {
                    byte[] piece = new byte[65536];
                    for (int n; (n = in.read(piece)) > 0; ) copy.write(piece, 0, n);
                    getContentResolver().delete(from, null, null);
                    runOnUiThread(() -> toast("Saved in the place you chose"));
                } catch (Exception e) {
                    runOnUiThread(() -> toast("Could not copy. The file is in Downloads/Right IAS Academy"));
                }
            }).start();
            return;
        }
        if (request == 1 && fileCallback != null) {
            Uri[] chosen = WebChromeClient.FileChooserParams.parseResult(result, data);
            if (result == RESULT_OK && data != null && data.getClipData() != null) {
                chosen = new Uri[data.getClipData().getItemCount()];
                for (int i = 0; i < chosen.length; i++) chosen[i] = data.getClipData().getItemAt(i).getUri();
            }
            fileCallback.onReceiveValue(chosen);
            fileCallback = null;
        }
    }

    private Uri pickedFrom;
    private FrameLayout root;
    private TextToSpeech speech;

    private void spoken(String id, String data, String error) {
        runOnUiThread(() -> board.evaluateJavascript("window.__tts && window.__tts('" + id + "'," +
                (data == null ? "null" : "'" + data + "'") + "," + (error == null ? "null" : "'" + error + "'") + ")", null));
    }

    private void speakToFile(String id, String text, String lang, float pitch, float rate) {
        File file = new File(getCacheDir(), "speech.wav");
        speech.setLanguage(Locale.forLanguageTag(lang));
        speech.setPitch(pitch);
        speech.setSpeechRate(rate);
        speech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String u) { }

            @Override
            public void onDone(String u) {
                try (FileInputStream in = new FileInputStream(file)) {
                    byte[] all = new byte[(int) file.length()];
                    int at = 0;
                    while (at < all.length) {
                        int n = in.read(all, at, all.length - at);
                        if (n < 0) break;
                        at += n;
                    }
                    spoken(id, Base64.encodeToString(all, Base64.NO_WRAP), null);
                } catch (Exception e) {
                    spoken(id, null, "read");
                }
            }

            @Override
            public void onError(String u) {
                spoken(id, null, "voice");
            }
        });
        if (speech.isLanguageAvailable(Locale.forLanguageTag(lang)) < TextToSpeech.LANG_AVAILABLE
                || speech.synthesizeToFile(text, new Bundle(), file, id) != TextToSpeech.SUCCESS) {
            spoken(id, null, "language");
        }
    }
    private LinearLayout browser;
    private WebView page;
    private WebView board;

    /* A second web view on top of the board, on the left, so the camera stays visible on the right.
       It has no access to the board. */
    private void showBrowser(String url, int widthPercent) {
        if (browser == null) {
            browser = new LinearLayout(this);
            browser.setOrientation(LinearLayout.VERTICAL);
            browser.setBackgroundColor(0xFF10264A);
            LinearLayout bar = new LinearLayout(this);
            page = new WebView(this);
            page.getSettings().setJavaScriptEnabled(true);
            page.getSettings().setDomStorageEnabled(true);
            page.getSettings().setBuiltInZoomControls(true);
            page.getSettings().setDisplayZoomControls(false);
            page.getSettings().setAllowFileAccess(false);
            page.getSettings().setAllowContentAccess(false);
            page.setWebViewClient(new WebViewClient() {
                @Override
                public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                    String scheme = r.getUrl().getScheme();
                    return !("http".equals(scheme) || "https".equals(scheme));
                }
            });
            addButton(bar, "Back", () -> { if (page.canGoBack()) page.goBack(); });
            addButton(bar, "Forward", () -> { if (page.canGoForward()) page.goForward(); });
            addButton(bar, "Reload", () -> page.reload());
            addButton(bar, "Close", () -> browser.setVisibility(View.GONE));
            browser.addView(bar, new LinearLayout.LayoutParams(-1, -2));
            browser.addView(page, new LinearLayout.LayoutParams(-1, 0, 1f));
            root.addView(browser);
        }
        int width = widthPercent >= 100 ? -1 : root.getWidth() * widthPercent / 100;
        browser.setLayoutParams(new FrameLayout.LayoutParams(width, -1));
        browser.setVisibility(View.VISIBLE);
        page.loadUrl(url);
    }

    private void addButton(LinearLayout bar, String text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setOnClickListener(v -> action.run());
        bar.addView(button, new LinearLayout.LayoutParams(0, -2, 1f));
    }

    @Override
    public void onBackPressed() {
        if (browser != null && browser.getVisibility() == View.VISIBLE) {
            if (page.canGoBack()) page.goBack();
            else browser.setVisibility(View.GONE);
        } else {
            // The back key asks before closing, the same as the Exit button.
            board.evaluateJavascript("!!(window.askExit && window.askExit())", shown -> {
                if (!"true".equals(shown)) finish();
            });
        }
    }

    private static String androidName(String resource) {
        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)) return android.Manifest.permission.CAMERA;
        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)) return android.Manifest.permission.RECORD_AUDIO;
        return null;
    }

    private void askPermission(PermissionRequest request) {
        ArrayList<String> needed = new ArrayList<>();
        for (String resource : request.getResources()) {
            String p = androidName(resource);
            if (p == null) {
                request.deny();
                return;
            }
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) needed.add(p);
        }
        if (needed.isEmpty()) {
            request.grant(request.getResources());
            return;
        }
        if (pending != null) pending.deny();
        pending = request;
        requestPermissions(needed.toArray(new String[0]), 2);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (code != 2 || pending == null) return;
        boolean ok = results.length > 0;
        for (int r : results) ok = ok && r == PackageManager.PERMISSION_GRANTED;
        if (ok) pending.grant(pending.getResources());
        else pending.deny();
        pending = null;
    }

    private void toast(String text) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, text, Toast.LENGTH_LONG).show());
    }

    /** Saves files into Downloads, piece by piece, and can share them. */
    private class Saver {
        private Uri uri;
        private OutputStream out;
        private String name;
        private String mime;

        @JavascriptInterface
        public boolean begin(String fileName, String fileMime) {
            try {
                name = fileName;
                mime = fileMime;
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, name);
                values.put(MediaStore.Downloads.MIME_TYPE, mime);
                String sub = mime.equals("application/pdf") ? "PDF"
                        : mime.startsWith("video/") ? "Videos"
                        : mime.startsWith("audio/") ? "Audio"
                        : mime.startsWith("image/") ? "Images"
                        : mime.equals("application/zip") ? "Projects" : "Boards";
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Right IAS Academy/" + sub);
                uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                out = getContentResolver().openOutputStream(uri);
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public boolean chunk(String base64) {
            try {
                out.write(Base64.decode(base64, Base64.DEFAULT));
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public void end(boolean share) {
            try {
                out.close();
            } catch (Exception e) {
                toast("Could not save the file");
                return;
            }
            if (!share) {
                toast("Saved in Downloads/Right IAS Academy: " + name);
                return;
            }
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType(mime);
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            runOnUiThread(() -> startActivity(Intent.createChooser(send, "Share")));
        }

        /** Like end(), then lets the person choose where the file should go. */
        @JavascriptInterface
        public void endPick() {
            try {
                out.close();
            } catch (Exception e) {
                toast("Could not save the file");
                return;
            }
            pickedFrom = uri;
            Intent keep = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            keep.addCategory(Intent.CATEGORY_OPENABLE);
            keep.setType(mime);
            keep.putExtra(Intent.EXTRA_TITLE, name);
            final String fileName = name;
            runOnUiThread(() -> {
                try {
                    startActivityForResult(keep, 2);
                } catch (Exception e) {
                    toast("Saved in Downloads/Right IAS Academy: " + fileName);
                }
            });
        }

        @JavascriptInterface
        public void tts(String id, String text, String lang, float pitch, float rate) {
            if (!id.matches("s[0-9]+")) return;
            runOnUiThread(() -> {
                if (speech != null) {
                    speakToFile(id, text, lang, pitch, rate);
                    return;
                }
                speech = new TextToSpeech(MainActivity.this, status -> {
                    if (status == TextToSpeech.SUCCESS) speakToFile(id, text, lang, pitch, rate);
                    else {
                        speech = null;
                        spoken(id, null, "engine");
                    }
                });
            });
        }

        @JavascriptInterface
        public void exitApp() {
            runOnUiThread(() -> finishAndRemoveTask());
        }

        @JavascriptInterface
        public void orientation(String mode) {
            runOnUiThread(() -> setRequestedOrientation(
                    "auto".equals(mode) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                    : "portrait".equals(mode) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    : "landscape".equals(mode) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    : "lock".equals(mode) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED
                    : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        }

        @JavascriptInterface
        public void fullScreen(boolean on) {
            runOnUiThread(() -> getWindow().getDecorView().setSystemUiVisibility(on
                    ? android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                        | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    : 0));
        }

        @JavascriptInterface
        public void openWeb(String url, int widthPercent) {
            if (!url.startsWith("http://") && !url.startsWith("https://")) return;
            runOnUiThread(() -> showBrowser(url, widthPercent));
        }

        /** Meet, Zoom and YouTube need their own apps or the phone's browser. */
        @JavascriptInterface
        public void openOutside(String url) {
            if (!url.startsWith("https://")) return;
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception e) {
                    toast("No app can open this link");
                }
            });
        }

        @JavascriptInterface
        public void keepOn(boolean on) {
            runOnUiThread(() -> {
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }
    }
}
