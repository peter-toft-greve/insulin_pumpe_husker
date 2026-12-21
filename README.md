# YpsoPump Reminder

[![Android-bygning](https://github.com/peter-toft-greve/insulin_pumpe_husker/actions/workflows/android.yml/badge.svg)](https://github.com/peter-toft-greve/insulin_pumpe_husker/actions/workflows/android.yml)

Open source-Android-app, der holder styr på, hvornår forbrugsdelene til en YpsoPump skal skiftes.

## Licens

BSD 3-Clause-licens. Se [LICENSE](LICENSE).

## Funktioner

- Alle fem dele og **Bestil nye dele** kan ses på én skærm, med den mest presserende øverst. Hver del har en levende nedtælling, datoen for næste skift (fx »Næste skift fredag den 11. dec«) og en bjælke, der tømmes, efterhånden som skiftet nærmer sig. Nedtællingen viser hele dage, når der er mere end et døgn tilbage (»om 3 dage«), og hele timer derunder (»om 5 timer«). Dagene tælles i kalenderdage frem til datoen for næste skift, så tallet altid passer med datoen, uanset hvornår på dagen delen blev skiftet: skal den skiftes i morgen aften, står der »om 1 dag«.
- Farver: grå, når der er mere end en uge til, rød ramme og rød tekst inden for 24 timer, og rød baggrund, når skiftet er overskredet.
- **Skift** starter nedtællingen forfra for den del. En besked under listen bekræfter skiftet, og **Fortryd** kan fortryde det i 10 sekunder. Beskeden har sin egen plads nederst, så den aldrig dækker et korts **Skift**-knap, og et tryk på **Fortryd** bekræftes med »Fortrudt«.
- **dag −1** i topbjælken flytter næste skift en dag tilbage pr. tryk, til når du har glemt at registrere det. To tryk og derefter **Skift** på en del betyder »skiftet for to dage siden«. Topbjælken viser »Skifte dato« med den valgte dato, og **✕** går tilbage til i dag. Kalendernoten får det nuværende klokkeslæt på den dato.
- Mangler en del sin skiftedato, fx lige efter installation, står der øverst på forsiden »Skiftedato mangler for ampul og sensor« med knappen **Angiv**. Delens kort viser »Skiftedato mangler«.
- Indstillingerne ligger i menuen **☰** øverst til venstre på forsiden, med én side pr. emne: *Dele*, *Bestillingsinfo*, *Android-version*, *Påmindelse* og *Google Kalender*. Under hvert punkt i menuen står kort, hvad der er valgt, og med rødt, hvis noget mangler, fx en skiftedato. Nederst i menuen står appens version.
- Hver side har **Annuller** og **Gem** fast nederst, så de altid kan ses. **Gem**, pilen **←** i topbjælken og telefonens tilbage-knap eller -bevægelse gemmer ændringerne på siden og går tilbage til forsiden. En besked nederst bekræfter det, når du går tilbage. **Annuller** glemmer dem. Et ugyldigt felt, fx et tomt interval, gemmes ikke, og beskeden siger hvilket.
- På siden *Dele* har hver del sin egen ramme med to rækker med **−** og **+**:
  - **Mellem skift** er antal dage mellem hvert skift. Du kan også skrive tallet direkte.
  - **Til næste skift** flytter næste skift en dag frem eller tilbage pr. tryk, fx hvis appen ikke passer med pumpen. Næste skift kan højst ligge et helt interval ude, fordi et skift ikke kan ligge i fremtiden. Rettelser her skrives ikke i kalenderen.
  - En del uden skiftedato har rød ramme og »Skiftedato mangler«. I stedet for **Til næste skift** har den feltet **Skiftet for … dage siden**: skriv, hvor mange dage der er gået siden sidste skift (0 = i dag, højst 365). Under feltet vises datoen for næste skift. Øverst på siden står med rødt, hvilke dele der mangler en dato. Heller ikke disse datoer skrives i kalenderen.
- På siden *Google Kalender* står det valgte, fx »Valgt: »ypso«, noter på 15 min.«.
- Daglig påmindelse (valgfrit): én popup om dagen på et klokkeslæt, du vælger. Se [Påmindelse](#påmindelse).
- Kalendernoter (valgfrit): vælg en kalender under *☰ → Google Kalender*, så skrives hvert skift som `ypso: ampul skiftet 02-12-2026 18:30` på den dag, det skete.
- Android-ikonet øverst til højre på forsiden er grønt, når telefonens Android-version er understøttet af YpsoPump-appen, og rødt, når telefonen har en nyere version. Se [Android-version](#android-version).
- **Bestil nye dele** (standard hver 90. dag) tæller ned som delene. **Bestil** registrerer bestillingen og åbner bestillingsformularen udfyldt med dine oplysninger og varer. Se [Bestilling](#bestilling).
- Alt gemmes på telefonen (DataStore).

## Standardintervaller

| Del | Interval |
|---|---:|
| Infusionssæt | 3 dage |
| Ampul | 7 dage |
| Pumpebatteri | 30 dage |
| Batterilåg | 90 dage |
| Sensor | 15 dage |
| Bestil nye dele | 90 dage |

Intervallerne er standardværdier, som du selv kan ændre. De er ikke medicinsk rådgivning. Følg vejledningen til din pumpe og dine forbrugsdele og rådene fra dit behandlerteam.

## Byg appen

### Android Studio

Åbn mappen i Android Studio (en nyere version, der understøtter Android Gradle Plugin 8.7.3), lad Gradle synkronisere, og kør konfigurationen `app` på en Android-telefon eller en emulator.

### Kommandolinje

Kræver JDK 17 og et Android SDK med platform 35 (sæt `ANDROID_HOME` eller `sdk.dir` i `local.properties`):

```bash
./gradlew assembleDebug
```

APK'en lægges i `app/build/outputs/apk/debug/app-debug.apk`.

### GitHub Actions

[`.github/workflows/android.yml`](.github/workflows/android.yml) bygger appen ved **hvert push til `master`** (og `main`), ved pull requests og ved manuel kørsel (*Actions → Android-bygning → Run workflow*). Bygninger på `master` bliver aldrig annulleret eller sprunget over, selv om du pusher igen hurtigt. Kun forældede pull request-bygninger annulleres. GitHub bygger én gang pr. push, for det nyeste commit i pushet.

- APK'en uploades som en almindelig `.apk`-fil (ikke en zip) med versionen i navnet, fx `ypsopump-reminder-0.3.0.apk`. Du finder den under *Artifacts* på kørslens oversigtsside.
- Versionen kommer fra git-tags (se [Versioner](#versioner)) og står nederst i menuen **☰**. Kørselsnummeret bruges som `versionCode`.
- Unit testene (`testDebugUnitTest`) skal bestå. Fejl fra Kotlin-compileren vises som annoteringer på commit'et.
- Android lint kører, efter at APK'en er uploadet. APK'en kan altså altid hentes, men lint-fejl får kørslen til at fejle (detaljer i artefaktet `reports`).
- Et push af et tag som `release/0.3.0` (eller `v0.3.0`) bygger den version og opretter en GitHub-release med APK'en vedhæftet. Det er den nemmeste måde at hente den på en telefon.

### Versioner

Versionen styres af git-tags af formen `release/X.Y.Z` (eller `vX.Y.Z`). Gradle finder den med `git describe`:

| Bygget fra | Version |
|---|---|
| Commit'et med tagget `release/0.3.0` | `0.3.0` |
| 2 commits efter tagget | `0.3.0-2-g1a2b3c4` (commit `1a2b3c4`) |
| Ikke-committede ændringer (lokalt) | fx `0.3.0-dirty` |
| Ingen tags | `0.0.0-<commit>` |

Sådan udgiver du en ny version (annoteret tag på det commit, du vil udgive):

```bash
git tag -a release/0.4.0 -m "YpsoPump Reminder 0.4.0"
git push origin release/0.4.0
```

`versionCode` er stadig GitHub Actions' kørselsnummer, så en nyere bygning altid kan installeres oven på en ældre, uanset versionsnavnet. Lokale bygninger får `versionCode` 1.

Alle bygninger signeres med den samme debug-nøgle, [`app/debug.keystore`](app/debug.keystore). En nyere APK installeres derfor som en opdatering oven på en ældre og beholder dine gemte datoer. Nøglen er offentlig med vilje (adgangskode `android`) og kun beregnet til at installere appen uden om Play Butik. En udgivelse i Play Butik kræver en privat signeringsnøgle. APK'er fra før nøglen blev tilføjet (build 1) er signeret med en tilfældig nøgle, så afinstallér den version én gang, før du installerer en ny.

## Planlagt

1. Historik over skift samt backup og eksport.
2. Tjek af tilgængelighed.
3. Hæv targetSdk til 36 (kræves af Google Play) og tilføj en signeret release-bygning.

## Bestilling

Det sjette kort, **Bestil nye dele**, har standardinterval 90 dage og virker som de andre: nedtælling, farver, påmindelse, **dag −1**, **Fortryd** og intervallet under *☰ → Dele*. Kalendernoten hedder `ypso: nye dele bestilt 02-12-2026 18:30`.

Knappen hedder **Bestil**. Ud over at registrere bestillingen og skrive kalendernoten åbner den [bestillingsformularen hos mylife Diabetescare](https://www.mylife-diabetescare.com/da-DK/vores-produkter/infusionssystemer/ypsopump-insulinpumpe/ypsopump-bestillingsblanket-opfolgningskrav) i appen og udfylder den med oplysningerne fra *Bestillingsinfo*. Er **dag −1** valgt, åbnes formularen ikke, fordi der så allerede er bestilt.

- Appen udfylder Vælg Region, Fornavn, Efternavn, E-mail, Tlfnr., fødselsdato for personen, der bruger YpsoPump, Adresselinje 1 og 2, Postnummer, By og Hospital og ambulatorium, og sætter altid flueben i »Jeg er forælder/værge«. Tomme felter lades urørt.
- Appen sætter flueben ved varerne fra *Bestillingsinfo* og vælger antal pakker. Andre varer i formularen røres ikke.
- Appen sender aldrig formularen. Du tjekker den og trykker selv **Bekræft bestilling** på siden.
- **Udfyld** i topbjælken udfylder formularen igen, fx hvis siden har tømt den. **Husk** gemmer det, der står i formularen, i *Bestillingsinfo*, også de varer, der er sat flueben ved, og antal pakker. Så kan du udfylde formularen én gang på siden og få den udfyldt automatisk næste gang. Er der ikke sat flueben ved nogen varer, beholdes de gemte. Et postnummer, der ikke har 4 cifre, eller en ugyldig fødselsdato gemmes ikke. **✕** eller tilbage-knappen lukker siden.
- Formularen vises i appen (et WebView) og ikke i Chrome, fordi appen kun kan udfylde felterne på den måde. Oplysningerne sættes kun ind på selve bestillingssiden og sendes aldrig med i adressen.

### Bestillingsinfo

*☰ → Bestillingsinfo* er siden med oplysningerne, der udfyldes. De gemmes kun på telefonen, når du trykker **Gem** eller går tilbage. **Annuller** glemmer ændringerne. Går du tilbage med en ugyldig webadresse, et postnummer uden 4 cifre eller en ugyldig fødselsdato, beholdes den gemte værdi for det felt.

- **Webadresse**: bestillingsformularen. Standard er mylife-formularen ovenfor. Adressen skal starte med `https://`.
- **Vælg Region**: Region Hovedstaden, Sjælland, Syd, Midt eller Nord.
- **Fornavn**, **Efternavn**, **E-mail** og **Tlfnr.**
- **Fødselsdato** for personen, der bruger YpsoPump, som dd-mm-åååå. Skriv kun tallene; bindestregerne kommer selv.
- **Adresselinje 1**, **Adresselinje 2** (kan være tom), **Postnummer** (4 cifre), **By** og **Hospital og ambulatorium**.
- **Varer** med antal pakker, som du retter med **−** og **+**. **Fjern** fjerner en vare, og **Brug standardvarerne** henter listen herunder igen. Kan formularen ikke give så mange pakker, vælges det højeste antal, den tillader.

Standardvarerne er:

| Vare | Antal pakker |
|---|---:|
| MYOYP1861 myOrbit Soft 6mm/45cm (10-pack) | 3 |
| Art. 700001181 myPump+ Reservoir (pakker á 10 stk.) | 2 |
| Art. 1140030 / Batteri LR03 AAA / 4 stk. pr. pakke | 2 |

Appen finder felterne ud fra formularens egne feltnavne. Ændrer mylife formularen, kan nogle felter holde op med at blive udfyldt, indtil appen er rettet.

## Android-version

YpsoPump-appen understøtter kun bestemte Android-versioner, og en opdatering af telefonen kan komme før YpsoPump-appen. Under *☰ → Android-version* vælger du med **−** og **+** den højeste Android-version, som YpsoPump-appen understøtter (det første tryk vælger telefonens egen version). Du retter den selv, når YpsoPump-appen understøtter en nyere version. **Ryd valget** fjerner den igen. Valget gemmes med **Gem** eller tilbage.

Knappen **Hvilke operativsystemer er kompatible med CamAPS FX?** under valget åbner [CamAPS FX' svar](https://camdiab.com/dk/faq/20) i browseren, så du kan se, hvilke Android-versioner der er understøttet.

Android-ikonet øverst til højre på forsiden viser resultatet:

- **Grønt**: telefonens Android-version er den valgte eller ældre.
- **Rødt**: telefonen har en nyere Android-version end den valgte.
- **Gråt**: der er ikke valgt en højeste version endnu.

Et tryk på ikonet viser telefonens Android-version og den højeste version, YpsoPump-appen understøtter, med knappen **Ret version**, der åbner *☰ → Android-version*. Tjekket gælder YpsoPump-appen, ikke denne app, som kører på Android 8 og nyere.

Android-robotten er gengivet eller ændret ud fra arbejde skabt og delt af Google og brugt i henhold til vilkårene i [Creative Commons 3.0 Attribution-licensen](https://creativecommons.org/licenses/by/3.0/).

## Påmindelse

Slå *Daglig påmindelse* til under *☰ → Påmindelse*, og vælg et klokkeslæt med **−** og **+** (en halv time pr. tryk, standard kl. 08:00). Hver dag på det klokkeslæt kommer der én popup, hvis en del er overskredet eller skal skiftes inden samme klokkeslæt dagen efter, fx »Infusionssæt: i dag kl. 21:00« eller »Ampul: i morgen kl. 07:30«. Ellers kommer der ingen beskeder, og der kommer aldrig beskeder på andre tidspunkter, heller ikke om natten.

Reglen dækker hele døgnet frem i stedet for fx 12 timer. Med en fast grænse på 12 timer ville et skift kl. 21 aldrig få en påmindelse kl. 08 (der er 13 timer til), og næste dags påmindelse ville komme for sent. Nu får hvert skift en besked, før det skal ske, også når det falder om aftenen eller natten.

- Overskredne dele kommer med i påmindelsen hver dag, indtil du trykker **Skift**.
- Når du trykker **Skift**, opdateres påmindelsen i notifikationerne, og den forsvinder, når der ikke er mere at skifte.
- Android 13 og nyere kræver, at du tillader beskeder. Appen spørger, når du slår påmindelsen til, og ellers er der en knap på siden *Påmindelse*.
- Uden tilladelsen *Alarmer og påmindelser* (Android 12 og nyere) kan Android udskyde beskeden op til en time. Siden *Påmindelse* har en knap, der åbner siden, hvor du kan tillade den.
- Påmindelsen planlægges igen efter genstart af telefonen, og når klokkeslættet eller tidszonen ændres.

## Google Kalender

Appen skriver gennem Androids egen kalenderudbyder (`CalendarContract`), ikke Google Calendars web-API. Tryk **Giv adgang til kalenderen** under *☰ → Google Kalender*, og vælg en kalender under din Google-konto. Androids synkronisering af Google-kontoen lægger så noten på [calendar.google.com](https://calendar.google.com/calendar/u/0/r). Der skal ikke bruges et Google Cloud-projekt, en OAuth-klient eller en API-nøgle.

Krav: Google-kontoen skal være tilføjet på telefonen med kalendersynkronisering slået til. Hver note er en begivenhed uden påmindelser, der starter på tidspunktet for skiftet, med næste skift i beskrivelsen. Under kalenderlisten vælger du, om noten varer 1, 15 eller 60 minutter (standard 1 minut). **Fortryd** sletter også noten igen.

Før noten skrives, tjekker appen, at den valgte kalender stadig findes på telefonen, at appen må skrive i den, og at den synkroniseres. Bagefter slår den noten op igen og beder Google-kontoen synkronisere med det samme. Beskeden efter **Skift** siger enten »Noteret i kalenderen »navn««, eller hvorfor noten ikke blev skrevet. Den sidste besked bliver stående, til du lukker den. Har du valgt en kalender, der siden er forsvundet fra telefonen, står det med rødt på siden *Google Kalender*.

Google Kalender-appen har en indstilling under *Indstillinger → Generelt*, der bestemmer, om andre apps må se dine Google-kalendere gennem Android (»Share Google Calendar data with other apps« på engelsk). Er den slået fra, kan andre apps, også denne, ikke få adgang til dine Google Kalender-data. Se [Googles vejledning](https://support.google.com/calendar/answer/16089827).

Listen over kalendere hentes fra telefonen. Den opdaterer sig selv, når du vender tilbage til appen, og når Android har synkroniseret. **Opdater** beder Android synkronisere Google-kalenderne med det samme. Kalendere, du kun må se og ikke ændre, fx en kalender du abonnerer på eller har fået delt til læsning, vises gråt med »Kun læseadgang«, fordi appen ikke kan skrive i dem. Står der »Synkroniseres ikke« ved en kalender, når noterne ikke frem til calendar.google.com, før du slår *Synkroniser* til for kalenderen i Google Kalender-appen. Står der »Skjult i Google Kalender«, bliver noterne skrevet, men Google Kalender-appen viser dem først, når du sætter flueben ved kalenderen i appens menu.

## Sikkerhed og afgrænsning

Appen er kun en hjælp til at huske og notere skift. Den styrer ikke en insulinpumpe, beregner ikke insulindoser og erstatter hverken producentens vejledning eller råd fra dit behandlerteam. Stol ikke på denne tidlige version til medicinsk kritiske alarmer.
