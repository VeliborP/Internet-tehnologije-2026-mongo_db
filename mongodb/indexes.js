// ===================================================================
// Web Shop - MongoDB indexes (mongosh script)
//
// The application creates these indexes automatically on startup
// (spring.data.mongodb.auto-index-creation=true, annotations on the document classes).
// Use this script only if automatic index creation is turned off (e.g. in production,
// where indexes are managed by an operator):
//
//   mongosh "mongodb://localhost:27017/webshop?replicaSet=rs0" mongodb/indexes.js
// ===================================================================

// Unique constraints
db.categories.createIndex({ code: 1 }, { name: "uk_categories_code", unique: true });
db.products.createIndex({ code: 1 }, { name: "uk_products_code", unique: true });
db.users.createIndex({ username: 1 }, { name: "uk_users_username", unique: true });
db.carts.createIndex({ userId: 1 }, { name: "uk_carts_user", unique: true });
db.orders.createIndex({ orderNumber: 1 }, { name: "uk_orders_order_number", unique: true });

// Catalog: filtering by status and category, sorting by name, home page
db.products.createIndex({ name: 1 }, { name: "idx_products_name" });
db.products.createIndex({ categoryId: 1 }, { name: "idx_products_category" });
db.products.createIndex({ active: 1, categoryId: 1, name: 1 }, { name: "idx_products_active_category_name" });
db.products.createIndex({ active: 1, featured: 1 }, { name: "idx_products_active_featured" });

// Removing a deleted product from carts
db.carts.createIndex({ "items.productId": 1 }, { name: "idx_carts_item_product" });

// Order history of a user, admin list filtered by status, newest first
db.orders.createIndex({ createdAt: 1 }, { name: "idx_orders_created" });
db.orders.createIndex({ userId: 1, createdAt: -1 }, { name: "idx_orders_user_created" });
db.orders.createIndex({ status: 1, createdAt: -1 }, { name: "idx_orders_status_created" });

print("Indexes created.");
