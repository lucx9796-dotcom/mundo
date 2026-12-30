package br.com.irmandade.saves.mixin;

import br.com.irmandade.saves.SavesMod;
import br.com.irmandade.saves.core.Scopes;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Commands.class)
public abstract class CommandsMixin {
    /** A árvore de comandos enviada ao jogador considera a dinâmica do grupo dele. */
    @WrapMethod(method = "sendCommands")
    private void saves$context(ServerPlayer player, Operation<Void> original) {
        Scopes.run(SavesMod.groupOf(player.level()), () -> original.call(player));
    }
}
