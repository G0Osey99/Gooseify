package dev.gooseify.client.ui;

import dev.gooseify.client.mixin.ConfirmScreenAccessor;
import dev.gooseify.client.mixin.DisconnectedScreenAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.game.ConfirmChatLinkScreen;
import net.minecraft.client.gui.screen.menu.TitleScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.DisconnectedScreen;
import net.minecraft.text.TranslatableText;

/** A question and nothing else, for the ones Minecraft asks. */
final class DialogScreen extends GooseScreen {
    private final boolean pauses;
    private boolean dead;

    private DialogScreen(boolean pauses) {
        this.pauses = pauses;
    }

    /** Minecraft only takes its own death screen away once the player is back. */
    @Override
    public void tick() {
        super.tick();
        if (minecraft.screen == this && dead && minecraft.player != null && minecraft.player.getHealth() > 0) minecraft.openScreen(null);
    }

    @Override
    protected float scale() {
        return minecraft.world == null ? FullScreen.homeScale() : WindowScreen.fitting(480, 360);
    }

    @Override
    protected void draw(Ui ui, float width, float height) {
        if (minecraft.world == null) HomeScreen.backdrop(ui.c, width, height);
    }

    @Override
    public boolean shouldPauseGame() {
        return pauses;
    }

    /** A yes or no, for a link in the chat or a server's resource pack. */
    static Screen confirm(ConfirmScreen theirs) {
        ConfirmScreenAccessor question = (ConfirmScreenAccessor) theirs;
        DialogScreen screen = new DialogScreen(true);
        boolean link = theirs instanceof ConfirmChatLinkScreen;
        String text = question.gooseify$description();
        if (link) text += "\n" + Words.say("chat.link.warning");
        Sheet sheet = new Sheet(question.gooseify$title(), text).clickOnly().escape(() -> Minecraft.getInstance().openScreen(null));
        sheet.answer(question.gooseify$confirmText(), Ui.Style.ACCENT, () -> question.gooseify$listener().confirmResult(true, question.gooseify$id()));
        if (link) {
            sheet.answer(Words.english() ? "Copy" : Words.of("chat.copy"), Ui.Style.PLAIN, () -> {
                Screen.setClipboard(question.gooseify$description());
                question.gooseify$listener().confirmResult(false, question.gooseify$id());
            });
        }
        sheet.answer(question.gooseify$abortText(), Ui.Style.PLAIN, () -> question.gooseify$listener().confirmResult(false, question.gooseify$id()));
        screen.ask(sheet);
        return screen;
    }

    static Screen disconnected(DisconnectedScreen theirs) {
        DisconnectedScreenAccessor end = (DisconnectedScreenAccessor) theirs;
        Screen back = end.gooseify$parent();
        Runnable leave = () -> Minecraft.getInstance().openScreen(back);
        DialogScreen screen = new DialogScreen(true);
        // What a server says is up to the server. Only what the game itself says is worth putting better.
        String reason = end.gooseify$reason().getFormattedString();
        if (end.gooseify$reason() instanceof TranslatableText) reason = Words.failure(reason, Words.english());
        screen.ask(new Sheet(Words.plain(end.gooseify$title()), reason).clickOnly().escape(leave)
                .answer(Words.of(back instanceof HomeScreen || back instanceof TitleScreen ? "gui.toTitle" : "gui.toMenu"), Ui.Style.ACCENT, leave));
        return screen;
    }

    static Screen death() {
        DialogScreen screen = new DialogScreen(false);
        screen.dead = true;
        Minecraft minecraft = Minecraft.getInstance();
        boolean hardcore = minecraft.world.getData().isHardcore();
        String score = Words.say("deathScreen.score") + ": \u00a7f" + minecraft.player.getScore();
        Runnable respawn = () -> {
            minecraft.player.respawn();
            minecraft.openScreen(null);
        };
        Sheet sheet = new Sheet(Words.say(hardcore ? "deathScreen.title.hardcore" : "deathScreen.title"),
                hardcore ? Words.say("deathScreen.hardcoreInfo") + "\n" + score : score).clickOnly().escape(null).lock(1);
        // Minecraft says it deletes a hardcore world here, but only goes back to the title screen.
        String leave = Words.of(hardcore && !minecraft.isIntegratedServerRunning() ? "deathScreen.leaveServer" : "deathScreen.titleScreen");
        if (hardcore) {
            sheet.answer(leave, Ui.Style.PLAIN, DialogScreen::leave);
        } else {
            sheet.answer(Words.of("deathScreen.respawn"), Ui.Style.ACCENT, respawn);
            sheet.answer(leave, Ui.Style.PLAIN, () -> screen.ask(new Sheet(Words.say("deathScreen.quit.confirm"), "").clickOnly().escape(null)
                    .answer(Words.of("deathScreen.respawn"), Ui.Style.ACCENT, respawn).answer(leave, Ui.Style.PLAIN, DialogScreen::leave)));
        }
        screen.ask(sheet);
        return screen;
    }

    private static void leave() {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.world.disconnect();
        minecraft.setWorld(null);
        minecraft.openScreen(new TitleScreen());
    }
}
