package m.l;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Environment;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Store {
    public static final String ACTION_SYNC = "m.l.SYNC";
    public static final String ACTION_OPEN_SERVICES = "m.l.OPEN_SERVICES";
    private static final String PREFS = "minlauncher_cfg";

    public static final String F_APPS = "f_apps";
    public static final String F_RENAME = "f_rename";
    public static final String F_LOGO = "f_logo";
    public static final String F_SCROLL = "f_scroll";
    public static final String F_MINUS = "f_minus";
    public static final String F_INFO = "f_info";
    public static final String F_UNINST = "f_uninst";
    public static final String F_STYLE = "f_style";
    public static final String F_LOCK = "f_lock";
    public static final String F_WAKE = "f_wake";
    public static final String F_CALL = "f_call";
    public static final String F_RAM = "f_ram";
    public static final String F_BACKUP = "f_backup";

    public static final int RAM_BIT_MAIN = 1;
    public static final int RAM_BIT_ZRAM = 2;
    public static final int RAM_BIT_CACHE = 4;
    public static final int RAM_BIT_KERNEL = 8;
    public static final int RAM_BIT_LIMIT = 16;
    public static final int RAM_BIT_SERVICES = 32;

    public static final String[] ALL_FEATURES = {
        F_APPS, F_RENAME, F_LOGO, F_SCROLL,
        F_MINUS, F_INFO, F_UNINST,
        F_STYLE, F_LOCK, F_WAKE, F_CALL, F_RAM, F_BACKUP
    };

    public static String featureTitle(String f) {
        if (F_APPS.equals(f)) return "Add Apps";
        if (F_RENAME.equals(f)) return "Rename Apps";
        if (F_LOGO.equals(f)) return "App Logos";
        if (F_SCROLL.equals(f)) return "Side-Scroll Name";
        if (F_MINUS.equals(f)) return "Remove Button (-)";
        if (F_INFO.equals(f)) return "App Info (3 Dots)";
        if (F_UNINST.equals(f)) return "Uninstall Button (Bin)";
        if (F_STYLE.equals(f)) return "Font, Gap & Align";
        if (F_LOCK.equals(f)) return "Layout Lock";
        if (F_WAKE.equals(f)) return "Wake Auto-Off Guard";
        if (F_CALL.equals(f)) return "SIM Call Guard (5s)";
        if (F_RAM.equals(f)) return "Live RAM Monitor";
        if (F_BACKUP.equals(f)) return "Auto-Backup Folder";
        return f;
    }

    private final Context ctx;
    private final SharedPreferences sp;

    public final Set<String> features = new HashSet<>();
    public final List<String> homeApps = new ArrayList<>();
    public final Map<String, String> renames = new HashMap<>();
    public final Set<String> logoApps = new HashSet<>();
    public final Set<String> scrollApps = new HashSet<>();
    public final Set<String> minusApps = new HashSet<>();
    public final Set<String> infoApps = new HashSet<>();
    public final Set<String> uninstApps = new HashSet<>();

    public int fontSizeSp = 18;
    public int gapDp = 10;
    public int align = 0; // 0=Left, 1=Center, 2=Right
    public boolean layoutLocked = false;

    public boolean wakeOn = false;
    public int wakeSec = 7;
    public boolean callOn = false;
    public int callSec = 5;
    public boolean callStartGuard = true;

    public boolean ramOn = false;
    public int ramLines = 63;
    public int ramFontSp = 11;
    public int ramWidthDp = 195;
    public int ramIntervalSec = 2;
    public int ramX = 16;
    public int ramY = 120;
    public boolean ramCollapsed = false;

    public Store(Context c) {
        this.ctx = c.getApplicationContext();
        this.sp = this.ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        load();
    }

    public boolean has(String feature) {
        return features.contains(feature);
    }

    public boolean isLocalEmpty() {
        return sp.getAll().isEmpty();
    }

    public boolean hasStoragePermission() {
        return ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            && ctx.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    public File getBackupFile() {
        File docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
        File dir = new File(docs, "MinLauncher");
        return new File(dir, "config.txt");
    }

    public boolean backupFileExists() {
        if (!hasStoragePermission()) return false;
        try {
            File f = getBackupFile();
            return f.exists() && f.length() > 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public void load() {
        features.clear();
        homeApps.clear();
        renames.clear();
        logoApps.clear();
        scrollApps.clear();
        minusApps.clear();
        infoApps.clear();
        uninstApps.clear();

        if (isLocalEmpty() && backupFileExists()) {
            if (restoreFromExternal()) {
                writePrefsOnly();
                notifyGuard();
                return;
            }
        }

        decodeSet(sp.getString("features", ""), features);
        decodeList(sp.getString("homeApps", ""), homeApps);
        decodeMap(sp.getString("renames", ""), renames);
        decodeSet(sp.getString("logoApps", ""), logoApps);
        decodeSet(sp.getString("scrollApps", ""), scrollApps);
        decodeSet(sp.getString("minusApps", ""), minusApps);
        decodeSet(sp.getString("infoApps", ""), infoApps);
        decodeSet(sp.getString("uninstApps", ""), uninstApps);

        fontSizeSp = clamp(sp.getInt("fontSizeSp", 18), 12, 24);
        gapDp = clamp(sp.getInt("gapDp", 10), 2, 28);
        align = clamp(sp.getInt("align", 0), 0, 2);
        layoutLocked = sp.getBoolean("layoutLocked", false);

        wakeOn = sp.getBoolean("wakeOn", false);
        wakeSec = clamp(sp.getInt("wakeSec", 7), 3, 20);
        callOn = sp.getBoolean("callOn", false);
        callSec = clamp(sp.getInt("callSec", 5), 3, 12);
        callStartGuard = sp.getBoolean("callStartGuard", true);

        ramOn = sp.getBoolean("ramOn", false);
        ramLines = clamp(sp.getInt("ramLines", 63), 1, 63);
        ramFontSp = clamp(sp.getInt("ramFontSp", 11), 9, 16);
        ramWidthDp = clamp(sp.getInt("ramWidthDp", 195), 130, 280);
        ramIntervalSec = clamp(sp.getInt("ramIntervalSec", 2), 1, 5);
        ramX = sp.getInt("ramX", 16);
        ramY = sp.getInt("ramY", 120);
        ramCollapsed = sp.getBoolean("ramCollapsed", false);
    }

    public void save() {
        writePrefsOnly();
        saveToExternalIfAllowed();
        notifyGuard();
    }

    public void saveSilent() {
        writePrefsOnly();
        saveToExternalIfAllowed();
    }

    public boolean restoreFromExternalIfExists() {
        if (!backupFileExists()) return false;
        boolean ok = restoreFromExternal();
        if (ok) {
            writePrefsOnly();
            notifyGuard();
        }
        return ok;
    }

    public void removeHomeApp(String key) {
        homeApps.remove(key);
        renames.remove(key);
        logoApps.remove(key);
        scrollApps.remove(key);
        minusApps.remove(key);
        infoApps.remove(key);
        uninstApps.remove(key);
    }

    public Set<String> setForFeature(String f) {
        if (F_LOGO.equals(f)) return logoApps;
        if (F_SCROLL.equals(f)) return scrollApps;
        if (F_MINUS.equals(f)) return minusApps;
        if (F_INFO.equals(f)) return infoApps;
        if (F_UNINST.equals(f)) return uninstApps;
        return null;
    }

    public static String pkgOf(String key) {
        int i = key.indexOf('/');
        return i >= 0 ? key.substring(0, i) : key;
    }

    public static String clsOf(String key) {
        int i = key.indexOf('/');
        return (i >= 0 && i + 1 < key.length()) ? key.substring(i + 1) : "";
    }

    private void writePrefsOnly() {
        sp.edit()
            .putString("features", encodeSet(features))
            .putString("homeApps", encodeList(homeApps))
            .putString("renames", encodeMap(renames))
            .putString("logoApps", encodeSet(logoApps))
            .putString("scrollApps", encodeSet(scrollApps))
            .putString("minusApps", encodeSet(minusApps))
            .putString("infoApps", encodeSet(infoApps))
            .putString("uninstApps", encodeSet(uninstApps))
            .putInt("fontSizeSp", fontSizeSp)
            .putInt("gapDp", gapDp)
            .putInt("align", align)
            .putBoolean("layoutLocked", layoutLocked)
            .putBoolean("wakeOn", wakeOn)
            .putInt("wakeSec", wakeSec)
            .putBoolean("callOn", callOn)
            .putInt("callSec", callSec)
            .putBoolean("callStartGuard", callStartGuard)
            .putBoolean("ramOn", ramOn)
            .putInt("ramLines", ramLines)
            .putInt("ramFontSp", ramFontSp)
            .putInt("ramWidthDp", ramWidthDp)
            .putInt("ramIntervalSec", ramIntervalSec)
            .putInt("ramX", ramX)
            .putInt("ramY", ramY)
            .putBoolean("ramCollapsed", ramCollapsed)
            .apply();
    }

    public boolean saveToExternalIfAllowed() {
        if (!hasStoragePermission()) return false;
        File f = getBackupFile();
        OutputStreamWriter w = null;
        try {
            File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            w = new OutputStreamWriter(new FileOutputStream(f, false), StandardCharsets.UTF_8);
            w.write("features=" + encodeSet(features) + "\n");
            w.write("homeApps=" + encodeList(homeApps) + "\n");
            w.write("renames=" + encodeMap(renames) + "\n");
            w.write("logoApps=" + encodeSet(logoApps) + "\n");
            w.write("scrollApps=" + encodeSet(scrollApps) + "\n");
            w.write("minusApps=" + encodeSet(minusApps) + "\n");
            w.write("infoApps=" + encodeSet(infoApps) + "\n");
            w.write("uninstApps=" + encodeSet(uninstApps) + "\n");
            w.write("fontSizeSp=" + fontSizeSp + "\n");
            w.write("gapDp=" + gapDp + "\n");
            w.write("align=" + align + "\n");
            w.write("layoutLocked=" + (layoutLocked ? "1" : "0") + "\n");
            w.write("wakeOn=" + (wakeOn ? "1" : "0") + "\n");
            w.write("wakeSec=" + wakeSec + "\n");
            w.write("callOn=" + (callOn ? "1" : "0") + "\n");
            w.write("callSec=" + callSec + "\n");
            w.write("callStartGuard=" + (callStartGuard ? "1" : "0") + "\n");
            w.write("ramOn=" + (ramOn ? "1" : "0") + "\n");
            w.write("ramLines=" + ramLines + "\n");
            w.write("ramFontSp=" + ramFontSp + "\n");
            w.write("ramWidthDp=" + ramWidthDp + "\n");
            w.write("ramIntervalSec=" + ramIntervalSec + "\n");
            w.write("ramX=" + ramX + "\n");
            w.write("ramY=" + ramY + "\n");
            w.write("ramCollapsed=" + (ramCollapsed ? "1" : "0") + "\n");
            w.flush();
            return true;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (w != null) {
                try { w.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private boolean restoreFromExternal() {
        File f = getBackupFile();
        BufferedReader br = null;
        try {
            br = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8));
            Map<String, String> kv = new HashMap<>();
            String line;
            while ((line = br.readLine()) != null) {
                int eq = line.indexOf('=');
                if (eq > 0) {
                    kv.put(line.substring(0, eq), line.substring(eq + 1));
                }
            }
            if (kv.isEmpty()) return false;

            features.clear();
            homeApps.clear();
            renames.clear();
            logoApps.clear();
            scrollApps.clear();
            minusApps.clear();
            infoApps.clear();
            uninstApps.clear();

            decodeSet(kv.get("features"), features);
            decodeList(kv.get("homeApps"), homeApps);
            decodeMap(kv.get("renames"), renames);
            decodeSet(kv.get("logoApps"), logoApps);
            decodeSet(kv.get("scrollApps"), scrollApps);
            decodeSet(kv.get("minusApps"), minusApps);
            decodeSet(kv.get("infoApps"), infoApps);
            decodeSet(kv.get("uninstApps"), uninstApps);

            fontSizeSp = clamp(parseInt(kv.get("fontSizeSp"), 18), 12, 24);
            gapDp = clamp(parseInt(kv.get("gapDp"), 10), 2, 28);
            align = clamp(parseInt(kv.get("align"), 0), 0, 2);
            layoutLocked = "1".equals(kv.get("layoutLocked"));

            wakeOn = "1".equals(kv.get("wakeOn"));
            wakeSec = clamp(parseInt(kv.get("wakeSec"), 7), 3, 20);
            callOn = "1".equals(kv.get("callOn"));
            callSec = clamp(parseInt(kv.get("callSec"), 5), 3, 12);
            callStartGuard = !"0".equals(kv.get("callStartGuard"));

            ramOn = "1".equals(kv.get("ramOn"));
            ramLines = clamp(parseInt(kv.get("ramLines"), 63), 1, 63);
            ramFontSp = clamp(parseInt(kv.get("ramFontSp"), 11), 9, 16);
            ramWidthDp = clamp(parseInt(kv.get("ramWidthDp"), 195), 130, 280);
            ramIntervalSec = clamp(parseInt(kv.get("ramIntervalSec"), 2), 1, 5);
            ramX = parseInt(kv.get("ramX"), 16);
            ramY = parseInt(kv.get("ramY"), 120);
            ramCollapsed = "1".equals(kv.get("ramCollapsed"));
            return true;
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (br != null) {
                try { br.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private void notifyGuard() {
        try {
            Intent i = new Intent(ACTION_SYNC);
            i.setPackage(ctx.getPackageName());
            ctx.sendBroadcast(i);
        } catch (Throwable ignored) {}
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static int parseInt(String s, int def) {
        if (s == null) return def;
        try { return Integer.parseInt(s.trim()); } catch (Throwable e) { return def; }
    }

    private static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') sb.append("\\\\");
            else if (c == '|') sb.append("\\p");
            else if (c == '=') sb.append("\\e");
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else sb.append(c);
        }
        return sb.toString();
    }

    private static String unesc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'p') sb.append('|');
                else if (n == 'e') sb.append('=');
                else if (n == 'n') sb.append('\n');
                else if (n == 'r') sb.append('\r');
                else sb.append(n);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String encodeList(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append('|');
            sb.append(esc(list.get(i)));
        }
        return sb.toString();
    }

    private static String encodeSet(Set<String> set) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (String s : set) {
            if (!first) sb.append('|');
            first = false;
            sb.append(esc(s));
        }
        return sb.toString();
    }

    private static String encodeMap(Map<String, String> map) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (!first) sb.append('|');
            first = false;
            sb.append(esc(e.getKey())).append('=').append(esc(e.getValue()));
        }
        return sb.toString();
    }

    private static void decodeList(String raw, List<String> out) {
        if (raw == null || raw.isEmpty()) return;
        String[] parts = raw.split("\\|");
        for (String p : parts) {
            String u = unesc(p);
            if (!u.isEmpty() && !out.contains(u)) out.add(u);
        }
    }

    private static void decodeSet(String raw, Set<String> out) {
        if (raw == null || raw.isEmpty()) return;
        String[] parts = raw.split("\\|");
        for (String p : parts) {
            String u = unesc(p);
            if (!u.isEmpty()) out.add(u);
        }
    }

    private static void decodeMap(String raw, Map<String, String> out) {
        if (raw == null || raw.isEmpty()) return;
        String[] parts = raw.split("\\|");
        for (String p : parts) {
            int eq = p.indexOf('=');
            if (eq > 0) {
                String k = unesc(p.substring(0, eq));
                String v = unesc(p.substring(eq + 1));
                if (!k.isEmpty() && !v.isEmpty()) out.put(k, v);
            }
        }
    }
}
