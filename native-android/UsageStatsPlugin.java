package com.efekaankilic.irademasasi;

import android.Manifest;
import android.app.AppOpsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import org.json.JSONException;

import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@CapacitorPlugin(name = "UsageStats")
public class UsageStatsPlugin extends Plugin {

    private static final Set<String> ALLOWED_PACKAGES = new HashSet<>(Arrays.asList(
        "com.instagram.android",
        "com.zhiliaoapp.musically",
        "com.google.android.youtube",
        "com.whatsapp",
        "com.twitter.android",
        "com.reddit.frontpage"
    ));

    private boolean isUsagePermissionGranted(Context context) {
        AppOpsManager appOps = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
        if (appOps == null) {
            return false;
        }
        int mode;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            mode = appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.getPackageName()
            );
        } else {
            mode = appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.getPackageName()
            );
        }
        if (mode == AppOpsManager.MODE_DEFAULT) {
            return context.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS)
                == PackageManager.PERMISSION_GRANTED;
        }
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    @PluginMethod
    public void hasPermission(PluginCall call) {
        Context context = getContext();
        boolean granted = context != null && isUsagePermissionGranted(context);
        JSObject result = new JSObject();
        result.put("granted", granted);
        call.resolve(result);
    }

    @PluginMethod
    public void requestPermission(PluginCall call) {
        Context context = getContext();
        if (context == null) {
            call.reject("Context unavailable");
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
            intent.setData(Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Intent fallback = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(fallback);
        } catch (Exception e) {
            call.reject("Kullanım erişimi ayarları açılamadı: " + e.getMessage(), e);
            return;
        }
        JSObject result = new JSObject();
        result.put("opened", true);
        call.resolve(result);
    }

    @PluginMethod
    public void getTodayUsage(PluginCall call) {
        Context context = getContext();
        if (context == null) {
            call.reject("Context unavailable");
            return;
        }

        if (!isUsagePermissionGranted(context)) {
            JSObject denied = new JSObject();
            denied.put("granted", false);
            denied.put("usage", new JSObject());
            denied.put("minutes", new JSObject());
            call.resolve(denied);
            return;
        }

        Set<String> targetPackages = new HashSet<>();
        JSArray requested = call.getArray("packages");
        if (requested != null && requested.length() > 0) {
            for (int i = 0; i < requested.length(); i++) {
                try {
                    String pkg = requested.getString(i);
                    if (pkg != null && ALLOWED_PACKAGES.contains(pkg.trim())) {
                        targetPackages.add(pkg.trim());
                    }
                } catch (JSONException ignored) {
                    // Skip malformed entries
                }
            }
        }
        if (targetPackages.isEmpty()) {
            targetPackages.addAll(ALLOWED_PACKAGES);
        }

        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long midnightMs = cal.getTimeInMillis();
        long nowMs = System.currentTimeMillis();

        Map<String, Long> totalsMs = new HashMap<>();
        for (String pkg : targetPackages) {
            totalsMs.put(pkg, 0L);
        }

        UsageStatsManager usm = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm != null) {
            List<UsageStats> stats = usm.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                midnightMs,
                nowMs
            );
            if (stats != null) {
                for (UsageStats stat : stats) {
                    if (stat == null) continue;
                    String pkg = stat.getPackageName();
                    if (!targetPackages.contains(pkg)) continue;
                    if (stat.getLastTimeStamp() < midnightMs) continue;
                    long fgMs = Math.max(0L, stat.getTotalTimeInForeground());
                    Long prev = totalsMs.get(pkg);
                    totalsMs.put(pkg, (prev == null ? 0L : prev) + fgMs);
                }
            }
        }

        JSObject minutesMap = new JSObject();
        for (Map.Entry<String, Long> entry : totalsMs.entrySet()) {
            int mins = (int) (entry.getValue() / 60000L);
            minutesMap.put(entry.getKey(), mins);
        }

        JSObject result = new JSObject();
        result.put("granted", true);
        result.put("midnightMs", midnightMs);
        result.put("nowMs", nowMs);
        result.put("minutes", minutesMap);
        result.put("usage", minutesMap);
        call.resolve(result);
    }
}
