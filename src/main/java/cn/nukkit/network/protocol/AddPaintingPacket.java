package cn.nukkit.network.protocol;

import cn.nukkit.math.BlockVector3;

/**
 * @author Nukkit Project Team
 */
public class AddPaintingPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.ADD_PAINTING_PACKET;

    public long entityUniqueId;
    public long entityRuntimeId;
    public int x;
    public int y;
    public int z;
    public int direction;
    public String title;

    @Override
    public void decode() {
        if (ProtocolInfo.isBefore0160(this.protocol)) {
            this.entityUniqueId = this.getLong();
            this.x = this.getInt();
            this.y = this.getInt();
            this.z = this.getInt();
            this.direction = this.getInt();
            this.title = this.getString();
            return;
        }
        this.entityUniqueId = this.getVarLong();
        this.entityRuntimeId = this.getUnsignedVarLong();
        BlockVector3 v3 = this.getBlockCoords();
        this.x = v3.x;
        this.y = v3.y;
        this.z = v3.z;
        this.direction = this.getVarInt();
        this.title = this.getString();
    }

    @Override
    public void encode() {
        this.reset();
        if (ProtocolInfo.isBefore0160(this.protocol)) {
            this.putLong(this.entityUniqueId);
            this.putInt(this.x);
            this.putInt(this.y);
            this.putInt(this.z);
            this.putInt(this.direction);
            this.putString(this.title);
            return;
        }
        this.putVarLong(this.entityUniqueId);
        this.putUnsignedVarLong(this.entityRuntimeId);
        this.putBlockCoords(this.x, this.y, this.z);
        this.putVarInt(this.direction);
        this.putString(this.title);
    }

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

}
