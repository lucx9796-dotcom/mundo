package br.com.irmandade.saves.mixin;

import br.com.irmandade.saves.SavesMod;
import br.com.irmandade.saves.core.Scopes;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Interações do jogador rodam no contexto do grupo dele (só na thread do servidor). */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PacketContextMixin {
    @Shadow public ServerPlayer player;

    private void saves$in(Runnable body) {
        if (player.level().getServer().isSameThread()) Scopes.run(SavesMod.groupOf(player.level()), body);
        else body.run();
    }

    /** O tick do jogador (e doTick) acontece fora do tick do mundo. */
    @WrapMethod(method = "tick")
    private void saves$tick(Operation<Void> original) { saves$in(() -> original.call()); }

    @WrapMethod(method = "handleInteract")
    private void saves$interact(ServerboundInteractPacket p, Operation<Void> original) { saves$in(() -> original.call(p)); }

    @WrapMethod(method = "handleContainerClick")
    private void saves$click(ServerboundContainerClickPacket p, Operation<Void> original) { saves$in(() -> original.call(p)); }

    @WrapMethod(method = "handlePlayerAction")
    private void saves$action(ServerboundPlayerActionPacket p, Operation<Void> original) { saves$in(() -> original.call(p)); }

    @WrapMethod(method = "handleUseItemOn")
    private void saves$useOn(ServerboundUseItemOnPacket p, Operation<Void> original) { saves$in(() -> original.call(p)); }

    @WrapMethod(method = "handleUseItem")
    private void saves$use(ServerboundUseItemPacket p, Operation<Void> original) { saves$in(() -> original.call(p)); }
}
