package br.com.irmandade.saves.mixin;

import br.com.irmandade.saves.PlayerNbt;
import br.com.irmandade.saves.SavesMod;
import br.com.irmandade.saves.core.Groups;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
    @Shadow @Final private MinecraftServer server;
    @Shadow @Final private Map<UUID, ServerStatsCounter> stats;
    @Shadow @Final private Map<UUID, PlayerAdvancements> advancements;

    @Inject(method = "loadPlayerData", at = @At("RETURN"), cancellable = true)
    private void saves$load(NameAndId who, CallbackInfoReturnable<Optional<CompoundTag>> cir) {
        String group = SavesMod.store().groupOfPlayer(who.id());
        if (!group.equals(Groups.MAIN)) cir.setReturnValue(PlayerNbt.forGroup(server, group, cir.getReturnValue()));
    }

    @Inject(method = "getPlayerStats", at = @At("HEAD"), cancellable = true)
    private void saves$stats(Player player, CallbackInfoReturnable<ServerStatsCounter> cir) {
        String group = SavesMod.store().groupOfPlayer(player.getUUID());
        if (group.equals(Groups.MAIN)) return;
        cir.setReturnValue(stats.computeIfAbsent(player.getUUID(), id -> new ServerStatsCounter(server,
                SavesMod.store().groupDir(group).resolve("stats").resolve(id + ".json"))));
    }

    @Inject(method = "getPlayerAdvancements", at = @At("HEAD"), cancellable = true)
    private void saves$advancements(ServerPlayer player, CallbackInfoReturnable<PlayerAdvancements> cir) {
        String group = SavesMod.store().groupOfPlayer(player.getUUID());
        if (group.equals(Groups.MAIN)) return;
        PlayerAdvancements result = advancements.computeIfAbsent(player.getUUID(), id -> new PlayerAdvancements(
                server.getFixerUpper(), (PlayerList) (Object) this, server.getAdvancements(),
                SavesMod.store().groupDir(group).resolve("advancements").resolve(id + ".json"), player));
        result.setPlayer(player);
        cir.setReturnValue(result);
    }
}
