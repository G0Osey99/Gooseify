package dev.gooseify.client.mixin.replay;

import net.minecraft.client.gui.GameGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GameGui.class)
public interface GameGuiAccessor {
    /** What chat lines get older by. */
    @Accessor("ticks")
    void gooseify$ticks(int ticks);
}
