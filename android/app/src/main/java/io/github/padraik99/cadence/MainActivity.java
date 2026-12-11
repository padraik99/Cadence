package io.github.padraik99.cadence;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Cadence for Android: the web app (loaded from GitHub Pages and cached by its service worker) in a WebView,
 * plus what a browser tab can't do reliably: stay alive in the background (RunService), speak with the phone's
 * text-to-speech, and duck other apps' music under the cues.
 */
public class MainActivity extends Activity {
    static final String HOME = "https://padraik99.github.io/Cadence/";
    static final String HOST = "padraik99.github.io";
    private static final int PICK_FILE = 1, SAVE_FILE = 2;

    static MainActivity live;

    private FrameLayout root;
    private WebView web;
    private TextToSpeech tts;
    private volatile boolean ttsReady;
    private AudioManager audio;
    private AudioFocusRequest focus;
    private ValueCallback<Uri[]> fileCallback;
    private String pendingSave;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        live = this;
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        root = new FrameLayout(this);
        setContentView(root);
        web = newWebView();
        if (saved != null && web.restoreState(saved) != null) { /* restored */ } else web.loadUrl(HOME);

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0);

        tts = new TextToSpeech(this, status -> {
            ttsReady = status == TextToSpeech.SUCCESS;
            if (!ttsReady) return;
            tts.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { js("window.__cadenceTTS&&__cadenceTTS(" + id + ",'start')"); }
                @Override public void onDone(String id) { js("window.__cadenceTTS&&__cadenceTTS(" + id + ",'end')"); }
                @Override public void onStop(String id, boolean interrupted) { js("window.__cadenceTTS&&__cadenceTTS(" + id + ",'end')"); }
                @Override @Deprecated public void onError(String id) { js("window.__cadenceTTS&&__cadenceTTS(" + id + ",'error','tts-error')"); }
                @Override public void onError(String id, int code) { js("window.__cadenceTTS&&__cadenceTTS(" + id + ",'error','tts-error-" + code + "')"); }
            });
            js("window.__cadenceVoices&&__cadenceVoices()");
        });
    }

    private WebView newWebView() {
        WebView w = new WebView(this);
        w.setBackgroundColor(0xFF0C0D10);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);   // cues can play after the app is reopened, without a tap
        s.setUserAgentString(s.getUserAgentString() + " CadenceApp");
        // keep the page's engine at full priority even when another app is in front or the screen is off
        w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        w.addJavascriptInterface(new Bridge(), "CadenceNative");
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (HOST.equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // the page's engine died: start a fresh one; the web app resumes the workout from its last save
                root.removeView(view);
                view.destroy();
                web = newWebView();
                web.loadUrl(HOME);
                return true;
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                try { startActivityForResult(params.createIntent(), PICK_FILE); }
                catch (Exception e) { fileCallback = null; return false; }
                return true;
            }
        });
        root.addView(w, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return w;
    }

    void js(String code) { runOnUiThread(() -> { if (web != null) web.evaluateJavascript(code, null); }); }

    /** from the notification's buttons */
    static void command(String c) { MainActivity a = live; if (a != null) a.js("window.cadenceCmd&&cadenceCmd('" + c + "')"); }

    private synchronized void setDuck(boolean on) {
        if (on && focus == null) {
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setOnAudioFocusChangeListener(change -> { })
                    .build();
            audio.requestAudioFocus(focus);
        } else if (!on && focus != null) {
            audio.abandonAudioFocusRequest(focus);
            focus = null;
        }
    }

    /** window.CadenceNative in the page. Called on a background thread. */
    class Bridge {
        @JavascriptInterface public String voices() {
            JSONArray out = new JSONArray();
            if (!ttsReady) return out.toString();
            try {
                List<Voice> list = new ArrayList<>();
                Voice def = tts.getDefaultVoice();
                if (def != null) list.add(def);
                if (tts.getVoices() != null) for (Voice v : tts.getVoices()) if (def == null || !v.getName().equals(def.getName())) list.add(v);
                for (Voice v : list) {
                    if (v.getLocale() == null || !"en".equals(v.getLocale().getLanguage())) continue;
                    if (v.getFeatures() != null && v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                    JSONObject o = new JSONObject();
                    o.put("name", v.getName());
                    o.put("voiceURI", v.getName());
                    o.put("lang", v.getLocale().toLanguageTag());
                    o.put("localService", !v.isNetworkConnectionRequired());
                    out.put(o);
                }
            } catch (Exception ignored) { }
            return out.toString();
        }

        @JavascriptInterface public void speak(int id, String text, String voice, float rate, float pitch, float volume) {
            if (!ttsReady) { js("window.__cadenceTTS&&__cadenceTTS(" + id + ",'error','not-ready')"); return; }
            if (voice != null && !voice.isEmpty() && tts.getVoices() != null)
                for (Voice v : tts.getVoices()) if (v.getName().equals(voice)) { tts.setVoice(v); break; }
            tts.setSpeechRate(rate);
            tts.setPitch(pitch);
            Bundle p = new Bundle();
            p.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, Math.max(0f, Math.min(1f, volume)));
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, p, String.valueOf(id));
        }

        @JavascriptInterface public void stopSpeaking() { if (ttsReady) tts.stop(); }

        @JavascriptInterface public void duck(boolean on) { setDuck(on); }

        @JavascriptInterface public void runState(String json) { RunService.update(MainActivity.this, json); }

        @JavascriptInterface public void runStop() { RunService.stop(); }

        @JavascriptInterface public void copy(String text) {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Cadence", text));
        }

        @JavascriptInterface public void saveFile(String name, String content) {
            runOnUiThread(() -> {
                pendingSave = content;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json").putExtra(Intent.EXTRA_TITLE, name);
                try { startActivityForResult(i, SAVE_FILE); }
                catch (Exception e) { pendingSave = null; Toast.makeText(MainActivity.this, "Couldn't open the file picker", Toast.LENGTH_LONG).show(); }
            });
        }
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req == PICK_FILE) {
            if (fileCallback != null) fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data));
            fileCallback = null;
        } else if (req == SAVE_FILE) {
            String content = pendingSave; pendingSave = null;
            if (result != RESULT_OK || data == null || data.getData() == null || content == null) return;
            try (OutputStream os = getContentResolver().openOutputStream(data.getData())) {
                os.write(content.getBytes(StandardCharsets.UTF_8));
                Toast.makeText(this, "Timers saved", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Couldn't save the file", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // the web app keeps its own Back history (sheets, editor, workout); at the top, keep running in the background
        if (web != null && web.canGoBack()) web.goBack();
        else moveTaskToBack(true);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (web != null) web.saveState(out);
    }

    // No onPause/pauseTimers on purpose: the workout has to keep running while another app is in front.

    @Override
    protected void onDestroy() {
        if (live == this) live = null;
        RunService.stop();
        setDuck(false);
        if (tts != null) tts.shutdown();
        if (web != null) { root.removeView(web); web.destroy(); web = null; }
        super.onDestroy();
    }
}
