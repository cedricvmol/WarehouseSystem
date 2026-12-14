# KAN-100 – PickingStrategy: notities uit de chat (2026-12-14)

## Waarom het Strategy pattern?
Bij "ship sales order" moet je kiezen uit welke bins je een product haalt. Er
zijn meerdere redelijke regels (grootste eerst, kleinste eerst). Met een
`if`/`switch` in de service:
- kent de service de details van elke regel en groeit de methode met elke regel
- kan je de regel niet los testen zonder DB en transacties

Het Strategy pattern haalt het **"hoe kies ik"** uit de service en stopt het in
uitwisselbare objecten achter één interface.

## Structuur (voorbeeld buiten het project)
```java
// 1. Het contract
public interface DiscountStrategy {
    double apply(double price);
}

// 2. Implementaties: elk één regel, puur rekenwerk
public class NoDiscount implements DiscountStrategy {
    public double apply(double price) { return price; }
}
public class BlackFridayDiscount implements DiscountStrategy {
    public double apply(double price) { return price * 0.7; }
}

// 3. De gebruiker kent alleen het interface en krijgt de strategie via de constructor
public class Checkout {
    private final DiscountStrategy discount;
    public Checkout(DiscountStrategy discount) { this.discount = discount; }
    public double total(double price) { return discount.apply(price); }
}

// 4. Wie het object maakt, kiest de strategie
Checkout checkout = new Checkout(new BlackFridayDiscount());
```

## Ontwerpbeslissingen
- **Plaats:** package `domain`. Het is een bedrijfsregel die alleen met
  domeinobjecten werkt (`StockItem`), zonder JDBC, DAO, service of output.
  `domain` importeert nooit iets uit `service`, `storage` of `ui`.
- **Input:** `List<StockItem> stockItems` (waar het product ligt en hoeveel) +
  `int quantityNeeded`. Geen `orderId`: de strategie mag niets uit de DB halen.
- **Output:** `Map<Integer, Integer>`: bin-ID → hoeveelheid die je eruit haalt.
  Bin-ID als sleutel en niet het `Bin`-object, omdat `Bin` geen
  `equals`/`hashCode` heeft (bekijken we later).
- **Te weinig stock:** dat is de verantwoordelijkheid van de **service**. Die
  haalt de stock op (`stockItemDao.findByProduct(productId)`), telt het totaal
  en gooit een fout als het niet volstaat. Pas daarna roept ze de strategie
  aan. De strategie mag ervan uitgaan dat er genoeg is.

Het interface (klaar):
```java
Map<Integer,Integer> pick(List<StockItem> stockItems, int quantityNeeded);
```

## Algoritme `LargestQuantityFirstStrategy`
1. ~~Bins zoeken~~: dat doet de service al, de lijst komt binnen
2. **Sorteren**: grootste hoeveelheid eerst
3. **Per stock item** in die volgorde:
   - neem zoveel als je nodig hebt, maar niet meer dan er ligt
   - noteer in de `Map`: bin-ID → genomen hoeveelheid
   - trek dat af van wat je nog nodig hebt
4. **Stop** zodra je niets meer nodig hebt
5. Geef de `Map` terug

### Voorbeeld: A = 8, B = 3, C = 20, nodig = 25
Na sorteren: C (20), A (8), B (3).

| Stap | Bin | Ligt er | Nog nodig | Neem | Nog nodig daarna |
|---|---|---|---|---|---|
| 1 | C | 20 | 25 | 20 | 5 |
| 2 | A | 8 | 5 | **5** (niet 8!) | 0 → stop |
| – | B | 3 | – | – | niet bezocht |

Resultaat: `{C → 20, A → 5}`.

"Neem" = het **kleinste** van twee getallen (wat er ligt, wat je nog nodig
hebt). Java heeft daar een methode voor in de `Math`-klasse.

### Van stappen naar Java
| Stap | Wat je al kent |
|---|---|
| Sorteren op hoeveelheid | `sorted(Comparator.comparing(...))` uit LibrarySystem |
| Grootste eerst | Nieuw: `Comparator` heeft `.reversed()` om de volgorde om te keren |
| Per item | `for`-loop over de gesorteerde lijst |
| Map vullen | `HashMap` en `put` |
| Stoppen | `break`, of de voorwaarde in je loop |

## Volgende stap
**Stap 2, het sorteren:** maak een gesorteerde lijst van `stockItems`,
grootste eerst.

Daarna: rest van het algoritme → `SmallestQuantityFirstStrategy` → unit tests →
injecteren via de constructor van `WarehouseService` (de keuze gebeurt in
`WarehouseApp`).
