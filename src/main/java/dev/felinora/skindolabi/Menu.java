package dev.felinora.skindolabi;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Sandik menuleri: ana dolap ekrani ve hazir skinler. */
final class Menu implements InventoryHolder {
    private final Inventory inv;
    private final Map<Integer, Consumer<ClickType>> eylem = new HashMap<>();

    private Menu(int boyut, Component baslik) {
        inv = Bukkit.createInventory(this, boyut, baslik);
    }

    @Override
    public Inventory getInventory() {
        return inv;
    }

    private void koy(int slot, ItemStack i, Consumer<ClickType> e) {
        inv.setItem(slot, i);
        if (e != null) eylem.put(slot, e);
    }

    // ---------- esya yardimcilari ----------

    private static ItemStack oge(Material m, Component ad, List<Component> lore) {
        ItemStack i = new ItemStack(m);
        i.editMeta(meta -> {
            meta.displayName(ad);
            if (lore != null && !lore.isEmpty()) meta.lore(lore);
            meta.addItemFlags(ItemFlag.values());
        });
        return i;
    }

    private static ItemStack kafa(Skin s, Component ad, List<Component> lore) {
        ItemStack i = oge(Material.PLAYER_HEAD, ad, lore);
        i.editMeta(SkullMeta.class, m -> m.setPlayerProfile(s.profil()));
        return i;
    }

    private static ItemStack cam(Material m) {
        return oge(m, Component.text(" "), null);
    }

    // ---------- ana ekran ----------
    //  0- 8  cerceve, 4 = su anki skin
    // 11/13/15 Skin Bul / Hazir Skinler / Sifirla
    // 18-26  "DOLABIN" ayraci
    // 27-44  dolap (18 aski)
    // 45-53  cerceve, 49 kapat, 53 yardim

    static void ana(SkinDolabi pl, Player p) {
        Mesaj ms = pl.mesaj;
        Depo.Veri v = pl.depo.al(p.getUniqueId());
        Menu m = new Menu(54, ms.c("menu.baslik"));
        for (int i = 0; i < 9; i++) m.koy(i, cam(Material.BLACK_STAINED_GLASS_PANE), null);
        for (int i = 45; i < 54; i++) m.koy(i, cam(Material.BLACK_STAINED_GLASS_PANE), null);
        for (int i = 18; i < 27; i++) m.koy(i, cam(Material.GRAY_STAINED_GLASS_PANE), null);
        for (int i = 9; i < 18; i++) m.koy(i, cam(Material.PURPLE_STAINED_GLASS_PANE), null);

        String simdiki = v.aktif != null ? v.aktif.ad() : ms.ham("menu.varsayilan-skin");
        ItemStack bas = oge(Material.PLAYER_HEAD, ms.oge("menu.simdiki", "ad", simdiki), ms.liste("menu.simdiki-lore", "ad", simdiki));
        bas.editMeta(SkullMeta.class, sm -> sm.setPlayerProfile(p.getPlayerProfile()));
        m.koy(4, bas, null);

        m.koy(11, oge(Material.NAME_TAG, ms.oge("menu.bul"), ms.liste("menu.bul-lore")), t -> pl.istem.baslat(p));
        if (!pl.hazirTanim.isEmpty())
            m.koy(13, oge(Material.BOOKSHELF, ms.oge("menu.hazir"), ms.liste("menu.hazir-lore", "sayi", "" + pl.hazirTanim.size())),
                    t -> hazir(pl, p));
        m.koy(15, oge(Material.BARRIER, ms.oge("menu.sifirla"), ms.liste("menu.sifirla-lore")), t -> {
            pl.sifirla(p, p);
            ana(pl, p);
        });
        m.koy(22, oge(Material.ARMOR_STAND, ms.oge("menu.dolap-baslik", "dolu", "" + v.dolap.size(), "boyut", "" + pl.dolapBoyutu()),
                ms.liste("menu.dolap-baslik-lore")), null);

        boolean dolapIzni = p.hasPermission("skindolabi.dolap");
        int boyut = pl.dolapBoyutu();
        List<Depo.Oge> liste;
        synchronized (v.dolap) {
            liste = List.copyOf(v.dolap);
        }
        for (int i = 0; i < 18; i++) {
            int slot = 27 + i;
            if (i >= boyut) {
                m.koy(slot, cam(Material.BLACK_STAINED_GLASS_PANE), null);
                continue;
            }
            if (i >= liste.size()) {
                m.koy(slot, oge(Material.LIGHT_GRAY_STAINED_GLASS_PANE, ms.oge("menu.bos-aski"), ms.liste("menu.bos-aski-lore")), null);
                continue;
            }
            Depo.Oge o = liste.get(i);
            boolean giyili = o.skin.ayni(v.aktif);
            Component ad = ms.oge(o.sabit ? "menu.dolap-ad-sabit" : "menu.dolap-ad", "ad", o.skin.ad());
            ItemStack k = kafa(o.skin, ad, ms.liste(giyili ? "menu.dolap-lore-giyili" : "menu.dolap-lore"));
            if (giyili) k.editMeta(meta -> meta.setEnchantmentGlintOverride(true));
            m.koy(slot, k, t -> {
                if (!dolapIzni) {
                    ms.gonder(p, "izin-yok");
                    return;
                }
                switch (t) {
                    case LEFT -> {
                        if (pl.giy(p, o.skin, true)) ana(pl, p);
                    }
                    case RIGHT -> pl.onizle(p, o.skin);
                    case SHIFT_LEFT -> {
                        o.sabit = !o.sabit;
                        pl.depo.kaydet(p.getUniqueId());
                        ana(pl, p);
                    }
                    case SHIFT_RIGHT -> {
                        v.dolap.remove(o);
                        pl.depo.kaydet(p.getUniqueId());
                        p.playSound(p.getLocation(), Sound.ENTITY_ITEM_FRAME_REMOVE_ITEM, 1f, 1f);
                        ana(pl, p);
                    }
                    default -> {
                    }
                }
            });
        }

        m.koy(49, oge(Material.OAK_DOOR, ms.oge("menu.kapat"), null), t -> p.closeInventory());
        m.koy(53, oge(Material.KNOWLEDGE_BOOK, ms.oge("menu.yardim"), ms.liste("menu.yardim-lore")), null);
        p.openInventory(m.inv);
    }

    // ---------- hazir skinler ----------

    static void hazir(SkinDolabi pl, Player p) {
        Mesaj ms = pl.mesaj;
        Menu m = new Menu(54, ms.c("menu.hazir-baslik"));
        for (int i = 45; i < 54; i++) m.koy(i, cam(Material.BLACK_STAINED_GLASS_PANE), null);
        int n = Math.min(45, pl.hazirTanim.size());
        for (int i = 0; i < n; i++) {
            Skin s = pl.hazir.get(i);
            if (s == null) {
                String ad = pl.hazirTanim.get(i).ad();
                m.koy(i, oge(Material.SKELETON_SKULL, ms.oge("menu.hazir-yukleniyor", "ad", ad), null), null);
                continue;
            }
            m.koy(i, kafa(s, ms.oge("menu.hazir-ad", "ad", s.ad()), ms.liste("menu.hazir-oge-lore")), t -> {
                if (t == ClickType.LEFT || t == ClickType.SHIFT_LEFT) pl.giy(p, s, true);
                else if (t == ClickType.RIGHT || t == ClickType.SHIFT_RIGHT) pl.onizle(p, s);
            });
        }
        m.koy(49, oge(Material.ARROW, ms.oge("menu.geri"), null), t -> ana(pl, p));
        p.openInventory(m.inv);
    }

    // ---------- tiklama dinleyicisi ----------

    static final class Dinleyici implements Listener {
        @EventHandler
        public void tikla(InventoryClickEvent e) {
            if (!(e.getView().getTopInventory().getHolder(false) instanceof Menu m)) return;
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            if (!(e.getWhoClicked() instanceof Player p)) return;
            Consumer<ClickType> a = m.eylem.get(e.getSlot());
            if (a == null) return;
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, .5f, 1.2f);
            a.accept(e.getClick());
        }

        @EventHandler
        public void surukle(InventoryDragEvent e) {
            if (e.getView().getTopInventory().getHolder(false) instanceof Menu) e.setCancelled(true);
        }
    }
}
