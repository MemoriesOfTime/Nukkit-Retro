package cn.nukkit.network.protocol;

import cn.nukkit.utils.RuleData;

/**
 * author: MagicDroidX
 * Nukkit Project
 */
public class GameRulesChangedPacket extends DataPacket {
    public static final byte NETWORK_ID = ProtocolInfo.GAME_RULES_CHANGED_PACKET;

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

    public RuleData[] ruleDatas = new RuleData[0];

    @Override
    public void decode() {
    }

    @Override
    public void encode() {
        this.reset();
        if (this.protocol < ProtocolInfo.v0_16_0) {
            this.putInt(this.ruleDatas.length);
            for (RuleData rule : this.ruleDatas) {
                this.putRuleData(rule);
            }
            return;
        }
        if (this.protocol < ProtocolInfo.v1_1_0) {
            this.putLInt(this.ruleDatas.length);
        } else {
            this.putUnsignedVarInt(this.ruleDatas.length);
        }
        for (RuleData rule : this.ruleDatas) {
            this.putRuleData(this.protocol, rule);
        }
    }
}
