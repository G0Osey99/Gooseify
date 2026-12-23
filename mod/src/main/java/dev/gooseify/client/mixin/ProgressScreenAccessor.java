package dev.gooseify.client.mixin;

import net.minecraft.client.gui.screen.ProgressScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ProgressScreen.class)
public interface ProgressScreenAccessor {
    @Accessor("title")
    String gooseify$title();

    @Accessor("progress")
    int gooseify$progress();

    @Accessor("done")
    boolean gooseify$done();
}
