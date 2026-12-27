package cn.nukkit.test;

import cn.nukkit.Server;
import cn.nukkit.network.Network;
import cn.nukkit.network.protocol.BatchPacket;
import cn.nukkit.network.protocol.ProtocolInfo;
import cn.nukkit.utils.Binary;
import cn.nukkit.utils.Zlib;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Batch Packet Modern Protocol")
class BatchPacketModernProtocolTest {

    private Server previousServer;

    @BeforeEach
    void installServerFixture() throws Exception {
        Field instanceField = Server.class.getDeclaredField("instance");
        instanceField.setAccessible(true);
        this.previousServer = (Server) instanceField.get(null);

        Unsafe unsafe = getUnsafe();
        Server server = (Server) unsafe.allocateInstance(Server.class);
        setField(Server.class, server, "network", new Network(null));
        instanceField.set(null, server);
    }

    @AfterEach
    void restoreServerFixture() throws Exception {
        Field instanceField = Server.class.getDeclaredField("instance");
        instanceField.setAccessible(true);
        instanceField.set(null, this.previousServer);
    }

    private static Unsafe getUnsafe() throws Exception {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        return (Unsafe) unsafeField.get(null);
    }

    private static void setField(Class<?> owner, Object target, String name, Object value) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static byte[] newPatternPayload(int length) {
        byte[] payload = new byte[length];
        for (int i = 0; i < length; i++) {
            payload[i] = (byte) (i * 31 + 7);
        }
        return payload;
    }

    @Test
    @DisplayName("0.15.x BatchPacket.encode 应写出 [0x06][int32BE 长度][payload]")
    void batchEncodeShouldUseInt32LengthOn015() throws Exception {
        for (int protocol : new int[]{ProtocolInfo.v0_15_0, ProtocolInfo.v0_15_10}) {
            byte[] payload = new byte[200];
            for (int i = 0; i < payload.length; i++) {
                payload[i] = (byte) i;
            }
            BatchPacket packet = new BatchPacket();
            packet.protocol = protocol;
            packet.payload = payload;
            packet.encode();

            byte[] expected = Binary.appendBytes((byte) 0x06, Binary.writeInt(payload.length), payload);
            assertArrayEquals(expected, packet.getBuffer(), "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("0.16.0–1.0.8 BatchPacket 应使用 [0x06][uvarint 长度][payload] 且可还原")
    void batchEncodeAndDecodeShouldUseUnsignedVarIntLengthOn016To108() throws Exception {
        // 108 无客户端二进制，按协议 105 的阈值推断
        int[] protocols = {
                ProtocolInfo.v0_16_0,
                ProtocolInfo.v1_0_0_0,
                ProtocolInfo.v1_0_0,
                ProtocolInfo.v1_0_4,
                ProtocolInfo.v1_0_5,
                ProtocolInfo.v1_0_6,
                ProtocolInfo.v1_0_7,
                ProtocolInfo.v1_0_8
        };
        for (int protocol : protocols) {
            for (byte[] payload : new byte[][]{new byte[]{10, 20, 30}, newPatternPayload(200)}) {
                BatchPacket packet = new BatchPacket();
                packet.protocol = protocol;
                packet.payload = payload;
                packet.encode();

                byte[] expected = Binary.appendBytes((byte) 0x06, Binary.writeUnsignedVarInt(payload.length), payload);
                byte[] encoded = packet.getBuffer();
                assertArrayEquals(expected, encoded, "protocol=" + protocol + ", length=" + payload.length);

                BatchPacket decoded = new BatchPacket();
                decoded.protocol = protocol;
                decoded.setBuffer(Arrays.copyOfRange(encoded, 1, encoded.length), 0);
                decoded.decode();
                assertArrayEquals(payload, decoded.payload, "protocol=" + protocol + ", length=" + payload.length);
            }
        }
    }

    @Test
    @DisplayName("1.1.0/1.1.3 BatchPacket.encode 应输出空 buffer 且 decode 直接接收裸 payload")
    void batchEncodeShouldBeEmptyAndDecodeRawPayloadOn110And113() throws Exception {
        byte[] payload = Zlib.deflate(new byte[]{1, 2, 3, 4, 5});
        for (int protocol : new int[]{ProtocolInfo.v1_1_0, ProtocolInfo.v1_1_3}) {
            BatchPacket packet = new BatchPacket();
            packet.protocol = protocol;
            packet.payload = payload;
            packet.encode();
            assertArrayEquals(new byte[0], packet.getBuffer(), "protocol=" + protocol);

            BatchPacket decoded = new BatchPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(payload, 0);
            decoded.decode();
            assertArrayEquals(payload, decoded.payload, "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("未知协议 BatchPacket.decode 应依次处理 zlib 头、int32 长度与 VarInt 长度")
    void batchDecodeUnknownProtocolShouldSupportZlibInt32AndVarIntLayouts() throws Exception {
        byte[] rawPayload = new byte[]{1, 2, 3, 4, 5};
        byte[] compressed = Zlib.deflate(rawPayload);

        BatchPacket zlibPacket = new BatchPacket();
        zlibPacket.protocol = Integer.MAX_VALUE;
        zlibPacket.setBuffer(compressed, 0);
        zlibPacket.decode();
        assertArrayEquals(compressed, zlibPacket.payload);

        // Legacy 0.12 风格 int32BE 长度：payload {10, 20, 30}
        byte[] legacy012Frame = new byte[]{0, 0, 0, 3, 10, 20, 30};
        BatchPacket legacy012Packet = new BatchPacket();
        legacy012Packet.protocol = Integer.MAX_VALUE;
        legacy012Packet.setBuffer(legacy012Frame, 0);
        legacy012Packet.decode();
        assertArrayEquals(new byte[]{10, 20, 30}, legacy012Packet.payload);

        // int32 路径必须先于 VarInt：即使 payload 以 zlib 头开头也应按 int32 长度切分
        byte[] int32ZlibFrame = Binary.appendBytes(Binary.writeInt(compressed.length), compressed);
        BatchPacket int32Packet = new BatchPacket();
        int32Packet.protocol = Integer.MAX_VALUE;
        int32Packet.setBuffer(int32ZlibFrame, 0);
        int32Packet.decode();
        assertArrayEquals(compressed, int32Packet.payload);

        // 0.16–1.0.8 VarInt 长度 + zlib payload
        byte[] varIntFrame = Binary.appendBytes(Binary.writeUnsignedVarInt(compressed.length), compressed);
        BatchPacket varIntPacket = new BatchPacket();
        varIntPacket.protocol = Integer.MAX_VALUE;
        varIntPacket.setBuffer(varIntFrame, 0);
        varIntPacket.decode();
        assertArrayEquals(compressed, varIntPacket.payload);

        BatchPacket encodeUnknown = new BatchPacket();
        encodeUnknown.protocol = Integer.MAX_VALUE;
        encodeUnknown.payload = compressed;
        encodeUnknown.encode();
        assertArrayEquals(new byte[0], encodeUnknown.getBuffer());
    }
}
