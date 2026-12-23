package dev.gooseify.dev.mixin;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Screen.class)
public interface ScreenInvoker {
    @Invoker("keyPressed")
    void dev$keyPressed(char typed, int key);

    @Invoker("mouseClicked")
    void dev$mouseClicked(int x, int y, int button);

    @Invoker("handleClickEvent")
    boolean dev$handleClickEvent(Text text);

    @Invoker("mouseReleased")
    void dev$mouseReleased(int x, int y, int button);
}
