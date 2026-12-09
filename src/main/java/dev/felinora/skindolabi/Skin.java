package dev.felinora.skindolabi;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

/** Mojang imzali bir skin dokusu ve oyuncuya gosterilen adi. */
public record Skin(String ad, String value, String signature) {

    Skin adla(String yeniAd) {
        return new Skin(yeniAd, value, signature);
    }

    ProfileProperty ozellik() {
        return new ProfileProperty("textures", value, signature);
    }

    /** Kafa ve manken icin sahte profil (uuid dokudan uretilir, hep ayni kalir). */
    PlayerProfile profil() {
        PlayerProfile p = Bukkit.createProfile(UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8)), "SkinDolabi");
        p.setProperty(ozellik());
        return p;
    }

    /** Ayni resim farkli imzayla gelebilir; karsilastirma doku adresiyle yapilir. */
    String dokuUrl() {
        try {
            String json = new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
            return JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("textures")
                    .getAsJsonObject("SKIN").get("url").getAsString();
        } catch (RuntimeException e) {
            return value;
        }
    }

    boolean ayni(Skin o) {
        return o != null && dokuUrl().equals(o.dokuUrl());
    }
}
