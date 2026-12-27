package cn.nukkit.network.protocol;

public class EntityFallPacket extends DataPacket {
    public static final byte NETWORK_ID = ProtocolInfo.ENTITY_FALL_PACKET;

    public long eid;
    public float fallDistance;
    public boolean unknown;

    @Override
    public void decode() {
        if (this.protocol >= ProtocolInfo.v1_1_0) {
            this.eid = this.getUnsignedVarLong();
            this.fallDistance = this.getLFloat();
            this.unknown = this.getBoolean();
        } else if (this.protocol >= ProtocolInfo.v1_0_0) {
            this.eid = 0;
            this.fallDistance = this.getLFloat();
            this.unknown = false;
        } else {
            this.eid = 0;
            this.fallDistance = 0;
            this.unknown = false;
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
