# Net Görüntü – Video Çözümleyici 2.0.0

Android 9+ • ARM64 ve x86_64 • çevrimdışı video ve CCTV kare inceleme aracı. Paket kimliği `com.olgunteknoloji.netgoruntu`. Veriler cihazın uygulamaya özel depolamasında kalır; internet izni yoktur.

## Kullanım

1. İnceleyen kişi/kod bilgisini girin ve **Dosya Seç** ile kayıt seçin. Sistem dosya seçicisi her dosya türünü gösterebilir. Dosya okunarak salt-okunur çalışma kopyasına aktarılır, SHA-256 ve SHA-512 hesaplanır.
2. FFprobe konteyner/codec/stream metadata bilgilerini, çözülebilen kareleri, PTS/DTS, paket konumu, keyframe ve önceki keyframe indeksini yerel dosyalara çıkarır. İlerleme biliniyorsa yüzdeli, bilinmiyorsa belirsiz gösterilir.
3. Önceki/sonraki kare, ±10 kare, doğrudan kare numarası ve yakın kareler arasında göreli keskinlik araması kullanılabilir. PTS, kamera/NVR duvar saati değildir. Ham akışlarda süre/fps tahmini olabilir; eksik/bozuk karelerin kaydı belirsiz olabilir.
4. **Alan seç** ile kırpın, yakınlaştırın veya **Maske seç** ile sunum kopyasında kapatılacak yüz/plaka bölgeleri belirleyin. Orijinal, işlenmiş veya yan yana karşılaştırma görünümü seçilebilir. Bölge seçimi döndürülmemiş tam karede yapılır.
5. Parlaklık, kontrast, gama, keskinlik, gürültü azaltma, gri tonlama, normalize, BWDIF deinterlace, yön ve kırpma ayarlarını değiştirin; **Önizlemeyi Uygula** ile aynı FFmpeg filtre reçetesini çalıştırın. Üretken AI, OCR, kimlik/marka/plaka tahmini ve görünmeyen piksel üretimi bu sürümde yoktur.
6. İstenen klibin başlangıç/bitiş karelerini işaretleyin; tüm kaydı da işleyebilirsiniz. **Kaydet • MP4** ile SAF dosya seçicisinden telefon depolaması veya mevcutsa Drive sağlayıcısını seçin. Çıktı H.264/YUV420P + varsa AAC, faststart MP4'tür (yeniden kodlama kayıplıdır). Varsayılan uyumlu çözünürlük, büyütme yapmadan en fazla 1920×1080'dir; kapatılabilir. Uygulama yeni MP4'ü tekrar çözüp kare sayısını seçilen aralıkla karşılaştırır; uyuşmazsa dışa aktarımı durdurur. Ses/video başlangıç ve süre farkını ayrıca raporlar; gerçek içerik senkronu bağımsız kontrol gerektirir. 
7. MP4 sonrası imzalı **Delil Paketi (ZIP)** ayrıca kaydedilir. Doğrudan kare delil paketi de alınabilir. Kaynak dosya referansı ve iki hash her pakette bulunur; isterseniz orijinal video kopyasını ZIP'e de ekleyin. ZIP tüm türev MP4/PNG, metadata, indeks, uyarılar, PDF karşılaştırma, JSON reçete ve imzalı kayıtları içerir. Delil paketi maskelenmemiş orijinal kare/metadata içerir; üçüncü kişilere sunmak için yalnızca açıkça maskelenmiş **SUNUM MP4** kopyasını kullanın. ZIP'i yanlışlıkla kamuya paylaşmayın.
8. Yerel kopyalar uygulamaya özel depolamada tutulur. Geçerli incelemeyi silme işlemi açık onay gerektirir; dışarıya kaydedilen dosyalar ve kaynak etkilenmez. Önceki vakalar cihazda kalabilir; depolamayı ve saklama süresini yönetin. Uygulama verisi silinirse yerel kayıtlar/anahtar kaybolabilir. Yeni oturumda eski vaka analize geri yükleme arayüzü henüz yoktur.

## Format desteği

Derlenmiş motor: **FFmpeg 8.0.1**; VVC native decoder, HEVC, AVC, libdav1d AV1, H.264 libx264 encoder, AAC encoder. Dahua DHAV demuxer etkin.

| Girdi | Motor / aile |
|---|---|
| .vvc, .h266, .266 | VVC / H.266 |
| .av1 | AV1 OBU/IVF veya desteklenen konteyner içinde AV1 |
| .hevc, .h265, .265 | HEVC / H.265 |
| .h264, .264 | AVC / H.264 |
| .mkv, .mp4, .m4v | Matroska/ISO BMFF, desteklenen video/ses codec'leri |
| .dav | FFmpeg DHAV tarafından tanınan Dahua varyantları |
| .asf | ASF, desteklenen WMV/VC-1 ve ses akışları |
| .mjpg, .mjpeg | Motion JPEG ham akışları |
| .mpg, .mpeg | MPEG program/transport stream, MPEG-1/2 video |
| .avi | AVI, desteklenen H.264/MPEG4/MJPEG vb. codec'ler |

Uzantı tek başına codec uyumluluğunu garanti etmez. Özel/şifreli NVR varyantları, kayıp MP4 moov başlığı, ağır bozuk veya eksik kaynak, bilinmeyen codec, çoklu kanallar/ek stream'ler desteklenmeyebilir. Desteklenemeyen dosya kaynak değiştirilmeden reddedilir; kısmen okunabilenler için motor uyarıları paketlenir. İlk video ve varsa ilk ses stream'i işlenir; diğer stream'ler metadata'da kalır. NVR dışa aktarması üreticiye özgüyse önce üretici oynatıcısı gerekebilir. Mobil CPU, RAM, depolama ve termal kısıtlar geçerlidir; VVC/AV1 yazılım çözümü ve uzun klipler ağır olabilir. Uzun video indeksleme/tek kareye erişim zaman alabilir; uygulama her kareyi indeksler ve kare erişimi deterministik olarak başlangıçtan çözer.

## Delil zinciri / doğrulama

- Orijinal URI'ye yazma izni istenmez. Kopya byte-for-byte alınır, iki hash hesaplanır ve yerel kopyaya salt-okunur izin uygulanır. Dışa aktarım öncesi ikisi tekrar doğrulanır.
- Audit JSONL: sıralı, önceki SHA-256 ile bağlı, her kaydın bireysel ECDSA SHA-256 imzası; operatör kullanıcı beyanı, cihaz modeli/OS, uygulama sürümü, cihaz yerel UTC/zone, monotonik sayaç, parametre, işlem tipi. Cihaz saati bağımsız doğrulanmaz; qualified timestamp/TSA, harici değiştirilemez defter, kurumsal kimlik veya rol tabanlı sunucu yoktur. İmzalar değişikliği tespit etmeye yardımcı olur, dosyanın silinemeyeceğini veya yeni bir anahtarla sahte zincir üretilemeyeceğini garanti etmez.
- JSON manifesti exact UTF-8 içeriğiyle ECDSA imzalıdır; ZIP içindeki dosyalar SHA-256 ve SHA-512 ile listelenir. Kaynak kopyası pakete eklenmezse dosya adı/uzunluk/hash referansı içerir. PDF okuyucu kolaylığı içindir, manifest asıl doğrulama reçetesidir.
- Yerel kaynak ve türevler ayrı dosyalardır. Orijinal PNG, sistem çözümleyicisiyle oluşturulan kare kopyasıdır; orijinal video bayt akışı değildir. Filtre dizisi, FFmpeg sürümü, MP4 komut argümanları, kesme aralığı, yaklaşık veya gerçek PTS niteliği ve raporlar manifestte yer alır. Reçetenin farklı FFmpeg/codec/CPU ortamlarında bit-bit aynı çıktı üretmesi garanti edilmez.
- Cihaz özel anahtarının doğrulama açık anahtarı pakete eklenir. Bağımsız doğrulama: `python3 tests/verify-package.py rapor.zip` (OpenSSL gerektirir). Bu tool yalnızca paket içi hash, imza ve zincir tutarlılığını doğrular; kimlik/saat/mahkeme kabulü sağlamaz. ZIP'in dışarı kaydedilme olayı daha sonra cihazın yerel audit günlüğüne imzalı olarak eklenir; önceden oluşturulan ZIP içine kendisine ilişkin son aktarım makbuzu eklenemez.
- Güvenlik: varsayılan olarak yerel işlem, uygulama özel depolaması, yedekleme kapalı. Android SAF ile Drive seçilirse kullanıcının seçili sağlayıcısına teslim edilir; uygulamanın kendi bulut bağlantısı veya E2EE sistemi yoktur. Kayıt saklama/maskeleme/yetkilendirme ve bağımsız adli doğrulama sorumluluğu inceleyendedir. Uygulama KVKK/CMK uyumluluğu veya adli geçerlilik sertifikası sağlamaz.

## Derleme

GitHub Actions `.github/workflows/build.yml`: Android SDK 35, NDK r27d (27.3.13750724), tedarikçi kaynak arşivleri SHA-256 ile sabitlenmiş, FFmpeg/dav1d/x264 yerel ARM64 ve x86_64 derleme, APK imza kontrolü ve kaynak arşivi artifact'i. 
- `native/build-codecs.sh arm64-v8a` ve `native/build-codecs.sh x86_64`.
- `./build-apk.sh /path/Net-Goruntu.apk`.
- JDK17+ veya ECJ, Android SDK 35 ve build tools 35.0.0, Python Meson/Ninja, make, curl, pkg-config gereklidir.
- APK varsayılan test sertifikasıyla imzalanır; yayın/güncelleme için kendi güvenli keystore'unuzu kullanın. Anahtar depoya eklenmemiştir. İsterseniz GitHub Actions Secrets: SIGNING_KEYSTORE_BASE64 (keystore'un base64 hali), SIGNING_ALIAS, SIGNING_PASSWORD. Farklı sertifikalı APK önceki sürümü güncelleyemez.
- Native motor ayrı çalıştırılan komut satırı programıdır (GPL-2.0 ve üzeri etkin FFmpeg ve x264; dav1d BSD). Lisanslar `native/notices`, tam yapım reçetesi ve sabitlenmiş upstream kaynak adresleri `native/build-codecs.sh` içinde; Actions, ilgili kaynak arşivlerini ve yapım reçetesini ayrı artifact olarak sunar. Uygulamayı dağıtırken native motorun lisans ve ilgili kaynak sunma şartlarını gözetin.
- Test kapsamı: ARM64/x86_64 native Android ELF derlemesi, APK paket/imza doğrulaması, host FFmpeg ile örnek dosyalarda kare sayısı, filtre, maskeleme, H.264/AAC klip ve kaynak hash koruması. Gerçek telefonda Android kurulum/SAF/Keystore/codec testi ve tüm özel CCTV dosyalarının uçtan uca testi ayrıca gereklidir.

## Sonuçların sınırı

Görüntüde fiziksel olarak mevcut ayrıntılar belirginleştirilebilir; görünmeyen veya kaydedilmemiş veri gerçek delil olarak üretilemez. Aşırı keskinleştirme ve kontrast artefakt oluşturabilir. Orijinal video, hash ve inceleme kayıtlarını ayrıca muhafaza edin.
