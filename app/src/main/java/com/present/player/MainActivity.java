package com.present.player;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.*;

/**
 * Present Player. The song list comes from library.json, fetched from the internet on every launch,
 * so new songs appear without updating the app. A copy is cached for offline use, and a copy is
 * built into the APK as a fallback.
 */
public class MainActivity extends Activity {
    static final String CATALOG_URL = "https://raw.githubusercontent.com/ConConC-Rah/present-player/claude/gallant-ptolemy-vcmzy4/library.json";
    static final int BG = 0xFF0E0B14, CARD = 0xFF1C1726, ACCENT = 0xFFFF5E8A, SUB = 0xFFA79FB5;

    static class Track { String id, title, artist, url, cover; int color; Bitmap art; }

    final List<Track> library = new ArrayList<>();
    final Set<String> liked = new HashSet<>();
    final Map<String, Bitmap> coverCache = new HashMap<>();
    List<Track> queue = new ArrayList<>();
    int qIndex = -1, posMs, durMs = 1; boolean playing, shuffle, repeat;
    MediaPlayer mp;
    final Handler ui = new Handler(Looper.getMainLooper());

    FrameLayout root; LinearLayout content, nav, miniBar; View miniWrap, fullPlayer;
    TextView miniTitle, miniArtist; ImageView miniArt; ImageButton miniPlay; ProgressBar miniProg;
    String tab = "home";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(0xFF000000);
        liked.addAll(getSharedPreferences("pp", MODE_PRIVATE).getStringSet("liked", new HashSet<>()));
        String cached = getSharedPreferences("pp", MODE_PRIVATE).getString("catalog", null);
        parseCatalog(cached != null ? cached : readBuiltIn());
        root = new FrameLayout(this); root.setBackgroundColor(BG);
        LinearLayout main = new LinearLayout(this); main.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL); content.setPadding(dp(16), dp(20), dp(16), dp(16));
        sv.addView(content);
        main.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        main.addView(buildMini()); main.addView(buildNav());
        root.addView(main); setContentView(root);
        showTab("home");
        refreshCatalog(false);
        ui.post(tick);
    }

    // ---------- Catalog ----------
    String readBuiltIn() {
        try (java.io.InputStream in = getResources().openRawResource(R.raw.library)) { return new String(readAll(in), "UTF-8"); }
        catch (Exception e) { return "{\"songs\":[]}"; }
    }
    byte[] readAll(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n); return o.toByteArray();
    }
    byte[] httpGet(String url) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(15000); c.setUseCaches(false);
        try (java.io.InputStream in = c.getInputStream()) { return readAll(in); }
    }
    boolean parseCatalog(String json) {
        try {
            JSONArray a = new JSONObject(json).getJSONArray("songs");
            List<Track> list = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i); Track t = new Track();
                t.title = o.getString("title"); t.artist = o.optString("artist", "Unknown artist");
                t.id = o.optString("id", t.title + "|" + t.artist); t.url = o.getString("url");
                t.cover = o.optString("cover", ""); t.color = parseColor(o.optString("color", ""), t.title);
                list.add(t);
            }
            library.clear(); library.addAll(list); return true;
        } catch (Exception e) { return false; }
    }
    int parseColor(String s, String seed) {
        try { if (!s.isEmpty()) return Color.parseColor(s); } catch (Exception ignored) {}
        float[] hsv = {Math.abs(seed.hashCode()) % 360, 0.65f, 0.85f}; return Color.HSVToColor(hsv);
    }
    void refreshCatalog(boolean announce) {
        new Thread(() -> {
            try {
                String json = new String(httpGet(CATALOG_URL + "?t=" + System.currentTimeMillis()), "UTF-8");
                ui.post(() -> {
                    if (parseCatalog(json)) {
                        getSharedPreferences("pp", MODE_PRIVATE).edit().putString("catalog", json).apply();
                        showTab(tab); if (announce) toast("Library updated: " + library.size() + " songs");
                    }
                });
            } catch (Exception e) { if (announce) ui.post(() -> toast("Offline. Showing saved library.")); }
        }).start();
    }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ---------- Cover art ----------
    /** Original cover: catalog image if given, otherwise a generated gradient tile with the song's initials. */
    ImageView cover(Track t, int size, float radius) {
        ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        iv.setClipToOutline(true); iv.setBackground(roundRect(Color.BLACK, radius));
        setCover(iv, t); return iv;
    }
    void setCover(ImageView iv, Track t) {
        Bitmap remote = coverCache.get(t.cover);
        iv.setImageBitmap(remote != null ? remote : generatedCover(t));
        if (remote == null && t.cover.startsWith("http")) {
            new Thread(() -> {
                try {
                    byte[] d = httpGet(t.cover); Bitmap bm = BitmapFactory.decodeByteArray(d, 0, d.length);
                    if (bm != null) ui.post(() -> { coverCache.put(t.cover, bm); iv.setImageBitmap(bm); });
                } catch (Exception ignored) {}
            }).start();
        }
    }
    Bitmap generatedCover(Track t) {
        if (t.art != null) return t.art;
        int s = 300; Bitmap bm = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(bm);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, s, s, t.color, darken(t.color), Shader.TileMode.CLAMP)); c.drawRect(0, 0, s, s, p);
        p.setShader(null); p.setColor(0x33FFFFFF);
        c.drawCircle(s * 0.78f, s * 0.22f, s * 0.35f, p); c.drawCircle(s * 0.1f, s * 0.95f, s * 0.3f, p);
        p.setColor(Color.WHITE); p.setTextSize(s * 0.36f); p.setTypeface(Typeface.DEFAULT_BOLD);
        StringBuilder ini = new StringBuilder();
        for (String w : t.title.split("\\s+")) if (!w.isEmpty() && ini.length() < 2) ini.append(Character.toUpperCase(w.charAt(0)));
        c.drawText(ini.toString(), s * 0.08f, s * 0.86f, p);
        p.setTextSize(s * 0.2f); c.drawText("♪", s * 0.78f, s * 0.25f, p);
        t.art = bm; return bm;
    }

    // ---------- UI helpers ----------
    int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    int darken(int c) { return Color.rgb(Color.red(c) / 3, Color.green(c) / 3, Color.blue(c) / 3); }
    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); return t;
    }
    GradientDrawable roundRect(int color, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(r)); return g; }
    ImageButton icon(int res, int tint, int size) {
        ImageButton b = new ImageButton(this); b.setImageResource(res); b.setColorFilter(tint);
        b.setBackgroundColor(Color.TRANSPARENT); b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size))); return b;
    }
    void header(String s) { TextView t = text(s, 22, Color.WHITE, true); t.setPadding(0, dp(18), 0, dp(10)); content.addView(t); }
    List<Track> likedTracks() { List<Track> l = new ArrayList<>(); for (Track t : library) if (liked.contains(t.id)) l.add(t); return l; }

    // ---------- Tabs ----------
    LinearLayout buildNav() {
        nav = new LinearLayout(this); nav.setBackgroundColor(0xFF07050B); nav.setPadding(0, dp(6), 0, dp(6));
        String[][] items = {{"home", "Home"}, {"search", "Search"}, {"library", "Your Library"}};
        int[] icons = {android.R.drawable.ic_menu_view, android.R.drawable.ic_menu_search, android.R.drawable.ic_menu_agenda};
        for (int i = 0; i < items.length; i++) {
            final String key = items[i][0];
            LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.CENTER); c.setTag(key);
            ImageView iv = new ImageView(this); iv.setImageResource(icons[i]); c.addView(iv, new LinearLayout.LayoutParams(dp(24), dp(24)));
            c.addView(text(items[i][1], 11, SUB, false));
            c.setOnClickListener(v -> showTab(key));
            nav.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return nav;
    }
    void showTab(String t) {
        tab = t; content.removeAllViews();
        for (int i = 0; i < nav.getChildCount(); i++) {
            LinearLayout c = (LinearLayout) nav.getChildAt(i); int col = tab.equals(c.getTag()) ? Color.WHITE : SUB;
            ((ImageView) c.getChildAt(0)).setColorFilter(col); ((TextView) c.getChildAt(1)).setTextColor(col);
        }
        if (t.equals("home")) home(); else if (t.equals("search")) search(); else libraryTab();
    }

    void home() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text(h < 12 ? "Good morning" : h < 18 ? "Good afternoon" : "Good evening", 26, Color.WHITE, true), new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton refresh = icon(android.R.drawable.ic_popup_sync, Color.WHITE, 32); refresh.setOnClickListener(v -> refreshCatalog(true));
        top.addView(refresh); content.addView(top);
        if (library.isEmpty()) { header("No songs yet"); return; }
        header("Present Sound Library");
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        for (Track t : library) {
            LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(0, 0, dp(14), 0);
            c.addView(cover(t, 140, 6));
            TextView tt = text(t.title, 13, Color.WHITE, true); tt.setPadding(0, dp(6), 0, 0); tt.setMaxWidth(dp(140)); c.addView(tt);
            TextView ta = text(t.artist, 12, SUB, false); ta.setMaxWidth(dp(140)); c.addView(ta);
            c.setOnClickListener(v -> playFrom(library, library.indexOf(t))); row.addView(c);
        }
        hs.addView(row); content.addView(hs);
        header("All songs");
        for (Track t : library) content.addView(trackRow(t, library));
    }

    void search() {
        content.addView(text("Search", 26, Color.WHITE, true));
        EditText e = new EditText(this); e.setHint("Songs or artists"); e.setHintTextColor(0xFF555555);
        e.setTextColor(Color.BLACK); e.setBackground(roundRect(Color.WHITE, 6)); e.setPadding(dp(14), dp(12), dp(14), dp(12)); e.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, dp(14), 0, dp(8)); content.addView(e, lp);
        LinearLayout results = new LinearLayout(this); results.setOrientation(LinearLayout.VERTICAL); content.addView(results);
        Runnable render = () -> {
            results.removeAllViews(); String q = e.getText().toString().trim().toLowerCase();
            List<Track> hits = new ArrayList<>();
            for (Track t : library) if (t.title.toLowerCase().contains(q) || t.artist.toLowerCase().contains(q)) hits.add(t);
            if (hits.isEmpty()) results.addView(text("No results for \"" + q + "\"", 14, SUB, false));
            for (Track t : hits) results.addView(trackRow(t, hits));
        };
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { render.run(); }
        });
        render.run();
    }

    void libraryTab() {
        content.addView(text("Your Library", 26, Color.WHITE, true));
        header("Liked Songs");
        List<Track> l = likedTracks();
        if (l.isEmpty()) { TextView e = text("Tap ♡ on any song to save it here.", 14, SUB, false); content.addView(e); }
        for (Track t : l) content.addView(trackRow(t, l));
        header("Present Sound Library");
        for (Track t : library) content.addView(trackRow(t, library));
    }

    View trackRow(Track t, List<Track> context) {
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, dp(7), 0, dp(7));
        row.addView(cover(t, 50, 4));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL); tx.setPadding(dp(12), 0, 0, 0);
        tx.addView(text(t.title, 15, current() == t ? ACCENT : Color.WHITE, false)); tx.addView(text(t.artist, 12, SUB, false));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        TextView heart = text("", 22, SUB, false); heart.setPadding(dp(12), 0, dp(8), 0); styleHeart(heart, t);
        heart.setOnClickListener(v -> { toggleLike(t); styleHeart(heart, t); });
        row.addView(heart);
        final List<Track> ctx = new ArrayList<>(context);
        row.setOnClickListener(v -> playFrom(ctx, ctx.indexOf(t)));
        return row;
    }
    void styleHeart(TextView h, Track t) { boolean l = liked.contains(t.id); h.setText(l ? "♥" : "♡"); h.setTextColor(l ? ACCENT : SUB); }
    void toggleLike(Track t) {
        if (!liked.remove(t.id)) liked.add(t.id);
        getSharedPreferences("pp", MODE_PRIVATE).edit().putStringSet("liked", new HashSet<>(liked)).apply();
    }

    // ---------- Mini player ----------
    View buildMini() {
        LinearLayout wrap = new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL); wrap.setPadding(dp(8), dp(4), dp(8), dp(4));
        miniBar = new LinearLayout(this); miniBar.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(8), dp(8), dp(8), dp(6));
        miniArt = new ImageView(this); miniArt.setScaleType(ImageView.ScaleType.CENTER_CROP); miniArt.setClipToOutline(true);
        miniArt.setBackground(roundRect(Color.BLACK, 4)); row.addView(miniArt, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL); tx.setPadding(dp(10), 0, 0, 0);
        miniTitle = text("", 14, Color.WHITE, true); miniArtist = text("", 12, SUB, false); tx.addView(miniTitle); tx.addView(miniArtist);
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        miniPlay = icon(android.R.drawable.ic_media_play, Color.WHITE, 40); miniPlay.setOnClickListener(v -> togglePlay()); row.addView(miniPlay);
        miniBar.addView(row);
        miniProg = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); miniProg.setMax(1000);
        miniProg.setProgressTintList(ColorStateList.valueOf(Color.WHITE));
        miniBar.addView(miniProg, new LinearLayout.LayoutParams(-1, dp(3)));
        miniBar.setOnClickListener(v -> openFull());
        wrap.addView(miniBar); wrap.setVisibility(View.GONE); miniWrap = wrap; return wrap;
    }
    void updateMini() {
        Track t = current(); if (t == null) { miniWrap.setVisibility(View.GONE); return; }
        miniWrap.setVisibility(View.VISIBLE); miniTitle.setText(t.title); miniArtist.setText(t.artist); setCover(miniArt, t);
        miniBar.setBackground(roundRect(darken(t.color), 8));
        miniPlay.setImageResource(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
    }

    // ---------- Full player ----------
    SeekBar fullSeek; TextView fullPos, fullDur, fullTitle, fullArtist, fullHeart; ImageButton fullPlay; ImageView fullArt;
    void openFull() {
        if (current() == null) return;
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(dp(24), dp(24), dp(24), dp(24)); f.setClickable(true);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton down = icon(android.R.drawable.arrow_down_float, Color.WHITE, 32); down.setOnClickListener(v -> closeFull()); top.addView(down);
        TextView np = text("NOW PLAYING", 11, Color.WHITE, true); np.setGravity(Gravity.CENTER);
        top.addView(np, new LinearLayout.LayoutParams(0, -2, 1)); top.addView(new View(this), new LinearLayout.LayoutParams(dp(32), 1));
        f.addView(top);
        fullArt = new ImageView(this); fullArt.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, 0, 1); alp.setMargins(0, dp(30), 0, dp(30)); f.addView(fullArt, alp);
        LinearLayout info = new LinearLayout(this); info.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        fullTitle = text("", 22, Color.WHITE, true); fullArtist = text("", 15, SUB, false); tx.addView(fullTitle); tx.addView(fullArtist);
        info.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        fullHeart = text("♡", 28, SUB, false); fullHeart.setOnClickListener(v -> { toggleLike(current()); updateFull(); }); info.addView(fullHeart);
        f.addView(info);
        fullSeek = new SeekBar(this); fullSeek.setMax(1000);
        fullSeek.setProgressTintList(ColorStateList.valueOf(Color.WHITE)); fullSeek.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        fullSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { if (user && mp != null) { posMs = (int) ((long) p * durMs / 1000); try { mp.seekTo(posMs); } catch (Exception ignored) {} } }
            public void onStartTrackingTouch(SeekBar s) {} public void onStopTrackingTouch(SeekBar s) {}
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2); slp.topMargin = dp(16); f.addView(fullSeek, slp);
        LinearLayout times = new LinearLayout(this); fullPos = text("0:00", 11, SUB, false); fullDur = text("0:00", 11, SUB, false);
        times.addView(fullPos, new LinearLayout.LayoutParams(0, -2, 1)); times.addView(fullDur); f.addView(times);
        LinearLayout ctl = new LinearLayout(this); ctl.setGravity(Gravity.CENTER); ctl.setPadding(0, dp(16), 0, dp(16));
        ImageButton sh = icon(android.R.drawable.ic_menu_rotate, shuffle ? ACCENT : Color.WHITE, 36); sh.setOnClickListener(v -> { shuffle = !shuffle; sh.setColorFilter(shuffle ? ACCENT : Color.WHITE); });
        ImageButton prev = icon(android.R.drawable.ic_media_previous, Color.WHITE, 48); prev.setOnClickListener(v -> prev());
        fullPlay = icon(android.R.drawable.ic_media_play, BG, 68); fullPlay.setBackground(roundRect(Color.WHITE, 34)); fullPlay.setPadding(dp(16), dp(16), dp(16), dp(16));
        fullPlay.setOnClickListener(v -> togglePlay());
        ImageButton next = icon(android.R.drawable.ic_media_next, Color.WHITE, 48); next.setOnClickListener(v -> next(true));
        ImageButton rp = icon(android.R.drawable.ic_menu_revert, repeat ? ACCENT : Color.WHITE, 36); rp.setOnClickListener(v -> { repeat = !repeat; rp.setColorFilter(repeat ? ACCENT : Color.WHITE); });
        for (View v : new View[]{sh, prev, fullPlay, next, rp}) { ((LinearLayout.LayoutParams) v.getLayoutParams()).setMargins(dp(10), 0, dp(10), 0); ctl.addView(v); }
        f.addView(ctl);
        fullPlayer = f; root.addView(f, new FrameLayout.LayoutParams(-1, -1));
        f.setTranslationY(getResources().getDisplayMetrics().heightPixels); f.animate().translationY(0).setDuration(250);
        updateFull();
    }
    void closeFull() { View f = fullPlayer; fullPlayer = null; if (f != null) f.animate().translationY(root.getHeight()).setDuration(220).withEndAction(() -> root.removeView(f)); }
    @Override public void onBackPressed() { if (fullPlayer != null) closeFull(); else super.onBackPressed(); }
    void updateFull() {
        Track t = current(); if (fullPlayer == null || t == null) return;
        fullPlayer.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{darken(t.color), BG}));
        setCover(fullArt, t); fullTitle.setText(t.title); fullArtist.setText(t.artist); styleHeart(fullHeart, t);
        fullPlay.setImageResource(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
    }

    // ---------- Playback ----------
    Track current() { return qIndex >= 0 && qIndex < queue.size() ? queue.get(qIndex) : null; }
    void playFrom(List<Track> list, int idx) { if (idx < 0) return; queue = new ArrayList<>(list); qIndex = idx; startTrack(); }
    void startTrack() {
        release(); Track t = current(); if (t == null) return;
        posMs = 0; durMs = 1; playing = true; refresh();
        final MediaPlayer m = new MediaPlayer(); mp = m;
        try {
            if (t.url.startsWith("raw:")) {
                int id = getResources().getIdentifier(t.url.substring(4), "raw", getPackageName());
                if (id == 0) { toast("\"" + t.title + "\" isn't in this version of the app"); playing = false; refresh(); return; }
                m.setDataSource(this, Uri.parse("android.resource://" + getPackageName() + "/" + id));
            } else m.setDataSource(t.url);
            m.setOnPreparedListener(x -> { if (mp != m) return; durMs = Math.max(1, m.getDuration()); if (playing) m.start(); });
            m.setOnCompletionListener(x -> { if (mp == m) next(false); });
            m.setOnErrorListener((x, w, e) -> { toast("Can't play \"" + t.title + "\""); playing = false; refresh(); return true; });
            m.prepareAsync();
        } catch (Exception e) { toast("Can't open \"" + t.title + "\""); playing = false; refresh(); }
    }
    void release() { if (mp != null) { try { mp.release(); } catch (Exception ignored) {} mp = null; } }
    void togglePlay() {
        if (mp == null) { startTrack(); return; }
        playing = !playing;
        try { if (playing) mp.start(); else mp.pause(); } catch (Exception ignored) {}
        refresh();
    }
    void next(boolean user) {
        if (queue.isEmpty()) return;
        if (!user && repeat) { /* same song */ }
        else if (shuffle) qIndex = new Random().nextInt(queue.size());
        else if (!user && qIndex == queue.size() - 1) { playing = false; release(); refresh(); return; }
        else qIndex = (qIndex + 1) % queue.size();
        startTrack();
    }
    void prev() {
        if (posMs > 3000 && mp != null) { try { mp.seekTo(0); } catch (Exception ignored) {} return; }
        qIndex = (qIndex - 1 + queue.size()) % queue.size(); startTrack();
    }
    void refresh() { updateMini(); updateFull(); }

    final Runnable tick = new Runnable() { public void run() {
        try { if (mp != null && mp.isPlaying()) posMs = mp.getCurrentPosition(); } catch (Exception ignored) {}
        if (current() != null) {
            int p = (int) (1000L * posMs / durMs); miniProg.setProgress(p);
            if (fullPlayer != null) { fullSeek.setProgress(p); fullPos.setText(fmt(posMs)); fullDur.setText(durMs > 1 ? fmt(durMs) : "--:--"); }
        }
        ui.postDelayed(this, 250);
    }};
    String fmt(int ms) { int s = ms / 1000; return s / 60 + ":" + String.format(Locale.US, "%02d", s % 60); }
    @Override protected void onDestroy() { release(); ui.removeCallbacksAndMessages(null); super.onDestroy(); }
}
