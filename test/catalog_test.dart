import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:shashlyk/catalog.dart';
import 'package:shashlyk/database.dart';
import 'package:shashlyk/main.dart';

const item = {
  'id': 1, 'category_id': 1, 'name_ru': 'Тест', 'name_kk': '',
  'description_ru': 'Состав', 'description_kk': 'Құрамы',
  'price': 420, 'portion': '200 г',
};

void main() {
  test('SQLite starts empty and persists sorted available dishes', () async {
    sqfliteFfiInit();
    final dir = await Directory.systemTemp.createTemp();
    final file = '${dir.path}/test.db';
    var db = await openStore(databaseFactoryFfi, file: file);
    addTearDown(() async {
      await db.close();
      await dir.delete(recursive: true);
    });
    final catalog = CatalogRepository();
    expect(await catalog.read(db), isEmpty);
    for (final id in [1, 2]) {
      await db.insert('categories', {
        'id': id, 'position': 3-id, 'name_ru': 'Раздел $id', 'name_kk': '',
      });
    }
    await db.insert('products', item);
    await db.insert('products', {...item, 'id': 2, 'category_id': 2});
    await db.insert('products', {...item, 'id': 3, 'available': 0});
    await db.close();
    db = await openStore(databaseFactoryFfi, file: file);
    final result = await catalog.read(db);
    expect(result.map((s) => s.name('kk')), ['Раздел 2', 'Раздел 1']);
    expect(result.last.dishes.single.price, 420);
    expect(result.last.dishes.single.name('kk'), 'Тест');
    expect(result.last.dishes.single.description('kk'), 'Құрамы');
  });

  testWidgets('Open details and recalculate amount', (tester) async {
    SharedPreferences.setMockInitialValues({});
    final prefs = await SharedPreferences.getInstance();
    await tester.pumpWidget(AbayaApp(prefs, loader: () async => [
      Section({'name_ru':'Раздел'}, [Dish(item)]),
    ]));
    await tester.pumpAndSettle();
    await tester.tap(find.byType(ActionChip));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Тест'));
    await tester.pumpAndSettle();
    expect(find.text('200 г'), findsOneWidget);
    await tester.tap(find.byIcon(Icons.add));
    await tester.pumpAndSettle();
    expect(find.text('840 ₸'), findsOneWidget);
  });
}
