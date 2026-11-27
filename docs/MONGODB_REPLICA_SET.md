# MongoDB replica set – uputstvo

Aplikacija koristi MongoDB transakcije nad više dokumenata, a one rade samo kada je MongoDB
pokrenut kao **replica set** (ili sharded cluster). Za razvoj je dovoljan replica set sa
**jednim članom**.

## 1. Docker Compose (preporučeno za razvoj)

U korenu projekta:

```bash
docker compose up -d
docker compose ps          # sačekajte status "healthy"
```

`docker-compose.yml` pokreće `mongod --replSet rs0`, a provera stanja (healthcheck) pri prvom
pokretanju izvršava `rs.initiate(...)`. Podaci ostaju sačuvani u Docker volumenu.

Provera iz komandne linije:

```bash
docker exec -it webshop-mongo mongosh --quiet --eval "rs.status().members.map(m => m.stateStr)"
# očekivano: [ 'PRIMARY' ]
```

Zaustavljanje: `docker compose down` (dodajte `-v` da obrišete i podatke).

## 2. Jedna Docker komanda (bez Compose-a)

```bash
docker run -d --name webshop-mongo -p 27017:27017 mongo:8.0 --replSet rs0 --bind_ip_all

docker exec -it webshop-mongo mongosh --eval \
  "rs.initiate({_id: 'rs0', members: [{_id: 0, host: 'localhost:27017'}]})"
```

## 3. Lokalno instaliran MongoDB

1. Zaustavite postojeći `mongod` servis.
2. Uključite replikaciju u konfiguraciji (`mongod.conf`; na Linux-u obično `/etc/mongod.conf`,
   na Windows-u `C:\Program Files\MongoDB\Server\<verzija>\bin\mongod.cfg`):

   ```yaml
   replication:
     replSetName: rs0
   ```

   ili pokrenite proces ručno:

   ```bash
   mongod --replSet rs0 --dbpath /putanja/do/podataka --bind_ip localhost --port 27017
   ```

3. Pokrenite servis i **jednom** inicijalizujte replica set:

   ```bash
   mongosh --eval "rs.initiate({_id: 'rs0', members: [{_id: 0, host: 'localhost:27017'}]})"
   ```

4. Proverite stanje:

   ```bash
   mongosh --eval "rs.status().ok"      # 1
   ```

Posle toga prompt u `mongosh`-u prikazuje `rs0 [direct: primary]`.

## 4. Connection URI

```properties
spring.data.mongodb.uri=mongodb://localhost:27017/webshop?replicaSet=rs0
```

Ime u parametru `replicaSet` mora biti isto kao ime zadato pri pokretanju (`rs0`), a adresa
člana u `rs.initiate` (`localhost:27017`) mora biti dostupna sa mašine na kojoj radi aplikacija.

## 5. Produkcija

- Koristite replica set sa najmanje tri člana (ili MongoDB Atlas, gde je svaki klaster replica
  set – tada je URI oblika `mongodb+srv://...`).
- Uključite autentifikaciju i kreirajte korisnika aplikacije:

  ```javascript
  use admin
  db.createUser({
    user: "webshop",
    pwd: passwordPrompt(),
    roles: [{ role: "readWrite", db: "webshop" }, { role: "dbAdmin", db: "webshop" }]
  })
  ```

  Uloga `dbAdmin` je potrebna za kreiranje indeksa i postavljanje validatora (`collMod`). Ako je
  ne dodelite, isključite `spring.data.mongodb.auto-index-creation` i
  `app.mongodb.schema-validation`, a indekse kreirajte skriptom `mongodb/indexes.js`.
- Pokrenite aplikaciju sa profilom `prod` (vidi `README.md`).

## 6. Šta ako ipak koristim standalone instancu?

Aplikacija će se pokrenuti i ispisati upozorenje u log. Pregled kataloga, prijava, registracija
i korpa rade, ali **potvrda porudžbine, otkazivanje porudžbine i brisanje proizvoda neće raditi**
– MongoDB vraća grešku nalik na:

```
Transaction numbers are only allowed on a replica set member or mongos
```

Rešenje je pokretanje baze kao replica set (koraci iznad).
