package com.pushdozer.operations;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * True next-tick work queue for terrain apply / post-process batches (PD-16).
 * {@link MinecraftServer#execute} runs immediately when invoked on the server thread,
 * which collapsed "per tick" budgets into a single tick.
 */
public final class MainThreadScheduler {
    private static final Logger LOGGER = LoggerFactory.getLogger("pushdozer");
    private static final ConcurrentLinkedQueue<Runnable> NEXT_TICK = new ConcurrentLinkedQueue<>();
    private static boolean registered;

    private MainThreadScheduler() {
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        ServerTickEvents.END_SERVER_TICK.register(MainThreadScheduler::onEndServerTick);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> clear());
        registered = true;
    }

    /** Drop pending work on server stop so tasks cannot run against a new session (R2-05). */
    public static void clear() {
        NEXT_TICK.clear();
    }

    /**
     * Queue work for the next server tick end. Safe to call from the server thread.
     */
    public static void runNextTick(Runnable task) {
        if (task == null) {
            return;
        }
        NEXT_TICK.offer(task);
    }

    private static void onEndServerTick(MinecraftServer server) {
        drainQueuedTasks();
    }

    /**
     * Drain only tasks that were already queued when this call started, so a task that
     * re-queues itself waits until the following tick.
     */
    public static void drainQueuedTasks() {
        if (NEXT_TICK.isEmpty()) {
            return;
        }
        List<Runnable> batch = new ArrayList<>(NEXT_TICK.size());
        Runnable task;
        while ((task = NEXT_TICK.poll()) != null) {
            batch.add(task);
        }
        for (Runnable runnable : batch) {
            try {
                runnable.run();
            } catch (RuntimeException e) {
                LOGGER.error("Next-tick terrain task failed", e);
            }
        }
    }

    /** Test hook: drop pending work without running it. */
    public static void clearForTest() {
        clear();
    }

    public static int pendingCountForTest() {
        return NEXT_TICK.size();
    }
}
