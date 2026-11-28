package pl.mibox.kottv;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityManager;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.bluetooth.BluetoothProfile;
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
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class KotAccessibilityService extends AccessibilityService {
    private static final String TAG = "FagotTv_Service";
    private static KotAccessibilityService sInstance;

    private static final int MODE_NONE = 0;
    private static final int MODE_MAIN_MENU = 1;
    private static final int MODE_BT_SIDEBAR = 2;

    private WindowManager mWindowManager;
    private View mOverlayRoot;
    private boolean mOverlayShowing = false;
    private int mOverlayMode = MODE_NONE;
    private boolean mOpenedBtFromMainMenu = false;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private String mCurrentForegroundPkg = "";
    private TextView mOverlayClockTv;
    private ChristmasDecorView.MiniLightsStrip mOverlayLightsStrip;

    private final Runnable mOverlayClockTick = new Runnable() {
        @Override
        public void run() {
            if (!mOverlayShowing) return;
            if (mOverlayClockTv != null) {
                mOverlayClockTv.setText(formatOverlayDateTime());
            }
            mHandler.postDelayed(this, 10000);
        }
    };

    private final Runnable mOverlayLightsTick = new Runnable() {
        @Override
        public void run() {
            if (!mOverlayShowing) return;
            if (mOverlayLightsStrip != null) {
                mOverlayLightsStrip.stepTwinkle();
            }
            mHandler.postDelayed(this, 220);
        }
    };

    private String formatOverlayDateTime() {
        SimpleDateFormat sdf = new SimpleDateFormat("HH:mm  •  EEEE, d MMM", new Locale("pl", "PL"));
        return "🕐 " + sdf.format(new Date());
    }

    private final BroadcastReceiver mBtReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (dev != null && BluetoothHelper.isAudezeDevice(dev) && BluetoothHelper.isAutoConnectBlocked(context)) {
                if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)
                        || BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED.equals(action)
                        || BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED.equals(action)) {
                    int state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_CONNECTED);
                    if (state == BluetoothProfile.STATE_CONNECTED || state == BluetoothProfile.STATE_CONNECTING
                            || BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
                        Log.i(TAG, "Auto-connect blocked for Audeze Maxwell BT -> disconnecting immediately");
                        BluetoothHelper.disconnectAudeze(context, true, null);
                        mHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                if (BluetoothHelper.isAutoConnectBlocked(KotAccessibilityService.this)) {
                                    BluetoothHelper.disconnectAudeze(KotAccessibilityService.this, true, null);
                                }
                            }
                        }, 600);
                    }
                }
            }

            if (mOverlayShowing) {
                mHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (mOverlayShowing) refreshOverlayContent();
                    }
                }, 350);
            }
        }
    };

    public static KotAccessibilityService getInstance() {
        return sInstance;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        mWindowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        BluetoothHelper.initProxies(this);

        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        filter.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
        filter.addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED);
        registerReceiver(mBtReceiver, filter);

        if (BluetoothHelper.isAutoConnectBlocked(this)) {
            mHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (BluetoothHelper.isAutoConnectBlocked(KotAccessibilityService.this)
                            && BluetoothHelper.isAudezeConnected(KotAccessibilityService.this)) {
                        BluetoothHelper.disconnectAudeze(KotAccessibilityService.this, true, null);
                    }
                }
            }, 1500);
        }
    }

    @Override
    public void onDestroy() {
        hideOverlay();
        try {
            unregisterReceiver(mBtReceiver);
        } catch (Throwable ignored) {}
        if (sInstance == this) sInstance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event != null && event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence pkgCs = event.getPackageName();
            if (pkgCs != null) {
                String pkg = pkgCs.toString();
                if ("com.google.android.apps.tv.launcherx".equals(pkg)) {
                    // Natychmiast przełącz z domyślnego launchera Google TV na FagotTv (np. zaraz po starcie systemu)
                    Intent home = new Intent(this, HomeActivity.class);
                    home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        startActivity(home);
                    } catch (Throwable ignored) {}
                    mHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                                if (am != null) am.killBackgroundProcesses("com.google.android.apps.tv.launcherx");
                            } catch (Throwable ignored) {}
                        }
                    }, 300);
                    return;
                }
                if (!pkg.equals("com.android.systemui") && !pkg.equals(getPackageName())) {
                    mCurrentForegroundPkg = pkg;
                    AppRepository.recordAppLaunched(this, pkg);
                }
            }
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        // 284 = KEYCODE_ALL_APPS (przycisk APPS na pilocie Xiaomi)
        if (keyCode == KeyEvent.KEYCODE_ALL_APPS || keyCode == 284) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                toggleOverlay();
            }
            return true;
        }
        // Przycisk HOME (kółko) -> zawsze kieruj do FagotTv i zamknij launcherx w tle
        if (keyCode == KeyEvent.KEYCODE_HOME) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                hideOverlay();
                Intent home = new Intent(this, HomeActivity.class);
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    startActivity(home);
                } catch (Throwable ignored) {}
                mHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                            if (am != null) am.killBackgroundProcesses("com.google.android.apps.tv.launcherx");
                        } catch (Throwable ignored) {}
                    }
                }, 400);
            }
            return true;
        }
        return super.onKeyEvent(event);
    }

    public void toggleOverlay() {
        mHandler.post(new Runnable() {
            @Override
            public void run() {
                if (mOverlayShowing) {
                    hideOverlay();
                } else {
                    mOpenedBtFromMainMenu = false;
                    showOverlayInternal(MODE_MAIN_MENU);
                }
            }
        });
    }

    public void showBluetoothSidebarOverlay() {
        mHandler.post(new Runnable() {
            @Override
            public void run() {
                mOpenedBtFromMainMenu = (mOverlayShowing && mOverlayMode == MODE_MAIN_MENU);
                showOverlayInternal(MODE_BT_SIDEBAR);
            }
        });
    }

    private void showOverlayInternal(int mode) {
        mOverlayMode = mode;
        if (mOverlayShowing && mOverlayRoot instanceof FrameLayout) {
            refreshOverlayContent();
            return;
        }
        try {
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT
            );
            lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;

            FrameLayout root = new FrameLayout(this) {
                @Override
                public boolean dispatchKeyEvent(KeyEvent event) {
                    int code = event.getKeyCode();
                    if (code == KeyEvent.KEYCODE_BACK) {
                        if (event.getAction() == KeyEvent.ACTION_DOWN) {
                            if (mOverlayMode == MODE_BT_SIDEBAR && mOpenedBtFromMainMenu) {
                                mOverlayMode = MODE_MAIN_MENU;
                                mOpenedBtFromMainMenu = false;
                                refreshOverlayContent();
                            } else {
                                hideOverlay();
                            }
                        }
                        return true;
                    }
                    if (code == KeyEvent.KEYCODE_ALL_APPS || code == 284 || code == KeyEvent.KEYCODE_HOME) {
                        if (event.getAction() == KeyEvent.ACTION_DOWN) {
                            hideOverlay();
                        }
                        return true;
                    }
                    return super.dispatchKeyEvent(event);
                }
            };
            root.setBackgroundColor(Color.parseColor("#5505070B"));
            root.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    hideOverlay();
                }
            });

            mOverlayRoot = root;
            refreshOverlayContent();
            mWindowManager.addView(mOverlayRoot, lp);
            mOverlayShowing = true;
            mHandler.removeCallbacks(mOverlayClockTick);
            mHandler.postDelayed(mOverlayClockTick, 10000);
            mHandler.removeCallbacks(mOverlayLightsTick);
            mHandler.postDelayed(mOverlayLightsTick, 220);
        } catch (Throwable t) {
            Log.e(TAG, "showOverlay error", t);
            mOverlayShowing = false;
        }
    }

    private void refreshOverlayContent() {
        if (!(mOverlayRoot instanceof FrameLayout)) return;
        FrameLayout root = (FrameLayout) mOverlayRoot;
        if (mOverlayMode == MODE_BT_SIDEBAR) {
            populateBluetoothSidebarPanel(root);
        } else {
            populateOverlayPanel(root);
        }
    }

    public void hideOverlay() {
        mHandler.removeCallbacks(mOverlayClockTick);
        mHandler.removeCallbacks(mOverlayLightsTick);
        mOverlayClockTv = null;
        mOverlayLightsStrip = null;
        if (!mOverlayShowing || mOverlayRoot == null) return;
        try {
            mWindowManager.removeViewImmediate(mOverlayRoot);
        } catch (Throwable ignored) {}
        mOverlayRoot = null;
        mOverlayShowing = false;
        mOverlayMode = MODE_NONE;
    }

    // ==================== RIGHT-SIDE BLUETOOTH PANEL (LIKE tvQuickActions) ====================
    private void populateBluetoothSidebarPanel(FrameLayout root) {
        root.removeAllViews();

        LinearLayout sidebar = new LinearLayout(this);
        sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setClickable(true);
        sidebar.setPadding(dp(18), dp(22), dp(18), dp(22));

        GradientDrawable sideBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor("#F5111827"), Color.parseColor("#FA0B0F19")}
        );
        sideBg.setStroke(dp(1), Color.parseColor("#334155"));
        sidebar.setBackground(sideBg);

        FrameLayout.LayoutParams sideLp = new FrameLayout.LayoutParams(
                dp(320), ViewGroup.LayoutParams.MATCH_PARENT);
        sideLp.gravity = Gravity.END;
        root.addView(sidebar, sideLp);

        // Festive mini lights garland at top of sidebar
        mOverlayLightsStrip = new ChristmasDecorView.MiniLightsStrip(this);
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(20));
        stripLp.bottomMargin = dp(4);
        sidebar.addView(mOverlayLightsStrip, stripLp);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        ImageView catIv = new ImageView(this);
        catIv.setImageResource(R.drawable.cat_header_santa);
        catIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(dp(40), dp(52));
        cLp.rightMargin = dp(10);
        header.addView(catIv, cLp);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(this);
        titleTv.setText("Urządzenia Bluetooth");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(titleTv);

        mOverlayClockTv = new TextView(this);
        mOverlayClockTv.setText(formatOverlayDateTime());
        mOverlayClockTv.setTextColor(Color.parseColor("#38BDF8"));
        mOverlayClockTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        mOverlayClockTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(mOverlayClockTv);

        TextView subTv = new TextView(this);
        subTv.setText("OK: Połącz / Rozłącz  •  Przytrzymaj OK: Opcje");
        subTv.setTextColor(Color.parseColor("#94A3B8"));
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        titleCol.addView(subTv);

        header.addView(titleCol);
        sidebar.addView(header);

        addDivider(sidebar);

        // Pair new device button at top (like Android TV Accessories panel)
        View pairBtn = createWideMenuButton(
                "➕  Sparuj nowe urządzenie",
                "Wyszukaj słuchawki, głośnik lub kontroler",
                0,
                Color.parseColor("#2563EB"),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        hideOverlay();
                        BluetoothHelper.openPairNewDeviceScreen(KotAccessibilityService.this);
                    }
                }
        );
        LinearLayout.LayoutParams pairLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pairLp.bottomMargin = dp(10);
        sidebar.addView(pairBtn, pairLp);

        TextView listHeader = new TextView(this);
        listHeader.setText("SPAROWANE URZĄDZENIA");
        listHeader.setTextColor(Color.parseColor("#64748B"));
        listHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        listHeader.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lhLp.bottomMargin = dp(6);
        sidebar.addView(listHeader, lhLp);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout listCol = new LinearLayout(this);
        listCol.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listCol);

        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        sidebar.addView(scroll, scrollLp);

        List<BluetoothDevice> bonded = BluetoothHelper.getBondedDevicesSorted(this);
        View firstFocus = null;

        if (bonded.isEmpty()) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText("Brak sparowanych urządzeń Bluetooth.");
            emptyTv.setTextColor(Color.parseColor("#94A3B8"));
            emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            emptyTv.setPadding(dp(8), dp(12), dp(8), dp(12));
            listCol.addView(emptyTv);
            firstFocus = pairBtn;
        } else {
            for (final BluetoothDevice dev : bonded) {
                View row = createBtDeviceRow(dev);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rLp.bottomMargin = dp(6);
                listCol.addView(row, rLp);
                if (firstFocus == null) firstFocus = row;
            }
        }

        final View targetFocus = firstFocus != null ? firstFocus : pairBtn;
        mHandler.post(new Runnable() {
            @Override
            public void run() {
                targetFocus.requestFocus();
            }
        });
    }

    private View createBtDeviceRow(final BluetoothDevice dev) {
        final boolean isConnected = BluetoothHelper.isDeviceConnected(this, dev);
        final boolean isRemote = BluetoothHelper.isRemoteDevice(dev);
        final boolean isAudeze = BluetoothHelper.isAudezeDevice(dev);
        final int bat = BluetoothHelper.getDeviceBatteryLevel(dev);
        final String name = BluetoothHelper.getDeviceDisplayName(dev);

        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        row.setFocusable(true);
        row.setClickable(true);

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(10));
        bg.setColor(isConnected ? Color.parseColor("#1610B981") : Color.parseColor("#1E293B"));
        bg.setStroke(dp(1), isConnected ? Color.parseColor("#10B981") : Color.parseColor("#334155"));
        row.setBackground(bg);

        row.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    bg.setColor(isConnected ? Color.parseColor("#047857") : Color.parseColor("#2563EB"));
                    bg.setStroke(dp(2), Color.WHITE);
                } else {
                    bg.setColor(isConnected ? Color.parseColor("#1610B981") : Color.parseColor("#1E293B"));
                    bg.setStroke(dp(1), isConnected ? Color.parseColor("#10B981") : Color.parseColor("#334155"));
                }
            }
        });

        String icon = isRemote ? "🎮 " : "🎧 ";
        String batStr = (bat >= 0) ? ("  •  🔋 " + bat + "%") : "";

        TextView titleTv = new TextView(this);
        titleTv.setText(icon + name);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(titleTv);

        final TextView statusTv = new TextView(this);
        if (isConnected) {
            statusTv.setText("Połączono" + batStr + (isRemote ? " (Pilot)" : "  •  OK = Rozłącz"));
            statusTv.setTextColor(Color.parseColor("#6EE7B7"));
        } else {
            boolean blocked = isAudeze && BluetoothHelper.isAutoConnectBlocked(this);
            statusTv.setText("Rozłączono" + (blocked ? " (auto-start WYŁ)" : "") + "  •  OK = Połącz");
            statusTv.setTextColor(Color.parseColor("#CBD5E1"));
        }
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        row.addView(statusTv);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isRemote) {
                    showFloatingToast("Pilot Xiaomi RC jest aktywny", R.drawable.cat_header);
                    return;
                }
                if (isConnected) {
                    statusTv.setText("Rozłączanie...");
                    BluetoothHelper.disconnectDevice(KotAccessibilityService.this, dev, true, new BluetoothHelper.StatusCallback() {
                        @Override
                        public void onComplete(boolean success, String message) {
                            showFloatingToast("🔌 " + message, R.drawable.cat_overlay);
                            mHandler.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    if (mOverlayShowing) refreshOverlayContent();
                                }
                            }, 700);
                        }
                    });
                } else {
                    statusTv.setText("Łączenie...");
                    BluetoothHelper.connectDevice(KotAccessibilityService.this, dev, new BluetoothHelper.StatusCallback() {
                        @Override
                        public void onComplete(boolean success, String message) {
                            showFloatingToast("🎧 " + message, R.drawable.cat_overlay);
                            mHandler.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    if (mOverlayShowing) refreshOverlayContent();
                                }
                            }, 900);
                        }
                    });
                }
            }
        });

        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (isRemote) return true;
                boolean ok = BluetoothHelper.unpairDevice(dev);
                showFloatingToast(ok ? ("Rozparowano: " + name) : ("Nie udało się rozparować: " + name), R.drawable.cat_clean);
                mHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (mOverlayShowing) refreshOverlayContent();
                    }
                }, 500);
                return true;
            }
        });

        return row;
    }

    // ==================== COMPACT 'APPS' FLOATING MENU ====================
    private void populateOverlayPanel(FrameLayout root) {
        root.removeAllViews();

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClickable(true);
        panel.setPadding(dp(14), dp(12), dp(14), dp(12));

        GradientDrawable panelBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.parseColor("#F5111622"), Color.parseColor("#F80B0E17")}
        );
        panelBg.setCornerRadius(dp(16));
        panelBg.setStroke(dp(2), Color.parseColor("#3D5AFE"));
        panel.setBackground(panelBg);

        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.WRAP_CONTENT);
        panelLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        panelLp.rightMargin = dp(18);
        root.addView(panel, panelLp);

        // 0. FESTIVE MINI LIGHTS GARLAND AT TOP OF QUICK MENU
        mOverlayLightsStrip = new ChristmasDecorView.MiniLightsStrip(this);
        LinearLayout.LayoutParams quickStripLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(18));
        quickStripLp.bottomMargin = dp(2);
        panel.addView(mOverlayLightsStrip, quickStripLp);

        // 1. HEADER WITH CROUCHING CAT (cat_overlay)
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        ImageView catImg = new ImageView(this);
        catImg.setImageResource(R.drawable.cat_overlay);
        catImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams catLp = new LinearLayout.LayoutParams(dp(36), dp(44));
        catLp.rightMargin = dp(10);
        header.addView(catImg, catLp);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleColLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        TextView titleTv = new TextView(this);
        titleTv.setText("FagotTv • Szybkie Menu");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(titleTv);

        mOverlayClockTv = new TextView(this);
        mOverlayClockTv.setText(formatOverlayDateTime());
        mOverlayClockTv.setTextColor(Color.parseColor("#38BDF8"));
        mOverlayClockTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        mOverlayClockTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(mOverlayClockTv);

        long freeMb = AppRepository.getFreeRamMb(this);
        long totalMb = AppRepository.getTotalRamMb(this);
        TextView ramTv = new TextView(this);
        ramTv.setText("Wolny RAM: " + freeMb + " / " + totalMb + " MB");
        ramTv.setTextColor(Color.parseColor("#94A3B8"));
        ramTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        titleCol.addView(ramTv);

        header.addView(titleCol, titleColLp);
        panel.addView(header);

        addDivider(panel);

        // 2. AUDEZE MAXWELL BT SECTION
        BluetoothDevice audezeDev = BluetoothHelper.findAudezeDevice();
        boolean connected = BluetoothHelper.isAudezeConnected(this);
        boolean autoBlocked = BluetoothHelper.isAutoConnectBlocked(this);
        int battery = BluetoothHelper.getAudezeBatteryLevel();

        LinearLayout btStatusBox = new LinearLayout(this);
        btStatusBox.setOrientation(LinearLayout.VERTICAL);
        btStatusBox.setPadding(dp(10), dp(5), dp(10), dp(5));
        GradientDrawable statusBg = new GradientDrawable();
        statusBg.setCornerRadius(dp(10));
        statusBg.setColor(connected ? Color.parseColor("#1A10B981") : Color.parseColor("#1A64748B"));
        statusBg.setStroke(dp(1), connected ? Color.parseColor("#10B981") : Color.parseColor("#334155"));
        btStatusBox.setBackground(statusBg);

        TextView audezeTitle = new TextView(this);
        String batStr = (battery >= 0 && battery <= 100) ? (" (" + battery + "%)") : "";
        audezeTitle.setText("🎧 Audeze Maxwell BT" + batStr);
        audezeTitle.setTextColor(Color.WHITE);
        audezeTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        audezeTitle.setTypeface(Typeface.DEFAULT_BOLD);
        btStatusBox.addView(audezeTitle);

        final TextView audezeStateTv = new TextView(this);
        if (audezeDev == null) {
            audezeStateTv.setText("Niesparowane (kliknij Menu BT aby sparować)");
            audezeStateTv.setTextColor(Color.parseColor("#94A3B8"));
        } else if (connected) {
            audezeStateTv.setText("POŁĄCZONO (dźwięk na słuchawkach)");
            audezeStateTv.setTextColor(Color.parseColor("#34D399"));
        } else {
            audezeStateTv.setText(autoBlocked
                    ? "ROZŁĄCZONO (auto-start ZABLOKOWANY)"
                    : "ROZŁĄCZONO");
            audezeStateTv.setTextColor(Color.parseColor("#FBBF24"));
        }
        audezeStateTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        btStatusBox.addView(audezeStateTv);

        LinearLayout.LayoutParams statusBoxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusBoxLp.bottomMargin = dp(6);
        panel.addView(btStatusBox, statusBoxLp);

        // Two buttons: Połącz & Rozłącz for Audeze Maxwell BT
        LinearLayout audezeBtnsRow = new LinearLayout(this);
        audezeBtnsRow.setOrientation(LinearLayout.HORIZONTAL);

        final View connectBtn = createActionButton(
                "🔗 Połącz",
                "Włącz słuchawki",
                Color.parseColor("#059669"),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        audezeStateTv.setText("Łączenie z Audeze Maxwell BT...");
                        audezeStateTv.setTextColor(Color.parseColor("#60A5FA"));
                        BluetoothHelper.connectAudeze(KotAccessibilityService.this, new BluetoothHelper.StatusCallback() {
                            @Override
                            public void onComplete(boolean success, String message) {
                                showFloatingToast("🎧 " + message, R.drawable.cat_overlay);
                                mHandler.postDelayed(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (mOverlayShowing) refreshOverlayContent();
                                    }
                                }, 900);
                            }
                        });
                    }
                }
        );

        final View disconnectBtn = createActionButton(
                "🔌 Rozłącz",
                "Blokuj auto-start",
                Color.parseColor("#D97706"),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        audezeStateTv.setText("Rozłączanie...");
                        BluetoothHelper.disconnectAudeze(KotAccessibilityService.this, true, new BluetoothHelper.StatusCallback() {
                            @Override
                            public void onComplete(boolean success, String message) {
                                showFloatingToast("🔌 " + message, R.drawable.cat_overlay);
                                mHandler.postDelayed(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (mOverlayShowing) refreshOverlayContent();
                                    }
                                }, 700);
                            }
                        });
                    }
                }
        );

        LinearLayout.LayoutParams halfLp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        halfLp1.rightMargin = dp(4);
        LinearLayout.LayoutParams halfLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        halfLp2.leftMargin = dp(4);
        audezeBtnsRow.addView(connectBtn, halfLp1);
        audezeBtnsRow.addView(disconnectBtn, halfLp2);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(6);
        panel.addView(audezeBtnsRow, rowLp);

        // 3. MENU BLUETOOTH (Boczny pasek urządzeń BT)
        View btMenuBtn = createWideMenuButton(
                "📡  Menu Bluetooth (boczny pasek)",
                "Lista sparowanych urządzeń i parowanie",
                0,
                Color.parseColor("#2563EB"),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showBluetoothSidebarOverlay();
                    }
                }
        );
        panel.addView(btMenuBtn, rowLp);

        // 4. OTWARTE APLIKACJE (Recent / Open apps switcher)
        TextView openHeader = new TextView(this);
        List<AppRepository.AppItem> openApps = AppRepository.getRecentOpenApps(this);
        openHeader.setText("🗂️  Otwarte aplikacje (" + openApps.size() + "):");
        openHeader.setTextColor(Color.parseColor("#CBD5E1"));
        openHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        openHeader.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams ohLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ohLp.topMargin = dp(2);
        ohLp.bottomMargin = dp(4);
        panel.addView(openHeader, ohLp);

        if (openApps.isEmpty()) {
            TextView emptyTv = new TextView(this);
            emptyTv.setText("Brak aplikacji w tle ✨");
            emptyTv.setTextColor(Color.parseColor("#64748B"));
            emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            emptyTv.setPadding(dp(6), dp(3), dp(6), dp(5));
            panel.addView(emptyTv);
        } else {
            HorizontalScrollView hsv = new HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout strip = new LinearLayout(this);
            strip.setOrientation(LinearLayout.HORIZONTAL);
            strip.setPadding(dp(2), dp(2), dp(2), dp(5));

            for (final AppRepository.AppItem app : openApps) {
                View chip = createOpenAppCard(app);
                strip.addView(chip);
            }
            hsv.addView(strip);
            panel.addView(hsv, rowLp);
        }

        // 5. ZAMKNIJ WSZYSTKIE APLIKACJE (Clean RAM with stretching cat_clean.png)
        View cleanBtn = createWideMenuButton(
                "🧹  Zamknij wszystkie aplikacje",
                "Wyczyść pamięć RAM i apki w tle",
                R.drawable.cat_clean,
                Color.parseColor("#DC2626"),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        hideOverlay();
                        performFullClean();
                    }
                }
        );
        panel.addView(cleanBtn);

        final View initialFocus = connected ? disconnectBtn : connectBtn;
        mHandler.post(new Runnable() {
            @Override
            public void run() {
                initialFocus.requestFocus();
            }
        });
    }

    private void performFullClean() {
        Intent homeIntent = new Intent(this, HomeActivity.class);
        homeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(homeIntent);
        } catch (Throwable ignored) {}

        mHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                AppRepository.CleanResult res = AppRepository.cleanAllApps(KotAccessibilityService.this);
                String msg = "🧹 Zamknięto aplikacje (" + res.closedAppsCount + ") • Wolny RAM: " + res.freeRamMb + " MB";
                if (res.freedMb > 0) {
                    msg += " (+" + res.freedMb + " MB)";
                }
                showFloatingToast(msg, R.drawable.cat_clean);
                HomeActivity home = HomeActivity.getInstance();
                if (home != null) {
                    home.refreshUiFromService();
                }
            }
        }, 220);
    }

    private View createOpenAppCard(final AppRepository.AppItem app) {
        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(7), dp(5), dp(7), dp(5));
        card.setFocusable(true);
        card.setClickable(true);

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(10));
        bg.setColor(Color.parseColor("#1E293B"));
        bg.setStroke(dp(1), Color.parseColor("#334155"));
        card.setBackground(bg);

        card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    bg.setColor(Color.parseColor("#2D3B55"));
                    bg.setStroke(dp(2), Color.parseColor("#38BDF8"));
                    v.animate().scaleX(1.05f).scaleY(1.05f).setDuration(100).start();
                } else {
                    bg.setColor(Color.parseColor("#1E293B"));
                    bg.setStroke(dp(1), Color.parseColor("#334155"));
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start();
                }
            }
        });

        ImageView iconIv = new ImageView(this);
        iconIv.setImageDrawable(app.banner != null ? app.banner : app.icon);
        iconIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(62), dp(32));
        card.addView(iconIv, iconLp);

        TextView nameTv = new TextView(this);
        nameTv.setText(app.label);
        nameTv.setTextColor(Color.WHITE);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(dp(70), ViewGroup.LayoutParams.WRAP_CONTENT);
        nameLp.topMargin = dp(2);
        card.addView(nameTv, nameLp);

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideOverlay();
                AppRepository.launchApp(KotAccessibilityService.this, app.packageName);
            }
        });

        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                AppRepository.killSingleApp(KotAccessibilityService.this, app.packageName);
                showFloatingToast("Zamknięto: " + app.label, R.drawable.cat_clean);
                refreshOverlayContent();
                return true;
            }
        });

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.rightMargin = dp(6);
        card.setLayoutParams(cardLp);
        return card;
    }

    private View createActionButton(String title, String subtitle, final int accentColor, View.OnClickListener listener) {
        final LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.VERTICAL);
        btn.setPadding(dp(9), dp(6), dp(9), dp(6));
        btn.setFocusable(true);
        btn.setClickable(true);

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(10));
        bg.setColor(Color.parseColor("#1E293B"));
        bg.setStroke(dp(1), Color.parseColor("#334155"));
        btn.setBackground(bg);

        btn.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    bg.setColor(accentColor);
                    bg.setStroke(dp(2), Color.WHITE);
                    v.animate().scaleX(1.03f).scaleY(1.03f).setDuration(90).start();
                } else {
                    bg.setColor(Color.parseColor("#1E293B"));
                    bg.setStroke(dp(1), Color.parseColor("#334155"));
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(90).start();
                }
            }
        });

        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setTextColor(Color.WHITE);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        t1.setTypeface(Typeface.DEFAULT_BOLD);
        btn.addView(t1);

        TextView t2 = new TextView(this);
        t2.setText(subtitle);
        t2.setTextColor(Color.parseColor("#E2E8F0"));
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        btn.addView(t2);

        btn.setOnClickListener(listener);
        return btn;
    }

    private View createWideMenuButton(String title, String subtitle, int catDrawableRes, final int accentColor, View.OnClickListener listener) {
        final LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER_VERTICAL);
        btn.setPadding(dp(10), dp(7), dp(10), dp(7));
        btn.setFocusable(true);
        btn.setClickable(true);

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(10));
        bg.setColor(Color.parseColor("#1E293B"));
        bg.setStroke(dp(1), Color.parseColor("#334155"));
        btn.setBackground(bg);

        btn.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    bg.setColor(accentColor);
                    bg.setStroke(dp(2), Color.WHITE);
                    v.animate().scaleX(1.02f).scaleY(1.02f).setDuration(90).start();
                } else {
                    bg.setColor(Color.parseColor("#1E293B"));
                    bg.setStroke(dp(1), Color.parseColor("#334155"));
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(90).start();
                }
            }
        });

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        TextView t1 = new TextView(this);
        t1.setText(title);
        t1.setTextColor(Color.WHITE);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        t1.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(t1);

        TextView t2 = new TextView(this);
        t2.setText(subtitle);
        t2.setTextColor(Color.parseColor("#CBD5E1"));
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        textCol.addView(t2);

        btn.addView(textCol, colLp);

        if (catDrawableRes != 0) {
            ImageView catIv = new ImageView(this);
            catIv.setImageResource(catDrawableRes);
            catIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(32), dp(38));
            ivLp.leftMargin = dp(8);
            btn.addView(catIv, ivLp);
        }

        btn.setOnClickListener(listener);
        return btn;
    }

    private void addDivider(LinearLayout parent) {
        View div = new View(this);
        div.setBackgroundColor(Color.parseColor("#26FFFFFF"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lp.topMargin = dp(6);
        lp.bottomMargin = dp(6);
        parent.addView(div, lp);
    }

    public void showFloatingToast(final String text, final int catDrawableRes) {
        mHandler.post(new Runnable() {
            @Override
            public void run() {
                try {
                    final LinearLayout box = new LinearLayout(KotAccessibilityService.this);
                    box.setOrientation(LinearLayout.HORIZONTAL);
                    box.setGravity(Gravity.CENTER_VERTICAL);
                    box.setPadding(dp(16), dp(10), dp(18), dp(10));

                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(dp(14));
                    bg.setColor(Color.parseColor("#F20F172A"));
                    bg.setStroke(dp(2), Color.parseColor("#38BDF8"));
                    box.setBackground(bg);

                    if (catDrawableRes != 0) {
                        ImageView iv = new ImageView(KotAccessibilityService.this);
                        iv.setImageResource(catDrawableRes);
                        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(38), dp(44));
                        ivLp.rightMargin = dp(10);
                        box.addView(iv, ivLp);
                    }

                    TextView tv = new TextView(KotAccessibilityService.this);
                    tv.setText(text);
                    tv.setTextColor(Color.WHITE);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                    tv.setTypeface(Typeface.DEFAULT_BOLD);
                    box.addView(tv);

                    WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.WRAP_CONTENT,
                            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                            PixelFormat.TRANSLUCENT
                    );
                    lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
                    lp.y = dp(42);

                    mWindowManager.addView(box, lp);
                    mHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                mWindowManager.removeViewImmediate(box);
                            } catch (Throwable ignored) {}
                        }
                    }, 2600);
                } catch (Throwable ignored) {}
            }
        });
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }
}
