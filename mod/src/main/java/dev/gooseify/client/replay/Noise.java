package dev.gooseify.client.replay;

import dev.gooseify.client.mixin.replay.EntityInvoker;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.FenceBlock;
import net.minecraft.block.FenceGateBlock;
import net.minecraft.block.WallBlock;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sound.instance.SimpleSoundInstance;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.PrimedTntEntity;
import net.minecraft.entity.living.ArmorStandEntity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.mob.MobEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.SwordItem;
import net.minecraft.item.UseAction;
import net.minecraft.network.packet.s2c.play.AddEntityS2CPacket;
import net.minecraft.resource.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.HitResult;
import net.minecraft.world.WorldEventListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Predicate;

/**
 * What there was to hear away from whoever recorded it. A server only tells a player of a sound within 16 blocks of them,
 * so anywhere else would be silent. But it does say who walks where, who is hurt and which block is new, and the game has
 * one sound for each of those. So they're made here, if the recorder was too far away to be told.
 */
final class Noise implements WorldEventListener {
    private static final Minecraft MC = Minecraft.getInstance();
    /** In blocks: how far a sound goes, times its volume if that's more than 1, and how far a server tells of a block being mined and of one that broke. */
    private static final double REACH = 16, MINED = 32, BROKEN = 64;
    /** The server can have had the recorder this far from where they were. In between, it depends on whether it did tell. */
    private static final double UNSURE = 3;
    /** From someone's eyes to a block they place, to one they mine, and to something they've just thrown. The first and last with what they moved since the server said where they are. */
    private static final double ARM = 7, ARM_LENGTH = 4.5, THROW = 3.5;
    /** In a tick, across. Nobody walks that far. */
    private static final double JUMP = 2;
    /** Ticks between the server's word that someone landed and that it hurt. */
    private static final int LANDING = 6;
    /** In ticks: a swing, how soon the next one starts while someone mines, how much later it can come, and the wait after a block, by when an arm that stopped has come to rest. */
    private static final int SWING = 6, AGAIN = 4, GAP = 3, NEXT = 8;
    /** How far someone runs, in blocks, before whoever fights them sees it. */
    private static final double DODGE = 0.9;
    /** An arrow this near to a block, the way it points, is stuck in it. */
    private static final double STUCK = 0.15;
    /** In ticks: how long someone still slides to where they were taken, and what's left at most of the 80 a client gives TNT when it goes off. */
    private static final int SLIDE = 4, FUSE = 60;
    /** In blocks: how loud an explosion is, how far TNT is told of, and how far it breaks blocks. */
    private static final double BANG = 4, TNT = 150, BLAST = 8;

    /** How far someone has walked, from how high they came down and what they eat, for what the game does for its own player. */
    private static final class Walk {
        float moved;
        int next = 1, last, landed, carried = -SLIDE, broke, hurt = -LANDING * 2;
        double top;
        double fell;
        ItemStack food;
        int left;
    }

    private record Mined(BlockPos pos, int since) {
    }

    private final ClientWorld world;
    private final Lens lens;
    private final Told told;
    private final Random random = new Random();
    private final Map<Entity, Walk> walks = new IdentityHashMap<>();
    /** By the network id of who mines it, while the server says so. */
    private final Map<Integer, BlockPos> mined = new HashMap<>();
    /** Whoever is looked through, what they mine, for how many ticks their arm has swung and for how many it hasn't. */
    private LivingEntity miner;
    private Mined at;
    private int swings, idle;
    /** Where arrows were stuck already when they came into sight, in this tick. */
    private final List<Vec3d> stuck = new ArrayList<>();
    private Entity recorder;
    private double time;
    private boolean quiet = true;
    private int tick;

    Noise(ClientWorld world, Lens lens, Told told) {
        this.world = world;
        this.lens = lens;
        this.told = told;
        world.addEventListener(this);
    }

    /** Before the records of a tick. The time is what the last of them can have. */
    void begin(Entity recorder, double time, boolean quiet) {
        this.recorder = recorder;
        this.time = time;
        this.quiet = quiet;
    }

    /** After a jump, when where they walked before says nothing. */
    void clear() {
        walks.clear();
        mined.clear();
        stuck.clear();
        miner = null;
        quiet = true;
    }

    /** Once everything in the world has moved. */
    void tick() {
        tick++;
        for (Entity entity : world.getEntities()) {
            // They'd growl at random here, and not when they did.
            if (entity instanceof MobEntity mob) mob.ambientSoundDelay = -1000;
            if (entity instanceof LivingEntity living && !(entity instanceof ArmorStandEntity) && entity != MC.player && entity != recorder) walk(living);
        }
        walks.values().removeIf(walk -> walk.last != tick);
        stuck.clear();
        // From there the server doesn't say when they stop.
        mined.values().removeIf(pos -> away(recorder, pos.getX(), pos.getY(), pos.getZ()) > MINED);
        mine();
    }

    /** Steps, the way the game counts them. It only does that for whoever it moves itself. */
    private void walk(LivingEntity who) {
        Walk walk = walks.computeIfAbsent(who, each -> new Walk());
        double feet = who.lastKnownY / 32.0, dx = who.x - who.lastX, dy = who.y - who.lastY, dz = who.z - who.lastZ;
        boolean carried = who.vehicle != null || dx * dx + dz * dz > JUMP * JUMP;
        if (walk.last == 0 || carried) walk.top = feet;
        walk.last = tick;
        if (who instanceof PlayerEntity player) eat(player, walk);
        if (carried) walk.carried = tick;
        if (tick - walk.carried < SLIDE) return;
        BlockPos under = new BlockPos(who.x, who.y - 0.2, who.z);
        Block block = world.getBlockState(under).getBlock();
        if (block.getMaterial() == Material.AIR) {
            Block below = world.getBlockState(under.down()).getBlock();
            if (below instanceof FenceBlock || below instanceof WallBlock || below instanceof FenceGateBlock) {
                block = below;
                under = under.down();
            }
        }
        boolean sneaks = who.onGround && who.isSneaking() && who instanceof PlayerEntity;
        if (!sneaks && ((EntityInvoker) who).gooseify$makesSteps()) {
            walk.moved += (float) (Math.sqrt(dx * dx + dz * dz + (block == Blocks.LADDER ? dy * dy : 0)) * 0.6);
            if (walk.moved > walk.next && block.getMaterial() != Material.AIR) {
                walk.next = (int) walk.moved + 1;
                ((EntityInvoker) who).gooseify$step(under, block);
            }
        }
        if (who instanceof PlayerEntity) land(who, walk, feet);
    }

    private void land(LivingEntity who, Walk walk, double feet) {
        if (!who.onGround) walk.top = Math.max(walk.top, feet);
        else {
            if (walk.top - feet > 3) {
                walk.fell = walk.top - feet;
                walk.landed = tick;
            }
            walk.top = feet;
        }
        // It has been one less for this tick already.
        if (who.damagedTimer > 0 && who.damagedTimer == who.damagedTime - 1) walk.hurt = tick;
        // Some games have no fall damage, and then a fall makes no sound.
        if (walk.fell == 0 || Math.abs(walk.landed - walk.hurt) > LANDING) return;
        who.playSound(Math.ceil(walk.fell - 3) > 4 ? "game.player.hurt.fall.big" : "game.player.hurt.fall.small", 1, 1);
        // They're still on their way down to where the server has them.
        Block block = world.getBlockState(new BlockPos(who.lastKnownX / 32.0, feet - 0.2, who.lastKnownZ / 32.0)).getBlock();
        if (block.getMaterial() != Material.AIR) who.playSound(block.sounds.getStepSound(), block.sounds.getVolume() * 0.5f, block.sounds.getPitch() * 0.75f);
        walk.fell = 0;
    }

    /** The last bite. The game makes the others itself, but only the server knows that this one went down. */
    private void eat(PlayerEntity who, Walk walk) {
        ItemStack food = who.getItemInUse();
        if (food != null) walk.left = who.getItemUseTimer();
        else if (walk.food != null && walk.left <= 3) {
            UseAction use = walk.food.getUseAction();
            float some = random.nextFloat() * 0.1f;
            if (use == UseAction.DRINK) who.playSound("random.drink", 0.5f, some + 0.9f);
            if (use == UseAction.EAT) {
                who.playSound("random.eat", 0.5f + 0.5f * random.nextInt(2), (random.nextFloat() - random.nextFloat()) * 0.2f + 1);
                who.playSound("random.burp", 0.5f, some + 0.9f);
            }
        }
        walk.food = food;
    }

    /** The knocks of a block being mined. Only who mines it hears them, so they're there through their eyes. */
    private void mine() {
        LivingEntity who = lens.throughEyes() ? lens.watched() : null;
        if (who != miner) {
            miner = who;
            at = null;
            swings = idle = 0;
        }
        if (who == null || quiet) return;
        idle = who.armSwinging && who.armSwingingTicks <= AGAIN ? 0 : idle + 1;
        if (idle > GAP) {
            at = null;
            swings = 0;
            return;
        }
        swings++;
        BlockPos said = mined.get(who.getNetworkId());
        boolean sure = said != null && away(who, said.getX() + 0.5, said.getY() + 0.5 - who.getEyeHeight(), said.getZ() + 0.5) < ARM;
        BlockPos pos = sure ? said : seems(who);
        if (pos == null) {
            at = null;
            return;
        }
        // After a block the game waits before it goes on to the next. And whoever looks around in a fight stays on none for that long.
        if (at == null || !at.pos.equals(pos)) at = new Mined(pos, sure ? tick : tick + NEXT);
        if (tick < at.since || (tick - at.since) % 4 != 0 || !sure && (idle > 0 || swings <= SWING)) return;
        Block block = world.getBlockState(pos).getBlock();
        if (block.getMaterial() == Material.AIR) return;
        MC.getSoundManager().play(new SimpleSoundInstance(new Identifier(block.sounds.getStepSound()), (block.sounds.getVolume() + 1) / 8, block.sounds.getPitch() * 0.5f,
                pos.getX() + 0.5f, pos.getY() + 0.5f, pos.getZ() + 0.5f));
    }

    /**
     * What they look at, if it can be what they mine: too far from the recorder for the server to say so, or the recorder's
     * own, whose game only says so after a tenth of it. While someone mines, their arm never stops. But it doesn't in a
     * fight either, or when they place blocks quickly.
     */
    private BlockPos seems(LivingEntity who) {
        ItemStack held = who.getEquipment(0);
        if (held != null && (held.getItem() instanceof BlockItem || held.getItem() instanceof SwordItem)) return null;
        Vec3d eyes = who.getEyePosition(1), look = who.getRotationVector(1);
        HitResult hit = world.rayTrace(eyes, eyes.add(look.x * ARM_LENGTH, look.y * ARM_LENGTH, look.z * ARM_LENGTH));
        if (hit == null || hit.type != HitResult.Type.BLOCK) return null;
        BlockPos pos = hit.getPos();
        if (who != recorder && away(recorder, pos.getX(), pos.getY(), pos.getZ()) < MINED - UNSURE) return null;
        for (Entity entity : world.getEntities()) {
            if (entity == who || entity == MC.player || !(entity instanceof LivingEntity)) continue;
            // On their screen everyone was where they had been a moment before.
            if (entity.getShape().grown(DODGE, 0.3, DODGE).clip(eyes, hit.facePos) != null) return null;
        }
        return pos;
    }

    /** A block is about to become another. */
    void change(BlockPos pos, BlockState next) {
        if (quiet) return;
        BlockState now = world.getBlockState(pos);
        Block was = now.getBlock(), is = next.getBlock();
        double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
        if (is == Blocks.AIR) {
            if (was.getMaterial().isReplaceable() || away(recorder, x, y, z) <= BROKEN + UNSURE) return;
            Walk by = walks.get(near(x, y, z, ARM, who -> who.armSwinging));
            // Nobody breaks two at once: the second is the other half of a bed. What TNT takes only makes the one bang.
            if (by == null || by.broke == tick + 1 || world.getEntities().stream().anyMatch(e -> e instanceof PrimedTntEntity && away(e, x, y, z) < BLAST)) return;
            by.broke = tick + 1;
            world.doEvent(2001, pos, Block.serialize(now));
        } else if (was != is && was.getMaterial().isReplaceable() && near(x, y, z, ARM, who -> holds(who, is)) != null) {
            make(null, is.sounds.getPlaceSound(), x, y, z, (is.sounds.getVolume() + 1) / 2, is.sounds.getPitch() * 0.8f);
        }
    }

    private static boolean holds(LivingEntity who, Block block) {
        ItemStack item = who.getEquipment(0);
        return item != null && item.getItem() instanceof BlockItem held && held.getBlock() == block;
    }

    /** Something is new in the world. If it's beside someone, it comes from them, and not from out of the recorder's sight. */
    void appears(AddEntityS2CPacket made) {
        if (quiet) return;
        double x = made.getX() / 32.0, y = made.getY() / 32.0, z = made.getZ() / 32.0;
        float some = random.nextFloat() * 0.4f;
        switch (made.getType()) {
            // Lit TNT.
            case 50 -> {
                if (near(x, y, z, ARM, who -> who instanceof PlayerEntity) != null) make(null, "game.tnt.primed", x, y, z, 1, 1);
            }
            // An arrow. One that's stuck comes with the way to where it hit, and would hit it again.
            case 60 -> {
                Vec3d here = new Vec3d(x, y, z), way = new Vec3d(made.getVelocityX() / 8000.0, made.getVelocityY() / 8000.0, made.getVelocityZ() / 8000.0);
                double speed = way.length();
                if (speed > 0 && world.rayTrace(here, here.add(way.x / speed * STUCK, way.y / speed * STUCK, way.z / speed * STUCK), false, true, false) != null) {
                    stuck.add(here);
                    return;
                }
                Entity shooter = made.getData() == 0 ? null : world.getEntity(made.getData());
                LivingEntity from = near(x, y, z, THROW, who -> !(shooter instanceof LivingEntity) || who == shooter);
                // Whoever has the world open to others is number 0, and the server leaves the speed out of their arrows.
                if (from != null && (speed > 0.1 || made.getData() == 0)) make(from, "random.bow", from.x, from.y, from.z, 1, 1 / (some + 1.2f) + (float) (made.getData() == 0 ? 1 : Math.min(1, speed / 3)) * 0.5f);
            }
            // Snowballs, eggs, pearls, potions, bottles o' enchanting and fishing rods.
            case 61, 62, 65, 73, 75, 90 -> {
                LivingEntity from = near(x, y, z, THROW, who -> true);
                if (from != null) make(from, "random.bow", from.x, from.y, from.z, 0.5f, 0.4f / (some + 0.8f));
            }
            default -> {
            }
        }
    }

    /** Whose eyes are nearest to there and no further than this, or null. */
    private LivingEntity near(double x, double y, double z, double most, Predicate<LivingEntity> which) {
        LivingEntity nearest = null;
        for (Entity entity : world.getEntities()) {
            if (entity == MC.player || entity instanceof ArmorStandEntity || !(entity instanceof LivingEntity living)) continue;
            double away = away(entity, x, y - living.getEyeHeight(), z);
            if (away > most || !which.test(living)) continue;
            most = away;
            nearest = living;
        }
        return nearest;
    }

    private static double away(Entity from, double x, double y, double z) {
        return Math.sqrt(from.squaredDistanceTo(x, y, z));
    }

    /** What a server would tell everyone near it. Null if it comes from no player. */
    private void make(LivingEntity from, String sound, double x, double y, double z, float volume, float pitch) {
        double reach = REACH * Math.max(1, volume), dx = lens.x - x, dy = lens.y - y, dz = lens.z - z;
        if (quiet || volume <= 0 || from == MC.player || dx * dx + dy * dy + dz * dz > reach * reach) return;
        if (away(recorder, x, y, z) < reach - UNSURE || told.has(sound, x, y, z, time)) return;
        // Someone's own steps are below them, though the world has them a moment behind their eyes.
        boolean own = from != null && lens.throughEyes() && from == lens.watched();
        if (own) world.playSound(lens.x, lens.y - from.getEyeHeight(), lens.z, sound, volume, pitch, false);
        else world.playSound(x, y, z, sound, volume, pitch, false);
    }

    // --- What the world says ---

    /** The game does this for everything it knows makes a sound, and then leaves it to the server: being hurt, eating, a chest, an arrow that hits. */
    @Override
    public void playSound(String sound, double x, double y, double z, float volume, float pitch) {
        switch (sound) {
            case "random.bowhit" -> {
                for (Vec3d arrow : stuck) if (arrow.squaredDistanceTo(new Vec3d(x, y, z)) < 1) return;
            }
            // The game makes its own for the one who picks it up. This is what the others hear.
            case "random.orb" -> {
                volume = 0.1f;
                pitch = 0.5f * ((random.nextFloat() - random.nextFloat()) * 0.7f + 1.8f);
            }
            default -> {
            }
        }
        make(null, sound, x, y, z, volume, pitch);
    }

    @Override
    public void playSound(PlayerEntity from, String sound, double x, double y, double z, float volume, float pitch) {
        make(from, sound, x, y, z, volume, pitch);
    }

    @Override
    public void updateBlockMiningProgress(int id, BlockPos pos, int progress) {
        if (progress < 0 || progress > 9) mined.remove(id);
        else mined.put(id, pos);
    }

    @Override
    public void notifyBlockChanged(BlockPos pos) {
    }

    @Override
    public void notifyLightChanged(BlockPos pos) {
    }

    @Override
    public void notifyRegionChanged(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    }

    @Override
    public void addParticle(int type, boolean ignoreDistance, double x, double y, double z, double velocityX, double velocityY, double velocityZ, int... parameters) {
    }

    @Override
    public void notifyEntityAdded(Entity entity) {
    }

    /** TNT that's gone went off. The server only tells of it as far as it tells of a block that broke. */
    @Override
    public void notifyEntityRemoved(Entity entity) {
        if (quiet || !(entity instanceof PrimedTntEntity tnt) || tnt.fuseTimer > FUSE) return;
        double away = away(recorder, entity.x, entity.y, entity.z);
        if (away <= BROKEN + UNSURE || away > TNT) return;
        make(null, "random.explode", entity.x, entity.y, entity.z, (float) BANG, (1 + (random.nextFloat() - random.nextFloat()) * 0.2f) * 0.7f);
    }

    @Override
    public void playRecordMusic(String record, BlockPos pos) {
    }

    @Override
    public void doGlobalEvent(int type, BlockPos pos, int data) {
    }

    @Override
    public void doEvent(PlayerEntity source, int type, BlockPos pos, int data) {
    }
}
