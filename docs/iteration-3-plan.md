# Iteration 3 Plan – Fulfillment & Stock Movement

## Theme
Orders start to affect stock: receiving a purchase order adds stock, shipping a
sales order removes it. Stock can also be moved between bins and corrected
after a count. Plus the open bugs and stories carried over from Iteration 2.

First iteration in the new Jira structure: one Story per use case with
Given/When/Then acceptance criteria, Taak for technical work, label
`iteration-3`, parent epic KAN-66.

## Tickets

### New use cases
| Key | Story | Notes |
|---|---|---|
| KAN-96 | Receive purchase order | Whole order into **one** bin; full receipt only; PO → COMPLETED |
| KAN-97 | Ship sales order | Picks via `PickingStrategy`; insufficient stock → error, nothing changes; SO → COMPLETED |
| KAN-98 | Transfer stock between bins | Total stock of the product unchanged |
| KAN-99 | Adjust stock (inventory correction) | Only for an existing stock row; new quantity ≥ 0 |

### Technical tasks
| Key | Taak |
|---|---|
| KAN-100 | `PickingStrategy` interface + `LargestQuantityFirstStrategy` (default) and `SmallestQuantityFirstStrategy` |
| KAN-101 | Service-level transaction for receive / ship / transfer across DAOs |

### Carried over from Iteration 2
| Key | Type | Summary |
|---|---|---|
| KAN-87 | Story | Reject invalid order and stock input (D1, D2, D6, D7) |
| KAN-102 | Story | Reject invalid master data input (D3, D4, D5, D9) — split from KAN-87 |
| KAN-88 | Bug | Order line items can be modified after creation |
| KAN-89 | Bug | `null` line items → unhandled `NullPointerException` |
| KAN-94 | Bug | Foreign key violation shows generic "storage layer" error — **closed, not reproducible** (DAO `findById` already rejected unknown IDs) |
| KAN-95 | Story | List master data (products, suppliers, customers, bins) |

### Found during Iteration 3
| Key | Type | Summary |
|---|---|---|
| KAN-103 | Bug | Duplicate ID on add product/supplier/customer/bin shows generic "storage layer" error — split from KAN-94 |

## Open to-dos
- [x] **KAN-103 — manual test cases in Testiny** (done 2026-11-03, all
  passed; Testiny dropped 2026-12-07 — now covered by scenario S3-04 below).
  Automated service tests exist (`WarehouseServiceTest$DuplicateId`).
- [ ] **Duplicate stock row** — `[5] Add stock item` for an existing
  product + bin breaks `PRIMARY KEY(productId, binId)` → generic storage
  message. Decide the behaviour (error or add quantity) in KAN-99 / KAN-98.
- [x] **`Optional` inconsistency** — master data DAOs return `Optional` from
  `findById` (KAN-103); `PurchaseOrderDao`, `SalesOrderDao` and `Repository`
  still throw. Done in **KAN-105** (2026-12-14).

## Work in progress – KAN-100 (stand 2026-12-14)
- Done: `PickingStrategy` interface in `domain`:
  `Map<Integer,Integer> pick(List<StockItem> stockItems, int quantityNeeded)`
  — returns binId → quantity to take.
- Agreed: the **service** fetches the stock (`stockItemDao.findByProduct`) and
  checks there is enough in total *before* calling the strategy; the strategy
  may assume there is enough and only chooses.
- Started: `LargestQuantityFirstStrategy` — empty `pick` (returns `Map.of()`).
- Algorithm: sort largest first (`Comparator.comparing(...).reversed()`),
  loop: take `Math.min(available, stillNeeded)`, put binId → taken in the map,
  subtract, stop at 0, return the map.
  Example A=8, B=3, C=20, need 25 → `{C=20, A=5}`, B not visited.
- **Next step:** the sorting (sorted list of `stockItems`, largest first).
- After that: `SmallestQuantityFirstStrategy`, unit tests, then inject via the
  `WarehouseService` constructor (choice made in `WarehouseApp`).

## Decisions
- **One bin per receipt.** The user picks one bin; all line items go there.
- **Stock row at 0 is removed.** A `StockItem` means "product P lies in bin X";
  a product has no fixed location, so a row with quantity 0 has no meaning.
  Applies to ship, transfer and adjust.
- **Default picking strategy: largest quantity first** (fewest bins visited).
  `SmallestQuantityFirstStrategy` is the second implementation, to make the
  swap visible. Example: P in A = 8, B = 3, C = 20, need 10 →
  largest-first takes 10 from C; smallest-first takes 3 from B and 7 from A.
- **All-or-nothing** for receive, ship and transfer: stock and order status
  change together or not at all.

## Architecture
- **New concept — Strategy pattern (KAN-100):** `WarehouseService` depends on
  the `PickingStrategy` interface, injected via its constructor; `WarehouseApp`
  chooses the implementation. Strategies are pure logic: no JDBC, no output.
- **New — transaction across DAOs (KAN-101):** today each DAO method runs its
  own transaction. Receive / ship / transfer need one transaction in the
  service spanning `StockItemDao` and an order DAO. Prerequisite: all DAOs
  share one `Connection`. Open point: how the existing DAO-level transactions
  in the order DAOs behave inside a service transaction.
- `COMPLETED` gets its first real use (receive / ship).

## Suggested order
1. **KAN-89, KAN-88** — small domain/service fixes, warm-up
2. **KAN-95** — list master data (useful while testing everything after it)
3. **KAN-94** — clear message on FK violations
4. **KAN-87, KAN-102** — validation (tests already written by /qa as `@Disabled`)
5. **KAN-99** — adjust stock: simplest stock operation, introduces "remove row at 0"
6. **KAN-98** — transfer: two stock rows in one operation
7. **KAN-101** — service-level transaction, applied to transfer first
8. **KAN-96** — receive purchase order
9. **KAN-100** — picking strategy, unit-tested on its own
10. **KAN-97** — ship sales order, combines strategy + transaction
11. Test round: run all test scenarios below + review

## Testscenario's

Manueel uit te voeren via de CLI tegen `warehouse.db` (met de seed), alle samen
op het einde van de iteratie. Welke waarden je ingeeft en hoe je het in de DB
nakijkt, bepaal je zelf. Resultaat:
☐ nog niet · ✅ ok · ❌ fout (+ KAN-key van de bug).

| # | Scenario | Story | Resultaat |
|---|---|---|---|
| S3-01 | Toon de lijsten van producten, leveranciers, klanten en bins: elke lijst toont alle rijen uit de DB met de juiste kolommen; bij producten staat de naam van de leverancier. | KAN-95 | ☐ |
| S3-02 | Voeg masterdata toe met ongeldige invoer (bv. negatieve drempel, lege naam, e-mail zonder `@`, ID 0): je krijgt een duidelijke foutmelding, de app blijft draaien en er wordt niets opgeslagen. | KAN-102 | ☐ |
| S3-03 | Maak een order met een hoeveelheid 0, of voeg stock toe met een negatieve hoeveelheid: foutmelding, niets opgeslagen. Stock toevoegen met 0 mag wel. | KAN-87 | ☐ |
| S3-04 | Voeg een product, leverancier, klant of bin toe met een ID dat al bestaat: melding dat het ID al bestaat, het bestaande record blijft ongewijzigd. | KAN-103 | ☐ |
| S3-05 | Corrigeer de stock van een product in een bin naar een lagere en daarna een hogere hoeveelheid: de nieuwe hoeveelheid staat in de DB en "Check stock level" toont ze. | KAN-99 | ☐ |
| S3-06 | Corrigeer de stock naar 0: de stockrij van dat product in die bin verdwijnt. Corrigeren voor een product dat niet in die bin ligt, of naar een negatief getal, geeft een foutmelding en verandert niets. | KAN-99 | ☐ |
| S3-07 | Verplaats een deel van de stock naar een bin waar het product al ligt: de bron daalt, het doel stijgt, het totaal van het product blijft gelijk. | KAN-98 | ☐ |
| S3-08 | Verplaats stock naar een bin waar het product nog niet ligt, en verplaats daarna alles wat nog in de bron ligt: er komt een nieuwe stockrij in het doel, de rij in de bron verdwijnt. | KAN-98 | ☐ |
| S3-09 | Verplaats meer dan er in de bron ligt, of verplaats naar dezelfde bin: foutmelding, beide bins blijven ongewijzigd. | KAN-98 | ☐ |
| S3-10 | Ontvang een open inkooporder in een bin: de stock van elk product uit de order stijgt met de bestelde hoeveelheid (bestaande rij opgeteld, anders een nieuwe rij) en de order staat op COMPLETED. | KAN-96 | ☐ |
| S3-11 | Ontvang een geannuleerde of al ontvangen inkooporder, of ontvang in een bin die niet bestaat: foutmelding, stock en orderstatus blijven ongewijzigd. | KAN-96 | ☐ |
| S3-12 | Verzend een open verkooporder voor een product dat over meerdere bins verspreid ligt: de stock wordt eerst uit de bin met de grootste hoeveelheid genomen, een bin die op 0 komt verdwijnt en de order staat op COMPLETED. | KAN-97 | ☐ |
| S3-13 | Verzend een verkooporder waarvoor te weinig stock is: foutmelding met het product erin, geen enkele stock verandert en de order blijft OPEN. | KAN-97 | ☐ |

Alleen automatisch (geen scenario): lege lijsten (KAN-95), grenswaarden van
de validatieregels (KAN-87, KAN-102), all-or-nothing bij een fout halverwege
(KAN-101) en bugs die via de CLI niet bereikbaar zijn (KAN-88, KAN-89).

## Concepts Practiced
**New:** Strategy pattern; transactions spanning multiple DAOs.
**Reinforced:** interfaces and polymorphism, constructor injection, enums and
state transitions, JDBC transactions, throw-in-domain / catch-in-UI,
defensive copies (KAN-88), streams/sorting (`Comparator`) inside the strategies.
