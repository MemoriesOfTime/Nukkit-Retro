package cn.nukkit.network.protocol;

public class RiderJumpPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.RIDER_JUMP_PACKET;

    public long uniqueId;
    public int unknown;

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

    @Override
    public void decode() {
        if (this.protocol >= ProtocolInfo.v0_15_0 && this.protocol < ProtocolInfo.v0_16_0) {
            this.uniqueId = this.getLong();
            this.unknown = this.getInt();
        } else if (this.protocol >= ProtocolInfo.v0_16_0) {
            this.uniqueId = 0;
            this.unknown = this.getVarInt();
        }
    }

    @Override
    public void encode() {
        this.reset();
        if (this.protocol >= ProtocolInfo.v0_15_0 && this.protocol < ProtocolInfo.v0_16_0) {
            this.putLong(this.uniqueId);
            this.putInt(this.unknown);
        } else if (this.protocol >= ProtocolInfo.v0_16_0) {
            this.putVarInt(this.unknown);
        }
    }
}
