package dev.gooseify.client.mixin;

import net.minecraft.client.gui.ToastGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ToastGui.class)
public interface ToastGuiAccessor {
    /** 0 when none is showing. */
    @Accessor
    long getStartTime();
}
