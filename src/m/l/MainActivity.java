package m.l;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {

    private Store store;
    private PackageManager pm;
    private ScrollView scrollView;
    private LinearLayout listBox;
    private View ramToggle;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, Bitmap> iconCache = new HashMap<>();
    private final Map<String, String> labelCache = new HashMap<>();

    private String activeLongKey = null;
    private int touchSlop;
    private boolean syncRegistered = false;

    private final BroadcastReceiver syncReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            store.load();
            updateRamToggle();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pm = getPackageManager();
        store = new Store(this);
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();

        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().setNavigationBarColor(Color.WHITE);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);
        root.setFitsSystemWindows(true);

        scrollView = new ScrollView(this);
        scrollView.setBackgroundColor(Color.WHITE);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scrollView.setFillViewport(true);

        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setBackgroundColor(Color.WHITE);
        listBox.setPadding(0, dp(48), 0, dp(24));
        listBox.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clearStickyLongPress();
            }
        });

        scrollView.addView(listBox, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scrollView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top-left floating RAM quick toggle (hidden until Live RAM feature is added)
        ramToggle = Icons.make(this, Icons.RAM, 44, 18, 0xFF999999);
        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(dp(44), dp(44));
        rp.gravity = Gravity.TOP | Gravity.START;
        rp.topMargin = dp(4);
        rp.leftMargin = dp(6);
        ramToggle.setVisibility(View.GONE);
        ramToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clearStickyLongPress();
                if (!store.ramOn && !CustomizeActivity.isAccessibilityEnabled(MainActivity.this)) {
                    Intent i = new Intent(MainActivity.this, CustomizeActivity.class);
                    i.putExtra("page", Store.F_RAM);
                    startActivity(i);
                    return;
                }
                store.ramOn = !store.ramOn;
                store.save();
                updateRamToggle();
            }
        });
        root.addView(ramToggle, rp);

        // Top-right floating Pencil icon (no border, no box)
        View pencil = Icons.make(this, Icons.PENCIL, 44, 18, 0xFF333333);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(dp(44), dp(44));
        pp.gravity = Gravity.TOP | Gravity.END;
        pp.topMargin = dp(4);
        pp.rightMargin = dp(6);
        pencil.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clearStickyLongPress();
                startActivity(new Intent(MainActivity.this, CustomizeActivity.class));
            }
        });
        root.addView(pencil, pp);

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        store.load();
        pruneUninstalledApps();
        activeLongKey = null;
        updateRamToggle();
        renderList();
        if (!syncRegistered) {
            try {
                registerReceiver(syncReceiver, new IntentFilter(Store.ACTION_SYNC));
                syncRegistered = true;
            } catch (Throwable ignored) {}
        }
    }

    @Override
    protected void onPause() {
        if (syncRegistered) {
            try {
                unregisterReceiver(syncReceiver);
            } catch (Throwable ignored) {}
            syncRegistered = false;
        }
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (activeLongKey != null) {
            clearStickyLongPress();
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            iconCache.clear();
        }
    }

    private void updateRamToggle() {
        if (ramToggle == null) return;
        if (store.has(Store.F_RAM)) {
            ramToggle.setVisibility(View.VISIBLE);
            Icons.setColor(ramToggle, store.ramOn ? 0xFF111111 : 0xFFAAAAAA);
        } else {
            ramToggle.setVisibility(View.GONE);
        }
    }

    private void pruneUninstalledApps() {
        if (store.homeApps.isEmpty()) return;
        List<String> dead = new ArrayList<>();
        for (String key : store.homeApps) {
            String pkg = Store.pkgOf(key);
            try {
                pm.getApplicationInfo(pkg, 0);
            } catch (PackageManager.NameNotFoundException e) {
                dead.add(key);
            } catch (Throwable ignored) {}
        }
        if (!dead.isEmpty()) {
            for (String k : dead) {
                store.removeHomeApp(k);
                iconCache.remove(k);
                labelCache.remove(k);
            }
            store.save();
        }
    }

    private void clearStickyLongPress() {
        if (activeLongKey == null) return;
        activeLongKey = null;
        for (int i = 0; i < listBox.getChildCount(); i++) {
            View row = listBox.getChildAt(i);
            Object tag = row.getTag();
            if (tag instanceof RowHolder) {
                ((RowHolder) tag).actions.setVisibility(View.GONE);
            }
        }
    }

    private void renderList() {
        listBox.removeAllViews();
        if (store.homeApps.isEmpty()) return;

        int fontSp = store.has(Store.F_STYLE) ? store.fontSizeSp : 18;
        int gap = store.has(Store.F_STYLE) ? store.gapDp : 10;
        int align = store.has(Store.F_STYLE) ? store.align : 0;

        int padV = dp(Math.max(4, gap));
        int alignGrav = (align == 1) ? Gravity.CENTER_HORIZONTAL
            : (align == 2 ? Gravity.END : Gravity.START);
        int iconSizePx = dp(Math.max(18, Math.min(34, fontSp + 6)));

        boolean useRename = store.has(Store.F_RENAME);
        boolean useLogo = store.has(Store.F_LOGO);
        boolean useScroll = store.has(Store.F_SCROLL);
        boolean useMinus = store.has(Store.F_MINUS);
        boolean useInfo = store.has(Store.F_INFO);
        boolean useUninst = store.has(Store.F_UNINST);
        boolean locked = store.has(Store.F_LOCK) && store.layoutLocked;

        for (int i = 0; i < store.homeApps.size(); i++) {
            final String key = store.homeApps.get(i);
            final LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(18), padV, dp(14), padV);
            row.setBackgroundColor(Color.TRANSPARENT);

            if (useLogo && store.logoApps.contains(key)) {
                Bitmap bmp = loadIcon(key, iconSizePx);
                if (bmp != null) {
                    ImageView iv = new ImageView(this);
                    iv.setImageBitmap(bmp);
                    iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(iconSizePx, iconSizePx);
                    ip.rightMargin = dp(10);
                    row.addView(iv, ip);
                }
            }

            String name = resolveDisplayName(key, useRename);
            final TextView tv = new TextView(this);
            tv.setText(name);
            tv.setTextSize(fontSp);
            tv.setTextColor(0xFF111111);
            tv.setSingleLine(true);
            tv.setGravity(Gravity.CENTER_VERTICAL | alignGrav);

            final PassiveHScroll scroller;
            LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (useScroll && store.scrollApps.contains(key)) {
                scroller = new PassiveHScroll(this);
                scroller.setHorizontalScrollBarEnabled(false);
                scroller.setFillViewport(true);
                scroller.addView(tv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                row.addView(scroller, nameLp);
            } else {
                scroller = null;
                tv.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(tv, nameLp);
            }

            final LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            actions.setVisibility(key.equals(activeLongKey) ? View.VISIBLE : View.GONE);

            boolean hasAnyAction = false;
            if (useMinus && store.minusApps.contains(key)) {
                hasAnyAction = true;
                View btnMinus = Icons.make(this, Icons.MINUS, 34, 15, 0xFF222222);
                btnMinus.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        store.removeHomeApp(key);
                        store.save();
                        activeLongKey = null;
                        renderList();
                    }
                });
                actions.addView(btnMinus);
            }
            if (useInfo && store.infoApps.contains(key)) {
                hasAnyAction = true;
                View btnInfo = Icons.make(this, Icons.DOTS, 32, 16, 0xFF222222);
                btnInfo.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        clearStickyLongPress();
                        openAppInfo(Store.pkgOf(key));
                    }
                });
                actions.addView(btnInfo);
            }
            if (useUninst && store.uninstApps.contains(key)) {
                hasAnyAction = true;
                View btnBin = Icons.make(this, Icons.BIN, 34, 15, 0xFF222222);
                btnBin.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        clearStickyLongPress();
                        requestUninstall(Store.pkgOf(key));
                    }
                });
                actions.addView(btnBin);
            }

            LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            actLp.leftMargin = dp(4);
            row.addView(actions, actLp);

            final RowHolder holder = new RowHolder(key, actions, scroller, tv, hasAnyAction);
            row.setTag(holder);

            attachRowTouch(row, holder, locked);
            listBox.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private void attachRowTouch(final LinearLayout row, final RowHolder holder, final boolean locked) {
        row.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY, lastX, lastY;
            boolean longTriggered;
            boolean dragging;
            boolean hScrolling;
            boolean moved;
            final Runnable longTask = new Runnable() {
                @Override
                public void run() {
                    if (locked || moved || hScrolling) return;
                    longTriggered = true;
                    row.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    clearStickyLongPress();
                    if (holder.hasAnyAction) {
                        activeLongKey = holder.key;
                        holder.actions.setVisibility(View.VISIBLE);
                    }
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int act = e.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    downX = lastX = e.getRawX();
                    downY = lastY = e.getRawY();
                    longTriggered = false;
                    dragging = false;
                    hScrolling = false;
                    moved = false;
                    if (!locked) {
                        handler.postDelayed(longTask, 400);
                    }
                    return true;
                } else if (act == MotionEvent.ACTION_MOVE) {
                    float rx = e.getRawX();
                    float ry = e.getRawY();
                    float dxTotal = rx - downX;
                    float dyTotal = ry - downY;

                    if (longTriggered && !locked) {
                        if (!dragging && Math.abs(dyTotal) > touchSlop) {
                            dragging = true;
                            holder.actions.setVisibility(View.GONE);
                            activeLongKey = null;
                            row.setBackgroundColor(0xFFF0F0F0);
                            scrollView.requestDisallowInterceptTouchEvent(true);
                        }
                        if (dragging) {
                            handleDragMove(row, ry);
                        }
                        lastX = rx;
                        lastY = ry;
                        return true;
                    }

                    if (!moved && (Math.abs(dxTotal) > touchSlop || Math.abs(dyTotal) > touchSlop)) {
                        moved = true;
                        handler.removeCallbacks(longTask);
                        if (holder.scroller != null && Math.abs(dxTotal) > Math.abs(dyTotal)) {
                            hScrolling = true;
                            scrollView.requestDisallowInterceptTouchEvent(true);
                        }
                    }

                    if (hScrolling && holder.scroller != null) {
                        int step = Math.round(lastX - rx);
                        int max = Math.max(0, holder.nameTv.getWidth() - holder.scroller.getWidth());
                        int nx = Math.max(0, Math.min(max, holder.scroller.getScrollX() + step));
                        holder.scroller.scrollTo(nx, 0);
                        lastX = rx;
                        lastY = ry;
                        return true;
                    }

                    lastX = rx;
                    lastY = ry;
                    return false;
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    handler.removeCallbacks(longTask);
                    if (dragging) {
                        dragging = false;
                        row.setBackgroundColor(Color.TRANSPARENT);
                        scrollView.requestDisallowInterceptTouchEvent(false);
                        store.save();
                        return true;
                    }
                    if (hScrolling) {
                        hScrolling = false;
                        scrollView.requestDisallowInterceptTouchEvent(false);
                        return true;
                    }
                    if (act == MotionEvent.ACTION_UP && !longTriggered && !moved) {
                        if (activeLongKey != null) {
                            clearStickyLongPress();
                        } else {
                            launchApp(holder.key);
                        }
                    }
                    return true;
                }
                return false;
            }
        });
    }

    private void handleDragMove(View draggedRow, float rawY) {
        int idx = listBox.indexOfChild(draggedRow);
        if (idx < 0 || idx >= store.homeApps.size()) return;

        int[] svLoc = new int[2];
        scrollView.getLocationOnScreen(svLoc);
        int relY = Math.round(rawY) - svLoc[1];
        if (relY < dp(56)) {
            scrollView.scrollBy(0, -dp(12));
        } else if (relY > scrollView.getHeight() - dp(56)) {
            scrollView.scrollBy(0, dp(12));
        }

        int[] loc = new int[2];
        if (idx > 0) {
            View prev = listBox.getChildAt(idx - 1);
            prev.getLocationOnScreen(loc);
            float mid = loc[1] + prev.getHeight() * 0.5f;
            if (rawY < mid) {
                swapRows(idx, idx - 1);
                return;
            }
        }
        if (idx < listBox.getChildCount() - 1) {
            View next = listBox.getChildAt(idx + 1);
            next.getLocationOnScreen(loc);
            float mid = loc[1] + next.getHeight() * 0.5f;
            if (rawY > mid) {
                swapRows(idx, idx + 1);
            }
        }
    }

    private void swapRows(int from, int to) {
        if (from == to || from < 0 || to < 0 || from >= store.homeApps.size() || to >= store.homeApps.size()) return;
        String item = store.homeApps.remove(from);
        store.homeApps.add(to, item);

        View v = listBox.getChildAt(from);
        listBox.removeViewAt(from);
        listBox.addView(v, to);
    }

    private void launchApp(String key) {
        String pkg = Store.pkgOf(key);
        String cls = Store.clsOf(key);
        try {
            if (!cls.isEmpty()) {
                Intent i = new Intent(Intent.ACTION_MAIN);
                i.addCategory(Intent.CATEGORY_LAUNCHER);
                i.setComponent(new ComponentName(pkg, cls));
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startActivity(i);
                return;
            }
            Intent li = pm.getLaunchIntentForPackage(pkg);
            if (li != null) {
                li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(li);
            }
        } catch (Throwable ignored) {
            try {
                Intent li = pm.getLaunchIntentForPackage(pkg);
                if (li != null) {
                    li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(li);
                }
            } catch (Throwable ignored2) {}
        }
    }

    private void openAppInfo(String pkg) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {}
    }

    private void requestUninstall(String pkg) {
        try {
            Intent i = new Intent(Intent.ACTION_DELETE);
            i.setData(Uri.parse("package:" + pkg));
            startActivity(i);
        } catch (Throwable ignored) {}
    }

    private String resolveDisplayName(String key, boolean useRename) {
        if (useRename) {
            String custom = store.renames.get(key);
            if (custom != null && !custom.trim().isEmpty()) return custom;
        }
        String cached = labelCache.get(key);
        if (cached != null) return cached;

        String label = resolveSystemLabel(pm, key);
        labelCache.put(key, label);
        return label;
    }

    public static String resolveSystemLabel(PackageManager pm, String key) {
        String pkg = Store.pkgOf(key);
        String cls = Store.clsOf(key);
        try {
            if (!cls.isEmpty()) {
                ActivityInfo ai = pm.getActivityInfo(new ComponentName(pkg, cls), 0);
                CharSequence cs = ai.loadLabel(pm);
                if (cs != null && cs.length() > 0) return cs.toString();
            }
        } catch (Throwable ignored) {}
        try {
            ApplicationInfo app = pm.getApplicationInfo(pkg, 0);
            CharSequence cs = app.loadLabel(pm);
            if (cs != null && cs.length() > 0) return cs.toString();
        } catch (Throwable ignored) {}
        return pkg;
    }

    private Bitmap loadIcon(String key, int sizePx) {
        Bitmap b = iconCache.get(key);
        if (b != null && !b.isRecycled()) return b;
        Drawable d = null;
        String pkg = Store.pkgOf(key);
        String cls = Store.clsOf(key);
        try {
            if (!cls.isEmpty()) {
                d = pm.getActivityIcon(new ComponentName(pkg, cls));
            }
        } catch (Throwable ignored) {}
        if (d == null) {
            try {
                d = pm.getApplicationIcon(pkg);
            } catch (Throwable ignored) {}
        }
        if (d == null) return null;
        try {
            int s = Math.max(36, Math.min(96, sizePx));
            Bitmap bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            d.setBounds(0, 0, s, s);
            d.draw(c);
            iconCache.put(key, bmp);
            return bmp;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static final class RowHolder {
        final String key;
        final LinearLayout actions;
        final PassiveHScroll scroller;
        final TextView nameTv;
        final boolean hasAnyAction;

        RowHolder(String key, LinearLayout actions, PassiveHScroll scroller, TextView nameTv, boolean hasAnyAction) {
            this.key = key;
            this.actions = actions;
            this.scroller = scroller;
            this.nameTv = nameTv;
            this.hasAnyAction = hasAnyAction;
        }
    }

    private static final class PassiveHScroll extends HorizontalScrollView {
        PassiveHScroll(Context c) {
            super(c);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            return false;
        }
    }
}
