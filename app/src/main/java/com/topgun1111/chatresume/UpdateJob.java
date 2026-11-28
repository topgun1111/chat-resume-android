package com.topgun1111.chatresume;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.util.concurrent.Executors;

final class UpdateJob {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final java.util.concurrent.Executor EXECUTOR = Executors.newSingleThreadExecutor();
    private static final java.util.Set<Runnable> OBSERVERS = new java.util.LinkedHashSet<>();
    static UpdateClient.Plan plan;
    static String status;
    static File apk;
    static boolean busy;
    static boolean patchFailed;

    static void observe(Runnable listener) {
        OBSERVERS.add(listener);
        listener.run();
    }

    static void removeObserver(Runnable listener) {
        OBSERVERS.remove(listener);
    }

    static void check(Context context) {
        if (busy) return;
        busy = true;
        apk = null;
        plan = null;
        patchFailed = false;
        status = "Checking GitHub Releases…";
        notifyChange();
        EXECUTOR.execute(() -> {
            try {
                UpdateClient.Plan result = UpdateClient.check(context);
                MAIN.post(() -> {
                    plan = result;
                    finish(result == null ? "You're up to date." : "Available " + result.version());
                });
            } catch (Exception exception) {
                MAIN.post(() -> finish("Couldn't check for updates. Try again or open GitHub Releases."));
            }
        });
    }

    static void download(Context context, boolean partial) {
        UpdateClient.Plan selected = plan;
        if (busy || selected == null) return;
        busy = true;
        status = partial ? "Downloading and applying patch…" : "Downloading the full APK…";
        notifyChange();
        EXECUTOR.execute(() -> {
            try {
                File result = UpdateClient.download(context, selected, partial);
                MAIN.post(() -> {
                    apk = result;
                    finish("Verified and ready to install.");
                });
            } catch (Exception exception) {
                MAIN.post(() -> {
                    patchFailed = partial;
                    finish(partial ? "Partial update failed. You can download the full APK."
                        : "Couldn't prepare the APK. Try again.");
                });
            }
        });
    }

    private static void finish(String message) {
        status = message;
        busy = false;
        notifyChange();
    }

    private static void notifyChange() {
        for (Runnable listener : OBSERVERS) listener.run();
    }
}
