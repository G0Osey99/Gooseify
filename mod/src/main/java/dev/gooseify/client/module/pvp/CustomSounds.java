package dev.gooseify.client.module.pvp;

import dev.gooseify.client.config.Config;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.ui.GooseScreen;
import dev.gooseify.client.ui.Menu;
import dev.gooseify.client.ui.Notices;
import dev.gooseify.core.game.Snapshot;
import dev.gooseify.core.parse.LiveGame;
import net.minecraft.client.sound.instance.AbstractSoundInstance;
import net.minecraft.entity.Entity;
import net.minecraft.resource.Identifier;

import java.util.EnumMap;
import java.util.Map;

/** A sound of the player's choosing when they hit, kill or break a bed. Only they hear it, and nothing else goes quiet. */
public final class CustomSounds extends Module {
    /** Ones the game already has, so there's nothing to download. */
    public enum Sound {
        OFF("Off", ""), DING("Ding", "random.successful_hit"), PLING("Pling", "note.pling"),
        POP("Pop", "random.pop"), LEVEL_UP("Level up", "random.levelup"), ANVIL("Anvil", "random.anvil_land"), GLASS("Glass", "dig.glass"),
        FIREWORK("Firework", "fireworks.blast"), CHICKEN("Chicken", "mob.chicken.hurt"), OWN("Your own file", "");

        private final String label, event;

        Sound(String label, String event) {
            this.label = label;
            this.event = event;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum Moment {
        HIT("hit", "When you hit someone", Sound.DING), KILL("kill", "When you kill someone", Sound.PLING),
        FINAL("final-kill", "When you get a final kill", Sound.LEVEL_UP), BED("bed", "When you break a bed", Sound.FIREWORK),
        BED_LOST("bed-lost", "When your bed is destroyed", Sound.OFF);

        /** Also what the player's own file is called. */
        final String id;
        private final String title;
        private final Sound initial;

        Moment(String id, String title, Sound initial) {
            this.id = id;
            this.title = title;
            this.initial = initial;
        }
    }

    /** As loud from anywhere, but played where the player is: from any other place it would come out of one ear. */
    private static final class Played extends AbstractSoundInstance {
        Played(String event, float volume) {
            super(new Identifier(event));
            this.volume = volume;
            attenuation = Attenuation.NONE;
            Entity ear = mc.player;
            if (ear == null) return;
            x = (float) ear.x;
            y = (float) ear.y + ear.getEyeHeight();
            z = (float) ear.z;
        }
    }

    /** How long a slider has to rest before its new volume is heard. */
    private static final long REST = 150;

    private final Map<Moment, Choice<Sound>> sounds = new EnumMap<>(Moment.class);
    private final Map<Moment, Slider> volumes = new EnumMap<>(Moment.class);
    private Moment touched;
    private boolean picked;
    private long touchedAt;
    private LiveGame.Tally before;
    private boolean hadBed;

    public CustomSounds() {
        super("custom-sounds", "Custom sounds", "For your hits, kills and beds", Icons.MUSIC, Category.PVP, false);
        keywords("hit sound kill final bed ding hitsound own ogg wav");
        for (Moment moment : Moment.values()) {
            Choice<Sound> sound = choice(moment.id, "Sound", moment.initial).group(moment.title);
            if (moment != Moment.HIT) sound.about("In Bed Wars on Hypixel, with Player stats on");
            Slider volume = slider(moment.id + "-volume", "Volume", 100, 5, 100, 5).unit("%").group(moment.title).when(() -> !sound.is(Sound.OFF));
            sound.onChange(() -> touched(moment, true));
            volume.onChange(() -> touched(moment, false));
            sounds.put(moment, sound);
            volumes.put(moment, volume);
        }
    }

    public boolean wantsHits() {
        return active() && !sounds.get(Moment.HIT).is(Sound.OFF);
    }

    public void hit() {
        if (wantsHits()) play(Moment.HIT);
    }

    /** What the stats engine sees every tick, or null outside a Bed Wars game. */
    public void follow(Snapshot now) {
        if (now == null) {
            before = null;
            hadBed = false;
            return;
        }
        LiveGame.Tally tally = now.tally();
        if (before != null && active()) {
            if (tally.finals() > before.finals()) play(Moment.FINAL);
            if (tally.kills() > before.kills()) play(Moment.KILL);
            if (tally.beds() > before.beds()) play(Moment.BED);
        }
        before = tally;
        // A sidebar caught while it's rebuilt may not have the line.
        now.beds().stream().filter(team -> team.yours()).findFirst().ifPresent(team -> {
            if (hadBed && !team.bed() && active()) play(Moment.BED_LOST);
            hadBed = team.bed();
        });
    }

    // --- Trying them in the menu ---

    private void touched(Moment moment, boolean sound) {
        if (!(mc.screen instanceof Menu) || Config.isLoading()) return;
        picked = sound || picked && touched == moment;
        touched = moment;
        touchedAt = System.currentTimeMillis();
    }

    /** Every tick, in a world or not. Lets the player hear what they just chose, but not a whole profile that was loaded. */
    public void preview() {
        if (touched == null || System.currentTimeMillis() - touchedAt < REST) return;
        Moment moment = touched;
        boolean chosen = picked;
        touched = null;
        picked = false;
        if (play(moment) || !chosen) return;
        GooseScreen.openFolder(SoundFiles.folder());
        Notices.show(Notices.Kind.CAUTION, "Add a file called " + moment.id + ".ogg", "To the folder that just opened. WAV works too, up to 4 MB and 30 seconds");
    }

    /** False if it's the player's own and there's no file for it. */
    private boolean play(Moment moment) {
        Sound sound = sounds.get(moment).get();
        float volume = volumes.get(moment).asFloat() / 100;
        if (sound == Sound.OWN) return SoundFiles.play(moment.id, volume);
        if (sound != Sound.OFF) mc.getSoundManager().play(new Played(sound.event, volume));
        return true;
    }
}
