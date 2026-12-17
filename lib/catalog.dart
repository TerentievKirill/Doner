import 'package:sqflite/sqflite.dart';
import 'database.dart';

typedef RowData = Map<String, Object?>;

String localized(RowData row, String field, String language) {
  String read(String code) => (row['${field}_$code'] as String).trim();
  final value = read(language);
  return value.isEmpty ? read(language == 'kk' ? 'ru' : 'kk') : value;
}

class Dish {
  Dish(RowData row)
      : id = row['id'] as int,
        price = row['price'] as int,
        portion = row['portion'] as String,
        photo = row['photo'] as String?,
        _row = row;

  final int id;
  final int price;
  bool get promo => _row['promo'] == 1;
  final String portion;
  final String? photo;
  final RowData _row;
  String name(String language) => localized(_row, 'name', language);
  String description(String language) => localized(_row, 'description', language);
}

class Section {
  Section(this._row, this.dishes);
  final RowData _row;
  final List<Dish> dishes;
  String name(String language) => localized(_row, 'name', language);
}

class CategoryRepository {
  Future<List<RowData>> list(DatabaseExecutor db) =>
      db.query('categories', orderBy: 'position, id');
}

class ProductRepository {
  Future<List<RowData>> available(DatabaseExecutor db) =>
      db.query('products', where: 'available = 1', orderBy: 'id');
}

class CatalogRepository {
  Future<List<Section>> load() async => read(await openStore(databaseFactory));

  Future<List<Section>> read(Database db) => db.transaction((txn) async {
    final categories = await CategoryRepository().list(txn);
    final grouped = <int, List<Dish>>{};
    for (final row in await ProductRepository().available(txn)) {
      (grouped[row['category_id'] as int] ??= []).add(Dish(row));
    }
    return [
      for (final category in categories)
        if (grouped.containsKey(category['id']))
          Section(category, grouped[category['id']]!),
    ];
  });
}
