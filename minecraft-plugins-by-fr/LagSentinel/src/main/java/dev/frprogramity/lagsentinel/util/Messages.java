package dev.frprogramity.lagsentinel.util;

import dev.frprogramity.lagsentinel.scan.ChunkStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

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

    public void send(CommandSender target, String key, TagResolver... placeholders) {
        target.sendMessage(get(key, placeholders));
    }

    public Component scanLine(int rank, ChunkStats chunk) {
        return get("scan-line",
                Placeholder.unparsed("rank", String.valueOf(rank)),
                Placeholder.unparsed("location", chunk.label()),
                Placeholder.unparsed("entities", String.valueOf(chunk.entities())),
                Placeholder.unparsed("tiles", String.valueOf(chunk.tiles())),
                Placeholder.unparsed("dominant", chunk.dominant()));
    }
}
