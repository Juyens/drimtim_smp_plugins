package dev.drimtim.smphotplug;

import io.netty.channel.ChannelHandlerContext;
import io.netty.util.concurrent.Future;
import io.netty.util.concurrent.GenericFutureListener;
import java.util.List;
import java.util.Set;
import net.minecraft.network.HandlerNames;

/** Takes what a plugin left on the connections out through the network library itself. */
final class Network {

    // Without one of these the connection does not work, whoever made it.
    private static final Set<String> VANILLA = Set.of(
            HandlerNames.DECOMPRESS,
            HandlerNames.COMPRESS,
            HandlerNames.DECODER,
            HandlerNames.ENCODER,
            HandlerNames.INBOUND_CONFIG,
            HandlerNames.OUTBOUND_CONFIG,
            HandlerNames.SPLITTER,
            HandlerNames.PREPENDER,
            HandlerNames.DECRYPT,
            HandlerNames.ENCRYPT,
            HandlerNames.UNBUNDLER,
            HandlerNames.BUNDLER,
            HandlerNames.PACKET_HANDLER,
            HandlerNames.TIMEOUT,
            HandlerNames.LEGACY_QUERY,
            HandlerNames.LATENCY);

    private Network() {}

    static boolean release(List<Object> path, Object value) {
        if (path.getFirst() instanceof ChannelHandlerContext step
                && step.handler() == value
                && !VANILLA.contains(step.name())) {
            step.pipeline().remove(step.handler());
            return true;
        }
        if (value instanceof GenericFutureListener<?> listener) {
            for (Object at : path) {
                if (at instanceof Future<?> future) {
                    remove(future, listener);
                    return true;
                }
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static <T> void remove(Future<T> future, GenericFutureListener<?> listener) {
        future.removeListener((GenericFutureListener<? extends Future<? super T>>) listener);
    }
}
