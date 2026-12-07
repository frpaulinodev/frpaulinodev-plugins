package dev.frprogramity.threatscale.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

/** Mensajes configurables con MiniMessage. */
public final class Messages {

    private final JavaPlugin plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    public Messages(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Mensaje con prefijo, para el chat. */
    public Component get(String key, TagResolver... placeholders) {
        String prefix = plugin.getConfig().getString("messages.prefix", "");
        return miniMessage.deserialize(prefix + text(key), placeholders);
    }

    /** Mensaje sin prefijo (barras, títulos). */
    public Component raw(String key, TagResolver... placeholders) {
        return miniMessage.deserialize(text(key), placeholders);
    }

    public void send(CommandSender target, String key, TagResolver... placeholders) {
        target.sendMessage(get(key, placeholders));
    }

    private String text(String key) {
        return plugin.getConfig().getString("messages." + key, "<red>Mensaje faltante: " + key);
    }
}
