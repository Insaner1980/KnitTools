# KnitTools – suljetun testauksen muutosraportti

**Suljettu Alpha-testaus 10.–12.12.2026**

Versio 1.0.0, koontiversiot 6 ja 7

## Mitä testauksessa havaittiin?

Joulukuun 10. päivän Crashlytics-raportissa näkyi yksi kaatuminen yhdellä version 6 käyttäjällä. Kaatuminen liittyi tilanteeseen, jossa käyttäjä avasi projektin laskurin aloitusnäytön widgetistä, kun KnitTools ei ollut käynnissä. Sovellus yritti siirtyä laskuriin ennen kuin ensimmäinen näkymä oli valmis.

## Mitä korjattiin?

KnitTools odottaa nyt, että sovelluksen navigointi on valmis, ennen kuin se avaa widgettiin liitetyn projektin laskurin. Samalla automaattista testiä täydennettiin niin, että se tarkistaa sovellusprosessin pysähtymisen juuri ennen widgetin napautusta. Näin sama käynnistystilanne voidaan testata myös tulevissa versioissa.

## Miten korjaus varmistettiin?

Päivitetty testi suoritettiin Android 16 -emulaattorissa 11.12.2026. Siinä käytettiin Pixel Launcherin oikeaa aloitusnäytön widgettiä.

1. Testi loi projektin nimeltä ”Widget project”, lisäsi widgetin aloitusnäytölle ja varmisti, että siinä näkyi oikea projekti ja laskurin arvo 3.
2. Testi poistui laskurinäkymästä, pysäytti KnitToolsin ja tarkisti, ettei sovellusprosessi ollut käynnissä.
3. Widgetin napautus käynnisti sovelluksen ja avasi oikean projektin laskurin arvossa 3 ilman kaatumista.
4. Testi lisäsi yhden kerroksen ja varmisti arvon 4 ensin sovelluksessa ja sitten aloitusnäytön widgetissä.

**Tulos** — OptimizedSmokeTest#widgetLaunchAndCounter läpäistiin, 1/1 testiä. Testi ajettiin version 7 lähdekoodista tehdyllä optimoidulla benchmarkRelease-testisovelluksella. Allekirjoitetulle julkaisupaketille tehtiin erilliset paketti- ja allekirjoitustarkistukset.

## Mitä muuta versiossa 7 päivitettiin?

- **Muualta avattavat PDF-ohjeet.** Jos toinen sovellus ei ilmoita tiedoston tyyppiä, KnitTools tarkistaa sen taustalla. Näin tiedon odottaminen ei varaa käyttöliittymää. Keskeytyneen tuonnin palautuksessa vältetään tarpeeton uusi tyyppikysely. PDF-tuonnin automaattisiin testeihin lisättiin keskeneräisen tarkistuksen kattava tapaus.
- **Pro-demokoodi.** Syöttökenttä peittää kirjoitetun koodin merkit. Myös demotilan käynnistämisen ja lopettamisen käsittelyä päivitettiin.
- **Koodin ylläpito.** Julkaisussa käsiteltiin 15 Sonarin kooditarkastuksen havaintoa. Muutokset selkeyttivät muun muassa Google Playn ostoyhteyden, sovelluspäivitysten, ohjeiden verkkolinkkien ja PDF-merkintöjen käsittelyä.

## Mitä julkaistiin?

- **10.12.2026** — Versio 1.0.0 (6) oli suljetun Alpha-testauksen käyttäjien saatavilla.
- **11.12.2026** — Versio 1.0.0 (7) koottiin erillisessä puhtaassa työkopiossa. Bundletool hyväksyi paketin. Sovellustunnus ja versio luettiin paketista. Kaikkien 1 436 sisältötiedoston allekirjoitus vastasi Play Consolen latausvarmennetta.
- **11.12.2026** — Versio 7 lähetettiin Googlelle tarkistettavaksi. Hyväksynnän jälkeen Play Console vahvisti täyden jakelun Alpha-kanavalla kaikilla 178 valitulla alueella.

## Mitä parannettiin version 7 julkaisun jälkeen?

Kooditarkastuksessa 12.12.2026 tehtiin kaksi parannusta. Ne testattiin paikallisesti tietokoneella. Ne eivät sisälly testaajille julkaistuun versioon 7.

**PDF-merkinnät.** Paikallisessa testissä pitkä, mutkitteleva kynänveto aiheutti pinon ylivuodon, kun pinomuistia oli vähän. Sovellus käsittelee vedon nyt silmukassa, joten mutkien määrä ei enää kasvata kutsupinoa. Molemmat 2 048 pisteen testivedot onnistuivat pienelläkin pinolla. Lisäksi 1 000 kynänvedon vertailussa pisteet ja kynän painearvot säilyivät samoina.

**Tilastot.** Työskentelykertojen käsittelystä poistettiin tarpeettomia välilistoja ja laskutoimituksia. Kun testiaineistossa oli 10 000 työskentelykertaa, koko historian laskenta varasi yhteensä noin 26 % vähemmän muistia kuin ennen. Tilastojen ja kaavioiden tulokset säilyivät samoina. Muistivaraukset mitattiin tietokoneella. Vaikutusta puhelimen muistinkäyttöön ei mitattu.

**Tarkistukset.** Molemmille muutoksille lisättiin yksikkötesti. Kaikkiaan 3 028 testiä läpäistiin, eikä yksikään epäonnistunut. Kaksi erillistä esikatseluversiota edellyttävää testiä jäi väliin. Android Lint, Detekt ja ktlint läpäistiin.

## Miten testaajan ilmoittamaa kameraongelmaa selvitettiin?

**Testaajan palaute 12.12.2026.** Yksi testaaja kertoi yksityisviestillä ja näytti kuvakaappauksella, mistä hän avasi kameran lisätäkseen projektikuvan. HONOR Magic8 Lite -puhelimella KnitTools sulkeutui ajoittain kuvan hyväksymisen jälkeen. Sama tapahtui myös muissa kuvaustilanteissa. Galleriasta lisääminen onnistui, ja myöhemmin myös suora kuvaus onnistui kerran.

**Selvitys.** Vaikka testaaja oli sallinut kaatumisraportit, Crashlyticsistä ei löytynyt vastaavaa raporttia. PostHogissa näkyi paluita projektilistaan. Tapahtumista ei voinut päätellä, sulkeutuiko sovellus tai mistä se johtui.

**Laitetestit.** Pixel 9:llä käytettiin Google Playsta asennettua versiota 7 ja Samsungilla erillistä testisovellusta. Molemmilla projektikuvan tallennus ja PDF-ohjeen luonti kuvasta onnistuivat myös silloin, kun KnitToolsin taustaprosessi pysäytettiin kameran ollessa auki. Testaajan kuvaamaa ongelmaa ei saatu toistettua.

**Julkaisematon muutos.** Molempiin kuvaustoimintoihin lisättiin rajattu diagnostiikka. Android 11:ssä ja uudemmissa versioissa KnitTools voi seuraavalla käynnistyskerralla raportoida Crashlyticsiin kuvausvaiheen ja Androidin ilmoittaman sulkeutumissyyn, jos käyttäjä on sallinut kaatumisraportit. Raporttiin ei lisätä kuvia, nimiä tai projektitietoja.

**Varmistus ja tilanne.** Kaikki 94 kohdennettua yksikkötestiä ja neljä kameratestiä läpäistiin. Verkkoyhteydettömässä testisovelluksessa kahden eri keskeytyksen paikalliset raportit vastasivat Androidin syykoodeja. Tavallinen peruutus ei tuottanut raporttia. Luvan poistamisen ja palauttamisen jälkeen vanhaa tapahtumaa ei raportoitu uudelleen. Diagnostiikka ei sisälly versioon 7. HONORin ongelman syy on edelleen avoin.

## Mitä testijakson lopussa kannattaa täydentää?

Kirjaa muu testaajapalaute ja sen keruutapa, kuinka moni asensi päivityksen ja toistuiko widgetin kaatuminen versiossa 7. Päivitä kameraongelman tilanne, jos diagnostiikka julkaistaan tai ongelman syy ja korjauksen toimivuus varmistuvat.

## Jäljitettävyys

- Sovellustunnus on com.finnvek.knittools.
- Version 6 vertailukohta on paikallisen julkaisupaketin tiedostonimen perusteella 274d5e8b. Sen lähdekoodi vastasi PR:n #313 yhdistämisversiota.
- Version 7 lähdecommit on 8815ecf5cb1ed584f86f257be263a13b74e11750. Commit tarkistettiin Gitistä ennen koontia ja sen jälkeen. AAB:n oma Git-leima jäi puuttumaan (NO_VALID_GIT_FOUND).
- Version 7 AAB-tiedoston SHA-256 on fdc5dc462db53e4fbf9a91aae5ac84f4f52d8d994ff57439ef5d20151f8f1ef7.

[Widgetin ja PDF-tuonnin korjaukset, PR #314](https://github.com/Insaner1980/KnitTools/pull/314)

[Kooditarkastuksen muutokset, PR #315](https://github.com/Insaner1980/KnitTools/pull/315)

[Version 7 tiedot Play Consolessa](https://play.google.com/console/u/0/developers/7480667534537343628/app/4976437309575729226/tracks/4700632476057712276/releases/3/details)
