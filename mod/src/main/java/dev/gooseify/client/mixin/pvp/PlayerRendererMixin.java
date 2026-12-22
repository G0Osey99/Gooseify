package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.hypixel.HypixelMods;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.PlayerRenderer;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.model.Model;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerRenderer.class)
public abstract class PlayerRendererMixin extends LivingEntityRenderer<ClientPlayerEntity> {
    /** How high one line of a nametag is, as Minecraft works it out for the score under a name. */
    private static final float GOOSEIFY$LINE = 9 * 1.15f * 0.02666667f;

    protected PlayerRendererMixin(EntityRenderDispatcher dispatcher, Model model, float shadow) {
        super(dispatcher, model, shadow);
    }

    /** The name itself, which only gets here when Minecraft would show it to this player. */
    @WrapOperation(method = "renderNameTag(Lnet/minecraft/client/entity/living/player/ClientPlayerEntity;DDDLjava/lang/String;FD)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/LivingEntityRenderer;renderNameTag(Lnet/minecraft/entity/Entity;DDDLjava/lang/String;FD)V"))
    private void gooseify$stats(PlayerRenderer renderer, net.minecraft.entity.Entity entity, double x, double y, double z, String name, float scale, double distance, Operation<Void> original) {
        original.call(renderer, entity, x, y, z, name, scale, distance);
        String line = HypixelMods.NAMETAGS.line(entity.getName());
        if (!line.isEmpty()) renderNameTag((ClientPlayerEntity) entity, line, x, y + GOOSEIFY$LINE, z, 64);
    }
}
