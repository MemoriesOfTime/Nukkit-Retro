package cn.nukkit.network.protocol;

/**
 * Created on 15-10-22.
 */
public class SetEntityLinkPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.SET_ENTITY_LINK_PACKET;

    public static final byte TYPE_REMOVE = 0;
    public static final byte TYPE_RIDE = 1;
    public static final byte TYPE_PASSENGER = 2;

    public long rider;
    public long riding;
    public byte type;
    public boolean initiated;

    @Override
    public void decode() {
        if (this.protocol < ProtocolInfo.v0_16_0) {
            this.rider = this.getLong();
            this.riding = this.getLong();
            this.type = (byte) this.getByte();
            this.initiated = false;
        } else {
            this.rider = this.getVarLong();
            this.riding = this.getVarLong();
            this.type = (byte) this.getByte();
            this.initiated = this.getByte() != 0;
        }
    }

    @Override
    public void encode() {
        this.reset();
        if (this.protocol < ProtocolInfo.v0_16_0) {
            this.putLong(this.rider);
            this.putLong(this.riding);
            this.putByte(this.type);
        } else {
            this.putVarLong(this.rider);
            this.putVarLong(this.riding);
            this.putByte(this.type);
            this.putBoolean(this.initiated);
        }
    }

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

}
