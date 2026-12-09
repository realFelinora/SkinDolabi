package dev.felinora.skindolabi;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Oyuncunun karsisinda donen, yalnizca ona gorunen manken. */
final class Onizleme implements Listener {
    private record Aktif(Mannequin manken, Skin skin, BukkitTask gorev) {}

    private final SkinDolabi plugin;
    private final Map<UUID, Aktif> aktifler = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> sahipler = new ConcurrentHashMap<>();

    Onizleme(SkinDolabi plugin) {
        this.plugin = plugin;
    }

    /** Manken cikabildiyse true; yer yoksa false. */
    boolean goster(Player p, Skin s) {
        kaldir(p);
        Location yer = yerBul(p);
        if (yer == null) return false;
        int sure = Math.max(5, plugin.getConfig().getInt("onizleme.sure-saniye", 30)) * 20;
        Mannequin m = p.getWorld().spawn(yer, Mannequin.class, e -> {
            e.setVisibleByDefault(false);
            e.setPersistent(false);
            e.setInvulnerable(true);
            e.setImmovable(true);
            e.setGravity(false);
            e.setSilent(true);
            e.setProfile(ResolvableProfile.resolvableProfile(s.profil()));
            e.customName(plugin.mesaj.c("onizleme.manken-ad", "ad", s.ad()));
            e.setCustomNameVisible(true);
            e.setDescription(plugin.mesaj.c("onizleme.manken-alt"));
        });
        p.showEntity(plugin, m);
        p.spawnParticle(Particle.POOF, yer.clone().add(0, 1, 0), 25, .3, .6, .3, .02);
        p.playSound(yer, Sound.ENTITY_ILLUSIONER_PREPARE_MIRROR, .8f, 1.4f);

        final float[] yaw = {yer.getYaw()};
        final int[] tik = {0};
        BukkitTask g = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            tik[0] += 2;
            if (!p.isOnline() || !m.isValid() || tik[0] >= sure
                    || !p.getWorld().equals(m.getWorld()) || p.getLocation().distanceSquared(m.getLocation()) > 16 * 16) {
                kaldir(p);
                return;
            }
            // Ilk saniye oyuncuya bakar, sonra yavasca doner ki sirti da gorulsun.
            if (tik[0] > 20) yaw[0] += 5f;
            m.setRotation(yaw[0], 0);
            m.setBodyYaw(yaw[0]);
            if (tik[0] % 10 == 0) p.spawnParticle(Particle.END_ROD, m.getLocation().add(0, 2.2, 0), 1, .25, .05, .25, 0);
        }, 2L, 2L);
        Aktif eski = aktifler.put(p.getUniqueId(), new Aktif(m, s, g));
        if (eski != null) temizle(eski);
        sahipler.put(m.getUniqueId(), p.getUniqueId());
        return true;
    }

    /** Oyuncunun 2.5 (olmazsa 1.5) blok onunde, iki blok bos bir yer. */
    private static Location yerBul(Player p) {
        Location ayak = p.getLocation();
        Vector yon = ayak.getDirection().setY(0);
        if (yon.lengthSquared() < 1e-4) yon = new Vector(0, 0, 1);
        yon.normalize();
        for (double d : new double[]{2.5, 1.8}) {
            Location l = ayak.clone().add(yon.clone().multiply(d));
            if (!l.getBlock().isPassable() || !l.clone().add(0, 1, 0).getBlock().isPassable()) continue;
            l.setYaw(ayak.getYaw() + 180f);
            l.setPitch(0);
            return l;
        }
        return null;
    }

    Skin skin(Player p) {
        Aktif a = aktifler.get(p.getUniqueId());
        return a == null ? null : a.skin();
    }

    void kaldir(Player p) {
        Aktif a = aktifler.remove(p.getUniqueId());
        if (a != null) temizle(a);
    }

    private void temizle(Aktif a) {
        a.gorev().cancel();
        sahipler.remove(a.manken().getUniqueId());
        if (a.manken().isValid()) {
            for (Player p : a.manken().getWorld().getPlayers())
                if (p.canSee(a.manken())) p.spawnParticle(Particle.POOF, a.manken().getLocation().add(0, 1, 0), 15, .3, .6, .3, .01);
            a.manken().remove();
        }
    }

    void hepsiniKaldir() {
        for (Aktif a : aktifler.values()) temizle(a);
        aktifler.clear();
    }

    // Mankene sag tiklamak = giy.
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void tikla(PlayerInteractEntityEvent e) {
        if (!sahipler.containsKey(e.getRightClicked().getUniqueId())) return;
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        mankenTiklandi(e.getPlayer(), e.getRightClicked());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void tiklaAt(PlayerInteractAtEntityEvent e) {
        if (sahipler.containsKey(e.getRightClicked().getUniqueId())) e.setCancelled(true);
    }

    private void mankenTiklandi(Player p, Entity m) {
        UUID sahip = sahipler.get(m.getUniqueId());
        if (!p.getUniqueId().equals(sahip)) return;
        Skin s = skin(p);
        kaldir(p);
        if (s != null) plugin.giy(p, s, true);
    }

    @EventHandler(ignoreCancelled = true)
    public void hasar(EntityDamageEvent e) {
        if (sahipler.containsKey(e.getEntity().getUniqueId())) e.setCancelled(true);
    }
}
