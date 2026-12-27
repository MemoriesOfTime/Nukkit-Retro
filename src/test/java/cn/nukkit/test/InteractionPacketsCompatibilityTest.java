package cn.nukkit.test;

import cn.nukkit.item.Item;
import cn.nukkit.network.protocol.*;
import cn.nukkit.utils.BinaryStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Interaction Packets Protocol Compatibility")
class InteractionPacketsCompatibilityTest {

    private static byte[] payload(DataPacket packet) {
        return Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length);
    }

    private static void decode(DataPacket packet, int protocol, BinaryStream input) {
        packet.protocol = protocol;
        packet.setBuffer(input.getBuffer(), 0);
        packet.decode();
    }

    private static void assertEncodedPayload(DataPacket packet, BinaryStream expected) {
        assertArrayEquals(expected.getBuffer(), payload(packet));
    }

    private static void assertEncodedPayload(DataPacket packet, byte[] expected) {
        assertArrayEquals(expected, payload(packet));
    }

    private static void putLegacySlot(BinaryStream out, int protocol, Item item) {
        if (item == null || item.getId() == 0) {
            out.putShort(0);
            return;
        }
        out.putShort(item.getId());
        out.putByte((byte) item.getCount());
        out.putShort(item.hasMeta() ? item.getDamage() : -1);
        byte[] nbt = item.getCompoundTag();
        if (protocol > ProtocolInfo.v0_13_2) {
            out.putLShort(nbt.length);
        } else {
            out.putShort(nbt.length);
        }
        out.put(nbt);
    }

    private static void putModernSlotWithoutComponents(BinaryStream out, Item item) {
        if (item == null || item.getId() == 0) {
            out.putVarInt(0);
            return;
        }
        out.putVarInt(item.getId());
        int auxValue = (((item.hasMeta() ? item.getDamage() : -1) & 0x7fff) << 8) | item.getCount();
        out.putVarInt(auxValue);
        byte[] nbt = item.getCompoundTag();
        out.putLShort(nbt.length);
        out.put(nbt);
    }

    private static void putModernSlotWithComponents(BinaryStream out, Item item) {
        putModernSlotWithoutComponents(out, item);
        out.putVarInt(0);
        out.putVarInt(0);
    }

    private static void assertItemEquals(Item expected, Item actual) {
        assertNotNull(actual);
        assertEquals(expected.getId(), actual.getId());
        assertEquals(expected.getDamage(), actual.getDamage());
        assertEquals(expected.getCount(), actual.getCount());
    }

    @Test
    @DisplayName("BlockPickRequest 三轴坐标均为 ZigZag VarInt")
    void blockPickRequestShouldUseZigZagCoordinates() {
        int[] protocols = {105, 106, 107, 108, 110, 111, 112, 113};
        for (int protocol : protocols) {
            BinaryStream input = new BinaryStream();
            input.putVarInt(-12);
            input.putVarInt(65);
            input.putVarInt(-3);
            input.putByte((byte) 7);

            BlockPickRequestPacket packet = new BlockPickRequestPacket();
            decode(packet, protocol, input);

            assertAll(
                    () -> assertEquals(-12, packet.x),
                    () -> assertEquals(65, packet.y),
                    () -> assertEquals(-3, packet.z),
                    () -> assertEquals(7, packet.selectedSlot)
            );
        }
    }

    private static void assertBossEventRoundTrip(int protocol, BossEventPacket source, BinaryStream expected) {
        source.protocol = protocol;
        source.encode();
        assertEncodedPayload(source, expected);

        BossEventPacket decoded = new BossEventPacket();
        decoded.protocol = protocol;
        decoded.setBuffer(payload(source), 0);
        decoded.decode();

        assertAll(
                () -> assertEquals(source.eid, decoded.eid),
                () -> assertEquals(source.type, decoded.type),
                () -> assertEquals(source.title, decoded.title),
                () -> assertEquals(source.health, decoded.health),
                () -> assertEquals(source.healthPercent, decoded.healthPercent),
                () -> assertEquals(source.flags, decoded.flags),
                () -> assertEquals(source.color, decoded.color),
                () -> assertEquals(source.overlay, decoded.overlay),
                () -> assertEquals(source.playerId, decoded.playerId)
        );
    }

    @Test
    @DisplayName("BossEvent 按 type 编解码全部字段")
    void bossEventShouldEncodeAndDecodeAllTypes() {
        int[] protocols = {91, 92, 107, 108, 110, 113};
        for (int protocol : protocols) {
            BossEventPacket add = new BossEventPacket();
            add.eid = 321L;
            add.type = BossEventPacket.ADD;
            add.title = "Boss";
            add.health = 80.0f;
            add.flags = 1;
            add.color = 2;
            add.overlay = 3;

            BinaryStream expectedAdd = new BinaryStream();
            expectedAdd.putVarLong(321L);
            expectedAdd.putUnsignedVarInt(BossEventPacket.ADD);
            expectedAdd.putString("Boss");
            expectedAdd.putLFloat(80.0f);
            expectedAdd.putLShort(1);
            expectedAdd.putUnsignedVarInt(2);
            expectedAdd.putUnsignedVarInt(3);
            assertBossEventRoundTrip(protocol, add, expectedAdd);

            BossEventPacket update = new BossEventPacket();
            update.eid = 321L;
            update.type = BossEventPacket.UPDATE;
            update.healthPercent = 25.5f;
            BinaryStream expectedUpdate = new BinaryStream();
            expectedUpdate.putVarLong(321L);
            expectedUpdate.putUnsignedVarInt(BossEventPacket.UPDATE);
            expectedUpdate.putLFloat(25.5f);
            assertBossEventRoundTrip(protocol, update, expectedUpdate);

            BossEventPacket playerAdd = new BossEventPacket();
            playerAdd.eid = 321L;
            playerAdd.type = BossEventPacket.PLAYER_ADD;
            playerAdd.playerId = -45L;
            BinaryStream expectedPlayerAdd = new BinaryStream();
            expectedPlayerAdd.putVarLong(321L);
            expectedPlayerAdd.putUnsignedVarInt(BossEventPacket.PLAYER_ADD);
            expectedPlayerAdd.putVarLong(-45L);
            assertBossEventRoundTrip(protocol, playerAdd, expectedPlayerAdd);

            BossEventPacket playerRemove = new BossEventPacket();
            playerRemove.eid = 321L;
            playerRemove.type = BossEventPacket.PLAYER_REMOVE;
            playerRemove.playerId = 45L;
            BinaryStream expectedPlayerRemove = new BinaryStream();
            expectedPlayerRemove.putVarLong(321L);
            expectedPlayerRemove.putUnsignedVarInt(BossEventPacket.PLAYER_REMOVE);
            expectedPlayerRemove.putVarLong(45L);
            assertBossEventRoundTrip(protocol, playerRemove, expectedPlayerRemove);

            BossEventPacket remove = new BossEventPacket();
            remove.eid = 321L;
            remove.type = BossEventPacket.REMOVE;
            BinaryStream expectedRemove = new BinaryStream();
            expectedRemove.putVarLong(321L);
            expectedRemove.putUnsignedVarInt(BossEventPacket.REMOVE);
            assertBossEventRoundTrip(protocol, remove, expectedRemove);

            BossEventPacket titleOnly = new BossEventPacket();
            titleOnly.eid = 321L;
            titleOnly.type = 5;
            titleOnly.title = "Title";
            BinaryStream expectedTitle = new BinaryStream();
            expectedTitle.putVarLong(321L);
            expectedTitle.putUnsignedVarInt(5);
            expectedTitle.putString("Title");
            assertBossEventRoundTrip(protocol, titleOnly, expectedTitle);

            BossEventPacket flagsColor = new BossEventPacket();
            flagsColor.eid = 321L;
            flagsColor.type = 6;
            flagsColor.flags = 1;
            flagsColor.color = 4;
            flagsColor.overlay = 5;
            BinaryStream expectedFlags = new BinaryStream();
            expectedFlags.putVarLong(321L);
            expectedFlags.putUnsignedVarInt(6);
            expectedFlags.putLShort(1);
            expectedFlags.putUnsignedVarInt(4);
            expectedFlags.putUnsignedVarInt(5);
            assertBossEventRoundTrip(protocol, flagsColor, expectedFlags);

            BossEventPacket color = new BossEventPacket();
            color.eid = 321L;
            color.type = 7;
            color.color = 4;
            color.overlay = 5;
            BinaryStream expectedColor = new BinaryStream();
            expectedColor.putVarLong(321L);
            expectedColor.putUnsignedVarInt(7);
            expectedColor.putUnsignedVarInt(4);
            expectedColor.putUnsignedVarInt(5);
            assertBossEventRoundTrip(protocol, color, expectedColor);

            BossEventPacket unknownType = new BossEventPacket();
            unknownType.eid = 321L;
            unknownType.type = 8;
            BinaryStream expectedUnknown = new BinaryStream();
            expectedUnknown.putVarLong(321L);
            expectedUnknown.putUnsignedVarInt(8);
            assertBossEventRoundTrip(protocol, unknownType, expectedUnknown);
        }
    }

    @Test
    @DisplayName("ContainerOpen 按版本区分 entityId 与 slots")
    void containerOpenShouldMatchEachProtocolLayout() {
        int[] protocols = {34, 37, 39, 45, 60, 70, 81, 84, 91, 92, 100, 107, 108, 110, 113};
        for (int protocol : protocols) {
            ContainerOpenPacket packet = new ContainerOpenPacket();
            packet.protocol = protocol;
            packet.windowid = 2;
            packet.type = 4;
            packet.slots = 27;
            packet.x = 10;
            packet.y = 65;
            packet.z = -8;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putByte((byte) 2);
            expected.putByte((byte) 4);
            if (protocol < ProtocolInfo.v0_14_0) {
                expected.putShort(27);
                expected.putInt(10);
                expected.putInt(65);
                expected.putInt(-8);
            } else if (protocol < ProtocolInfo.v0_16_0) {
                expected.putShort(27);
                expected.putInt(10);
                expected.putInt(65);
                expected.putInt(-8);
                expected.putLong(-1L);
            } else if (protocol < ProtocolInfo.v1_1_0) {
                expected.putVarInt(27);
                expected.putBlockCoords(10, 65, -8);
                expected.putVarLong(-1L);
            } else {
                expected.putBlockCoords(10, 65, -8);
                expected.putVarLong(-1L);
            }

            assertEncodedPayload(packet, expected);
            if (protocol < ProtocolInfo.v0_14_0) {
                assertEquals(1 + 1 + 1 + 2 + 12, packet.getBuffer().length,
                        "34-39 must not contain entityId");
            } else if (protocol < ProtocolInfo.v0_16_0) {
                assertEquals(1 + 1 + 1 + 2 + 12 + 8, packet.getBuffer().length,
                        "45-84 must contain fixed BE entityId");
            }
        }
    }

    private static BinaryStream containerSetSlotPayload(int protocol, Item item) {
        BinaryStream expected = new BinaryStream();
        expected.putByte((byte) 2);
        if (protocol < ProtocolInfo.v0_13_0) {
            expected.putShort(3);
            putLegacySlot(expected, protocol, item);
        } else if (protocol < ProtocolInfo.v0_16_0) {
            expected.putShort(3);
            expected.putShort(4);
            putLegacySlot(expected, protocol, item);
        } else {
            expected.putVarInt(3);
            expected.putVarInt(4);
            if (protocol < ProtocolInfo.v1_1_0) {
                putModernSlotWithoutComponents(expected, item);
            } else {
                return null;
            }
            if (protocol >= ProtocolInfo.v1_0_0_0) {
                expected.putByte((byte) 5);
            }
        }
        return expected;
    }

    @Test
    @DisplayName("ContainerSetSlot 按版本区分槽位宽度、selectedSlot 与组件")
    void containerSetSlotShouldMatchEachProtocolLayout() {
        Item item = Item.get(Item.STONE, 0, 2);
        int[] protocols = {34, 37, 39, 60, 84, 91, 92, 100, 107, 108};
        for (int protocol : protocols) {
            ContainerSetSlotPacket packet = new ContainerSetSlotPacket();
            packet.protocol = protocol;
            packet.windowid = 2;
            packet.slot = 3;
            packet.hotbarSlot = 4;
            packet.selectedSlot = 5;
            packet.item = item;
            packet.encode();

            BinaryStream expected = containerSetSlotPayload(protocol, item);
            assertEncodedPayload(packet, expected);

            ContainerSetSlotPacket decoded = new ContainerSetSlotPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(payload(packet), 0);
            decoded.decode();

            assertAll(
                    () -> assertEquals(2, decoded.windowid),
                    () -> assertEquals(3, decoded.slot),
                    () -> assertEquals(protocol < ProtocolInfo.v0_13_0 ? 0 : 4, decoded.hotbarSlot),
                    () -> assertEquals(protocol >= ProtocolInfo.v1_0_0_0 ? 5 : 0, decoded.selectedSlot),
                    () -> assertItemEquals(item, decoded.item),
                    () -> assertEquals(payload(packet).length, decoded.getOffset())
            );
        }

        int[] componentProtocols = {110, 113};
        for (int protocol : componentProtocols) {
            ContainerSetSlotPacket packet = new ContainerSetSlotPacket();
            packet.protocol = protocol;
            packet.windowid = 2;
            packet.slot = 3;
            packet.hotbarSlot = 4;
            packet.selectedSlot = 5;
            packet.item = item;
            packet.encode();

            ContainerSetSlotPacket decoded = new ContainerSetSlotPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(payload(packet), 0);
            decoded.decode();

            BinaryStream expected = new BinaryStream();
            expected.putByte((byte) 2);
            expected.putVarInt(3);
            expected.putVarInt(4);
            putModernSlotWithComponents(expected, item);
            expected.putByte((byte) 5);
            assertEncodedPayload(packet, expected);
            assertAll(
                    () -> assertEquals(2, decoded.windowid),
                    () -> assertEquals(3, decoded.slot),
                    () -> assertEquals(4, decoded.hotbarSlot),
                    () -> assertEquals(5, decoded.selectedSlot),
                    () -> assertItemEquals(item, decoded.item)
            );

            ContainerSetSlotPacket legacy = new ContainerSetSlotPacket();
            legacy.protocol = ProtocolInfo.v1_0_7;
            legacy.windowid = 2;
            legacy.slot = 3;
            legacy.hotbarSlot = 4;
            legacy.selectedSlot = 5;
            legacy.item = item;
            legacy.encode();
            assertFalse(Arrays.equals(payload(legacy), payload(packet)),
                    "110+ slot payload must carry item components");
            assertEquals(payload(legacy).length + 2, payload(packet).length,
                    "110+ adds the two component varints after ItemInstance");
        }
    }

    @Test
    @DisplayName("EntityEvent 按版本区分字段布局与整数编码")
    void entityEventShouldMatchEachProtocolLayout() {
        int[] oldProtocols = {81, 84};
        for (int protocol : oldProtocols) {
            EntityEventPacket packet = new EntityEventPacket();
            packet.protocol = protocol;
            packet.eid = 321L;
            packet.event = 9;
            packet.unknown = 0x12345678L;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putLong(321L);
            expected.putByte((byte) 9);
            expected.putInt(0x12345678);
            assertEncodedPayload(packet, expected);

            EntityEventPacket decoded = new EntityEventPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(payload(packet), 0);
            decoded.decode();
            assertAll(
                    () -> assertEquals(321L, decoded.eid),
                    () -> assertEquals(9, decoded.event),
                    () -> assertEquals(0x12345678L, decoded.unknown)
            );
        }

        int[] modernProtocols = {91, 107, 108, 110, 113};
        for (int protocol : modernProtocols) {
            EntityEventPacket packet = new EntityEventPacket();
            packet.protocol = protocol;
            packet.eid = 321L;
            packet.event = 9;
            packet.unknown = -1;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putUnsignedVarLong(321L);
            expected.putByte((byte) 9);
            expected.putVarInt(-1);
            assertEncodedPayload(packet, expected);

            EntityEventPacket decoded = new EntityEventPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(payload(packet), 0);
            decoded.decode();
            assertAll(
                    () -> assertEquals(321L, decoded.eid),
                    () -> assertEquals(9, decoded.event),
                    () -> assertEquals(-1L, decoded.unknown)
            );
        }

        EntityEventPacket legacy = new EntityEventPacket();
        legacy.protocol = ProtocolInfo.v0_14_2;
        legacy.eid = 321L;
        legacy.event = 9;
        legacy.unknown = 0;
        legacy.encode();
        BinaryStream legacyExpected = new BinaryStream();
        legacyExpected.putLong(321L);
        legacyExpected.putByte((byte) 9);
        assertEncodedPayload(legacy, legacyExpected);
    }

    @Test
    @DisplayName("EntityFall 按版本区分字段布局")
    void entityFallShouldMatchEachProtocolLayout() {
        int[] validLegacyProtocols = {100, 102, 105, 106, 107, 108};
        for (int protocol : validLegacyProtocols) {
            BinaryStream input = new BinaryStream();
            input.putLFloat(3.5f);
            EntityFallPacket packet = new EntityFallPacket();
            decode(packet, protocol, input);
            assertAll(
                    () -> assertEquals(0L, packet.eid),
                    () -> assertEquals(3.5f, packet.fallDistance),
                    () -> assertFalse(packet.unknown)
            );
        }

        int[] unresolvableProtocols = {91, 92};
        for (int protocol : unresolvableProtocols) {
            EntityFallPacket packet = new EntityFallPacket();
            packet.setBuffer(new byte[0], 0);
            packet.protocol = protocol;
            try {
                packet.decode();
            } catch (Exception e) {
                fail("decode should not throw for protocol " + protocol, e);
            }
            assertAll(
                    () -> assertEquals(0L, packet.eid),
                    () -> assertFalse(packet.unknown)
            );
        }

        int[] modernProtocols = {110, 111, 112, 113};
        for (int protocol : modernProtocols) {
            BinaryStream input = new BinaryStream();
            input.putUnsignedVarLong(321L);
            input.putLFloat(2.25f);
            input.putBoolean(true);
            EntityFallPacket packet = new EntityFallPacket();
            decode(packet, protocol, input);
            assertAll(
                    () -> assertEquals(321L, packet.eid),
                    () -> assertEquals(2.25f, packet.fallDistance),
                    () -> assertTrue(packet.unknown)
            );
        }
    }

    @Test
    @DisplayName("FullChunkData 仅 0.16.0 携带 order 字节")
    void fullChunkDataShouldOnlyCarryOrderOn0160() {
        byte[] data = {1, 2, 3, 4};
        int[] protocols = {91, 92, 100, 107, 108, 110, 113};
        for (int protocol : protocols) {
            FullChunkDataPacket packet = new FullChunkDataPacket();
            packet.protocol = protocol;
            packet.chunkX = -3;
            packet.chunkZ = 5;
            packet.order = FullChunkDataPacket.ORDER_LAYERED;
            packet.data = data;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putVarInt(-3);
            expected.putVarInt(5);
            if (protocol == ProtocolInfo.v0_16_0) {
                expected.putByte(FullChunkDataPacket.ORDER_LAYERED);
            }
            expected.putUnsignedVarInt(data.length);
            expected.put(data);
            assertEncodedPayload(packet, expected);

            FullChunkDataPacket decoded = new FullChunkDataPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(payload(packet), 0);
            decoded.decode();
            assertAll(
                    () -> assertEquals(-3, decoded.chunkX),
                    () -> assertEquals(5, decoded.chunkZ),
                    () -> assertArrayEquals(data, decoded.data),
                    () -> assertEquals(protocol == ProtocolInfo.v0_16_0
                            ? FullChunkDataPacket.ORDER_LAYERED : FullChunkDataPacket.ORDER_COLUMNS, decoded.order)
            );
        }
    }

    @Test
    @DisplayName("HurtArmor 旧协议为原始字节，新协议为 ZigZag VarInt")
    void hurtArmorShouldMatchEachProtocolLayout() {
        int[] oldProtocols = {34, 37, 39, 45, 60, 70, 81, 84};
        for (int protocol : oldProtocols) {
            HurtArmorPacket packet = new HurtArmorPacket();
            packet.protocol = protocol;
            packet.health = 120;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putByte((byte) 120);
            assertEncodedPayload(packet, expected);
        }

        int[] modernProtocols = {91, 92, 100, 107, 108, 110, 113};
        for (int protocol : modernProtocols) {
            HurtArmorPacket packet = new HurtArmorPacket();
            packet.protocol = protocol;
            packet.health = 120;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putVarInt(120);
            assertEncodedPayload(packet, expected);
        }
    }

    @Test
    @DisplayName("Interact 按版本区分固定大端和 VarLong 目标")
    void interactShouldMatchEachProtocolLayout() {
        int[] oldProtocols = {34, 37, 39, 45, 60, 70, 81, 84};
        for (int protocol : oldProtocols) {
            InteractPacket packet = new InteractPacket();
            packet.protocol = protocol;
            packet.action = 2;
            packet.target = 321L;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putByte((byte) 2);
            expected.putLong(321L);
            assertEncodedPayload(packet, expected);

            InteractPacket decoded = new InteractPacket();
            decode(decoded, protocol, expected);
            assertAll(
                    () -> assertEquals(2, decoded.action),
                    () -> assertEquals(321L, decoded.target)
            );
        }

        int[] modernProtocols = {91, 92, 100, 107, 108, 110, 113};
        for (int protocol : modernProtocols) {
            InteractPacket packet = new InteractPacket();
            packet.protocol = protocol;
            packet.action = 2;
            packet.target = 321L;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putByte((byte) 2);
            expected.putUnsignedVarLong(321L);
            assertEncodedPayload(packet, expected);

            InteractPacket decoded = new InteractPacket();
            decode(decoded, protocol, expected);
            assertAll(
                    () -> assertEquals(2, decoded.action),
                    () -> assertEquals(321L, decoded.target)
            );
        }
    }

    @Test
    @DisplayName("ItemFrameDropItem 按版本区分坐标布局与 item 字段")
    void itemFrameDropItemShouldMatchEachProtocolLayout() {
        Item item = Item.get(Item.STONE, 0, 2);
        int[] oldProtocols = {45, 60, 70, 81, 84};
        for (int protocol : oldProtocols) {
            BinaryStream input = new BinaryStream();
            input.putInt(-8);
            input.putInt(65);
            input.putInt(10);
            putLegacySlot(input, protocol, item);

            ItemFrameDropItemPacket packet = new ItemFrameDropItemPacket();
            decode(packet, protocol, input);
            assertAll(
                    () -> assertEquals(10, packet.x),
                    () -> assertEquals(65, packet.y),
                    () -> assertEquals(-8, packet.z),
                    () -> assertItemEquals(item, packet.item),
                    () -> assertEquals(input.getBuffer().length, packet.getOffset())
            );
        }

        int[] withItemProtocols = {91, 92, 100};
        for (int protocol : withItemProtocols) {
            BinaryStream input = new BinaryStream();
            input.putBlockCoords(10, 65, -8);
            putModernSlotWithoutComponents(input, item);

            ItemFrameDropItemPacket packet = new ItemFrameDropItemPacket();
            decode(packet, protocol, input);
            assertAll(
                    () -> assertEquals(10, packet.x),
                    () -> assertEquals(65, packet.y),
                    () -> assertEquals(-8, packet.z),
                    () -> assertItemEquals(item, packet.item),
                    () -> assertEquals(input.getBuffer().length, packet.getOffset())
            );
        }

        int[] withoutItemProtocols = {102, 107, 108, 110, 113};
        for (int protocol : withoutItemProtocols) {
            BinaryStream input = new BinaryStream();
            input.putBlockCoords(10, 65, -8);
            ItemFrameDropItemPacket packet = new ItemFrameDropItemPacket();
            decode(packet, protocol, input);
            assertAll(
                    () -> assertEquals(10, packet.x),
                    () -> assertEquals(65, packet.y),
                    () -> assertEquals(-8, packet.z),
                    () -> assertNull(packet.item),
                    () -> assertEquals(input.getBuffer().length, packet.getOffset())
            );
        }
    }

    @Test
    @DisplayName("PlayerInput 按版本区分布尔字段编码")
    void playerInputShouldMatchEachProtocolLayout() {
        int[] flagsProtocols = {34, 37};
        for (int protocol : flagsProtocols) {
            BinaryStream input = new BinaryStream();
            input.putFloat(1.5f);
            input.putFloat(-2.25f);
            input.putByte((byte) 0xC0);
            PlayerInputPacket packet = new PlayerInputPacket();
            decode(packet, protocol, input);
            assertAll(
                    () -> assertEquals(1.5f, packet.motionX),
                    () -> assertEquals(-2.25f, packet.motionY),
                    () -> assertTrue(packet.unknownBool1),
                    () -> assertTrue(packet.unknownBool2)
            );
        }

        int[] byteBoolProtocols = {45, 60, 70, 84};
        for (int protocol : byteBoolProtocols) {
            BinaryStream input = new BinaryStream();
            input.putFloat(1.5f);
            input.putFloat(-2.25f);
            input.putByte((byte) 2);
            input.putByte((byte) 0);
            PlayerInputPacket packet = new PlayerInputPacket();
            decode(packet, protocol, input);
            assertAll(
                    () -> assertEquals(1.5f, packet.motionX),
                    () -> assertEquals(-2.25f, packet.motionY),
                    () -> assertTrue(packet.unknownBool1),
                    () -> assertFalse(packet.unknownBool2)
            );
        }

        int[] modernProtocols = {91, 108, 113};
        for (int protocol : modernProtocols) {
            BinaryStream input = new BinaryStream();
            input.putLFloat(1.5f);
            input.putLFloat(-2.25f);
            input.putBoolean(false);
            input.putBoolean(true);
            PlayerInputPacket packet = new PlayerInputPacket();
            decode(packet, protocol, input);
            assertAll(
                    () -> assertEquals(1.5f, packet.motionX),
                    () -> assertEquals(-2.25f, packet.motionY),
                    () -> assertFalse(packet.unknownBool1),
                    () -> assertTrue(packet.unknownBool2)
            );
        }
    }

    @Test
    @DisplayName("ReplaceItemInSlot 从 1.0.0.0 起追加小端 int slot")
    void replaceItemInSlotShouldMatchEachProtocolLayout() {
        Item item = Item.get(Item.STONE, 0, 2);

        ReplaceItemInSlotPacket packet91 = new ReplaceItemInSlotPacket();
        packet91.protocol = ProtocolInfo.v0_16_0;
        packet91.item = item;
        packet91.slot = 9;
        packet91.encode();

        BinaryStream expected91 = new BinaryStream();
        putModernSlotWithoutComponents(expected91, item);
        assertEncodedPayload(packet91, expected91);

        ReplaceItemInSlotPacket decoded91 = new ReplaceItemInSlotPacket();
        decoded91.protocol = ProtocolInfo.v0_16_0;
        decoded91.setBuffer(payload(packet91), 0);
        decoded91.decode();
        assertAll(
                () -> assertItemEquals(item, decoded91.item),
                () -> assertEquals(0, decoded91.slot),
                () -> assertEquals(payload(packet91).length, decoded91.getOffset())
        );

        int[] slotProtocols = {92, 102, 105, 107, 108};
        for (int protocol : slotProtocols) {
            ReplaceItemInSlotPacket packet = new ReplaceItemInSlotPacket();
            packet.protocol = protocol;
            packet.item = item;
            packet.slot = 9;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            putModernSlotWithoutComponents(expected, item);
            expected.putLInt(9);
            assertEncodedPayload(packet, expected);

            ReplaceItemInSlotPacket decoded = new ReplaceItemInSlotPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(payload(packet), 0);
            decoded.decode();
            assertAll(
                    () -> assertItemEquals(item, decoded.item),
                    () -> assertEquals(9, decoded.slot),
                    () -> assertEquals(payload(packet).length, decoded.getOffset())
            );
        }

        int[] componentProtocols = {110, 113};
        for (int protocol : componentProtocols) {
            ReplaceItemInSlotPacket packet = new ReplaceItemInSlotPacket();
            packet.protocol = protocol;
            packet.item = item;
            packet.slot = 9;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            putModernSlotWithComponents(expected, item);
            expected.putLInt(9);
            assertEncodedPayload(packet, expected);

            BinaryStream tail = new BinaryStream();
            tail.putLInt(9);
            assertArrayEquals(tail.getBuffer(),
                    Arrays.copyOfRange(packet.getBuffer(), packet.getBuffer().length - 4, packet.getBuffer().length));

            ReplaceItemInSlotPacket decoded = new ReplaceItemInSlotPacket();
            decoded.protocol = protocol;
            decoded.setBuffer(payload(packet), 0);
            decoded.decode();
            assertAll(
                    () -> assertItemEquals(item, decoded.item),
                    () -> assertEquals(9, decoded.slot),
                    () -> assertEquals(payload(packet).length, decoded.getOffset())
            );

            ReplaceItemInSlotPacket legacy = new ReplaceItemInSlotPacket();
            legacy.protocol = ProtocolInfo.v1_0_7;
            legacy.item = item;
            legacy.slot = 9;
            legacy.encode();
            assertFalse(Arrays.equals(payload(legacy), payload(packet)),
                    "110+ slot payload must carry item components");
            assertEquals(payload(legacy).length + 2, payload(packet).length,
                    "110+ adds the two component varints after ItemInstance");
        }
    }

    @Test
    @DisplayName("RiderJump 0.15.x 为 8+4 固定字段，0.16+ 为单 VarInt")
    void riderJumpShouldMatchEachProtocolLayout() {
        int[] oldProtocols = {81, 84};
        for (int protocol : oldProtocols) {
            RiderJumpPacket packet = new RiderJumpPacket();
            packet.protocol = protocol;
            packet.uniqueId = 321L;
            packet.unknown = -7;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putLong(321L);
            expected.putInt(-7);
            assertEncodedPayload(packet, expected);

            RiderJumpPacket decoded = new RiderJumpPacket();
            decode(decoded, protocol, expected);
            assertAll(
                    () -> assertEquals(321L, decoded.uniqueId),
                    () -> assertEquals(-7, decoded.unknown)
            );
        }

        int[] modernProtocols = {91, 92, 100, 107, 108, 110, 113};
        for (int protocol : modernProtocols) {
            RiderJumpPacket packet = new RiderJumpPacket();
            packet.protocol = protocol;
            packet.unknown = -7;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putVarInt(-7);
            assertEncodedPayload(packet, expected);

            RiderJumpPacket decoded = new RiderJumpPacket();
            decode(decoded, protocol, expected);
            assertAll(
                    () -> assertEquals(0L, decoded.uniqueId),
                    () -> assertEquals(-7, decoded.unknown)
            );
        }
    }

    @Test
    @DisplayName("SetEntityLink 按版本区分固定大端与 VarLong 及 initiated 字段")
    void setEntityLinkShouldMatchEachProtocolLayout() {
        int[] oldProtocols = {34, 45, 60, 70, 81, 84};
        for (int protocol : oldProtocols) {
            SetEntityLinkPacket packet = new SetEntityLinkPacket();
            packet.protocol = protocol;
            packet.rider = 321L;
            packet.riding = -654L;
            packet.type = 1;
            packet.initiated = true;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putLong(321L);
            expected.putLong(-654L);
            expected.putByte((byte) 1);
            assertEncodedPayload(packet, expected);

            SetEntityLinkPacket decoded = new SetEntityLinkPacket();
            decode(decoded, protocol, expected);
            assertAll(
                    () -> assertEquals(321L, decoded.rider),
                    () -> assertEquals(-654L, decoded.riding),
                    () -> assertEquals(1, decoded.type),
                    () -> assertFalse(decoded.initiated)
            );
        }

        int[] modernProtocols = {91, 92, 100, 107, 108, 110, 113};
        for (int protocol : modernProtocols) {
            SetEntityLinkPacket packet = new SetEntityLinkPacket();
            packet.protocol = protocol;
            packet.rider = 321L;
            packet.riding = -654L;
            packet.type = 0;
            packet.initiated = true;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putVarLong(321L);
            expected.putVarLong(-654L);
            expected.putByte((byte) 0);
            expected.putBoolean(true);
            assertEncodedPayload(packet, expected);

            BinaryStream input = new BinaryStream();
            input.putVarLong(321L);
            input.putVarLong(-654L);
            input.putByte((byte) 0);
            input.putByte((byte) 2);
            SetEntityLinkPacket decoded = new SetEntityLinkPacket();
            decode(decoded, protocol, input);
            assertAll(
                    () -> assertEquals(321L, decoded.rider),
                    () -> assertEquals(-654L, decoded.riding),
                    () -> assertEquals(0, decoded.type),
                    () -> assertTrue(decoded.initiated)
            );
        }
    }

    @Test
    @DisplayName("SpawnExperienceOrb 按版本区分旧固定布局与现代 Vec3+VarInt")
    void spawnExperienceOrbShouldMatchEachProtocolLayout() {
        int[] oldProtocols = {37, 39, 45, 60, 70, 81, 84};
        for (int protocol : oldProtocols) {
            SpawnExperienceOrbPacket packet = new SpawnExperienceOrbPacket();
            packet.protocol = protocol;
            packet.uniqueId = 321L;
            packet.x = 1.5f;
            packet.y = 2.25f;
            packet.z = 3.5f;
            packet.amount = 7;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putLong(321L);
            expected.putFloat(3.5f);
            expected.putFloat(2.25f);
            expected.putFloat(1.5f);
            expected.putInt(7);
            assertEncodedPayload(packet, expected);

            SpawnExperienceOrbPacket decoded = new SpawnExperienceOrbPacket();
            decode(decoded, protocol, expected);
            assertAll(
                    () -> assertEquals(321L, decoded.uniqueId),
                    () -> assertEquals(1.5f, decoded.x),
                    () -> assertEquals(2.25f, decoded.y),
                    () -> assertEquals(3.5f, decoded.z),
                    () -> assertEquals(7, decoded.amount)
            );
        }

        int[] modernProtocols = {91, 92, 100, 107, 108, 110, 113};
        for (int protocol : modernProtocols) {
            SpawnExperienceOrbPacket packet = new SpawnExperienceOrbPacket();
            packet.protocol = protocol;
            packet.x = 1.5f;
            packet.y = 2.25f;
            packet.z = 3.5f;
            packet.amount = 1;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putLFloat(1.5f);
            expected.putLFloat(2.25f);
            expected.putLFloat(3.5f);
            expected.putVarInt(1);
            assertEncodedPayload(packet, expected);

            SpawnExperienceOrbPacket decoded = new SpawnExperienceOrbPacket();
            decode(decoded, protocol, expected);
            assertAll(
                    () -> assertEquals(0L, decoded.uniqueId),
                    () -> assertEquals(1.5f, decoded.x),
                    () -> assertEquals(2.25f, decoded.y),
                    () -> assertEquals(3.5f, decoded.z),
                    () -> assertEquals(1, decoded.amount)
            );
        }
    }
}
