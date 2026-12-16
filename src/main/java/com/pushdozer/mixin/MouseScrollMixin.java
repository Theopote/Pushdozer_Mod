package com.pushdozer.mixin;

import com.pushdozer.client.QuickScrollAdjuster;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts mouse scroll events when modifier keys (Ctrl/Alt) are held with the Pushdozer tool
 * so brush size and operation distance can be adjusted smoothly without scrolling the hotbar.
 */
@Mixin(Mouse.class)
public class MouseScrollMixin {
    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private void pushdozer$onMouseScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (QuickScrollAdjuster.handleMouseScroll(vertical)) {
            ci.cancel();
        }
    }
}
