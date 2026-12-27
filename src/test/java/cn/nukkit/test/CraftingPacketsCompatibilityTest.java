package cn.nukkit.test;

import cn.nukkit.inventory.FurnaceRecipe;
import cn.nukkit.inventory.ShapedRecipe;
import cn.nukkit.inventory.ShapelessRecipe;
import cn.nukkit.item.Item;
import cn.nukkit.item.enchantment.Enchantment;
import cn.nukkit.item.enchantment.EnchantmentEntry;
import cn.nukkit.item.enchantment.EnchantmentList;
import cn.nukkit.item.enchantment.EnchantmentType;
import cn.nukkit.network.protocol.CraftingDataPacket;
import cn.nukkit.network.protocol.CraftingEventPacket;
import cn.nukkit.network.protocol.ProtocolInfo;
import cn.nukkit.utils.Binary;
import cn.nukkit.utils.BinaryStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("CraftingData/CraftingEvent Compatibility")
class CraftingPacketsCompatibilityTest {

    private static final UUID RECIPE_ID = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");

    private static final byte[] UUID_BE = {
            0x00, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, 0x77,
            (byte) 0x88, (byte) 0x99, (byte) 0xaa, (byte) 0xbb,
            (byte) 0xcc, (byte) 0xdd, (byte) 0xee, (byte) 0xff
    };

    private static final byte[] UUID_LE = {
            0x77, 0x66, 0x55, 0x44, 0x33, 0x22, 0x11, 0x00,
            (byte) 0xff, (byte) 0xee, (byte) 0xdd, (byte) 0xcc,
            (byte) 0xbb, (byte) 0xaa, (byte) 0x99, (byte) 0x88
    };

    private static final byte[] NBT = {0x0a, 0x01, 0x02, 0x03};

    private static final int[] LEGACY_PROTOCOLS = {
            ProtocolInfo.v0_12_0,
            ProtocolInfo.v0_12_1,
            ProtocolInfo.v0_13_0,
            ProtocolInfo.v0_13_1,
            ProtocolInfo.v0_13_2,
            ProtocolInfo.v0_14_0,
            ProtocolInfo.v0_14_1,
            ProtocolInfo.v0_14_2,
            ProtocolInfo.v0_14_3,
            ProtocolInfo.v0_15_0,
            ProtocolInfo.v0_15_4,
            ProtocolInfo.v0_15_9,
            ProtocolInfo.v0_15_10
    };

    private static final int[] MODERN_PROTOCOLS = {
            ProtocolInfo.v0_16_0,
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

    private static final class FixedEnchantment extends Enchantment {
        FixedEnchantment(int id, String name, int level) {
            super(id, name, 1, EnchantmentType.BREAKABLE);
            this.setLevel(level, false);
        }
    }

    private static Item emptyIngredient() {
        return new Item(Item.AIR, 0, 1, "air");
    }

    private static Item noMetaIngredient() {
        return new Item(Item.COAL, null, 1, "coal");
    }

    private static Item metaIngredient() {
        return new Item(Item.WOOL, 14, 1, "wool");
    }

    private static Item nbtIngredient() {
        return new Item(Item.DIAMOND_SWORD, 1, 1, "sword").setCompoundTag(NBT);
    }

    private static Item resultItem() {
        return new Item(Item.STONE, 0, 2, "stone");
    }

    private static byte[] payloadOf(byte[] packetBytes) {
        return Arrays.copyOfRange(packetBytes, 1, packetBytes.length);
    }

    private static void putLegacySlot(BinaryStream stream, Item item, int protocol) {
        if (item == null || item.getId() == 0) {
            stream.putShort(0);
            return;
        }
        stream.putShort(item.getId());
        stream.putByte((byte) item.getCount());
        stream.putShort(item.hasMeta() ? item.getDamage() : -1);
        byte[] nbt = item.getCompoundTag();
        if (protocol > ProtocolInfo.v0_13_2) {
            stream.putLShort(nbt.length);
        } else {
            stream.putShort(nbt.length);
        }
        stream.put(nbt);
    }

    private static Item readLegacySlot(BinaryStream reader, int protocol) {
        int id = reader.getShort();
        if (id <= 0) {
            return new Item(0, 0, 0, "air");
        }
        int count = reader.getByte();
        int data = reader.getShort();
        boolean hasMeta = data != 0xffff;
        int nbtLen;
        if (protocol > ProtocolInfo.v0_13_2) {
            nbtLen = Binary.readLShort(reader.get(2));
        } else {
            nbtLen = reader.getShort();
        }
        byte[] nbt = nbtLen > 0 ? reader.get(nbtLen) : new byte[0];
        Item item = new Item(id, hasMeta ? data : null, count, "parsed");
        if (nbtLen > 0) {
            item.setCompoundTag(nbt);
        }
        return item;
    }

    private static void putModernSlot(BinaryStream stream, Item item, boolean withComponents) {
        if (item == null || item.getId() == 0) {
            stream.putVarInt(0);
            return;
        }
        stream.putVarInt(item.getId());
        int aux = (((item.hasMeta() ? item.getDamage() : -1) & 0x7fff) << 8) | item.getCount();
        stream.putVarInt(aux);
        byte[] nbt = item.getCompoundTag();
        stream.putLShort(nbt.length);
        stream.put(nbt);
        if (withComponents) {
            stream.putVarInt(0);
            stream.putVarInt(0);
        }
    }

    private static Item readModernSlot(BinaryStream reader, int protocol, boolean withComponents) {
        int id = reader.getVarInt();
        if (id <= 0) {
            return new Item(0, 0, 0, "air");
        }
        int aux = reader.getVarInt();
        int data = aux >> 8;
        if (data == Short.MAX_VALUE) {
            data = -1;
        }
        int count = aux & 0xff;
        int nbtLen = Binary.readLShort(reader.get(2));
        byte[] nbt = nbtLen > 0 ? reader.get(nbtLen) : new byte[0];
        if (withComponents) {
            assertEquals(0, reader.getVarInt(), "canPlaceOn count");
            assertEquals(0, reader.getVarInt(), "canDestroy count");
        }
        Item item = new Item(id, data == -1 ? null : data, count, "parsed");
        if (nbtLen > 0) {
            item.setCompoundTag(nbt);
        }
        return item;
    }

    private static void putModernUuid(BinaryStream stream, UUID uuid) {
        stream.putLLong(uuid.getMostSignificantBits());
        stream.putLLong(uuid.getLeastSignificantBits());
    }

    private static void assertSlotEquals(Item expected, Item actual) {
        assertEquals(expected.getId(), actual.getId());
        if (expected.getId() == 0) {
            return;
        }
        assertEquals(expected.getCount(), actual.getCount());
        assertEquals(expected.hasMeta(), actual.hasMeta());
        if (expected.hasMeta()) {
            assertEquals(expected.getDamage(), actual.getDamage());
        }
        assertArrayEquals(expected.getCompoundTag(), actual.getCompoundTag());
    }

    private static byte[] encodeEntryFrame(int protocol, int entryType, byte[] payload) {
        BinaryStream frame = new BinaryStream();
        if (protocol < ProtocolInfo.v0_16_0) {
            frame.putInt(entryType);
            frame.putInt(payload.length);
            frame.put(payload);
        } else {
            frame.putVarInt(entryType);
            frame.put(payload);
        }
        return frame.getBuffer();
    }

    @Test
    @DisplayName("CraftingData 全部旧协议应使用旧 int32 帧、旧物品槽与 BE UUID")
    void craftingDataLegacyFrameShouldUseOldLayout() {
        for (int protocol : LEGACY_PROTOCOLS) {
            Item empty = emptyIngredient();
            Item noMeta = noMetaIngredient();
            Item meta = metaIngredient();
            Item nbt = nbtIngredient();
            Item result = resultItem();

            ShapelessRecipe recipe = new ShapelessRecipe(result);
            recipe.addIngredient(empty.clone());
            recipe.addIngredient(noMeta.clone());
            recipe.addIngredient(meta.clone());
            recipe.addIngredient(nbt.clone());
            recipe.setId(RECIPE_ID);

            CraftingDataPacket packet = new CraftingDataPacket();
            packet.protocol = protocol;
            packet.entries.add(recipe);
            packet.cleanRecipes = true;
            packet.encode();

            byte[] actual = payloadOf(packet.getBuffer());

            BinaryStream payload = new BinaryStream();
            payload.putInt(4);
            putLegacySlot(payload, empty, protocol);
            putLegacySlot(payload, noMeta, protocol);
            putLegacySlot(payload, meta, protocol);
            putLegacySlot(payload, nbt, protocol);
            payload.putInt(1);
            putLegacySlot(payload, result, protocol);
            payload.put(UUID_BE);
            byte[] expectedPayload = payload.getBuffer();

            BinaryStream frame = new BinaryStream();
            frame.putInt(1);
            frame.putInt(CraftingDataPacket.ENTRY_SHAPELESS);
            frame.putInt(expectedPayload.length);
            frame.put(expectedPayload);
            frame.putBoolean(true);

            int targetProtocol = protocol;
            assertAll("protocol " + protocol,
                    () -> assertArrayEquals(frame.getBuffer(), actual),
                    () -> {
                        BinaryStream r = new BinaryStream(actual);
                        assertEquals(1, r.getInt());
                        assertEquals(CraftingDataPacket.ENTRY_SHAPELESS, r.getInt());
                        int len = r.getInt();
                        assertEquals(expectedPayload.length, len);
                        byte[] body = r.get(len);
                        assertTrue(r.getBoolean());
                        assertEquals(actual.length, r.getOffset());

                        BinaryStream pr = new BinaryStream(body);
                        assertEquals(4, pr.getInt());
                        assertSlotEquals(empty, readLegacySlot(pr, targetProtocol));
                        assertSlotEquals(noMeta, readLegacySlot(pr, targetProtocol));
                        assertSlotEquals(meta, readLegacySlot(pr, targetProtocol));
                        assertSlotEquals(nbt, readLegacySlot(pr, targetProtocol));
                        assertEquals(1, pr.getInt());
                        assertSlotEquals(result, readLegacySlot(pr, targetProtocol));
                        assertArrayEquals(UUID_BE, pr.get(16));
                        assertEquals(body.length, pr.getOffset());

                        // NBT length: BE short for <= 0.13.2, LE short for 0.14+
                        int nbtLenOffset = 4 + 2 + 7 + 7 + 5;
                        byte[] expectedLen = targetProtocol > ProtocolInfo.v0_13_2
                                ? new byte[]{0x04, 0x00}
                                : new byte[]{0x00, 0x04};
                        assertArrayEquals(expectedLen,
                                Arrays.copyOfRange(body, nbtLenOffset, nbtLenOffset + 2));
                        assertArrayEquals(NBT,
                                Arrays.copyOfRange(body, nbtLenOffset + 2, nbtLenOffset + 2 + NBT.length));
                    }
            );
        }
    }

    @Test
    @DisplayName("CraftingData 全部旧协议应使用旧 shaped 与两种熔炉布局")
    void craftingDataLegacyShapedAndFurnaceShouldUseOldLayout() {
        for (int protocol : LEGACY_PROTOCOLS) {
            Item ingredientA = noMetaIngredient();
            Item ingredientB = metaIngredient();
            Item result = resultItem();

            ShapedRecipe shaped = new ShapedRecipe(result, 2, 2);
            shaped.addIngredient(0, 0, ingredientA);
            shaped.addIngredient(1, 0, ingredientB);
            shaped.addIngredient(0, 1, result);
            shaped.setId(RECIPE_ID);

            Item furnaceInput = new Item(Item.COBBLESTONE, null, 1, "cobblestone");
            FurnaceRecipe furnace = new FurnaceRecipe(result, furnaceInput);
            Item furnaceDataInput = new Item(Item.WOOL, 3, 1, "wool");
            FurnaceRecipe furnaceData = new FurnaceRecipe(result, furnaceDataInput);

            CraftingDataPacket packet = new CraftingDataPacket();
            packet.protocol = protocol;
            packet.entries.add(shaped);
            packet.entries.add(furnace);
            packet.entries.add(furnaceData);
            packet.cleanRecipes = false;
            packet.encode();

            byte[] actual = payloadOf(packet.getBuffer());

            BinaryStream shapedPayload = new BinaryStream();
            shapedPayload.putInt(2);
            shapedPayload.putInt(2);
            putLegacySlot(shapedPayload, ingredientA, protocol);
            putLegacySlot(shapedPayload, ingredientB, protocol);
            putLegacySlot(shapedPayload, result, protocol);
            putLegacySlot(shapedPayload, Item.get(Item.AIR), protocol);
            shapedPayload.putInt(1);
            putLegacySlot(shapedPayload, result, protocol);
            shapedPayload.put(UUID_BE);

            BinaryStream furnacePayload = new BinaryStream();
            furnacePayload.putInt(Item.COBBLESTONE);
            putLegacySlot(furnacePayload, result, protocol);

            BinaryStream furnaceDataPayload = new BinaryStream();
            furnaceDataPayload.putInt((Item.WOOL << 16) | 3);
            putLegacySlot(furnaceDataPayload, result, protocol);

            byte[] shapedBytes = shapedPayload.getBuffer();
            byte[] furnaceBytes = furnacePayload.getBuffer();
            byte[] furnaceDataBytes = furnaceDataPayload.getBuffer();

            BinaryStream expected = new BinaryStream();
            expected.putInt(3);
            expected.put(encodeEntryFrame(protocol, CraftingDataPacket.ENTRY_SHAPED, shapedBytes));
            expected.put(encodeEntryFrame(protocol, CraftingDataPacket.ENTRY_FURNACE, furnaceBytes));
            expected.put(encodeEntryFrame(protocol, CraftingDataPacket.ENTRY_FURNACE_DATA, furnaceDataBytes));
            expected.putBoolean(false);

            int targetProtocol = protocol;
            assertAll("protocol " + protocol,
                    () -> assertArrayEquals(expected.getBuffer(), actual),
                    () -> {
                        BinaryStream r = new BinaryStream(actual);
                        assertEquals(3, r.getInt());

                        assertEquals(CraftingDataPacket.ENTRY_SHAPED, r.getInt());
                        int shapedLen = r.getInt();
                        byte[] shapedBody = r.get(shapedLen);
                        BinaryStream sr = new BinaryStream(shapedBody);
                        assertEquals(2, sr.getInt());
                        assertEquals(2, sr.getInt());
                        assertSlotEquals(ingredientA, readLegacySlot(sr, targetProtocol));
                        assertSlotEquals(ingredientB, readLegacySlot(sr, targetProtocol));
                        assertSlotEquals(result, readLegacySlot(sr, targetProtocol));
                        assertEquals(0, readLegacySlot(sr, targetProtocol).getId());
                        assertEquals(1, sr.getInt());
                        assertSlotEquals(result, readLegacySlot(sr, targetProtocol));
                        assertArrayEquals(UUID_BE, sr.get(16));
                        assertEquals(shapedBody.length, sr.getOffset());

                        assertEquals(CraftingDataPacket.ENTRY_FURNACE, r.getInt());
                        int furnaceLen = r.getInt();
                        byte[] furnaceBody = r.get(furnaceLen);
                        BinaryStream fr = new BinaryStream(furnaceBody);
                        assertEquals(Item.COBBLESTONE, fr.getInt());
                        assertSlotEquals(result, readLegacySlot(fr, targetProtocol));
                        assertEquals(furnaceBody.length, fr.getOffset());

                        assertEquals(CraftingDataPacket.ENTRY_FURNACE_DATA, r.getInt());
                        int furnaceDataLen = r.getInt();
                        byte[] furnaceDataBody = r.get(furnaceDataLen);
                        BinaryStream fdr = new BinaryStream(furnaceDataBody);
                        assertEquals((Item.WOOL << 16) | 3, fdr.getInt());
                        assertArrayEquals(new byte[]{0x00, 0x23, 0x00, 0x03},
                                Arrays.copyOfRange(furnaceDataBody, 0, 4));
                        assertSlotEquals(result, readLegacySlot(fdr, targetProtocol));
                        assertEquals(furnaceDataBody.length, fdr.getOffset());

                        assertFalse(r.getBoolean());
                        assertEquals(actual.length, r.getOffset());
                    }
            );
        }
    }

    @Test
    @DisplayName("CraftingData 全部旧协议应使用旧附魔列表布局")
    void craftingDataLegacyEnchantListShouldUseOldLayout() {
        for (int protocol : LEGACY_PROTOCOLS) {
            EnchantmentList list = new EnchantmentList(2);
            Enchantment first = new FixedEnchantment(Enchantment.ID_DAMAGE_ALL, "sharpness", 3);
            Enchantment second = new FixedEnchantment(Enchantment.ID_EFFICIENCY, "efficiency", 5);
            list.setSlot(0, new EnchantmentEntry(new Enchantment[]{first}, 30, "the elder scrolls"));
            list.setSlot(1, new EnchantmentEntry(new Enchantment[]{second}, 15, "klaatu berata"));

            CraftingDataPacket packet = new CraftingDataPacket();
            packet.protocol = protocol;
            packet.entries.add(list);
            packet.cleanRecipes = true;
            packet.encode();

            byte[] actual = payloadOf(packet.getBuffer());

            BinaryStream payload = new BinaryStream();
            payload.putByte((byte) 2);
            payload.putInt(30);
            payload.putByte((byte) 1);
            payload.putInt(Enchantment.ID_DAMAGE_ALL);
            payload.putInt(3);
            byte[] firstName = "the elder scrolls".getBytes(StandardCharsets.UTF_8);
            payload.putShort(firstName.length);
            payload.put(firstName);
            payload.putInt(15);
            payload.putByte((byte) 1);
            payload.putInt(Enchantment.ID_EFFICIENCY);
            payload.putInt(5);
            byte[] secondName = "klaatu berata".getBytes(StandardCharsets.UTF_8);
            payload.putShort(secondName.length);
            payload.put(secondName);
            byte[] expectedPayload = payload.getBuffer();

            BinaryStream frame = new BinaryStream();
            frame.putInt(1);
            frame.putInt(CraftingDataPacket.ENTRY_ENCHANT_LIST);
            frame.putInt(expectedPayload.length);
            frame.put(expectedPayload);
            frame.putBoolean(true);

            assertAll("protocol " + protocol,
                    () -> assertArrayEquals(frame.getBuffer(), actual),
                    () -> {
                        BinaryStream r = new BinaryStream(actual);
                        assertEquals(1, r.getInt());
                        assertEquals(CraftingDataPacket.ENTRY_ENCHANT_LIST, r.getInt());
                        int len = r.getInt();
                        byte[] body = r.get(len);
                        assertTrue(r.getBoolean());
                        assertEquals(actual.length, r.getOffset());

                        BinaryStream pr = new BinaryStream(body);
                        assertEquals(2, pr.getByte());
                        assertEquals(30, pr.getInt());
                        assertEquals(1, pr.getByte());
                        assertEquals(Enchantment.ID_DAMAGE_ALL, pr.getInt());
                        assertEquals(3, pr.getInt());
                        int firstNameLen = pr.getShort();
                        assertEquals(firstName.length, firstNameLen);
                        assertArrayEquals(new byte[]{0x00, 0x11}, Arrays.copyOfRange(body, 1 + 4 + 1 + 4 + 4, 1 + 4 + 1 + 4 + 4 + 2));
                        assertEquals("the elder scrolls", new String(pr.get(firstNameLen), StandardCharsets.UTF_8));
                        assertEquals(15, pr.getInt());
                        assertEquals(1, pr.getByte());
                        assertEquals(Enchantment.ID_EFFICIENCY, pr.getInt());
                        assertEquals(5, pr.getInt());
                        int secondNameLen = pr.getShort();
                        assertEquals(secondName.length, secondNameLen);
                        assertEquals("klaatu berata", new String(pr.get(secondNameLen), StandardCharsets.UTF_8));
                        assertEquals(body.length, pr.getOffset());
                    }
            );
        }
    }

    @Test
    @DisplayName("CraftingData 协议 91–113 应使用 VarInt 帧、过滤附魔列表并使用协议感知 LE UUID")
    // 108 无客户端二进制，按 91<=p<110 阈值断言，未独立验证
    void craftingDataModernShouldUseVarIntFrameFilterEnchantListAndProtocolUuid() {
        for (int protocol : MODERN_PROTOCOLS) {
            boolean withComponents = protocol >= ProtocolInfo.v1_1_0;

            Item metalItem = metaIngredient();
            Item nbtItem = nbtIngredient();
            Item result = resultItem();
            Item coal = noMetaIngredient();
            Item wool = metaIngredient();
            Item stone = new Item(Item.STONE, 0, 1, "stone");

            ShapelessRecipe shapeless = new ShapelessRecipe(result);
            shapeless.addIngredient(metalItem.clone());
            shapeless.addIngredient(nbtItem.clone());
            shapeless.setId(RECIPE_ID);

            ShapedRecipe shaped = new ShapedRecipe(stone, 1, 2);
            shaped.addIngredient(0, 0, coal);
            shaped.addIngredient(1, 0, wool);
            shaped.setId(RECIPE_ID);

            EnchantmentList enchantList = new EnchantmentList(1);
            enchantList.setSlot(0, new EnchantmentEntry(
                    new Enchantment[]{new FixedEnchantment(Enchantment.ID_DAMAGE_ALL, "sharpness", 1)},
                    30, "ignored"));

            CraftingDataPacket packet = new CraftingDataPacket();
            packet.protocol = protocol;
            packet.entries.add(shapeless);
            packet.entries.add(enchantList);
            packet.entries.add(shaped);
            packet.cleanRecipes = true;
            packet.encode();

            byte[] actual = payloadOf(packet.getBuffer());

            BinaryStream shapelessPayload = new BinaryStream();
            shapelessPayload.putUnsignedVarInt(2);
            putModernSlot(shapelessPayload, metalItem, withComponents);
            putModernSlot(shapelessPayload, nbtItem, withComponents);
            shapelessPayload.putUnsignedVarInt(1);
            putModernSlot(shapelessPayload, result, withComponents);
            putModernUuid(shapelessPayload, RECIPE_ID);
            byte[] shapelessBytes = shapelessPayload.getBuffer();

            BinaryStream shapedPayload = new BinaryStream();
            shapedPayload.putVarInt(2);
            shapedPayload.putVarInt(1);
            putModernSlot(shapedPayload, coal, withComponents);
            putModernSlot(shapedPayload, wool, withComponents);
            shapedPayload.putUnsignedVarInt(1);
            putModernSlot(shapedPayload, stone, withComponents);
            putModernUuid(shapedPayload, RECIPE_ID);
            byte[] shapedBytes = shapedPayload.getBuffer();

            BinaryStream expected = new BinaryStream();
            expected.putUnsignedVarInt(2);
            expected.putVarInt(CraftingDataPacket.ENTRY_SHAPELESS);
            expected.put(shapelessBytes);
            expected.putVarInt(CraftingDataPacket.ENTRY_SHAPED);
            expected.put(shapedBytes);
            expected.putBoolean(true);

            int targetProtocol = protocol;
            boolean targetComponents = withComponents;
            assertAll("protocol " + protocol,
                    () -> assertArrayEquals(expected.getBuffer(), actual),
                    () -> {
                        BinaryStream r = new BinaryStream(actual);
                        assertEquals(2, r.getUnsignedVarInt());
                        assertEquals(CraftingDataPacket.ENTRY_SHAPELESS, r.getVarInt());
                        assertEquals(2, r.getUnsignedVarInt());
                        assertSlotEquals(metalItem, readModernSlot(r, targetProtocol, targetComponents));
                        assertSlotEquals(nbtItem, readModernSlot(r, targetProtocol, targetComponents));
                        assertEquals(1, r.getUnsignedVarInt());
                        assertSlotEquals(result, readModernSlot(r, targetProtocol, targetComponents));
                        assertArrayEquals(UUID_LE, r.get(16));

                        assertEquals(CraftingDataPacket.ENTRY_SHAPED, r.getVarInt());
                        assertEquals(2, r.getVarInt());
                        assertEquals(1, r.getVarInt());
                        assertSlotEquals(coal, readModernSlot(r, targetProtocol, targetComponents));
                        assertSlotEquals(wool, readModernSlot(r, targetProtocol, targetComponents));
                        assertEquals(1, r.getUnsignedVarInt());
                        assertSlotEquals(stone, readModernSlot(r, targetProtocol, targetComponents));
                        assertArrayEquals(UUID_LE, r.get(16));

                        assertTrue(r.getBoolean());
                        assertEquals(actual.length, r.getOffset());
                    }
            );
        }
    }

    @Test
    @DisplayName("CraftingData 现代槽位：91–109 无组件、110+ 槽尾两个 0（108 按阈值断言，未独立验证）")
    void craftingDataModernSlotComponentsShouldFollowProtocolThreshold() {
        for (int protocol : MODERN_PROTOCOLS) {
            boolean withComponents = protocol >= ProtocolInfo.v1_1_0;

            ShapelessRecipe recipe = new ShapelessRecipe(new Item(2, 0, 1, "result"));
            recipe.addIngredient(new Item(1, 0, 1, "input"));
            recipe.setId(RECIPE_ID);

            CraftingDataPacket packet = new CraftingDataPacket();
            packet.protocol = protocol;
            packet.entries.add(recipe);
            packet.cleanRecipes = true;
            packet.encode();

            byte[] actual = payloadOf(packet.getBuffer());

            // Slot id/aux are ZigZag VarInt: input id=1, aux=1 -> 02 02; result id=2, aux=1 -> 04 02.
            byte[] ingredientSlot = withComponents
                    ? new byte[]{0x02, 0x02, 0x00, 0x00, 0x00, 0x00}
                    : new byte[]{0x02, 0x02, 0x00, 0x00};
            byte[] resultSlot = withComponents
                    ? new byte[]{0x04, 0x02, 0x00, 0x00, 0x00, 0x00}
                    : new byte[]{0x04, 0x02, 0x00, 0x00};

            BinaryStream expected = new BinaryStream();
            expected.putByte((byte) 0x01); // unsigned varint entry count = 1
            expected.putByte((byte) 0x00); // zigzag varint entry type = ENTRY_SHAPELESS
            expected.putByte((byte) 0x01); // unsigned varint ingredient count = 1
            expected.put(ingredientSlot);
            expected.putByte((byte) 0x01); // unsigned varint result count = 1
            expected.put(resultSlot);
            expected.put(UUID_LE);
            expected.putByte((byte) 0x01); // cleanRecipes

            assertAll("protocol " + protocol,
                    () -> assertArrayEquals(expected.getBuffer(), actual),
                    () -> {
                        BinaryStream r = new BinaryStream(actual);
                        assertEquals(1, r.getUnsignedVarInt());
                        assertEquals(CraftingDataPacket.ENTRY_SHAPELESS, r.getVarInt());
                        assertEquals(1, r.getUnsignedVarInt());
                        assertSlotEquals(new Item(1, 0, 1, "input"), readModernSlot(r, protocol, withComponents));
                        assertEquals(1, r.getUnsignedVarInt());
                        assertSlotEquals(new Item(2, 0, 1, "result"), readModernSlot(r, protocol, withComponents));
                        assertArrayEquals(UUID_LE, r.get(16));
                        assertTrue(r.getBoolean());
                        assertEquals(actual.length, r.getOffset());
                    }
            );
        }
    }

    private static byte[] buildLegacyCraftingEvent(int protocol, int windowId, int type, UUID id, Item[] input, Item[] output) {
        BinaryStream stream = new BinaryStream();
        stream.putByte((byte) windowId);
        stream.putInt(type);
        stream.put(UUID_BE);
        stream.putInt(input.length);
        for (Item item : input) {
            putLegacySlot(stream, item, protocol);
        }
        stream.putInt(output.length);
        for (Item item : output) {
            putLegacySlot(stream, item, protocol);
        }
        return stream.getBuffer();
    }

    private static byte[] buildModernCraftingEvent(int protocol, int windowId, int type, UUID id, Item[] input, Item[] output) {
        boolean withComponents = protocol >= ProtocolInfo.v1_1_0;
        BinaryStream stream = new BinaryStream();
        stream.putByte((byte) windowId);
        stream.putVarInt(type);
        putModernUuid(stream, id);
        stream.putUnsignedVarInt(input.length);
        for (Item item : input) {
            putModernSlot(stream, item, withComponents);
        }
        stream.putUnsignedVarInt(output.length);
        for (Item item : output) {
            putModernSlot(stream, item, withComponents);
        }
        return stream.getBuffer();
    }

    @Test
    @DisplayName("CraftingEvent 全部旧协议应按旧布局解析 type、BE UUID、int32 计数与旧槽")
    void craftingEventLegacyShouldDecodeOldLayout() {
        for (int protocol : LEGACY_PROTOCOLS) {
            Item empty = new Item(0, 0, 0, "air");
            Item noMeta = new Item(Item.COAL, null, 3, "coal");
            Item meta = new Item(Item.WOOL, 14, 2, "wool");
            Item nbt = new Item(Item.DIAMOND_SWORD, 1, 1, "sword").setCompoundTag(NBT);
            Item[] input = {empty, noMeta, meta, nbt};
            Item[] output = {new Item(Item.STONE, 0, 4, "stone")};

            byte[] buffer = buildLegacyCraftingEvent(protocol, 7, 2, RECIPE_ID, input, output);

            CraftingEventPacket packet = new CraftingEventPacket();
            packet.protocol = protocol;
            packet.setBuffer(buffer, 0);
            packet.decode();

            int targetProtocol = protocol;
            assertAll("protocol " + protocol,
                    () -> assertEquals(7, packet.windowId),
                    () -> assertEquals(2, packet.type),
                    () -> assertEquals(RECIPE_ID, packet.id),
                    () -> assertEquals(4, packet.input.length),
                    () -> assertSlotEquals(empty, packet.input[0]),
                    () -> assertSlotEquals(noMeta, packet.input[1]),
                    () -> assertSlotEquals(meta, packet.input[2]),
                    () -> assertSlotEquals(nbt, packet.input[3]),
                    () -> assertEquals(1, packet.output.length),
                    () -> assertSlotEquals(output[0], packet.output[0]),
                    () -> assertEquals(buffer.length, packet.getOffset()),
                    () -> assertArrayEquals(Arrays.copyOfRange(buffer, 1, 5), Binary.writeInt(2))
            );
        }
    }

    @Test
    @DisplayName("CraftingEvent 全部现代协议应按 ZigZag VarInt type、LE UUID、VarInt 计数与协议槽解析（108 按阈值断言，未独立验证）")
    void craftingEventModernShouldDecodeModernLayout() {
        for (int protocol : MODERN_PROTOCOLS) {
            Item meta = new Item(Item.WOOL, 14, 2, "wool");
            Item nbt = new Item(Item.DIAMOND_SWORD, 1, 1, "sword").setCompoundTag(NBT);
            Item noMeta = new Item(Item.COAL, null, 3, "coal");
            Item[] input = {meta, nbt, noMeta};
            Item[] output = {new Item(Item.STONE, 0, 4, "stone")};

            // type 2 is ZigZag-encoded as 4; reading as unsigned varint would yield 4 instead of 2.
            byte[] buffer = buildModernCraftingEvent(protocol, 3, 2, RECIPE_ID, input, output);

            CraftingEventPacket packet = new CraftingEventPacket();
            packet.protocol = protocol;
            packet.setBuffer(buffer, 0);
            packet.decode();

            int targetProtocol = protocol;
            assertAll("protocol " + protocol,
                    () -> assertEquals(3, packet.windowId),
                    () -> assertEquals(2, packet.type),
                    () -> assertEquals(RECIPE_ID, packet.id),
                    () -> assertEquals(3, packet.input.length),
                    () -> assertSlotEquals(meta, packet.input[0]),
                    () -> assertSlotEquals(nbt, packet.input[1]),
                    () -> assertSlotEquals(noMeta, packet.input[2]),
                    () -> assertEquals(1, packet.output.length),
                    () -> assertSlotEquals(output[0], packet.output[0]),
                    () -> assertEquals(buffer.length, packet.getOffset()),
                    () -> assertArrayEquals(Arrays.copyOfRange(buffer, 2, 18), UUID_LE)
            );
        }
    }

    @Test
    @DisplayName("CraftingEvent 全部协议应在 count=130 时完整消费（108 按阈值断言，未独立验证）")
    void craftingEventShouldConsumeAllItemsWithout128Limit() {
        int[] protocols = new int[LEGACY_PROTOCOLS.length + MODERN_PROTOCOLS.length];
        System.arraycopy(LEGACY_PROTOCOLS, 0, protocols, 0, LEGACY_PROTOCOLS.length);
        System.arraycopy(MODERN_PROTOCOLS, 0, protocols, LEGACY_PROTOCOLS.length, MODERN_PROTOCOLS.length);
        for (int protocol : protocols) {
            Item[] input = new Item[130];
            for (int i = 0; i < input.length; i++) {
                input[i] = new Item(Item.WOOL, i % 16, 1, "wool");
            }
            Item[] output = {new Item(Item.STONE, 0, 1, "stone"), new Item(Item.COAL, null, 2, "coal")};

            byte[] buffer = protocol < ProtocolInfo.v0_16_0
                    ? buildLegacyCraftingEvent(protocol, 9, 2, RECIPE_ID, input, output)
                    : buildModernCraftingEvent(protocol, 9, 2, RECIPE_ID, input, output);

            CraftingEventPacket packet = new CraftingEventPacket();
            packet.protocol = protocol;
            packet.setBuffer(buffer, 0);
            packet.decode();

            assertAll("protocol " + protocol,
                    () -> assertEquals(buffer.length, packet.getOffset()),
                    () -> assertEquals(130, packet.input.length),
                    () -> assertEquals(2, packet.output.length),
                    () -> {
                        for (int i = 0; i < input.length; i++) {
                            assertNotNull(packet.input[i], "input[" + i + "]");
                            assertSlotEquals(input[i], packet.input[i]);
                        }
                    },
                    () -> assertSlotEquals(output[0], packet.output[0]),
                    () -> assertSlotEquals(output[1], packet.output[1])
            );
        }
    }

    @Test
    @DisplayName("CraftingEvent 协议 84/113 对零及负计数应安全返回空数组且消费完整帧")
    void craftingEventShouldHandleNonPositiveCounts() {
        // legacy: count 0 for both lists
        BinaryStream legacyZero = new BinaryStream();
        legacyZero.putByte((byte) 1);
        legacyZero.putInt(1);
        legacyZero.put(UUID_BE);
        legacyZero.putInt(0);
        legacyZero.putInt(0);
        byte[] legacyZeroBuffer = legacyZero.getBuffer();

        CraftingEventPacket legacyZeroPacket = new CraftingEventPacket();
        legacyZeroPacket.protocol = ProtocolInfo.v0_15_10;
        legacyZeroPacket.setBuffer(legacyZeroBuffer, 0);
        legacyZeroPacket.decode();

        // legacy: negative input count is rejected as empty without consuming item bytes
        BinaryStream legacyNegative = new BinaryStream();
        legacyNegative.putByte((byte) 1);
        legacyNegative.putInt(1);
        legacyNegative.put(UUID_BE);
        legacyNegative.putInt(-1);
        legacyNegative.putInt(0);
        byte[] legacyNegativeBuffer = legacyNegative.getBuffer();

        CraftingEventPacket legacyNegativePacket = new CraftingEventPacket();
        legacyNegativePacket.protocol = ProtocolInfo.v0_15_10;
        legacyNegativePacket.setBuffer(legacyNegativeBuffer, 0);
        legacyNegativePacket.decode();

        // modern: count 0 for both lists
        BinaryStream modernZero = new BinaryStream();
        modernZero.putByte((byte) 1);
        modernZero.putVarInt(1);
        putModernUuid(modernZero, RECIPE_ID);
        modernZero.putUnsignedVarInt(0);
        modernZero.putUnsignedVarInt(0);
        byte[] modernZeroBuffer = modernZero.getBuffer();

        CraftingEventPacket modernZeroPacket = new CraftingEventPacket();
        modernZeroPacket.protocol = ProtocolInfo.v1_1_3;
        modernZeroPacket.setBuffer(modernZeroBuffer, 0);
        modernZeroPacket.decode();

        assertAll(
                () -> assertEquals(1, legacyZeroPacket.windowId),
                () -> assertEquals(1, legacyZeroPacket.type),
                () -> assertEquals(RECIPE_ID, legacyZeroPacket.id),
                () -> assertEquals(0, legacyZeroPacket.input.length),
                () -> assertEquals(0, legacyZeroPacket.output.length),
                () -> assertEquals(legacyZeroBuffer.length, legacyZeroPacket.getOffset()),
                () -> assertEquals(1, legacyNegativePacket.type),
                () -> assertEquals(0, legacyNegativePacket.input.length),
                () -> assertEquals(0, legacyNegativePacket.output.length),
                () -> assertEquals(legacyNegativeBuffer.length, legacyNegativePacket.getOffset()),
                () -> assertEquals(1, modernZeroPacket.windowId),
                () -> assertEquals(1, modernZeroPacket.type),
                () -> assertEquals(RECIPE_ID, modernZeroPacket.id),
                () -> assertEquals(0, modernZeroPacket.input.length),
                () -> assertEquals(0, modernZeroPacket.output.length),
                () -> assertEquals(modernZeroBuffer.length, modernZeroPacket.getOffset())
        );
    }
}
