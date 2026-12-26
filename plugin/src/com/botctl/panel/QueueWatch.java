package com.botctl.panel;

import com.google.gson.JsonObject;
import com.zenith.Globals;
import com.zenith.Proxy;
import com.zenith.event.client.ClientDisconnectEvent;
import com.zenith.event.queue.QueueCompleteEvent;
import com.zenith.network.client.ClientSession;
import com.zenith.network.codec.ClientEventLoopPacketHandler;
import com.zenith.network.codec.PacketCodecRegistries;
import com.zenith.network.codec.PacketHandlerCodec;
import com.zenith.network.codec.PacketHandlerStateCodec;
import com.zenith.util.ComponentSerializer;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundClearTitlesPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetSubtitleTextPacket;

import java.util.Locale;

/**
 * 队列状态解析（补回被替换掉的旧 WebUI 功能）。
 *
 * 旧 WebUI 靠监听服务器的"标题字幕包"拿队列位置（带排队的服务器）：
 *   字幕形如 "123 在线 | 位置: 45"
 *   -> 按 "|" 切两段：第一段第一个数字 = 在线人数，第二段冒号后 = 排队位置
 * 2b2t 则直接用 ZenithProxy 自带的 Proxy.isInQueue() / getQueuePosition()。
 *
 * 替换成自研面板时这几个字段被写死成 0 了，现在补回来。
 */
public final class QueueWatch {

    /** 队列位置（-1 表示不在队列）。 */
    private static volatile int position = -1;
    /** 在线人数。 */
    private static volatile int onlinePlayers = 0;
    private static volatile long updatedAt = 0;

    private QueueWatch() {
    }

    public static void init() {
        try {
            PacketHandlerCodec codec = PacketHandlerCodec.clientBuilder()
                    .setId("botctl-queue-parser")
                    .setPriority(100)
                    .allStates(PacketHandlerStateCodec.<ClientSession>clientBuilder()
                            .inbound(ClientboundSetSubtitleTextPacket.class, new SubtitleHandler())
                            .inbound(ClientboundClearTitlesPacket.class, new ClearHandler())
                            .build())
                    .build();
            PacketCodecRegistries.CLIENT_REGISTRY.register(codec);
        } catch (Throwable ignored) {
        }
        try {
            Globals.EVENT_BUS.subscribe(QueueWatch.class, ClientDisconnectEvent.class,
                    new java.util.function.Consumer<ClientDisconnectEvent>() {
                        public void accept(ClientDisconnectEvent e) {
                            reset();
                        }
                    });
            Globals.EVENT_BUS.subscribe(QueueWatch.class, QueueCompleteEvent.class,
                    new java.util.function.Consumer<QueueCompleteEvent>() {
                        public void accept(QueueCompleteEvent e) {
                            reset();
                        }
                    });
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ 状态

    public static void reset() {
        position = -1;
        onlinePlayers = 0;
    }

    /** 把队列四个字段写进 dashboard JSON。 */
    public static void fill(JsonObject o) {
        String addr = serverAddress();
        String lower = addr == null ? "" : addr.toLowerCase(Locale.ROOT);
        if (lower.contains("2b2t.org")) {
            boolean in = false;
            int pos = 0;
            try {
                Proxy p = Proxy.getInstance();
                if (p != null) {
                    in = p.isInQueue();
                    pos = p.getQueuePosition();
                }
            } catch (Throwable ignored) {
            }
            o.addProperty("inQueue", in);
            o.addProperty("queuePosition", in ? Math.max(0, pos) : 0);
            o.addProperty("queueOnlinePlayers", 0);
            o.addProperty("queuePos", "");
            return;
        }
        int pos = position;
        o.addProperty("inQueue", pos > 0);
        o.addProperty("queuePosition", Math.max(0, pos));
        o.addProperty("queueOnlinePlayers", onlinePlayers);
        o.addProperty("queuePos", "");
    }

    public static JsonObject state() {
        JsonObject o = new JsonObject();
        o.addProperty("server", serverAddress() == null ? "" : serverAddress());
        o.addProperty("position", position);
        o.addProperty("onlinePlayers", onlinePlayers);
        o.addProperty("updatedAt", updatedAt / 1000.0);
        return o;
    }

    /** 调试用：直接注入一次字幕文本，验证解析链路（不依赖真排到你）。 */
    public static void injectText(String text) {
        parse(text);
    }

    private static String serverAddress() {
        try {
            return Globals.CONFIG.client.server.address;
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------------ 解析

    static void parse(String text) {
        try {
            if (text == null || text.isEmpty()) {
                position = -1;
                return;
            }
            String[] parts = text.split("\\|");
            if (parts.length < 2) {
                position = -1;
                return;
            }
            String first = parts[0].trim();
            try {
                onlinePlayers = Integer.parseInt(first.split("\\s+")[0]);
            } catch (Throwable t) {
                onlinePlayers = 0;
            }
            String second = parts[1].trim();
            String[] kv = second.split(":");
            if (kv.length >= 2) {
                position = Integer.parseInt(kv[1].trim());
            } else {
                position = -1;
            }
            updatedAt = System.currentTimeMillis();
        } catch (Throwable t) {
            position = -1;
        }
    }

    // ------------------------------------------------------------------ 包处理器

    static final class SubtitleHandler
            implements ClientEventLoopPacketHandler<ClientboundSetSubtitleTextPacket, ClientSession> {
        @Override
        public boolean applyAsync(ClientboundSetSubtitleTextPacket packet, ClientSession session) {
            try {
                if (packet == null) {
                    position = -1;
                    return true;
                }
                parse(ComponentSerializer.serializePlain(packet.getText()));
            } catch (Throwable ignored) {
            }
            return true;
        }
    }

    static final class ClearHandler
            implements ClientEventLoopPacketHandler<ClientboundClearTitlesPacket, ClientSession> {
        @Override
        public boolean applyAsync(ClientboundClearTitlesPacket packet, ClientSession session) {
            try {
                if (position > 0) reset();
            } catch (Throwable ignored) {
            }
            return true;
        }
    }
}
