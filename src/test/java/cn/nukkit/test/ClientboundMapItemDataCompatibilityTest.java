package cn.nukkit.test;

import cn.nukkit.network.protocol.ClientboundMapItemDataPacket;
import cn.nukkit.network.protocol.ProtocolInfo;
import cn.nukkit.utils.BinaryStream;
import cn.nukkit.utils.Utils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ClientboundMapItemDataPacket 0.14/0.15 与 0.16+ 兼容布局")
class ClientboundMapItemDataCompatibilityTest {

    private static final int[] ALL_PROTOCOLS = {
            ProtocolInfo.v0_14_0, ProtocolInfo.v0_14_1, ProtocolInfo.v0_14_2, ProtocolInfo.v0_14_3,
            ProtocolInfo.v0_15_0, ProtocolInfo.v0_15_4, ProtocolInfo.v0_15_9, ProtocolInfo.v0_15_10,
            ProtocolInfo.v0_16_0, ProtocolInfo.v1_0_0_0, ProtocolInfo.v1_0_0, ProtocolInfo.v1_0_4,
            ProtocolInfo.v1_0_5, ProtocolInfo.v1_0_6, ProtocolInfo.v1_0_7, ProtocolInfo.v1_0_8,
            ProtocolInfo.v1_1_0, ProtocolInfo.v1_1_1, ProtocolInfo.v1_1_2, ProtocolInfo.v1_1_3
    };

    @Test
    @DisplayName("完整地图包应按 0.16 阈值逐字节匹配旧版定长与现代 VarInt 布局")
    void fullPacketShouldUseVersionedWireLayout() {
        Scenario scenario = new Scenario();
        scenario.mapId = 0x0102030405060708L;
        scenario.eids = new int[]{7, 0x12345678};
        scenario.scale = 9;
        scenario.decorators.add(decorator((byte) 2, (byte) 9, (byte) 1, (byte) -2, "Aé", new Color(0x11, 0x22, 0x33)));
        scenario.decorators.add(decorator((byte) 10, (byte) 14, (byte) -5, (byte) 7, "x", new Color(0x44, 0x55, 0x66)));
        scenario.width = 2;
        scenario.height = 2;
        scenario.offsetX = 1;
        scenario.offsetZ = -2;
        scenario.colors = new int[]{0x11223344, 0x55667788};

        for (int protocol : ALL_PROTOCOLS) {
            byte[] payload = encodePayload(packetFrom(scenario, protocol));
            assertArrayEquals(expectedPayload(scenario, protocol), payload, "protocol " + protocol);

            if (protocol < ProtocolInfo.v0_16_0) {
                assertArrayEquals(new byte[]{0, 0, 0, 0x0E}, Arrays.copyOfRange(payload, 8, 12),
                        "legacy update protocol " + protocol);
            } else {
                long zigzagMapId = (scenario.mapId << 1) ^ (scenario.mapId >> 63);
                assertEquals((byte) 0x0E, payload[unsignedVarIntLength(zigzagMapId)],
                        "modern update protocol " + protocol);
            }
        }
    }

    @Test
    @DisplayName("eids 计数应包含 mapId 槽位且只追加附加 ID")
    void eidsShouldIncludeMapIdSlotAndOnlyWriteExtraIds() {
        Scenario scenario = new Scenario();
        scenario.mapId = 1;
        scenario.eids = new int[]{2, 3};
        scenario.scale = 4; // update 只有 0x08，不应写 scale

        byte[] legacy = {
                0, 0, 0, 0, 0, 0, 0, 1,
                0, 0, 0, 8,
                3,
                0, 0, 0, 0, 0, 0, 0, 2,
                0, 0, 0, 0, 0, 0, 0, 3
        };
        byte[] modern = {0x02, 0x08, 0x03, 0x04, 0x06};

        for (int protocol : new int[]{45, 46, 60, 70, 81, 84}) {
            assertArrayEquals(legacy, encodePayload(packetFrom(scenario, protocol)), "protocol " + protocol);
        }
        for (int protocol : new int[]{91, 92, 100, 107, 108, 110, 113}) {
            assertArrayEquals(modern, encodePayload(packetFrom(scenario, protocol)), "protocol " + protocol);
        }
    }

    @Test
    @DisplayName("0.16+ 附加 eid 应按 64 位 zigzag VarLong 编码")
    void modernEidsShouldUse64BitZigZagVarLong() {
        Scenario scenario = new Scenario();
        scenario.mapId = 0;
        scenario.eids = new int[]{Integer.MIN_VALUE};

        byte[] legacy = {
                0, 0, 0, 0, 0, 0, 0, 0,
                0, 0, 0, 8,
                2,
                (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0x80, 0, 0, 0
        };
        byte[] modern = {0x00, 0x08, 0x02, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x0F};

        assertArrayEquals(legacy, encodePayload(packetFrom(scenario, ProtocolInfo.v0_15_10)));
        assertArrayEquals(modern, encodePayload(packetFrom(scenario, ProtocolInfo.v1_0_8)));
    }

    @Test
    @DisplayName("装饰物应按版本写 label 与 color")
    void decorationsShouldEncodeVersionSpecificFields() {
        Scenario scenario = new Scenario();
        scenario.mapId = 5;
        scenario.scale = 3;
        scenario.decorators.add(decorator((byte) 2, (byte) 9, (byte) 1, (byte) 2, "X", new Color(0x11, 0x22, 0x33)));

        byte[] before0142 = {
                0, 0, 0, 0, 0, 0, 0, 5,
                0, 0, 0, 4,
                3,
                0, 0, 0, 1,
                0, 0x29,
                1, 2
        };
        byte[] from0142 = {
                0, 0, 0, 0, 0, 0, 0, 5,
                0, 0, 0, 4,
                3,
                0, 0, 0, 1,
                0, 0x29,
                1, 2,
                0, 1, 'X'
        };
        byte[] modern = {
                0x0A, 0x04, 0x03, 0x01, 0x52, 0x01, 0x02, 0x01, 0x58,
                0x33, 0x22, 0x11, (byte) 0xFF
        };

        for (int protocol : new int[]{45, 46}) {
            assertArrayEquals(before0142, encodePayload(packetFrom(scenario, protocol)), "protocol " + protocol);
        }
        for (int protocol : new int[]{60, 70, 81, 82, 83, 84}) {
            assertArrayEquals(from0142, encodePayload(packetFrom(scenario, protocol)), "protocol " + protocol);
        }
        for (int protocol : new int[]{91, 92, 100, 107, 108, 110, 113}) {
            assertArrayEquals(modern, encodePayload(packetFrom(scenario, protocol)), "protocol " + protocol);
        }

        for (int protocol : ALL_PROTOCOLS) {
            assertArrayEquals(expectedPayload(scenario, protocol),
                    encodePayload(packetFrom(scenario, protocol)), "protocol " + protocol);
        }
    }

    @Test
    @DisplayName("0.14.2 起 label 长度应按 UTF-8 字节数编码")
    void labelLengthShouldBeUtf8ByteLength() {
        Scenario scenario = new Scenario();
        scenario.mapId = 5;
        scenario.scale = 3;
        scenario.decorators.add(decorator((byte) 2, (byte) 9, (byte) 1, (byte) 2, "Aé", new Color(0x11, 0x22, 0x33)));

        byte[] legacyPayload = encodePayload(packetFrom(scenario, ProtocolInfo.v0_14_2));
        assertArrayEquals(new byte[]{0, 3, 0x41, (byte) 0xC3, (byte) 0xA9},
                Arrays.copyOfRange(legacyPayload, 21, 26));

        byte[] modernPayload = encodePayload(packetFrom(scenario, ProtocolInfo.v1_0_8));
        assertArrayEquals(new byte[]{3, 0x41, (byte) 0xC3, (byte) 0xA9},
                Arrays.copyOfRange(modernPayload, 7, 11));
        assertArrayEquals(expectedPayload(scenario, ProtocolInfo.v0_14_2), legacyPayload);
        assertArrayEquals(expectedPayload(scenario, ProtocolInfo.v1_0_8), modernPayload);
    }

    @Test
    @DisplayName("texture 头部字段应按 0.16 阈值切换定长 int 与 VarInt")
    void textureHeaderShouldUseVersionedIntegerEncoding() {
        Scenario scenario = new Scenario();
        scenario.mapId = 0;
        scenario.scale = 1;
        scenario.width = 2;
        scenario.height = 3;
        scenario.offsetX = -3;
        scenario.offsetZ = 1000;
        scenario.colors = new int[]{1, 2, 3, 4, 5, 6};

        byte[] legacyPayload = encodePayload(packetFrom(scenario, ProtocolInfo.v0_14_0));
        assertArrayEquals(new byte[]{
                        0, 0, 0, 2,
                        0, 0, 0, 3,
                        (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFD,
                        0, 0, 0x03, (byte) 0xE8
                },
                Arrays.copyOfRange(legacyPayload, 13, 29));
        assertArrayEquals(expectedPayload(scenario, ProtocolInfo.v0_14_0), legacyPayload);

        byte[] modernPayload = encodePayload(packetFrom(scenario, ProtocolInfo.v1_0_8));
        assertArrayEquals(new byte[]{0x04, 0x06, 0x05, (byte) 0xD0, 0x0F},
                Arrays.copyOfRange(modernPayload, 3, 8));
        assertArrayEquals(expectedPayload(scenario, ProtocolInfo.v1_0_8), modernPayload);
    }

    @Test
    @DisplayName("texture 颜色数量固定为 width*height 并处理补齐与截断")
    void textureColorsShouldFollowWidthTimesHeight() {
        Scenario padding = new Scenario();
        padding.mapId = 0;
        padding.width = 2;
        padding.height = 2;
        padding.colors = new int[]{0x11223344};
        byte[] paddingLegacy = encodePayload(packetFrom(padding, ProtocolInfo.v0_14_0));
        assertArrayEquals(new byte[]{
                        0x44, 0x33, 0x22, 0x11,
                        0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
                },
                Arrays.copyOfRange(paddingLegacy, paddingLegacy.length - 16, paddingLegacy.length));
        for (int protocol : ALL_PROTOCOLS) {
            assertArrayEquals(expectedPayload(padding, protocol),
                    encodePayload(packetFrom(padding, protocol)), "padding protocol " + protocol);
        }

        Scenario truncation = new Scenario();
        truncation.mapId = 0;
        truncation.width = 1;
        truncation.height = 2;
        truncation.colors = new int[]{1, 2, 3};
        byte[] truncationLegacy = encodePayload(packetFrom(truncation, ProtocolInfo.v0_14_0));
        assertEquals(37, truncationLegacy.length);
        assertArrayEquals(new byte[]{1, 0, 0, 0, 2, 0, 0, 0},
                Arrays.copyOfRange(truncationLegacy, 29, 37));
        byte[] truncationModern = encodePayload(packetFrom(truncation, ProtocolInfo.v1_0_8));
        assertEquals(9, truncationModern.length);
        assertArrayEquals(new byte[]{0x01, 0x02}, Arrays.copyOfRange(truncationModern, 7, 9));
        for (int protocol : ALL_PROTOCOLS) {
            assertArrayEquals(expectedPayload(truncation, protocol),
                    encodePayload(packetFrom(truncation, protocol)), "truncation protocol " + protocol);
        }

        Scenario zeroWidth = new Scenario();
        zeroWidth.mapId = 0;
        zeroWidth.width = 0;
        zeroWidth.height = 5;
        zeroWidth.colors = new int[]{7};
        byte[] zeroWidthLegacy = encodePayload(packetFrom(zeroWidth, ProtocolInfo.v0_14_0));
        byte[] zeroWidthModern = encodePayload(packetFrom(zeroWidth, ProtocolInfo.v1_0_8));
        assertEquals(29, zeroWidthLegacy.length);
        assertEquals(7, zeroWidthModern.length);
        assertArrayEquals(expectedPayload(zeroWidth, ProtocolInfo.v0_14_0), zeroWidthLegacy);
        assertArrayEquals(expectedPayload(zeroWidth, ProtocolInfo.v1_0_8), zeroWidthModern);

        Scenario zeroHeight = new Scenario();
        zeroHeight.mapId = 0;
        zeroHeight.width = 5;
        zeroHeight.height = 0;
        zeroHeight.colors = new int[]{7};
        byte[] zeroHeightLegacy = encodePayload(packetFrom(zeroHeight, ProtocolInfo.v0_14_0));
        byte[] zeroHeightModern = encodePayload(packetFrom(zeroHeight, ProtocolInfo.v1_0_8));
        assertEquals(29, zeroHeightLegacy.length);
        assertEquals(7, zeroHeightModern.length);
        assertArrayEquals(expectedPayload(zeroHeight, ProtocolInfo.v0_14_0), zeroHeightLegacy);
        assertArrayEquals(expectedPayload(zeroHeight, ProtocolInfo.v1_0_8), zeroHeightModern);

        Scenario singlePixel = new Scenario();
        singlePixel.mapId = 0;
        singlePixel.width = 1;
        singlePixel.height = 1;
        singlePixel.colors = new int[]{9, 8};
        byte[] singleLegacy = encodePayload(packetFrom(singlePixel, ProtocolInfo.v0_14_0));
        assertEquals(33, singleLegacy.length);
        assertArrayEquals(new byte[]{9, 0, 0, 0},
                Arrays.copyOfRange(singleLegacy, 29, 33));
        for (int protocol : ALL_PROTOCOLS) {
            assertArrayEquals(expectedPayload(singlePixel, protocol),
                    encodePayload(packetFrom(singlePixel, protocol)), "single pixel protocol " + protocol);
        }
    }

    @Test
    @DisplayName("texture 负 int 颜色高于 0.16 时应按 32 位无符号 VarInt 编码")
    void negativeColorsShouldUseUnsigned32BitVarIntFrom0160() {
        Scenario scenario = new Scenario();
        scenario.mapId = 0;
        scenario.width = 1;
        scenario.height = 1;
        scenario.colors = new int[]{0xFF112233};

        byte[] legacyPayload = encodePayload(packetFrom(scenario, ProtocolInfo.v0_14_0));
        assertEquals(33, legacyPayload.length);
        assertArrayEquals(new byte[]{0x33, 0x22, 0x11, (byte) 0xFF},
                Arrays.copyOfRange(legacyPayload, 29, 33));

        byte[] modernPayload = encodePayload(packetFrom(scenario, ProtocolInfo.v1_0_8));
        assertEquals(12, modernPayload.length);
        assertEquals(0x0F, modernPayload[11] & 0xFF);
        for (int protocol : ALL_PROTOCOLS) {
            assertArrayEquals(expectedPayload(scenario, protocol),
                    encodePayload(packetFrom(scenario, protocol)), "protocol " + protocol);
        }
    }

    @Test
    @DisplayName("image 纹理应按 width*height 取像素并在编码后 flush")
    void imageTextureShouldIteratePixelsAndFlush() {
        for (int protocol : ALL_PROTOCOLS) {
            TrackingImage image = new TrackingImage(2, 1);
            image.setRGB(0, 0, 0xFFFF0000);
            image.setRGB(1, 0, 0xFF0000FF);

            Scenario scenario = new Scenario();
            scenario.mapId = 0;
            scenario.width = 2;
            scenario.height = 1;
            scenario.image = image;

            byte[] expected = expectedPayload(scenario, protocol);
            byte[] actual = encodePayload(packetFrom(scenario, protocol));
            assertArrayEquals(expected, actual, "protocol " + protocol);
            assertTrue(image.flushed, "flush protocol " + protocol);

            if (protocol == ProtocolInfo.v0_14_0) {
                assertEquals(37, actual.length);
                assertArrayEquals(new byte[]{
                                (byte) 0xFF, 0, 0, (byte) 0xFF,
                                0, 0, (byte) 0xFF, (byte) 0xFF
                        },
                        Arrays.copyOfRange(actual, 29, 37));
            }
        }
    }

    @Test
    @DisplayName("update 位掩码 0.16 前为 4 字节大端 int，之后为 UnsignedVarInt")
    void updateMaskShouldUseVersionedIntegerEncoding() {
        for (int protocol : ALL_PROTOCOLS) {
            Scenario eidsOnly = new Scenario();
            eidsOnly.mapId = 0;
            eidsOnly.scale = 9;
            eidsOnly.eids = new int[]{1};

            Scenario decorationsOnly = new Scenario();
            decorationsOnly.mapId = 0;
            decorationsOnly.scale = 9;
            decorationsOnly.decorators.add(decorator((byte) 2, (byte) 3, (byte) 1, (byte) 2, "x", new Color(1, 2, 3)));

            Scenario textureOnly = new Scenario();
            textureOnly.mapId = 0;
            textureOnly.scale = 9;
            textureOnly.width = 1;
            textureOnly.height = 1;
            textureOnly.colors = new int[]{1};

            Scenario all = new Scenario();
            all.mapId = 0;
            all.scale = 9;
            all.eids = new int[]{1};
            all.decorators.add(decorator((byte) 2, (byte) 3, (byte) 1, (byte) 2, "x", new Color(1, 2, 3)));
            all.width = 1;
            all.height = 1;
            all.colors = new int[]{1};

            assertUpdate(protocol, eidsOnly, 0x08);
            assertUpdate(protocol, decorationsOnly, 0x04);
            assertUpdate(protocol, textureOnly, 0x02);
            assertUpdate(protocol, all, 0x0E);
        }
    }

    @Test
    @DisplayName("协议 108 按 0.16+ 阈值走现代布局（推断，缺少 108 客户端二进制）")
    void protocol108ShouldUseModernLayoutByThresholdInference() {
        // 1.0.8（协议 108）在差异证据中没有对应客户端二进制，只能按 >=91 阈值推断；
        // Java 侧 108 与 105/107 共用 pool105 且 isBefore0160(108) == false。
        assertFalse(ProtocolInfo.isBefore0160(ProtocolInfo.v1_0_8));
        assertEquals(ProtocolInfo.v1_0_5, ProtocolInfo.getPacketPoolProtocol(ProtocolInfo.v1_0_8));

        Scenario scenario = new Scenario();
        scenario.mapId = 0x1122334455667788L;
        scenario.eids = new int[]{5, -2};
        scenario.scale = 2;
        scenario.decorators.add(decorator((byte) 4, (byte) 7, (byte) 3, (byte) 4, "Z", new Color(0x12, 0x34, 0x56)));
        scenario.width = 2;
        scenario.height = 1;
        scenario.offsetX = -1;
        scenario.offsetZ = 2;
        scenario.colors = new int[]{0x01020304, 0x05060708};

        byte[] at107 = encodePayload(packetFrom(scenario, ProtocolInfo.v1_0_7));
        byte[] at108 = encodePayload(packetFrom(scenario, ProtocolInfo.v1_0_8));
        byte[] at110 = encodePayload(packetFrom(scenario, ProtocolInfo.v1_1_0));
        byte[] at113 = encodePayload(packetFrom(scenario, ProtocolInfo.v1_1_3));
        byte[] at84 = encodePayload(packetFrom(scenario, ProtocolInfo.v0_15_10));

        assertArrayEquals(expectedPayload(scenario, ProtocolInfo.v1_0_7), at107);
        assertArrayEquals(at107, at108);
        assertArrayEquals(at107, at110);
        assertArrayEquals(at107, at113);
        assertFalse(Arrays.equals(at84, at108));
        assertArrayEquals(expectedPayload(scenario, ProtocolInfo.v1_0_8), at108);
    }

    private static void assertUpdate(int protocol, Scenario scenario, int expectedMask) {
        byte[] payload = encodePayload(packetFrom(scenario, protocol));
        assertArrayEquals(expectedPayload(scenario, protocol), payload, "protocol " + protocol);
        if (protocol < ProtocolInfo.v0_16_0) {
            assertArrayEquals(new byte[]{0, 0, 0, (byte) expectedMask}, Arrays.copyOfRange(payload, 8, 12),
                    "legacy update mask protocol " + protocol);
        } else {
            assertEquals((byte) expectedMask, payload[1], "modern update mask protocol " + protocol);
        }
    }

    private static DecoratorSpec decorator(byte icon, byte rotation, byte offsetX, byte offsetZ, String label, Color color) {
        DecoratorSpec spec = new DecoratorSpec();
        spec.icon = icon;
        spec.rotation = rotation;
        spec.offsetX = offsetX;
        spec.offsetZ = offsetZ;
        spec.label = label;
        spec.color = color;
        return spec;
    }

    private static byte[] encodePayload(ClientboundMapItemDataPacket packet) {
        packet.encode();
        byte[] buffer = packet.getBuffer();
        return Arrays.copyOfRange(buffer, 1, buffer.length);
    }

    private static ClientboundMapItemDataPacket packetFrom(Scenario scenario, int protocol) {
        ClientboundMapItemDataPacket packet = new ClientboundMapItemDataPacket();
        packet.protocol = protocol;
        packet.mapId = scenario.mapId;
        packet.eids = scenario.eids;
        packet.scale = scenario.scale;
        packet.width = scenario.width;
        packet.height = scenario.height;
        packet.offsetX = scenario.offsetX;
        packet.offsetZ = scenario.offsetZ;
        packet.colors = scenario.colors;
        packet.image = scenario.image;
        packet.decorators = new ClientboundMapItemDataPacket.MapDecorator[scenario.decorators.size()];
        for (int i = 0; i < scenario.decorators.size(); i++) {
            DecoratorSpec spec = scenario.decorators.get(i);
            ClientboundMapItemDataPacket.MapDecorator decorator = packet.new MapDecorator();
            decorator.rotation = spec.rotation;
            decorator.icon = spec.icon;
            decorator.offsetX = spec.offsetX;
            decorator.offsetZ = spec.offsetZ;
            decorator.label = spec.label;
            decorator.color = spec.color;
            packet.decorators[i] = decorator;
        }
        return packet;
    }

    private static byte[] expectedPayload(Scenario scenario, int protocol) {
        boolean before0160 = protocol < ProtocolInfo.v0_16_0;
        int update = 0;
        if (scenario.eids.length > 0) {
            update |= 0x08;
        }
        if (!scenario.decorators.isEmpty()) {
            update |= 0x04;
        }
        if (scenario.image != null || scenario.colors.length > 0) {
            update |= 0x02;
        }

        BinaryStream stream = new BinaryStream();
        if (before0160) {
            stream.putLong(scenario.mapId);
            stream.putInt(update);
        } else {
            stream.putVarLong(scenario.mapId);
            stream.putUnsignedVarInt(update);
        }
        if ((update & 0x08) != 0) {
            writeExpectedMapIds(stream, scenario, before0160);
        }
        if ((update & (0x02 | 0x04)) != 0) {
            stream.putByte(scenario.scale);
        }
        if ((update & 0x04) != 0) {
            writeExpectedDecorations(stream, scenario, protocol, before0160);
        }
        if ((update & 0x02) != 0) {
            writeExpectedTexture(stream, scenario, before0160);
        }
        return stream.getBuffer();
    }

    private static void writeExpectedMapIds(BinaryStream stream, Scenario scenario, boolean before0160) {
        if (before0160) {
            stream.putByte((byte) (scenario.eids.length + 1));
            for (int eid : scenario.eids) {
                stream.putLong(eid);
            }
        } else {
            stream.putUnsignedVarInt(scenario.eids.length + 1);
            for (int eid : scenario.eids) {
                stream.putVarLong((long) eid);
            }
        }
    }

    private static void writeExpectedDecorations(BinaryStream stream, Scenario scenario, int protocol, boolean before0160) {
        if (before0160) {
            stream.putInt(scenario.decorators.size());
        } else {
            stream.putUnsignedVarInt(scenario.decorators.size());
        }
        for (DecoratorSpec decorator : scenario.decorators) {
            int combo = (decorator.rotation & 0x0f) | (decorator.icon << 4);
            if (before0160) {
                stream.putShort(combo);
            } else {
                stream.putVarInt(combo);
            }
            stream.putByte(decorator.offsetX);
            stream.putByte(decorator.offsetZ);
            if (protocol >= ProtocolInfo.v0_14_2) {
                byte[] label = decorator.label.getBytes(StandardCharsets.UTF_8);
                if (before0160) {
                    stream.putShort(label.length);
                    stream.put(label);
                } else {
                    stream.putUnsignedVarInt(label.length);
                    stream.put(label);
                }
            }
            if (!before0160) {
                stream.putLInt(decorator.color.getRGB());
            }
        }
    }

    private static void writeExpectedTexture(BinaryStream stream, Scenario scenario, boolean before0160) {
        if (before0160) {
            stream.putInt(scenario.width);
            stream.putInt(scenario.height);
            stream.putInt(scenario.offsetX);
            stream.putInt(scenario.offsetZ);
        } else {
            stream.putVarInt(scenario.width);
            stream.putVarInt(scenario.height);
            stream.putVarInt(scenario.offsetX);
            stream.putVarInt(scenario.offsetZ);
        }
        for (int color : expectedPixels(scenario)) {
            if (before0160) {
                stream.putLInt(color);
            } else {
                stream.putUnsignedVarInt(color & 0xffffffffL);
            }
        }
    }

    private static int[] expectedPixels(Scenario scenario) {
        int pixelCount = scenario.width * scenario.height;
        int[] pixels = new int[pixelCount];
        if (scenario.image != null) {
            int index = 0;
            for (int y = 0; y < scenario.height; y++) {
                for (int x = 0; x < scenario.width; x++) {
                    Color color = new Color(scenario.image.getRGB(x, y), true);
                    pixels[index++] = (int) Utils.toRGB(
                            (byte) color.getRed(), (byte) color.getGreen(), (byte) color.getBlue(), (byte) 0xff);
                }
            }
        } else {
            for (int i = 0; i < pixelCount; i++) {
                pixels[i] = i < scenario.colors.length ? scenario.colors[i] : 0;
            }
        }
        return pixels;
    }

    private static int unsignedVarIntLength(long unsignedValue) {
        int bytes = 1;
        long value = unsignedValue;
        while ((value >>> 7) != 0) {
            value >>>= 7;
            bytes++;
        }
        return bytes;
    }

    private static final class Scenario {
        long mapId;
        int[] eids = new int[0];
        byte scale;
        final List<DecoratorSpec> decorators = new ArrayList<>();
        int width;
        int height;
        int offsetX;
        int offsetZ;
        int[] colors = new int[0];
        BufferedImage image;
    }

    private static final class DecoratorSpec {
        byte rotation;
        byte icon;
        byte offsetX;
        byte offsetZ;
        String label;
        Color color;
    }

    private static final class TrackingImage extends BufferedImage {
        private boolean flushed;

        TrackingImage(int width, int height) {
            super(width, height, BufferedImage.TYPE_INT_ARGB);
        }

        @Override
        public void flush() {
            this.flushed = true;
            super.flush();
        }
    }
}
