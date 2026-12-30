package br.com.irmandade.saves.mixin;

import br.com.irmandade.saves.CommandGuard;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Predicate;

@Mixin(EntitySelector.class)
public abstract class SelectorBoundaryMixin {
    /** No predicado, para @p/@r/limit escolherem só entre alvos permitidos. */
    @ModifyReturnValue(method = "getPredicate", at = @At("RETURN"))
    private Predicate<Entity> saves$predicate(Predicate<Entity> original) {
        return original.and(CommandGuard::allows);
    }

    /** Nome e UUID não passam pelo predicado. */
    @ModifyReturnValue(method = "findPlayers", at = @At("RETURN"))
    private List<?> saves$players(List<?> original) {
        return original.stream().filter(e -> CommandGuard.allows((Entity) e)).toList();
    }

    @ModifyReturnValue(method = "findEntities", at = @At("RETURN"))
    private List<?> saves$entities(List<?> original) {
        return original.stream().filter(e -> CommandGuard.allows((Entity) e)).toList();
    }
}
