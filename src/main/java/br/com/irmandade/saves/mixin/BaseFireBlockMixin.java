package br.com.irmandade.saves.mixin;

import br.com.irmandade.saves.core.Groups;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Sem isto não se acende portal do Nether nos grupos. */
@Mixin(BaseFireBlock.class)
public abstract class BaseFireBlockMixin {
    @WrapOperation(method = "inPortalDimension", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;dimension()Lnet/minecraft/resources/ResourceKey;"))
    private static ResourceKey<Level> saves$canonical(Level level, Operation<ResourceKey<Level>> original) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.parse(Groups.canonical(original.call(level).identifier().toString())));
    }
}
