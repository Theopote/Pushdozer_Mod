package com.pushdozer.client;

/**
 * Client-side cache of the active player's undo/redo stack depth for HUD display.
 */
public final class UndoStatusClientState {
    private static int undoCount = 0;
    private static int redoCount = 0;
    private static int maxSteps = 30;

    private UndoStatusClientState() {
    }

    public static void update(int undo, int redo, int max) {
        undoCount = Math.max(0, undo);
        redoCount = Math.max(0, redo);
        maxSteps = Math.max(1, max);
    }

    public static void clear() {
        undoCount = 0;
        redoCount = 0;
        maxSteps = 30;
    }

    public static int getUndoCount() {
        return undoCount;
    }

    public static int getRedoCount() {
        return redoCount;
    }

    public static int getMaxSteps() {
        return maxSteps;
    }
}
