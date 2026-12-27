package cn.nukkit.network.protocol;

import cn.nukkit.math.Vector3f;

/**
 * author: MagicDroidX
 * Nukkit Project
 */
public class SetEntityMotionPacket extends DataPacket {
    public static final byte NETWORK_ID = ProtocolInfo.SET_ENTITY_MOTION_PACKET;

    public long eid;
    public float motionX;
    public float motionY;
    public float motionZ;

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

    @Override
    public void decode() {
        if ((ProtocolInfo.isBefore0160(this.protocol))) {
            if (this.protocol <= ProtocolInfo.v0_14_3) {
                int entityCount = this.getInt();
                for (int i = 0; i < entityCount; i++) {
                    long entityId = this.getLong();
                    float x = this.getFloat();
                    float y = this.getFloat();
                    float z = this.getFloat();
                    if (i == 0) {
                        this.eid = entityId;
                        this.motionX = x;
                        this.motionY = y;
                        this.motionZ = z;
                    }
                }
                return;
            }
            this.eid = this.getLong();
            this.motionX = this.getFloat();
            this.motionY = this.getFloat();
            this.motionZ = this.getFloat();
        } else {
            this.eid = this.getUnsignedVarLong();
            Vector3f v = this.getVector3f();
            this.motionX = v.x;
            this.motionY = v.y;
            this.motionZ = v.z;
        }
    }

    @Override
    public void encode() {
        this.reset();
        if ((ProtocolInfo.isBefore0160(this.protocol))) {
            if (this.protocol <= ProtocolInfo.v0_14_3) {
                this.putInt(1);
            }
            this.putLong(this.eid);
            this.putFloat(this.motionX);
            this.putFloat(this.motionY);
            this.putFloat(this.motionZ);
        } else {
            this.putUnsignedVarLong(this.eid);
            this.putVector3f(this.motionX, this.motionY, this.motionZ);
        }
    }
}
