import 'package:path/path.dart' as path;
import 'package:sqflite/sqflite.dart';

Future<Database> openStore(DatabaseFactory factory, {String? file}) async {
  final location = file ?? path.join(await factory.getDatabasesPath(), 'abaya.db');
  return factory.openDatabase(location, options: OpenDatabaseOptions(
    version: 3,
    onUpgrade: (db, old, next) async {
      if (old < 2) await db.execute(sessionTable);
      if (old < 3) {
        await db.execute(importTable);
        await db.execute('ALTER TABLE products ADD COLUMN promo INTEGER NOT NULL DEFAULT 0');
      }
    },
    onConfigure: (db) => db.execute('PRAGMA foreign_keys = ON'),
    onCreate: (db, version) async {
      for (final statement in schema) {
        await db.execute(statement);
      }
    },
  ));
}

const sessionTable = "CREATE TABLE session(id INTEGER PRIMARY KEY CHECK(id=1), user_id INTEGER NOT NULL REFERENCES users(id))";
const importTable = 'CREATE TABLE menu_imports(id TEXT PRIMARY KEY)';
const schema = [
  importTable,
  sessionTable,
  '''CREATE TABLE users(
    id INTEGER PRIMARY KEY, phone TEXT UNIQUE NOT NULL, name TEXT,
    role TEXT NOT NULL CHECK(role IN ('customer','employee','admin')))''',
  '''CREATE TABLE categories(
    id INTEGER PRIMARY KEY, name_ru TEXT NOT NULL, name_kk TEXT NOT NULL,
    position INTEGER NOT NULL DEFAULT 0)''',
  '''CREATE TABLE products(
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    category_id INTEGER NOT NULL REFERENCES categories(id) ON DELETE RESTRICT,
    name_ru TEXT NOT NULL, name_kk TEXT NOT NULL,
    description_ru TEXT NOT NULL DEFAULT '', description_kk TEXT NOT NULL DEFAULT '',
    price INTEGER NOT NULL CHECK(typeof(price)='integer' AND price>0),
    promo INTEGER NOT NULL DEFAULT 0,
    portion TEXT NOT NULL, photo TEXT,
    available INTEGER NOT NULL DEFAULT 1 CHECK(available IN (0,1)))''',
  '''CREATE TABLE orders(
    id INTEGER PRIMARY KEY, number TEXT NOT NULL UNIQUE,
    user_id INTEGER NOT NULL REFERENCES users(id),
    customer_name TEXT NOT NULL, phone TEXT NOT NULL, created_at INTEGER NOT NULL,
    status TEXT NOT NULL DEFAULT 'new'
      CHECK(status IN ('new','accepted','ready','completed','cancelled')),
    total INTEGER NOT NULL CHECK(typeof(total)='integer' AND total>=0), comment TEXT)''',
  '''CREATE TABLE order_items(
    id INTEGER PRIMARY KEY, order_id INTEGER NOT NULL REFERENCES orders(id),
    product_id INTEGER REFERENCES products(id) ON DELETE SET NULL,
    name_ru TEXT NOT NULL, name_kk TEXT NOT NULL,
    unit_price INTEGER NOT NULL CHECK(typeof(unit_price)='integer' AND unit_price>0),
    quantity INTEGER NOT NULL CHECK(typeof(quantity)='integer' AND quantity>0),
    total INTEGER NOT NULL CHECK(total=quantity*unit_price))''',
  '''CREATE TABLE cart_items(
    id INTEGER PRIMARY KEY, owner TEXT NOT NULL,
    product_id INTEGER NOT NULL, quantity INTEGER NOT NULL
      CHECK(typeof(quantity)='integer' AND quantity>0), UNIQUE(owner,product_id))''',
];
