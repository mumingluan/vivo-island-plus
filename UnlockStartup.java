package com.axuan.vivoislandplus;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.UserManager;

/** Start expensive work once, after the initial keyguard dismissal. */
final class UnlockStartup extends BroadcastReceiver {
    private static final long SETTLE_MS = 1500;
    private final Context context;
    private final Handler worker;
    private final Runnable start;
    private final Runnable settle = this::finish;

    private UnlockStartup(Context context, Handler worker, Runnable start) {
        this.context = context;
        this.worker = worker;
        this.start = start;
    }

    static void schedule(Context context, Handler worker, Runnable start) {
        UnlockStartup gate = new UnlockStartup(context, worker, start);
        worker.post(gate::register);
    }

    private void register() {
        IntentFilter events = new IntentFilter(Intent.ACTION_USER_UNLOCKED);
        events.addAction(Intent.ACTION_USER_PRESENT);
        events.addAction(Intent.ACTION_SCREEN_ON);
        context.registerReceiver(this, events, null, worker, Context.RECEIVER_EXPORTED);
        check();
    }

    @Override public void onReceive(Context context, Intent intent) { check(); }

    private boolean unlocked() {
        UserManager user = context.getSystemService(UserManager.class);
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        return user != null && user.isUserUnlocked() && keyguard != null && !keyguard.isKeyguardLocked();
    }

    private void check() {
        if (unlocked() && !worker.hasCallbacks(settle)) worker.postDelayed(settle, SETTLE_MS);
    }

    private void finish() {
        if (!unlocked()) return;
        context.unregisterReceiver(this);
        start.run();
    }
}
