package dev.frprogramity.tradepacts.service;

import dev.frprogramity.tradepacts.TradePactsPlugin;
import dev.frprogramity.tradepacts.gui.PactBrowserGui;
import dev.frprogramity.tradepacts.model.Pact;
import dev.frprogramity.tradepacts.model.PactStatus;
import dev.frprogramity.tradepacts.storage.PactRepository;
import dev.frprogramity.tradepacts.util.ItemCodec;
import dev.frprogramity.tradepacts.util.Messages;
import dev.frprogramity.tradepacts.util.Sync;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Lógica de negocio. Patrón usado en todo el plugin:
 * 1) validar y mover objetos en el hilo principal,
 * 2) persistir en la BD de forma asíncrona,
 * 3) volver al hilo principal con {@link Sync} para entregar resultados.
 * Los objetos nunca existen en dos lugares a la vez (anti-duplicación).
 */
public final class PactService {

    private final TradePactsPlugin plugin;
    private final PactRepository repository;
    private final Messages messages;
    /** Jugadores con una operación en curso. Solo se usa desde el hilo principal. */
    private final Set<UUID> busy = new HashSet<>();
    private volatile boolean ready;

    public PactService(TradePactsPlugin plugin, PactRepository repository, Messages messages) {
        this.plugin = plugin;
        this.repository = repository;
        this.messages = messages;
    }

    public void markReady() {
        ready = true;
    }

    // ───────────────────────────── Crear ─────────────────────────────

    public void create(Player player, Material requested, int amount) {
        if (!guard(player)) {
            return;
        }
        FileConfiguration config = plugin.getConfig();
        ItemStack hand = player.getInventory().getItemInMainHand();

        if (hand.getType().isAir()) {
            messages.send(player, "no-item-in-hand");
            return;
        }
        if (requested == null || requested.isAir() || !requested.isItem()) {
            messages.send(player, "invalid-material");
            return;
        }
        int maxAmount = config.getInt("pacts.max-request-amount", 2304);
        if (amount < 1 || amount > maxAmount) {
            messages.send(player, "invalid-amount", Placeholder.unparsed("max", String.valueOf(maxAmount)));
            return;
        }
        if (isBlacklisted(hand.getType()) || isBlacklisted(requested)) {
            messages.send(player, "blacklisted");
            return;
        }

        int limit = player.hasPermission("tradepacts.limit.bypass") ? -1 : config.getInt("pacts.max-open-per-player", 5);
        long now = System.currentTimeMillis();
        long expires = now + TimeUnit.HOURS.toMillis(config.getLong("pacts.expire-hours", 48));

        // Escrow: el objeto sale del inventario ANTES de ir a la BD.
        ItemStack offer = hand.clone();
        player.getInventory().setItemInMainHand(null);

        UUID playerId = player.getUniqueId();
        Pact draft = new Pact(0, playerId, player.getName(), ItemCodec.encode(offer),
                requested.name(), amount, PactStatus.OPEN, now, expires);
        busy.add(playerId);

        repository.insertIfUnderLimit(draft, limit).whenComplete((id, error) -> Sync.run(plugin, () -> {
            busy.remove(playerId);
            if (error != null) {
                plugin.getSLF4JLogger().error("Error creando un pacto", error);
                deliver(playerId, offer, "REFUND");
                messages.sendTo(playerId, "error");
                return;
            }
            if (id < 0) {
                deliver(playerId, offer, "REFUND");
                messages.sendTo(playerId, "limit-reached", Placeholder.unparsed("limit", String.valueOf(limit)));
                return;
            }
            messages.sendTo(playerId, "created",
                    Placeholder.unparsed("id", String.valueOf(id)),
                    Placeholder.unparsed("amount", String.valueOf(amount)),
                    Placeholder.unparsed("material", draft.materialDisplay()));
        }));
    }

    // ───────────────────────────── Cumplir ─────────────────────────────

    public void fulfill(Player taker, Pact pact) {
        if (!guard(taker)) {
            return;
        }
        if (pact.owner().equals(taker.getUniqueId())) {
            messages.send(taker, "own-pact");
            return;
        }
        Material material = pact.material();
        if (material == null) {
            messages.send(taker, "error");
            return;
        }

        // Solo se aceptan objetos "limpios" (sin nombre/encantamientos) para no entregar algo valioso por error.
        ItemStack template = new ItemStack(material);
        PlayerInventory inventory = taker.getInventory();
        if (countSimilar(inventory, template) < pact.requestAmount()) {
            messages.send(taker, "missing-items",
                    Placeholder.unparsed("amount", String.valueOf(pact.requestAmount())),
                    Placeholder.unparsed("material", pact.materialDisplay()));
            return;
        }

        List<ItemStack> payment = takeSimilar(inventory, template, pact.requestAmount());
        List<String> encoded = payment.stream().map(ItemCodec::encode).toList();
        UUID takerId = taker.getUniqueId();
        String takerName = taker.getName();
        busy.add(takerId);

        repository.claim(pact.id(), takerId, System.currentTimeMillis(), encoded)
                .whenComplete((result, error) -> Sync.run(plugin, () -> {
                    busy.remove(takerId);
                    if (error != null || result.isEmpty()) {
                        // Otro jugador ganó la carrera (o falló la BD): devolvemos el pago.
                        payment.forEach(item -> deliver(takerId, item, "REFUND"));
                        if (error != null) {
                            plugin.getSLF4JLogger().error("Error cumpliendo el pacto #" + pact.id(), error);
                        }
                        messages.sendTo(takerId, error != null ? "error" : "already-taken");
                        return;
                    }
                    Pact done = result.get();
                    deliver(takerId, ItemCodec.decode(done.offerData()), "PACT");
                    messages.sendTo(takerId, "fulfilled", Placeholder.unparsed("id", String.valueOf(done.id())));
                    messages.sendTo(done.owner(), "your-pact-fulfilled",
                            Placeholder.unparsed("player", takerName),
                            Placeholder.unparsed("id", String.valueOf(done.id())));
                }));
    }

    // ───────────────────────────── Buzón / cancelar / expirar ─────────────────────────────

    public void claimMail(Player player) {
        if (!guard(player)) {
            return;
        }
        int free = (int) Arrays.stream(player.getInventory().getStorageContents())
                .filter(item -> item == null || item.getType().isAir())
                .count();
        if (free == 0) {
            messages.send(player, "inventory-full");
            return;
        }
        UUID playerId = player.getUniqueId();
        busy.add(playerId);

        repository.takeMail(playerId, free).whenComplete((items, error) -> Sync.run(plugin, () -> {
            busy.remove(playerId);
            if (error != null) {
                plugin.getSLF4JLogger().error("Error leyendo el buzón", error);
                messages.sendTo(playerId, "error");
                return;
            }
            if (items.isEmpty()) {
                messages.sendTo(playerId, "mail-empty");
                return;
            }
            items.forEach(data -> deliver(playerId, ItemCodec.decode(data), "MAIL"));
            messages.sendTo(playerId, "mail-claimed", Placeholder.unparsed("count", String.valueOf(items.size())));
        }));
    }

    public void cancel(Player player, long pactId) {
        if (!guard(player)) {
            return;
        }
        UUID playerId = player.getUniqueId();
        boolean admin = player.hasPermission("tradepacts.admin");
        busy.add(playerId);

        repository.cancel(pactId, playerId, admin, System.currentTimeMillis())
                .whenComplete((result, error) -> Sync.run(plugin, () -> {
                    busy.remove(playerId);
                    if (error != null) {
                        plugin.getSLF4JLogger().error("Error cancelando el pacto #" + pactId, error);
                        messages.sendTo(playerId, "error");
                    } else if (result.isEmpty()) {
                        messages.sendTo(playerId, "cancel-failed");
                    } else {
                        messages.sendTo(playerId, "cancelled", Placeholder.unparsed("id", String.valueOf(pactId)));
                    }
                }));
    }

    public void expireOverdue() {
        if (!ready) {
            return;
        }
        repository.expireOverdue(System.currentTimeMillis()).whenComplete((count, error) -> {
            if (error != null) {
                plugin.getSLF4JLogger().error("Error expirando pactos", error);
            } else if (count > 0) {
                plugin.getSLF4JLogger().info("{} pacto(s) expiraron y volvieron al buzón de sus dueños.", count);
            }
        });
    }

    public void notifyMail(Player player) {
        if (!ready) {
            return;
        }
        UUID playerId = player.getUniqueId();
        repository.countMail(playerId).whenComplete((count, error) -> {
            if (error == null && count > 0) {
                Sync.run(plugin, () -> messages.sendTo(playerId, "mail-pending",
                        Placeholder.unparsed("count", String.valueOf(count))));
            }
        });
    }

    // ───────────────────────────── Menú ─────────────────────────────

    public void openBrowser(Player player, int page) {
        if (!ready) {
            messages.send(player, "not-ready");
            return;
        }
        UUID playerId = player.getUniqueId();
        int size = PactBrowserGui.PAGE_SIZE;
        // Pedimos uno extra para saber si existe una página siguiente.
        repository.listOpen(page * size, size + 1, System.currentTimeMillis())
                .whenComplete((pacts, error) -> Sync.run(plugin, () -> {
                    Player viewer = Bukkit.getPlayer(playerId);
                    if (viewer == null) {
                        return;
                    }
                    if (error != null) {
                        plugin.getSLF4JLogger().error("Error listando pactos", error);
                        messages.send(viewer, "error");
                        return;
                    }
                    boolean hasNext = pacts.size() > size;
                    List<Pact> visible = hasNext ? new ArrayList<>(pacts.subList(0, size)) : pacts;
                    viewer.openInventory(new PactBrowserGui(messages, page, visible, hasNext).getInventory());
                }));
    }

    // ───────────────────────────── Helpers ─────────────────────────────

    private boolean guard(Player player) {
        if (!ready) {
            messages.send(player, "not-ready");
            return false;
        }
        if (busy.contains(player.getUniqueId())) {
            messages.send(player, "busy");
            return false;
        }
        return true;
    }

    /** Entrega al inventario si está conectado; si no, al buzón. Lo que no cabe cae al suelo junto al jugador. */
    private void deliver(UUID playerId, ItemStack item, String reason) {
        Player player = Bukkit.getPlayer(playerId);
        if (player != null) {
            player.getInventory().addItem(item.clone()).values()
                    .forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
            return;
        }
        repository.addMail(playerId, List.of(ItemCodec.encode(item)), reason, System.currentTimeMillis())
                .exceptionally(error -> {
                    plugin.getSLF4JLogger().error("No se pudo guardar un objeto en el buzón de " + playerId, error);
                    return null;
                });
    }

    private boolean isBlacklisted(Material material) {
        return plugin.getConfig().getStringList("pacts.blacklist").stream()
                .anyMatch(name -> name.toUpperCase(Locale.ROOT).equals(material.name()));
    }

    private static int countSimilar(PlayerInventory inventory, ItemStack template) {
        int total = 0;
        for (ItemStack item : inventory.getStorageContents()) {
            if (item != null && item.isSimilar(template)) {
                total += item.getAmount();
            }
        }
        return total;
    }

    private static List<ItemStack> takeSimilar(PlayerInventory inventory, ItemStack template, int amount) {
        List<ItemStack> taken = new ArrayList<>();
        ItemStack[] contents = inventory.getStorageContents();
        int remaining = amount;
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (item == null || !item.isSimilar(template)) {
                continue;
            }
            int take = Math.min(remaining, item.getAmount());
            ItemStack part = item.clone();
            part.setAmount(take);
            taken.add(part);
            int left = item.getAmount() - take;
            if (left <= 0) {
                contents[i] = null;
            } else {
                item.setAmount(left);
            }
            remaining -= take;
        }
        inventory.setStorageContents(contents);
        return taken;
    }
}
