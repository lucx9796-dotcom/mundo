package br.com.irmandade.saves.mixin;

import br.com.irmandade.saves.GroupState;
import br.com.irmandade.saves.SavesMod;
import br.com.irmandade.saves.SeedContext;
import br.com.irmandade.saves.core.Scopes;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {
    /** O vanilla usa a seed global no construtor (estruturas, biomas, dragão). */
    @ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/WorldOptions;seed()J"))
    private long saves$seed(long global) {
        return SeedContext.seed != null ? SeedContext.seed : global;
    }

    @Inject(method = "advanceWeatherCycle", at = @At("HEAD"), cancellable = true)
    private void saves$weather(CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        GroupState state = GroupState.of(SavesMod.groupOf(self));
        if (state == null) return;
        ci.cancel();
        if (self.dimension().identifier().getPath().endsWith("/overworld")) state.tickWeather(self);
    }

    /** Sem isto, dormir num grupo limparia o clima do principal. */
    @Inject(method = "resetWeatherCycle", at = @At("HEAD"), cancellable = true)
    private void saves$sleep(CallbackInfo ci) {
        GroupState state = GroupState.of(SavesMod.groupOf((ServerLevel) (Object) this));
        if (state == null) return;
        ci.cancel();
        state.wakeUp();
    }

    @WrapMethod(method = "tick")
    private void saves$context(BooleanSupplier hasTime, Operation<Void> original) {
        Scopes.run(SavesMod.groupOf((ServerLevel) (Object) this), () -> original.call(hasTime));
    }
}
