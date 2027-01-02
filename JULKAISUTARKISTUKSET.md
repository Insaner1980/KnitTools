# KnitToolsin ensimmäisen julkaisun muistilista

## Sisäinen testi, Alpha ja julkinen julkaisu

- [ ] Varmista Play Consolesta sovellus `com.finnvek.knittools`, kohderaita ja seuraava vapaa versionumero. Valitse julkaisuun sovittu lähdekoodiversio. Jos alta puuttuu tarvittava komento, pysähdy. Älä korvaa sitä vanhalla käännöstavalla.
- [ ] Aja vain valitun raidan komento projektin juuressa nykyisillä allekirjoitusasetuksilla. Korvaa N oikealla numerolla myös tarkistuskomennossa. Käännös ei lähetä sovellusta Playhin.

| Kohde | Käännös | Tarkistus juuri ennen latausta | Tiedosto kansiossa `app/build/outputs/play` |
| --- | --- | --- | --- |
| Sisäinen testi (Internal testing) | `.\gradlew.bat :app:bundleInternal "-Pknittools.versionCode=N"` | `.\gradlew.bat :app:verifyInternalBundle "-Pknittools.versionCode=N"` | `KnitTools-INTERNAL-N.aab` |
| Suljettu Alpha-testi | `.\gradlew.bat :app:bundleAlpha "-Pknittools.versionCode=N"` | `.\gradlew.bat :app:verifyAlphaBundle "-Pknittools.versionCode=N"` | `KnitTools-ALPHA-N.aab` |
| Julkinen tuotanto | `.\gradlew.bat :app:bundleProduction "-Pknittools.versionCode=N"` | `.\gradlew.bat :app:verifyProductionBundle "-Pknittools.versionCode=N"` | `KnitTools-PRODUCTION-N.aab` |

- [ ] Suljettu testaus on päättynyt. Varmista, ettei mikään paketti avaa Prota automaattisesti ja ettei aiempi demokoodi enää anna käyttöoikeutta. Yksittäisen testaajan lahjaksi käy tuotteen `knittools_pro` kertakäyttöinen Google Play ‑koodi.
- [ ] Tee tuotantoon aina uusi paketti suuremmalla versionumerolla. Älä siirrä testiversiota tuotantoon Play Consolesta tai valitse sitä pakettikirjastosta. Varmista päivityksessä, että ilman Google Playn vahvistamaa Pro-oikeutta tai voimassa olevaa kokeilua uuden projektin luontiin sovelletaan normaalia rajaa ja vanhat projektit säilyvät.
- [ ] Käännös ja erillinen tarkistus varmistavat paketin allekirjoituksen, sovellustunnuksen, versionumeron ja automaattisen Pron eston. Virhe keskeyttää työn. Kirjaa SHA-256 ja varmista, että tarkistat ja lataat saman tiedoston. Älä lataa välitiedostoa `app-release.aab`.
- [ ] Varmista ennen lähetystä Playn esikatselusta kohderaita, versionumero ja muutosten rajaus. Paikallinen tarkistus ei voi estää väärää valintaa Play Consolessa. Lähetä vain erikseen sovittu julkaisu.

## Aiemmat tarkistukset

Samsung Galaxy A13:lla (Android 14) tarkistettiin 24.11.2026, että suomeksi valitun sovelluksen PostHog-tapahtumassa oli `$app_language = fi`. Suostumuksen peruminen poisti vanhan tapahtuman jonosta. Testit käyttivät paikallista vastaanotinta.

Firebase kuittasi saman päivän paketin nimikartan vastaanotetuksi. Kartta täsmäsi paketin sisältöön. Se palautti paikallisen testivirheen oikeaksi tiedostoksi `PostHogConsentClient.kt` ja riviksi 111. Firebasen raportissa ei ollut kaatumisongelmia ajalta 27.8.–24.11.2026.

## Kun Pixel 9 on käytettävissä

- [ ] Päivitä erillinen testiasennus Android 17:llä. Avaa vanha testiprojekti, muuta laskuria ja käynnistä sovellus uudelleen. Tarkista, että lukema säilyy ja projektin PDF avautuu.
- [ ] Lisää laskuriwidget kotinäytölle. Muuta sen kokoa, käännä näyttö ja muuta laskuria widgetistä. Tarkista, että arvo päivittyy sekä widgetissä että sovelluksessa.
- [ ] Avaa Ravelryn verkkosivu sovelluksesta ja palaa projektiin. Tämä kokeilee verkkoyhteyttä ja siirtymistä takaisin sovellukseen Android 17:llä.
- [ ] Jos tarvitaan näyttö Android 17:n muistivirheraporteista, käytä erillistä Firebase-testiprojektia. Tarkista, miten Firebase näyttää muistin loppumisen ja tilanteen, jossa Android sulkee sovelluksen muistirajan vuoksi.

Suuren näytön asettelun voi tarkistaa myöhemmin Android 17 -tabletilla. Myös vanhimman tuetun Android-version (Android 10) laiteajo on vielä auki.

## Ennen Play-julkaisua

- [ ] Allekirjoita lopullinen sovelluspaketti omalla Play-latausavaimella ja tarkista asennus Playn sisäisestä testistä.

## Kun ensimmäinen kaatumisraportti saapuu

- [ ] Tarkista ensimmäisestä lopullisen version kaatumisraportista, että Firebase näyttää KnitToolsin tiedostonimen ja rivinumeron. Tämän voi tarkistaa millä tahansa tuetulla Android-versiolla.

Paikallinen testivarmenteella allekirjoitettu [sovelluspaketti](app/build/outputs/bundle/release/app-release.aab) läpäisi bundletool-tarkistuksen. Paketin SHA-256 on `cb28c5562b864967b1779269538849afbd34d686a04322d306f65e555861833b`.
