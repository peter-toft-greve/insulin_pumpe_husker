# YpsoPump Reminder

[![Android-bygning](https://github.com/peter-toft-greve/insulin_pumpe_husker/actions/workflows/android.yml/badge.svg)](https://github.com/peter-toft-greve/insulin_pumpe_husker/actions/workflows/android.yml)

Open source-Android-app, der holder styr på, hvornår forbrugsdelene til en YpsoPump skal skiftes.

## Licens

BSD 3-Clause-licens. Se [LICENSE](LICENSE).

## Funktioner

- Alle fem dele kan ses på én skærm, med den mest presserende øverst. Hver del har en levende nedtælling og en bjælke, der tømmes, efterhånden som skiftet nærmer sig. Nedtællingen viser hele dage, når der er mere end et døgn tilbage (»om 3 dage«), og hele timer derunder (»om 5 timer«).
- Farver: grå, når der er mere end en uge til, rød ramme og rød tekst inden for 24 timer, og rød baggrund, når skiftet er overskredet.
- **Skift** starter nedtællingen forfra for den del. En besked under listen bekræfter skiftet, og **Fortryd** kan fortryde det i 10 sekunder. Beskeden har sin egen plads nederst, så den aldrig dækker et korts **Skift**-knap, og et tryk på **Fortryd** bekræftes med »Fortrudt«.
- **dag −1** i topbjælken, ved siden af tandhjulet, flytter næste skift en dag tilbage pr. tryk, til når du har glemt at registrere det. To tryk og derefter **Skift** på en del betyder »skiftet for to dage siden«. Topbjælken viser den valgte dag, og **✕** går tilbage til i dag.
- I *Indstillinger* har hver del to rækker med **−** og **+**:
  - **Mellem skift** er antal dage mellem hvert skift. Du kan også skrive tallet direkte.
  - **Til næste skift** flytter næste skift en dag frem eller tilbage pr. tryk, fx hvis appen ikke passer med pumpen. Næste skift kan højst ligge et helt interval ude, fordi et skift ikke kan ligge i fremtiden. Rettelser her skrives ikke i kalenderen.
  - Ingenting gemmes, før du trykker **Gem**.
- Kalendernoter (valgfrit): vælg en kalender i *Indstillinger*, så skrives hvert skift som `ypso: ampul skiftet 02-12-2026 18:30` på den dag, det skete.
- Alt gemmes på telefonen (DataStore).

## Standardintervaller

| Del | Interval |
|---|---:|
| Infusionssæt | 3 dage |
| Ampul | 7 dage |
| Pumpebatteri | 30 dage |
| Batterilåg | 90 dage |
| Sensor | 15 dage |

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

- APK'en uploades som en almindelig `.apk`-fil (ikke en zip) med navnet `ypsopump-reminder-build-<kørselsnummer>-<commit>.apk`. Du finder den under *Artifacts* på kørslens oversigtsside.
- Kørselsnummeret bruges som `versionCode`, og versionen (fx `0.2.0-build.12`) står nederst i *Indstillinger*.
- Unit testene (`testDebugUnitTest`) skal bestå. Fejl fra Kotlin-compileren vises som annoteringer på commit'et.
- Android lint kører, efter at APK'en er uploadet. APK'en kan altså altid hentes, men lint-fejl får kørslen til at fejle (detaljer i artefaktet `reports`).
- Et push af et tag, der starter med `v` (fx `git tag v0.2.0 && git push origin v0.2.0`), opretter også en GitHub-release med APK'en vedhæftet. Det er den nemmeste måde at hente den på en telefon.

Alle bygninger signeres med den samme debug-nøgle, [`app/debug.keystore`](app/debug.keystore). En nyere APK installeres derfor som en opdatering oven på en ældre og beholder dine gemte datoer. Nøglen er offentlig med vilje (adgangskode `android`) og kun beregnet til at installere appen uden om Play Butik. En udgivelse i Play Butik kræver en privat signeringsnøgle. APK'er fra før nøglen blev tilføjet (build 1) er signeret med en tilfældig nøgle, så afinstallér den version én gang, før du installerer en ny.

## Planlagt

1. Pålidelige påmindelser og alarmer i Android (inden for 24 timer og overskredet), inklusive tilladelse til notifikationer.
2. Historik over skift samt backup og eksport.
3. Tjek af tilgængelighed.
4. Hæv targetSdk til 36 (kræves af Google Play) og tilføj en signeret release-bygning.

## Google Kalender

Appen skriver gennem Androids egen kalenderudbyder (`CalendarContract`), ikke Google Calendars web-API. Tryk **Giv adgang til kalenderen** i *Indstillinger*, og vælg en kalender under din Google-konto. Androids synkronisering af Google-kontoen lægger så noten på [calendar.google.com](https://calendar.google.com/calendar/u/0/r). Der skal ikke bruges et Google Cloud-projekt, en OAuth-klient eller en API-nøgle.

Krav: Google-kontoen skal være tilføjet på telefonen med kalendersynkronisering slået til. Hver note er en begivenhed uden varighed (0 minutter) og uden påmindelser på tidspunktet for skiftet, med næste skift i beskrivelsen. **Fortryd** sletter også noten igen.

Før noten skrives, tjekker appen, at den valgte kalender stadig findes på telefonen, at appen må skrive i den, og at den synkroniseres. Bagefter slår den noten op igen og beder Google-kontoen synkronisere med det samme. Beskeden efter **Skift** siger enten »Noteret i kalenderen »navn««, eller hvorfor noten ikke blev skrevet. Den sidste besked bliver stående, til du lukker den. Har du valgt en kalender, der siden er forsvundet fra telefonen, står det med rødt i *Indstillinger*.

Google Kalender-appen har en indstilling under *Indstillinger → Generelt*, der bestemmer, om andre apps må se dine Google-kalendere gennem Android (»Share Google Calendar data with other apps« på engelsk). Er den slået fra, kan andre apps, også denne, ikke få adgang til dine Google Kalender-data. Se [Googles vejledning](https://support.google.com/calendar/answer/16089827).

Listen over kalendere hentes fra telefonen. Den opdaterer sig selv, når du vender tilbage til appen, og når Android har synkroniseret. **Opdater** beder Android synkronisere Google-kalenderne med det samme. Kalendere, du kun må se og ikke ændre, fx en kalender du abonnerer på eller har fået delt til læsning, vises gråt med »Kun læseadgang«, fordi appen ikke kan skrive i dem. Står der »Synkroniseres ikke« ved en kalender, når noterne ikke frem til calendar.google.com, før du slår *Synkroniser* til for kalenderen i Google Kalender-appen. Står der »Skjult i Google Kalender«, bliver noterne skrevet, men Google Kalender-appen viser dem først, når du sætter flueben ved kalenderen i appens menu.

## Sikkerhed og afgrænsning

Appen er kun en hjælp til at huske og notere skift. Den styrer ikke en insulinpumpe, beregner ikke insulindoser og erstatter hverken producentens vejledning eller råd fra dit behandlerteam. Stol ikke på denne tidlige version til medicinsk kritiske alarmer.
