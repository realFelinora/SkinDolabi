package dev.felinora.skindolabi;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public final class SkinDolabi extends JavaPlugin implements Listener, TabExecutor {
    record HazirTanim(String ad, String kaynak, String model) {}

    Mesaj mesaj;
    SkinServisi servis;
    Depo depo;
    Onizleme onizleme;
    Istem istem;
    List<HazirTanim> hazirTanim = List.of();
    final List<Skin> hazir = new CopyOnWriteArrayList<>();

    /** Oyuncunun sunucuya getirdigi (veya otomatik premium) doku: sifirlayinca buna donulur. */
    private final Map<UUID, ProfileProperty> asil = new ConcurrentHashMap<>();
    private final Set<UUID> mesgul = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> sonArama = new ConcurrentHashMap<>();
    private final Map<UUID, Long> sonGiyme = new ConcurrentHashMap<>();
    private int hazirNesli;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        mesaj = new Mesaj(this);
        ayarYukle();
        servis = new SkinServisi(new File(getDataFolder(), "onbellek.yml"), getLogger(), getPluginMeta().getVersion());
        depo = new Depo(this);
        onizleme = new Onizleme(this);
        istem = new Istem(this);
        var pm = getServer().getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(onizleme, this);
        pm.registerEvents(istem, this);
        pm.registerEvents(new Menu.Dinleyici(), this);
        var k = Objects.requireNonNull(getCommand("skin"));
        k.setExecutor(this);
        k.setTabCompleter(this);
        kediSkindenTasi();
        for (Player p : Bukkit.getOnlinePlayers()) {
            depo.al(p.getUniqueId());
            for (ProfileProperty x : p.getPlayerProfile().getProperties())
                if (x.getName().equals("textures")) asil.putIfAbsent(p.getUniqueId(), x);
        }
        hazirlariCoz();
    }

    @Override
    public void onDisable() {
        if (onizleme != null) onizleme.hepsiniKaldir();
        if (depo != null) depo.hepsiniKaydetSimdi();
    }

    void ayarYukle() {
        reloadConfig();
        mesaj.yukle(getConfig().getString("dil", "tr"));
        List<HazirTanim> l = new ArrayList<>();
        for (Map<?, ?> m : getConfig().getMapList("hazir-skinler")) {
            if (!(m.get("kaynak") instanceof String kaynak)) continue;
            String ad = m.get("ad") instanceof String a ? a : kaynak;
            String model = m.get("model") instanceof String md ? model(md) : null;
            l.add(new HazirTanim(ad, kaynak, model));
        }
        hazirTanim = List.copyOf(l);
    }

    int dolapBoyutu() {
        return Math.max(1, Math.min(18, getConfig().getInt("dolap-boyutu", 18)));
    }

    /** Hazir skinleri arka planda tek tek indirir (onbellekte olanlar aninda gelir). */
    private void hazirlariCoz() {
        int nesil = ++hazirNesli;
        List<HazirTanim> tanim = hazirTanim;
        hazir.clear();
        for (int i = 0; i < tanim.size(); i++) hazir.add(null);
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            for (int i = 0; i < tanim.size(); i++) {
                if (nesil != hazirNesli || !isEnabled()) return;
                HazirTanim t = tanim.get(i);
                try {
                    Skin s = servis.bul(t.kaynak(), t.model()).adla(t.ad());
                    if (nesil == hazirNesli) hazir.set(i, s);
                } catch (SkinServisi.Hata h) {
                    getLogger().warning("Hazir skin '" + t.ad() + "' alinamadi: " + h.getMessage());
                }
            }
        });
    }

    static String model(String s) {
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "ince", "slim", "alex" -> "slim";
            case "kalin", "kalın", "genis", "geniş", "classic", "steve", "wide" -> "classic";
            default -> null;
        };
    }

    private boolean beklemeAtla(Player p) {
        return p.hasPermission("skindolabi.bekleme.atla");
    }

    // ---------- ana islemler ----------

    /**
     * Ad ya da linkten skini arka planda bulur, sonra ana thread'de sonra'yi cagirir.
     * hedef: skini alacak oyuncu; bildir: mesajlarin gidecegi kisi.
     */
    void ara(Player hedef, CommandSender bildir, String kaynak, String model, String gorunenAd, Consumer<Skin> sonra) {
        boolean link = SkinServisi.linkMi(kaynak);
        if (bildir instanceof Player bp && !bp.hasPermission(link ? "skindolabi.link" : "skindolabi.ad")) {
            mesaj.gonder(bildir, "izin-yok");
            return;
        }
        if (!link && !SkinServisi.adMi(kaynak)) {
            mesaj.gonder(bildir, "hata.gecersiz-girdi");
            return;
        }
        UUID id = hedef.getUniqueId();
        if (mesgul.contains(id)) {
            mesaj.gonder(bildir, "mesgul");
            return;
        }
        if (bildir instanceof Player bp && !beklemeAtla(bp)) {
            long kalan = sonArama.getOrDefault(bp.getUniqueId(), 0L) + getConfig().getInt("bekleme-saniye", 8) * 1000L - System.currentTimeMillis();
            if (kalan > 0) {
                mesaj.gonder(bildir, "bekle", "saniye", "" + (kalan / 1000 + 1));
                return;
            }
            sonArama.put(bp.getUniqueId(), System.currentTimeMillis());
        }
        mesgul.add(id);
        mesaj.gonder(bildir, link ? "araniyor-link" : "araniyor-ad", "ad", kaynak);
        if (bildir instanceof Player bp) bp.sendActionBar(mesaj.c("araniyor-actionbar"));
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            Skin s = null;
            SkinServisi.Hata hata = null;
            try {
                s = servis.bul(kaynak, model);
            } catch (SkinServisi.Hata h) {
                hata = h;
            }
            mesgul.remove(id);
            if (!isEnabled()) return;
            final Skin sonuc = s == null ? null
                    : s.adla(gorunenAd != null ? gorunenAd : link ? mesaj.ham("link-skini") : s.ad());
            final SkinServisi.Hata h2 = hata;
            Bukkit.getScheduler().runTask(this, () -> {
                if (sonuc == null) {
                    mesaj.hata(bildir, h2);
                    if (bildir instanceof Player bp) bp.playSound(bp.getLocation(), Sound.ENTITY_VILLAGER_NO, .8f, 1f);
                    return;
                }
                if (hedef.isOnline()) sonra.accept(sonuc);
            });
        });
    }

    /** Bulunan skini sunar: onizleme aciksa manken + butonlar, kapaliysa direkt giydirir. */
    void sun(Player p, Skin s) {
        if (getConfig().getBoolean("onizleme.acik", true)) onizle(p, s);
        else giy(p, s, true);
    }

    void onizle(Player p, Skin s) {
        p.closeInventory();
        boolean manken = onizleme.goster(p, s);
        var ayar = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(3)).build();
        Component giyB = mesaj.c("onizleme.giy-dugme")
                .hoverEvent(HoverEvent.showText(mesaj.c("onizleme.giy-ipucu")))
                .clickEvent(ClickEvent.callback(a -> {
                    if (a instanceof Player x && x.isOnline()) {
                        onizleme.kaldir(x);
                        giy(x, s, true);
                    }
                }, ayar));
        Component vazB = mesaj.c("onizleme.vazgec-dugme")
                .hoverEvent(HoverEvent.showText(mesaj.c("onizleme.vazgec-ipucu")))
                .clickEvent(ClickEvent.callback(a -> {
                    if (a instanceof Player x) {
                        onizleme.kaldir(x);
                        mesaj.gonder(x, "onizleme.vazgecildi");
                    }
                }, ayar));
        p.sendMessage(mesaj.c("onizleme.cizgi"));
        p.sendMessage(mesaj.c(manken ? "onizleme.mesaj" : "onizleme.mesaj-mankensiz", "ad", s.ad()));
        p.sendMessage(Component.text("   ").append(giyB).append(Component.text("   ")).append(vazB));
        p.sendMessage(mesaj.c("onizleme.cizgi"));
    }

    /** Skini giydirir, dolaba asar, kaydeder. Bekleme suresine takilirsa false. */
    boolean giy(Player p, Skin s, boolean efekt) {
        if (!beklemeAtla(p)) {
            long kalan = sonGiyme.getOrDefault(p.getUniqueId(), 0L) + 2000 - System.currentTimeMillis();
            if (kalan > 0) {
                mesaj.gonder(p, "bekle", "saniye", "" + (kalan / 1000 + 1));
                return false;
            }
        }
        sonGiyme.put(p.getUniqueId(), System.currentTimeMillis());
        onizleme.kaldir(p);
        uygula(p, s.ozellik());
        Depo.Veri v = depo.al(p.getUniqueId());
        v.aktif = s;
        if (p.hasPermission("skindolabi.dolap") && !Depo.ekle(v, s, dolapBoyutu()))
            mesaj.gonder(p, "dolap-dolu");
        depo.kaydet(p.getUniqueId());
        if (efekt && getConfig().getBoolean("efektler", true)) donusum(p);
        mesaj.gonder(p, "giyildi", "ad", s.ad());
        return true;
    }

    void sifirla(Player p, CommandSender bildir) {
        onizleme.kaldir(p);
        Depo.Veri v = depo.al(p.getUniqueId());
        v.aktif = null;
        depo.kaydet(p.getUniqueId());
        uygula(p, asil.get(p.getUniqueId()));
        if (getConfig().getBoolean("efektler", true)) donusum(p);
        mesaj.gonder(bildir, bildir == p ? "sifirlandi" : "sifirlandi-baskasi", "oyuncu", p.getName());
    }

    private void uygula(Player p, ProfileProperty x) {
        PlayerProfile pr = p.getPlayerProfile();
        if (x == null) pr.removeProperty("textures");
        else pr.setProperty(x);
        p.setPlayerProfile(pr);
    }

    /** Sarmal parcacik + ses: "donusum" ani. */
    private void donusum(Player p) {
        Location l = p.getLocation();
        p.getWorld().playSound(l, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1f, 1.1f);
        p.getWorld().playSound(l, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.4f);
        p.getWorld().spawnParticle(Particle.CLOUD, l.clone().add(0, 1, 0), 30, .35, .7, .35, .02);
        new BukkitRunnable() {
            int t;

            @Override
            public void run() {
                if (!p.isOnline() || t > 16) {
                    if (p.isOnline()) {
                        p.getWorld().spawnParticle(Particle.WITCH, p.getLocation().add(0, 2.1, 0), 20, .3, .1, .3, 0);
                        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, .5f, 1.8f);
                    }
                    cancel();
                    return;
                }
                Location m = p.getLocation();
                double y = t / 16.0 * 2.1;
                for (int k = 0; k < 2; k++) {
                    double a = t * 0.7 + k * Math.PI;
                    p.getWorld().spawnParticle(Particle.END_ROD, m.clone().add(Math.cos(a) * .7, y, Math.sin(a) * .7), 1, 0, 0, 0, 0);
                }
                t++;
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    // ---------- giris / cikis ----------

    @EventHandler(priority = EventPriority.HIGH)
    public void girisOncesi(AsyncPlayerPreLoginEvent e) {
        if (e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        PlayerProfile p = e.getPlayerProfile();
        UUID id = e.getUniqueId();
        asil.remove(id);
        for (ProfileProperty x : p.getProperties()) if (x.getName().equals("textures")) asil.put(id, x);
        // Crack sunucu: adi premium bir hesaba aitse onbellekteki skini hemen ver.
        if (!asil.containsKey(id) && getConfig().getBoolean("otomatik-premium-skin", true) && p.getName() != null) {
            Skin s = servis.onbellektenAd(p.getName());
            if (s != null) asil.put(id, s.ozellik());
        }
        Depo.Veri v = depo.al(id);
        ProfileProperty giyilecek = v.aktif != null ? v.aktif.ozellik() : asil.get(id);
        if (giyilecek != null) {
            p.setProperty(giyilecek);
            e.setPlayerProfile(p);
        }
    }

    @EventHandler
    public void giris(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        if (asil.containsKey(id) || !getConfig().getBoolean("otomatik-premium-skin", true)) return;
        String ad = p.getName();
        if (!SkinServisi.adMi(ad)) return;
        // Onbellekte yoktu: arka planda bulup giris sonrasi uygula.
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            Skin s;
            try {
                s = servis.addan(ad);
            } catch (Exception ex) {
                return;
            }
            Bukkit.getScheduler().runTask(this, () -> {
                if (!p.isOnline() || asil.containsKey(id)) return;
                asil.put(id, s.ozellik());
                if (depo.al(id).aktif == null) uygula(p, s.ozellik());
            });
        });
    }

    @EventHandler
    public void cikis(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        onizleme.kaldir(e.getPlayer());
        depo.cikar(id);
        asil.remove(id);
        sonArama.remove(id);
        sonGiyme.remove(id);
    }

    // ---------- eski KediSkin verisi ----------

    private void kediSkindenTasi() {
        File eski = new File(getDataFolder().getParentFile(), "KediSkin/skinler.yml");
        File isaret = new File(getDataFolder(), ".kediskin-tasindi");
        if (!eski.exists() || isaret.exists()) return;
        var y = YamlConfiguration.loadConfiguration(eski);
        int n = 0;
        for (String k : y.getKeys(false)) {
            String val = y.getString(k + ".value"), sig = y.getString(k + ".signature");
            if (val == null || sig == null) continue;
            UUID id;
            try {
                id = UUID.fromString(k);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            if (depo.dosya(id).exists()) continue;
            Depo.Veri v = depo.al(id);
            Skin s = new Skin(mesaj.ham("eski-skin"), val, sig);
            v.aktif = s;
            Depo.ekle(v, s, dolapBoyutu());
            n++;
        }
        depo.hepsiniKaydetSimdi();
        try {
            isaret.createNewFile();
        } catch (java.io.IOException ignored) {
        }
        if (n > 0) getLogger().info("KediSkin'den " + n + " oyuncunun skini tasindi.");
    }

    // ---------- komut ----------

    @Override
    public boolean onCommand(CommandSender c, Command k, String l, String[] a) {
        if (!c.hasPermission("skindolabi.kullan")) {
            mesaj.gonder(c, "izin-yok");
            return true;
        }
        if (a.length == 0) {
            if (c instanceof Player p) Menu.ana(this, p);
            else yardim(c);
            return true;
        }
        String alt = a[0].toLowerCase(Locale.ROOT);
        switch (alt) {
            case "yardim", "yardım", "help", "?" -> {
                yardim(c);
                return true;
            }
            case "yenile", "reload" -> {
                if (!c.hasPermission("skindolabi.yonetici")) {
                    mesaj.gonder(c, "izin-yok");
                    return true;
                }
                ayarYukle();
                hazirlariCoz();
                mesaj.gonder(c, "yenilendi");
                return true;
            }
            case "ver", "give", "set" -> {
                if (!c.hasPermission("skindolabi.yonetici")) {
                    mesaj.gonder(c, "izin-yok");
                    return true;
                }
                if (a.length < 3) {
                    yardim(c);
                    return true;
                }
                Player h = Bukkit.getPlayerExact(a[1]);
                if (h == null) {
                    mesaj.gonder(c, "oyuncu-cevrimdisi", "oyuncu", a[1]);
                    return true;
                }
                if (sifirMi(a[2])) {
                    sifirla(h, c);
                    return true;
                }
                String model = a.length > 3 ? model(a[3]) : null;
                ara(h, c, a[2], model, null, s -> {
                    giy(h, s, true);
                    if (c != h) mesaj.gonder(c, "verildi", "oyuncu", h.getName(), "ad", s.ad());
                });
                return true;
            }
            default -> {
            }
        }
        if (!(c instanceof Player p)) {
            yardim(c);
            return true;
        }
        if (sifirMi(alt)) {
            sifirla(p, p);
            return true;
        }
        if ((alt.equals("url") || alt.equals("link")) && a.length >= 2) a = Arrays.copyOfRange(a, 1, a.length);
        String model = null;
        if (a.length >= 2) {
            model = model(a[1]);
            if (model == null) {
                mesaj.gonder(p, "model-gecersiz");
                return true;
            }
        }
        ara(p, p, a[0], model, null, s -> sun(p, s));
        return true;
    }

    private static boolean sifirMi(String s) {
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "sifirla", "sıfırla", "reset", "kaldir", "kaldır" -> true;
            default -> false;
        };
    }

    private void yardim(CommandSender c) {
        for (Component satir : mesaj.liste("yardim")) c.sendMessage(satir);
        if (c.hasPermission("skindolabi.yonetici"))
            for (Component satir : mesaj.liste("yardim-yonetici")) c.sendMessage(satir);
    }

    @Override
    public List<String> onTabComplete(CommandSender c, Command k, String l, String[] a) {
        List<String> o = new ArrayList<>();
        if (a.length == 1) {
            o.addAll(List.of("sifirla", "yardim", "https://"));
            if (c.hasPermission("skindolabi.yonetici")) o.addAll(List.of("ver", "yenile"));
            for (Player p : Bukkit.getOnlinePlayers()) o.add(p.getName());
        } else if (a[0].equalsIgnoreCase("ver") && c.hasPermission("skindolabi.yonetici")) {
            if (a.length == 2) for (Player p : Bukkit.getOnlinePlayers()) o.add(p.getName());
            else if (a.length == 3) o.addAll(List.of("sifirla", "https://"));
            else if (a.length == 4) o.addAll(List.of("ince", "kalin"));
        } else if (a.length == 2 && SkinServisi.linkMi(a[0])) {
            o.addAll(List.of("ince", "kalin"));
        }
        String son = a[a.length - 1].toLowerCase(Locale.ROOT);
        o.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(son));
        return o;
    }
}
