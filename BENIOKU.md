# Kalkan – kişisel Android antivirüs + numara koruma

## Ne yapar?

**Antivirüs**
- **Uygulama taraması:** Yüklü her uygulamanın APK'sının SHA-256 imzasını bilinen zararlı yazılım listesiyle karşılaştırır. Ayrıca risk puanı verir: SMS okuma + internet, açık erişilebilirlik servisi, cihaz yöneticisi, bildirim okuma, diğer uygulamaların üstünde pencere açma, mağaza dışından yükleme, gizli simge.
- **Dosya taraması:** İndirilenler, Belgeler ve Bluetooth klasörlerindeki dosyaları imzayla kontrol eder ve APK kurulum dosyalarını işaretler.
- **İmza veritabanı:** "İnternetten güncelle" düğmesi MalwareBazaar'ın (abuse.ch) yeni eklenen imzalarını indirir. "Dosyadan ekle" ile kendi listenizi (düz metin ya da ZIP) yükleyebilirsiniz.
- **Gerçek zamanlı koruma:** Yeni yüklenen ya da güncellenen her uygulamayı anında tarar; zararlıysa "Kaldır" düğmeli bildirim gösterir. Telefon yeniden başlayınca kendiliğinden açılır.

**Numara koruma**
Bir uygulama SIM klonlamayı ya da numara taşımayı (SIM swap) operatör tarafında engelleyemez. Kalkan bunun yerine belirtileri yakalar ve sizi hemen uyarır:
- SIM kart değişirse ya da 2 dakikadan uzun süre algılanmazsa
- SIM takılı olduğu halde 10 dakika boyunca "servis yok" durumu sürerse (numaranız başka bir SIM'e geçirilmiş olabilir)
- Arama yönlendirme habersizce açılırsa
- Ekrandan *#21# / *#62# / *#67# ile yönlendirmeleri sorgulayabilir, ##002# ile hepsini iptal edebilirsiniz.

## Derleme ve telefona yükleme

1. **Android Studio**'yu kurun (Koala ya da daha yeni bir sürüm).
2. *File → Open* ile bu `Kalkan` klasörünü açın. İlk Gradle senkronizasyonu internetten paket indirir ve birkaç dakika sürer.
3. Telefonda: *Ayarlar → Telefon hakkında → Yapı numarası*'na 7 kez dokunun. Ardından *Geliştirici seçenekleri → USB hata ayıklama*'yı açın.
4. Telefonu USB ile bağlayın ve Android Studio'da ▶ **Run** düğmesine basın.
   APK dosyası almak isterseniz *Build → Build APK(s)* yolunu kullanın. Dosya `app/build/outputs/apk/debug/` klasörüne çıkar.

Play Protect "tanınmayan uygulama" uyarısı verebilir. Uygulama mağazadan gelmediği için bu normaldir; "Yine de yükle" seçeneğiyle devam edin.

## İlk açılışta

1. Bildirim iznini verin.
2. **Gerçek zamanlı koruma** anahtarını açın, ardından **Pil optimizasyonundan muaf tut** düğmesine basın. Xiaomi, Huawei ve Oppo gibi markalarda ayrıca *Ayarlar → Uygulamalar → Kalkan → Otomatik başlatma* seçeneğini de açın; yoksa servis kapatılabilir.
3. **Numara koruma** ekranında **İzinleri ver**'e basın. Açılışta takılı olan SIM otomatik olarak "güvenilir" kaydedilir.
4. **Dosyaları tara** ilk kez basıldığında "Tüm dosyalara erişim" izni ister.

## Test etme

- **Dosya tespiti:** eicar.org'dan standart EICAR test dosyasını indirin. Bu dosya bütün antivirüslerin tanıdığı, tamamen zararsız bir test dosyasıdır. Ardından **Dosyaları tara**'ya basın; "EICAR test dosyası" sonucu görünmelidir.
- **Gerçek zamanlı koruma:** Koruma açıkken herhangi bir uygulama yükleyin. Uyarı geçmişinde (Numara koruma ekranının altında) kaydı görünür.
- **SIM değişikliği:** Koruma açıkken SIM'i çıkarın. 2 dakika sonra "SIM kart algılanmıyor" uyarısı gelir. Başka bir SIM takarsanız "SIM kart değişti" uyarısı gelir.
- **Yönlendirme:** Telefonun arama ayarlarından bir yönlendirme açın, uyarının gelip gelmediğine bakın. Sonra ##002# ile iptal edin.

## Bilinen sınırlar

- İmza tabanlı tespit yalnızca **bilinen** zararlıları yakalar. Risk puanı ise yalnızca bir ipucudur. Yüksek puan alan bir uygulama (ör. akıllı saat uygulaması bildirimleri okur) gerçekte zararsız olabilir.
- MalwareBazaar'ın tam veritabanı çok büyük (yüz binlerce imza) ve telefonda yüzlerce MB bellek kaplar. "İnternetten güncelle" bu yüzden yalnızca son eklenenleri indirir.
- Bazı operatörler uygulama içinden USSD sorgusuna yanıt vermez. Bu durumda "Telefon uygulamasında aç" düğmesini kullanın.
- Telefon numarası bazı SIM'lerde okunamaz. Bu yalnızca bilgi amaçlıdır; tespit SIM kimliğiyle yapılır.
