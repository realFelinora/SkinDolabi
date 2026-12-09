# SkinDolabi

Paper sunucuları için **Türkçe, menülü skin eklentisi**.
`/skin` yaz, menüden seç. Skini giymeden önce karşında dönen bir mankende dene, beğenince tek tıkla giy. Giydiğin her skin dolabına asılır.
**Crack (online-mode=false) sunucularda da çalışır.**

**⬇️ İndir:** [GitHub Releases](../../releases)

<p>
  <img src="docs/manken.jpg" alt="Önizleme mankeni" height="280">
  <img src="docs/menu.jpg" alt="Skin Dolabı menüsü" height="280">
</p>
<p>
  <img src="docs/degisim.jpg" alt="Dolaptan tek tıkla skin değiştirme" height="210">
  <img src="docs/dolap.jpg" alt="Dolap" height="210">
</p>

## Özellikler
- **Her şey menüden:** `/skin` yaz. Skin Bul, Hazır Skinler, Sıfırla ve dolabın tek menüde
- **Giymeden önce dene:** seçtiğin skin karşında dönen bir mankende görünür. Manken sadece sana görünür ve 30 saniye sonra kaybolur. Beğenirsen mankene sağ tıkla ya da sohbetteki **[✔ GİY]** butonuna bas
- **İsimle bul:** `/skin Dream` gibi, premium bir oyuncunun adını yaz
- **Linkle yükle:** 64x64 PNG skin linki ver. NameMC ve imgur sayfa linkleri otomatik olarak resim linkine çevrilir. Skin olmayan resimler, albümler ve web sayfası linkleri, oyuncuya ne yapması gerektiğini söyleyen bir mesajla reddedilir
- **Skin dolabı:** giydiğin her skin dolaba asılır (18 askı). Sol tık giy, sağ tık önizle, Shift + Sol sabitle ⭐, Shift + Sağ sil. Dolap dolunca en eski skin yer açar, sabitlenenler kalır
- **Hazır skinler:** sunucu sahibi `config.yml` içinden bir skin listesi belirler, oyuncular tek tıkla giyer
- **Crack sunucu desteği:** `online-mode=false` sunucularda oyuncunun adı premium bir hesaba aitse o hesabın skini girişte otomatik giyilir. Oyuncu kendi skinini seçerse o geçerli olur
- **Kalıcı:** çıkıp girsen de, sunucu yeniden başlasa da skinin kalır. `/skin sifirla` eski haline döndürür, dolabın silinmez
- **Efekt:** skin değişince oyuncunun etrafında parçacık sarmalı ve ses (kapatılabilir)
- **Güvenli link indirme:** yerel ağ adreslerine istek atılmaz, dosya en fazla 512 KB
- **Türkçe ve İngilizce:** `config.yml` içinde `dil: tr` ya da `dil: en`. Bütün mesajlar `diller/` klasöründe, MiniMessage biçiminde (renk, gradyan)

## Komutlar
| Komut | Açıklama |
|---|---|
| `/skin` | Skin Dolabı menüsü (her şey buradan) |
| `/skin <oyuncu>` | Premium bir oyuncunun skinini dene |
| `/skin <link> [ince\|kalin]` | Resim linkinden skin (kol tipi isteğe bağlı) |
| `/skin sifirla` | Skinini eski haline döndür |
| `/skin yardim` | Komut listesi |
| `/skin ver <oyuncu> <ad\|link\|sifirla>` | Başkasına skin ver ya da sıfırla (yönetici) |
| `/skin yenile` | Ayarları ve dil dosyasını yeniden yükle (yönetici) |

Diğer adları: `/skins`, `/skindolabi`

## İzinler
| İzin | Varsayılan | Açıklama |
|---|---|---|
| `skindolabi.kullan` | herkes | `/skin` komutu ve menü |
| `skindolabi.ad` | herkes | Oyuncu adıyla skin alma |
| `skindolabi.link` | herkes | Linkten skin yükleme |
| `skindolabi.dolap` | herkes | Dolabı kullanma |
| `skindolabi.bekleme.atla` | OP | Bekleme süresine takılmaz |
| `skindolabi.yonetici` | OP | `/skin ver`, `/skin yenile` |

## Kurulum
1. [Releases](../../releases) kısmından `SkinDolabi-x.x.x.jar` dosyasını indirin.
2. Sunucunun `plugins` klasörüne atın ve sunucuyu yeniden başlatın.

Başka eklenti gerekmez. Sunucunun internete erişimi olmalı: skinler Mojang ve [MineSkin](https://mineskin.org) üzerinden alınır. Başka bir skin eklentisiyle (SkinsRestorer vb.) birlikte kullanılması önerilmez.

## Ayarlar (özet)
```yaml
dil: tr                       # tr / en
dolap-boyutu: 18              # en fazla 18
bekleme-saniye: 8             # iki arama arası (MineSkin: dakikada 10 yükleme)
istem-sure-saniye: 60         # "Skin Bul"a basınca sohbete yazma süresi
onizleme:
  acik: true                  # giymeden önce manken
  sure-saniye: 30
efektler: true
otomatik-premium-skin: true   # crack sunucuda premium adın skini otomatik giyilir
hazir-skinler:                # menüdeki Hazır Skinler (liste boşsa buton gizlenir)
  - {ad: "Dream", kaynak: "Dream"}
  - {ad: "Benim Skinim", kaynak: "https://i.imgur.com/ornek.png", model: ince}
  # ...
```

**Uyumluluk:** Paper 1.21.11 ve üstü (Spigot desteklenmez), Java 21+

## Derleme
```sh
./gradlew build
# çıktı: build/libs/SkinDolabi-1.0.0.jar (JDK 25 gerekir)
```

## English
Menu-based skin plugin for Paper 1.21.11+. Preview a skin on a spinning mannequin before wearing it, keep your last 18 skins in a wardrobe, offer preset skins, load skins from NameMC/imgur links, and give players their premium skin automatically on offline-mode servers. Set `dil: en` in `config.yml` for English messages.

## Lisans
MIT
