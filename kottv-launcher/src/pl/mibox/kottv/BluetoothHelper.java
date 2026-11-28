package pl.mibox.kottv;

import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.bluetooth.BluetoothProfile;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

public class BluetoothHelper {
    private static final String TAG = "FagotTv_BT";
    public static final String AUDEZE_MAC = "E0:49:ED:04:05:76";
    public static final String PREFS_NAME = "kottv_prefs";
    public static final String KEY_BLOCK_AUTOCONNECT = "audeze_block_autoconnect";

    private static BluetoothA2dp sA2dpProxy;
    private static BluetoothHeadset sHeadsetProxy;
    private static boolean sHiddenApiUnlocked = false;

    public interface StatusCallback {
        void onComplete(boolean success, String message);
    }

    private static Context getSafeStorageContext(Context context) {
        if (Build.VERSION.SDK_INT >= 24) {
            Context dp = context.createDeviceProtectedStorageContext();
            if (dp != null) return dp;
        }
        return context;
    }

    public static void unlockHiddenApis() {
        if (sHiddenApiUnlocked) return;
        try {
            Method forName = Class.class.getDeclaredMethod("forName", String.class);
            Method getDeclaredMethod = Class.class.getDeclaredMethod("getDeclaredMethod", String.class, Class[].class);
            Class<?> vmRuntimeClass = (Class<?>) forName.invoke(null, "dalvik.system.VMRuntime");
            Method getRuntime = (Method) getDeclaredMethod.invoke(vmRuntimeClass, "getRuntime", null);
            Method setHiddenApiExemptions = (Method) getDeclaredMethod.invoke(vmRuntimeClass, "setHiddenApiExemptions", new Class[]{String[].class});
            Object vmRuntime = getRuntime.invoke(null);
            setHiddenApiExemptions.invoke(vmRuntime, new Object[]{new String[]{"L"}});
            sHiddenApiUnlocked = true;
        } catch (Throwable t) {
            Log.w(TAG, "Could not unlock hidden APIs: " + t.getMessage());
        }
    }

    public static void initProxies(Context context) {
        unlockHiddenApis();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) return;
        Context appCtx = context.getApplicationContext();
        if (appCtx == null) appCtx = context;
        if (sA2dpProxy == null) {
            adapter.getProfileProxy(appCtx, new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    sA2dpProxy = (BluetoothA2dp) proxy;
                }
                @Override
                public void onServiceDisconnected(int profile) {
                    sA2dpProxy = null;
                }
            }, BluetoothProfile.A2DP);
        }
        if (sHeadsetProxy == null) {
            adapter.getProfileProxy(appCtx, new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    sHeadsetProxy = (BluetoothHeadset) proxy;
                }
                @Override
                public void onServiceDisconnected(int profile) {
                    sHeadsetProxy = null;
                }
            }, BluetoothProfile.HEADSET);
        }
    }

    public static boolean isAudezeDevice(BluetoothDevice dev) {
        if (dev == null) return false;
        if (AUDEZE_MAC.equalsIgnoreCase(dev.getAddress())) return true;
        try {
            String name = dev.getName();
            if (name != null) {
                String lower = name.toLowerCase();
                return lower.contains("audeze") || lower.contains("maxwell");
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static BluetoothDevice findAudezeDevice() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) return null;
        try {
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded != null) {
                for (BluetoothDevice dev : bonded) {
                    if (isAudezeDevice(dev)) {
                        return dev;
                    }
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "findAudezeDevice error", t);
        }
        return null;
    }

    public static List<BluetoothDevice> getBondedDevicesSorted(final Context context) {
        initProxies(context);
        List<BluetoothDevice> list = new ArrayList<>();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) return list;
        try {
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded != null) {
                list.addAll(bonded);
            }
        } catch (Throwable ignored) {}

        Collections.sort(list, new Comparator<BluetoothDevice>() {
            @Override
            public int compare(BluetoothDevice a, BluetoothDevice b) {
                boolean aAudeze = isAudezeDevice(a);
                boolean bAudeze = isAudezeDevice(b);
                if (aAudeze != bAudeze) return aAudeze ? -1 : 1;
                boolean aAudio = isAudioDevice(a);
                boolean bAudio = isAudioDevice(b);
                if (aAudio != bAudio) return aAudio ? -1 : 1;
                String na = getDeviceDisplayName(a);
                String nb = getDeviceDisplayName(b);
                return na.compareToIgnoreCase(nb);
            }
        });
        return list;
    }

    public static String getDeviceDisplayName(BluetoothDevice dev) {
        if (dev == null) return "Urządzenie BT";
        try {
            String name = dev.getName();
            if (name != null && !name.trim().isEmpty()) return name.trim();
        } catch (Throwable ignored) {}
        return dev.getAddress();
    }

    public static boolean isRemoteDevice(BluetoothDevice dev) {
        String name = getDeviceDisplayName(dev).toLowerCase();
        return name.contains("xiaomi rc") || name.contains("remote") || name.contains("mirc");
    }

    public static boolean isAudioDevice(BluetoothDevice dev) {
        if (dev == null) return false;
        if (isAudezeDevice(dev)) return true;
        if (isRemoteDevice(dev)) return false;
        try {
            BluetoothClass bc = dev.getBluetoothClass();
            if (bc != null) {
                int major = bc.getMajorDeviceClass();
                if (major == BluetoothClass.Device.Major.AUDIO_VIDEO) return true;
            }
        } catch (Throwable ignored) {}
        String name = getDeviceDisplayName(dev).toLowerCase();
        return name.contains("head") || name.contains("buds") || name.contains("bowie")
                || name.contains("baseus") || name.contains("airpods") || name.contains("sony")
                || name.contains("jbl") || name.contains("speaker") || name.contains("bt");
    }

    public static boolean isDeviceConnected(Context context, BluetoothDevice dev) {
        if (dev == null) return false;
        initProxies(context);
        try {
            if (sA2dpProxy != null) {
                int state = sA2dpProxy.getConnectionState(dev);
                if (state == BluetoothProfile.STATE_CONNECTED || state == BluetoothProfile.STATE_CONNECTING) {
                    return true;
                }
            }
            if (sHeadsetProxy != null) {
                int state = sHeadsetProxy.getConnectionState(dev);
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    return true;
                }
            }
            Method isConnectedMethod = BluetoothDevice.class.getDeclaredMethod("isConnected");
            isConnectedMethod.setAccessible(true);
            Object res = isConnectedMethod.invoke(dev);
            if (res instanceof Boolean && (Boolean) res) {
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean isAudezeConnected(Context context) {
        BluetoothDevice dev = findAudezeDevice();
        return dev != null && isDeviceConnected(context, dev);
    }

    public static int getDeviceBatteryLevel(BluetoothDevice dev) {
        if (dev == null) return -1;
        try {
            Method m = BluetoothDevice.class.getDeclaredMethod("getBatteryLevel");
            m.setAccessible(true);
            Object res = m.invoke(dev);
            if (res instanceof Integer) {
                int lvl = (Integer) res;
                if (lvl >= 0 && lvl <= 100) return lvl;
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    public static int getAudezeBatteryLevel() {
        return getDeviceBatteryLevel(findAudezeDevice());
    }

    public static boolean isAutoConnectBlocked(Context context) {
        SharedPreferences prefs = getSafeStorageContext(context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_BLOCK_AUTOCONNECT, false);
    }

    public static void setAutoConnectBlocked(Context context, boolean blocked) {
        SharedPreferences prefs = getSafeStorageContext(context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putBoolean(KEY_BLOCK_AUTOCONNECT, blocked).apply();
    }

    public static void connectDevice(final Context context, final BluetoothDevice dev, final StatusCallback callback) {
        unlockHiddenApis();
        initProxies(context);
        if (dev == null) {
            if (callback != null) callback.onComplete(false, "Nie znaleziono urządzenia Bluetooth (sparuj je najpierw w Menu BT)");
            return;
        }
        if (isAudezeDevice(dev)) {
            setAutoConnectBlocked(context, false);
        }

        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                String devName = getDeviceDisplayName(dev);
                try {
                    if (sA2dpProxy != null) {
                        try {
                            Method setPolicy = BluetoothA2dp.class.getDeclaredMethod("setConnectionPolicy", BluetoothDevice.class, int.class);
                            setPolicy.setAccessible(true);
                            setPolicy.invoke(sA2dpProxy, dev, 100);
                        } catch (Throwable ignored) {}
                        Method connect = BluetoothA2dp.class.getDeclaredMethod("connect", BluetoothDevice.class);
                        connect.setAccessible(true);
                        Object res = connect.invoke(sA2dpProxy, dev);
                        ok = Boolean.TRUE.equals(res) || ok;
                    }
                    if (sHeadsetProxy != null) {
                        try {
                            Method connectHfp = BluetoothHeadset.class.getDeclaredMethod("connect", BluetoothDevice.class);
                            connectHfp.setAccessible(true);
                            Object res = connectHfp.invoke(sHeadsetProxy, dev);
                            ok = Boolean.TRUE.equals(res) || ok;
                        } catch (Throwable ignored) {}
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "connectDevice error", t);
                }
                if (callback != null) {
                    callback.onComplete(ok, "Łączenie z: " + devName);
                }
            }
        }, sA2dpProxy == null ? 250 : 20);
    }

    public static void disconnectDevice(final Context context, final BluetoothDevice dev, final boolean blockAutoReconnect, final StatusCallback callback) {
        unlockHiddenApis();
        initProxies(context);
        if (dev == null) {
            if (callback != null) callback.onComplete(false, "Nie znaleziono urządzenia Bluetooth");
            return;
        }
        if (isAudezeDevice(dev) && blockAutoReconnect) {
            setAutoConnectBlocked(context, true);
        }

        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                String devName = getDeviceDisplayName(dev);
                try {
                    if (sA2dpProxy != null) {
                        if (blockAutoReconnect) {
                            try {
                                Method setPolicy = BluetoothA2dp.class.getDeclaredMethod("setConnectionPolicy", BluetoothDevice.class, int.class);
                                setPolicy.setAccessible(true);
                                setPolicy.invoke(sA2dpProxy, dev, 0);
                            } catch (Throwable ignored) {}
                        }
                        Method disconnect = BluetoothA2dp.class.getDeclaredMethod("disconnect", BluetoothDevice.class);
                        disconnect.setAccessible(true);
                        Object res = disconnect.invoke(sA2dpProxy, dev);
                        ok = Boolean.TRUE.equals(res) || ok;
                    }
                    if (sHeadsetProxy != null) {
                        try {
                            Method disconnectHfp = BluetoothHeadset.class.getDeclaredMethod("disconnect", BluetoothDevice.class);
                            disconnectHfp.setAccessible(true);
                            Object res = disconnectHfp.invoke(sHeadsetProxy, dev);
                            ok = Boolean.TRUE.equals(res) || ok;
                        } catch (Throwable ignored) {}
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "disconnectDevice error", t);
                }
                if (callback != null) {
                    callback.onComplete(ok, "Rozłączono: " + devName + (isAudezeDevice(dev) ? " (auto-start WYŁ)" : ""));
                }
            }
        }, sA2dpProxy == null ? 250 : 20);
    }

    public static void connectAudeze(Context context, StatusCallback callback) {
        BluetoothDevice dev = findAudezeDevice();
        if (dev == null) {
            if (callback != null) callback.onComplete(false, "Audeze Maxwell BT nie jest jeszcze sparowane — kliknij Menu BT → Sparuj nowe urządzenie");
            return;
        }
        connectDevice(context, dev, callback);
    }

    public static void disconnectAudeze(Context context, boolean blockAutoReconnect, StatusCallback callback) {
        BluetoothDevice dev = findAudezeDevice();
        if (dev == null) {
            setAutoConnectBlocked(context, blockAutoReconnect);
            if (callback != null) callback.onComplete(false, "Audeze Maxwell BT nie jest sparowane");
            return;
        }
        disconnectDevice(context, dev, blockAutoReconnect, callback);
    }

    public static boolean unpairDevice(BluetoothDevice dev) {
        if (dev == null) return false;
        unlockHiddenApis();
        try {
            Method removeBond = BluetoothDevice.class.getDeclaredMethod("removeBond");
            removeBond.setAccessible(true);
            Object res = removeBond.invoke(dev);
            return Boolean.TRUE.equals(res);
        } catch (Throwable t) {
            Log.e(TAG, "unpairDevice error", t);
            return false;
        }
    }

    public static void openSystemBluetoothSidebar(Context context) {
        // Otwórz nasz boczny panel zarządzania Bluetooth (dokładnie w stylu bocznego paska tvQuickActions)
        KotAccessibilityService svc = KotAccessibilityService.getInstance();
        if (svc != null) {
            svc.showBluetoothSidebarOverlay();
            return;
        }
        openPairNewDeviceScreen(context);
    }

    public static void openPairNewDeviceScreen(Context context) {
        try {
            Intent addIntent = new Intent();
            addIntent.setClassName("com.android.tv.settings", "com.android.tv.settings.accessories.AddAccessoryActivity");
            addIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(addIntent);
            return;
        } catch (Throwable ignored) {}

        try {
            Intent sliceIntent = new Intent("android.settings.SLICE_SETTINGS");
            sliceIntent.setClassName("com.android.tv.settings", "com.android.tv.settings.slice.SliceActivity");
            sliceIntent.putExtra("slice_uri", "content://com.android.tv.settings.accessories.sliceprovider/general");
            sliceIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            context.startActivity(sliceIntent);
            return;
        } catch (Throwable ignored) {}

        try {
            Intent btIntent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            btIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(btIntent);
        } catch (Throwable t) {
            Log.e(TAG, "Cannot open Bluetooth pairing", t);
        }
    }
}
