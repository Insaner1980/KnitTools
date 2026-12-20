# KnitTools – palautteet ja kehitysideat

Päivitetty 18.12.2026. **KnitTools 1.0.0 (10) oli Alpha-testaajien saatavilla. Versio 11 oli Googlen arvioinnissa** klo 22.38 Suomen aikaa. Ennakkotarkistukset olivat valmistuneet. Hyväksyntää ja jakelua ei ollut vielä vahvistettu.

**Seuraavaksi kerätään palautetta.** Versiolla 10 voi jo kokeilla lukuviivaa suurennetussa kaaviossa. Kun versio 11 on saatavilla, pyydä testaajaa järjestämään ohjesivut, poistamaan huono otos ja palaamaan kesken jääneeseen työhön. Kirjaa, missä näkymässä hän tarvitsee apua ja mikä versio hänellä on käytössä.

Tähän tiedostoon kootaan jatkossa sekä testaajien kokemukset että omat kehitysideat. Jokaisen päivityksen yhteydessä merkitään, missä versiossa asia tarkistettiin, mitä havaittiin ja jäikö käyttäjälle vielä jokin ongelma.

| Merkintä | Mitä se tarkoittaa |
|---|---|
| **Toteutettu** | Toiminto sisältyy mainittuun versioon. Testaajan kokemus kirjataan erikseen. |
| **Arvioinnissa (11)** | Muutos sisältyy Googlelle lähetettyyn versioon 11. Testaajajakelu odottaa hyväksyntää. |
| **Osittain** | Osa tavoitteesta toteutuu tai toiminto löytyy vain tietyssä näkymässä. |
| **Selvitettävä** | Käyttäjän tarkoittama tilanne tai ongelman syy on vielä epäselvä. |
| **Ehdotus** | Parannus puuttuu tarkistetusta versiosta. Toteutuksesta ei ole päätetty. |
| **Myöhemmin** | Idea säilytetään jatkoa varten. |

## 1. Testaajapalaute 14.12.2026 – ohjekuvien järjestys ja poistaminen

> Vähä piti etsiä mistä saa kuvan pois ku otin huonosti mut kyl se sieltä löyty ku etsii ja jos lisää kuvia nii onko vaikeaa saada se jotenkin niin et pystyy app kautta vaihtamaan kuvien järjestystä esim ohje sivujen jos ottaa esim ohjeista kuvia ja ne menee vähä epäloogisee järjestykseen jos laittaa galleria kautta siis. Vähä ehkä selitin vaikeasti mut toi tuli mieleen, toki en oo varma onko siellä sellanen jossain mut en viel löytänyt ja onko haastavaa saada sellainen tai edes järkevää tai hyvä

Testaaja löysi poistamisen etsimällä. Hän haluaisi myös korjata galleriasta valittujen ohjesivujen järjestyksen KnitToolsissa. Viestistä ei käy ilmi, oliko PDF jo luotu tai oliko poistettava kuva samassa näkymässä.

### Miten kuvia käsitellään eri näkymissä?

| Missä käyttäjä on? | Mitä siellä voi tehdä? |
|---|---|
| **Valitse kuvia → Tarkista ohjeen sivut** | **Toteutettu jo versiossa 9.** Ennen PDF:n luomista voi järjestää enintään 20 sivua ja jättää kuvia pois valinnasta. Alkuperäiset galleriakuvat säilyvät. Versiossa 10 siirtonuolten suunnat ovat ← ja →. |
| **Ota ohjekuva** | **Toteutettu.** Myös kameralla otetut ohjesivut tulevat samaan tarkistusnäkymään. Huonon otoksen voi poistaa ja uuden ottaa ennen PDF:n luomista. |
| **Valmis PDF** | **Ehdotus.** Tallennetun PDF:n yksittäisten sivujen järjestämistä tai poistamista ei löytynyt lukijasta. Projektin erillisten PDF-tiedostojen keskinäistä järjestystä voi vaihtaa. |
| **Projektin edistymiskuva** | **Arvioinnissa (11).** Projektin ja kirjaston gallerioissa on lyhyt ohje. Avatun kuvan ulkopuolella näkyvät **Jaa** ja **Poista kuva**. Poisto vaatii vahvistuksen. Vielä on epäselvää, tarkoittiko testaaja tätä näkymää. |

[Aiempi kuva tarkistusnäkymästä](<screenshots/pixel-9-julkaisukuvat-2026-12-04-kierros-3/fi/light/113-import-pattern-images.png>) näyttää yhden valitun sivun. Siksi molemmat nuolet ovat siinä harmaita. Usean sivun luettelossa sivut ovat allekkain. Sivusuuntaiset nuolet voi tulkita selauspainikkeiksi.

### Mitä versiossa 11 muuttui ennen PDF:n luomista?

1. **Sivujärjestys.** Suurempien pikkukuvien vieressä olevat nuolet ↑ ja ↓ siirtävät sivua listan suuntaisesti. Yhdellä sivulla järjestämisohje ja nuolet jäävät pois. **Poista sivu** näkyy silloinkin.
2. **Esikatselu.** Ohje ”Napauta kuvaa. Voit suurentaa tai suoristaa sen.” kertoo, mitä pikkukuvasta avautuu. Kuvaa voi suurentaa ja siirtää. Sulkeminen palauttaa samaan kohtaan luettelossa.
3. **Suoristus.** Kulmaa voi säätää 0,1 asteen askelin välillä −15°…+15° ja kuvaa voi kääntää 90° kerrallaan. **Käytä** tallentaa säädön kyseiselle sivulle. Korjaus seuraa kuvaa järjestystä muutettaessa ja näkyy PDF:ssä. Alkuperäinen kuva säilyy.

**Varmennettu Samsungilla.** Sivut siirrettiin järjestyksestä **1, 3, 2** järjestykseen **1, 2, 3**. Luodussa PDF:ssä näkyivät oikeassa järjestyksessä Aloitus, Kaarroke ja Hihat. Lähdekuvat säilyivät ennallaan.

**Kokeilu testaajalle jakelun alettua.** Anna samat kolme sivua väärässä järjestyksessä ja yksi huono otos. Pyydä tekemään PDF kertomatta etukäteen, mitä painikkeita pitää käyttää. Kirjaa, löysikö testaaja järjestämisen, suoristamisen ja poiston itse.

**Myöhemmin** sivuja voisi järjestää myös sormella raahaamalla. Säilytä nuolet vaihtoehtona. Valmiin PDF:n muokkaaminen on suurempi erillinen työ, sillä kirjanmerkkien, merkintöjen, laskurimerkkien ja tallennetun lukukohdan pitää pysyä oikeilla sivuilla. Selvitä ensin, tarvitseeko testaaja tätä.

**Tarkentava viesti testaajalle**

> Tarkoititko kuvien järjestämistä heti galleriasta valitsemisen jälkeen vai vasta sitten, kun olit jo tehnyt niistä PDF:n? Ja missä kohdassa jouduit etsimään kuvan poistoa? Oliko se ohjetta tehdessä vai projektin kuvissa?

## 2. Aiempi testaajapalaute – työn jatkaminen ja ohjeen lukeminen

Testaaja vaihteli kahden projektin välillä, teki kuvasta PDF:n ja yritti seurata pientä, hieman vinossa olevaa kaaviota. Kokemuksessa on viisi erillistä asiaa.

| Testaajan kokemus | Ratkaisu ja versio | Mitä vielä selvitetään? |
|---|---|---|
| Projektia vaihtaessa on vaikea löytää kohtaa, josta kerrosten laskeminen alkoi. | **Arvioinnissa (11).** Seuraavaksi-teksti ja Jatka-kortin kuva auttavat tunnistamaan työn. Laskurihistoriassa voi verrata lukemaa edistymiskuvaan. | Kokeile vaihtoa A → B → A. Kysy, tarvittiinko työvaihetta, laskurin aloituslukemaa vai paikkaa PDF:ssä. |
| Kuvasta tehdyssä PDF:ssä ”automaattinen laskuri” jäi epäselväksi. | **Toteutettu (10).** Lukija näyttää seurannan tilan, neuvoo kohdistamaan kaksi kohtaa ja tarjoaa keskeytyksen jälkeen **Jatka seurantaa**. Lukuviiva liikkuu, kun käyttäjä muuttaa päälaskuria. | Varmista, tarkoittiko testaaja viivan seurantaa ja osaako hän jatkaa sitä tauon jälkeen. |
| Kameralla otettu kaavio jäi vinoon. | **Arvioinnissa (11).** Suorista kuva ennen PDF:n luomista. Samsungin kokeessa saman kaaviorivin päiden korkeusero pieneni 73 pikselistä 1,5 pikseliin. | Kokeile testaajan omalla vinolla kaaviolla, seuraako viiva samaa kerrosta koko sivun leveydeltä. |
| Lukuviivan siirto onnistui vasta pienentämisen jälkeen. | **Toteutettu (10).** Ongelma toistui Samsungilla. Kahva pysyy nyt näkyvän sivualueen reunassa, kun viiva on näkyvissä. Viisinkertaisella suurennuksella viiva siirtyi yhden ruudun kaavion pysyessä paikallaan. | Varmista testaajalta, onnistuuko siirto myös hänen puhelimellaan. |
| Pientä kaaviota oli hankala lukea vaaka-asennossa. | **Osittain (10).** Samsungilla kaavion korkeus kohdistuksen aikana kasvoi 140 pikselistä 742 pikseliin. Numeronäppäimistön kanssa tilaa jäi 268 pikseliä. | Kysy, riittääkö uusi tila. Työkalupalkit piilottava koko näytön lukutila on erillinen jatkoidea. |

**Kameraongelma on edelleen avoin.** Testaajan HONOR Magic8 Lite -puhelimella sovellus sulkeutui ajoittain kuvan hyväksymisen jälkeen. Versioon 8 lisättiin diagnostiikkaa. Kuvien käsittelyn parannukset versiossa 11 eivät vahvista, että sulkeutumisongelma olisi ratkennut. Kirjaa mahdollisesta uudesta tapauksesta sovellusversio, ajankohta ja kuvaustilanne.

## 3. Langan vyötteen kuvaaminen ja automaattinen täyttö

> Hei.... Näin ikänäköisenä... Ku laittaa projekti langan tiedot nii kauhee näpyttely... Voisko langan vyötteen kuvata nii saa kaikki värierä yms tiedot

**Myöhemmin. Automaattinen täyttö ei sisälly versioon 11.** Kuvan suurentaminen ja värjäyserän näyttäminen helpottavat lukemista. Testaajan varsinainen tavoite on saada tiedot suoraan oikeisiin kenttiin ilman kirjoittamista, kopiointia tai liittämistä.

1. Käyttäjä valitsee projektin Lanka-näkymästä **Kuvaa langan vyöte** tai valmiin kuvan galleriasta.
2. Puhelin lukee kuvan ja täyttää tunnistetut kentät. Epävarmat kohdat jätetään tarkistettaviksi. Värinumero **044** ja värjäyserä **068537** säilyvät erillään etunollineen.
3. Käyttäjä tarkistaa tiedot suurennettavasta kuvasta, voi tarvittaessa korjata arvon tai ottaa uuden kuvan ja painaa **Tallenna**.
4. Lanka liitetään projektiin ilman kaksinkertaista kirjaamista. Nykyiset omien lankojen ja projektikohtaisten muistiinpanojen käyttötavat säilyvät. Vyötekuva kuuluu langalle, eikä sitä käytetä projektin edistymiskuvana.

Ensimmäinen kokeilu kannattaa rajata värinumeroon ja värjäyserään. Muita tavoiteltavia tietoja ovat valmistaja, langan nimi, värin nimi, kerän paino, metrimäärä, kuitusisältö, vahvuusluokka, puikkosuositus ja neuletiheys.

**Vanha paikallinen toteutus löytyi [Git-versiosta 3e5a877f](https://github.com/Insaner1980/KnitTools/tree/3e5a877fdb675d52efcaf98a244166ab3985f82b/app/src/main/java/com/finnvek/knittools/ai).** `YarnLabelScanner.kt` luki kuvan tekstin, `YarnLabelNanoParser.kt` jäsensi sen puhelimen Gemini Nanolla ja `YarnLabelParser.kt` tarjosi sääntöpohjaisen vaihtoehdon. Samassa versiossa on vanhoja testejä. Tarkista aikanaan myös lomakkeen `loadFromScan`. Myöhempi pilvipohjainen versio ei sovi tähän tavoitteeseen.

Käsittele kuva ja teksti puhelimessa. Ulkoista tekoälypalvelua ei hankita. Selvitä ennen mahdollista toteutusta laitetuki, mallilataukset, tietojen käsittely ja tunnistuksen luotettavuus eri kielillä. Kokeile myös puuttuvia tietoja, huonoja kuvia ja kahta lähes samanlaista vyötettä. Vanhan koodin toimivuutta nykyisessä sovelluksessa ei ole varmistettu. Pidä kokeilu erillään suljetusta testiversiosta.

## 4. Mitkä aiemmista käyttöliittymäideoista on jo tehty?

| Aihe | Tilanne suljetussa testauksessa |
|---|---|
| Värjäyserä ja etunollat | **Toteutettu.** Erä näkyy lankaa valittaessa, projektin lankalistassa ja yleisnäkymässä. Aiemmassa Samsung-testissä erotettiin muuten samanlaiset langat. |
| Minkä tahansa lankakuvan katselu | **Toteutettu.** Tallennetun kuvan saa koko näytölle, sitä voi suurentaa ja siirtää. **Vaihda lankakuva** on erillinen toiminto. Kuvaksi sopii myös vyöte. Aiempi Samsung-testi kattoi katselun ja vaihdon. |
| Laskurin PDF-oikotie | **Toteutettu.** Yläpalkista avautuu luettavissa oleva ensisijainen PDF tallennetulle sivulle. Pelkkä verkko-ohje ei tuo painiketta näkyviin. Aiemmassa Samsung-testissä palattiin sivulle 2. Ohje ja dokumentit -reitti säilyy. |
| Seuraa käyttöä ja Tallenna omiin lankoihin | **Toteutettu.** Toiminnoilla on kuvake, reunus ja yhteinen vasen linja. Tummassa teemassa painikkeet ovat läpinäkyviä, vaaleassa niillä on vaalea pohja. Muut sovelluksen tekstitoiminnot arvioidaan tarpeen mukaan. |
| Liian pieni teksti ja sanojen katkeilu | **Toteutettu tarkistetuissa näkymissä.** Tekstikokoja ja rivitystä yhtenäistettiin sovelluksessa. Lankakorttien nimiä, navigaatiota, valitsimia ja pitkiä projektinimiä korjattiin. Pienoisohjelman tekstikoko säilyi. Jokaisen mahdollisen käyttäjätekstin mahtumista ei voi päätellä tästä. |
| Kontrasti molemmissa teemoissa | **Toteutettu.** Edistymiskuvan projektinimi, lankakuvan katselimen järjestelmäpainikkeet ja kirjastojen **Valitse kaikki** korjattiin. Aiemman Samsung-raportin mukaan viimeisen kontrasti oli vaaleassa teemassa 7,46:1 ja tummassa 8,57:1. |
| Ajankohtainen muistutus laskurin vieressä | **Osittain.** Ajankohtainen muistutus ja kuittaus ovat olemassa. Kortti on sisältölaattojen ja lisälaskureiden jälkeen. Lyhyttä viestiä lukeman yhteydessä ei ole. |
| Oma edistymiskuva Jatka-korttiin | **Arvioinnissa (11).** Kortti näyttää uusimman edistymiskuvan, jos kuva on käytettävissä. Puuttuvan tai vioittuneen kuvan tilalla käytetään kuvatonta asettelua. |

**Muistutuksen jatkoidea.** Näytä esimerkiksi ”Kavenna nyt 2 silmukkaa” ja kuittaus vain oikealla kerroksella. Säilytä nykyinen kortti, hallinta ja värinä. Kokeile luonnoksella, mahtuvatko laskuri, Kumoa ja työskentelyn hallinta edelleen näkyviin. Nykyinen asettelu varaa ensimmäisen näkymän laskemiselle.

**Jatka-kortin seuranta.** Kysy, auttavatko kuva ja seuraava työvaihe valitsemaan oikean projektin. Kortin muu osa avaa projektin yleisnäkymän ja Jatka-painike laskurin.

## 5. Muut ideat ja verkkokommentit

Kaksi englanninkielistä kommenttia koski toista sovellusta. Niistä saatiin vertailuideoita. Ne eivät ole KnitToolsin testaajien ilmoittamia vikoja.

| Idea | Tilanne ja suositus |
|---|---|
| Kaikki keskeneräiset työt aloitusnäkymässä | **Toteutettu.** Projektit on aloitusnäkymä. Keskeneräisten töiden lista ja Jatka-kortti palvelevat tätä tarkoitusta. Säilytä nykyinen navigointi ja kansiosuodatus. |
| PDF koko näytölle ja kelluva laskuri | **Osittain.** Projektin PDF-lukijan alapalkissa on laskuri. Työkalurivien piilottamista ja siirrettävää pientä laskuria voi kokeilla yhdessä kohdan 2 lukutilan kanssa. |
| Ohje ja muistiinpanot rinnakkain | **Osittain.** Projektin muistiinpanoihin pääsee PDF-lukijan valikosta. Myöhemmin voisi kokeilla laskurin alta avautuvaa näkymää, jossa vaihdetaan ohjeen ja muistiinpanojen välillä. Säilytä nykyiset lukijat, muistiinpanoeditori ja viisi sisältölaattaa. |
| Näytönlukija näkövammaisille neulojille | **Osittain.** Verkkokommentissa kysyttiin Applen VoiceOverista. Androidin vastine on TalkBack. Laskurilla ja ohjesivujen painikkeilla on kuvauksia. Aiemmasta testauksesta on kirjaus projektiohjeissa. Tämä ei takaa jokaisen työnkulun saavutettavuutta. Omaa puhepalvelua tai mikrofonia ei tarvita. |
| Suurempi napautusalue laskurissa | **Toteutettu.** Suuren numeron napauttaminen kasvattaa lukemaa valitun askelkoon verran. Myös pluspainike säilyy. Erillistä päälle ja pois kytkettävää valintaa ei löytynyt. |
| Laskurin lukitus vahinkopainallusten estämiseksi | **Myöhemmin.** Harkitse helposti avattavaa vapaaehtoista lukitusta. Näytön pitäminen hereillä ratkaisee eri ongelman. |
| Viimeisin työskentely | **Osittain.** Tilastoissa hyödynnetään tallennettuja työskentelykertoja. Projektikortin muokkausaika voi muuttua muustakin syystä. Mahdollinen ”Viimeksi työskennelty eilen” tulee laskea oikeista työskentelykerroista. |
| Neulonta ja virkkaus erottuvat | **Toteutettu perustoiminnoissa.** Käsityölaji, lajikohtainen Jatka-teksti ja projektin oma laskentayksikkö ovat käytössä. Arvioi lisämerkintöjen tarve käyttäjäpalautteesta. |
| Projektiin käytetty aika | **Toteutettu.** Projektin yleisnäkymässä näytetään tallennettu kokonaisaika, kun minuutteja on kertynyt. Käynnissä olevan työskentelyn kesto näkyy erikseen. |
| Viikon yhteenveto ja peräkkäiset harrastuspäivät | **Toteutettu Tilastoissa.** Viikkonäkymä sekä nykyinen ja paras päiväputki ovat olemassa. Uutta Koti-välilehteä ei tarvita. |
| Suurempi aloitusnäytön pienoisohjelma | **Osittain.** Nykyinen mukautuu kokoon ja näyttää tavoitteen. Harkitse suureen kokoon ajankohtaista muistutusta, toiston numeroa ja kerrosta toistossa. Säilytä pienet koot. |
| Laskuri lukitusnäytöllä | **Myöhemmin.** Nykyinen pienoisohjelma on määritelty aloitusnäytölle. Ennen kokeilua selvitä laitetuki, vahinkopainallukset ja projektitietojen näkyminen lukitulla puhelimella. Vertailukuvat ovat iPhonesta. |

### Kaavioeditori vasta suljetun testauksen jälkeen

**Kaavioeditori ei kuulu suljettuun testaukseen.** Sen puuttuminen tarkistettiin myös version 11 lähdekoodista ja allekirjoitetusta paketista. Pidä prototyyppi erillään.

Lisäidea on esittää kaavion kerros myös tekstinä, esimerkiksi ”Kerros 12. Neulo kolme valkoisella, kaksi sinisellä ja kolme valkoisella.” Teksti voidaan muodostaa editorin ruuduista ja värien nimistä ilman tekoälyä. Näytönlukija voi lukea sen. Tämä idea koskee editorissa tehtyä kaaviota.

### Musen kohderyhmätutkimus 15.12.2026 – viisi kehitysideaa

Musen mukaan kerroslasku katosi neljässä toisistaan riippumattomassa lähteessä ja työvaihe unohtui tauon jälkeen kolmessa. Laskuria käyttäväkin voi unohtaa painaa sitä. Toisaalta lukema voi olla aivan oikein, vaikka tekijä ei enää tiedä, onko seuraavaksi vuorossa lisäys vai tavallinen kerros.

Alla on tutkimuksen alkuperäinen tärkeysjärjestys ja alustava työmääräarvio. Kahden ensimmäisen idean toteutus on mukana versiossa 11. Päivitetty etenemisjärjestys on kohdassa 6.

| Ehdotus | Arvioitu hyöty | Arvioitu työmäärä |
|---|---|---|
| 1. Mihin jäinkään? | Erittäin suuri | Pieni–keskisuuri |
| 2. Kerroslaskun pelastaminen | Erittäin suuri | Keskisuuri |
| 3. Mallikertojen laskeminen PDF-lukijassa | Suuri | Keskisuuri |
| 4. Silmukkamäärän tarkistuspisteet | Suuri | Keskisuuri |
| 5. Mihin omat langat riittävät? | Kohtalainen | Suuri |

#### 1. Mihin jäinkään?

**Arvioinnissa (11).** Valitse laskurissa **Lisää seuraava työvaihe** ja kirjoita, mistä jatkat. Teksti näkyy laskurissa ja kyseisen projektin Jatka-kortilla. Kynästä voit muokata tekstiä tai merkitä työvaiheen tehdyksi. Tieto tallentuu projektikohtaisesti ja toimii ilman verkkoyhteyttä myös ilmaisversiossa.

**Alkuperäinen luonnosesimerkki**

> **Sophie-huivi**
>
> Kerros 86 / 152
>
> **Seuraavaksi**
> Neulo vielä yksi tavallinen kerros. Aloita sitten kavennukset.
>
> Viimeksi työskennelty 4 päivää sitten.

**Myöhemmin.** Työvaiheen voisi ehdottaa kerrosmuistutuksen tai lisäys- ja kavennuslaskurin perusteella, kun se käy tiedoista yksiselitteisesti ilmi. Esimerkin viimeisin työskentely pitäisi päätellä tallennetusta työskentelykerrasta.

#### 2. Kerroslaskun pelastaminen

**Arvioinnissa (11).** Kuvateksti ei enää peitä kuvaushetken lukemaa. Päivämäärä, kuvateksti ja nollaa suurempi lukema näkyvät projektin galleriassa, kirjastossa ja katselimessa. Kuvatekstin muokkaus tai laskurin muuttaminen ei muuta kuvalle tallennettua lukemaa.

**Laskurihistoria → Kadotitko laskun?** Vertaa nykyistä lukemaa uusimman käytettävissä olevan edistymiskuvan lukemaan ja tarkista myöhemmät muutokset. Laskurihistorian valikkoriville tulee vinkki, kun vertailukuva aukeaa ja siinä on näytettävä lukema. Alla on esimerkki kerroksia laskevasta projektista.

| Tapahtuma | Kerros |
|---|---|
| Edistymiskuva ”Hihan kavennukset alkavat” | 42 |
| Tänään klo 18.42 | 43 |
| Tänään klo 18.48 | 44 |
| Tänään klo 18.55 | 45 |

**Korjaa lukema** näyttää vaikutuksen linkitettyihin laskureihin ennen vahvistusta. Korjauksen voi kumota. Samsungin kokeessa lukema vaihtui 45:stä 47:ään ja linkitetyt laskurit 8:sta 10:een sekä 2:sta 4:ään. Kuvan lukema pysyi 42:ssa. Erotus näytetään ilman yksikköä, koska kuvalle ei tallennu tietoa siitä, mitä laskuri kuvaushetkellä laski.

**Yhteinen tavoite kahdelle ensimmäiselle idealle** on, että pitkänkin tauon jälkeen tekijä löytää sekä oikean kohdan että seuraavan työvaiheen. Mahdollinen markkinointiteksti, jos tämä onnistuu käytännössä, olisi *“Put your knitting down for three months. Pick it up exactly where you left off.”*

#### 3. Mallikertojen laskeminen PDF-lukijassa

**Osittain.** Projektin PDF-lukijassa on jo päälaskuri ja lukuviivat. Kun samalla kerroksella toistetaan sama kuvio kahdeksan kertaa, pelkkä kerrosnumero ei kerro, montako kuviota on jo tehty.

**Ehdotus.** Käyttäjä voisi valita yhden lisälaskurin näkyviin päälaskurin viereen ja muuttaa sen lukemaa poistumatta ohjeesta. Esimerkiksi **Kerros 24** ja **Mallikerta 3 / 8** näkyisivät yhtä aikaa. Mallikerran lisääminen ei siirtäisi lukuviivaa seuraavalle kerrokselle. Samaa ratkaisua voisi myöhemmin kokeilla kaavioeditorin lukutilassa.

#### 4. Silmukkamäärän tarkistuspisteet

**Ehdotus.** Kerrosmuistutukseen voisi lisätä ohjeen mukaisen silmukkamäärän. Kun käyttäjä saapuu tarkistuspisteeseen, hän voisi syöttää itse laskemansa määrän ja nähdä erotuksen heti.

> **Kerros 32**
>
> Ohjeen mukaan 252 silmukkaa
> Laskettu 268 silmukkaa
> **16 silmukkaa liikaa**

Esimerkki perustuu virkkaajan kertomaan laskuvirheeseen. Tarkistus voisi auttaa huomaamaan virheen jo kaarrokkeen, hihan tai raglanlisäysten aikana.

#### 5. Mihin omat langat riittävät?

**Myöhemmin.** Yhdistä omat lankakortit ja langanmenekin arviointi. Käyttäjä voisi valita yhden tai useamman yhteensopivan langan ja katsoa, mitä jäljellä olevasta määrästä voisi tehdä. Esimerkiksi 420 metrille voisi vertailla pipon, lapasten, pienen huivin ja paidan arvioitua menekkiä.

Huomioi langan paksuus ja työn koko. Näytä arvio muodossa ”Riittää todennäköisesti”, ”Saattaa riittää” tai ”Ei todennäköisesti riitä”. Pelkkä metrimäärä ei riitä luotettavaan arvioon. Vertailun voi tehdä ilman tekoälyä.

**Seurattava erikseen.** Neuleohjeen muodostamista valmiin neuleen valokuvasta kysyttiin vain kerran. Aineistossa nousi esiin myös epäluottamus tekoälyllä tuotettuihin ohjeisiin. Tämän aineiston perusteella ideaa ei kannata nostaa toteutusjonoon. Kohdan 3 vyötteen tietojen lukeminen kuvasta on eri käyttötapaus.

## 6. Ehdotettu etenemisjärjestys

1. **Nyt, versio 10.** Pyydä palautetta lukuviivan siirtämisestä suurennetussa kaaviossa ja seurannan jatkamisesta vaaka-asennossa.
2. **Kun versio 11 tulee jakeluun.** Kirjaa hyväksymisen ja saatavuuden ajankohdat erikseen. Tarkista päivitys vanhan projektin kanssa. Pyydä testaajaa järjestämään, suoristamaan ja poistamaan ohjekuvia ennen PDF:n luomista. Selvitä, mitä poistoa alkuperäinen viesti koski.
3. **Työhön palaaminen.** Kokeile Seuraavaksi-tekstiä, Jatka-korttia ja laskurin tarkistamista kuvasta. Pyydä testaajaa etsimään ohjeet käyttöoppaasta. Kaikki neljä päivitettyä ohjekohtaa ovat mukana 12 kielellä.
4. **Palautteen perusteella.** Arvioi seuraavaksi kerrosmuistutuksen paikkaa, mallikertalaskuria PDF-lukijassa ja silmukkamäärän tarkistuspisteitä. Säilytä myöhempinä ideoina sivujen raahaaminen, koko näytön lukutila, valmiin PDF:n sivumuutokset ja paikallinen vyötteen tunnistus.

**Työtapa jatkossa.** Säilytä KnitToolsin värit, kirjasimet, kuvakkeet, molemmat teemat, toiminnot, käyttöoikeudet ja käyttäjän tiedot. Älä kopioi vertailusovelluksen ulkoasua. Näytä käyttöliittymämuutoksesta ensin kuvat. Toteuta ja testaa yksi sovittu kohta kerrallaan. Pysähdy sen jälkeen ennen seuraavaa kohtaa.

## 7. Aineisto ja tarkistuksen rajat

**18.12.2026.** [Version 11 varmennus](reports/play-alpha-11/varmennus.md) ja [julkaisutiedotteet](reports/play-alpha-11/KnitTools-1.0.0-11-acb4291462e2-julkaisutiedote.txt) dokumentoivat arviointiin lähetetyn paketin. [Suljetun testauksen muutosraportti](reports/closed-testing/KnitTools-6-7.md) erottaa saatavuuden, testaajapalautteen ja omat testit.

**Paikalliset vertailut** · [Lukuviiva](reports/pdf-reading-line-refinements/index.html) · [Ohjesivut](reports/pattern-page-review-final/index.html) · [Suoristus](reports/pattern-image-straightening/index.html) · [Edistymiskuvat](reports/progress-photo-discoverability/index.html) · [Työvaihe](reports/stage06-project-resumption/index.html) · [Laskurin tarkistus](reports/stage07b-count-recovery/index.html) · [Korjaus](reports/stage07c-count-correction/index.html) · [Käyttöopas](reports/stage08b-guide-review/index.html)

Alkuperäinen tarkistus tehtiin 14.12.2026 [version 9 lähdekoodista](https://github.com/Insaner1980/KnitTools/tree/1391784e08313611c8148b9fd246e612722b4636). Testaajan käyttämää versiota ei tiedetä. Tätä päivitystä varten ei ajettu uusia laitetestejä.

| Alkuperäinen aineisto | Sisältö |
|---|---|
| [Finnvek Audience Intelligence – Muse](<C:/Users/EmmaH/Downloads/Finnvek Audience Intelligence - Muse.pdf>) | Tutkimuserä 8.12.2026, PDF-koonti 15.12.2026. Yhteensä 14 havaintoa Facebookista ja Threadsista. Aineisto painottuu Knitting for beginners -ryhmään. Kohdan 5 ideat perustuvat julkisiin keskusteluihin, eivät KnitToolsin testaajien vikailmoituksiin. Käyttäjätarpeet ja tuoteideat ovat sivuilla 5–10, aineiston rajat sivuilla 13–15 ja 19. |
| [KnitTools-korjattavaa.md](<C:/Users/EmmaH/Downloads/KnitTools-korjattavaa.md>) | Projektin vaihto, laskuri, vino kuva, suurennus ja vaakanäkymä. |
| [knittools-ideoita.md](<C:/Users/EmmaH/Downloads/knittools-ideoita/knittools-ideoita.md>) | Vyötepalaute ja kaksi verkkokommenttia. [Samassa kansiossa](<C:/Users/EmmaH/Downloads/knittools-ideoita>) on kuusi vertailukuvaa. |
| [Käyttöliittymäideat 12.12.2026](<KnitTools - UI Ideas 2026-12-12.md>) | Alkuperäinen tärkeysjärjestys, kuvien aiheet ja vyötteen tunnistuksen tekninen tausta. Toteutustila on päivitetty tähän koontiin. |
| [Aiempi varmennus](<C:/Users/EmmaH/.codex/worktrees/knittools-typography-integration/KnitTools/reports/typography-integration/verification.md>) ja [kuvagalleria](<C:/Users/EmmaH/.codex/worktrees/knittools-typography-integration/KnitTools/reports/typography-integration/index.html>) | Lankatoiminnot, PDF-oikotie, typografia ja laitetestien rajaukset. |
| [Kontrastivertailu](<C:/Users/EmmaH/.codex/worktrees/knittools-typography-integration/KnitTools/reports/typography-integration/contrast-review/index.md>) | Edistymiskuvien ja lankakuvan katselimen vertailut. Valitse kaikki -mittaukset perustuvat keskustelussa annettuun erilliseen Samsung-raporttiin. |

Uusin viesti on tallessa kokonaisena kohdassa 1. Painikkeita, typografiaa ja julkaisurajausta koskevat toiveet on koottu tämän keskustelun päätöksistä.

**Tekniset tarkistuskohdat versiossa 9**

- Ohjesivujen järjestys ja poisto löytyvät tiedostoista `PatternImageImportSurface.kt` (rivit 76 ja 247–275), `PatternImageImportState.kt` (62–68) ja `PatternImageImportViewModel.kt` (369–380 ja 490–493).
- Suurennus ja viivan kahva löytyvät tiedostoista `PatternDocumentViewport.kt` (203–227) ja `PatternViewerScreen.kt` (2488–2501 ja 2704–2762). Laskuri on tiedostossa `PatternViewerBottomBar.kt`.
- Projektin jatkaminen ja muistutukset löytyvät tiedostoista `ProjectListScreen.kt` (1263–1285), `ContinueProjectCard.kt`, `ProjectOverviewSections.kt` ja `CounterWorkspaceSections.kt` (262–305, 498 ja 602).
- Lankatoimintojen ja PDF-oikotien vertailukohdat ovat `YarnCardPickerSheet.kt`, `YarnCardAction.kt`, `YarnCardDetailScreen.kt`, `CounterScreenDecisions.kt` ja `CounterScreen.kt`. Tilastot ja pienoisohjelma löytyvät tiedostoista `InsightsSections.kt`, `CounterWidget.kt` ja `counter_widget_info.xml`.
