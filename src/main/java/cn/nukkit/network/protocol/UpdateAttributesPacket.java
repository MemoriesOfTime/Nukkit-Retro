package cn.nukkit.network.protocol;

import cn.nukkit.entity.Attribute;

/**
 * @author Nukkit Project Team
 */
public class UpdateAttributesPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.UPDATE_ATTRIBUTES_PACKET;

    public Attribute[] entries;
    public long entityId;

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

    public void decode() {
        if ((ProtocolInfo.isBefore0160(this.protocol))) {
            this.entityId = this.getLong();
            int count = this.getShort();
            this.entries = new Attribute[count];
            for (int i = 0; i < count; i++) {
                float min = this.getFloat();
                float max = this.getFloat();
                float value = this.getFloat();
                String name = this.getString();
                Attribute entry = Attribute.getAttributeByName(name);
                if (entry != null) {
                    entry.setMinValue(min);
                    entry.setMaxValue(max);
                    entry.setValue(value);
                }
                this.entries[i] = entry;
            }
        } else {
            this.entityId = this.getUnsignedVarLong();
            int count = (int) this.getUnsignedVarInt();
            this.entries = new Attribute[count];
            for (int i = 0; i < count; i++) {
                float min = this.getLFloat();
                float max = this.getLFloat();
                float value = this.getLFloat();
                float defaultValue = this.getLFloat();
                String name = this.getString();
                Attribute entry = Attribute.getAttributeByName(name);
                if (entry != null) {
                    entry.setMinValue(min);
                    entry.setMaxValue(max);
                    entry.setDefaultValue(defaultValue);
                    entry.setValue(value);
                }
                this.entries[i] = entry;
            }
        }
    }

    public void encode() {
        this.reset();

        if ((ProtocolInfo.isBefore0160(this.protocol))) {
            this.putLong(this.entityId);

            if (this.entries == null) {
                this.putShort(0);
            } else {
                this.putShort(this.entries.length);
                for (Attribute entry : this.entries) {
                    this.putFloat(entry.getMinValue());
                    this.putFloat(entry.getMaxValue());
                    this.putFloat(entry.getValue());
                    this.putString(entry.getName());
                }
            }
        } else {
            this.putUnsignedVarLong(this.entityId);

            if (this.entries == null) {
                this.putUnsignedVarInt(0);
            } else {
                this.putUnsignedVarInt(this.entries.length);
                for (Attribute entry : this.entries) {
                    this.putLFloat(entry.getMinValue());
                    this.putLFloat(entry.getMaxValue());
                    this.putLFloat(entry.getValue());
                    this.putLFloat(entry.getDefaultValue());
                    this.putString(entry.getName());
                }
            }
        }
    }

}
