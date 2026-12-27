package cn.nukkit.network.protocol;

import cn.nukkit.resourcepacks.ResourcePack;

public class ResourcePacksInfoPacket extends DataPacket {

    public static final byte NETWORK_ID = ProtocolInfo.RESOURCE_PACKS_INFO_PACKET;

    public boolean mustAccept = false;
    public ResourcePack[] behaviourPackEntries = new ResourcePack[0];
    public ResourcePack[] resourcePackEntries = new ResourcePack[0];

    @Override
    public void decode() {

    }

    @Override
    public void encode() {
        this.reset();
        this.putBoolean(this.mustAccept);

        this.encodePackList(this.behaviourPackEntries);
        this.encodePackList(this.resourcePackEntries);
    }

    private void encodePackList(ResourcePack[] entries) {
        boolean v110 = this.protocol >= ProtocolInfo.v1_1_0 && this.protocol < ProtocolInfo.v1_1_1;
        boolean hasExtraString = (this.protocol >= ProtocolInfo.v1_0_6 && this.protocol < ProtocolInfo.v1_1_0)
                || this.protocol >= ProtocolInfo.v1_1_1;
        if (v110) {
            this.putUnsignedVarInt(entries.length);
        } else {
            this.putLShort(entries.length);
        }
        for (ResourcePack entry : entries) {
            this.putString(entry.getPackId());
            this.putString(entry.getPackVersion());
            if (v110) {
                this.putUnsignedVarLong(entry.getPackSize());
            } else {
                this.putLLong(entry.getPackSize());
            }
            if (hasExtraString) {
                this.putString("");
            }
        }
    }

    @Override
    public byte pid() {
        return NETWORK_ID;
    }
}
