package kr.random.youtube;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInstaller;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.*;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.*;

public class MainActivity extends Activity {
    private final Random random = new Random();
    /** 화질: 메뉴에 보이는 이름, 유튜브가 쓰는 이름 */
    private static final String[][] QUALITY = {{"자동", "auto"}, {"1080p", "hd1080"}, {"720p", "hd720"},
        {"480p", "large"}, {"360p", "medium"}, {"240p", "small"}, {"144p", "tiny"}};
    private static final int BAR = 40;
    private WebView web;
    private FrameLayout root;
    private LinearLayout bar;
    private TextView quality;
    private ImageButton next, size, upgrade;
    private boolean wide, locked;
    private final Runnable hideBar = () -> { if (wide) bar.setVisibility(View.GONE); };
    private View full;
    private WebChromeClient.CustomViewCallback fullCallback;
    private volatile String script;
    /** 고친 player.js를 앱을 다시 설치하지 않고 받아 온다. */
    private static final String HOME = "https://raw.githubusercontent.com/pruden-puru/youtube-random/main/";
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

        quality = new TextView(this);
        quality.setTextColor(Color.WHITE);
        quality.setTextSize(13);
        quality.setGravity(Gravity.CENTER);
        quality.setText(QUALITY[chosenQuality()][0]);
        quality.setContentDescription("화질");
        quality.setOnClickListener(v -> qualityMenu());
        upgrade = icon(R.drawable.ic_upgrade, "앱 업데이트", v -> upgrade());
        upgrade.setVisibility(View.GONE);
        size = icon(R.drawable.ic_wide, "전체 화면", v -> { if (wide) small(); else wide(); });
        next = icon(R.drawable.ic_next, "다른 영상", v -> play());

        bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        bar.addView(upgrade, dp(52), dp(BAR));
        bar.addView(quality, dp(60), dp(BAR));
        bar.addView(size, dp(52), dp(BAR));
        bar.addView(next, dp(52), dp(BAR));

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            if (wide) v.setPadding(0, 0, 0, 0);
            else v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
        root.addView(web);
        root.addView(bar);
        setContentView(root);
        layout(getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE);
        play();
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private ImageButton icon(int image, String name, View.OnClickListener click) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(image);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setContentDescription(name);
        b.setOnClickListener(click);
        return b;
    }

    /** 작은 화면: 영상 아래에 작은 버튼 줄. 전체 화면: 영상이 화면을 다 쓰고, 버튼은 오른쪽 위에 잠깐만 보인다. */
    private void layout(boolean on) {
        wide = on;
        FrameLayout.LayoutParams w = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        w.bottomMargin = on ? 0 : dp(BAR);
        web.setLayoutParams(w);
        FrameLayout.LayoutParams b = new FrameLayout.LayoutParams(on ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT,
            dp(BAR), on ? Gravity.TOP | Gravity.END : Gravity.BOTTOM);
        if (on) { b.topMargin = dp(12); b.rightMargin = dp(24); }
        bar.setLayoutParams(b);
        GradientDrawable back = new GradientDrawable();
        back.setColor(on ? Color.argb(130, 0, 0, 0) : Color.BLACK);
        back.setCornerRadius(on ? dp(BAR / 2) : 0);
        bar.setBackground(back);
        size.setImageResource(on ? R.drawable.ic_small : R.drawable.ic_wide);
        size.setContentDescription(on ? "작은 화면" : "전체 화면");
        showBar();
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams p = getWindow().getAttributes();
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(p);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = root.getWindowInsetsController();
            if (c == null) c = getWindow().getInsetsController();
            if (c != null) {
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                if (on) c.hide(WindowInsets.Type.systemBars()); else c.show(WindowInsets.Type.systemBars());
            }
        } else {
            int f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (on) f |= View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
            root.setSystemUiVisibility(f);
        }
        root.requestApplyInsets();
    }

    private void showBar() {
        bar.setVisibility(View.VISIBLE);
        bar.removeCallbacks(hideBar);
        if (wide) bar.postDelayed(hideBar, 3000);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) showBar();
        return super.dispatchTouchEvent(e);
    }

    /** 가로 영상이면 화면을 눕혀 넓게 쓰고, 세로 영상이면 세운 채로 꽉 채운다. */
    private void wide() {
        locked = true;
        layout(true);
        web.evaluateJavascript("!!(window.rp && rp.tall())", r -> {
            if (wide) setRequestedOrientation("true".equals(r) ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        });
    }

    private void small() {
        locked = true;
        closeFull();
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        layout(false);
    }

    private void closeFull() {
        if (full == null) return;
        View v = full;
        full = null;
        root.removeView(v);
        fullCallback.onCustomViewHidden();
    }

    /** 버튼을 쓴 적이 없으면 휴대폰을 눕히고 세우는 대로 따라간다. */
    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        boolean land = c.orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (!locked && land != wide) layout(land);
    }

    private int chosenQuality() { return getPreferences(MODE_PRIVATE).getInt("quality", 0); }

    private void qualityMenu() {
        PopupMenu m = new PopupMenu(this, quality);
        for (int i = 0; i < QUALITY.length; i++)
            m.getMenu().add(0, i, i, (i == chosenQuality() ? "✓ " : "") + QUALITY[i][0]);
        m.setOnMenuItemClickListener(item -> {
            int i = item.getItemId();
            getPreferences(MODE_PRIVATE).edit().putInt("quality", i).apply();
            quality.setText(QUALITY[i][0]);
            web.evaluateJavascript("window.rp && rp.quality('" + QUALITY[i][1] + "')", null);
            return true;
        });
        m.show();
    }

    /** 고른 화질을 앞에 붙인 player.js */
    private String script() { return "window.__rpQuality='" + QUALITY[chosenQuality()][1] + "';" + script; }

    @Override protected void onPause() { web.onPause(); super.onPause(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }
    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }
    @Override public void onBackPressed() { if (wide) small(); else super.onBackPressed(); }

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
        @Override public void onPageFinished(WebView v, String url) { v.evaluateJavascript(script(), null); }
    }

    private class Chrome extends WebChromeClient {
        @Override public void onShowCustomView(View v, CustomViewCallback c) {
            closeFull();
            full = v; fullCallback = c;
            root.addView(v, 1, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            wide();
        }
        @Override public void onHideCustomView() { if (full != null) small(); }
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
            String html = Picker.inject(read(c.getInputStream()), script());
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
        next.setEnabled(false);
        next.setAlpha(0.35f);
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
                next.setEnabled(true);
                next.setAlpha(1f);
                if (found == null) {
                    showBar();
                    Toast.makeText(this, online ? "영상을 못 찾았습니다" : "인터넷 연결이 안 됩니다", Toast.LENGTH_LONG).show();
                } else {
                    remember(found, chosen);
                    web.loadUrl("https://m.youtube.com/watch?v=" + found);
                }
            });
        }).start();
    }

    /** 앱을 켤 때마다 한 번 새 player.js와 새 앱이 있는지 본다. 못 받으면 앱에 든 것을 그대로 쓴다. */
    private void update() {
        if (updated) return;
        updated = true;
        try {
            String s = get("player.js");
            if (s.contains("html.rp") && s.trim().endsWith("})();")) script = s;
            final int newest = Integer.parseInt(get("version.txt").trim());
            if (newest > getPackageManager().getPackageInfo(getPackageName(), 0).versionCode)
                runOnUiThread(() -> { upgrade.setVisibility(View.VISIBLE); showBar(); });
        } catch (Exception e) { /* 다음에 켤 때 다시 본다 */ }
    }

    private static HttpURLConnection open(String file) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(HOME + file).openConnection();
        c.setConnectTimeout(3000);
        c.setReadTimeout(5000);
        if (c.getResponseCode() != 200) { c.disconnect(); throw new IOException(file); }
        return c;
    }

    private static String get(String file) throws IOException {
        HttpURLConnection c = open(file);
        try { return read(c.getInputStream()); } finally { c.disconnect(); }
    }

    /** 새 앱을 받아 덮어 설치한다. 서명이 다르면 안드로이드가 설치를 막는다. */
    private void upgrade() {
        if (!getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(this, "이 앱의 설치를 허용한 뒤 다시 눌러 주세요", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            return;
        }
        upgrade.setEnabled(false);
        Toast.makeText(this, "새 버전을 받는 중입니다", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                HttpURLConnection c = open("youtube-random.apk");
                PackageInstaller pi = getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(getPackageName());
                try (PackageInstaller.Session s = pi.openSession(pi.createSession(p))) {
                    try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("app", 0, -1)) {
                        byte[] buf = new byte[16384];
                        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                        s.fsync(out);
                    }
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    s.commit(PendingIntent.getBroadcast(this, 0, new Intent(this, Installed.class), flags).getIntentSender());
                } finally { c.disconnect(); }
                runOnUiThread(() -> upgrade.setEnabled(true));
            } catch (Exception e) {
                runOnUiThread(() -> { upgrade.setEnabled(true); Toast.makeText(this, "새 버전을 받지 못했습니다", Toast.LENGTH_LONG).show(); });
            }
        }).start();
    }

    /** 안드로이드가 보내는 설치 결과. 확인 창을 띄우거나 실패를 알린다. */
    public static class Installed extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (ask != null) c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } else if (st != PackageInstaller.STATUS_SUCCESS && st != PackageInstaller.STATUS_FAILURE_ABORTED)
                Toast.makeText(c, "설치하지 못했습니다", Toast.LENGTH_LONG).show();
        }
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
