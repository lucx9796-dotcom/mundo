package br.com.irmandade.saves.mixin;

import br.com.irmandade.saves.Leaving;
import br.com.irmandade.saves.SavesMod;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Depois da troca, um pacote de jogo atrasado derrubaria o cliente (EncoderException). */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class LeftListenerMixin implements Leaving {
    @Unique private volatile boolean saves$left;
    @Unique private boolean saves$logged;

    @Override
    public void saves$markLeft() { saves$left = true; }

    @WrapMethod(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V")
    private void saves$dropLate(Packet<?> packet, ChannelFutureListener listener, Operation<Void> original) {
        if (!saves$left || packet instanceof ClientboundDisconnectPacket || packet instanceof ClientboundKeepAlivePacket) {
            original.call(packet, listener);
        } else if (!saves$logged) {
            saves$logged = true;
            SavesMod.LOG.warn("Pacote {} descartado após a troca de grupo (origem abaixo)", packet.type(), new Throwable());
        }
    }
}
