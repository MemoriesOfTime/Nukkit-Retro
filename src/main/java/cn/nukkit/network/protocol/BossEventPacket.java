package cn.nukkit.network.protocol;

/**
 * Created by CreeperFace on 30. 10. 2016.
 */
public class BossEventPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.BOSS_EVENT_PACKET;

    public long eid;
    public int type;
    public String title;
    public float health;
    public float healthPercent;
    public int flags;
    public int color;
    public int overlay;
    public long playerId;

    public static final int ADD = 0;
    public static final int PLAYER_ADD = 1;
    public static final int REMOVE = 2;
    public static final int PLAYER_REMOVE = 3;
    public static final int UPDATE = 4;

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

    @Override
    public void decode() {
        this.eid = this.getVarLong();
        this.type = (int) this.getUnsignedVarInt();
        switch (this.type) {
            case ADD:
                this.title = this.getString();
                this.health = this.getLFloat();
                this.flags = this.getLShort();
                this.color = (int) this.getUnsignedVarInt();
                this.overlay = (int) this.getUnsignedVarInt();
                break;
            case PLAYER_ADD:
            case PLAYER_REMOVE:
                this.playerId = this.getVarLong();
                break;
            case REMOVE:
                break;
            case UPDATE:
                this.healthPercent = this.getLFloat();
                break;
            case 5:
                this.title = this.getString();
                break;
            case 6:
                this.flags = this.getLShort();
                this.color = (int) this.getUnsignedVarInt();
                this.overlay = (int) this.getUnsignedVarInt();
                break;
            case 7:
                this.color = (int) this.getUnsignedVarInt();
                this.overlay = (int) this.getUnsignedVarInt();
                break;
            default:
                break;
        }
    }

    @Override
    public void encode() {
        this.reset();
        this.putVarLong(this.eid);
        this.putUnsignedVarInt(this.type);
        switch (this.type) {
            case ADD:
                this.putString(this.title);
                this.putLFloat(this.health);
                this.putLShort(this.flags);
                this.putUnsignedVarInt(this.color);
                this.putUnsignedVarInt(this.overlay);
                break;
            case PLAYER_ADD:
            case PLAYER_REMOVE:
                this.putVarLong(this.playerId);
                break;
            case REMOVE:
                break;
            case UPDATE:
                this.putLFloat(this.healthPercent);
                break;
            case 5:
                this.putString(this.title);
                break;
            case 6:
                this.putLShort(this.flags);
                this.putUnsignedVarInt(this.color);
                this.putUnsignedVarInt(this.overlay);
                break;
            case 7:
                this.putUnsignedVarInt(this.color);
                this.putUnsignedVarInt(this.overlay);
                break;
            default:
                break;
        }
    }
}
