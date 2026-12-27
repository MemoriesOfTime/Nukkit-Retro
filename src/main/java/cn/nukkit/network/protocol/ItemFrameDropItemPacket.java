package cn.nukkit.network.protocol;

import cn.nukkit.item.Item;
import cn.nukkit.math.BlockVector3;

/**
 * Created by Pub4Game on 03.07.2016.
 */
public class ItemFrameDropItemPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.ITEM_FRAME_DROP_ITEM_PACKET;

    public int x;
    public int y;
    public int z;
    public Item item;

    @Override
    public void decode() {
        if (this.protocol < ProtocolInfo.v0_16_0) {
            this.z = this.getInt();
            this.y = this.getInt();
            this.x = this.getInt();
            this.item = this.getSlot(this.protocol);
        } else {
            BlockVector3 v = this.getBlockCoords();
            this.z = v.z;
            this.y = v.y;
            this.x = v.x;
            if (this.protocol < ProtocolInfo.v1_0_4) {
                this.item = this.getSlot(this.protocol);
            }
        }
    }

    @Override
    public void encode() {

    }

    @Override
    public byte pid() {
        return NETWORK_ID;
    }
}
