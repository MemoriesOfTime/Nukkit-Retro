package cn.nukkit.network.protocol;

/**
 * @author Nukkit Project Team
 */
public class AnimatePacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.ANIMATE_PACKET;

    public long eid;
    public int action;
    public float unknown;

    @Override
    public void decode() {
        if ((ProtocolInfo.isBefore0160(this.protocol))) {
            this.action = this.getByte();
            this.eid = this.getLong();
            if ((this.action & 0x80) != 0) {
                this.unknown = this.getFloat();
            }
        } else {
            this.action = this.getVarInt();
            this.eid = this.getUnsignedVarLong();
            if ((this.action & 0x80) != 0) {
                this.unknown = this.getLFloat();
            }
        }
    }

    @Override
    public void encode() {
        this.reset();
        if ((ProtocolInfo.isBefore0160(this.protocol))) {
            this.putByte((byte) this.action);
            this.putLong(this.eid);
            if ((this.action & 0x80) != 0) {
                this.putFloat(this.unknown);
            }
        } else {
            this.putVarInt(this.action);
            this.putUnsignedVarLong(this.eid);
            if ((this.action & 0x80) != 0) {
                this.putLFloat(this.unknown);
            }
        }
    }

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

}
