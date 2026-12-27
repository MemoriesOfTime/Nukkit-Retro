package cn.nukkit.network.protocol;

/**
 * author: MagicDroidX
 * Nukkit Project
 */
public class SetTimePacket extends DataPacket {
    public static final byte NETWORK_ID = ProtocolInfo.SET_TIME_PACKET;

    public int time;
    public boolean started = true;

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

    @Override
    public void decode() {
        if ((ProtocolInfo.isBefore0160(this.protocol))) {
            this.time = this.getInt();
            this.started = this.getByte() != 0;
        } else {
            this.time = this.getVarInt();
            this.started = this.protocol >= ProtocolInfo.v1_1_0 || this.getBoolean();
        }
    }

    @Override
    public void encode() {
        this.reset();
        if ((ProtocolInfo.isBefore0160(this.protocol))) {
            this.putInt(this.time);
            this.putByte((byte) (this.started ? 1 : 0));
        } else {
            this.putVarInt(this.time);
            if (this.protocol < ProtocolInfo.v1_1_0) {
                this.putBoolean(this.started);
            }
        }
    }

}
