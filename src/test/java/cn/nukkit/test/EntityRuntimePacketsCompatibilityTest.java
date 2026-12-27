package cn.nukkit.test;

import cn.nukkit.Server;
import cn.nukkit.block.Block;
import cn.nukkit.entity.Attribute;
import cn.nukkit.item.Item;
import cn.nukkit.network.Network;
import cn.nukkit.network.protocol.*;
import cn.nukkit.utils.BinaryStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Entity Runtime Packets Compatibility")
class EntityRuntimePacketsCompatibilityTest {

    private static final int[] PROTOCOLS = {
            ProtocolInfo.v0_14_0,
            ProtocolInfo.v0_14_2,
            ProtocolInfo.v0_14_3,
            ProtocolInfo.v0_15_0,
            ProtocolInfo.v0_15_10,
            ProtocolInfo.v0_16_0,
            ProtocolInfo.v1_0_0_0,
            ProtocolInfo.v1_0_7,
            ProtocolInfo.v1_0_8,
            ProtocolInfo.v1_1_0,
            ProtocolInfo.v1_1_3
    };

    private static final Unsafe UNSAFE = getUnsafe();

    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    @BeforeAll
    static void init() {
        if (Block.list == null) {
            Block.init();
        }
        if (Item.list == null) {
            Item.init();
        }
        Attribute.init();
    }

    private static Unsafe getUnsafe() {
        try {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            return (Unsafe) field.get(null);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static void setField(Class<?> owner, Object target, String name, Object value) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void withServerFixture(ThrowingRunnable action) throws Exception {
        Field instanceField = Server.class.getDeclaredField("instance");
        instanceField.setAccessible(true);
        Server previous = (Server) instanceField.get(null);
        Server server = (Server) UNSAFE.allocateInstance(Server.class);
        setField(Server.class, server, "network", new Network(null));
        instanceField.set(null, server);
        try {
            action.run();
        } finally {
            instanceField.set(null, previous);
        }
    }

    private static byte[] payload(DataPacket packet) {
        byte[] full = packet.getBuffer();
        return Arrays.copyOfRange(full, 1, full.length);
    }

    private static void putLegacyString(BinaryStream stream, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        stream.putShort(bytes.length);
        stream.put(bytes);
    }

    private static Item[] emptyArmor() {
        return new Item[]{
                Item.get(0, 0, 0),
                Item.get(0, 0, 0),
                Item.get(0, 0, 0),
                Item.get(0, 0, 0)
        };
    }

    @Test
    @DisplayName("AddHangingEntity 应按协议区分旧固定字段与 0.16+ 实体 ID 编码")
    void addHangingEntityShouldUseProtocolAwareLayout() throws Exception {
        withServerFixture(() -> {
            for (int protocol : PROTOCOLS) {
                AddHangingEntityPacket packet = new AddHangingEntityPacket();
                packet.protocol = protocol;
                packet.entityUniqueId = -2L;
                packet.entityRuntimeId = 7L;
                packet.x = -3;
                packet.y = 64;
                packet.z = 5;
                packet.unknown = -1;
                packet.encode();

                BinaryStream expected = new BinaryStream();
                if (ProtocolInfo.isBefore0160(protocol)) {
                    expected.putLong(-2L);
                    expected.putInt(-3);
                    expected.putInt(64);
                    expected.putInt(5);
                    expected.putInt(-1);
                } else {
                    expected.putVarLong(-2L);
                    expected.putUnsignedVarLong(7L);
                    expected.putBlockCoords(-3, 64, 5);
                    expected.putVarInt(-1);
                }

                byte[] encoded = packet.getBuffer();
                assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);

                AddHangingEntityPacket decoded = new AddHangingEntityPacket();
                decoded.protocol = protocol;
                decoded.setBuffer(encoded, 1);
                decoded.decode();
                assertEquals(-2L, decoded.entityUniqueId, "protocol=" + protocol);
                assertEquals(-3, decoded.x, "protocol=" + protocol);
                assertEquals(64, decoded.y, "protocol=" + protocol);
                assertEquals(5, decoded.z, "protocol=" + protocol);
                assertEquals(-1, decoded.unknown, "protocol=" + protocol);
                if (!ProtocolInfo.isBefore0160(protocol)) {
                    assertEquals(7L, decoded.entityRuntimeId, "protocol=" + protocol);
                }
                assertEquals(encoded.length, decoded.getOffset(), "protocol=" + protocol);
                decoded.encode();
                assertArrayEquals(encoded, decoded.getBuffer(), "roundtrip protocol=" + protocol);
            }
        });
    }

    @Test
    @DisplayName("AddPainting 应按 0.16 边界切换固定字段与无符号运行时 ID")
    void addPaintingShouldUseProtocolAwareLayout() throws Exception {
        withServerFixture(() -> {
            for (int protocol : PROTOCOLS) {
                AddPaintingPacket packet = new AddPaintingPacket();
                packet.protocol = protocol;
                packet.entityUniqueId = -2L;
                packet.entityRuntimeId = 7L;
                packet.x = -3;
                packet.y = 64;
                packet.z = 5;
                packet.direction = -2;
                packet.title = "Mona";
                packet.encode();

                BinaryStream expected = new BinaryStream();
                if (ProtocolInfo.isBefore0160(protocol)) {
                    expected.putLong(-2L);
                    expected.putInt(-3);
                    expected.putInt(64);
                    expected.putInt(5);
                    expected.putInt(-2);
                    putLegacyString(expected, "Mona");
                } else {
                    expected.putVarLong(-2L);
                    expected.putUnsignedVarLong(7L);
                    expected.putBlockCoords(-3, 64, 5);
                    expected.putVarInt(-2);
                    expected.putString("Mona");
                }

                byte[] encoded = packet.getBuffer();
                assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);

                AddPaintingPacket decoded = new AddPaintingPacket();
                decoded.protocol = protocol;
                decoded.setBuffer(encoded, 1);
                decoded.decode();
                assertEquals(-2L, decoded.entityUniqueId, "protocol=" + protocol);
                assertEquals(-3, decoded.x, "protocol=" + protocol);
                assertEquals(64, decoded.y, "protocol=" + protocol);
                assertEquals(5, decoded.z, "protocol=" + protocol);
                assertEquals(-2, decoded.direction, "protocol=" + protocol);
                assertEquals("Mona", decoded.title, "protocol=" + protocol);
                if (!ProtocolInfo.isBefore0160(protocol)) {
                    assertEquals(7L, decoded.entityRuntimeId, "protocol=" + protocol);
                }
                assertEquals(encoded.length, decoded.getOffset(), "protocol=" + protocol);
                decoded.encode();
                assertArrayEquals(encoded, decoded.getBuffer(), "roundtrip protocol=" + protocol);
            }
        });
    }

    @Test
    @DisplayName("MobArmorEquipment 的 eid 在 0.16+ 必须为无符号 VarLong")
    void mobArmorEquipmentShouldUseUnsignedRuntimeId() throws Exception {
        withServerFixture(() -> {
            for (int protocol : PROTOCOLS) {
                MobArmorEquipmentPacket packet = new MobArmorEquipmentPacket();
                packet.protocol = protocol;
                packet.eid = 1L;
                packet.slots = emptyArmor();
                packet.encode();

                BinaryStream expected = new BinaryStream();
                if (ProtocolInfo.isBefore0160(protocol)) {
                    expected.putLong(1L);
                    for (int i = 0; i < 4; i++) {
                        expected.putShort(0);
                    }
                } else {
                    expected.putUnsignedVarLong(1L);
                    for (int i = 0; i < 4; i++) {
                        expected.putVarInt(0);
                    }
                }

                byte[] encoded = packet.getBuffer();
                assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);

                MobArmorEquipmentPacket decoded = new MobArmorEquipmentPacket();
                decoded.protocol = protocol;
                decoded.setBuffer(encoded, 1);
                decoded.decode();
                assertEquals(1L, decoded.eid, "protocol=" + protocol);
                assertEquals(4, decoded.slots.length, "protocol=" + protocol);
                for (int i = 0; i < 4; i++) {
                    assertEquals(0, decoded.slots[i].getId(), "protocol=" + protocol + " slot=" + i);
                }
                assertEquals(encoded.length, decoded.getOffset(), "protocol=" + protocol);
                decoded.encode();
                assertArrayEquals(encoded, decoded.getBuffer(), "roundtrip protocol=" + protocol);
            }
        });
    }

    @Test
    @DisplayName("MobEffect 在 0.16+ 使用无符号 eid 与 ZigZag 字段")
    void mobEffectShouldUseProtocolAwareLayout() throws Exception {
        withServerFixture(() -> {
            for (int protocol : PROTOCOLS) {
                MobEffectPacket packet = new MobEffectPacket();
                packet.protocol = protocol;
                packet.eid = 1L;
                packet.eventId = MobEffectPacket.EVENT_ADD;
                packet.effectId = 2;
                packet.amplifier = 3;
                packet.particles = true;
                packet.duration = 200;
                packet.encode();

                BinaryStream expected = new BinaryStream();
                if (ProtocolInfo.isBefore0160(protocol)) {
                    expected.putLong(1L);
                    expected.putByte((byte) 1);
                    expected.putByte((byte) 2);
                    expected.putByte((byte) 3);
                    expected.putBoolean(true);
                    expected.putInt(200);
                } else {
                    expected.putUnsignedVarLong(1L);
                    expected.putByte((byte) 1);
                    expected.putVarInt(2);
                    expected.putVarInt(3);
                    expected.putBoolean(true);
                    expected.putVarInt(200);
                }

                byte[] encoded = packet.getBuffer();
                assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);

                MobEffectPacket decoded = new MobEffectPacket();
                decoded.protocol = protocol;
                decoded.setBuffer(encoded, 1);
                decoded.decode();
                assertEquals(1L, decoded.eid, "protocol=" + protocol);
                assertEquals(1, decoded.eventId, "protocol=" + protocol);
                assertEquals(2, decoded.effectId, "protocol=" + protocol);
                assertEquals(3, decoded.amplifier, "protocol=" + protocol);
                assertTrue(decoded.particles, "protocol=" + protocol);
                assertEquals(200, decoded.duration, "protocol=" + protocol);
                assertEquals(encoded.length, decoded.getOffset(), "protocol=" + protocol);
                decoded.encode();
                assertArrayEquals(encoded, decoded.getBuffer(), "roundtrip protocol=" + protocol);
            }
        });
    }

    @Test
    @DisplayName("PlayerAction 在 0.16+ 使用无符号 entityId")
    void playerActionShouldUseUnsignedEntityId() throws Exception {
        withServerFixture(() -> {
            for (int protocol : PROTOCOLS) {
                PlayerActionPacket packet = new PlayerActionPacket();
                packet.protocol = protocol;
                packet.entityId = 1L;
                packet.action = PlayerActionPacket.ACTION_START_BREAK;
                packet.x = 10;
                packet.y = 64;
                packet.z = -5;
                packet.face = 2;
                packet.encode();

                BinaryStream expected = new BinaryStream();
                if (ProtocolInfo.isBefore0160(protocol)) {
                    expected.putLong(1L);
                    expected.putInt(0);
                    expected.putInt(10);
                    expected.putInt(64);
                    expected.putInt(-5);
                    expected.putInt(2);
                } else {
                    expected.putUnsignedVarLong(1L);
                    expected.putVarInt(0);
                    expected.putBlockCoords(10, 64, -5);
                    expected.putVarInt(2);
                }

                byte[] encoded = packet.getBuffer();
                assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);

                PlayerActionPacket decoded = new PlayerActionPacket();
                decoded.protocol = protocol;
                decoded.setBuffer(encoded, 1);
                decoded.decode();
                assertEquals(1L, decoded.entityId, "protocol=" + protocol);
                assertEquals(0, decoded.action, "protocol=" + protocol);
                assertEquals(10, decoded.x, "protocol=" + protocol);
                assertEquals(64, decoded.y, "protocol=" + protocol);
                assertEquals(-5, decoded.z, "protocol=" + protocol);
                assertEquals(2, decoded.face, "protocol=" + protocol);
                assertEquals(encoded.length, decoded.getOffset(), "protocol=" + protocol);
                decoded.encode();
                assertArrayEquals(encoded, decoded.getBuffer(), "roundtrip protocol=" + protocol);
            }
        });
    }

    @Test
    @DisplayName("SetEntityMotion 应在 0.12-0.14 写数量前缀、0.15 无前缀、0.16+ 使用无符号 eid")
    void setEntityMotionShouldUseProtocolAwareLayout() throws Exception {
        withServerFixture(() -> {
            int[] protocols = new int[PROTOCOLS.length + 1];
            protocols[0] = ProtocolInfo.v0_12_1;
            System.arraycopy(PROTOCOLS, 0, protocols, 1, PROTOCOLS.length);

            for (int protocol : protocols) {
                SetEntityMotionPacket packet = new SetEntityMotionPacket();
                packet.protocol = protocol;
                packet.eid = 1L;
                packet.motionX = 1.5f;
                packet.motionY = -2.25f;
                packet.motionZ = 0.5f;
                packet.encode();

                BinaryStream expected = new BinaryStream();
                if (protocol <= ProtocolInfo.v0_14_3) {
                    expected.putInt(1);
                    expected.putLong(1L);
                    expected.putFloat(1.5f);
                    expected.putFloat(-2.25f);
                    expected.putFloat(0.5f);
                } else if (ProtocolInfo.isBefore0160(protocol)) {
                    expected.putLong(1L);
                    expected.putFloat(1.5f);
                    expected.putFloat(-2.25f);
                    expected.putFloat(0.5f);
                } else {
                    expected.putUnsignedVarLong(1L);
                    expected.putVector3f(1.5f, -2.25f, 0.5f);
                }

                byte[] encoded = packet.getBuffer();
                assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);

                SetEntityMotionPacket decoded = new SetEntityMotionPacket();
                decoded.protocol = protocol;
                decoded.setBuffer(encoded, 1);
                decoded.decode();
                assertEquals(1L, decoded.eid, "protocol=" + protocol);
                assertEquals(1.5f, decoded.motionX, "protocol=" + protocol);
                assertEquals(-2.25f, decoded.motionY, "protocol=" + protocol);
                assertEquals(0.5f, decoded.motionZ, "protocol=" + protocol);
                assertEquals(encoded.length, decoded.getOffset(), "protocol=" + protocol);
            }
        });
    }

    @Test
    @DisplayName("SetEntityMotion 旧列表格式应消费全部记录并以首条填充字段")
    void setEntityMotionLegacyShouldConsumeAllRecords() {
        BinaryStream input = new BinaryStream();
        input.putInt(2);
        input.putLong(5L);
        input.putFloat(1.0f);
        input.putFloat(2.0f);
        input.putFloat(3.0f);
        input.putLong(6L);
        input.putFloat(4.0f);
        input.putFloat(5.0f);
        input.putFloat(6.0f);

        SetEntityMotionPacket packet = new SetEntityMotionPacket();
        packet.protocol = ProtocolInfo.v0_14_3;
        packet.setBuffer(input.getBuffer(), 0);
        packet.decode();

        assertEquals(5L, packet.eid);
        assertEquals(1.0f, packet.motionX);
        assertEquals(2.0f, packet.motionY);
        assertEquals(3.0f, packet.motionZ);
        assertEquals(input.getBuffer().length, packet.getOffset());
    }

    @Test
    @DisplayName("SetHealth 在 0.16+ 应使用 ZigZag VarInt")
    void setHealthShouldUseSignedVarIntFrom0160() throws Exception {
        withServerFixture(() -> {
            for (int protocol : PROTOCOLS) {
                SetHealthPacket packet = new SetHealthPacket();
                packet.protocol = protocol;
                packet.health = 20;
                packet.encode();

                BinaryStream expected = new BinaryStream();
                if (ProtocolInfo.isBefore0160(protocol)) {
                    expected.putInt(20);
                } else {
                    expected.putVarInt(20);
                }

                byte[] encoded = packet.getBuffer();
                assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);

                SetHealthPacket decoded = new SetHealthPacket();
                decoded.protocol = protocol;
                decoded.setBuffer(encoded, 1);
                decoded.decode();
                assertEquals(20, decoded.health, "protocol=" + protocol);
                assertEquals(encoded.length, decoded.getOffset(), "protocol=" + protocol);
                decoded.encode();
                assertArrayEquals(encoded, decoded.getBuffer(), "roundtrip protocol=" + protocol);
            }
        });
    }

    @Test
    @DisplayName("ShowCredits 应写入完整首字节并按协议编解码 eid/status")
    void showCreditsShouldEncodeFullBufferAndRoundTrip() throws Exception {
        withServerFixture(() -> {
            int[] protocols = {
                    ProtocolInfo.v1_0_0_0,
                    ProtocolInfo.v1_0_0,
                    ProtocolInfo.v1_0_4,
                    ProtocolInfo.v1_0_5,
                    ProtocolInfo.v1_0_6,
                    ProtocolInfo.v1_0_7,
                    ProtocolInfo.v1_0_8,
                    ProtocolInfo.v1_1_0,
                    ProtocolInfo.v1_1_1,
                    ProtocolInfo.v1_1_2,
                    ProtocolInfo.v1_1_3
            };
            for (int protocol : protocols) {
                int expectedId;
                if (protocol == ProtocolInfo.v1_0_0_0) {
                    expectedId = 0x4b;
                } else if (protocol == ProtocolInfo.v1_0_0 || protocol == ProtocolInfo.v1_0_4) {
                    expectedId = 0x4c;
                } else {
                    expectedId = 0x4d;
                }

                ShowCreditsPacket packet = new ShowCreditsPacket();
                packet.protocol = protocol;
                packet.eid = 1L;
                packet.status = ShowCreditsPacket.STATUS_END_CREDITS;
                packet.encode();

                byte[] expected = new byte[]{(byte) expectedId, 0x01, 0x02};
                byte[] encoded = packet.getBuffer();
                assertArrayEquals(expected, encoded, "protocol=" + protocol);

                ShowCreditsPacket decoded = new ShowCreditsPacket();
                decoded.protocol = protocol;
                decoded.setBuffer(encoded, 1);
                decoded.decode();
                assertEquals(1L, decoded.eid, "protocol=" + protocol);
                assertEquals(ShowCreditsPacket.STATUS_END_CREDITS, decoded.status, "protocol=" + protocol);
                assertEquals(encoded.length, decoded.getOffset(), "protocol=" + protocol);

                decoded.encode();
                assertArrayEquals(encoded, decoded.getBuffer(), "roundtrip protocol=" + protocol);
            }
        });
    }

    @Test
    @DisplayName("TakeItemEntity 应按协议使用固定 long 或无符号 VarLong")
    void takeItemEntityShouldUseProtocolAwareLayout() throws Exception {
        withServerFixture(() -> {
            for (int protocol : PROTOCOLS) {
                TakeItemEntityPacket packet = new TakeItemEntityPacket();
                packet.protocol = protocol;
                packet.target = 1L;
                packet.entityId = 2L;
                packet.encode();

                BinaryStream expected = new BinaryStream();
                if (ProtocolInfo.isBefore0160(protocol)) {
                    expected.putLong(1L);
                    expected.putLong(2L);
                } else {
                    expected.putUnsignedVarLong(1L);
                    expected.putUnsignedVarLong(2L);
                }

                byte[] encoded = packet.getBuffer();
                assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);

                TakeItemEntityPacket decoded = new TakeItemEntityPacket();
                decoded.protocol = protocol;
                decoded.setBuffer(encoded, 1);
                decoded.decode();
                assertEquals(1L, decoded.target, "protocol=" + protocol);
                assertEquals(2L, decoded.entityId, "protocol=" + protocol);
                assertEquals(encoded.length, decoded.getOffset(), "protocol=" + protocol);
                decoded.encode();
                assertArrayEquals(encoded, decoded.getBuffer(), "roundtrip protocol=" + protocol);
            }
        });
    }

    @Test
    @DisplayName("UpdateAttributes 的 entityId 在 0.16+ 必须为无符号 VarLong")
    void updateAttributesShouldUseUnsignedEntityId() throws Exception {
        withServerFixture(() -> {
            Attribute health = Attribute.getAttribute(Attribute.MAX_HEALTH);
            health.setValue(18f);

            for (int protocol : PROTOCOLS) {
                UpdateAttributesPacket packet = new UpdateAttributesPacket();
                packet.protocol = protocol;
                packet.entityId = 1L;
                packet.entries = new Attribute[]{health};
                packet.encode();

                BinaryStream expected = new BinaryStream();
                if (ProtocolInfo.isBefore0160(protocol)) {
                    expected.putLong(1L);
                    expected.putShort(1);
                    expected.putFloat(health.getMinValue());
                    expected.putFloat(health.getMaxValue());
                    expected.putFloat(health.getValue());
                    putLegacyString(expected, health.getName());
                } else {
                    expected.putUnsignedVarLong(1L);
                    expected.putUnsignedVarInt(1);
                    expected.putLFloat(health.getMinValue());
                    expected.putLFloat(health.getMaxValue());
                    expected.putLFloat(health.getValue());
                    expected.putLFloat(health.getDefaultValue());
                    expected.putString(health.getName());
                }

                byte[] encoded = packet.getBuffer();
                assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);

                UpdateAttributesPacket decoded = new UpdateAttributesPacket();
                decoded.protocol = protocol;
                decoded.setBuffer(encoded, 1);
                decoded.decode();
                assertEquals(1L, decoded.entityId, "protocol=" + protocol);
                assertNotNull(decoded.entries, "protocol=" + protocol);
                assertEquals(1, decoded.entries.length, "protocol=" + protocol);
                Attribute entry = decoded.entries[0];
                assertNotNull(entry, "protocol=" + protocol);
                assertEquals(health.getName(), entry.getName(), "protocol=" + protocol);
                assertEquals(health.getMinValue(), entry.getMinValue(), "protocol=" + protocol);
                assertEquals(health.getMaxValue(), entry.getMaxValue(), "protocol=" + protocol);
                assertEquals(18f, entry.getValue(), "protocol=" + protocol);
                assertEquals(encoded.length, decoded.getOffset(), "protocol=" + protocol);
                decoded.encode();
                assertArrayEquals(encoded, decoded.getBuffer(), "roundtrip protocol=" + protocol);
            }
        });
    }
}
