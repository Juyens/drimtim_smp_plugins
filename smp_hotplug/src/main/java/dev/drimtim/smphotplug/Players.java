package dev.drimtim.smphotplug;

import io.papermc.paper.util.KeepAlive;
import io.papermc.paper.util.KeepAlive.PendingKeepAlive;
import java.util.List;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/** Keeps players connected while a plugin takes long to start. */
final class Players {

    private Players() {}

    /** Both sides give up after 30 seconds of silence, and a busy server is silent. */
    static void keepConnected() {
        List<Connection> connections = MinecraftServer.getServer().getConnection().getConnections();
        List<Connection> now;
        synchronized (connections) {
            now = List.copyOf(connections);
        }
        for (Connection connection : now) {
            if (connection.getPacketListener() instanceof ServerGamePacketListenerImpl player) {
                // The server does the same in each tick. It has to expect the answer, and other
                // kinds of packets would wait for the next tick to leave.
                KeepAlive state = (KeepAlive) ServerPlugins.read(ServerCommonPacketListenerImpl.class, "keepAlive", player);
                long time = System.nanoTime();
                PendingKeepAlive expected = new PendingKeepAlive(time, time);
                state.pendingKeepAlives.add(expected);
                connection.send(new ClientboundKeepAlivePacket(expected.challengeId()));
            }
        }
    }
}
