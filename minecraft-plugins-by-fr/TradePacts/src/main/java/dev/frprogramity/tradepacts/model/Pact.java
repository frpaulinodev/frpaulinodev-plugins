package dev.frprogramity.tradepacts.model;

import org.bukkit.Material;

import java.util.Locale;
import java.util.UUID;

/**
 * Un pacto: el dueño deja {@code offerData} en depósito y pide
 * {@code requestAmount} unidades de {@code requestMaterial}.
 */
public record Pact(
        long id,
        UUID owner,
        String ownerName,
        String offerData,
        String requestMaterial,
        int requestAmount,
        PactStatus status,
        long createdAt,
        long expiresAt
) {

    public Material material() {
        return Material.matchMaterial(requestMaterial);
    }

    public String materialDisplay() {
        return requestMaterial.toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
