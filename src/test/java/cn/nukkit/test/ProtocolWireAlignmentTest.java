package cn.nukkit.test;

import cn.nukkit.block.Block;
import cn.nukkit.entity.Attribute;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.data.EntityMetadata;
import cn.nukkit.entity.data.IntPositionEntityData;
import cn.nukkit.entity.data.Skin;
import cn.nukkit.entity.data.SlotEntityData;
import cn.nukkit.item.Item;
import cn.nukkit.math.Vector3;
import cn.nukkit.network.Network;
import cn.nukkit.network.protocol.*;
import cn.nukkit.utils.Binary;
import cn.nukkit.utils.BinaryStream;
import cn.nukkit.utils.RuleData;
import cn.nukkit.utils.Zlib;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Wire-level assertions derived from client evidence. Protocols without an available
 * client binary (108, 28) only guard threshold behavior and were not verified against
 * a real client.
 */
@DisplayName("Protocol Wire Alignment")
class ProtocolWireAlignmentTest {

    @BeforeAll
    static void initItems() {
        if (Block.list == null) {
            Block.init();
        }
        if (Item.list == null) {
            Item.init();
        }
        Attribute.init();
    }

    private static byte[] payload(DataPacket packet) {
        return Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length);
    }

    private static void putLegacyString(BinaryStream stream, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        stream.putShort(bytes.length);
        stream.put(bytes);
    }

    private static void putLegacySlot(BinaryStream stream, Item item) {
        if (item == null || item.getId() == 0) {
            stream.putShort(0);
            return;
        }
        stream.putShort(item.getId());
        stream.putByte((byte) item.getCount());
        stream.putShort(item.hasMeta() ? item.getDamage() : -1);
        byte[] nbt = item.getCompoundTag();
        stream.putLShort(nbt.length);
        stream.put(nbt);
    }

    @Test
    @DisplayName("readLShort 应读取无符号小端 16 位")
    void readLShortShouldHandleBoundaries() {
        assertEquals(1, Binary.readLShort(new byte[]{0x01, 0x00}));
        assertEquals(19132, Binary.readLShort(new byte[]{(byte) 0xBC, 0x4A}));
        assertEquals(32768, Binary.readLShort(new byte[]{0x00, (byte) 0x80}));
        assertEquals(65535, Binary.readLShort(new byte[]{(byte) 0xFF, (byte) 0xFF}));
        assertEquals(50000, readLShortThroughStream(new byte[]{0x50, (byte) 0xC3}));
    }

    private static int readLShortThroughStream(byte[] bytes) {
        BinaryStream stream = new BinaryStream();
        stream.setBuffer(bytes, 0);
        return stream.getLShort();
    }

    @Test
    @DisplayName("UUID 在 0.16+ 应为 LE 半段，旧协议保持 BE")
    void uuidShouldUseProtocolEndianness() {
        UUID uuid = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");
        byte[] be = new byte[]{
                0x00, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77,
                (byte) 0x88, (byte) 0x99, (byte) 0xAA, (byte) 0xBB, (byte) 0xCC, (byte) 0xDD, (byte) 0xEE, (byte) 0xFF
        };
        byte[] le = new byte[]{
                0x77, 0x66, 0x55, 0x44, 0x33, 0x22, 0x11, 0x00,
                (byte) 0xFF, (byte) 0xEE, (byte) 0xDD, (byte) 0xCC, (byte) 0xBB, (byte) 0xAA, (byte) 0x99, (byte) 0x88
        };

        assertArrayEquals(be, Binary.writeUUID(uuid));
        assertArrayEquals(be, Binary.writeUUID(uuid, 84));
        assertEquals(uuid, Binary.readUUID(be, 84));

        for (int protocol : new int[]{91, 107, 108, 110, 113}) {
            assertArrayEquals(le, Binary.writeUUID(uuid, protocol), "protocol=" + protocol);
            assertEquals(uuid, Binary.readUUID(le, protocol), "protocol=" + protocol);

            BinaryStream stream = new BinaryStream();
            stream.putUUID(uuid, protocol);
            assertArrayEquals(le, stream.getBuffer(), "stream protocol=" + protocol);
            assertEquals(uuid, new BinaryStream(le).getUUID(protocol));
        }

        BinaryStream legacyStream = new BinaryStream();
        legacyStream.putUUID(uuid);
        assertArrayEquals(be, legacyStream.getBuffer());
        assertEquals(uuid, new BinaryStream(be).getUUID());

        RemovePlayerPacket packet = new RemovePlayerPacket();
        packet.protocol = 91;
        packet.eid = 5L;
        packet.uuid = uuid;
        packet.encode();
        assertArrayEquals(le, Arrays.copyOfRange(payload(packet), 8, 24));
    }

    @Test
    @DisplayName("metadata POS 应写三轴有符号 VarInt 且可读回")
    void metadataPositionShouldUseThreeSignedVarInts() {
        for (int protocol : new int[]{91, 107, 108, 110, 113}) {
            int key = 17;
            EntityMetadata metadata = new EntityMetadata().put(new IntPositionEntityData(key, -12, -5, 1000));
            byte[] encoded = Binary.writeMetadata(protocol, metadata);

            BinaryStream expected = new BinaryStream();
            expected.putUnsignedVarInt(1);
            expected.putUnsignedVarInt(key);
            expected.putUnsignedVarInt(Entity.DATA_TYPE_POS);
            expected.putVarInt(-12);
            expected.putVarInt(-5);
            expected.putVarInt(1000);
            assertArrayEquals(expected.getBuffer(), encoded, "protocol=" + protocol);

            EntityMetadata decoded = Binary.readMetadata(protocol, encoded);
            IntPositionEntityData pos = (IntPositionEntityData) decoded.get(key);
            assertNotNull(pos);
            assertAll("protocol=" + protocol,
                    () -> assertEquals(-12, pos.x),
                    () -> assertEquals(-5, pos.y),
                    () -> assertEquals(1000, pos.z)
            );
        }
    }

    @Test
    @DisplayName("metadata SLOT 在 91-107 无组件，110+ 追加两个 0 计数")
    void metadataSlotShouldRespectComponentThreshold() {
        Item item = Item.get(Item.STONE, 2, 3);
        for (int protocol : new int[]{91, 107, 108, 110, 113}) {
            int key = 5;
            EntityMetadata metadata = new EntityMetadata().putSlot(key, item);
            byte[] encoded = Binary.writeMetadata(protocol, metadata);

            BinaryStream slot = new BinaryStream();
            slot.putVarInt(item.getId());
            slot.putVarInt(((item.getDamage() & 0x7fff) << 8) | item.getCount());
            slot.putLShort(item.getCompoundTag().length);
            slot.put(item.getCompoundTag());
            if (protocol >= ProtocolInfo.v1_1_0) {
                slot.putVarInt(0);
                slot.putVarInt(0);
            }

            BinaryStream expected = new BinaryStream();
            expected.putUnsignedVarInt(1);
            expected.putUnsignedVarInt(key);
            expected.putUnsignedVarInt(Entity.DATA_TYPE_SLOT);
            expected.put(slot.getBuffer());
            assertArrayEquals(expected.getBuffer(), encoded, "protocol=" + protocol);

            EntityMetadata decoded = Binary.readMetadata(protocol, encoded);
            SlotEntityData decodedSlot = (SlotEntityData) decoded.get(key);
            assertNotNull(decodedSlot);
            assertAll("protocol=" + protocol,
                    () -> assertEquals(item.getId(), decodedSlot.blockId),
                    () -> assertEquals(item.getDamage(), decodedSlot.meta),
                    () -> assertEquals(item.getCount(), decodedSlot.count)
            );
        }

        byte[] at91 = Binary.writeMetadata(91, new EntityMetadata().putSlot(5, item));
        byte[] at110 = Binary.writeMetadata(110, new EntityMetadata().putSlot(5, item));
        assertEquals(at91.length + 2, at110.length);
    }

    @Test
    @DisplayName("legacy metadata 字符串应截断到 0x7ffe 字节")
    void legacyMetadataStringShouldClampTo15Bits() {
        char[] chars = new char[32768];
        Arrays.fill(chars, 'a');
        String base = new String(chars);

        byte[] p32766 = Binary.writeMetadata(84, new EntityMetadata().putString(Entity.DATA_NAMETAG, base.substring(0, 32766)));
        byte[] p32767 = Binary.writeMetadata(84, new EntityMetadata().putString(Entity.DATA_NAMETAG, base.substring(0, 32767)));
        byte[] p32768 = Binary.writeMetadata(84, new EntityMetadata().putString(Entity.DATA_NAMETAG, base));

        assertAll(
                () -> assertEquals(0x7ffe, (p32766[6] & 0xff) | ((p32766[7] & 0xff) << 8)),
                () -> assertEquals(0x7ffe, (p32767[6] & 0xff) | ((p32767[7] & 0xff) << 8)),
                () -> assertEquals(0x7ffe, (p32768[6] & 0xff) | ((p32768[7] & 0xff) << 8)),
                () -> assertEquals(3, p32766[8 + 0x7ffe] & 0xff),
                () -> assertArrayEquals(p32766, p32767),
                () -> assertArrayEquals(p32766, p32768)
        );
    }

    @Test
    @DisplayName("RuleData 应按 91-109 单字节类型与 110+ UFVInt 类型读写")
    void ruleDataShouldEncodeByProtocolThreshold() {
        for (int protocol : new int[]{91, 107, 108}) {
            assertRuleRoundTrip(protocol, 1, true, 0, 0f);
            assertRuleRoundTrip(protocol, 2, false, -7, 0f);
            assertRuleRoundTrip(protocol, 3, false, 0, 1.5f);
        }
        for (int protocol : new int[]{110, 113}) {
            assertRuleRoundTrip(protocol, 1, true, 0, 0f);
            assertRuleRoundTrip(protocol, 2, false, -7, 0f);
            assertRuleRoundTrip(protocol, 3, false, 0, 1.5f);
        }

        RuleData intRule = new RuleData();
        intRule.name = "keep";
        intRule.type = 2;
        intRule.intValue = 200;
        BinaryStream stream91 = new BinaryStream();
        stream91.putRuleData(91, intRule);
        BinaryStream expected91 = new BinaryStream();
        expected91.putString("keep");
        expected91.putByte((byte) 2);
        expected91.putVarInt(200);
        assertArrayEquals(expected91.getBuffer(), stream91.getBuffer());

        RuleData oldRule = new RuleData();
        oldRule.name = "legacy";
        oldRule.unknown1 = true;
        oldRule.unknown2 = false;
        BinaryStream oldStream = new BinaryStream();
        oldStream.putRuleData(84, oldRule);
        RuleData readOld = new BinaryStream(oldStream.getBuffer()).getRuleData(84);
        assertAll(
                () -> assertEquals("legacy", readOld.name),
                () -> assertTrue(readOld.unknown1),
                () -> assertFalse(readOld.unknown2)
        );
    }

    private static void assertRuleRoundTrip(int protocol, int type, boolean boolValue, int intValue, float floatValue) {
        RuleData rule = new RuleData();
        rule.name = "rule-" + type;
        rule.type = type;
        rule.boolValue = boolValue;
        rule.intValue = intValue;
        rule.floatValue = floatValue;

        BinaryStream stream = new BinaryStream();
        stream.putRuleData(protocol, rule);
        RuleData decoded = new BinaryStream(stream.getBuffer()).getRuleData(protocol);
        assertAll("protocol=" + protocol + " type=" + type,
                () -> assertEquals(rule.name, decoded.name),
                () -> assertEquals(type, decoded.type),
                () -> assertEquals(boolValue, decoded.boolValue),
                () -> assertEquals(intValue, decoded.intValue),
                () -> assertEquals(floatValue, decoded.floatValue, 0.0001f)
        );
    }

    @Test
    @DisplayName("Network 映射应覆盖 Transfer/StopSound/ShowCredits/Batch/PlaySound/ResourcePacksInfo")
    void networkMappingsShouldMatchClientEvidence() {
        Network network = new Network(null);

        for (int protocol : new int[]{102}) {
            assertEquals(0x53, network.getPacketPool(protocol).getPacketId(TransferPacket.class));
        }
        for (int protocol : new int[]{105, 106, 107, 108}) {
            assertEquals(0x55, network.getPacketPool(protocol).getPacketId(TransferPacket.class), "transfer " + protocol);
            assertEquals(0x57, network.getPacketPool(protocol).getPacketId(StopSoundPacket.class), "stop " + protocol);
            assertEquals(0x56, network.getPacketPool(protocol).getPacketId(PlaySoundPacket.class), "play " + protocol);
            assertEquals(0x06, network.getPacketPool(protocol).getPacketId(BatchPacket.class), "batch " + protocol);
        }
        for (int protocol : new int[]{110, 111, 112, 113}) {
            assertEquals(0x56, network.getPacketPool(protocol).getPacketId(TransferPacket.class), "transfer " + protocol);
            assertEquals(0x58, network.getPacketPool(protocol).getPacketId(StopSoundPacket.class), "stop " + protocol);
            assertEquals(0x57, network.getPacketPool(protocol).getPacketId(PlaySoundPacket.class), "play " + protocol);
            assertEquals(0xff, network.getPacketPool(protocol).getPacketId(BatchPacket.class), "batch " + protocol);
            assertEquals(0x06, network.getPacketPool(protocol).getPacketId(ResourcePacksInfoPacket.class), "rpi " + protocol);
            assertTrue(network.getPacketPool(protocol).getPacket(0x06) instanceof ResourcePacksInfoPacket);
            assertTrue(network.getPacketPool(protocol).getPacket(0xff) instanceof BatchPacket);
        }
        for (int protocol : new int[]{92, 100, 102, 105, 106, 107, 108, 110, 111, 112, 113}) {
            int expectedShowCredits = protocol == 92 ? 0x4b : (protocol == 100 || protocol == 102 ? 0x4c : 0x4d);
            assertEquals(expectedShowCredits, network.getPacketPool(protocol).getPacketId(ShowCreditsPacket.class),
                    "show credits " + protocol);
        }

        assertThrows(IllegalArgumentException.class,
                () -> network.getPacketPool(92).getPacketId(TransferPacket.class));
        assertThrows(IllegalArgumentException.class,
                () -> network.getPacketPool(100).getPacketId(TransferPacket.class));
        assertThrows(IllegalArgumentException.class,
                () -> network.getPacketPool(102).getPacketId(StopSoundPacket.class));
        assertThrows(IllegalArgumentException.class,
                () -> network.getPacketPool(102).getPacketId(PlaySoundPacket.class));
        assertThrows(IllegalArgumentException.class,
                () -> network.getPacketPool(91).getPacketId(ShowCreditsPacket.class));

        assertEquals(0xc1, network.getPacketPool(34).getPacketId(ChangeDimensionPacket.class));
        assertEquals(0xc2, network.getPacketPool(34).getPacketId(SetPlayerGameTypePacket.class));
        assertNull(network.getPacketPool(34).getPacket(0x1b));
        assertNull(network.getPacketPool(34).getPacket(0xbe));
        assertNull(network.getPacketPool(34).getPacket(0xc5));
        assertThrows(IllegalArgumentException.class,
                () -> network.getPacketPool(34).getPacketId(TransferPacket.class));
    }

    @Test
    @DisplayName("GameRulesChanged 应按协议写计数与类型化规则")
    void gameRulesChangedShouldEncodeTypedRules() {
        RuleData boolRule = new RuleData();
        boolRule.name = "keepInventory";
        boolRule.type = 1;
        boolRule.boolValue = true;
        RuleData intRule = new RuleData();
        intRule.name = "randomTickSpeed";
        intRule.type = 2;
        intRule.intValue = -7;
        RuleData floatRule = new RuleData();
        floatRule.name = "minecartMaxSpeed";
        floatRule.type = 3;
        floatRule.floatValue = 1.5f;

        for (int protocol : new int[]{91, 107, 108, 110, 113}) {
            GameRulesChangedPacket packet = new GameRulesChangedPacket();
            packet.protocol = protocol;
            packet.ruleDatas = new RuleData[]{boolRule, intRule, floatRule};
            packet.encode();

            BinaryStream expected = new BinaryStream();
            if (protocol < ProtocolInfo.v1_1_0) {
                expected.putLInt(3);
            } else {
                expected.putUnsignedVarInt(3);
            }
            for (RuleData rule : packet.ruleDatas) {
                expected.putRuleData(protocol, rule);
            }
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);
        }

        RuleData oldRule = new RuleData();
        oldRule.name = "legacy";
        oldRule.unknown1 = true;
        oldRule.unknown2 = false;
        GameRulesChangedPacket legacy = new GameRulesChangedPacket();
        legacy.protocol = 84;
        legacy.ruleDatas = new RuleData[]{oldRule};
        legacy.encode();
        BinaryStream expectedLegacy = new BinaryStream();
        expectedLegacy.putInt(1);
        putLegacyString(expectedLegacy, "legacy");
        expectedLegacy.putBoolean(true);
        expectedLegacy.putBoolean(false);
        assertArrayEquals(expectedLegacy.getBuffer(), payload(legacy));
    }

    @Test
    @DisplayName("AddEntity 应按协议边界编码角度、属性与 runtime")
    void addEntityShouldAlignAcrossProtocols() {
        Attribute health = Attribute.getAttribute(Attribute.MAX_HEALTH).setValue(18f);
        for (int protocol : new int[]{34, 37, 60, 81, 82, 84, 91, 92, 100, 107, 108, 110, 113}) {
            AddEntityPacket packet = new AddEntityPacket();
            packet.protocol = protocol;
            packet.entityUniqueId = 55L;
            packet.entityRuntimeId = 777L;
            packet.type = 12;
            packet.x = 1.25f;
            packet.y = 65.5f;
            packet.z = -3.75f;
            packet.speedX = 0.1f;
            packet.speedY = 0.2f;
            packet.speedZ = 0.3f;
            packet.pitch = 45f;
            packet.yaw = 90f;
            packet.attributes = new Attribute[]{health};
            EntityMetadata metadata = new EntityMetadata();
            packet.metadata = metadata;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            byte[] name = health.getName().getBytes(StandardCharsets.UTF_8);
            if (protocol < ProtocolInfo.v0_16_0) {
                expected.putLong(777L);
                expected.putInt(12);
                expected.putFloat(1.25f);
                expected.putFloat(65.5f);
                expected.putFloat(-3.75f);
                expected.putFloat(0.1f);
                expected.putFloat(0.2f);
                expected.putFloat(0.3f);
                if (protocol < ProtocolInfo.v0_13_0) {
                    expected.putFloat(90f);
                    expected.putFloat(45f);
                } else {
                    expected.putFloat(45f);
                    expected.putFloat(90f);
                }
                if (protocol >= ProtocolInfo.v0_15_0) {
                    expected.putInt(1);
                    expected.putShort(name.length);
                    expected.put(name);
                    expected.putFloat(health.getMinValue());
                    expected.putFloat(health.getValue());
                    expected.putFloat(health.getMaxValue());
                }
            } else {
                expected.putVarLong(55L);
                expected.putUnsignedVarLong(777L);
                expected.putUnsignedVarInt(12);
                expected.putVector3f(1.25f, 65.5f, -3.75f);
                expected.putVector3f(0.1f, 0.2f, 0.3f);
                expected.putLFloat(45f);
                expected.putLFloat(90f);
                expected.putUnsignedVarInt(1);
                expected.putString(health.getName());
                expected.putLFloat(health.getMinValue());
                expected.putLFloat(health.getValue());
                expected.putLFloat(health.getMaxValue());
            }
            expected.put(Binary.writeMetadata(protocol, metadata));
            if (protocol < ProtocolInfo.v0_16_0) {
                expected.putShort(0);
            } else {
                expected.putUnsignedVarInt(0);
            }
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("Explode 应按协议边界编码旧 int8 记录与现代 BlockPos 记录")
    void explodeShouldAlignAcrossProtocols() {
        Vector3[] records = new Vector3[]{new Vector3(1, -2, 3), new Vector3(-4, 5, -6)};
        for (int protocol : new int[]{34, 37, 39, 45, 60, 70, 81, 84, 91, 92, 100, 107, 108, 110, 113}) {
            ExplodePacket packet = new ExplodePacket();
            packet.protocol = protocol;
            packet.x = 1.5f;
            packet.y = 64f;
            packet.z = -2.5f;
            packet.radius = 4.5f;
            packet.records = records;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            if (protocol < ProtocolInfo.v0_16_0) {
                expected.putFloat(1.5f);
                expected.putFloat(64f);
                expected.putFloat(-2.5f);
                expected.putFloat(4.5f);
                expected.putInt(records.length);
                for (Vector3 record : records) {
                    expected.putByte((byte) (int) record.x);
                    expected.putByte((byte) (int) record.y);
                    expected.putByte((byte) (int) record.z);
                }
            } else {
                expected.putVector3f(1.5f, 64f, -2.5f);
                expected.putVarLong((long) (4.5f * 32.0f));
                expected.putUnsignedVarInt(records.length);
                for (Vector3 record : records) {
                    expected.putVarInt((int) record.x);
                    expected.putVarInt((int) record.y);
                    expected.putVarInt((int) record.z);
                }
            }
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("AdventureSettings 应按协议边界编码旧位、权限与 modern 标志")
    void adventureSettingsShouldAlignAcrossProtocols() {
        for (int protocol : new int[]{34, 37, 45, 60, 70, 81, 84, 91, 107, 108, 110, 111, 113}) {
            AdventureSettingsPacket packet = new AdventureSettingsPacket();
            packet.protocol = protocol;
            packet.worldImmutable = true;
            packet.noPvp = true;
            packet.noPvm = true;
            packet.noMvp = true;
            packet.autoJump = true;
            packet.allowFlight = true;
            packet.noClip = true;
            packet.worldBuilder = true;
            packet.isFlying = true;
            packet.muted = true;
            packet.userPermission = 1;
            packet.globalPermission = 3;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            if (protocol < ProtocolInfo.v0_16_0) {
                expected.putInt(0x01 | 0x02 | 0x04 | 0x08 | 0x40 | 0x80 | 0x100);
                if (protocol >= ProtocolInfo.v0_14_2) {
                    expected.putInt(1);
                    expected.putInt(3);
                }
            } else {
                int flags = 1 | (1 << 1) | (1 << 2) | (1 << 3) | (1 << 5) | (1 << 6) | (1 << 7) | (1 << 8);
                if (protocol >= ProtocolInfo.v1_1_0) {
                    flags |= 1 << 10;
                }
                if (protocol >= ProtocolInfo.v1_1_1) {
                    flags |= 1 << 9;
                }
                expected.putUnsignedVarInt(flags);
                expected.putUnsignedVarInt(1);
            }
            assertArrayEquals(expected.getBuffer(), payload(packet), "encode protocol=" + protocol);

            AdventureSettingsPacket decoded = new AdventureSettingsPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(expected.getBuffer(), 0);
            decoded.decode();
            assertAll("decode protocol=" + protocol,
                    () -> assertEquals(expected.getBuffer().length, decoded.getOffset()),
                    () -> assertTrue(decoded.worldImmutable),
                    () -> assertTrue(decoded.noPvp),
                    () -> assertTrue(decoded.noPvm),
                    () -> assertTrue(decoded.noMvp),
                    () -> assertTrue(decoded.autoJump),
                    () -> assertTrue(decoded.allowFlight),
                    () -> assertTrue(decoded.noClip),
                    () -> assertEquals(protocol >= ProtocolInfo.v0_16_0, decoded.worldBuilder),
                    () -> assertEquals(protocol >= ProtocolInfo.v1_1_1, decoded.isFlying),
                    () -> assertEquals(protocol >= ProtocolInfo.v1_1_0, decoded.muted),
                    () -> assertEquals(protocol >= ProtocolInfo.v0_14_2, decoded.userPermission == 1)
            );
        }
    }

    @Test
    @DisplayName("InventoryAction 应按协议边界写槽位与附魔字段")
    void inventoryActionShouldAlignAcrossProtocols() {
        for (int protocol : new int[]{91, 92, 100, 107, 108, 110, 113}) {
            InventoryActionPacket packet = new InventoryActionPacket();
            packet.protocol = protocol;
            packet.actionId = 2;
            packet.item = Item.get(Item.BOOK, 0, 1);
            packet.enchantmentId = 5;
            packet.enchantmentLevel = 3;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putUnsignedVarInt(2);
            expected.putSlot(Item.get(Item.BOOK, 0, 1), protocol);
            expected.putVarInt(5);
            expected.putVarInt(3);
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("LevelSoundEvent 应按协议阈值映射声音编号")
    void levelSoundEventShouldAlignAcrossProtocols() {
        // 0.16.0
        assertEquals(80, encodeSoundByte(91, LevelSoundEventPacket.SOUND_SHULKERBOX_OPEN));
        assertEquals(10, encodeSoundByte(91, LevelSoundEventPacket.SOUND_AMBIENT_IN_WATER));
        assertEquals(15, encodeSoundByte(91, LevelSoundEventPacket.SOUND_HURT));
        assertEquals(26, encodeSoundByte(91, LevelSoundEventPacket.SOUND_SWIM));
        assertEquals(60, encodeSoundByte(91, LevelSoundEventPacket.SOUND_DENY));
        assertEquals(74, encodeSoundByte(91, LevelSoundEventPacket.SOUND_BUCKET_FILL_LAVA));
        assertEquals(75, encodeSoundByte(91, LevelSoundEventPacket.SOUND_BUCKET_EMPTY_WATER));
        assertEquals(79, encodeSoundByte(91, LevelSoundEventPacket.SOUND_DEFAULT));
        assertEquals(80, encodeSoundByte(91, LevelSoundEventPacket.SOUND_UNDEFINED));
        assertEquals(0, decodeSound(91, 0));
        assertEquals(8, decodeSound(91, 8));
        assertEquals(11, decodeSound(91, 10));
        assertEquals(16, decodeSound(91, 15));
        assertEquals(28, decodeSound(91, 26));
        assertEquals(68, decodeSound(91, 60));
        assertEquals(82, decodeSound(91, 74));
        assertEquals(83, decodeSound(91, 75));
        assertEquals(106, decodeSound(91, 79));
        assertEquals(107, decodeSound(91, 80));
        assertEquals(107, decodeSound(91, 90));

        // 1.0.0.0 (92)
        assertEquals(87, encodeSoundByte(92, LevelSoundEventPacket.SOUND_SHULKER_OPEN));
        assertEquals(88, encodeSoundByte(92, LevelSoundEventPacket.SOUND_SHULKER_CLOSE));
        assertEquals(89, encodeSoundByte(92, LevelSoundEventPacket.SOUND_DEFAULT));
        assertEquals(90, encodeSoundByte(92, LevelSoundEventPacket.SOUND_UNDEFINED));
        assertEquals(90, encodeSoundByte(92, LevelSoundEventPacket.SOUND_SHULKERBOX_OPEN));
        assertEquals(58, decodeSound(92, 57));
        assertEquals(64, decodeSound(92, 61));
        assertEquals(65, decodeSound(92, 62));
        assertEquals(90, decodeSound(92, 87));
        assertEquals(91, decodeSound(92, 88));
        assertEquals(106, decodeSound(92, 89));
        assertEquals(107, decodeSound(92, 90));

        // 1.0.2 (100)
        assertEquals(90, encodeSoundByte(100, LevelSoundEventPacket.SOUND_DEFAULT));
        assertEquals(91, encodeSoundByte(100, LevelSoundEventPacket.SOUND_UNDEFINED));
        assertEquals(91, encodeSoundByte(100, LevelSoundEventPacket.SOUND_SHULKERBOX_OPEN));
        assertEquals(106, decodeSound(100, 90));
        assertEquals(107, decodeSound(100, 91));
        assertEquals(64, decodeSound(100, 62));
        assertEquals(91, decodeSound(100, 89));

        // 1.0.4 (102)
        assertEquals(94, encodeSoundByte(102, LevelSoundEventPacket.SOUND_DEFAULT));
        assertEquals(95, encodeSoundByte(102, LevelSoundEventPacket.SOUND_UNDEFINED));
        assertEquals(106, decodeSound(102, 94));
        assertEquals(107, decodeSound(102, 95));

        // 1.0.5 / 1.0.7 / 1.0.8 (108 shares pool 105, threshold only)
        for (int protocol : new int[]{105, 107, 108}) {
            assertEquals(94, encodeSoundByte(protocol, LevelSoundEventPacket.SOUND_CHORUSGROW), "p=" + protocol);
            assertEquals(95, encodeSoundByte(protocol, LevelSoundEventPacket.SOUND_CHORUSDEATH), "p=" + protocol);
            assertEquals(96, encodeSoundByte(protocol, LevelSoundEventPacket.SOUND_DEFAULT), "p=" + protocol);
            assertEquals(97, encodeSoundByte(protocol, LevelSoundEventPacket.SOUND_UNDEFINED), "p=" + protocol);
            assertEquals(97, encodeSoundByte(protocol, LevelSoundEventPacket.SOUND_SHULKERBOX_OPEN), "p=" + protocol);
            assertEquals(96, decodeSound(protocol, 94), "p=" + protocol);
            assertEquals(97, decodeSound(protocol, 95), "p=" + protocol);
            assertEquals(106, decodeSound(protocol, 96), "p=" + protocol);
            assertEquals(107, decodeSound(protocol, 97), "p=" + protocol);
        }

        // 1.1.0+
        for (int protocol : new int[]{110, 113}) {
            assertEquals(62, encodeSoundByte(protocol, 62));
            assertEquals(106, encodeSoundByte(protocol, 106));
            assertEquals(107, encodeSoundByte(protocol, 107));
            assertEquals(62, decodeSound(protocol, 62));
            assertEquals(106, decodeSound(protocol, 106));
            assertEquals(107, decodeSound(protocol, 107));
        }
    }

    private static int encodeSoundByte(int protocol, int sound) {
        LevelSoundEventPacket packet = new LevelSoundEventPacket();
        packet.protocol = protocol;
        packet.sound = sound;
        packet.encode();
        return packet.getBuffer()[1] & 0xff;
    }

    private static int decodeSound(int protocol, int wire) {
        BinaryStream input = new BinaryStream();
        input.putByte((byte) wire);
        input.putVector3f(0f, 0f, 0f);
        input.putVarInt(0);
        input.putVarInt(0);
        input.putBoolean(false);
        input.putBoolean(false);
        LevelSoundEventPacket packet = new LevelSoundEventPacket();
        packet.protocol = protocol;
        packet.setBuffer(input.getBuffer(), 0);
        packet.decode();
        return packet.sound;
    }

    @Test
    @DisplayName("StartGame 应按协议边界编码旧布局与 modern 尾部字段")
    void startGameShouldAlignAcrossProtocols() {
        for (int protocol : new int[]{45, 46, 60, 84, 91, 100, 108, 110, 111, 112, 113}) {
            StartGamePacket packet = new StartGamePacket();
            packet.protocol = protocol;
            packet.seed = 42;
            packet.dimension = 1;
            packet.generator = 2;
            packet.gamemode = 4;
            packet.entityUniqueId = -2L;
            packet.entityRuntimeId = 3L;
            packet.playerGamemode = 5;
            packet.spawnX = 10;
            packet.spawnY = 64;
            packet.spawnZ = -8;
            packet.x = 1.25f;
            packet.y = 64.5f;
            packet.z = -3.75f;
            packet.pitch = 10.5f;
            packet.yaw = 20.25f;
            packet.difficulty = 6;
            packet.b1 = true;
            packet.b2 = false;
            packet.b3 = true;
            packet.rainLevel = 0.25f;
            packet.lightningLevel = 0.5f;
            packet.unknownstr = "u";
            packet.hasAchievementsDisabled = true;
            packet.dayCycleStopTime = -1;
            packet.eduMode = false;
            packet.commandsEnabled = true;
            packet.isTexturePacksRequired = false;
            packet.levelId = "world-id";
            packet.worldName = "Retro";
            packet.premiumWorldTemplateId = "tpl";
            packet.unknown = true;
            packet.currentTick = 12345L;
            RuleData rule = new RuleData();
            rule.name = "r";
            rule.type = 2;
            rule.intValue = 7;
            packet.ruleDatas = new RuleData[]{rule};
            packet.encode();

            BinaryStream expected = new BinaryStream();
            if (protocol < ProtocolInfo.v0_14_0) {
                expected.putInt(42);
                expected.putByte((byte) 1);
                expected.putInt(2);
                expected.putInt(4);
                expected.putLong(-2L);
                expected.putInt(10);
                expected.putInt(64);
                expected.putInt(-8);
                expected.putFloat(1.25f);
                expected.putFloat(64.5f);
                expected.putFloat(-3.75f);
                expected.putByte((byte) 0);
            } else if (protocol < ProtocolInfo.v0_16_0) {
                expected.putInt(42);
                expected.putByte((byte) 1);
                expected.putInt(2);
                expected.putInt(4);
                expected.putLong(-2L);
                expected.putInt(10);
                expected.putInt(64);
                expected.putInt(-8);
                expected.putFloat(1.25f);
                expected.putFloat(64.5f);
                expected.putFloat(-3.75f);
                expected.putBoolean(true);
                expected.putBoolean(false);
                expected.putBoolean(true);
                if (protocol >= ProtocolInfo.v0_14_2) {
                    if (protocol >= ProtocolInfo.v0_15_0) {
                        expected.putFloat(0.25f);
                        expected.putFloat(0.5f);
                    }
                    putLegacyString(expected, "u");
                }
            } else {
                expected.putVarLong(-2L);
                expected.putUnsignedVarLong(3L);
                if (protocol >= ProtocolInfo.v1_1_1) {
                    expected.putVarInt(5);
                }
                expected.putVector3f(1.25f, 64.5f, -3.75f);
                expected.putLFloat(10.5f);
                expected.putLFloat(20.25f);
                expected.putVarInt(42);
                expected.putVarInt(1);
                expected.putVarInt(2);
                expected.putVarInt(4);
                expected.putVarInt(6);
                expected.putBlockCoords(10, 64, -8);
                expected.putBoolean(true);
                expected.putVarInt(-1);
                expected.putBoolean(false);
                expected.putLFloat(0.25f);
                expected.putLFloat(0.5f);
                expected.putBoolean(true);
                expected.putBoolean(false);
                if (protocol >= ProtocolInfo.v1_1_0) {
                    expected.putUnsignedVarInt(1);
                    expected.putRuleData(protocol, rule);
                }
                expected.putString("world-id");
                expected.putString("Retro");
                if (protocol >= ProtocolInfo.v1_1_1) {
                    expected.putString("tpl");
                }
                if (protocol >= ProtocolInfo.v1_1_3) {
                    expected.putBoolean(true);
                    expected.putLLong(12345L);
                }
            }
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("BlockEntityData 应按协议边界编码三整型或 BlockPos")
    void blockEntityDataShouldAlignAcrossProtocols() {
        byte[] nbt = new byte[]{10, 1, 2, 3};
        for (int protocol : new int[]{34, 39, 45, 60, 70, 81, 84, 91, 92, 100, 108, 113}) {
            BlockEntityDataPacket packet = new BlockEntityDataPacket();
            packet.protocol = protocol;
            packet.x = 12;
            packet.y = 65;
            packet.z = -6;
            packet.namedTag = nbt;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            if (protocol < ProtocolInfo.v0_16_0) {
                expected.putInt(12);
                expected.putInt(65);
                expected.putInt(-6);
            } else {
                expected.putBlockCoords(12, 65, -6);
            }
            expected.put(nbt);
            assertArrayEquals(expected.getBuffer(), payload(packet), "encode protocol=" + protocol);

            BlockEntityDataPacket decoded = new BlockEntityDataPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(expected.getBuffer(), 0);
            decoded.decode();
            assertAll("decode protocol=" + protocol,
                    () -> assertEquals(12, decoded.x),
                    () -> assertEquals(65, decoded.y),
                    () -> assertEquals(-6, decoded.z),
                    () -> assertArrayEquals(nbt, decoded.namedTag)
            );
        }
    }

    @Test
    @DisplayName("RemoveBlock 应在旧协议读 eid/int/int/byte，现代协议读 BlockPos")
    void removeBlockShouldAlignAcrossProtocols() {
        long eid = 123456789L;
        for (int protocol : new int[]{34, 37, 39, 45, 46, 60, 70, 81, 82, 84}) {
            BinaryStream input = new BinaryStream();
            input.putLong(eid);
            input.putInt(12);
            input.putInt(-3);
            input.putByte((byte) 65);
            RemoveBlockPacket packet = new RemoveBlockPacket();
            packet.protocol = protocol;
            packet.setBuffer(input.getBuffer(), 0);
            packet.decode();
            assertAll("protocol=" + protocol,
                    () -> assertEquals(eid, packet.eid),
                    () -> assertEquals(12, packet.x),
                    () -> assertEquals(65, packet.y),
                    () -> assertEquals(-3, packet.z),
                    () -> assertEquals(input.getBuffer().length, packet.getOffset())
            );
        }
        for (int protocol : new int[]{91, 108, 113}) {
            BinaryStream input = new BinaryStream();
            input.putBlockCoords(12, 65, -3);
            RemoveBlockPacket packet = new RemoveBlockPacket();
            packet.protocol = protocol;
            packet.setBuffer(input.getBuffer(), 0);
            packet.decode();
            assertAll("protocol=" + protocol,
                    () -> assertEquals(0L, packet.eid),
                    () -> assertEquals(12, packet.x),
                    () -> assertEquals(65, packet.y),
                    () -> assertEquals(-3, packet.z),
                    () -> assertEquals(input.getBuffer().length, packet.getOffset())
            );
        }
    }

    @Test
    @DisplayName("Disconnect 应在旧协议写字符串，现代协议按 hide 开关决定字段")
    void disconnectShouldAlignAcrossProtocols() {
        DisconnectPacket legacy = new DisconnectPacket();
        legacy.protocol = 84;
        legacy.message = "Bye";
        legacy.encode();
        BinaryStream expectedLegacy = new BinaryStream();
        putLegacyString(expectedLegacy, "Bye");
        assertArrayEquals(expectedLegacy.getBuffer(), payload(legacy));

        for (int protocol : new int[]{91, 107, 108, 110, 113}) {
            DisconnectPacket hidden = new DisconnectPacket();
            hidden.protocol = protocol;
            hidden.hideDisconnectionScreen = true;
            hidden.message = "Hidden";
            hidden.encode();
            assertArrayEquals(new byte[]{1}, payload(hidden), "hidden protocol=" + protocol);

            DisconnectPacket visible = new DisconnectPacket();
            visible.protocol = protocol;
            visible.hideDisconnectionScreen = false;
            visible.message = "Bye";
            visible.encode();
            BinaryStream expected = new BinaryStream();
            expected.putBoolean(false);
            expected.putString("Bye");
            assertArrayEquals(expected.getBuffer(), payload(visible), "visible protocol=" + protocol);

            DisconnectPacket decoded = new DisconnectPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(payload(hidden), 0);
            decoded.decode();
            assertEquals("", decoded.message);
        }
    }

    @Test
    @DisplayName("Transfer 应按字符串+小端端口解码且端口保持无符号")
    void transferShouldDecodePortAsUnsignedLittleEndianShort() {
        for (int protocol : new int[]{34, 92, 113}) {
            BinaryStream input = new BinaryStream();
            if (protocol < ProtocolInfo.v0_16_0) {
                putLegacyString(input, "example.com");
            } else {
                input.putString("example.com");
            }
            input.putLShort(50000);
            TransferPacket packet = new TransferPacket();
            packet.protocol = protocol;
            packet.setBuffer(input.getBuffer(), 0);
            packet.decode();
            assertAll("protocol=" + protocol,
                    () -> assertEquals("example.com", packet.address),
                    () -> assertEquals(50000, packet.port),
                    () -> assertEquals(input.getBuffer().length, packet.getOffset())
            );

            packet.address = "example.com";
            packet.port = 50000;
            packet.encode();
            BinaryStream expected = new BinaryStream();
            if (protocol < ProtocolInfo.v0_16_0) {
                putLegacyString(expected, "example.com");
            } else {
                expected.putString("example.com");
            }
            expected.putLShort(50000);
            assertArrayEquals(expected.getBuffer(), payload(packet), "encode protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("UseItem 应按协议边界解析 slot 与 interactBlockId")
    void useItemShouldAlignAcrossProtocols() {
        Item item = Item.get(Item.STONE, 0, 1);
        for (int protocol : new int[]{45, 46, 60, 70, 91, 92, 100, 108, 110, 113}) {
            BinaryStream input = new BinaryStream();
            if (protocol < ProtocolInfo.v0_16_0) {
                input.putInt(1);
                input.putInt(64);
                input.putInt(-2);
                input.putByte((byte) 3);
                input.putFloat(0.1f);
                input.putFloat(0.2f);
                input.putFloat(0.3f);
                input.putFloat(10.0f);
                input.putFloat(65.0f);
                input.putFloat(1.5f);
                if (protocol >= ProtocolInfo.v0_14_3) {
                    input.putInt(4);
                }
                putLegacySlot(input, item);
            } else {
                input.putBlockCoords(1, 64, -2);
                if (protocol >= ProtocolInfo.v1_0_0_0) {
                    input.putUnsignedVarInt(7);
                }
                input.putVarInt(3);
                input.putVector3f(0.1f, 0.2f, 0.3f);
                input.putVector3f(10.0f, 65.0f, 1.5f);
                input.putVarInt(4);
                input.putSlot(item, protocol);
            }
            UseItemPacket packet = new UseItemPacket();
            packet.protocol = protocol;
            packet.setBuffer(input.getBuffer(), 0);
            packet.decode();

            assertAll("protocol=" + protocol,
                    () -> assertEquals(1, packet.x),
                    () -> assertEquals(64, packet.y),
                    () -> assertEquals(-2, packet.z),
                    () -> assertEquals(3, packet.face),
                    () -> assertEquals(protocol >= ProtocolInfo.v1_0_0_0 ? 7 : 0, packet.interactBlockId),
                    () -> assertEquals(protocol < ProtocolInfo.v0_14_3 ? -1 : 4, packet.slot),
                    () -> assertEquals(Item.STONE, packet.item.getId()),
                    () -> assertEquals(1, packet.item.getCount()),
                    () -> assertEquals(input.getBuffer().length, packet.getOffset())
            );
        }
    }

    @Test
    @DisplayName("TextPacket 应按协议边界解码 chat/popup/translation/whisper/announcement")
    void textPacketShouldAlignAcrossProtocols() {
        BinaryStream translation84 = new BinaryStream();
        translation84.putByte(TextPacket.TYPE_TRANSLATION);
        putLegacyString(translation84, "hi");
        translation84.putByte((byte) 2);
        putLegacyString(translation84, "p1");
        putLegacyString(translation84, "p2");
        TextPacket d84 = new TextPacket();
        d84.protocol = 84;
        d84.setBuffer(translation84.getBuffer(), 0);
        d84.decode();
        assertAll(
                () -> assertEquals("hi", d84.message),
                () -> assertArrayEquals(new String[]{"p1", "p2"}, d84.parameters),
                () -> assertEquals(translation84.getBuffer().length, d84.getOffset())
        );

        BinaryStream popup92 = new BinaryStream();
        popup92.putByte(TextPacket.TYPE_POPUP);
        popup92.putString("pop");
        popup92.putUnsignedVarInt(2);
        popup92.putString("a");
        popup92.putString("b");
        TextPacket dpopup = new TextPacket();
        dpopup.protocol = 92;
        dpopup.setBuffer(popup92.getBuffer(), 0);
        dpopup.decode();
        assertAll(
                () -> assertEquals("pop", dpopup.message),
                () -> assertArrayEquals(new String[]{"a", "b"}, dpopup.parameters)
        );

        BinaryStream chat92 = new BinaryStream();
        chat92.putByte(TextPacket.TYPE_CHAT);
        chat92.putString("Alice");
        chat92.putString("Hello");
        TextPacket dchat = new TextPacket();
        dchat.protocol = 92;
        dchat.setBuffer(chat92.getBuffer(), 0);
        dchat.decode();
        assertAll(
                () -> assertEquals("Alice", dchat.source),
                () -> assertEquals("Hello", dchat.message)
        );

        BinaryStream whisper91 = new BinaryStream();
        whisper91.putByte(TextPacket.TYPE_WHISPER);
        whisper91.putString("Alice");
        whisper91.putString("Hi");
        TextPacket dw91 = new TextPacket();
        dw91.protocol = 91;
        dw91.setBuffer(whisper91.getBuffer(), 0);
        dw91.decode();
        assertAll(
                () -> assertEquals("Alice", dw91.source),
                () -> assertEquals("Hi", dw91.message)
        );

        BinaryStream announcement92 = new BinaryStream();
        announcement92.putByte(TextPacket.TYPE_ANNOUNCEMENT);
        announcement92.putString("Server");
        announcement92.putString("Notice");
        TextPacket da92 = new TextPacket();
        da92.protocol = 92;
        da92.setBuffer(announcement92.getBuffer(), 0);
        da92.decode();
        assertAll(
                () -> assertEquals("Server", da92.source),
                () -> assertEquals("Notice", da92.message)
        );

        TextPacket early84 = new TextPacket();
        early84.protocol = 84;
        early84.setBuffer(new byte[]{TextPacket.TYPE_WHISPER}, 0);
        early84.decode();
        assertEquals(1, early84.getOffset());

        TextPacket early91 = new TextPacket();
        early91.protocol = 91;
        early91.setBuffer(new byte[]{TextPacket.TYPE_ANNOUNCEMENT}, 0);
        early91.decode();
        assertEquals(1, early91.getOffset());
    }

    @Test
    @DisplayName("Login 应在 91-110 解压负载，111+ 直接读取负载")
    void loginShouldAlignAcrossProtocols() throws Exception {
        byte[] skinData = new byte[Skin.SINGLE_SKIN_SIZE];
        Arrays.fill(skinData, (byte) 4);

        BinaryStream payload = new BinaryStream();
        byte[] chain = "{\"chain\":[]}".getBytes(StandardCharsets.UTF_8);
        payload.putLInt(chain.length);
        payload.put(chain);
        String json = "{\"ClientRandomId\":321,\"ServerAddress\":\"127.0.0.1:19132\",\"SkinId\":\""
                + Skin.MODEL_ALEX + "\",\"SkinData\":\"" + Base64.getEncoder().encodeToString(skinData) + "\"}";
        byte[] token = ("header." + Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8)))
                .getBytes(StandardCharsets.UTF_8);
        payload.putLInt(token.length);
        payload.put(token);

        for (int protocol : new int[]{91, 100, 107, 108, 110}) {
            byte[] compressed = Zlib.deflate(payload.getBuffer());
            BinaryStream input = new BinaryStream();
            input.putInt(protocol);
            input.putByte((byte) 0);
            input.putByteArray(compressed);

            LoginPacket packet = new LoginPacket();
            packet.protocol = protocol;
            packet.setBuffer(input.getBuffer(), 0);
            packet.decode();
            assertAll("compressed protocol=" + protocol,
                    () -> assertEquals(protocol, packet.getProtocol()),
                    () -> assertEquals(321L, packet.clientId),
                    () -> assertEquals(Skin.MODEL_ALEX, packet.getSkin().getModel()),
                    () -> assertArrayEquals(skinData, packet.getSkin().getData())
            );
        }

        for (int protocol : new int[]{111, 112, 113}) {
            BinaryStream input = new BinaryStream();
            input.putInt(protocol);
            input.putByte((byte) 0);
            input.putByteArray(payload.getBuffer());

            LoginPacket packet = new LoginPacket();
            packet.protocol = protocol;
            packet.setBuffer(input.getBuffer(), 0);
            packet.decode();
            assertAll("raw protocol=" + protocol,
                    () -> assertEquals(protocol, packet.getProtocol()),
                    () -> assertEquals(321L, packet.clientId),
                    () -> assertEquals(Skin.MODEL_ALEX, packet.getSkin().getModel()),
                    () -> assertArrayEquals(skinData, packet.getSkin().getData())
            );
        }
    }

    @Test
    @DisplayName("MoveEntity 旧协议应完整消费多条记录并按协议编码旋转与尾字段")
    void moveEntityShouldAlignAcrossProtocols() {
        BinaryStream multi = new BinaryStream();
        multi.putInt(2);
        multi.putLong(777L);
        multi.putFloat(1.25f);
        multi.putFloat(65.5f);
        multi.putFloat(-3.75f);
        multi.putFloat(90.5f);
        multi.putFloat(180.25f);
        multi.putFloat(-45.5f);
        multi.putLong(1L);
        multi.putFloat(0f);
        multi.putFloat(0f);
        multi.putFloat(0f);
        multi.putFloat(0f);
        multi.putFloat(0f);
        multi.putFloat(0f);

        MoveEntityPacket decoded = new MoveEntityPacket();
        decoded.protocol = 70;
        decoded.setBuffer(multi.getBuffer(), 0);
        decoded.decode();
        assertAll(
                () -> assertEquals(777L, decoded.eid),
                () -> assertEquals(1.25, decoded.x),
                () -> assertEquals(65.5, decoded.y),
                () -> assertEquals(-3.75, decoded.z),
                () -> assertEquals(90.5, decoded.yaw),
                () -> assertEquals(180.25, decoded.headYaw),
                () -> assertEquals(-45.5, decoded.pitch),
                () -> assertEquals(multi.getBuffer().length, decoded.getOffset())
        );

        MoveEntityPacket empty = new MoveEntityPacket();
        empty.protocol = 70;
        empty.setBuffer(new byte[]{0, 0, 0, 0}, 0);
        empty.decode();
        assertEquals(4, empty.getOffset());

        BinaryStream oversized = new BinaryStream();
        oversized.putInt(Integer.MAX_VALUE);
        MoveEntityPacket oversizedPacket = new MoveEntityPacket();
        oversizedPacket.protocol = 70;
        oversizedPacket.setBuffer(oversized.getBuffer(), 0);
        oversizedPacket.decode();
        assertAll(
                () -> assertEquals(0L, oversizedPacket.eid),
                () -> assertEquals(4, oversizedPacket.getOffset())
        );

        for (int protocol : new int[]{81, 84}) {
            MoveEntityPacket packet = new MoveEntityPacket();
            packet.protocol = protocol;
            packet.eid = 777L;
            packet.x = 1.25;
            packet.y = 65.5;
            packet.z = -3.75;
            packet.pitch = 45;
            packet.headYaw = 90;
            packet.yaw = 180;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putLong(777L);
            expected.putFloat(1.25f);
            expected.putFloat(65.5f);
            expected.putFloat(-3.75f);
            expected.putByte((byte) (45 / (360d / 256d)));
            expected.putByte((byte) (90 / (360d / 256d)));
            expected.putByte((byte) (180 / (360d / 256d)));
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);
        }

        for (int protocol : new int[]{91, 110, 111, 113}) {
            MoveEntityPacket packet = new MoveEntityPacket();
            packet.protocol = protocol;
            packet.eid = 777L;
            packet.x = 1.25;
            packet.y = 65.5;
            packet.z = -3.75;
            packet.pitch = 45;
            packet.headYaw = 90;
            packet.yaw = 180;
            packet.flags = 9;
            packet.secondFlags = true;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putUnsignedVarLong(777L);
            expected.putVector3f(1.25f, 65.5f, -3.75f);
            expected.putByte((byte) (45 / (360d / 256d)));
            expected.putByte((byte) (90 / (360d / 256d)));
            expected.putByte((byte) (180 / (360d / 256d)));
            if (protocol >= ProtocolInfo.v1_1_0) {
                expected.putByte((byte) 9);
            }
            if (protocol >= ProtocolInfo.v1_1_1) {
                expected.putBoolean(true);
            }
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);

            MoveEntityPacket roundTrip = new MoveEntityPacket();
            roundTrip.protocol = protocol;
            roundTrip.setBuffer(expected.getBuffer(), 0);
            roundTrip.decode();
            assertAll("roundtrip protocol=" + protocol,
                    () -> assertEquals(777L, roundTrip.eid),
                    () -> assertEquals(protocol >= ProtocolInfo.v1_1_0 ? 9 : 0, roundTrip.flags),
                    () -> assertEquals(protocol >= ProtocolInfo.v1_1_1, roundTrip.secondFlags),
                    () -> assertEquals(expected.getBuffer().length, roundTrip.getOffset())
            );
        }
    }

    @Test
    @DisplayName("MobEquipment 应按协议边界编码 eid、槽位与 windowId")
    void mobEquipmentShouldAlignAcrossProtocols() {
        Item item = Item.get(Item.STONE_SWORD, 0, 1);
        BinaryStream legacy = new BinaryStream();
        legacy.putLong(7L);
        putLegacySlot(legacy, item);
        legacy.putByte((byte) 1);
        legacy.putByte((byte) 2);
        MobEquipmentPacket p60 = new MobEquipmentPacket();
        p60.protocol = 60;
        p60.eid = 7L;
        p60.item = item;
        p60.slot = 1;
        p60.selectedSlot = 2;
        p60.encode();
        assertArrayEquals(legacy.getBuffer(), payload(p60));

        for (int protocol : new int[]{91, 92, 100, 107, 108, 110, 113}) {
            MobEquipmentPacket packet = new MobEquipmentPacket();
            packet.protocol = protocol;
            packet.eid = 7L;
            packet.item = item;
            packet.slot = 1;
            packet.selectedSlot = 2;
            packet.windowId = 119;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putUnsignedVarLong(7L);
            expected.putSlot(item, protocol);
            expected.putByte((byte) 1);
            expected.putByte((byte) 2);
            expected.putByte((byte) 119);
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);

            MobEquipmentPacket decoded = new MobEquipmentPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(expected.getBuffer(), 0);
            decoded.decode();
            assertAll("decode protocol=" + protocol,
                    () -> assertEquals(7L, decoded.eid),
                    () -> assertEquals(Item.STONE_SWORD, decoded.item.getId()),
                    () -> assertEquals(1, decoded.slot),
                    () -> assertEquals(2, decoded.selectedSlot),
                    () -> assertEquals(119, decoded.windowId),
                    () -> assertEquals(expected.getBuffer().length, decoded.getOffset())
            );
        }
    }

    @Test
    @DisplayName("AddItemEntity 应按协议边界编码 eid、槽位、位置与 metadata")
    void addItemEntityShouldAlignAcrossProtocols() {
        Item item = Item.get(Item.STONE, 0, 1);
        EntityMetadata metadata = new EntityMetadata().putLong(Entity.DATA_FLAGS, 1L);
        for (int protocol : new int[]{60, 91, 107, 108, 110, 111, 113}) {
            AddItemEntityPacket packet = new AddItemEntityPacket();
            packet.protocol = protocol;
            packet.entityUniqueId = 77L;
            packet.entityRuntimeId = 88L;
            packet.item = item;
            packet.x = 1.25f;
            packet.y = 64.5f;
            packet.z = -3.75f;
            packet.speedX = 0.1f;
            packet.speedY = 0.2f;
            packet.speedZ = 0.3f;
            packet.metadata = metadata;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            if (protocol < ProtocolInfo.v0_16_0) {
                expected.putLong(88L);
                putLegacySlot(expected, item);
                expected.putFloat(1.25f);
                expected.putFloat(64.5f);
                expected.putFloat(-3.75f);
                expected.putFloat(0.1f);
                expected.putFloat(0.2f);
                expected.putFloat(0.3f);
            } else {
                expected.putVarLong(77L);
                expected.putUnsignedVarLong(88L);
                expected.putSlot(item, protocol);
                expected.putVector3f(1.25f, 64.5f, -3.75f);
                expected.putVector3f(0.1f, 0.2f, 0.3f);
                if (protocol >= ProtocolInfo.v1_1_1) {
                    expected.put(Binary.writeMetadata(protocol, metadata));
                }
            }
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("AddPlayer 应按协议边界编码 UUID、角度与槽位")
    void addPlayerShouldAlignAcrossProtocols() {
        UUID uuid = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");
        Item item = Item.get(Item.STONE_SWORD, 0, 1);
        EntityMetadata metadata = new EntityMetadata();

        AddPlayerPacket legacy = new AddPlayerPacket();
        legacy.protocol = 60;
        legacy.uuid = uuid;
        legacy.username = "Retro";
        legacy.entityRuntimeId = 11L;
        legacy.x = 1.25f;
        legacy.y = 64.5f;
        legacy.z = -3.75f;
        legacy.speedX = 0.1f;
        legacy.speedY = 0.2f;
        legacy.speedZ = 0.3f;
        legacy.yaw = 35f;
        legacy.headYaw = 25f;
        legacy.pitch = 15f;
        legacy.item = null;
        legacy.metadata = metadata;
        legacy.encode();

        BinaryStream expectedLegacy = new BinaryStream();
        expectedLegacy.putUUID(uuid, 60);
        putLegacyString(expectedLegacy, "Retro");
        expectedLegacy.putLong(11L);
        expectedLegacy.putFloat(1.25f);
        expectedLegacy.putFloat(64.5f);
        expectedLegacy.putFloat(-3.75f);
        expectedLegacy.putFloat(0.1f);
        expectedLegacy.putFloat(0.2f);
        expectedLegacy.putFloat(0.3f);
        expectedLegacy.putFloat(35f);
        expectedLegacy.putFloat(25f);
        expectedLegacy.putFloat(15f);
        expectedLegacy.putShort(0);
        expectedLegacy.put(Binary.writeMetadata(60, metadata));
        assertArrayEquals(expectedLegacy.getBuffer(), payload(legacy));

        for (int protocol : new int[]{91, 92, 100, 107, 108, 110, 113}) {
            AddPlayerPacket packet = new AddPlayerPacket();
            packet.protocol = protocol;
            packet.uuid = uuid;
            packet.username = "Retro";
            packet.entityUniqueId = 10L;
            packet.entityRuntimeId = 11L;
            packet.x = 1.25f;
            packet.y = 64.5f;
            packet.z = -3.75f;
            packet.speedX = 0.1f;
            packet.speedY = 0.2f;
            packet.speedZ = 0.3f;
            packet.pitch = 15f;
            packet.headYaw = 25f;
            packet.yaw = 35f;
            packet.item = item;
            packet.metadata = metadata;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putUUID(uuid, protocol);
            expected.putString("Retro");
            expected.putVarLong(10L);
            expected.putUnsignedVarLong(11L);
            expected.putVector3f(1.25f, 64.5f, -3.75f);
            expected.putVector3f(0.1f, 0.2f, 0.3f);
            expected.putLFloat(15f);
            expected.putLFloat(35f);
            expected.putLFloat(25f);
            expected.putSlot(item, protocol);
            expected.put(Binary.writeMetadata(protocol, metadata));
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("PlayerList 现代协议应使用 LE UUID、ZigZag entityId 与结构化皮肤")
    void playerListShouldAlignAcrossProtocols() {
        UUID uuid = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");
        byte[] skinData = new byte[Skin.SINGLE_SKIN_SIZE];
        Arrays.fill(skinData, (byte) 9);
        Skin skin = new Skin(skinData, Skin.MODEL_ALEX);

        for (int protocol : new int[]{91, 108, 110, 113}) {
            PlayerListPacket add = new PlayerListPacket();
            add.protocol = protocol;
            add.type = PlayerListPacket.TYPE_ADD;
            add.entries = new PlayerListPacket.Entry[]{new PlayerListPacket.Entry(uuid, 321L, "Retro", skin)};
            add.encode();

            BinaryStream expected = new BinaryStream();
            expected.putByte(PlayerListPacket.TYPE_ADD);
            expected.putUnsignedVarInt(1);
            expected.putUUID(uuid, protocol);
            expected.putVarLong(321L);
            expected.putString("Retro");
            expected.putString(Skin.MODEL_ALEX);
            expected.putByteArray(skinData);
            assertArrayEquals(expected.getBuffer(), payload(add), "add protocol=" + protocol);

            PlayerListPacket remove = new PlayerListPacket();
            remove.protocol = protocol;
            remove.type = PlayerListPacket.TYPE_REMOVE;
            remove.entries = new PlayerListPacket.Entry[]{new PlayerListPacket.Entry(uuid)};
            remove.encode();

            BinaryStream expectedRemove = new BinaryStream();
            expectedRemove.putByte(PlayerListPacket.TYPE_REMOVE);
            expectedRemove.putUnsignedVarInt(1);
            expectedRemove.putUUID(uuid, protocol);
            assertArrayEquals(expectedRemove.getBuffer(), payload(remove), "remove protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("ResourcePacksInfo 应按协议阈值编码计数、大小与第 4 字符串")
    void resourcePacksInfoShouldAlignAcrossProtocols() {
        for (int protocol : new int[]{91, 92, 100, 102, 105, 106, 107, 108, 110, 111, 112, 113}) {
            ResourcePacksInfoPacket packet = new ResourcePacksInfoPacket();
            packet.protocol = protocol;
            packet.mustAccept = false;
            packet.behaviourPackEntries = new cn.nukkit.resourcepacks.ResourcePack[0];
            packet.resourcePackEntries = new cn.nukkit.resourcepacks.ResourcePack[]{new ResourcePacksInfoTestPack("pack", "1.0", 321)};
            packet.encode();

            boolean v110 = protocol == ProtocolInfo.v1_1_0;
            boolean extra = (protocol >= ProtocolInfo.v1_0_6 && protocol < ProtocolInfo.v1_1_0) || protocol >= ProtocolInfo.v1_1_1;
            BinaryStream expected = new BinaryStream();
            expected.putBoolean(false);
            if (v110) {
                expected.putUnsignedVarInt(0);
                expected.putUnsignedVarInt(1);
            } else {
                expected.putLShort(0);
                expected.putLShort(1);
            }
            expected.putString("pack");
            expected.putString("1.0");
            if (v110) {
                expected.putUnsignedVarLong(321);
            } else {
                expected.putLLong(321);
            }
            if (extra) {
                expected.putString("");
            }
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);
        }
    }

    private static final class ResourcePacksInfoTestPack implements cn.nukkit.resourcepacks.ResourcePack {
        private final String id;
        private final String version;
        private final int size;

        private ResourcePacksInfoTestPack(String id, String version, int size) {
            this.id = id;
            this.version = version;
            this.size = size;
        }

        @Override
        public String getPackName() {
            return id;
        }

        @Override
        public String getPackId() {
            return id;
        }

        @Override
        public String getPackVersion() {
            return version;
        }

        @Override
        public int getPackSize() {
            return size;
        }

        @Override
        public byte[] getSha256() {
            return new byte[32];
        }

        @Override
        public byte[] getPackChunk(int off, int len) {
            return new byte[0];
        }
    }

    @Test
    @DisplayName("SetEntityData 与 SetTime 应按协议边界编码")
    void setEntityDataAndTimeShouldAlignAcrossProtocols() {
        EntityMetadata metadata = new EntityMetadata().putLong(Entity.DATA_FLAGS, 1L);
        for (int protocol : new int[]{60, 91, 108, 113}) {
            SetEntityDataPacket packet = new SetEntityDataPacket();
            packet.protocol = protocol;
            packet.eid = 99L;
            packet.metadata = metadata;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            if (protocol < ProtocolInfo.v0_16_0) {
                expected.putLong(99L);
            } else {
                expected.putUnsignedVarLong(99L);
            }
            expected.put(Binary.writeMetadata(protocol, metadata));
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);
        }

        for (int protocol : new int[]{34, 84, 91, 107, 108, 110, 113}) {
            SetTimePacket packet = new SetTimePacket();
            packet.protocol = protocol;
            packet.time = 6000;
            packet.started = false;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            if (protocol < ProtocolInfo.v0_16_0) {
                expected.putInt(6000);
                expected.putByte((byte) 0);
            } else if (protocol < ProtocolInfo.v1_1_0) {
                expected.putVarInt(6000);
                expected.putBoolean(false);
            } else {
                expected.putVarInt(6000);
            }
            assertArrayEquals(expected.getBuffer(), payload(packet), "set time protocol=" + protocol);

            SetTimePacket decoded = new SetTimePacket();
            decoded.protocol = protocol;
            decoded.setBuffer(expected.getBuffer(), 0);
            decoded.decode();
            assertAll("decode set time protocol=" + protocol,
                    () -> assertEquals(6000, decoded.time),
                    () -> assertEquals(expected.getBuffer().length, decoded.getOffset())
            );
        }
    }

    @Test
    @DisplayName("Animate 应按协议边界编码 action、无符号 eid 与条件 float")
    void animateShouldAlignAcrossProtocols() {
        for (int protocol : new int[]{34, 84, 91, 92, 100, 107, 108, 110, 113}) {
            AnimatePacket packet = new AnimatePacket();
            packet.protocol = protocol;
            packet.action = 0x81;
            packet.eid = 9L;
            packet.unknown = 2.5f;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            if (protocol < ProtocolInfo.v0_16_0) {
                expected.putByte((byte) 0x81);
                expected.putLong(9L);
                expected.putFloat(2.5f);
            } else {
                expected.putVarInt(0x81);
                expected.putUnsignedVarLong(9L);
                expected.putLFloat(2.5f);
            }
            assertArrayEquals(expected.getBuffer(), payload(packet), "encode protocol=" + protocol);

            AnimatePacket decoded = new AnimatePacket();
            decoded.protocol = protocol;
            decoded.setBuffer(expected.getBuffer(), 0);
            decoded.decode();
            assertAll("decode protocol=" + protocol,
                    () -> assertEquals(0x81, decoded.action),
                    () -> assertEquals(9L, decoded.eid),
                    () -> assertEquals(2.5f, decoded.unknown, 0.0001f),
                    () -> assertEquals(expected.getBuffer().length, decoded.getOffset())
            );
        }
    }

    @Test
    @DisplayName("MovePlayer 应按协议边界编码 eid、ridingEid 与 teleport 整数")
    void movePlayerShouldAlignAcrossProtocols() {
        MovePlayerPacket legacy = new MovePlayerPacket();
        legacy.protocol = 84;
        legacy.eid = 9L;
        legacy.x = 1.25f;
        legacy.y = 64.5f;
        legacy.z = -3.75f;
        legacy.yaw = 35f;
        legacy.headYaw = 25f;
        legacy.pitch = 15f;
        legacy.mode = MovePlayerPacket.MODE_NORMAL;
        legacy.onGround = true;
        legacy.encode();

        BinaryStream expectedLegacy = new BinaryStream();
        expectedLegacy.putLong(9L);
        expectedLegacy.putFloat(1.25f);
        expectedLegacy.putFloat(64.5f);
        expectedLegacy.putFloat(-3.75f);
        expectedLegacy.putFloat(35f);
        expectedLegacy.putFloat(25f);
        expectedLegacy.putFloat(15f);
        expectedLegacy.putByte(MovePlayerPacket.MODE_NORMAL);
        expectedLegacy.putByte((byte) 1);
        assertArrayEquals(expectedLegacy.getBuffer(), payload(legacy));

        for (int protocol : new int[]{91, 108, 110, 111, 112, 113}) {
            MovePlayerPacket packet = new MovePlayerPacket();
            packet.protocol = protocol;
            packet.eid = 9L;
            packet.x = 1.25f;
            packet.y = 64.5f;
            packet.z = -3.75f;
            packet.pitch = 15f;
            packet.yaw = 35f;
            packet.headYaw = 25f;
            packet.mode = MovePlayerPacket.MODE_ROTATION;
            packet.onGround = true;
            packet.ridingEid = 77L;
            packet.teleportX = 1234;
            packet.teleportY = -5678;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putUnsignedVarLong(9L);
            expected.putVector3f(1.25f, 64.5f, -3.75f);
            expected.putLFloat(15f);
            expected.putLFloat(35f);
            expected.putLFloat(25f);
            expected.putByte(MovePlayerPacket.MODE_ROTATION);
            expected.putBoolean(true);
            if (protocol >= ProtocolInfo.v1_1_1) {
                expected.putUnsignedVarLong(77L);
            }
            if (protocol >= ProtocolInfo.v1_1_2) {
                expected.putLInt(1234);
                expected.putLInt(-5678);
            }
            assertArrayEquals(expected.getBuffer(), payload(packet), "protocol=" + protocol);

            MovePlayerPacket decoded = new MovePlayerPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(expected.getBuffer(), 0);
            decoded.decode();
            assertAll("decode protocol=" + protocol,
                    () -> assertEquals(9L, decoded.eid),
                    () -> assertEquals(protocol >= ProtocolInfo.v1_1_1 ? 77L : 0L, decoded.ridingEid),
                    () -> assertEquals(protocol >= ProtocolInfo.v1_1_2 ? 1234 : 0, decoded.teleportX),
                    () -> assertEquals(protocol >= ProtocolInfo.v1_1_2 ? -5678 : 0, decoded.teleportY),
                    () -> assertEquals(expected.getBuffer().length, decoded.getOffset())
            );
        }
    }
}
