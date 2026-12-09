package dev.felinora.skindolabi;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/** Ag isleri ve onbellek. bul/addan/urlden ana thread DISINDA cagrilmali. */
final class SkinServisi {

    /** Oyuncuya gosterilecek hata: mesaj = dil dosyasindaki "hata.<anahtar>". */
    static final class Hata extends Exception {
        final String[] degerler;

        Hata(String anahtar, String... degerler) {
            super(anahtar, null, false, false);
            this.degerler = degerler;
        }
    }

    private record Kayit(String ad, String value, String signature, long zaman) {
        Skin skin() { return new Skin(ad, value, signature); }
    }

    private static final String MINESKIN = "https://api.mineskin.org/v2/";
    private static final int MAX = 512 * 1024;
    private static final long AD_OMRU = Duration.ofHours(6).toMillis();
    private static final Pattern AD = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Pattern IMGUR =
            Pattern.compile("https?://(?:www\\.|m\\.|i\\.)?imgur\\.com/([A-Za-z0-9]{5,10})(?:\\.[A-Za-z]{3,4})?(?:[?#].*)?");
    private static final Pattern IMGUR_ALBUM =
            Pattern.compile("https?://(?:www\\.|m\\.)?imgur\\.com/(?:a|gallery|t)/.*");
    private static final Pattern NAMEMC =
            Pattern.compile("https?://(?:[a-z-]+\\.)?namemc\\.com/(?:skin|texture)/([0-9a-f]{16})(?:\\.png)?(?:[/?#].*)?");

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final Map<String, Kayit> adlar = new ConcurrentHashMap<>();
    private final Map<String, Kayit> resimler = new ConcurrentHashMap<>();
    private final File dosya;
    private final Logger log;
    private final String surum;

    SkinServisi(File dosya, Logger log, String surum) {
        this.dosya = dosya;
        this.log = log;
        this.surum = surum;
        var y = YamlConfiguration.loadConfiguration(dosya);
        oku(y.getConfigurationSection("adlar"), adlar);
        oku(y.getConfigurationSection("resimler"), resimler);
    }

    private static void oku(ConfigurationSection b, Map<String, Kayit> m) {
        if (b == null) return;
        for (String k : b.getKeys(false)) {
            var s = b.getConfigurationSection(k);
            if (s == null || s.getString("value") == null || s.getString("signature") == null) continue;
            m.put(k, new Kayit(s.getString("ad", k), s.getString("value"), s.getString("signature"), s.getLong("zaman")));
        }
    }

    synchronized void kaydet() {
        var y = new YamlConfiguration();
        y.options().setHeader(java.util.List.of("SkinDolabi onbellegi: elle duzenleme, silersen yeniden indirilir."));
        for (var g : new Object[][]{{"adlar", adlar}, {"resimler", resimler}}) {
            @SuppressWarnings("unchecked") var m = (Map<String, Kayit>) g[1];
            m.forEach((k, v) -> {
                String yol = g[0] + "." + k;
                y.set(yol + ".ad", v.ad());
                y.set(yol + ".value", v.value());
                y.set(yol + ".signature", v.signature());
                y.set(yol + ".zaman", v.zaman());
            });
        }
        try {
            y.save(dosya);
        } catch (IOException e) {
            log.warning("onbellek.yml kaydedilemedi: " + e);
        }
    }

    static boolean adMi(String s) {
        return AD.matcher(s).matches();
    }

    static boolean linkMi(String s) {
        return s.contains("://");
    }

    /** Agsiz, hizli: giriste kullanilir. Eski de olsa doner. */
    Skin onbellektenAd(String ad) {
        Kayit k = adlar.get(ad.toLowerCase(Locale.ROOT));
        return k == null ? null : k.skin();
    }

    Skin bul(String kaynak, String model) throws Hata {
        try {
            if (linkMi(kaynak)) return urlden(kaynak, model);
            if (!adMi(kaynak)) throw new Hata("gecersiz-girdi");
            return addan(kaynak);
        } catch (Hata h) {
            throw h;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Hata("beklenmeyen");
        } catch (Exception e) {
            log.log(java.util.logging.Level.WARNING, "Skin alinirken beklenmeyen hata", e);
            throw new Hata("beklenmeyen");
        }
    }

    private HttpRequest.Builder istek(URI u) {
        return HttpRequest.newBuilder(u).timeout(Duration.ofSeconds(25)).header("User-Agent", "SkinDolabi/" + surum);
    }

    // ---------- premium oyuncu adi ----------

    Skin addan(String ad) throws Exception {
        String anahtar = ad.toLowerCase(Locale.ROOT);
        Kayit eski = adlar.get(anahtar);
        if (eski != null && System.currentTimeMillis() - eski.zaman() < AD_OMRU) return eski.skin();
        try {
            String[] idAd = uuidBul(ad);
            var r = http.send(istek(URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + idAd[0] + "?unsigned=false")).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) throw new Hata("mojang", "kod", "" + r.statusCode());
            for (JsonElement e : JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonArray("properties")) {
                JsonObject o = e.getAsJsonObject();
                if (o.get("name").getAsString().equals("textures")) {
                    var k = new Kayit(idAd[1], o.get("value").getAsString(), o.get("signature").getAsString(), System.currentTimeMillis());
                    adlar.put(anahtar, k);
                    kaydet();
                    return k.skin();
                }
            }
            throw new Hata("skin-yok", "ad", idAd[1]);
        } catch (Hata h) {
            // Mojang gecici olarak cevap vermezse eski kayit is gorur.
            if (eski != null && !h.getMessage().equals("oyuncu-yok")) return eski.skin();
            throw h;
        } catch (IOException e) {
            if (eski != null) return eski.skin();
            throw new Hata("mojang", "kod", "-");
        }
    }

    /** [uuid, dogru yazilmis ad]; ilk adres sorun cikarirsa ikinci adres denenir. */
    private String[] uuidBul(String ad) throws Exception {
        String[] adresler = {
                "https://api.mojang.com/users/profiles/minecraft/",
                "https://api.minecraftservices.com/minecraft/profile/lookup/name/"};
        int son = 0;
        for (String a : adresler) {
            HttpResponse<String> r;
            try {
                r = http.send(istek(URI.create(a + ad)).build(), HttpResponse.BodyHandlers.ofString());
            } catch (IOException e) {
                continue;
            }
            son = r.statusCode();
            if (son == 404 || son == 204) throw new Hata("oyuncu-yok", "ad", ad);
            if (son == 200) {
                JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
                return new String[]{o.get("id").getAsString(), o.get("name").getAsString()};
            }
        }
        throw new Hata("mojang", "kod", son == 0 ? "-" : "" + son);
    }

    // ---------- resim linki ----------

    Skin urlden(String url, String model) throws Exception {
        BufferedImage img = oku(indir(duzelt(url)));
        skinMi(img);
        // Gelen dosya hic yuklenmez: pikseller sifirdan temiz bir PNG'ye yazilir,
        // dosyaya gizlenmis ekstra veri (metadata, ek bloklar) boylece atilir.
        byte[] png = temizPng(img);
        if (model == null) model = inceMi(img) ? "slim" : "classic";
        String anahtar = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(png)).substring(0, 32) + "-" + model;
        Kayit k = resimler.get(anahtar);
        if (k != null) return k.skin();
        Skin s = imzalat(png, model);
        resimler.put(anahtar, new Kayit("link", s.value(), s.signature(), System.currentTimeMillis()));
        kaydet();
        return s;
    }

    /** NameMC ve imgur sayfa linklerini dogrudan resim linkine cevirir. */
    static String duzelt(String url) throws Hata {
        if (IMGUR_ALBUM.matcher(url).matches()) throw new Hata("imgur-album");
        var i = IMGUR.matcher(url);
        if (i.matches()) return "https://i.imgur.com/" + i.group(1) + ".png";
        var m = NAMEMC.matcher(url);
        return m.matches() ? "https://s.namemc.com/i/" + m.group(1) + ".png" : url;
    }

    static byte[] temizPng(BufferedImage img) throws IOException {
        BufferedImage t = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < img.getHeight(); y++)
            for (int x = 0; x < img.getWidth(); x++) t.setRGB(x, y, img.getRGB(x, y));
        var o = new ByteArrayOutputStream();
        if (!ImageIO.write(t, "png", o)) throw new IOException("png yazici yok");
        return o.toByteArray();
    }

    /**
     * Gercekten skin mi? Kafa ve govdenin ic katmani dolu olmali (oyun orayi hep opak cizer),
     * resim tek renk ya da bos olmamali.
     */
    static void skinMi(BufferedImage i) throws Hata {
        // kafa yanlari: x 0-32, y 8-16 / govde: x 16-40, y 20-32 (64x32 eski bicimde de ayni yerde)
        if (opaklik(i, 0, 8, 32, 16) < 0.6 || opaklik(i, 16, 20, 40, 32) < 0.6) throw new Hata("skin-degil");
        java.util.Set<Integer> renkler = new java.util.HashSet<>();
        for (int y = 0; y < i.getHeight() && renkler.size() < 3; y++)
            for (int x = 0; x < i.getWidth(); x++) {
                int c = i.getRGB(x, y);
                if (c >>> 24 > 0) renkler.add(c);
            }
        if (renkler.size() < 3) throw new Hata("skin-degil");
        if (i.getHeight() != 64) return;
        // Fotograf/rastgele resim: skin haritasinin hic kullanilmayan bolgeleri de dolu ve
        // binlerce farkli renk var. Gercek skinlerde bu bolgeler bos ya da birkac duz renk olur.
        int dolu = 0, toplam = 0;
        for (int[] b : KULLANILMAYAN) {
            for (int y = b[1]; y < b[3]; y++)
                for (int x = b[0]; x < b[2]; x++) {
                    toplam++;
                    if (i.getRGB(x, y) >>> 24 >= 128) dolu++;
                }
        }
        if (dolu >= toplam * 0.9 && renkSayisi(i) > 600) throw new Hata("skin-degil");
        // 64x64'te her piksel opaksa sapka/ceket katmanlari kutu gibi kaplar: skin degil, resim.
        if (opaklik(i, 0, 0, 64, 64) >= 0.98) throw new Hata("skin-degil");
    }

    /** 64x64 skin haritasinda oyunun hic cizmedigi dikdortgenler (x0, y0, x1, y1). */
    private static final int[][] KULLANILMAYAN = {
            {0, 0, 8, 8}, {24, 0, 40, 8}, {56, 0, 64, 8},
            {0, 16, 4, 20}, {12, 16, 20, 20}, {36, 16, 44, 20}, {52, 16, 56, 20}, {56, 16, 64, 48},
            {0, 32, 4, 36}, {12, 32, 20, 36}, {36, 32, 44, 36}, {52, 32, 56, 36},
            {0, 48, 4, 52}, {12, 48, 20, 52}, {28, 48, 36, 52}, {44, 48, 52, 52}, {60, 48, 64, 52}};

    private static int renkSayisi(BufferedImage i) {
        java.util.Set<Integer> r = new java.util.HashSet<>();
        for (int y = 0; y < i.getHeight(); y++)
            for (int x = 0; x < i.getWidth(); x++) r.add(i.getRGB(x, y));
        return r.size();
    }

    private static double opaklik(BufferedImage i, int x0, int y0, int x1, int y1) {
        int dolu = 0;
        for (int y = y0; y < y1; y++)
            for (int x = x0; x < x1; x++)
                if (i.getRGB(x, y) >>> 24 >= 128) dolu++;
        return dolu / (double) ((x1 - x0) * (y1 - y0));
    }

    /** Yonlendirmeleri elle izler; ev agindaki adreslere istek atilmasini engeller. */
    private byte[] indir(String url) throws Exception {
        URI u;
        try {
            u = new URI(url);
        } catch (URISyntaxException e) {
            throw new Hata("url-gecersiz");
        }
        for (int i = 0; i < 5; i++) {
            String s = u.getScheme();
            if (u.getHost() == null || !("http".equalsIgnoreCase(s) || "https".equalsIgnoreCase(s)))
                throw new Hata("url-gecersiz");
            try {
                for (InetAddress a : InetAddress.getAllByName(u.getHost()))
                    if (yerel(a)) throw new Hata("yerel");
            } catch (UnknownHostException e) {
                throw new Hata("site-yok", "site", u.getHost());
            }
            HttpResponse<InputStream> r;
            try {
                r = http.send(istek(u).build(), HttpResponse.BodyHandlers.ofInputStream());
            } catch (IOException e) {
                throw new Hata("baglanti", "site", u.getHost());
            }
            try (InputStream in = r.body()) {
                int c = r.statusCode();
                if (c >= 300 && c < 400) {
                    String l = r.headers().firstValue("Location").orElseThrow(() -> new Hata("yonlendirme"));
                    try {
                        u = u.resolve(l);
                    } catch (IllegalArgumentException e) {
                        throw new Hata("yonlendirme");
                    }
                    continue;
                }
                if (c == 401 || c == 403) throw new Hata("site-izin", "site", u.getHost(), "kod", "" + c);
                if (c != 200) throw new Hata("site-kod", "kod", "" + c);
                String tur = r.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
                if (tur.startsWith("text/html")) throw new Hata("sayfa-linki");
                byte[] b = in.readNBytes(MAX + 1);
                if (b.length > MAX) throw new Hata("buyuk");
                return b;
            }
        }
        throw new Hata("yonlendirme");
    }

    static boolean yerel(InetAddress a) {
        byte[] b = a.getAddress();
        boolean ulaVeyaCgnat = b.length == 16 ? (b[0] & 0xfe) == 0xfc
                : (b[0] & 255) == 100 && (b[1] & 0xc0) == 64 || b[0] == 0;
        return a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()
                || a.isAnyLocalAddress() || a.isMulticastAddress() || ulaVeyaCgnat;
    }

    static BufferedImage oku(byte[] d) throws Hata {
        if (d.length < 8 || (d[0] & 255) != 0x89 || d[1] != 'P' || d[2] != 'N' || d[3] != 'G')
            throw new Hata("png-degil");
        ImageReader r = ImageIO.getImageReadersByFormatName("png").next();
        try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(d))) {
            r.setInput(in);
            int w = r.getWidth(0), h = r.getHeight(0);
            if (w != 64 || (h != 64 && h != 32)) throw new Hata("boyut", "boyut", w + "x" + h);
            return r.read(0);
        } catch (Hata h) {
            throw h;
        } catch (IOException | RuntimeException e) {
            throw new Hata("png-bozuk");
        } finally {
            r.dispose();
        }
    }

    /** Ince (Alex) kolda 54-55. sutunlar bos olur. */
    static boolean inceMi(BufferedImage i) {
        if (i.getHeight() != 64) return false;
        for (int x = 54; x < 56; x++)
            for (int y = 20; y < 32; y++)
                if (i.getRGB(x, y) >>> 24 != 0) return false;
        return true;
    }

    private Skin imzalat(byte[] png, String model) throws Exception {
        String s = "dolap" + UUID.randomUUID().toString().replace("-", "");
        var o = new ByteArrayOutputStream();
        for (String[] f : new String[][]{{"variant", model}, {"visibility", "unlisted"}})
            o.writeBytes(("--" + s + "\r\nContent-Disposition: form-data; name=\"" + f[0] + "\"\r\n\r\n" + f[1] + "\r\n").getBytes(StandardCharsets.UTF_8));
        o.writeBytes(("--" + s + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        o.writeBytes(png);
        o.writeBytes(("\r\n--" + s + "--\r\n").getBytes(StandardCharsets.UTF_8));
        JsonObject j = json(istek(URI.create(MINESKIN + "queue")).header("Content-Type", "multipart/form-data; boundary=" + s)
                .POST(HttpRequest.BodyPublishers.ofByteArray(o.toByteArray())).build());
        for (int i = 0; i < 30; i++) {
            JsonObject job = j.getAsJsonObject("job");
            String durum = job.get("status").getAsString();
            if (durum.equals("failed")) throw new Hata("imza");
            if (durum.equals("completed")) {
                if (!j.has("skin")) j = json(istek(URI.create(MINESKIN + "skins/" + job.get("result").getAsString())).build());
                JsonObject d = j.getAsJsonObject("skin").getAsJsonObject("texture").getAsJsonObject("data");
                return new Skin("link", d.get("value").getAsString(), d.get("signature").getAsString());
            }
            Thread.sleep(1500);
            j = json(istek(URI.create(MINESKIN + "queue/" + job.get("id").getAsString())).build());
        }
        throw new Hata("yavas");
    }

    private JsonObject json(HttpRequest q) throws Exception {
        HttpResponse<String> r;
        try {
            r = http.send(q, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new Hata("mineskin-yok");
        }
        if (r.statusCode() == 429) throw new Hata("hizli");
        if (r.statusCode() >= 400) {
            String m = "" + r.statusCode();
            try {
                m = JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonArray("errors").get(0).getAsJsonObject().get("message").getAsString();
            } catch (RuntimeException ignored) {
            }
            throw new Hata("reddedildi", "neden", m);
        }
        return JsonParser.parseString(r.body()).getAsJsonObject();
    }
}
