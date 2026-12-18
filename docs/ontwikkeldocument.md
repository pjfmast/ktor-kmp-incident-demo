# Ontwikkeldocument - Ktor & KMP Incident Demo

Dit document dient als het centrale referentie- en ontwikkeldocument voor de **Ktor & KMP Incident Demo** (`ktor-kmp-incident-demo`). Het beschrijft de context van de casus, de doelstellingen van deze full-stack voorbeeldapplicatie, de gehanteerde moderne tooling en build-omgeving (Kotlin Toolchain / Amper), de modulaire architectuur volgens het KMP-KTC-template (`app/*`, `core`, `server`, `dashboard`), de Compose Multiplatform-client voor Android, desktop, web en iOS, de implementatie van aanbevolen Ktor-patterns (zie ook: https://github.com/nomisRev/avans-toolchain-and-ktor-2026), de nieuwe features (offline gebruik, kentekens via de RDW, statistieken en AI), het gedetailleerde beveiligings- en autorisatieontwerp (RBAC & ABAC), en praktische aanwijzingen voor ontwikkelaars.

De multiplatform-client en een groot deel van de nieuwere backend-features zijn gebaseerd op het werk van Thijs Lammerts ([ThijsLammerts/incident-app](https://github.com/ThijsLammerts/incident-app)).

---

## 1. Inleiding & Casusbeschrijving

### 1.1 De Casus: Meldingen Openbare Ruimte
De applicatie is ontwikkeld als full-stack demonstratieproject voor het melden, registreren en opvolgen van incidenten in de leefomgeving / openbare ruimte (vergelijkbaar met systemen zoals BuitenBeter of 'Melding Openbare Ruimte' bij gemeenten). Burgers en bezoekers kunnen onregelmatigheden in hun woon- of werkomgeving eenvoudig signaleren en doorgeven aan bevoegde instanties (zoals gemeentelijke diensten, handhaving of wijkbeheer). Dat kan vanaf een Android-telefoon, een desktopcomputer of in de browser.

Typische voorbeelden van incidenten binnen deze casus zijn:
- **Milieu & Zwerfvuil** (`ENVIRONMENT`): Illegale afvaldumpingen, volle openbare afvalbakken, rondslingerend grofvuil.
- **Gemeentelijke voorzieningen** (`COMMUNAL`): Niet-werkende straatlantaarns, vernielde bushokjes, beschadigde bankjes of losliggende stoeptegels.
- **Verkeer** (`TRAFFIC`): Schade aan het wegdek, defecte verkeerslichten of scheefgereden verkeersborden.
- **Overlast auto's** (`CAR_NUISANCE`): Foutparkeren, achtergelaten of hinderlijk geparkeerde voertuigen. Hierbij kan de melder een **kenteken** opgeven; de server zoekt het voertuig op in de open data van de RDW.
- **Criminaliteit & Veiligheid** (`CRIME`): Graffiti, vandalisme of acute overlastsituaties.
- **Overig** (`OTHER`).

### 1.2 Domeinmodel in vogelvlucht
Een incident (`Incident` in de server, `IncidentResponse` als DTO in `core`) bevat alle relevante context om een snelle en doeltreffende afhandeling mogelijk te maken:
- **Identificatie & Tijdstempels**: Uniek ID, aanmaakdatum (`createdAt`), tijdstip van laatste wijziging (`updatedAt`) en het moment van afhandeling (`completedAt`, gezet zodra de status `RESOLVED` wordt).
- **Inhoudelijke omschrijving**: Categorie (`Category`: `CRIME`, `ENVIRONMENT`, `COMMUNAL`, `TRAFFIC`, `CAR_NUISANCE`, `OTHER`) en een beschrijving.
- **Locatie**: GPS-coördinaten (`latitude`, `longitude`) voor kaartweergave en het zoeken naar vergelijkbare incidenten in de buurt.
- **Statuscyclus & Prioriteit**:
  - Statussen (`Status`): `REPORTED` &rarr; `ASSIGNED` &rarr; `RESOLVED`.
  - Prioriteiten (`Priority`): `LOW`, `NORMAL`, `HIGH`, `CRITICAL`.
  - Uiterste afhandeldatum (`dueAt`), berekend uit de prioriteit: `LOW` 6 weken, `NORMAL` 1 week, `HIGH` 3 dagen, `CRITICAL` 12 uur na het melden.
- **Melder (Resource Ownership)**: Een incident kan anoniem worden ingediend (`reportedBy = null`, `isAnonymous = true`) of gekoppeld zijn aan een geregistreerde burger (`reportedBy = userId`).
- **Voertuig** (alleen bij `CAR_NUISANCE`): het kenteken (`licensePlate`, 6 tekens zonder streepjes) en de RDW-registratie op het moment van melden (`vehicle`: merk, model en kleur).
- **Media**: Eén of meerdere afbeeldingen (`images`) die als bewijslast of toelichting worden geüpload. Ze zijn privé: alleen de melder en ambtenaren kunnen ze bekijken.

---

## 2. Doel van deze Voorbeeldcasus

Deze applicatie is opgezet met drie primaire educatieve, architecturale en demonstratieve doeleinden:

### 2.1 Voorbeeld voor actuele Ktor features & Full-Stack Architectuur
- **Moderne Ktor 3.6 Features & Best Practices**:
  - **Programmatische `embeddedServer(Netty)` & Expliciete Dependencies**: Geen reflectie-gebaseerde `EngineMain` of "magische" discovery in HOCON; de server start deterministisch met een getypeerde `Dependencies` container. De configuratie uit `application.conf` wordt type-veilig ingelezen als `AppConfig` (`ApplicationConfig("application.conf").getAs<AppConfig>()`).
  - **Typed Authentication API met Directe Principals**: Toepassing van de in Ktor 3.6 geïntroduceerde (nog experimentele, `@ExperimentalKtorApi`) typed authentication API (`jwt<User>("jwt-auth")`). De domeinklasse `User` fungeert direct als principal zonder overbodige wrappers.
  - **Declaratieve Rolautorisatie**: Autorisatie via `withRoles` en `authenticateWith(roleAuth, roles = setOf(Role.OFFICIAL))` met hiërarchische overerving via `Role.implied`.
  - **Access- en refresh-tokens**: Inloggen levert een kortlevend access-token (1 uur) en een refresh-token (30 dagen); via `POST /api/auth/refresh` blijft een gebruiker ingelogd.
  - **ContentNegotiation & Serialization**: Geautomatiseerde en type-veilige JSON-verwerking via `kotlinx.serialization` met gedeelde DTO's uit `core`.
  - **Uniforme Foutafhandeling via StatusPages**: Centrale mapping van typed exceptions naar een uniforme `@Serializable data class ApiError(val message: String)` response.
  - **Observability via CallLogging**: Real-time logging van HTTP-verzoeken, statussen en doorlooptijden in het terminalvenster.
  - **HTTP Standaarden via `AutoHeadResponse`**: Ingebouwde ondersteuning voor `HEAD`-verzoeken (cache-validatie en beeldmetadata).
  - **Rate Limiting per IP-adres**: Aparte limieten voor inloggen, kentekens opzoeken, melden, foto's uploaden en AI-aanvragen (`RateLimit` met `requestKey`).
  - **CORS & Compression**: De web-app (Kotlin/Wasm) mag de API vanuit de browser aanroepen; de bestanden van de web-app worden met gzip verstuurd.
  - **Server-Sent Events (`SSE`)**: Live stream van incidentwijzigingen (`/api/incidents/stream`) met een heartbeat, gebruikt door het `dashboard`.
  - **Statische web-app via `staticFiles`**: De server kan de gebouwde web-app zelf serveren op `/` (`WEB_DIR`).
  - **Ktor Client in de server**: De server roept met een Ktor `HttpClient(CIO)` de open data van de RDW aan.
  - **Schone Routering & Scheiding van Handlers**: Declaratieve routebomen waarin de verwerkingslogica is ondergebracht in afzonderlijke `RoutingContext` extension functies.
  - **Veilige Multipart File Uploads**: Uploads worden begrensd (15 MB), de inhoud wordt gecontroleerd op het opgegeven bestandstype en elk part wordt vrijgegeven via `try ... finally { part.release() }`.
- **Full-Stack Multi-Module Architectuur** (volgens het KMP-KTC-template):
  - **`app/shared`**: Compose Multiplatform-bibliotheek (`kmp/lib`) met de complete client: schermen, ViewModels, navigatie, Koin, Ktor Client, repositories en offline opslag.
  - **`app/androidApp`, `app/desktopApp`, `app/webApp`, `app/iosApp`**: Dunne launchers per platform rond `app/shared`.
  - **`core`**: Kotlin Multiplatform-bibliotheek (`kmp/lib`) met gedeelde domeinmodellen (`Priority`, `Status`, `Category`, `Role`), DTO's (`LoginRequest`, `TokenResponse`, `IncidentResponse`, `VehicleResponse`, AI-DTO's, etc.), statistiekberekening (`IncidentStatistics`) en foutmodellen (`ApiError`).
  - **`server`**: Ktor backend service (`jvm/app`) met Exposed ORM, Flyway-migraties en REST/SSE endpoints.
  - **`dashboard`**: Console-tool (`jvm/app`) die de live incidentstream van de server volgt en incidenten kan simuleren.

### 2.2 Demo van het gebruik van de Kotlin Toolchain als Build Tool
- **Vervanging van Gradle**: Dit project demonstreert het gebruik van de officiële **Kotlin Toolchain** (aangedreven door Amper, versie 0.15) als lichtgewicht, moderne vervanger voor Gradle, voor zowel de server als alle client-platforms.
- **Eenvoudige Declaratieve Configuratie**:
  - `project.yaml`: Definieert het multi-module project (`app/androidApp`, `app/desktopApp`, `app/iosApp`, `app/shared`, `app/webApp`, `core`, `dashboard`, `server`).
  - `module.yaml`: Overzichtelijke declaratieve modulespecificaties per module. Modules verwijzen naar elkaar met paden vanaf de projectmap (`//core`, `//app/shared`); `app/shared` exporteert `core` naar de launchers.
  - `libs.versions.toml`: Centrale versiecatalogus in de hoofdmap van het project (o.a. Kotlin 2.5.0, Ktor 3.6.2, Exposed 1.6.2, Koin 4.2.2, Room 3, MapLibre Compose 0.21.0).
  - **Platformspecifieke afhankelijkheden en code** via `dependencies@android`, `dependencies@ios` enzovoort, en een eigen alias `nonAndroid: [jvm, wasmJs, iosArm64, iosSimulatorArm64]` voor code die desktop, web en iOS delen.
  - **Compiler-uitbreidingen zonder buildscripts**: KSP voor de Room-database (`settings.kotlin.ksp`) en de Koin Compiler Plugin (`settings.kotlin.compilerPlugins`).
- **Standaard Moderne Project Layout**:
  - Geen diepe `src/main/kotlin/` nestings, maar een overzichtelijke mappenstructuur (de package-prefix staat niet in het pad):
    - `core/src/<domein>/...`: Gedeelde contracten (package `incident.core.*`).
    - `server/src/<domein>/...`: Backend bronbestanden per domein (package `incident.server.*`).
    - `server/resources/`: `application.conf`, logback-instellingen en de Flyway-migraties (`db/migration/h2`, `db/migration/postgresql`).
    - `server/test/`: Unittests, integratietests, testafbeeldingen en HTTP-requests.
    - `app/shared/src/<feature>/...`: Gemeenschappelijke clientcode (package `incident.client.*`), met platformcode in `src@android`, `src@jvm`, `src@wasmJs`, `src@ios` en `src@nonAndroid`.
    - `app/shared/test/` en `app/shared/test@jvm/`: Clienttests.
    - `app/<platform>App/`: De launchers (bijvoorbeeld `app/desktopApp/src/main.kt`).
- **Geen Complexe Build Scripts of Daemons**:
  - Geen zware Gradle daemons op de achtergrond.
  - Uitvoerbaar via de wrappers `./kotlin` (Linux/macOS) en `kotlin.bat` (Windows).
  - Automatische provisioning van de standaard JDK (Java 25).
  - Module-namen in commando's zijn de mapnamen: `-m server`, `-m core`, `-m shared`, `-m androidApp`, `-m desktopApp`, `-m webApp`, `-m dashboard`.

### 2.3 Demo van HTTP Requests Bestanden (`.http`)
- **API Testen en Documenteren via IntelliJ IDEA HTTP Client**:
  - In de map `server/test/http-requests/` zijn kant-en-klare `.http` bestanden opgenomen die interactief in IntelliJ IDEA uitgevoerd kunnen worden (via het groene 'Run'-icoon naast elk verzoek):
    - `anonymous-flow.http`: Demonstreert het anoniem indienen van een incident en het valideren van publieke toegang.
    - `new-user-flow.http`: Volgt het volledige registratieproces van een nieuwe burger, inloggen, automatische tokenextractie, bijwerken van profielgegevens, melden van incidenten en het uploaden van meerdere foto's.
    - `existing-user-henk-flow.http`: Scenario voor een bestaande melder (Henk) die eigen incidenten ophaalt en bijwerkt.
    - `official-flow.http`: Scenario voor een ambtenaar (Sophie/Ron) met toegang tot alle incidenten, meldercontactgegevens en het muteren van status en prioriteit.
    - `admin-flow.http`: Beheerdersscenario met overzicht van alle accounts, inspectie van individuele gebruikers, rolwijzigingen en accountverwijdering.
- **Voordelen voor Ontwikkeling**:
  - **In-repo beheer**: Geen externe tools zoals Postman nodig; alle aanroepen staan direct in Git.
  - **Geautomatiseerde token-opslag**: JWT-tokens worden na inloggen direct automatisch opgeslagen via response handler scripts (`client.global.set("newUserToken", response.body.token)`).
  - **Directe feedback**: Statuscodes, headers en JSON-response bodies zijn direct zichtbaar in de IDE.

---

## 3. Architectuur en Aanvullende Ontwikkelinformatie

### 3.1 Gelaagde Architectuur per Domein (server)
Het project volgt een schone, gelaagde architectuur georganiseerd per domein met expliciete dependency injection via `Dependencies.kt` (geen DI-container in de server):
- **`incident.server.auth`**: Authenticatie, access- en refresh-tokens, authenticatieschema's en wachtwoord-hashing (`JwtService`, `AuthRoutes`, `AuthModule`, `PasswordHasher`).
- **`incident.server.users`**: Gebruikersbeheer, services, datalaag, routes en demodata (`UserService`, `UserRepository`, `ExposedUserRepository`, `FakeUserRepository`, `UserRoutes`, `UsersModule`, `UserSeedData`).
- **`incident.server.incidents`**: Incidentregistratie, status- en prioriteitswijzigingen, zoeken en filteren, foto-uploads, de SSE-stream en periodiek onderhoud (`IncidentService`, `IncidentRepository`, `ExposedIncidentRepository`, `FakeIncidentRepository`, `IncidentFilter`, `IncidentRoutes`, `IncidentsModule`, `IncidentMaintenance`, `IncidentSeedData`).
- **`incident.server.vehicles`**: Kentekens opzoeken bij de RDW, met een cache en een fake voor tests (`VehicleRegistry`, `RdwVehicleRegistry`, `CachingVehicleRegistry`, `FakeVehicleRegistry`, `VehiclesModule`).
- **`incident.server.ai`**: AI-functies met Claude: vergelijkbare incidenten en een analyse van de statistieken (`AiAssistant`, `ClaudeAiAssistant`, `FakeAiAssistant`, `SimilarIncidentFinder`, `StatisticsAnalyst`, `AiModule`).
- **`incident.server.core`**: Generieke repositories (`CrudRepository` met het resultaattype `Page`) en database-initialisatie met Flyway (`DatabaseFactory`, `dbQuery`).
- **`incident.server.plugins`**: Centrale status- en exception-handlers (`StatusPages.kt`).
- **`incident.server.utils`**: Extension functies voor `ApplicationCall` (`userId()`, `userRole()`, `isQualifiedOfficial()`), tijdhulpfuncties (`DateTimeUtil`), herkenning van afbeeldingstypen (`ImageType`) en het normaliseren van kentekens (`LicensePlateUtil`).
- **`incident.server.Dependencies`**: Getypeerde container (`Dependencies`) die alle services, de `VehicleRegistry`, de AI-services en het autorisatieschema bundelt voor `Application.module(dependencies)`. Tests geven hier fakes mee (`testDependencies()`).

### 3.2 Datalaag & Persistentie met JetBrains Exposed en Flyway
- **ORM & Tabellen**: Database-toegang is geïmplementeerd met **JetBrains Exposed** (`org.jetbrains.exposed.v1`). Tabellen zijn declaratief gedefinieerd in `UsersTable` (`users`), `IncidentsTable` (`incidents`) en `IncidentImagesTable` (`incident_images`). Alle queries lopen via `dbQuery { ... }`, een `suspendTransaction` op `Dispatchers.IO`, zodat blokkerende JDBC-aanroepen de request-threads van Ktor niet bezetten.
- **Schemabeheer met Flyway**: Het schema wordt niet door Exposed aangemaakt, maar door Flyway-migraties per databasetype: `server/resources/db/migration/h2` en `.../postgresql` (`V1__initial_schema.sql`, `V2__completed_at_of_resolved_incidents.sql`). Een schemawijziging is altijd een nieuw bestand `V<n>__omschrijving.sql` in **beide** mappen, samen met de wijziging van het Exposed-tabelobject. Bestaande migraties worden nooit aangepast, want Flyway controleert hun checksum.
- **Database Keuze (`DatabaseFactory.kt`, `DATABASE_URL`)**:
  - **Bestand-gebaseerde H2 (standaard)**: `jdbc:h2:file:./data/incidents;AUTO_SERVER=TRUE`. Behoudt data tussen herstarts; verwijder de map `data/` om opnieuw te beginnen met alleen de demodata.
  - **In-Memory H2**: `jdbc:h2:mem:incidents;DB_CLOSE_DELAY=-1`. Gebruikt in tests; elke start begint met een schone lei.
  - **PostgreSQL (productie)**: bijvoorbeeld `jdbc:postgresql://localhost:5432/incidents` met `DATABASE_USER` en `DATABASE_PASSWORD`. De tabellen en repositories blijven gelijk; alleen de URL en de migratiemap verschillen. `docker-compose.app.yml` start de server samen met PostgreSQL.
- **Idempotent Seeding (`seedDemoData`)**:
  - Bij het opstarten in `main()` worden automatisch demonstratie-gebruikers en incidenten (rond Breda) geladen indien de database nog leeg is, vóórdat de HTTP-server start.
  - In development worden daarnaast demo-gevallen voor de functie "vergelijkbare incidenten" toegevoegd als ze ontbreken (`ensureDemoSimilarityCases`).
  - Wachtwoorden uit een oudere database zonder hashing worden bij het opstarten alsnog gehasht (`hashPlaintextPasswords`).
  - **Standaard testaccounts**:
    - `admin` (wachtwoord: `password`) &rarr; Rol: **ADMIN**
    - `Sophie`, `Ron` (wachtwoord: `pwd`) &rarr; Rol: **OFFICIAL**
    - `Henk`, `Anne`, `Kees`, `Bram`, `Fatima`, `Lotte` (wachtwoord: `pwd`) &rarr; Rol: **USER**

### 3.3 Afbeeldingen en Multipart Uploads
- Foto's bij incidenten worden via een `multipart/form-data` verzoek verzonden naar `POST /api/incidents/{id}/images`.
- **Wie mag uploaden**: de melder, een ambtenaar, of iedereen binnen 15 minuten na een **anonieme** melding (een anonieme melder kan niet bewijzen dat de melding van hem is; de app uploadt de foto's direct na het aanmaken).
- **Validatie**: alleen de extensies `jpg`, `jpeg`, `png` en `webp`, maximaal 15 MB per bestand, en de inhoud moet echt van dat type zijn (`ImageType.detect` controleert de eerste bytes). De server decodeert de afbeeldingen nooit.
- **Opslag**: in `uploads/incidentsImages/` onder een willekeurige naam (`<UUID>.<ext>`), zodat foto's niet te raden zijn. Resource-vrijgave is gegarandeerd doordat elk part-element wordt verwerkt in een `try ... finally { part.release() }` blok ([slides 60–64](https://nomisrev.github.io/ktor-fundamentals/#/60)).
- **Privé bekijken**: `GET /api/incidents/{id}/images/{file}` levert een foto alleen aan de melder en aan ambtenaren. Voor anderen volgt `404`, zodat ook het bestaan van de foto niet uitlekt. De bestandsnaam moet bij het incident horen, wat ook paden als `../../geheim` uitsluit. De app stuurt het token mee bij het laden van afbeeldingen (`AuthImageInterceptor`).
- **Opruimen**: bij het verwijderen van een incident worden de bijbehorende bestanden verwijderd, en een achtergrondtaak (`scheduleOrphanImageRemoval`, elke 6 uur) verwijdert foto's die bij geen enkel incident meer horen.

### 3.4 Kentekens en de RDW (Overlast auto's)
- **Meldscherm**: bij de categorie "Overlast auto's" (`CAR_NUISANCE`) verschijnt een optioneel geel kentekenveld (`DutchLicensePlateInput`). Zodra het kenteken compleet is (6 tekens) zoekt de app het voertuig op en toont merk, model en kleur, zodat de melder kan controleren of het de juiste auto is.
- **Endpoint**: `GET /api/vehicles/{licensePlate}` is publiek (ook anonieme melders mogen een kenteken controleren), maar beperkt tot 30 aanvragen per minuut per IP-adres. Antwoorden: `200` met `VehicleResponse`, `404` als het kenteken onbekend is, `502 Bad Gateway` als de RDW onbereikbaar is.
- **RDW open data**: `RdwVehicleRegistry` vraagt de dataset "Gekentekende voertuigen" op (`https://opendata.rdw.nl/resource/m9d7-ebf2.json?kenteken=...`); daar is geen API-sleutel voor nodig. `CachingVehicleRegistry` onthoudt opgevraagde kentekens tijdelijk.
- **Bij het opslaan** zoekt de server de RDW-gegevens zelf opnieuw op; voertuiggegevens van de client worden niet overgenomen. Is de RDW dan onbereikbaar, dan wordt de melding zonder voertuiggegevens opgeslagen. Wijzigt de categorie, dan vervallen kenteken en voertuig.
- **Privacy**: een kenteken is een persoonsgegeven. Een achtergrondtaak (`scheduleLicensePlateRemoval`, elk uur) verwijdert kenteken en voertuiggegevens een instelbaar aantal dagen na afhandeling (`LICENSE_PLATE_RETENTION_DAYS`, standaard 30).

### 3.5 Zoeken, Filteren en Statistieken
- **Zoeken en filteren**: `GET /api/incidents/paginated` accepteert naast `page` en `pageSize` (maximaal 100) de filters `category`, `status` en `priority` (meerdere waarden of komma-gescheiden; alle filters moeten gelden) en een zoekterm `search`. `IncidentFilter` zoekt in de beschrijving, merk en model, het kenteken (met of zonder streepjes) en de codenamen van categorie, status en prioriteit. De server kent de vertaalde namen uit de app niet (zoals "Verkeer" voor `TRAFFIC`); daarom stuurt de client de waarden waarvan de getoonde naam overeenkomt mee als `searchCategory`, `searchStatus` en `searchPriority`. Een onbekende enumwaarde geeft `400 Bad Request`.
- **Statistieken**: het statistiekscherm voor ambtenaren berekent de cijfers in de client met `IncidentStatistics.from(...)` uit `core`: totaal, openstaand, te laat (`dueAt` verstreken), de gemiddelde afhandeltijd, aantallen per status, categorie en prioriteit, en het aantal meldingen per dag over de laatste 14 dagen. Omdat de berekening in `core` staat, gebruikt de server exact dezelfde cijfers voor de AI-analyse. De resultaten zijn named types (`StatusCount`, `CategoryCount`, `PriorityCount`, `DayCount`) in plaats van `Pair`s.

### 3.6 AI-functies met Claude
Voor ambtenaren en beheerders (rol `OFFICIAL`) biedt de server twee AI-functies, via de officiële Anthropic Java SDK (`server/src/ai`, model `claude-opus-5-5`). De apps roepen Claude nooit zelf aan.
- **`GET /api/incidents/{id}/similar?language=nl`**: incidenten over hetzelfde probleem. De server selecteert kandidaten (binnen 1 km of met hetzelfde kenteken, gemeld binnen 180 dagen, de dichtstbijzijnde 25) en Claude bepaalt welke over hetzelfde probleem gaan en waarom. Wordt automatisch getoond op het detailscherm.
- **`POST /api/statistics/analysis`**: Claude schrijft een analyse van de actuele statistieken. Gestart met een knop op het statistiekscherm.
- **Privacy**: naar Claude gaan alleen categorie, status, beschrijving, meldingsdatum, afstand en kenteken; nooit de melder, foto's of exacte coördinaten. Voor de analyse alleen geaggregeerde cijfers.
- **Kosten en beschikbaarheid**: antwoorden worden op de server gecachet tot het incident, de kandidaten of de cijfers veranderen, en de AI-endpoints hebben een eigen rate limit (20 per minuut). Zonder `ANTHROPIC_API_KEY` antwoorden beide endpoints met `503 Service Unavailable`; de rest van de applicatie werkt gewoon. Tests gebruiken `FakeAiAssistant`.

### 3.7 Live Updates via SSE en het Dashboard
- `GET /api/incidents/stream` (rol `OFFICIAL`) is een Server-Sent Events-stream. Bij elke mutatie stuurt de server een `IncidentStreamEvent` (`INCIDENT_CREATED`, `INCIDENT_UPDATED`, `INCIDENT_STATUS_CHANGED`, `INCIDENT_PRIORITY_CHANGED`, `INCIDENT_DELETED`), plus elke seconde een `heartbeat`-event.
- De module `dashboard` logt in als ambtenaar (standaard `Ron`/`pwd`, of gebruikersnaam en wachtwoord als argumenten), volgt deze stream met een Ktor `HttpClient(CIO)` in de console (`LiveDashboard`) en kan een reeks meldingen simuleren (`IncidentSimulator`).
- Compression is bewust alleen ingesteld voor de bestanden van de web-app, nooit voor de SSE-stream, omdat die niet gebufferd mag worden.

### 3.8 Teststrategie
- **Server** (`server/test/`): ruim 90 tests in 17 testklassen, waaronder `AuthTest`, `UsersTest`, `IncidentsTest`, `IncidentSseTest`, `IncidentImagesTest`, `IncidentFilterTest`, `SecurityTest`, `VehiclesTest`, `CachingVehicleRegistryTest`, `LicensePlateRetentionTest`, `AiTest`, `DemoIncidentsTest`, `DemoSimilarityCasesTest`, `ExposedRepositoriesTest` en `DatabaseMigrationTest`.
  - Gebruik van `io.ktor.server.testing.testApplication` voor snelle in-memory HTTP-tests zonder socket-binding.
  - **Gedeelde Productie Module**: Tests roepen direct `application { module(testDependencies()) }` aan. Hierdoor testen alle suites exact dezelfde routing-, plugin- en validatielogica als in productie, met geïsoleerde fakes (`FakeUserRepository`, `FakeIncidentRepository`, `FakeVehicleRegistry`, `FakeAiAssistant`). Er gaat dus geen verkeer naar de RDW of naar Claude.
  - **Type-Veilige Client Asserties**: Verzoeken en antwoorden verlopen via `createJsonClient()` met `ContentNegotiation` en getypeerde DTO's; tokens worden via `bearerAuth(token)` meegegeven.
  - **Database-tests**: de Exposed-repositories en de Flyway-migraties worden getest op H2. De PostgreSQL-varianten draaien alleen als `POSTGRES_TEST_URL` (en `POSTGRES_TEST_USER`/`POSTGRES_TEST_PASSWORD`) naar een lege testdatabase wijst; anders worden ze overgeslagen.
- **Client** (`app/shared/test`, `app/shared/test@jvm`): 58 tests, waaronder `ViewModelTest`, `AiViewModelTest`, `LoadingStateTest` (UiState-laadstatus, annulering en gelijktijdige herlaadacties), `DataLayerTest` (met de Ktor `MockEngine`), `SessionManagerTest`, `TokenPreferencesTest`, `IncidentFilterHelperTest`, `IncidentStatisticsTest`, `LicensePlateFormatTest` en `OfflineSyncTest` (met een echte Room-database op de JVM).
- Uitvoeren via de CLI: `.\kotlin.bat test -m server -m shared -p jvm` (Windows) of `./kotlin test -m server -m shared -p jvm` (macOS/Linux).

---

## 4. De Multiplatform Client (`app/shared`)

### 4.1 Eén app voor alle platforms
Alle schermen, ViewModels en logica staan in `app/shared` (Compose Multiplatform, targets `android`, `jvm`, `wasmJs`, `iosArm64` en `iosSimulatorArm64`). De launchers in `app/` starten alleen Koin en tonen `App()`:

| | Android | Desktop | Web | iOS (skeleton) |
|:---|:---|:---|:---|:---|
| Launcher | `app/androidApp` (`android/app`) | `app/desktopApp` (`jvm/app`) | `app/webApp` (`wasm-js/app`) | `app/iosApp` (`ios/app`, Xcode-project) |
| Kaart & locatie | MapLibre + fused location (Google Play services) | MapLibre (OpenGL-runtime op Windows) + locatiedienst van het OS | MapLibre + browserlocatie (HTTPS of `localhost`) | MapLibre + Core Location |
| Foto's | camera + photo picker | bestandsdialoog | bestandskeuze | nog niet |
| Tokenopslag | DataStore (versleuteld met de Android Keystore) | Java preferences | `localStorage` | `NSUserDefaults` |
| Offline database | Room 3 (app-bestand) | Room 3 (`~/.incident-demo/incidents.db`) | Room 3 in het Origin Private File System | Room 3 (gebundelde SQLite) |

iOS is een skeleton: het is geconfigureerd, maar kan alleen op macOS met Xcode gebouwd worden.

### 4.2 Code-indeling
- **Per feature** (`app/shared/src`, package `incident.client`): `auth` (inloggen, registreren), `users` (profiel, gebruikersbeheer), `incidents` (melden, eigen meldingen, gedeelde componenten zoals de kaart), `management` (lijst, kaart en detail voor ambtenaren), `statistics` en `ai`. Elke feature heeft een `data`-map (API, repository) en een `ui`-map (schermen, ViewModels, componenten).
- **Gedeelde clientcode** in de map `core` (package `incident.client.core`, niet te verwarren met de module `core`): `network` (HTTP, sessie, `ApiResult`), `offline` (Room-database en synchronisatie), `platform` (`expect`-declaraties en platforminterfaces), `designsystem` (thema, iconen, generieke componenten), `ui` (`whileLoading`) en `util`.
- **Samenvoegen**: `navigation` (Navigation3), `di` (Koin-modules) en `App.kt`.
- **Platformcode** volgt dezelfde mappen in `src@android`, `src@jvm`, `src@wasmJs`, `src@ios` en `src@nonAndroid` (gedeeld door desktop, web en iOS). Platformverschillen lopen via een klein aantal `expect`/`actual`-functies en via interfaces in de Koin-`platformModule`.

### 4.3 Belangrijke technieken
- **Dependency injection met Koin**, met de **Koin Compiler Plugin** (`1.3.0-Beta1`, de eerste versie voor Kotlin 2.5). Die controleert de hele Koin-graaf tijdens het compileren: een vergeten definitie is een bouwfout in plaats van een crash bij het openen van een scherm.
- **Ktor Client** met per platform een engine (CIO op Android en desktop, browser-fetch op web, Darwin op iOS). Bij een `401` ruilt de sessie het refresh-token in voor nieuwe tokens en herhaalt het verzoek één keer (`SessionManager`). Fouten komen als `ApiResult` terug in plaats van als exceptions.
- **Schermstatus in `UiState`**: laadstatus staat bij de overige state van het scherm. De `whileLoading`-extensie zet een gekozen laadflag aan en reset die ook bij fouten of annulering; gekoppelde bewerkingen gebruiken afzonderlijke flags.
- **Offline gebruik**: de app bewaart een lokale kopie van de incidenten in Room 3. Is de server onbereikbaar, dan worden nieuwe meldingen, wijzigingen, status- en prioriteitswijzigingen, verwijderingen en foto's lokaal toegepast en in een wachtrij gezet (`app/shared/src/core/offline`). Zodra de server weer antwoordt, wordt de wachtrij op volgorde verstuurd. Bij een conflict wint de server en toont de app welke wijzigingen niet zijn doorgevoerd. Uitloggen verwijdert de lokale kopie.
- **Kaart met MapLibre Compose**: één gedeelde `IncidentMap` voor alle platforms. Hij toont markers per incident, gebruikt MapLibre's eigen locatie-API (`rememberLocationState`, `LocationIndicatorLayer`) en zoomt met `animateCameraToBounds` zo dat alle markers met marge in beeld staan, ook na het wijzigen van de venstergrootte. Locaties zijn in de app een eigen `GeoLocation(latitude, longitude)`; pas aan de kaartkant wordt dat MapLibre's `Position`, die de lengtegraad eerst zet.
- **Lifecycle-bewust**: schermen verzamelen state met `collectAsStateWithLifecycle`, en `CancellationException` wordt overal opnieuw gegooid.
- **Meertalig**: Nederlandse en Engelse teksten in `composeResources/values*/strings.xml`. De taal van het apparaat wordt ook meegestuurd naar de AI-endpoints.

### 4.4 Kotlin 2.5-features in het project
- **Unused return value checker**: `@MustUseReturnValues` op `CrudRepository` (server) en op de repository-interfaces van de client en de server (`AiAssistant`, `VehicleRegistry`). Een genegeerd resultaat, zoals een `ApiResult` met een fout, geeft een compilerwaarschuwing. Waar negeren bewust is, staat `_ = ...`.
- **Name-based destructuring**: named types (`Page`, `GeoLocation`, de statistiektypen) met `(val incidents = items, val totalCount) = ...`. Positionele destructuring gebruikt overal de nieuwe vorm `val [a, b] = ...`, zodat de code ook onder het toekomstige standaardgedrag van Kotlin 2.7 hetzelfde betekent.
- **`kotlin.time.Instant` en `kotlin.time.Clock`** in plaats van de oude `kotlinx.datetime`-varianten.

---

## 5. Rollen Definiëren (RBAC)

De applicatie hanteert het principe van *least privilege*. Binnen de API worden vier niveaus van toegang onderscheiden. In de multiplatform module (`incident.core.users.Role`) is het enum `Role { USER, OFFICIAL, ADMIN }` vastgelegd. Omdat `core` gecompileerd wordt voor zowel de server (JVM) als de apps (waar geen server-afhankelijkheden gewenst zijn), implementeert `Role` zelf geen server-interfaces. In de server-module (`incident.server.auth.JwtService.kt`) wordt de lichte `@JvmInline value class AuthRole(val role: Role) : AuthenticationRole` gebruikt als adapter naar Ktor's rol-SPI. Ongeauthenticeerde verzoeken worden behandeld als `Anonymous`.

### Rollen hiërarchie (`Role.implied`)

De rollen zijn hiërarchisch: een hogere rol *impliceert* alle lagere rollen. Dit is vastgelegd in de property `Role.implied`, die de verzameling van alle geïmpliceerde rollen (inclusief de rol zelf) teruggeeft:

```kotlin
enum class Role {
    USER,
    OFFICIAL,
    ADMIN;

    /** All roles this role implies, including itself. */
    val implied: Set<Role>
        get() = entries.filter { it.ordinal <= ordinal }.toSet()
}
```

| Rol van de gebruiker | `implied`                 |
|:---------------------|:--------------------------|
| `USER`               | `{USER}`                  |
| `OFFICIAL`           | `{USER, OFFICIAL}`        |
| `ADMIN`              | `{USER, OFFICIAL, ADMIN}` |

Hierdoor hoeft een route die voor ambtenaren bedoeld is alleen `Role.OFFICIAL` te vereisen; een `ADMIN` voldoet daar dankzij `implied` automatisch aan onder Ktor's `containsAll` evaluatie. De volgorde van de enum-waarden bepaalt dus de hiërarchie.

| Rol           | Type                       | Omschrijving                                                                | Rechtenniveau                                                                                                                                                                                                                                                                         |
|:--------------|:---------------------------|:----------------------------------------------------------------------------|:--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **Anonymous** | Niet-ingelogd              | Een willekeurige burger of gast zonder JWT token.                           | Kan inloggen, een account registreren, een kenteken opzoeken en laagdrempelig anoniem incidenten melden (inclusief foto's uploaden binnen 15 minuten na de melding). Heeft geen toegang tot historiek, foto's of beheer.                                                              |
| **User**      | Ingelogd (`Role.USER`)     | Een geregistreerde burger of melder met een geldig JWT token.               | Kan het eigen profiel beheren en incidenten melden die gekoppeld worden aan diens `userId`. Mag uitsluitend de eigen gemelde incidenten en foto's inzien, bewerken (mits nog niet afgehandeld) of verwijderen.                                                                        |
| **Official**  | Ingelogd (`Role.OFFICIAL`) | Een ambtenaar, behandelaar of hulpdienstmedewerker (`isQualifiedOfficial`). | Mag alle gemelde incidenten en foto's inzien, doorzoeken en filteren, de status en prioriteit aanpassen, de live stream volgen en de statistieken en AI-functies gebruiken. Contactgegevens van melders worden direct meegeleverd bij het opvragen van een incident.                   |
| **Admin**     | Ingelogd (`Role.ADMIN`)    | Systeembeheerder met volledige controle over de API en gebruikers.          | Beschikt over alle rechten van een `Official`, aangevuld met gebruikersbeheer: alle gebruikers opvragen, specifieke gebruikersprofielen opvragen, gebruikersrollen wijzigen en gebruikersaccounts verwijderen.                                                                        |

---

## 6. Use Case Diagram

### Legenda Rollen (Engels / Nederlands)

| Role (English) | Rol (Nederlands)                  | Toelichting / Rechten                                                                                         |
|:---------------|:----------------------------------|:--------------------------------------------------------------------------------------------------------------|
| **Anonymous**  | Anonieme bezoeker / Gast          | Publieke toegang; laagdrempelig incident melden, kenteken opzoeken en account registreren.                    |
| **User**       | Geregistreerde burger / gebruiker | Eigen profiel en eigen gemelde incidenten beheren.                                                            |
| **Official**   | Ambtenaar / behandelaar           | Alle incidenten inzien, status en prioriteit wijzigen, statistieken en AI-functies gebruiken, live meekijken. |
| **Admin**      | Systeembeheerder                  | Volledige rechten inclusief gebruikersbeheer (inzien, rol wijzigen, verwijderen).                             |

### PlantUML Specificatie

De formele use case-specificatie is opgeslagen als een los PlantUML-bronbestand:
👉 **[`docs/puml/use-case-diagram.puml`](puml/use-case-diagram.puml)**

Omdat PlantUML in standaard Markdown-viewers (zoals GitHub) niet direct als grafische afbeelding zichtbaar is, wordt de broncode niet inline getoond, maar via bovenstaande verwijzing beschikbaar gesteld. Dit bestand kan direct worden geopend en visueel bewerkt in IntelliJ IDEA (met de PlantUML-plugin) of geëxporteerd worden naar PNG/SVG.


### Use case Diagram (mermaid)

```mermaid
graph LR
    subgraph Actoren ["Rollen (Roles)"]
        direction TB
        Anon["Anonymous"]
        User["User"]
        Official["Official"]
        Admin["Admin"]

        User -.->|extends| Anon
        Official -.->|extends| User
        Admin -.->|extends| Official
    end

    subgraph API ["Ktor Incident API"]
        subgraph AuthPackage ["Authenticatie & Account"]
            UC_Login(["Inloggen / token vernieuwen"])
            UC_Register(["Registreren (als User)"])
            UC_Profile(["Eigen profiel inzien / wijzigen"])
        end

        subgraph IncidentsUser ["Incident Meldingen (User)"]
            UC_CreateIncident(["Incident melden"])
            UC_LookupVehicle(["Kenteken opzoeken bij de RDW"])
            UC_UploadImage(["Foto uploaden bij incident"])
            UC_ViewMyIncidents(["Eigen incidenten en foto's inzien"])
            UC_EditOwnIncident(["Eigen incident bewerken (mits niet RESOLVED)"])
            UC_DeleteOwnIncident(["Eigen incident verwijderen"])
        end

        subgraph IncidentsOfficial ["Incident Beheer (Official)"]
            UC_ViewAllIncidents(["Alle incidenten inzien (zoeken / filteren / paginering)"])
            UC_ManageAnyIncident(["Willekeurig incident inzien / verwijderen"])
            UC_ChangeStatus(["Incident status wijzigen"])
            UC_ChangePriority(["Incident prioriteit aanpassen"])
            UC_Stream(["Live incidentstream volgen (SSE)"])
            UC_Statistics(["Statistieken bekijken en laten analyseren (AI)"])
            UC_Similar(["Vergelijkbare incidenten bekijken (AI)"])
        end

        subgraph AdminPackage ["Systeembeheer (Admin)"]
            UC_ViewAllUsers(["Alle gebruikers inzien"])
            UC_ViewSpecificUser(["Specifieke gebruiker op ID inzien"])
            UC_ChangeUserRole(["Gebruikersrol wijzigen"])
            UC_DeleteUser(["Gebruiker verwijderen"])
        end
    end

    %% Koppelingen Anonymous
    Anon --> UC_Login
    Anon --> UC_Register
    Anon --> UC_CreateIncident
    Anon --> UC_LookupVehicle
    Anon --> UC_UploadImage

    %% Koppelingen User (overerft ook Anonymous)
    User --> UC_Profile
    User --> UC_ViewMyIncidents
    User --> UC_EditOwnIncident
    User --> UC_DeleteOwnIncident

    %% Koppelingen Official (overerft ook User & Anonymous)
    Official --> UC_ViewAllIncidents
    Official --> UC_ManageAnyIncident
    Official --> UC_ChangeStatus
    Official --> UC_ChangePriority
    Official --> UC_Stream
    Official --> UC_Statistics
    Official --> UC_Similar

    %% Koppelingen Admin (overerft ook Official, User & Anonymous)
    Admin --> UC_ViewAllUsers
    Admin --> UC_ViewSpecificUser
    Admin --> UC_ChangeUserRole
    Admin --> UC_DeleteUser
```

---

## 7. Permissiematrix (RBAC & Resource Ownership)

In de Ktor Incident API wordt autorisatie op twee niveaus gecombineerd:
1. **Role-Based Access Control (RBAC)**: Mag de rol van de aanroeper het endpoint in principe gebruiken? Dit wordt declaratief op routeniveau afgedwongen via `authenticateWith(roleAuth, roles = setOf(...))` (zie hoofdstuk 8).
2. **Resource Ownership (ABAC)**: Is de ingelogde gebruiker de eigenaar van het specifieke object? (`foundIncident.isReportedByCurrentUser(userId)` of `foundUser.id == call.userId()`).

| Resource     | CRUD / Actie                 | HTTP Endpoint                              | Anonymous |   User   | Official | Admin | Voorwaarden & Logica                                                                                                           |
|:-------------|:-----------------------------|:-------------------------------------------|:---------:|:--------:|:--------:|:-----:|:-------------------------------------------------------------------------------------------------------------------------------|
| **Auth**     | Inloggen                     | `POST /api/auth/login`                     |    ✅     |    ✅    |    ✅    |  ✅   | Valideert credentials en retourneert access- en refresh-token; 10 per minuut per IP                                            |
| **Auth**     | Token vernieuwen             | `POST /api/auth/refresh`                   |    ✅     |    ✅    |    ✅    |  ✅   | Geldig refresh-token vereist; ongeldig na wachtwoordwijziging of verwijderde gebruiker                                          |
| **User**     | Registreren                  | `POST /api/users/register`                 |    ✅     |    ❌    |    ❌    |  ❌   | Registreert nieuw account; krijgt altijd `Role.USER`                                                                           |
| **User**     | Eigen profiel inzien         | `GET /api/users/me`                        |    ❌     |    ✅    |    ✅    |  ✅   | Haalt data op basis van `call.principal`                                                                                       |
| **User**     | Eigen profiel wijzigen       | `PUT /api/users/me`                        |    ❌     |    ✅    |    ✅    |  ✅   | Gebruikersnaam, wachtwoord (opgeslagen als hash), e-mail, avatar; rol kan niet zelf gewijzigd worden                           |
| **User**     | Alle gebruikers ophalen      | `GET /api/users`                           |    ❌     |    ❌    |    ❌    |  ✅   | Route in `authenticateWith(roleAuth, roles = setOf(Role.ADMIN))`                                                               |
| **User**     | Gebruiker op ID inzien       | `GET /api/users/{id}`                      |    ❌     |    ❌    |    ❌    |  ✅   | Route in `authenticateWith(roleAuth, roles = setOf(Role.ADMIN))`                                                               |
| **User**     | Rol wijzigen                 | `PUT /api/users/{id}/role`                 |    ❌     |    ❌    |    ❌    |  ✅   | Route in `authenticateWith(roleAuth, roles = setOf(Role.ADMIN))`                                                               |
| **User**     | Gebruiker verwijderen        | `DELETE /api/users/{id}`                   |    ❌     |    ❌    |    ❌    |  ✅   | Route in `authenticateWith(roleAuth, roles = setOf(Role.ADMIN))`                                                               |
| **Vehicle**  | Kenteken opzoeken            | `GET /api/vehicles/{licensePlate}`         |    ✅     |    ✅    |    ✅    |  ✅   | Publiek; 30 per minuut per IP; `404` onbekend kenteken, `502` RDW onbereikbaar                                                 |
| **Incident** | Incident melden              | `POST /api/incidents`                      |    ✅     |    ✅    |    ✅    |  ✅   | `authenticateWithOptional`: koppelt `userId` indien ingelogd; kenteken alleen bij `CAR_NUISANCE`; 10 per minuut per IP         |
| **Incident** | Afbeelding uploaden          | `POST /api/incidents/{id}/images`          | ⚠️ 15 min | ⚠️ Eigen |    ✅    |  ✅   | Melder, ambtenaar, of binnen 15 minuten na een anonieme melding; type- en groottecontrole; 30 per minuut per IP                 |
| **Incident** | Afbeelding bekijken          | `GET /api/incidents/{id}/images/{file}`    |    ❌     | ⚠️ Eigen |    ✅    |  ✅   | Alleen melder of Official/Admin, anders `404`                                                                                  |
| **Incident** | Eigen incidenten ophalen     | `GET /api/incidents/my-incidents`          |    ❌     |    ✅    |    ✅    |  ✅   | Filtert op `reportedBy == principal.id`                                                                                        |
| **Incident** | Incidenten van gebruiker     | `GET /api/users/{id}/incidents`            |    ❌     | ⚠️ Eigen |    ✅    |  ✅   | Toegankelijk voor eigenaar (`id == userId`) of Official/Admin, anders `404`                                                    |
| **Incident** | Alle incidenten ophalen      | `GET /api/incidents`                       |    ❌     |    ❌    |    ✅    |  ✅   | Route in `authenticateWith(roleAuth, roles = setOf(Role.OFFICIAL))`                                                            |
| **Incident** | Zoeken, filteren, pagineren  | `GET /api/incidents/paginated`             |    ❌     |    ❌    |    ✅    |  ✅   | `page`, `pageSize` (max. 100), `search`, `category`, `status`, `priority`                                                      |
| **Incident** | Live stream (SSE)            | `GET /api/incidents/stream`                |    ❌     |    ❌    |    ✅    |  ✅   | Server-Sent Events met heartbeat; route in `authenticateWith(roleAuth, roles = setOf(Role.OFFICIAL))`                          |
| **Incident** | Incident op ID opvragen      | `GET /api/incidents/{id}`                  |    ❌     | ⚠️ Eigen |    ✅    |  ✅   | Eigenaar of Official/Admin (inclusief geneste `reporter`-contactgegevens); bij ongeautoriseerde `User` volgt `404`             |
| **Incident** | Incident bijwerken           | `PUT /api/incidents/{id}`                  |    ❌     | ⚠️ Eigen |    ✅    |  ✅   | Alleen als `!foundIncident.isResolved` én (eigenaar of Official/Admin), anders `403`                                           |
| **Incident** | Status wijzigen              | `PATCH /api/incidents/{id}/status`         |    ❌     |    ❌    |    ✅    |  ✅   | Zet `completedAt` bij `RESOLVED`; route in `authenticateWith(roleAuth, roles = setOf(Role.OFFICIAL))`                          |
| **Incident** | Prioriteit wijzigen          | `PATCH /api/incidents/{id}/priority`       |    ❌     |    ❌    |    ✅    |  ✅   | Route in `authenticateWith(roleAuth, roles = setOf(Role.OFFICIAL))`                                                            |
| **Incident** | Incident verwijderen         | `DELETE /api/incidents/{id}`               |    ❌     | ⚠️ Eigen |    ✅    |  ✅   | Eigenaar of Official/Admin (anders `404`); verwijdert ook bijbehorende afbeeldingen                                            |
| **AI**       | Vergelijkbare incidenten     | `GET /api/incidents/{id}/similar`          |    ❌     |    ❌    |    ✅    |  ✅   | `?language=nl\|en`; 20 per minuut per IP; `503` zonder `ANTHROPIC_API_KEY`                                                     |
| **AI**       | Statistieken analyseren      | `POST /api/statistics/analysis`            |    ❌     |    ❌    |    ✅    |  ✅   | Optionele body `StatisticsAnalysisRequest(language)`; 20 per minuut per IP; `503` zonder `ANTHROPIC_API_KEY`                   |
| **Web**      | Web-app                      | `GET /`                                    |    ✅     |    ✅    |    ✅    |  ✅   | Serveert de gebouwde web-app als `WEB_DIR` is ingesteld, anders de tekst "Incident API is running"                             |

*Legenda:*
- ✅ = Volledig toegestaan.
- ❌ = Niet toegestaan (resulteert in `401 Unauthorized`, `403 Forbidden` of, bij resources van anderen, `404 Not Found`).
- ⚠️ Eigen = Alleen toegestaan wanneer de resource eigendom is van de aanvrager (`isReportedByCurrentUser(userId)` of `user.id == userId`).
- ⚠️ 15 min = Alleen bij een anonieme melding en binnen 15 minuten na het aanmaken.

---

## 8. Ktor Beveiligingsarchitectuur & Foutafhandeling

### 8.1 Typed Authentication Scheme met rollen (`JwtService.kt`)
De beveiliging is gebouwd op de *typed authentication API* van Ktor 3.6+. In `JwtService.kt` wordt het JWT-schema direct gekoppeld aan het domeinmodel `User`, waardoor er geen tussenliggende `UserPrincipal` wrapper meer nodig is. Binnen route-handlers is de ingelogde gebruiker rechtstreeks op te vragen via `val user: User = call.principal`:

```kotlin
typealias RoleAuthScheme =
    AuthenticationSchemeWithRoles<User, AuthRole, Unit, SimpleAuthenticationScheme<User>>

val authScheme: SimpleAuthenticationScheme<User> = jwt<User>("jwt-auth") {
    realm = jwtRealm
    verifier(jwtVerifier)

    validate { credential ->
        customValidator(credential)   // weigert refresh-tokens en zoekt de User op
    }
}

val roleAuth: RoleAuthScheme = authScheme.withRoles(
    onForbidden = {
        call.respond(
            HttpStatusCode.Forbidden,
            ApiError("You do not have permission to access this resource.")
        )
    }
) { user ->
    user.role.implied.map { AuthRole(it) }.toSet()
}
```

De lambda bepaalt welke rollen een gebruiker *bezit*. Omdat Ktor vereist dat **alle** aan een route opgegeven rollen aanwezig zijn (`containsAll`), wordt hier de volledige set `user.role.implied` gemapt naar `AuthRole`. Zo werkt de rolhiërarchie uit hoofdstuk 5 automatisch en type-veilig door in alle routes. De typed schemes registreren zichzelf bij de applicatie zodra ze aan een route worden gekoppeld; een aparte `install(Authentication)`-stap is niet nodig. `roleAuth` wordt gebundeld in de `Dependencies` container en doorgegeven aan de route-modules.

Een kleine eigen overload van `authenticateWith` laat routes gewoon `Role`-waarden opgeven en zet die om naar `AuthRole`:

```kotlin
fun Route.authenticateWith(roleAuth: RoleAuthScheme, roles: Set<Role>, build: Route.() -> Unit): Route =
    authenticateWith(scheme = roleAuth, roles = roles.map { AuthRole(it) }.toSet(), build = { build() })
```

Omdat de typed authentication API nog experimenteel is, staat in elk bestand dat hem gebruikt `@file:OptIn(io.ktor.utils.io.ExperimentalKtorApi::class)`. Zo is zichtbaar welke code van deze API afhangt.

### 8.2 Tokens en Wachtwoorden
- **Access-token** (1 uur): bevat `id`, `role` en `type = access`, ondertekend met HMAC256 (`JWT_SECRET`), met issuer en audience.
- **Refresh-token** (30 dagen): bevat `id`, `type = refresh` en een korte vingerafdruk van de wachtwoord-hash. Het is alleen bruikbaar bij `POST /api/auth/refresh`; `customValidator` weigert het als access-token. Na een wachtwoordwijziging klopt de vingerafdruk niet meer en zijn alle refresh-tokens ongeldig. Bij het vernieuwen wordt de gebruiker opnieuw opgezocht, zodat een gewijzigde rol in het nieuwe token staat.
- **Geheim**: buiten development (`DEVELOPMENT=false`) weigert de server te starten met het standaardgeheim of een geheim korter dan 32 tekens (`JwtConfig.validate`).
- **Wachtwoorden** worden opgeslagen met `PasswordHasher`: PBKDF2-HMAC-SHA256 met 600.000 iteraties (OWASP-advies) en een willekeurige salt per wachtwoord, in het formaat `pbkdf2-sha256$<iteraties>$<salt>$<hash>`. De controle is constant-time (`MessageDigest.isEqual`).
- **In de app** bewaart Android de tokens versleuteld met de Android Keystore; de andere platforms gebruiken de platformopslag uit hoofdstuk 4.

### 8.3 Authenticatie Scopes
In de Ktor routing (`IncidentRoutes.kt`, `UserRoutes.kt`, `AuthRoutes.kt`, `VehiclesModule.kt` en `AiModule.kt`) worden endpoints onderverdeeld in:
1. **Publiek**: Geen authenticatie-wrapper (bijvoorbeeld `/api/auth/login`, `/api/auth/refresh`, `/api/users/register`, `/api/vehicles/{licensePlate}`).
2. **Optioneel geauthenticeerd (`authenticateWithOptional(roleAuth)`)**: Voor `POST /api/incidents` en `POST /api/incidents/{id}/images`. Indien een geldig Bearer-token aanwezig is, wordt het `userId` gekoppeld; ontbreekt het token, dan wordt het verzoek als anoniem behandeld.
3. **Strikt geauthenticeerd (`authenticateWith(roleAuth)`)**: Vereist een valide JWT-token, ongeacht de rol. Ontbreekt het token, dan onderschept Ktor dit automatisch met een `401 Unauthorized`. Hier vallen o.a. `/my-incidents`, `/me`, de foto's en de ownership-gebonden `GET`/`PUT`/`DELETE /api/incidents/{id}` onder.
4. **Rolgebonden (`authenticateWith(roleAuth, roles = setOf(...))`)**: Vereist een valide token **én** de opgegeven rol (of een rol die deze impliceert). Voldoet de gebruiker niet, dan antwoordt Ktor via `onForbidden` met `403 Forbidden`, nog vóór de route-handler wordt uitgevoerd.

Conform deze best practice van Simon Vergauwen ([slides 92–94](https://nomisrev.github.io/ktor-fundamentals/#/92)) zijn de routebomen declaratief gehouden en is de handlerlogica gescheiden in afzonderlijke `RoutingContext` extension functies:

```kotlin
// IncidentRoutes.kt – iedereen, met rate limits per IP
authenticateWithOptional(roleAuth) {
    rateLimit(REPORTS_RATE_LIMIT) {
        post { createIncident(incidentService) }
    }
    rateLimit(UPLOADS_RATE_LIMIT) {
        post("/{incidentId}/images") { uploadIncidentImages(incidentService) }
    }
}

// IncidentRoutes.kt – alleen OFFICIAL en (via implied) ADMIN
authenticateWith(roleAuth, roles = setOf(Role.OFFICIAL)) {
    get { getAllIncidents(incidentService) }
    get("/paginated") { getIncidentsPaginated(incidentService) }
    patch("/{incidentId}/priority") { changeIncidentPriority(incidentService) }
    patch("/{incidentId}/status") { changeIncidentStatus(incidentService) }
    sse("/stream") { streamIncidents(incidentService) }
}

// UserRoutes.kt – alleen ADMIN
authenticateWith(roleAuth, roles = setOf(Role.ADMIN)) {
    get { ... }
    get("/{id}") { ... }
    put("/{id}/role") { ... }
    delete("/{id}") { ... }
}
```

Rolautorisatie is daarmee volledig declaratief: er staan geen handmatige rolcontroles meer in de route-handlers.

### 8.4 Extension Helpers (`ApplicationCallUtil.kt`)
Voor de *ownership*-controles, die niet als route-eis uit te drukken zijn, blijven enkele beknopte helpers bestaan:
- `call.userId()`: Haalt het id van de ingelogde gebruiker op (`principal<User>()?.id`, of `null` indien anoniem).
- `call.userRole()`: Haalt de huidige rol op (`principal<User>()?.role`).
- `isQualifiedOfficial()`: Geeft `true` terug indien `Role.OFFICIAL` in `userRole().implied` zit (dus voor `OFFICIAL` én `ADMIN`).

Deze worden uitsluitend gebruikt in combinatie met eigenaarschap, bijvoorbeeld:

```kotlin
val canModify = !foundIncident.isResolved
        && (isQualifiedOfficial() || foundIncident.isReportedByCurrentUser(userId))
```

### 8.5 Foutafhandeling via StatusPages (`StatusPages.kt`)
Alle fouten worden centraal getransleerd naar uniforme JSON-foutberichten via het gedeelde datamodel `@Serializable data class ApiError(val message: String)`:
- **`400 Bad Request`**: Ongeldige JSON-payloads of parameters (`BadRequestException`, `IllegalArgumentException`), bijvoorbeeld een onbekende filterwaarde of een ongeldig bestandstype:
  ```json
  { "message": "Invalid request." }
  ```
- **`401 Unauthorized`**: Token ontbreekt of is ongeldig:
  ```json
  { "message": "Authentication is required to access this resource." }
  ```
- **`403 Forbidden`**: Wel ingelogd, maar ontoereikende rechten:
  ```json
  { "message": "You do not have permission to access this resource." }
  ```
- **`404 Not Found` (Preventie van Information Disclosure)**:
  Wanneer een normale `User` probeert een incident (`GET /api/incidents/{id}`), een foto of de incidenten van een andere gebruiker (`GET /api/users/{id}/incidents`) op te vragen, retourneert de server opzettelijk een `404 Not Found` in plaats van een `403 Forbidden`. Hierdoor kunnen kwaadwillenden geen geldige ID's afleiden uit het verschil in statuscodes (*resource enumeration prevention*).
- **`429 Too Many Requests`**: Te veel verzoeken binnen het tijdvenster van de `RateLimit` plugin.
- **`502 Bad Gateway`**: De RDW is onbereikbaar bij het opzoeken van een kenteken.
- **`503 Service Unavailable`**: De AI-assistent is niet beschikbaar (geen `ANTHROPIC_API_KEY` of een fout bij Claude):
  ```json
  { "message": "The AI assistant is not available, please try again later" }
  ```
- **`500 Internal Server Error`**: Onverwachte serverexcepties worden gelogd via de logger en veilig gemapt naar een foutmelding zonder interne stacktraces te lekken:
  ```json
  { "message": "An unexpected error occurred." }
  ```

### 8.6 Aanvullende Ktor Plugins
- **Observability via `CallLogging`**: Alle inkomende HTTP-verzoeken worden overzichtelijk gelogd in de console (`Level.INFO`) inclusief methode, pad, HTTP-statuscode en responstijd in milliseconden.
- **HTTP Standaarden via `AutoHeadResponse`**: Handelt `HEAD`-verzoeken automatisch af voor alle geregistreerde `GET`-routes zonder de payload over het netwerk te sturen (RFC 9110).
- **Rate Limiting via `RateLimit`**: Elke limiet heeft een `requestKey` op het IP-adres, zodat één client niet iedereen kan blokkeren:

  | Naam | Endpoints | Limiet |
  |:---|:---|:---|
  | `login` | `/api/auth/login`, `/api/auth/refresh` | 10 per minuut |
  | `vehicles` | `/api/vehicles/{licensePlate}` | 30 per minuut |
  | `reports` | `POST /api/incidents` | 10 per minuut |
  | `uploads` | `POST /api/incidents/{id}/images` | 30 per minuut |
  | `ai` | `/similar`, `/api/statistics/analysis` | 20 per minuut |

  Achter een reverse proxy moet de `ForwardedHeaders` plugin worden toegevoegd, zodat het IP-adres van de client wordt gebruikt in plaats van dat van de proxy.
- **`CORS`**: De web-app draait vaak op een andere origin (de ontwikkelserver op poort 8081 of een andere host) en roept de API aan vanuit de browser, inclusief de privé-foto's met een `Authorization`-header. In development is elke origin toegestaan (`anyHost()`); beperk dit in productie met `allowHost(...)`.
- **`Compression`**: gzip voor de bestanden van de web-app (`wasm`, JavaScript, HTML, CSS), niet voor de SSE-stream.
- **`SSE`**: Server-Sent Events voor `/api/incidents/stream`.

---

## 9. Ontwikkel- en Uitvoeringsinstructies

### 9.1 Vereisten
- Een recente Java Development Kit; de Kotlin Toolchain downloadt met de huidige defaults automatisch JDK 25. De desktop-app heeft Java 25 of nieuwer nodig voor MapLibre Compose.
- IntelliJ IDEA 2026.2 of recenter.
- Voor de Android-app: de Android SDK (en een emulator of toestel).
- Voor iOS: macOS met Xcode. Op Windows en Linux zijn de iOS-targets wel geconfigureerd, maar worden ze niet gebouwd.
- Optioneel: een `ANTHROPIC_API_KEY` voor de AI-functies, en PostgreSQL of Docker voor een productie-achtige omgeving.

### 9.2 Belangrijke CLI Commando's
De applicatie wordt beheerd via de Kotlin Toolchain wrapper:

```bash
# Project compileren en bouwen
./kotlin build          # Linux / macOS
.\kotlin.bat build      # Windows

# Tests van server en client uitvoeren
./kotlin test -m server -m shared -p jvm       # Linux / macOS
.\kotlin.bat test -m server -m shared -p jvm   # Windows

# De backend server lokaal starten (luistert standaard op http://localhost:8080)
./kotlin run -m server       # Linux / macOS
.\kotlin.bat run -m server   # Windows

# De clients starten
./kotlin run -m desktopApp --jvm-args='--enable-native-access=ALL-UNNAMED'   # Desktop (gehoste server)
./kotlin run -m webApp --port 8081                                           # Web: http://127.0.0.1:8081 (lokale server op 8080)
./kotlin build -m androidApp                                                 # Android APK
# iOS (alleen macOS): open app/iosApp/module.xcodeproj in Xcode

# Het live SSE-dashboard starten
./kotlin run -m dashboard
```

- **Andere server voor de clients**: desktop via de omgevingsvariabele `INCIDENT_SERVER_URL` (bijvoorbeeld `http://127.0.0.1:8080`), Android via `server_url` in `app/androidApp/res/values/config.xml` (`http://10.0.2.2:8080` voor de emulator), web via `?server=<url>` op een pagina van `localhost`. Standaard gebruiken Android, desktop en iOS de gehoste server op Nodge (`https://incident-app.hosting.nodge.ai`).
- **Configuratie van de server** loopt via omgevingsvariabelen in `server/resources/application.conf`, onder andere `DEVELOPMENT`, `JWT_SECRET`, `DATABASE_URL`, `DATABASE_USER`/`DATABASE_PASSWORD`, `WEB_DIR`, `LICENSE_PLATE_RETENTION_DAYS`, `EXPOSED_LOG_LEVEL` en `ANTHROPIC_API_KEY`. Zie de tabel in de `README.md`.
- **Web-build en MapLibre**: door een beperking in de Kotlin Toolchain kan een web-build falen met `Module .bin not found`. Verwijder dan `build/tasks/_webApp_npmInstallWasmJs/node_modules/.bin` en bouw opnieuw. Na een upgrade van MapLibre Compose ververs je de meegeleverde JavaScript met `app/webApp/update-maplibre-js.ps1` of `.sh`. Zie de `README.md` voor de details.

### 9.3 Deployment
- `Dockerfile` bouwt en test de server en serveert de web-app uit `app/webApp/dist`. Die map is build-output en wordt niet gecommit: bouw hem vóór elke image-build lokaal met `sh app/webApp/update-dist.sh`.
- `docker-compose.app.yml` draait de image in productiemodus met PostgreSQL.
- `.nodge/pipeline.yml` beschrijft de deployment naar Nodge.

### 9.4 Uitvoeren in IntelliJ IDEA
1. Open het project direct in IntelliJ IDEA.
2. Selecteer de run configuration voor de server (of klik op het groene pijltje naast `fun main` in `server/src/Application.kt`).
3. Zodra de console `Application - Responding at http://0.0.0.0:8080` meldt, is de API bereikbaar via `http://localhost:8080/`.
4. Open een willekeurig `.http` bestand in `server/test/http-requests/` en klik op het groene 'play'-icoon om de gewenste API-aanroepen direct interactief te testen.
5. Start daarna een client, bijvoorbeeld de desktop-app (`fun main` in `app/desktopApp/src/main.kt`, met de JVM-optie `--enable-native-access=ALL-UNNAMED` en `INCIDENT_SERVER_URL=http://127.0.0.1:8080`), en log in met een van de demo-accounts uit paragraaf 3.2.
