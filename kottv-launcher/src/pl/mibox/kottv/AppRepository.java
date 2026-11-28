package pl.mibox.kottv;

import android.app.ActivityManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.Log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class AppRepository {
    private static final String TAG = "KotTV_Apps";
    private static final String PREFS = "kottv_apps_prefs";
    private static final String KEY_ORDER = "pinned_order_v2";
    private static final String KEY_HIDDEN = "hidden_pkgs_v1";
    private static final String KEY_LAST_CLEAN_TS = "last_clean_ts";
    private static final String KEY_LAST_WATCHED_LIST = "last_watched_list";

    public static final String[] DEFAULT_PINNED_ORDER = new String[]{
            "ar.tvplayer.tv",                     // TiviMate
            "com.google.android.youtube.tv",      // YouTube
            "com.netflix.ninja",                  // Netflix
            "com.wbd.stream",                     // HBO Max
            "com.canal.android.canal",            // Canal+
            "com.disney.disneyplus",              // Disney+
            "com.amazon.amazonvideo.livingroom",  // Prime Video
            "pl.tvn.player.tv",                   // Player
            "com.tvp.vodtv.tv",                   // TVP VOD
            "com.google.android.youtube.tvmusic", // YT Music
            "com.android.vending"                 // Sklep Google Play
    };

    private static final Set<String> ESSENTIAL_SYSTEM_PKGS = new HashSet<>(Arrays.asList(
            "android",
            "pl.mibox.kottv",
            "com.android.systemui",
            "com.android.bluetooth",
            "com.mi.bluetooth",
            "com.google.android.tv.remote.service",
            "com.google.android.inputmethod.latin",
            "com.google.android.gms",
            "com.google.android.gsf",
            "com.google.android.apps.mediashell",
            "com.droidlogic",
            "com.dolby.android.audio.service",
            "com.android.networkstack",
            "com.android.networkstack.process",
            "com.android.providers.settings",
            "com.android.providers.tv",
            "com.android.providers.media.module"
    ));

    public static class AppItem {
        public final String packageName;
        public final String label;
        public final Drawable banner;
        public final Drawable icon;
        public final boolean isSystem;
        public boolean isHidden;
        public long lastTimeUsed;

        public AppItem(String packageName, String label, Drawable banner, Drawable icon, boolean isSystem) {
            this.packageName = packageName;
            this.label = label;
            this.banner = banner;
            this.icon = icon;
            this.isSystem = isSystem;
        }
    }

    public static class ContinueWatchingItem {
        public final String packageName;
        public final String appLabel;
        public final String title;
        public final String subtitle;
        public final Drawable bannerOrIcon;
        public final Intent customIntent;
        public final long timestamp;

        public ContinueWatchingItem(String packageName, String appLabel, String title, String subtitle,
                                    Drawable bannerOrIcon, Intent customIntent, long timestamp) {
            this.packageName = packageName;
            this.appLabel = appLabel;
            this.title = title;
            this.subtitle = subtitle;
            this.bannerOrIcon = bannerOrIcon;
            this.customIntent = customIntent;
            this.timestamp = timestamp;
        }
    }

    public static class CleanResult {
        public final int closedAppsCount;
        public final long freedMb;
        public final long freeRamMb;

        public CleanResult(int closedAppsCount, long freedMb, long freeRamMb) {
            this.closedAppsCount = closedAppsCount;
            this.freedMb = Math.max(0, freedMb);
            this.freeRamMb = freeRamMb;
        }
    }

    private static final Set<String> IGNORED_BLOAT_PKGS = new HashSet<>(Arrays.asList(
            "com.google.android.apps.tv.launcherx",
            "com.android.tv.settings",
            "com.mitv.tvhome.atv",
            "com.mitv.tvhome.michannel",
            "com.mitv.tvhome.mitvplus",
            "com.mitv.tvhome.oemtab",
            "com.mitv.gallery",
            "com.mitv.videoplayer",
            "com.xiaomi.mitv.smartshare",
            "com.xiaomi.mitv.mediaexplorer",
            "com.xiaomi.mimusic2",
            "com.xiaomi.tvqs.overseas.y24",
            "com.xiaomi.android.tvsetup.partnercustomizer",
            "com.google.android.tungsten.setupwraith",
            "com.google.android.katniss",
            "com.google.android.apps.tv.dreamx",
            "com.google.android.play.games"
    ));

    public static Map<String, AppItem> getAllLaunchableApps(Context context) {
        PackageManager pm = context.getPackageManager();
        Map<String, AppItem> map = new LinkedHashMap<>();

        Intent leanbackIntent = new Intent(Intent.ACTION_MAIN);
        leanbackIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        List<ResolveInfo> leanbackList = pm.queryIntentActivities(leanbackIntent, 0);

        Intent normalIntent = new Intent(Intent.ACTION_MAIN);
        normalIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> normalList = pm.queryIntentActivities(normalIntent, 0);

        List<ResolveInfo> combined = new ArrayList<>();
        if (leanbackList != null) combined.addAll(leanbackList);
        if (normalList != null) combined.addAll(normalList);

        for (ResolveInfo ri : combined) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg == null || pkg.equals(context.getPackageName())) continue;
            if (IGNORED_BLOAT_PKGS.contains(pkg)) continue;
            if (pkg.startsWith("com.mitv.") || pkg.startsWith("com.xiaomi.") || pkg.startsWith("com.miui.")) continue;
            if (map.containsKey(pkg)) continue;

            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                String label = pm.getApplicationLabel(ai).toString();
                if ("ar.tvplayer.tv".equals(pkg)) label = "TiviMate IPTV";
                else if ("com.wbd.stream".equals(pkg)) label = "HBO Max";
                else if ("com.canal.android.canal".equals(pkg)) label = "CANAL+";
                else if ("com.tvp.vodtv.tv".equals(pkg)) label = "TVP VOD";
                else if ("pl.tvn.player.tv".equals(pkg)) label = "Player";
                else if ("com.amazon.amazonvideo.livingroom".equals(pkg)) label = "Prime Video";
                else if ("com.google.android.youtube.tvmusic".equals(pkg)) label = "YT Music";
                else if ("com.android.vending".equals(pkg)) label = "Sklep Play";

                Drawable banner = null;
                try {
                    banner = ri.activityInfo.loadBanner(pm);
                    if (banner == null) banner = pm.getApplicationBanner(ai);
                } catch (Throwable ignored) {}

                Drawable icon = null;
                try {
                    icon = ri.activityInfo.loadIcon(pm);
                    if (icon == null) icon = pm.getApplicationIcon(ai);
                } catch (Throwable ignored) {}

                boolean isSys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                        && (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0;
                map.put(pkg, new AppItem(pkg, label, banner, icon, isSys));
            } catch (Throwable ignored) {}
        }
        return map;
    }

    public static List<String> getSavedOrder(Context context) {
        SharedPreferences prefs = getSafePrefs(context);
        String raw = prefs.getString(KEY_ORDER, null);
        List<String> order = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) {
            order.addAll(Arrays.asList(DEFAULT_PINNED_ORDER));
            saveOrder(context, order);
        } else {
            for (String p : raw.split(",")) {
                String trimmed = p.trim();
                if (!trimmed.isEmpty() && !order.contains(trimmed)) {
                    order.add(trimmed);
                }
            }
        }
        return order;
    }

    private static SharedPreferences getSafePrefs(Context context) {
        if (android.os.Build.VERSION.SDK_INT >= 24) {
            Context dp = context.createDeviceProtectedStorageContext();
            if (dp != null) return dp.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void saveOrder(Context context, List<String> order) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(order.get(i));
        }
        getSafePrefs(context)
                .edit().putString(KEY_ORDER, sb.toString()).apply();
    }

    public static Set<String> getHiddenPackages(Context context) {
        SharedPreferences prefs = getSafePrefs(context);
        Set<String> set = prefs.getStringSet(KEY_HIDDEN, null);
        return set == null ? new HashSet<String>() : new HashSet<>(set);
    }

    public static void setPackageHidden(Context context, String pkg, boolean hidden) {
        Set<String> set = getHiddenPackages(context);
        if (hidden) set.add(pkg);
        else set.remove(pkg);
        getSafePrefs(context)
                .edit().putStringSet(KEY_HIDDEN, set).apply();
    }

    public static List<AppItem> getHomeApps(Context context) {
        Map<String, AppItem> all = getAllLaunchableApps(context);
        List<String> order = getSavedOrder(context);
        Set<String> hidden = getHiddenPackages(context);

        boolean orderModified = false;
        for (String pkg : all.keySet()) {
            if (!order.contains(pkg)) {
                order.add(pkg);
                orderModified = true;
            }
        }
        if (orderModified) {
            saveOrder(context, order);
        }

        List<AppItem> result = new ArrayList<>();
        for (String pkg : order) {
            AppItem item = all.get(pkg);
            if (item != null && !hidden.contains(pkg)) {
                item.isHidden = false;
                result.add(item);
            }
        }
        return result;
    }

    public static List<AppItem> getAllAppsForEditor(Context context) {
        Map<String, AppItem> all = getAllLaunchableApps(context);
        List<String> order = getSavedOrder(context);
        Set<String> hidden = getHiddenPackages(context);

        List<AppItem> result = new ArrayList<>();
        for (String pkg : order) {
            AppItem item = all.get(pkg);
            if (item != null) {
                item.isHidden = hidden.contains(pkg);
                result.add(item);
            }
        }
        for (Map.Entry<String, AppItem> entry : all.entrySet()) {
            if (!order.contains(entry.getKey())) {
                AppItem item = entry.getValue();
                item.isHidden = hidden.contains(entry.getKey());
                result.add(item);
            }
        }
        return result;
    }

    public static void moveAppInOrder(Context context, String pkg, int delta) {
        List<AppItem> visible = getHomeApps(context);
        int idx = -1;
        for (int i = 0; i < visible.size(); i++) {
            if (visible.get(i).packageName.equals(pkg)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return;
        int targetIdx = idx + delta;
        if (targetIdx < 0 || targetIdx >= visible.size()) return;

        String otherPkg = visible.get(targetIdx).packageName;
        List<String> fullOrder = getSavedOrder(context);
        int fullA = fullOrder.indexOf(pkg);
        int fullB = fullOrder.indexOf(otherPkg);
        if (fullA >= 0 && fullB >= 0) {
            Collections.swap(fullOrder, fullA, fullB);
            saveOrder(context, fullOrder);
        }
    }

    public static void recordAppLaunched(Context context, String pkg) {
        if (pkg == null || pkg.equals(context.getPackageName()) || pkg.equals("com.android.tv.settings")) return;
        SharedPreferences prefs = getSafePrefs(context);
        String raw = prefs.getString(KEY_LAST_WATCHED_LIST, "");
        List<String> entries = new ArrayList<>();
        long now = System.currentTimeMillis();
        entries.add(pkg + ":" + now);

        if (!raw.isEmpty()) {
            for (String item : raw.split(",")) {
                String[] parts = item.split(":");
                if (parts.length == 2 && !parts[0].equals(pkg)) {
                    entries.add(item);
                    if (entries.size() >= 6) break;
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(entries.get(i));
        }
        prefs.edit().putString(KEY_LAST_WATCHED_LIST, sb.toString()).apply();
    }

    public static boolean launchApp(Context context, String pkg) {
        try {
            PackageManager pm = context.getPackageManager();
            Intent intent = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (intent == null) {
                intent = pm.getLaunchIntentForPackage(pkg);
            }
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                recordAppLaunched(context, pkg);
                context.startActivity(intent);
                return true;
            }
        } catch (Throwable t) {
            Log.e(TAG, "launchApp error for " + pkg, t);
        }
        return false;
    }

    public static List<ContinueWatchingItem> getContinueWatchingItems(Context context) {
        Map<String, AppItem> allApps = getAllLaunchableApps(context);
        List<ContinueWatchingItem> results = new ArrayList<>();
        Set<String> seenPackages = new HashSet<>();

        // 1. Check Android TV WatchNextPrograms ContentProvider first
        Cursor cursor = null;
        try {
            Uri uri = Uri.parse("content://android.media.tv/watch_next_program");
            String[] proj = new String[]{"package_name", "title", "short_description", "intent_uri", "last_engagement_time_utc_millis"};
            cursor = context.getContentResolver().query(uri, proj, null, null, "last_engagement_time_utc_millis DESC");
            if (cursor != null) {
                while (cursor.moveToNext() && results.size() < 3) {
                    String pkg = cursor.getString(0);
                    String title = cursor.getString(1);
                    String desc = cursor.getString(2);
                    String intentUri = cursor.getString(3);
                    long ts = cursor.getLong(4);
                    AppItem app = allApps.get(pkg);
                    if (app != null && title != null && !title.isEmpty()) {
                        Intent custom = null;
                        if (intentUri != null && !intentUri.isEmpty()) {
                            try {
                                custom = Intent.parseUri(intentUri, Intent.URI_INTENT_SCHEME);
                                custom.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            } catch (Throwable ignored) {}
                        }
                        results.add(new ContinueWatchingItem(
                                pkg,
                                app.label,
                                title,
                                (desc != null && !desc.isEmpty()) ? desc : ("Wznów w " + app.label),
                                app.banner != null ? app.banner : app.icon,
                                custom,
                                ts > 0 ? ts : System.currentTimeMillis()
                        ));
                        seenPackages.add(pkg);
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) try { cursor.close(); } catch (Throwable ignored) {}
        }

        // 2. Combine with recorded launches & UsageStatsManager recent VOD apps
        Map<String, Long> usageTimes = getRecentUsageMap(context, 48 * 3600 * 1000L);
        SharedPreferences prefs = getSafePrefs(context);
        String savedRaw = prefs.getString(KEY_LAST_WATCHED_LIST, "");
        if (!savedRaw.isEmpty()) {
            for (String item : savedRaw.split(",")) {
                String[] parts = item.split(":");
                if (parts.length == 2) {
                    try {
                        long ts = Long.parseLong(parts[1]);
                        Long existing = usageTimes.get(parts[0]);
                        if (existing == null || ts > existing) {
                            usageTimes.put(parts[0], ts);
                        }
                    } catch (Throwable ignored) {}
                }
            }
        }

        List<Map.Entry<String, Long>> sortedUsage = new ArrayList<>(usageTimes.entrySet());
        Collections.sort(sortedUsage, new Comparator<Map.Entry<String, Long>>() {
            @Override
            public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                return Long.compare(b.getValue(), a.getValue());
            }
        });

        for (Map.Entry<String, Long> entry : sortedUsage) {
            if (results.size() >= 3) break;
            String pkg = entry.getKey();
            if ("com.android.vending".equals(pkg) || seenPackages.contains(pkg)) continue;
            AppItem app = allApps.get(pkg);
            if (app == null) continue;
            long ts = entry.getValue();
            results.add(new ContinueWatchingItem(
                    pkg,
                    app.label,
                    app.label,
                    "Ostatnio oglądane • " + formatRelativeTime(ts),
                    app.banner != null ? app.banner : app.icon,
                    null,
                    ts
            ));
            seenPackages.add(pkg);
        }

        // 3. If still empty (fresh start), show TiviMate & YouTube as ready-to-watch cards
        if (results.isEmpty()) {
            for (String defaultPkg : new String[]{"ar.tvplayer.tv", "com.google.android.youtube.tv"}) {
                AppItem app = allApps.get(defaultPkg);
                if (app != null) {
                    results.add(new ContinueWatchingItem(
                            defaultPkg,
                            app.label,
                            app.label,
                            "Kliknij OK, aby wznowić oglądanie",
                            app.banner != null ? app.banner : app.icon,
                            null,
                            System.currentTimeMillis()
                    ));
                }
            }
        }

        return results;
    }

    public static List<AppItem> getRecentOpenApps(Context context) {
        Map<String, AppItem> allApps = getAllLaunchableApps(context);
        SharedPreferences prefs = getSafePrefs(context);
        long lastCleanTs = prefs.getLong(KEY_LAST_CLEAN_TS, 0L);

        Map<String, Long> usageMap = getRecentUsageMap(context, 6 * 3600 * 1000L);
        String savedRaw = prefs.getString(KEY_LAST_WATCHED_LIST, "");
        if (!savedRaw.isEmpty()) {
            for (String item : savedRaw.split(",")) {
                String[] parts = item.split(":");
                if (parts.length == 2) {
                    try {
                        long ts = Long.parseLong(parts[1]);
                        Long cur = usageMap.get(parts[0]);
                        if (cur == null || ts > cur) usageMap.put(parts[0], ts);
                    } catch (Throwable ignored) {}
                }
            }
        }

        List<AppItem> openApps = new ArrayList<>();
        for (Map.Entry<String, Long> entry : usageMap.entrySet()) {
            String pkg = entry.getKey();
            long ts = entry.getValue();
            if (ts <= lastCleanTs) continue;
            AppItem item = allApps.get(pkg);
            if (item != null) {
                item.lastTimeUsed = ts;
                openApps.add(item);
            }
        }

        Collections.sort(openApps, new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                return Long.compare(b.lastTimeUsed, a.lastTimeUsed);
            }
        });

        if (openApps.size() > 8) {
            return openApps.subList(0, 8);
        }
        return openApps;
    }

    private static Map<String, Long> getRecentUsageMap(Context context, long windowMs) {
        Map<String, Long> map = new HashMap<>();
        try {
            UsageStatsManager usm = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return map;
            long end = System.currentTimeMillis();
            long start = end - windowMs;
            List<UsageStats> stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end);
            if (stats != null) {
                for (UsageStats s : stats) {
                    String pkg = s.getPackageName();
                    long lastUsed = s.getLastTimeUsed();
                    if (pkg != null && lastUsed > start && !ESSENTIAL_SYSTEM_PKGS.contains(pkg)) {
                        Long cur = map.get(pkg);
                        if (cur == null || lastUsed > cur) {
                            map.put(pkg, lastUsed);
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "UsageStats query error: " + t.getMessage());
        }
        return map;
    }

    public static void killSingleApp(Context context, String pkg) {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                am.killBackgroundProcesses(pkg);
            }
            SharedPreferences prefs = getSafePrefs(context);
            String raw = prefs.getString(KEY_LAST_WATCHED_LIST, "");
            if (!raw.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (String item : raw.split(",")) {
                    if (!item.startsWith(pkg + ":")) {
                        if (sb.length() > 0) sb.append(",");
                        sb.append(item);
                    }
                }
                prefs.edit().putString(KEY_LAST_WATCHED_LIST, sb.toString()).apply();
            }
        } catch (Throwable t) {
            Log.e(TAG, "killSingleApp error", t);
        }
    }

    public static CleanResult cleanAllApps(Context context) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        long beforeFreeMb = getFreeRamMb(context);

        List<AppItem> openBefore = getRecentOpenApps(context);
        Map<String, AppItem> allLaunchable = getAllLaunchableApps(context);
        Set<String> targets = new HashSet<>(allLaunchable.keySet());
        targets.add("com.google.android.apps.tv.launcherx");
        for (AppItem item : openBefore) {
            targets.add(item.packageName);
        }

        int count = 0;
        if (am != null) {
            for (String pkg : targets) {
                if (ESSENTIAL_SYSTEM_PKGS.contains(pkg)) continue;
                try {
                    am.killBackgroundProcesses(pkg);
                    count++;
                } catch (Throwable ignored) {}
            }
        }

        long now = System.currentTimeMillis();
        getSafePrefs(context)
                .edit()
                .putLong(KEY_LAST_CLEAN_TS, now)
                .apply();

        System.gc();
        long afterFreeMb = getFreeRamMb(context);
        int reportedClosed = openBefore.isEmpty() ? count : openBefore.size();
        return new CleanResult(reportedClosed, afterFreeMb - beforeFreeMb, afterFreeMb);
    }

    public static long getFreeRamMb(Context context) {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return mi.availMem / (1024L * 1024L);
        } catch (Throwable t) {
            return 0L;
        }
    }

    public static long getTotalRamMb(Context context) {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return mi.totalMem / (1024L * 1024L);
        } catch (Throwable t) {
            return 1800L;
        }
    }

    public static String formatRelativeTime(long timestamp) {
        long diffSec = Math.max(0L, (System.currentTimeMillis() - timestamp) / 1000L);
        if (diffSec < 60) return "przed chwilą";
        long min = diffSec / 60;
        if (min < 60) return min + " min temu";
        long hr = min / 60;
        if (hr < 24) return hr + " godz. temu";
        long days = hr / 24;
        return days + " dni temu";
    }
}
