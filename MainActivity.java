package com.snapmovie.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.webkit.WebViewAssetLoader;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Snap Movie: the editor UI lives in assets/index.html and runs in a WebView.
 * This activity adds the phone features the page needs:
 *  - picking photos, videos and songs from the phone
 *  - voice commands through Android's speech recognizer
 *  - saving the exported movie to the gallery (Movies/Snap Movie)
 */
public class MainActivity extends ComponentActivity {

    private static final String HOST = "appassets.androidplatform.net";
    private static final String START_URL = "https://" + HOST + "/assets/index.html";

    private WebView web;
    private ValueCallback<Uri[]> fileCallback;
    private SpeechRecognizer recognizer;

    // Export being written in chunks from the page
    private File saveFile;
    private OutputStream saveOut;
    private String saveName;
    private String saveMime;

    private final ActivityResultLauncher<Intent> pickFiles = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (fileCallback == null) return;
                Uri[] uris = null;
                Intent data = result.getData();
                if (result.getResultCode() == RESULT_OK && data != null) {
                    if (data.getClipData() != null) {
                        int n = data.getClipData().getItemCount();
                        uris = new Uri[n];
                        for (int i = 0; i < n; i++) uris[i] = data.getClipData().getItemAt(i).getUri();
                    } else if (data.getData() != null) {
                        uris = new Uri[]{data.getData()};
                    }
                }
                fileCallback.onReceiveValue(uris);
                fileCallback = null;
            });

    private final ActivityResultLauncher<String> askMic = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startListening();
                } else {
                    Toast.makeText(this, "Allow the microphone to use voice commands.", Toast.LENGTH_LONG).show();
                    emit("state", "idle", null);
                }
            });

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#141217"));
        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#141217"));
        root.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        // Keep the page clear of the status bar, navigation bar and keyboard
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets s = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(s.left, s.top, s.right, s.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(true);

        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return loader.shouldInterceptRequest(request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (HOST.equals(u.getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (ActivityNotFoundException ignored) {
                }
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;

                List<String> types = new ArrayList<>();
                for (String t : params.getAcceptTypes()) {
                    if (t == null) continue;
                    for (String part : t.split(",")) {
                        part = part.trim();
                        if (!part.isEmpty()) types.add(part);
                    }
                }
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                if (types.size() == 1) {
                    i.setType(types.get(0));
                } else {
                    i.setType("*/*");
                    if (!types.isEmpty()) i.putExtra(Intent.EXTRA_MIME_TYPES, types.toArray(new String[0]));
                }
                if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                }
                try {
                    pickFiles.launch(i);
                } catch (ActivityNotFoundException e) {
                    fileCallback = null;
                    callback.onReceiveValue(null);
                }
                return true;
            }
        });

        web.addJavascriptInterface(new Bridge(), "SnapBridge");

        // Back button: close the export window first, then leave the app
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                web.evaluateJavascript("window.__snapBack?window.__snapBack():false", value -> {
                    if (!"true".equals(value)) finish();
                });
            }
        });

        if (savedInstanceState == null) web.loadUrl(START_URL);
        else web.restoreState(savedInstanceState);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        web.saveState(outState);
    }

    @Override
    protected void onPause() {
        super.onPause();
        web.evaluateJavascript("window.__snapPause&&window.__snapPause()", null);
        if (recognizer != null) recognizer.cancel();
    }

    @Override
    protected void onDestroy() {
        if (recognizer != null) recognizer.destroy();
        closeSave(true);
        web.destroy();
        super.onDestroy();
    }

    // ---------- voice ----------

    private void startListening() {
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) { emit("state", "listening", null); }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float rmsdB) { }
                @Override public void onBufferReceived(byte[] buffer) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onEvent(int eventType, Bundle params) { }

                @Override
                public void onPartialResults(Bundle b) {
                    String text = first(b);
                    if (text != null) emit("partial", null, text);
                }

                @Override
                public void onResults(Bundle b) {
                    String text = first(b);
                    if (text != null) emit("final", null, text);
                    emit("state", "idle", null);
                }

                @Override
                public void onError(int error) {
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        Toast.makeText(MainActivity.this, "Allow the microphone to use voice commands.", Toast.LENGTH_LONG).show();
                    }
                    emit("state", "idle", null);
                }
            });
        }
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        recognizer.startListening(i);
    }

    private static String first(Bundle b) {
        if (b == null) return null;
        ArrayList<String> list = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return list == null || list.isEmpty() ? null : list.get(0);
    }

    /** Sends a dictation event to the page: emit(type, {state} or {text}). */
    private void emit(String type, String state, String text) {
        JSONObject p = new JSONObject();
        try {
            if (state != null) p.put("state", state);
            if (text != null) p.put("text", text);
        } catch (JSONException ignored) {
        }
        String js = "window.__snapNative&&window.__snapNative.emit(" + JSONObject.quote(type) + "," + p + ")";
        runOnUiThread(() -> web.evaluateJavascript(js, null));
    }

    // ---------- saving the movie ----------

    private void closeSave(boolean delete) {
        try {
            if (saveOut != null) saveOut.close();
        } catch (IOException ignored) {
        }
        saveOut = null;
        if (delete && saveFile != null) //noinspection ResultOfMethodCallIgnored
            saveFile.delete();
        if (delete) saveFile = null;
    }

    private String finishSave() {
        closeSave(false);
        if (saveFile == null) return "nothing to save";
        String ext = saveName != null && saveName.endsWith(".mp4") ? "mp4" : "webm";
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.Video.Media.DISPLAY_NAME, "snap-movie-" + stamp + "." + ext);
        cv.put(MediaStore.Video.Media.MIME_TYPE, saveMime != null ? saveMime : "video/" + ext);
        cv.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Snap Movie");
        cv.put(MediaStore.Video.Media.IS_PENDING, 1);
        ContentResolver cr = getContentResolver();
        Uri uri = cr.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv);
        if (uri == null) {
            closeSave(true);
            return "the gallery refused the file";
        }
        try (InputStream in = new FileInputStream(saveFile); OutputStream out = cr.openOutputStream(uri)) {
            if (out == null) throw new IOException("no output");
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (IOException e) {
            cr.delete(uri, null, null);
            closeSave(true);
            return "couldn't write the video";
        }
        cv.clear();
        cv.put(MediaStore.Video.Media.IS_PENDING, 0);
        cr.update(uri, cv, null, null);
        closeSave(true);
        return "ok";
    }

    /** Methods the page calls as window.SnapBridge.* (run on a background thread). */
    private class Bridge {
        @JavascriptInterface
        public boolean hasSpeech() {
            return SpeechRecognizer.isRecognitionAvailable(MainActivity.this);
        }

        @JavascriptInterface
        public void startDictation() {
            runOnUiThread(() -> {
                if (ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED) {
                    startListening();
                } else {
                    askMic.launch(Manifest.permission.RECORD_AUDIO);
                }
            });
        }

        @JavascriptInterface
        public void stopDictation() {
            runOnUiThread(() -> {
                if (recognizer != null) recognizer.stopListening();
            });
        }

        @JavascriptInterface
        public synchronized String saveBegin(String name, String mime) {
            closeSave(true);
            try {
                saveFile = File.createTempFile("export", ".tmp", getCacheDir());
                saveOut = new FileOutputStream(saveFile);
                saveName = name;
                saveMime = mime;
                return "ok";
            } catch (IOException e) {
                closeSave(true);
                return "couldn't start saving";
            }
        }

        @JavascriptInterface
        public synchronized String saveChunk(String base64) {
            if (saveOut == null) return "saving wasn't started";
            try {
                saveOut.write(Base64.decode(base64, Base64.DEFAULT));
                return "ok";
            } catch (IOException | IllegalArgumentException e) {
                closeSave(true);
                return "couldn't write the video";
            }
        }

        @JavascriptInterface
        public synchronized String saveFinish() {
            return finishSave();
        }
    }
}
