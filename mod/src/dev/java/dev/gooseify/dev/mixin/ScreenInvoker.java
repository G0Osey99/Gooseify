package dev.gooseify.dev.mixin;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Mixin(Screen.class)
public interface ScreenInvoker {
    @Accessor("buttons")
    List<ButtonWidget> dev$buttons();

    @Invoker("keyPressed")
    void dev$keyPressed(char typed, int key);

    @Invoker("mouseClicked")
    void dev$mouseClicked(int x, int y, int button);

    @Invoker("handleClickEvent")
    boolean dev$handleClickEvent(Text text);

    @Invoker("mouseReleased")
    void dev$mouseReleased(int x, int y, int button);
}
