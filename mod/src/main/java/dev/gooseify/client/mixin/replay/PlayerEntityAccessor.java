package dev.gooseify.client.mixin.replay;

import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PlayerEntity.class)
public interface PlayerEntityAccessor {
    @Accessor("itemInUse")
    ItemStack gooseify$itemInUse();

    @Accessor("itemInUse")
    void gooseify$itemInUse(ItemStack item);

    @Accessor("itemUseTimer")
    int gooseify$itemUseTimer();

    @Accessor("itemUseTimer")
    void gooseify$itemUseTimer(int ticks);
}
