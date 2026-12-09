package dev.felinora.skindolabi;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Oyuncu basina oyuncular/<uuid>.yml: giyili skin + dolap. Degisiklikler ana thread'de yapilir. */
final class Depo {
    static final class Oge {
        final Skin skin;
        boolean sabit;

        Oge(Skin skin, boolean sabit) {
            this.skin = skin;
            this.sabit = sabit;
        }
    }

    static final class Veri {
        volatile Skin aktif;
        final List<Oge> dolap = Collections.synchronizedList(new ArrayList<>());
    }

    private final JavaPlugin plugin;
    private final File klasor;
    private final Map<UUID, Veri> bellek = new ConcurrentHashMap<>();

    Depo(JavaPlugin plugin) {
        this.plugin = plugin;
        this.klasor = new File(plugin.getDataFolder(), "oyuncular");
        klasor.mkdirs();
    }

    File dosya(UUID id) {
        return new File(klasor, id + ".yml");
    }

    Veri al(UUID id) {
        return bellek.computeIfAbsent(id, this::yukle);
    }

    private Veri yukle(UUID id) {
        Veri v = new Veri();
        File f = dosya(id);
        if (!f.exists()) return v;
        var y = YamlConfiguration.loadConfiguration(f);
        v.aktif = skinOku(y.getConfigurationSection("aktif") == null ? null : y.getConfigurationSection("aktif").getValues(false));
        for (Map<?, ?> m : y.getMapList("dolap")) {
            Skin s = skinOku(m);
            if (s != null) v.dolap.add(new Oge(s, Boolean.TRUE.equals(m.get("sabit"))));
        }
        return v;
    }

    private static Skin skinOku(Map<?, ?> m) {
        if (m == null || !(m.get("value") instanceof String val) || !(m.get("signature") instanceof String sig)) return null;
        return new Skin(m.get("ad") instanceof String a ? a : "?", val, sig);
    }

    private static Map<String, Object> skinYaz(Skin s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ad", s.ad());
        m.put("value", s.value());
        m.put("signature", s.signature());
        return m;
    }

    private YamlConfiguration anlik(Veri v) {
        var y = new YamlConfiguration();
        if (v.aktif != null) y.createSection("aktif", skinYaz(v.aktif));
        List<Map<String, Object>> l = new ArrayList<>();
        synchronized (v.dolap) {
            for (Oge o : v.dolap) {
                var m = skinYaz(o.skin);
                m.put("sabit", o.sabit);
                l.add(m);
            }
        }
        y.set("dolap", l);
        return y;
    }

    /** Veriyi ana thread'de kopyalar, diske arka planda yazar. */
    void kaydet(UUID id) {
        Veri v = bellek.get(id);
        if (v == null) return;
        var y = anlik(v);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> yaz(id, y));
    }

    private synchronized void yaz(UUID id, YamlConfiguration y) {
        try {
            y.save(dosya(id));
        } catch (IOException e) {
            plugin.getLogger().warning(id + " kaydedilemedi: " + e);
        }
    }

    void cikar(UUID id) {
        kaydet(id);
        bellek.remove(id);
    }

    void hepsiniKaydetSimdi() {
        bellek.forEach((id, v) -> yaz(id, anlik(v)));
    }

    /**
     * Skini dolabin basina koyar (zaten varsa basa tasir, sabitligi korur).
     * Yer kalmazsa en eski sabitlenmemis atilir; hepsi sabitse false.
     */
    static boolean ekle(Veri v, Skin s, int boyut) {
        synchronized (v.dolap) {
            boolean sabit = false;
            for (Iterator<Oge> it = v.dolap.iterator(); it.hasNext(); ) {
                Oge o = it.next();
                if (o.skin.ayni(s)) {
                    sabit = o.sabit;
                    it.remove();
                }
            }
            v.dolap.add(0, new Oge(s, sabit));
            while (v.dolap.size() > boyut) {
                int sil = -1;
                for (int i = v.dolap.size() - 1; i > 0; i--)
                    if (!v.dolap.get(i).sabit) {
                        sil = i;
                        break;
                    }
                if (sil < 0) {
                    v.dolap.remove(0);
                    return false;
                }
                v.dolap.remove(sil);
            }
            return true;
        }
    }
}
