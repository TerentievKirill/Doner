import 'dart:io';
import 'package:path/path.dart' as p;
import 'package:sqflite/sqflite.dart';
import 'catalog.dart';

class NonEmptyCategory implements Exception {}

typedef Inventory = ({List<RowData> categories, List<RowData> products});

class MenuStore {
  final Database db;
  MenuStore(this.db);

  Future<T> _admin<T>(Future<T> Function(Transaction) action) =>
      db.transaction((tx) async {
        final admin = await tx.rawQuery(
          "SELECT 1 FROM session s JOIN users u ON s.user_id=u.id WHERE u.role='admin'");
        if (admin.isEmpty) throw StateError('Admin session required');
        return action(tx);
      });

  Future<Inventory> load() => _admin((tx) async => (
    categories: await CategoryRepository().list(tx),
    products: await tx.query('products', orderBy:'id DESC'),
  ));

  Future<void> reorder(List<int> ids) => _admin((tx) async {
    for (var i = 0; i < ids.length; i++) {
      await tx.update('categories', {'position':i}, where:'id=?', whereArgs:[ids[i]]);
    }
  });

  Future<void> save(bool category, int? id, RowData data) => _admin((tx) async {
    final table = category ? 'categories' : 'products';
    final fields = ['name_ru','name_kk', if (!category) ...[
      'description_ru','description_kk','portion',
    ]];
    for (final field in fields) {
      if ((data[field] as String? ?? '').trim().isEmpty) throw ArgumentError(field);
    }
    if (!category && (data['price'] is! int || (data['price'] as int) <= 0)) {
      throw ArgumentError('price');
    }
    if (id == null) {
      final values = {...data};
      if (category) {
        values['position'] = Sqflite.firstIntValue(await tx.rawQuery(
          'SELECT COALESCE(MAX(position),-1)+1 FROM categories'));
      }
      await tx.insert(table,values);
    } else {
      await tx.update(table,data,where:'id=?',whereArgs:[id]);
    }
  });

  Future<void> toggle(int id, bool enabled) => _admin((tx) async {
    await tx.update('products',{'available':enabled ? 1 : 0},where:'id=?',whereArgs:[id]);
  });

  Future<void> remove(bool category,int id) => _admin((tx) async {
    if (category && (await tx.query('products',columns:['id'],
        where:'category_id=?',whereArgs:[id],limit:1)).isNotEmpty) {
      throw NonEmptyCategory();
    }
    await tx.delete(category ? 'categories' : 'products',where:'id=?',whereArgs:[id]);
  });
}

Future<File> storePhoto(File source, Directory root) async {
  final dir = await Directory(p.join(root.path,'menu')).create(recursive:true);
  final name = '${DateTime.now().microsecondsSinceEpoch}${p.extension(source.path)}';
  return source.copy(p.join(dir.path,name));
}
