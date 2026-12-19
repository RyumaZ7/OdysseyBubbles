package com.odyssey.bubbles;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class OdysseyBubbles extends JavaPlugin implements Listener {

    private record Bubble(TextDisplay display, BukkitTask task) {}

    private final Map<UUID, Bubble> bubbles = new HashMap<>();
    private volatile boolean normalChat = true;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        normalChat = getConfig().getBoolean("normal-chat", true);
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        for (UUID id : Map.copyOf(bubbles).keySet()) {
            remove(id);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("odysseybubbles.admin")) {
            sender.sendMessage(Component.text("Sem permissão.", NamedTextColor.RED));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            normalChat = getConfig().getBoolean("normal-chat", true);
            sender.sendMessage(Component.text("OdysseyBubbles recarregado.", NamedTextColor.GREEN));
        } else {
            sender.sendMessage(Component.text("Uso: /odysseybubbles reload", NamedTextColor.GRAY));
        }
        return true;
    }

    // Se normal-chat for false, os jogadores deixam de receber a mensagem no chat
    // (o console continua recebendo, para o log). A bolha continua funcionando.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChatHide(AsyncChatEvent event) {
        if (normalChat) return;
        event.viewers().removeIf(audience -> audience instanceof Player);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!player.hasPermission("odysseybubbles.show")) return;
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        Bukkit.getScheduler().runTask(this, () -> {
            if (player.isOnline()) show(player, text);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        remove(event.getEntity().getUniqueId());
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        remove(event.getPlayer().getUniqueId());
    }

    private void show(Player player, String raw) {
        UUID id = player.getUniqueId();
        remove(id);

        int max = Math.max(5, getConfig().getInt("max-characters", 60));
        String text = raw.strip();
        if (text.isEmpty()) return;
        if (text.length() > max) text = text.substring(0, max - 1) + "…";
        final String full = text;

        TextColor parsed = TextColor.fromHexString(getConfig().getString("text-color", "#FFFFFF"));
        final TextColor color = parsed != null ? parsed : NamedTextColor.WHITE;

        float offset = (float) getConfig().getDouble("height-offset", 0.55);
        float scale = (float) getConfig().getDouble("scale", 1.0);
        int lineWidth = getConfig().getInt("line-width", 160);
        int opacity = Math.max(0, Math.min(255, getConfig().getInt("background-opacity", 110)));
        float viewRange = (float) getConfig().getDouble("view-range", 24);

        TextDisplay display = player.getWorld().spawn(player.getLocation(), TextDisplay.class, td -> {
            td.setPersistent(false);
            td.setBillboard(Display.Billboard.CENTER);
            td.setAlignment(TextDisplay.TextAlignment.CENTER);
            td.setShadowed(true);
            td.setSeeThrough(false);
            td.setLineWidth(lineWidth);
            td.setBackgroundColor(Color.fromARGB(opacity, 0, 0, 0));
            td.setViewRange(viewRange / 64f);
            td.setTransformation(new Transformation(
                    new Vector3f(0f, offset, 0f),
                    new AxisAngle4f(),
                    new Vector3f(scale, scale, scale),
                    new AxisAngle4f()));
            td.text(Component.text(" "));
        });

        player.addPassenger(display);
        if (!getConfig().getBoolean("show-to-self", false)) {
            player.hideEntity(this, display);
        }

        final int dotsTicks = Math.max(0, getConfig().getInt("typing-dots-ticks", 24));
        final int cps = Math.max(1, getConfig().getInt("chars-per-step", 1));
        final int stepTicks = Math.max(1, getConfig().getInt("step-ticks", 2));
        final int holdTicks = Math.max(0, getConfig().getInt("hold-seconds", 4)) * 20;
        final int typeTicks = ((full.length() + cps - 1) / cps) * stepTicks;
        final int totalTicks = dotsTicks + typeTicks + holdTicks;

        BukkitTask task = new BukkitRunnable() {
            int tick = 0;
            String last = "";

            @Override
            public void run() {
                if (!display.isValid() || !player.isOnline()) {
                    remove(id);
                    return;
                }
                String shown;
                if (tick < dotsTicks) {
                    shown = ".".repeat((tick / 6) % 3 + 1);
                } else {
                    int typed = tick - dotsTicks;
                    int chars = Math.min(full.length(), (typed / stepTicks + 1) * cps);
                    shown = full.substring(0, chars);
                }
                if (!shown.equals(last)) {
                    display.text(Component.text(shown, color));
                    last = shown;
                }
                tick++;
                if (tick > totalTicks) remove(id);
            }
        }.runTaskTimer(this, 0L, 1L);

        bubbles.put(id, new Bubble(display, task));
    }

    private void remove(UUID id) {
        Bubble bubble = bubbles.remove(id);
        if (bubble == null) return;
        bubble.task().cancel();
        if (bubble.display().isValid()) bubble.display().remove();
    }
}
