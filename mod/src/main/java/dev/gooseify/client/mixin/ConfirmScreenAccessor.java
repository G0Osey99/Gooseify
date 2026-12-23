package dev.gooseify.client.mixin;

import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.ConfirmationListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ConfirmScreen.class)
public interface ConfirmScreenAccessor {
    @Accessor("listener")
    ConfirmationListener gooseify$listener();

    @Accessor("title")
    String gooseify$title();

    @Accessor("description")
    String gooseify$description();

    @Accessor("confirmText")
    String gooseify$confirmText();

    @Accessor("abortText")
    String gooseify$abortText();

    @Accessor("id")
    int gooseify$id();
}
