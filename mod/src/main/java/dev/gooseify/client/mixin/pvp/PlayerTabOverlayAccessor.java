package dev.gooseify.client.mixin.pvp;

import com.google.common.collect.Ordering;
import net.minecraft.client.gui.overlay.PlayerTabOverlay;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PlayerTabOverlay.class)
public interface PlayerTabOverlayAccessor {
    @Accessor("PLAYER_ORDERING")
    static Ordering<PlayerInfo> gooseify$ordering() {
        throw new AssertionError();
    }

    /** Null if the server set none. */
    @Accessor("header")
    Text gooseify$getHeader();

    @Accessor("footer")
    Text gooseify$getFooter();
}
