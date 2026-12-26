package dev.gooseify.client.replay;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AimsTest {
    /** On the edge of a bridge that goes north, looking down at the side of the last block. */
    private static final Vec3d EYE = new Vec3d(0.5, 5.54, -2.3);
    private static final Aims.Target SIDE = Aims.Target.side(new BlockPos(0, 3, -2), Direction.NORTH);
    private static final Vec3d HERE = new Vec3d(0, 0, 0);
    private static final double[] NONE = {0, 0};

    @Test
    void knowsWhatIsInTheMiddle() {
        assertTrue(SIDE.isHit(EYE, 0, 82));
        assertFalse(SIDE.isHit(EYE, 0, 70), "above it");
        assertFalse(SIDE.isHit(EYE, 0, 89), "below it");
        assertFalse(SIDE.isHit(EYE, 180, 82), "the other way");
        assertFalse(SIDE.isHit(EYE, 90, 45), "beside it");
    }

    @Test
    void whoeverIsOnItStaysThere() {
        double[] now = {2, -1};
        assertArrayEquals(now, SIDE.turn(EYE, -2, 83, now));
    }

    /** Only as far as it takes, and always onto it. */
    @Test
    void turnsJustOntoIt() {
        double[] turn = SIDE.turn(EYE, 0, 75, NONE);
        assertNotNull(turn);
        assertEquals(0, turn[0], 1);
        assertTrue(turn[1] > 1 && turn[1] < 7, "by " + turn[1]);
        assertTrue(SIDE.isHit(EYE, turn[0], 75 + turn[1]));
        assertFalse(SIDE.isHit(EYE, turn[0] * 0.9, 75 + turn[1] * 0.9));
    }

    /** From right above it, a little to the side is a long way round. */
    @Test
    void looksDownRatherThanRound() {
        Vec3d eye = new Vec3d(8.55, 5.54, -4.234);
        double[] turn = Aims.Target.side(new BlockPos(8, 3, -4), Direction.NORTH).turn(eye, 7.7, 80.86, NONE);
        assertNotNull(turn);
        assertEquals(0, turn[0], 1);
        assertTrue(turn[1] > 0.5 && turn[1] < 2, "by " + turn[1]);
    }

    @Test
    void someoneElseDidWhatIsTooFarAway() {
        assertNull(SIDE.turn(EYE, 180, 82, NONE));
        assertNull(SIDE.turn(EYE, 0, 40, NONE));
    }

    @Test
    void whateverTheyLookAtItEndsUpInTheMiddle() {
        Random random = new Random(4);
        int turned = 0;
        for (int i = 0; i < 20_000; i++) {
            double x = random.nextDouble() * 8 - 4, y = random.nextDouble() * 6 - 3, z = random.nextDouble() * 8 - 4;
            Aims.Target target = random.nextBoolean() ? Aims.Target.side(new BlockPos(x, y, z), Direction.values()[random.nextInt(6)]) : new Aims.Target(x, y, z, x + 0.4, y + 1.5, z + 0.4);
            double yaw = random.nextDouble() * 720 - 360, pitch = random.nextDouble() * 180 - 90;
            double[] now = {random.nextDouble() * 6 - 3, random.nextDouble() * 6 - 3}, turn = target.turn(HERE, yaw, pitch, now);
            if (turn == null) continue;
            assertTrue(target.isHit(HERE, yaw + turn[0], pitch + turn[1]));
            turned++;
        }
        assertTrue(turned > 300, turned + " times");
    }

    /** A ladder, a carpet and a fence: thinner than what's left out at the edges of a whole block. */
    @Test
    void thinBlocksCanBeAimedAtToo() {
        Vec3d eye = new Vec3d(0.5, 1.62, 0.5);
        for (Aims.Target thin : new Aims.Target[]{Aims.Target.whole(0, 1, 2.875, 1, 2, 3), Aims.Target.whole(0, 0, 2, 1, 0.0625, 3), Aims.Target.whole(0.375, 1, 2.375, 0.625, 2, 2.625)}) {
            assertTrue(thin.x1() <= thin.x2() && thin.y1() <= thin.y2() && thin.z1() <= thin.z2(), thin.toString());
            assertTrue(thin.away(eye) > 1 && thin.away(eye) < 3);
            double[] turn = thin.turn(eye, 2, 30, NONE);
            if (turn != null) assertTrue(thin.isHit(eye, 2 + turn[0], 30 + turn[1]));
        }
        assertEquals(new Aims.Target(0.15, 1.15, 2.15, 0.85, 1.85, 2.85), Aims.Target.whole(0, 1, 2, 1, 2, 3));
    }
}
