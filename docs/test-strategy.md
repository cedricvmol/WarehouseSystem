# Teststrategie — WarehouseSystem

> Het *waarom en wat* van het testen. Voor de *hoe* (commando's, rapporten)
> zie `testing.md`.
>
> Status: **in opbouw**. Wat onder "Beslist" staat ligt vast; de rest is een
> voorstel tot het in de beslissingenlijst onderaan staat.

## Doel

- **Alleen unit-tests** (domain + service met mocks), plus korte manuele
  scenario's in de CLI. Geen integratie- of UI-tests meer (zie Beslist
  2026-12-14).
- End-to-end testen gebeurt **manueel** aan de hand van korte
  testscenario's per iteratie, zolang de app een CLI is.
  Komt er een web-UI, dan worden E2E-tests geautomatiseerd met Playwright.
- Resultaten zijn controleerbaar met SQL op de database, zoals in de praktijk.
- Elke acceptatiecriterium van een story (KAN-XX) is traceerbaar naar minstens
  één test.

## Testbasis

Vanaf iteratie 3 is elke Story een use case met Given/When/Then-
acceptatiecriteria. Die criteria zijn de testbasis:

```
Story (KAN-XX) → acceptatiecriterium → automatische test en/of testscenario
```

In code via Allure: `@Epic` / `@Feature` / `@Story` en `@Link("KAN-XX")`.

## Testlagen

De app is gelaagd: `domain` → `service` (`WarehouseService`) → `storage`
(DAO's, SQLite via JDBC) → `ui` (CLI, `WarehouseUI`). De testlagen volgen dat.

| Laag | Wat wordt getest | Database | Tool | Draait |
|---|---|---|---|---|
| **Unit** | Domeinregels (statussen, validatie, berekeningen), service-logica met mocks | Geen | JUnit 5 + Mockito | Elke build |
| ~~**Integratie** / UI met mock~~ | *Vervallen 2026-12-14* — DB-gedrag (SQL, transacties) wordt manueel nagekeken in de scenario's | – | – | – |
| **E2E (manueel)** | Volledige app via de CLI, als gebruiker: testscenario's en exploratief testen in één ronde op het einde van de iteratie | `warehouse.db` met seed, te openen in DBeaver | Testscenario's in `docs/iteration-N-plan.md` | Einde iteratie |
| **E2E (automatisch)** | *Uitgesteld* — pas bij een web-UI | Eigen test-DB per scenario | Playwright for Java | Elke merge |

Verdeling: veel unit, minder integratie, end-to-end manueel (testpiramide;
de top wordt pas geautomatiseerd als er een web-UI is).

### Unit

- Snel, geen I/O, geen database.
- Focus: grenswaarden, negatieve paden, statusovergangen (bv. order
  OPEN → CANCELLED, CANCELLED → CANCELLED geweigerd).
- Locatie: `src/test/java/com/warehouse/domain/`, later `.../service/`.

### Integratie

> **Vervallen op 2026-12-14** — de integratietests (`storage/`) en de
> fixture `TestDatabase` zijn verwijderd. Onderstaande blijft als referentie
> voor een volgend project met een echte UI/API.

Zelfde concept als pytest met fixtures:

| pytest | JUnit 5 |
|---|---|
| `@pytest.fixture` | `@BeforeEach` / `@AfterEach` of een Extension |
| `tmp_path` | `@TempDir` |
| fixture `scope="session"` | `@BeforeAll` |
| `@pytest.mark.parametrize` | `@ParameterizedTest` |
| `conftest.py` | Gedeelde basisklasse / Extension |
| markers (`-m integration`) | `@Tag("integration")` |

- Elke test: lege DB → schema via `initTables()` → eigen testdata → actie →
  assert op returnwaarde **en** via SQL op de tabellen.
- Negatieve cases op DB-niveau (bv. order met onbestaande klant → geweigerd).
- Locatie: `src/test/java/com/warehouse/storage/`, `@Tag("integration")`.
  Fixture `TestDatabase`: per test een vers bestand in `target/test-db/`
  (blijft staan voor inspectie met SQL/DBeaver).

### E2E

**Zolang de app een CLI is: manueel.** E2E zijn de testscenario's per
iteratie (zie Testscenario's), afgeleid van de Given/When/Then van de
stories en gecontroleerd met SQL op `warehouse.db`.

Waarom geen automatische CLI-E2E (app als proces, stdin/stdout, SQL)? Dat
zou exact hetzelfde doen als de manuele run. De unit-tests vangen de
meeste regressies op; manueel blijft wat end-to-end waarde heeft.

**Komt er een web-UI:** dan worden E2E-tests geautomatiseerd met
**Playwright for Java**, tegen een eigen test-DB per scenario
(systeemproperty `-Dwarehouse.db.url=...`, zie Beslist 2026-10-14), en
draaien ze in de pipeline. Scenario's blijven uit de Given/When/Then van de
stories komen.

### Testscenario's (manueel)

- Per iteratie een korte lijst **testscenario's** in het iteratieplan
  (`docs/iteration-N-plan.md`, sectie "Testscenario's"), in het Nederlands.
  Geen aparte testcase-bestanden en geen testmanagementtool.
- Een scenario is **één tot drie zinnen**: wat je doet en wat je moet zien,
  ook in de DB. Geen stappen, geen SQL, geen exacte invoer: welke waarden
  je in de CLI typt en hoe je het in DBeaver nakijkt, bepaalt de tester.
- Ruwweg **één scenario per acceptatiecriterium** dat de gebruiker ziet;
  verwante AC mogen samen in één scenario. Grenswaarden en regels die via de
  CLI onbereikbaar zijn, blijven alleen automatisch (unit). Tickets waarvan
  de kern SQL of een transactie is (bv. rollback), krijgen een scenario met
  SQL-controle: unit-tests met mocks kunnen dat niet bewijzen.
- Tabel: `# | Scenario | Story | Resultaat`, nummering `S<iteratie>-NN`.
  Resultaat: ☐ (nog niet), ✅ (ok), ❌ (fout → bugdraft, met de KAN-key van
  de bug erbij).
- /qa schrijft de scenario's als deel van het testplan per ticket. De
  student voert ze **pas op het einde van de iteratie** uit, alle samen in
  één testronde. Per ticket zijn de unit-tests het vangnet. Gevolg dat we aanvaarden: een fout die alleen
  in de echte CLI zichtbaar is, wordt pas op het einde gevonden.
- Uitvoeren tegen `warehouse.db` met de data die er al in zit, plus de seed
  `src/test/resources/manual-test-data.sql` (basisdata, `INSERT OR IGNORE`,
  veilig herhaalbaar). Automatische tests raken `warehouse.db` nooit.

## Database-afspraken (van bij de start)

Doel: later niet vastlopen bij CI, isolatie of een andere database.

1. **Configureerbare DB-URL.** Productie gebruikt `warehouse.db`; elke test
   zijn eigen bestand. *Vereiste:* `DatabaseManager` krijgt een URL van
   buitenaf (productiecode → taak van de student). **Blocker** voor
   integratie- en E2E-tests.
2. **Schema op één plek** (`DatabaseManager.initTables()`). Later eventueel
   migraties (Flyway) zodat test en productie gegarandeerd hetzelfde schema
   hebben.
3. **Foreign keys aan.** SQLite controleert `FOREIGN KEY` standaard niet;
   per connectie `PRAGMA foreign_keys = ON`. Anders test je tegen een DB die
   minder streng is dan je denkt.
4. **Geïsoleerde tests.** Elke test start leeg en maakt zijn eigen data;
   geen volgorde-afhankelijkheid. Voorwaarde voor CI.
5. **Inspecteerbaar.** Test-DB's blijven na de run staan (bv.
   `target/test-db/`) zodat je met SQL/DBeaver kunt nakijken wat er gebeurde.
6. **Standaard-SQL.** Houdt de overstap naar PostgreSQL + Testcontainers open.

Nooit: tests tegen de echte `warehouse.db` in de projectroot.

## Rapportering

- **Allure** — dashboard, indeling Epic → Feature → Story, later links naar
  KAN-tickets.
- **JaCoCo** — code coverage (`target/site/jacoco/index.html`).
- In CI: rapporten als artefact van de pipeline-run.

## Pipeline (doel)

Bij elke merge (GitHub Actions):

1. Build + unit-tests
2. Allure- en JaCoCo-rapport publiceren

Bij een web-UI komt er een stap bij: E2E-tests met Playwright (na de
integratietests).

Uitvoering is altijd deterministisch via Maven — geen interpretatie in
pass/fail.

## Agents per laag (idee)

Agents **schrijven, ontwerpen en analyseren** tests; ze **voeren ze niet
uit** (dat doet Maven/CI).

- Unit-agent — domeinregels, grenswaarden
- Integratie-agent — DAO/service met SQL-asserts
- E2E-agent — Playwright-scenario's uit Given/When/Then (pas bij een web-UI)
- Triage-agent — bij rode pipeline: bug, testfout of flaky?

Voorstel: pas een agent maken wanneer een laag bestaat en herhaalwerk heeft.

## Open beslissingen

- [x] Hoe wordt de DB-URL doorgegeven (constructor-parameter, systeemproperty, config-bestand)? → zie Beslist 2026-10-14
- [x] E2E in JUnit (Java) of black-box in een andere taal (bv. pytest)? → zie Beslist 2026-11-02 (manueel zolang CLI; Playwright bij web-UI)
- [x] Structuur in Testiny (mappen, naamgeving, link naar KAN) → zie Beslist 2026-11-02; vervangen door testscenario's per iteratie op 2026-12-07
- [ ] Agents per laag: ja/nee, en wanneer
- [ ] BDD (Cucumber/Gherkin) voor E2E-scenario's?
- [ ] Bugs uit testen loggen als Jira-issue: werkwijze
- [ ] SQLite blijven of later PostgreSQL + Testcontainers

## Beslist

- 2026-10-13 — JUnit 5 voor geautomatiseerde tests; Allure + JaCoCo voor
  rapportering; Maven Wrapper met JDK 21+.
- 2026-10-13 — QA start vanaf iteratie 3; testcases afgeleid van
  Given/When/Then-acceptatiecriteria (traceerbaarheid story → criterium →
  test).
- 2026-10-13 — Doel: CI-pipeline bij elke merge; verificatie met SQL op de
  database.
- 2026-10-13 — Unit-tests draaien automatisch via een Git pre-commit hook
  (commit geweigerd bij rode test). CI komt later als vangnet.
- 2026-10-13 — Service-unit-tests gebruiken Mockito (mocks van de concrete
  DAO-klassen). DAO-interfaces zijn een designkeuze, geen testvereiste; de
  tests blijven werken als die er later komen.
- 2026-10-13 — Pass rate: 100% verplicht (één rode test = commit
  geweigerd). Code coverage: alleen rapporteren (JaCoCo/Allure), geen harde
  gate. Een gate op `domain` + `service` kan later, als die volledig getest
  zijn.
- 2026-10-13 — Nieuwe regels en bugfixes: TDD-stijl. /qa schrijft eerst de
  (rode) specificatietests met `@Disabled("KAN-XX")` en `@Issue("KAN-XX")`;
  de student verwijdert `@Disabled` en implementeert tot groen. Grenswaarden
  die *toegelaten* moeten zijn, draaien meteen mee.
- 2026-10-14 — DB-URL via constructor: `DatabaseManager(String url)` voor
  tests; `DatabaseManager()` blijft `warehouse.db` gebruiken (productie
  ongewijzigd). Voor E2E later een systeemproperty (bv.
  `-Dwarehouse.db.url=...`) in `WarehouseApp` bovenop die constructor.
  Productiewerk: KAN-90 (URL) en KAN-91 (`PRAGMA foreign_keys = ON`);
  integratietests staan klaar als `@Disabled`-specs.
- 2026-11-02 — *[Vervangen 2026-12-07, zie onderaan]* Structuur in Testiny: mappen per domein (niet per
  iteratie), titel `[KAN-XX] ...`, minstens één case per AC, STEPS-template,
  runs per iteratie. Jira-links zet de student zelf in de UI; key in de
  titel is aanvullend. Details: sectie Manueel → Structuur van manuele cases (sinds 2026-12-07).
- 2026-11-02 — *[Vervangen 2026-12-07, zie onderaan]* Uitzondering iteratie 2 (oude structuur met subtaken): alle
  order-testcases (TC-1 … TC-18) hangen aan subtaak KAN-86; de
  validatiecases TC-19 en TC-20 aan story KAN-87. Vanaf iteratie 3
  hangen testcases aan de user story waarvan ze een AC dekken.
- 2026-11-02 — Manuele tests draaien tegen `warehouse.db` met bestaande
  data, geen aparte DB per run (realistischer, handig voor exploratief
  testen). Automatische tests blijven een eigen DB gebruiken.
- 2026-11-02 — E2E blijft **manueel** (Testiny) zolang de app een CLI is;
  geen automatische CLI-E2E (zou de manuele run verdubbelen). UI-tests met
  gemockte service blijven automatisch (bedrading, invoer, meldingen).
  Komt er een web-UI, dan E2E automatisch met Playwright for Java in de
  pipeline.
- 2026-11-03 — Lege-toestand-scenario's (bv. "lijst is leeg → melding",
  KAN-95 AC2/AC6) worden **alleen automatisch** gedekt (UI-test met
  gemockte service die een lege lijst teruggeeft). Geen manuele case: die
  zou een lege `warehouse.db` vereisen, wat botst met "manueel tegen
  bestaande data".
- 2026-11-03 — *[Vervangen 2026-12-07, zie onderaan]* Manuele cases zijn **herhaalbaar zonder opruimen**: vrije
  ID's via `MAX + 1` (`<newId>`), duplicaten door eerst zelf aan te maken,
  afhankelijke data op een zelf gemaakt record; seed alleen voor stabiele
  referentiedata. Reden: een `DELETE` vóór elke run kost telkens tijd.
  Toegepast op TC-25 … TC-34; dit is de basis voor de regressieset.
- 2026-11-04 — **Validatieregels alleen automatisch.** Grenswaarden en
  ongeldige invoer zijn gedekt door unit-tests; manuele cases zijn voor
  flows en wat de gebruiker ziet. Reden: een manuele case voor bv.
  "stock -1 geweigerd" vindt niets wat de unit-test niet al vindt en maakt
  het testwerk onnodig zwaar. Toegepast op KAN-87 (geen nieuwe manuele
  cases).
- 2026-11-19 — *[Vervangen 2026-12-07, zie onderaan]* **Elke CLI-flow (menu-optie) heeft minstens één manuele
  case**, gemaakt en uitgevoerd **per ticket** vóór het naar Gereed gaat.
  Op het einde van de iteratie is de manuele run een **regressierun** van
  die cases, niet het eerste moment waarop een flow manueel getest wordt.
  Foutpaden die al automatisch gedekt zijn, krijgen geen eigen manuele case
  (zie 2026-11-04). Reden: zo werkt de student ook als tester; een ticket
  is pas klaar als de echte flow doorlopen is.
- 2026-11-19 — *[Vervangen 2026-12-07, zie onderaan]* **Verduidelijking van 2026-11-04 en 2026-11-19:** elke
  acceptatiecriterium krijgt **een eigen manuele case**, ook de foutpaden
  (zoals 2026-11-02 al zei). Een manuele foutcase toetst wat alleen de echte
  CLI laat zien: een duidelijke melding (geen storage-fout of stacktrace),
  de app blijft draaien, de DB is ongewijzigd. "Alleen automatisch" geldt
  enkel voor **grenswaarden-varianten** van een regel (bv. −1, −5, 0, 1 als
  aparte waarden): manueel volstaat één representatieve waarde per AC.
  Reden: consistentie met de cases van iteratie 1–2 (TC-4, TC-26 … TC-36).
- 2026-12-07 — *[Vervangen 2026-12-07, zie onderaan]* **Testiny vervalt; manuele cases en runs worden Markdown in
  `docs/manual-tests/`** (mappen per domein, één bestand per case, één per
  run). Reden: de gratis proefversie van Testiny is afgelopen, de connector
  werkt niet meer en een export was niet meer mogelijk. Cases in de repo
  zijn geversioneerd naast de code en hangen niet af van een extern tool.
  De Testiny-cases (TC-1 … TC-46+, runs TR-1/TR-2) zijn verloren; ze worden
  van nul heropgebouwd uit de AC, met nieuwe nummering vanaf TC-001. Oude
  TC-nummers hierboven zijn historisch. Alle regels over inhoud en opbouw
  van manuele cases blijven gelden.
- 2026-12-07 — **Manueel testen = korte testscenario's per iteratie** in
  `docs/iteration-N-plan.md` (Nederlands, één tot drie zinnen, tabel met
  resultaat ☐/✅/❌). Geen uitgeschreven testcases, geen testmanagementtool,
  geen `docs/manual-tests/`. De tester bepaalt zelf de invoer in de CLI en de
  SQL-controle. Reden: zonder testmanagementtool is uitgeschreven
  documentatie overbodig en maakt ze het testen complexer; de student is
  tester van beroep en heeft geen stap-voor-stap-cases nodig. Vervangt de
  regels over Testiny, de Markdown-cases, `MAX + 1`-herhaalbaarheid, "elke
  AC een eigen manuele case" en "per ticket uitvoeren". De scenario's
  worden alle samen uitgevoerd op het einde van de iteratie. Start bij
  iteratie 3.
- 2026-12-14 — **Alleen nog unit-tests** (domain + service met Mockito) en
  de manuele scenario's per iteratie. Integratietests (`storage/`, incl.
  `TestDatabase`) en UI-tests met gemockte service zijn **verwijderd**; er
  komen geen nieuwe bij. Per ticket: korte lijst unit-tests → schrijven →
  draaien → committen, zonder coverage-matrix of Jira-comment. Wat alleen de
  database kan bewijzen (SQL, transacties/rollback) gaat in een scenario met
  SQL-controle. Reden: dit project dient om te leren programmeren; voor een
  CLI-app leveren integratie- en UI-tests te weinig op voor het onderhoud.
  Bij een volgend project met echte UI/API worden integratie-, API- en
  E2E-tests wél belangrijk. Vervangt de doelen "pipeline met
  integratietests" en "UI-tests blijven automatisch" (2026-11-02).
