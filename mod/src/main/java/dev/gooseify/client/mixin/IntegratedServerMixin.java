package dev.gooseify.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.integrated.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.concurrent.Future;
import java.util.concurrent.locks.LockSupport;

/**
 * Leaving a world waits for its server to do one more thing. But the server also stops by itself when its player is gone,
 * and if it was on its way out already it never got to it, so the game froze for good.
 */
@Mixin(IntegratedServer.class)
public class IntegratedServerMixin {
    @WrapOperation(method = "stop", at = @At(value = "INVOKE", target = "Lcom/google/common/util/concurrent/Futures;getUnchecked(Ljava/util/concurrent/Future;)Ljava/lang/Object;"))
    private Object gooseify$waitWhileItRuns(Future<?> last, Operation<Object> get) {
        while (!last.isDone()) {
            // It lets go of its player by itself on the way out.
            if (((MinecraftServer) (Object) this).hasStopped()) return null;
            LockSupport.parkNanos(1_000_000);
        }
        return get.call(last);
    }
}
