package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.authlib.GameProfile;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.resource.skin.DefaultSkinUtils;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Every player's skin comes from here, in the world and in the player list. */
@Mixin(PlayerInfo.class)
public class PlayerInfoMixin {
    @Shadow
    @Final
    private GameProfile profile;

    @ModifyReturnValue(method = "getSkinTexture", at = @At("RETURN"))
    private Identifier gooseify$skin(Identifier skin) {
        return PvpMods.NICK_HIDER.hidesSkin(profile.getId()) ? DefaultSkinUtils.getDefaultSkin() : skin;
    }

    @ModifyReturnValue(method = "getModelType", at = @At("RETURN"))
    private String gooseify$arms(String type) {
        return PvpMods.NICK_HIDER.hidesSkin(profile.getId()) ? "default" : type;
    }

    @ModifyReturnValue(method = "getCapeTexture", at = @At("RETURN"))
    private Identifier gooseify$cape(Identifier cape) {
        return PvpMods.NICK_HIDER.hidesSkin(profile.getId()) ? null : cape;
    }
}
