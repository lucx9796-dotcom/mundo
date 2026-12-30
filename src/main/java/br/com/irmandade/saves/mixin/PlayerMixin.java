package br.com.irmandade.saves.mixin;

import br.com.irmandade.saves.SavesMod;
import br.com.irmandade.saves.core.Scopes;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Player.class)
public abstract class PlayerMixin {
    /** Na 26.4 o ataque fica em Player; só o lado do servidor entra no contexto do grupo. */
    @WrapMethod(method = "attack")
    private void saves$attack(Entity target, Operation<Void> original) {
        if ((Object) this instanceof ServerPlayer self) {
            Scopes.run(SavesMod.groupOf(self.level()), () -> original.call(target));
        } else {
            original.call(target);
        }
    }
}
