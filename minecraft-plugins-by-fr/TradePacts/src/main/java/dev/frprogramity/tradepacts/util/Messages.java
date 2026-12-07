package dev.frprogramity.tradepacts.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

/** Mensajes configurables con MiniMessage (colores, degradados, placeholders). */
public final class Messages {

    private final JavaPlugin plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    public Messages(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public Component get(String key, TagResolver... placeholders) {
        String prefix = plugin.getConfig().getString("messages.prefix", "");
        String raw = plugin.getConfig().getString("messages." + key, "<red>Mensaje faltante: " + key);
        return miniMessage.deserialize(prefix + raw, placeholders);
    }

    /** Texto para menús: sin prefijo y sin la cursiva que Minecraft pone por defecto en el lore. */
    public Component gui(String key, TagResolver... placeholders) {
        String raw = plugin.getConfig().getString("gui." + key, key);
        return miniMessage.deserialize(raw, placeholders).decoration(TextDecoration.ITALIC, false);
    }

    public void send(CommandSender target, String key, TagResolver... placeholders) {
        target.sendMessage(get(key, placeholders));
    }

    /** Envía solo si el jugador sigue conectado (útil en callbacks asíncronos). */
    public void sendTo(UUID playerId, String key, TagResolver... placeholders) {
        Player player = Bukkit.getPlayer(playerId);
        if (player != null) {
            send(player, key, placeholders);
        }
    }
}
