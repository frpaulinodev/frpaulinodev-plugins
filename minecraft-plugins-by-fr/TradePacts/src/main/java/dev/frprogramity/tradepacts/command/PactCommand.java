package dev.frprogramity.tradepacts.command;

import dev.frprogramity.tradepacts.service.PactService;
import dev.frprogramity.tradepacts.util.Messages;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class PactCommand implements TabExecutor {

    private static final List<String> SUBCOMMANDS = List.of("crear", "lista", "reclamar", "cancelar", "ayuda");
    private static final List<String> ITEM_NAMES = Arrays.stream(Material.values())
            .filter(material -> !material.name().startsWith("LEGACY_") && material.isItem() && !material.isAir())
            .map(material -> material.name().toLowerCase(Locale.ROOT))
            .toList();

    private final PactService service;
    private final Messages messages;

    public PactCommand(PactService service, Messages messages) {
        this.service = service;
        this.messages = messages;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "players-only");
            return true;
        }
        if (args.length == 0) {
            service.openBrowser(player, 0);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "crear" -> {
                if (args.length < 3) {
                    messages.send(player, "help");
                    return true;
                }
                Integer amount = parseInt(args[2]);
                if (amount == null) {
                    messages.send(player, "invalid-number");
                    return true;
                }
                service.create(player, Material.matchMaterial(args[1]), amount);
            }
            case "lista" -> service.openBrowser(player, 0);
            case "reclamar" -> service.claimMail(player);
            case "cancelar" -> {
                if (args.length < 2) {
                    messages.send(player, "help");
                    return true;
                }
                Integer id = parseInt(args[1].replace("#", ""));
                if (id == null) {
                    messages.send(player, "invalid-number");
                    return true;
                }
                service.cancel(player, id);
            }
            default -> messages.send(player, "help");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            return filter(SUBCOMMANDS, args[0]);
        }
        if (args[0].equalsIgnoreCase("crear")) {
            if (args.length == 2) {
                return filter(ITEM_NAMES, args[1]).stream().limit(40).toList();
            }
            if (args.length == 3) {
                return filter(List.of("1", "16", "32", "64", "128"), args[2]);
            }
        }
        return List.of();
    }

    private static List<String> filter(List<String> options, String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        return options.stream().filter(option -> option.startsWith(lower)).toList();
    }

    private static Integer parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
