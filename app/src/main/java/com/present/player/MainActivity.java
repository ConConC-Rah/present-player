package com.present.player;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Present Player: an original music player. Tracks are synthesized on-device. */
public class MainActivity extends Activity {
    static final int BG = 0xFF0E0B14, CARD = 0xFF1C1726, ACCENT = 0xFFFF5E8A, ACCENT2 = 0xFF7B2CBF, SUB = 0xFFA79FB5;

    static class Track {
        String title, artist; int color; double[] notes; int seconds = 30; String uri;
        Track(String t, String a, int c, double... n) { title = t; artist = a; color = c; notes = n; }
    }
    static class Playlist { String name; int color; List<Track> tracks = new ArrayList<>(); Playlist(String n, int c) { name = n; color = c; } }

    final List<Track> all = new ArrayList<>();
    final List<Playlist> playlists = new ArrayList<>();
    final Set<Track> liked = new HashSet<>();
    List<Track> queue = new ArrayList<>();
    int qIndex = -1; boolean playing, shuffle, repeat; int posMs;
    android.media.MediaPlayer mp; final Playlist imported = new Playlist("Imported Songs", 0xFF2A9D8F);
    final Playlist soundLib = new Playlist("Present Sound Library", 0xFFFF5E8A);
    AudioTrack audio; Thread audioThread; volatile boolean stopAudio;
    final Handler ui = new Handler(Looper.getMainLooper());

    FrameLayout root; LinearLayout content, miniBar, nav; View fullPlayer;
    TextView miniTitle, miniArtist; ImageButton miniPlay; ProgressBar miniProg; View miniArt;
    String tab = "home";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(0xFF000000);
        seed(); loadImported(); buildSoundLibrary();
        root = new FrameLayout(this); root.setBackgroundColor(BG);
        LinearLayout main = new LinearLayout(this); main.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL); content.setPadding(dp(16), dp(20), dp(16), dp(16));
        sv.addView(content);
        main.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        main.addView(buildMini());
        main.addView(buildNav());
        root.addView(main);
        setContentView(root);
        showTab("home");
        ui.post(tick);
    }

    void seed() {
        String[][] data = {
            {"Neon Harbor", "Velvet Static"}, {"Paper Satellites", "Mira Lowe"}, {"Glass Orchard", "The Quiet Hours"},
            {"Midnight Arcade", "Pixel Tide"}, {"Lanterns Over Kyoto", "Sora Field"}, {"Golden Hour Drive", "Coastline"},
            {"Rain on Copper", "Velvet Static"}, {"Northbound", "Mira Lowe"}, {"Cloud Atlas Waltz", "The Quiet Hours"},
            {"Sugar Circuit", "Pixel Tide"}, {"Summer Echo", "Coastline"}, {"Moonlit Ferry", "Sora Field"}};
        int[] colors = {0xFFE63946, 0xFF457B9D, 0xFF2A9D8F, 0xFF9B5DE5, 0xFFF4A261, 0xFFE76F51, 0xFF06D6A0, 0xFF118AB2, 0xFFEF476F, 0xFFFFB703, 0xFF8338EC, 0xFF3A86FF};
        Random r = new Random(7);
        double[] scale = {261.6, 293.7, 329.6, 392.0, 440.0, 523.3, 587.3, 659.3};
        for (int i = 0; i < data.length; i++) {
            double[] n = new double[16];
            for (int j = 0; j < n.length; j++) n[j] = scale[r.nextInt(scale.length)] * (i % 3 == 0 ? 0.5 : 1);
            all.add(new Track(data[i][0], data[i][1], colors[i], n));
        }
        String[] pn = {"Daily Mix 1", "Chill Vibes", "Focus Flow", "Late Night", "Road Trip", "Throwbacks"};
        for (int i = 0; i < pn.length; i++) {
            Playlist p = new Playlist(pn[i], colors[(i * 2) % colors.length]);
            for (int j = 0; j < 6; j++) p.tracks.add(all.get((i + j * 2) % all.size()));
            playlists.add(p);
        }
    }

    // ---------- UI helpers ----------
    int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }
    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); return t;
    }
    GradientDrawable round(int color, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(r)); return g; }
    View art(int color, int size, float radius) {
        View v = new View(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{color, darken(color)});
        g.setCornerRadius(dp(radius)); v.setBackground(g);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size))); return v;
    }
    int darken(int c) { return Color.rgb(Color.red(c) / 3, Color.green(c) / 3, Color.blue(c) / 3); }
    ImageButton icon(int res, int tint, int size) {
        ImageButton b = new ImageButton(this); b.setImageResource(res); b.setColorFilter(tint);
        b.setBackgroundColor(Color.TRANSPARENT); b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size))); return b;
    }
    void header(String s) { TextView t = text(s, 22, Color.WHITE, true); t.setPadding(0, dp(18), 0, dp(10)); content.addView(t); }

    // ---------- Tabs ----------
    LinearLayout buildNav() {
        nav = new LinearLayout(this); nav.setBackgroundColor(0xFF07050B); nav.setPadding(0, dp(6), 0, dp(6));
        String[][] items = {{"home", "Home"}, {"search", "Search"}, {"library", "Your Library"}};
        int[] icons = {android.R.drawable.ic_menu_view, android.R.drawable.ic_menu_search, android.R.drawable.ic_menu_agenda};
        for (int i = 0; i < items.length; i++) {
            final String key = items[i][0];
            LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setGravity(Gravity.CENTER); c.setTag(key);
            ImageView iv = new ImageView(this); iv.setImageResource(icons[i]); c.addView(iv, new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView t = text(items[i][1], 11, SUB, false); c.addView(t);
            c.setOnClickListener(v -> showTab(key));
            nav.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return nav;
    }
    void refreshNav() {
        for (int i = 0; i < nav.getChildCount(); i++) {
            LinearLayout c = (LinearLayout) nav.getChildAt(i); int col = tab.equals(c.getTag()) ? Color.WHITE : SUB;
            ((ImageView) c.getChildAt(0)).setColorFilter(col); ((TextView) c.getChildAt(1)).setTextColor(col);
        }
    }
    void showTab(String t) {
        tab = t; content.removeAllViews(); refreshNav();
        if (t.equals("home")) home(); else if (t.equals("search")) search(); else library();
    }

    void home() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        TextView g = text(h < 12 ? "Good morning" : h < 18 ? "Good afternoon" : "Good evening", 26, Color.WHITE, true);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(g, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton gear = icon(android.R.drawable.ic_menu_manage, Color.WHITE, 36); gear.setOnClickListener(v -> settings());
        top.addView(gear); content.addView(top);
        GridLayout grid = new GridLayout(this); grid.setColumnCount(2); grid.setPadding(0, dp(14), 0, 0);
        for (int i = 0; i < 6; i++) {
            Playlist p = playlists.get(i);
            LinearLayout tile = new LinearLayout(this); tile.setGravity(Gravity.CENTER_VERTICAL); tile.setBackground(round(CARD, 6));
            tile.addView(art(p.color, 52, 6)); TextView tt = text(p.name, 13, Color.WHITE, true); tt.setPadding(dp(10), 0, dp(6), 0); tile.addView(tt);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(i / 2), GridLayout.spec(i % 2, 1f));
            lp.width = 0; lp.setMargins(dp(3), dp(3), dp(3), dp(3)); tile.setLayoutParams(lp);
            tile.setOnClickListener(v -> openPlaylist(p)); grid.addView(tile);
        }
        content.addView(grid);
        header("Present Sound Library");
        for (Track t : soundLib.tracks) content.addView(trackRow(t, soundLib.tracks));
        header("Free music");
        EditText fe = new EditText(this); fe.setHint("Search free music: jazz, lofi, rock..."); fe.setHintTextColor(0xFF555555);
        fe.setTextColor(Color.BLACK); fe.setBackground(round(Color.WHITE, 6)); fe.setPadding(dp(14), dp(12), dp(14), dp(12)); fe.setSingleLine(true);
        fe.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH); content.addView(fe);
        LinearLayout freeRes = new LinearLayout(this); freeRes.setOrientation(LinearLayout.VERTICAL); content.addView(freeRes);
        fe.setOnEditorActionListener((v, id, ev) -> { archiveSearch(fe.getText().toString().trim(), freeRes, 30); return true; });
        archiveSearch("", freeRes, 6);
        header("Made for you"); content.addView(carousel(playlists));
        header("Recently played");
        List<Playlist> singles = new ArrayList<>();
        for (int i = 0; i < 6; i++) { Track tr = all.get(i + 6); Playlist p = new Playlist(tr.title, tr.color); p.tracks.add(tr); p.tracks.addAll(all.subList(0, 4)); singles.add(p); }
        content.addView(carousel(singles));
    }
    HorizontalScrollView carousel(List<Playlist> ps) {
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        for (Playlist p : ps) {
            LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(0, 0, dp(14), 0);
            c.addView(art(p.color, 140, 4));
            TextView t = text(p.name, 13, Color.WHITE, true); t.setPadding(0, dp(6), 0, 0); t.setMaxWidth(dp(140)); c.addView(t);
            TextView s = text(p.tracks.get(0).artist + " and more", 12, SUB, false); s.setMaxWidth(dp(140)); c.addView(s);
            c.setOnClickListener(v -> openPlaylist(p)); row.addView(c);
        }
        hs.addView(row); return hs;
    }

    void search() {
        content.addView(text("Search", 26, Color.WHITE, true));
        EditText e = new EditText(this); e.setHint("What do you want to listen to?"); e.setHintTextColor(0xFF555555);
        e.setTextColor(Color.BLACK); e.setBackground(round(Color.WHITE, 6)); e.setPadding(dp(14), dp(12), dp(14), dp(12)); e.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(14); content.addView(e, lp);
        LinearLayout results = new LinearLayout(this); results.setOrientation(LinearLayout.VERTICAL); content.addView(results);
        Runnable render = () -> {
            results.removeAllViews(); String q = e.getText().toString().trim().toLowerCase();
            if (q.isEmpty()) {
                TextView h = text("Browse all", 18, Color.WHITE, true); h.setPadding(0, dp(18), 0, dp(8)); results.addView(h);
                GridLayout grid = new GridLayout(this); grid.setColumnCount(2);
                String[] genres = {"Pop", "Electronic", "Chill", "Indie", "Focus", "Workout", "Jazz", "Ambient"};
                for (int i = 0; i < genres.length; i++) {
                    TextView g = text(genres[i], 16, Color.WHITE, true); g.setPadding(dp(12), dp(12), dp(12), dp(50));
                    g.setBackground(round(all.get(i).color, 8));
                    GridLayout.LayoutParams gl = new GridLayout.LayoutParams(GridLayout.spec(i / 2), GridLayout.spec(i % 2, 1f));
                    gl.width = 0; gl.setMargins(dp(4), dp(4), dp(4), dp(4)); g.setLayoutParams(gl);
                    final int idx = i; g.setOnClickListener(v -> openPlaylist(playlists.get(idx % playlists.size())));
                    grid.addView(g);
                }
                results.addView(grid);
            } else {
                List<Track> hits = new ArrayList<>();
                List<Track> pool = new ArrayList<>(all); pool.addAll(imported.tracks);
                for (Track t : pool) if (t.title.toLowerCase().contains(q) || t.artist.toLowerCase().contains(q)) hits.add(t);
                if (hits.isEmpty()) { TextView n = text("No results for \"" + q + "\"", 14, SUB, false); n.setPadding(0, dp(20), 0, 0); results.addView(n); }
                for (Track t : hits) results.addView(trackRow(t, hits));
            }
        };
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { render.run(); }
        });
        render.run();
    }

    void library() {
        content.addView(text("Your Library", 26, Color.WHITE, true));
        Playlist likedP = new Playlist("Liked Songs", ACCENT2); likedP.tracks.addAll(liked);
        List<Playlist> list = new ArrayList<>(); list.add(likedP); list.add(soundLib); list.add(imported); list.addAll(playlists);
        for (Playlist p : list) {
            LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, dp(8), 0, dp(8));
            row.addView(art(p.color, 60, 4));
            LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL); tx.setPadding(dp(12), 0, 0, 0);
            tx.addView(text(p.name, 15, Color.WHITE, true)); tx.addView(text("Playlist • " + p.tracks.size() + " songs", 12, SUB, false));
            row.addView(tx); row.setOnClickListener(v -> openPlaylist(p)); content.addView(row);
        }
    }

    void openPlaylist(Playlist p) {
        content.removeAllViews();
        ImageButton back = icon(android.R.drawable.ic_media_rew, Color.WHITE, 32); back.setOnClickListener(v -> showTab(tab)); content.addView(back);
        LinearLayout hdr = new LinearLayout(this); hdr.setGravity(Gravity.CENTER); hdr.addView(art(p.color, 200, 4));
        content.addView(hdr);
        TextView n = text(p.name, 24, Color.WHITE, true); n.setPadding(0, dp(16), 0, 0); content.addView(n);
        content.addView(text("Present Player • " + p.tracks.size() + " songs", 13, SUB, false));
        LinearLayout ctl = new LinearLayout(this); ctl.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        ImageButton sh = icon(android.R.drawable.ic_menu_rotate, shuffle ? ACCENT : SUB, 40);
        sh.setOnClickListener(v -> { shuffle = !shuffle; sh.setColorFilter(shuffle ? ACCENT : SUB); });
        ImageButton play = icon(android.R.drawable.ic_media_play, Color.WHITE, 56); play.setBackground(round(ACCENT, 28)); play.setPadding(dp(14), dp(14), dp(14), dp(14));
        play.setOnClickListener(v -> { if (!p.tracks.isEmpty()) playFrom(p.tracks, shuffle ? new Random().nextInt(p.tracks.size()) : 0); });
        ctl.addView(sh); ctl.addView(play); content.addView(ctl);
        if (p.tracks.isEmpty()) { TextView e = text("Songs you like will appear here. Tap ♡ on any song.", 14, SUB, false); e.setSingleLine(false); content.addView(e); }
        for (Track t : p.tracks) content.addView(trackRow(t, p.tracks));
    }

    View trackRow(Track t, List<Track> context) {
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, dp(7), 0, dp(7));
        row.addView(art(t.color, 48, 2));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL); tx.setPadding(dp(12), 0, 0, 0);
        boolean cur = current() == t;
        tx.addView(text(t.title, 15, cur ? ACCENT : Color.WHITE, false)); tx.addView(text(t.artist, 12, SUB, false));
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        TextView heart = text(liked.contains(t) ? "♥" : "♡", 22, liked.contains(t) ? ACCENT : SUB, false); heart.setPadding(dp(12), 0, dp(8), 0);
        heart.setOnClickListener(v -> { toggleLike(t); heart.setText(liked.contains(t) ? "♥" : "♡"); heart.setTextColor(liked.contains(t) ? ACCENT : SUB); });
        row.addView(heart);
        row.setOnClickListener(v -> playFrom(context, context.indexOf(t)));
        return row;
    }
    void toggleLike(Track t) { if (!liked.remove(t)) liked.add(t); }

    // ---------- Mini player ----------
    View buildMini() {
        LinearLayout wrap = new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL); wrap.setPadding(dp(8), dp(4), dp(8), dp(4));
        miniBar = new LinearLayout(this); miniBar.setOrientation(LinearLayout.VERTICAL); miniBar.setBackground(round(0xFF3A2440, 8));
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(8), dp(8), dp(8), dp(6));
        miniArt = art(ACCENT, 40, 4); row.addView(miniArt);
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL); tx.setPadding(dp(10), 0, 0, 0);
        miniTitle = text("", 14, Color.WHITE, true); miniArtist = text("", 12, SUB, false); tx.addView(miniTitle); tx.addView(miniArtist);
        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        miniPlay = icon(android.R.drawable.ic_media_play, Color.WHITE, 40); miniPlay.setOnClickListener(v -> togglePlay());
        row.addView(miniPlay);
        miniBar.addView(row);
        miniProg = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); miniProg.setMax(1000);
        miniProg.setProgressTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        miniBar.addView(miniProg, new LinearLayout.LayoutParams(-1, dp(3)));
        miniBar.setOnClickListener(v -> openFull());
        wrap.addView(miniBar); wrap.setVisibility(View.GONE); miniBar.setTag(wrap);
        return wrap;
    }

    // ---------- Full player ----------
    SeekBar fullSeek; TextView fullPos, fullDur, fullTitle, fullArtist, fullHeart; ImageButton fullPlay; View fullArt;
    void openFull() {
        if (current() == null) return;
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(dp(24), dp(24), dp(24), dp(24));
        f.setClickable(true);
        Track t = current();
        f.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{darken(t.color), BG}));
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        ImageButton down = icon(android.R.drawable.arrow_down_float, Color.WHITE, 32); down.setOnClickListener(v -> closeFull());
        top.addView(down); TextView np = text("NOW PLAYING", 11, Color.WHITE, true); np.setGravity(Gravity.CENTER);
        top.addView(np, new LinearLayout.LayoutParams(0, -2, 1)); top.addView(new View(this), new LinearLayout.LayoutParams(dp(32), 1));
        f.addView(top);
        fullArt = new View(this); LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, 0, 1); alp.setMargins(0, dp(30), 0, dp(30)); f.addView(fullArt, alp);
        LinearLayout info = new LinearLayout(this); info.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
        fullTitle = text("", 22, Color.WHITE, true); fullArtist = text("", 15, SUB, false); tx.addView(fullTitle); tx.addView(fullArtist);
        info.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        fullHeart = text("♡", 28, SUB, false); fullHeart.setOnClickListener(v -> { toggleLike(current()); updateFull(); }); info.addView(fullHeart);
        f.addView(info);
        fullSeek = new SeekBar(this); fullSeek.setMax(1000);
        fullSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(Color.WHITE)); fullSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        fullSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) { if (user && current() != null) { posMs = (int) (p / 1000.0 * current().seconds * 1000); restartAudio(); } }
            public void onStartTrackingTouch(SeekBar s) {} public void onStopTrackingTouch(SeekBar s) {}
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2); slp.topMargin = dp(16); f.addView(fullSeek, slp);
        LinearLayout times = new LinearLayout(this); fullPos = text("0:00", 11, SUB, false); fullDur = text("0:30", 11, SUB, false);
        times.addView(fullPos, new LinearLayout.LayoutParams(0, -2, 1)); times.addView(fullDur); f.addView(times);
        LinearLayout ctl = new LinearLayout(this); ctl.setGravity(Gravity.CENTER); ctl.setPadding(0, dp(16), 0, dp(16));
        ImageButton sh = icon(android.R.drawable.ic_menu_rotate, shuffle ? ACCENT : Color.WHITE, 36); sh.setOnClickListener(v -> { shuffle = !shuffle; sh.setColorFilter(shuffle ? ACCENT : Color.WHITE); });
        ImageButton prev = icon(android.R.drawable.ic_media_previous, Color.WHITE, 48); prev.setOnClickListener(v -> prev());
        fullPlay = icon(android.R.drawable.ic_media_play, BG, 68); fullPlay.setBackground(round(Color.WHITE, 34)); fullPlay.setPadding(dp(16), dp(16), dp(16), dp(16));
        fullPlay.setOnClickListener(v -> togglePlay());
        ImageButton next = icon(android.R.drawable.ic_media_next, Color.WHITE, 48); next.setOnClickListener(v -> next(true));
        ImageButton rp = icon(android.R.drawable.ic_menu_revert, repeat ? ACCENT : Color.WHITE, 36); rp.setOnClickListener(v -> { repeat = !repeat; rp.setColorFilter(repeat ? ACCENT : Color.WHITE); });
        for (View v : new View[]{sh, prev, fullPlay, next, rp}) { LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams(); lp.setMargins(dp(10), 0, dp(10), 0); ctl.addView(v); }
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
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{t.color, darken(t.color)}); g.setCornerRadius(dp(8)); fullArt.setBackground(g);
        fullTitle.setText(t.title); fullArtist.setText(t.artist);
        fullHeart.setText(liked.contains(t) ? "♥" : "♡"); fullHeart.setTextColor(liked.contains(t) ? ACCENT : SUB);
        fullPlay.setImageResource(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
    }
    void updateMini() {
        Track t = current(); View wrap = (View) miniBar.getTag();
        if (t == null) { wrap.setVisibility(View.GONE); return; }
        wrap.setVisibility(View.VISIBLE); miniTitle.setText(t.title); miniArtist.setText(t.artist);
        miniArt.setBackground(round(t.color, 4)); miniBar.setBackground(round(darken(t.color) | 0xFF000000, 8));
        miniPlay.setImageResource(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
    }

    // ---------- Playback ----------
    Track current() { return qIndex >= 0 && qIndex < queue.size() ? queue.get(qIndex) : null; }
    void playFrom(List<Track> list, int idx) { queue = new ArrayList<>(list); qIndex = idx; posMs = 0; playing = true; restartAudio(); refresh(); }
    void togglePlay() { playing = !playing; if (playing) restartAudio(); else stopAudio(); refresh(); }
    void next(boolean user) {
        if (queue.isEmpty()) return;
        if (!user && repeat) { posMs = 0; }
        else if (shuffle) qIndex = new Random().nextInt(queue.size());
        else qIndex = (qIndex + 1) % queue.size();
        posMs = 0; playing = true; restartAudio(); refresh();
    }
    void prev() { if (posMs > 3000) posMs = 0; else qIndex = (qIndex - 1 + queue.size()) % queue.size(); posMs = 0; playing = true; restartAudio(); refresh(); }
    void refresh() { updateMini(); updateFull(); if (fullPlayer == null && content.getChildCount() > 0 && tab.equals("search")) {} }

    final Runnable tick = new Runnable() { public void run() {
        Track t = current();
        if (t != null) {
            if (t.uri != null) { if (mp != null && mp.isPlaying()) posMs = mp.getCurrentPosition(); }
            else if (playing) { posMs += 200; if (posMs >= t.seconds * 1000) next(false); }
            int p = (int) (1000L * posMs / (t.seconds * 1000)); miniProg.setProgress(p);
            if (fullPlayer != null) { fullSeek.setProgress(p); fullPos.setText(fmt(posMs)); fullDur.setText(fmt(t.seconds * 1000)); }
        }
        ui.postDelayed(this, 200);
    }};
    String fmt(int ms) { int s = ms / 1000; return s / 60 + ":" + String.format("%02d", s % 60); }

    void stopAudio() {
        if (mp != null) { try { mp.release(); } catch (Exception ignored) {} mp = null; }
        stopAudio = true;
        if (audioThread != null) { try { audioThread.join(300); } catch (InterruptedException ignored) {} }
        if (audio != null) { try { audio.stop(); } catch (Exception ignored) {} audio.release(); audio = null; }
    }
    void restartAudio() {
        stopAudio(); if (!playing || current() == null) return;
        final Track t = current(); final int startMs = posMs; final int rate = 22050;
        if (t.uri != null) {
            final android.media.MediaPlayer m = new android.media.MediaPlayer(); mp = m;
            try {
                if (t.uri.startsWith("http")) m.setDataSource(t.uri); else m.setDataSource(this, android.net.Uri.parse(t.uri));
                m.setOnPreparedListener(x -> { if (mp != m) return; t.seconds = Math.max(1, m.getDuration() / 1000); m.seekTo(startMs); if (playing) m.start(); });
                m.setOnCompletionListener(x -> { if (mp == m) next(false); });
                m.setOnErrorListener((x, w, e) -> { Toast.makeText(this, "Can't play this song", Toast.LENGTH_SHORT).show(); return true; });
                m.prepareAsync();
            } catch (Exception e) { Toast.makeText(this, "Can't open: " + e.getMessage(), Toast.LENGTH_SHORT).show(); }
            return;
        }
        int buf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        audio = new AudioTrack(android.media.AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, buf * 2, AudioTrack.MODE_STREAM);
        final AudioTrack a = audio; stopAudio = false; a.play();
        audioThread = new Thread(() -> {
            short[] chunk = new short[1024]; long n = (long) startMs * rate / 1000; int noteLen = rate / 4;
            while (!stopAudio) {
                for (int i = 0; i < chunk.length; i++, n++) {
                    int ni = (int) ((n / noteLen) % t.notes.length); double f = t.notes[ni]; double ph = (n % noteLen) / (double) noteLen;
                    double env = Math.min(1, ph * 20) * Math.exp(-3 * ph);
                    double bass = Math.sin(2 * Math.PI * t.notes[(ni / 4 * 4) % t.notes.length] / 2 * n / rate) * 0.25;
                    double s = (Math.sin(2 * Math.PI * f * n / rate) + 0.3 * Math.sin(4 * Math.PI * f * n / rate)) * env * 0.4 + bass;
                    chunk[i] = (short) (s * 9000);
                }
                a.write(chunk, 0, chunk.length);
            }
        });
        audioThread.start();
    }

    // ---------- Settings / import / free music ----------
    static final int REQ_IMPORT = 42;
    void settings() {
        content.removeAllViews();
        ImageButton back = icon(android.R.drawable.ic_media_rew, Color.WHITE, 32); back.setOnClickListener(v -> showTab("home")); content.addView(back);
        content.addView(text("Settings", 26, Color.WHITE, true));
        content.addView(settingRow("Import songs from this phone", "Choose MP3, M4A, WAV, OGG or FLAC files", () -> {
            android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(android.content.Intent.CATEGORY_OPENABLE); i.setType("audio/*");
            i.putExtra(android.content.Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(i, REQ_IMPORT);
        }));
        content.addView(settingRow("Browse free music", "Stream free music from the Internet Archive", this::freeMusic));
        content.addView(settingRow("Imported songs (" + imported.tracks.size() + ")", "Open your imported songs", () -> openPlaylist(imported)));
        content.addView(settingRow("Clear imported songs", "Remove them from the app (your files are not deleted)", () -> {
            imported.tracks.clear(); saveImported(); Toast.makeText(this, "Cleared", Toast.LENGTH_SHORT).show(); settings(); }));
    }
    View settingRow(String title, String sub, Runnable r) {
        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.VERTICAL); row.setBackground(round(CARD, 8));
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.addView(text(title, 16, Color.WHITE, true)); row.addView(text(sub, 12, SUB, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(12); row.setLayoutParams(lp);
        row.setOnClickListener(v -> r.run()); return row;
    }
    @Override protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_IMPORT || res != RESULT_OK || data == null) return;
        List<android.net.Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
        else if (data.getData() != null) uris.add(data.getData());
        for (android.net.Uri u : uris) {
            try { getContentResolver().takePersistableUriPermission(u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {}
            String name = "Imported song";
            try (android.database.Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (c != null && c.moveToFirst()) name = c.getString(0);
            } catch (Exception ignored) {}
            imported.tracks.add(makeTrack(name.replaceAll("\\.[A-Za-z0-9]+$", ""), "On this phone", u.toString()));
        }
        saveImported();
        Toast.makeText(this, "Imported " + uris.size() + " song(s)", Toast.LENGTH_SHORT).show();
        openPlaylist(imported);
    }
    Track makeTrack(String title, String artist, String uri) {
        Track t = new Track(title, artist, 0xFF000000 | (title.hashCode() & 0x7F7F7F) | 0x404040); t.uri = uri; return t;
    }
    void saveImported() {
        org.json.JSONArray a = new org.json.JSONArray();
        try { for (Track t : imported.tracks) a.put(new org.json.JSONObject().put("t", t.title).put("a", t.artist).put("u", t.uri)); } catch (Exception ignored) {}
        getSharedPreferences("pp", MODE_PRIVATE).edit().putString("imported", a.toString()).apply();
    }
    void loadImported() {
        try {
            org.json.JSONArray a = new org.json.JSONArray(getSharedPreferences("pp", MODE_PRIVATE).getString("imported", "[]"));
            for (int i = 0; i < a.length(); i++) { org.json.JSONObject o = a.getJSONObject(i); imported.tracks.add(makeTrack(o.getString("t"), o.getString("a"), o.getString("u"))); }
        } catch (Exception ignored) {}
    }

    void buildSoundLibrary() {
        int[] ids = {R.raw.best_day_of_my_life};
        String[][] meta = {{"Best Day of My Life", "American Authors"}};
        for (int i = 0; i < ids.length; i++) {
            Track t = makeTrack(meta[i][0], meta[i][1], "android.resource://" + getPackageName() + "/" + ids[i]);
            t.color = 0xFFFFB703; soundLib.tracks.add(t);
        }
    }
    void freeMusic() {
        content.removeAllViews();
        ImageButton back = icon(android.R.drawable.ic_media_rew, Color.WHITE, 32); back.setOnClickListener(v -> settings()); content.addView(back);
        content.addView(text("Free Music", 26, Color.WHITE, true));
        TextView note = text("Free, legal music from the Internet Archive (archive.org).", 12, SUB, false); note.setSingleLine(false); content.addView(note);
        EditText e = new EditText(this); e.setHint("Search: jazz, piano, lofi, rock..."); e.setHintTextColor(0xFF555555);
        e.setTextColor(Color.BLACK); e.setBackground(round(Color.WHITE, 6)); e.setPadding(dp(14), dp(12), dp(14), dp(12)); e.setSingleLine(true);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(12); content.addView(e, lp);
        LinearLayout results = new LinearLayout(this); results.setOrientation(LinearLayout.VERTICAL); content.addView(results);
        Runnable go = () -> archiveSearch(e.getText().toString().trim(), results);
        e.setOnEditorActionListener((v, id, ev) -> { go.run(); return true; });
        archiveSearch("", results);
    }
    String httpGet(String url) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setRequestProperty("User-Agent", "PresentPlayer/1.0");
        try (java.io.InputStream in = c.getInputStream()) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n); return o.toString("UTF-8");
        }
    }
    void archiveSearch(String q, LinearLayout results) { archiveSearch(q, results, 30); }
    void archiveSearch(String q, LinearLayout results, int rows) {
        results.removeAllViews(); TextView load = text("Loading...", 14, SUB, false); load.setPadding(0, dp(16), 0, 0); results.addView(load);
        new Thread(() -> {
            try {
                String query = (q.isEmpty() ? "" : "(" + q + ") AND ") + "mediatype:audio AND collection:(opensource_audio OR netlabels)";
                String url = "https://archive.org/advancedsearch.php?q=" + java.net.URLEncoder.encode(query, "UTF-8")
                        + "&fl[]=identifier&fl[]=title&fl[]=creator&rows=" + rows + "&sort[]=downloads+desc&output=json";
                org.json.JSONArray docs = new org.json.JSONObject(httpGet(url)).getJSONObject("response").getJSONArray("docs");
                ui.post(() -> {
                    results.removeAllViews();
                    if (docs.length() == 0) results.addView(text("No results", 14, SUB, false));
                    for (int i = 0; i < docs.length(); i++) {
                        org.json.JSONObject d = docs.optJSONObject(i);
                        String id = d.optString("identifier"), title = d.optString("title", id), by = str(d.opt("creator"));
                        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, dp(7), 0, dp(7));
                        row.addView(art(0xFF000000 | (id.hashCode() & 0x7F7F7F) | 0x404040, 48, 4));
                        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL); tx.setPadding(dp(12), 0, 0, 0);
                        tx.addView(text(title, 15, Color.WHITE, false)); tx.addView(text("Album • " + by, 12, SUB, false));
                        row.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
                        row.setOnClickListener(v -> archiveAlbum(id, title, by));
                        results.addView(row);
                    }
                });
            } catch (Exception ex) { ui.post(() -> { results.removeAllViews(); TextView t = text("Couldn't connect. Check your internet.", 14, SUB, false); results.addView(t); }); }
        }).start();
    }
    String str(Object o) { if (o instanceof org.json.JSONArray) return ((org.json.JSONArray) o).optString(0, "Unknown artist"); return o == null ? "Unknown artist" : o.toString(); }
    void archiveAlbum(String id, String title, String by) {
        Toast.makeText(this, "Loading " + title + "...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                org.json.JSONArray files = new org.json.JSONObject(httpGet("https://archive.org/metadata/" + id)).getJSONArray("files");
                Playlist p = new Playlist(title, 0xFF000000 | (id.hashCode() & 0x7F7F7F) | 0x404040);
                for (int i = 0; i < files.length(); i++) {
                    org.json.JSONObject f = files.getJSONObject(i); String name = f.optString("name");
                    if (!name.toLowerCase().endsWith(".mp3")) continue;
                    String tt = f.optString("title", name.replaceAll("\\.mp3$", ""));
                    p.tracks.add(makeTrack(tt, f.optString("creator", by),
                            "https://archive.org/download/" + id + "/" + java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20").replace("%2F", "/")));
                }
                ui.post(() -> { if (p.tracks.isEmpty()) Toast.makeText(this, "No playable MP3s in this album", Toast.LENGTH_SHORT).show(); else openPlaylistWithSave(p); });
            } catch (Exception ex) { ui.post(() -> Toast.makeText(this, "Couldn't load album", Toast.LENGTH_SHORT).show()); }
        }).start();
    }
    void openPlaylistWithSave(Playlist p) {
        openPlaylist(p);
        TextView save = text("+ Save all to Imported Songs", 14, ACCENT, true); save.setPadding(0, dp(12), 0, dp(4));
        save.setOnClickListener(v -> { imported.tracks.addAll(p.tracks); saveImported(); Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show(); });
        content.addView(save, 4);
    }
    @Override protected void onDestroy() { stopAudio(); ui.removeCallbacksAndMessages(null); super.onDestroy(); }
}
