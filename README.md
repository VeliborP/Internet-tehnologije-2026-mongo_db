# Prodavnica – Web Shop (Spring Boot + Thymeleaf + MongoDB)

Klasična server-side rendered (SSR) web prodavnica: katalog proizvoda, korpa, kreiranje
porudžbina, korisnički nalozi i administrativni deo. Podaci se čuvaju u MongoDB bazi preko
Spring Data MongoDB (bez Hibernate ORM-a).

- **Izvorni kod:** engleski jezik (klase, metode, paketi, kolekcije, polja, komentari)
- **Korisnički interfejs:** srpski jezik, latinica (`messages.properties`, UTF-8)

Arhitektura, struktura projekta, dokumentni model i pregled funkcionalnosti:
[`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).
Uputstvo za replica set: [`docs/MONGODB_REPLICA_SET.md`](docs/MONGODB_REPLICA_SET.md).

## Tehnologije

| Oblast | Tehnologija |
|---|---|
| Jezik | Java 21 |
| Framework | Spring Boot 3.5 (Spring MVC, Spring Data MongoDB, Spring Security, Bean Validation) |
| Prikaz | Thymeleaf + Bootstrap 5 (CDN), HTML5, CSS3 |
| Baza | MongoDB 7/8 kao **replica set** |
| Testovi | JUnit 5, MockMvc, Testcontainers (MongoDB u Docker-u) |
| Build | Maven |

## Preduslovi

- JDK 21 i Maven 3.9+
- MongoDB 7.0 ili noviji, pokrenut kao replica set (ili Docker)
- Docker – potreban za testove (Testcontainers) i za najbrže podizanje baze
- Pristup internetu u browseru (Bootstrap i ikonice se učitavaju sa CDN-a)

## ⚠️ MongoDB mora da radi kao replica set

Kreiranje porudžbine (upis porudžbine + smanjenje zaliha + pražnjenje korpe) izvršava se u
**jednoj MongoDB transakciji** (`MongoTransactionManager` + `@Transactional`). MongoDB podržava
transakcije nad više dokumenata samo na **replica set** ili **sharded cluster** konfiguraciji.

Na običnoj (standalone) instanci:

- katalog, prijava, registracija i korpa rade normalno,
- **potvrda porudžbine, otkazivanje porudžbine i brisanje proizvoda ne rade** (MongoDB odbija
  transakciju), a aplikacija pri startu ispisuje jasno upozorenje u log.

Za razvoj je dovoljan replica set sa jednim članom – `docker-compose.yml` ga podiže automatski.

## Pokretanje

### 1. Baza podataka

**Varijanta A – Docker (preporučeno):**

```bash
docker compose up -d
```

Pokreće MongoDB 8 na `localhost:27017` kao replica set `rs0` sa jednim članom (replica set se
inicijalizuje sam, pri prvoj proveri stanja kontejnera). Provera:

```bash
docker compose ps        # STATUS treba da postane "healthy"
```

**Varijanta B – lokalno instaliran MongoDB:** vidi
[`docs/MONGODB_REPLICA_SET.md`](docs/MONGODB_REPLICA_SET.md).

### 2. Konfiguracija konekcije

Podrazumevana konekcija (`src/main/resources/application.properties`):

```properties
spring.data.mongodb.uri=mongodb://localhost:27017/webshop?replicaSet=rs0&maxPoolSize=20&...
```

Naziv baze je `webshop`. Ceo URI može da se zameni promenljivom okruženja:

```bash
export MONGODB_URI="mongodb://localhost:27017/webshop?replicaSet=rs0"
```

Za produkciju postoji profil `prod` (`application-prod.properties`) koji URI sastavlja iz
zasebnih vrednosti – korisničko ime, lozinka, baza za autentifikaciju, replica set:

```bash
export MONGODB_HOSTS="mongo1:27017,mongo2:27017,mongo3:27017"
export MONGODB_USERNAME=webshop
export MONGODB_PASSWORD='tajna-lozinka'
export MONGODB_AUTH_DB=admin
java -jar target/webshop-mongo-1.0.0.jar --spring.profiles.active=prod
```

### 3. Start aplikacije

```bash
mvn spring-boot:run
```

ili

```bash
mvn clean package -DskipTests
java -jar target/webshop-mongo-1.0.0.jar
```

Aplikacija je dostupna na <http://localhost:8080>.

Pri startu aplikacija sama:

1. kreira indekse (jedinstveni: šifra proizvoda, šifra kategorije, korisničko ime, broj
   porudžbine, `userId` korpe; plus indeksi za katalog i porudžbine),
2. postavlja JSON Schema validatore na kolekcije (npr. `stockQuantity >= 0`),
3. unosi početne podatke ako je baza prazna.

### 4. Početni podaci i nalozi

Kada je baza prazna i `app.seed.enabled=true`, kreiraju se početni nalozi, 4 kategorije i
12 proizvoda. Isti podaci postoje i kao `mongosh` skripta za ručni unos:

```bash
mongosh "mongodb://localhost:27017/webshop?replicaSet=rs0" mongodb/seed.js
```

| Uloga | Korisničko ime | Lozinka |
|---|---|---|
| ADMIN | `admin` | `admin123` |
| CUSTOMER | `kupac` | `kupac123` |

Administracija: <http://localhost:8080/admin>

## Lozinke: razvojni i produkcioni režim

Prema zahtevu zadatka, u razvojnom/test okruženju lozinke se čuvaju **kao običan tekst** u
dokumentu korisnika:

```properties
app.security.password-encoding=plain
```

Za produkciju je predviđen BCrypt (profil `prod` ga već uključuje):

```properties
app.security.password-encoding=bcrypt
```

- Režim se bira pre prvog pokretanja. Nalozi sačuvani u jednom režimu ne mogu da se prijave u
  drugom dok im se lozinka ponovo ne postavi.
- `mongodb/seed.js` sadrži lozinke u običnom tekstu i važi samo za `plain` režim.
- Promenite početne lozinke pre bilo kakve javne upotrebe.

## Važnija podešavanja

| Ključ | Značenje |
|---|---|
| `spring.data.mongodb.uri` | connection URI: hostovi, baza, `replicaSet`, `authSource`, connection pool (`maxPoolSize`, `minPoolSize`, `maxIdleTimeMS`), timeout-i |
| `spring.data.mongodb.auto-index-creation` | automatsko kreiranje indeksa iz anotacija (`mongodb/indexes.js` je ručna alternativa) |
| `app.mongodb.schema-validation` | postavljanje JSON Schema validatora pri startu |
| `spring.servlet.multipart.max-file-size` | najveća veličina slike (2 MB) |
| `app.upload.dir` | direktorijum za otpremljene slike (podrazumevano `uploads/`) |
| `app.security.password-encoding` | `plain` ili `bcrypt` |
| `app.seed.enabled` | automatski unos početnih podataka |

Transakcije su podešene u `MongoConfig` (`MongoTransactionManager`, read concern `snapshot`,
write concern `majority`).

## Testovi

```bash
mvn test
```

**Potreban je pokrenut Docker**: Testcontainers podiže pravi MongoDB (replica set sa jednim
članom), pa se transakcije i rollback testiraju stvarno, a ne nad lažnom bazom.

| Test | Šta pokriva |
|---|---|
| `ProductRepositoryTest` | repozitorijum: pretraga, paginacija, jedinstveni indeks, atomsko smanjenje zaliha (i pod konkurentnim pristupom), optimističko zaključavanje |
| `CartServiceTest` | dodavanje/uklanjanje iz korpe, uvećanje količine, provera zaliha, izolacija korpi |
| `OrderServiceTest` | kreiranje porudžbine, **rollback transakcije**, istorijski podaci, otkazivanje, admin pretraga |
| `UserServiceTest` | registracija (uvek CUSTOMER), jedinstveno korisničko ime, zaštita poslednjeg ADMIN-a |
| `FileStorageServiceTest` | bezbedan upload slika |
| `SecurityAccessTest` | autentifikacija, autorizacija po ulogama, CSRF |
| `ShopFlowControllerTest` | kontroleri: katalog, korpa, checkout, pristup tuđim porudžbinama, registracija |

## Konzistentnost i konkurentni pristup

- **Zalihe:** smanjuju se jednom atomskom operacijom
  `updateOne({_id, active: true, stockQuantity: {$gte: n}}, {$inc: {stockQuantity: -n}})`.
  Uslov i izmena su jedna operacija, pa zaliha ne može postati negativna ni pri istovremenim
  kupovinama. Dodatno, validator kolekcije odbija `stockQuantity < 0`.
- **Porudžbina:** jedna transakcija; svaka greška poništava sve izmene. Ako dve kupovine u istom
  trenutku menjaju isti proizvod, MongoDB jednu prekida (write conflict) – `CheckoutService` tu
  transakciju automatski ponavlja (do 3 puta).
- **Korpa i proizvod:** optimističko zaključavanje (`@Version`). Administratorska izmena
  proizvoda otvorena pre prodaje ne može da pregazi novije stanje zaliha.
- **Cene:** nikada se ne primaju od klijenta – čitaju se iz baze pri dodavanju u korpu i ponovo
  pri potvrdi porudžbine. Čuvaju se kao `Decimal128`.
- **Ograničenje dokumenta od 16 MB:** korpa je ograničena na 100 različitih proizvoda, porudžbina
  nastaje iz korpe pa nasleđuje isto ograničenje, a slike se čuvaju na disku (u dokumentu je samo
  putanja).

## Bezbednost – kratak pregled

- Pravila pristupa su u `SecurityConfig` **i** na admin kontrolerima (`@PreAuthorize`).
- CSRF zaštita je uključena; Thymeleaf dodaje token u svaku POST formu.
- Korpa i porudžbine se uvek učitavaju po ID-u prijavljenog korisnika; tuđi resursi vraćaju 404.
- Tekst pretrage se prosleđuje bazi kao doslovan tekst (`Pattern.quote`), ne kao regularni izraz.
- Upload: tip fajla se utvrđuje iz sadržaja (JPG/PNG/GIF/WebP), ime je nasumično (UUID),
  veličina je ograničena.
- Poslednji aktivni ADMIN nalog ne može biti deaktiviran niti prebačen u CUSTOMER.

## Šta nije obuhvaćeno

Online plaćanje i integracija sa servisima za dostavu nisu deo ove faze (prema specifikaciji).
