package dev.frprogramity.lagsentinel.alert;

import org.slf4j.Logger;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * Envía embeds a un webhook de Discord con el HttpClient de Java (100 % asíncrono,
 * sin librerías externas). La URL vive solo en config.yml del servidor.
 */
public final class DiscordWebhook {

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final Logger logger;

    public DiscordWebhook(Logger logger) {
        this.logger = logger;
    }

    public CompletableFuture<Void> send(String url, String mention, String title, String description, int color) {
        if (url == null || url.isBlank()) {
            return CompletableFuture.completedFuture(null);
        }
        if (!url.startsWith("https://discord.com/api/webhooks/") && !url.startsWith("https://discordapp.com/api/webhooks/")) {
            logger.warn("discord.webhook-url no parece un webhook de Discord; no se envió la alerta.");
            return CompletableFuture.completedFuture(null);
        }

        String json = "{"
                + "\"content\":" + quote(mention == null ? "" : mention) + ","
                + "\"embeds\":[{"
                + "\"title\":" + quote(title) + ","
                + "\"description\":" + quote(description) + ","
                + "\"color\":" + color + ","
                + "\"footer\":{\"text\":\"LagSentinel · by FR\"}"
                + "}]}";

        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();

        return client.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                .thenAccept(response -> {
                    if (response.statusCode() >= 300) {
                        logger.warn("Discord respondió {} al enviar la alerta.", response.statusCode());
                    }
                })
                .exceptionally(error -> {
                    logger.warn("No se pudo contactar a Discord: {}", error.getMessage());
                    return null;
                });
    }

    /** Escapa texto para JSON (comillas, barras y caracteres de control). */
    static String quote(String text) {
        StringBuilder out = new StringBuilder(text.length() + 2).append('"');
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
