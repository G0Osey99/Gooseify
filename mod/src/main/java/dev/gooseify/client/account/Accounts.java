package dev.gooseify.client.account;

import dev.gooseify.client.hypixel.StatsEngine;
import dev.gooseify.client.mixin.MinecraftAccessor;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Session;

import java.util.List;
import java.util.function.Consumer;

/** Who's playing, and who else could. The launcher holds the sign-ins; this asks it for one. Only used on the game's own thread. */
public final class Accounts {
    /** {@code expired}: it has to sign in again. */
    public record Account(String uuid, String name, boolean expired) {
        public boolean playing() {
            return !signedOut && uuid.equals(MC.getSession().getUuid());
        }
    }

    /** Why it didn't work. */
    public record Trouble(String title, String detail, boolean expired, boolean closed) {
    }

    private static final Minecraft MC = Minecraft.getInstance();
    private static LauncherLink launcher;
    private static LauncherLink.Call call;
    private static List<Account> all = List.of();
    private static boolean signedOut;

    private Accounts() {
    }

    public static void start() {
        launcher = LauncherLink.invited(System.in);
        all = List.of(new Account(MC.getSession().getUuid(), MC.getSession().getUsername(), false));
        refresh();
    }

    /** Whether the launcher can be asked at all. */
    public static boolean available() {
        return launcher != null;
    }

    /** The account that was playing was removed, and there's no other. */
    public static boolean signedOut() {
        return signedOut;
    }

    public static List<Account> all() {
        return all;
    }

    /** They may have changed in the launcher. */
    public static void refresh() {
        if (launcher != null && call == null) ask("list", null, reply -> {
        });
    }

    /** {@code then} gets what went wrong, or null. It isn't called after {@link #cancel}. */
    public static void use(Account account, Consumer<Trouble> then) {
        ask("use", account.uuid, reply -> finish(reply, then));
    }

    /** Opens the browser for a sign-in, and plays as whoever that is. */
    public static void add(Consumer<Trouble> then) {
        ask("add", null, reply -> finish(reply, then));
    }

    public static void remove(Account account, Consumer<Trouble> then) {
        boolean mine = account.playing();
        ask("remove", account.uuid, reply -> {
            if (reply.trouble() != null || !mine) {
                then.accept(trouble(reply));
                return;
            }
            // Not even the token it had is used any more.
            playAs(new LauncherLink.Player(account.name, account.uuid, ""));
            signedOut = true;
            all.stream().filter(next -> !next.expired).findFirst().ifPresentOrElse(next -> use(next, then), () -> then.accept(null));
        });
    }

    /** Whatever is still going on doesn't change anything here any more. */
    public static void cancel() {
        if (call != null) call.hangUp();
        call = null;
    }

    private static void ask(String what, String uuid, Consumer<LauncherLink.Reply> then) {
        cancel();
        LauncherLink.Call mine = launcher.call(what, uuid);
        call = mine;
        Thread.ofPlatform().daemon().name("Gooseify accounts").start(() -> {
            LauncherLink.Reply reply = mine.answer();
            MC.executeTask(() -> {
                if (call != mine) return;
                call = null;
                if (reply.accounts() != null) all = reply.accounts().stream().map(a -> new Account(a.uuid(), a.name(), a.expired())).toList();
                then.accept(reply);
            });
        });
    }

    private static void finish(LauncherLink.Reply reply, Consumer<Trouble> then) {
        if (reply.player() != null) playAs(reply.player());
        then.accept(trouble(reply));
    }

    private static Trouble trouble(LauncherLink.Reply reply) {
        LauncherLink.Trouble it = reply.trouble();
        return it == null ? null : new Trouble(it.title(), it.detail(), it.code().equals("auth-expired"), it.code().equals("closed"));
    }

    private static void playAs(LauncherLink.Player player) {
        MinecraftAccessor minecraft = (MinecraftAccessor) MC;
        minecraft.gooseify$session(new Session(player.name(), player.uuid(), player.token(), "msa"));
        // The skin Minecraft remembers for "me". It looks it up again when it's needed.
        minecraft.gooseify$profileProperties().clear();
        signedOut = false;
        StatsEngine.playerChanged();
        PvpMods.NICK_HIDER.refresh();
    }
}
