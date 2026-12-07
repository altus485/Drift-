package app.vaayana;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restarts the guard after the phone reboots or Vaayana is updated. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        GuardService.startIfReady(context);
    }
}
