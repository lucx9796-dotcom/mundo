package br.com.irmandade.saves.mixin;

import br.com.irmandade.saves.SavesMod;
import br.com.irmandade.saves.core.Groups;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.PlayerDataStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;
import java.util.UUID;

@Mixin(PlayerDataStorage.class)
public abstract class PlayerDataStorageMixin {
    private static File saves$dir(File vanilla, UUID id) {
        if (!SavesMod.ready()) return vanilla;
        String group = SavesMod.store().groupOfPlayer(id);
        if (group.equals(Groups.MAIN)) return vanilla;
        File dir = SavesMod.store().groupDir(group).resolve("playerdata").toFile();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("não foi possível criar " + dir);
        return dir;
    }

    /** Fail-closed: nunca grava num grupo os dados de uma entidade que está em outro. */
    @Inject(method = "save", at = @At("HEAD"), cancellable = true)
    private void saves$refuseMismatch(Player player, CallbackInfo ci) {
        if (!SavesMod.ready()) return;
        String registered = SavesMod.store().groupOfPlayer(player.getUUID()), actual = SavesMod.groupOf(player.level());
        if (registered.equals(actual)) return;
        SavesMod.LOG.error("Não salvei {}: registrado em {}, mas está em {}", player.getUUID(), registered, actual);
        ci.cancel();
    }

    @ModifyExpressionValue(method = "save", at = @At(value = "FIELD",
            target = "Lnet/minecraft/world/level/storage/PlayerDataStorage;playerDir:Ljava/io/File;"))
    private File saves$save(File dir, @Local(argsOnly = true) Player player) {
        return saves$dir(dir, player.getUUID());
    }

    @ModifyExpressionValue(method = {"load(Lnet/minecraft/server/players/NameAndId;Ljava/lang/String;)Ljava/util/Optional;", "backup"},
            at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/storage/PlayerDataStorage;playerDir:Ljava/io/File;"))
    private File saves$load(File dir, @Local(argsOnly = true) NameAndId who) {
        return saves$dir(dir, who.id());
    }
}
