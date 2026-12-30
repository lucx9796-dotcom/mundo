package br.com.irmandade.saves.mixin;

import br.com.irmandade.saves.SavesMod;
import br.com.irmandade.saves.Worlds;
import br.com.irmandade.saves.core.Groups;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.NetherPortalBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Portais ligam as três dimensões do mesmo grupo. */
@Mixin(NetherPortalBlock.class)
public abstract class NetherPortalBlockMixin {
    @WrapOperation(method = "getPortalDestination", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;dimension()Lnet/minecraft/resources/ResourceKey;"))
    private ResourceKey<Level> saves$canonical(ServerLevel level, Operation<ResourceKey<Level>> original) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.parse(Groups.canonical(original.call(level).identifier().toString())));
    }

    @WrapOperation(method = "getPortalDestination", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/MinecraftServer;getLevel(Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/server/level/ServerLevel;"))
    private ServerLevel saves$inGroup(MinecraftServer server, ResourceKey<Level> key, Operation<ServerLevel> original,
                                      @Local(argsOnly = true) ServerLevel from) {
        String group = SavesMod.groupOf(from), id = key.identifier().toString();
        if (!group.equals(Groups.MAIN)) id = Groups.canonical(id);
        if (!group.equals(Groups.MAIN) && Groups.isVanillaDimension(id))
            return original.call(server, Worlds.key(group, id.substring("minecraft:".length())));
        return original.call(server, key);
    }
}
