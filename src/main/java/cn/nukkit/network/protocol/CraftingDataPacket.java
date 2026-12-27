package cn.nukkit.network.protocol;

import cn.nukkit.inventory.FurnaceRecipe;
import cn.nukkit.inventory.ShapedRecipe;
import cn.nukkit.inventory.ShapelessRecipe;
import cn.nukkit.item.Item;
import cn.nukkit.item.enchantment.Enchantment;
import cn.nukkit.item.enchantment.EnchantmentEntry;
import cn.nukkit.item.enchantment.EnchantmentList;
import cn.nukkit.utils.BinaryStream;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @author Nukkit Project Team
 */
public class CraftingDataPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.CRAFTING_DATA_PACKET;

    public static final int ENTRY_SHAPELESS = 0;
    public static final int ENTRY_SHAPED = 1;
    public static final int ENTRY_FURNACE = 2;
    public static final int ENTRY_FURNACE_DATA = 3;
    public static final int ENTRY_ENCHANT_LIST = 4;
    public static final int ENTRY_SHULKER_BOX = 5;

    public List<Object> entries = new ArrayList<>();
    public boolean cleanRecipes;

    private static int writeEntry(Object entry, BinaryStream stream, int protocol) {
        if (entry instanceof ShapelessRecipe) {
            return writeShapelessRecipe(((ShapelessRecipe) entry), stream, protocol);
        } else if (entry instanceof ShapedRecipe) {
            return writeShapedRecipe(((ShapedRecipe) entry), stream, protocol);
        } else if (entry instanceof FurnaceRecipe) {
            return writeFurnaceRecipe(((FurnaceRecipe) entry), stream, protocol);
        } else if (entry instanceof EnchantmentList) {
            if (!ProtocolInfo.isBefore0160(protocol)) {
                return -1;
            }
            return writeEnchantList(((EnchantmentList) entry), stream);
        }
        return -1;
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

    private static int writeShapelessRecipe(ShapelessRecipe recipe, BinaryStream stream, int protocol) {
        if (ProtocolInfo.isBefore0160(protocol)) {
            stream.putInt(recipe.getIngredientCount());

            for (Item item : recipe.getIngredientList()) {
                putLegacySlot(stream, item, protocol);
            }

            stream.putInt(1);
            putLegacySlot(stream, recipe.getResult(), protocol);
        } else {
            stream.putUnsignedVarInt(recipe.getIngredientCount());

            for (Item item : recipe.getIngredientList()) {
                stream.putSlot(item, protocol);
            }

            stream.putUnsignedVarInt(1);
            stream.putSlot(recipe.getResult(), protocol);
        }

        stream.putUUID(recipe.getId(), protocol);

        return CraftingDataPacket.ENTRY_SHAPELESS;
    }

    private static int writeShapedRecipe(ShapedRecipe recipe, BinaryStream stream, int protocol) {
        if (ProtocolInfo.isBefore0160(protocol)) {
            stream.putInt(recipe.getWidth());
            stream.putInt(recipe.getHeight());

            for (int z = 0; z < recipe.getHeight(); ++z) {
                for (int x = 0; x < recipe.getWidth(); ++x) {
                    putLegacySlot(stream, recipe.getIngredient(x, z), protocol);
                }
            }

            stream.putInt(1);
            putLegacySlot(stream, recipe.getResult(), protocol);
        } else {
            stream.putVarInt(recipe.getWidth());
            stream.putVarInt(recipe.getHeight());

            for (int z = 0; z < recipe.getHeight(); ++z) {
                for (int x = 0; x < recipe.getWidth(); ++x) {
                    stream.putSlot(recipe.getIngredient(x, z), protocol);
                }
            }

            stream.putUnsignedVarInt(1);
            stream.putSlot(recipe.getResult(), protocol);
        }

        stream.putUUID(recipe.getId(), protocol);

        return CraftingDataPacket.ENTRY_SHAPED;
    }

    private static int writeFurnaceRecipe(FurnaceRecipe recipe, BinaryStream stream, int protocol) {
        boolean legacy = ProtocolInfo.isBefore0160(protocol);
        if (recipe.getInput().hasMeta()) { //Data recipe
            if (legacy) {
                stream.putInt((recipe.getInput().getId() << 16) | (recipe.getInput().getDamage() & 0xffff));
                putLegacySlot(stream, recipe.getResult(), protocol);
            } else {
                stream.putVarInt(recipe.getInput().getId());
                stream.putVarInt(recipe.getInput().getDamage());
                stream.putSlot(recipe.getResult(), protocol);
            }

            return CraftingDataPacket.ENTRY_FURNACE_DATA;
        } else {
            if (legacy) {
                stream.putInt(recipe.getInput().getId());
                putLegacySlot(stream, recipe.getResult(), protocol);
            } else {
                stream.putVarInt(recipe.getInput().getId());
                stream.putSlot(recipe.getResult(), protocol);
            }

            return CraftingDataPacket.ENTRY_FURNACE;
        }
    }

    private static int writeEnchantList(EnchantmentList list, BinaryStream stream) {
        stream.putByte((byte) list.getSize());
        for (int i = 0; i < list.getSize(); ++i) {
            EnchantmentEntry entry = list.getSlot(i);
            stream.putInt(entry.getCost());
            stream.putByte((byte) entry.getEnchantments().length);
            for (Enchantment enchantment : entry.getEnchantments()) {
                stream.putInt(enchantment.getId());
                stream.putInt(enchantment.getLevel());
            }
            byte[] name = entry.getRandomName().getBytes(StandardCharsets.UTF_8);
            stream.putShort(name.length);
            stream.put(name);
        }
        return CraftingDataPacket.ENTRY_ENCHANT_LIST;
    }

    public void addShapelessRecipe(ShapelessRecipe... recipe) {
        Collections.addAll(entries, (ShapelessRecipe[]) recipe);
    }

    public void addShapedRecipe(ShapedRecipe... recipe) {
        Collections.addAll(entries, (ShapedRecipe[]) recipe);
    }

    public void addFurnaceRecipe(FurnaceRecipe... recipe) {
        Collections.addAll(entries, (FurnaceRecipe[]) recipe);
    }

    public void addEnchantList(EnchantmentList... list) {
        Collections.addAll(entries, (EnchantmentList[]) list);
    }

    @Override
    public DataPacket clean() {
        entries = new ArrayList<>();
        return super.clean();
    }

    @Override
    public void decode() {

    }

    @Override
    public void encode() {
        this.reset();

        boolean legacy = ProtocolInfo.isBefore0160(this.protocol);
        List<Object> toWrite = new ArrayList<>();
        for (Object entry : entries) {
            if (!legacy && entry instanceof EnchantmentList) {
                continue;
            }
            toWrite.add(entry);
        }

        if (legacy) {
            this.putInt(toWrite.size());
        } else {
            this.putUnsignedVarInt(toWrite.size());
        }

        for (Object entry : toWrite) {
            BinaryStream writer = new BinaryStream();
            int entryType = writeEntry(entry, writer, this.protocol);
            if (legacy) {
                byte[] payload = writer.getBuffer();
                this.putInt(entryType);
                this.putInt(payload.length);
                this.put(payload);
            } else {
                this.putVarInt(entryType);
                this.put(writer.getBuffer());
            }
        }

        this.putBoolean(cleanRecipes);
    }

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

}
