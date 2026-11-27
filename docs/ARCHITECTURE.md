# Arhitektura aplikacije (MongoDB)

## 1. Pregled

Monolitna SSR web aplikacija sa slojevitom arhitekturom. Organizacija je ista kao kod klasične
aplikacije sa relacionom bazom; razlikuje se samo sloj podataka (dokumenti umesto entiteta,
Spring Data MongoDB umesto Hibernate ORM-a).

```mermaid
flowchart LR
    B[Browser] -->|HTTP| S[Spring Security filter chain]
    S --> C[Controller<br/>Spring MVC]
    C --> SV[Service<br/>poslovna logika, transakcije]
    SV --> R[Repository<br/>Spring Data MongoDB + MongoTemplate]
    R --> DB[(MongoDB<br/>replica set)]
    C -->|model: DTO| T[Thymeleaf šabloni]
    T -->|HTML| B
    SV <--> M[Mapper<br/>Document ⇄ DTO]
```

Pravila između slojeva:

- **Controller** radi samo sa servisima i DTO objektima.
- **Service** sadrži poslovnu logiku. `@Transactional` imaju samo operacije koje menjaju više
  dokumenata (kreiranje i otkazivanje porudžbine, brisanje proizvoda); izmena jednog dokumenta je
  u MongoDB-u već atomska.
- **Dokumenti ne izlaze iz servisnog sloja** – šabloni dobijaju DTO objekte.
- Poslovne greške su izuzeci sa ključem poruke (`BusinessException`), pa tekst ostaje u
  `messages.properties`.

## 2. Struktura Maven projekta

```
webshop-mongo/
├── pom.xml
├── README.md
├── docker-compose.yml               # MongoDB replica set (jedan član) za razvoj
├── mongodb/
│   ├── seed.js                      # početni podaci (mongosh)
│   └── indexes.js                   # indeksi – ručna alternativa automatskom kreiranju
├── docs/
│   ├── ARCHITECTURE.md
│   └── MONGODB_REPLICA_SET.md
└── src/
    ├── main/
    │   ├── java/com/example/webshop/
    │   │   ├── WebshopApplication.java
    │   │   ├── config/              # MongoConfig (transakcije, auditing), MongoSchemaInitializer (validatori),
    │   │   │                        # SecurityConfig, WebConfig, ValidationConfig, DataInitializer, Messages
    │   │   ├── controller/          # javni deo, korpa, checkout, porudžbine, profil
    │   │   │   └── admin/           # administrativni kontroleri
    │   │   ├── document/            # MongoDB dokumenti (@Document) i ugnježdeni dokumenti
    │   │   ├── dto/                 # DTO i form objekti
    │   │   ├── enums/               # Role, OrderStatus
    │   │   ├── exception/           # izuzeci + GlobalExceptionHandler
    │   │   ├── mapper/              # Document ⇄ DTO
    │   │   ├── repository/          # MongoRepository interfejsi + *Custom/*Impl (MongoTemplate)
    │   │   ├── security/            # UserDetails / UserDetailsService
    │   │   ├── service/             # poslovna logika
    │   │   └── util/                # Ids (String ⇄ ObjectId)
    │   └── resources/
    │       ├── application.properties, application-prod.properties
    │       ├── messages.properties  # tekstovi interfejsa (srpski, latinica)
    │       ├── static/{css,js,images}/
    │       └── templates/           # index, products, product-detail,
    │                                # fragments/, auth/, cart/, order/, user/, admin/, error/
    └── test/
        ├── java/com/example/webshop/   # Testcontainers konfiguracija + testovi
        └── resources/application.properties
```

## 3. Dokumentni model

```mermaid
erDiagram
    CATEGORIES ||--o{ PRODUCTS : "categoryId (referenca)"
    USERS ||--o| CARTS : "userId (referenca, unique)"
    USERS ||--o{ ORDERS : "userId (referenca)"
    CARTS ||--o{ CART_ITEM : "items[] (ugnježdeno)"
    ORDERS ||--|{ ORDER_ITEM : "items[] (ugnježdeno)"
    PRODUCTS ||--o{ CART_ITEM : "productId (referenca)"
    PRODUCTS ||--o{ ORDER_ITEM : "productId + kopija podataka"

    CATEGORIES {
        ObjectId _id PK
        string code UK
        string name
        string description
        bool active
        date createdAt
        date updatedAt
    }
    PRODUCTS {
        ObjectId _id PK
        string code UK
        string name
        string description
        string image
        Decimal128 price
        int stockQuantity "validator: >= 0"
        ObjectId categoryId
        bool active
        bool featured
        date createdAt
        date updatedAt
        long version "optimističko zaključavanje"
    }
    USERS {
        ObjectId _id PK
        string firstName
        string lastName
        string username UK
        string password
        string role "ADMIN | CUSTOMER"
        bool enabled
        date createdAt
    }
    CARTS {
        ObjectId _id PK
        ObjectId userId UK
        array items "CartItem[], najviše 100"
        date createdAt
        date updatedAt
        long version
    }
    CART_ITEM {
        ObjectId productId
        int quantity ">= 1"
        Decimal128 unitPrice
    }
    ORDERS {
        ObjectId _id PK
        string orderNumber UK
        ObjectId userId
        array items "OrderItem[]"
        Decimal128 totalAmount
        string status
        date createdAt
        date updatedAt
    }
    ORDER_ITEM {
        ObjectId productId
        string productCode "istorijski podatak"
        string productName "istorijski podatak"
        int quantity
        Decimal128 unitPrice "istorijski podatak"
        Decimal128 totalPrice
    }
```

Primer dokumenta porudžbine:

```json
{
  "_id": ObjectId("665f1c2e9b1d4a3f5c7e8a10"),
  "orderNumber": "ORD-20261112-K7M2QX",
  "userId": ObjectId("665f1b0a9b1d4a3f5c7e8a01"),
  "items": [
    {
      "productId": ObjectId("665f1b5c9b1d4a3f5c7e8a05"),
      "productCode": "KNJ-001",
      "productName": "Na Drini ćuprija",
      "quantity": 2,
      "unitPrice": NumberDecimal("1199.00"),
      "totalPrice": NumberDecimal("2398.00")
    }
  ],
  "totalAmount": NumberDecimal("2398.00"),
  "status": "PENDING",
  "createdAt": ISODate("2026-11-12T08:42:00Z"),
  "updatedAt": ISODate("2026-11-12T08:42:00Z")
}
```

## 4. Relacije između dokumenata

| Veza | Način | Zašto |
|---|---|---|
| Product → Category | referenca `categoryId` (ObjectId) | kategorija se menja nezavisno; nazivi kategorija za celu stranu kataloga učitavaju se jednim upitom |
| Cart → User | referenca `userId` + jedinstveni indeks | tačno jedna korpa po korisniku; korpa se uvek traži po vlasniku |
| Cart → CartItem | **ugnježdeni dokumenti** (`items[]`) | stavke nemaju smisla van korpe; svaka izmena korpe je jedan atomski upis |
| CartItem → Product | referenca `productId` | u korpi se prikazuju aktuelni naziv, slika i stanje proizvoda |
| Order → User | referenca `userId` | istorija porudžbina po korisniku (indeks `userId, createdAt`) |
| Order → OrderItem | **ugnježdeni dokumenti** (`items[]`) | porudžbina se čita i upisuje kao celina |
| OrderItem → Product | `productId` + kopija šifre, naziva i cene | porudžbina ostaje ispravna i kada se proizvod izmeni, deaktivira ili obriše |

`@DBRef` se ne koristi: svaka `@DBRef` veza se razrešava posebnim upitom po dokumentu (N+1), a
ovde su sve veze jednostavne reference po `ObjectId` polju koje servis učitava grupno
(`findAllById`).

## 5. Indeksi i validacija

| Kolekcija | Indeks | Namena |
|---|---|---|
| `categories` | `code` (unique) | jedinstvena šifra |
| `products` | `code` (unique) | jedinstvena šifra, pretraga po šifri |
| `products` | `name` | sortiranje i pretraga po nazivu |
| `products` | `categoryId` | broj proizvoda po kategoriji |
| `products` | `active, categoryId, name` | javni katalog: filter + sortiranje |
| `products` | `active, featured` | izdvojeni proizvodi |
| `users` | `username` (unique) | prijava, jedinstveno korisničko ime |
| `carts` | `userId` (unique) | jedna korpa po korisniku |
| `carts` | `items.productId` | uklanjanje obrisanog proizvoda iz korpi |
| `orders` | `orderNumber` (unique) | jedinstven broj porudžbine |
| `orders` | `createdAt`; `userId, createdAt`; `status, createdAt` | liste porudžbina |

Indeksi su definisani anotacijama (`@Indexed`, `@CompoundIndex`) i kreiraju se pri startu
(`spring.data.mongodb.auto-index-creation=true`).

`MongoSchemaInitializer` pri startu postavlja **JSON Schema validatore** (`collMod`): obavezna
polja i tipovi, `stockQuantity >= 0`, `price >= 0`, `quantity >= 1`, dozvoljene vrednosti za
`role` i `status`, najviše 100 stavki u korpi.

Napomena o pretrazi: pretraga „sadrži tekst“ bez obzira na velika i mala slova koristi regularni
izraz, koji indeks može da iskoristi samo delimično. Za katalog ove veličine to je dovoljno; za
veliki katalog sledeći korak je tekstualni indeks ili Atlas Search.

## 6. Provera konzistentnosti modela – odluke

1. **`products.featured`** – dodato polje. Specifikacija traži „izdvojene proizvode“, a model
   nije imao podatak po kome bi se birali.
2. **`version` na `products` i `carts`** – dodato zbog optimističkog zaključavanja (tačka 15
   specifikacije).
3. **Stavka korpe nema sopstveni ID** – identifikuje je `productId`, jer proizvod u korpi može
   postojati samo jednom.
4. **Korpa se kreira pri prvom dodavanju proizvoda**, ne pri registraciji. Jedinstveni indeks nad
   `userId` garantuje jednu korpu po korisniku, a registracija ostaje upis jednog dokumenta.
5. **Korisničko ime se čuva malim slovima**, pa `Admin` i `admin` ne mogu biti dva naloga.
6. **Kategorija sa proizvodima** ne može da se obriše, samo deaktivira. Proizvodi neaktivne
   kategorije nisu vidljivi u javnom delu.
7. **Veličina dokumenta (16 MB):** nizovi `items` su ograničeni (100 stavki), slike su na disku.

## 7. Glavne funkcionalnosti

| Celina | Funkcionalnosti |
|---|---|
| Javni deo | početna (kategorije, izdvojeni i najnoviji proizvodi), katalog sa karticama, filter po kategoriji, pretraga po nazivu i šifri, paginacija, detalji proizvoda |
| Nalog | registracija (uvek CUSTOMER), prijava/odjava, profil, izmena podataka, promena lozinke |
| Korpa | dodavanje, izmena količine, uklanjanje, iznosi po stavci i ukupno, provera zaliha, broj artikala u navigaciji |
| Kupovina | pregled porudžbine uz ponovnu proveru cena i zaliha, potvrda, stranica sa potvrdom |
| Porudžbine | istorija i detalji sopstvenih porudžbina |
| Administracija | dashboard; proizvodi (CRUD, slike, cene, zalihe, aktivacija); kategorije; korisnici (uloge, aktivacija, zaštita poslednjeg ADMIN-a); porudžbine (pretraga, filteri, promena statusa) |

## 8. Tok kreiranja porudžbine

```mermaid
sequenceDiagram
    actor K as Kupac
    participant CC as CheckoutController
    participant CS as CartService
    participant CH as CheckoutService
    participant OS as OrderService
    participant DB as MongoDB

    K->>CC: GET /checkout
    CC->>CS: refreshForCheckout(userId)
    CS->>DB: korpa + aktuelne cene i zalihe
    CS-->>CC: osvežena korpa + obaveštenja o promenama
    CC-->>K: pregled porudžbine
    K->>CC: POST /checkout/confirm
    CC->>CH: confirmOrder(userId)
    CH->>OS: placeOrder(userId)
    rect rgb(235, 242, 250)
        note over OS,DB: jedna MongoDB transakcija
        OS->>DB: učitaj korpu i proizvode
        OS->>OS: provera aktivnosti i cena
        OS->>DB: updateOne(stockQuantity >= n, $inc -n) za svaku stavku
        OS->>DB: insert orders (sa items[])
        OS->>DB: update carts (items = [])
    end
    OS-->>CH: porudžbina
    note over CH: prolazna greška (write conflict) → ponovi transakciju
    CH-->>CC: porudžbina
    CC-->>K: redirect → /orders/{id}/confirmation (PRG)
```

Ako bilo koja provera ne prođe (nema dovoljno zaliha, cena se promenila nakon pregleda, proizvod
je deaktiviran), baca se izuzetak, transakcija se poništava i kupac se vraća na pregled
porudžbine sa objašnjenjem.

Statusi: `PENDING → CONFIRMED → PROCESSING → SHIPPED → COMPLETED`, uz mogućnost `CANCELLED`.
`COMPLETED` i `CANCELLED` su konačni; otkazivanje vraća količine na stanje (ista transakcija).

## 9. Pravila pristupa

| Putanja | Pristup |
|---|---|
| `/`, `/products/**`, `/login`, `/register`, statički resursi | svi |
| `/cart/**`, `/checkout/**`, `/orders/**`, `/profile/**` | prijavljeni korisnici (samo sopstveni podaci) |
| `/admin/**` | samo `ROLE_ADMIN` (URL pravilo + `@PreAuthorize` na kontrolerima) |
