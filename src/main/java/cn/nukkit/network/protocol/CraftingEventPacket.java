package cn.nukkit.network.protocol;


import cn.nukkit.item.Item;

import java.util.UUID;

/**
 * @author Nukkit Project Team
 */
public class CraftingEventPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.CRAFTING_EVENT_PACKET;

    public int windowId;
    public int type;
    public UUID id;

    public Item[] input;
    public Item[] output;

    @Override
    public void decode() {
        this.windowId = this.getByte();
        if (ProtocolInfo.isBefore0160(this.protocol)) {
            this.type = this.getInt();
            this.id = this.getUUID(this.protocol);

            int inputSize = this.getInt();
            this.input = this.readItems(inputSize);
            int outputSize = this.getInt();
            this.output = this.readItems(outputSize);
        } else {
            this.type = this.getVarInt();
            this.id = this.getUUID(this.protocol);

            int inputSize = (int) this.getUnsignedVarInt();
            this.input = this.readItems(inputSize);
            int outputSize = (int) this.getUnsignedVarInt();
            this.output = this.readItems(outputSize);
        }
    }

    private Item[] readItems(int count) {
        if (count <= 0) {
            return new Item[0];
        }
        Item[] items = new Item[count];
        for (int i = 0; i < count; ++i) {
            items[i] = this.getSlot(this.protocol);
        }
        return items;
    }

    @Override
    public void encode() {

    }

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

}
