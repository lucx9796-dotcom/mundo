package br.com.irmandade.saves.mixin;

import br.com.irmandade.saves.SavesMod;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ponto único: nenhuma entidade muda de grupo por teleporte (tp, execute, portais, outros mods). */
@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "teleport", at = @At("HEAD"), cancellable = true)
    private void saves$sameGroup(TeleportTransition t, CallbackInfoReturnable<Entity> cir) {
        Entity self = (Entity) (Object) this;
        if (!SavesMod.groupOf(self.level()).equals(SavesMod.groupOf(t.newLevel()))) cir.setReturnValue(null);
    }
}
