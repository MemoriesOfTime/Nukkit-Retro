package cn.nukkit.test;

import cn.nukkit.Nukkit;
import cn.nukkit.Player;
import cn.nukkit.network.Network;
import cn.nukkit.network.TransportRakNetInterface;
import cn.nukkit.network.protocol.BatchPacket;
import cn.nukkit.network.protocol.DataPacket;
import cn.nukkit.network.protocol.PlayStatusPacket;
import cn.nukkit.network.protocol.ProtocolInfo;
import cn.nukkit.utils.Binary;
import cn.nukkit.utils.BinaryStream;
import cn.nukkit.utils.Zlib;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Transport RakNet Interface Multi Version")
class TransportRakNetInterfaceMultiVersionTest {

    private static void invokeHandleRakMessage(TransportRakNetInterface interfaz, String identifier, byte[] buffer) throws Exception {
        Method method = TransportRakNetInterface.class.getDeclaredMethod("handleRakMessage", String.class, byte[].class);
        method.setAccessible(true);
        method.invoke(interfaz, identifier, buffer);
    }

    private static void invokeNotifyPlayerAck(TransportRakNetInterface interfaz, String identifier, int ackId) throws Exception {
        Method method = TransportRakNetInterface.class.getDeclaredMethod("notifyPlayerAck", String.class, int.class);
        method.setAccessible(true);
        method.invoke(interfaz, identifier, ackId);
    }

    private static DataPacket invokeGetPacket(TransportRakNetInterface interfaz, Player player, byte[] buffer) throws Exception {
        Method method = TransportRakNetInterface.class.getDeclaredMethod("getPacket", Player.class, byte[].class);
        method.setAccessible(true);
        return (DataPacket) method.invoke(interfaz, player, buffer);
    }

    private static byte[] invokeBuildBatchBuffer(int protocol, byte[] payload) throws Exception {
        Method method = TransportRakNetInterface.class.getDeclaredMethod("buildBatchBuffer", int.class, byte[].class);
        method.setAccessible(true);
        return (byte[]) method.invoke(null, protocol, payload);
    }

    private static int invokeDetectProtocolFromBatchData(Network network, byte[] data) throws Exception {
        Method method = Network.class.getDeclaredMethod("detectProtocolFromBatchData", byte[].class, int.class);
        method.setAccessible(true);
        return ((Integer) method.invoke(network, data, data.length)).intValue();
    }


    private static byte[] buildStoredZlibStream(byte[] data) {
        byte[] stream = new byte[data.length + 11];
        stream[0] = 0x78;
        stream[1] = 0x01;
        stream[2] = 0x01;
        stream[3] = (byte) (data.length & 0xff);
        stream[4] = (byte) ((data.length >>> 8) & 0xff);
        int invertedLength = ~data.length;
        stream[5] = (byte) (invertedLength & 0xff);
        stream[6] = (byte) ((invertedLength >>> 8) & 0xff);
        System.arraycopy(data, 0, stream, 7, data.length);
        int a = 1;
        int b = 0;
        for (byte value : data) {
            a = (a + (value & 0xff)) % 65521;
            b = (b + a) % 65521;
        }
        int adler = (b << 16) | a;
        int offset = 7 + data.length;
        stream[offset] = (byte) (adler >>> 24);
        stream[offset + 1] = (byte) (adler >>> 16);
        stream[offset + 2] = (byte) (adler >>> 8);
        stream[offset + 3] = (byte) adler;
        return stream;
    }

    private static byte[] buildLoginBatchInner(int clientProtocol) {
        BinaryStream loginPacket = new BinaryStream();
        loginPacket.putByte((byte) ProtocolInfo.LOGIN_PACKET);
        loginPacket.putInt(clientProtocol);
        loginPacket.put(new byte[]{0x11, 0x22, 0x33, 0x44, 0x55});
        byte[] loginBytes = loginPacket.getBuffer();

        BinaryStream inner = new BinaryStream();
        inner.putUnsignedVarInt(loginBytes.length);
        inner.put(loginBytes);
        return inner.getBuffer();
    }

    private static int packetId(Network network, int protocol, Class<? extends DataPacket> packetClass) {
        return network.getPacketPool(protocol).getPacketId(packetClass);
    }

    private static Map<String, Player> mapOf(String identifier, Player player) {
        ConcurrentHashMap<String, Player> map = new ConcurrentHashMap<>();
        map.put(identifier, player);
        return map;
    }

    private static CapturingPlayer newCapturingPlayer(int protocol, boolean useUncompressedBatch) throws Exception {
        Unsafe unsafe = getUnsafe();
        CapturingPlayer player = (CapturingPlayer) unsafe.allocateInstance(CapturingPlayer.class);

        Field protocolField = Player.class.getDeclaredField("protocol");
        protocolField.setAccessible(true);
        protocolField.setInt(player, protocol);

        player.useUncompressedBatch = useUncompressedBatch;
        player.capturedAck = -1;
        return player;
    }

    private static TransportRakNetInterface newUnsafeTransportRakNetInterface(Network network, Map<String, Player> players) throws Exception {
        Unsafe unsafe = getUnsafe();
        TransportRakNetInterface interfaz = (TransportRakNetInterface) unsafe.allocateInstance(TransportRakNetInterface.class);

        setField(TransportRakNetInterface.class, interfaz, "network", network);
        setField(TransportRakNetInterface.class, interfaz, "players", players);
        return interfaz;
    }

    private static void setField(Class<?> clazz, Object target, String name, Object value) throws Exception {
        Field field = clazz.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Unsafe getUnsafe() throws Exception {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        return (Unsafe) unsafeField.get(null);
    }

    @Test
    @DisplayName("Transport 层应正确解析 0.12 的 0xFE 入站包")
    void handleRakMessageShouldParseLegacy012FePacket() throws Exception {
        int oldDebug = Nukkit.DEBUG;
        Nukkit.DEBUG = 0;
        try {
            Network network = new Network(null);
            int packetId = packetId(network, ProtocolInfo.v0_12_1, PlayStatusPacket.class);

            CapturingPlayer player = newCapturingPlayer(ProtocolInfo.v0_12_1, false);
            TransportRakNetInterface interfaz = newUnsafeTransportRakNetInterface(network, mapOf("legacy012", player));

            invokeHandleRakMessage(interfaz, "legacy012", new byte[]{(byte) 0xfe, (byte) packetId});

            assertNotNull(player.capturedPacket);
            assertTrue(player.capturedPacket instanceof PlayStatusPacket);
            assertEquals(ProtocolInfo.v0_12_1, player.capturedPacket.protocol);
        } finally {
            Nukkit.DEBUG = oldDebug;
        }
    }

    @Test
    @DisplayName("Transport 层应在未知协议时将 0.14 的 0x8E 包回退到 0.14 协议池")
    void handleRakMessageShouldParseLegacy0148ePacketWhenProtocolUnknown() throws Exception {
        int oldDebug = Nukkit.DEBUG;
        Nukkit.DEBUG = 0;
        try {
            Network network = new Network(null);
            int packetId = packetId(network, ProtocolInfo.v0_14_2, PlayStatusPacket.class);

            CapturingPlayer player = newCapturingPlayer(Integer.MAX_VALUE, false);
            TransportRakNetInterface interfaz = newUnsafeTransportRakNetInterface(network, mapOf("legacy014", player));

            invokeHandleRakMessage(interfaz, "legacy014", new byte[]{(byte) 0x8e, (byte) packetId});

            assertNotNull(player.capturedPacket);
            assertTrue(player.capturedPacket instanceof PlayStatusPacket);
            assertEquals(ProtocolInfo.v0_14_2, player.capturedPacket.protocol);
        } finally {
            Nukkit.DEBUG = oldDebug;
        }
    }

    @Test
    @DisplayName("Transport 层应按 1.0+ 未压缩格式解析 0xFE 入站包")
    void handleRakMessageShouldParseModernUncompressedFePacket() throws Exception {
        int oldDebug = Nukkit.DEBUG;
        Nukkit.DEBUG = 0;
        try {
            Network network = new Network(null);
            int packetId = packetId(network, ProtocolInfo.v1_0_0_0, PlayStatusPacket.class);

            CapturingPlayer player = newCapturingPlayer(ProtocolInfo.v1_0_0_0, true);
            TransportRakNetInterface interfaz = newUnsafeTransportRakNetInterface(network, mapOf("modern100", player));

            invokeHandleRakMessage(interfaz, "modern100", new byte[]{(byte) 0xfe, (byte) packetId});

            assertNotNull(player.capturedPacket);
            assertTrue(player.capturedPacket instanceof PlayStatusPacket);
            assertEquals(ProtocolInfo.v1_0_0_0, player.capturedPacket.protocol);
        } finally {
            Nukkit.DEBUG = oldDebug;
        }
    }

    @Test
    @DisplayName("Transport 层未知协议下的 0xFE+zlib 入站包应回落为 BatchPacket")
    void getPacketShouldTreatFeZlibPayloadAsBatchPacketWhenProtocolUnknown() throws Exception {
        int oldDebug = Nukkit.DEBUG;
        Nukkit.DEBUG = 0;
        try {
            Network network = new Network(null);
            CapturingPlayer player = newCapturingPlayer(Integer.MAX_VALUE, false);
            TransportRakNetInterface interfaz = newUnsafeTransportRakNetInterface(network, mapOf("zlib-unknown", player));

            byte[] compressedPayload = Zlib.deflate(new byte[]{0x01, 0x05, 0x06, 0x07, 0x08});
            byte[] incoming = Binary.appendBytes((byte) 0xfe, compressedPayload);

            DataPacket packet = invokeGetPacket(interfaz, player, incoming);
            assertNotNull(packet);
            assertTrue(packet instanceof BatchPacket);
            assertEquals(Integer.MAX_VALUE, packet.protocol);

            packet.decode();
            assertArrayEquals(compressedPayload, ((BatchPacket) packet).payload);
        } finally {
            Nukkit.DEBUG = oldDebug;
        }
    }

    @Test
    @DisplayName("Transport 层 notifyPlayerAck 应只通知对应连接玩家")
    void notifyPlayerAckShouldNotifyMatchedPlayerOnly() throws Exception {
        Network network = new Network(null);
        CapturingPlayer player = newCapturingPlayer(ProtocolInfo.v1_1_0, true);
        TransportRakNetInterface interfaz = newUnsafeTransportRakNetInterface(network, mapOf("peer-ack", player));

        invokeNotifyPlayerAck(interfaz, "peer-ack", 77);
        assertEquals(77, player.capturedAck);

        invokeNotifyPlayerAck(interfaz, "unknown-peer", 99);
        assertEquals(77, player.capturedAck);
    }

    @Test
    @DisplayName("Transport 层未知协议登录批应按 VarInt 长度解析并覆盖 0.16.0/1.0.0.0/1.0.7")
    void unknownProtocolLoginBatchShouldDetectProtocolFor016To107() throws Exception {
        int oldDebug = Nukkit.DEBUG;
        Nukkit.DEBUG = 0;
        try {
            Network network = new Network(null);
            for (int clientProtocol : new int[]{ProtocolInfo.v0_16_0, ProtocolInfo.v1_0_0_0, ProtocolInfo.v1_0_4, ProtocolInfo.v1_0_6, ProtocolInfo.v1_0_7}) {
                byte[] inner = buildLoginBatchInner(clientProtocol);
                byte[] compressed = Zlib.deflate(inner);
                BinaryStream wire = new BinaryStream();
                wire.putByte((byte) 0xfe);
                wire.putByte((byte) 0x06);
                wire.putUnsignedVarInt(compressed.length);
                wire.put(compressed);

                CapturingPlayer player = newCapturingPlayer(Integer.MAX_VALUE, false);
                TransportRakNetInterface interfaz = newUnsafeTransportRakNetInterface(network, mapOf("login-" + clientProtocol, player));

                DataPacket packet = invokeGetPacket(interfaz, player, wire.getBuffer());
                assertNotNull(packet);
                assertTrue(packet instanceof BatchPacket);
                assertEquals(Integer.MAX_VALUE, packet.protocol);

                packet.decode();
                byte[] payload = ((BatchPacket) packet).payload;
                assertArrayEquals(compressed, payload);
                assertArrayEquals(inner, Zlib.inflate(payload));
                assertEquals(clientProtocol, invokeDetectProtocolFromBatchData(network, inner));
            }
        } finally {
            Nukkit.DEBUG = oldDebug;
        }
    }


    @Test
    @DisplayName("Transport 层 未知协议批处理应支持多字节 VarInt 长度且不与 zlib 头嗅探冲突")
    void unknownProtocolBatchShouldHandleMultiByteVarIntLength() throws Exception {
        int oldDebug = Nukkit.DEBUG;
        Nukkit.DEBUG = 0;
        try {
            Network network = new Network(null);
            for (int totalLength : new int[]{200, 3592}) {
                byte[] raw = new byte[totalLength - 11];
                for (int i = 0; i < raw.length; i++) {
                    raw[i] = (byte) (i * 31 + 7);
                }
                byte[] compressed = buildStoredZlibStream(raw);
                byte[] prefix = Binary.writeUnsignedVarInt(compressed.length);
                assertEquals(totalLength, compressed.length);
                assertTrue(prefix.length > 1, "length prefix must be multi-byte");
                if (totalLength == 3592) {
                    assertTrue(Zlib.hasZlibHeader(prefix), "prefix must collide with zlib header sniff");
                }
                BinaryStream wire = new BinaryStream();
                wire.putByte((byte) 0xfe);
                wire.putByte((byte) 0x06);
                wire.put(prefix);
                wire.put(compressed);

                CapturingPlayer player = newCapturingPlayer(Integer.MAX_VALUE, false);
                TransportRakNetInterface interfaz = newUnsafeTransportRakNetInterface(network, mapOf("transport-varint-" + totalLength, player));

                DataPacket packet = invokeGetPacket(interfaz, player, wire.getBuffer());
                assertNotNull(packet);
                assertTrue(packet instanceof BatchPacket);
                assertEquals(Integer.MAX_VALUE, packet.protocol);

                packet.decode();
                byte[] payload = ((BatchPacket) packet).payload;
                assertArrayEquals(compressed, payload);
                assertArrayEquals(raw, Zlib.inflate(payload));
            }
        } finally {
            Nukkit.DEBUG = oldDebug;
        }
    }

    @Test
    @DisplayName("Transport 层未知协议下 0.15 登录批应跳过 6 字节头部")
    void unknownProtocolLegacy015BatchShouldSkipSixByteHeader() throws Exception {
        int oldDebug = Nukkit.DEBUG;
        Nukkit.DEBUG = 0;
        try {
            Network network = new Network(null);
            byte[] compressed = Zlib.deflate(new byte[]{0x01, 0x05, 0x06, 0x07, 0x08});
            byte[] wire = Binary.appendBytes(
                    new byte[]{(byte) 0xfe, 0x06},
                    Binary.writeInt(compressed.length),
                    compressed
            );

            CapturingPlayer player = newCapturingPlayer(Integer.MAX_VALUE, false);
            TransportRakNetInterface interfaz = newUnsafeTransportRakNetInterface(network, mapOf("login-015", player));

            DataPacket packet = invokeGetPacket(interfaz, player, wire);
            assertNotNull(packet);
            assertTrue(packet instanceof BatchPacket);
            assertEquals(Integer.MAX_VALUE, packet.protocol);
            assertEquals(6, packet.getOffset());

            packet.decode();
            assertArrayEquals(compressed, ((BatchPacket) packet).payload);
        } finally {
            Nukkit.DEBUG = oldDebug;
        }
    }

    @Test
    @DisplayName("Transport 层 0.16.0–1.0.8 入站批应按 [FE][06][uvarint 长度][payload] 解析")
    void knownModernProtocolBatchShouldSkipVarIntLength() throws Exception {
        int oldDebug = Nukkit.DEBUG;
        Nukkit.DEBUG = 0;
        try {
            for (int protocol : new int[]{ProtocolInfo.v0_16_0, ProtocolInfo.v1_0_0, ProtocolInfo.v1_0_4, ProtocolInfo.v1_0_6, ProtocolInfo.v1_0_8}) {
                Network network = new Network(null);
                byte[] compressed = Zlib.deflate(new byte[]{0x01, 0x05, 0x06, 0x07, 0x08});
                BinaryStream wire = new BinaryStream();
                wire.putByte((byte) 0xfe);
                wire.putByte((byte) 0x06);
                wire.putUnsignedVarInt(compressed.length);
                wire.put(compressed);

                CapturingPlayer player = newCapturingPlayer(protocol, false);
                TransportRakNetInterface interfaz = newUnsafeTransportRakNetInterface(network, mapOf("modern-" + protocol, player));

                DataPacket packet = invokeGetPacket(interfaz, player, wire.getBuffer());
                assertNotNull(packet);
                assertTrue(packet instanceof BatchPacket);
                assertEquals(protocol, packet.protocol);
                assertEquals(2, packet.getOffset());

                packet.decode();
                assertArrayEquals(compressed, ((BatchPacket) packet).payload);
            }
        } finally {
            Nukkit.DEBUG = oldDebug;
        }
    }

    @Test
    @DisplayName("Transport 层短批处理包 [FE][06] 不应因 start 越过缓冲区而抛异常")
    void shortBatchHeaderShouldNotOverrunBuffer() throws Exception {
        int oldDebug = Nukkit.DEBUG;
        Nukkit.DEBUG = 0;
        try {
            Network network = new Network(null);
            byte[] shortFrame = new byte[]{(byte) 0xfe, 0x06};

            CapturingPlayer player015 = newCapturingPlayer(ProtocolInfo.v0_15_10, false);
            DataPacket packet015 = invokeGetPacket(newUnsafeTransportRakNetInterface(network, mapOf("short-015", player015)), player015, shortFrame);
            assertNotNull(packet015);
            assertTrue(packet015 instanceof BatchPacket);
            assertEquals(1, packet015.getOffset());

            CapturingPlayer playerUnknown = newCapturingPlayer(Integer.MAX_VALUE, false);
            DataPacket packetUnknown = invokeGetPacket(newUnsafeTransportRakNetInterface(network, mapOf("short-unknown", playerUnknown)), playerUnknown, shortFrame);
            assertNotNull(packetUnknown);
            assertTrue(packetUnknown instanceof BatchPacket);
            assertEquals(1, packetUnknown.getOffset());

            CapturingPlayer player016 = newCapturingPlayer(ProtocolInfo.v0_16_0, false);
            DataPacket packet016 = invokeGetPacket(newUnsafeTransportRakNetInterface(network, mapOf("short-016", player016)), player016, shortFrame);
            assertNotNull(packet016);
            assertTrue(packet016 instanceof BatchPacket);
            assertEquals(2, packet016.getOffset());
        } finally {
            Nukkit.DEBUG = oldDebug;
        }
    }

    @Test
    @DisplayName("Transport 层出站批处理缓冲应按协议生成 0.15 int32、0.16–1.0.8 VarInt 与 1.1+ 原始 payload")
    void buildBatchBufferShouldMatchProtocolLayout() throws Exception {
        byte[] payload = new byte[200];
        for (int i = 0; i < payload.length; i++) {
            payload[i] = (byte) i;
        }
        byte[] legacy015 = Binary.appendBytes(new byte[]{0x06}, Binary.writeInt(payload.length), payload);
        byte[] modern = Binary.appendBytes(new byte[]{0x06}, Binary.writeUnsignedVarInt(payload.length), payload);

        assertAll(
                () -> assertArrayEquals(legacy015, invokeBuildBatchBuffer(ProtocolInfo.v0_15_10, payload)),
                () -> assertArrayEquals(modern, invokeBuildBatchBuffer(ProtocolInfo.v0_16_0, payload)),
                () -> assertArrayEquals(modern, invokeBuildBatchBuffer(ProtocolInfo.v1_0_0, payload)),
                () -> assertArrayEquals(modern, invokeBuildBatchBuffer(ProtocolInfo.v1_0_4, payload)),
                () -> assertArrayEquals(modern, invokeBuildBatchBuffer(ProtocolInfo.v1_0_6, payload)),
                // 108 无客户端二进制，按 105 阈值推断
                () -> assertArrayEquals(modern, invokeBuildBatchBuffer(ProtocolInfo.v1_0_8, payload)),
                () -> assertArrayEquals(payload, invokeBuildBatchBuffer(ProtocolInfo.v1_1_0, payload)),
                () -> assertArrayEquals(payload, invokeBuildBatchBuffer(ProtocolInfo.v1_1_3, payload)),
                () -> assertArrayEquals(Binary.appendBytes((byte) 0xfe, legacy015),
                        Binary.appendBytes((byte) 0xfe, invokeBuildBatchBuffer(ProtocolInfo.v0_15_10, payload))),
                () -> assertArrayEquals(Binary.appendBytes((byte) 0xfe, modern),
                        Binary.appendBytes((byte) 0xfe, invokeBuildBatchBuffer(ProtocolInfo.v1_0_8, payload)))
        );
    }

    private static final class CapturingPlayer extends Player {
        private DataPacket capturedPacket;
        private int capturedAck;

        private CapturingPlayer() {
            super(null, 0L, "", 0);
            throw new UnsupportedOperationException();
        }

        @Override
        public void handleDataPacket(DataPacket packet) {
            this.capturedPacket = packet;
        }

        @Override
        public void notifyACK(int identification) {
            this.capturedAck = identification;
        }
    }
}
