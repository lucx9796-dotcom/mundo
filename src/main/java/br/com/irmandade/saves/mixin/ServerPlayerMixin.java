package br.com.irmandade.saves.mixin;

import br.com.irmandade.saves.SavesMod;
import br.com.irmandade.saves.Worlds;
import br.com.irmandade.saves.core.Groups;
import br.com.irmandade.saves.core.Scopes;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import net.minecraft.world.entity.Entity;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
    @Inject(method = "teleport", at = @At("HEAD"), cancellable = true)
    private void saves$sameGroup(TeleportTransition t, CallbackInfoReturnable<ServerPlayer> cir) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        if (!SavesMod.groupOf(self.level()).equals(SavesMod.groupOf(t.newLevel()))) cir.setReturnValue(null);
    }

    @WrapMethod(method = "attack")
    private void saves$attack(Entity target, Operation<Void> original) {
        Scopes.run(SavesMod.groupOf(((ServerPlayer) (Object) this).level()), () -> original.call(target));
    }

    /** Morte e saída do End sem cama válida voltam ao spawn do próprio grupo. */
    @ModifyReturnValue(method = "findRespawnPositionAndUseSpawnBlock", at = @At("RETURN"))
    private TeleportTransition saves$respawn(TeleportTransition original) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        String group = SavesMod.store().groupOfPlayer(self.getUUID());
        if (SavesMod.groupOf(original.newLevel()).equals(group)) return original;
        var server = self.level().getServer();
        ServerLevel level = group.equals(Groups.MAIN) ? server.overworld() : server.getLevel(Worlds.key(group, "overworld"));
        BlockPos p = group.equals(Groups.MAIN) ? server.getRespawnData().pos() : Worlds.spawn(server, group);
        return new TeleportTransition(level, Vec3.atBottomCenterOf(p), Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING);
    }

    /** Avanços como "Precisamos ir mais fundo" reconhecem o Nether/End dos grupos. Cosmético: require=0. */
    @WrapOperation(method = "triggerDimensionChangeTriggers", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;dimension()Lnet/minecraft/resources/ResourceKey;"))
    private ResourceKey<Level> saves$canonical(ServerLevel level, Operation<ResourceKey<Level>> original) {
        ResourceKey<Level> real = original.call(level);
        return ResourceKey.create(Registries.DIMENSION, Identifier.parse(Groups.canonical(real.identifier().toString())));
    }
}
