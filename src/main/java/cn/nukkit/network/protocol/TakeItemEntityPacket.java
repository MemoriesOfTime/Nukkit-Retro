package cn.nukkit.network.protocol;

/**
 * Created on 15-10-14.
 */
public class TakeItemEntityPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.TAKE_ITEM_ENTITY_PACKET;

    public long entityId;
    public long target;

    @Override
    public void decode() {
        if (ProtocolInfo.isBefore0160(this.protocol)) {
            this.target = this.getLong();
            this.entityId = this.getLong();
        } else {
            this.target = this.getUnsignedVarLong();
            this.entityId = this.getUnsignedVarLong();
        }
    }

    @Override
    public void encode() {
        this.reset();
        if (ProtocolInfo.isBefore0160(this.protocol)) {
            this.putLong(this.target);
            this.putLong(this.entityId);
        } else {
            this.putUnsignedVarLong(this.target);
            this.putUnsignedVarLong(this.entityId);
        }
    }

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

}
