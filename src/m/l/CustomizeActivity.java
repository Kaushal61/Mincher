package m.l;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class CustomizeActivity extends Activity {

    private static final int REQ_STORAGE = 101;
    private static final int REQ_PHONE = 102;

    private static final String PAGE_MAIN = "main";
    private static final String PAGE_PICKER = "picker";

    private Store store;
    private PackageManager pm;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private LinearLayout root;
    private TextView topTitle;
    private TextView topRightBtn;
    private LinearLayout contentBox;

    private String currentPage = PAGE_MAIN;
    private List<AppEntry> cachedAllApps = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new Store(this);
        pm = getPackageManager();

        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(Color.WHITE);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        root.setFitsSystemWindows(true);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(6), dp(6), dp(14), dp(6));

        View backBtn = Icons.make(this, Icons.BACK, 44, 18, 0xFF111111);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBackPressed();
            }
        });
        topBar.addView(backBtn);

        topTitle = new TextView(this);
        topTitle.setTextSize(18);
        topTitle.setTypeface(Typeface.DEFAULT_BOLD);
        topTitle.setTextColor(0xFF111111);
        topTitle.setPadding(dp(4), 0, dp(8), 0);
        topBar.addView(topTitle, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        topRightBtn = new TextView(this);
        topRightBtn.setTextSize(14);
        topRightBtn.setTypeface(Typeface.DEFAULT_BOLD);
        topRightBtn.setTextColor(0xFF111111);
        topRightBtn.setPadding(dp(10), dp(8), dp(6), dp(8));
        topBar.addView(topRightBtn);

        root.addView(topBar, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        contentBox = new LinearLayout(this);
        contentBox.setOrientation(LinearLayout.VERTICAL);
        contentBox.setBackgroundColor(Color.WHITE);
        root.addView(contentBox, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        String startPage = getIntent() != null ? getIntent().getStringExtra("page") : null;
        openPage((startPage != null && !startPage.isEmpty()) ? startPage : PAGE_MAIN);
    }

    @Override
    protected void onResume() {
        super.onResume();
        store.load();
        if (Store.F_WAKE.equals(currentPage) || Store.F_CALL.equals(currentPage)
                || Store.F_RAM.equals(currentPage) || Store.F_BACKUP.equals(currentPage)) {
            openPage(currentPage);
        }
    }

    @Override
    public void onBackPressed() {
        if (!PAGE_MAIN.equals(currentPage)) {
            openPage(PAGE_MAIN);
        } else {
            finish();
        }
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == REQ_STORAGE) {
            if (store.hasStoragePermission()) {
                if (store.homeApps.isEmpty() && store.backupFileExists()) {
                    store.restoreFromExternalIfExists();
                    store.features.add(Store.F_BACKUP);
                    store.save();
                } else {
                    store.saveToExternalIfAllowed();
                }
            }
            openPage(currentPage);
        } else if (req == REQ_PHONE) {
            openPage(currentPage);
        }
    }

    private void openPage(String page) {
        currentPage = page;
        contentBox.removeAllViews();
        topRightBtn.setVisibility(View.GONE);
        topRightBtn.setOnClickListener(null);

        if (PAGE_MAIN.equals(page)) {
            showMainCustomize();
        } else if (PAGE_PICKER.equals(page)) {
            showFeaturePicker();
        } else if (Store.F_APPS.equals(page)) {
            showAddAppsPage();
        } else if (Store.F_RENAME.equals(page)) {
            showRenamePage();
        } else if (Store.F_LOGO.equals(page) || Store.F_SCROLL.equals(page)
                || Store.F_MINUS.equals(page) || Store.F_INFO.equals(page)
                || Store.F_UNINST.equals(page)) {
            showPerAppTogglePage(page);
        } else if (Store.F_STYLE.equals(page)) {
            showStylePage();
        } else if (Store.F_LOCK.equals(page)) {
            showLockPage();
        } else if (Store.F_WAKE.equals(page)) {
            showWakeGuardPage();
        } else if (Store.F_CALL.equals(page)) {
            showCallGuardPage();
        } else if (Store.F_RAM.equals(page)) {
            showRamPage();
        } else if (Store.F_BACKUP.equals(page)) {
            showBackupPage();
        }
    }

    private void showMainCustomize() {
        topTitle.setText("Customize");
        topRightBtn.setText("+ Features");
        topRightBtn.setVisibility(View.VISIBLE);
        topRightBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openPage(PAGE_PICKER);
            }
        });

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(18), dp(8), dp(18), dp(24));

        for (final String f : Store.ALL_FEATURES) {
            if (!store.has(f)) continue;
            TextView item = new TextView(this);
            item.setText(Store.featureTitle(f));
            item.setTextSize(17);
            item.setTextColor(0xFF111111);
            item.setPadding(0, dp(14), 0, dp(14));
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openPage(f);
                }
            });
            list.addView(item);
        }

        sv.addView(list);
        contentBox.addView(sv, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showFeaturePicker() {
        topTitle.setText("Features");
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(18), dp(6), dp(14), dp(24));

        for (final String f : Store.ALL_FEATURES) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));

            TextView tv = new TextView(this);
            tv.setText(Store.featureTitle(f));
            tv.setTextSize(16);
            tv.setTextColor(0xFF111111);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final TextView btn = new TextView(this);
            btn.setTextSize(22);
            btn.setGravity(Gravity.CENTER);
            btn.setTextColor(0xFF111111);
            btn.setText(store.has(f) ? "−" : "+");
            btn.setMinimumWidth(dp(44));
            btn.setMinimumHeight(dp(40));
            View.OnClickListener toggle = new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (store.has(f)) {
                        store.features.remove(f);
                        btn.setText("+");
                    } else {
                        store.features.add(f);
                        btn.setText("−");
                    }
                    store.save();
                }
            };
            btn.setOnClickListener(toggle);
            row.setOnClickListener(toggle);
            row.addView(btn);
            list.addView(row);
        }

        sv.addView(list);
        contentBox.addView(sv, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showAddAppsPage() {
        topTitle.setText("Add Apps");

        final EditText search = new EditText(this);
        search.setHint("Search apps...");
        search.setSingleLine(true);
        search.setTextSize(16);
        search.setTextColor(0xFF111111);
        search.setHintTextColor(0xFF888888);
        search.setPadding(dp(18), dp(12), dp(18), dp(12));
        search.setBackgroundColor(0xFFF6F6F6);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(dp(14), dp(4), dp(14), dp(8));
        contentBox.addView(search, slp);

        final TextView status = new TextView(this);
        status.setText("Loading apps...");
        status.setTextSize(14);
        status.setTextColor(0xFF666666);
        status.setPadding(dp(18), dp(12), dp(18), dp(12));
        contentBox.addView(status);

        final ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setDividerHeight(0);
        lv.setBackgroundColor(Color.WHITE);
        contentBox.addView(lv, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final List<AppEntry> shown = new ArrayList<>();
        final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int p) { return shown.get(p); }
            @Override public long getItemId(int p) { return p; }

            @Override
            public View getView(int pos, View convertView, ViewGroup parent) {
                AddHolder h;
                if (convertView == null) {
                    LinearLayout row = new LinearLayout(CustomizeActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(18), dp(8), dp(12), dp(8));

                    LinearLayout txtCol = new LinearLayout(CustomizeActivity.this);
                    txtCol.setOrientation(LinearLayout.VERTICAL);

                    TextView t1 = new TextView(CustomizeActivity.this);
                    t1.setTextSize(16);
                    t1.setTextColor(0xFF111111);
                    t1.setSingleLine(true);
                    t1.setEllipsize(TextUtils.TruncateAt.END);
                    txtCol.addView(t1);

                    TextView t2 = new TextView(CustomizeActivity.this);
                    t2.setTextSize(11);
                    t2.setTextColor(0xFF888888);
                    t2.setSingleLine(true);
                    t2.setEllipsize(TextUtils.TruncateAt.END);
                    txtCol.addView(t2);

                    row.addView(txtCol, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    TextView act = new TextView(CustomizeActivity.this);
                    act.setTextSize(22);
                    act.setTextColor(0xFF111111);
                    act.setGravity(Gravity.CENTER);
                    act.setMinimumWidth(dp(44));
                    act.setMinimumHeight(dp(40));
                    row.addView(act);

                    h = new AddHolder(t1, t2, act);
                    row.setTag(h);
                    convertView = row;
                } else {
                    h = (AddHolder) convertView.getTag();
                }

                final AppEntry e = shown.get(pos);
                h.title.setText(e.label);
                h.sub.setText(e.pkg);
                boolean added = store.homeApps.contains(e.key);
                h.btn.setText(added ? "−" : "+");

                View.OnClickListener click = new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (store.homeApps.contains(e.key)) {
                            store.removeHomeApp(e.key);
                        } else {
                            store.homeApps.add(0, e.key);
                        }
                        store.save();
                        notifyDataSetChanged();
                    }
                };
                h.btn.setOnClickListener(click);
                convertView.setOnClickListener(click);
                return convertView;
            }
        };
        lv.setAdapter(adapter);

        final Runnable applyFilter = new Runnable() {
            @Override
            public void run() {
                if (cachedAllApps == null) return;
                String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
                shown.clear();
                if (q.isEmpty()) {
                    shown.addAll(cachedAllApps);
                } else {
                    List<AppEntry> starts = new ArrayList<>();
                    List<AppEntry> wordStarts = new ArrayList<>();
                    List<AppEntry> contains = new ArrayList<>();
                    for (AppEntry e : cachedAllApps) {
                        if (e.labelLower.startsWith(q)) {
                            starts.add(e);
                        } else if (e.labelLower.contains(" " + q)) {
                            wordStarts.add(e);
                        } else if (e.labelLower.contains(q) || e.pkgLower.contains(q)) {
                            contains.add(e);
                        }
                    }
                    shown.addAll(starts);
                    shown.addAll(wordStarts);
                    if (shown.isEmpty()) {
                        shown.addAll(contains);
                    }
                }
                status.setText(shown.size() + " apps");
                adapter.notifyDataSetChanged();
            }
        };

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { applyFilter.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        if (cachedAllApps != null) {
            applyFilter.run();
        } else {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final List<AppEntry> loaded = loadAllApps();
                    handler.post(new Runnable() {
                        @Override
                        public void run() {
                            cachedAllApps = loaded;
                            if (Store.F_APPS.equals(currentPage)) {
                                applyFilter.run();
                            }
                        }
                    });
                }
            }).start();
        }
    }

    private List<AppEntry> loadAllApps() {
        List<AppEntry> out = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        Set<String> seenPkgs = new HashSet<>();
        String myPkg = getPackageName();

        try {
            Intent main = new Intent(Intent.ACTION_MAIN);
            main.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ris = pm.queryIntentActivities(main, 0);
            if (ris != null) {
                for (ResolveInfo ri : ris) {
                    if (ri == null || ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    String cls = ri.activityInfo.name;
                    if (myPkg.equals(pkg)) continue;
                    String key = pkg + "/" + cls;
                    if (seenKeys.contains(key)) continue;
                    seenKeys.add(key);
                    seenPkgs.add(pkg);
                    CharSequence cs = ri.loadLabel(pm);
                    String label = (cs != null && cs.length() > 0) ? cs.toString().trim() : pkg;
                    out.add(new AppEntry(key, pkg, label));
                }
            }
        } catch (Throwable ignored) {}

        try {
            List<ApplicationInfo> ais = pm.getInstalledApplications(0);
            if (ais != null) {
                for (ApplicationInfo ai : ais) {
                    if (ai == null || myPkg.equals(ai.packageName)) continue;
                    if (seenPkgs.contains(ai.packageName)) continue;
                    seenPkgs.add(ai.packageName);
                    String key = ai.packageName + "/";
                    CharSequence cs = ai.loadLabel(pm);
                    String label = (cs != null && cs.length() > 0) ? cs.toString().trim() : ai.packageName;
                    out.add(new AppEntry(key, ai.packageName, label));
                }
            }
        } catch (Throwable ignored) {}

        Collections.sort(out, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                int c = a.labelLower.compareTo(b.labelLower);
                return c != 0 ? c : a.pkgLower.compareTo(b.pkgLower);
            }
        });
        return out;
    }

    private void showRenamePage() {
        topTitle.setText("Rename Apps");
        if (store.homeApps.isEmpty()) {
            addHint("No apps on home screen yet.");
            return;
        }
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(18), dp(8), dp(18), dp(24));

        for (final String key : store.homeApps) {
            final String sysName = MainActivity.resolveSystemLabel(pm, key);
            final String cur = store.renames.containsKey(key) ? store.renames.get(key) : sysName;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(12), 0, dp(12));

            TextView t1 = new TextView(this);
            t1.setText(cur);
            t1.setTextSize(16);
            t1.setTextColor(0xFF111111);
            row.addView(t1);

            if (!cur.equals(sysName)) {
                TextView t2 = new TextView(this);
                t2.setText("Original: " + sysName);
                t2.setTextSize(12);
                t2.setTextColor(0xFF777777);
                row.addView(t2);
            }

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    final EditText et = new EditText(CustomizeActivity.this);
                    et.setSingleLine(true);
                    et.setText(store.renames.containsKey(key) ? store.renames.get(key) : sysName);
                    et.setSelection(et.getText().length());

                    new AlertDialog.Builder(CustomizeActivity.this)
                        .setTitle("Rename")
                        .setView(et)
                        .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                String nv = et.getText().toString().trim();
                                if (nv.isEmpty() || nv.equals(sysName)) {
                                    store.renames.remove(key);
                                } else {
                                    store.renames.put(key, nv);
                                }
                                store.save();
                                openPage(Store.F_RENAME);
                            }
                        })
                        .setNeutralButton("Reset", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int w) {
                                store.renames.remove(key);
                                store.save();
                                openPage(Store.F_RENAME);
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
                }
            });
            list.addView(row);
        }

        sv.addView(list);
        contentBox.addView(sv, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showPerAppTogglePage(final String feature) {
        topTitle.setText(Store.featureTitle(feature));
        final Set<String> targetSet = store.setForFeature(feature);
        if (targetSet == null) return;

        if (store.homeApps.isEmpty()) {
            addHint("No apps on home screen yet.");
            return;
        }

        boolean allOn = true;
        for (String k : store.homeApps) {
            if (!targetSet.contains(k)) {
                allOn = false;
                break;
            }
        }
        final boolean isAllOn = allOn;
        topRightBtn.setText(isAllOn ? "All OFF" : "All ON");
        topRightBtn.setVisibility(View.VISIBLE);
        topRightBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isAllOn) {
                    targetSet.clear();
                } else {
                    targetSet.addAll(store.homeApps);
                }
                store.save();
                openPage(feature);
            }
        });

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(18), dp(8), dp(14), dp(24));

        for (final String key : store.homeApps) {
            String label = store.renames.containsKey(key)
                ? store.renames.get(key)
                : MainActivity.resolveSystemLabel(pm, key);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(10), 0, dp(10));

            TextView tv = new TextView(this);
            tv.setText(label);
            tv.setTextSize(16);
            tv.setTextColor(0xFF111111);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final Switch sw = new Switch(this);
            sw.setChecked(targetSet.contains(key));
            sw.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (sw.isChecked()) targetSet.add(key);
                    else targetSet.remove(key);
                    store.save();
                }
            });
            row.addView(sw);
            list.addView(row);
        }

        sv.addView(list);
        contentBox.addView(sv, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void showStylePage() {
        topTitle.setText("Font, Gap & Align");
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18), dp(8), dp(18), dp(24));

        final TextView fontLbl = new TextView(this);
        fontLbl.setTextSize(15);
        fontLbl.setTextColor(0xFF111111);
        body.addView(fontLbl);

        SeekBar fontBar = new SeekBar(this);
        fontBar.setMax(12);
        fontBar.setProgress(store.fontSizeSp - 12);
        fontBar.setPadding(0, dp(6), 0, dp(14));
        body.addView(fontBar);

        final TextView gapLbl = new TextView(this);
        gapLbl.setTextSize(15);
        gapLbl.setTextColor(0xFF111111);
        body.addView(gapLbl);

        SeekBar gapBar = new SeekBar(this);
        gapBar.setMax(26);
        gapBar.setProgress(store.gapDp - 2);
        gapBar.setPadding(0, dp(6), 0, dp(16));
        body.addView(gapBar);

        TextView alignLbl = new TextView(this);
        alignLbl.setText("Alignment");
        alignLbl.setTextSize(15);
        alignLbl.setTextColor(0xFF111111);
        body.addView(alignLbl);

        LinearLayout alignRow = new LinearLayout(this);
        alignRow.setOrientation(LinearLayout.HORIZONTAL);
        alignRow.setPadding(0, dp(8), 0, dp(18));

        final TextView[] alignBtns = new TextView[3];
        String[] alignNames = {"Left", "Center", "Right"};

        final LinearLayout previewBox = new LinearLayout(this);
        previewBox.setOrientation(LinearLayout.VERTICAL);
        previewBox.setBackgroundColor(Color.WHITE);
        previewBox.setPadding(0, dp(10), 0, dp(10));

        final Runnable updatePreview = new Runnable() {
            @Override
            public void run() {
                fontLbl.setText("Font Size: " + store.fontSizeSp);
                gapLbl.setText("App Gap: " + store.gapDp);

                for (int i = 0; i < 3; i++) {
                    boolean sel = (store.align == i);
                    alignBtns[i].setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                    alignBtns[i].setBackgroundColor(sel ? 0xFFEEEEEE : Color.WHITE);
                }

                previewBox.removeAllViews();
                previewBox.addView(buildSampleRow("Phone", store.fontSizeSp, store.gapDp, store.align));
                previewBox.addView(buildSampleRow("Sample Long App Name", store.fontSizeSp, store.gapDp, store.align));
            }
        };

        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView b = new TextView(this);
            b.setText(alignNames[i]);
            b.setTextSize(14);
            b.setTextColor(0xFF111111);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(12), dp(10), dp(12), dp(10));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    store.align = idx;
                    store.save();
                    updatePreview.run();
                }
            });
            alignBtns[i] = b;
            alignRow.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        body.addView(alignRow);

        fontBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                store.fontSizeSp = 12 + p;
                updatePreview.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                store.save();
            }
        });

        gapBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                store.gapDp = 2 + p;
                updatePreview.run();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                store.save();
            }
        });

        TextView prevTitle = new TextView(this);
        prevTitle.setText("Live Preview");
        prevTitle.setTextSize(13);
        prevTitle.setTextColor(0xFF777777);
        prevTitle.setPadding(0, dp(4), 0, dp(6));
        body.addView(prevTitle);

        body.addView(previewBox);
        updatePreview.run();

        sv.addView(body);
        contentBox.addView(sv, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private View buildSampleRow(String name, int fontSp, int gapDp, int align) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padV = dp(Math.max(4, gapDp));
        row.setPadding(0, padV, 0, padV);

        int iconPx = dp(Math.max(18, Math.min(34, fontSp + 6)));
        View logo = new View(this);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(0xFFDDDDDD);
        gd.setCornerRadius(dp(5));
        logo.setBackground(gd);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(iconPx, iconPx);
        lp.rightMargin = dp(10);
        row.addView(logo, lp);

        int alignGrav = (align == 1) ? Gravity.CENTER_HORIZONTAL
            : (align == 2 ? Gravity.END : Gravity.START);
        TextView tv = new TextView(this);
        tv.setText(name);
        tv.setTextSize(fontSp);
        tv.setTextColor(0xFF111111);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER_VERTICAL | alignGrav);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.addView(Icons.make(this, Icons.MINUS, 30, 14, 0xFF444444));
        row.addView(Icons.make(this, Icons.DOTS, 28, 15, 0xFF444444));
        row.addView(Icons.make(this, Icons.BIN, 30, 14, 0xFF444444));
        return row;
    }

    private void showLockPage() {
        topTitle.setText("Layout Lock");
        LinearLayout body = paddedBody();
        addSwitchRow(body, "Lock Home Screen (block drag & long-press)", store.layoutLocked, new OnToggle() {
            @Override
            public void onToggle(boolean on) {
                store.layoutLocked = on;
                store.save();
            }
        });
        contentBox.addView(body);
    }

    private void showWakeGuardPage() {
        topTitle.setText("Wake Auto-Off Guard");
        LinearLayout body = paddedBody();

        addAccessibilityStatusRow(body);

        addSwitchRow(body, "Enable Wake Auto-Off", store.wakeOn, new OnToggle() {
            @Override
            public void onToggle(boolean on) {
                store.wakeOn = on;
                store.save();
            }
        });

        final TextView secLbl = new TextView(this);
        secLbl.setText("Auto-Off After: " + store.wakeSec + " sec (if no touch)");
        secLbl.setTextSize(15);
        secLbl.setTextColor(0xFF111111);
        secLbl.setPadding(0, dp(16), 0, dp(6));
        body.addView(secLbl);

        SeekBar sb = new SeekBar(this);
        sb.setMax(17);
        sb.setProgress(store.wakeSec - 3);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int p, boolean u) {
                store.wakeSec = 3 + p;
                secLbl.setText("Auto-Off After: " + store.wakeSec + " sec (if no touch)");
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                store.save();
            }
        });
        body.addView(sb);

        contentBox.addView(body);
    }

    private void showCallGuardPage() {
        topTitle.setText("SIM Call Guard (5s)");
        LinearLayout body = paddedBody();

        addAccessibilityStatusRow(body);

        boolean phoneOk = checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
        TextView permRow = new TextView(this);
        permRow.setText(phoneOk ? "Phone State Permission: ON" : "Phone State Permission: OFF (Tap to Allow)");
        permRow.setTextSize(15);
        permRow.setTextColor(phoneOk ? 0xFF2E7D32 : 0xFFC62828);
        permRow.setPadding(0, dp(10), 0, dp(14));
        if (!phoneOk) {
            permRow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE}, REQ_PHONE);
                }
            });
        }
        body.addView(permRow);

        addSwitchRow(body, "Enable Ear-Proof SIM Call Guard", store.callOn, new OnToggle() {
            @Override
            public void onToggle(boolean on) {
                store.callOn = on;
                store.save();
            }
        });

        addSwitchRow(body, "Also guard 6s after call starts", store.callStartGuard, new OnToggle() {
            @Override
            public void onToggle(boolean on) {
                store.callStartGuard = on;
                store.save();
            }
        });

        final TextView secLbl = new TextView(this);
        secLbl.setText("Call Guard Auto-Off: " + store.callSec + " sec");
        secLbl.setTextSize(15);
        secLbl.setTextColor(0xFF111111);
        secLbl.setPadding(0, dp(16), 0, dp(6));
        body.addView(secLbl);

        SeekBar sb = new SeekBar(this);
        sb.setMax(9);
        sb.setProgress(store.callSec - 3);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int p, boolean u) {
                store.callSec = 3 + p;
                secLbl.setText("Call Guard Auto-Off: " + store.callSec + " sec");
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                store.save();
            }
        });
        body.addView(sb);

        contentBox.addView(body);
    }

    private void showRamPage() {
        topTitle.setText("Live RAM Monitor");
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout body = paddedBody();

        addAccessibilityStatusRow(body);

        addSwitchRow(body, "Show Floating Live RAM Box", store.ramOn, new OnToggle() {
            @Override
            public void onToggle(boolean on) {
                store.ramOn = on;
                store.save();
            }
        });

        TextView svcBtn = new TextView(this);
        svcBtn.setText("Open Running Services Now (1-Tap)");
        svcBtn.setTextSize(15);
        svcBtn.setTypeface(Typeface.DEFAULT_BOLD);
        svcBtn.setTextColor(0xFF111111);
        svcBtn.setBackgroundColor(0xFFF2F2F2);
        svcBtn.setGravity(Gravity.CENTER);
        svcBtn.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams sbp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbp.setMargins(0, dp(10), 0, dp(16));
        svcBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                triggerRunningServices(CustomizeActivity.this);
            }
        });
        body.addView(svcBtn, sbp);

        TextView cropHdr = new TextView(this);
        cropHdr.setText("Crop Data Lines");
        cropHdr.setTextSize(13);
        cropHdr.setTextColor(0xFF777777);
        cropHdr.setPadding(0, dp(4), 0, dp(4));
        body.addView(cropHdr);

        addRamBitSwitch(body, "Main RAM (Used / Avail / Total)", Store.RAM_BIT_MAIN);
        addRamBitSwitch(body, "ZRAM / Swap", Store.RAM_BIT_ZRAM);
        addRamBitSwitch(body, "Free & Cache / Buffers", Store.RAM_BIT_CACHE);
        addRamBitSwitch(body, "Active & Kernel / Slab", Store.RAM_BIT_KERNEL);
        addRamBitSwitch(body, "Kill Limit & Low-Mem Status", Store.RAM_BIT_LIMIT);
        addRamBitSwitch(body, "Services & Close Buttons in Box", Store.RAM_BIT_SERVICES);

        final TextView fontLbl = new TextView(this);
        fontLbl.setText("Text Size: " + store.ramFontSp);
        fontLbl.setTextSize(15);
        fontLbl.setTextColor(0xFF111111);
        fontLbl.setPadding(0, dp(14), 0, dp(4));
        body.addView(fontLbl);

        SeekBar fontBar = new SeekBar(this);
        fontBar.setMax(7); // 9..16 sp
        fontBar.setProgress(store.ramFontSp - 9);
        fontBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean u) {
                store.ramFontSp = 9 + p;
                fontLbl.setText("Text Size: " + store.ramFontSp);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                store.save();
            }
        });
        body.addView(fontBar);

        final TextView widthLbl = new TextView(this);
        widthLbl.setText("Box Width: " + store.ramWidthDp);
        widthLbl.setTextSize(15);
        widthLbl.setTextColor(0xFF111111);
        widthLbl.setPadding(0, dp(14), 0, dp(4));
        body.addView(widthLbl);

        SeekBar widthBar = new SeekBar(this);
        widthBar.setMax(150); // 130..280 dp
        widthBar.setProgress(store.ramWidthDp - 130);
        widthBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean u) {
                store.ramWidthDp = 130 + p;
                widthLbl.setText("Box Width: " + store.ramWidthDp);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                store.save();
            }
        });
        body.addView(widthBar);

        final TextView intLbl = new TextView(this);
        intLbl.setText("Refresh Speed: " + store.ramIntervalSec + " sec");
        intLbl.setTextSize(15);
        intLbl.setTextColor(0xFF111111);
        intLbl.setPadding(0, dp(14), 0, dp(4));
        body.addView(intLbl);

        SeekBar intBar = new SeekBar(this);
        intBar.setMax(4); // 1..5 sec
        intBar.setProgress(store.ramIntervalSec - 1);
        intBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean u) {
                store.ramIntervalSec = 1 + p;
                intLbl.setText("Refresh Speed: " + store.ramIntervalSec + " sec");
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                store.save();
            }
        });
        body.addView(intBar);

        TextView tip = new TextView(this);
        tip.setText("Tip: Drag box anywhere. Tap box to collapse/expand.");
        tip.setTextSize(12);
        tip.setTextColor(0xFF777777);
        tip.setPadding(0, dp(16), 0, dp(8));
        body.addView(tip);

        sv.addView(body);
        contentBox.addView(sv, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void addRamBitSwitch(LinearLayout parent, String label, final int bit) {
        addSwitchRow(parent, label, (store.ramLines & bit) != 0, new OnToggle() {
            @Override
            public void onToggle(boolean on) {
                if (on) {
                    store.ramLines |= bit;
                } else {
                    int next = store.ramLines & ~bit;
                    store.ramLines = (next == 0) ? Store.RAM_BIT_MAIN : next;
                }
                store.save();
            }
        });
    }

    private void showBackupPage() {
        topTitle.setText("Auto-Backup Folder");
        LinearLayout body = paddedBody();

        boolean ok = store.hasStoragePermission();
        TextView st = new TextView(this);
        st.setText(ok
            ? "Auto-Backup: ACTIVE\nFolder: Documents/MinLauncher/config.txt"
            : "Storage Permission: OFF (Tap to Allow)");
        st.setTextSize(15);
        st.setTextColor(ok ? 0xFF2E7D32 : 0xFFC62828);
        st.setPadding(0, dp(10), 0, dp(16));
        if (!ok) {
            st.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    requestPermissions(new String[]{
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    }, REQ_STORAGE);
                }
            });
        } else {
            store.saveToExternalIfAllowed();
        }
        body.addView(st);

        if (ok && store.backupFileExists()) {
            TextView restoreBtn = new TextView(this);
            restoreBtn.setText("Restore From Folder Now");
            restoreBtn.setTextSize(15);
            restoreBtn.setTypeface(Typeface.DEFAULT_BOLD);
            restoreBtn.setTextColor(0xFF111111);
            restoreBtn.setPadding(0, dp(12), 0, dp(12));
            restoreBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (store.restoreFromExternalIfExists()) {
                        openPage(PAGE_MAIN);
                    }
                }
            });
            body.addView(restoreBtn);
        }

        contentBox.addView(body);
    }

    private void addAccessibilityStatusRow(LinearLayout body) {
        boolean on = isAccessibilityEnabled(this);
        TextView row = new TextView(this);
        row.setText(on ? "Accessibility Service: ON" : "Accessibility Service: OFF (Tap to Enable)");
        row.setTextSize(15);
        row.setTextColor(on ? 0xFF2E7D32 : 0xFFC62828);
        row.setPadding(0, dp(10), 0, dp(10));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                } catch (Throwable ignored) {}
            }
        });
        body.addView(row);
    }

    public static void triggerRunningServices(Context ctx) {
        if (isAccessibilityEnabled(ctx)) {
            try {
                Intent i = new Intent(Store.ACTION_OPEN_SERVICES);
                i.setPackage(ctx.getPackageName());
                ctx.sendBroadcast(i);
                return;
            } catch (Throwable ignored) {}
        }
        try {
            Intent dev = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            dev.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            ctx.startActivity(dev);
        } catch (Throwable ignored) {}
    }

    public static boolean isAccessibilityEnabled(Context ctx) {
        try {
            String enabled = Settings.Secure.getString(
                ctx.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null) return false;
            String expected = ctx.getPackageName() + "/" + GuardService.class.getName();
            String shortName = ctx.getPackageName() + "/.GuardService";
            return enabled.contains(expected) || enabled.contains(shortName);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private LinearLayout paddedBody() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18), dp(10), dp(18), dp(24));
        return body;
    }

    private void addHint(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(15);
        tv.setTextColor(0xFF777777);
        tv.setPadding(dp(18), dp(24), dp(18), dp(12));
        contentBox.addView(tv);
    }

    private void addSwitchRow(LinearLayout parent, String label, boolean checked, final OnToggle cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(15);
        tv.setTextColor(0xFF111111);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cb.onToggle(sw.isChecked());
            }
        });
        row.addView(sw);
        parent.addView(row);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private interface OnToggle {
        void onToggle(boolean on);
    }

    private static final class AppEntry {
        final String key;
        final String pkg;
        final String label;
        final String labelLower;
        final String pkgLower;

        AppEntry(String key, String pkg, String label) {
            this.key = key;
            this.pkg = pkg;
            this.label = label;
            this.labelLower = label.toLowerCase(Locale.ROOT);
            this.pkgLower = pkg.toLowerCase(Locale.ROOT);
        }
    }

    private static final class AddHolder {
        final TextView title;
        final TextView sub;
        final TextView btn;

        AddHolder(TextView title, TextView sub, TextView btn) {
            this.title = title;
            this.sub = sub;
            this.btn = btn;
        }
    }
}
