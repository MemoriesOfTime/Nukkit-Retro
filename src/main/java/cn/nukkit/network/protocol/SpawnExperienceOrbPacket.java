package cn.nukkit.network.protocol;

import cn.nukkit.math.Vector3f;

public class SpawnExperienceOrbPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.SPAWN_EXPERIENCE_ORB_PACKET;

    public long uniqueId;
    public float x;
    public float y;
    public float z;
    public int amount;

    @Override
    public void decode() {
        if (this.protocol < ProtocolInfo.v0_16_0) {
            this.uniqueId = this.getLong();
            this.z = this.getFloat();
            this.y = this.getFloat();
            this.x = this.getFloat();
            this.amount = this.getInt();
        } else {
            Vector3f v = this.getVector3f();
            this.x = v.x;
            this.y = v.y;
            this.z = v.z;
            this.amount = this.getVarInt();
        }
    }

    @Override
    public void encode() {
        this.reset();
        if (this.protocol < ProtocolInfo.v0_16_0) {
            this.putLong(this.uniqueId);
            this.putFloat(this.z);
            this.putFloat(this.y);
            this.putFloat(this.x);
            this.putInt(this.amount);
        } else {
            this.putVector3f(this.x, this.y, this.z);
            this.putVarInt(this.amount);
        }
    }

    @Override
    public byte pid() {
        return NETWORK_ID;
    }
}
