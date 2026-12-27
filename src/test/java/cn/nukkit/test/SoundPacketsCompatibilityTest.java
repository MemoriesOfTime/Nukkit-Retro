package cn.nukkit.test;

import cn.nukkit.Server;
import cn.nukkit.network.Network;
import cn.nukkit.network.protocol.PlaySoundPacket;
import cn.nukkit.network.protocol.ProtocolInfo;
import cn.nukkit.network.protocol.StopSoundPacket;
import cn.nukkit.utils.BinaryStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("PlaySound/StopSound legacy packet compatibility")
class SoundPacketsCompatibilityTest {

    private interface NetworkAction {
        void run(Network network) throws Exception;
    }

    private static void withServerNetwork(NetworkAction action) throws Exception {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Unsafe unsafe = (Unsafe) unsafeField.get(null);
        Server server = (Server) unsafe.allocateInstance(Server.class);

        Field instanceField = Server.class.getDeclaredField("instance");
        instanceField.setAccessible(true);
        Field networkField = Server.class.getDeclaredField("network");
        networkField.setAccessible(true);

        Server previousInstance = (Server) instanceField.get(null);
        Network previousNetwork = (Network) networkField.get(server);
        try {
            Network network = new Network(null);
            networkField.set(server, network);
            instanceField.set(null, server);
            action.run(network);
        } finally {
            try {
                networkField.set(server, previousNetwork);
            } finally {
                instanceField.set(null, previousInstance);
            }
        }
    }

    private static void assertPlaySoundBuffer(int protocol, int expectedId) {
        String name = "random.orb";
        int x = -123456;
        int y = 64;
        int z = 789012;
        float volume = 0.75f;
        float pitch = 1.25f;

        PlaySoundPacket packet = new PlaySoundPacket();
        packet.protocol = protocol;
        packet.name = name;
        packet.x = x;
        packet.y = y;
        packet.z = z;
        packet.volume = volume;
        packet.pitch = pitch;
        packet.setBuffer(null);
        packet.setOffset(0);
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putByte((byte) expectedId);
        expected.putString(name);
        expected.putBlockCoords(x, y, z);
        expected.putLFloat(volume);
        expected.putLFloat(pitch);

        byte[] actual = packet.getBuffer();
        assertNotNull(actual);
        assertEquals(expectedId, actual[0] & 0xff, "protocol " + protocol + " packet id");
        assertArrayEquals(expected.getBuffer(), actual, "protocol " + protocol + " full buffer");
    }

    private static void assertStopSoundBuffer(int protocol, int expectedId, String name, boolean stopAll) {
        StopSoundPacket packet = new StopSoundPacket();
        packet.protocol = protocol;
        packet.name = name;
        packet.stopAll = stopAll;
        packet.setBuffer(null);
        packet.setOffset(0);
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putByte((byte) expectedId);
        expected.putString(name);
        expected.putBoolean(stopAll);

        byte[] actual = packet.getBuffer();
        assertNotNull(actual);
        assertEquals(expectedId, actual[0] & 0xff, "protocol " + protocol + " packet id");
        assertArrayEquals(expected.getBuffer(), actual, "protocol " + protocol + " full buffer");
    }

    @Test
    @DisplayName("PlaySound 应在 105-108 写 0x56、110-113 写 0x57 且字段完整")
    void playSoundShouldEncodePacketIdAndFields() throws Exception {
        withServerNetwork(network -> assertAll(
                () -> assertPlaySoundBuffer(ProtocolInfo.v1_0_5, 0x56),
                () -> assertPlaySoundBuffer(ProtocolInfo.v1_0_6, 0x56),
                () -> assertPlaySoundBuffer(ProtocolInfo.v1_0_7, 0x56),
                () -> assertPlaySoundBuffer(ProtocolInfo.v1_0_8, 0x56),
                () -> assertPlaySoundBuffer(ProtocolInfo.v1_1_0, 0x57),
                () -> assertPlaySoundBuffer(ProtocolInfo.v1_1_1, 0x57),
                () -> assertPlaySoundBuffer(ProtocolInfo.v1_1_2, 0x57),
                () -> assertPlaySoundBuffer(ProtocolInfo.v1_1_3, 0x57),
                () -> {
                    for (int protocol = ProtocolInfo.v1_0_5; protocol <= ProtocolInfo.v1_0_8; protocol++) {
                        assertEquals(0x56, network.getPacketPool(protocol).getPacketId(PlaySoundPacket.class));
                    }
                    for (int protocol = ProtocolInfo.v1_1_0; protocol <= ProtocolInfo.v1_1_3; protocol++) {
                        assertEquals(0x57, network.getPacketPool(protocol).getPacketId(PlaySoundPacket.class));
                    }
                }
        ));
    }

    @Test
    @DisplayName("StopSound 应在 105-108 写 0x57、110-113 写 0x58 且字段完整")
    void stopSoundShouldEncodePacketIdAndFields() throws Exception {
        withServerNetwork(network -> assertAll(
                () -> assertStopSoundBuffer(ProtocolInfo.v1_0_5, 0x57, "random.orb", true),
                () -> assertStopSoundBuffer(ProtocolInfo.v1_0_6, 0x57, "random.orb", true),
                () -> assertStopSoundBuffer(ProtocolInfo.v1_0_7, 0x57, "random.orb", true),
                () -> assertStopSoundBuffer(ProtocolInfo.v1_0_8, 0x57, "random.orb", true),
                () -> assertStopSoundBuffer(ProtocolInfo.v1_1_0, 0x58, "random.orb", true),
                () -> assertStopSoundBuffer(ProtocolInfo.v1_1_1, 0x58, "random.orb", true),
                () -> assertStopSoundBuffer(ProtocolInfo.v1_1_2, 0x58, "random.orb", true),
                () -> assertStopSoundBuffer(ProtocolInfo.v1_1_3, 0x58, "random.orb", true),
                () -> assertStopSoundBuffer(ProtocolInfo.v1_0_5, 0x57, "", false),
                () -> assertStopSoundBuffer(ProtocolInfo.v1_1_3, 0x58, "", false),
                () -> {
                    for (int protocol = ProtocolInfo.v1_0_5; protocol <= ProtocolInfo.v1_0_8; protocol++) {
                        assertEquals(0x57, network.getPacketPool(protocol).getPacketId(StopSoundPacket.class));
                    }
                    for (int protocol = ProtocolInfo.v1_1_0; protocol <= ProtocolInfo.v1_1_3; protocol++) {
                        assertEquals(0x58, network.getPacketPool(protocol).getPacketId(StopSoundPacket.class));
                    }
                }
        ));
    }

    @Test
    @DisplayName("1.0.8 应按标注归入 1.0.5 包池")
    void protocol108ShouldUse105PacketPool() throws Exception {
        withServerNetwork(network -> assertAll(
                () -> assertEquals(ProtocolInfo.v1_0_5, ProtocolInfo.getPacketPoolProtocol(ProtocolInfo.v1_0_8)),
                () -> assertSame(network.getPacketPool(ProtocolInfo.v1_0_5), network.getPacketPool(ProtocolInfo.v1_0_8)),
                () -> assertEquals(
                        network.getPacketPool(ProtocolInfo.v1_0_5).getPacketId(PlaySoundPacket.class),
                        network.getPacketPool(ProtocolInfo.v1_0_8).getPacketId(PlaySoundPacket.class)
                ),
                () -> assertEquals(
                        network.getPacketPool(ProtocolInfo.v1_0_5).getPacketId(StopSoundPacket.class),
                        network.getPacketPool(ProtocolInfo.v1_0_8).getPacketId(StopSoundPacket.class)
                )
        ));
    }
}
