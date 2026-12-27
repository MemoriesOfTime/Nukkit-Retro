package cn.nukkit.network.protocol;

/**
 * @author Nukkit Project Team
 */
public class HurtArmorPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.HURT_ARMOR_PACKET;

    public int health;

    @Override
    public void decode() {

    }

    @Override
    public void encode() {
        this.reset();
        if (this.protocol < ProtocolInfo.v0_16_0) {
            this.putByte((byte) this.health);
        } else {
            this.putVarInt(this.health);
        }
    }

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

}
