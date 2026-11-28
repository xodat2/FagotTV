package pl.mibox.kottv;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context context, Intent intent) {
        BluetoothHelper.initProxies(context);
        if (BluetoothHelper.isAutoConnectBlocked(context)) {
            BluetoothHelper.disconnectAudeze(context, true, null);
        }
        if (intent != null && Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            try {
                Intent home = new Intent(context, HomeActivity.class);
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(home);
            } catch (Throwable ignored) {}

            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
                        if (am != null) {
                            am.killBackgroundProcesses("com.google.android.apps.tv.launcherx");
                        }
                    } catch (Throwable ignored) {}
                }
            }, 2500);
        }
    }
}
