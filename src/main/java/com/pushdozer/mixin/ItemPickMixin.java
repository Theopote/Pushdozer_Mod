package com.pushdozer.mixin;

import com.pushdozer.client.ClientEyedropper;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts middle-click block picking when holding Pushdozer to act as a
 * material and elevation eyedropper.
 */
@Mixin(MinecraftClient.class)
public class ItemPickMixin {
    @Inject(method = "doItemPick", at = @At("HEAD"), cancellable = true)
    private void pushdozer$onDoItemPick(CallbackInfo ci) {
        if (ClientEyedropper.handleMiddleClick()) {
            ci.cancel();
        }
    }
}
