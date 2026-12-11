package pl.b1.trener;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.content.res.AssetFileDescriptor;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {
    static final String HOST = "app.local";
    static final int REQ_FILES = 1, REQ_SPEECH = 2;
    WebView web;
    TextToSpeech tts;
    boolean ttsReady;
    ValueCallback<Uri[]> fileCb;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.addJavascriptInterface(new Bridge(), "AndroidB1");
        web.setWebViewClient(new WebViewClient() {
            // Serves the bundled page from assets under a fixed https origin so fetch and IndexedDB work.
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (!HOST.equals(u.getHost())) return null;
                String path = u.getPath();
                if (path == null || path.equals("/")) path = "/index.html";
                if (path.startsWith("/audio/")) return audio(path, r.getRequestHeaders().get("Range"));
                try {
                    InputStream in = getAssets().open("www" + path);
                    return new WebResourceResponse(mime(path), "utf-8", in);
                } catch (Exception e) {
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Not found", null, null);
                }
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (HOST.equals(r.getUrl().getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (Exception ignored) { }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("audio/*");
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try { startActivityForResult(Intent.createChooser(i, "MP3"), REQ_FILES); }
                catch (Exception e) { fileCb = null; return false; }
                return true;
            }
        });
        tts = new TextToSpeech(this, st -> {
            ttsReady = st == TextToSpeech.SUCCESS;
            if (ttsReady) {
                tts.setLanguage(new Locale("pl", "PL"));
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    public void onStart(String id) { }
                    public void onDone(String id) { done(id); }
                    public void onError(String id) { done(id); }
                    public void onStop(String id, boolean interrupted) { done(id); }
                });
            }
        });
        if (b != null) web.restoreState(b);
        else web.loadUrl("https://" + HOST + "/index.html");
    }

    // Serves bundled MP3s with byte ranges so the player can seek inside a 30-minute recording.
    WebResourceResponse audio(String path, String range) {
        try {
            AssetFileDescriptor fd = getAssets().openFd("www" + path);
            long len = fd.getLength(), start = 0, end = len - 1;
            if (range != null && range.startsWith("bytes=")) {
                String[] p = range.substring(6).split(",")[0].trim().split("-", 2);
                if (!p[0].isEmpty()) start = Long.parseLong(p[0]);
                else if (p.length > 1 && !p[1].isEmpty()) start = Math.max(0, len - Long.parseLong(p[1]));
                if (!p[0].isEmpty() && p.length > 1 && !p[1].isEmpty()) end = Math.min(len - 1, Long.parseLong(p[1]));
            }
            InputStream in = fd.createInputStream();
            long skip = start;
            while (skip > 0) { long k = in.skip(skip); if (k <= 0) break; skip -= k; }
            final long count = end - start + 1;
            InputStream limited = new FilterInputStream(in) {
                long left = count;
                @Override public int read() throws IOException { if (left <= 0) return -1; int c = super.read(); if (c >= 0) left--; return c; }
                @Override public int read(byte[] b, int off, int n) throws IOException {
                    if (left <= 0) return -1;
                    int c = super.read(b, off, (int) Math.min(n, left));
                    if (c > 0) left -= c;
                    return c;
                }
            };
            Map<String, String> h = new HashMap<>();
            h.put("Accept-Ranges", "bytes");
            h.put("Content-Length", String.valueOf(count));
            if (range == null) return new WebResourceResponse("audio/mpeg", null, 200, "OK", h, limited);
            h.put("Content-Range", "bytes " + start + "-" + end + "/" + len);
            return new WebResourceResponse("audio/mpeg", null, 206, "Partial Content", h, limited);
        } catch (Exception e) {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not found", null, null);
        }
    }

    void done(String id) {
        if (id.contains("_")) return;
        js("window.__ttsDone&&window.__ttsDone(" + jsStr(id) + ")");
    }

    void js(String code) { runOnUiThread(() -> web.evaluateJavascript(code, null)); }

    static String jsStr(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "") + "\"";
    }

    static String mime(String p) {
        if (p.endsWith(".html")) return "text/html";
        if (p.endsWith(".json")) return "application/json";
        if (p.endsWith(".png")) return "image/png";
        if (p.endsWith(".js")) return "text/javascript";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".mp3")) return "audio/mpeg";
        return "application/octet-stream";
    }

    class Bridge {
        @JavascriptInterface
        public boolean hasTts() { return ttsReady; }

        @JavascriptInterface
        public boolean hasAudio(String name) {
            try { getAssets().openFd("www/audio/" + name).close(); return true; } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public void speak(String text, String id) {
            if (!ttsReady) { done(id); return; }
            tts.stop();
            String[] parts = text.split("\n+");
            int max = Math.max(200, TextToSpeech.getMaxSpeechInputLength() - 50);
            ArrayList<String> chunks = new ArrayList<>();
            for (String p : parts) {
                p = p.trim();
                while (p.length() > max) { chunks.add(p.substring(0, max)); p = p.substring(max); }
                if (!p.isEmpty()) chunks.add(p);
            }
            if (chunks.isEmpty()) { done(id); return; }
            for (int i = 0; i < chunks.size(); i++) {
                String uid = i == chunks.size() - 1 ? id : id + "_" + i;
                tts.speak(chunks.get(i), TextToSpeech.QUEUE_ADD, null, uid);
            }
        }

        @JavascriptInterface
        public void stopSpeak() { if (ttsReady) tts.stop(); }

        @JavascriptInterface
        public void listen() {
            runOnUiThread(() -> {
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pl-PL");
                i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Mów po polsku…");
                try { startActivityForResult(i, REQ_SPEECH); }
                catch (Exception e) { js("window.__dict&&window.__dict('unavailable','')"); }
            });
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FILES && fileCb != null) {
            Uri[] out = null;
            if (res == RESULT_OK && data != null) {
                ClipData cd = data.getClipData();
                if (cd != null) {
                    out = new Uri[cd.getItemCount()];
                    for (int i = 0; i < out.length; i++) out[i] = cd.getItemAt(i).getUri();
                } else if (data.getData() != null) out = new Uri[]{data.getData()};
            }
            fileCb.onReceiveValue(out);
            fileCb = null;
        } else if (req == REQ_SPEECH) {
            ArrayList<String> r = data == null ? null : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (res == RESULT_OK && r != null && !r.isEmpty()) js("window.__dict&&window.__dict('final'," + jsStr(r.get(0)) + ")");
            else js("window.__dict&&window.__dict('stopped','')");
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); web.saveState(b); }

    @Override
    public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }

    @Override
    protected void onDestroy() { if (tts != null) tts.shutdown(); super.onDestroy(); }
}
