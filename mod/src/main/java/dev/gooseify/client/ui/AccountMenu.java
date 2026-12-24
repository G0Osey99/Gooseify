package dev.gooseify.client.ui;

import dev.gooseify.client.account.Accounts;
import dev.gooseify.client.account.Accounts.Account;
import dev.gooseify.client.account.Accounts.Trouble;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.util.Names;
import net.minecraft.client.Minecraft;

import java.util.List;

/** Who's playing, in a corner of the home screen. It opens the list of accounts, to play as another, add one or remove one. */
final class AccountMenu {
    private static final String LIST = "accounts";
    private static final float H = 40, FACE = 26, W = 264, ROW = 44, PAD = 4;
    private static final int MOST_ROWS = 6;

    private final GooseScreen screen;
    private float listH;

    AccountMenu(GooseScreen screen) {
        this.screen = screen;
    }

    void draw(Ui ui, float right, float bottom) {
        Canvas c = ui.c;
        String name = Minecraft.getInstance().getSession().getUsername();
        if (!Accounts.available()) {
            c.right("Signed in as " + name, right, bottom - 8, 12, Weight.MEDIUM, Theme.MUTED);
            return;
        }
        boolean out = Accounts.signedOut(), none = Accounts.all().isEmpty(), open = ui.popupOpen(LIST);
        String label = out ? "Sign in" : name;
        float w = c.width(label, 14, Weight.STRONG) + FACE + (none ? 26 : 46), x = right - w + 8, y = bottom - H + 8;
        float over = ui.ease(LIST, open || ui.hit(x, y, w, H));
        c.rect(x, y, w, H, 8, Theme.alpha(Theme.RAISED, over));
        if (out) c.icon(Icons.USER_PLUS, x + 7 + FACE / 2, y + H / 2, 16, Theme.SOFT);
        else face(c, name, x + 7, y + (H - FACE) / 2);
        c.text(label, x + 7 + FACE + 9, y + H / 2, 14, Weight.STRONG, Theme.TEXT);
        if (!none) c.icon(Icons.CHEVRON_UP, x + w - 16, y + H / 2, 14, Theme.MUTED);
        boolean pressed = ui.clicked(x, y, w, H);
        if (pressed && none) {
            add();
            return;
        }
        if (pressed) Accounts.refresh();
        // It grows or shrinks when the launcher answers with another list than the one it opened with.
        float h = PAD * 2 + Math.min(MOST_ROWS, Accounts.all().size()) * ROW + 9 + 38;
        if (pressed || open && h != listH) {
            listH = h;
            ui.openPopup(LIST, x, y, w, H, W, h, () -> list(ui));
        }
    }

    /** The launcher shows the same letter. */
    private static void face(Canvas c, String name, float x, float y) {
        c.rect(x, y, FACE, FACE, 6, Theme.RAISED_HOVER);
        c.border(x, y, FACE, FACE, 6, 1, Theme.HAIRLINE_STRONG);
        // A nickname can start with colour codes, or be nothing else.
        String letter = Names.shown(name).replaceAll("\u00a7.?", "").codePoints().limit(1).mapToObj(Character::toString).findFirst().orElse("?");
        c.centred(letter.toUpperCase(), x + FACE / 2, y + FACE / 2, 12, Weight.STRONG, Theme.TEXT);
    }

    private void list(Ui ui) {
        Canvas c = ui.c;
        List<Account> all = Accounts.all();
        float view = Math.min(MOST_ROWS, all.size()) * ROW;
        ui.beginScroll(LIST, 0, PAD, W, view);
        for (int i = 0; i < all.size(); i++) row(ui, all.get(i), PAD + i * ROW);
        ui.endScroll(LIST, 0, PAD, W, view, all.size() * ROW);
        float y = PAD + view + 4;
        c.hairline(PAD, y, W - PAD * 2, Theme.HAIRLINE);
        y += 5;
        c.rect(PAD, y, W - PAD * 2, 38, 6, Theme.alpha(Theme.RAISED, ui.ease("account+", ui.hit(PAD, y, W - PAD * 2, 38))));
        c.icon(Icons.PLUS, PAD + 7 + FACE / 2, y + 19, 16, Theme.SOFT);
        c.text("Add account", PAD + 7 + FACE + 9, y + 19, 13.5f, Theme.TEXT);
        if (ui.clicked(PAD, y, W - PAD * 2, 38)) {
            ui.closePopup();
            add();
        }
    }

    private void row(Ui ui, Account account, float y) {
        Canvas c = ui.c;
        boolean playing = account.playing();
        float w = W - PAD * 2, bin = PAD + w - 36, name = PAD + 7 + FACE + 9, mid = y + ROW / 2;
        c.rect(PAD, y, w, ROW, 6, Theme.alpha(Theme.RAISED, ui.ease("account~" + account.uuid(), ui.hit(PAD, y, w, ROW))));
        face(c, account.name(), PAD + 7, mid - FACE / 2);
        c.text(c.fit(account.name(), bin - 26 - name, 14, Weight.STRONG), name, account.expired() ? mid - 8 : mid, 14, Weight.STRONG, Theme.TEXT);
        if (account.expired()) c.text("Sign in again", name, mid + 9, Ui.SMALL, Theme.CAUTION);
        if (playing) c.icon(Icons.CHECK, bin - 12, mid, 16, Theme.accent());
        if (ui.iconButton("account-" + account.uuid(), Icons.TRASH_2, "Remove", bin, mid - 15, 30, Theme.MUTED)) {
            ui.closePopup();
            remove(account);
        } else if (ui.clicked(PAD, y, bin - PAD, ROW)) {
            ui.closePopup();
            if (account.expired()) add();
            else if (!playing) use(account);
        }
    }

    private void use(Account account) {
        waiting(new Sheet("Switching to " + account.name(), "This takes a few seconds the first time"));
        Accounts.use(account, trouble -> done(trouble, () -> use(account)));
    }

    void add() {
        waiting(new Sheet("Sign in with your browser", "Finish signing in there with the Microsoft account that owns Minecraft. The game continues by itself.")
                .answer("Open again", Ui.Style.PLAIN, this::add));
        Accounts.add(trouble -> done(trouble, this::add));
    }

    private void remove(Account account) {
        String then = !account.playing() ? "" : Accounts.all().size() > 1 ? " The game goes on with another one." : " You need an account to join servers.";
        screen.ask(new Sheet("Remove " + account.name() + "?", "It's signed out of Gooseify on this computer. You can add it again any time." + then)
                .answer("Remove", Ui.Style.DANGER, () -> {
                    waiting(new Sheet("Removing " + account.name(), ""));
                    Accounts.remove(account, trouble -> done(trouble, null));
                }).cancel());
    }

    /** Keeps everything else on the screen from being used until the launcher answers. */
    private void waiting(Sheet sheet) {
        screen.ask(sheet.answer("Cancel", Ui.Style.PLAIN, Accounts::cancel).escape(Accounts::cancel).clickOnly());
    }

    private void done(Trouble trouble, Runnable again) {
        screen.ask(null);
        if (trouble == null) return;
        Sheet sheet = new Sheet(trouble.title(), trouble.detail());
        if (trouble.expired()) sheet.answer("Sign in", Ui.Style.ACCENT, this::add);
        else if (again != null && !trouble.closed()) sheet.answer("Try again", Ui.Style.ACCENT, again);
        screen.ask(sheet.answer("Close", Ui.Style.PLAIN, () -> {
        }));
    }
}
