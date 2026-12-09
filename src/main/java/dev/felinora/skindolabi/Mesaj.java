package dev.felinora.skindolabi;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** diller/<dil>.yml dosyasindan MiniMessage bicimli metinler. */
final class Mesaj {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private final JavaPlugin plugin;
    private YamlConfiguration dil = new YamlConfiguration();
    private YamlConfiguration yedek = new YamlConfiguration();

    Mesaj(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void yukle(String kod) {
        for (String d : new String[]{"tr", "en"}) {
            if (!new File(plugin.getDataFolder(), "diller/" + d + ".yml").exists())
                plugin.saveResource("diller/" + d + ".yml", false);
        }
        File f = new File(plugin.getDataFolder(), "diller/" + kod + ".yml");
        if (!f.exists()) {
            plugin.getLogger().warning("diller/" + kod + ".yml yok, tr kullaniliyor.");
            f = new File(plugin.getDataFolder(), "diller/tr.yml");
        }
        dil = YamlConfiguration.loadConfiguration(f);
        String ic = kod.equals("en") ? "en" : "tr";
        var in = plugin.getResource("diller/" + ic + ".yml");
        if (in != null) yedek = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
    }

    String ham(String k) {
        String s = dil.getString(k);
        return s != null ? s : yedek.getString(k, k);
    }

    private static TagResolver yer(String... kv) {
        var b = TagResolver.builder();
        for (int i = 0; i + 1 < kv.length; i += 2) b.resolver(Placeholder.unparsed(kv[i], kv[i + 1] == null ? "" : kv[i + 1]));
        return b.build();
    }

    Component c(String k, String... kv) {
        return MM.deserialize(ham(k), yer(kv));
    }

    /** Esya adi/aciklamasi: Minecraft varsayilan italik yazisini kapatir. */
    Component oge(String k, String... kv) {
        return c(k, kv).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    List<Component> liste(String k, String... kv) {
        List<String> satirlar = dil.isList(k) ? dil.getStringList(k) : yedek.getStringList(k);
        List<Component> l = new ArrayList<>();
        TagResolver r = yer(kv);
        for (String s : satirlar) l.add(MM.deserialize(s, r).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        return l;
    }

    void gonder(CommandSender s, String k, String... kv) {
        s.sendMessage(c("onek").append(c(k, kv)));
    }

    void hata(CommandSender s, SkinServisi.Hata h) {
        gonder(s, "hata." + h.getMessage(), h.degerler);
    }
}
