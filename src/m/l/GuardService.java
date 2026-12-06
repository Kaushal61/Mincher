package m.l;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.TextView;

public class GuardService extends AccessibilityService {

    private Store store;
    private WindowManager wm;
    private PowerManager pm;
    private TelephonyManager tm;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private View wakeWatcher = null;
    private View callOverlay = null;
    private boolean registered = false;

    private boolean wakeTouched = false;
    private boolean callUnlocked = false;
    private boolean inOffhookCall = false;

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

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            String act = intent.getAction();
            if (Store.ACTION_SYNC.equals(act)) {
                store.load();
                if (!isWakeGuardEnabled()) cancelWakeGuard();
                if (!isCallGuardEnabled()) cancelCallGuard();
            } else if (Intent.ACTION_SCREEN_OFF.equals(act)) {
                cancelWakeGuard();
                cancelCallGuard();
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
                } else if (isWakeGuardEnabled()) {
                    startWakeGuard();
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

        if (!registered) {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED);
            f.addAction(Store.ACTION_SYNC);
            try {
                registerReceiver(receiver, f);
                registered = true;
            } catch (Throwable ignored) {}
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (wakeWatcher != null && !wakeTouched && event != null) {
            int t = event.getEventType();
            if (t == AccessibilityEvent.TYPE_VIEW_CLICKED || t == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
                wakeTouched = true;
                cancelWakeGuard();
            }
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
                // 6-second grace period so user can tap Speakerphone first
                handler.removeCallbacks(callStartGraceTask);
                handler.postDelayed(callStartGraceTask, 6000L);
            }
        } else if (TelephonyManager.EXTRA_STATE_IDLE.equals(state)) {
            inOffhookCall = false;
            callUnlocked = false;
            cancelCallGuard();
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

    // --- 1. Wake Auto-Off Guard (1x1 transparent outside-touch detector) ---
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

    // --- 2. Ear-Proof SIM Call Guard (Full-screen touch blocker + Slide-to-Unlock) ---
    private void showCallGuard() {
        cancelCallGuard();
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
        // Consume all accidental ear/cheek touches without stopping the timer
        overlay.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                return true;
            }
        });

        // Deliberate Slide-to-Unlock bar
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
                // Multi-touch (ear + cheek) immediately cancels slide
                if (e.getPointerCount() > 1) {
                    sliding = false;
                    thumb.setTranslationX(0f);
                    return true;
                }
                int act = e.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    // Must start specifically on the left thumb zone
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
}
