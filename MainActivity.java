package kr.random.youtube;

import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.*;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.*;

public class MainActivity extends Activity {
    private final Random random = new Random();
    private Button button;
    private WebView web;
    private LinearLayout root;
    private View full;
    private WebChromeClient.CustomViewCallback fullCallback;
    private volatile String script;
    /** 고친 player.js를 앱을 다시 설치하지 않고 받아 온다. */
    private static final String UPDATE = "https://raw.githubusercontent.com/pruden-puru/youtube-random/main/player.js";
    private boolean updated;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        try (InputStream in = getAssets().open("player.js")) { script = read(in); }
        catch (IOException e) { throw new IllegalStateException(e); }

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());

        button = new Button(this);
        button.setText("아무거나 틀기");
        button.setTextSize(24);
        button.setTextColor(Color.WHITE);
        button.setBackgroundColor(Color.rgb(31, 111, 92));
        button.setOnClickListener(v -> play());

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setFitsSystemWindows(true);
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(button, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            (int) (72 * getResources().getDisplayMetrics().density)));
        setContentView(root);
        play();
    }

    @Override protected void onPause() { web.onPause(); super.onPause(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }
    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }
    @Override public void onBackPressed() { if (full != null) fullCallback.onCustomViewHidden(); else super.onBackPressed(); }

    private class Client extends WebViewClient {
        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest q) {
            Uri u = q.getUrl();
            if (Picker.isAd(u.getHost(), u.getPath()))
                return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
            if (!q.isForMainFrame() || !"GET".equals(q.getMethod())) return null;
            try { return page(u.toString(), q.getRequestHeaders()); }
            catch (IOException e) { return null; }
        }
        /** 유튜브 앱이나 다른 사이트로 빠져나가지 않게 한다. */
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest q) {
            String h = q.getUrl().getHost();
            return !"https".equals(q.getUrl().getScheme()) || h == null || !(h.equals("youtube.com") || h.endsWith(".youtube.com"));
        }
        @Override public void onPageFinished(WebView v, String url) { v.evaluateJavascript(script, null); }
    }

    private class Chrome extends WebChromeClient {
        @Override public void onShowCustomView(View v, CustomViewCallback c) {
            full = v; fullCallback = c;
            root.setVisibility(View.GONE);
            addContentView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        @Override public void onHideCustomView() {
            if (full == null) return;
            ((ViewGroup) full.getParent()).removeView(full);
            full = null;
            root.setVisibility(View.VISIBLE);
        }
    }

    /** 영상 페이지를 받아 맨 앞에 player.js를 넣는다. 광고 정보가 읽히기 전에 실행되어야 하기 때문이다. */
    private WebResourceResponse page(String url, Map<String, String> headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
        String cookie = CookieManager.getInstance().getCookie(url);
        if (cookie != null) c.setRequestProperty("Cookie", cookie);
        try {
            String type = c.getContentType();
            if (c.getResponseCode() != 200 || type == null || !type.startsWith("text/html")) return null;
            List<String> set = c.getHeaderFields().get("Set-Cookie");
            if (set != null) for (String s : set) CookieManager.getInstance().setCookie(url, s);
            String html = Picker.inject(read(c.getInputStream()), script);
            return new WebResourceResponse("text/html", "UTF-8", new ByteArrayInputStream(html.getBytes("UTF-8")));
        } finally { c.disconnect(); }
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        return out.toString("UTF-8");
    }

    private void play() {
        learnFromLast();
        final double[] weights = weights();
        button.setEnabled(false);
        button.setText("고르는 중");
        new Thread(() -> {
            update();
            String id = null;
            int topic = 0;
            boolean network = true;
            for (int i = 0; i < 4 && id == null; i++) {
                topic = Picker.topic(weights, random);
                try {
                    id = Picker.pick(Picker.ids(search(Picker.word(topic, random))), seen(), random);
                    network = true;
                } catch (IOException e) { network = false; }
            }
            final String found = id;
            final int chosen = topic;
            final boolean online = network;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                button.setEnabled(true);
                if (found == null) {
                    button.setText(online ? "영상을 못 찾았습니다\n다시 누르기" : "인터넷 연결 안 됨\n다시 누르기");
                } else {
                    button.setText("다른 거 틀기");
                    remember(found, chosen);
                    web.loadUrl("https://m.youtube.com/watch?v=" + found);
                }
            });
        }).start();
    }

    /** 앱을 켤 때마다 한 번 새 player.js가 있는지 본다. 못 받으면 앱에 든 것을 그대로 쓴다. */
    private void update() {
        if (updated) return;
        updated = true;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(UPDATE).openConnection();
            c.setConnectTimeout(3000);
            c.setReadTimeout(3000);
            try {
                if (c.getResponseCode() != 200) return;
                String s = read(c.getInputStream());
                if (s.contains("html.rp") && s.trim().endsWith("})();")) script = s;
            } finally { c.disconnect(); }
        } catch (IOException e) { /* 다음에 켤 때 다시 본다 */ }
    }

    private String search(String word) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("https://www.youtube.com/results?hl=ko&gl=KR&search_query="
            + URLEncoder.encode(word, "UTF-8")).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/140.0 Safari/537.36");
        c.setRequestProperty("Accept-Language", "ko-KR,ko");
        try (InputStream in = c.getInputStream()) {
            return read(in);
        } finally { c.disconnect(); }
    }

    private List<String> seen() {
        return Arrays.asList(getPreferences(MODE_PRIVATE).getString("seen", "").split(","));
    }

    private double[] weights() {
        double[] w = new double[Picker.TOPICS.length];
        for (int i = 0; i < w.length; i++)
            w[i] = Double.parseDouble(getPreferences(MODE_PRIVATE).getString("w" + i, Picker.TOPICS[i][1]));
        return w;
    }

    /** 앞 영상을 튼 뒤 다시 누를 때까지 걸린 시간으로 우선순위를 고친다. 3시간이 넘으면 무시한다. */
    private void learnFromLast() {
        String last = getPreferences(MODE_PRIVATE).getString("last", "");
        if (last.isEmpty()) return;
        String[] p = last.split(",");
        int t = Integer.parseInt(p[0]);
        long sec = (System.currentTimeMillis() - Long.parseLong(p[1])) / 1000;
        if (sec < 0 || sec > 10800) return;
        getPreferences(MODE_PRIVATE).edit().putString("last", "")
            .putString("w" + t, String.valueOf(Picker.learn(weights()[t], Picker.base(t), sec))).apply();
    }

    /** 최근 300개까지만 기억한다. */
    private void remember(String id, int topic) {
        List<String> s = new ArrayList<>(seen());
        s.add(id);
        if (s.size() > 300) s = s.subList(s.size() - 300, s.size());
        getPreferences(MODE_PRIVATE).edit().putString("seen", String.join(",", s))
            .putString("last", topic + "," + System.currentTimeMillis()).apply();
    }
}
