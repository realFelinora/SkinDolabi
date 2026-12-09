package dev.felinora.skindolabi;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** "Sohbete oyuncu adi ya da link yaz" istemi. Yazilan mesaj herkese gitmez. */
final class Istem implements Listener {
    private static final Set<String> IPTAL = Set.of("iptal", "vazgec", "vazgeç", "cancel", "q", "x");

    private final SkinDolabi plugin;
    private final Map<UUID, Integer> bekleyen = new ConcurrentHashMap<>();
    private final AtomicInteger sayac = new AtomicInteger();

    Istem(SkinDolabi plugin) {
        this.plugin = plugin;
    }

    void baslat(Player p) {
        p.closeInventory();
        int jeton = sayac.incrementAndGet();
        bekleyen.put(p.getUniqueId(), jeton);
        int sure = Math.max(10, plugin.getConfig().getInt("istem-sure-saniye", 60));
        p.sendMessage(plugin.mesaj.c("istem.cizgi"));
        p.sendMessage(plugin.mesaj.c("istem.mesaj1"));
        p.sendMessage(plugin.mesaj.c("istem.mesaj2"));
        p.sendMessage(plugin.mesaj.c("istem.mesaj3"));
        p.sendMessage(plugin.mesaj.c("istem.cizgi"));
        p.showTitle(Title.title(plugin.mesaj.c("istem.baslik"), plugin.mesaj.c("istem.alt-baslik"),
                Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(sure), Duration.ofMillis(250))));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, .7f, 1.6f);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (bekleyen.remove(p.getUniqueId(), jeton) && p.isOnline()) {
                p.clearTitle();
                plugin.mesaj.gonder(p, "istem.sure-doldu");
            }
        }, sure * 20L);
    }

    boolean bekliyor(Player p) {
        return bekleyen.containsKey(p.getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void sohbet(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (bekleyen.remove(p.getUniqueId()) == null) return;
        e.setCancelled(true);
        String yazi = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()) return;
            p.clearTitle();
            if (yazi.isEmpty() || IPTAL.contains(yazi.toLowerCase(Locale.ROOT))) {
                plugin.mesaj.gonder(p, "istem.iptal");
                return;
            }
            String[] parca = yazi.split("\\s+");
            String model = null;
            if (parca.length > 1) {
                model = SkinDolabi.model(parca[1]);
                if (model == null) {
                    plugin.mesaj.gonder(p, "model-gecersiz");
                    return;
                }
            }
            plugin.ara(p, p, parca[0], model, null, s -> plugin.sun(p, s));
        });
    }

    @EventHandler
    public void cikis(PlayerQuitEvent e) {
        bekleyen.remove(e.getPlayer().getUniqueId());
    }
}
