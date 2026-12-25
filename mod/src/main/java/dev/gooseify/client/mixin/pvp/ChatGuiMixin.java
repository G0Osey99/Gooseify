package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.gooseify.client.module.pvp.Chat;
import dev.gooseify.client.module.pvp.ChatLines;
import dev.gooseify.client.module.pvp.PvpMods;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ChatMessage;
import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.client.render.Window;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatGui.class)
public abstract class ChatGuiMixin implements ChatLines {
    private static final String GOOSEIFY$ADD = "addMessage(Lnet/minecraft/text/Text;IIZ)V";

    @Shadow
    @Final
    private Minecraft minecraft;
    @Shadow
    @Final
    private List<ChatMessage> trimmedMessages;
    @Shadow
    private int scroll;

    @Shadow
    public abstract float getChatScale();

    @Shadow
    public abstract int getWidth();

    @Shadow
    public abstract int getVisibleLineCount();

    /** A new line, unless relaid is true: then it's one Minecraft already has, for a new width. */
    @WrapMethod(method = GOOSEIFY$ADD)
    private void gooseify$arrive(Text message, int id, int time, boolean relaid, Operation<Void> original) {
        if (relaid || !PvpMods.CHAT.active()) {
            original.call(message, id, time, relaid);
            return;
        }
        Chat.Arrival arrival = PvpMods.CHAT.arrive(message, id);
        if (arrival != null) original.call(arrival.text(), arrival.id(), time, false);
    }

    @WrapWithCondition(method = GOOSEIFY$ADD, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/chat/ChatGui;removeMessage(I)V"))
    private boolean gooseify$relay(ChatGui chat, int id, @Local(argsOnly = true) boolean relaid) {
        return !relaid || !Chat.numbered(id);
    }

    @ModifyExpressionValue(method = GOOSEIFY$ADD, at = @At(value = "CONSTANT", args = "intValue=100"))
    private int gooseify$history(int lines) {
        return PvpMods.CHAT.history();
    }

    @ModifyExpressionValue(method = GOOSEIFY$ADD, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/TextRenderUtils;wrapText(Lnet/minecraft/text/Text;ILnet/minecraft/client/render/TextRenderer;ZZ)Ljava/util/List;"))
    private List<Text> gooseify$added(List<Text> lines, @Local(argsOnly = true) Text message, @Local(argsOnly = true, ordinal = 0) int id, @Local(argsOnly = true) boolean relaid) {
        // Without lines it isn't shown, and is still there for the tab that has it.
        if (!PvpMods.CHAT_TABS.has(message, id, relaid)) return List.of();
        if (!relaid) PvpMods.CHAT.added(lines.size());
        return lines;
    }

    @Inject(method = "clear", at = @At("RETURN"))
    private void gooseify$cleared(CallbackInfo ci) {
        PvpMods.CHAT.cleared();
    }

    @ModifyArg(method = "render", index = 4, at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/client/gui/chat/ChatGui;fill(IIIII)V"))
    private int gooseify$background(int argb) {
        return PvpMods.CHAT.background(argb);
    }

    @ModifyArg(method = "render", index = 1, at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/client/render/platform/GlStateManager;translatef(FFF)V"))
    private float gooseify$slide(float y) {
        return y + PvpMods.CHAT.slide() * 9 * getChatScale();
    }

    /** The same sums as getMessageAt, which only says which piece of a line was clicked. */
    @Override
    public ChatMessage gooseify$lineAt(int x, int y) {
        int window = new Window(minecraft).getScale();
        int left = MathHelper.floor((x / window - 3) / getChatScale());
        int up = MathHelper.floor((y / window - 27) / getChatScale());
        if (left < 0 || up < 0 || left > MathHelper.floor(getWidth() / getChatScale())) return null;
        int line = up / minecraft.textRenderer.fontHeight;
        if (line >= getVisibleLineCount() || line + scroll >= trimmedMessages.size()) return null;
        return trimmedMessages.get(line + scroll);
    }
}
