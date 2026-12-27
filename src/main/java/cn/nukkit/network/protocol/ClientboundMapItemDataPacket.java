package cn.nukkit.network.protocol;

import cn.nukkit.utils.Utils;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;

/**
 * Created by CreeperFace on 5.3.2017.
 */
public class ClientboundMapItemDataPacket extends DataPacket {

    /**
     * 附加地图 ID；0.16+ 客户端以 64 位 EntityUniqueID（signed VarLong）传输，这里保留 int[] 以免破坏 API。
     */
    public int[] eids = new int[0];

    public long mapId;
    public int update;
    public byte scale;
    public int width;
    public int height;
    public int offsetX;
    public int offsetZ;

    public MapDecorator[] decorators = new MapDecorator[0];
    public int[] colors = new int[0];
    public BufferedImage image = null;

    //update
    public static final int TEXTURE_UPDATE = 2;
    public static final int DECORATIONS_UPDATE = 4;
    public static final int ENTITIES_UPDATE = 8;

    @Override
    public byte pid() {
        return ProtocolInfo.CLIENTBOUND_MAP_ITEM_DATA_PACKET;
    }

    @Override
    public void decode() {

    }

    @Override
    public void encode() {
        this.reset();
        boolean before0160 = ProtocolInfo.isBefore0160(this.protocol);
        if (before0160) {
            this.putLong(mapId);
        } else {
            this.putVarLong(mapId);
        }

        int update = 0;
        if (eids.length > 0) {
            update |= 0x08;
        }
        if (decorators.length > 0) {
            update |= DECORATIONS_UPDATE;
        }
        if (image != null || colors.length > 0) {
            update |= TEXTURE_UPDATE;
        }
        if (before0160) {
            this.putInt(update);
        } else {
            this.putUnsignedVarInt(update);
        }

        if ((update & 0x08) != 0) {
            this.writeMapIds(before0160);
        }
        if ((update & (TEXTURE_UPDATE | DECORATIONS_UPDATE)) != 0) {
            this.putByte(this.scale);
        }
        if ((update & DECORATIONS_UPDATE) != 0) {
            this.writeDecorations(before0160);
        }
        if ((update & TEXTURE_UPDATE) != 0) {
            this.writeTexture(before0160);
        }
    }

    private void writeMapIds(boolean before0160) {
        // count 包含前面已写出的 mapId 槽位，因此只追加 eids.length 个附加 ID。
        if (before0160) {
            this.putByte((byte) (eids.length + 1));
            for (int eid : eids) {
                this.putLong(eid);
            }
        } else {
            this.putUnsignedVarInt(eids.length + 1);
            for (int eid : eids) {
                this.putVarLong((long) eid);
            }
        }
    }

    private void writeDecorations(boolean before0160) {
        if (before0160) {
            this.putInt(decorators.length);
        } else {
            this.putUnsignedVarInt(decorators.length);
        }
        for (MapDecorator decorator : decorators) {
            int combo = (decorator.rotation & 0x0f) | (decorator.icon << 4);
            if (before0160) {
                this.putShort(combo);
            } else {
                this.putVarInt(combo);
            }
            this.putByte(decorator.offsetX);
            this.putByte(decorator.offsetZ);
            if (this.protocol >= ProtocolInfo.v0_14_2) {
                // 0.14.0/0.14.1 的 MapDecoration 没有 label；0.14.2+ 用 2 字节大端长度，0.16+ 用 VarInt 长度。
                if (before0160) {
                    byte[] label = decorator.label.getBytes(StandardCharsets.UTF_8);
                    this.putShort(label.length);
                    this.put(label);
                } else {
                    this.putString(decorator.label);
                }
            }
            if (!before0160) {
                this.putLInt(decorator.color.getRGB());
            }
        }
    }

    private void writeTexture(boolean before0160) {
        if (before0160) {
            this.putInt(width);
            this.putInt(height);
            this.putInt(offsetX);
            this.putInt(offsetZ);
        } else {
            this.putVarInt(width);
            this.putVarInt(height);
            this.putVarInt(offsetX);
            this.putVarInt(offsetZ);
        }

        int pixelCount = width * height;
        if (image != null) {
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    Color color = new Color(image.getRGB(x, y), true);
                    this.putTextureColor((int) Utils.toRGB(
                            (byte) color.getRed(), (byte) color.getGreen(), (byte) color.getBlue(), (byte) 0xff));
                }
            }
            image.flush();
        } else if (colors.length > 0) {
            for (int i = 0; i < pixelCount; i++) {
                this.putTextureColor(i < colors.length ? colors[i] : 0);
            }
        }
    }

    private void putTextureColor(int color) {
        if (ProtocolInfo.isBefore0160(this.protocol)) {
            this.putLInt(color);
        } else {
            this.putUnsignedVarInt(color & 0xffffffffL);
        }
    }

    public class MapDecorator {
        public byte rotation;
        public byte icon;
        public byte offsetX;
        public byte offsetZ;
        public String label;
        public Color color;
    }
}
