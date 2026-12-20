# KnitToolsin käyttöliittymäideat ja ehdotettu toteutusjärjestys

12.12.2026 | Suljetun testauksen alku

**KnitToolsin oma tyyli säilyy. Mitään nykyistä ominaisuutta ei poisteta.** Tämä muistio kokoaa vaihtoehdot myöhempää päätöstä varten. Vyötteen automaattista tunnistusta ei palauteta vielä. Kirjoneulekaavion editori pysyy erillään suljetun testauksen julkaisuista.

## Mitä voisi julkaista jo suljetun testauksen aikana?

Valitsisin ensimmäiseen pieneen päivitykseen kohdat 1–3. Ne helpottavat langan tunnistamista ja auttavat huomaamaan oikealla kerroksella tehtävän kavennuksen. Kohdat 4–5 voi ottaa mukaan myöhemmin testaajien kokemusten perusteella. Työmäärät ovat alustavia arvioita.

| Sija | Parannus | Mitä käyttäjä huomaa | Työmäärä |
|---|---|---|---|
| 1 | Värjäyserä näkyviin | Samanväriset langat erottaa jo valitessa ja projektissa. | Pieni |
| 2 | Lankakuvan suurennus | Vyötteen pienet numerot voi lukea avaamalla kuvan ja suurentamalla sitä. | Pieni tai keskisuuri |
| 3 | Ajankohtainen muistutus laskurin viereen | Esimerkiksi ”Kavenna nyt 2 silmukkaa” näkyy heti oikealla kerroksella. | Pieni tai keskisuuri |
| 4 | PDF-ohje auki yhdellä painalluksella | Laskurista pääsee suoraan projektin ensisijaiseen PDF-ohjeeseen. | Pieni |
| 5 | Oma projektikuva Jatka-korttiin | Keskeneräisen työn tunnistaa heti sovelluksen avautuessa. | Pieni tai keskisuuri |

Jos aikaa on vain yhteen muutokseen, aloittaisin värjäyserästä. Sen näyttämiseen tarvittava tieto on jo tallessa. Jos tärkeintä on helpottaa itse neulomista, valitsisin muistutuksen.

### 1. Näytä värjäyserä siellä, missä lanka valitaan

Omat langat näyttää värjäyserän jo nyt. Lankaa valittaessa ja projektin linkitetyn langan yhteenvedossa se jää pois. Näytä sama tieto molemmissa, kun se on tallennettu. Säilytä myös värinumeron ja erän mahdolliset etunollat.

Esimerkiksi kaksi samanväristä kerää erottuisivat näin.

| Lanka | Väri | Värjäyserä |
|---|---|---|
| Novita 7 Veljestä | Metsänvihreä nro 044 | 068421 |
| Novita 7 Veljestä | Metsänvihreä nro 044 | 068537 |

Tärkein kokeilu on valita oikea erä kahdesta muuten samanlaisesta lankakortista ja tarkistaa se myöhemmin projektista.

### 2. Avaa lankakuva koko näytölle

Lankakorttiin voi jo valita kuvan galleriasta. Nykyisin kuvan napauttaminen avaa kuvan vaihdon. Ehdotus on avata napautuksella koko kuva, jota voi suurentaa ja siirtää kuten edistymiskuvia. Säilytä **Vaihda lankakuva** selkeänä erillisenä toimintona. Kuvan lisäyksen yhteydessä voi kertoa, että myös vyötteen voi kuvata.

Tämä helpottaa pienen tekstin lukemista. Testaajan toivoma automaattinen kenttien täyttö on erillinen, alla kuvattu ominaisuus.

### 3. Tuo muistutus näkyviin juuri oikealla kerroksella

Nyt muistutuksesta voi saada värinäpalautteen, mutta muistutuskortti on projektin sisältöjen ja lisälaskureiden jälkeen. Se voi jäädä huomaamatta, kun käyttäjä katsoo vain laskurin lukemaa.

Näytä ajankohtainen viesti laskurin lukeman yhteydessä ja anna käyttäjän kuitata se. Kun muistutusta ei ole, sille ei varata tilaa. Säilytä nykyinen muistutuskortti, muistutusten hallinta ja värinäasetukset. Lukeman, laskuripainikkeiden, Kumoa-toiminnon ja käynnissä olevan työskentelyn hallinnan pitää mahtua näkyviin myös muistutuksen aikana.

### 4. Lisää oikotie PDF-ohjeeseen

Kun projektilla on PDF-ohje, laskurin yläpalkista voisi avata ensisijaisen dokumentin yhdellä painalluksella. Säilytä projektin nimi, valikko ja nykyinen Ohje ja dokumentit -reitti kaikkien tiedostojen hallintaan. Pelkkä verkko-ohje ei tuo näkyviin PDF-painiketta.

### 5. Kokeile omaa kuvaa Jatka-kortissa

Käytä projektin omaa uusinta edistymiskuvaa, jos sellainen on. Ilman kuvaa kortti säilyy nykyisellään. Kuvan pitää jättää tilaa lukemalle, tavoitteelle, työskentelyajalle ja Jatka-painikkeelle. Kortin runko avaa edelleen projektin yleisnäkymän ja Jatka-painike laskurin.

## Testaajan tärkein toive on automaattinen vyötteen tunnistus

**Tavoite on, että käyttäjä kuvaa vyötteen, tarkistaa valmiiksi täytetyt kentät ja painaa Tallenna. Kun tiedot tunnistuvat, mitään ei tarvitse kirjoittaa, kopioida tai liittää.**

Suomenkielinen testaajapalaute koski projektin lankatietojen työlästä kirjoittamista ja vyötteen pienten merkintöjen lukemista. Pelkkä valokuva tai puhelimen kuvagalleriasta käsin kopioitu teksti ei täytä tätä toivetta.

### Miltä käyttö voisi näyttää?

1. Käyttäjä avaa projektin **Lanka**-näkymän ja valitsee **Kuvaa langan vyöte**. Myös valmiin kuvan voisi valita galleriasta.
2. Puhelin lukee kuvan ja sijoittaa tunnistetut tiedot oikeisiin kenttiin. Värinumero ja värjäyserä pysyvät erillään.
3. Käyttäjä voi verrata tietoja suurennettavaan kuvaan, korjata yksittäisen kentän tai ottaa uuden kuvan. Epäselviä arvoja ei arvata.
4. Käyttäjä tallentaa langan projektiin. Nykyiset vaihtoehdot **Valitse omista langoista** ja **Lisää lanka tähän projektiin** säilyvät myös puhelimissa, joissa tunnistus ei ole käytettävissä.

Tavoiteltavia kenttiä ovat valmistaja, langan nimi, värin nimi ja numero, värjäyserä, kerän paino, metrimäärä, kuitusisältö, langan vahvuusluokka, puikkosuositus ja neuletiheys. Ensimmäisenä kannattaa todentaa värinumeron ja värjäyserän osumat oikeilla vyötteillä.

Nykyinen projektin lankamuistiinpano ja Omat langat -lankakortti sisältävät eri tiedot. Lankakortissa on valmiiksi erilliset kentät värinumerolle ja erälle. Myöhemmin kannattaa ratkaista, miten tunnistetut tiedot tallennetaan projektista ilman kaksinkertaista kirjaamista. Projektikohtaisen muistiinpanon käyttö säilyy. Vyötteen kuvaa ei pidä sekoittaa työn edistymiskuviin tai nostaa vahingossa Jatka-kortin kuvaksi.

### Mistä vanha paikallinen toteutus löytyy?

**Oikea lähtökohta on [Git-versio 3e5a877f, 18.4.2026](https://github.com/Insaner1980/KnitTools/tree/3e5a877fdb675d52efcaf98a244166ab3985f82b/app/src/main/java/com/finnvek/knittools/ai).** Siinä ML Kit luki tekstin kuvasta ja puhelimen Gemini Nano jakoi sen kenttiin. Jos Nano ei ollut käytettävissä, sovellus kokeili rajatumpia tekstisääntöjä.

| Tiedosto vanhassa versiossa | Mitä siitä kannattaa hyödyntää |
|---|---|
| `ai/ocr/YarnLabelScanner.kt` | Kuvan lukeminen ja tunnistustavan valinta |
| `ai/nano/YarnLabelNanoParser.kt` | Tekstin jakaminen lankakortin kenttiin puhelimen omalla mallilla |
| `ai/ocr/YarnLabelParser.kt` | Sääntöihin perustuva varavaihtoehto |
| `ui/screens/yarncard/YarnCardViewModel.kt` | Tunnistettujen tietojen siirtäminen lomakkeelle toiminnossa `loadFromScan` |
| `YarnLabelNanoParserTest.kt` ja `YarnLabelParserTest.kt` | Aiemmat testit ja esimerkit tunnistuksen arviointiin |

Myöhempi Git-tunniste `ai-versio-ennen-poistoa-2026-05-22` sisältää jo pilveen perustuvan Gemini Flash Lite -ratkaisun. Tekoälytoiminnot poistettiin versiossa `47314386`. Poimi aikanaan vain tarvittavat paikallisen tunnistuksen osat ja sovita ne nykyiseen KnitToolsiin. Koko vanhan sovellusversion palauttaminen vaarantaisi myöhemmät muutokset.

### Milloin tätä kannattaa kokeilla?

Tunnistus jää myöhemmäksi. Kun työ aloitetaan, kokeile sitä erillään testaajille jaettavasta sovelluksesta. Vertaa vanhaa kaksivaiheista tunnistusta puhelimen nykyiseen mahdollisuuteen tulkita kuva suoraan. Arvioi tuloksia samoilla erikielisillä vyötteillä, myös silloin kun numero alkaa nollalla, kuva on epäselvä tai jokin tieto puuttuu.

Kuvan ja tekstin käsittelyn pitää tapahtua puhelimessa. Ulkoista tekoälypalvelua ei hankita, pilvivaihtoehtoa ei lisätä eikä muita poistettuja tekoälytoimintoja palauteta. Laitetuki ja mallin saatavuus tarkistetaan puhelimessa. Myös mahdolliset mallilataukset ja Googlen keräämät tekniset käyttötiedot on selvitettävä ennen julkaisua.

Google kuvaa [laitetuen ja paikallisen käsittelyn](https://developers.google.com/ml-kit/genai), [kuvan ja tekstin tulkinnan](https://developers.google.com/ml-kit/genai/prompt/android) sekä [ML Kitin teknisten tietojen keruun](https://developers.google.com/ml-kit/terms). Vanhan koodin löytyminen on varmistettu. Sen toimivuutta nykyisessä sovelluksessa tai yksittäisessä puhelimessa ei ole vielä kokeiltu.

## Julkaisun jälkeen harkittavat parannukset

| Idea | Miten se sopisi KnitToolsiin |
|---|---|
| Laskurin lukitus | Vapaaehtoinen lukitus estäisi vahinkopainallukset. Lukituksen avaamisen pitää olla helppoa. |
| Suurempi napautusalue | Käyttäjä voisi halutessaan lisätä kerroksen napauttamalla lukeman aluetta. Nykyiset painikkeet säilyvät. |
| Viimeisin työskentely | Projektissa voisi lukea esimerkiksi ”Viimeksi työskennelty eilen”. Tieto perustuu todelliseen työskentelyyn, sillä nimen muokkauskin voi muuttaa projektin päivitysaikaa. |
| Neulonta ja virkkaus | Tee käsityölaji helposti tunnistettavaksi nykyisten kuvakkeiden ja tekstien avulla. Säilytä projektin oma laskentayksikkö. |
| Projektiin käytetty aika | Näytä kokonaisaika vain, kun työskentelyä on tallennettu. Pidä se erillään käynnissä olevan työskentelyn kestosta. |
| Viikon yhteenveto ja peräkkäiset harrastuspäivät | Arvioi näitä Tilastot-välilehdellä. Projektit säilyy aloitusnäkymänä ilman uutta Koti-välilehteä tai tilaa vievää tervehdystä. |
| Suurempi aloitusnäytön widget | Näytä nykyisten säätimien ja tavoitteen lisäksi ajankohtainen muistutus, toiston numero ja kerros toistossa, jos tilaa riittää. Säilytä pienet widgetit. |
| Laskuri lukitusnäytöllä | Selvitä Androidin ja eri puhelinten tuki, vahinkopainallukset sekä lukitulla näytöllä näkyvien projektitietojen yksityisyys. Vertailukuvat ovat iPhonesta. |

## Kirjoneulekaavion editorin yhteydessä

Kaavaeditori ei tule suljetun testauksen aikana. Sen lukutilaa suunniteltaessa kannattaa tarkastella myös nykyistä PDF-lukijaa, jossa on jo laskuri, lukuviivat ja kerroksen seuranta.

1. **Koko näytön lukutila.** Anna käyttäjän piilottaa työkalurivit ja palauttaa ne helposti. Kokeile siirrettävää pientä laskuria, jonka voi siirtää pois luettavan kohdan päältä.
2. **Ohje ja muistiinpanot käden ulottuville.** Kokeile laskurin alta avattavaa näkymää, jossa voi vaihtaa ohjeen ja muistiinpanojen välillä. Säilytä nykyiset lukijat, muistiinpanoeditori ja projektin viisi sisältölaattaa.
3. **Kaavion kerros myös tekstinä.** Esimerkiksi ”Kerros 12. Neulo kolme valkoisella, kaksi sinisellä ja kolme valkoisella.” Tekstin voi muodostaa kaavion ruuduista ja värien nimistä ilman tekoälyä.

Verkkokommentissa mainittu [VoiceOver](https://support.apple.com/fi-fi/guide/iphone/iph2f623a095/ios) on Applen näytönlukija. Androidissa vastaava on [TalkBack](https://support.google.com/accessibility/android/answer/6283677?hl=fi). Kun laskurin arvo, painikkeiden tehtävät ja kerroksen teksti ovat näytönlukijan luettavissa, puhelin hoitaa ääneen lukemisen. KnitToolsiin ei tarvita omia äänikomentoja, mikrofonia tai puhepalvelua.

## Mikä säilyy kaikissa vaihtoehdoissa?

Käytä KnitToolsin nykyisiä vaalean ja tumman teeman värejä, kirjasimia, laskuripainikkeita, käsityöaiheisia kuvakkeita ja yhteisiä käyttöliittymän osia. Käyttäjän omat valokuvat sopivat projekteihin. Vertailusovelluksen värejä, kuvitusta ja korttien ulkoasua ei kopioida. Uusia koristeellisia pystyraitoja tai piste-erottimia ei lisätä.

Kaikki nykyiset ominaisuudet, käyttäjän tiedot, navigointi ja käyttöoikeudet säilytetään. Jos uusi toiminto ei mahdu näkymään ilman nykyisen toiminnon menettämistä, suunnitelmaa muutetaan tai idea jätetään myöhemmäksi.

## Alkuperäinen aineisto

Kansiossa `C:\Users\EmmaH\Downloads\knittools-ideoita` on kuusi vertailukuvaa ja `knittools-ideoita.md`. Kaksi englanninkielistä verkkokommenttia koskevat koko näytön ohjetta, keskeneräisiä töitä ja näytönlukijaa. Suomenkielinen palaute on KnitToolsin testaajalta.

| Kuva | Aihe |
|---|---|
| `unnamed.webp` | Laskuri, ohje ja muistiinpanot |
| `unnamed (1).webp` | Lukitusnäyttö |
| `unnamed (2).webp` | Aloitusnäytön widgetit |
| `unnamed (3).webp` | Työn jatkaminen ja viikon yhteenveto |
| `unnamed (4).webp` | Keskeneräisten projektien lista |
| `unnamed (5).webp` | Tumma teema ja ajankohtainen muistutus |
