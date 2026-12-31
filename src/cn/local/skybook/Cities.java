package cn.local.skybook;

import android.Manifest;
import android.app.Dialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import static cn.local.skybook.Base.*;

final class Cities {
    enum Refresh { AUTO, CURRENT, ALL, LOCATE }
    private final MainActivity a;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Dialog locating;
    private CompletableFuture<Weather.City> pending;
    private String locationStatus = "正在定位…";

    Cities(MainActivity activity) { a = activity; }

    void panel(LinearLayout body) {
        List<Weather.City> list = Store.cities(a);
        Weather.City selected = Store.selected(a);
        a.gap(body, 8);
        if (list.isEmpty()) {
            LinearLayout blank = a.group(body);
            a.gap(blank, 32);
            a.add(blank, a.center("还没有收藏城市", 19, a.ink, true), M, W);
            a.gap(blank, 10);
            a.add(blank, a.center("搜索城市或区县，也可以使用当前位置", 14, a.sub, false), M, W);
            a.gap(blank, 24);
            a.add(blank, a.button("添加城市", true, this::search), M, W);
            a.gap(blank, 8);
            a.add(blank, a.button("定位当前城市", false, this::locate), M, W);
            a.gap(blank, 16);
            return;
        }
        for (Weather.City city : list) {
            Weather w = Store.read(a, city);
            boolean chosen = selected != null && Store.key(selected).equals(Store.key(city));
            LinearLayout row = a.box(H);
            a.touch(row, a.panel, 18, () -> a.choose(city));
            a.pad(row, 15, 15, 3, 15);
            LinearLayout names = a.grow(row, a.box(V));
            LinearLayout line = a.add(names, a.box(H), M, W);
            TextView name = a.single(a.tx(city.name, 19, a.ink, true));
            if (chosen) {
                a.grow(line, name);
                a.gap(line, 5);
                a.add(line, a.stamp(Store.following(a) ? "跟随位置" : "当前", a.soft, a.ac), W, W);
            } else a.add(line, name, M, W);
            if (!city.region.isEmpty()) {
                a.gap(names, 5);
                a.add(names, a.single(a.tx(city.region, 13, a.sub, false)), M, W);
            }
            a.gap(names, 5);
            String updated = w == null ? "点按获取天气" : Look.stale(w);
            a.add(names, a.single(a.tx(updated, 12, a.sub, false)), M, W);
            a.gap(row, 6);
            if (w != null) {
                int edge = a.wide < 368 ? 44 : 56;
                a.add(row, a.picture(a.t, w.code, w.night, edge), edge, edge);
                LinearLayout temp = a.add(row, a.box(V), 62, W);
                a.add(temp, a.single(a.center(w.temp + "°", w.temp <= -10 ? 20 : 24, a.ink, true)), M, W);
                a.gap(temp, 3);
                a.add(temp, a.single(a.center(Look.desc(w.code), 12, a.sub, false)), M, W);
            }
            TextView remove = a.mini("−", 23, "移除" + city.name, () -> confirm(city));
            remove.setTextColor(a.sub);
            a.add(row, remove, 42, 48);
            a.add(body, row, M, W);
            a.gap(body, 12);
        }
        LinearLayout actions = a.add(body, a.box(H), M, W);
        a.grow(actions, a.button("添加城市", true, this::search));
        a.gap(actions, 10);
        a.grow(actions, a.button("全部刷新", false, a::refreshAll));
    }

    private void confirm(Weather.City city) {
        LinearLayout box = a.box(V);
        Dialog dialog = a.sheet("移除城市", box);
        a.add(box, a.tx("要从收藏中移除「" + city.name + "」和本地天气缓存吗？", 16, a.ink, false), M, W);
        a.gap(box, 20);
        LinearLayout actions = a.add(box, a.box(H), M, W);
        a.grow(actions, a.button("取消", false, dialog::dismiss));
        a.gap(actions, 10);
        a.grow(actions, a.button("移除", true, () -> {
            dialog.dismiss();
            if (Store.following(a) && Store.key(city).equals(Store.key(Store.selected(a)))) cancelLocation();
            Store.delete(a, city);
            SkyWidget.refresh(a);
            a.render(false);
        }));
    }

    void search() { new Finder(); }

    private boolean available(Dialog dialog) {
        return !a.isFinishing() && !a.isDestroyed() && dialog.isShowing();
    }

    private static final java.util.Map<String, List<Weather.City>> PINYIN=new java.util.HashMap<>();
    private List<Weather.City> lookup(String query) throws Exception {
        if(query.matches("[A-Za-z ]{2,64}")){
            synchronized(PINYIN){
                try{
                    if(PINYIN.isEmpty()){
                        android.icu.text.Transliterator tr=android.icu.text.Transliterator.getInstance(
                            "Han-Latin; NFD; [:Nonspacing Mark:] Remove; NFC");
                        try(java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.InputStreamReader(
                                      a.getAssets().open("cities.tsv"),"UTF-8"))){
                            String line;
                            while((line=reader.readLine())!=null){
                                String[] row=line.split("\t");if(row.length!=4) continue;
                                Weather.City city=new Weather.City(row[0],row[1],Double.parseDouble(row[2]),Double.parseDouble(row[3]));
                                String key=tr.transliterate(row[0].replaceFirst("[市区县]$","")).replace(" ","").toLowerCase(Locale.ROOT);
                                PINYIN.computeIfAbsent(key,k->new java.util.ArrayList<>()).add(city);
                            }
                        }
                    }
                    List<Weather.City> matches=PINYIN.get(query.toLowerCase(Locale.ROOT).replace(" ",""));
                    if(matches!=null) return matches;
                }catch(Exception ignored){}
            }
        }
        return Weather.search(query);
    }

    private final class Finder {
        final EditText input = new EditText(a);
        final LinearLayout results = a.box(V);
        final Dialog dialog;
        int generation;

        Finder() {
            LinearLayout box = a.box(V);
            LinearLayout bar = a.add(box, a.box(H), M, W);
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT);
            input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            input.setTextSize(16);
            input.setTextColor(a.ink);
            input.setHint("城市、区县或拼音");
            input.setHintTextColor(a.sub);
            input.setBackground(a.round(a.panel, 14));
            input.setMinHeight(a.dp(46));
            a.pad(input, 12, 8, 12, 8);
            a.grow(bar, input);
            a.gap(bar, 8);
            a.add(bar, a.button("搜索", true, this::submit), W, W);
            a.add(box, results, M, W);
            a.section(box, "常用城市", null);
            String[] names = {"北京","上海","广州","深圳","杭州","成都","武汉","重庆","西安","南京","长沙","香港"};
            LinearLayout row = null;
            for (int i = 0; i < names.length; i++) {
                String name = names[i];
                if (i % 4 == 0) {
                    if (i > 0) a.gap(box, 8);
                    row = a.add(box, a.box(H), M, W);
                } else a.gap(row, 7);
                TextView chip = a.center(name, 15, a.ink, false);
                chip.setMinHeight(a.dp(42));
                a.grow(row, a.touch(chip, a.panel, 12, () -> {
                    input.setText(name);
                    input.setSelection(name.length());
                    submit(true);
                }));
            }
            dialog = a.sheet("添加城市", box);
            input.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
                public void onTextChanged(CharSequence s, int start, int before, int count) { }
                public void afterTextChanged(Editable text) {
                    generation++;
                    results.removeAllViews();
                }
            });
            input.setOnEditorActionListener((v, id, e) -> {
                if (id == EditorInfo.IME_ACTION_SEARCH || e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER) {
                    if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) submit();
                    return true;
                }
                return false;
            });
        }

        void status(String msg) {
            results.removeAllViews();
            a.gap(results, 16);
            a.add(results, a.tx(msg, 14, a.sub, false), M, W);
        }

        void submit() { submit(false); }

        void submit(boolean common) {
            String q = input.getText().toString().trim();
            int ticket = ++generation;
            if (q.isEmpty()) { status("请输入城市或区县名"); return; }
            if (q.length() > 100) { status("请缩短地名再试"); return; }
            a.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(), 0);
            status("正在搜索「" + q + "」…");
            Store.IO.execute(() -> {
                try {
                    List<Weather.City> places = lookup(q);
                    ui.post(() -> {
                        if (ticket != generation || !available(dialog)) return;
                        if (places.isEmpty()) { status("没有找到「" + q + "」，试试完整地名或英文名"); return; }
                        if (common) {
                            for (Weather.City place : places) {
                                if (q.equals(place.name)) {
                                    dialog.dismiss();
                                    a.choose(place);
                                    return;
                                }
                            }
                        }
                        results.removeAllViews();
                        a.section(results, "搜索结果", "点按添加");
                        LinearLayout rows = a.group(results);
                        for (Weather.City city : places) {
                            if (rows.getChildCount() != 0) a.rule(rows);
                            LinearLayout item = a.box(V);
                            a.pad(item, 0, 12, 0, 12);
                            a.add(item, a.tx(city.name, 16, a.ink, true), M, W);
                            if (!city.region.isEmpty()) {
                                a.gap(item, 4);
                                a.add(item, a.tx(city.region, 13, a.sub, false), M, W);
                            }
                            a.add(rows, a.touch(item, 0, 8, () -> {
                                dialog.dismiss();
                                a.choose(city);
                            }), M, W);
                        }
                    });
                } catch (Exception ignored) {
                    ui.post(() -> {
                        if (ticket == generation && available(dialog)) status("搜索暂时不可用，请检查网络后重试");
                    });
                }
            });
        }
    }

    String locationStatus() { return locationStatus; }

    boolean locating() { return pending != null; }

    void cancelLocation() {
        CompletableFuture<Weather.City> request = pending;
        pending = null;
        if (request != null) request.cancel(false);
        Dialog previous = locating;
        locating = null;
        if (previous != null && previous.isShowing()) previous.dismiss();
    }

    void stop() {
        cancelLocation();
        locationStatus = "正在定位…";
    }

    void locate() {
        if (!LocationFix.allowed(a, false)) {
            requestAccuracy(41);
            return;
        }
        cancelLocation();
        LinearLayout box = a.box(V);
        Dialog dialog = a.sheet("跟随当前位置", box);
        locating = dialog;
        dialog.setOnDismissListener(d -> { if (locating == dialog) cancelLocation(); });
        a.add(box, a.tx("正在获取当前位置…", 16, a.ink, false), M, W);
        a.gap(box, 10);
        a.add(box, a.tx("先定位，再用保留两位小数的坐标查询天气。手动选城可停止跟随。", 14, a.sub, false), M, W);
        a.gap(box, 18);
        a.add(box, a.button("手动选择城市", false, () -> { cancelLocation(); search(); }), M, W);
        refreshLocation(Refresh.LOCATE);
    }

    void refreshLocation(Refresh mode) {
        boolean force = mode != Refresh.AUTO;
        if (pending != null) {
            if (!force || locating != null) return;
            cancelLocation();
        }
        if (!LocationFix.allowed(a, false)) {
            locationStatus = "上次位置 · 点左上角授权";
            a.render(true);
            if (mode == Refresh.ALL) a.refreshSaved(true);
            else if (force) a.toast("请先允许位置权限");
            return;
        }
        boolean manual = mode == Refresh.LOCATE;
        long ticket = Store.revision();
        CompletableFuture<Weather.City> request = LocationFix.request(a);
        pending = request;
        if (!manual && (force || !locationStatus.isEmpty())) {
            locationStatus = "正在定位…";
            a.render(true);
        }
        request.thenAccept(city -> {
            if (request != pending || a.isDestroyed() || a.isFinishing()) return;
            pending = null;
            if (manual && !available(locating)) return;
            boolean enabling = !Store.following(a);
            if (manual) cancelLocation();
            if (city == null) {
                locationStatus = "上次位置 · 点左上角重试";
                a.render(true);
                if (mode == Refresh.ALL) a.refreshSaved(true);
                else if (force) a.toast("未获取到新位置，请检查系统定位或手动选城");
                return;
            }
            if (manual) Store.follow(a, city);
            else if (!Store.followIfCurrent(a, ticket, city) && !Store.following(a)) return;
            boolean statusChanged = !locationStatus.isEmpty();
            locationStatus = "";
            a.located(mode, statusChanged);
            if (manual && enabling && !LocationFix.allowed(a, true)) backgroundSettings();
        });
    }

    void requestAccuracy(int code) {
        a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION}, code);
    }

    void appSettings() {
        try {
            a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + a.getPackageName())));
        } catch (RuntimeException e) { a.toast("请在系统设置中查看「天气」的位置权限"); }
    }

    void backgroundSettings() {
        LinearLayout box = a.box(V);
        Dialog dialog = a.sheet("定时更新时跟随位置", box);
        a.add(box, a.tx("即使没有打开「天气」，定时更新也会先定位，再查询天气、更新桌面小组件和预报通知。后台使用你选择的定位精度，两次更新之间不持续定位。", 15, a.ink, false), M, W);
        a.gap(box, 12);
        a.add(box, a.tx("请在「权限 → 位置信息」选择「始终允许」。仅允许使用期间定位时，后台会保留上次预报。", 14, a.sub, false), M, W);
        a.gap(box, 18);
        a.add(box, a.button("前往设置", true, () -> {
            dialog.dismiss();
            if (Build.VERSION.SDK_INT == 29 && LocationFix.allowed(a, false)) {
                a.requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 43);
            } else appSettings();
        }), M, W);
        a.gap(box, 8);
        a.add(box, a.button("仅在使用时跟随", false, dialog::dismiss), M, W);
    }
}
