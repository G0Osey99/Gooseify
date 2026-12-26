package dev.gooseify.client.replay;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SightsTest {
    private final Sights sights = new Sights();

    private void read(int type, int time, ByteBuf body) {
        byte[] bytes = new byte[body.readableBytes()];
        body.readBytes(bytes);
        sights.read(type, time, bytes, 0, bytes.length);
    }

    private static byte angle(double degrees) {
        return (byte) Math.floor(degrees * 256 / 360);
    }

    private void appears(int time, double x, double yaw) {
        PacketByteBuf body = new PacketByteBuf(Unpooled.buffer());
        body.writeVarInt(7);
        body.writeUuid(new UUID(1, 2));
        body.writeInt((int) (x * 32)).writeInt(64 * 32).writeInt(0).writeByte(angle(yaw)).writeByte(0).writeShort(0);
        read(0x0C, time, body);
    }

    private static ByteBuf seven() {
        PacketByteBuf body = new PacketByteBuf(Unpooled.buffer());
        body.writeVarInt(7);
        return body;
    }

    private void moves(int time, double x) {
        read(0x15, time, seven().writeByte((int) (x * 32)).writeByte(0).writeByte(0).writeBoolean(true));
    }

    private void turns(int time, double yaw) {
        read(0x16, time, seven().writeByte(angle(yaw)).writeByte(0).writeBoolean(true));
    }

    private void removed(int time) {
        PacketByteBuf body = new PacketByteBuf(Unpooled.buffer());
        body.writeVarInt(1);
        body.writeVarInt(7);
        read(0x13, time, body);
    }

    private void rides(int time, int vehicle) {
        read(0x1B, time, Unpooled.buffer().writeInt(7).writeInt(vehicle).writeByte(0));
    }

    /** As the server said it at a time, without the half step that's missing in that. */
    private double yaw(int time) {
        return sights.at(7, time - sights.beat()).yaw() - 180 / 256.0;
    }

    /** They only see it a tick later. */
    private double x(int time) {
        return sights.at(7, time + 50 - sights.beat()).x() - 1 / 64.0;
    }

    /** The game itself gets there three ticks later. */
    @Test
    void aTurnEndsWhenTheServerSaidItDid() {
        appears(0, 0, 0);
        turns(1000, 45);
        assertEquals(0, yaw(800), 0.01);
        assertEquals(22.5, yaw(925), 0.01);
        assertEquals(45, yaw(1000), 0.01);
        assertEquals(45, yaw(5000), 0.01);
    }

    /** A move without a turn in it stops the game's own turn halfway. */
    @Test
    void aMoveDoesNotStopATurn() {
        appears(0, 0, 0);
        turns(1000, 45);
        moves(1100, 0.5);
        moves(1200, 0.5);
        assertEquals(45, yaw(1100), 0.01);
        assertEquals(1, x(1200), 0.01);
    }

    /** It's sent by itself, at another step of the turn, and is a tick old by then. */
    @Test
    void howFarAHeadTurnedSaysMore() {
        appears(0, 0, 0);
        turns(1000, 45);
        read(0x19, 1100, seven().writeByte(angle(67.5)));
        assertEquals(67.5, yaw(1050), 0.01);
        assertEquals(0.7, sights.at(7, 1000).pitch(), 0.01);
        turns(1200, 90);
        read(0x19, 1200, seven().writeByte(angle(78.75)));
        assertEquals(90, yaw(1200), 0.01);
    }

    /** Someone who looks straight down, and not any further. */
    @Test
    void nobodyLooksPastTheirFeet() {
        appears(0, 0, 0);
        read(0x16, 1000, seven().writeByte(0).writeByte(64).writeBoolean(true));
        assertEquals(90, sights.at(7, 1000).pitch());
    }

    @Test
    void aTurnGoesTheShortWayRound() {
        appears(0, 0, 0);
        turns(1000, 168.75);
        turns(1100, -168.75);
        for (int time = 1000; time < 1100; time += 10) assertTrue(Math.abs(Math.IEEEremainder(yaw(time) - 180, 360)) < 12, "at " + time);
    }

    @Test
    void nobodyFliesAcrossTheMap() {
        appears(0, 0, 0);
        read(0x18, 1000, seven().writeInt(100 * 32).writeInt(64 * 32).writeInt(0).writeByte(0).writeByte(0).writeBoolean(true));
        assertEquals(0, x(999), 0.01);
        assertEquals(100, x(1000), 0.01);
    }

    @Test
    void itIsTheSameAfterGoingBack() {
        appears(0, 0, 0);
        for (int i = 1; i <= 10; i++) {
            turns(i * 100, i * 11.25);
            moves(i * 100, 0.25);
        }
        sights.after(500);
        List<Sights.Mark> mark = sights.mark();
        var then = sights.at(7, 640);
        sights.after(1000);
        appears(1100, 50, 0);
        sights.back(mark);
        assertEquals(then, sights.at(7, 640));
        moves(1100, 1);
        assertEquals(3.5, x(1100), 0.01);
    }

    /** A server can say where someone is and that they moved at once, and so does the start of a recording. */
    @Test
    void twoThingsAtOnceAreOne() {
        appears(1000, 0, 0);
        moves(1000, 0.5);
        moves(1100, 0.5);
        turns(1000, 45);
        turns(1100, 90);
        assertEquals(0.5, x(1000), 0.01);
        assertEquals(64, sights.at(7, 1050).y(), 0.01);
        assertEquals(1, x(1100), 0.01);
        assertEquals(45, yaw(1000), 0.01);
    }

    @Test
    void whoeverComesBackStillDiedFirst() {
        appears(0, 0, 0);
        moves(1000, 0.5);
        removed(1200);
        appears(1700, 40, 90);
        sights.after(900);
        assertEquals(0.5, x(1100), 0.01);
        assertEquals(40, x(1700), 0.01);
        sights.after(1800);
        assertEquals(40, x(1900), 0.01);
    }

    @Test
    void whoeverLeftIsForgotten() {
        appears(0, 0, 0);
        removed(1000);
        sights.after(999);
        assertEquals(1, sights.mark().size());
        sights.after(1001);
        assertNull(sights.at(7, 1001));
        assertTrue(sights.mark().isEmpty());
    }

    @Test
    void nobodyIsWhereTheyGotOnTheirHorse() {
        appears(0, 0, 0);
        rides(1000, 9);
        turns(1500, 45);
        rides(3000, -1);
        read(0x18, 3050, seven().writeInt(5 * 32).writeInt(64 * 32).writeInt(0).writeByte(0).writeByte(0).writeBoolean(true));
        assertEquals(0, x(999), 0.01);
        assertTrue(Double.isNaN(x(2000)));
        assertEquals(45, yaw(2000), 0.01);
        assertTrue(Double.isNaN(x(3010)));
        assertEquals(5, x(3050), 0.01);
    }

    /** Whatever a server says, and however close together. */
    @Test
    void itAlwaysHasAnAnswer() {
        Random random = new Random(5);
        for (int game = 0; game < 300; game++) {
            appears(0, 0, 0);
            boolean riding = false;
            for (int i = 0, time = 0, seen = 0; i < 200; i++) {
                time += new int[]{0, 0, 1, 39, 40, 50, 100, 400}[random.nextInt(8)];
                switch (random.nextInt(8)) {
                    case 0, 1, 2 -> moves(time, random.nextInt(3) / 4.0);
                    case 3, 4 -> turns(time, random.nextInt(360) - 180);
                    case 5 -> appears(time, random.nextInt(100), random.nextInt(360) - 180);
                    case 6 -> read(0x18, time, seven().writeInt(random.nextInt(900)).writeInt(64 * 32).writeInt(0).writeByte(random.nextInt(256)).writeByte(0).writeBoolean(true));
                    default -> rides(time, (riding = !riding) ? 9 : -1);
                }
                if (i % 9 == 0) sights.after(seen = Math.max(seen, time - 600));
                for (int at = seen; at <= time + 50; at += 25) {
                    Sights.View view = sights.at(7, at);
                    if (view == null) continue;
                    assertTrue(Float.isFinite(view.yaw()) && Float.isFinite(view.pitch()));
                    assertTrue(Double.isNaN(view.x()) || Math.abs(view.y() - 64) < 0.01);
                }
            }
            sights.after(1e9);
        }
    }

    /** Whenever in a tick the server's own come, and however late one of them is. */
    @Test
    void findsTheServersBeat() {
        Random random = new Random(6);
        for (int late = 0; late < 50; late += 7) {
            Sights sights = new Sights();
            for (int i = 0, before = 0; i < 200; i++, before += 50) {
                int time = before + late + 1000 + random.nextInt(5);
                byte[] body = {3, 0, 0, 0, 1};
                sights.read(0x15, time, body, 0, body.length);
                double was = sights.beat();
                sights.tick(before);
                if (i > 0) assertTrue(Math.abs(sights.beat() - was) <= 2.001, "nobody hops");
                if (i > 50) assertEquals(0, Math.IEEEremainder(sights.beat() - late - 2, 50), 2, "at " + late);
                assertTrue(sights.beat() > -11 && sights.beat() < 61);
            }
        }
    }

    @Test
    void onlyPlayersHaveSight() {
        turns(1000, 45);
        assertNull(sights.at(7, 1000));
        appears(2000, 0, 0);
        assertNull(sights.at(7, 1970));
    }

    /** As measured with real games: 50 ms and 80 ms of ping, and how late one saw the other. */
    @Test
    void theLateOnesAreAsLateAsMeasured() {
        assertEquals(7, Math.round(Trails.late(80, 50, true)));
        assertEquals(3, Math.round(Trails.late(80, 50, false)));
        assertEquals(Trails.late(50, 50, true), Trails.late(1, -1, true), "a ping nobody knows");
        assertEquals(3, Trails.glide(3, 5), 0.1, "nobody hops");
        assertEquals(3.01, Trails.glide(3, 3.01f), 1e-6);
        assertTrue(Trails.late(5000, 5000, true) < Trails.KEPT);
    }
}
