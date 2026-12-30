package br.com.irmandade.saves.eclipse.mixin;

import br.com.irmandade.saves.eclipse.Contexto;
import br.com.irmandade.saves.eclipse.Eclipse;
import br.com.irmandade.saves.api.PerGroup;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.LevelResource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.file.Path;
import java.util.List;

@Pseudo
@Mixin(targets = "br.com.irmandade.imdd.dynamic.DynamicState", remap = false)
public abstract class DynamicStateMixin {
    @Shadow private static MinecraftServer server;
    @Shadow private static void load(MinecraftServer s) { throw new AssertionError(); }

    @Inject(method = "init", at = @At("HEAD"))
    private static void ponte$loader(CallbackInfo ci) {
        Contexto.loader = s -> { if (server == null) load(s); };
    }

    /** Cada mundo tem o seu imdd_dynamic.json. */
    @Inject(method = "file", at = @At("HEAD"), cancellable = true)
    private static void ponte$file(MinecraftServer s, CallbackInfoReturnable<Path> cir) {
        cir.setReturnValue(PerGroup.worldPath(s, LevelResource.ROOT).resolve("imdd_dynamic.json"));
    }

    /** Mundo novo nunca assume IMDD: sempre pergunta. */
    @Inject(method = "worldHasPlayers", at = @At("HEAD"), cancellable = true)
    private static void ponte$novo(MinecraftServer s, CallbackInfoReturnable<Boolean> cir) {
        if (!PerGroup.current().equals("main")) cir.setReturnValue(false);
    }

    @WrapMethod(method = "onJoin")
    private static void ponte$join(ServerPlayer p, Operation<Void> original) {
        PerGroup.runFor(p, () -> {
            if (server == null) load(p.level().getServer());
            // expulsar num mundo novo prenderia o jogador lá
            if (!PerGroup.current().equals("main") && !(boolean) Eclipse.dynamic("isSet") && !(boolean) Eclipse.dynamic("isAdmin", p))
                p.sendSystemMessage(Component.literal("ECS » Este mundo ainda não tem dinâmica. Aguarde um ADM."));
            else original.call(p);
        });
    }

    private static final String SWITCH = "switchTo(Lnet/minecraft/server/MinecraftServer;Ljava/util/List;Ljava/lang/String;)Z";

    @WrapOperation(method = SWITCH, at = @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;getPlayers()Ljava/util/List;"))
    private static List<ServerPlayer> ponte$players(PlayerList list, Operation<List<ServerPlayer>> original) {
        return original.call(list).stream().filter(p -> {
            String[] world = new String[1];
            PerGroup.runFor(p, () -> world[0] = PerGroup.current());
            return world[0].equals(PerGroup.current());
        }).toList();
    }

    @WrapOperation(method = SWITCH, at = @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
    private static void ponte$broadcast(PlayerList list, Component message, boolean overlay, Operation<Void> original) {
        for (ServerPlayer p : list.getPlayers()) {
            String[] world = new String[1];
            PerGroup.runFor(p, () -> world[0] = PerGroup.current());
            if (world[0].equals(PerGroup.current())) p.sendSystemMessage(message);
        }
    }

    // eventos que ainda são do servidor inteiro: um mundo novo não os inicia nem encerra
    @WrapMethod(method = "leaveImdd")
    private static void ponte$expurgo(MinecraftServer s, Operation<Void> original) {
        if (PerGroup.current().equals("main")) original.call(s);
    }

    @WrapOperation(method = SWITCH, at = @At(value = "INVOKE", target = "Lbr/com/irmandade/imdd/effects/EffectsSmp;onLeave(Lnet/minecraft/server/MinecraftServer;)V"))
    private static void ponte$effects(MinecraftServer s, Operation<Void> original) {
        if (PerGroup.current().equals("main")) original.call(s);
    }

    @WrapOperation(method = SWITCH, at = @At(value = "INVOKE", target = "Lbr/com/irmandade/imdd/hardcore/HardcoreSeason;onLeave(Lnet/minecraft/server/MinecraftServer;)V"))
    private static void ponte$hardcore(MinecraftServer s, Operation<Void> original) {
        if (PerGroup.current().equals("main")) original.call(s);
    }

    @WrapOperation(method = SWITCH, at = @At(value = "INVOKE", target = "Lbr/com/irmandade/imdd/season/Seasons;onSwitch(Lnet/minecraft/server/MinecraftServer;Ljava/lang/String;)V"))
    private static void ponte$season(MinecraftServer s, String id, Operation<Void> original) {
        if (PerGroup.current().equals("main")) original.call(s, id);
    }
}
