package cn.nukkit.network.protocol;

import cn.nukkit.item.Item;

/**
 * Created by Pub4Game on 29.04.2016.
 */
public class ReplaceItemInSlotPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.REPLACE_ITEM_IN_SLOT_PACKET;

    public Item item;
    public int slot;

    @Override
    public void decode() {
        this.item = this.getSlot(this.protocol);
        this.slot = this.protocol >= ProtocolInfo.v1_0_0_0 ? this.getLInt() : 0;
    }

    @Override
    public void encode() {
        this.reset();
        this.putSlot(this.item, this.protocol);
        if (this.protocol >= ProtocolInfo.v1_0_0_0) {
            this.putLInt(this.slot);
        }
    }

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

}
