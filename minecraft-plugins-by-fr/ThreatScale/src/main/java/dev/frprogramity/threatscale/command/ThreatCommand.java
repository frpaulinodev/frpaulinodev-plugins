package dev.frprogramity.threatscale.command;

import dev.frprogramity.threatscale.ThreatScalePlugin;
import dev.frprogramity.threatscale.threat.ThreatBarManager;
import dev.frprogramity.threatscale.threat.ThreatService;
import dev.frprogramity.threatscale.threat.TierRegistry;
import dev.frprogramity.threatscale.util.Messages;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

public final class ThreatCommand implements TabExecutor {

    private final ThreatScalePlugin plugin;
    private final ThreatService service;
    private final TierRegistry tiers;
    private final ThreatBarManager bars;
    private final Messages messages;

    public ThreatCommand(ThreatScalePlugin plugin, ThreatService service, TierRegistry tiers,
                         ThreatBarManager bars, Messages messages) {
        this.plugin = plugin;
        this.service = service;
        this.tiers = tiers;
        this.bars = bars;
        this.messages = messages;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player player) {
                showBreakdown(sender, player);
            } else {
                messages.send(sender, "help");
            }
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "ver" -> {
                if (!sender.hasPermission("threatscale.view.others")) {
                    messages.send(sender, "no-permission");
                } else if (args.length < 2 || Bukkit.getPlayerExact(args[1]) == null) {
                    messages.send(sender, "player-not-found");
                } else {
                    showBreakdown(sender, Bukkit.getPlayerExact(args[1]));
                }
            }
            case "barra" -> {
                if (!(sender instanceof Player player)) {
                    messages.send(sender, "players-only");
                } else if (service.toggleBar(player)) {
                    bars.invalidate();
                    messages.send(player, "bar-on");
                } else {
                    bars.hide(player);
                    messages.send(player, "bar-off");
                }
            }
            case "reset" -> {
                Player target = args.length < 2 ? null : Bukkit.getPlayerExact(args[1]);
                if (!sender.hasPermission("threatscale.admin")) {
                    messages.send(sender, "no-permission");
                } else if (target == null) {
                    messages.send(sender, "player-not-found");
                } else {
                    service.reset(target);
                    messages.send(sender, "reset", Placeholder.unparsed("player", target.getName()));
                }
            }
            case "reload" -> {
                if (!sender.hasPermission("threatscale.admin")) {
                    messages.send(sender, "no-permission");
                    return true;
                }
                plugin.loadSettings();
                bars.invalidate();
                messages.send(sender, "reloaded");
            }
            default -> messages.send(sender, "help");
        }
        return true;
    }

    private void showBreakdown(CommandSender viewer, Player target) {
        double total = service.threat(target);
        messages.send(viewer, "breakdown",
                Placeholder.unparsed("player", target.getName()),
                Placeholder.unparsed("gear", format(service.gearScore(target))),
                Placeholder.unparsed("combat", format(service.combatScore(target))),
                Placeholder.unparsed("total", format(total)),
                Placeholder.parsed("tier", tiers.forThreat(total).display()));
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            return List.of("ver", "barra", "reset", "reload").stream()
                    .filter(option -> option.startsWith(args[0].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("ver") || args[0].equalsIgnoreCase("reset"))) {
            return Bukkit.getOnlinePlayers().stream()
                    .map(Player::getName)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        return List.of();
    }

    private static String format(double value) {
        return String.format(Locale.US, "%.1f", value);
    }
}
