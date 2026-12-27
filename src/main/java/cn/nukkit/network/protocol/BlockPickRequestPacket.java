package cn.nukkit.network.protocol;

public class BlockPickRequestPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.BLOCK_PICK_REQUEST_PACKET;

    public int x;
    public int y;
    public int z;
    public int selectedSlot;

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

    @Override
    public void decode() {
        this.x = this.getVarInt();
        this.y = this.getVarInt();
        this.z = this.getVarInt();
        this.selectedSlot = this.getByte();
    }

    @Override
    public void encode() {

    }
}
