// ===================================================================
// Web Shop - initial data for MongoDB (mongosh script)
//
// Usage:
//   mongosh "mongodb://localhost:27017/webshop?replicaSet=rs0" mongodb/seed.js
//
// The same data is created automatically on first start when app.seed.enabled=true
// and the database is empty - use either this script or the automatic seed.
//
// NOTE: passwords below are PLAIN TEXT and work only with
//       app.security.password-encoding=plain (development / test mode).
// ===================================================================

const now = new Date();

if (db.users.countDocuments() === 0) {
  db.users.insertMany([
    { firstName: "Admin", lastName: "Administrator", username: "admin", password: "admin123",
      role: "ADMIN", enabled: true, createdAt: now },
    { firstName: "Petar", lastName: "Petrović", username: "kupac", password: "kupac123",
      role: "CUSTOMER", enabled: true, createdAt: now }
  ]);
  print("Created users: admin / admin123 (ADMIN), kupac / kupac123 (CUSTOMER)");
} else {
  print("Users already exist - skipped.");
}

if (db.categories.countDocuments() === 0) {
  const categories = {
    ELE: { name: "Elektronika", description: "Slušalice, pametni satovi i računarska oprema.", image: "/images/categories/electronics.svg" },
    KNJ: { name: "Knjige", description: "Klasici domaće književnosti i priručnici.", image: "/images/categories/books.svg" },
    KUC: { name: "Kuća i bašta", description: "Sve što čini dom prijatnijim.", image: "/images/categories/home.svg" },
    SPO: { name: "Sport", description: "Oprema za trening i rekreaciju.", image: "/images/categories/sport.svg" }
  };

  const categoryIds = {};
  for (const [code, category] of Object.entries(categories)) {
    categoryIds[code] = db.categories.insertOne({
      code: code, name: category.name, description: category.description,
      active: true, createdAt: now, updatedAt: now
    }).insertedId;
  }

  // [code, name, description, price, stock, featured]
  const products = [
    ["ELE-001", "Bežične slušalice Aurora", "Bluetooth slušalice sa aktivnim poništavanjem buke i baterijom do 30 sati.", "7990.00", 25, true],
    ["ELE-002", "Pametni sat Puls 2", "Praćenje pulsa, sna i treninga, vodootporan do 50 metara.", "14990.00", 12, true],
    ["ELE-003", "Mehanička tastatura Škljoc", "Kompaktna mehanička tastatura sa pozadinskim osvetljenjem i srpskim rasporedom.", "9490.00", 8, false],
    ["KNJ-001", "Na Drini ćuprija", "Roman Ive Andrića, tvrdi povez.", "1199.00", 40, true],
    ["KNJ-002", "Derviš i smrt", "Roman Meše Selimovića, džepno izdanje.", "1099.00", 30, false],
    ["KNJ-003", "Rečnik srpskog jezika", "Jednotomni rečnik sa više od 85.000 odrednica.", "4500.00", 5, false],
    ["KUC-001", "Bakarna džezva", "Ručno kovana džezva za četiri šoljice kafe.", "1890.00", 50, true],
    ["KUC-002", "Set šolja Šumadija", "Šest keramičkih šolja sa tradicionalnim motivima.", "2450.00", 18, false],
    ["KUC-003", "Baštenske makaze", "Makaze za orezivanje sa čeličnim sečivom i ergonomskom drškom.", "1350.00", 0, false],
    ["SPO-001", "Fudbalska lopta Đerdap", "Lopta veličine 5 za travnate i veštačke terene.", "3290.00", 22, false],
    ["SPO-002", "Prostirka za jogu", "Neklizajuća prostirka debljine 6 mm sa trakom za nošenje.", "2190.00", 35, true],
    ["SPO-003", "Čelična flašica 0,75 l", "Termo flašica koja održava temperaturu pića do 12 sati.", "1490.00", 60, false]
  ];

  db.products.insertMany(products.map(([code, name, description, price, stock, featured]) => {
    const categoryCode = code.substring(0, 3);
    return {
      code: code,
      name: name,
      description: description,
      image: categories[categoryCode].image,
      price: NumberDecimal(price),          // Decimal128, never double
      stockQuantity: NumberInt(stock),      // Int32
      categoryId: categoryIds[categoryCode],
      active: true,
      featured: featured,
      createdAt: now,
      updatedAt: now,
      version: NumberLong(0)
    };
  }));
  print("Created 4 categories and 12 products.");
} else {
  print("Categories already exist - skipped.");
}
