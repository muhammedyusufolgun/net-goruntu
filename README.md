# Net Görüntü – Video Çözümleyici 5.1.0

Android 9+ • ARM64 ve x86_64 • çevrimdışı video ve CCTV kare inceleme aracı. Paket kimliği `com.olgunteknoloji.netgoruntu`. İnceleme, cihazdaki uygulamaya özel geçici çalışma kopyasında yapılır.

## 5.1.0 plaka odaklı kaynak ayrıntısı
- Net kareler, gerçek çözücüden gelen I420 karelerin luma düzlemini doğru değerlendirir; karakterleri tahmin etmek yerine kaynak ayrıntısı yüksek kareleri sıralar.
- Plaka/yazı ve çok kare seçildiğinde, büyük videoda küçük sabit bir kaynak alanı seçilirse 2× alt piksel çözümleme yerel olarak kullanılabilir. Alan çevresindeki kaynak pikseller hizalama için korunur. Kırpma yalnızca bir defa uygulanır. Önizleme, işlenmiş ve karşılaştırmalı MP4 aynı yerel alanı kullanır. Hedef takibi veya maske varken bu özel yerel yol kapalıdır.
- Küçük seçili bölgelerde karanlık ve düşük kontrastlı dikdörtgen plaka adayları aranabilir; bu yalnız geometrik adaydır, OCR veya kimlik doğrulaması değildir.
- Yeni piksel boyutu yeni bilgi garantisi değildir. Kareler farklı alt piksel konumları sağlamıyorsa yalnız büyütme uygulanabilir. Çok küçük/bulanık kaynakta hiçbir filtre mevcut olmayan karakterleri güvenilir şekilde geri getiremez.
- Testler: gerçek I420 tamponuyla kare sıralama, 84×66 küçük alan adayı, 1280×720 kaynakta 84×66 alanın 168×132 işlenmiş ve 336×132 karşılaştırmalı MP4 çıktısı, zamanlamaların ve orijinal kaynağın korunması. Sentetik örnekler üzerinde doğrulanmıştır; gerçek kamera kaydı ve fiziksel Android cihazı ile ayrıca sınanmalıdır.

## 4.3.0 Nihai yerel video inceleme
- Üst sıra: Dosya Seç (lila), Oynat (yeşil), Kaydet (kırmızı). Web bağlantısı ve web oynatıcı ekranları kaldırıldı; INTERNET izni yoktur. Android dosya seçici üzerinden telefon / yetkili belge sağlayıcılarından (örneğin Drive) dosya seçilebilir; uygulama içindeki kare işleme ve filtreleme yereldir.
- Richardson–Lucy ve Otomatik için 300.000 işlenen piksel sınırı 2× örnekleme sonrası gerçek kırpılmış çalışma alanına uygulanır. Sınırı aşan alanda hata yerine deterministik, parçalı Wiener kullanılır. Seçili yöntem, gerçek yöntem, işlenen alan ve geçiş bilgileri kare özeti, video oynatımı ve TSV/JSON işlem kaydında görünür. Kırpma veya çözünürlük değiştirilmez. Küçük hedef alanları Richardson–Lucy ile işlenebilir.
- Aynı kurtarma seçimi canlı kare önizlemesi, işlenmiş video, karşılaştırma ve kaydetme yolunda kullanılır. Isıl ve bellek korumaları devam eder. Çıktı kaynakta olmayan plaka karakterlerini üretmez.
- Yerel dosya seçimi, bağımsız karşılaştırma, SHA-256/SHA-512, işlem reçetesi, kare sayısı/MP4 doğrulaması ve önceki codec desteği korunur.

## 3.9.0 kaynak kare adayları
- Netlik, Plaka ve Çözümleme gruplarındaki **Net kareler** eylemi, mevcut yakın/uzun/tüm video arama seçeneklerini korur; en fazla beş farklı aday sunar. Alan seçilmişse mevcut kaynak hedef takibi kullanılır, eşleşme kaybından sonraki izlenemeyen kareler değerlendirilmez.
- Adaylar yalnızca orijinal çözünürlükteki luma örneklerinden; komşu yönlerdeki kenar tutarlılığı, P90−P10 kontrastı, tutarsız yerel kalıntı (gürültü göstergesi) ve uç değer oranı ile sıralanır. Puan göreli sezgisel bir ölçüttür, karakter okuma olasılığı değildir. Aynı örnek dizileri ve üç kareden yakın adaylar elenir; bellekte en çok 32 adayın metadatası tutulur.
- Seçilen adayın gerçek kare numarası ve varsa izlenen kırpma koordinatı korunur. Mevcut filtreler ile kaynak/işlenmiş karşılaştırması yeniden hazırlanır. Tarama yöntemi, kapsamı, aday ölçümleri ve seçilen adayın koordinatları yerel denetim günlüğüne kaydedilir. Kaynak dosyaya yazılmaz.
- 3.9 puanı sentetik kenar, bulanıklık, gürültü, kırpma ve tekrar örnekleriyle test edilir. Ölçüt gerçek kayıtta kimlik veya plaka doğrulaması sağlamaz.

## 3.8.0 uyarlanabilir işlemci profili ve termal koruma
- Cihaz testiyle başarıyla doğrulanan CPU/GPU medyan süreleri uygulama sürecinde en çok **5 dakika** tutulur. Otomatik mod uygun 128×128 veya 256×256 / 31 katsayı ölçümü varsa, aynı GPU sürücüsü ve bilinen, değişmemiş Android termal durumu için kullanır. İşlem sırasında yeni GPU bağlamı yine dört yönlü tam öz testi geçmek zorundadır. Ölçüm değişen sürücü/durum, süre aşımı, GPU hata/uyuşmazlığı veya yeniden tanılama halinde yenilenir. Termal durum alınamıyorsa önbellek kullanılmaz. Cihaz testi sonrası kare/MP4 önizleme anahtarları yenilenir; kaynak korunur.
- Android 10+ üzerinde PowerManager termal durumu alınır (santigrat sıcaklık ölçümü değildir). Ciddi (SEVERE) ve üzeri durumda GPU kullanılmaz; optik kurtarma sırasında GPU işi kesilirse geçerli kare CPU ile baştan hesaplanır, işlem boyunca GPU tekrar açılmaz. Kritik (CRITICAL) ve üzeri durumda kurtarma ve cihaz testi durur; eksik türev kare dışarı verilmez. CPU da ısı üretebilir, bu uygulama düzeyindeki kontrol tüm video aşamalarını veya işletim sistemi termal korumasını ikame etmez. Android 9 veya erişilemeyen durumlarda termal bilgi Bilinmiyor gösterilir.
- Kare TSV'sine fiilen gözlenen termal durum eklenir; otomatik işlemci özetinde yeni veya önbellekteki ölçüm kullanımı yazılır. Adli tam GPU kontrolünün piksel eşitliği kuralları değişmedi. Kontrollü host testleri önbellek geçerliliği, sürücü/durum değişimi, GPU aşırı ısınma simülasyonu, CPU'ya eksiksiz kare dönüşü ve kritik durumda çıktının durdurulmasını kapsar. Gerçek Android termal yükseliş/hız ölçümü cihaz testine bağlıdır.

## 3.7.0 cihaz tanılama ve tam GPU kontrolü
- İnceleme hedefi bölümünün altındaki **Cihaz testi (CPU / GPU)** video gerekmeden yerel sentetik örneklerle çalışır. GPU sürücüsü, öz test sonucu, hazırlık süresi, 64×64 / 128×128 / 256×256 alanlarda 31 katsayı ve 256×256'da 7 katsayı için dört yönlü CPU/GPU medyan çekirdek süreleri ve tüm sonuçların eşleşmesi görüntülenir. GPU süreleri tampon aktarımını ve geri okumayı kapsar; bütün video süresi değildir. Destek yoksa/hata olursa kalan ölçümler CPU'da tamamlanır. İptal edilebilir; sonuç elle kopyalanabilir. Video, seri numarası, hesap bilgisi veya ağ erişimi kullanılmaz.
- İşlemci düğmesi Otomatik → CPU → GPU → **GPU / Tam kontrol** arasında döner. Tam kontrolde her GPU konvolüsyon geçişinde bütün tamsayı sonuçları referans CPU ile karşılaştırılır, farklılıkta mevcut kare CPU ile baştan işlenir ve o işlemde GPU kapatılır. Ölçülen değerler kaynak doğrulaması veya karakter tanıma sonucu değildir. Tam kontrol iki hesap yaptığından hız avantajı beklenmemelidir. Normal GPU modu 3.6'daki örneklemeli denetimi korur.
- Otomatik, 16.384 işlenen pikselden küçük alanda CPU; diğer alanda 128×128 veya 256×256 / 31 katsayı örneğini dört yönde ölçer. GPU (veri aktarımı dahil) CPU medyan süresinden en az %15 düşükse tercih edilir. Hız ölçümü yalnız örnek iş yüküne aittir; gerçek video, termal durum ve filtre uzunluğuna göre hız değişir.
- GPU tampon depolaması geçişler arasında yeniden kullanılır; yalnız gerekli giriş verisi ve değişen filtre katsayıları yüklenir. Buffer kapasitesi daha büyük alanda büyütülür, küçük alanda yalnız geçerli çıktı baytları okunur. Aynı Q10 işlem reçetesi korunur; yeni piksel üretimi yoktur.
- İşlem günlüğü ve dışa aktarma doğrulama kaydı ayrıca tam/örnek kontrolleri ve atılan GPU geçiş sayılarını gösterir. Testler örnek dışı bozulma, tam kontrolün eşitliği, CPU geri dönüşü, donanım tanılama hatası/iptal ve yeniden kullanılan GPU tamponlarını kapsar. Cihazın kendi testi fiziksel Android performansını kullanıcıya ölçme imkânı sağlar; geliştirici ortamında gerçek telefon GPU testi yapılmamıştır.

## 3.6.0 doğrulamalı GPU hesaplama
- **İşlemci: Otomatik / CPU / GPU** düğmesi Kurtarma yöntemlerinin altında tüm ilgili gruplarda eşzamanlıdır. Yalnız Wiener ve Richardson–Lucy'nin konvolüsyon geçişleri hızlandırılır; hizalama, çok kare çözümleme, renk, kodlama ve diğer filtreler bu GPU yolunda değildir.
- Android'de bağımsız offscreen EGL / OpenGL ES 3.1 compute shader kullanılır. Otomatik küçük alanlarda (16.384 işlenen pikselden az) CPU kullanır; büyük alanlarda GPU desteği, dört yönlü birebir öz test ve transfer dahil örnek hız ölçümü başarılıysa GPU seçer. GPU tercihi küçük alanda da deneme yapar; yazılımsal sürücüler seçilmez. CPU seçimi GPU'yu açmaz.
- Her iki yolda giriş ve filtre katsayıları Q10 tam sayı olarak hesaplanır, taşma sınırı kontrol edilir ve aynı kenar kuralı uygulanır. Bu değişiklik 3.5'in kayan nokta konvolüsyonuyla küçük sayısal farklar oluşturabilir. İlk GPU geçişi ve her 16. geçiş tam karşılaştırılır; diğerlerinde en çok 68 konum örneklenir. Örnekleme bütün piksel sonuçlarının ispatı değildir. Uyumsuzluk/hata halinde mevcut kare sıfırdan CPU ile yeniden hesaplanır; işlem sonuna kadar GPU kapatılır. Önceden tamamlanan kareler yeniden hesaplanmaz. Adli tekrar üretim için CPU da seçilebilir.
- Tek kare, oynatma ve MP4 kaydetme aynı işlemci seçimini kullanır. Görüntü durumu ve TSV fiilen kullanılan CPU/GPU geçişlerini, doğrulama sayılarını, GPU tanımını, geri dönüş nedenini kaydeder. GPU performansı ve cihaz sürücü kararlılığı donanıma bağlıdır.
- Testler: kontrollü yatay bulanıklıkta MSE 785,64 → Wiener 415,24 / R–L 486,26. Tam sayı CPU/GPU eşitliği, sahte GPU hata enjeksiyonu, kaynak değişmezliği, bütün kareyi CPU ile tekrar işleme, shader'ın Mesa yazılımsal GLES çalıştırması ve MP4 regresyonları denetlenir. Fiziksel Android GPU hız ölçümü ve cihaz üzerinde kurulum testi gerekir. Bu iyileştirme kayıp karakter bilgisi üretmez veya plaka okunabilirliğini garanti etmez.

## 3.5.0 kaynakla sınırlı optik bulanıklık giderme
- Netlik ve Plaka hazır profillerinde **Kurtarma: Otomatik** açıktır. Düğme Otomatik, Wiener, Richardson–Lucy ve Standart arasında döner. Manuel ve genel çözümleme gruplarında da bulunur. Netlik 0 ise optik kurtarma uygulanmaz.
- Wiener: üçgen optik bulanıklık (PSF) modelinin 128 frekansta hesaplanan düzenlileştirilmiş Wiener tepkisi; sonlu, pencerelenmiş katsayılar ve gerektiğinde ayrılabilir X/Y geçişleri. Richardson–Lucy: aynı simetrik PSF ile 4–14 sönümlü çarpımsal iterasyon. Yatay/dikey/çapraz yön, 3/5/7 px kaynak bulanıklık genişliği, netlik ve gürültü ayarlarına bağlıdır.
- Otomatik: seçili küçük alanda iki yöntemi aynı ileri PSF modeliyle kaynak karşılaştırmasına tabi tutar, yakın sonuçta daha muhafazakâr Wiener'i seçer. Sonuç kaynakla tutarlılığı artırmıyorsa bölge korunur. Bu ölçüt karakter okuma veya gerçek sahnenin doğrulanması değildir.
- İşleme çok kare/2× kaynak örnekleme sonrasında, renk/ton filtrelerinden önce yapılır. 2×'te önceki optik ters model eşzamanlı uygulanmaz. Aynı yöntem kare önizleme, işlenmiş video ve MP4 karşılaştırmada kullanılır. Referans tarafına optik filtre uygulanmaz. Takip kaybında çok kare ve yeni kurtarma uygulanmaz; son doğrulanmış kırpma koordinatı korunur.
- Sadece luma düzlemi/ROI işlenir; önceki kaynak aşamasının renk düzlemleri korunur. Piksel değişimi ve komşu aralığı sınırları yapay kenar ve taşmaları azaltmayı amaçlar, tamamen engellemez. Otomatik küçük alanda iki yöntemi karşılaştırır; 300.000 işlenen pikselden büyük alanda yalnız Wiener seçilir. 4.3 itibarıyla manuel Richardson–Lucy de aynı sınırı aşınca işlem hatası vermeden Wiener kullanır ve geçiş kaydedilir. Wiener büyük alanlarda 256 px bloklar, komşu bağlamı ve en fazla iki CPU işçisi kullanır. (3.5 sürümünün CPU yolu; 3.6 için yukarıdaki doğrulamalı GPU açıklamasına bakın.)
- İşlem reçetesi yöntem, düzenlileştirme, iterasyon, model, bölge ve CPU arka ucunu; kare TSV'si fiilen Wiener/R–L uygulanan veya korunan bölge sayılarını ve değişen luma örneklerini kaydeder.
- Yatay 7 px kontrollü sentetik bulanıklıkta (bilinen referans) MSE 785,64 → Wiener 414,25 / R–L 486,25; farklı yönler, düz alan, kaynak/renk/ROI izolasyonu, deterministik paralel işleme, MP4 kare sayısı ve karşılaştırma ayrı otomatik testlerle denetlenir. Bu değerler sentetik test içindir; gerçek plaka okunabilirliği garantisi değildir.

## 3.4.0 adaptif kaynak seçimi ve hareketli hedef
- Netlik ve Plaka hazır profillerinde Oto (5–15) açıktır. Pencere düğmesi 5, 9, 15 ve Oto seçenekleri arasında döner. Otomatik mod her blokta 5 yakın kaynaktan başlayıp güvenilir eşleşme sayısı/yönü yetersizse 9 ve 15'e genişler; 2× örnekleme için alt piksel kaymaları da dikkate alınır. Birebir aynı çözümlenmiş kareler bağımsız gözlem sayılmaz. Kaynak görüntüye ek yapay zekâ üretimi yoktur.
- Plaka ve Alan ve yakınlaştırma bölümündeki Hedef takibi için önce geçerli karede alan seçin (en az 8×8 kaynak piksel), ardından takibi açın. Oynat/Karşılaştır/Kaydet işlemleri seçilen kareyi referans alarak ileri ve geri yerel hareket tahmini yapar. Karşılaştırmada iki taraf aynı takip koordinatlarıyla kırpılır. Tek kare incelemesi referans kare üzerinde kalır. Başka kareye geçildiğinde takip kapanır; yeni hedef seçin.
- Takip yalnızca öteleme modelidir; dönme, ölçek, kapanma veya sahne değişiminde başarısız olabilir. Bir yönde eşleşme kesildiğinde son doğrulanmış konum korunur, tekrar hedef aranmaz, kayıp karede çok kare birleştirme yapılmaz. Oynatmada başarılı ve sabit kalınan kare sayısı bildirilir; kaydetmede onay istenir. Video bütün kareleri korur; takip durumu tek tek imzalı işlem reçetesi paketindeki TSV dosyasına yazılır. Eşleşme başarısı plaka tanıma/doğrulama değildir.
- Sunum maskesi veya sabit perspektif ile takip eşzamanlı açılmaz. Geri takip için en fazla 512 MiB geçici doğal çözünürlükte luma kullanılır; disk yetersizse daha erken referans kare seçilir. Geçici dosya işlem sonunda silinir. Mobil CPU/RAM sınırları geçerlidir; Oto modda 15 aday tutulabildiği için büyük kaynakta 5 seçmek gerekebilir.
- TSV artık 2× dahil fiilen katkı sağlayan blok sayıları ile takip durumunu, x/y ve alan genişlik/yüksekliğini içerir. Kaynak özgün hash korunur. Sentetik hareket, yinelenen kare, sahne kesintisi ve iki yönlü takip testleri eklenmiştir; gerçek kamera plakası okunabilirliği garanti edilmez.

## 3.3.0 hedef ve kaynak odaklı çözümleme
- Netlik, Plaka, Çözümleme ve manuel hedefleri korunarak çok kare penceresi 5 → 9 → 15 yapılabilir (3.4 ile Oto seçeneği eklendi); seçilen pencere önizleme, oynatma, kaydetme, reçete ve kare günlüğünde aynı kullanılır. Bellek sınırı aşılırsa hata gösterilir; pencere küçültülebilir. Daha çok kare her zaman daha çok ayrıntı değildir.
- Çapraz 45°/135° iz için toplam katsayısı bir olan, düzenlileştirilmiş yönlü ters filtre ve 2× rekonstrüksiyonda uygun yönlü optik yaklaşım. Otomatik yön tahmini yalnız belirgin kenar ipuçlarında; manuel yön öncelikli. Optik defokus veya hareket PSF'sinin kesin ölçümü değildir.
- Plaka adayı bul: parlak, dikdörtgen, yazı benzeri bölgelerde kenar/ton ipuçlarıyla aday önerir, kullanıcı onaylar. Seçili alan içinde arama ve tam karede kenardaki kamera yazılarını geri plana alma ipucu desteklenir. Nesne tanıma, plaka OCR veya güvenilirlik yüzdesi değildir; yanlış/eksik aday mümkündür. Koyu ve eğik plakalar elle seçilebilir.
- Perspektif: Plaka hedefinde önce alan seç, sonra dört köşeyi sol üst, sağ üst, sağ alt, sol alt sırasıyla orijinal üzerinde seç. Geçerli konveks dörtgen için kaynak piksel örneklerinden sabit homografi; orijinal karşılaştırma tarafı dönüşmez. Tüm videoya sabit uygulanır; geometrik hedef takibi değildir. Kaydırılan/kaldırılan crop ile dönüşüm kaldırılır.
- Net kare ara: tüm sahnede ±15, ±150 veya tüm video; ROI olduğunda ±15, ilerideki 150 veya kalan video. Native çözünürlükte akış taraması, gürültüye duyarlı kenar metriği, doğrulanmış yerel hedef takibi ve başlangıç bölgesi tutarlılığı. Takip belirsizleşirse durur; diğer hedefi aramaz. Uzun arama ve 15 kare işlemi ağır olabilir.
- Karşılaştırmada işlenen görüntüyü kaynak boyutuna indirerek aynı ölçekli piksel farkı, kenar enerjisi ve uç ton oranı gösterilir. Bunlar netlik/okunabilirlik kanıtı değil, artefakt ipuçlarıdır. Maske veya perspektif değişiminde piksel metrikleri uygulanmaz.
- Filtre oynatım sırasında değiştirilirse son konum korunarak yeni önizleme hazırlanır ve otomatik yeniden oynatılır. Gerçek zamanlı kesintisiz filtreleme değildir; yeniden kodlama beklenir.
- MP4 kaydetme sonrası kaynak hash SHA-256/512 tekrar doğrulanır, çıktı hashleri, tam reçete, motor sürümü, indeks, metadata ve imzalı audit/temporal log içeren küçük doğrulama ZIP'i uygulama özel dosyalarına saklanır. Kullanıcı ayrı belge olarak dışa aktarabilir veya daha sonra Kaydet'e uzun basabilir (video açıkken). Orijinal veya MP4 pakette çoğaltılmaz; imzalı kayıt dış zaman damgası veya değişmez arşiv değildir. Bu kayıtlar vaka metadata'sı içerir; cihazda korunmalı ve ayrı olarak saklanmalıdır.
- Karşılaştırma, kaynak bütünlüğü, geniş pencere, native tarama, sentetik dikdörtgen yazı adayı, çapraz çekirdek, perspektif ve önceki filtre regresyon testleri bulunur. Gerçek CCTV/telefon testleri ayrıca gereklidir.

## 3.2.0 hedefe göre inceleme
- Netlik, Plaka ve Çözümleme hedefleri tek dokunuşta ayrı başlangıç reçetelerini yükler; eski filtreler ve ince ayar ofsetleri üst üste birikmez. Her hedefte ilgili filtre ve kısayollar bulunur.
- Netlik: Netlik + Çok kare; gürültü düzeltmesi -3. Plaka: Plaka + Netlik + Çok kare; gürültü düzeltmesi -5, yön ve genişlik otomatik. Genel çözümleme: Otomatik. Bunlar kaynak istatistiklerine göre çözülür; plaka tanıma veya netlik garantisi değildir.
- Tüm filtreler / manuel, mevcut filtre ayarını değiştirmeden bütün kontrolleri açar. Hedefe dönülürse başlangıç reçetesi yeniden uygulanır. Manuel değişiklikler "Özel ayar" olarak gösterilir. Ortak düğmeler eşzamanlı görünür.
- Oynatma/kare hızı ve seçili alan, döndürme, maske ve yakınlaştırma hedef değişimlerinden bağımsızdır. Filtre sıfırlama artık yalnızca görüntü filtrelerini ve ince ayarları sıfırlar. İnce ayar değerleri gerçek etkin değerlerden ayrı olarak ofsetlerdir.
 
## 3.1.0 alt piksel rekonstrüksiyonu
- Plaka veya Yazı + Çok kare seçiliyken çift boyutlu luma çözümleme, çift eksen seçimini korur. 5 kaynak kare, doğrulanmış hareket eşlemesi ve çeyrek-piksel inceltme; en az iki komşuda fraksiyonel faz farkı ve yeterli kaynak örneği aranır.
- Kaynak piksel ayak izi ve küçük yönlü optik PSF ile ileri tahmin / geri izdüşüm; sınırlandırılmış yerel parlaklık aralığı ve düzenlileştirme. Eşleşme yetersiz bölgeler yalnız interpolasyonla büyütülür. Renk kanalları merkez kaynaktan büyütülür. Üretici AI / OCR / plaka karakter tahmini yoktur.
- 2× çıktı 500.000 kaynak piksele kadar, çift boyutlu düşük çözünürlüklü kayıtlarda etkin; daha büyük/tek boyutlu kaynaklar normal çok kare modunu kullanır. 2× çıktı gerçek optik çözünürlük veya okunabilirlik garantisi değildir; işlem süresi artabilir. Kare görünümü ve MP4 aynı motoru kullanır; karşılaştırmalı MP4 referans tarafını yalnız geometrik olarak büyütür.
- İşlem günlüğünde alt piksel bölge ve yatay/dikey faz sayıları. Uygulama ilerleme yüzdesi kalite puanı değildir.
 
## 3.0.0 karşılaştırma ve plaka alanı
- Deinterlace, çok kareli işlemeyi engellemez: seçiliyse komşu kaynak kareler hizalamadan önce BWDIF ile düzeltilir; progressive kareler değişmeden geçer. Karşılaştırmanın referans tarafı bağımsız orijinal çözümden alınır.
- Geniş/dar plaka kırpımlarında daha fazla ekran alanı sağlayan üst-alt durağan karşılaştırma; piksel görünümü ile interpolasyonsuz yakınlaştırma. Önizlemede kaynak alan, katkıda bulunan kare sayısı ve yaklaşık ortalama mutlak luma farkı gösterilir (kalite/okunabilirlik puanı değildir).
- Net kare ara, seçilen alanı doğrulanmış komşu kare eşleşmeleriyle takip eder; belirsiz eşleşmede durur. Videoya kalıcı hareketli kırpma uygulanmaz.
- Kaynakta ayırt edilemeyen karakterler üretilemez. Aynı derecede bulanık komşu kareler belirgin keskinlik sağlamayabilir.
 
## 2.9.0 çok kareli, hareket uyumlu çözümleme
- **Çok kare (5)** ayrı bir seçilebilir profil: merkez kare, önceki ve sonraki en fazla iki kaynak kareyle işlenir; Netlik, Plaka, Yazı ve diğer filtreler birlikte seçilebilir.
- Kaynak çözünürlükte hareket uyumlu bölgesel blok eşleme, yarım piksel hizalama, belirsiz eşleşme/reverse tutarlılık ve örnek farkı kontrolleri. Yeterli eşleşme yoksa merkez korunur. İki bağımsız hizalanmış kaynak aynı daha net örneği desteklerse ve kontrollü bulanıklık modeli merkezle uyumluysa ayrıntı aktarımı yapılır; üretici AI ve karakter tahmini yoktur.
- Seçili alan varsa yalnız o bölgenin luma örnekleri birleştirilir; renk kanalları ve dış bölge merkez kareden alınır. Tam görüntü de desteklenir. Kaynağın geçici çözümlemesi I420 sınırlı aralık kullanır; kaynak dosya değişmez. Bu, gerçek 2× sensör çözünürlüğü üretme garantisi değildir.
- Kare önizleme, karşılaştırmalı oynatma ve MP4 dışa aktarma aynı çok kareli motoru kullanır. Sadece en fazla beş kaynak kare ve bir sonuç tamponu tutulur; geçici sıkıştırılmamış Matroska akışı Java ile FFmpeg arasında borudan aktarılır. Kaynak PTS 100 µs hassasiyetle taşınır; eksik/ters zaman damgaları işaretlenir. Ses kaynaktan alınır, kare sayısı doğrulanır.
- İşlem günlüğü her merkez karenin kaynak penceresini, kabul edilen bölgeleri, değişen luma örneklerini ve zaman bilgilerini kaydeder. Taramalı kaynak veya Deinterlace açıksa önce tarama düzeltmesi uygulanır; çok kare devre dışı bırakılmaz. Bellek sınırı aşıldığında hata bildirilir.
- Test: hareketli ve gürültülü sentetik hedef, bulanık merkez ve daha temiz komşular, sahne kesmesi, düz alan, değişmeyen kaynak/ROI/renk kanalları, VFR MP4, iki panelli MP4 ve yavaşlatma. Gerçek kamerada plaka okunabilirliği ayrıca doğrulanmalıdır.

## 2.8.0 siyah alan düzeltmesi ve güvenli netlik
- FFmpeg 8 yönlü sütun işleminin dar alan ve dilim sınırı sorunu, aynı katsayıların merkez satır/sütuna yerleştirildiği kare konvolüsyonla önlenir. Önizleme, karşılaştırma ve dışa aktarma tek filtre iş parçacığı kullanır.
- Netlik tek başına, Otomatik, Kişi ve Araç da düzenlileştirilmiş ayrıntı filtresi kullanır; gürültüye göre kazanç azaltılır. Plaka/Yazı ton genişletmesi sınırlıdır.
- Maske seç sadece bir sunum bölgesi tanımlar. Sunum maskesi varsayılan kapalıdır; açıldığında maskeli görüntü açıkça etiketlenir ve yalnız o zaman maske videoya yazılır. Filtreleri sıfırla maskeyi kapatır; Maskeleri kaldır tanımları da siler.
- Yatay iz sağa-sola, dikey iz yukarı-aşağı uzayan bulanıklığı azaltmayı dener. Kaynakta olmayan veriyi üretmez.
- Dar alanlarda sabit parlaklık, yönlü netlik, maske izolasyonu ve farklı filtre iş parçacığı sayıları regresyon testine eklenmiştir.

## 2.7.0 dengeli, model tabanlı bulanıklık azaltma
- Plaka/Yazı/iz profilleri artık çoklu seçimde üst üste sertleştirme yerine tek düzenlileştirilmiş ters konvolüsyon kullanır. Ton genişletme ve gürültü azaltma sınırlandırılır; 16 bit ara işlem kullanılır.
- Bulanıklık Oto/3/5/7 px: üçgen yayılım modelinin en küçük kareler ve düzenlileştirme ile sonlu ters filtresi. Oto, seçilen bölgenin kaynak kenar yayılımına göre yaklaşık yön/genişlik seçer; fiziksel kamera bulanıklığını kesin ölçtüğünü iddia etmez.
- Yatay veya dikey tek yön seçimi korunur; iki yön/otomatik seçimde baskın yön ipucu kullanılır. Çok kuvvetli gürültü veya çözünürlük kaybından olmayan karakter geri kazanılamaz. Karşılaştırma ve orijinal saklanmalıdır.
- Deinterlace yalnız FFmpeg tarafından taramalı işaretlenen karelerde uygulanır; progresif kareler değişmez. Net kare arama: seçili alanda ±15 kare, tek çözümleme; kaynak kenar kalitesi karşılaştırması.
- Etkin kaynak alanın gerçek piksel ölçüsü, seçilen model ve yön ekranda belirtilir.

## 2.6.0 yazı, plaka ve yönlü iz iyileştirme
- Plaka ve Yazı: düşük kontrastlı karakterler için seçili alan üzerinde ton aralığı genişletme, düşük gürültü giderme ve luma tabanlı çok ölçekli keskinleştirme. Alan seçilmezse bütün kare işlenir.
- Yatay iz ↔ / Dikey iz ↕: ilgili yönde orta düzey uzaysal ters-benzeri konvolüsyon. Gerçek hareket çekirdeği bilinmediğinden kayıp karakterleri geri getirme garantisi yoktur; aşırı vurgular için orijinalle karşılaştırın.
- Net kare ara: seçili alan varsa ±10 kare, yoksa ±5 kareyi inceleyip göreli keskinliği yüksek kareyi gösterir.
- Üretici AI, OCR tahmini, kare birleştirme veya yapay ara kare yoktur. MP4 ve önizleme aynı tarifle işlenir. Maskeleme kopyasında maske konumları korunur.

## Kare hızı, çok kademeli yavaşlatma ve netlik

**Oynat** düğmesi basıldığı anda koyu yeşile döner, hazırlanırken/oynatılırken yeşil kalır ve duraklatma, bitiş, iptal veya hata durumunda normal renge döner. **Yavaşlat** düğmesi 1,00× → 0,75× → 0,60× → 0,50× → 0,30× → 0,20× → 1,00× sırasıyla döner. **Kare - / Kare +** temel kare hızını Kaynak, 10, 15, 20, 30, 40, 50, 60 kare/sn arasında değiştirir. Etkin oynatma hızı temel kare hızı × hız çarpanıdır; örneğin 30 kare/sn × 0,50 = 15 kare/sn. Kaynak seçiliyken mevcut kare zamanlaması korunarak ölçeklenir; sayısal hızda her kaynak kare aynı sırada yeni zaman aralığına yerleştirilir, kare sayısı doğrulanır. Değişken kare hızlı kaynaklarda sabit temponun ses eşleşmesi kontrol edilmelidir. 0,20× gibi yavaş hızlar ses için zincirlenmiş tempo filtreleriyle işlenir. Hız değişimi, aktif oynatma sırasında kısa seçim süresi ardından yeni önizlemeyi hazırlar. Karedeki yakınlaştırma ve konum video oynatımına aktarılır; iki parmakla yakınlaştırma, sürükleme, Uzaklaştır - / Yakınlaştır + / Sığdır düğmeleri oynatıcıyı durdurmadan kullanılabilir. Karşılaştırmada tek birleşik zaman çizelgesindeki iki görüntüye aynı kaynak koordinatlarında yakınlaştırma uygulanır. Oynatma görüntüsüne çift dokunma yatay, sürükleyerek incelenebilen tam ekranı açıp kapatır; Geri tuşu da tam ekrandan çıkar. Oynatma bitince normal kare incelemeye dönülür. Netlik ve plaka/araç profillerinde parazite duyarlı düzenlileştirilmiş kare konvolüsyon, sınırlı kenar ve ton iyileştirmesi ve yüksek kaliteli H.264 kodlama kullanılır. Bunlar var olan detayları belirginleştirir, gerçek kayıtta bulunmayan ayrıntıları üretmez. Uyumlu H.264/MP4 orijinal kaynak doğrudan oynatılabilir; diğer kaynaklar veya desteklenmeyen doğrudan oynatma yerel uyumlu MP4'e dönüştürülür. Büyük çözünürlüklerde tekli oynatma önizlemesi en fazla 1920×1080, karşılaştırmanın her paneli en fazla 960×1080 ile sınırlıdır. Kaydet, en güncel filtreleri tam kaynak boyutunda işler; yakınlaştırılmışsa görünen alanı kırpma veya tüm işlenmiş görüntüyü kaydetme seçimi sunar. Kare sayısı ve kaynak bütünlüğü doğrulanır.

## Kullanım

1. **Dosya Seç** ile video kaydı açın. İnceleyen adı, sicil veya operatör kodu gerekmez. Orijinal kayıt değiştirilmez; salt-okunur geçici kopya üzerinde çalışılır.
2. Kare inceleme görüntüsü üstte sabit kalır; alttaki kontroller bağımsız kaydırılır. Önceki/sonraki kare, ±10 kare, doğrudan kare numarası, yakın kareler arasında göreli keskinlik araması ve orijinal/işlenmiş/karşılaştırma seçenekleri kullanılabilir.
3. **Otomatik**, **Netlik**, **Yavaşlat (çok kademeli)**, **Plaka**, **Kişi**, **Araç**, gece, kontrast, gürültü, gri ton, normalize ve deinterlace profilleri birlikte seçilebilir. Otomatik profil seçili kaynak kare veya seçilmiş bölgedeki luminans dağılımı, kenar ve gürültü istatistikleriyle filtre katsayılarını hesaplar; metadata taramalı video gösteriyorsa deinterlace uygular. Netlik/plaka/kişi/araç profilleri görüntü istatistiklerine göre ayarlanır; nesne bulma, yüz tanıma, plaka okuma veya eksik piksel üretimi yapmaz.
4. Parlaklık, kontrast, gama, keskinlik ve gürültü azaltma sürgüleri veya profiller değiştiğinde önizleme otomatik güncellenir. Görüntü işleme sırasında son ayar önceliklidir; ekran hızı çözünürlüğe ve cihazın işlem gücüne bağlıdır. Alan seçme, maske, 90° döndürme ve yakınlaştırma kullanılabilir. Bölge seçimi döndürülmemiş tam karede yapılır.
5. Açık yeşil **Oynat** seçili görünümü (Orijinal, İşlenmiş veya Karşılaştır) güncel ayarlardan hazırlar ve sabit görüntü alanında ilk kareden oynatır. Kırmızı **Kaydet** karşılaştırma seçilmiş olsa dahi yalnızca işlenmiş videoyu H.264/AAC MP4 olarak Android belge seçicisine aktarır (telefon veya kullanıcı tarafından seçilen Drive gibi belge sağlayıcısı). Aynı işlem reçetesindeki dosya yeniden kullanılır. Yavaşlatma 0,75–0,20× arasında seçilir; sayısal kare hızında etkin kare/sn = temel kare/sn × çarpandır. İşlenmiş MP4 aynı zamanlama reçetesini kullanır.
6. Dosya hazırlama ve MP4 kaydetme sırasında ilerleme görünür ve iptal edilebilir. Önizleme RGB PNG kaynak üzerinden işler; MP4 renk dönüşümü ve zamansal işleme nedeniyle küçük farklılık gösterebilir. Otomatik analiz, seçili kareden hesaplanan ayarları tüm video üzerinde sabit tutar. Adli paket, klip aralığı ve rapor alanları arayüzde bulunmaz.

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

Orijinal URI yalnızca okunur. Geçici çalışma kopyasının SHA-256/SHA-512 değerleri ve kaynak metadata bilgileri yerel olarak hesaplanır; görüntü işlemleri türev karelerde yapılır. Geçici teknik işlem günlüğü inceleyen kimliği istemez, cihaz saatini kullanır ve nitelikli zaman damgası veya bağımsız adli doğrulama sağlamaz. MP4 çıktısı yeniden kodlanır ve kayıplıdır; kare sayısı yeniden çözülerek kontrol edilir. Çıktının SHA-256/SHA-512 değeri ve işlem reçetesi geçici kayıt içinde tutulur. Rapor/delil paketi için ayrı ekran yoktur; 3.3 ile Kaydet sonrası küçük imzalı doğrulama kaydı dışa aktarılabilir. Bağımsız nitelikli zaman damgası ve delil zinciri arşivi yerine geçmez.

## Derleme

GitHub Actions `.github/workflows/build.yml`: Android SDK 35, NDK r27d (27.3.13750724), tedarikçi kaynak arşivleri SHA-256 ile sabitlenmiş, FFmpeg/dav1d/x264 yerel ARM64 ve x86_64 derleme, APK imza kontrolü ve kaynak arşivi artifact'i. 
- `native/build-codecs.sh arm64-v8a` ve `native/build-codecs.sh x86_64`.
- `./build-apk.sh /path/Net-Goruntu.apk`.
- JDK17+ veya ECJ, Android SDK 35 ve build tools 35.0.0, Python Meson/Ninja, make, curl, pkg-config gereklidir.
- APK varsayılan test sertifikasıyla imzalanır; yayın/güncelleme için kendi güvenli keystore'unuzu kullanın. Anahtar depoya eklenmemiştir. İsterseniz GitHub Actions Secrets: SIGNING_KEYSTORE_BASE64 (keystore'un base64 hali), SIGNING_ALIAS, SIGNING_PASSWORD. Farklı sertifikalı APK önceki sürümü güncelleyemez.
- Native motor ayrı çalıştırılan komut satırı programıdır (GPL-2.0 ve üzeri etkin FFmpeg ve x264; dav1d BSD). Lisanslar `native/notices`, tam yapım reçetesi ve sabitlenmiş upstream kaynak adresleri `native/build-codecs.sh` içinde; Actions, ilgili kaynak arşivlerini ve yapım reçetesini ayrı artifact olarak sunar. Uygulamayı dağıtırken native motorun lisans ve ilgili kaynak sunma şartlarını gözetin.
- Test kapsamı: ARM64/x86_64 native Android ELF derlemesi, APK paket/imza doğrulaması, host FFmpeg ile örnek dosyalarda kare sayısı, filtre, maskeleme, H.264/AAC klip, çoklu filtreli önizleme, 0,5× video/ses ve kaynak hash koruması. Gerçek telefonda Android kurulum/SAF/Keystore/codec testi ve tüm özel CCTV dosyalarının uçtan uca testi ayrıca gereklidir.

## Sonuçların sınırı

Görüntüde fiziksel olarak mevcut ayrıntılar belirginleştirilebilir; görünmeyen veya kaydedilmemiş veri gerçek delil olarak üretilemez. Aşırı keskinleştirme ve kontrast artefakt oluşturabilir. Orijinal video, hash ve inceleme kayıtlarını ayrıca muhafaza edin.

## 4.4.0 — Doğrulanabilir performans ve güvenli aktarım
- Kaynak kare dizini üzerinden en fazla 7 komşu kare, 48 MiB disk bütçeli PNG önbelleğine alınır. Kaynak sırası korunur; yaklaşık PTS araması yapılmaz. Yetersiz disk/çözünürlükte tek kare çözülür.
- Otomatik bulanıklık yönü, yeterli kontrast/kenar ve düşük gürültü bulunan yerel örneklerle sınırlandırılır; manuel yön ve uzunluk korunur. Yüksek çözünürlükte 5 yerel konum örneklenir. Bu, fiziksel PSF ölçümü değildir.
- Bellek bütçesi çok kare penceresini 15/9/5/3 seçeneklerinden güvenli olana indirir. Çözünürlük değişmez; istenen/etkin pencere önizleme ve dışa aktarım kayıtlarına yazılır. En küçük pencere bile sığmazsa kontrollü durur. Gerçek cihazın termal/RAM davranışı ayrıca doğrulanmalıdır.
- SAF aktarımında kaynak boyutu ve SHA-256 yazılan veriyle karşılaştırılır; hedef tekrar okunabiliyorsa SHA-256, SHA-512 ve boyut doğrulanır. Okunamayan hedef kesin doğrulanmış sayılmaz. Eksik hedef otomatik silinmez; tekrar denemek için uygulamadaki geçerli geçici MP4 korunur (oturum süresince).
- Bağımsız çevrimdışı doğrulama (Python 3, OpenSSL): `python3 tools/verify-receipt.py --receipt Dogrulama.zip --source kaynak.mp4 --output Net-Goruntu.mp4`. İmzalı manifest, her dosya, zincir ve kaynak/çıktı hashlerini kontrol eder. Önceden güvenilen anahtarın DER parmak izi biliniyorsa `--public-key-sha256 HEX` kullanılır. Aksi halde yalnız paketin iç tutarlılığı doğrulanır.
- Üretim imzası: Actions manuel çalıştırmada `release=true` seçeneği kalıcı imza gizli değerlerini zorunlu kılar. Gizli anahtar repoya eklenmemelidir. Gizli değerler yoksa otomatik push derlemesi geçici test imzası kullanır ve eski APK üzerine kurulamayabilir.


## 4.5.0 — Doğrulanmış hızlı erişim ve oturum kurtarma

- **Kareye git → Hızlı dizin:** Uzun videoda isteğe bağlı bir defalık tam kaynak çözümüyle her kare için RGB24 SHA-256 dizini (32 bayt/kare) oluşturulur. İçe aktarmayı otomatik olarak iki kez çözmez. Dizin hazır olduğunda uzak karelerde önce anahtar kareye erişim denenir; PNG ve hash aynı çözülmüş RGB24 akışından çıkar. Her çıktı karesinin hash değeri tam çözümdeki ilgili kareyle eşleşmek zorundadır. Eksik kare, eksik zaman bilgisi, yanlış hash veya desteklenmeyen aramada hızlı çıktı silinir ve kare numarasına göre baştan çözme kullanılır. Bu optimizasyon önizleme içindir; tüm video işleme zinciri değişmez. Hız donanım, GOP ve depolamaya bağlıdır.
- **Yerel oturum:** Tamamlanan son içe aktarmanın çalışma kopyası, kaynak hashleri, imzalı günlük ve metadata/kare dizini uygulamanın özel dosya alanında tutulur. Ayarların imzalı anlık kayıtları atomik güncellenir. Yeniden açılışta Sürdür / Şimdi değil / Sil seçilir; süreklilik yalnız kaynak ve kayıtların tekrar doğrulanmasıyla mümkündür. Son kaydedilen kare, filtreler, hız, alan, perspektif ve sunum maske tercihleri geri gelir. Yeni başarılı içe aktarma önceki çalışma kopyasının yerini alır. **Dosya Seç'e uzun basın** ve yerel incelemeyi silin. Saklanan kayıt internet üzerinden gönderilmez, Android yedekleme kapalıdır; uygulama kaldırılırsa özel veriler kaybolabilir. Tamamlanmamış MP4 kodlama baştan yapılır; işlem ortasından kodlayıcı sürdürme yapılmaz.
- Hızlı dizin ve doğrulanmış erişim olayları imzalı işlem günlüğüne kaydedilir. Dizin mevcutsa doğrulama paketinde ayrıca yer alır. Bu yerel kayıtlar bağımsız güvenilir zaman damgası veya dışarıdan doğrulanmış imza kimliği değildir.
- Test: B-kareli hareketli H.264 kaynak, komşu 7 PNG'nin baştan çözümle bayt eşitliği, değiştirilmiş piksel hashinde reddetme ve tam çözüm geri dönüşü. İmzalı oturum zarfı testleri atomik değiştirme, yarım geçici yazım, farklı anahtar, değiştirilmiş/kesik/fazla veri reddini kapsar. Gerçek Android süreç ölümü, SAF sağlayıcıları, termal davranış ve gerçek CCTV okunabilirliği fiziksel cihaz kabul testine tabidir.

## 5.0.0 — Nihai ürün adayı ve kabul kapısı

- Her kalıcı işlem kaydı fsync sonrasında imzalı güncel zincir başı ile kayıt altına alınır. Sürdürmede ilk imzalı oturum, son güncel zincir başı ve varsa imzalı ayarların işaret ettiği zincir konumu doğrulanır. Günlüğün sonundan kayıt silinmesi artık mevcut kontrol noktalarına göre reddedilir; 4.5 oturumları doğrulama sonrası yeni şemaya geçirilir. Tüm yerel dosyaların birlikte eski imzalı bir duruma döndürülmesini dış güvenilir kayıt olmadan tespit etme garantisi yoktur.
- Yeniden çözülen MP4'ün boyutu, SHA-256 ve SHA-512 değerleri imzalı hazırlama kaydına bağlanır; SAF aktarımından önce tekrar kontrol edilir. Bağımsız doğrulayıcı 5.0 kayıtlarında hazırlama ve aktarım olaylarının imzalı manifestle eşleşmesini de zorunlu kılar. 3.3–4.5 paketlerinin doğrulaması korunur.
- GitHub otomatik derlemesi üretim sertifikası sabitlenmediyse test/aday olarak değerlendirilir. Yayın için aynı kalıcı keystore ve mevcut üç GitHub Secrets alanına ek olarak SIGNING_CERT_SHA256 (güvenilen APK imza sertifikasının 64 karakterli SHA-256 özeti) tanımlanmalıdır. Manuel release=true eksik kimlik bilgilerini reddeder; sertifika uyuşmazsa APK dağıtılmaz. BUILD-INFO.txt paketin imzalama durumunu, sertifika ve APK özeti ile kaynak commit'ini belirtir. Anahtar/parola GitHub Secrets dışında paylaşılmamalıdır.
- Fiziksel kabul kapısı: gerçek kaynaklarla en az bir ARM64 telefon üzerinde uzun CCTV kaydı, DAV ve farklı konteynerler, az ışık/hareket bulanıklığı, alan seçimi + çok kare + karşılaştırmalı oynatma, yüksek çözünürlükte kurtarma, uygulama süreç ölümü ve güvenli oturum devamı, iptal, düşük depolama, MP4 ses senkronu ve yerel/Drive SAF okuma-yazma, bağımsız doğrulama ve aynı kalıcı sertifikalı sürüm yükseltmesi. Sentetik host testleri bunların yerine geçmez. Netlik artışı gerçek detayın geri kazanıldığı anlamına gelmez; plaka okunabilirliği güvenilir gerçek kaynakta gözle ve referansla ölçülmelidir.
- Üretim için bu fiziksel kabul kapısı ve kalıcı imza tamamlanmalıdır. APK derlemesinin başarısı tek başına adli uygunluk veya mahkemede kabul garantisi vermez.

## 5.0.1 — Sade açılış ve Netlik ikonu

- Açılışta önceki inceleme sorusu artık gösterilmez ve eski video otomatik olarak açılmaz. Dosya Seç ile doğrudan yeni video açılabilir.
- Son inceleme ve imzalı kayıtlar korunur. Boş ekranda Dosya Seç'e uzun basarak kullanıcı isterse saklanan incelemeyi doğrulatıp açabilir veya yerel kopyayı onayla silebilir. Yeni başarılı içe aktarma önceki çalışma kopyasını değiştirir; özgün dosya ve dışa aktarılmış doğrulama kayıtları korunur.
- Mevcut koyu mavi simgenin altına okunaklı beyaz Netlik yazısı eklendi. Simge, büyüteç ve oynatma üçgenini korur. Mobil başlık ve diğer kontroller değiştirilmedi.
