package cn.nukkit.network.protocol;

import cn.nukkit.math.Vector3f;

/**
 * author: MagicDroidX
 * Nukkit Project
 */
public class MoveEntityPacket extends DataPacket {
    public static final byte NETWORK_ID = ProtocolInfo.MOVE_ENTITY_PACKET;

    public long eid;
    public double x;
    public double y;
    public double z;
    public double yaw;
    public double headYaw;
    public double pitch;
    public int flags;
    public boolean secondFlags;

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

    @Override
    public void decode() {
        if ((ProtocolInfo.isBefore0160(this.protocol))) {
            if (this.protocol <= ProtocolInfo.v0_14_3) {
                int entityCount = this.getInt();
                if (entityCount <= 0) {
                    return;
                }
                int records = Math.min(entityCount, (this.getCount() - this.getOffset()) / (8 + 3 * 4 + 3 * 4));
                for (int i = 0; i < records; i++) {
                    if (i == 0) {
                        this.eid = this.getLong();
                        this.x = this.getFloat();
                        this.y = this.getFloat();
                        this.z = this.getFloat();
                        this.yaw = this.getFloat();
                        this.headYaw = this.getFloat();
                        this.pitch = this.getFloat();
                    } else {
                        this.get(8 + 3 * 4 + 3 * 4);
                    }
                }
                return;
            }
            this.eid = this.getLong();
            this.x = this.getFloat();
            this.y = this.getFloat();
            this.z = this.getFloat();
            this.pitch = this.getByte() * (360d / 256d);
            this.headYaw = this.getByte() * (360d / 256d);
            this.yaw = this.getByte() * (360d / 256d);
        } else {
            this.eid = this.getUnsignedVarLong();
            Vector3f v = this.getVector3f();
            this.x = v.x;
            this.y = v.y;
            this.z = v.z;
            this.pitch = this.getByte() * (360d / 256d);
            this.headYaw = this.getByte() * (360d / 256d);
            this.yaw = this.getByte() * (360d / 256d);
            if (this.protocol >= ProtocolInfo.v1_1_0) {
                this.flags = this.getByte();
                if (this.protocol >= ProtocolInfo.v1_1_1) {
                    this.secondFlags = this.getByte() != 0;
                }
            }
        }
    }

    @Override
    public void encode() {
        this.reset();
        if ((ProtocolInfo.isBefore0160(this.protocol))) {
            if (this.protocol <= ProtocolInfo.v0_14_3) {
                this.putInt(1); //entityCount
            }
            this.putLong(this.eid);
            this.putFloat((float) this.x);
            this.putFloat((float) this.y);
            this.putFloat((float) this.z);
            if (this.protocol <= ProtocolInfo.v0_14_3) {
                this.putFloat((float) this.yaw);
                this.putFloat((float) this.headYaw);
                this.putFloat((float) this.pitch);
            } else {
                this.putByte((byte) (this.pitch / (360d / 256d)));
                this.putByte((byte) (this.headYaw / (360d / 256d)));
                this.putByte((byte) (this.yaw / (360d / 256d)));
            }
        } else {
            this.putUnsignedVarLong(this.eid);
            this.putVector3f((float) this.x, (float) this.y, (float) this.z);
            this.putByte((byte) (this.pitch / (360d / 256d)));
            this.putByte((byte) (this.headYaw / (360d / 256d)));
            this.putByte((byte) (this.yaw / (360d / 256d)));
            if (this.protocol >= ProtocolInfo.v1_1_0) {
                this.putByte((byte) this.flags);
                if (this.protocol >= ProtocolInfo.v1_1_1) {
                    this.putBoolean(this.secondFlags);
                }
            }
        }
    }
}
