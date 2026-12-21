# Net Görüntü – Video Çözümleyici 2.1.0

Android 9+ • ARM64 ve x86_64 • çevrimdışı video ve CCTV kare inceleme aracı. Paket kimliği `com.olgunteknoloji.netgoruntu`. İnceleme, cihazdaki uygulamaya özel geçici çalışma kopyasında yapılır; internet izni yoktur.

## Kullanım

1. **Dosya Seç** ile video kaydı açın. İnceleyen adı, sicil veya operatör kodu gerekmez. Orijinal kayıt değiştirilmez; salt-okunur geçici kopya üzerinde çalışılır.
2. Kare inceleme alanında önceki/sonraki kare, ±10 kare, doğrudan kare numarası, yakın kareler arasında göreli keskinlik araması ve desteklenen telefon oynatıcısıyla video izleme kullanılabilir.
3. **Alan seç**, **Maske seç**, 90° döndürme, yakınlaştırma ve orijinal/işlenmiş/karşılaştırma görünümleri kullanılabilir. Bölge seçimi döndürülmemiş tam karede yapılır. Maskeler yalnızca işlenmiş önizlemeye uygulanır.
4. Parlaklık, kontrast, gama, keskinlik, gürültü azaltma, gri tonlama, normalize ve BWDIF ayarlarını değiştirin; **Önizlemeyi Uygula** ile sonucu inceleyin.
5. İlerleme işlemler sırasında kare alanında görünür ve iptal edilebilir. Klip aralığı, MP4 dışa aktarma, rapor/delil paketi ve yerel kayıt silme düğmeleri bu sade sürümde bulunmaz.

Yeni geçici inceleme kopyaları uygulama önbelleğinde tutulur. Başka bir video seçildiğinde veya etkinlik düzenli olarak kapatıldığında ilgili geçici kopya temizlenir; beklenmedik kapanma hâlinde önbellek kalabilir. Önceki sürümün kalıcı kayıtlarına ve kaynak videolara dokunulmaz.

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

Uzantı tek başına codec uyumluluğunu garanti etmez. Özel/şifreli NVR varyantları, kayıp MP4 moov başlığı, ağır bozuk veya eksik kaynak, bilinmeyen codec, çoklu kanallar/ek stream'ler desteklenmeyebilir. Desteklenemeyen dosya kaynak değiştirilmeden reddedilir; kısmen okunabilenler için motor uyarıları geçici günlüğe yazılır. İlk video ve varsa ilk ses stream'i işlenir; diğer stream'ler metadata'da kalır. NVR dışa aktarması üreticiye özgüyse önce üretici oynatıcısı gerekebilir. Mobil CPU, RAM, depolama ve termal kısıtlar geçerlidir; VVC/AV1 yazılım çözümü ve uzun klipler ağır olabilir. Uzun video indeksleme/tek kareye erişim zaman alabilir; uygulama her kareyi indeksler ve kare erişimi deterministik olarak başlangıçtan çözer.

## Kaynak bütünlüğü ve teknik sınırlar

Orijinal URI yalnızca okunur. Geçici çalışma kopyasının SHA-256/SHA-512 değerleri ve kaynak metadata bilgileri yerel olarak hesaplanır; görüntü işlemleri türev karelerde yapılır. Geçici teknik işlem günlüğü inceleyen kimliği istemez, cihaz saatini kullanır ve nitelikli zaman damgası veya bağımsız adli doğrulama sağlamaz. Bu sürümde dışa aktarım ve delil paketi kullanıcı arayüzü kapatılmıştır.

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
