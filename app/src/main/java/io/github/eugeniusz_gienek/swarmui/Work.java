package io.github.eugeniusz_gienek.swarmui;

import android.os.Handler;
import android.os.Looper;

import io.github.eugeniusz_gienek.swarmui.net.Trouble;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Does things in the background and comes back to the screen with the result. */
final class Work {
    static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService POOL = Executors.newCachedThreadPool(run -> new Thread(run, "work"));

    private Work() {
    }

    static <T> void run(Callable<T> what, Consumer<T> then, Consumer<Trouble> otherwise) {
        POOL.execute(() -> {
            try {
                T result = what.call();
                MAIN.post(() -> then.accept(result));
            } catch (Exception e) {
                Trouble trouble = Trouble.from(e, null);
                MAIN.post(() -> otherwise.accept(trouble));
            }
        });
    }

    static void quietly(Runnable what) {
        POOL.execute(what);
    }
}
