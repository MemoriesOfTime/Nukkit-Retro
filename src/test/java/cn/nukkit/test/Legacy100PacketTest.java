package cn.nukkit.test;

import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.entity.Attribute;
import cn.nukkit.entity.Entity;
import cn.nukkit.entity.data.EntityMetadata;
import cn.nukkit.entity.data.Skin;
import cn.nukkit.item.Item;
import cn.nukkit.level.format.anvil.Anvil;
import cn.nukkit.level.format.anvil.Chunk;
import cn.nukkit.math.Vector3;
import cn.nukkit.network.Network;
import cn.nukkit.network.protocol.*;
import cn.nukkit.plugin.PluginManager;
import cn.nukkit.resourcepacks.ResourcePack;
import cn.nukkit.utils.Binary;
import cn.nukkit.utils.BinaryStream;
import cn.nukkit.utils.Config;
import cn.nukkit.utils.MainLogger;
import cn.nukkit.utils.RuleData;
import cn.nukkit.utils.Zlib;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Legacy 1.0.0 Packet")
class Legacy100PacketTest {

    private static TestPlayer newTestPlayer(int protocol) throws Exception {
        Unsafe unsafe = getUnsafe();
        TestPlayer player = (TestPlayer) unsafe.allocateInstance(TestPlayer.class);
        cn.nukkit.level.Level level = newTestLevel();

        setField(Player.class, player, "connected", true);
        setField(Player.class, player, "protocol", protocol);
        setField(cn.nukkit.level.Position.class, player, "level", level);
        setField(Player.class, player, "usedChunks", new java.util.HashMap<Long, Boolean>());
        setField(Entity.class, player, "server", newTestServer());

        return player;
    }

    private static Server newTestServer() throws Exception {
        Unsafe unsafe = getUnsafe();
        Server server = (Server) unsafe.allocateInstance(Server.class);
        MainLogger logger = MainLogger.getLogger();
        if (logger == null) {
            logger = new MainLogger("/tmp/nukkit-retro-legacy100-test.log");
        }
        setField(Server.class, null, "instance", server);
        setField(Server.class, server, "config", new Config(Config.YAML));
        setField(Server.class, server, "logger", logger);
        setField(Server.class, server, "pluginManager", new PluginManager(server, null));
        return server;
    }

    private static cn.nukkit.level.Level newTestLevel() throws Exception {
        Unsafe unsafe = getUnsafe();
        cn.nukkit.level.Level level = (cn.nukkit.level.Level) unsafe.allocateInstance(cn.nukkit.level.Level.class);
        setField(cn.nukkit.level.Level.class, level, "updateEntities", new java.util.HashMap<Long, Entity>());
        return level;
    }

    private static Unsafe getUnsafe() throws Exception {
        Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        return (Unsafe) unsafeField.get(null);
    }

    private static void setField(Class<?> owner, Object target, String name, Object value) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    @Test
    @DisplayName("1.0.0.0 应使用 protocol 92 的初始包 ID")
    void protocol92ShouldUseInitial100PacketIds() {
        Network network = new Network(null);

        assertAll(
                () -> assertTrue(ProtocolInfo.isSupportedProtocol(ProtocolInfo.v1_0_0_0)),
                () -> assertEquals(0x01, network.getPacketPool(ProtocolInfo.v1_0_0_0).getPacketId(LoginPacket.class)),
                () -> assertEquals(0x06, network.getPacketPool(ProtocolInfo.v1_0_0_0).getPacketId(BatchPacket.class)),
                () -> assertEquals(0x0c, network.getPacketPool(ProtocolInfo.v1_0_0_0).getPacketId(StartGamePacket.class)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> network.getPacketPool(ProtocolInfo.v1_0_0_0).getPacketId(EntityFallPacket.class))
        );
    }

    @Test
    @DisplayName("UseItem 92 与 100 应包含 interactBlockId 与 VarInt slot")
    void useItemShouldDecodeInitial100LayoutWithBlockId() {
        BinaryStream input = new BinaryStream();
        input.putByte((byte) 0);
        input.putBlockCoords(1, 64, -2);
        input.putUnsignedVarInt(7);
        input.putVarInt(3);
        input.putVector3f(0.1f, 0.2f, 0.3f);
        input.putVector3f(10.0f, 65.0f, -1.5f);
        input.putVarInt(5);
        input.putSlot(Item.get(Item.STONE, 0, 1), ProtocolInfo.v1_0_0_0);

        UseItemPacket packet = new UseItemPacket();
        packet.protocol = ProtocolInfo.v1_0_0_0;
        packet.setBuffer(input.getBuffer(), 1);
        packet.decode();

        UseItemPacket packet100 = new UseItemPacket();
        packet100.protocol = ProtocolInfo.v1_0_0;
        packet100.setBuffer(input.getBuffer(), 1);
        packet100.decode();

        assertAll(
                () -> assertEquals(1, packet.x),
                () -> assertEquals(64, packet.y),
                () -> assertEquals(-2, packet.z),
                () -> assertEquals(7, packet.interactBlockId),
                () -> assertEquals(3, packet.face),
                () -> assertEquals(5, packet.slot),
                () -> assertEquals(Item.STONE, packet.item.getId()),
                () -> assertEquals(1, packet.item.getCount()),
                () -> assertEquals(7, packet100.interactBlockId),
                () -> assertEquals(5, packet100.slot)
        );
    }

    @Test
    @DisplayName("UseItem 91 不应包含 interactBlockId")
    void useItemShouldDecode0160LayoutWithoutBlockId() {
        BinaryStream input = new BinaryStream();
        input.putByte((byte) 0);
        input.putBlockCoords(1, 64, -2);
        input.putVarInt(3);
        input.putVector3f(0.1f, 0.2f, 0.3f);
        input.putVector3f(10.0f, 65.0f, -1.5f);
        input.putVarInt(5);
        input.putSlot(Item.get(Item.STONE, 0, 1), ProtocolInfo.v0_16_0);

        UseItemPacket packet = new UseItemPacket();
        packet.protocol = ProtocolInfo.v0_16_0;
        packet.setBuffer(input.getBuffer(), 1);
        packet.decode();

        assertAll(
                () -> assertEquals(1, packet.x),
                () -> assertEquals(64, packet.y),
                () -> assertEquals(-2, packet.z),
                () -> assertEquals(0, packet.interactBlockId),
                () -> assertEquals(3, packet.face),
                () -> assertEquals(5, packet.slot),
                () -> assertEquals(Item.STONE, packet.item.getId()),
                () -> assertEquals(1, packet.item.getCount())
        );
    }

    @Test
    @DisplayName("PlayerList 应在 1.1.0 使用结构化皮肤布局")
    void playerListShouldUseStructuredSkinLayoutOn110() {
        UUID uuid = UUID.fromString("12345678-1234-5678-1234-567812345678");
        byte[] skinData = new byte[Skin.SINGLE_SKIN_SIZE];
        Arrays.fill(skinData, (byte) 9);

        PlayerListPacket packet = new PlayerListPacket();
        packet.protocol = ProtocolInfo.v1_1_0;
        packet.type = PlayerListPacket.TYPE_ADD;
        packet.entries = new PlayerListPacket.Entry[]{
                new PlayerListPacket.Entry(uuid, 321L, "Modern110", new Skin(skinData, Skin.MODEL_ALEX))
        };
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putByte(PlayerListPacket.TYPE_ADD);
        expected.putUnsignedVarInt(1);
        expected.putUUID(uuid, ProtocolInfo.v1_1_0);
        expected.putVarLong(321L);
        expected.putString("Modern110");
        expected.putString(Skin.MODEL_ALEX);
        expected.putByteArray(skinData);

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length));
    }

    @Test
    @DisplayName("1.1.0 不应注册旧版 RemovePlayerPacket")
    void removePlayerPacketShouldNotBePresentOn110() {
        Network network = new Network(null);

        assertThrows(IllegalArgumentException.class,
                () -> network.getPacketPool(ProtocolInfo.v1_1_0).getPacketId(RemovePlayerPacket.class));
    }

    @Test
    @DisplayName("1.1.0 与 1.1.3 应共享同一协议族包池")
    void protocol110ShouldSharePacketPoolWith113Family() {
        Network network = new Network(null);

        assertAll(
                () -> assertEquals(ProtocolInfo.v1_1_3, ProtocolInfo.getPacketPoolProtocol(ProtocolInfo.v1_1_0)),
                () -> assertEquals(
                        network.getPacketPool(ProtocolInfo.v1_1_3).getPacketId(LoginPacket.class),
                        network.getPacketPool(ProtocolInfo.v1_1_0).getPacketId(LoginPacket.class)
                ),
                () -> assertEquals(
                        network.getPacketPool(ProtocolInfo.v1_1_3).getPacketId(StartGamePacket.class),
                        network.getPacketPool(ProtocolInfo.v1_1_0).getPacketId(StartGamePacket.class)
                ),
                () -> assertEquals(
                        network.getPacketPool(ProtocolInfo.v1_1_3).getPacketId(BatchPacket.class),
                        network.getPacketPool(ProtocolInfo.v1_1_0).getPacketId(BatchPacket.class)
                ),
                () -> assertEquals(
                        network.getPacketPool(ProtocolInfo.v1_1_3).getPacketId(LoginPacket.class),
                        network.getPacketPool(ProtocolInfo.v1_1_1).getPacketId(LoginPacket.class)
                ),
                () -> assertEquals(
                        network.getPacketPool(ProtocolInfo.v1_1_3).getPacketId(LoginPacket.class),
                        network.getPacketPool(ProtocolInfo.v1_1_2).getPacketId(LoginPacket.class)
                )
        );
    }

    @Test
    @DisplayName("向 1.1.0 注册数据包时应直接复用 1.1.3 协议池")
    void registerPacketOn110ShouldReuse113Pool() {
        Network network = new Network(null);

        network.registerPacket(ProtocolInfo.v1_1_0, 0x7a, SharedPoolProbePacket.class);

        assertAll(
                () -> assertSame(network.getPacketPool(ProtocolInfo.v1_1_0), network.getPacketPool(ProtocolInfo.v1_1_3)),
                () -> assertSame(network.getPacketPool(ProtocolInfo.v1_1_1), network.getPacketPool(ProtocolInfo.v1_1_3)),
                () -> assertSame(network.getPacketPool(ProtocolInfo.v1_1_2), network.getPacketPool(ProtocolInfo.v1_1_3)),
                () -> assertEquals(0x7a, network.getPacketPool(ProtocolInfo.v1_1_0).getPacketId(SharedPoolProbePacket.class)),
                () -> assertEquals(0x7a, network.getPacketPool(ProtocolInfo.v1_1_1).getPacketId(SharedPoolProbePacket.class)),
                () -> assertEquals(0x7a, network.getPacketPool(ProtocolInfo.v1_1_2).getPacketId(SharedPoolProbePacket.class)),
                () -> assertEquals(0x7a, network.getPacketPool(ProtocolInfo.v1_1_3).getPacketId(SharedPoolProbePacket.class))
        );
    }

    @Test
    @DisplayName("LoginPacket 110 应按 zlib 压缩负载解码，111 为原始负载")
    void loginPacketShouldDecode110CompressedAnd111RawPayload() throws Exception {
        byte[] skinData = new byte[Skin.SINGLE_SKIN_SIZE];
        Arrays.fill(skinData, (byte) 7);

        BinaryStream payload = new BinaryStream();
        byte[] chainBytes = "{\"chain\":[]}".getBytes(StandardCharsets.UTF_8);
        payload.putLInt(chainBytes.length);
        payload.put(chainBytes);

        String clientDataJson = "{\"ClientRandomId\":123,\"ServerAddress\":\"127.0.0.1:19132\",\"SkinId\":\""
                + Skin.MODEL_ALEX + "\",\"SkinData\":\""
                + Base64.getEncoder().encodeToString(skinData) + "\"}";
        String token = "header." + Base64.getEncoder().encodeToString(clientDataJson.getBytes(StandardCharsets.UTF_8));
        byte[] tokenBytes = token.getBytes(StandardCharsets.UTF_8);
        payload.putLInt(tokenBytes.length);
        payload.put(tokenBytes);

        byte[] compressed = Zlib.deflate(payload.getBuffer());
        BinaryStream input110 = new BinaryStream();
        input110.putInt(ProtocolInfo.v1_1_0);
        input110.putByte((byte) 0);
        input110.putByteArray(compressed);

        LoginPacket packet110 = new LoginPacket();
        packet110.protocol = ProtocolInfo.v1_1_0;
        packet110.setBuffer(input110.getBuffer(), 0);
        packet110.decode();

        BinaryStream input111 = new BinaryStream();
        input111.putInt(ProtocolInfo.v1_1_1);
        input111.putByte((byte) 0);
        input111.putByteArray(payload.getBuffer());

        LoginPacket packet111 = new LoginPacket();
        packet111.protocol = ProtocolInfo.v1_1_1;
        packet111.setBuffer(input111.getBuffer(), 0);
        packet111.decode();

        assertAll(
                () -> assertEquals(ProtocolInfo.v1_1_0, packet110.getProtocol()),
                () -> assertEquals(123L, packet110.clientId),
                () -> assertNotNull(packet110.getSkin()),
                () -> assertEquals(Skin.MODEL_ALEX, packet110.getSkin().getModel()),
                () -> assertArrayEquals(skinData, packet110.getSkin().getData()),
                () -> assertEquals(ProtocolInfo.v1_1_1, packet111.getProtocol()),
                () -> assertEquals(123L, packet111.clientId),
                () -> assertEquals(Skin.MODEL_ALEX, packet111.getSkin().getModel()),
                () -> assertArrayEquals(skinData, packet111.getSkin().getData())
        );
    }

    @Test
    @DisplayName("ResourcePacksInfo 110 应使用 VarInt 计数与 VarInt64 大小且无第 4 串")
    void resourcePacksInfoShouldMatchGenisysPro110Layout() {
        TestResourcePack pack = new TestResourcePack("test-pack", "1.0.0", 321, new byte[]{1, 2, 3});

        ResourcePacksInfoPacket packet = new ResourcePacksInfoPacket();
        packet.protocol = ProtocolInfo.v1_1_0;
        packet.mustAccept = true;
        packet.resourcePackEntries = new ResourcePack[]{pack};
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putBoolean(true);
        expected.putUnsignedVarInt(0);
        expected.putUnsignedVarInt(1);
        expected.putString("test-pack");
        expected.putString("1.0.0");
        expected.putUnsignedVarLong(321);

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length));
    }

    @Test
    @DisplayName("ResourcePacksInfo 106/107/108/111 应追加第 4 个空字符串")
    void resourcePacksInfoShouldAppendExtraStringOn106To108And111() {
        TestResourcePack pack = new TestResourcePack("test-pack", "1.0.0", 321, new byte[]{1, 2, 3});
        for (int protocol : new int[]{106, 107, 108, 111}) {
            ResourcePacksInfoPacket packet = new ResourcePacksInfoPacket();
            packet.protocol = protocol;
            packet.mustAccept = false;
            packet.behaviourPackEntries = new ResourcePack[]{pack};
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putBoolean(false);
            expected.putLShort(1);
            expected.putString("test-pack");
            expected.putString("1.0.0");
            expected.putLLong(321);
            expected.putString("");
            expected.putLShort(0);

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("ResourcePacksInfo 102/105 不应追加第 4 个字符串")
    void resourcePacksInfoShouldNotAppendExtraStringOn102And105() {
        TestResourcePack pack = new TestResourcePack("test-pack", "1.0.0", 321, new byte[]{1, 2, 3});
        for (int protocol : new int[]{102, 105}) {
            ResourcePacksInfoPacket packet = new ResourcePacksInfoPacket();
            packet.protocol = protocol;
            packet.mustAccept = false;
            packet.behaviourPackEntries = new ResourcePack[]{pack};
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putBoolean(false);
            expected.putLShort(1);
            expected.putString("test-pack");
            expected.putString("1.0.0");
            expected.putLLong(321);
            expected.putLShort(0);

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("ResourcePackStack 应在 1.1.0 使用 VarInt 计数")
    void resourcePackStackShouldUseVarIntCountsOn110() {
        TestResourcePack pack = new TestResourcePack("stack-pack", "2.0.0", 123, new byte[]{9});

        ResourcePackStackPacket packet = new ResourcePackStackPacket();
        packet.protocol = ProtocolInfo.v1_1_0;
        packet.mustAccept = true;
        packet.behaviourPackStack = new ResourcePack[]{pack};
        packet.resourcePackStack = new ResourcePack[]{pack};
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putBoolean(true);
        expected.putUnsignedVarInt(1);
        expected.putString("stack-pack");
        expected.putString("2.0.0");
        expected.putUnsignedVarInt(1);
        expected.putString("stack-pack");
        expected.putString("2.0.0");

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length));
    }

    private static void putStartGameBody(BinaryStream expected, StartGamePacket packet) {
        expected.putVector3f(packet.x, packet.y, packet.z);
        expected.putLFloat(packet.pitch);
        expected.putLFloat(packet.yaw);
        expected.putVarInt(packet.seed);
        expected.putVarInt(packet.dimension);
        expected.putVarInt(packet.generator);
        expected.putVarInt(packet.gamemode);
        expected.putVarInt(packet.difficulty);
        expected.putBlockCoords(packet.spawnX, packet.spawnY, packet.spawnZ);
        expected.putBoolean(packet.hasAchievementsDisabled);
        expected.putVarInt(packet.dayCycleStopTime);
        expected.putBoolean(packet.eduMode);
        expected.putLFloat(packet.rainLevel);
        expected.putLFloat(packet.lightningLevel);
        expected.putBoolean(packet.commandsEnabled);
        expected.putBoolean(packet.isTexturePacksRequired);
        expected.putUnsignedVarInt(packet.ruleDatas.length);
        expected.putString(packet.levelId);
        expected.putString(packet.worldName);
    }

    private static StartGamePacket newModernStartGamePacket(int protocol) {
        StartGamePacket packet = new StartGamePacket();
        packet.protocol = protocol;
        packet.entityUniqueId = 1;
        packet.entityRuntimeId = 2;
        packet.playerGamemode = 3;
        packet.x = 1.25f;
        packet.y = 64.5f;
        packet.z = -3.75f;
        packet.pitch = 10.5f;
        packet.yaw = 20.25f;
        packet.seed = 42;
        packet.dimension = 1;
        packet.generator = 2;
        packet.gamemode = 4;
        packet.difficulty = 5;
        packet.spawnX = 10;
        packet.spawnY = 64;
        packet.spawnZ = -8;
        packet.hasAchievementsDisabled = true;
        packet.dayCycleStopTime = -1;
        packet.eduMode = false;
        packet.rainLevel = 0.25f;
        packet.lightningLevel = 0.5f;
        packet.commandsEnabled = true;
        packet.isTexturePacksRequired = false;
        packet.ruleDatas = new RuleData[0];
        packet.levelId = "world-id";
        packet.worldName = "Retro";
        packet.premiumWorldTemplateId = "";
        return packet;
    }

    @Test
    @DisplayName("StartGame 110 应匹配无 playerGamemode 与双字符串的 1.1.0 布局")
    void startGameShouldMatchGenisysPro110Layout() {
        StartGamePacket packet = newModernStartGamePacket(ProtocolInfo.v1_1_0);
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putVarLong(1);
        expected.putUnsignedVarLong(2);
        putStartGameBody(expected, packet);

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length));
    }

    @Test
    @DisplayName("StartGame 111 应含 playerGamemode 与三个字符串")
    void startGameShouldIncludePlayerGamemodeAndThreeStringsOn111() {
        StartGamePacket packet = newModernStartGamePacket(ProtocolInfo.v1_1_1);
        packet.premiumWorldTemplateId = "tpl";
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putVarLong(1);
        expected.putUnsignedVarLong(2);
        expected.putVarInt(3);
        putStartGameBody(expected, packet);
        expected.putString("tpl");

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length));
    }

    @Test
    @DisplayName("StartGame 113 应在三字符串后追加 unknown 与 currentTick")
    void startGameShouldAppendUnknownAndTickOn113() {
        StartGamePacket packet = newModernStartGamePacket(ProtocolInfo.v1_1_3);
        packet.premiumWorldTemplateId = "tpl";
        packet.unknown = true;
        packet.currentTick = 1234567890123L;
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putVarLong(1);
        expected.putUnsignedVarLong(2);
        expected.putVarInt(3);
        putStartGameBody(expected, packet);
        expected.putString("tpl");
        expected.putBoolean(true);
        expected.putLLong(1234567890123L);

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length));
    }

    @Test
    @DisplayName("ChunkRadius 包应在 1.1.0 使用 VarInt")
    void chunkRadiusPacketsShouldUseVarIntOn110() {
        BinaryStream input = new BinaryStream();
        input.putByte((byte) 0);
        input.putVarInt(8);

        RequestChunkRadiusPacket request = new RequestChunkRadiusPacket();
        request.protocol = ProtocolInfo.v1_1_0;
        request.setBuffer(input.getBuffer(), 1);
        request.decode();

        ChunkRadiusUpdatedPacket response = new ChunkRadiusUpdatedPacket();
        response.protocol = ProtocolInfo.v1_1_0;
        response.radius = 8;
        response.encode();

        BinaryStream expected = new BinaryStream();
        expected.putVarInt(8);

        assertAll(
                () -> assertEquals(8, request.radius),
                () -> assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(response.getBuffer(), 1, response.getBuffer().length))
        );
    }

    @Test
    @DisplayName("ContainerSetContent 应在 1.1.0 写入窗口 VarInt 与目标实体 ID")
    void containerSetContentShouldUse110EntityLayout() {
        ContainerSetContentPacket packet = new ContainerSetContentPacket();
        packet.protocol = ProtocolInfo.v1_1_0;
        packet.windowid = ContainerSetContentPacket.SPECIAL_INVENTORY;
        packet.eid = 321L;
        packet.slots = new Item[]{Item.get(Item.STONE, 0, 2)};
        packet.hotbar = new int[]{3};
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putUnsignedVarInt(ContainerSetContentPacket.SPECIAL_INVENTORY);
        expected.putVarLong(321L);
        expected.putUnsignedVarInt(1);
        expected.putSlot(Item.get(Item.STONE, 0, 2), ProtocolInfo.v1_1_0);
        expected.putUnsignedVarInt(1);
        expected.putVarInt(3);

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length));
    }

    @Test
    @DisplayName("ContainerSetContent 应保留 1.0.0 的字节窗口布局")
    void containerSetContentShouldKeep100ByteWindowLayout() {
        ContainerSetContentPacket packet = new ContainerSetContentPacket();
        packet.protocol = ProtocolInfo.v1_0_0_0;
        packet.windowid = ContainerSetContentPacket.SPECIAL_INVENTORY;
        packet.eid = 321L;
        packet.slots = new Item[]{Item.get(Item.STONE, 0, 2)};
        packet.hotbar = new int[]{3};
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putByte(ContainerSetContentPacket.SPECIAL_INVENTORY);
        expected.putUnsignedVarInt(1);
        expected.putSlot(Item.get(Item.STONE, 0, 2), ProtocolInfo.v1_0_0_0);
        expected.putUnsignedVarInt(1);
        expected.putVarInt(3);

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length));
    }

    @Test
    @DisplayName("ContainerOpen 应在 1.1.0 省略 slots 字段")
    void containerOpenShouldOmitSlotsOn110() {
        ContainerOpenPacket packet = new ContainerOpenPacket();
        packet.protocol = ProtocolInfo.v1_1_0;
        packet.windowid = 2;
        packet.type = 4;
        packet.slots = 27;
        packet.x = 10;
        packet.y = 65;
        packet.z = -8;
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putByte((byte) 2);
        expected.putByte((byte) 4);
        expected.putBlockCoords(10, 65, -8);
        expected.putVarLong(-1);

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length));
    }

    @Test
    @DisplayName("ContainerOpen 应保留 1.0.0 的 slots 字段")
    void containerOpenShouldKeepSlotsOn100() {
        ContainerOpenPacket packet = new ContainerOpenPacket();
        packet.protocol = ProtocolInfo.v1_0_0_0;
        packet.windowid = 2;
        packet.type = 4;
        packet.slots = 27;
        packet.x = 10;
        packet.y = 65;
        packet.z = -8;
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putByte((byte) 2);
        expected.putByte((byte) 4);
        expected.putVarInt(27);
        expected.putBlockCoords(10, 65, -8);
        expected.putVarLong(-1);

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length));
    }

    @Test
    @DisplayName("MobEquipment 应在 0.16.0、1.0.0 与 1.1.0 都包含 windowId")
    void mobEquipmentShouldIncludeWindowIdOn0160AndAbove() {
        MobEquipmentPacket packet016 = new MobEquipmentPacket();
        packet016.protocol = ProtocolInfo.v0_16_0;
        packet016.eid = 7L;
        packet016.item = Item.get(Item.STONE_SWORD, 0, 1);
        packet016.slot = 1;
        packet016.selectedSlot = 2;
        packet016.windowId = 119;
        packet016.encode();

        MobEquipmentPacket packet100 = new MobEquipmentPacket();
        packet100.protocol = ProtocolInfo.v1_0_0_0;
        packet100.eid = 7L;
        packet100.item = Item.get(Item.STONE_SWORD, 0, 1);
        packet100.slot = 1;
        packet100.selectedSlot = 2;
        packet100.windowId = 119;
        packet100.encode();

        BinaryStream expected016 = new BinaryStream();
        expected016.putUnsignedVarLong(7L);
        expected016.putSlot(Item.get(Item.STONE_SWORD, 0, 1), ProtocolInfo.v0_16_0);
        expected016.putByte((byte) 1);
        expected016.putByte((byte) 2);
        expected016.putByte((byte) 119);

        BinaryStream expected100 = new BinaryStream();
        expected100.putUnsignedVarLong(7L);
        expected100.putSlot(Item.get(Item.STONE_SWORD, 0, 1), ProtocolInfo.v1_0_0_0);
        expected100.putByte((byte) 1);
        expected100.putByte((byte) 2);
        expected100.putByte((byte) 119);

        MobEquipmentPacket packet110 = new MobEquipmentPacket();
        packet110.protocol = ProtocolInfo.v1_1_0;
        packet110.eid = 7L;
        packet110.item = Item.get(Item.STONE_SWORD, 0, 1);
        packet110.slot = 1;
        packet110.selectedSlot = 2;
        packet110.windowId = 119;
        packet110.encode();

        BinaryStream expected110 = new BinaryStream();
        expected110.putUnsignedVarLong(7L);
        expected110.putSlot(Item.get(Item.STONE_SWORD, 0, 1), ProtocolInfo.v1_1_0);
        expected110.putByte((byte) 1);
        expected110.putByte((byte) 2);
        expected110.putByte((byte) 119);

        assertAll(
                () -> assertArrayEquals(expected016.getBuffer(), Arrays.copyOfRange(packet016.getBuffer(), 1, packet016.getBuffer().length)),
                () -> assertArrayEquals(expected100.getBuffer(), Arrays.copyOfRange(packet100.getBuffer(), 1, packet100.getBuffer().length)),
                () -> assertArrayEquals(expected110.getBuffer(), Arrays.copyOfRange(packet110.getBuffer(), 1, packet110.getBuffer().length))
        );
    }

    @Test
    @DisplayName("MovePlayer 100 与 110 不应附带 ridingEid 且 eid 为无符号 VarLong")
    void movePlayerShouldUseGenisysPro110Layout() {
        MovePlayerPacket packet100 = new MovePlayerPacket();
        packet100.protocol = ProtocolInfo.v1_0_0_0;
        packet100.eid = 11L;
        packet100.x = 1.25f;
        packet100.y = 64.0f;
        packet100.z = -2.5f;
        packet100.pitch = 12.5f;
        packet100.headYaw = 34.5f;
        packet100.yaw = 56.5f;
        packet100.mode = MovePlayerPacket.MODE_NORMAL;
        packet100.onGround = true;
        packet100.ridingEid = 99L;
        packet100.encode();

        BinaryStream expected100 = new BinaryStream();
        expected100.putUnsignedVarLong(11L);
        expected100.putVector3f(1.25f, 64.0f, -2.5f);
        expected100.putLFloat(12.5f);
        expected100.putLFloat(56.5f);
        expected100.putLFloat(34.5f);
        expected100.putByte(MovePlayerPacket.MODE_NORMAL);
        expected100.putBoolean(true);

        MovePlayerPacket packet110 = new MovePlayerPacket();
        packet110.protocol = ProtocolInfo.v1_1_0;
        packet110.eid = 11L;
        packet110.x = 1.25f;
        packet110.y = 64.0f;
        packet110.z = -2.5f;
        packet110.pitch = 12.5f;
        packet110.headYaw = 34.5f;
        packet110.yaw = 56.5f;
        packet110.mode = MovePlayerPacket.MODE_NORMAL;
        packet110.onGround = true;
        packet110.ridingEid = 99L;
        packet110.encode();

        BinaryStream expected110 = new BinaryStream();
        expected110.putUnsignedVarLong(11L);
        expected110.putVector3f(1.25f, 64.0f, -2.5f);
        expected110.putLFloat(12.5f);
        expected110.putLFloat(56.5f);
        expected110.putLFloat(34.5f);
        expected110.putByte(MovePlayerPacket.MODE_NORMAL);
        expected110.putBoolean(true);

        assertAll(
                () -> assertArrayEquals(expected100.getBuffer(), Arrays.copyOfRange(packet100.getBuffer(), 1, packet100.getBuffer().length)),
                () -> assertArrayEquals(expected110.getBuffer(), Arrays.copyOfRange(packet110.getBuffer(), 1, packet110.getBuffer().length))
        );
    }

    @Test
    @DisplayName("MovePlayer 111 应附带 ridingEid，112/113 rotation 模式应附带两个 LInt")
    void movePlayerShouldIncludeRidingAndTeleportFieldsOn111To113() {
        MovePlayerPacket packet111 = new MovePlayerPacket();
        packet111.protocol = ProtocolInfo.v1_1_1;
        packet111.eid = 11L;
        packet111.x = 1.25f;
        packet111.y = 64.0f;
        packet111.z = -2.5f;
        packet111.pitch = 12.5f;
        packet111.yaw = 56.5f;
        packet111.headYaw = 34.5f;
        packet111.mode = MovePlayerPacket.MODE_ROTATION;
        packet111.onGround = true;
        packet111.ridingEid = 99L;
        packet111.encode();

        BinaryStream expected111 = new BinaryStream();
        expected111.putUnsignedVarLong(11L);
        expected111.putVector3f(1.25f, 64.0f, -2.5f);
        expected111.putLFloat(12.5f);
        expected111.putLFloat(56.5f);
        expected111.putLFloat(34.5f);
        expected111.putByte(MovePlayerPacket.MODE_ROTATION);
        expected111.putBoolean(true);
        expected111.putUnsignedVarLong(99L);

        assertArrayEquals(expected111.getBuffer(), Arrays.copyOfRange(packet111.getBuffer(), 1, packet111.getBuffer().length));

        for (int protocol : new int[]{ProtocolInfo.v1_1_2, ProtocolInfo.v1_1_3}) {
            MovePlayerPacket packet = new MovePlayerPacket();
            packet.protocol = protocol;
            packet.eid = 11L;
            packet.x = 1.25f;
            packet.y = 64.0f;
            packet.z = -2.5f;
            packet.pitch = 12.5f;
            packet.yaw = 56.5f;
            packet.headYaw = 34.5f;
            packet.mode = MovePlayerPacket.MODE_ROTATION;
            packet.onGround = true;
            packet.ridingEid = 99L;
            packet.teleportX = 1234;
            packet.teleportY = -5678;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putUnsignedVarLong(11L);
            expected.putVector3f(1.25f, 64.0f, -2.5f);
            expected.putLFloat(12.5f);
            expected.putLFloat(56.5f);
            expected.putLFloat(34.5f);
            expected.putByte(MovePlayerPacket.MODE_ROTATION);
            expected.putBoolean(true);
            expected.putUnsignedVarLong(99L);
            expected.putLInt(1234);
            expected.putLInt(-5678);

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("MovePlayer 应按 1.1.0 的 rotation 布局解码而不读取额外 teleport 整数")
    void movePlayerShouldDecodeRotationLayoutOn110() {
        BinaryStream input = new BinaryStream();
        input.putUnsignedVarLong(21L);
        input.putVector3f(1.25f, 64.0f, -2.5f);
        input.putLFloat(12.5f);
        input.putLFloat(56.5f);
        input.putLFloat(34.5f);
        input.putByte(MovePlayerPacket.MODE_ROTATION);
        input.putBoolean(true);

        MovePlayerPacket packet = new MovePlayerPacket();
        packet.protocol = ProtocolInfo.v1_1_0;
        packet.setBuffer(input.getBuffer(), 0);
        packet.decode();

        assertAll(
                () -> assertEquals(21L, packet.eid),
                () -> assertEquals(1.25f, packet.x, 0.0001f),
                () -> assertEquals(64.0f, packet.y, 0.0001f),
                () -> assertEquals(-2.5f, packet.z, 0.0001f),
                () -> assertEquals(12.5f, packet.pitch, 0.0001f),
                () -> assertEquals(56.5f, packet.yaw, 0.0001f),
                () -> assertEquals(34.5f, packet.headYaw, 0.0001f),
                () -> assertEquals(MovePlayerPacket.MODE_ROTATION, packet.mode),
                () -> assertTrue(packet.onGround),
                () -> assertEquals(0L, packet.ridingEid)
        );
    }

    @Test
    @DisplayName("MovePlayer 111/112/113 应解码 ridingEid 与 rotation teleport 整数")
    void movePlayerShouldDecodeRidingAndTeleportFieldsOn111To113() {
        BinaryStream input = new BinaryStream();
        input.putUnsignedVarLong(21L);
        input.putVector3f(1.25f, 64.0f, -2.5f);
        input.putLFloat(12.5f);
        input.putLFloat(56.5f);
        input.putLFloat(34.5f);
        input.putByte(MovePlayerPacket.MODE_ROTATION);
        input.putBoolean(true);
        input.putUnsignedVarLong(77L);

        MovePlayerPacket packet111 = new MovePlayerPacket();
        packet111.protocol = ProtocolInfo.v1_1_1;
        packet111.setBuffer(input.getBuffer(), 0);
        packet111.decode();
        assertAll(
                () -> assertEquals(21L, packet111.eid),
                () -> assertEquals(77L, packet111.ridingEid),
                () -> assertEquals(0, packet111.teleportX),
                () -> assertEquals(0, packet111.teleportY)
        );

        BinaryStream input112 = new BinaryStream();
        input112.putUnsignedVarLong(21L);
        input112.putVector3f(1.25f, 64.0f, -2.5f);
        input112.putLFloat(12.5f);
        input112.putLFloat(56.5f);
        input112.putLFloat(34.5f);
        input112.putByte(MovePlayerPacket.MODE_ROTATION);
        input112.putBoolean(true);
        input112.putUnsignedVarLong(77L);
        input112.putLInt(1234);
        input112.putLInt(-5678);

        for (int protocol : new int[]{ProtocolInfo.v1_1_2, ProtocolInfo.v1_1_3}) {
            MovePlayerPacket packet = new MovePlayerPacket();
            packet.protocol = protocol;
            packet.setBuffer(input112.getBuffer(), 0);
            packet.decode();
            assertAll("protocol=" + protocol,
                    () -> assertEquals(77L, packet.ridingEid),
                    () -> assertEquals(1234, packet.teleportX),
                    () -> assertEquals(-5678, packet.teleportY)
            );
        }
    }

    @Test
    @DisplayName("MoveEntity 100/110/111/113 应使用无符号 eid 与 pitch/headYaw/yaw 布局")
    void moveEntityShouldUseGenisysPro110Layout() {
        MoveEntityPacket packet100 = new MoveEntityPacket();
        packet100.protocol = ProtocolInfo.v1_0_0_0;
        packet100.eid = 11L;
        packet100.x = 1.25f;
        packet100.y = 64.0f;
        packet100.z = -2.5f;
        packet100.pitch = 12.5f;
        packet100.yaw = 56.5f;
        packet100.headYaw = 34.5f;
        packet100.encode();

        BinaryStream expected100 = new BinaryStream();
        expected100.putUnsignedVarLong(11L);
        expected100.putVector3f(1.25f, 64.0f, -2.5f);
        expected100.putByte((byte) (12.5f / (360f / 256f)));
        expected100.putByte((byte) (34.5f / (360f / 256f)));
        expected100.putByte((byte) (56.5f / (360f / 256f)));

        MoveEntityPacket packet110 = new MoveEntityPacket();
        packet110.protocol = ProtocolInfo.v1_1_0;
        packet110.eid = 11L;
        packet110.x = 1.25f;
        packet110.y = 64.0f;
        packet110.z = -2.5f;
        packet110.pitch = 12.5f;
        packet110.yaw = 56.5f;
        packet110.headYaw = 34.5f;
        packet110.flags = 0;
        packet110.encode();

        BinaryStream expected110 = new BinaryStream();
        expected110.putUnsignedVarLong(11L);
        expected110.putVector3f(1.25f, 64.0f, -2.5f);
        expected110.putByte((byte) (12.5f / (360f / 256f)));
        expected110.putByte((byte) (34.5f / (360f / 256f)));
        expected110.putByte((byte) (56.5f / (360f / 256f)));
        expected110.putByte((byte) 0);

        assertAll(
                () -> assertArrayEquals(expected100.getBuffer(), Arrays.copyOfRange(packet100.getBuffer(), 1, packet100.getBuffer().length)),
                () -> assertArrayEquals(expected110.getBuffer(), Arrays.copyOfRange(packet110.getBuffer(), 1, packet110.getBuffer().length))
        );

        for (int protocol : new int[]{ProtocolInfo.v1_1_1, ProtocolInfo.v1_1_3}) {
            MoveEntityPacket packet = new MoveEntityPacket();
            packet.protocol = protocol;
            packet.eid = 11L;
            packet.x = 1.25f;
            packet.y = 64.0f;
            packet.z = -2.5f;
            packet.pitch = 12.5f;
            packet.yaw = 56.5f;
            packet.headYaw = 34.5f;
            packet.flags = 5;
            packet.secondFlags = true;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putUnsignedVarLong(11L);
            expected.putVector3f(1.25f, 64.0f, -2.5f);
            expected.putByte((byte) (12.5f / (360f / 256f)));
            expected.putByte((byte) (34.5f / (360f / 256f)));
            expected.putByte((byte) (56.5f / (360f / 256f)));
            expected.putByte((byte) 5);
            expected.putBoolean(true);

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("1.0.9 anvil 区块 payload 应匹配 GenisysPro 布局")
    void anvilChunkPayloadShouldMatchGenisysPro109Layout() {
        Chunk chunk = Chunk.getEmptyChunk(0, 0);
        chunk.setBlockId(1, 2, 3, Item.STONE);
        chunk.setHeightMap(1, 3, 7);

        byte[] payload = Anvil.serializeNetworkChunkPayload(chunk, new byte[0]);

        BinaryStream expected = new BinaryStream();
        expected.putByte((byte) 1);
        expected.putByte((byte) 0);
        expected.put(chunk.getSections()[0].getBytes());
        for (int height : chunk.getHeightMapArray()) {
            expected.putLShort(height);
        }
        expected.put(chunk.getBiomeIdArray());
        expected.putByte((byte) 0);
        expected.putVarInt(0);

        assertArrayEquals(expected.getBuffer(), payload);
    }

    @Test
    @DisplayName("1.1.0 正常移动不应因为 forceMovement 残留被直接回弹")
    void movePlayerShouldNotReset110WhenForceMovementIsStale() throws Exception {
        TestPlayer player = newTestPlayer(ProtocolInfo.v1_1_0);
        player.x = 0;
        player.y = 64;
        player.z = 0;
        player.yaw = 0;
        player.pitch = 0;
        player.spawned = true;
        player.setHealthDirect(20);
        player.setForceMovement(new Vector3(0, 64, 0));

        MovePlayerPacket packet = new MovePlayerPacket();
        packet.protocol = ProtocolInfo.v1_1_0;
        packet.x = 0.4f;
        packet.y = 64f + player.getEyeHeight();
        packet.z = 0;
        packet.yaw = 15;
        packet.pitch = 5;
        packet.headYaw = 15;
        packet.mode = MovePlayerPacket.MODE_NORMAL;
        packet.onGround = true;

        player.handleDataPacket(packet);

        assertAll(
                () -> assertEquals(0, player.resetCount),
                () -> assertEquals(15f, player.yaw),
                () -> assertEquals(5f, player.pitch),
                () -> assertEquals(0.4, player.getNewPosition().x, 0.000001),
                () -> assertEquals(64, player.getNewPosition().y, 0.000001),
                () -> assertEquals(0, player.getNewPosition().z, 0.000001),
                () -> assertEquals(null, player.getForceMovement())
        );
    }

    @Test
    @DisplayName("Player.updateMovement 不应再为 1.1.0 玩家补发 MovePlayer 广播")
    void playerUpdateMovementShouldNotBroadcastMovePlayer() throws Exception {
        TestPlayer player = newTestPlayer(ProtocolInfo.v1_1_0);
        player.x = 10;
        player.y = 64;
        player.z = -4;
        player.yaw = 30;
        player.pitch = 10;
        player.lastX = 0;
        player.lastY = 64;
        player.lastZ = -4;
        player.lastYaw = 0;
        player.lastPitch = 0;

        player.invokeUpdateMovement();

        assertEquals(0, player.addMovementCount);
    }

    @Test
    @DisplayName("AdventureSettings 110 不编码 isFlying bit9，111 编码 bit9，110+ 编码 muted")
    void adventureSettingsShouldOnlyEncodeMutedFlagOn110() {
        AdventureSettingsPacket packet100 = new AdventureSettingsPacket();
        packet100.protocol = ProtocolInfo.v1_0_0_0;
        packet100.worldImmutable = true;
        packet100.autoJump = true;
        packet100.muted = true;
        packet100.isFlying = true;
        packet100.userPermission = 1;
        packet100.encode();

        BinaryStream expected100 = new BinaryStream();
        expected100.putUnsignedVarInt((1 << 0) | (1 << 5));
        expected100.putUnsignedVarInt(1);

        AdventureSettingsPacket packet110 = new AdventureSettingsPacket();
        packet110.protocol = ProtocolInfo.v1_1_0;
        packet110.worldImmutable = true;
        packet110.autoJump = true;
        packet110.muted = true;
        packet110.isFlying = true;
        packet110.userPermission = 1;
        packet110.encode();

        BinaryStream expected110 = new BinaryStream();
        expected110.putUnsignedVarInt((1 << 0) | (1 << 5) | (1 << 10));
        expected110.putUnsignedVarInt(1);

        AdventureSettingsPacket packet111 = new AdventureSettingsPacket();
        packet111.protocol = ProtocolInfo.v1_1_1;
        packet111.worldImmutable = true;
        packet111.autoJump = true;
        packet111.muted = true;
        packet111.isFlying = true;
        packet111.userPermission = 1;
        packet111.encode();

        BinaryStream expected111 = new BinaryStream();
        expected111.putUnsignedVarInt((1 << 0) | (1 << 5) | (1 << 9) | (1 << 10));
        expected111.putUnsignedVarInt(1);

        AdventureSettingsPacket decoded110 = new AdventureSettingsPacket();
        decoded110.protocol = ProtocolInfo.v1_1_0;
        decoded110.setBuffer(expected110.getBuffer(), 0);
        decoded110.decode();

        AdventureSettingsPacket decoded111 = new AdventureSettingsPacket();
        decoded111.protocol = ProtocolInfo.v1_1_1;
        decoded111.setBuffer(expected111.getBuffer(), 0);
        decoded111.decode();

        assertAll(
                () -> assertArrayEquals(expected100.getBuffer(), Arrays.copyOfRange(packet100.getBuffer(), 1, packet100.getBuffer().length)),
                () -> assertArrayEquals(expected110.getBuffer(), Arrays.copyOfRange(packet110.getBuffer(), 1, packet110.getBuffer().length)),
                () -> assertArrayEquals(expected111.getBuffer(), Arrays.copyOfRange(packet111.getBuffer(), 1, packet111.getBuffer().length)),
                () -> assertFalse(decoded110.isFlying),
                () -> assertTrue(decoded110.muted),
                () -> assertTrue(decoded111.isFlying),
                () -> assertTrue(decoded111.muted)
        );
    }

    @Test
    @DisplayName("TextPacket 应在 1.0.0 与 1.1.0 的 whisper 中包含 source")
    void textPacketWhisperShouldIncludeSourceOn100And110() {
        TextPacket packet100 = new TextPacket();
        packet100.protocol = ProtocolInfo.v1_0_0_0;
        packet100.type = TextPacket.TYPE_WHISPER;
        packet100.source = "Alice";
        packet100.message = "Hello";
        packet100.encode();

        BinaryStream expected = new BinaryStream();
        expected.putByte(TextPacket.TYPE_WHISPER);
        expected.putString("Alice");
        expected.putString("Hello");

        TextPacket packet110 = new TextPacket();
        packet110.protocol = ProtocolInfo.v1_1_0;
        packet110.type = TextPacket.TYPE_WHISPER;
        packet110.source = "Alice";
        packet110.message = "Hello";
        packet110.encode();

        assertAll(
                () -> assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet100.getBuffer(), 1, packet100.getBuffer().length)),
                () -> assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet110.getBuffer(), 1, packet110.getBuffer().length))
        );
    }

    @Test
    @DisplayName("0.16.0 的 whisper 应包含 source")
    void textPacketWhisperShouldIncludeSourceOn0160() {
        TextPacket packet = new TextPacket();
        packet.protocol = ProtocolInfo.v0_16_0;
        packet.type = TextPacket.TYPE_WHISPER;
        packet.source = "Alice";
        packet.message = "Hello";
        packet.encode();

        BinaryStream expected = new BinaryStream();
        expected.putByte(TextPacket.TYPE_WHISPER);
        expected.putString("Alice");
        expected.putString("Hello");

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length));
    }

    @Test
    @DisplayName("TextPacket announcement 在 92+ 不降级并包含 source，91 及以下降级")
    void textPacketAnnouncementShouldNotDowngradeOn92AndAbove() {
        for (int protocol : new int[]{ProtocolInfo.v1_0_0_0, ProtocolInfo.v1_0_0, ProtocolInfo.v1_0_7, ProtocolInfo.v1_1_0, ProtocolInfo.v1_1_3}) {
            TextPacket packet = new TextPacket();
            packet.protocol = protocol;
            packet.type = TextPacket.TYPE_ANNOUNCEMENT;
            packet.source = "Server";
            packet.message = "Notice";
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putByte(TextPacket.TYPE_ANNOUNCEMENT);
            expected.putString("Server");
            expected.putString("Notice");

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }

        TextPacket packet91 = new TextPacket();
        packet91.protocol = ProtocolInfo.v0_16_0;
        packet91.type = TextPacket.TYPE_ANNOUNCEMENT;
        packet91.source = "Server";
        packet91.message = "Notice";
        packet91.encode();

        BinaryStream expected91 = new BinaryStream();
        expected91.putByte(TextPacket.TYPE_SYSTEM);
        expected91.putString("Notice");

        assertArrayEquals(expected91.getBuffer(), Arrays.copyOfRange(packet91.getBuffer(), 1, packet91.getBuffer().length));

        TextPacket packet84 = new TextPacket();
        packet84.protocol = ProtocolInfo.v0_15_10;
        packet84.type = TextPacket.TYPE_WHISPER;
        packet84.source = "Alice";
        packet84.message = "Hello";
        packet84.encode();

        BinaryStream expected84 = new BinaryStream();
        expected84.putByte(TextPacket.TYPE_SYSTEM);
        expected84.putShort(5);
        expected84.put("Hello".getBytes(StandardCharsets.UTF_8));

        assertArrayEquals(expected84.getBuffer(), Arrays.copyOfRange(packet84.getBuffer(), 1, packet84.getBuffer().length));
    }

    @Test
    @DisplayName("TextPacket 旧协议收到超限 type 应直接返回")
    void textPacketShouldStopEarlyForUnsupportedTypeOnLegacyProtocol() {
        BinaryStream input84 = new BinaryStream();
        input84.putByte(TextPacket.TYPE_WHISPER);

        TextPacket packet84 = new TextPacket();
        packet84.protocol = ProtocolInfo.v0_15_10;
        packet84.setBuffer(input84.getBuffer(), 0);
        packet84.decode();

        BinaryStream input91 = new BinaryStream();
        input91.putByte(TextPacket.TYPE_ANNOUNCEMENT);

        TextPacket packet91 = new TextPacket();
        packet91.protocol = ProtocolInfo.v0_16_0;
        packet91.setBuffer(input91.getBuffer(), 0);
        packet91.decode();

        assertAll(
                () -> assertEquals(1, packet84.getOffset()),
                () -> assertEquals(TextPacket.TYPE_WHISPER, packet84.type),
                () -> assertEquals(1, packet91.getOffset()),
                () -> assertEquals(TextPacket.TYPE_ANNOUNCEMENT, packet91.type)
        );
    }

    private static void putModernAddEntityExpected(BinaryStream expected, int protocol, Attribute health, EntityMetadata metadata) {
        expected.putVarLong(55L);
        expected.putUnsignedVarLong(66L);
        expected.putUnsignedVarInt(12);
        expected.putVector3f(1.5f, 64.0f, -2.25f);
        expected.putVector3f(0.1f, 0.2f, 0.3f);
        expected.putLFloat(45f);
        expected.putLFloat(90f);
        expected.putUnsignedVarInt(1);
        expected.putString(health.getName());
        expected.putLFloat(health.getMinValue());
        expected.putLFloat(health.getValue());
        expected.putLFloat(health.getMaxValue());
        expected.put(Binary.writeMetadata(protocol, metadata));
        expected.putUnsignedVarInt(0);
    }

    @Test
    @DisplayName("AddEntity 应在 1.0.0、1.1.0 与 0.16.0 使用无符号 runtime 与原始角度")
    void addEntityShouldUseLegacyAttributeLayoutOn100And110() {
        Attribute.init();
        Attribute health = Attribute.getAttribute(Attribute.MAX_HEALTH).setValue(18f);
        EntityMetadata metadata = new EntityMetadata().putLong(Entity.DATA_FLAGS, 1L << Entity.DATA_FLAG_SPRINTING);

        for (int protocol : new int[]{ProtocolInfo.v0_16_0, ProtocolInfo.v1_0_0_0, ProtocolInfo.v1_1_0, ProtocolInfo.v1_1_3}) {
            AddEntityPacket packet = new AddEntityPacket();
            packet.protocol = protocol;
            packet.entityUniqueId = 55L;
            packet.entityRuntimeId = 66L;
            packet.type = 12;
            packet.x = 1.5f;
            packet.y = 64.0f;
            packet.z = -2.25f;
            packet.speedX = 0.1f;
            packet.speedY = 0.2f;
            packet.speedZ = 0.3f;
            packet.pitch = 45f;
            packet.yaw = 90f;
            packet.attributes = new Attribute[]{health};
            packet.metadata = metadata;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            putModernAddEntityExpected(expected, protocol, health, metadata);

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("AddEntity 81/82/84 应先 pitch 后 yaw 并写 BE 属性列表")
    void addEntityShouldEncodeLegacyAnglesAndAttributeListOn81To84() {
        Attribute.init();
        Attribute health = Attribute.getAttribute(Attribute.MAX_HEALTH).setValue(18f);
        EntityMetadata metadata = new EntityMetadata().putLong(Entity.DATA_FLAGS, 1L << Entity.DATA_FLAG_SPRINTING);

        for (int protocol : new int[]{ProtocolInfo.v0_15_0, ProtocolInfo.v0_15_4, ProtocolInfo.v0_15_10}) {
            AddEntityPacket packet = new AddEntityPacket();
            packet.protocol = protocol;
            packet.entityRuntimeId = 777L;
            packet.type = 12;
            packet.x = 1.5f;
            packet.y = 64.0f;
            packet.z = -2.25f;
            packet.speedX = 0.1f;
            packet.speedY = 0.2f;
            packet.speedZ = 0.3f;
            packet.pitch = 45f;
            packet.yaw = 90f;
            packet.attributes = new Attribute[]{health};
            packet.metadata = metadata;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putLong(777L);
            expected.putInt(12);
            expected.putFloat(1.5f);
            expected.putFloat(64.0f);
            expected.putFloat(-2.25f);
            expected.putFloat(0.1f);
            expected.putFloat(0.2f);
            expected.putFloat(0.3f);
            expected.putFloat(45f);
            expected.putFloat(90f);
            expected.putInt(1);
            byte[] name = health.getName().getBytes(StandardCharsets.UTF_8);
            expected.putShort(name.length);
            expected.put(name);
            expected.putFloat(health.getMinValue());
            expected.putFloat(health.getValue());
            expected.putFloat(health.getMaxValue());
            expected.put(Binary.writeMetadata(protocol, metadata));
            expected.putShort(0);

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("AddEntity 91 应写无符号属性数量与 name/min/current/max")
    void addEntityShouldEncodeAttributeListOn91() {
        Attribute.init();
        Attribute health = Attribute.getAttribute(Attribute.MAX_HEALTH).setValue(18f);
        EntityMetadata metadata = new EntityMetadata().putLong(Entity.DATA_FLAGS, 1L << Entity.DATA_FLAG_SPRINTING);

        AddEntityPacket packet = new AddEntityPacket();
        packet.protocol = ProtocolInfo.v0_16_0;
        packet.entityUniqueId = 55L;
        packet.entityRuntimeId = 66L;
        packet.type = 12;
        packet.x = 1.5f;
        packet.y = 64.0f;
        packet.z = -2.25f;
        packet.speedX = 0.1f;
        packet.speedY = 0.2f;
        packet.speedZ = 0.3f;
        packet.pitch = 45f;
        packet.yaw = 90f;
        packet.attributes = new Attribute[]{health};
        packet.metadata = metadata;
        packet.encode();

        BinaryStream expected = new BinaryStream();
        putModernAddEntityExpected(expected, ProtocolInfo.v0_16_0, health, metadata);

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length));
    }

    @Test
    @DisplayName("AddItemEntity 110/108 不应追加元数据，111 应追加")
    void addItemEntityShouldNotAppendMetadataOn110() {
        EntityMetadata metadata = new EntityMetadata().putLong(Entity.DATA_FLAGS, 1L << Entity.DATA_FLAG_SPRINTING);
        for (int protocol : new int[]{ProtocolInfo.v1_0_8, ProtocolInfo.v1_1_0}) {
            AddItemEntityPacket packet = new AddItemEntityPacket();
            packet.protocol = protocol;
            packet.entityUniqueId = 77L;
            packet.entityRuntimeId = 88L;
            packet.item = Item.get(Item.STONE, 0, 1);
            packet.x = 1.25f;
            packet.y = 64.5f;
            packet.z = -3.75f;
            packet.speedX = 0.1f;
            packet.speedY = 0.2f;
            packet.speedZ = 0.3f;
            packet.metadata = metadata;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putVarLong(77L);
            expected.putUnsignedVarLong(88L);
            expected.putSlot(Item.get(Item.STONE, 0, 1), protocol);
            expected.putVector3f(1.25f, 64.5f, -3.75f);
            expected.putVector3f(0.1f, 0.2f, 0.3f);

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }

        for (int protocol : new int[]{ProtocolInfo.v1_1_1, ProtocolInfo.v1_1_3}) {
            AddItemEntityPacket packet = new AddItemEntityPacket();
            packet.protocol = protocol;
            packet.entityUniqueId = 77L;
            packet.entityRuntimeId = 88L;
            packet.item = Item.get(Item.STONE, 0, 1);
            packet.x = 1.25f;
            packet.y = 64.5f;
            packet.z = -3.75f;
            packet.speedX = 0.1f;
            packet.speedY = 0.2f;
            packet.speedZ = 0.3f;
            packet.metadata = metadata;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putVarLong(77L);
            expected.putUnsignedVarLong(88L);
            expected.putSlot(Item.get(Item.STONE, 0, 1), protocol);
            expected.putVector3f(1.25f, 64.5f, -3.75f);
            expected.putVector3f(0.1f, 0.2f, 0.3f);
            expected.put(Binary.writeMetadata(protocol, metadata));

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("SetSpawnPosition 应在 1.0.0 与 1.1.0 使用 VarInt")
    void setSpawnPositionShouldUseSignedVarIntOn100And110() {
        SetSpawnPositionPacket packet100 = new SetSpawnPositionPacket();
        packet100.protocol = ProtocolInfo.v1_0_0_0;
        packet100.spawnType = -1;
        packet100.x = 10;
        packet100.y = 64;
        packet100.z = -8;
        packet100.spawnForced = true;
        packet100.encode();

        BinaryStream expected = new BinaryStream();
        expected.putVarInt(-1);
        expected.putBlockCoords(10, 64, -8);
        expected.putBoolean(true);

        SetSpawnPositionPacket packet110 = new SetSpawnPositionPacket();
        packet110.protocol = ProtocolInfo.v1_1_0;
        packet110.spawnType = -1;
        packet110.x = 10;
        packet110.y = 64;
        packet110.z = -8;
        packet110.spawnForced = true;
        packet110.encode();

        assertAll(
                () -> assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet100.getBuffer(), 1, packet100.getBuffer().length)),
                () -> assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet110.getBuffer(), 1, packet110.getBuffer().length))
        );
    }

    @Test
    @DisplayName("InventoryAction 应在 0.16+ 附带附魔字段且按协议写槽位")
    void inventoryActionShouldIncludeEnchantFieldsFrom100() {
        for (int protocol : new int[]{ProtocolInfo.v0_16_0, ProtocolInfo.v1_0_0_0, ProtocolInfo.v1_0_0,
                ProtocolInfo.v1_0_7, ProtocolInfo.v1_0_8, ProtocolInfo.v1_1_0, ProtocolInfo.v1_1_3}) {
            InventoryActionPacket packet = new InventoryActionPacket();
            packet.protocol = protocol;
            packet.actionId = 2;
            packet.item = Item.get(Item.BOOK, 0, 1);
            packet.enchantmentId = 5;
            packet.enchantmentLevel = 3;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putUnsignedVarInt(2);
            expected.putSlot(Item.get(Item.BOOK, 0, 1), protocol);
            expected.putVarInt(5);
            expected.putVarInt(3);

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("AddPlayer 应在 1.1.0 使用 LE UUID、无符号 runtime 与 pitch/yaw/headYaw")
    void addPlayerShouldUseDistinctHeadYawOn110() {
        UUID uuid = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");

        for (int protocol : new int[]{ProtocolInfo.v0_16_0, ProtocolInfo.v1_0_0_0, ProtocolInfo.v1_1_0}) {
            AddPlayerPacket packet = new AddPlayerPacket();
            packet.protocol = protocol;
            packet.uuid = uuid;
            packet.username = "Retro";
            packet.entityUniqueId = 10L;
            packet.entityRuntimeId = 11L;
            packet.x = 1.25f;
            packet.y = 64.5f;
            packet.z = -3.75f;
            packet.speedX = 0.1f;
            packet.speedY = 0.2f;
            packet.speedZ = 0.3f;
            packet.pitch = 15f;
            packet.headYaw = 25f;
            packet.yaw = 35f;
            packet.item = Item.get(Item.STONE_SWORD, 0, 1);
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putUUID(uuid, protocol);
            expected.putString("Retro");
            expected.putVarLong(10L);
            expected.putUnsignedVarLong(11L);
            expected.putVector3f(1.25f, 64.5f, -3.75f);
            expected.putVector3f(0.1f, 0.2f, 0.3f);
            expected.putLFloat(15f);
            expected.putLFloat(35f);
            expected.putLFloat(25f);
            expected.putSlot(Item.get(Item.STONE_SWORD, 0, 1), protocol);
            expected.put(Binary.writeMetadata(protocol, new EntityMetadata()));

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }
    }

    @Test
    void animateSwingShouldEncodeAcrossSupportedProtocols() {
        for (int protocol : ProtocolInfo.SUPPORTED_PROTOCOLS) {
            AnimatePacket packet = new AnimatePacket();
            packet.protocol = protocol;
            packet.action = 1;
            packet.eid = 7L;
            packet.encode();

            byte[] expected = protocol < ProtocolInfo.v0_16_0
                    ? new byte[]{1, 0, 0, 0, 0, 0, 0, 0, 7}
                    : new byte[]{2, 7};
            assertArrayEquals(expected, Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }
    }

    @Test
    void animateSwingShouldDecodeAcrossSupportedProtocols() {
        for (int protocol : ProtocolInfo.SUPPORTED_PROTOCOLS) {
            byte[] payload = protocol < ProtocolInfo.v0_16_0
                    ? new byte[]{1, 0, 0, 0, 0, 0, 0, 0, 7}
                    : new byte[]{2, 7};
            AnimatePacket packet = new AnimatePacket();
            packet.protocol = protocol;
            packet.setBuffer(payload, 0);
            packet.decode();

            assertAll("protocol=" + protocol,
                    () -> assertEquals(1, packet.action),
                    () -> assertEquals(7L, packet.eid),
                    () -> assertEquals(payload.length, packet.getOffset())
            );
        }
    }

    @Test
    @DisplayName("Animate 应对所有协议在 action 高位开启时附带 float")
    void animateShouldIncludeFloatForHighBitActionAcrossProtocols() {
        int[] protocols = {34, 84, 91, 92, 100, 107, 108, 110, 113};
        for (int protocol : protocols) {
            AnimatePacket packet = new AnimatePacket();
            packet.protocol = protocol;
            packet.action = 0x80;
            packet.eid = 7L;
            packet.unknown = 1.25f;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            if (protocol < ProtocolInfo.v0_16_0) {
                expected.putByte((byte) 0x80);
                expected.putLong(7L);
                expected.putFloat(1.25f);
            } else {
                expected.putVarInt(0x80);
                expected.putUnsignedVarLong(7L);
                expected.putLFloat(1.25f);
            }
            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "encode protocol=" + protocol);

            AnimatePacket decoded = new AnimatePacket();
            decoded.protocol = protocol;
            decoded.setBuffer(expected.getBuffer(), 0);
            decoded.decode();

            assertAll("decode protocol=" + protocol,
                    () -> assertEquals(0x80, decoded.action),
                    () -> assertEquals(7L, decoded.eid),
                    () -> assertEquals(1.25f, decoded.unknown, 0.0001f),
                    () -> assertEquals(expected.getBuffer().length, decoded.getOffset())
            );
        }

        for (int protocol : protocols) {
            AnimatePacket packet = new AnimatePacket();
            packet.protocol = protocol;
            packet.action = 0x01;
            packet.eid = 7L;
            packet.unknown = 1.25f;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            if (protocol < ProtocolInfo.v0_16_0) {
                expected.putByte((byte) 0x01);
                expected.putLong(7L);
            } else {
                expected.putVarInt(0x01);
                expected.putUnsignedVarLong(7L);
            }
            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "no float protocol=" + protocol);
        }
    }

    @Test
    @DisplayName("Disconnect 在 0.16+ 隐藏界面模式下仅写 bool")
    void disconnectShouldOmitMessageWhenHiddenOn110() {
        for (int protocol : new int[]{ProtocolInfo.v1_0_0_0, ProtocolInfo.v1_0_7, ProtocolInfo.v1_1_0}) {
            DisconnectPacket packet = new DisconnectPacket();
            packet.protocol = protocol;
            packet.hideDisconnectionScreen = true;
            packet.message = "Hidden";
            packet.encode();

            assertArrayEquals(new byte[]{1}, Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }

        DisconnectPacket visible = new DisconnectPacket();
        visible.protocol = ProtocolInfo.v1_0_7;
        visible.hideDisconnectionScreen = false;
        visible.message = "Bye";
        visible.encode();

        BinaryStream expected = new BinaryStream();
        expected.putBoolean(false);
        expected.putString("Bye");

        assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(visible.getBuffer(), 1, visible.getBuffer().length));
    }

    @Test
    @DisplayName("LevelSoundEvent 应按 1.0.0 与 1.1.0 映射声音编号")
    void levelSoundEventShouldUseModernIdsFrom110() {
        LevelSoundEventPacket packet100 = new LevelSoundEventPacket();
        packet100.protocol = ProtocolInfo.v1_0_0_0;
        packet100.sound = LevelSoundEventPacket.SOUND_SHULKERBOX_OPEN;
        packet100.x = 1.5f;
        packet100.y = 64f;
        packet100.z = -2.5f;
        packet100.extraData = 7;
        packet100.pitch = 2;
        packet100.unknownBool = true;
        packet100.disableRelativeVolume = false;
        packet100.encode();

        BinaryStream expected100 = new BinaryStream();
        expected100.putByte((byte) 90);
        expected100.putVector3f(1.5f, 64f, -2.5f);
        expected100.putVarInt(7);
        expected100.putVarInt(2);
        expected100.putBoolean(true);
        expected100.putBoolean(false);

        LevelSoundEventPacket packet110 = new LevelSoundEventPacket();
        packet110.protocol = ProtocolInfo.v1_1_0;
        packet110.sound = LevelSoundEventPacket.SOUND_SHULKERBOX_OPEN;
        packet110.x = 1.5f;
        packet110.y = 64f;
        packet110.z = -2.5f;
        packet110.extraData = 7;
        packet110.pitch = 2;
        packet110.unknownBool = true;
        packet110.disableRelativeVolume = false;
        packet110.encode();

        BinaryStream expected110 = new BinaryStream();
        expected110.putByte(LevelSoundEventPacket.SOUND_SHULKERBOX_OPEN);
        expected110.putVector3f(1.5f, 64f, -2.5f);
        expected110.putVarInt(7);
        expected110.putVarInt(2);
        expected110.putBoolean(true);
        expected110.putBoolean(false);

        assertAll(
                () -> assertArrayEquals(expected100.getBuffer(), Arrays.copyOfRange(packet100.getBuffer(), 1, packet100.getBuffer().length)),
                () -> assertArrayEquals(expected110.getBuffer(), Arrays.copyOfRange(packet110.getBuffer(), 1, packet110.getBuffer().length))
        );

        int[] modern = {
                LevelSoundEventPacket.SOUND_SHULKER_OPEN,
                LevelSoundEventPacket.SOUND_SHULKER_CLOSE,
                LevelSoundEventPacket.SOUND_DEFAULT,
                LevelSoundEventPacket.SOUND_UNDEFINED
        };
        int[] wire = {87, 88, 89, 90};
        for (int i = 0; i < modern.length; i++) {
            LevelSoundEventPacket packet = new LevelSoundEventPacket();
            packet.protocol = ProtocolInfo.v1_0_0_0;
            packet.sound = modern[i];
            packet.encode();
            assertEquals(wire[i], packet.getBuffer()[1] & 0xff, "encode sound=" + modern[i]);
        }

        int[] wireIn = {57, 61, 87, 89, 90};
        int[] modernOut = {
                LevelSoundEventPacket.SOUND_EXTINGUISH_FIRE,
                LevelSoundEventPacket.SOUND_POWER_ON,
                LevelSoundEventPacket.SOUND_SHULKER_OPEN,
                LevelSoundEventPacket.SOUND_DEFAULT,
                LevelSoundEventPacket.SOUND_UNDEFINED
        };
        for (int i = 0; i < wireIn.length; i++) {
            BinaryStream input = new BinaryStream();
            input.putByte((byte) wireIn[i]);
            input.putVector3f(0f, 0f, 0f);
            input.putVarInt(0);
            input.putVarInt(0);
            input.putBoolean(false);
            input.putBoolean(false);
            LevelSoundEventPacket packet = new LevelSoundEventPacket();
            packet.protocol = ProtocolInfo.v1_0_0_0;
            packet.setBuffer(input.getBuffer(), 0);
            packet.decode();
            assertEquals(modernOut[i], packet.sound, "decode wire=" + wireIn[i]);
        }
    }

    @Test
    @DisplayName("CommandStep 应按无符号 VarLong 读取 clientId")
    void commandStepShouldDecodeUnsignedClientId() {
        BinaryStream input = new BinaryStream();
        input.putByte((byte) 0);
        input.putString("version");
        input.putString("default");
        input.putUnsignedVarInt(1);
        input.putUnsignedVarInt(2);
        input.putBoolean(true);
        input.putUnsignedVarLong(123456789L);
        input.putString("{}");
        input.putString("{\"ok\":true}");

        CommandStepPacket packet = new CommandStepPacket();
        packet.protocol = ProtocolInfo.v1_1_3;
        packet.setBuffer(input.getBuffer(), 1);
        packet.decode();

        assertAll(
                () -> assertEquals("version", packet.command),
                () -> assertEquals("default", packet.overload),
                () -> assertTrue(packet.done),
                () -> assertEquals(123456789L, packet.clientId)
        );
    }

    @Test
    @DisplayName("SetTime 91-109 附带 started，110+ 仅 VarInt")
    void setTimeShouldIncludeStartedFlagOn0160AndAbove() {
        for (int protocol : new int[]{ProtocolInfo.v0_16_0, ProtocolInfo.v1_0_0_0, ProtocolInfo.v1_0_0,
                ProtocolInfo.v1_0_7, ProtocolInfo.v1_0_8}) {
            SetTimePacket packet = new SetTimePacket();
            packet.protocol = protocol;
            packet.time = 6000;
            packet.started = false;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putVarInt(6000);
            expected.putBoolean(false);

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);

            SetTimePacket decoded = new SetTimePacket();
            decoded.protocol = protocol;
            decoded.setBuffer(expected.getBuffer(), 0);
            decoded.decode();
            assertAll("decode protocol=" + protocol,
                    () -> assertEquals(6000, decoded.time),
                    () -> assertFalse(decoded.started),
                    () -> assertEquals(expected.getBuffer().length, decoded.getOffset())
            );
        }

        for (int protocol : new int[]{ProtocolInfo.v1_1_0, ProtocolInfo.v1_1_1, ProtocolInfo.v1_1_2, ProtocolInfo.v1_1_3}) {
            SetTimePacket packet = new SetTimePacket();
            packet.protocol = protocol;
            packet.time = 6000;
            packet.started = false;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putVarInt(6000);

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);

            SetTimePacket decoded = new SetTimePacket();
            decoded.protocol = protocol;
            decoded.setBuffer(expected.getBuffer(), 0);
            decoded.decode();
            assertAll("decode protocol=" + protocol,
                    () -> assertEquals(6000, decoded.time),
                    () -> assertEquals(expected.getBuffer().length, decoded.getOffset())
            );
        }
    }

    @Test
    @DisplayName("Explode 应在 0.16+ 使用定点 ZigZag radius 与无符号计数")
    void explodeShouldKeepFloatRadiusOn100And110() {
        for (int protocol : new int[]{ProtocolInfo.v1_0_0_0, ProtocolInfo.v1_1_0}) {
            ExplodePacket packet = new ExplodePacket();
            packet.protocol = protocol;
            packet.x = 1.5f;
            packet.y = 64f;
            packet.z = -2.5f;
            packet.radius = 4.5f;
            packet.encode();

            BinaryStream expected = new BinaryStream();
            expected.putVector3f(1.5f, 64f, -2.5f);
            expected.putVarLong((long) (4.5f * 32.0f));
            expected.putUnsignedVarInt(0);

            assertArrayEquals(expected.getBuffer(), Arrays.copyOfRange(packet.getBuffer(), 1, packet.getBuffer().length),
                    "protocol=" + protocol);
        }
    }

    private static final class SharedPoolProbePacket extends DataPacket {

        @Override
        public byte pid() {
            return 0x7a;
        }

        @Override
        public void decode() {
        }

        @Override
        public void encode() {
        }
    }

    private static final class TestResourcePack implements ResourcePack {
        private final String packId;
        private final String version;
        private final int size;
        private final byte[] sha256;

        private TestResourcePack(String packId, String version, int size, byte[] sha256) {
            this.packId = packId;
            this.version = version;
            this.size = size;
            this.sha256 = sha256;
        }

        @Override
        public String getPackName() {
            return this.packId;
        }

        @Override
        public String getPackId() {
            return this.packId;
        }

        @Override
        public String getPackVersion() {
            return this.version;
        }

        @Override
        public int getPackSize() {
            return this.size;
        }

        @Override
        public byte[] getSha256() {
            return this.sha256;
        }

        @Override
        public byte[] getPackChunk(int off, int len) {
            return new byte[0];
        }
    }

    private static final class TestPlayer extends Player {
        private int resetCount;
        private int addMovementCount;

        private TestPlayer() {
            super(null, null, null, 0);
        }

        @Override
        public void sendPosition(Vector3 pos, double yaw, double pitch, byte mode, Player[] targets) {
            if (mode == MovePlayerPacket.MODE_RESET) {
                this.resetCount++;
            }
        }

        @Override
        public void addMovement(double x, double y, double z, double yaw, double pitch, double headYaw) {
            this.addMovementCount++;
        }

        private void setHealthDirect(float health) throws Exception {
            setField(Entity.class, this, "health", health);
        }

        private Vector3 getForceMovement() throws Exception {
            Field field = Player.class.getDeclaredField("forceMovement");
            field.setAccessible(true);
            return (Vector3) field.get(this);
        }

        private void setForceMovement(Vector3 vector) throws Exception {
            setField(Player.class, this, "forceMovement", vector);
        }

        private Vector3 getNewPosition() throws Exception {
            Field field = Player.class.getDeclaredField("newPosition");
            field.setAccessible(true);
            return (Vector3) field.get(this);
        }

        private void invokeUpdateMovement() {
            super.updateMovement();
        }
    }
}
