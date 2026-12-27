package cn.nukkit.network.protocol;

import cn.nukkit.utils.Binary;
import cn.nukkit.utils.Zlib;

/**
 * author: MagicDroidX
 * Nukkit Project
 */
public class BatchPacket extends DataPacket {
    public static final byte NETWORK_ID = ProtocolInfo.BATCH_PACKET;

    public byte[] payload;

    @Override
    public byte pid() {
        return NETWORK_ID;
    }

    @Override
    public void decode() {
        if (this.protocol != Integer.MAX_VALUE && ProtocolInfo.isBefore0150(this.protocol)) {
            this.payload = this.get(this.getInt());
        } else if (this.protocol != Integer.MAX_VALUE && ProtocolInfo.isBefore0160(this.protocol)) {
            // 0.15.x: 传输层已跳过 [0xFE][0x06][int32BE length]
            this.payload = this.get();
        } else if (this.protocol != Integer.MAX_VALUE && this.protocol < ProtocolInfo.v1_1_0) {
            // 0.16.0–1.0.8 (108 按 105 阈值推断): [无符号 VarInt 长度][payload]
            this.payload = this.get((int) this.getUnsignedVarInt());
        } else if (this.protocol == Integer.MAX_VALUE) {
            this.decodeUnknownProtocol();
        } else {
            // 1.1.0+: 裸 payload，无长度前缀
            this.payload = this.get();
        }
    }

    private void decodeUnknownProtocol() {
        int offset = this.getOffset();
        int remaining = this.getCount() - offset;
        byte[] buffer = this.getBuffer();
        if (remaining >= 4) {
            int payloadLength = Binary.readInt(Binary.subBytes(buffer, offset, 4));
            if (payloadLength >= 0 && payloadLength <= remaining - 4) {
                this.setOffset(offset + 4);
                this.payload = this.get(payloadLength);
                return;
            }
        }
        if (this.tryDecodeVarIntPayload(buffer, offset, remaining)) {
            return;
        }
        this.payload = this.get();
    }

    private boolean tryDecodeVarIntPayload(byte[] buffer, int offset, int remaining) {
        long payloadLength = 0;
        int payloadStart = offset;
        boolean terminated = false;
        for (int i = 0; i < 5; i++) {
            if (payloadStart >= offset + remaining) {
                return false;
            }
            int b = buffer[payloadStart++] & 0xff;
            payloadLength |= (long) (b & 0x7f) << (7 * i);
            if ((b & 0x80) == 0) {
                terminated = true;
                break;
            }
        }
        if (!terminated
                || payloadLength <= 0
                || payloadLength != remaining - (payloadStart - offset)
                || payloadStart + 2 > offset + remaining
                || !Zlib.hasZlibHeader(Binary.subBytes(buffer, payloadStart, 2))) {
            return false;
        }
        this.setOffset(payloadStart);
        this.payload = this.get((int) payloadLength);
        return true;
    }

    @Override
    public void encode() {
        if (this.protocol == Integer.MAX_VALUE) {
            return;
        }
        if (ProtocolInfo.isBefore0160(this.protocol)) {
            this.reset();
            this.putInt(this.payload.length);
            this.put(this.payload);
        } else if (this.protocol < ProtocolInfo.v1_1_0) {
            this.reset();
            this.putUnsignedVarInt(this.payload.length);
            this.put(this.payload);
        }
    }
}
