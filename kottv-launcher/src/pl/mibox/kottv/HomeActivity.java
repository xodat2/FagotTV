package pl.mibox.kottv;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class HomeActivity extends Activity {
    private static HomeActivity sInstance;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private TextView mClockTv;
    private TextView mRamBadgeTv;
    private TextView mAudezeStatusTv;
    private GradientDrawable mAudezePillBg;
    private LinearLayout mContinueRow;
    private GridLayout mAppsGrid;
    private String mFocusedAppPkg = null;
    private ImageView mSpinStickerIv;
    private ChristmasDecorView mChristmasDecorView;
    private boolean mSpinRunning = false;
    private long mSpinStartNanos = 0L;

    private final Choreographer.FrameCallback mSpinFrameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!mSpinRunning) return;
            if (mSpinStickerIv != null) {
                if (mSpinStartNanos == 0L) {
                    mSpinStartNanos = frameTimeNanos;
                }
                long elapsedNanos = frameTimeNanos - mSpinStartNanos;
                float angle = ((elapsedNanos % 4_000_000_000L) * 360f) / 4_000_000_000f;
                mSpinStickerIv.setRotation(angle);
            }
            if (mChristmasDecorView != null) {
                mChristmasDecorView.onAnimationFrame(frameTimeNanos);
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    private void startSpinAnimation() {
        if (mSpinRunning) return;
        mSpinRunning = true;
        if (mChristmasDecorView != null) {
            mChristmasDecorView.resetClock();
        }
        Choreographer.getInstance().postFrameCallback(mSpinFrameCallback);
    }

    private void stopSpinAnimation() {
        if (!mSpinRunning) return;
        mSpinRunning = false;
        Choreographer.getInstance().removeFrameCallback(mSpinFrameCallback);
    }

    private final Runnable mClockTick = new Runnable() {
        @Override
        public void run() {
            updateHeaderStatus();
            mHandler.postDelayed(this, 10000);
        }
    };

    private final BroadcastReceiver mPackageAndBtReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            mHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    refreshAll();
                }
            }, 350);
        }
    };

    public static HomeActivity getInstance() {
        return sInstance;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sInstance = this;
        BluetoothHelper.initProxies(this);

        setContentView(buildMainView());

        IntentFilter pkgFilter = new IntentFilter();
        pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkgFilter.addDataScheme("package");
        registerReceiver(mPackageAndBtReceiver, pkgFilter);

        IntentFilter btFilter = new IntentFilter();
        btFilter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        btFilter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        btFilter.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
        btFilter.addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED);
        registerReceiver(mPackageAndBtReceiver, btFilter);
    }

    @Override
    protected void onResume() {
        super.onResume();
        sInstance = this;
        refreshAll();
        mHandler.removeCallbacks(mClockTick);
        mHandler.post(mClockTick);
        startSpinAnimation();
    }

    @Override
    protected void onPause() {
        stopSpinAnimation();
        mHandler.removeCallbacks(mClockTick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopSpinAnimation();
        try {
            unregisterReceiver(mPackageAndBtReceiver);
        } catch (Throwable ignored) {}
        if (sInstance == this) sInstance = null;
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // Na ekranie głównym przycisk BACK nie zamyka launchera
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        // Przycisk MENU na pilocie otwiera opcje dla aktualnie zaznaczonej aplikacji
        if (keyCode == KeyEvent.KEYCODE_MENU && mFocusedAppPkg != null) {
            showAppOptionsDialog(mFocusedAppPkg);
            return true;
        }
        // Gdyby AccessibilityService jeszcze nie złapał APPS, obsłuż też bezpośrednio w Launcherze
        if (keyCode == KeyEvent.KEYCODE_ALL_APPS || keyCode == 284) {
            KotAccessibilityService svc = KotAccessibilityService.getInstance();
            if (svc != null) {
                svc.toggleOverlay();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    public void refreshUiFromService() {
        mHandler.post(new Runnable() {
            @Override
            public void run() {
                refreshAll();
            }
        });
    }

    private View buildMainView() {
        FrameLayout rootFrame = new FrameLayout(this);
        rootFrame.setClipChildren(false);
        rootFrame.setClipToPadding(false);

        ScrollView rootScroll = new ScrollView(this);
        rootScroll.setFillViewport(true);
        rootScroll.setVerticalScrollBarEnabled(false);

        GradientDrawable rootBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#080B12"), Color.parseColor("#0F172A"), Color.parseColor("#090D16")}
        );
        rootScroll.setBackground(rootBg);

        LinearLayout mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        mainCol.setPadding(dp(34), dp(30), dp(34), dp(32));
        mainCol.setClipChildren(false);
        mainCol.setClipToPadding(false);
        rootScroll.setClipChildren(false);
        rootScroll.setClipToPadding(false);
        rootScroll.addView(mainCol, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ================= TOP BAR =================
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setClipChildren(false);
        topBar.setClipToPadding(false);

        // Sitting Cat in Header with Santa Hat (cat_header_santa.png)
        ImageView headerCat = new ImageView(this);
        headerCat.setImageResource(R.drawable.cat_header_santa);
        headerCat.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams hCatLp = new LinearLayout.LayoutParams(dp(48), dp(68));
        hCatLp.rightMargin = dp(8);
        topBar.addView(headerCat, hCatLp);

        // Brand + Clock
        LinearLayout brandCol = new LinearLayout(this);
        brandCol.setOrientation(LinearLayout.VERTICAL);
        TextView brandTv = new TextView(this);
        brandTv.setText("FagotTv");
        brandTv.setTextColor(Color.WHITE);
        brandTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        brandTv.setTypeface(Typeface.DEFAULT_BOLD);
        brandCol.addView(brandTv);

        mClockTv = new TextView(this);
        mClockTv.setTextColor(Color.parseColor("#94A3B8"));
        mClockTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        brandCol.addView(mClockTv);

        LinearLayout.LayoutParams brandLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brandLp.rightMargin = dp(10);
        topBar.addView(brandCol, brandLp);

        // Spinning Sticker (stickers_uuid_0560c8e4-0856-4786-99c6-f19fa2478cec.png -> cat_spin.png)
        // GPU hardware layer rotation (1 rev / 4s) — zero redraw/layout overhead
        FrameLayout spinSlot = new FrameLayout(this);
        spinSlot.setClipChildren(false);
        spinSlot.setClipToPadding(false);

        mSpinStickerIv = new ImageView(this);
        mSpinStickerIv.setImageResource(R.drawable.cat_spin);
        mSpinStickerIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mSpinStickerIv.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        FrameLayout.LayoutParams spinIvLp = new FrameLayout.LayoutParams(dp(86), dp(48));
        spinIvLp.gravity = Gravity.CENTER;
        spinSlot.addView(mSpinStickerIv, spinIvLp);

        LinearLayout.LayoutParams spinSlotLp = new LinearLayout.LayoutParams(dp(88), dp(68));
        spinSlotLp.rightMargin = dp(10);
        topBar.addView(spinSlot, spinSlotLp);

        // Audeze Maxwell BT Status Pill in Top Bar
        LinearLayout audezePill = new LinearLayout(this);
        audezePill.setOrientation(LinearLayout.VERTICAL);
        audezePill.setPadding(dp(10), dp(6), dp(10), dp(6));
        mAudezePillBg = new GradientDrawable();
        mAudezePillBg.setCornerRadius(dp(12));
        mAudezePillBg.setColor(Color.parseColor("#1E293B"));
        mAudezePillBg.setStroke(dp(1), Color.parseColor("#334155"));
        audezePill.setBackground(mAudezePillBg);

        TextView audezeLabel = new TextView(this);
        audezeLabel.setText("🎧 Audeze");
        audezeLabel.setTextColor(Color.WHITE);
        audezeLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        audezeLabel.setTypeface(Typeface.DEFAULT_BOLD);
        audezeLabel.setSingleLine(true);
        audezeLabel.setEllipsize(TextUtils.TruncateAt.END);
        audezePill.addView(audezeLabel);

        mAudezeStatusTv = new TextView(this);
        mAudezeStatusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        audezePill.addView(mAudezeStatusTv);

        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pillLp.rightMargin = dp(8);
        topBar.addView(audezePill, pillLp);

        // Quick Top Buttons: [Połącz Audeze] [Rozłącz Audeze] [Menu BT] [Clean RAM] [Ustawienia]
        View btnConnectBt = createTopPillButton("🔗 Połącz BT", Color.parseColor("#059669"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mAudezeStatusTv.setText("Łączenie...");
                BluetoothHelper.connectAudeze(HomeActivity.this, new BluetoothHelper.StatusCallback() {
                    @Override
                    public void onComplete(boolean success, String message) {
                        showCatToast("🎧 " + message, R.drawable.cat_header);
                        mHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                updateHeaderStatus();
                            }
                        }, 900);
                    }
                });
            }
        });
        topBar.addView(btnConnectBt, topBtnLp());

        View btnDisconnectBt = createTopPillButton("🔌 Rozłącz BT", Color.parseColor("#D97706"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mAudezeStatusTv.setText("Rozłączanie...");
                BluetoothHelper.disconnectAudeze(HomeActivity.this, true, new BluetoothHelper.StatusCallback() {
                    @Override
                    public void onComplete(boolean success, String message) {
                        showCatToast("🔌 " + message, R.drawable.cat_header);
                        mHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                updateHeaderStatus();
                            }
                        }, 700);
                    }
                });
            }
        });
        topBar.addView(btnDisconnectBt, topBtnLp());

        View btnBtSidebar = createTopPillButton("📡 Menu BT", Color.parseColor("#2563EB"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                BluetoothHelper.openSystemBluetoothSidebar(HomeActivity.this);
            }
        });
        topBar.addView(btnBtSidebar, topBtnLp());

        // Clean RAM Button with cat_clean icon & live RAM text
        LinearLayout cleanBtn = new LinearLayout(this);
        cleanBtn.setOrientation(LinearLayout.HORIZONTAL);
        cleanBtn.setGravity(Gravity.CENTER_VERTICAL);
        cleanBtn.setPadding(dp(9), dp(8), dp(9), dp(8));
        cleanBtn.setFocusable(true);
        cleanBtn.setClickable(true);
        final GradientDrawable cleanBg = new GradientDrawable();
        cleanBg.setCornerRadius(dp(12));
        cleanBg.setColor(Color.parseColor("#1E293B"));
        cleanBg.setStroke(dp(1), Color.parseColor("#334155"));
        cleanBtn.setBackground(cleanBg);
        cleanBtn.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    cleanBg.setColor(Color.parseColor("#DC2626"));
                    cleanBg.setStroke(dp(2), Color.WHITE);
                    v.animate().scaleX(1.05f).scaleY(1.05f).setDuration(100).start();
                } else {
                    cleanBg.setColor(Color.parseColor("#1E293B"));
                    cleanBg.setStroke(dp(1), Color.parseColor("#334155"));
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start();
                }
            }
        });
        ImageView cleanCatIv = new ImageView(this);
        cleanCatIv.setImageResource(R.drawable.cat_clean);
        LinearLayout.LayoutParams ccLp = new LinearLayout.LayoutParams(dp(24), dp(30));
        ccLp.rightMargin = dp(6);
        cleanBtn.addView(cleanCatIv, ccLp);

        mRamBadgeTv = new TextView(this);
        mRamBadgeTv.setText("🧹 Clean RAM");
        mRamBadgeTv.setTextColor(Color.WHITE);
        mRamBadgeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        mRamBadgeTv.setTypeface(Typeface.DEFAULT_BOLD);
        cleanBtn.addView(mRamBadgeTv);
        cleanBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AppRepository.CleanResult res = AppRepository.cleanAllApps(HomeActivity.this);
                showCatToast("🧹 Zamknięto apki w tle (" + res.closedAppsCount + ") • Wolny RAM: " + res.freeRamMb + " MB", R.drawable.cat_clean);
                updateHeaderStatus();
            }
        });
        topBar.addView(cleanBtn, topBtnLp());

        // Settings button
        View settingsBtn = createTopPillButton("⚙️ Ustawienia", Color.parseColor("#475569"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent intent = new Intent(Settings.ACTION_SETTINGS);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                } catch (Throwable ignored) {}
            }
        });
        LinearLayout.LayoutParams lastBtnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        topBar.addView(settingsBtn, lastBtnLp);

        mainCol.addView(topBar);

        // ================= SECTION 1: KONTYNUUJ OGLĄDANIE (with cat_watch_next.png) =================
        LinearLayout cwHeader = new LinearLayout(this);
        cwHeader.setOrientation(LinearLayout.HORIZONTAL);
        cwHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams cwHeaderLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cwHeaderLp.topMargin = dp(18);
        cwHeaderLp.bottomMargin = dp(8);

        ImageView lazyCatIv = new ImageView(this);
        lazyCatIv.setImageResource(R.drawable.cat_watch_next);
        lazyCatIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams lcLp = new LinearLayout.LayoutParams(dp(46), dp(34));
        lcLp.rightMargin = dp(10);
        cwHeader.addView(lazyCatIv, lcLp);

        TextView cwTitle = new TextView(this);
        cwTitle.setText("Kontynuuj oglądanie");
        cwTitle.setTextColor(Color.parseColor("#E2E8F0"));
        cwTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        cwTitle.setTypeface(Typeface.DEFAULT_BOLD);
        cwHeader.addView(cwTitle);

        TextView cwHint = new TextView(this);
        cwHint.setText("  •  ostatnio włączone aplikacje i kanały");
        cwHint.setTextColor(Color.parseColor("#64748B"));
        cwHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        cwHeader.addView(cwHint);

        mainCol.addView(cwHeader, cwHeaderLp);

        HorizontalScrollView cwScroll = new HorizontalScrollView(this);
        cwScroll.setHorizontalScrollBarEnabled(false);
        cwScroll.setClipChildren(false);
        cwScroll.setClipToPadding(false);

        mContinueRow = new LinearLayout(this);
        mContinueRow.setOrientation(LinearLayout.HORIZONTAL);
        mContinueRow.setClipChildren(false);
        mContinueRow.setClipToPadding(false);
        mContinueRow.setPadding(dp(4), dp(6), dp(4), dp(10));
        cwScroll.addView(mContinueRow);
        mainCol.addView(cwScroll);

        // ================= SECTION 2: TWOJE APLIKACJE (MAIN GRID) =================
        LinearLayout appsHeader = new LinearLayout(this);
        appsHeader.setOrientation(LinearLayout.HORIZONTAL);
        appsHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ahLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ahLp.topMargin = dp(10);
        ahLp.bottomMargin = dp(8);

        TextView appsTitle = new TextView(this);
        appsTitle.setText("Twoje aplikacje");
        appsTitle.setTextColor(Color.parseColor("#E2E8F0"));
        appsTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        appsTitle.setTypeface(Typeface.DEFAULT_BOLD);
        appsHeader.addView(appsTitle);

        TextView appsHint = new TextView(this);
        appsHint.setText("  •  Przytrzymaj OK lub kliknij MENU aby zmienić kolejność / ukryć  •  Przycisk APPS na pilocie = szybkie menu");
        appsHint.setTextColor(Color.parseColor("#64748B"));
        appsHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        appsHeader.addView(appsHint);

        mainCol.addView(appsHeader, ahLp);

        mAppsGrid = new GridLayout(this);
        mAppsGrid.setColumnCount(4);
        mAppsGrid.setClipChildren(false);
        mAppsGrid.setClipToPadding(false);
        mainCol.addView(mAppsGrid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        rootFrame.addView(rootScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Christmas garland, twinkling fairy lights, baubles & gentle snowfall overlay
        mChristmasDecorView = new ChristmasDecorView(this);
        rootFrame.addView(mChristmasDecorView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        return rootFrame;
    }

    private LinearLayout.LayoutParams topBtnLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(6);
        return lp;
    }

    private View createTopPillButton(String text, final int focusColor, View.OnClickListener listener) {
        final TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(9), dp(9), dp(9), dp(9));
        tv.setFocusable(true);
        tv.setClickable(true);

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(Color.parseColor("#1E293B"));
        bg.setStroke(dp(1), Color.parseColor("#334155"));
        tv.setBackground(bg);

        tv.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    bg.setColor(focusColor);
                    bg.setStroke(dp(2), Color.WHITE);
                    v.animate().scaleX(1.06f).scaleY(1.06f).setDuration(100).start();
                } else {
                    bg.setColor(Color.parseColor("#1E293B"));
                    bg.setStroke(dp(1), Color.parseColor("#334155"));
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100).start();
                }
            }
        });
        tv.setOnClickListener(listener);
        return tv;
    }

    private void refreshAll() {
        updateHeaderStatus();
        populateContinueWatching();
        populateAppsGrid();
    }

    private void updateHeaderStatus() {
        if (mClockTv != null) {
            SimpleDateFormat sdf = new SimpleDateFormat("HH:mm  •  EEEE, d MMM", new Locale("pl", "PL"));
            mClockTv.setText(sdf.format(new Date()));
        }
        if (mRamBadgeTv != null) {
            long freeMb = AppRepository.getFreeRamMb(this);
            mRamBadgeTv.setText("Clean " + freeMb + " MB");
        }
        if (mAudezeStatusTv != null && mAudezePillBg != null) {
            boolean connected = BluetoothHelper.isAudezeConnected(this);
            boolean blocked = BluetoothHelper.isAutoConnectBlocked(this);
            int bat = BluetoothHelper.getAudezeBatteryLevel();
            String batInfo = (bat >= 0 && bat <= 100) ? (" • Bateria " + bat + "%") : "";
            if (connected) {
                mAudezeStatusTv.setText("POŁĄCZONO" + batInfo);
                mAudezeStatusTv.setTextColor(Color.parseColor("#34D399"));
                mAudezePillBg.setColor(Color.parseColor("#1410B981"));
                mAudezePillBg.setStroke(dp(1), Color.parseColor("#10B981"));
            } else {
                mAudezeStatusTv.setText(blocked ? "ROZŁĄCZONO (Auto-start WYŁ)" : "ROZŁĄCZONO");
                mAudezeStatusTv.setTextColor(Color.parseColor("#FBBF24"));
                mAudezePillBg.setColor(Color.parseColor("#1E293B"));
                mAudezePillBg.setStroke(dp(1), Color.parseColor("#334155"));
            }
        }
    }

    private void populateContinueWatching() {
        if (mContinueRow == null) return;
        mContinueRow.removeAllViews();

        List<AppRepository.ContinueWatchingItem> items = AppRepository.getContinueWatchingItems(this);
        for (final AppRepository.ContinueWatchingItem item : items) {
            View card = createContinueWatchingCard(item);
            mContinueRow.addView(card);
        }
    }

    private View createContinueWatchingCard(final AppRepository.ContinueWatchingItem item) {
        final FrameLayout card = new FrameLayout(this);
        card.setFocusable(true);
        card.setClickable(true);
        card.setClipChildren(false);

        final GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor("#172033"), Color.parseColor("#1E293B")}
        );
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(2), Color.parseColor("#26354D"));
        card.setBackground(bg);

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.HORIZONTAL);
        inner.setGravity(Gravity.CENTER_VERTICAL);
        inner.setPadding(dp(14), dp(10), dp(14), dp(10));

        ImageView bannerIv = new ImageView(this);
        bannerIv.setImageDrawable(item.bannerOrIcon);
        bannerIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(dp(96), dp(54));
        bLp.rightMargin = dp(12);
        inner.addView(bannerIv, bLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(dp(165), ViewGroup.LayoutParams.WRAP_CONTENT);

        TextView badgeTv = new TextView(this);
        badgeTv.setText("▶ WZNÓW • " + item.appLabel.toUpperCase());
        badgeTv.setTextColor(Color.parseColor("#38BDF8"));
        badgeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        badgeTv.setTypeface(Typeface.DEFAULT_BOLD);
        badgeTv.setSingleLine(true);
        textCol.addView(badgeTv);

        TextView titleTv = new TextView(this);
        titleTv.setText(item.title);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleTv);

        TextView subTv = new TextView(this);
        subTv.setText(item.subtitle);
        subTv.setTextColor(Color.parseColor("#94A3B8"));
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(subTv);

        inner.addView(textCol, tcLp);
        card.addView(inner);

        // Hover cat in bottom-right corner (stickers_uuid_b69a9aef-fdd2-4a00-b85c-1ab4d15177af.png)
        final ImageView hoverCat = new ImageView(this);
        hoverCat.setImageResource(R.drawable.cat_hover);
        hoverCat.setScaleType(ImageView.ScaleType.FIT_END);
        hoverCat.setVisibility(View.GONE);
        FrameLayout.LayoutParams hcLp = new FrameLayout.LayoutParams(dp(64), dp(42));
        hcLp.gravity = Gravity.BOTTOM | Gravity.END;
        hcLp.rightMargin = dp(4);
        hcLp.bottomMargin = dp(2);
        card.addView(hoverCat, hcLp);

        // Click cat overlay (stickers_uuid_5e036482-de3c-4514-9029-70db3ed82368.png)
        final FrameLayout clickCatOverlay = createClickCatOverlay(dp(16));
        card.addView(clickCatOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    bg.setStroke(dp(3), Color.parseColor("#38BDF8"));
                    bg.setColors(new int[]{Color.parseColor("#1E2D4A"), Color.parseColor("#253759")});
                    hoverCat.setVisibility(View.VISIBLE);
                    v.animate().scaleX(1.04f).scaleY(1.04f).setDuration(110).start();
                } else {
                    bg.setStroke(dp(2), Color.parseColor("#26354D"));
                    bg.setColors(new int[]{Color.parseColor("#172033"), Color.parseColor("#1E293B")});
                    hoverCat.setVisibility(View.GONE);
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(110).start();
                }
            }
        });

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clickCatOverlay.setVisibility(View.VISIBLE);
                // Launch app immediately on next UI frame (no artificial waiting)
                mHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        if (item.customIntent != null) {
                            try {
                                AppRepository.recordAppLaunched(HomeActivity.this, item.packageName);
                                startActivity(item.customIntent);
                                return;
                            } catch (Throwable ignored) {}
                        }
                        AppRepository.launchApp(HomeActivity.this, item.packageName);
                    }
                }, 25);
                // Keep tile transformed into Fagot for 2 seconds during app startup transition
                mHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        clickCatOverlay.setVisibility(View.GONE);
                    }
                }, 2000);
            }
        });

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(dp(300), dp(78));
        cardLp.rightMargin = dp(14);
        card.setLayoutParams(cardLp);
        return card;
    }

    private void populateAppsGrid() {
        if (mAppsGrid == null) return;
        String prevFocusedPkg = mFocusedAppPkg;
        mAppsGrid.removeAllViews();

        List<AppRepository.AppItem> homeApps = AppRepository.getHomeApps(this);
        View viewToFocus = null;

        for (int i = 0; i < homeApps.size(); i++) {
            final AppRepository.AppItem app = homeApps.get(i);
            View tile = createAppTile(app, i);
            mAppsGrid.addView(tile);
            if (prevFocusedPkg != null && prevFocusedPkg.equals(app.packageName)) {
                viewToFocus = tile;
            } else if (viewToFocus == null && i == 0) {
                viewToFocus = tile;
            }
        }

        // Add "+ Dodaj / Zarządzaj apkami" tile at the end of grid
        View manageTile = createManageAppsTile(homeApps.size());
        mAppsGrid.addView(manageTile);

        if (viewToFocus != null && getCurrentFocus() == null) {
            final View target = viewToFocus;
            mHandler.post(new Runnable() {
                @Override
                public void run() {
                    target.requestFocus();
                }
            });
        }
    }

    private View createAppTile(final AppRepository.AppItem app, int index) {
        final FrameLayout tile = new FrameLayout(this);
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setClipChildren(false);

        final int[] baseGradient = getAppBrandGradient(app.packageName);
        final GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                baseGradient
        );
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(2), Color.parseColor("#2A364F"));
        tile.setBackground(bg);

        // App Banner or Icon + Label
        LinearLayout contentCol = new LinearLayout(this);
        contentCol.setOrientation(LinearLayout.VERTICAL);
        contentCol.setGravity(Gravity.CENTER);
        contentCol.setPadding(dp(12), dp(10), dp(12), dp(8));

        ImageView appIv = new ImageView(this);
        if (app.banner != null) {
            appIv.setImageDrawable(app.banner);
            appIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(156), dp(66));
            contentCol.addView(appIv, ivLp);
        } else {
            appIv.setImageDrawable(app.icon);
            appIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(60), dp(60));
            contentCol.addView(appIv, ivLp);
        }

        TextView labelTv = new TextView(this);
        labelTv.setText(app.label);
        labelTv.setTextColor(Color.WHITE);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        labelTv.setTypeface(Typeface.DEFAULT_BOLD);
        labelTv.setSingleLine(true);
        labelTv.setEllipsize(TextUtils.TruncateAt.END);
        labelTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lblLp.topMargin = dp(6);
        contentCol.addView(labelTv, lblLp);

        tile.addView(contentCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 1. HOVER CAT IN BOTTOM-RIGHT CORNER (stickers_uuid_b69a9aef-fdd2-4a00-b85c-1ab4d15177af.png)
        final ImageView hoverCatIv = new ImageView(this);
        hoverCatIv.setImageResource(R.drawable.cat_hover);
        hoverCatIv.setScaleType(ImageView.ScaleType.FIT_END);
        hoverCatIv.setVisibility(View.GONE);
        FrameLayout.LayoutParams hoverLp = new FrameLayout.LayoutParams(dp(78), dp(50));
        hoverLp.gravity = Gravity.BOTTOM | Gravity.END;
        hoverLp.rightMargin = dp(4);
        hoverLp.bottomMargin = dp(2);
        tile.addView(hoverCatIv, hoverLp);

        // 2. CLICK CAT OVERLAY FOR 120ms BEFORE LAUNCH (stickers_uuid_5e036482-de3c-4514-9029-70db3ed82368.png)
        final FrameLayout clickCatOverlay = createClickCatOverlay(dp(18));
        tile.addView(clickCatOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tile.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    mFocusedAppPkg = app.packageName;
                    bg.setStroke(dp(3), Color.parseColor("#38BDF8"));
                    hoverCatIv.setVisibility(View.VISIBLE);
                    hoverCatIv.setTranslationY(dp(10));
                    hoverCatIv.animate().translationY(0f).setDuration(110).start();
                    v.animate().scaleX(1.06f).scaleY(1.06f).setDuration(110).start();
                    v.setElevation(dp(10));
                } else {
                    if (app.packageName.equals(mFocusedAppPkg)) {
                        mFocusedAppPkg = null;
                    }
                    bg.setStroke(dp(2), Color.parseColor("#2A364F"));
                    hoverCatIv.setVisibility(View.GONE);
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(110).start();
                    v.setElevation(0f);
                }
            }
        });

        tile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clickCatOverlay.setVisibility(View.VISIBLE);
                // Launch app immediately on next UI frame while tile stays transformed into Fagot for 2s
                mHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        AppRepository.launchApp(HomeActivity.this, app.packageName);
                    }
                }, 25);
                mHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        clickCatOverlay.setVisibility(View.GONE);
                    }
                }, 2000);
            }
        });

        tile.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                showAppOptionsDialog(app.packageName);
                return true;
            }
        });

        GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
        glp.width = dp(208);
        glp.height = dp(112);
        glp.setMargins(dp(7), dp(7), dp(7), dp(7));
        tile.setLayoutParams(glp);
        return tile;
    }

    private FrameLayout createClickCatOverlay(int cornerRadiusPx) {
        FrameLayout overlay = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#F50F172A"), Color.parseColor("#F51E1B4B")}
        );
        bg.setCornerRadius(cornerRadiusPx);
        bg.setStroke(dp(3), Color.parseColor("#F59E0B"));
        overlay.setBackground(bg);

        ImageView clickCatIv = new ImageView(this);
        clickCatIv.setImageResource(R.drawable.cat_click);
        clickCatIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        ivLp.setMargins(dp(6), dp(4), dp(6), dp(4));
        overlay.addView(clickCatIv, ivLp);
        overlay.setVisibility(View.GONE);
        return overlay;
    }

    private View createManageAppsTile(int index) {
        final FrameLayout tile = new FrameLayout(this);
        tile.setFocusable(true);
        tile.setClickable(true);

        final GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#131B2E"), Color.parseColor("#1E293B")}
        );
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(2), Color.parseColor("#334155"));
        tile.setBackground(bg);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));

        ImageView catIv = new ImageView(this);
        catIv.setImageResource(R.drawable.cat_overlay);
        catIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(dp(44), dp(54));
        cLp.rightMargin = dp(10);
        row.addView(catIv, cLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView t1 = new TextView(this);
        t1.setText("➕ Dodaj / Ukryj");
        t1.setTextColor(Color.WHITE);
        t1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        t1.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(t1);

        TextView t2 = new TextView(this);
        t2.setText("Kolejność i aplikacje");
        t2.setTextColor(Color.parseColor("#94A3B8"));
        t2.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        textCol.addView(t2);

        row.addView(textCol);
        tile.addView(row, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tile.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) {
                    bg.setStroke(dp(3), Color.parseColor("#A855F7"));
                    v.animate().scaleX(1.06f).scaleY(1.06f).setDuration(110).start();
                } else {
                    bg.setStroke(dp(2), Color.parseColor("#334155"));
                    v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(110).start();
                }
            }
        });

        tile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showManageAllAppsDialog();
            }
        });

        GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
        glp.width = dp(208);
        glp.height = dp(112);
        glp.setMargins(dp(7), dp(7), dp(7), dp(7));
        tile.setLayoutParams(glp);
        return tile;
    }

    private void showAppOptionsDialog(final String pkg) {
        final AppRepository.AppItem item = AppRepository.getAllLaunchableApps(this).get(pkg);
        if (item == null) return;

        final String[] options = new String[]{
                "⬅️  Przesuń w lewo (wcześniej na liście)",
                "➡️  Przesuń w prawo (później na liście)",
                "👁️  Ukryj aplikację z ekranu głównego",
                "🛑  Wymuś zamknięcie aplikacji w tle",
                "➕  Zarządzaj wszystkimi aplikacjami (Dodaj / Pokaż ukryte)"
        };

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Opcje: " + item.label)
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            AppRepository.moveAppInOrder(HomeActivity.this, pkg, -1);
                            mFocusedAppPkg = pkg;
                            populateAppsGrid();
                        } else if (which == 1) {
                            AppRepository.moveAppInOrder(HomeActivity.this, pkg, 1);
                            mFocusedAppPkg = pkg;
                            populateAppsGrid();
                        } else if (which == 2) {
                            AppRepository.setPackageHidden(HomeActivity.this, pkg, true);
                            showCatToast("Ukryto: " + item.label + " (możesz przywrócić w 'Dodaj / Ukryj')", R.drawable.cat_header);
                            populateAppsGrid();
                        } else if (which == 3) {
                            AppRepository.killSingleApp(HomeActivity.this, pkg);
                            showCatToast("Zamknięto w tle: " + item.label, R.drawable.cat_clean);
                            updateHeaderStatus();
                        } else if (which == 4) {
                            showManageAllAppsDialog();
                        }
                    }
                })
                .show();
    }

    private void showManageAllAppsDialog() {
        final List<AppRepository.AppItem> allApps = AppRepository.getAllAppsForEditor(this);
        String[] labels = new String[allApps.size() + 1];
        for (int i = 0; i < allApps.size(); i++) {
            AppRepository.AppItem a = allApps.get(i);
            labels[i] = (a.isHidden ? "⬜ [Ukryta]  " : "✅ [Na ekranie]  ") + a.label;
        }
        labels[allApps.size()] = "🛍️  Otwórz Sklep Google Play (zainstaluj nowe aplikacje)";

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Dodaj lub ukryj aplikacje na ekranie głównym")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == allApps.size()) {
                            AppRepository.launchApp(HomeActivity.this, "com.android.vending");
                            return;
                        }
                        AppRepository.AppItem chosen = allApps.get(which);
                        boolean newHidden = !chosen.isHidden;
                        AppRepository.setPackageHidden(HomeActivity.this, chosen.packageName, newHidden);
                        populateAppsGrid();
                        showManageAllAppsDialog();
                    }
                })
                .setNegativeButton("Gotowe", null)
                .show();
    }

    private int[] getAppBrandGradient(String pkg) {
        if ("ar.tvplayer.tv".equals(pkg)) {
            return new int[]{Color.parseColor("#0F2942"), Color.parseColor("#1D4ED8")}; // TiviMate Blue
        } else if ("com.google.android.youtube.tv".equals(pkg) || "com.google.android.youtube.tvmusic".equals(pkg)) {
            return new int[]{Color.parseColor("#3B0D11"), Color.parseColor("#7F1D1D")}; // YouTube Dark Red
        } else if ("com.netflix.ninja".equals(pkg)) {
            return new int[]{Color.parseColor("#18090A"), Color.parseColor("#450A0A")}; // Netflix Obsidian Red
        } else if ("com.wbd.stream".equals(pkg)) {
            return new int[]{Color.parseColor("#17153B"), Color.parseColor("#2E236C")}; // HBO Max Deep Purple
        } else if ("com.canal.android.canal".equals(pkg)) {
            return new int[]{Color.parseColor("#111827"), Color.parseColor("#1F2937")}; // Canal+ Black/Slate
        } else if ("com.disney.disneyplus".equals(pkg)) {
            return new int[]{Color.parseColor("#0C1938"), Color.parseColor("#1E3A8A")}; // Disney+ Royal Blue
        } else if ("com.amazon.amazonvideo.livingroom".equals(pkg)) {
            return new int[]{Color.parseColor("#0B253A"), Color.parseColor("#0369A1")}; // Prime Cyan-Blue
        } else if ("pl.tvn.player.tv".equals(pkg)) {
            return new int[]{Color.parseColor("#132A2E"), Color.parseColor("#0F766E")}; // Player Teal
        } else if ("com.tvp.vodtv.tv".equals(pkg)) {
            return new int[]{Color.parseColor("#172554"), Color.parseColor("#1E40AF")}; // TVP VOD Navy
        } else if ("com.android.vending".equals(pkg)) {
            return new int[]{Color.parseColor("#0F2922"), Color.parseColor("#047857")}; // Play Store Emerald
        }
        return new int[]{Color.parseColor("#161F30"), Color.parseColor("#1E293B")};
    }

    private void showCatToast(String message, int catRes) {
        KotAccessibilityService svc = KotAccessibilityService.getInstance();
        if (svc != null) {
            svc.showFloatingToast(message, catRes);
        } else {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }
}
