package cn.nukkit.network.protocol;

import cn.nukkit.math.Vector3;

/**
 * author: MagicDroidX
 * Nukkit Project
 */
public class ExplodePacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.EXPLODE_PACKET;

    public float x;
    public float y;
    public float z;
    public float radius;
    public Vector3[] records = new Vector3[0];

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

    @Override
    public DataPacket clean() {
        this.records = new Vector3[0];
        return super.clean();
    }

    @Override
    public void decode() {

    }

    @Override
    public void encode() {
        this.reset();
        if (ProtocolInfo.isBefore0160(this.protocol)) {
            this.putFloat(this.x);
            this.putFloat(this.y);
            this.putFloat(this.z);
            this.putFloat(this.radius);
            this.putInt(this.records.length);
            for (Vector3 record : this.records) {
                this.putByte((byte) (int) record.x);
                this.putByte((byte) (int) record.y);
                this.putByte((byte) (int) record.z);
            }
        } else {
            this.putVector3f(this.x, this.y, this.z);
            this.putVarLong((long) (this.radius * 32.0f));
            this.putUnsignedVarInt(this.records.length);
            for (Vector3 record : this.records) {
                this.putVarInt((int) record.x);
                this.putVarInt((int) record.y);
                this.putVarInt((int) record.z);
            }
        }
    }

}
