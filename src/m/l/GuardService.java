package m.l;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.Locale;

public class GuardService extends AccessibilityService {

    private Store store;
    private WindowManager wm;
    private PowerManager pm;
    private TelephonyManager tm;
    private ActivityManager am;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int touchSlop = 16;

    private View wakeWatcher = null;
    private View callOverlay = null;
    private View ramOverlay = null;
    private WindowManager.LayoutParams ramLp = null;
    private TextView ramText = null;
    private LinearLayout ramActionRow = null;
    private boolean registered = false;

    private boolean wakeTouched = false;
    private boolean callUnlocked = false;
    private boolean inOffhookCall = false;

    // 1-Tap Running Services auto-navigator state
    private boolean findingServices = false;
    private long findStartMs = 0L;
    private int findScrolls = 0;

    private final Runnable wakeLockTask = new Runnable() {
        @Override
        public void run() {
            removeWakeWatcher();
            if (!wakeTouched && isScreenOn() && !isSimCallActive()) {
                lockScreenNow();
            }
        }
    };

    private final Runnable callLockTask = new Runnable() {
        @Override
        public void run() {
            removeCallOverlay();
            if (!callUnlocked && isScreenOn() && isSimCallActive()) {
                lockScreenNow();
            }
        }
    };

    private final Runnable callStartGraceTask = new Runnable() {
        @Override
        public void run() {
            if (!callUnlocked && isScreenOn() && isSimCallActive() && isCallGuardEnabled()) {
                showCallGuard();
            }
        }
    };

    private final Runnable ramTickTask = new Runnable() {
        @Override
        public void run() {
            if (ramOverlay == null || !isRamBoxEnabled() || !isScreenOn()) return;
            updateRamText();
            long delay = Math.max(1, store.ramIntervalSec) * 1000L;
            handler.postDelayed(this, delay);
        }
    };

    private final Runnable findServicesTask = new Runnable() {
        @Override
        public void run() {
            stepFindRunningServices();
        }
    };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            String act = intent.getAction();
            if (Store.ACTION_SYNC.equals(act)) {
                store.load();
                if (!isWakeGuardEnabled()) cancelWakeGuard();
                if (!isCallGuardEnabled()) cancelCallGuard();
                syncRamBox();
            } else if (Store.ACTION_OPEN_SERVICES.equals(act)) {
                openRunningServicesNow();
            } else if (Intent.ACTION_SCREEN_OFF.equals(act)) {
                cancelWakeGuard();
                cancelCallGuard();
                stopFindingServices();
                pauseRamTick();
                wakeTouched = false;
                callUnlocked = false;
            } else if (Intent.ACTION_SCREEN_ON.equals(act)) {
                store.load();
                wakeTouched = false;
                callUnlocked = false;
                if (isSimCallActive()) {
                    cancelWakeGuard();
                    if (isCallGuardEnabled()) {
                        showCallGuard();
                    }
                } else {
                    if (isWakeGuardEnabled()) {
                        startWakeGuard();
                    }
                    syncRamBox();
                }
            } else if (TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(act)) {
                handlePhoneState(intent);
            }
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        store = new Store(this);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        pm = (PowerManager) getSystemService(POWER_SERVICE);
        tm = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
        am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();

        if (!registered) {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED);
            f.addAction(Store.ACTION_SYNC);
            f.addAction(Store.ACTION_OPEN_SERVICES);
            try {
                registerReceiver(receiver, f);
                registered = true;
            } catch (Throwable ignored) {}
        }

        if (isScreenOn()) {
            syncRamBox();
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        int t = event.getEventType();
        if (wakeWatcher != null && !wakeTouched) {
            if (t == AccessibilityEvent.TYPE_VIEW_CLICKED || t == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
                wakeTouched = true;
                cancelWakeGuard();
            }
        }
        if (findingServices && (t == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || t == AccessibilityEvent.TYPE_VIEW_SCROLLED)) {
            handler.removeCallbacks(findServicesTask);
            handler.postDelayed(findServicesTask, 220L);
        }
    }

    @Override
    public void onInterrupt() {}

    @Override
    public boolean onUnbind(Intent intent) {
        cleanupAll();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        cleanupAll();
        super.onDestroy();
    }

    private void cleanupAll() {
        cancelWakeGuard();
        cancelCallGuard();
        removeRamBox();
        stopFindingServices();
        if (registered) {
            try {
                unregisterReceiver(receiver);
            } catch (Throwable ignored) {}
            registered = false;
        }
    }

    private void handlePhoneState(Intent intent) {
        String state = intent.getStringExtra(TelephonyManager.EXTRA_STATE);
        if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state)) {
            boolean wasInCall = inOffhookCall;
            inOffhookCall = true;
            cancelWakeGuard();
            store.load();
            if (!wasInCall && isCallGuardEnabled() && store.callStartGuard && isScreenOn()) {
                handler.removeCallbacks(callStartGraceTask);
                handler.postDelayed(callStartGraceTask, 6000L);
            }
        } else if (TelephonyManager.EXTRA_STATE_IDLE.equals(state)) {
            inOffhookCall = false;
            callUnlocked = false;
            cancelCallGuard();
            if (isScreenOn()) syncRamBox();
        } else if (TelephonyManager.EXTRA_STATE_RINGING.equals(state)) {
            inOffhookCall = false;
            cancelCallGuard();
            cancelWakeGuard();
        }
    }

    private boolean isWakeGuardEnabled() {
        return store != null && store.has(Store.F_WAKE) && store.wakeOn;
    }

    private boolean isCallGuardEnabled() {
        return store != null && store.has(Store.F_CALL) && store.callOn;
    }

    private boolean isRamBoxEnabled() {
        return store != null && store.has(Store.F_RAM) && store.ramOn;
    }

    private boolean isScreenOn() {
        try {
            return pm != null && pm.isInteractive();
        } catch (Throwable ignored) {
            return true;
        }
    }

    private boolean isSimCallActive() {
        if (inOffhookCall) return true;
        try {
            return tm != null && tm.getCallState() == TelephonyManager.CALL_STATE_OFFHOOK;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void lockScreenNow() {
        try {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        } catch (Throwable ignored) {}
    }

    // --- 1. Wake Auto-Off Guard ---
    private void startWakeGuard() {
        cancelWakeGuard();
        if (wm == null) return;

        View v = new View(this);
        v.setBackgroundColor(Color.TRANSPARENT);
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent ev) {
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_OUTSIDE || act == MotionEvent.ACTION_DOWN) {
                    wakeTouched = true;
                    cancelWakeGuard();
                }
                return false;
            }
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            1, 1,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 0;
        lp.y = 0;

        try {
            wm.addView(v, lp);
            wakeWatcher = v;
            handler.postDelayed(wakeLockTask, store.wakeSec * 1000L);
        } catch (Throwable ignored) {
            wakeWatcher = null;
        }
    }

    private void cancelWakeGuard() {
        handler.removeCallbacks(wakeLockTask);
        removeWakeWatcher();
    }

    private void removeWakeWatcher() {
        if (wakeWatcher != null && wm != null) {
            try {
                wm.removeViewImmediate(wakeWatcher);
            } catch (Throwable ignored) {
                try { wm.removeView(wakeWatcher); } catch (Throwable ignored2) {}
            }
        }
        wakeWatcher = null;
    }

    // --- 2. Ear-Proof SIM Call Guard ---
    private void showCallGuard() {
        cancelCallGuard();
        removeRamBox();
        if (wm == null || callUnlocked) return;

        final float d = getResources().getDisplayMetrics().density;
        final int screenW = getResources().getDisplayMetrics().widthPixels;
        final int trackW = Math.round(screenW * 0.76f);
        final int trackH = Math.round(54 * d);
        final int thumbSize = Math.round(46 * d);
        final int pad = Math.round(4 * d);
        final int maxSlide = Math.max(1, trackW - thumbSize - pad * 2);

        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(0xCC000000);
        overlay.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                return true;
            }
        });

        FrameLayout track = new FrameLayout(this);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(0x33FFFFFF);
        trackBg.setCornerRadius(trackH * 0.5f);
        trackBg.setStroke(Math.round(1.5f * d), 0x88FFFFFF);
        track.setBackground(trackBg);

        TextView hint = new TextView(this);
        hint.setText("Slide to Unlock  >");
        hint.setTextColor(0xCCFFFFFF);
        hint.setTextSize(15);
        hint.setGravity(Gravity.CENTER);
        track.addView(hint, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        final View thumb = new View(this);
        GradientDrawable thumbBg = new GradientDrawable();
        thumbBg.setColor(Color.WHITE);
        thumbBg.setCornerRadius(thumbSize * 0.5f);
        thumb.setBackground(thumbBg);

        FrameLayout.LayoutParams thumbLp = new FrameLayout.LayoutParams(thumbSize, thumbSize);
        thumbLp.gravity = Gravity.CENTER_VERTICAL | Gravity.START;
        thumbLp.leftMargin = pad;
        track.addView(thumb, thumbLp);

        track.setOnTouchListener(new View.OnTouchListener() {
            boolean sliding = false;
            float startX = 0f;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getPointerCount() > 1) {
                    sliding = false;
                    thumb.setTranslationX(0f);
                    return true;
                }
                int act = e.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    if (e.getX() <= thumbSize + pad * 4) {
                        sliding = true;
                        startX = e.getRawX();
                    }
                    return true;
                } else if (act == MotionEvent.ACTION_MOVE) {
                    if (sliding) {
                        float dx = e.getRawX() - startX;
                        if (dx < 0) dx = 0;
                        if (dx > maxSlide) dx = maxSlide;
                        thumb.setTranslationX(dx);
                        if (dx >= maxSlide * 0.82f) {
                            sliding = false;
                            callUnlocked = true;
                            cancelCallGuard();
                            syncRamBox();
                        }
                    }
                    return true;
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    sliding = false;
                    thumb.setTranslationX(0f);
                    return true;
                }
                return true;
            }
        });

        FrameLayout.LayoutParams trLp = new FrameLayout.LayoutParams(trackW, trackH);
        trLp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM;
        trLp.bottomMargin = Math.round(110 * d);
        overlay.addView(track, trLp);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;

        try {
            wm.addView(overlay, lp);
            callOverlay = overlay;
            handler.postDelayed(callLockTask, store.callSec * 1000L);
        } catch (Throwable ignored) {
            callOverlay = null;
        }
    }

    private void cancelCallGuard() {
        handler.removeCallbacks(callLockTask);
        handler.removeCallbacks(callStartGraceTask);
        removeCallOverlay();
    }

    private void removeCallOverlay() {
        if (callOverlay != null && wm != null) {
            try {
                wm.removeViewImmediate(callOverlay);
            } catch (Throwable ignored) {
                try { wm.removeView(callOverlay); } catch (Throwable ignored2) {}
            }
        }
        callOverlay = null;
    }

    // --- 3. Floating Live RAM Monitor (100% Real System Data, Zero Guess) ---
    private void syncRamBox() {
        if (!isRamBoxEnabled() || !isScreenOn() || callOverlay != null) {
            removeRamBox();
            return;
        }
        if (ramOverlay == null) {
            createRamBox();
        } else {
            applyRamBoxStyle();
            pauseRamTick();
            handler.post(ramTickTask);
        }
    }

    private void createRamBox() {
        if (wm == null) return;
        final float d = getResources().getDisplayMetrics().density;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int padH = Math.round(8 * d);
        int padV = Math.round(6 * d);
        box.setPadding(padH, padV, padH, padV);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xD8111111);
        bg.setCornerRadius(6 * d);
        bg.setStroke(Math.max(1, Math.round(d)), 0x44FFFFFF);
        box.setBackground(bg);

        ramText = new TextView(this);
        ramText.setTypeface(Typeface.MONOSPACE);
        ramText.setTextColor(Color.WHITE);
        ramText.setLineSpacing(Math.round(2 * d), 1f);
        box.addView(ramText, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ramActionRow = new LinearLayout(this);
        ramActionRow.setOrientation(LinearLayout.HORIZONTAL);
        ramActionRow.setGravity(Gravity.CENTER_VERTICAL);
        ramActionRow.setPadding(0, Math.round(5 * d), 0, 0);

        TextView svcBtn = new TextView(this);
        svcBtn.setText("Services");
        svcBtn.setTextSize(11);
        svcBtn.setTypeface(Typeface.DEFAULT_BOLD);
        svcBtn.setTextColor(0xFF90CAF9);
        svcBtn.setPadding(Math.round(2 * d), Math.round(3 * d), Math.round(10 * d), Math.round(3 * d));
        svcBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openRunningServicesNow();
            }
        });
        ramActionRow.addView(svcBtn, new LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeBtn = new TextView(this);
        closeBtn.setText("×");
        closeBtn.setTextSize(15);
        closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
        closeBtn.setTextColor(0xFFCCCCCC);
        closeBtn.setPadding(Math.round(10 * d), Math.round(1 * d), Math.round(2 * d), Math.round(1 * d));
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                store.ramOn = false;
                store.save();
                removeRamBox();
            }
        });
        ramActionRow.addView(closeBtn);
        box.addView(ramActionRow, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        box.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY;
            int startX, startY;
            boolean dragged;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (ramLp == null || wm == null) return false;
                int act = e.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    startX = ramLp.x;
                    startY = ramLp.y;
                    dragged = false;
                    return true;
                } else if (act == MotionEvent.ACTION_MOVE) {
                    int dx = Math.round(e.getRawX() - downRawX);
                    int dy = Math.round(e.getRawY() - downRawY);
                    if (!dragged && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                        dragged = true;
                    }
                    if (dragged) {
                        int maxX = Math.max(0, getResources().getDisplayMetrics().widthPixels - v.getWidth());
                        int maxY = Math.max(0, getResources().getDisplayMetrics().heightPixels - v.getHeight());
                        ramLp.x = Math.max(0, Math.min(maxX, startX + dx));
                        ramLp.y = Math.max(0, Math.min(maxY, startY + dy));
                        try {
                            wm.updateViewLayout(ramOverlay, ramLp);
                        } catch (Throwable ignored) {}
                    }
                    return true;
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    if (dragged) {
                        store.ramX = ramLp.x;
                        store.ramY = ramLp.y;
                        store.saveSilent();
                    } else if (act == MotionEvent.ACTION_UP) {
                        store.ramCollapsed = !store.ramCollapsed;
                        store.saveSilent();
                        applyRamBoxStyle();
                        updateRamText();
                    }
                    return true;
                }
                return false;
            }
        });

        ramLp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT);
        ramLp.gravity = Gravity.TOP | Gravity.START;
        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        ramLp.x = Math.max(0, Math.min(sw - Math.round(80 * d), store.ramX));
        ramLp.y = Math.max(0, Math.min(sh - Math.round(60 * d), store.ramY));

        try {
            wm.addView(box, ramLp);
            ramOverlay = box;
            applyRamBoxStyle();
            pauseRamTick();
            handler.post(ramTickTask);
        } catch (Throwable ignored) {
            ramOverlay = null;
            ramLp = null;
        }
    }

    private void applyRamBoxStyle() {
        if (ramOverlay == null || ramLp == null || ramText == null || ramActionRow == null) return;
        float d = getResources().getDisplayMetrics().density;
        ramText.setTextSize(store.ramFontSp);

        boolean showBtns = !store.ramCollapsed && ((store.ramLines & Store.RAM_BIT_SERVICES) != 0);
        ramActionRow.setVisibility(showBtns ? View.VISIBLE : View.GONE);

        int targetW = store.ramCollapsed
            ? WindowManager.LayoutParams.WRAP_CONTENT
            : Math.round(store.ramWidthDp * d);
        if (ramLp.width != targetW) {
            ramLp.width = targetW;
            try {
                wm.updateViewLayout(ramOverlay, ramLp);
            } catch (Throwable ignored) {}
        }
    }

    private void pauseRamTick() {
        handler.removeCallbacks(ramTickTask);
    }

    private void removeRamBox() {
        pauseRamTick();
        if (ramOverlay != null && wm != null) {
            try {
                wm.removeViewImmediate(ramOverlay);
            } catch (Throwable ignored) {
                try { wm.removeView(ramOverlay); } catch (Throwable ignored2) {}
            }
        }
        ramOverlay = null;
        ramLp = null;
        ramText = null;
        ramActionRow = null;
    }

    private void updateRamText() {
        if (ramText == null || am == null) return;
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        try {
            am.getMemoryInfo(mi);
        } catch (Throwable ignored) {
            return;
        }

        long totalMb = mi.totalMem / 1048576L;
        long availMb = mi.availMem / 1048576L;
        long usedMb = Math.max(0L, totalMb - availMb);
        long limitMb = mi.threshold / 1048576L;

        ProcMem pmInfo = readProcMemInfo();

        if (store.ramCollapsed) {
            StringBuilder c = new StringBuilder(48);
            c.append("RAM ").append(availMb).append("M free");
            if (pmInfo.swapTotalKb > 0) {
                long zUsed = Math.max(0L, pmInfo.swapTotalKb - pmInfo.swapFreeKb) / 1024L;
                c.append(" | Z ").append(zUsed).append("M");
            }
            if (mi.lowMemory) c.append(" !");
            ramText.setText(c.toString());
            return;
        }

        int mask = store.ramLines;
        StringBuilder sb = new StringBuilder(192);

        if ((mask & Store.RAM_BIT_MAIN) != 0) {
            sb.append("RAM ").append(usedMb).append("/").append(totalMb).append("M")
              .append(" (Av ").append(availMb).append("M)");
        }

        if ((mask & Store.RAM_BIT_ZRAM) != 0 && pmInfo.swapTotalKb > 0) {
            long zTot = pmInfo.swapTotalKb / 1024L;
            long zUsed = Math.max(0L, pmInfo.swapTotalKb - pmInfo.swapFreeKb) / 1024L;
            appendLine(sb, "ZRAM " + zUsed + "/" + zTot + "M");
        }

        if ((mask & Store.RAM_BIT_CACHE) != 0 && (pmInfo.memFreeKb >= 0 || pmInfo.cachedKb >= 0)) {
            StringBuilder line = new StringBuilder(40);
            if (pmInfo.memFreeKb >= 0) {
                line.append("Free ").append(pmInfo.memFreeKb / 1024L).append("M");
            }
            if (pmInfo.cachedKb >= 0) {
                long cacheMb = (pmInfo.cachedKb + Math.max(0L, pmInfo.buffersKb)) / 1024L;
                if (line.length() > 0) line.append(" | ");
                line.append("Cache ").append(cacheMb).append("M");
            }
            appendLine(sb, line.toString());
        }

        if ((mask & Store.RAM_BIT_KERNEL) != 0 && (pmInfo.activeKb >= 0 || pmInfo.slabKb >= 0)) {
            StringBuilder line = new StringBuilder(40);
            if (pmInfo.activeKb >= 0) {
                line.append("Actv ").append(pmInfo.activeKb / 1024L).append("M");
            }
            if (pmInfo.slabKb >= 0) {
                long kernKb = pmInfo.slabKb + Math.max(0L, pmInfo.kStackKb) + Math.max(0L, pmInfo.pageTablesKb);
                if (line.length() > 0) line.append(" | ");
                line.append("Kern ").append(kernKb / 1024L).append("M");
            }
            appendLine(sb, line.toString());
        }

        if ((mask & Store.RAM_BIT_LIMIT) != 0) {
            appendLine(sb, "Kill <" + limitMb + "M" + (mi.lowMemory ? " [LOW]" : " [OK]"));
        }

        if (sb.length() == 0) {
            sb.append("RAM ").append(availMb).append("M free");
        }
        ramText.setText(sb.toString());
    }

    private static void appendLine(StringBuilder sb, String line) {
        if (line == null || line.isEmpty()) return;
        if (sb.length() > 0) sb.append('\n');
        sb.append(line);
    }

    private static ProcMem readProcMemInfo() {
        ProcMem m = new ProcMem();
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/meminfo"), 2048);
            String line;
            while ((line = br.readLine()) != null) {
                int colon = line.indexOf(':');
                if (colon <= 0) continue;
                String key = line.substring(0, colon);
                long val = parseKb(line, colon + 1);
                if (val < 0) continue;
                if ("MemFree".equals(key)) m.memFreeKb = val;
                else if ("Buffers".equals(key)) m.buffersKb = val;
                else if ("Cached".equals(key)) m.cachedKb = val;
                else if ("Active".equals(key)) m.activeKb = val;
                else if ("SwapTotal".equals(key)) m.swapTotalKb = val;
                else if ("SwapFree".equals(key)) m.swapFreeKb = val;
                else if ("Slab".equals(key)) m.slabKb = val;
                else if ("KernelStack".equals(key)) m.kStackKb = val;
                else if ("PageTables".equals(key)) m.pageTablesKb = val;
            }
        } catch (Throwable ignored) {
            // Leave unavailable fields as -1 so no fake data is ever shown
        } finally {
            if (br != null) {
                try { br.close(); } catch (Throwable ignored) {}
            }
        }
        return m;
    }

    private static long parseKb(String line, int start) {
        int len = line.length();
        int i = start;
        while (i < len && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) i++;
        if (i >= len || line.charAt(i) < '0' || line.charAt(i) > '9') return -1L;
        long v = 0L;
        while (i < len) {
            char c = line.charAt(i);
            if (c < '0' || c > '9') break;
            v = v * 10L + (c - '0');
            i++;
        }
        return v;
    }

    // --- 4. 1-Tap Running Services Auto-Opener (MIUI 12 Developer Options) ---
    private void openRunningServicesNow() {
        stopFindingServices();
        try {
            Intent dev = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            dev.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(dev);
        } catch (Throwable ignored) {
            return;
        }
        findingServices = true;
        findStartMs = SystemClock.uptimeMillis();
        findScrolls = 0;
        handler.postDelayed(findServicesTask, 450L);
    }

    private void stopFindingServices() {
        findingServices = false;
        handler.removeCallbacks(findServicesTask);
    }

    private void stepFindRunningServices() {
        if (!findingServices) return;
        long elapsed = SystemClock.uptimeMillis() - findStartMs;
        if (elapsed > 7000L || findScrolls > 10) {
            stopFindingServices();
            return;
        }

        AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
            if (root == null) {
                handler.postDelayed(findServicesTask, 300L);
                return;
            }

            CharSequence pkg = root.getPackageName();
            if (pkg == null || !"com.android.settings".equals(pkg.toString())) {
                if (elapsed > 2200L) {
                    stopFindingServices();
                } else {
                    handler.postDelayed(findServicesTask, 300L);
                }
                return;
            }

            // Already inside Running Services screen?
            if (containsText(root, "cached processes") || containsText(root, "show running processes")) {
                stopFindingServices();
                return;
            }

            // Try to find and click "Running services"
            if (clickRunningServicesRow(root)) {
                stopFindingServices();
                return;
            }

            // Otherwise scroll down Developer Options list and retry
            if (scrollFirstScrollable(root)) {
                findScrolls++;
                handler.postDelayed(findServicesTask, 380L);
            } else {
                handler.postDelayed(findServicesTask, 350L);
            }
        } catch (Throwable ignored) {
            stopFindingServices();
        } finally {
            if (root != null) {
                try { root.recycle(); } catch (Throwable ignored) {}
            }
        }
    }

    private static boolean containsText(AccessibilityNodeInfo node, String needleLower) {
        if (node == null) return false;
        CharSequence t = node.getText();
        if (t != null && t.toString().toLowerCase(Locale.ROOT).contains(needleLower)) return true;
        CharSequence d = node.getContentDescription();
        if (d != null && d.toString().toLowerCase(Locale.ROOT).contains(needleLower)) return true;

        int n = node.getChildCount();
        for (int i = 0; i < n; i++) {
            AccessibilityNodeInfo ch = node.getChild(i);
            if (ch == null) continue;
            try {
                if (containsText(ch, needleLower)) return true;
            } finally {
                try { ch.recycle(); } catch (Throwable ignored) {}
            }
        }
        return false;
    }

    private static boolean clickRunningServicesRow(AccessibilityNodeInfo node) {
        if (node == null) return false;
        CharSequence t = node.getText();
        if (t != null) {
            String low = t.toString().trim().toLowerCase(Locale.ROOT);
            if ("running services".equals(low) || low.contains("running service") || low.contains("चल रही सेवा")) {
                if (clickNodeOrParent(node)) return true;
            }
        }
        int n = node.getChildCount();
        for (int i = 0; i < n; i++) {
            AccessibilityNodeInfo ch = node.getChild(i);
            if (ch == null) continue;
            try {
                if (clickRunningServicesRow(ch)) return true;
            } finally {
                try { ch.recycle(); } catch (Throwable ignored) {}
            }
        }
        return false;
    }

    private static boolean clickNodeOrParent(AccessibilityNodeInfo start) {
        if (start.isClickable()) {
            return start.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        AccessibilityNodeInfo cur = start.getParent();
        int depth = 0;
        while (cur != null && depth < 5) {
            boolean ok = false;
            if (cur.isClickable()) {
                ok = cur.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                try { cur.recycle(); } catch (Throwable ignored) {}
                return ok;
            }
            AccessibilityNodeInfo next = cur.getParent();
            try { cur.recycle(); } catch (Throwable ignored) {}
            cur = next;
            depth++;
        }
        if (cur != null) {
            try { cur.recycle(); } catch (Throwable ignored) {}
        }
        return false;
    }

    private static boolean scrollFirstScrollable(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (node.isScrollable()) {
            return node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        }
        int n = node.getChildCount();
        for (int i = 0; i < n; i++) {
            AccessibilityNodeInfo ch = node.getChild(i);
            if (ch == null) continue;
            try {
                if (scrollFirstScrollable(ch)) return true;
            } finally {
                try { ch.recycle(); } catch (Throwable ignored) {}
            }
        }
        return false;
    }

    private static final class ProcMem {
        long memFreeKb = -1L;
        long buffersKb = -1L;
        long cachedKb = -1L;
        long activeKb = -1L;
        long swapTotalKb = -1L;
        long swapFreeKb = -1L;
        long slabKb = -1L;
        long kStackKb = -1L;
        long pageTablesKb = -1L;
    }
}
